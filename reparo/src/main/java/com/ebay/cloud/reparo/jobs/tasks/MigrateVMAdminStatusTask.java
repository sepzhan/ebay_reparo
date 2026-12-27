package com.ebay.cloud.reparo.jobs.tasks;

import java.net.URLDecoder;
import java.util.Date;
import java.util.Iterator;
import java.util.List;

import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;
import org.jsoup.helper.Validate;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.JobUtil;
import com.ebay.cloud.reparo.lbms.LbmsManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStateData;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.TaskStatusData;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServerApp;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.stateserver.StateUpdate;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

public class MigrateVMAdminStatusTask {

    private static final RollingTimer Task = RollingTimer.getTimer(
        "JobsManager.MigrateVMAdminStatus", "AdminStatus change at vm");

    public static Entity describe() {
        return DescribeUtils.describeStage("MigrateVMAdminStatusTask", 
            Entity.CMS_SERVICE,
            "Reset the admin status (SACHECK, NORMAL, BRCHECK, CMCHECK, SMOKE, SUNSET, DEBUG, DECOMMED)" +
            " of the target.");
    }

    public boolean execute(JobContext ctx) throws Exception {

        RollingTimer rt = Task.copy();  
        try {
            rt.start();
            final JSONObject jsonResult = ctx.getJsonResult();
            final JobStateData jobStateData = ctx.getJobStateData();
            final JSONObject jsonInput = ctx.getJsonInput();
            
            final String raptorTarget = jsonResult.getString(JobConstants.RAPTOR_TARGETS);
            final String v3Target = jsonResult.getString(JobConstants.V3_TARGETS);
            final String unsupportedv3Targets = jsonResult.getString(JobConstants.UNSUPPORTED_V3_TARGETS);
            final boolean lbenable = jsonInput.getBoolean(JobConstants.LBENABLE);
            final String assetstatus = jsonInput.containsKey(JobConstants.ASSETSTATUS) 
                    ? jsonInput.getString(JobConstants.ASSETSTATUS) : null;
            ctx.changeJobData(JobStatusEnum.EXECUTING, "Changing Admin Status of VM's Initiated"); 
            jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_ADMINSTATUS);
            String adminStatus = "SACHECK";
            try {
                StateServerApp stateApp = StateServer.getInstance().getStateServerApp();
                List<String> targetList = JobUtil.buildTargetIds(jobStateData);
                PaasResponse r = new PaasResponse("vmAdminStatus", null, null, null, null);
                Iterator<String> it = targetList.iterator();
                while (it.hasNext()) {
                    String targetString = it.next();
                    String targetIP = targetString;
                    TaskStatusData task = jobStateData.getTaskStatus(targetString);
                    String oldAdminStatus = null;
                    try {
                        if (isInTarget(targetString, raptorTarget)) {
                            targetString = URLDecoder.decode(targetString,"UTF-8");
                            //if raptor, retrieve ip, disable in load balancer
                            EntityResult result = stateApp.serviceInstance(targetString); 
                            Validate.isTrue(result.getTotalNum() == 1, "Could not find the instance in CMS");
                            Entity instance = result.getSingle();
                            if (PaasContext.getBooleanProperty("cms.enable", false)) {
                                targetIP = instance.get(StateConstants.IP);
                            } else {
                                targetIP = instance.get("runsOn");
                                if (!StringUtils.isBlank(targetIP)) {
                                    int n = targetIP.lastIndexOf("/");
                                    if (n >= 0) {
                                        targetIP = targetIP.substring(n + 1);
                                    }
                                }
                            }

                            //If raptor, disable it on load balancer
                            String appServiceId = instance.get(StateConstants.APPSERVICE_ID);
                            String cos = instance.get(StateConstants.CLASS_OF_SERVICE);
                            
                            try {
                                stateApp.lbmsInfo(instance, false);
                                LbmsManager.getInstance().setLBStatus(r, instance, cos,
                                    ctx.getJobStateData().getOwner(), lbenable);
                            } catch(Exception ex) {
                                String status = "LB status change failed for "+ targetIP;
                                LOG.ERROR(this, ex, status);
                                task.updateStatus(JobStatusEnum.EXECUTING, 
                                        status);
                            }
                            
                            
                            oldAdminStatus = instance.get(StateConstants.ADMINSTATUS);
                            
                            
                            //change the asset status to decommed
                            try {
                                if (!StringUtils.isBlank(targetIP) && !"FLEXCHECK".equalsIgnoreCase(oldAdminStatus)) {
                                    StateUpdate.setAssetstatus(targetIP, assetstatus, 
                                            ctx.getJobStateData().getOwner(), "Changed app status to: " + assetstatus);
                                    task.updateStatus(JobStatusEnum.EXECUTING, 
                                            "Asset status " + StateServerUtil.ASSETSTATUS.decommed.toString() + " succeeded for " + targetString);
                                 }
                            } catch (Exception ex) {
                                String status = "Asset status change failed for "+ targetString;
                                LOG.ERROR(this, ex, status);
                                task.updateStatus(JobStatusEnum.EXECUTING, 
                                        status);
                            }
                            
                        } else if (isInTarget(targetString, v3Target) || isInTarget(targetString, unsupportedv3Targets)) {
                          //do nothing as it is already ip address
                        } else {
                            EntityResult result = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(), "vm:"+targetString.toLowerCase(), 1, false);
                            if (result == null || result.getTotalNum() == 0) {
                                task.setEndTime(new Date());
                                task.setAction(FaultReport.FAULT.CMS.toString());
                                task.setResult(jsonResult);
                                task.updateStatus(JobStatusEnum.ERROR, 
                                        "Could not find the FQDN in search index.");
                                continue;
                            }
                            Entity vm = result.getSingle();
                            targetIP = vm.get(StateConstants.IP); 
                                                                              
                        } 
                        
                        //Change the admin status
                        try {
                        	if(!"FLEXCHECK".equalsIgnoreCase(oldAdminStatus)){
	                            StateUpdate.setAdminstatus(targetIP, adminStatus,
	                                    ctx.getJobStateData().getOwner(), adminStatus + " manual change");  
	                            task.setResult(jsonResult);
	                            task.updateStatus(JobStatusEnum.EXECUTING, 
	                                "Admin status " + adminStatus + " succeeded for " + targetString);
                        	}
                        } catch (Exception ex) {
                            String status = "Admin status change failed for "+ targetString;
                            LOG.ERROR(this, ex, status);
                            jsonResult.put(JobConstants.REASON, FaultReport.FAULT.CMS.toString());
                            task.setEndTime(new Date());
                            task.setAction(FaultReport.FAULT.CMS.toString());
                            task.setResult(jsonResult);
                            task.updateStatus(JobStatusEnum.ERROR, 
                                    status);
                            continue;
                        }  
                    } catch(Exception ex) {
                        String status = "AdminStatus failed for "+ targetIP;
                        LOG.ERROR(this, ex, status);
                        jsonResult.put(JobConstants.REASON, FaultReport.FAULT.CMS.toString());
                        task.setEndTime(new Date());
                        task.setAction(FaultReport.FAULT.CMS.toString());
                        task.updateStatus(JobStatusEnum.ERROR, status);
                        task.setResult(jsonResult);
                        ctx.changeJobData(JobStatusEnum.ERROR, ex, status);
                        ctx.setResult(jsonResult);
                    }                    
                }
            } catch (Exception e) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                LOG.ERROR(this, e, "Admin status failure: " + ctx.getJobId().toString());
                ctx.changeJobData(JobStatusEnum.ERROR, e,
                    "Admin status change failure");
            } 
            ctx.setResult(jsonResult);            
            return true;
        } finally {
            rt.stop();
        }
    }
    
    private boolean isInTarget(String src, String target) {
    		return target.startsWith(src+",") || target.contains(","+src+",") || target.endsWith(","+src) || target.equals(src);
    }
}
