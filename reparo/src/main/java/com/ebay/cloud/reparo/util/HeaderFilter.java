package com.ebay.cloud.reparo.util;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.Map.Entry;
import java.util.logging.Logger;
 
import javax.servlet.Filter;
import javax.servlet.FilterChain;
import javax.servlet.FilterConfig;
import javax.servlet.ServletException;
import javax.servlet.ServletRequest;
import javax.servlet.ServletResponse;
import javax.servlet.http.HttpServletResponse;

public class HeaderFilter implements Filter {
 
    private FilterConfig m_filterConfig;
    private Map<String, String> m_headersMap;
 
    public void init(FilterConfig filterConfig) throws ServletException {
        this.m_filterConfig = filterConfig;
 
        String headerParam = m_filterConfig.getInitParameter("header");
        if (headerParam == null) {
            LOG.INFO(this, "No headers were found in the web.xml (init-param) for the HeaderFilter !");
            return;
        }
 
        // Init the header list :
        m_headersMap = new LinkedHashMap<String,String>();
 
        if (headerParam.contains("|")) {
            String[] headers = headerParam.split("\\|");
            for (String header : headers) {
                parseHeader(header);
            }
 
        } else {
            parseHeader(headerParam);
        }
 
        for (Entry<String,String> item : m_headersMap.entrySet()) {
            LOG.INFO(this, item.getKey() + ':' + item.getValue());
        }
    }
 
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain) throws IOException, ServletException {
        if (m_headersMap != null) {
            // Add the header to the response
            for (Entry<String,String> header : m_headersMap.entrySet()) {
                ((HttpServletResponse)response).setHeader(header.getKey(), header.getValue());
            }
        }
        // Continue
        chain.doFilter(request, response);
    }
 
    public void destroy() {
        this.m_filterConfig = null;
        this.m_headersMap = null;
    }
 
    private void parseHeader(String header) {
        String headerName = header.substring(0, header.indexOf(":"));
        if (!m_headersMap.containsKey(headerName)) {
            m_headersMap.put(headerName, header.substring(header.indexOf(":") + 1));
        }
    }
}
