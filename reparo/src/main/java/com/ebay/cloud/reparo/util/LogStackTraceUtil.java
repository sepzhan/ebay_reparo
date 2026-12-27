package com.ebay.cloud.reparo.util;

public class LogStackTraceUtil {
	public static String logCurrentStackTrace() {
		try {
			StackTraceElement[] st = Thread.currentThread().getStackTrace();
			if (st == null) {
				LOG.ERROR(LogStackTraceUtil.class, "Failed to log Thread.currentThread().getStackTrace()");
				return "";
			}
			StringBuffer sbf = new StringBuffer();
			// Only 6 elements
			Integer index = 0;
			for (StackTraceElement e : st) {
				if (sbf.length() > 0) {
					sbf.append(" <- ");
					sbf.append(System.getProperty("line.separator"));
				}
				sbf.append(java.text.MessageFormat.format("{0}.{1}() {2}", e.getClassName(), e.getMethodName(),
						e.getLineNumber()));
				index++;
				if (index >= 6) {
					break;
				}
			}
			LOG.INFO(LogStackTraceUtil.class, sbf.toString());
			return sbf.toString();
		} catch (Exception e) {
			LOG.ERROR(LogStackTraceUtil.class, e, "Failed to log Current Stack Trace");
		}
		return "";
	}
}
