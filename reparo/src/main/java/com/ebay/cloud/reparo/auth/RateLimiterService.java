package com.ebay.cloud.reparo.auth;

import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.util.LOG;
import com.google.common.util.concurrent.RateLimiter;

import org.apache.commons.lang.StringUtils;
import org.springframework.util.AntPathMatcher;

public class RateLimiterService {
	private AntPathMatcher antPathMatcher = new AntPathMatcher();

	private ConcurrentMap<String, RateLimiter> rateLimiters = new ConcurrentHashMap<String, RateLimiter>();

	public static String LIMITER_API_PING = "/reparo/v2/ping/{target}";
	public static Double LIMITER_PERMITS_API_PING = 10.0; // Limit： Permits Per Second
	
	public static String LIMITER_API_MANAGEDBY = "/reparo/assets/managedby";
	public static Double LIMITER_PERMITS_API_MANAGEDBY = 5.0; // Limit： Permits Per Second
	
	public static String LIMITER_API_PING_BULK = "/reparo/v2/ping";
	public static Double LIMITER_PERMITS_API_PING_BULK = 0.1; // Limit： Permits Per Second
	
	
	private boolean initialized = false;

	private RateLimiterService() {
		try {
			initialize();
		} catch (Exception e) {
			LOG.ERROR(this, e, "Initalize NoteRateLimitor service failue.");
		}
	}

	private static class Instance {
		private static final RateLimiterService INSTANCE = new RateLimiterService();
	}

	public static RateLimiterService instance() {
		return Instance.INSTANCE;
	}

	public synchronized boolean initialize() throws Exception {
		if (!initialized) {
			try {
				registerRateLimiterIfAbsent(LIMITER_API_PING, LIMITER_PERMITS_API_PING);
				registerRateLimiterIfAbsent(LIMITER_API_PING_BULK, LIMITER_PERMITS_API_PING_BULK);
				initialized = true;
			} catch (Exception e) {
				throw e;
			}
		}
		return initialized;
	}

	public RateLimiter registerRateLimiterIfAbsent(String limiterName, Double limiterPermitsPerSecond) {
		if (rateLimiters.containsKey(limiterName)) {
			return rateLimiters.get(limiterName);
		}
		RateLimiter rateLimiter = RateLimiter.create(limiterPermitsPerSecond);
		rateLimiters.putIfAbsent(limiterName, rateLimiter);
		return rateLimiters.get(limiterName);
	}

	public RateLimiter getRateLimiter(String limiterName) {
		if (rateLimiters.containsKey(limiterName)) {
			return rateLimiters.get(limiterName);
		}
		return null;
	}

	public Boolean tryAcquireByLimiterName(String limiterName) {
		RateLimiter rateLimiter = getRateLimiter(limiterName);
		if (rateLimiter == null) {
			return true;
		}
		return rateLimiter.tryAcquire();
	}

	// protected void aquire(String limiterName) {
	// RateLimiter rateLimiter = getRateLimiter(limiterName);
	// if (rateLimiter == null) {
	// return;
	// }
	// rateLimiter.acquire();
	// }

	public Boolean urlMatch(String urlPattern, String relativeUrl) {
		return antPathMatcher.match(urlPattern, relativeUrl);
	}

	public Boolean tryAcquire(String requestUri) {
		return tryAcquire(requestUri, null, null);
	}

	public Boolean tryAcquire(String requestUri, String requestMethod, String userName) {
		RateLimitConfig rateLimitConfig = getRateLimitConfig(requestUri, requestMethod);
		if (rateLimitConfig == null || rateLimitConfig.getPermitsPerSecond() <= 0) {
			return true;
		}

		RateLimiter rateLimiter = registerRateLimiterIfAbsent(rateLimitConfig.getName(),
				rateLimitConfig.getPermitsPerSecond());

		Boolean result = rateLimiter.tryAcquire();
		if (!result) {
			if (StringUtils.isNotBlank(userName) && rateLimitConfig.getWhitelistUsers() != null
					&& rateLimitConfig.getWhitelistUsers().contains(userName)) {
				return true;
			}
		}
		return result;
	}

	private RateLimitConfig getRateLimitConfig(String requestUri, String requestMethod) {
		if (StringUtils.isBlank(requestUri)) {
			return null;
		}

		List<String> rateLimiterNames = PaasContext.getListProperty("rate.limiter.names");
		if (rateLimiterNames == null || rateLimiterNames.isEmpty()) {
			return null;
		}

		for (String rateLimiterName : rateLimiterNames) {
			// Check Method
			List<String> requestMethods = PaasContext
					.getListProperty("rate.limiter." + rateLimiterName + ".requestMethods");
			if (StringUtils.isNotBlank(requestMethod) && requestMethods != null && !requestMethods.isEmpty()
					&& !requestMethods.contains(requestMethod)) {
				continue;
			}

			// Check Uri
			String urlPattern = PaasContext.getProperty("rate.limiter." + rateLimiterName + ".urlPattern", "");
			if (StringUtils.isBlank(urlPattern) || !urlMatch(urlPattern, requestUri)) {
				continue;
			}

			Double permitsPerSecond = -1.0;
			try {
				permitsPerSecond = Double.parseDouble(
						PaasContext.getProperty("rate.limiter." + rateLimiterName + ".permitsPerSecond", "-1.0"));
			} catch (Exception e) {
				LOG.ERROR(this, e,
						"Failed to parse permitsPerSecond for 'rate.limiter." + rateLimiterName + ".permitsPerSecond'");
			}

			RateLimitConfig rateLimitConfig = new RateLimitConfig();
			rateLimitConfig.setName(rateLimiterName);
			rateLimitConfig.setUrlPattern(urlPattern);
			rateLimitConfig.setPermitsPerSecond(permitsPerSecond);
			rateLimitConfig.setWhitelistUsers(
					PaasContext.getListProperty("rate.limiter." + rateLimiterName + ".whitelist.users"));
			return rateLimitConfig;
		}
		return null;
	}

	public static class RateLimitConfig {
		private String name;
		private String urlPattern;
		private Double permitsPerSecond;
		private List<String> whitelistUsers;

		public String getName() {
			return name;
		}

		public void setName(String name) {
			this.name = name;
		}

		public String getUrlPattern() {
			return urlPattern;
		}

		public void setUrlPattern(String urlPattern) {
			this.urlPattern = urlPattern;
		}

		public Double getPermitsPerSecond() {
			return permitsPerSecond;
		}

		public void setPermitsPerSecond(Double permitsPerSecond) {
			this.permitsPerSecond = permitsPerSecond;
		}

		public List<String> getWhitelistUsers() {
			return whitelistUsers;
		}

		public void setWhitelistUsers(List<String> whitelistUsers) {
			this.whitelistUsers = whitelistUsers;
		}
	}
}
