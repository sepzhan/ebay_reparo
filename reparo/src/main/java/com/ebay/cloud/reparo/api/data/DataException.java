package com.ebay.cloud.reparo.api.data;

/**
 * <description>
 *
 * @author Narayanan Arunachalam
 * @version <version>
 */
public class DataException extends RuntimeException {
    public DataException(String message) {
        super(message);
    }

    public DataException(String message, Throwable cause) {
        super(message, cause);
    }
}
