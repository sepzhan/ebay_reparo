package com.ebay.cloud.reparo.jobs.bmmaintenance;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.jobs.EmailNotify;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobUtil;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.timer.RollingTimer;

import net.sf.json.JSONObject;

public class MafPauseTask {

	public static String nextStage = null;

	public MafPauseTask(String stage) {
		nextStage = stage;
	}

	private static final RollingTimer Task = RollingTimer.getTimer("JobsManager.PauseTask", "Pause a running job.");

	public void execute(JobContext ctx) throws Exception {
		RollingTimer rt = Task.copy();
		final JSONObject jsonInput = ctx.getJsonInput();
		final JSONObject jsonResult = ctx.getJsonResult();
		String target = jsonInput.getString(JobConstants.TARGETS);
		String rr = jsonInput.getString(JobConstants.RESERVED_RESOURCE);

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
			// if fqdn/asset exists in DB, update 'nodes' table with job status
			if (BMMaintenanceContext.existsInDB(target)) {
				MafDao.updateNodeStatus(target, "paused", ctx.getJobId().toString());
			}
			notifyDCA(target, rr, "Paused at stage - " + failedStage);
		} finally {
			rt.stop();
		}
	}

	public void notifyDCA(String target, String rr, String msg) throws Exception {
		Entity job = MafDao.getJobByAsset(target);
		String emailTo = job.get("owner");
		if (!emailTo.endsWith("@ebay.com")) {
			emailTo = emailTo + "@ebay.com";
		}
		String bcc = PaasContext.getProperty("ctx.mail.maf.notify.to");
		//String bcc = PaasContext.getProperty("ctx.mail.patch.notify.cc");
		String subject = "BM Maintenance job is paused: " + target;
		String description = "Reparo maintenance job on the following BM is paused.";
		EmailNotify.notifyBMMaintenanceStatus(target, rr, emailTo, bcc, subject, description, msg);
	}
}