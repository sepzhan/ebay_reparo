package com.ebay.cloud.reparo.stateserver;

public class StateException extends Exception {

    public StateException(String message, Throwable cause) {
        super(message, cause);
    }

    public StateException(String message) {
        super(message);
    }
}
