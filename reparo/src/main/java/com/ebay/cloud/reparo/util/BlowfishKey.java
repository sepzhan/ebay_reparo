package com.ebay.cloud.reparo.util;

import java.security.GeneralSecurityException;
import java.util.Objects;

import javax.crypto.spec.SecretKeySpec;

import org.apache.commons.lang.StringUtils;
import org.apache.commons.lang.exception.ExceptionUtils;
import org.jsoup.helper.Validate;

import com.ebay.cloud.reparo.secrets.SecretStore;
import com.ebay.cloud.reparo.secrets.SecretUnavailableException;

/**
 * One Blowfish key for the {@code b1-} format ({@link B1Cipher}), read from its secret. Outside unit tests the secret
 * is a file mounted from Fidelius under {@code /etc/secrets/...} and read by {@code secrets.SecretFileStore}. There is
 * no hardcoded fallback: until {@link #load} succeeds, every encrypt and decrypt with this key fails.
 *
 * <p>
 * {@link #load} runs once at startup (from {@code PaasContext}) and logs one line: INFO with the secret's path when
 * it was loaded, or ERROR if it couldn't be read or isn't a usable key. Nothing derived from the key value (not its
 * characters, a hash or its length) is ever logged. {@link #get} logs nothing, because it runs on hot paths
 * ({@code AuthFilter} decrypts the session cookie several times per request).
 *
 * <p>
 * Nothing reloads the key: a secret file that is provisioned or changed after startup takes effect only when Reparo
 * is restarted.
 *
 * <p>
 * The secret file's path defaults to the one passed to the constructor and can be overridden with a JVM system
 * property (e.g. {@code -Dreparo.blowfish.session-and-config.path=/path/to/key}), for local builds and environments
 * whose files are mounted elsewhere.
 *
 * <p>
 * Thread-safe: {@link #load} runs once, on Tomcat's startup thread, and publishes the key spec with a single write to
 * one {@code volatile} field; the spec is never modified after. Request and job threads read that field once per
 * {@link #get}, so they see either no key or the complete one. No lock is needed: even concurrent loads would each
 * publish a complete key, and the last one would win.
 */
public final class BlowfishKey implements B1Cipher.KeySource {
	private final String keyName;
	private final String defaultSecretPath;
	private final String pathOverrideProperty;
	/** The loaded key, or null until {@link #load} succeeds. {@link SecretKeySpec} is not modified once built. */
	private volatile SecretKeySpec keySpec;

	/**
	 * Creates a key that is not loaded yet. Nothing is read, and the path isn't resolved, until {@link #load}.
	 *
	 * <p>
	 * The secret path is resolved on every {@link #load} (and in {@link #get}'s error message), not here: the
	 * {@code pathOverrideProperty} system property is read at that moment, so a startup script or test can set it
	 * after the owning class ({@link StringEncrypter}, {@code workflow.util.EncryptionUtil}) has been loaded.
	 *
	 * <p>
	 * The new instance is safe to share between threads immediately; it is normally held in a {@code static final}
	 * field of the class that owns the key.
	 *
	 * @param keyName
	 *            the name used in log lines and errors, e.g. {@code SESSION_AND_CONFIG}
	 * @param defaultSecretPath
	 *            where the key's secret lives when {@code pathOverrideProperty} isn't set, as the {@link SecretStore}
	 *            interprets it; the mounted file's absolute path, e.g.
	 *            {@code /etc/secrets/reparo-session-and-config-blowfish}
	 * @param pathOverrideProperty
	 *            the JVM system property that, when set to a non-blank value, replaces {@code defaultSecretPath}
	 * @throws IllegalArgumentException
	 *             if any argument is blank
	 */
	public BlowfishKey(String keyName, String defaultSecretPath, String pathOverrideProperty) {
		Validate.isTrue(StringUtils.isNotBlank(keyName), "keyName must not be blank");
		Validate.isTrue(StringUtils.isNotBlank(defaultSecretPath), "defaultSecretPath must not be blank");
		Validate.isTrue(StringUtils.isNotBlank(pathOverrideProperty), "pathOverrideProperty must not be blank");
		this.keyName = keyName;
		this.defaultSecretPath = defaultSecretPath;
		this.pathOverrideProperty = pathOverrideProperty;
	}

	/**
	 * Reads the key from its secret and makes it the key {@link #get} returns. Called once at startup; nothing calls
	 * it again, so a secret provisioned later is picked up only by a restart.
	 *
	 * <p>
	 * On success logs one INFO line naming the key and the secret path only; nothing derived from the value is
	 * logged. Never throws for a failed read: a missing, unreadable
	 * or blank secret ({@link SecretUnavailableException}), a value that isn't printable ASCII
	 * ({@link #requireAsciiPrintable}), or an unexpected RuntimeException from the store is logged at ERROR, with the
	 * cause, and the key stays as it was (unloaded on the first call), so encrypt and decrypt with it keep failing.
	 *
	 * @param secretStore
	 *            where to read the secret from; a {@code secrets.SecretFileStore} outside unit tests; must not be null
	 * @return whether the key was loaded
	 * @throws IllegalArgumentException
	 *             if {@code secretStore} is null
	 */
	public boolean load(SecretStore secretStore) {
		Validate.notNull(secretStore, "secretStore must not be null");
		String secretPath = secretPath();
		try {
			String keyValue = secretStore.getSecret(secretPath);
			loadValue(keyValue);
			LOG.INFO(BlowfishKey.class, "Loaded Blowfish key " + keyName + " from secret path=" + secretPath);
			return true;
		} catch (SecretUnavailableException | RuntimeException e) {
			LOG.ERROR(BlowfishKey.class, e, "Could not load Blowfish key " + keyName + " from secret path="
					+ secretPath + " (" + ExceptionUtils.getRootCauseMessage(e) + "); encrypting and decrypting "
					+ "with this key will fail until the secret is fixed and Reparo is restarted");
			return false;
		}
	}

	void loadValue(String keyValue) {
		requireAsciiPrintable(keyValue);
		keySpec = B1Cipher.keySpec(keyValue);
	}

	/**
	 * Returns the loaded key, for {@link B1Cipher} to encrypt or decrypt with.
	 *
	 * <p>
	 * Logs nothing (hot path); the reason the key is missing is in the startup ERROR from {@link #load}.
	 *
	 * @return the key spec read by the last successful {@link #load}
	 * @throws GeneralSecurityException
	 *             if the key was never loaded
	 */
	@Override
	public SecretKeySpec get() throws GeneralSecurityException {
		SecretKeySpec loaded = keySpec;
		if (Objects.isNull(loaded)) {
			throw new GeneralSecurityException("Blowfish key " + keyName + " is not loaded (secret path="
					+ secretPath() + "); see the startup log");
		}
		return loaded;
	}

	/**
	 * Rejects a key value that isn't printable ASCII.
	 *
	 * <p>
	 * {@code secrets.SecretFileStore} decodes the file as UTF-8, and {@link B1Cipher#keySpec} encodes the key back to
	 * UTF-8 bytes. For printable ASCII those bytes are the same in every ASCII-based charset, so existing {@code b1-}
	 * values keep decrypting and Summer, which shares the task-input key, derives the same key bytes. A non-ASCII key
	 * would only match if Summer also used UTF-8. Control characters are rejected too, since they are almost
	 * certainly a provisioning mistake. Both current keys are printable ASCII.
	 *
	 * @param keyValue
	 *            the value read from the secret; never null per the {@link SecretStore} contract
	 * @throws IllegalArgumentException
	 *             if {@code keyValue} is null or holds anything other than printable ASCII; the message never includes
	 *             the value or anything derived from it
	 */
	private void requireAsciiPrintable(String keyValue) {
		Validate.isTrue(StringUtils.isAsciiPrintable(keyValue), "Blowfish key " + keyName
				+ " holds characters other than printable ASCII");
	}

	/**
	 * Resolves where the key's secret lives.
	 *
	 * <p>
	 * The {@code pathOverrideProperty} system property if it is set and not blank, otherwise the default path. Read on
	 * each call rather than cached, so a test or a startup script can set it before {@link #load}.
	 *
	 * @return the secret path; never blank
	 */
	private String secretPath() {
		String override = System.getProperty(pathOverrideProperty);
		return StringUtils.isNotBlank(override) ? override.trim() : defaultSecretPath;
	}
}
