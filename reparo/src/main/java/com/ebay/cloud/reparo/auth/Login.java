package com.ebay.cloud.reparo.auth;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.util.LOG;
import com.sun.grizzly.util.http.Cookies;

import java.io.*;
import java.util.*;
import java.net.URLEncoder;
import javax.servlet.*;
import javax.servlet.http.*;

import org.apache.commons.lang.*;

public class Login extends HttpServlet {
    private static final long serialVersionUID = 2234519611195535844L;

	public void doGet(HttpServletRequest req, HttpServletResponse res) 
        throws IOException {
		handle(req, res);
	}

	public void doPost(HttpServletRequest req, HttpServletResponse res) 
        throws IOException {
		handle(req, res);
	}

	public void handle(HttpServletRequest req, HttpServletResponse res) 
        throws IOException {
        String redirectUrl = null;
        try {
            redirectUrl = req.getParameter("referer");
        } catch (Exception ignore) {
            // ignore
        }
        if (StringUtils.isNotBlank(redirectUrl)) {
            try {
                if (redirectUrl.startsWith("/")) {
                    res.sendRedirect(redirectUrl);
                    return;
                }
                if (StringUtils.startsWithIgnoreCase(redirectUrl, "http")) {
                    java.net.URL url = new java.net.URL(redirectUrl);
                    String host = url.getHost();
                    String scheme = url.getProtocol();
                    if (("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme))
                            && StringUtils.isNotBlank(host)
                            && StringUtils.endsWithIgnoreCase(host, ".ebay.com")) {
                        res.sendRedirect(redirectUrl);
                        return;
                    }
                }
            } catch (Exception e) {
                LOG.WARN(this, e, "Failure redirecting to referer");
            }
        }

        String page = req.getParameter("page");
        if (StringUtils.isBlank(page) || !page.startsWith("/")) {
            page = "/";
        }
        res.sendRedirect(page);
  	}
}
