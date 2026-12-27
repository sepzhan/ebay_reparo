package com.ebay.cloud.reparo.switchconfig;

public class InvalidPayloadException extends Exception {

	private static final long serialVersionUID = 8346908290509986163L;

	public InvalidPayloadException(String message) {
        super(message);
    }

    public InvalidPayloadException(String message, Throwable cause) {
        super(message, cause);
    }

}
