package com.ebay.cloud.reparo.jobs.tasks;

import java.net.URLDecoder;
import java.util.Date;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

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
import com.ebay.cloud.reparo.iaas.IaasManager;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.irc.IRCManager;
import com.ebay.cloud.reparo.irc.IRCUtil;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.JobUtil;
import com.ebay.cloud.reparo.paas.PaasManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStateData;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.TaskStatusData;
import com.ebay.cloud.reparo.stateserver.PaginationUtil;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServerApp;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.EmailClient;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.PropertyExpander;
import com.google.common.base.Joiner;


public class PrepFaultyAssetMigrateTask {

    public static final int TIMEOUT = PaasContext.getIntProperty("migrateasset.prep.timeout", 120) * 60;
    private static final RollingTimer Task = RollingTimer.getTimer(
        "JobsManager.PrepFaultyESXMigrate", "PAAS PREP_MIGRATE_ASSET");

    public static Entity describe() {
        return DescribeUtils.describeStage("PrepFaultyESXMigrateTask",
            Entity.PAAS_SERVICE,
            "For targets with VPOOL, this step converts vpool with single node server to vcluster");
    }

    public boolean execute(JobContext ctx) throws Exception {
        RollingTimer rt = Task.copy();
        try {
            rt.start();
            final JobStateData jobStateData = ctx.getJobStateData();
            final JSONObject jsonResult = ctx.getJsonResult();
            final JSONObject jsonInput = ctx.getJsonInput();
            
            jsonResult.put(JobConstants.VALIDATE_MIGRATE_PREP_TIME, TIMEOUT);
            jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_PREP);
            jsonResult.put(JobConstants.ACTIVATE_TIME, (new Date()).getTime() / 1000);
            final String raptorTarget = jsonResult.getString(JobConstants.RAPTOR_TARGETS);
            final String v3Target = jsonResult.getString(JobConstants.V3_TARGETS);
            final String unsupportedV3Target = jsonResult.getString(JobConstants.UNSUPPORTED_V3_TARGETS);
            String vpoolTarget = jsonResult.getString(JobConstants.VPOOL_TARGETS);
            

            try {
                List<String> targetList = JobUtil.buildTargetIds(jobStateData);
                PaasResponse r = new PaasResponse("migratePrep", null, null, null, null);
                Iterator<String> it = targetList.iterator();
                while (it.hasNext()) {
                    String targetString = it.next();
                    TaskStatusData task = jobStateData.getTaskStatus(targetString);
                    try {
                        if (vpoolTarget.contains(targetString)) {
                            if (!vpoolShrink(task, ctx, jsonResult, jsonInput, r, targetString, false))
                                return false;
                        }else if (raptorTarget.contains(targetString)) {
                        	
                        	//for raptor target except calling replacevm we need continue to call shink/remove vpool/vcluster ourself as paas can't make sure they can be removed successfully on time 
                        	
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
                        	
                            //make following check first to prevent fail the job if no vpool info found in vpoolShrink function, we need continue try with vcluster shrink later
                            EntityResult vmEntity = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(), "vm:"+target, 1, true);                            
                            Entity vm = vmEntity.getSingle();
                            StateServer.getInstance().vpoolInfo(vm, StateServer.SOURCE.DEFAULT);
                            if (!(vm.contains(JobConstants.VPOOL_LABEL)) && 
                                !(vm.contains(JobConstants.VPOOL_ENVIRONMENT))) {
                                String vpoolShrinkMsg = "Could not find vpool name and environment for vpoolshrink API call, continue try with vclustershrink.";
                                //should continue try with vcluster shrink                                
                                task.updateStatus(JobStatusEnum.EXECUTING, vpoolShrinkMsg);
                                continue;
                            }
                            
                            
                        	if (!vpoolShrink(task, ctx, jsonResult, jsonInput, r, target, true))
                                return false;
                        	
                        } else if (v3Target.contains(targetString) || unsupportedV3Target.contains(targetString)) {
                        	
                        	//make following check first to prevent fail the job if no vpool info found in vpoolShrink function, we need continue try with vcluster shrink later
                            EntityResult vmEntity = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(), "vm:"+targetString, 1, true);                            
                            Entity vm = vmEntity.getSingle();
                            StateServer.getInstance().vpoolInfo(vm, StateServer.SOURCE.DEFAULT);
                            if (!(vm.contains(JobConstants.VPOOL_LABEL)) && 
                                !(vm.contains(JobConstants.VPOOL_ENVIRONMENT))) {
                                String vpoolShrinkMsg = "Could not find vpool name and environment for vpoolshrink API call, continue try with vclustershrink.";
                                //should continue try with vcluster shrink                                
                                task.updateStatus(JobStatusEnum.EXECUTING, vpoolShrinkMsg);
                                continue;
                            }
                            
                            
                        	if (!vpoolShrink(task, ctx, jsonResult, jsonInput, r, targetString, true))
                                return false;
                        	
                        }

                    } catch(Exception ex) {
                        LOG.ERROR(this, ex, "MigratePrepTask Exception occured");
                        jsonResult.put(JobConstants.REASON, FaultReport.FAULT.IAAS.toString());
                        task.setEndTime(new Date());
                        task.setAction(FaultReport.FAULT.IAAS.toString());
                        task.updateStatus(JobStatusEnum.ERROR, "MigratePrepTask Exception occured");
                        task.setResult(jsonResult);
                    }                    
                }
            } catch(Exception ex) {
                ctx.changeJobData(JobStatusEnum.EXECUTING, ex, 
                    "Exception occured during vpool deletion");
            }           
            ctx.setResult(jsonResult);
            ctx.changeJobData(JobStatusEnum.EXECUTING, "Vpool deletion initiated");            
            return true;
        } finally {
            rt.stop();
        }
    }
    
    private boolean vpoolShrink(TaskStatusData taskStatus, JobContext ctx, JSONObject jsonResult,
            JSONObject jsonInput, PaasResponse r, String targetComputehost, boolean isRaptor) throws Exception{
        LOG.DEBUG(this, "targetComputefqdn:"+targetComputehost);
        boolean status = false;
        EntityResult result = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(), "vm:"+targetComputehost, 1, true);
        if (result.getTotalNum() != 1) {
            return false;
        }
        Entity vm = result.getSingle();
        StateServer.getInstance().vpoolInfo(vm, StateServer.SOURCE.DEFAULT);
        if (!(vm.contains(JobConstants.VPOOL_LABEL)) || 
            !(vm.contains(JobConstants.VPOOL_ENVIRONMENT))) {
            String vpoolShrinkMsg = "Could not find vpool name or environment for vpoolshrink API call";
            taskStatus.setEndTime(new Date());
            taskStatus.setAction(FaultReport.FAULT.STRATUSMODEL.toString());
            taskStatus.updateStatus(JobStatusEnum.ERROR, vpoolShrinkMsg);
            ctx.changeJobData(JobStatusEnum.ERROR, vpoolShrinkMsg);
            ctx.setResult(jsonResult);
            return false;
        }

        //checked with paas team, if a vm is linked to a non cloudmgr owned vpool, cannot call iaas api to shrink,
        // need to find another way.
        if(!(vm.contains(JobConstants.VPOOL_RESOURCEOWNER))||
                !StringUtils.equalsIgnoreCase(vm.get(JobConstants.VPOOL_RESOURCEOWNER),"CloudMgr")){
            String vpoolShrinkMsg="Could not shrink vpool via cmiaas api, as it is not a iaas managed pool";
            taskStatus.setEndTime(new Date());
            taskStatus.setAction(FaultReport.FAULT.STRATUSMODEL.toString());
            taskStatus.updateStatus(JobStatusEnum.ERROR, vpoolShrinkMsg);
            ctx.changeJobData(JobStatusEnum.ERROR, vpoolShrinkMsg);
            ctx.setResult(jsonResult);
            return false;
        }
        boolean shrinkvpool = false;
        if ((vm.contains(JobConstants.VPOOL_SIZE)) && (Integer.parseInt(vm.get(JobConstants.VPOOL_SIZE)) > 1)) {
            status = IaasManager.getInstance().vpoolShrink(r, targetComputehost, vm.get(JobConstants.VPOOL_LABEL),
                    vm.get(JobConstants.VPOOL_ENVIRONMENT), targetComputehost); 
            shrinkvpool = true;
        } else {
        	//as a new agreement with paas team, for raptor target we don't call remove vpool here immediately after replacevm called, as paas replacevm flexup depends on vpool info.
        	//will fail this job currently, should rerun pass next day if replacevm complete successfully.
        //update Jul 26, 2018, we don't need to call replacevm anymore even if this is the last vm in pool. PAAS will handle such case.
        	if(isRaptor){
        	    status = IaasManager.getInstance().vpoolShrink(r, targetComputehost, vm.get(JobConstants.VPOOL_LABEL),
                        vm.get(JobConstants.VPOOL_ENVIRONMENT), targetComputehost); 
            shrinkvpool = true;
        	}else{
        		status = IaasManager.getInstance().removeVpool(r, targetComputehost, vm.get(JobConstants.VPOOL_LABEL),
        		vm.get(JobConstants.VPOOL_ENVIRONMENT), targetComputehost);                	
        	}
        }
        
        if (!status) {
            String vpoolShrinkMsg = "Failure vpool shrink on vm:" + targetComputehost+":"+(r.getStatus().getErrorMessage()!=null?r.getStatus().getErrorMessage():r.getStatus().getMessage());
            LOG.ERROR(this, vpoolShrinkMsg);
            jsonResult.put(JobConstants.REASON, FaultReport.FAULT.IAAS.toString());
            taskStatus.setEndTime(new Date());
            taskStatus.setAction(FaultReport.FAULT.IAAS.toString());
            taskStatus.updateStatus(JobStatusEnum.ERROR, vpoolShrinkMsg);
            ctx.changeJobData(JobStatusEnum.ERROR, vpoolShrinkMsg);
            ctx.setResult(jsonResult);
            return false;
        } else {
            jsonResult.put(JobConstants.PREP_JOBID, r.getId());
            taskStatus.setResult(jsonResult);
            if (shrinkvpool){
            	JSONObject taskResult = (JSONObject) taskStatus.getResult();
                taskResult.put(JobConstants.SHINKVPOOL_CALLED, true);
                taskStatus.setResult(taskResult);
            }
            taskStatus.updateStatus(JobStatusEnum.SUBMITTED,
                 "Vpool Shrink. IAAS Job "+r.getId());
            return true;
        }
    }
}
