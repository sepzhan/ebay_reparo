package com.ebay.cloud.reparo.jobs.maf.sharkactions;

import net.sf.json.JSONObject;
import java.util.List;
import org.apache.commons.lang3.StringUtils;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.JobsResponse;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.jobs.bmmaintenance.MafDao;
import com.ebay.cloud.reparo.jobs.cronjobs.MAFSharkJob;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.snow.service.TraceAndSnowService;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

public class ResumePausedJobsTask {

	private static final RollingTimer Task = RollingTimer.getTimer("JobsManager.ResumePausedJobsTask",
			"Execute MAF ResumePausedJobsTask Task");

	public static Entity describe() {
		return DescribeUtils.describeStage("ResumePausedJobsTask", Entity.JOB_SERVICE,
				"Execute MAF ResumePausedJobsTask Task.");
	}

	public boolean execute(JobContext ctx) throws Exception {
		RollingTimer rt = Task.copy();
		JSONObject jsonResult = ctx.getJsonResult();
		JSONObject jsonInput = ctx.getJsonInput();
		
		try {
			rt.start();
			jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_RESUME_JOBS);
			jsonResult.put(JobConstants.ID, jsonInput.getString(JobConstants.ID));
			ctx.setResult(jsonResult);
			List<Entity> pausedList = MafDao.getPausedJobs();
			if (pausedList.size() > 0 ) {
				for (Entity e : pausedList) {
					try {
						String asset = e.get("asset");
						String jobid = e.get("jobid");
						String breakfix = e.get("breakfix");
						
						//check if the job is already canceled by user
						if (JobsManager.getInstance().isJobCancelled(jobid)) {
							MafDao.rescheduleNode(asset, "rescheduled", jobid, "Canceled by user");
						} else if (JobsManager.getInstance().isJobDoneSuccessfully(jobid)) {
							MafDao.updateNodeStatus(asset, "completed", jobid);
							MafDao.disableNode(asset, "completed");
						} else if (JobsManager.getInstance().isJobFailed(jobid)) {
							MafDao.updateNodeStatus(asset, "failed", jobid);
							MafDao.disableNode(asset, "failed");
						} else {
							if (StringUtils.isNotBlank(breakfix)) {
								String status = TraceAndSnowService.getService().getTicketStatusForWorkflow(breakfix, "FIND_SASRV");
								if("Resolved".equalsIgnoreCase(status) || "Closed".equalsIgnoreCase(status)) {
									//skip health check as workflow executes it
									JobsResponse r = new JobsResponse("jobResume", jobid, null, null, null);
									r.setUser(ctx.getJobStateData().getOwner());
									JobsManager.getInstance().resume(r);
									MafDao.resumeNodeStatus(asset, "inprogress");
									ctx.changeJobData(JobStatusEnum.EXECUTING, "Resumed job:" + jobid);
								}
							}
						}
					} catch (Exception ex) {
						LOG.INFO(MAFSharkJob.class, "Exception resuming job for: " + e.get("asset"));
						continue;
					}
				}
			} else {
				ctx.changeJobData(JobStatusEnum.EXECUTING, "There are no paused jobs to be resumed.");
			}
			
			List<Entity> inprogressList = MafDao.getInprogressJobs();
			if (inprogressList.size() > 0 ) {
				for (Entity e : inprogressList) {
					try {
						String asset = e.get("asset");
						String jobid = e.get("jobid");
						
						//check if the job is already canceled by user
						if (JobsManager.getInstance().isJobCancelled(jobid)) {
							MafDao.rescheduleNode(asset, "rescheduled", jobid, "Canceled by user");
						} else if (JobsManager.getInstance().isJobDoneSuccessfully(jobid)) {
							MafDao.updateNodeStatus(asset, "completed", jobid);
							MafDao.disableNode(asset, "completed");
						} else if (JobsManager.getInstance().isJobFailed(jobid)) {
							MafDao.updateNodeStatus(asset, "failed", jobid);
							MafDao.disableNode(asset, "failed");
						} else if (JobsManager.getInstance().isJobPaused(jobid)) {
							MafDao.updateNodeStatus(asset, "paused", jobid);
						}
					} catch (Exception ex) {
						LOG.INFO(MAFSharkJob.class, "Exception revisiting job status for: " + e.get("asset"));
						continue;
					}
				}
			} else {
				ctx.changeJobData(JobStatusEnum.EXECUTING, "There are no inprogress jobs to revisit.");
			}
			
			return true;
            
        } catch (Exception xe) {
            String msg = "Exception resuming pasued maintenance jobs.";
            LOG.ERROR(this, xe, msg);
            jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
            ctx.setResult(jsonResult);
            ctx.changeJobData(JobStatusEnum.EXECUTING, xe, msg);
            return false;
        } finally {
            rt.stop();
        }
    }
	
}
