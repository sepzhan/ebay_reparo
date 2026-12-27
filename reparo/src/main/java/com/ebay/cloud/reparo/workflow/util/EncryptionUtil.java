package com.ebay.cloud.reparo.workflow.util;

import com.ebay.cloud.reparo.secrets.SecretStore;
import com.ebay.cloud.reparo.util.B1Cipher;
import com.ebay.cloud.reparo.util.BlowfishKey;

/**
 * Encrypts and decrypts Summer workflow task inputs as {@code b1-} values ({@link B1Cipher}). Summer encrypts with the
 * same key, so the output must stay byte-identical. Reparo's own session/config values use a different key, in
 * {@code util.StringEncrypter}.
 *
 * <p>
 * The task-input key is read once at startup ({@link #loadKey}) from the secret file mounted from Fidelius (the
 * secret Summer reads), {@code /etc/secrets/summer-reparo-task-input-blowfish}, overridable with the JVM system
 * property {@code reparo.blowfish.task-input.path}. There is no hardcoded fallback: if the key isn't loaded, the
 * task-input encrypt and decrypt throw ({@link BlowfishKey}).
 */
public class EncryptionUtil {
	/** The task-input key's name, as it appears in {@link BlowfishKey}'s log lines and errors. */
	public static final String KEY_NAME = "TASK_INPUT";

	private static final BlowfishKey KEY = new BlowfishKey(KEY_NAME,
			"/etc/secrets/summer-reparo-task-input-blowfish", "reparo.blowfish.task-input.path");

	/**
	 * Decrypts a {@code b1-} Summer task input made with the task-input key ({@link B1Cipher}).
	 *
	 * <p>
	 * Blank and non-{@code b1-} input is passed through without decrypting. Thread-safe.
	 *
	 * @param encryptedString
	 *            the {@code b1-} value, or a plain value to pass through
	 * @return the value decrypted with the task-input key; blank and non-{@code b1-} input is returned unchanged
	 * @throws Exception
	 *             if the key isn't loaded ({@link #loadKey}) or the value isn't valid {@code b1-} ciphertext
	 */
	public static String strDecrypt(String encryptedString) throws Exception {
		return B1Cipher.decrypt(encryptedString, KEY);
	}

	/**
	 * Decrypts a {@code b1-} value made with a caller-supplied key ({@link B1Cipher}).
	 *
	 * <p>
	 * Doesn't use the task-input key or its secret file. Thread-safe.
	 *
	 * @param encryptedString
	 *            the {@code b1-} value, or a plain value to pass through
	 * @param blowfishKey
	 *            the key; must not be empty when there is something to decrypt
	 * @return the value decrypted with {@code blowfishKey}; blank and non-{@code b1-} input is returned unchanged
	 * @throws Exception
	 *             if the value isn't valid {@code b1-} ciphertext
	 */
	public static String strDecrypt(String encryptedString, final String blowfishKey) throws Exception {
		return B1Cipher.decrypt(encryptedString, () -> B1Cipher.keySpec(blowfishKey));
	}

	/**
	 * Encrypts a Summer task input with the task-input key into the {@code b1-} format ({@link B1Cipher}).
	 *
	 * <p>
	 * Blank input is passed through without encrypting. Thread-safe.
	 *
	 * @param unencryptedString
	 *            the value to encrypt
	 * @return the {@code b1-} value under the task-input key; blank input is returned unchanged
	 * @throws Exception
	 *             if the key isn't loaded ({@link #loadKey}) or the cipher fails
	 */
	public static String strEncrypt(String unencryptedString) throws Exception {
		return B1Cipher.encrypt(unencryptedString, KEY);
	}

	/**
	 * Encrypts a value with a caller-supplied key into the {@code b1-} format ({@link B1Cipher}).
	 *
	 * <p>
	 * Doesn't use the task-input key or its secret file. Thread-safe.
	 *
	 * @param unencryptedString
	 *            the value to encrypt
	 * @param blowfishKey
	 *            the key; must not be empty when there is something to encrypt
	 * @return the {@code b1-} value under {@code blowfishKey}; blank input is returned unchanged
	 * @throws Exception
	 *             if the cipher fails
	 */
	public static String strEncrypt(String unencryptedString, final String blowfishKey) throws Exception {
		return B1Cipher.encrypt(unencryptedString, () -> B1Cipher.keySpec(blowfishKey));
	}

	/**
	 * Reads the task-input key from its secret file and makes it the key the task-input encrypt and decrypt use
	 * ({@link BlowfishKey#load}). Called once at startup, by {@code PaasContext}.
	 *
	 * <p>
	 * Logs one INFO line with the secret path on success. Never throws for a failed read: the failure
	 * is logged once at ERROR, and every task-input encrypt and decrypt then throws. Nothing calls this again after
	 * startup, so a secret file fixed or provisioned later takes effect only after Reparo is restarted. The
	 * caller-supplied-key overloads are unaffected.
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
}
