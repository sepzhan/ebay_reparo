package com.ebay.cloud.reparo.jobs.cronjobs;

import java.util.Date;

import org.apache.commons.lang.StringUtils;

import net.sf.json.JSONObject;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.IaasJobStatus.JobId;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobsCronManager;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobException;
import com.ebay.cloud.reparo.scheduler.SchedulerJob;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.workflow.WorkflowConstants;
import com.ebay.cloud.reparo.workflow.engine.WorkflowEngineClient;

public class WorkflowSharkJob extends CronJob implements SchedulerJob {
	private static SchedulerManager scheduler = SchedulerManager.getInstance();
	public static final String OWNER = JobsCronManager.JOB_WORKFLOWSHARK;

	// Used with unit tests only!
	public static void setScheduler(SchedulerManager schedulerManager) {
		scheduler = schedulerManager;
	}

	@Override
	public Entity describe() {
		return DescribeUtils.describeJob(this.getClass().getSimpleName(), DescribeUtils.JOB_TYPE_SHARK, null,
				"Cron Job to trigger new workflow job instance");
	}

	@Override
	public void execute(ExecutionContext ctx) throws JobException {
		CronContext cronContext = null;

		try {
			cronContext = new CronContext(ctx, scheduler);
		} catch (final Exception e) {
			throw new JobException("Failure initializing CronContext", e);
		}

		if (!isValid(ctx, cronContext, JobsCronManager.JOB_WORKFLOWSHARK)) {
			return;
		}

		long lastrunTime = 0;
		final JSONObject jsonResult = cronContext.getJsonResult();
		if (jsonResult.containsKey(JobConstants.START_TIME)) {
			lastrunTime = Long.parseLong(jsonResult.getString(JobConstants.START_TIME));
		}

		final long curTime = (new Date()).getTime() / 1000;
		jsonResult.put(JobConstants.START_TIME, curTime);

		LOG.INFO(this, "Workflow Shark fired by " + cronContext.getJobId().toString());

		JSONObject jobInput = cronContext.getJsonInput();
		String jobName = jobInput.getString(WorkflowConstants.WORKFLOW_SHRAK_NAME);
		String projectId = jobInput.getString(WorkflowConstants.WORKFLOW_SHRAK_PROJECT);
		String workflowOwner = jobInput.containsKey(WorkflowConstants.WORKFLOW_OWNER)?jobInput.getString(WorkflowConstants.WORKFLOW_OWNER): jobInput.getString(WorkflowConstants.WORKFLOW_SHRAK_OWNER);
		String wrokflowInputStr = jobInput.getString(WorkflowConstants.WORKFLOW_SHRAK_INPUT);
		final EntityResponse r = new EntityResponse(jobName, "", null, null, null);
		r.setUser(workflowOwner);

		// Trigger Workflow
		try {
			JSONObject workflowInput = JSONObject.fromObject(wrokflowInputStr);
			workflowInput.put(WorkflowConstants.WORKFLOW_SHRAK_JOB_ID, cronContext.getJobId().toString());
			workflowInput.put(WorkflowConstants.WORKFLOW_OWNER, workflowOwner);
			workflowInput.put(WorkflowConstants.WORKFLOW_TRIGGER_TYPE, WorkflowConstants.WORKFLOW_SHARK_JOB);

			String clusterName = SchedulerManager.getClusterName();
			if (jsonResult.containsKey(WorkflowConstants.WORKFLOW_CLUSTER_NAME)) {
				clusterName = jsonResult.getString(WorkflowConstants.WORKFLOW_CLUSTER_NAME);
			}

			JobsManager.getInstance().scheduleWorkflow(r, clusterName, projectId, jobName, workflowInput.toString(),
					false);
		} catch (Exception e) {
			LOG.ERROR(this, e, "Failed to trigger workflow job by cron: " + cronContext.getJobId().toString());
		}
		String jobId = r.getId();
		cronContext.setResult(jsonResult);
		LOG.INFO(this, "Workflow Shark Done, job fired: " + jobId);
	}
}
