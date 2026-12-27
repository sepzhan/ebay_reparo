package com.ebay.cloud.reparo.fqdn;

public class DNSException  extends Exception {

	private static final long serialVersionUID = 1L;

	public DNSException(String message) {
        super(message);
    }

    public DNSException(String message, Throwable cause) {
        super(message, cause);
    }
}
