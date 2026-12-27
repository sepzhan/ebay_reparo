package com.ebay.cloud.reparo.odb;

/**
 * <description>
 *
 * @author Narayanan Arunachalam
 * @version <version>
 */
public class ODBException extends RuntimeException {

    public ODBException(String message, Throwable cause) {
        super(message, cause);
    }

    public ODBException(String message) {
        super(message);
    }

}
