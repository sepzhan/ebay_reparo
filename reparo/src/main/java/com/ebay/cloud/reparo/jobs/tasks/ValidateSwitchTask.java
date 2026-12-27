package com.ebay.cloud.reparo.jobs.tasks;

import java.net.URL;
import java.util.ArrayList;
import java.util.Date;

import net.sf.json.JSONObject;

import org.apache.commons.httpclient.HttpStatus;
import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStateData;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.TaskStatusData;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.ConverterUtils;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.util.NetworkUtil.NetworkResponse;
import com.ebay.cloud.reparo.util.NetworkUtil.OpType;

public class ValidateSwitchTask {

	private static final RollingTimer Task = RollingTimer.getTimer(
			"JobsManager.validateSwitch", "Validate the newly added switches");

	public static Entity describe() {
		return DescribeUtils.describeStage("ValidateSwitches",
				Entity.NETDB_SERVICE,
				"Validates the newly added switches with the netdb");
	}
	//final String validationUrl = PaasContext.getProperty("nas.validation.url","/cgi-bin/validate.cgi?switch=");
	final int validationTimeout = PaasContext.getIntProperty("nas.validation.timeout",300);

	private enum SwitchValidationResult {
		FAILED_TO_CONNECT, CONFIGURED, FAILED, PENDING
	}

	public JobConstants.TASKSTATUS execute(JobContext ctx) throws Exception {
		RollingTimer rt = Task.copy();
		try{
			rt.start();
			final JobStateData jobStateData = ctx.getJobStateData();
			final JSONObject jsonResult = ctx.getJsonResult();
			String validationUrl = "http://" + jsonResult.getString(JobConstants.NRSERVER) + PaasContext.getProperty("nas.validation.url","/cgi-bin/validate.cgi?switch=");
			//String validationUrl = "http://" + "lvsisenets-69737.stratus.lvs.ebay.com" + PaasContext.getProperty("nas.validation.url","/cgi-bin/validate.cgi?switch=");
			LOG.INFO(ValidateSwitchTask.class, "validationUrl: " + validationUrl);
			final JSONObject jsonInput = ctx.getJsonInput();
			final String target = jsonInput.getString(JobConstants.TARGETS);
			if (StringUtils.isBlank(target)) {
				jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
				ctx.changeJobData(JobStatusEnum.ERROR, "No rack id/asset id found");
				ctx.setResult(jsonResult);
				return JobConstants.TASKSTATUS.ERROR;
			}
			
			if (!jsonResult.containsKey(JobConstants.ACTIVATE_TIME)) {
				 jsonResult.put(JobConstants.ACTIVATE_TIME, (new Date()).getTime() / 1000);
			}
			final long activateTime = Long.parseLong(jsonResult.getString(JobConstants.ACTIVATE_TIME));
			if(((new Date()).getTime() / 1000) > activateTime + Integer.parseInt(PaasContext.getProperty("nas.buildevent.timeout","7200"))) {
				 LOG.ERROR(this, "Timed out while waiting to validate switch");
				 jsonResult.put(JobConstants.REASON, FaultReport.FAULT.NETDB.toString());
				 ctx.changeJobData(JobStatusEnum.EXECUTING,"Timed out waiting to validate switch");
				 ctx.setResult(jsonResult);
				 return JobConstants.TASKSTATUS.TIMEOUT;
			}

			try {
				TaskStatusData[] tasks = jobStateData.getAllTaskStatuses();
				if (tasks == null || tasks.length == 0) {
					jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
					ctx.setResult(jsonResult);
					ctx.changeJobData(JobStatusEnum.ERROR, "No switches to configure");
					return JobConstants.TASKSTATUS.ERROR;
				} 
				ArrayList<String> faultySwitches = new ArrayList<String>();
				for (TaskStatusData task : tasks) {
					String device = task.getId();
					JSONObject taskData = (JSONObject)task.getResult();
					String bubble = taskData.containsKey(JobConstants.BUBBLE) ? 
							taskData.getString(JobConstants.BUBBLE) : null;
					if (device == null || bubble == null) {
						task.setEndTime(new Date());
						task.setAction(FaultReport.FAULT.STRATUSERROR.toString());
						task.updateStatus(JobStatusEnum.ERROR, "Failure retriving device or bubble from input: "+device);
						faultySwitches.add(device);
						continue;
					}
					String validationResponse =	validateSwitch(validationUrl, device,bubble);
					if(validationResponse == null || (!StringUtils.containsIgnoreCase(SwitchValidationResult.CONFIGURED.toString(),validationResponse)
							&& !StringUtils.containsIgnoreCase(SwitchValidationResult.PENDING.toString(),validationResponse))) {
						task.setEndTime(new Date());
						task.setAction(FaultReport.FAULT.NETDB.toString());
						task.updateStatus(JobStatusEnum.ERROR, "Failed to validate switch with: "+validationResponse);
						faultySwitches.add(device);
						LOG.ERROR(validationResponse, "Failed to validate switch with url: "+validationUrl+device+":"+bubble);
						continue;
					} else if (StringUtils.containsIgnoreCase(SwitchValidationResult.PENDING.toString(),validationResponse)) {
						LOG.INFO(this, "In pending status");
						return JobConstants.TASKSTATUS.IN_FLIGHT;
					}
					task.setEndTime(new Date());
            		task.updateStatus(JobStatusEnum.EXECUTING, "Switch configuration validated");
				}
				if (faultySwitches.size() > 0) {
            		jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                    ctx.changeJobData(JobStatusEnum.ERROR, "Failed validate: " 
                    		+ faultySwitches.toString());
                    jsonResult.put(JobConstants.CLOSE_TICKET, "False");
            	} else {
                    jsonResult.put(JobConstants.CLOSE_TICKET, "True");
            		ctx.changeJobData(JobStatusEnum.EXECUTING, "Finished validating all the switches");
            	}
            	ctx.setResult(jsonResult);
            	return faultySwitches.size() > 0 ? JobConstants.TASKSTATUS.ERROR : JobConstants.TASKSTATUS.COMPLETED;
			} catch (Exception e) {
				String message = "Failed to restart poller " + target;
				LOG.ERROR(this, e, message);
				jsonResult.put(JobConstants.REASON, FaultReport.FAULT.NETRANGER.toString());
				ctx.changeJobData(JobStatusEnum.ERROR, e, message);
				return JobConstants.TASKSTATUS.ERROR;
			}

		} finally {
			rt.stop();
		}
	}

	private String validateSwitch(String validationUrl, String deviceId, String bubble) throws Exception {

		if (deviceId == null || bubble == null) {
			return null;
		}

		URL validationURI = new URL(validationUrl+deviceId+":"+bubble);
		NetworkResponse response = NetworkUtil.call(validationURI, null, OpType.GET, null, null, null, null, null, validationTimeout);
		if (response==null || response.getStatusCode() != HttpStatus.SC_OK || response.getBody() == null) {
			return SwitchValidationResult.FAILED_TO_CONNECT.toString();
		}
		String responseString = response.getBody();
		LOG.INFO(this, responseString);
		JSONObject responseJson = ConverterUtils.convertToJSONObject(responseString);
		if (responseJson != null){
			String validationResult = responseJson.containsKey(JobConstants.SWITCH_VALIDATION_RESULT) ? 
					responseJson.getString(JobConstants.SWITCH_VALIDATION_RESULT) : null;
					if (validationResult == null || StringUtils.containsIgnoreCase(validationResult, "False")) {
						String responseMessage =  responseJson.containsKey(JobConstants.SWITCH_VALIDATION_MESSAGE) ? 
								responseJson.getString(JobConstants.SWITCH_VALIDATION_MESSAGE) : SwitchValidationResult.FAILED.toString();
						return responseMessage.length() > 256 ? responseMessage.substring(0, 256) : responseMessage;
					} if (StringUtils.containsIgnoreCase(validationResult, "True")) {
						return SwitchValidationResult.CONFIGURED.toString();
					} if (StringUtils.containsIgnoreCase(validationResult, "Pending")) {
						return SwitchValidationResult.PENDING.toString();
					}
		}
		return SwitchValidationResult.FAILED.toString();
	}

}
