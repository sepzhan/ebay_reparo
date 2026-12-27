package com.ebay.cloud.reparo.workflow.tasks;

import java.util.UUID;

import com.ebay.cloud.reparo.workflow.util.JacksonUtil;
import org.apache.commons.lang3.StringUtils;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.esams.EsamsResponse;
import com.ebay.cloud.reparo.esams.EsamsRestClient;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.SSHManager;
import com.ebay.cloud.reparo.util.SSHManager.SSHResponse;
import com.ebay.cloud.reparo.util.StringEncrypter;
import com.ebay.cloud.reparo.workflow.WorkflowConstants;
import com.ebay.cloud.reparo.workflow.util.EncryptionUtil;

@TaskDescription(description = "SSH to target host, then execute given shell script.", mockable = true, outputExample = "lvs02_ceph_01")
public class ShellTask extends BaseTask {
	private static final Integer SSH_LOGIN_TIME_OUT = 30;
	private static final Integer SSH_LOGIN_RETRY_COUNT = 3;
	private static final Integer SSH_LOGIN_RETRY_MAX_COUNT = PaasContext
			.getIntProperty("workflow.tasks.shelltask.login.retry.max.count", 99);
	private static final Integer SSH_EXECUTION_TIME_OUT = 120;

	@TaskInput(required = true, description = "Target host where the script will be running")
	private String target;

	@TaskInput(required = true, alias = "script", description = "The shell script")
	private String scriptCommand;

	@TaskInput(required = true, alias = "username", description = "user used to ssh to the target")
	private String username;

	@TaskInput(required = false, alias = "password", description = "password of user, encrytion password only, DO NOT enter the plain password here. Use this link to encrypt the password: https://reparo.stratus.ebay.com/reparo/workflow/tasks#encrypt")
	private String password;

	@TaskInput(required = false, alias = "timeout", description = "timeout of script execution")
	private Integer timeout;

	@TaskInput(required = false, alias = "ignoreError", description = "whether to ignore to execution error, default as false")
	private boolean ignoreError = false;

	@TaskInput(required = false, alias = "privateKey", description = "private key for ssh user, DO NOT enter the plain private key here. Use this link to encrypt the password: https://reparo.stratus.ebay.com/reparo/workflow/tasks#encrypt")
	private String privateKey;

	@TaskInput(required = false, alias = "esamsNonKeyChannel", description = "Retrieve password from esams by the specified channel(nonkey). Reparo is in \"site\" zone in esams, grant the channel access to the application \"reparo\" before use this field. DO NOT enter the plain channel here. Use this link to encrypt the channel: https://reparo.stratus.ebay.com/reparo/workflow/tasks#encrypt")
	private String esamsNonKeyChannel;

	@TaskInput(required = false, alias = "includeExitCode", description = "includeExitCodeInOutput")
	private boolean includeExitCode = false;

	@TaskInput(required = false, alias = "useSudo", description = "use sudo to run script, true by default")
	private boolean useSudo = true;

	@TaskInput(required = false, alias = "loginRetryCount", description = "try count of login, the default value is 3")
	private Integer loginTryCount;

	private String plainPassword;
	private String plainPrivateKey;
	private String plainEsamsChannel;

	@Override
	public boolean validateInput(TaskContext taskContext) throws Exception {
		target = taskContext.getTaskStringFormProperty("target");
		scriptCommand = taskContext.getTaskStringFormProperty("script");
		username = taskContext.getTaskStringFormProperty("username");
		plainPassword = taskContext.getTaskStringFormProperty("password");
		plainPrivateKey = taskContext.getTaskStringFormProperty("privatekey");
		plainEsamsChannel = taskContext.getTaskStringFormProperty("esamsnonkeychannel");

		String includeExitCodeStr = taskContext.getTaskStringFormProperty("includeexitcode");
		if (StringUtils.isNotBlank(includeExitCodeStr)) {
			includeExitCode = Boolean.parseBoolean(includeExitCodeStr);
		}

		String useSudoStr = taskContext.getTaskStringFormProperty("usesudo");
		if (StringUtils.equalsIgnoreCase(useSudoStr, "false")) {
			useSudo = false;
		}

		// Current Only CRP and Ceph allowed to use the cloudadmin account.
		if (StringUtils.isBlank(username)
				&& (StringUtils.equalsIgnoreCase(taskContext.getProjectId(), WorkflowConstants.WORKFLOW_PROJECT_CRP_ID)
						|| StringUtils.equalsIgnoreCase(taskContext.getProjectId(),
								WorkflowConstants.WORKFLOW_PROJECT_CEPH_ID))) {
//			username = PaasContext.getProperty("c3.ssh.username", "cloudadmin");
//			plainPassword = PaasContext.getProperty("c3.ssh.password", "b1-E440C3640B01F4CA0BFA0BF35F3B7C71");
//			plainPassword = StringEncrypter.strDecrypt(plainPassword);

		} else {
			password = plainPassword;
			privateKey = plainPrivateKey;
			esamsNonKeyChannel = plainEsamsChannel;
			if (StringUtils.isNotBlank(password)) {
				plainPassword = plainPassword.startsWith("b1-") ? EncryptionUtil.strDecrypt(plainPassword)
						: plainPassword;
			}
			plainPrivateKey = EncryptionUtil.strDecrypt(plainPrivateKey);
			plainEsamsChannel = EncryptionUtil.strDecrypt(plainEsamsChannel);
		}

		LOG.DEBUG(this, "username is " + username);

		try {
			ignoreError = Boolean.valueOf(taskContext.getTaskStringFormProperty("ignoreerror"));
		} catch (Exception e) {
			ignoreError = false;
		}

		try {

			timeout = Integer.parseInt(taskContext.getTaskStringFormProperty("timeout"));
			if (timeout <= 0) {
				timeout = SSH_EXECUTION_TIME_OUT;
			}
		} catch (Exception e) {
			timeout = SSH_EXECUTION_TIME_OUT;
		}

		try {
			String loginTryCountStr = taskContext.getTaskStringFormProperty("logintrycount");
			if (StringUtils.isNotBlank(loginTryCountStr)) {
				loginTryCount = Integer.parseInt(loginTryCountStr);
				if (loginTryCount <= 0) {
					loginTryCount = SSH_LOGIN_RETRY_COUNT;
				} else if (loginTryCount > SSH_LOGIN_RETRY_MAX_COUNT) {
					loginTryCount = SSH_LOGIN_RETRY_MAX_COUNT;
				}
			} else {
				loginTryCount = SSH_LOGIN_RETRY_COUNT;
			}

		} catch (Exception e) {
			loginTryCount = SSH_LOGIN_RETRY_COUNT;
		}

		return validateRequiredInputs(taskContext);
	}

	@Override
	public TaskExecutionResult process(TaskContext taskContext, TaskOutput taskOutput) {
		TaskExecutionResult result = executeInternal(taskContext, taskOutput);
		if (ignoreError) {
			result.setStatus(TaskExecutionStatus.COMPLETED);
		}
		return result;
	}

	private TaskExecutionResult executeInternal(TaskContext taskContext, TaskOutput taskOutput) {
		String result = "";
		TaskExecutionStatus status = TaskExecutionStatus.UNKNOWN;

		String script = scriptCommand + ";";
		SSHManager sshManager = getSSHManager(target);
		if (sshManager == null) {
			result = "Failed to create SSHManager to " + target;
			LOG.ERROR(this, result);
			status = TaskExecutionStatus.FAILED;
			return new TaskExecutionResult(status, result);
		}

		String tmpScriptFile = "/tmp/" + ".script_" + UUID.randomUUID().toString() + ".sh";
		String mark = "END";

		String preCmd = "sleep 0.01s; cat > " + tmpScriptFile + " <<\"" + mark + "\"\n";
		// remove the temp file at the end of process
		preCmd += script + "\n" + mark;

		LOG.DEBUG(this, preCmd);
		SSHResponse resp = null;
		boolean loginSuccess = false;

		try {
			if (login(sshManager, target)) {
				loginSuccess = true;

				resp = sshManager.sendCommand(preCmd, timeout, useSudo);
				if (resp == null || resp.getExitStatus() == -1) {
					LOG.ERROR(this, "Failed to get response from " + target);
					result = "Failed to get response from " + target;
					status = TaskExecutionStatus.FAILED;
					return new TaskExecutionResult(status, result);
				}
				preCmd = "chmod a+x " + tmpScriptFile;

				resp = sshManager.sendCommand(preCmd, timeout, useSudo);
				if (resp == null || resp.getExitStatus() == -1) {
					LOG.ERROR(this, "Failed to get response from " + target);
					result = "Failed to get response from " + target;
					status = TaskExecutionStatus.FAILED;
					return new TaskExecutionResult(status, result);
				}
				String executeCmd = tmpScriptFile + ";";
				resp = sshManager.sendCommand(executeCmd, timeout, useSudo);
				if (resp == null || resp.getExitStatus() == -1) {
					LOG.ERROR(this, "Failed to get response from " + target);
					result = "Failed to get response from " + target;
					status = TaskExecutionStatus.FAILED;
					return new TaskExecutionResult(status, result);
				}

				if (includeExitCode) {
					result = JacksonUtil.toJSon(resp);
				} else {
					if (StringUtils.isBlank(resp.getResponse()) && StringUtils.isBlank(resp.getErrorMessage())) {
						LOG.INFO(this, "No output from " + target + ",response code is " + resp.getExitStatus());
						result = "No output from " + target + ",response code is " + resp.getExitStatus();
					} else {
						result = resp.getResponse();
						if (StringUtils.isNotBlank(result)) {
							result += "\n";
						}
						result += StringUtils.isNotBlank(resp.getErrorMessage()) ? " ERROR : " + resp.getErrorMessage()
								: "";
					}
				}
				status = resp.getExitStatus() > 0 ? TaskExecutionStatus.FAILED : TaskExecutionStatus.COMPLETED;

				return new TaskExecutionResult(status, result);

			} else {
				LOG.ERROR(this, "Failed to log in " + target);
				result = "Failed to log in " + target;
				status = TaskExecutionStatus.FAILED;
				return new TaskExecutionResult(status, result);

			}
		} catch (Exception e) {
			result = "Failed to execute command to " + target;
			status = TaskExecutionStatus.FAILED;
			LOG.ERROR(this, e, result);
			return new TaskExecutionResult(status, result + ", details: " + e.getMessage());
		} finally {
			if (loginSuccess) {
				try {
					String removeCmd = "rm " + tmpScriptFile;
					sshManager.sendCommand(removeCmd, timeout, useSudo);
				} catch (Exception e) {
					LOG.ERROR(this, e.getMessage());
				}
			}

			sshManager.logout();
		}
	}

	private boolean login(SSHManager sshManager, String target) throws InterruptedException {
		int retry = loginTryCount;
		while (retry > 0) {
			if (sshManager.login(SSH_LOGIN_TIME_OUT)) {
				break;
			}
			retry--;
			if (retry <= 0) {
				LOG.ERROR(this, "Failed to login host: " + target);
				return false;
			}
			Thread.sleep(1000);
		}
		return true;
	}

	public SSHManager getSSHManager(String fqdn) {
		if (StringUtils.isBlank(fqdn)) {
			throw new IllegalArgumentException("fqdn is null");
		}

		try {
			if (StringUtils.isBlank(username) || (StringUtils.isBlank(plainPassword)
					&& StringUtils.isBlank(plainEsamsChannel) && StringUtils.isBlank(privateKey))) {
				throw new IllegalArgumentException("username and password/esamsNonKeyChannel/privateKey is empty");
			}
			SSHManager ssh = null;
			if (StringUtils.isNotBlank(plainPassword)) {
				LOG.DEBUG(this, "SSHing to " + fqdn + " using username: " + username + "password: ***");
				ssh = new SSHManager(username, plainPassword, fqdn);
			} else if (StringUtils.isNotBlank(plainEsamsChannel)) {
				LOG.DEBUG(this, "SSHing to " + fqdn + " using username: " + username + "password: ***");

				EsamsResponse esamsResponse = EsamsRestClient.instance().getNonKey(plainEsamsChannel);
				if (esamsResponse.getErrorType() != EsamsResponse.ERROR_TYPE.NONE) {
					throw new IllegalArgumentException("Failed to retrieve password from esams channel: "
							+ esamsNonKeyChannel + ", details: " + esamsResponse.getErrorMessage());
				}
				ssh = new SSHManager(username, esamsResponse.getValue(), fqdn);
			} else if (StringUtils.isNotBlank(plainPrivateKey)) {
				LOG.DEBUG(this, "SSHing to " + fqdn + " using username: " + username + "privatekey: ***");
				ssh = new SSHManager(username, null, fqdn);
				ssh.setBytesKey(plainPrivateKey);
			}

			String socksProxyHost = PaasContext.getProperty("socks.proxy.host");
			String socksProxyPort = PaasContext.getProperty("socks.proxy.port");
			if (!StringUtils.isBlank(socksProxyHost)) {
				ssh.setSocksProxy(socksProxyHost, Integer.parseInt(socksProxyPort));
			}
			return ssh;
		} catch (Exception e) {
			LOG.ERROR(this, "Failure SSHing to server using SSH key: " + " Error: "
					+ (e.getCause() != null ? e.getCause().getMessage() : e.toString()));
		}
		return null;
	}
}
