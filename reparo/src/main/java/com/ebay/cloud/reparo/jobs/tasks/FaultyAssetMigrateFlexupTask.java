package com.ebay.cloud.reparo.jobs.tasks;

import java.net.URLDecoder;
import java.net.URLEncoder;
import java.util.Date;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

import net.sf.json.JSONArray;
import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;
import org.apache.commons.lang.Validate;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.claw.CLAWManager;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.irc.IRCManager;
import com.ebay.cloud.reparo.irc.IRCUtil;
import com.ebay.cloud.reparo.jira.JiraClient;
import com.ebay.cloud.reparo.jobs.EmailNotify;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.JobUtil;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.paas.PaasManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStateData;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.TaskStatusData;
import com.ebay.cloud.reparo.stateserver.PaginationUtil;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateSearch;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServerApp;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.stateserver.StateUpdate;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.EmailNotifyUtil;
import com.ebay.cloud.reparo.util.JiraNotifyUtil;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil.OpType;


public class FaultyAssetMigrateFlexupTask {

    public static final int TIMEOUT = PaasContext.getIntProperty("migrateasset.flexup.timeout", 1440 * 7) * 60;
    public static final int RAPTOR_TIMEOUT = PaasContext.getIntProperty("migrateasset.raptor.flexup.timeout", 3600);
    private static final RollingTimer Task = RollingTimer.getTimer(
        "JobsManager.migrateassetflexup", "PAAS MIGRATE_ASSET_FLEXUP");
    private String clawJobId;
    public static Entity describe() {
        return DescribeUtils.describeStage("FaultyProdMigrateFlexupTask",
            Entity.PAAS_SERVICE,
            "Call PAAS or CLAW to flex up the VM targets on the fault node server. If the vm has appservice associated with it," +
            "call PAAS. If the VM has function associated with it, call CLAW.");
    }

    public boolean execute(JobContext ctx) throws Exception {
        RollingTimer rt = Task.copy();
        try {
            rt.start();
            final JobStateData jobStateData = ctx.getJobStateData();
            final JSONObject jsonResult = ctx.getJsonResult();
            final JSONObject jsonInput = ctx.getJsonInput();
            boolean ircEnabled = PaasContext.getBooleanProperty("irc.enable", false);
            
            jsonResult.put(JobConstants.VALIDATE_MIGRATE_FLEXUP_TIME, TIMEOUT);
            //jsonResult.put(JobConstants.VALIDATE_MIGRATE_RAPTOR_FLEXUP_TIME, RAPTOR_TIMEOUT);
            jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_FLEXUP);
            jsonResult.put(JobConstants.ACTIVATE_TIME, (new Date()).getTime() / 1000);
            boolean ircSent = false;
            if (ircEnabled && ctx.isApplicableCOS()) {
                ircSent = IRCManager.getInstance().sendMessage("Start Flexup "
                        + IRCUtil.formatFlexServerMessage(ctx, jsonResult,"Flexup server"));
            }
            
            String rackid = jsonInput.containsKey(JobConstants.PARENT) ? jsonInput.getString(JobConstants.PARENT) : "";
            String assetid = jsonInput.containsKey(JobConstants.TARGETS) ? jsonInput.getString(JobConstants.TARGETS) : "";
            boolean isOpenstratus = false;
            if (jsonInput.containsKey(JobConstants.OPENSTRATUS) && jsonInput.getBoolean(JobConstants.OPENSTRATUS)) {
                isOpenstratus = jsonInput.getBoolean(JobConstants.OPENSTRATUS);
            }
            final String raptorTarget = jsonResult.getString(JobConstants.RAPTOR_TARGETS);
            final String v3Target = jsonResult.getString(JobConstants.V3_TARGETS);
            final String unsupportedv3Target = jsonResult.getString(JobConstants.UNSUPPORTED_V3_TARGETS);
            
            boolean v3JobKickedOff = false;
            boolean v3IsSuccess = false;
            boolean notifyTenants = jsonInput.containsKey(JobConstants.EMAIL_NOTIFY_TENANTS) ? 
                    jsonInput.getBoolean(JobConstants.EMAIL_NOTIFY_TENANTS) : true;
            LOG.DEBUG(this, jsonResult.toString());
            HashMap<String, FlexupMap> raptorAppsMap = new HashMap<String, FlexupMap>();
            try {
                List<String> targetList = JobUtil.buildTargetIds(jobStateData);
                buildFlexupMap(targetList, raptorTarget, raptorAppsMap);
                PaasResponse r;
                Iterator<String> it = targetList.iterator();
                while (it.hasNext()) {
                    String targetString = it.next();
                    r = new PaasResponse("flexupServer", null, null, null, null);
                    TaskStatusData task = jobStateData.getTaskStatus(targetString);
                    try {
                        if (raptorTarget.contains(targetString)) {
                        	task.updateStatus(JobStatusEnum.EXECUTING, "Raptor: no replace vm is needed");
                        	//raptorReplaceVm(task, jsonResult, jsonInput, r, targetString, raptorAppsMap);
                        } else
                        if (v3Target.contains(targetString)) {
                            task.updateStatus(JobStatusEnum.EXECUTING, "V3: Flex up initiated");
                            if (!v3IsSuccess && v3JobKickedOff) {
                                String flexupMsg = "CLAW Error: Job Kick off failed. Continue clean up with IAAS call." ;
                                LOG.ERROR(this, flexupMsg);
                                //not fail task here and continue try with iaas call to clean up
                                task.updateStatus(JobStatusEnum.EXECUTING, flexupMsg);
                            }
                            if (!v3JobKickedOff) {                            
                                v3IsSuccess = v3Flexup(task, ctx, jsonResult, r, v3Target, notifyTenants, rackid, assetid);
                                v3JobKickedOff = true;
                            } else {
                                jsonResult.put(JobConstants.FLEXUP_JOBID, clawJobId);
                                task.setResult(jsonResult);
                            }                          
                          //move unsupported v3 flexdown call here as we now want to regard it the same tech-refresh call as v3 node made, and will followed by additional clean up logic if this call failed.
                        } else if (unsupportedv3Target.contains(targetString)) {
                        	task.updateStatus(JobStatusEnum.EXECUTING, "unsupported V3: Flex up/down initiated");
                            EntityResult v3result = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(), "inst:"+targetString, 1, true);
                            if (v3result != null && v3result.getTotalNum() == 1) {
                                Entity v3instance = v3result.getSingle();
                                deleteV3(task, jsonResult, r, v3instance,
                                    v3instance.get(StateConstants.IP), 
                                    v3instance.get(StateConstants.HOSTNAME), 
                                    v3instance.get(StateConstants.NUGGET),
                                    v3instance.get(StateConstants.APPSERVICE_ID));
                            }
                        } else {
                            task.updateStatus(JobStatusEnum.EXECUTING, "Unknown target: Cannot flexup");
                            if (Validator.isIPAddress(targetString)) {
                                EntityResult nodeServerER = StateServer.getInstance().nodeServer(targetString, StateServer.SOURCE.DEFAULT);
                                Validate.isTrue(nodeServerER.getTotalNum() ==  1, String.format("Multiple nodeservers exist for: ", 
                                        targetString));
                                Entity nodeServer = nodeServerER.getSingle();                                
                                targetString = nodeServer.get("ipaddress");
                            }
                            EntityResult result = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(), "vm:"+ targetString, 1, false);
                            Validate.isTrue(result.getTotalNum() ==  1, String.format("VM '%s' doesn't exist in Index", 
                                    targetString));
                            Entity vm = result.getSingle();
                            
                            //Always notify these tenants no matter
                            String email = EmailNotifyUtil.getEmail(vm, null, false);
                            if (StringUtils.isNotBlank(email) && notifyTenants ) {
                                task.updateStatus(JobStatusEnum.EXECUTING, "Email notification about migration sent to: " + email); 
                                EmailNotifyUtil.sendEmail(email, null, null, 
                                        vm, r.getId(), null, null, "VM Migration in progress", PaasContext.getProperty("ctx.mail.notify.faultymigratenoapp.template"));
                            } 
                                                    
                        } 
                        task.setResult(jsonResult);
                    } catch(Exception ex) {
                        v3JobKickedOff = true;
                        LOG.ERROR(this, ex, "Flexup failed");
                        jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                        task.setEndTime(new Date());
                        task.setAction(FaultReport.FAULT.STRATUSERROR.toString());
                        task.updateStatus(JobStatusEnum.ERROR, "Flexup exception occured "+ex.getMessage());
                        task.setResult(jsonResult);
                    }                    
                }
            } catch(Exception ex) {
                ctx.changeJobData(JobStatusEnum.EXECUTING, ex, "Exception occured during flexup");
            }           
            ctx.setResult(jsonResult);
            ctx.changeJobData(JobStatusEnum.EXECUTING, "Flexup Initiated");            
            return true;
        } finally {
            rt.stop();
        }
    }

    private void buildFlexupMap(List<String> targetList, String raptorTarget, 
            HashMap<String, FlexupMap> raptorAppsMap) throws Exception{
        StateServerApp stateApp = StateServer.getInstance().getStateServerApp();
        Iterator<String> it = targetList.iterator();
        while (it.hasNext()) {
            String targetString = it.next();
            if (raptorTarget.contains(targetString)) {
                targetString = URLDecoder.decode(targetString, "UTF-8");
                EntityResult result = stateApp.serviceInstance(targetString); 
                Entity instance = result.getSingle();
                String appService = instance.get(StateConstants.APPSERVICE_ID);
 
                Entity appsvc = StateSearch.getAppServiceDetails(appService);
                FlexupMap fmap = raptorAppsMap.get(appsvc.get(StateConstants.ODB_ID));
                if (fmap == null) {
                    fmap = new FlexupMap();
                } else {
                   fmap.count++;
                   fmap.done= false;
                }
                raptorAppsMap.put(appsvc.get(StateConstants.ODB_ID), fmap);
            }
        }
    }

    private boolean v3Flexup(TaskStatusData taskStatus, JobContext ctx, JSONObject jsonResult, 
            PaasResponse r, String target, boolean notifyTenants, final String rackid, final String assetid) throws Exception {
        if (!CLAWManager.getInstance().flexup(r, target)) {
            String flexupMsg = "CLAW Error:" + r.getStatus().getMessage()+". Continue clean up with IAAS call.";
            LOG.ERROR(this, flexupMsg);
            //not fail task here and continue try with iaas call to clean up
            taskStatus.updateStatus(JobStatusEnum.EXECUTING, flexupMsg);
            
            //no need to open ticket as we will continue to cleanup with iaas call
            /*if (!JiraNotifyUtil.isIgnoreMigrationFaults(flexupMsg)) {
                //opening a jira ticket
                String description = JiraNotifyUtil.jiraDescription(ctx.getJobId().toString(), null, null);
                String summary = JiraNotifyUtil.jiraSummary(ctx.getJobId().toString(), FaultReport.FAULT.PAAS.toString(), rackid, assetid);
                if (PaasContext.getBooleanProperty("jira.ticket." + JiraClient.TYPES.PROV + ".auto.enable", false)) {
                    JiraClient jiraclient = JiraClient.getJiraClient();
                    String ticketid = jiraclient.createTicket(JiraClient.TYPES.PROV, rackid, assetid, null, null, 
                            summary, description, ctx.getJobStateData().getOwner());
                    if (StringUtils.isNotBlank(ticketid)) {
                        ctx.changeJobData(JobStatusEnum.EXECUTING, "Opened a JIRA ticket "+ticketid+" for "+ target);
                    } else {
                        ctx.changeJobData(JobStatusEnum.EXECUTING, "Failed opening a JIRA ticket for "+ target);
                    } 
                }   
            }*/
            
            return false;
        } else {
           clawJobId = r.getId();
           jsonResult.put(JobConstants.FLEXUP_JOBID, r.getId());
           taskStatus.setResult(jsonResult);
           String flexupurl = PaasContext.getProperty("claw.rest.uri")+"/tech-refresh/request/"+r.getId();
           taskStatus.updateStatus(JobStatusEnum.SUBMITTED,
                "Migrating...CLAW. CLAW Job "+ flexupurl);
           String[] v3Targets = target.split(",");
           for (String v3Target : v3Targets) {
               EntityResult result = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(), "inst:"+v3Target, 1, false);
               Entity v3instance = result.getSingle();
               if (v3instance != null) {
                   if (notifyTenants) {
                       String email = EmailNotifyUtil.getEmail(v3instance, URLDecoder.decode(v3instance.get(StateConstants.APPSERVICE_ID)), true);
                       if (StringUtils.isNotBlank(email)) {
                           taskStatus.updateStatus(JobStatusEnum.SUBMITTED, "Email notification about v3 migration sent to: " + email);
                           EmailNotifyUtil.sendEmail(email, null, null, 
                                   v3instance, flexupurl, 
                                   URLDecoder.decode(v3instance.get(StateConstants.APPSERVICE_ID)), "CLAW", "VM Migration in progress", PaasContext.getProperty("ctx.mail.notify.migration.template"));
                       }
                   } else {
                       taskStatus.updateStatus(JobStatusEnum.SUBMITTED, "Skipped email notification because of selection in UI");
                   }
               }
           }          
        }
        return true;
    }
    
    private void deleteV3(TaskStatusData taskStatus, JSONObject jsonResult, 
            PaasResponse r, Entity vm, String target, String hostname, 
            String nugget, String appserviceid) throws Exception {
            JSONArray pools = new JSONArray();
            vm.setName(vm.get(StateConstants.IPADDRESS)!=null? vm.get(StateConstants.IPADDRESS) :target);
            
            StateServerApp stateApp = StateServer.getInstance().getStateServerApp();
            String instanceId = URLDecoder.decode(vm.get(StateConstants.INSTANCE_ID),"UTF-8");
            EntityResult result = stateApp.serviceInstance(instanceId); 
            Validate.isTrue(result.getTotalNum() == 1, "Could not find the instance in CMS");
            Entity instance = result.getSingle();
            
            stateApp.lbmsInfo(instance, true);
            String lb = null;
            if (instance.getChildren("services") == null) {          
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.CMS.toString());
                taskStatus.setEndTime(new Date());
                taskStatus.setAction(FaultReport.FAULT.CMS.toString());
                taskStatus.updateStatus(JobStatusEnum.ERROR, "No pool information found for the vm to flex down");
                return;
            }
            List<Entity> servicesEntity = instance.getChildren("services");
            for (Entity service : servicesEntity) {
                if (service.getChildren("pools") == null) {     
                    jsonResult.put(JobConstants.REASON, FaultReport.FAULT.CMS.toString());
                    taskStatus.setEndTime(new Date());
                    taskStatus.setAction(FaultReport.FAULT.CMS.toString());
                    taskStatus.updateStatus(JobStatusEnum.ERROR, "No pool information found for the vm to flex down");
                    return; 
                }       
                List<Entity> poolsEntity = service.getChildren("pools");
                for (Entity pool : poolsEntity) {
                    pools.add(pool.get("poolname"));
                    if (pool.getChildren("lbms") == null) {
                        jsonResult.put(JobConstants.REASON, FaultReport.FAULT.CMS.toString());
                        taskStatus.setEndTime(new Date());
                        taskStatus.setAction(FaultReport.FAULT.CMS.toString());
                        taskStatus.updateStatus(JobStatusEnum.ERROR, "No pool information found for the vm to flex down");
                        return;
                    }
                    for (Entity lbms : pool.getChildren("lbms")) {
                        lb = lbms.get(StateConstants.FQDN);
                        lb = StateServerUtil.extractlbinfo(lb);
                    }
                    
                }
            }
                  
            if (!CLAWManager.getInstance().flexdown(r, target, hostname, nugget, lb, pools)) {
                String flexdownMsg = "CLAW Error:" + r.getStatus().getMessage();
                LOG.ERROR(this, flexdownMsg);
                //not fail task here and continue try with iaas call to clean up
                taskStatus.updateStatus(JobStatusEnum.EXECUTING, flexdownMsg);
            } else {
               if (StringUtils.isBlank(r.getId())) {
                   String flexdownMsg = "CLAW Error:" + r.getStatus().getMessage();
                   LOG.ERROR(this, flexdownMsg);
                 //not fail task here and continue try with iaas call to clean up
                   taskStatus.updateStatus(JobStatusEnum.EXECUTING, flexdownMsg);
               }
               String flexdownurl = PaasContext.getProperty("claw.rest.uri")+"/workflow/status/"+r.getId();
               jsonResult.put(JobConstants.FLEXDOWN_JOBID, r.getId());
               taskStatus.setResult(jsonResult);
               taskStatus.updateStatus(JobStatusEnum.SUBMITTED,
                       "Deleting VM. CLAW Job "+ flexdownurl);
               String email = EmailNotifyUtil.getEmail(vm, appserviceid, true);
               if (StringUtils.isNotBlank(email)) {
                   taskStatus.updateStatus(JobStatusEnum.SUBMITTED, "Email notification about vm deletion sent to: " + email);
                   EmailNotifyUtil.sendEmail(email, null, null, vm,
                           flexdownurl, appserviceid, null, "VM Deletion in progress", PaasContext.getProperty("ctx.mail.notify.nukevm.template"));
               }
            }
        }
    
    //CLCM-1314
    private boolean isFirewallIssue(String errorMsg) {
    	//skip flexup error if firewall issue
		return (errorMsg !=null && errorMsg.indexOf("'errorCode':'20001'")>=0);
	}

	private boolean emailNotifications(String target, PaasResponse r, Entity appsvc, String environment, TaskStatusData taskStatus, String operation){
    	
    	try {
    		String appLbl = appsvc.get(StateConstants.LABEL);
    		StateServerApp stateApp = StateServer.getInstance().getStateServerApp();
            EntityResult instanceResult = stateApp.serviceInstance(target); 
            Entity instanceEntity = instanceResult.getSingle();
            EntityResult indexResult = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(), "inst:"+ instanceEntity.get(StateConstants.FQDN), 1, false);
            Validate.isTrue(indexResult.getTotalNum() ==  1, 
                String.format("Service instance '%s' doesn't exist in Index", target));
            Entity instanceIndexEntity = indexResult.getSingle();
            String email = EmailNotifyUtil.getEmail(instanceIndexEntity, appsvc.get(StateConstants.ODB_ID), false);
            if (StringUtils.isNotBlank(email)) {
               
                if("FLEX_UP".equalsIgnoreCase(operation)){
                	EmailNotifyUtil.sendEmail(email, null, null, 
                            instanceIndexEntity, r.getId(), appLbl, 
                            "CMPAAS", "VM Migration in progress", PaasContext.getProperty("ctx.mail.notify.migration.template"));
                	taskStatus.updateStatus(JobStatusEnum.SUBMITTED, "Email notification about raptor migration sent to: " + email);
                } else if("DECOMM_APP".equalsIgnoreCase(operation)) {
                	
                	if(!PaasContext.getBooleanProperty("decomm.vmonlyapp.enable", false)){
                		//dry run mode
                		email =  "sganti@ebay.com,kchitta@ebay.com";
                	} else {
                		email = email+"sganti@ebay.com,kchitta@ebay.com";
                	}
                	EmailNotify.notifyDecommVmOnly(appLbl, environment, "vmonly", r.getId(), instanceIndexEntity.get(StateConstants.HOSTNAME), email);
                	taskStatus.updateStatus(JobStatusEnum.SUBMITTED, "Email notification about raptor app decomm sent to: " + email+" decom app job: "+r.getId());
                }else if("FLEXUP_FIREWALLRULEERROR".equalsIgnoreCase(operation)) {
                	EmailNotifyUtil.sendEmail(email, null, PaasContext.getProperty("job.FaultyEsxMigration.emailNotify.bcc"), 
                    instanceIndexEntity, null, appLbl, 
                    "CMPAAS", "VM Migration Failed Due to Firewall Rules", PaasContext.getProperty("ctx.mail.notify.migration.firewallrule.template"));
                	taskStatus.updateStatus(JobStatusEnum.EXECUTING, "Email notification about raptor flexup firewall rule failed sent to: " + email);
                }
                else {
                	LOG.ERROR(this,"Unknown operation type");
                	return false;
                }
               return true;
            }
       } catch (Exception e) {
           LOG.ERROR(this, "Failed sending email notifications due to - "+e.getMessage());
           taskStatus.updateStatus(JobStatusEnum.SUBMITTED, "Skipped Email notification due to exception"+e.getMessage());
       }
       return false;
    }

    private String getRaptorFlexupDataCenterDetails(String target, String appServiceLbl, 
            String appsvcOdbId, HashMap<String, FlexupMap> raptorAppsMap) throws Exception {     
        StateServerApp stateApp = StateServer.getInstance().getStateServerApp();
        EntityResult result = stateApp.serviceInstancesIgnoreFlexCheck(appServiceLbl.trim());
        if(result.getResult() == null) {
            throw new Exception("Could not fetch the service instances of app service");
        } 

        EntityResult instanceResult = stateApp.serviceInstance(target.trim());
        Validate.isTrue((instanceResult.getTotalNum() == 1),
                String.format("Service instance '%s' doesn't exist in StateHub/CMS", target));
        String instanceDataCenter = instanceResult.getSingle().get("datacenter");
        Map<String, Integer> dataCenterHashMap = new HashMap<String, Integer>();
        Map<String, Integer> flexdown_datacenters = new HashMap<String, Integer>();
        dataCenterHashMap = StateServerUtil.getDataCenterInfo(result);
        flexdown_datacenters = dataCenterHashMap;
        for(Map.Entry<String, Integer> dc : dataCenterHashMap.entrySet()){
            if (dc.getKey().equalsIgnoreCase(instanceDataCenter)) {
                FlexupMap fmap= raptorAppsMap.get(appsvcOdbId);
                flexdown_datacenters.put(dc.getKey(), dc.getValue() + fmap.count);
            }          
        }
        
        StringBuffer datacenters = new StringBuffer();
        StringBuffer counters = new StringBuffer();
        int count = 0;
        for(Map.Entry<String, Integer> dc : flexdown_datacenters.entrySet()){
            datacenters.append(dc.getKey());
            counters.append(""+dc.getValue()); 
            if(flexdown_datacenters.size() > 1 && count < flexdown_datacenters.size()) {
                datacenters.append(",");
                counters.append(","); 
            }
            count++;                            
        }
        return datacenters.toString()+"-"+counters.toString();
    }

    private class FlexupMap {
       int count = 1;
       boolean done = false;
    }
}
