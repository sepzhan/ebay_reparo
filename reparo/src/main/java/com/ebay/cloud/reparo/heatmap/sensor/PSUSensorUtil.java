package com.ebay.cloud.reparo.heatmap.sensor;

import java.util.List;

import org.apache.commons.lang.StringUtils;

public final class PSUSensorUtil {

	private PSUSensorUtil() {
	}

	public static String getSensorName(String name) {
		if (StringUtils.isBlank(name)) {
			return name;
		}
		int start = name.indexOf("(");
		int end = name.indexOf(")");
		return start > 0 && end > start ? name.substring(start + 1, end) : name;
	}

	public static boolean isConfigured(List<String> configuredSensors, String sensorName) {
		String configuredSensorName = StringUtils.endsWithIgnoreCase(sensorName, "_VOUT")
				? StringUtils.removeEndIgnoreCase(sensorName, "_VOUT") + "_Status" : sensorName;
		for (String configuredSensor : configuredSensors) {
			if (StringUtils.containsIgnoreCase(configuredSensor, configuredSensorName)) {
				return true;
			}
		}
		return false;
	}

	public static boolean isHealthy(String sensorName, String status, String value) {
		if (StringUtils.isNotBlank(status) && !StringUtils.equalsIgnoreCase(status.trim(), "ok")) {
			return false;
		}
		if (StringUtils.containsIgnoreCase(value, "Failure detected")) {
			return false;
		}
		if (StringUtils.endsWithIgnoreCase(sensorName, "_VOUT")) {
			return !isZeroVoltage(value);
		}
		return !StringUtils.endsWithIgnoreCase(sensorName, "_Status") || StringUtils.isBlank(value)
				|| StringUtils.endsWithIgnoreCase(value.trim(), "Presence detected");
	}

	public static boolean isDefinitiveFailure(String sensorName, String value) {
		return StringUtils.endsWithIgnoreCase(sensorName, "_VOUT") && isZeroVoltage(value)
				|| StringUtils.containsIgnoreCase(value, "Failure detected")
				|| StringUtils.containsIgnoreCase(value, "Power Supply AC lost");
	}

	private static boolean isZeroVoltage(String value) {
		try {
			String voltage = StringUtils.removeEndIgnoreCase(StringUtils.trim(value), "Volts");
			return Double.parseDouble(StringUtils.trim(voltage)) == 0.0d;
		} catch (Exception ignore) {
			return false;
		}
	}
}