package com.ebay.cloud.reparo.scheduler;

public class JobException extends Exception {

	private static final long serialVersionUID = 1955054852007007L;

	public JobException(String msg) {
		super(msg);
	}

	public JobException(String msg, Throwable cause) {
		super(msg, cause);
	}

}
