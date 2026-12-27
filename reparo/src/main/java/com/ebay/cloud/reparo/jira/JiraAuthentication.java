package com.ebay.cloud.reparo.jira;
            
import com.atlassian.httpclient.api.Request;
import com.atlassian.jira.rest.client.api.AuthenticationHandler;
            
/**
* Handler for HTTP basic authentication.
*/
public class JiraAuthentication implements AuthenticationHandler {

    private static final String COOKIE_HEADER = "Cookie";
    private static final String REFERER_HEADER = "Referer";

    private final String m_referer;
    private final String m_cookie;

    public JiraAuthentication(final String referer, final String cookie) {
        this.m_referer = referer;
        this.m_cookie = cookie;
    }

    @Override
    public void configure(final Request.Builder request) {
        request.setHeader(REFERER_HEADER, m_referer);
        request.setHeader(COOKIE_HEADER, m_cookie);
    }
}
