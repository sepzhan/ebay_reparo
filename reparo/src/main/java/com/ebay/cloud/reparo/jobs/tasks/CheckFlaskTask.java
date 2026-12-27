package com.ebay.cloud.reparo.jobs.tasks;

import java.util.Date;

import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;
import org.apache.commons.lang.Validate;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.ipmi.BMC;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStateData;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.TaskStatusData;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

public class CheckFlaskTask {

	private static int MAX_OUTPUT = PaasContext.getIntProperty("bmc.flask.maxOutput", 256);

	private static final RollingTimer Task = RollingTimer.getTimer(
			"JobsManager.CheckFlask", "Check Flask Task");

	public static Entity describe() {
		return DescribeUtils.describeStage("CheckFlaskTask",
				Entity.ONBOARDING_SERVICE,
		"Check flask for assets in this rack");
	}

	public boolean execute(JobContext ctx) throws Exception {
		RollingTimer rt = Task.copy();
		try {
			rt.start();
			final JobStateData jobStateData = ctx.getJobStateData();
			final JSONObject jsonResult = ctx.getJsonResult();
			final JSONObject jsonInput = ctx.getJsonInput();
			jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_CHECK_FLASK);
			jsonResult.put(JobConstants.ACTIVATE_TIME, (new Date()).getTime() / 1000);
			jsonResult.put(JobConstants.JOB_TYPE, "CheckFlask");

			final String rackId = jsonInput.getString(JobConstants.PARENT);
			if (StringUtils.isBlank(rackId)) {
				jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
				ctx.setResult(jsonResult);
				ctx.changeJobData(JobStatusEnum.ERROR, "No Rack Id found");
				return false;
			}


			try {
				TaskStatusData[] tasks = jobStateData.getAllTaskStatuses();
				if (tasks == null || tasks.length == 0) {
					jsonResult.put(JobConstants.REASON, 
							FaultReport.FAULT.STRATUSERROR.toString());
					ctx.setResult(jsonResult);
					ctx.changeJobData(JobStatusEnum.ERROR, "No assets for checking Flask and sku validation");
					return false;
				}

				String faultResult = "";
				
				for (TaskStatusData task : tasks) {						
					if (task.getExecutionStatus() == JobStatusEnum.SUBMITTED ||
							task.getExecutionStatus() ==  JobStatusEnum.EXECUTING) {
						try {
							String assetId = task.getId();
							EntityResult asset = StateServer.getInstance().asset(rackId, assetId, StateServer.SOURCE.DEFAULT);
							Validate.isTrue(asset.getTotalNum() == 1 , "Asset not found.");
							String flaskResult = flaskCall(rackId, asset.getSingle());
							if("OK".equalsIgnoreCase(flaskResult)) {
								task.updateStatus(JobStatusEnum.EXECUTING, "Flask is working");
								continue;
							} else {
								faultResult = faultResult +"\t" +flaskResult;
								task.setEndTime(new Date());
								task.updateStatus(JobStatusEnum.ERROR, "FLASK:"+flaskResult);
								task.setAction(FaultReport.FAULT.FLASK.toString());
							}
						} catch(Exception e) {
							task.updateStatus(JobStatusEnum.ERROR, 
                                "Flask call failed: " + e.getMessage());
						}

					}
				}

				ctx.setResult(jsonResult);
				ctx.changeJobData(JobStatusEnum.EXECUTING, 
						"Check Flask stage completed succefully. "+faultResult);
				return true;

			} catch (Exception xe) {
				String message = "Failure in checking flask for assets in rack " + rackId;
				LOG.ERROR(this, xe, message);
				if(StringUtils.isBlank(jsonResult.getString(JobConstants.REASON))){
					jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
				}
				ctx.changeJobData(JobStatusEnum.ERROR, xe, message);
				return false;
			}

		} finally {
			rt.stop();
		}
	}

	public String flaskCall(String rackid, Entity asset) throws Exception {

		String assetid = asset.getName();
		String manufacturer= asset.get(StateConstants.MANUFACTURER);
		String mac = asset.get(StateConstants.MAC);
		String ethmac = asset.get(StateConstants.ETHMAC);

		BMC bmc = new BMC(rackid, assetid, manufacturer, mac, ethmac,
				null, null, null);

		final String type = PaasContext.getProperty("facts.command.type", "local");
		final String ethip = bmc.getETHMACIP();
		if (!StringUtils.isBlank(ethip)) {
			String commands = bmc.getFlaskCommands(bmc.getETHMACIP());
			
			if (commands == null) {
				LOG.INFO(this, assetid+" Flask Get call failed: Commands list returned empty or null");
				return "Flask Get Failed";
			}
			if (commands.length()==0) {
				LOG.INFO(this, assetid+" Flask Get call: Commands list returned empty or null");
				return "Commands list returned empty";
			}

			String resp = bmc.miniosFlask(ethip, type, "facts.sh", null);
			if (StringUtils.isBlank(resp)) {
				LOG.DEBUG(this, 
						assetid+" : facts.sh execution failed (no response)");
				return "facts.sh execution failed (no response)";
			} else {
				LOG.DEBUG(this, assetid+" : Response: " + (resp.length() > MAX_OUTPUT ? 
						resp.substring(0, MAX_OUTPUT) + "..." : resp));

				return "OK";
			}
		} else {
			LOG.DEBUG(this,
					assetid+" : No IP for ETHMAC " + bmc.getETHMAC());
			return "No IP for ETHMAC " + bmc.getETHMAC();
		}
	}
}
