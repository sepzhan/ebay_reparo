package com.ebay.cloud.reparo.jobs.tasks;

import java.util.Date;
import java.util.Iterator;
import java.util.List;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.JobUtil;
import com.ebay.cloud.reparo.paas.PaasManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStateData;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.TaskStatusData;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

import net.sf.json.JSONObject;

public class ValidateFaultyRaptroFlexupTask {
	private static final RollingTimer Task = RollingTimer.getTimer(
	        "JobsManager.ValidateJob", "VALIDATE_JOB");

	    public static Entity describe() {
	        return DescribeUtils.describeStage("ValidateQAAssetFlexupTask",
	            Entity.JOB_SERVICE,
	            "Verify the target tasks associated with the flexup were successful. We iterate through all the raptor targets and validate flex up on each of them.");
	    }

	    public JobConstants.TASKSTATUS execute(JobContext ctx) throws Exception {
	        RollingTimer rt = Task.copy();
	        try {
	            
	            rt.start();
	            final JSONObject jsonResult = ctx.getJsonResult();
	            final JobStateData jobStateData = ctx.getJobStateData();
	            
	            int TIMEOUT = 0;
	            if (jsonResult.containsKey(JobConstants.VALIDATE_MIGRATE_RAPTOR_FLEXUP_TIME)) {
	                TIMEOUT = jsonResult.getInt(JobConstants.VALIDATE_MIGRATE_RAPTOR_FLEXUP_TIME);
	            }           
	            long activateTime = 0;
	            if (jsonResult.containsKey(JobConstants.ACTIVATE_TIME)) {
	            		activateTime = Long.parseLong(jsonResult.getString(JobConstants.ACTIVATE_TIME));
	            }
	            jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_VALIDATE_MIGRATE_REPATOR_FLEXUP_JOB);
	            jsonResult.put(JobConstants.VALIDATE_JOB_TIME, (new Date()).getTime() / 1000);
	            
	            if (((new Date()).getTime() / 1000) > activateTime + TIMEOUT) {
	                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
	                ctx.setResult(jsonResult);
	                LOG.ERROR(this, " Job timeout: " + ctx.getJobId());
	                return JobConstants.TASKSTATUS.TIMEOUT;
	            }
	            
	            final String raptorTarget = jsonResult.getString(JobConstants.RAPTOR_TARGETS);
	            try {
	                
	                List<String> targetList = JobUtil.buildTargetIds(jobStateData);  
	                Iterator<String> it = targetList.iterator();
	                boolean complete = true;
	                while (it.hasNext()) {
	                    String targetString = it.next();
	                    PaasResponse r = new PaasResponse("validateFlexup", null, null, null, null);
	                    TaskStatusData task = jobStateData.getTaskStatus(targetString);
	                    try {
	                    		if(isInTarget(targetString, raptorTarget)) {
	                    			if(needValidate(task)) {
		                    			JSONObject taskResult = (JSONObject) task.getResult();

	                    				boolean paasStatus = validateRaptorFlexupJob(taskResult.getString(JobConstants.FLEXUP_RAPTOR_JOBID), r);
	                    				if(paasStatus == false) {
	                    					task.updateStatus(JobStatusEnum.EXECUTING, "Raptor flexup validation in progress...");
	                    				} else {
	                    					task.updateStatus(JobStatusEnum.EXECUTING, "Raptor flexup completed.");
	                    				}
	                    				complete &= paasStatus;
	                    				if(complete == false) {
	                    					break;
	                    				}
	                    			}
	                    			
	                    		}
	                    } catch(Exception ex) {
		                     LOG.ERROR(this, ex, "Flexup Exception occured"+ex.getMessage());
		                     jsonResult.put(JobConstants.REASON, 
		                          FaultReport.FAULT.STRATUSERROR.toString());
		                     task.setEndTime(new Date());
		                     task.setAction(FaultReport.FAULT.STRATUSERROR.toString());
		                     task.updateStatus(JobStatusEnum.ERROR, "Flexup exception occured"+ex.getMessage());
		                     task.setResult(jsonResult);
		                  }                      
	                }
	                
	                if (complete == true) {
	                    ctx.setResult(jsonResult);
	                    ctx.changeJobData(JobStatusEnum.EXECUTING,
	                            "Validation of flexup successfully Completed");
	                    return JobConstants.TASKSTATUS.COMPLETED;
	                } else {
	                    ctx.changeJobData(JobStatusEnum.EXECUTING,
	                            "Validation of flexup in progress...");
	                    return JobConstants.TASKSTATUS.IN_FLIGHT;
	                }   
	            } catch (Exception ex) {
	                return JobConstants.TASKSTATUS.ERROR;
	            }            

	        } finally {
	            rt.stop();
	        }
	    }
	    
	    private boolean needValidate(TaskStatusData task) {
	    		return (task.getExecutionStatus() == JobStatusEnum.SUBMITTED ||
	                    task.getExecutionStatus() == JobStatusEnum.EXECUTING) && 
	    				(task.getResult() != null &&
	    				((JSONObject)task.getResult()).containsKey(JobConstants.FLEXUP_RAPTOR_JOBID));
	    }
	    
	    private boolean validateRaptorFlexupJob(String jobid, PaasResponse r) throws Exception {
	    		return PaasManager.getInstance().getJobDetails(r, jobid);
	    }
	    
	    private boolean isInTarget(String src, String target) {
    		return target.startsWith(src+",") || target.contains(","+src+",") || target.endsWith(","+src) || target.equals(src);
    }
}
