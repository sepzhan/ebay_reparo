package com.ebay.cloud.reparo.jobs.tasks;

import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jobs.EmailNotify;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServerApp;
import com.ebay.cloud.reparo.stateserver.StateUpdate;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.EmailNotifyUtil;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.kernel.util.URLEncoder;

public class SunsetTask {
	private static final RollingTimer Task = RollingTimer.getTimer(
			"JobsManager.Sunset",
			"Mark Asset status to Sunset & Notify Owner and Team DL");

	public static Entity describe() {
		return DescribeUtils.describeStage("SunsetTask",
				Entity.DIAGNOSTICS_SERVICE,
				"Mark Asset status to Sunset & Notify Owner and Team DL");
	}

	public boolean execute(JobContext ctx) throws Exception {

		RollingTimer rt = Task.copy();
		final JSONObject jsonResult = ctx.getJsonResult();
		final JSONObject jsonInput = ctx.getJsonInput();
		try {
			rt.start();
			final String target = jsonInput.getString(JobConstants.TARGETS);
			if (StringUtils.isBlank(target)) {
				jsonResult.put(JobConstants.REASON,
						FaultReport.FAULT.STRATUSERROR.toString());
				ctx.setResult(jsonResult);
				ctx.changeJobData(JobStatusEnum.ERROR, "appSvcID not specified");
				return false;
			}
			markSunset(jsonInput.getString(JobConstants.REASON), target,
					"reparo");
			return true;
		} catch (Exception e) {
			jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
			ctx.setResult(jsonResult);
			LOG.ERROR(this, e, "Admin status failure: " + ctx.getJobId().toString());
			ctx.changeJobData(JobStatusEnum.ERROR, e,
                "Admin status change failure");
			return false;
		} finally {
			rt.stop();
		}
	}

	private void markSunset(final String reason, final String appSvcId,
			final String user) throws Exception {
        StateServerApp stateApp = StateServer.getInstance().getStateServerApp();
		EntityResult result = stateApp.applicationService(appSvcId.trim());
		Entity app = result.getSingle();
		String mailingList = EmailNotifyUtil.getEmail(app.get(StateConstants.ODB_ID),
            app.get(StateConstants.LABEL));
		if (!StringUtils.isEmpty(mailingList)) {
			EmailNotify.notifySunset(app.get(StateConstants.ODB_ID),
					app.get(StateConstants.LABEL),
					URLEncoder.encode(appSvcId, "UTF-8"), mailingList, reason);
		}
		StateUpdate.setAppStatus(app.get(StateConstants.ODB_ID), "sunset",
				user, "Moving the app to sunset");

	}
}
