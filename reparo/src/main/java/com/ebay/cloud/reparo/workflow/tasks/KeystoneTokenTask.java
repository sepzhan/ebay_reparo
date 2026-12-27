package com.ebay.cloud.reparo.workflow.tasks;

import java.util.Map;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.auth.Authenticate;
import com.ebay.cloud.reparo.workflow.util.EncryptionUtil;

@TaskDescription(description = "Task used to generate one token from keystone", mockable = true, outputExample = "PKIZ_eJydWclyo8q2ne...")
public class KeystoneTokenTask extends BaseTask {

	@TaskInput(required = true, alias = "username", description = "user name")
	private String username;

	@TaskInput(required = true, alias = "password", description = "user password. Its suggested that use this link to encrypt the password: https://reparo.stratus.ebay.com/reparo/workflow/tasks#encrypt")
	private String password;

	private String plainPassword;

	@Override
	public boolean validateInput(TaskContext taskContext) throws Exception {
		username = taskContext.getTaskStringFormProperty("username");
		plainPassword = taskContext.getTaskStringFormProperty("password");
		password = plainPassword;
		plainPassword = plainPassword.startsWith("b1-") ? EncryptionUtil.strDecrypt(plainPassword) : plainPassword;
		return true;
	}

	@Override
	public TaskExecutionResult process(TaskContext taskContext, TaskOutput taskOutput) throws Exception {
		try {
			String userTenant = null;
			if (StringUtils.startsWith(username, "_")) {
				userTenant = username;
			}
			Map<String, String> tokenInfo = Authenticate.getKeystoneToken(userTenant, username, plainPassword, null, false,
					null);
			String token = tokenInfo.get("token");
			if (token == null) {
				throw new Exception(tokenInfo.containsKey("errorMessage") ? tokenInfo.get("errorMessage")
						: "Failed to generate for user: " + username);
			}
			return new TaskExecutionResult(TaskExecutionStatus.COMPLETED, token);
		} catch (Exception e) {
			return new TaskExecutionResult(TaskExecutionStatus.FAILED, e.getMessage());
		}
	}
}
