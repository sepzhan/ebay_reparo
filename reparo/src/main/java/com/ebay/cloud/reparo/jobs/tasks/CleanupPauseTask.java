package com.ebay.cloud.reparo.jobs.tasks;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.cmscleanup.CMSCleanupDao;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.jobs.EmailNotify;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobUtil;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.cronjobs.PatchingSharkJob;
import com.ebay.cloud.reparo.jobs.patchc3hypervisor.PatchC3HypervisorContext;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.timer.RollingTimer;

import net.sf.json.JSONObject;

public class CleanupPauseTask {

	public static String nextStage = null;

	public CleanupPauseTask(String stage) {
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
			// update table with job status
			if (CMSCleanupDao.ipRecordExists(ip)) {
				CMSCleanupDao.updateJobStatus(ip, ctx.getJobId().toString(), "paused");
			}
		} finally {
			rt.stop();
		}
	}
}
