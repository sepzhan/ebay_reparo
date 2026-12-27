package com.ebay.cloud.reparo.auth;

import com.ebay.cloud.reparo.util.LOG;
import java.io.IOException;

import javax.servlet.Filter;
import javax.servlet.FilterChain;
import javax.servlet.FilterConfig;
import javax.servlet.ServletException;
import javax.servlet.ServletRequest;
import javax.servlet.ServletResponse;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import org.apache.commons.lang.StringUtils;

public class RateLimitFilter implements Filter {

	@Override
	public void init(FilterConfig filterConfig) throws ServletException {
		// TODO Auto-generated method stub

	}

	@Override
	public void doFilter(ServletRequest req, ServletResponse res, FilterChain chain)
			throws IOException, ServletException {
		final HttpServletRequest request = (HttpServletRequest) req;
		final HttpServletResponse response = (HttpServletResponse) res;
		final String remoteAddr = request.getRemoteAddr();
		final String requestUri = request.getRequestURI();
		final String requestMethod = request.getMethod();

		final String user = (String) request.getAttribute(LoginUtil.AUTH_COOKIE_NAME);

		if (StringUtils.equalsIgnoreCase("/", requestUri)
				|| StringUtils.equalsIgnoreCase("/reparo/overview", requestUri)
				|| StringUtils.equalsIgnoreCase("/reparo/v2/cluster/error/ratelimit", requestUri)
				|| tryAcquire(requestUri, requestMethod, user)) {
			chain.doFilter(req, res);
		} else {
			response.setStatus(429);
			response.setHeader("Retry-After", "1");
			response.setHeader("Cache-Control", "no-store");
			response.setContentLength(0);
			LOG.INFO(this, "RateLimitFilter rejected: " + user + " / " + remoteAddr + " / " + requestUri);
			return;
		}
	}

	protected boolean tryAcquire(String requestUri, String requestMethod, String user) {
		return RateLimiterService.instance().tryAcquire(requestUri, requestMethod, user);
	}

	@Override
	public void destroy() {
		// TODO Auto-generated method stub

	}
}
