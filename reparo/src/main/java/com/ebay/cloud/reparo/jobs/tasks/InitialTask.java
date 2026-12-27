package com.ebay.cloud.reparo.jobs.tasks;

import java.lang.reflect.Type;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;

import com.ebay.cloud.reparo.snow.SnowClient;
import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.ConfigureTORJobData;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.JobUtil;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStateData;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.TaskStatusData;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

public class InitialTask {

    private static final RollingTimer Task = RollingTimer.getTimer(
        "JobsManager.InitialTask", "Remediation INITIAL");

    private static int MAX_TARGETS = PaasContext.getIntProperty("job.targets.max", 300);

    public static Entity describe() {
        return DescribeUtils.describeStage("InitialTask",
            Entity.JOB_SERVICE,
            "Setup the job targets and validate all inputs are initialized. For multi-target jobs, individual Tasks status blocks are initialized for each target.  For single-target jobs, a single job status is initialized.");
    }
    
    public final boolean execute(JobContext ctx) throws Exception {

        final JobStateData jobStateData = ctx.getJobStateData();
        final JSONObject jsonInput = ctx.getJsonInput();
        final JSONObject jsonResult = ctx.getJsonResult();

        RollingTimer rt = Task.copy();
        try {
            rt.start();

            jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_INITIAL);
            jsonResult.put(JobConstants.ID, jsonInput.getString(JobConstants.ID));
            jsonResult.put(JobConstants.NAME, jsonInput.getString(JobConstants.NAME));
            if (jsonInput.containsKey(JobConstants.ENABLE)) {
                jsonResult.put(JobConstants.ENABLE, jsonInput.getString(JobConstants.ENABLE));
            }
            if (jsonInput.containsKey(JobConstants.VM_TARGETS)) {
                jsonResult.put(JobConstants.VM_TARGETS, jsonInput.getString(JobConstants.VM_TARGETS));
            }
            if (jsonInput.containsKey(JobConstants.INSTANCE_ACTION)) {
                jsonResult.put(JobConstants.INSTANCE_ACTION, jsonInput.getString(JobConstants.INSTANCE_ACTION));
            }

            final String targets = jsonInput.getString(JobConstants.TARGETS);

            // Setup a task for each target specified
            if (!setupTasks(ctx, jobStateData, jsonInput, jsonResult, targets)) {
                return false;
            }
            jsonResult.put(JobConstants.TARGETS, targets);
            jobStateData.setAction(JobUtil.getJobName(ctx.getJobId().toString()));
            ctx.setResult(jsonResult);
            return true;
        } catch (Exception e) {
            jsonResult.put(JobConstants.REASON, 
                FaultReport.FAULT.STRATUSERROR.toString());
            ctx.setResult(jsonResult);
            LOG.ERROR(this, e, "Failure initializing targets: " + 
                ctx.getJobId().toString());
            ctx.changeJobData(JobStatusEnum.ERROR, e, "Failure initializing targets");
            return false;
        } finally {
            rt.stop();
        }
    }

    private boolean setupTasks(JobContext ctx, JobStateData jobStateData, 
        JSONObject jsonInput, JSONObject jsonResult, 
        final String targets) throws Exception {

    	JSONObject detailsJSON = (JSONObject)jsonResult.get(JobConstants.DETAILS);
        if (detailsJSON == null) {
            detailsJSON = new JSONObject();
        }
        
        if (StringUtils.isBlank(targets)) {
            LOG.DEBUG(this, "No targets specified for job");
            ctx.changeJobData(JobStatusEnum.SUBMITTED, "No targets specified for job");
            return true;
        }

        boolean expandTargets = (jsonInput.containsKey(JobConstants.EXPAND_TARGETS) && 
            jsonInput.getBoolean(JobConstants.EXPAND_TARGETS));

        boolean configureSwitches = jsonInput.containsKey(JobConstants.CONFIGURE_SWITCH) && 
        	jsonInput.getBoolean(JobConstants.CONFIGURE_SWITCH);
        
        int total = 0;
        for (String target : StringUtils.split(targets)) {
            if (expandTargets) {
                if (Validator.isRack(target)) {
                	//Load switches from the payload
                	if (configureSwitches) {

                		String jsonSwitchConfig = jsonInput.containsKey(JobConstants.SWITCH_CONFIG_MAP) 
                			? jsonInput.getString(JobConstants.SWITCH_CONFIG_MAP) : null;      

                		if (jsonSwitchConfig == null) {
                			jsonResult.put(JobConstants.REASON,
                					FaultReport.FAULT.STRATUSERROR.toString());
                			detailsJSON.put("errorMsg", "Job input does not contain targets");
                			jsonResult.put(JobConstants.DETAILS, detailsJSON);
                			ctx.setResult(jsonResult);
                			ctx.changeJobData(JobStatusEnum.ERROR,
                			"Job input does not contain targets");
                			return false;                		
                		}
                		try {
                			Gson gson = new Gson();
                			Type t = new TypeToken<HashMap<String, ConfigureTORJobData>>(){}.getType();
                			Map <String,ConfigureTORJobData> switchConfig = gson.fromJson(jsonSwitchConfig, t);

                			if(switchConfig == null || switchConfig.size() == 0) {
                				jsonResult.put(JobConstants.REASON,
                						FaultReport.FAULT.STRATUSERROR.toString());
                				detailsJSON.put("errorMsg", "Job input does not contain targets");
                    			jsonResult.put(JobConstants.DETAILS, detailsJSON);
                				ctx.setResult(jsonResult);
                				ctx.changeJobData(JobStatusEnum.ERROR,
                				"Job input does not contain targets");
                				return false;
                			}

                			for(String switchName : switchConfig.keySet()) {
                				if(addSwitchTask(jobStateData, switchConfig.get(switchName), switchName)) {
                					total++;
                				}
                			}

                		} catch (Exception e) {
                			jsonResult.put(JobConstants.REASON,
                					FaultReport.FAULT.STRATUSERROR.toString());
                			detailsJSON.put("errorMsg", "Unable to unmarshall data from job input");
                			jsonResult.put(JobConstants.DETAILS, detailsJSON);
                			ctx.setResult(jsonResult);
                			ctx.changeJobData(JobStatusEnum.ERROR, e,
                			    "Unable to unmarshall data from job input");
                			LOG.ERROR(e, "Caught exception while unmarshalling job input for configure TORs job");
                			return false;
                		}

                	} else {
                		// Load the rack assets
                		EntityResult result = StateServer.getInstance().assets(target,
                				true, StateServer.SOURCE.DEFAULT);
                		if (result == null || result.getTotalNum() == 0) {
                			jsonResult.put(JobConstants.REASON,
                					"Rack assets not found: " + target);
                			detailsJSON.put("errorMsg", "Rack assets not found: " + target);
                			jsonResult.put(JobConstants.DETAILS, detailsJSON);
                			ctx.setResult(jsonResult);
                			ctx.changeJobData(JobStatusEnum.EXECUTING,
                					"Rack assets not found: " + target);
                			return false;
                		}
                		for (Entity entity : result.getResult()) {
                			if (addTask(jobStateData, entity)) {
                				total++;
                			}
                		}
                	}
                } else if (Validator.isAsset(target)) {
//                	if(StringUtils.containsIgnoreCase(ctx.getJobId().getName(),"FixC3HypervisorJob")) {
//                		String blacklist = PaasContext.getProperty("job.fixc3hypervisor.blacklist", "");
//	                	String[] blackList = blacklist.split(",");
//	                	boolean found = false;
//	                	for(String id : blackList) {
//	                		if(id.equalsIgnoreCase(target)){
//	                			found = true;
//	                			break;
//	                		}
//	                	}
//	                	if(found){
//	            			jsonResult.put(JobConstants.REASON,
//	            					FaultReport.FAULT.STRATUSERROR.toString());
//	            			detailsJSON.put("errorMsg", target + "is blocked to run this job");
//	            			jsonResult.put(JobConstants.DETAILS, detailsJSON);
//	            			ctx.setResult(jsonResult);
//	            			ctx.changeJobData(JobStatusEnum.ERROR,
//	            					target + "is blocked to run this job");
//	            			return false;
//	            		}
//                	}
                    EntityResult result = StateServer.getInstance().asset(null,
                        target, StateServer.SOURCE.DEFAULT);
                    if (result == null || result.getTotalNum() != 1) {
                        jsonResult.put(JobConstants.REASON,
                            FaultReport.FAULT.STRATUSERROR.toString());
                        detailsJSON.put("errorMsg", "Asset not found: " + target);
            			jsonResult.put(JobConstants.DETAILS, detailsJSON);
                        ctx.setResult(jsonResult);
                        ctx.changeJobData(JobStatusEnum.ERROR,
                            "Asset not found: " + target);
                        return false;
                    }

                    if (addTask(jobStateData, result.getSingle())) {
                        total++;
                    }
                } else {
                    jsonResult.put(JobConstants.REASON,
                    		"Unrecognized target (not rack or asset): " + target);
                    detailsJSON.put("errorMsg", "Unrecognized target (not rack or asset): " + target);
        			jsonResult.put(JobConstants.DETAILS, detailsJSON);
                    ctx.setResult(jsonResult);
                    ctx.changeJobData(JobStatusEnum.ERROR,
                        "Unrecognized target (not rack or asset): " + target);
                    return false;
                }
            } else {
                total++;
            }
        }

        
        detailsJSON.put("totalTargets", total);
        detailsJSON.put("completedTargets", 0);
        detailsJSON.put("erroredTargets", 0);
        jsonResult.put(JobConstants.DETAILS, detailsJSON);
        ctx.changeJobData(JobStatusEnum.EXECUTING, "Validated " + 
            (total == 1 ? " target " + targets : Integer.toString(total) + " targets"));
        return true;
    }
    
    private boolean addSwitchTask(JobStateData jsd, ConfigureTORJobData entity, String switchName) throws Exception {
    	
    	JSONObject taskResult = new JSONObject();
        TaskStatusData taskStatus = jsd.getTaskStatus(switchName);
        if (taskStatus != null) {
            return false;
        }
        taskStatus = jsd.addTaskStatus(switchName, "ConfigureTOR");
        taskResult.put(JobConstants.CONSOLE_SWITCH, entity.consoleSwitch);
        taskResult.put(JobConstants.CONSOLE_PORT, entity.consolePort);
        taskResult.put(JobConstants.DISTRIBUTION_SWITCH, entity.distributionSwitch);
        taskResult.put(JobConstants.SWITCH_CLASS, entity.deviceClass);
        taskStatus.setResult(taskResult);
        taskStatus.setAction(JobConstants.STAGE_INITIAL);
        taskStatus.updateStatus(JobStatusEnum.SUBMITTED,
            "Switch initialized");
        return true;
    }

    private boolean addTask(JobStateData jobStateData, Entity entity) throws Exception {
        JSONObject taskResult = new JSONObject();
        TaskStatusData taskStatus = jobStateData.getTaskStatus(entity.getName());
        if (taskStatus != null) {
            return false;
        }
        taskStatus = jobStateData.addTaskStatus(entity.getName(), "Unbootstrap");
        taskStatus.setTarget(entity.getName());
        taskStatus.setStartTime(new Date());
        taskResult.put(StateConstants.RACKID,
            (entity.contains(StateConstants.RACKID) ?
                entity.get(StateConstants.RACKID) : getRackId(entity.getName())));
        taskResult.put(StateConstants.MAC,
            (entity.contains(StateConstants.MAC) ?
                entity.get(StateConstants.MAC) : ""));
        taskResult.put(StateConstants.MANUFACTURER,
            (entity.contains(StateConstants.MANUFACTURER) ?
                entity.get(StateConstants.MANUFACTURER) : ""));
        taskResult.put(StateConstants.ETHMAC,
            (entity.contains(StateConstants.ETHMAC) ?
                entity.get(StateConstants.ETHMAC) : ""));
        taskResult.put(StateConstants.TAG,
            (entity.contains(StateConstants.TAG) ?
                entity.get(StateConstants.TAG) : ""));
        taskResult.put(StateConstants.FAULTDOMAIN,
            (entity.contains(StateConstants.FAULTDOMAIN) ?
                entity.get(StateConstants.FAULTDOMAIN) : ""));
        taskResult.put(StateConstants.HEALTHSTATUS,
            (entity.contains(StateConstants.HEALTHSTATUS) ?
                entity.get(StateConstants.HEALTHSTATUS) : ""));
        taskResult.put(StateConstants.SERIAL,
                (entity.contains(StateConstants.SERIAL) ?
                    entity.get(StateConstants.SERIAL) : ""));
        taskStatus.setResult(taskResult);
        taskStatus.setAction(JobConstants.STAGE_INITIAL);
        taskStatus.updateStatus(JobStatusEnum.SUBMITTED,
            "Asset initialized");
        return true;
    }

    private String getRackId(final String assetid) {
        EntityResult result = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(), "asset:" + assetid.toLowerCase(), 1, false);
        if (result != null && result.getResult() != null) {
            for (Entity s : result.getResult()) {
                if (s.contains(StateConstants.RACKID)) {
                    return s.get(StateConstants.RACKID);
                }
            }
        }

        return "";
    }
}
