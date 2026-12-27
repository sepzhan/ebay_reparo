package com.ebay.cloud.reparo.workflow.tasks;

import java.util.Date;

import net.sf.json.JSONObject;

import org.apache.commons.lang3.StringUtils;
import org.apache.http.entity.StringEntity;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.index.IndexQueryUtil;
import com.ebay.cloud.reparo.ipmi.BMC;
import com.ebay.cloud.reparo.scheduler.JobException;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.workflow.WorkflowConstants;

@TaskDescription(description = "Perform one Flask API call to minios using this task.", outputExample = "\"Chassis Power is on\\\\n\"")
public class FlaskTask extends BaseTask {
	private static final int MAX_OUTPUT = PaasContext.getIntProperty("bmc.flask.maxOutput", 256);
	private static final int FLASK_EXECUTION_TIME_OUT = 3600;
	private static final String flaskUriFormat = PaasContext.getProperty("flask.uri.format",
			"http://%s:5000/minios/execute");

	@TaskInput(required = true, description = "Target Asset Id or minios IP")
	private String target;

	@TaskInput(required = false, description = "Flask request command in [type=command], such as \"local=ipmitool\". Current supported types: local, local_async, local_async_get, remote, remote_download and url.")
	private String command;

	@TaskInput(required = false, description = "Flask request args, such as \"power status\"")
	private String args;

	@TaskInput(required = false, alias = "timeout", description = "timeout of flask execution in seconds, default as 3600")
	private Integer timeout;

	@TaskInput(required = false, alias = "ignoreError", description = "whether to ignore to execution error, default as false")
	private boolean ignoreError = false;

	@Override
	public boolean validateInput(TaskContext taskContext) throws Exception {
		target = taskContext.getTaskStringFormProperty("target");
		command = taskContext.getTaskStringFormProperty("command");
		args = taskContext.getTaskStringFormProperty("args");
		try {
			timeout = Integer.parseInt(taskContext.getTaskStringFormProperty("timeout"));
			if (timeout <= 0) {
				timeout = FLASK_EXECUTION_TIME_OUT;
			}
		} catch (Exception e) {
			timeout = FLASK_EXECUTION_TIME_OUT;
		}
		try {
			ignoreError = Boolean.valueOf(taskContext.getTaskStringFormProperty("ignoreerror"));
		} catch (Exception e) {
			ignoreError = false;
		}

		if (StringUtils.isBlank(target)) {
			return false;
		}

		if (!StringUtils.isBlank(command)) {
			String[] commandSplit = StringUtils.split(command.trim(), "=");
			if (commandSplit.length != 2) {
				return false;
			}

			String type = commandSplit[0];
			if (!("local".equals(type) || "remote".equals(type) || "local_async".equals(type)
					|| "local_async_get".equals(type) || "remote_download".equals(type) || "url".equals(type)
					|| "url_download".equals(type))) {
				LOG.ERROR(this,
						"MINIOS Flask command must be local or remote or local_async or local_async_get or remote_download or url.");
				return false;
			}
		} else {
			command = "";
		}
		return true;
	}

	@Override
	public TaskExecutionResult process(TaskContext taskContext, TaskOutput taskOutput) throws JobException {
		TaskExecutionStatus taskExecutionStatus;
		String[] commandSplit = StringUtils.split(command.trim(), "=");
		String result = "";
		if ("local_async".equals(commandSplit[0])) {
			taskExecutionStatus = processLocalAsync(taskContext, taskOutput);
		} else {
			FlaskJobResult flaskJobResult = miniosFlask(taskContext, taskOutput);
			result = flaskJobResult.getResult();
			taskExecutionStatus = flaskJobResult.getTaskExecutionStatus();
		}
		if (ignoreError && taskExecutionStatus == TaskExecutionStatus.FAILED) {
			taskExecutionStatus = TaskExecutionStatus.COMPLETED;

		}
		return new TaskExecutionResult(taskExecutionStatus, result);

	}

	public TaskExecutionStatus processLocalAsync(TaskContext taskContext, TaskOutput taskOutput) throws JobException {
		JSONObject jsonResult = getWorkflowJobResult();
		String flaskJobIdKey = taskContext.getTaskDefinitionKey() + ":" + WorkflowConstants.FLASK_JOB_ID;
		if (!jsonResult.containsKey(flaskJobIdKey)) {
			FlaskJobResult flaskJobResult = miniosFlask(taskContext, taskOutput);
			if (TaskExecutionStatus.COMPLETED == flaskJobResult.getTaskExecutionStatus()) {
				String runId = flaskJobResult.getResult();
				if (StringUtils.isNotBlank(runId) && runId.length() > 2 && runId.startsWith("\"")
						&& runId.endsWith("\"")) {
					runId = runId.substring(1, runId.length() - 1);
				}
				setInWorkflowResult(flaskJobIdKey, runId);

				String flaskJobActiveTimeKey = taskContext.getTaskDefinitionKey() + ":"
						+ WorkflowConstants.FLASK_JOB_ACTIVE_TIME;
				setInWorkflowResult(flaskJobActiveTimeKey, (new Date()).getTime() / 1000);

				delayCheck(taskContext, runId);
				return TaskExecutionStatus.SCHEDULED;
			} else {
				taskOutput.setOutput(flaskJobResult.getResult());
				return flaskJobResult.getTaskExecutionStatus();
			}
		} else {
			String srcCommand = command;
			command = "local_async_get=" + jsonResult.getString(flaskJobIdKey);
			args = "exitcode";
			FlaskJobResult flaskJobResult = miniosFlask(taskContext, taskOutput);
			if (TaskExecutionStatus.COMPLETED == flaskJobResult.getTaskExecutionStatus()) {
				String exitCode = flaskJobResult.getResult();
				if (!StringUtils.isBlank(exitCode)) {
					exitCode = exitCode.substring(1, exitCode.length() - 3);
					try {
						int code = Integer.parseInt(exitCode);
						if (code == 0) {
							taskOutput.setOutput("[{\"Command\":\"" + srcCommand + " is done\"}]");
							return TaskExecutionStatus.COMPLETED;
						} else {
							taskOutput.setOutput(
									"[{\"Command\":\"" + srcCommand + " execution failed. Exitcode:" + code + "\"}]");
							return TaskExecutionStatus.FAILED;
						}
					} catch (Exception e) {
						if (delayCheck(taskContext, jsonResult.getString(flaskJobIdKey))) {
							return TaskExecutionStatus.SCHEDULED;
						} else {
							taskOutput.setOutput("[{\"Command\":\"" + srcCommand + " execution timeout.\"}]");
							return TaskExecutionStatus.FAILED;
						}
					}
				} else {
					taskOutput.setOutput("[{\"Command\":\"" + srcCommand
							+ " execution failed. Reason: Failed to get running status.\"}]");
					return TaskExecutionStatus.FAILED;
				}
			} else {
				taskOutput.setOutput(flaskJobResult.getResult());
				return flaskJobResult.getTaskExecutionStatus();
			}
		}
	}

	private Boolean delayCheck(TaskContext taskContext, String runId) {
		String flaskJobActiveTimeKey = taskContext.getTaskDefinitionKey() + ":"
				+ WorkflowConstants.FLASK_JOB_ACTIVE_TIME;

		JSONObject jsonResult = getWorkflowJobResult();
		final long activateTime = jsonResult.getLong(flaskJobActiveTimeKey);
		if (timeout > 0 && ((new Date()).getTime() / 1000) > activateTime + timeout) {
			changeWorkflowJobData(JobStatusEnum.EXECUTING,
					"Execution timeout(" + timeout + "s) for this case/step. Failing the job.");
			return false;
		}

		int inteval = PaasContext.getIntProperty("reparo.flask.validate.delay", 60);
		changeWorkflowJobData(JobStatusEnum.EXECUTING, "Async flask task in progress, wait to check in "
				+ Integer.toString(inteval) + " secs. runId: " + runId);
		delayWorkflowJob(inteval);
		return true;
	}

	private FlaskJobResult miniosFlask(TaskContext taskContext, TaskOutput taskOutput) {
		String err = "";
		String resp = "";
		try {
			String miniOsIp = target;
			if (Validator.isAsset(target)) {
				EntityResult result = StateServer.getInstance().asset(null, target, StateServer.SOURCE.DEFAULT);
				if (result == null || result.getTotalNum() != 1) {
					err = "Get asset information failed: " + miniOsIp;
					LOG.ERROR(this, err);
					return new FlaskJobResult(err, TaskExecutionStatus.FAILED);
				}
				Entity entity = result.getSingle();
				BMC bmc = new BMC(
						(entity.contains(StateConstants.RACKID) ? entity.get(StateConstants.RACKID)
								: IndexQueryUtil.getRackId(entity.getName())),
						target,
						(entity.contains(StateConstants.MANUFACTURER) ? entity.get(StateConstants.MANUFACTURER) : ""),
						(entity.contains(StateConstants.MAC) ? entity.get(StateConstants.MAC) : ""),
						(entity.contains(StateConstants.ETHMAC) ? entity.get(StateConstants.ETHMAC) : ""), null, null,
						null);
				miniOsIp = bmc.getETHMACIP();
			}

			if (!StringUtils.isBlank(miniOsIp)) {
				resp = miniosFlask(miniOsIp, command, args);
				if (StringUtils.isBlank(resp)) {
					err = "No response from minios flask service " + miniOsIp;
					LOG.ERROR(this, err);
					return new FlaskJobResult(err, TaskExecutionStatus.FAILED);
				} else {
					resp = (resp.length() > MAX_OUTPUT ? resp.substring(0, MAX_OUTPUT) + "..." : resp);
					return new FlaskJobResult(resp, TaskExecutionStatus.COMPLETED);
				}
			} else {
				err = "No IP for ETHMAC " + miniOsIp;
				LOG.ERROR(this, err);
				return new FlaskJobResult(err, TaskExecutionStatus.FAILED);
			}
		} catch (Exception e) {
			err = "Flask failure: " + e.getMessage();
			LOG.ERROR(this, err);
			return new FlaskJobResult(err, TaskExecutionStatus.FAILED);
		}
	}

	// Execute Flask command and return the response
	public String miniosFlask(final String ip, final String command, final String args) {
		if (StringUtils.isBlank(ip)) {
			return null;
		}
		if (StringUtils.isBlank(command)) {
			return getFlaskCommands(ip);
		}
		// Query: http://10.109.87.224:5000/minios/execute -d 'local=ipmitool'
		// -d 'args=bmc reset cold' "Sent cold reset command to MC\n"
		String flaskurl = String.format(flaskUriFormat, ip);
		String params = command;
		if (!StringUtils.isBlank(args)) {
			params += "&args=" + args;
		}
		LOG.DEBUG(this, "MiniOS Flask: " + flaskurl + "?" + params);
		try {
			StringEntity httpEntity = new StringEntity(params, "UTF-8");
			httpEntity.setContentType("application/x-www-form-urlencoded");

			String resp = NetworkUtil.perform(flaskurl, httpEntity, NetworkUtil.OpType.POST, null, null, null, null,
					null, NetworkUtil.DATA_TIMEOUT, false);
			if (StringUtils.isBlank(resp)) {
				return null;
			}
			return resp;
		} catch (Exception ex) {
			LOG.ERROR(this, "Flask failure: " + flaskurl + "?" + args + " Error: "
					+ (ex.getCause() != null ? ex.getCause().getMessage() : ex.getMessage()));
		}
		return null;
	}

	private String getFlaskCommands(final String ip) {
		if (StringUtils.isBlank(ip)) {
			return null;
		}
		String flaskurl = String.format(flaskUriFormat, ip);
		try {
			String resp = NetworkUtil.perform(flaskurl, 100);
			if (StringUtils.isBlank(resp)) {
				return null;
			}
			return resp;
		} catch (Exception ex) {
			LOG.ERROR(this, "Flask failure: " + flaskurl + " Error: "
					+ (ex.getCause() != null ? ex.getCause().getMessage() : ex.getMessage()));
		}
		return null;
	}

	public static class FlaskJobResult {
		private String result;
		private TaskExecutionStatus taskExecutionStatus;

		FlaskJobResult(String result, TaskExecutionStatus taskExecutionStatus) {
			this.result = result;
			this.taskExecutionStatus = taskExecutionStatus;
		}

		public String getResult() {
			return result;
		}

		public void setResult(String result) {
			this.result = result;
		}

		public TaskExecutionStatus getTaskExecutionStatus() {
			return taskExecutionStatus;
		}

		public void setTaskExecutionStatus(TaskExecutionStatus taskExecutionStatus) {
			this.taskExecutionStatus = taskExecutionStatus;
		}
	}
}
