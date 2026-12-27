package com.ebay.cloud.reparo.agent;

import java.net.URI;

import org.apache.commons.lang.StringUtils;
import com.ebay.cloud.reparo.agent.client.AgentState;

final public class AgentQuery {
    private String command;
    private String serviceId;
    private String servicePath;
    private String host;
    private String datacenter;
    private int port;
    private String scheme;
    private AgentState result;

    public AgentQuery(final String command, final String serviceId, 
        final String servicePath, final String url) throws Exception {
        this.command = command;
        this.serviceId = serviceId;
        this.servicePath = servicePath;
        this.host = url;
        this.port = AgentManager.AGENT_PORT;
        this.scheme = AgentManager.AGENT_SCHEME;
        if (url.startsWith("http")) {
            URI uri = new URI(url);
            this.host = uri.getHost();
            this.port = uri.getPort();
            this.scheme = uri.getScheme();
        }
    }

    public String getCommand() {
        return this.command;
    }
    public void setCommand(String cmd) {
        this.command = cmd;
    }
    public String getServiceId() {
        return this.serviceId;
    }
    public String getServicePath() {
        return this.servicePath;
    }
    public String getHost() {
        return this.host;
    }
    public String getDatacenter() {
        return this.datacenter;
    }
    public int getPort() {
        return this.port;
    }
    public String getScheme() {
        return this.scheme;
    }
    public AgentState getResult() {
        return this.result;
    }
    public void setResult(AgentState astate) {
        this.result = astate;
    }

    public String getUrl() {
        return scheme + "://" + host + ":" + port;
    }

    public String toString() {
        return getUrl() + "/" + serviceId + "{" + command + "}";
    }
}
