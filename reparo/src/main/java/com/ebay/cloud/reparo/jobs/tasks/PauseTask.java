package com.ebay.cloud.reparo.jobs.tasks;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.jobs.EmailNotify;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobUtil;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.cronjobs.PatchingSharkJob;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.timer.RollingTimer;

import net.sf.json.JSONObject;

public class PauseTask {

	public static String nextStage = null;

	public PauseTask(String stage) {
		nextStage = stage;
	}

	private static final RollingTimer Task = RollingTimer.getTimer("JobsManager.PauseTask", "Pause a running job.");

	public void execute(JobContext ctx) throws Exception {
		RollingTimer rt = Task.copy();
		final JSONObject jsonInput = ctx.getJsonInput();
		final JSONObject jsonResult = ctx.getJsonResult();
		String target = jsonInput.getString(JobConstants.TARGETS);
		String ip = null;
		if (jsonInput.containsKey(JobConstants.NODE_SERVER_IP)) {
			ip = jsonInput.getString(JobConstants.NODE_SERVER_IP);
		} else if (jsonResult.containsKey(JobConstants.IP)) {
			ip = jsonResult.getString(JobConstants.IP);
		}

		try {
			rt.start();

			String failedStage = jsonResult.getString(JobConstants.STAGE);
			jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_PAUSED);
			String msg = "";
			if (StringUtils.equalsIgnoreCase(failedStage, nextStage)) {
				msg = "Resume will re-run the task: " + failedStage;
			} else {
				msg = "Resume will continue to the next task: " + nextStage;
			}
			JobUtil.pauseJob(ctx, msg);
			if (ctx.getJobStatus() != JobStatusEnum.PAUSED) {
				ctx.changeJobData(JobStatusEnum.PAUSED, "Job paused");
			}
			ctx.setResult(jsonResult);
			// if fqdn exists in DB, update 'nodes' table with job status
			if (ValidateVMPingTask.existsInDB(target)) {
				PatchingSharkJob.updateNodeStatus(target, "paused", ctx.getJobId().toString());
			}
			notifyCRE(target, ip, "Encountered an error at stage - " + failedStage);
		} finally {
			rt.stop();
		}
	}

	public void notifyCRE(String hvfqdn, String hvip, String msg) throws Exception {
		String emailTo = PaasContext.getProperty("ctx.mail.patch.notify.to");
		String bcc = PaasContext.getProperty("ctx.mail.patch.notify.cc");
		String subject = "Patching job is paused: " + hvfqdn;
		String description = "Reparo patching job on the following host is paused.";
		EmailNotify.notifyC3HVPatchingStatus(hvfqdn, hvip, emailTo, bcc, subject, description, msg);
	}
}
