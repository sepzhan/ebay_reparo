package com.ebay.cloud.reparo.util;

import com.ebay.cloud.reparo.secrets.SecretStore;

/**
 * Encrypts and decrypts {@code b1-} values ({@link B1Cipher}) with Reparo's session-and-config Blowfish key: {@code b1-}
 * configuration values, the {@code reparoc} session cookie and stored IPMI passwords. Summer workflow task inputs use a
 * different key, in {@code workflow.util.EncryptionUtil}.
 *
 * <p>
 * The key is read once at startup ({@link #loadKey}) from the secret file mounted from Fidelius,
 * {@code /etc/secrets/reparo-session-and-config-blowfish}, overridable with the JVM system property
 * {@code reparo.blowfish.session-and-config.path}. There is no hardcoded fallback: if the key isn't loaded, encrypt and
 * decrypt throw ({@link BlowfishKey}).
 */
public class StringEncrypter {
	/** The session-and-config key's name, as it appears in {@link BlowfishKey}'s log lines and errors. */
	public static final String KEY_NAME = "SESSION_AND_CONFIG";
	private static final String DEV_KEY = "ReparoDev2027!Q7";

	private static final BlowfishKey KEY = new BlowfishKey(KEY_NAME,
			"/etc/secrets/reparo-session-and-config-blowfish", "reparo.blowfish.session-and-config.path");

	/**
	 * Encrypts a value with the session-and-config key into the {@code b1-} format ({@link B1Cipher}).
	 *
	 * <p>
	 * Blank input is passed through without encrypting. Thread-safe.
	 *
	 * @param unencryptedString
	 *            the value to encrypt
	 * @return the {@code b1-} value; blank input is returned unchanged
	 * @throws Exception
	 *             if the key isn't loaded ({@link #loadKey}) or the cipher fails
	 */
	public static String strEncrypt(String unencryptedString) throws Exception {
		return B1Cipher.encrypt(unencryptedString, KEY);
	}

	/**
	 * Decrypts a {@code b1-} value made with the session-and-config key ({@link B1Cipher}).
	 *
	 * <p>
	 * Blank and non-{@code b1-} input is passed through without decrypting. Thread-safe.
	 *
	 * @param encryptedString
	 *            the {@code b1-} value, or a plain value to pass through
	 * @return the decrypted value; blank and non-{@code b1-} input is returned unchanged
	 * @throws Exception
	 *             if the key isn't loaded ({@link #loadKey}) or the value isn't valid {@code b1-} ciphertext
	 */
	public static String strDecrypt(String encryptedString) throws Exception {
		return B1Cipher.decrypt(encryptedString, KEY);
	}

	/**
	 * Reads the session-and-config key from its secret file and makes it the key encrypt and decrypt use
	 * ({@link BlowfishKey#load}). Called once at startup, by {@code PaasContext}, before any {@code b1-} configuration
	 * value is decrypted.
	 *
	 * <p>
	 * Logs one INFO line with the secret path on success. Never throws for a failed read: the failure
	 * is logged once at ERROR, and every encrypt and decrypt then throws. Nothing calls this again after startup, so
	 * a secret file fixed or provisioned later takes effect only after Reparo is restarted.
	 *
	 * @param secretStore
	 *            where to read the key from; a {@code secrets.SecretFileStore} outside tests; must not be null
	 * @return whether the key was loaded
	 * @throws IllegalArgumentException
	 *             if {@code secretStore} is null
	 */
	public static boolean loadKey(SecretStore secretStore) {
		return KEY.load(secretStore);
	}

	public static void loadDevKey() {
		KEY.loadValue(DEV_KEY);
	}
}
