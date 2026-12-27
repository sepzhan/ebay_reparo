package com.ebay.cloud.reparo.exception;

/**
 * Created by youji on 3/21/17.
 */

/**
 * This class is mainly used for service unavailable exception.
 * Such as :
 *  1. nova compute service can not found.
 *  2. xxx service url not found.
 */
public class DependencyServiceUnavailableException extends Exception {
    private String message;

    /**
     * @param msg error message to metion this exception.
     */
    public DependencyServiceUnavailableException(final String msg) {
        super(msg);
        message = msg;
    }
}
