package com.ebay.cloud.reparo.jobs.tasks;

import net.sf.json.JSONObject;
import org.apache.commons.lang.StringUtils;
import org.apache.http.HttpStatus;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.proctor.ProctorManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

public class ValidateCephJobTask {

	private static final RollingTimer Task = RollingTimer.getTimer("JobsManager.ValidateCephJobTask", "VALIDATE_CEPH_JOB");

	public static Entity describe() {
		return DescribeUtils.describeStage("ValidateCephJobTask", Entity.CEPH_SERVICE, "Poll NAP jobid.");
	}

	public boolean execute(JobContext ctx) throws Exception {
		RollingTimer rt = Task.copy();
		final JSONObject jsonResult = ctx.getJsonResult();
		String napjobid = jsonResult.getString(JobConstants.NAPJOBID);
		final JSONObject jsonInput = ctx.getJsonInput();
		jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_VALIDATE_CEPH_JOB);
		ctx.setResult(jsonResult);

		String target = jsonInput.getString(JobConstants.TARGETS);
		String fault = FaultReport.FAULT.CEPH.toString();
		try {
			rt.start();

			if (StringUtils.isBlank(target)) {
				jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
				ctx.setResult(jsonResult);
				ctx.changeJobData(JobStatusEnum.ERROR, "There are no target(s) available for " + target);
				return false;
			}
			
			long pwait = System.currentTimeMillis();
			long pmaxwait = pwait + (PaasContext.getIntProperty("ceph.manage.service.timeout", 600) * 1000); //10 mins
			ProctorManager pm = ProctorManager.getInstance();
			boolean completed = false;
			while (pwait <= pmaxwait) {
				int scode = pm.getCephCallStatus(napjobid);
				if(scode == HttpStatus.SC_MOVED_TEMPORARILY) {
					Thread.sleep(60000);
					pwait = System.currentTimeMillis();
				} else if(scode == HttpStatus.SC_OK) {
					completed = true;
					break;
				}
			}
			
			if(completed) {
				ctx.changeJobData(JobStatusEnum.EXECUTING, "Ceph request completed, status is " + HttpStatus.SC_OK);
			} else {
				ctx.changeJobData(JobStatusEnum.EXECUTING, "Ceph request timed out, status is still " + HttpStatus.SC_MOVED_TEMPORARILY);
				return false;
			}
			return true;

		} catch (Exception xe) {
			String exMsg = "Exception checking Ceph job status for host: " + target;
			LOG.ERROR(this, xe, exMsg);
			jsonResult.put(JobConstants.REASON, fault);
			ctx.setResult(jsonResult);
			ctx.changeJobData(JobStatusEnum.EXECUTING, xe, exMsg);
			return false;
		} finally {
			rt.stop();
		}
	}
}
