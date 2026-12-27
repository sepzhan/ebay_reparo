package com.ebay.cloud.reparo.jobs.tasks;

import net.sf.json.JSONObject;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.JobUtil;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStateData;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.TaskStatusData;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

public class VerifyHypervisorRebalancingTask {

	private static final RollingTimer Task = RollingTimer.getTimer(
			"JobsManager.VerifyHypervisorRebalancingTask", "Verfiy Rebalancing hypervisors");
	public static Entity describe() {
		return DescribeUtils.describeStage("VerifyHypervisorRebalancingTask",
				Entity.JOB_SERVICE,
				"Verify if the hypervisors have cooled down and what is its current utilization");
	}

	public final boolean execute(JobContext ctx) throws Exception {
		RollingTimer rt = Task.copy();
		try {
			rt.start();

			final JobStateData jobStateData = ctx.getJobStateData();
			final JSONObject jsonInput = ctx.getJsonInput();
			final JSONObject jsonResult = ctx.getJsonResult();
			jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_INITIAL);
			jsonResult.put(JobConstants.ID, jsonInput.getString(JobConstants.ID));
			jsonResult.put(JobConstants.NAME, jsonInput.getString(JobConstants.NAME));

			final String targetsString = jsonInput.getString(JobConstants.TARGETS);
			String[] targets = targetsString.split(",");
			
			 TaskStatusData[] tasks = jobStateData.getAllTaskStatuses();
		        if (tasks == null || tasks.length == 0) {
		            LOG.WARN(JobUtil.class, "No task status found in JobStateData");
		            return false;
		        }
		        boolean jobfail = false;
		        for (TaskStatusData task : tasks) {
		            if (task == null) {
		                continue;
		            }
		            
		                JSONObject result = (JSONObject) task.getResult();
		                if (!(task.getResult() instanceof JSONObject)) {
		                    continue;
		                }
		                boolean taskfail = false;
		                if (task.getExecutionStatus() ==  JobStatusEnum.ERROR) {
		                	jobfail = true;
		                	taskfail = true;
		                }
		                String hypervisor = result.getString("hypervisor");
	                	String usage = StateServer.getInstance().hypervisorUtilization(hypervisor);
	                	if(taskfail){
	                		task.updateStatus(JobStatusEnum.ERROR, "Hypervisor: " + hypervisor + " utilization for failed task: "+usage);
	                	} else {
	                		task.updateStatus(JobStatusEnum.COMPLETED, "Current hypervisor : " + hypervisor + " utilization is: "+usage);
	                	}
	                	
		            }          
		    
			ctx.setResult(jsonResult);
			if (jobfail) {
				ctx.changeJobData(JobStatusEnum.ERROR, "Failing the job as one or more tasks failed");
			} else {
				ctx.changeJobData(JobStatusEnum.SUBMITTED, "Validated cpu utilization on targets.");
			}
			
			return true;
		} finally {
			rt.stop();
		}
	}

}

