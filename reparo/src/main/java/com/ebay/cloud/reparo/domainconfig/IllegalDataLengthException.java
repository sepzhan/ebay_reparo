package com.ebay.cloud.reparo.domainconfig;

public class IllegalDataLengthException extends RuntimeException {
	private static final long serialVersionUID = 1L;

	public IllegalDataLengthException(String message) {
		super(message);
	}
}
