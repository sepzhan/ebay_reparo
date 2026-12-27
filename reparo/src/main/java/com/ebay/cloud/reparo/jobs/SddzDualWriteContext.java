package com.ebay.cloud.reparo.jobs;

/**
 * Thread-local dual-write flag used to propagate SDDZ dual-write intent
 * from a parent job/task into any sub-job inputs created on the same thread.
 */
public final class SddzDualWriteContext {
	private static final ThreadLocal<Boolean> ENABLED = new ThreadLocal<Boolean>();

	private SddzDualWriteContext() {
	}

	public static void setEnabled(boolean enabled) {
		ENABLED.set(Boolean.valueOf(enabled));
	}

	public static boolean isEnabled() {
		Boolean val = ENABLED.get();
		return val != null && val.booleanValue();
	}

	public static void clear() {
		ENABLED.remove();
	}
}
