package com.ebay.cloud.reparo.jobs.tasks;

import java.util.*;

import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.Assets;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.cache.CacheManager;
import com.ebay.cloud.reparo.claw.CLAWManager;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.JobUtil;
import com.ebay.cloud.reparo.lcm.LifeCycleManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStateData;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.TaskStatusData;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

public class MigrateAssetInitialTask {

    private static final RollingTimer Task = RollingTimer.getTimer(
        "JobsManager.MigrateAssetInitialTask", "Remediation MIGRATE_ASSET_INITIAL");
    public static Entity describe() {
        return DescribeUtils.describeStage("MigrateAssetInitialTask",
            Entity.JOB_SERVICE,
            "Prepare tasks for each VM being migrated based on the job targets. First the asset is retrieved from CMS followed by the node server. " +
            "Next, if the asset has VMs, then a list of raptor and v3 apps is determined and the initial setup is performed on each of them.");
    }
    
    public final boolean execute(JobContext ctx) throws Exception {
        RollingTimer rt = Task.copy();
        try {
            LOG.DEBUG(this, "MigrateAssetInitialTask: MigrateAssetInitialTask::execute() begin");
            rt.start();

            final JobStateData jobStateData = ctx.getJobStateData();
            final JSONObject jsonInput = ctx.getJsonInput();
            final JSONObject jsonResult = ctx.getJsonResult();
            jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_INITIAL);
            jsonResult.put(JobConstants.ID, jsonInput.getString(JobConstants.ID));
            jsonResult.put(JobConstants.NAME, jsonInput.getString(JobConstants.NAME));
           
            final String targets = jsonInput.getString(JobConstants.TARGETS);

            // Setup a task for each target specified
            int num = setupTasks(jobStateData, jsonInput, jsonResult, targets, ctx);
            if(num==-100){
            	ctx.changeJobData(JobStatusEnum.EXECUTING, "Failed the job as vm decommision is not allowed now per moratorium policies with config setting.");
            	jsonResult.put(JobConstants.REASON, "Failed the job as vm decommision is not allowed now per moratorium policies with config setting.");
            	ctx.setResult(jsonResult);
                return false;
            } else if(num == -200) {
                ctx.changeJobData(JobStatusEnum.EXECUTING, "Failed the job as CMS may have issue.");
                jsonResult.put(JobConstants.REASON, "Failed the job as CMS may have issue.");
                ctx.setResult(jsonResult);
                return false;
            }
            jsonResult.put(JobConstants.TARGETS, targets);
            

            jobStateData.setAction(JobUtil.getJobName(ctx.getJobId().toString()));
            ctx.setResult(jsonResult);
            ctx.changeJobData(JobStatusEnum.SUBMITTED, "Validated " + 
                (num == 1 ? " target " + targets : Integer.toString(num) + " targets"));

            LOG.DEBUG(this, "MigrateAssetInitialTask: MigrateAssetInitialTask::execute() leave");
            return true;
        } finally {
            LOG.DEBUG(this, "MigrateAssetInitialTask: MigrateAssetInitialTask::execute() finally");
            rt.stop();
        }
    }

    private int setupTasks(JobStateData jobStateData, JSONObject jsonInput,
        JSONObject jsonResult, final String targets, JobContext ctx) throws Exception {
        LOG.DEBUG(this, "MigrateAssetInitialTask MigrateAssInitalTask::setupTask() begin");
        final String user = jsonInput.getString(JobConstants.SECURITY_USER_ID);
        final String rackid = jsonInput.getString(JobConstants.PARENT);
        final String assetid = jsonInput.getString(JobConstants.ID);
        
        if (StringUtils.isBlank(targets)) {
            LOG.DEBUG(this, "No targets specified for job");
            return 0;
        }

        int count = 0;
        try{
        	LifeCycleManager.getInstance().setJobHistoryState(assetid, "OffBoard", JobStatusEnum.EXECUTING.toString(), ctx.getJobStateData().getOwner());
        }catch(Exception ingore){}
        EntityResult result = StateServer.getInstance().asset(rackid, 
            assetid, StateServer.SOURCE.DEFAULT);
        Entity asset = result.getSingle();
        
        ArrayList<String> v3apps = new ArrayList<String>();
        ArrayList<String> unsupportedv3apps = new ArrayList<String>();
        ArrayList<String> raptorapps = new ArrayList<String>();
        ArrayList<String> vpoolapps = new ArrayList<String>();
        ArrayList<String> vclusterapps = new ArrayList<String>();
        ArrayList<String> unknownapps = new ArrayList<String>();
        ArrayList<String> targetStrings = new ArrayList<String>();
        Map<String,String> targetIdFqndMap = new HashMap<String,String>();

        if (asset != null) {
        	Assets.assetExtensions(IndexManager.getInstance().getMaster(), asset);
            LOG.DEBUG(this, "MigrateAssetInitialTask::setTasks() s"+asset.getName());
            EntityResult noderesult = StateServer.getInstance().nodeServerLogicalOnAsset(asset.getName(), StateServer.SOURCE.DEFAULT);
            Entity nodeServer = noderesult.getSingle();
            if (nodeServer != null) {
                if (StateServerUtil.hasVMs(asset)) {
                	try{
                		Object value = CacheManager.getInstance().get("offboard.vm.decomm.disable");
                		if (value!=null){
                			Boolean disable = Boolean.parseBoolean((String)value);
		                	if(disable){
		                		return -100;
		                	}
                		}
                	}catch(Exception ignore){}
                	
                    List<Entity> virtualMachines = StateServer.getInstance().virtualMachinesOnServer(nodeServer.getName(), StateServer.SOURCE.DEFAULT).getResult();
                    if (virtualMachines != null && virtualMachines.size() > 0) {
                        for (Entity vm : virtualMachines) {
                            Assets.fqdnExtensions(IndexManager.getInstance().getMaster(), vm);
                            if (StringUtils.isNotEmpty(vm.get(StateConstants.INSTANCE_ID)) && StateConstants.RESOURCE_OWNER_PaaS.equalsIgnoreCase(vm.get(StateConstants.RESOURCE_OWNER))) {
                                
                                raptorapps.add(vm.get(StateConstants.INSTANCE_ID));
                                targetStrings.add(vm.get(StateConstants.INSTANCE_ID));
                                targetIdFqndMap.put(vm.get(StateConstants.INSTANCE_ID),vm.get(StateConstants.FQDN));
                                
                            } else if (StringUtils.isNotEmpty(vm.get(StateConstants.INSTANCE_ID)) && "Production".equalsIgnoreCase(asset.get(StateConstants.CLASS_OF_SERVICE)) && 
                                    StringUtils.isNotEmpty(vm.get(StateConstants.NUGGET)) && 
                                    StateConstants.MANAGEDBY_CLAW.equalsIgnoreCase(vm.get(StateConstants.MANAGEDBY)) && 
                                CLAWManager.getInstance().hasNugget(vm.get(StateConstants.NUGGET))) {
                                
                                v3apps.add(vm.get(StateConstants.IPADDRESS));
                                targetStrings.add(vm.get(StateConstants.IPADDRESS));
                                targetIdFqndMap.put(vm.get(StateConstants.IPADDRESS),vm.get(StateConstants.FQDN));
                                
                            } else if (StringUtils.isNotEmpty(vm.get(StateConstants.INSTANCE_ID)) && StateConstants.MANAGEDBY_CLAW.equalsIgnoreCase(vm.get(StateConstants.MANAGEDBY)) &&
                                    !CLAWManager.getInstance().hasNugget(vm.get(StateConstants.NUGGET))) {
                                
                                unsupportedv3apps.add(vm.get(StateConstants.IPADDRESS));
                                targetStrings.add(vm.get(StateConstants.IPADDRESS));
                                targetIdFqndMap.put(vm.get(StateConstants.IPADDRESS),vm.get(StateConstants.FQDN));
                                
                            } else if (StateServer.getInstance().vpoolInfo(vm, 
                                StateServer.SOURCE.DEFAULT)) {
                                
                                vpoolapps.add(vm.get(StateConstants.FQDN));
                                targetStrings.add(vm.get(StateConstants.FQDN));
                                targetIdFqndMap.put(vm.get(StateConstants.FQDN),vm.get(StateConstants.FQDN));
                                
                            } else if (StateServer.getInstance().vclusterInfo(vm,
                                StateServer.SOURCE.DEFAULT)) {
                                
                                vclusterapps.add(vm.get(StateConstants.FQDN));
                                targetStrings.add(vm.get(StateConstants.FQDN));
                                targetIdFqndMap.put(vm.get(StateConstants.FQDN),vm.get(StateConstants.FQDN));
                                
                            } else {
                                
                                unknownapps.add(vm.get(StateConstants.FQDN));
                                targetStrings.add(vm.get(StateConstants.FQDN));
                                targetIdFqndMap.put(vm.get(StateConstants.FQDN),vm.get(StateConstants.FQDN));
                                
                            } 
                            
                        }
                    } else if(virtualMachines == null){
                        return -200;
                    }
                } 
            }
        } 
        jsonResult.put(JobConstants.RAPTOR_TARGETS, StringUtils.join(raptorapps,","));
        jsonResult.put(JobConstants.V3_TARGETS, StringUtils.join(v3apps,","));
        jsonResult.put(JobConstants.UNSUPPORTED_V3_TARGETS, StringUtils.join(unsupportedv3apps,","));
        jsonResult.put(JobConstants.VPOOL_TARGETS, StringUtils.join(vpoolapps,","));
        jsonResult.put(JobConstants.VCLUSTER_TARGETS, StringUtils.join(vclusterapps,","));
        jsonResult.put(JobConstants.UNKNOWN_TARGETS, StringUtils.join(unknownapps,","));
        ctx.setResult(jsonResult);
        
        ctx.changeJobData(JobStatusEnum.SUBMITTED, 
            String.format("Performing action on Raptor Apps: {%s}; V3 Apps: {%s}; Unsupported V3 Apps : {%s} ; Vpool Apps: {%s}; Vcluster Apps: {%s}; Unknown Apps: {%s}"
            ,raptorapps.size(), v3apps.size(), unsupportedv3apps.size(), vpoolapps.size(), vclusterapps.size(), unknownapps.size()));
        if (targetStrings.size() > 0) {
            for (String target : targetStrings) {
                count++;

                JSONObject taskResult = new JSONObject();
                TaskStatusData taskStatus = jobStateData.getTaskStatus(target);
                if (taskStatus == null) {
                    taskStatus = jobStateData.addTaskStatus(target, "Remediation");
                    taskStatus.setTarget(targetIdFqndMap.get(target));
                    taskStatus.setStartTime(new Date());
                    taskStatus.setAction(JobConstants.STAGE_INITIAL);
                    taskStatus.setResult(taskResult);
                }

                taskStatus.updateStatus(JobStatusEnum.SUBMITTED, "Target initialized for task");
            } 
        }
        
        JSONObject detailsJSON = (JSONObject)jsonResult.get(JobConstants.DETAILS);
        if (detailsJSON == null) {
            detailsJSON = new JSONObject();
        }
        detailsJSON.put("totalTargets", count);
        detailsJSON.put("completedTargets", 0);
        detailsJSON.put("erroredTargets", 0);
        jsonResult.put(JobConstants.DETAILS, detailsJSON);

        LOG.DEBUG(this, "MigrateAssetInitialTask: MigrateAssetInitialTask::setupTask() leave");
        return count;
    }
}
