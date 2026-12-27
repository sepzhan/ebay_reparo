package com.ebay.cloud.reparo.auth;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.math.BigInteger;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.security.interfaces.RSAPublicKey;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Local macOS TrustFabric v4 token provider using a CloudSec-bound code grant.
 */
public final class LocalDpopTokenProvider implements AutoCloseable {

    private static final Logger LOGGER = LoggerFactory.getLogger(LocalDpopTokenProvider.class);
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final Pattern PEM_CERTIFICATE = Pattern.compile(
            "-----BEGIN CERTIFICATE-----\\s*([A-Za-z0-9+/=\\s]+)-----END CERTIFICATE-----");
    private static final Base64.Encoder BASE64_URL_ENCODER = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder BASE64_URL_DECODER = Base64.getUrlDecoder();

    private static final String DEFAULT_APPLICATION = "reparotess";
    private static final String DEFAULT_ENVIRONMENT = "dev";
    private static final String DEFAULT_TOKEN_ENDPOINT = "https://trustfabricqa.vip.ebay.com/v4/token";
    private static final String DEFAULT_SYSTEM_KEYCHAIN = "/Library/Keychains/System.keychain";
        private static final String DEFAULT_CLOUDSEC_EXECUTABLE = "cloudsec";
        private static final String[] DEFAULT_CLOUDSEC_DIRECTORIES = {
            "/usr/local/bin", "/opt/homebrew/bin"
        };
    private static final long TOKEN_ENDPOINT_PROOF_LIFETIME_SECONDS = 300L;
    private static final long RESOURCE_PROOF_LIFETIME_SECONDS = 120L;
    private static final long MINIMUM_TOKEN_VALIDITY_MILLIS = 5000L;
    private static final long REFRESH_CHECK_INTERVAL_SECONDS = 30L;
    private static final int PROCESS_TIMEOUT_SECONDS = 30;
    private static final int HTTP_TIMEOUT_MILLIS = 30000;

    private static volatile LocalDpopTokenProvider instance;

    private final Path authorizationCodePath;
    private final String clientId;
    private final String tokenEndpoint;
    private final String cloudsecExecutable;
    private final String certificateName;
    private final String keychainPath;
    private final ScheduledExecutorService refreshExecutor;
        private final Map<String, X509Certificate> signingCertificates =
            new ConcurrentHashMap<String, X509Certificate>();

    private volatile TokenState tokenState;
    private volatile boolean initialized;

    public LocalDpopTokenProvider(Path authorizationCodePath, String clientId,
            String tokenEndpoint, String cloudsecExecutable, String certificateName,
            String keychainPath) {
        this.authorizationCodePath = authorizationCodePath;
        this.clientId = requireText(clientId, "clientId");
        this.tokenEndpoint = requireText(tokenEndpoint, "tokenEndpoint");
        this.cloudsecExecutable = resolveCloudsecExecutable(cloudsecExecutable);
        this.certificateName = requireText(certificateName, "certificateName");
        this.keychainPath = requireText(keychainPath, "keychainPath");
        this.refreshExecutor = Executors.newSingleThreadScheduledExecutor(new ThreadFactory() {
            @Override
            public Thread newThread(Runnable runnable) {
                Thread thread = new Thread(runnable, "local-dpop-token-refresh");
                thread.setDaemon(true);
                return thread;
            }
        });
    }

    /**
     * Creates a provider from JVM properties suitable for local Reparo development.
     */
    public static LocalDpopTokenProvider createFromSystemProperties() {
        String application = System.getProperty("trustfabric.v4.application", DEFAULT_APPLICATION);
        String environment = System.getProperty("trustfabric.v4.environment", DEFAULT_ENVIRONMENT);
        String hostname = getHostname();
        String defaultClientId = String.format("ou=%s+l=%s,o=%s,dc=device,dc=ebay,dc=com",
                hostname, environment, application);
        String defaultGrantPath = Paths.get(System.getProperty("user.home"), ".appdata", ".cloudsec",
                "trustfabric", application, "authorization_code.json").toString();

        return new LocalDpopTokenProvider(
                Paths.get(System.getProperty("trustfabric.v4.authorizationCodePath", defaultGrantPath)),
                System.getProperty("trustfabric.v4.clientId", defaultClientId),
                System.getProperty("trustfabric.v4.tokenEndpoint", DEFAULT_TOKEN_ENDPOINT),
                System.getProperty("trustfabric.v4.cloudsecExecutable", DEFAULT_CLOUDSEC_EXECUTABLE),
                System.getProperty("trustfabric.v4.certificateName", hostname),
                System.getProperty("trustfabric.v4.keychainPath", DEFAULT_SYSTEM_KEYCHAIN));
    }

    static String resolveCloudsecExecutable(String executable) {
        String configuredExecutable = requireText(executable, "cloudsecExecutable");
        Path configuredPath = Paths.get(configuredExecutable);
        if (configuredPath.isAbsolute() || configuredExecutable.contains(File.separator)) {
            return configuredExecutable;
        }

        String path = System.getenv("PATH");
        if (path != null) {
            for (String directory : path.split(Pattern.quote(File.pathSeparator))) {
                String resolved = executableInDirectory(directory, configuredExecutable);
                if (resolved != null) {
                    return resolved;
                }
            }
        }
        for (String directory : DEFAULT_CLOUDSEC_DIRECTORIES) {
            String resolved = executableInDirectory(directory, configuredExecutable);
            if (resolved != null) {
                return resolved;
            }
        }
        return configuredExecutable;
    }

    private static String executableInDirectory(String directory, String executable) {
        if (directory == null || directory.trim().isEmpty()) {
            return null;
        }
        Path candidate = Paths.get(directory, executable);
        return Files.isRegularFile(candidate) && Files.isExecutable(candidate)
                ? candidate.toAbsolutePath().normalize().toString()
                : null;
    }

    /**
     * Initializes and installs the process-wide provider instance.
     */
    public static synchronized LocalDpopTokenProvider initializeDefault() {
        if (instance == null) {
            LocalDpopTokenProvider provider = createFromSystemProperties();
            provider.initialize();
            instance = provider;
        }
        return instance;
    }

    public static LocalDpopTokenProvider getInstance() {
        LocalDpopTokenProvider provider = instance;
        if (provider == null) {
            throw new IllegalStateException("LocalDpopTokenProvider has not been initialized");
        }
        return provider;
    }

    public static synchronized void closeDefault() {
        if (instance != null) {
            instance.close();
        }
    }

    public synchronized void initialize() {
        if (initialized) {
            return;
        }
        ensureMacOs();
        String authorizationCode = readAuthorizationCode();
        findMatchingCertificate(authorizationCode);
        tokenState = exchangeAuthorizationCode(authorizationCode);
        initialized = true;
        refreshExecutor.scheduleWithFixedDelay(new Runnable() {
            @Override
            public void run() {
                refreshIfNeeded();
            }
        }, REFRESH_CHECK_INTERVAL_SECONDS, REFRESH_CHECK_INTERVAL_SECONDS, TimeUnit.SECONDS);
        LOGGER.info("Local TrustFabric DPoP token provider initialized; token expires at {}",
                new Date(tokenState.expiresAtMillis));
    }

    public String getAccessToken() {
        ensureInitialized();
        refreshIfNeeded();
        TokenState current = tokenState;
        if (current == null || current.expiresAtMillis <= System.currentTimeMillis() + MINIMUM_TOKEN_VALIDITY_MILLIS) {
            throw new IllegalStateException("TrustFabric access token is unavailable or expired");
        }
        return current.accessToken;
    }

    /**
     * Generates a short-lived DPoP proof bound to one outbound HTTP request.
     */
    public String getDpopToken(String httpMethod, String requestUrl) {
        String accessToken = getAccessToken();
        return getDpopToken(httpMethod, requestUrl, accessToken);
    }

    String getDpopToken(String httpMethod, String requestUrl, String accessToken) {
        String requiredAccessToken = requireText(accessToken, "accessToken");
        Map<String, Object> claims = standardClaims(RESOURCE_PROOF_LIFETIME_SECONDS);
        claims.put("htm", requireText(httpMethod, "httpMethod").toUpperCase());
        claims.put("htu", requireText(requestUrl, "requestUrl"));
        claims.put("ath", sha256Base64Url(requiredAccessToken.getBytes(StandardCharsets.UTF_8)));
        claims.put("accesstoken", requiredAccessToken);
        return createSignedDpop(claims, findMatchingCertificate(requiredAccessToken));
    }

    public synchronized void refresh() {
        ensureInitialized();
        TokenState current = tokenState;
        if (current == null || isBlank(current.refreshToken)) {
            throw new IllegalStateException("TrustFabric refresh token is unavailable");
        }
        Map<String, Object> claims = tokenEndpointClaims("refreshtoken", current.refreshToken);
        String proof = createSignedDpop(claims, findMatchingCertificate(current.refreshToken));
        tokenState = exchange("refresh_token", "refresh_token", proof, current.refreshToken);
        LOGGER.info("Local TrustFabric DPoP token refreshed; token expires at {}",
                new Date(tokenState.expiresAtMillis));
    }

    private void refreshIfNeeded() {
        TokenState current = tokenState;
        if (current == null || System.currentTimeMillis() < current.refreshAtMillis) {
            return;
        }
        try {
            refresh();
        } catch (RuntimeException exception) {
            LOGGER.warn("Local TrustFabric DPoP token refresh failed", exception);
        }
    }

    private TokenState exchangeAuthorizationCode(String authorizationCode) {
        Map<String, Object> claims = tokenEndpointClaims("code", authorizationCode);
        return exchange("authorization_code", "code",
            createSignedDpop(claims, findMatchingCertificate(authorizationCode)), null);
    }

    private Map<String, Object> tokenEndpointClaims(String tokenClaim, String token) {
        Map<String, Object> claims = standardClaims(TOKEN_ENDPOINT_PROOF_LIFETIME_SECONDS);
        claims.put("nbf", claims.get("iat"));
        claims.put("host", getHostname());
        claims.put("htm", "POST");
        claims.put("htu", tokenEndpoint);
        claims.put(tokenClaim, token);
        return claims;
    }

    private Map<String, Object> standardClaims(long lifetimeSeconds) {
        long now = System.currentTimeMillis() / 1000L;
        Map<String, Object> claims = new LinkedHashMap<String, Object>();
        claims.put("iat", now);
        claims.put("exp", now + lifetimeSeconds);
        claims.put("jti", (System.currentTimeMillis() * 1000L) + "-"
                + UUID.randomUUID().toString().replace("-", "").substring(0, 16));
        return claims;
    }

    private String createSignedDpop(Map<String, Object> claims, X509Certificate certificate) {
        try {
            Map<String, Object> header = new LinkedHashMap<String, Object>();
            header.put("alg", "RS256");
            header.put("typ", "dpop+jwt");
            header.put("jwk", createPublicJwk(certificate));

            String signingInput = base64Url(MAPPER.writeValueAsBytes(header)) + "."
                    + base64Url(MAPPER.writeValueAsBytes(claims));
            return signingInput + "." + signWithCloudsec(signingInput);
        } catch (IOException exception) {
            throw new IllegalStateException("Unable to create DPoP proof", exception);
        }
    }

    private String signWithCloudsec(String signingInput) {
        ProcessResult result = executeCommand(command(cloudsecExecutable, "crypto", "sign", "--jwt", signingInput));
        if (result.exitCode != 0 || isBlank(result.output)) {
            throw new IllegalStateException("cloudsec crypto sign failed with exit code " + result.exitCode
                    + ": " + result.output);
        }
        String signature = result.output.trim();
        if (signature.indexOf(' ') >= 0 || signature.indexOf('\n') >= 0 || signature.indexOf('\r') >= 0) {
            throw new IllegalStateException("cloudsec crypto sign returned an invalid signature");
        }
        return signature;
    }

    private String readAuthorizationCode() {
        try {
            JsonNode root = MAPPER.readTree(Files.readAllBytes(authorizationCodePath));
            JsonNode codeNode = root.path("metadata").path("authorization_code");
            if (!codeNode.isTextual() || isBlank(codeNode.asText())) {
                throw new IllegalStateException("authorization_code is missing from " + authorizationCodePath);
            }
            return codeNode.asText();
        } catch (IOException exception) {
            throw new IllegalStateException("Unable to read authorization code from " + authorizationCodePath,
                    exception);
        }
    }

    private X509Certificate findMatchingCertificate(String token) {
        String expectedJkt = extractJkt(token);
        X509Certificate cachedCertificate = signingCertificates.get(expectedJkt);
        if (cachedCertificate != null) {
            return cachedCertificate;
        }

        List<String> findCommand = command("security", "find-certificate", "-a", "-c", certificateName, "-p");
        if (!isBlank(keychainPath)) {
            findCommand.add(keychainPath);
        }
        ProcessResult result = executeCommand(findCommand);
        if (result.exitCode != 0) {
            throw new IllegalStateException("Unable to read macOS Keychain certificates: " + result.output);
        }

        for (X509Certificate certificate : parseCertificates(result.output)) {
            if (expectedJkt.equals(calculateJwkThumbprint(certificate))) {
                signingCertificates.put(expectedJkt, certificate);
                return certificate;
            }
        }
        throw new IllegalStateException("No Keychain certificate matches authorization-code cnf.jkt");
    }

    private List<X509Certificate> parseCertificates(String pemData) {
        try {
            List<X509Certificate> certificates = new ArrayList<X509Certificate>();
            CertificateFactory factory = CertificateFactory.getInstance("X.509");
            Matcher matcher = PEM_CERTIFICATE.matcher(pemData);
            while (matcher.find()) {
                byte[] encoded = Base64.getMimeDecoder().decode(matcher.group(1));
                certificates.add((X509Certificate) factory.generateCertificate(new ByteArrayInputStream(encoded)));
            }
            return certificates;
        } catch (Exception exception) {
            throw new IllegalStateException("Unable to parse Keychain certificates", exception);
        }
    }

    static String extractJkt(String jwt) {
        try {
            String[] parts = jwt.split("\\.");
            if (parts.length < 2) {
                throw new IllegalStateException("Authorization code is not a JWT");
            }
            JsonNode payload = MAPPER.readTree(BASE64_URL_DECODER.decode(padBase64(parts[1])));
            JsonNode jkt = payload.path("cnf").path("jkt");
            if (!jkt.isTextual() || isBlank(jkt.asText())) {
                throw new IllegalStateException("Authorization code does not contain cnf.jkt");
            }
            return jkt.asText();
        } catch (IOException | IllegalArgumentException exception) {
            throw new IllegalStateException("Unable to parse authorization code", exception);
        }
    }

    private TokenState exchange(String grantType, String tokenParameter, String proof,
            String previousRefreshToken) {
        HttpURLConnection connection = null;
        try {
            String form = formValue("client_id", clientId)
                    + "&" + formValue("grant_type", grantType)
                    + "&" + formValue(tokenParameter, proof);
            byte[] body = form.getBytes(StandardCharsets.UTF_8);
            connection = (HttpURLConnection) new URL(tokenEndpoint).openConnection();
            connection.setConnectTimeout(HTTP_TIMEOUT_MILLIS);
            connection.setReadTimeout(HTTP_TIMEOUT_MILLIS);
            connection.setRequestMethod("POST");
            connection.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
            connection.setDoOutput(true);
            try (OutputStream output = connection.getOutputStream()) {
                output.write(body);
            }

            int status = connection.getResponseCode();
            String response = readStream(status >= 400 ? connection.getErrorStream() : connection.getInputStream());
            if (status < 200 || status >= 300) {
                throw new IllegalStateException("TrustFabric token endpoint returned HTTP " + status + ": " + response);
            }
            return parseTokenResponse(response, previousRefreshToken);
        } catch (IOException exception) {
            throw new IllegalStateException("Unable to call TrustFabric token endpoint", exception);
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    private TokenState parseTokenResponse(String response, String previousRefreshToken) {
        try {
            JsonNode root = MAPPER.readTree(response);
            String accessToken = text(root, "access_token");
            String refreshToken = text(root, "refresh_token");
            if (isBlank(refreshToken)) {
                refreshToken = previousRefreshToken;
            }
            if (isBlank(accessToken) || isBlank(refreshToken)) {
                throw new IllegalStateException("TrustFabric response is missing access_token or refresh_token");
            }
            long expiresInSeconds = root.path("expires_in").asLong(0L);
            long expiresAtMillis = expiresInSeconds > 0
                    ? System.currentTimeMillis() + TimeUnit.SECONDS.toMillis(expiresInSeconds)
                    : extractExpirationMillis(accessToken);
            if (expiresAtMillis <= System.currentTimeMillis()) {
                throw new IllegalStateException("TrustFabric response contains an expired access token");
            }
            long lifetimeMillis = expiresAtMillis - System.currentTimeMillis();
            long refreshAtMillis = System.currentTimeMillis() + Math.max(
                    TimeUnit.SECONDS.toMillis(30), lifetimeMillis * 4L / 5L);
            refreshAtMillis = Math.min(refreshAtMillis, expiresAtMillis - MINIMUM_TOKEN_VALIDITY_MILLIS);
            return new TokenState(accessToken, refreshToken, expiresAtMillis, refreshAtMillis);
        } catch (IOException exception) {
            throw new IllegalStateException("Unable to parse TrustFabric token response", exception);
        }
    }

    private long extractExpirationMillis(String jwt) {
        try {
            String[] parts = jwt.split("\\.");
            if (parts.length < 2) {
                throw new IllegalStateException("Access token is not a JWT and expires_in is missing");
            }
            JsonNode payload = MAPPER.readTree(BASE64_URL_DECODER.decode(padBase64(parts[1])));
            long expirationSeconds = payload.path("exp").asLong(0L);
            if (expirationSeconds <= 0) {
                throw new IllegalStateException("Access token exp claim is missing");
            }
            return TimeUnit.SECONDS.toMillis(expirationSeconds);
        } catch (IOException | IllegalArgumentException exception) {
            throw new IllegalStateException("Unable to parse access-token expiration", exception);
        }
    }

    private Map<String, Object> createPublicJwk(X509Certificate certificate) {
        if (!(certificate.getPublicKey() instanceof RSAPublicKey)) {
            throw new IllegalStateException("DPoP signing certificate must use an RSA public key");
        }
        RSAPublicKey publicKey = (RSAPublicKey) certificate.getPublicKey();
        Map<String, Object> jwk = new LinkedHashMap<String, Object>();
        jwk.put("kty", "RSA");
        jwk.put("e", base64Url(unsignedBytes(publicKey.getPublicExponent())));
        jwk.put("n", base64Url(unsignedBytes(publicKey.getModulus())));
        jwk.put("use", "sig");
        return jwk;
    }

    private String calculateJwkThumbprint(X509Certificate certificate) {
        if (!(certificate.getPublicKey() instanceof RSAPublicKey)) {
            throw new IllegalStateException("DPoP signing certificate must use an RSA public key");
        }
        return calculateJwkThumbprint((RSAPublicKey) certificate.getPublicKey());
    }

    static String calculateJwkThumbprint(RSAPublicKey publicKey) {
        try {
            String exponent = base64Url(unsignedBytes(publicKey.getPublicExponent()));
            String modulus = base64Url(unsignedBytes(publicKey.getModulus()));
            String canonical = "{\"e\":\"" + exponent + "\",\"kty\":\"RSA\",\"n\":\""
                    + modulus + "\"}";
            return sha256Base64Url(canonical.getBytes(StandardCharsets.UTF_8));
        } catch (RuntimeException exception) {
            throw exception;
        }
    }

    private ProcessResult executeCommand(List<String> command) {
        Process process = null;
        ExecutorService outputReader = Executors.newSingleThreadExecutor();
        try {
            ProcessBuilder processBuilder = new ProcessBuilder(command);
            processBuilder.redirectErrorStream(true);
            process = processBuilder.start();
            final InputStream processOutput = process.getInputStream();
            Future<String> outputFuture = outputReader.submit(new Callable<String>() {
                @Override
                public String call() throws IOException {
                    return readStream(processOutput);
                }
            });
            if (!process.waitFor(PROCESS_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                throw new IllegalStateException("Command timed out: " + command.get(0));
            }
            return new ProcessResult(process.exitValue(),
                    outputFuture.get(5, TimeUnit.SECONDS).trim());
        } catch (IOException exception) {
            throw new IllegalStateException("Unable to execute command: " + command.get(0), exception);
        } catch (InterruptedException | ExecutionException | TimeoutException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while executing command: " + command.get(0), exception);
        } finally {
            if (process != null) {
                process.destroy();
            }
            outputReader.shutdownNow();
        }
    }

    private static String readStream(InputStream input) throws IOException {
        if (input == null) {
            return "";
        }
        try (InputStream stream = input; ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            int count;
            while ((count = stream.read(buffer)) >= 0) {
                output.write(buffer, 0, count);
            }
            return new String(output.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    private static String formValue(String key, String value) throws IOException {
        return URLEncoder.encode(key, "UTF-8") + "=" + URLEncoder.encode(value, "UTF-8");
    }

    private static byte[] unsignedBytes(BigInteger value) {
        byte[] encoded = value.toByteArray();
        if (encoded.length > 1 && encoded[0] == 0) {
            byte[] unsigned = new byte[encoded.length - 1];
            System.arraycopy(encoded, 1, unsigned, 0, unsigned.length);
            return unsigned;
        }
        return encoded;
    }

    private static String sha256Base64Url(byte[] value) {
        try {
            return base64Url(MessageDigest.getInstance("SHA-256").digest(value));
        } catch (Exception exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }

    private static String base64Url(byte[] value) {
        return BASE64_URL_ENCODER.encodeToString(value);
    }

    private static String padBase64(String value) {
        int padding = (4 - value.length() % 4) % 4;
        StringBuilder result = new StringBuilder(value);
        for (int index = 0; index < padding; index++) {
            result.append('=');
        }
        return result.toString();
    }

    private static List<String> command(String... values) {
        List<String> result = new ArrayList<String>();
        for (String value : values) {
            result.add(value);
        }
        return result;
    }

    private static String text(JsonNode root, String field) {
        JsonNode value = root.path(field);
        return value.isTextual() ? value.asText() : null;
    }

    private static String getHostname() {
        try {
            return InetAddress.getLocalHost().getHostName();
        } catch (IOException exception) {
            throw new IllegalStateException("Unable to determine local hostname", exception);
        }
    }

    private static String requireText(String value, String name) {
        if (isBlank(value)) {
            throw new IllegalArgumentException(name + " cannot be empty");
        }
        return value;
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

    private void ensureInitialized() {
        if (!initialized) {
            throw new IllegalStateException("LocalDpopTokenProvider has not been initialized");
        }
    }

    private static void ensureMacOs() {
        if (!System.getProperty("os.name", "").toLowerCase().contains("mac")) {
            throw new IllegalStateException("Local DPoP token generation requires macOS Keychain");
        }
    }

    @Override
    public synchronized void close() {
        initialized = false;
        tokenState = null;
        signingCertificates.clear();
        refreshExecutor.shutdownNow();
        if (instance == this) {
            instance = null;
        }
    }

    private static final class TokenState {
        private final String accessToken;
        private final String refreshToken;
        private final long expiresAtMillis;
        private final long refreshAtMillis;

        private TokenState(String accessToken, String refreshToken, long expiresAtMillis,
                long refreshAtMillis) {
            this.accessToken = accessToken;
            this.refreshToken = refreshToken;
            this.expiresAtMillis = expiresAtMillis;
            this.refreshAtMillis = refreshAtMillis;
        }
    }

    private static final class ProcessResult {
        private final int exitCode;
        private final String output;

        private ProcessResult(int exitCode, String output) {
            this.exitCode = exitCode;
            this.output = output;
        }
    }
}