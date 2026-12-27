package com.ebay.cloud.reparo.auth;

import com.ebay.cloud.reparo.util.LOG;
import java.io.IOException;
import java.net.URLEncoder;
import java.util.StringTokenizer;
 
import javax.servlet.Filter;
import javax.servlet.FilterChain;
import javax.servlet.FilterConfig;
import javax.servlet.ServletException;
import javax.servlet.ServletRequest;
import javax.servlet.ServletResponse;
import javax.servlet.http.Cookie;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import org.apache.commons.lang3.StringUtils;

public class AdminFilter implements Filter {

    public void doFilter(ServletRequest req, ServletResponse res,
        FilterChain chain) throws IOException, ServletException {

        AuthManager authManager = AuthManager.getInstance();
        HttpServletRequest hReq = (HttpServletRequest) req;
        final String uri = hReq.getRequestURI();
        HttpServletResponse hRes = (HttpServletResponse)res;
        final String ipAddress = hReq.getRemoteAddr();

        // AuthFilter will set the attribute if a cookie was found.
        String user = (String)hReq.getAttribute(LoginUtil.AUTH_COOKIE_NAME);
        
        if(!StringUtils.endsWithIgnoreCase(uri, "counters.jsp")) {
        	if (authManager == null || !(authManager.isAdmin(user) || authManager.isSU(user))) {
                hRes.sendRedirect("/");
                LOG.DEBUG(this, "AdminFilter redirect: " + user + " / " + ipAddress);
                return;
            }
        }               
        chain.doFilter(req, res);
    }

    public void init(FilterConfig config) throws ServletException {
        //noop
    }

    public void destroy() {
        //noop
    }
}
