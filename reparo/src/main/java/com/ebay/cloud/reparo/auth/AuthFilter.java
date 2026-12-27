package com.ebay.cloud.reparo.auth;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.ServletUtils;
import java.io.IOException;
import java.util.StringTokenizer;
 
import java.net.URLDecoder;
import javax.servlet.Filter;
import javax.servlet.FilterChain;
import javax.servlet.FilterConfig;
import javax.servlet.ServletException;
import javax.servlet.ServletRequest;
import javax.servlet.ServletResponse;
import javax.servlet.http.Cookie;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import org.apache.commons.lang.StringUtils;
import org.apache.commons.codec.binary.Base64;

public class AuthFilter implements Filter {

    // Cache the authenticate user for UI display
    public void doFilter(ServletRequest req, ServletResponse res,
        FilterChain chain) throws IOException, ServletException {

        HttpServletRequest hReq = (HttpServletRequest) req;
        HttpServletResponse hRes = (HttpServletResponse) res;
        String logout = hReq.getParameter("logout");
        final String uri = hReq.getRequestURI();
        if("/sitesso/logout".equalsIgnoreCase(uri)) {
        	logout = "true";
        }
        if ("true".equals(logout)) {
            LoginUtil.logout(hReq, hRes);
        } else if (!hReq.getRequestURI().startsWith("/Login")) {
            String user = (String)hReq.getAttribute(LoginUtil.AUTH_COOKIE_NAME);
            if (user == null) {
                String sessId = LoginUtil.getSessionId(hReq);
                if (sessId != null) {
                    user = Authenticate.validToken(sessId, Authenticate.ID_USERNAME);
                    final String isadmin = Authenticate.validToken(sessId, Authenticate.ID_ISADMIN);
                    final String iscore = Authenticate.validToken(sessId, Authenticate.ID_ISCORE);
                    final String issu = Authenticate.validToken(sessId, Authenticate.ID_ISSU);
					final String ishwdiag = Authenticate.validToken(sessId, Authenticate.ID_ISHWDIAG);
                    if (user != null) {
                        hReq.setAttribute(LoginUtil.AUTH_COOKIE_NAME, user);
                        hReq.setAttribute(LoginUtil.AUTH_ISADMIN, 
                            Boolean.toString("1".equals(isadmin)));
                        hReq.setAttribute(LoginUtil.AUTH_ISCORE, 
                            Boolean.toString("1".equals(iscore)));
                        hReq.setAttribute(LoginUtil.AUTH_ISSU, 
                            Boolean.toString("1".equals(issu)));
						hReq.setAttribute(LoginUtil.AUTH_ISHWDIAG,
							Boolean.toString("1".equals(ishwdiag)));
                        hReq.setAttribute(LoginUtil.AUTH_ROLE, 
                            ("1".equals(isadmin) ? LoginUtil.ROLE_ADMIN : 
                            ("1".equals(iscore) ? LoginUtil.ROLE_CORE : 
                            LoginUtil.ROLE_PUBLIC)));
                    } else {
                        LoginUtil.logout(hReq, hRes);
                    }
                }
            }
        }

        RedirectResponseWrapper redirectResponseWrapper = new RedirectResponseWrapper((HttpServletRequest) req,
				(HttpServletResponse) res);
		chain.doFilter(req, redirectResponseWrapper);
    }

    public void init(FilterConfig config) throws ServletException {
        //noop
    }

    public void destroy() {
        //noop
    }
}
