package com.ebay.cloud.reparo.secrets;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.List;

import org.apache.commons.lang.StringUtils;

/**
 * Reads secrets from files mounted into the pod, e.g. {@code /etc/secrets/reparo-session-and-config-blowfish} — the
 * same source as {@code /etc/secrets/reparoadmin-password}. No network: nothing here talks to Fidelius or TrustFabric.
 *
 * <p>
 * Line breaks are dropped, as the existing {@code reparoadmin-password} read in {@code PaasContext} does (it joins
 * the file's lines), so a trailing newline in the mounted file is not part of the value.
 *
 * <p>
 * Stateless and thread-safe: every read opens and closes the file.
 */
public final class SecretFileStore implements SecretStore {

	/**
	 * Reads one mounted secret file.
	 *
	 * <p>
	 * Keeps the {@link SecretStore} contract: a missing, unreadable, empty or whitespace-only file (checked after
	 * dropping line breaks) is reported as a {@link SecretUnavailableException} naming the path and the reason, never
	 * the value; it never returns {@code null} or an empty string. A whitespace-only file counts as not provisioned,
	 * so it is reported as unavailable rather than compared as a (mismatching) key.
	 *
	 * @param path
	 *            absolute path of the secret file, e.g. {@code /etc/secrets/summer-reparo-task-input-blowfish}
	 * @return the file content with line breaks removed; never {@code null} or blank
	 * @throws SecretUnavailableException
	 *             if {@code path} is blank, or the file can't be read or holds only whitespace
	 */
	@Override
	public String getSecret(String path) throws SecretUnavailableException {
		if (StringUtils.isBlank(path)) {
			throw new SecretUnavailableException("Secret file path must not be blank");
		}
		String value = StringUtils.join(readLines(path), "");
		if (StringUtils.isBlank(value)) {
			throw new SecretUnavailableException("Secret file is empty or blank: path=" + path);
		}
		return value;
	}

	/**
	 * Reads every line of the secret file as UTF-8.
	 *
	 * <p>
	 * Wraps any I/O failure (missing file, no permission, a directory, bad encoding) so callers only see the
	 * declared {@link SecretUnavailableException}.
	 *
	 * @param path
	 *            absolute path of the secret file; not blank
	 * @return the file's lines without line terminators
	 * @throws SecretUnavailableException
	 *             if the file can't be read
	 */
	private static List<String> readLines(String path) throws SecretUnavailableException {
		try {
			return Files.readAllLines(Paths.get(path), StandardCharsets.UTF_8);
		} catch (IOException | RuntimeException e) {
			throw new SecretUnavailableException("Could not read secret file path=" + path, e);
		}
	}
}
