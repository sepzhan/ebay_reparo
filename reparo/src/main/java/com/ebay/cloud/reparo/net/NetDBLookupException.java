package com.ebay.cloud.reparo.net;

public class NetDBLookupException  extends Exception {

	private static final long serialVersionUID = -740176943875129425L;

	public NetDBLookupException(String message) {
        super(message);
    }

    public NetDBLookupException(String message, Throwable cause) {
        super(message, cause);
    }

}
