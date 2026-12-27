package com.ebay.cloud.reparo.jobs.tasks;

import java.net.URLDecoder;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;

import com.ebay.cloud.reparo.messaging.MessagingManager;
import com.ebay.cloud.reparo.nova.NovaRegionInfoExtention;
import com.ebay.cloud.reparo.nova.PhantomManager;
import com.ebay.cloud.reparo.stateserver.*;
import net.sf.json.JSONArray;
import net.sf.json.JSONObject;

import org.apache.commons.lang3.StringUtils;
import org.jsoup.helper.Validate;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.claw.CLAWManager;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.iaas.FaultMap;
import com.ebay.cloud.reparo.iaas.IaasFaults;
import com.ebay.cloud.reparo.iaas.IaasManager;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.JobUtil;
import com.ebay.cloud.reparo.paas.PaasManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStateData;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.TaskStatusData;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.EmailNotifyUtil;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil.OpType;
import com.ebay.cloud.reparo.workflow.util.JacksonUtil;


public class FaultyAssetMigrateFlexdownTask {
    
    public static final int TIMEOUT = PaasContext.getIntProperty("migrateesx.flexdown.timeout", 10800);
    private static final RollingTimer Task = RollingTimer.getTimer(
        "JobsManager.migrateesxflexup", "PAAS MIGRATE_ESX_FLEXDOWN");

    public static Entity describe() {
        return DescribeUtils.describeStage("FaultyESXMigrateFlexdownTask",
            Entity.PAAS_SERVICE,
            "Call PAAS, IAAS to flex down the VM targets on the fault node server. If raptor, it uses PAAS to do flexdown." +
            "If the vm doesnt belong to either raptor or v3, and has vpool associated with it, use IAAS vpool shrink. " +
            "If the vm doenst belong to any of the above, use delete compute.");
    }

    public boolean execute(JobContext ctx) throws Exception {
        RollingTimer rt = Task.copy();
        try {
            rt.start();
            final JobStateData jobStateData = ctx.getJobStateData();
            final JSONObject jsonResult = ctx.getJsonResult();
            final JSONObject jsonInput = ctx.getJsonInput();

            final String rackid = jsonInput.getString(JobConstants.PARENT);
            final String assetid = jsonInput.getString(JobConstants.ID);

            jsonResult.put(JobConstants.VALIDATE_CLAW_JOB_TIME, TIMEOUT);
            jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_FLEXUP);
            jsonResult.put(JobConstants.ACTIVATE_TIME, (new Date()).getTime() / 1000);

            final String raptorTarget = jsonResult.getString(JobConstants.RAPTOR_TARGETS);
            final String v3Target = jsonResult.getString(JobConstants.V3_TARGETS);
            final String unsupportedv3Target = jsonResult.getString(JobConstants.UNSUPPORTED_V3_TARGETS);
            final String vpoolTarget = jsonResult.getString(JobConstants.VPOOL_TARGETS);
            final String vclusterTarget = jsonResult.getString(JobConstants.VCLUSTER_TARGETS);
            ArrayList<String> c3vms = new ArrayList<String>();
                    
            ctx.changeJobData(JobStatusEnum.EXECUTING, "Flexdown Initiated"); 
            boolean notifyNonPaasTenants = jsonInput.containsKey(JobConstants.EMAIL_NOTIFY_NON_PAAS_TENANTS) ? 
                    jsonInput.getBoolean(JobConstants.EMAIL_NOTIFY_NON_PAAS_TENANTS) : true;

            NovaRegionInfoExtention regionInfo = NovaRegionInfoExtention.getNovaRegionInfo(rackid,assetid);
            String logMessage = regionInfo==null?"FaultyESXMigrateFlexdownTask : " + assetid + " region cannot be found ":
                    "FaultyESXMigrateFlexdownTask : " + assetid + " is found in region " + regionInfo.getRegion();
            ctx.changeJobData(JobStatusEnum.EXECUTING, logMessage);


            LOG.DEBUG(this, jsonResult.toString());
            try {
                List<String> targetList = JobUtil.buildTargetIds(jobStateData);
                PaasResponse r = new PaasResponse("flexdownServer", null, null, null, null);
//              HashMap<String, FlexdownMap> raptorAppsMap = new HashMap<String, FlexdownMap>();
//                if (StringUtils.isNotBlank(raptorTarget)) {
//                    buildFlexdownMap(targetList, raptorTarget, raptorAppsMap);
//                }
                
                Iterator<String> it = targetList.iterator();
                while (it.hasNext()) {
                    String targetString = it.next();
                    TaskStatusData task = jobStateData.getTaskStatus(targetString);
                    boolean shrinkVpoolCalled = false;
                    try{
	                    JSONObject taskResult = (JSONObject) task.getResult();
	                    if (taskResult.containsKey(JobConstants.SHINKVPOOL_CALLED)) {
	                    	shrinkVpoolCalled = taskResult.get(JobConstants.SHINKVPOOL_CALLED)==null?false:(boolean)taskResult.get(JobConstants.SHINKVPOOL_CALLED);
	                    }
                    }catch(Exception ignore){}
                    
                    try {
                        if (raptorTarget.contains(targetString)) {
                        	if(shrinkVpoolCalled){
                        		task.updateStatus(JobStatusEnum.EXECUTING, 
                                        "Shrink vpool called which will clear all, no need to call shrink vcluster");
                        		continue;
                               
                        	}
                        	//for raptor targetString is service instance_id
                        	//here need get fqdn instead to pass to vpoolShrink call
                        	targetString = URLDecoder.decode(targetString, "UTF-8");                        	 
                            StateServerApp stateApp = StateServer.getInstance().getStateServerApp();
                            EntityResult result = stateApp.serviceInstance(targetString); 
                            Entity instance = result.getSingle();
                            String target = targetString;
                            if (instance!=null){
                            	if (instance.get(StateConstants.FQDN)!=null){
                            		target = instance.get(StateConstants.FQDN);
                            	}else if (instance.get(StateConstants.LABEL)!=null){
                            		target = instance.get(StateConstants.LABEL);
                            	}else if (instance.get(StateConstants.IP)!=null){
                            		target = instance.get(StateConstants.IP);
                            	}
                            }
                        	removeVcluster(task, jsonResult, r, target,assetid,ctx);
                        	
                        } else if (v3Target.contains(targetString) || unsupportedv3Target.contains(targetString)) {
                        	
                        	if(shrinkVpoolCalled){
                        		task.updateStatus(JobStatusEnum.EXECUTING, 
                                        "Shrink vpool called which will clear all, no need to call shrink vcluster");
                        		continue;
                               
                        	}                        	
                        	removeVcluster(task, jsonResult, r, targetString, assetid, ctx);
                        } else if (vpoolTarget.contains(targetString)) {
                        	if(shrinkVpoolCalled){
                        		task.updateStatus(JobStatusEnum.EXECUTING, 
                                        "Shrink vpool called which will clear all, no need to call shrink vcluster");
                        		continue;
                               
                        	}
                            removeVcluster(task, jsonResult, r, targetString, assetid, ctx);
                        } else if (vclusterTarget.contains(targetString)) {
                        	if(shrinkVpoolCalled){
                        		task.updateStatus(JobStatusEnum.EXECUTING, 
                                        "Shrink vpool called which will clear all, no need to call shrink vcluster");
                        		continue;
                               
                        	}
                            removeVcluster(task, jsonResult, r, targetString, assetid, ctx);
                        }  else {
                            if(StateServer.getInstance().isIaasProvisionedVM(targetString,StateServer.SOURCE.DEFAULT)){
                                ctx.changeJobData(JobStatusEnum.EXECUTING,"Start to delete vm by calling via iaas api, as it is iaas provisioned vm");
                                deleteCompute(task, jsonResult, jsonInput, r, targetString, notifyNonPaasTenants, ctx, assetid);
                            }else{
                                ctx.changeJobData(JobStatusEnum.EXECUTING,"Start to delete vm by calling via c3 api, as it is not iaas provisioned vm");
                                deleteC3Compute(task, jsonResult, jsonInput, targetString,regionInfo,ctx, notifyNonPaasTenants, assetid);
                                c3vms.add(targetString);
                                LOG.DEBUG(this, "Find a c3 vm " + targetString);
                            }
                        } 
                    } catch(Exception ex) {
                    	if (raptorTarget.contains(targetString)) {
                    		LOG.ERROR(this, ex, "Replace vm failed. "+ex.getMessage());
                            jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                            task.setEndTime(new Date());
                            task.setAction(FaultReport.FAULT.STRATUSERROR.toString());
                            task.updateStatus(JobStatusEnum.ERROR, "Replace vm failed. "+ex.getMessage());
                            task.setResult(jsonResult);
                            ctx.changeJobData(JobStatusEnum.ERROR, ex, "Replace vm failed. "+ex.getMessage());
                            ctx.setResult(jsonResult);
                            return false;
                    		
                    	}else{
	                        LOG.ERROR(this, ex, "Flexdown failed");
	                        jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
	                        task.setEndTime(new Date());
	                        task.setAction(FaultReport.FAULT.STRATUSERROR.toString());
	                        task.updateStatus(JobStatusEnum.ERROR, "Flexdown failed");
	                        task.setResult(jsonResult);
	                        ctx.changeJobData(JobStatusEnum.ERROR, ex, "Flexdown failed");
	                        ctx.setResult(jsonResult);
	                        return false;
                    	}
                    }                    
                }
            } catch(Exception ex) {
                ctx.changeJobData(JobStatusEnum.EXECUTING, ex, "Exception occured during flexdown");
            }           
            jsonResult.put(JobConstants.C3VM, StringUtils.join(c3vms,","));
            ctx.setResult(jsonResult);
                     
            return true;
        } finally {
            rt.stop();
        }
    }
    
    /*private void buildFlexdownMap(List<String> targetList, String raptorTarget, 
            HashMap<String, FlexdownMap> raptorAppsMap) throws Exception{
        StateServerApp stateApp = StateServer.getInstance().getStateServerApp();
        Iterator<String> it = targetList.iterator();
        while (it.hasNext()) {
            String targetString = it.next();
            if (raptorTarget.contains(targetString)) {
                targetString = URLDecoder.decode(targetString, "UTF-8");
                EntityResult result = stateApp.serviceInstance(targetString); 
                Entity instance = result.getSingle();
                String appService = instance.get(StateConstants.APPSERVICE_ID);
                String fqdn=instance.get(StateConstants.FQDN);
                Entity appsvc = StateSearch.getAppServiceDetails(appService);               
                FlexdownMap fmap = raptorAppsMap.get(appsvc.get(StateConstants.ODB_ID));
                if (fmap == null) {
                    fmap = new FlexdownMap();
                    fmap.target = result.getSingle().get(StateConstants.ODB_ID);
                    fmap.fqdn =fqdn;
                } else {
                   fmap.target += ","+result.getSingle().get(StateConstants.ODB_ID);
                   fmap.fqdn += fqdn;
                   fmap.done= false;
                }
                raptorAppsMap.put(appsvc.get(StateConstants.ODB_ID), fmap);
            }
        }
    }*/
    
    private boolean removeVcluster(TaskStatusData taskStatus, JSONObject jsonResult,
             PaasResponse r, String targetComputehost, String assetId, JobContext context) throws Exception{
        EntityResult result = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(), "vm:"+targetComputehost, 1, false);
        if (result.getTotalNum() != 1) {
            return false;
        }
        Entity vm = result.getSingle();
        StateServer.getInstance().vclusterInfo(vm, StateServer.SOURCE.DEFAULT);
        if (!(vm.contains(JobConstants.VCLUSTER_LABEL)) || 
            !(vm.contains(JobConstants.VCLUSTER_ENVIRONMENT))) {
            String vpoolClusterMsg = "Could not find vcluster name or environment for delete vcluster API call";
            taskStatus.setEndTime(new Date());
            taskStatus.setAction(FaultReport.FAULT.STRATUSMODEL.toString());
            taskStatus.updateStatus(JobStatusEnum.ERROR, vpoolClusterMsg);
            return false;
        }
        
        boolean status = false;
        //confirmed with iaas team, shrunk vcluster will also cover the situation when only 1 node left, so needn't care about the cluster size
        status = IaasManager.getInstance().vclusterShrink(r, targetComputehost, vm.get(JobConstants.VCLUSTER_LABEL),
                vm.get(JobConstants.VCLUSTER_ENVIRONMENT), targetComputehost, true);
        
        if (!status) {
            String vpoolClusterMsg = "Failure delete vcluster on vm:" + targetComputehost+":"+r.getStatus().getMessage();
            LOG.ERROR(this, vpoolClusterMsg);
            jsonResult.put(JobConstants.REASON, FaultReport.FAULT.IAAS.toString());
            taskStatus.setEndTime(new Date());
            taskStatus.setAction(FaultReport.FAULT.IAAS.toString());
            taskStatus.updateStatus(JobStatusEnum.ERROR, vpoolClusterMsg);
        } else {
            jsonResult.put(JobConstants.FLEXDOWN_JOBID, r.getId());
            taskStatus.setResult(jsonResult);
            taskStatus.updateStatus(JobStatusEnum.EXECUTING,
                 "Delete vCluster. IAAS Job "+r.getId());
            MessagingManager.getInstance().send(MessagingManager.CATEGORY.remediate, MessagingManager.TYPE.SERVER,assetId
                    , "VM "+targetComputehost+" has been deleted by "+r.getId(), context.getJobStateData().getOwner());
        }
        return status;
    }

    private void deleteC3Compute(TaskStatusData taskStatus, JSONObject jsonResult,
                                 JSONObject jsonInput, String targetComputeip, NovaRegionInfoExtention novaRegionInfoExtention, JobContext context, boolean notifyNonPaasTenants, String assetId) throws Exception {
        if(novaRegionInfoExtention==null){
            String ignoreDeleteVMMsg = "Ignore to delete VM "+targetComputeip+" because the regioninfo of hv cannot be found";
            LOG.ERROR(this,ignoreDeleteVMMsg);
            jsonResult.put(JobConstants.REASON, ignoreDeleteVMMsg);
            taskStatus.setEndTime(new Date());
            taskStatus.setAction("nova force delete");
            taskStatus.updateStatus(JobStatusEnum.EXECUTING, ignoreDeleteVMMsg);
            taskStatus.setResult(jsonResult);
            return;
        }

        if(StateServer.getInstance().hasLbMembers(targetComputeip)){
            String ignoreDeleteVMMsg = "Ignore to delete VM "+targetComputeip+" because it is not a Iaas provisioned VM and is linked to LB";
            LOG.ERROR(this,ignoreDeleteVMMsg);
            jsonResult.put(JobConstants.REASON, ignoreDeleteVMMsg);
            taskStatus.setEndTime(new Date());
            taskStatus.setAction("nova force delete");
            taskStatus.updateStatus(JobStatusEnum.EXECUTING, ignoreDeleteVMMsg);
            taskStatus.setResult(jsonResult);
        }else{
            String uuid = "";
            if(Validator.isFQDN(targetComputeip)){
                 uuid = StateServer.getInstance().getVmUuidByFqdn(targetComputeip);
            }else if(Validator.isIPAddress(targetComputeip)){
                 uuid = StateServer.getInstance().getVmUuidByIp(targetComputeip,StateServer.SOURCE.DEFAULT);
            }

            String errorDeleteVMMsg="";
            if(StringUtils.isNotBlank(uuid)){
                int code = novaRegionInfoExtention.getNovaShowExist(uuid, novaRegionInfoExtention.getToken());
                
                if (code == 404) {
                    String ignoreDeleteVMMsg = "Ignore to delete VM " + targetComputeip
                            + " because the nova show 404 for the vm";
                    LOG.INFO(this, ignoreDeleteVMMsg);
                    jsonResult.put(JobConstants.REASON, ignoreDeleteVMMsg);
                    taskStatus.setEndTime(new Date());
                    taskStatus.setAction("nova force delete");
                    taskStatus.updateStatus(JobStatusEnum.EXECUTING, ignoreDeleteVMMsg);
                    taskStatus.setResult(jsonResult);
                    return;
                }
                String resetErrorResult = novaRegionInfoExtention.novaResetVMState(uuid,"error",novaRegionInfoExtention.getToken());
                if(StringUtils.isEmpty(resetErrorResult)){
                    String deleteResult = novaRegionInfoExtention.novaForceDeleteVM(uuid,novaRegionInfoExtention.getToken());
                    if(StringUtils.isBlank(deleteResult)){
                        String deleteSucceed = "VM "+targetComputeip+" has been force deleted";
                        //vm have been deleted
                        String succeedDeleteVMMsg = "Succeed to delete VM "+targetComputeip+", :"+deleteResult;
                        LOG.INFO(this,succeedDeleteVMMsg);
                        taskStatus.setEndTime(new Date());
                        taskStatus.setAction("nova force delete");
                        taskStatus.updateStatus(JobStatusEnum.EXECUTING, succeedDeleteVMMsg);
                        taskStatus.setResult(jsonResult);
                        if (jsonInput.containsKey(JobConstants.COMPUTETYPE) &&
                                StateConstants.COMPUTETYPE_OPENSTRATUS.equalsIgnoreCase(jsonInput.getString(StateConstants.COMPUTETYPE)) && notifyNonPaasTenants) {
                            EntityResult result = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(), "vm:"+targetComputeip, 1, false);
                            if (result != null && result.getTotalNum() == 1) {
                                Entity vm = result.getSingle();
                                String email = vm.get(StateConstants.REQUESTER_EMAIL);
                                if (StringUtils.isNotBlank(email)) {
                                    taskStatus.updateStatus(JobStatusEnum.EXECUTING, "Email notification about vm deletion sent to: " + email);
                                    EmailNotifyUtil.sendEmail(email, null, null, vm, context.getJobId().toString(),
                                            null, null, deleteSucceed, PaasContext.getProperty("ctx.mail.notify.c3delete.template"));
                                }
                                MessagingManager.getInstance().send(MessagingManager.CATEGORY.remediate, MessagingManager.TYPE.SERVER,assetId
                                        , "VM "+vm.get(JobConstants.FQDN)+" has been deleted.", context.getJobStateData().getOwner());
                            }
                        }
                    }else{
                        errorDeleteVMMsg = "Error to delete VM "+targetComputeip+", :"+deleteResult;
                    }
                }else{
                    errorDeleteVMMsg = "Error to delete VM "+targetComputeip+", :"+resetErrorResult;
                }
                if(StringUtils.isNotEmpty(errorDeleteVMMsg)){
                    LOG.ERROR(this,errorDeleteVMMsg);
                    jsonResult.put(JobConstants.REASON, errorDeleteVMMsg);
                    taskStatus.setEndTime(new Date());
                    taskStatus.setAction("nova force delete");
                    taskStatus.updateStatus(JobStatusEnum.EXECUTING, errorDeleteVMMsg);
                    taskStatus.setResult(jsonResult);
                }

            }else{
                String ignoreDeleteVMMsg = "Ignore to delete VM "+targetComputeip+" because cannot find its uuid";
                LOG.ERROR(this,ignoreDeleteVMMsg);
                jsonResult.put(JobConstants.REASON, ignoreDeleteVMMsg);
                taskStatus.setEndTime(new Date());
                taskStatus.setAction("nova force delete");
                taskStatus.updateStatus(JobStatusEnum.EXECUTING, ignoreDeleteVMMsg);
                taskStatus.setResult(jsonResult);
            }
        }
    }

    private void deleteCompute(TaskStatusData taskStatus, JSONObject jsonResult, 
            JSONObject jsonInput, PaasResponse r, String targetComputeip, boolean notifyNonPaasTenants, JobContext context, String assetId) throws Exception{
        if (!IaasManager.getInstance().deleteCompute(r, targetComputeip, targetComputeip, true)) {
            String deleteComputeMsg = "Failure Deletecompute on vm:" + 
                        targetComputeip+":"+r.getStatus().getMessage();
            FaultMap fmap = IaasFaults.find(r.getStatus().getMessageCode());
            FaultReport.FAULT fault = FaultReport.FAULT.IAAS;
            if (fmap != null) {
                fault = fmap.getFault();
            }
            LOG.ERROR(this, deleteComputeMsg);
            jsonResult.put(JobConstants.REASON, fault.toString());
            taskStatus.setEndTime(new Date());
            taskStatus.setAction(fault.toString());
            taskStatus.updateStatus(JobStatusEnum.ERROR, deleteComputeMsg);
        } else {
            jsonResult.put(JobConstants.FLEXDOWN_JOBID, r.getId());
            taskStatus.setResult(jsonResult);
            taskStatus.updateStatus(JobStatusEnum.EXECUTING,
                 "Deleting Compute. IAAS Job "+r.getId());
            if (jsonInput.containsKey(JobConstants.COMPUTETYPE) && 
                    StateConstants.COMPUTETYPE_OPENSTRATUS.equalsIgnoreCase(jsonInput.getString(StateConstants.COMPUTETYPE)) && notifyNonPaasTenants) {
                EntityResult result = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(), "vm:"+targetComputeip, 1, false);
                if (result != null && result.getTotalNum() == 1) {
                    Entity vm = result.getSingle();
                    String email = vm.get(StateConstants.REQUESTER_EMAIL);
                    if (StringUtils.isNotBlank(email)) {
                        taskStatus.updateStatus(JobStatusEnum.EXECUTING, "Email notification about vm deletion sent to: " + email);
                        EmailNotifyUtil.sendEmail(email, null, null, vm, r.getId(), 
                                null, null, "VM Deletion in progress", PaasContext.getProperty("ctx.mail.notify.c3delete.template"));
                    }
                    MessagingManager.getInstance().send(MessagingManager.CATEGORY.remediate, MessagingManager.TYPE.SERVER,assetId
                            , "VM "+targetComputeip+" has been deleted by "+r.getId(), context.getJobStateData().getOwner());
                }
            }
        }
    }
    
    /*private void raptorFlexdown(TaskStatusData taskStatus, JSONObject jsonResult, 
            PaasResponse r, String target, HashMap<String, FlexdownMap> raptorAppsMap) throws Exception{
        target = URLDecoder.decode(target, "UTF-8");
        JSONObject result = (JSONObject)taskStatus.getResult();
        String appService = result.getString(JobConstants.APP_SERVICE);
        String envi = result.getString(JobConstants.ENVIRONMENT_ID);         
        
        Entity appsvc = StateSearch.getAppServiceDetails(appService);
        String appLbl = appsvc.get(StateConstants.LABEL);
        if (!(raptorAppsMap.get(appsvc.get(StateConstants.ODB_ID)).done)) {
            if (!PaasManager.getInstance().flexdown(r, envi, appLbl, appService, raptorAppsMap.get(appsvc.get(StateConstants.ODB_ID)).fqdn)) {
                String flexdownMsg = "Failure Flexing Down: "+r.getStatus().getMessage();
                LOG.ERROR(this, flexdownMsg);
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.PAAS.toString());
                taskStatus.setEndTime(new Date());
                taskStatus.setResult(jsonResult);
                taskStatus.setAction(FaultReport.FAULT.PAAS.toString());
                taskStatus.updateStatus(JobStatusEnum.ERROR, flexdownMsg);
            } else {
                   FlexdownMap fmap = raptorAppsMap.get(appsvc.get(StateConstants.ODB_ID));
                   fmap.done = true;
                   raptorAppsMap.put(appsvc.get(StateConstants.ODB_ID), fmap);
                   jsonResult.put(JobConstants.FLEXDOWN_JOBID, r.getId());
                   taskStatus.setResult(jsonResult);
                   taskStatus.updateStatus(JobStatusEnum.EXECUTING,
                        "Flexing down server.PAAS Job "+PaasManager.getInstance().getPaasJobUrl(r.getId()));
            }  
        } else {
            taskStatus.updateStatus(JobStatusEnum.COMPLETED,
                    "Flexdown initiated for parent task");
       }
    }*/
    
    private class FlexdownMap {
        String target;
        String fqdn;
        boolean done = false;
     }
}
