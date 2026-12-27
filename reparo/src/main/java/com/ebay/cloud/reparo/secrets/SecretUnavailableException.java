package com.ebay.cloud.reparo.secrets;

/**
 * A secret could not be read from a {@link SecretStore}. Messages name the path and the reason, never the value.
 */
public class SecretUnavailableException extends Exception {
	private static final long serialVersionUID = 1L;

	/**
	 * Creates the exception for a failure with no underlying cause (e.g. an empty secret file).
	 *
	 * <p>
	 * The message must name the path and the reason, never the secret value.
	 *
	 * @param message
	 *            what failed and for which path
	 */
	public SecretUnavailableException(String message) {
		super(message);
	}

	/**
	 * Creates the exception for a failure caused by another exception (e.g. an I/O error reading the secret file).
	 *
	 * <p>
	 * The message must name the path and the reason, never the secret value; the cause is kept for the log.
	 *
	 * @param message
	 *            what failed and for which path
	 * @param cause
	 *            the underlying failure
	 */
	public SecretUnavailableException(String message, Throwable cause) {
		super(message, cause);
	}
}
