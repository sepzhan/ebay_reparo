package com.ebay.cloud.reparo.util;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Arrays;

import javax.crypto.Cipher;
import javax.crypto.spec.SecretKeySpec;

import org.apache.commons.lang.StringUtils;
import org.jsoup.helper.Validate;

/**
 * The legacy {@code b1-} format shared by {@link StringEncrypter} and {@code workflow.util.EncryptionUtil}:
 * Blowfish/ECB/NoPadding, padded with {@code X} to a multiple of 8 bytes, Base16-encoded, prefixed {@code b1-}.
 * Summer uses the same format, so the output must stay byte-identical.
 *
 * <p>
 * Values are converted with the JVM's default charset, as the pre-{@code B1Cipher} code did ({@code getBytes()} /
 * {@code new String(bytes)}), so every value stored before, including non-ASCII ones on a JVM whose default isn't
 * UTF-8, still decrypts to the same string. Moving values to a fixed charset is a format change Summer must adopt
 * too. Keys are always converted with UTF-8 ({@link #keySpec}).
 *
 * <p>
 * Format limitation: padding is indistinguishable from real trailing {@code X} characters, so decryption drops every
 * trailing {@code X} of the original value (e.g. {@code "passX"} decrypts to {@code "pass"}). Fixing that needs a new
 * format that Summer adopts too; until then, don't encrypt values that can end in {@code X}.
 */
public final class B1Cipher {
	private static final String ENCRYPTED_PREFIX = "b1-";
	private static final int BLOCK_SIZE_BYTES = 8;
	private static final byte PADDING_BYTE = 'X';

	/** Supplies the key; resolved only when there is something to encrypt or decrypt. */
	public interface KeySource {

		/**
		 * Resolves the Blowfish key for one encrypt or decrypt.
		 *
		 * <p>
		 * Called at most once per {@link B1Cipher#encrypt}/{@link B1Cipher#decrypt} call, and not at all for input
		 * that is passed through unchanged.
		 *
		 * @return the key spec to initialize the cipher with
		 * @throws GeneralSecurityException
		 *             if the key cannot be produced
		 */
		SecretKeySpec get() throws GeneralSecurityException;
	}

	/**
	 * Not instantiable: {@code B1Cipher} is a stateless format helper with static methods only.
	 */
	private B1Cipher() {
	}

	/**
	 * Encrypts a value into the {@code b1-} format: Blowfish/ECB/NoPadding over the value's bytes, padded with
	 * {@code X} to a multiple of 8 bytes, Base16-encoded and prefixed {@code b1-}.
	 *
	 * <p>
	 * Blank input (null, empty or whitespace only) is returned unchanged and the key is never resolved, so
	 * {@code key} sees only real encryptions. Values ending in {@code X} don't round-trip (see the class comment).
	 *
	 * @param unencryptedString
	 *            the value to encrypt
	 * @param key
	 *            supplies the key; must not be null when there is something to encrypt
	 * @return the {@code b1-} value, or {@code unencryptedString} unchanged if it is blank
	 * @throws GeneralSecurityException
	 *             if the key can't be resolved or the cipher fails
	 */
	public static String encrypt(String unencryptedString, KeySource key) throws GeneralSecurityException {
		if (StringUtils.isBlank(unencryptedString)) {
			return unencryptedString;
		}
		Validate.notNull(key, "key must not be null");

		Cipher cipher = cipher(Cipher.ENCRYPT_MODE, key.get());
		return ENCRYPTED_PREFIX + Base16.encode(cipher.doFinal(padToBlockSize(unencryptedString.getBytes(charset()))));
	}

	/**
	 * Decrypts a {@code b1-} value and strips the {@code X} padding.
	 *
	 * <p>
	 * Blank input and input without the {@code b1-} prefix (a plain, unencrypted value) are returned unchanged and
	 * the key is never resolved, so callers can pass configuration values through whether or not they are
	 * encrypted.
	 *
	 * @param encryptedString
	 *            the {@code b1-} value, or a plain value to pass through
	 * @param key
	 *            supplies the key; must not be null when there is something to decrypt
	 * @return the decrypted value, or {@code encryptedString} unchanged if it is blank or not {@code b1-}
	 * @throws GeneralSecurityException
	 *             if the key can't be resolved, or the value isn't valid {@code b1-} ciphertext (e.g. its length is
	 *             not a whole number of 8-byte blocks)
	 */
	public static String decrypt(String encryptedString, KeySource key) throws GeneralSecurityException {
		if (StringUtils.isBlank(encryptedString) || !encryptedString.startsWith(ENCRYPTED_PREFIX)) {
			return encryptedString;
		}
		Validate.notNull(key, "key must not be null");

		Cipher cipher = cipher(Cipher.DECRYPT_MODE, key.get());
		byte[] decrypted = cipher.doFinal(Base16.decode(encryptedString.substring(ENCRYPTED_PREFIX.length())));
		return StringUtils.stripEnd(new String(decrypted, charset()), String.valueOf((char) PADDING_BYTE));
	}

	/**
	 * Builds a Blowfish key spec from a key string.
	 *
	 * <p>
	 * Always uses UTF-8, so the key bytes don't depend on the JVM's default charset. For an ASCII key, UTF-8 gives the
	 * same bytes as every ASCII-based default charset the pre-{@code B1Cipher} code may have used, so existing
	 * {@code b1-} values keep decrypting and the output stays byte-identical with Summer. Both Reparo keys are
	 * printable ASCII ({@code BlowfishKey} rejects anything else).
	 *
	 * @param key
	 *            the key; must not be null or empty
	 * @return the key spec
	 * @throws IllegalArgumentException
	 *             if {@code key} is null or empty
	 */
	public static SecretKeySpec keySpec(String key) {
		Validate.isTrue(StringUtils.isNotEmpty(key), "Blowfish key must not be empty");
		return new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), "Blowfish");
	}

	/**
	 * Pads {@code plain} with {@code X} bytes up to the next multiple of the 8-byte Blowfish block size.
	 *
	 * <p>
	 * Pads on the byte length, not the character length: a multi-byte character would otherwise leave a partial block
	 * and fail NoPadding with IllegalBlockSizeException. For every value that encrypted before (where the character and
	 * byte counts lead to the same padding) the output is unchanged.
	 *
	 * @param plain
	 *            the value's bytes
	 * @return {@code plain} itself if it is already a whole number of blocks, otherwise a padded copy
	 */
	private static byte[] padToBlockSize(byte[] plain) {
		int remainder = plain.length % BLOCK_SIZE_BYTES;
		if (remainder == 0) {
			return plain;
		}
		byte[] padded = Arrays.copyOf(plain, plain.length + BLOCK_SIZE_BYTES - remainder);
		Arrays.fill(padded, plain.length, padded.length, PADDING_BYTE);
		return padded;
	}

	/**
	 * The charset used to turn values into bytes and back. Keys use UTF-8 instead ({@link #keySpec}).
	 *
	 * <p>
	 * The JVM's default charset, read on each call like {@code getBytes()} did rather than cached at class load, so
	 * the output stays byte-identical with existing {@code b1-} values and with Summer.
	 *
	 * @return the JVM's default charset
	 */
	private static Charset charset() {
		return Charset.defaultCharset();
	}

	/**
	 * Creates a Blowfish/ECB/NoPadding cipher initialized for one operation.
	 *
	 * <p>
	 * A new instance on every call, because {@link Cipher} is not thread-safe and encrypt/decrypt run concurrently on
	 * request and job threads.
	 *
	 * @param mode
	 *            {@link Cipher#ENCRYPT_MODE} or {@link Cipher#DECRYPT_MODE}
	 * @param key
	 *            the key spec
	 * @return the initialized cipher
	 * @throws GeneralSecurityException
	 *             if Blowfish is unavailable or the key is invalid
	 */
	private static Cipher cipher(int mode, SecretKeySpec key) throws GeneralSecurityException {
		Cipher cipher = Cipher.getInstance("Blowfish/ECB/NoPadding");
		cipher.init(mode, key);
		return cipher;
	}
}
