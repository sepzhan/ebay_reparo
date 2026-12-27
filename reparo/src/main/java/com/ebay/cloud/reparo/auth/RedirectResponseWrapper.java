package com.ebay.cloud.reparo.auth;

import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.servlet.http.HttpServletResponseWrapper;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.config.PaasContext;

public class RedirectResponseWrapper extends HttpServletResponseWrapper {

	private final HttpServletRequest request;

	public RedirectResponseWrapper(final HttpServletRequest inRequest, final HttpServletResponse response) {
		super(response);
		this.request = inRequest;
	}

	@Override
	public void sendRedirect(final String pLocation) throws IOException {

		if (StringUtils.isBlank(pLocation) || StringUtils.equalsIgnoreCase(this.request.getServerName(), "localhost")) {
			super.sendRedirect(pLocation);
			return;
		}

		try {
			final URI uri = new URI(pLocation);
			if (uri.getScheme() != null) {
				super.sendRedirect(pLocation);
				return;
			}
		} catch (URISyntaxException ex) {
			super.sendRedirect(pLocation);
		}

		String url = StringUtils.trim(pLocation);
		if (!StringUtils.startsWith(url, "/")) {
			url = "/" + url;
		}
		super.sendRedirect(PaasContext.getProperty("reparo.uri") + url);
	}
}
