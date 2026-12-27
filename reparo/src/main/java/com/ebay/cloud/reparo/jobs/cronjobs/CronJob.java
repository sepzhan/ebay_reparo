package com.ebay.cloud.reparo.jobs.cronjobs;

import java.util.Arrays;
import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.HashSet;

import net.sf.json.JSONObject;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.JobUtil;
import com.ebay.cloud.reparo.jobs.JobsCronManager;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.messaging.MessagingManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobStateData;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.StatusUpdateData;
import com.ebay.cloud.reparo.scheduler.TaskStatusData;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateUpdate;
import com.ebay.cloud.reparo.util.DateUtil;
import com.ebay.cloud.reparo.util.LOG;

/**
 * CronJob:  Abstract class for helper functions.
 */
public abstract class CronJob {

	protected static final Set<String> IGNORE_NAMESPACES = Collections.unmodifiableSet(new HashSet<String>(Arrays.asList(
			"hub", "monitoring", "gis-monitoring", "sentinelone-production", "sentinelone-rnpci", "cilium-system", "cilium-trafficobserver"
	)));

	private static JobsManager s_jobsManager = JobsManager.getInstance();

	protected boolean isValid(final ExecutionContext ctx, final CronContext cronContext, final String jobName) {

		// Clear the JobStatus and TaskStatus elements from the job.
		resetStatus(ctx);

		final JSONObject jsonResult = cronContext.getJsonResult();
		jsonResult.put(JobConstants.ID, jobName);
		if (cronContext.isLongRunning()) {
			final String msg = "Reparo max stages (" + 
					PaasContext.getIntProperty("job.maxStages", 30) +
					") exceeded. Runaway cron job " + jobName + " terminated.";
			LOG.ERROR(this, msg);
			final JobStateData jobStateData = ctx.getJobStateData();
			jobStateData.changeJobData(JobStatusEnum.ERROR, null, msg);
			return false;
		}

		JobsCronManager cronManager = s_jobsManager.getCronManager();
		if (!cronManager.isValidJob(jobName)) {
			final String msg = "Job " + jobName +
					" not applicable for this reparo instance, terminated.";
			LOG.ERROR(this, msg);
			final JobStateData jobStateData = ctx.getJobStateData();
			jobStateData.changeJobData(JobStatusEnum.ERROR, null, msg);
			return false;
		}

		jsonResult.put(JobConstants.STAGE, "FIRED: " + DateUtil.now());
		return true;
	}

	protected void resetStatus(final ExecutionContext ctx) {
		JobStateData jobState = ctx.getJobStateData();

		StatusUpdateData[] statusUpdateList = jobState.getStatusUpdates();
		if (statusUpdateList != null) {
			for (StatusUpdateData status : statusUpdateList) {
				//ordered list
				status.remove();
			}
		}

		TaskStatusData[] taskList = jobState.getAllTaskStatuses();
		if (taskList != null) {
			for (TaskStatusData taskData : taskList) {
				jobState.removeTaskStatus(taskData);
			}
		}
	}
	
	protected String waitAChildJobDone(String aChildJobId) {
		EntityResult result=new EntityResult();
		Entity aChildJob= new Entity(Entity.JOB_SERVICE, "childjob", aChildJobId);
		result.appendResult(aChildJob);
		result=waitChildJobsDone(result);
		return result.getFirst().get("status");
	}

	protected EntityResult waitChildJobsDone(EntityResult cJobs){
		int finished=0;
		int total=cJobs.getTotalNum();
		String jobId=null;
		while (finished<total){
			for(Entity e: cJobs.getResult()){
				try{
					boolean completed="true".equalsIgnoreCase(e.get("done"));
					if (!completed){
						jobId=e.getName();
						if (!JobsManager.getInstance().isJobDone(jobId)){
							
							Thread.sleep(60000);
							continue;
						}else{
							finished++;
							e.set("done", "true");
							e.set("status", JobsManager.getInstance().getJobExecStatus(jobId).toString());
						}
					}
				}catch (Exception ex){
					LOG.ERROR(this, ex, "Error check job status" + ex.getMessage());
				}
			}
		}
		return cJobs;
		
	}
}
