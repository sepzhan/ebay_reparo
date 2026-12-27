package com.ebay.cloud.reparo.workflow.util;

import java.util.Map;

import org.apache.commons.lang3.StringUtils;

import com.ebay.cloud.reparo.util.LOG;

public class ValidateUtils {
	public static boolean containsKey(Map<String, Object> taskVariables, String key) {
		if (!taskVariables.containsKey(key)) {
			LOG.ERROR(ValidateUtils.class, "Task input validation failed, not contains input: \"" + key + "\"");
			return false;
		}
		return true;
	}

	public static boolean isBlank(Map<String, Object> taskVariables, String key) {
		if (!containsKey(taskVariables, key) || StringUtils.isBlank(taskVariables.get(key).toString())) {
			LOG.ERROR(ValidateUtils.class, "Task input validation failed, not contains input: \"" + key + "\"");
			return true;
		}
		return false;
	}

	public static boolean isNotBlank(Map<String, Object> taskVariables, String key) {
		return !isBlank(taskVariables, key);
	}
}
