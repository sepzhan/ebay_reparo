package com.ebay.cloud.reparo.util;

import javax.servlet.*;
import javax.servlet.http.HttpServletRequest;
import java.io.IOException;

public class ECVCheckReqForwardFilter implements Filter {

    private static final String VIEW_CONFIG_CAT_URL = "/admin/v3console/ViewConfigCategory";
    private static final String VIEW_CONFIG_CAT_XML_URL = "/admin/v3console/ViewConfigCategoryXml";
    private static final String VIEW_CONFIG_CAT_ID_PARAM = "id";
    private static final String ID_PARAM_VAL_SERVE_TRAFFIC = "ebay.kernel.ServeTraffic";
    private static final String ID_PARAM_VAL_SERVE_TRAFFIC_TOMCAT = "ebay.kernel.ServeTrafficTomcat";

    @Override
    public void init(FilterConfig filterConfig) throws ServletException {
    }

    @Override
    public void doFilter(
            ServletRequest servletRequest,
            ServletResponse servletResponse,
            FilterChain filterChain) throws IOException, ServletException {

        HttpServletRequest httpServletRequest = (HttpServletRequest) servletRequest;

        if (isServeTrafficECVCheck(httpServletRequest)) {
            final String target_url =httpServletRequest.getRequestURI() + 
                "?" + VIEW_CONFIG_CAT_ID_PARAM + "=" + ID_PARAM_VAL_SERVE_TRAFFIC_TOMCAT;
            servletRequest.getRequestDispatcher(target_url)
                          .forward(servletRequest, servletResponse);
            return;
        }

        filterChain.doFilter(servletRequest, servletResponse);
    }

    private boolean isServeTrafficECVCheck(HttpServletRequest httpServletRequest) {

        if (!VIEW_CONFIG_CAT_URL.equals(httpServletRequest.getRequestURI()) &&
            !VIEW_CONFIG_CAT_XML_URL.equals(httpServletRequest.getRequestURI())) {
            LOG.DEBUG(this, "Skipping req forward. URI doesn't match " + httpServletRequest.getRequestURI());
            return false;
        }

        String idVal;
        if ((idVal = httpServletRequest.getParameter(VIEW_CONFIG_CAT_ID_PARAM)) == null) {
            LOG.DEBUG(this, "Skipping req forward. No id param found");
            return false;
        }

        if (!ID_PARAM_VAL_SERVE_TRAFFIC.equals(idVal)) {
            LOG.DEBUG(this, "Skipping req forward. Different value for id param " + idVal);
            return false;
        }

        return true;
    }

    @Override
    public void destroy() {
    }

}
