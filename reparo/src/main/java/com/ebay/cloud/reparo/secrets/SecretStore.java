package com.ebay.cloud.reparo.secrets;

/**
 * Read-only access to named secrets. Callers depend on this interface rather than on a particular source;
 * {@link SecretFileStore} reads mounted secret files, unit tests use an in-memory fake.
 */
public interface SecretStore {

	/**
	 * Reads one secret.
	 *
	 * @param path
	 *            where the secret lives, as the store interprets it; for {@link SecretFileStore} the absolute path of
	 *            the mounted file, e.g. {@code /etc/secrets/reparo-session-and-config-blowfish}
	 * @return the secret value; never {@code null} or empty
	 * @throws SecretUnavailableException
	 *             if the secret cannot be read or has no value
	 */
	String getSecret(String path) throws SecretUnavailableException;
}
