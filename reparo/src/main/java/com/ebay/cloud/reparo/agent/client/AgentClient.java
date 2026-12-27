package com.ebay.cloud.reparo.agent.client;

import java.net.MalformedURLException;
import java.net.URL;
import java.util.List;

import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;
import org.apache.http.HttpEntity;
import org.apache.http.entity.StringEntity;

import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.util.NetworkUtil.OpType;

public class AgentClient {
    private final String m_protocol;
    private final String m_host;
    private int m_port;

    public AgentClient(final boolean ssl, final String host, final int port) 
        throws MalformedURLException {
        m_protocol = (ssl ? "https" : "http");
        m_host = host;
        m_port = port;
    }

    private String formattedServiceId(String serviceId) {
        return serviceId.replace('/', '.');
    }

    private String agentUrl() {
        return m_protocol + "://" + m_host + ":" + m_port;
    }

    public boolean isExist(final String serviceId) throws Exception {
        String urlStr = agentUrl() + "/services/" + formattedServiceId(serviceId);

        AgentState astate = queryAgent(urlStr, null, OpType.GET);
        if (astate == null || 0 != astate.getError()) {
            return false;
        }
        return true;
    }

    public boolean isExist(final String serviceId, final String manifestId) throws Exception {
        String urlStr = agentUrl() + "/services/" + formattedServiceId(serviceId) + "/manifests/" + manifestId;

        AgentState astate = queryAgent(urlStr, null, OpType.GET);
        if (astate == null || 0 != astate.getError()) {
            return false;
        }
        return true;
    }

    public AgentState deleteManifest(final String serviceId, final String manifestId) 
        throws Exception {
        return queryAgent(agentUrl() + "/services/" + formattedServiceId(serviceId) + "/manifests/" + manifestId,
                null, OpType.DELETE);
    }


    public AgentState cleanup() throws Exception {
        return queryAgent(agentUrl() + "/cleanup", null, OpType.POST);
    }

    public AgentState deleteService(final String serviceId) throws Exception {
        return queryAgent(agentUrl() + "/services/" + formattedServiceId(serviceId),
                null, OpType.DELETE);
    }

    public AgentState createManifest(final String serviceId, final String manifestId, 
        final List<String> packageUris) throws Exception {
        String urlStr = agentUrl() + "/services/" + formattedServiceId(serviceId);

        String body = null;
        if (manifestId != null && this.isExist(serviceId)) {
            urlStr += "/manifests/" + manifestId;
            StringBuffer buffer = new StringBuffer("{\"package\": [\"");
            buffer.append(StringUtils.join(packageUris, "\", \""));
            buffer.append("\"]}");

            body = buffer.toString();
        }

        return queryAgent(urlStr, body, OpType.POST);
    }

    public AgentState createService(final String serviceId) throws Exception {
        return queryAgent(agentUrl() + "/services/" + formattedServiceId(serviceId),
                null, OpType.POST);
    }

    public AgentState activateManifest(final String serviceId, final String manifestId) 
        throws Exception {
        String urlStr = agentUrl() + "/services/" + formattedServiceId(serviceId) + "/action/activatemanifest";
        String body = String.format("{\"manifest\": \"%s\"}", manifestId);

        return queryAgent(urlStr, body, OpType.POST);
    }

    public AgentState deactivateManifest(final String serviceId) throws Exception {
        return queryAgent(agentUrl() + "/services/" + formattedServiceId(serviceId) + "/action/deactivatemanifest",
                null, OpType.POST);
    }

    public AgentState restart(final String serviceId) throws Exception {
        return queryAgent(agentUrl() + "/services/" + formattedServiceId(serviceId) + "/action/restart",
                null, OpType.POST);
    }

    public AgentState shutdown(final String serviceId) throws Exception {
        return queryAgent(agentUrl() + "/services/" + formattedServiceId(serviceId) + "/action/shutdown",
                null, OpType.POST);
    }

    public AgentState getStatus(final String statusUrl) throws Exception {
        return marshallAgentState(getJSON(agentUrl() + statusUrl,
                null, OpType.GET));
    }

    public AgentState enroll(final String hardwarePath, final String serverAddress, boolean serverAuth) throws Exception {
        String urlStr = agentUrl() + "/agent/enroll";
        String body = String.format("{\"hardwarePath\": \"%s\", \"serverAddress\": \"%s\", \"serverAuth\": %s}",
                hardwarePath, serverAddress, serverAuth);

        return queryAgent(urlStr, body, OpType.POST);
    }

    public AgentState unEnroll() throws Exception {
        return queryAgent(agentUrl() + "/agent/enroll", null, OpType.DELETE);
    }

    public AgentState cleanproc() throws Exception {
        return queryAgent(agentUrl() + "/agent/cleanproc", null, OpType.POST);
    }

    public AgentState resetCronusappPassword(final String newPassword) throws Exception {
        AgentState astate = new AgentState();
        astate.setProgress(100);
        astate.setResult("Password is reset to nEwPaSsWoRd");
        return astate;
    }

    public boolean checkVI() {
        try {
            String urlstr = agentUrl() + "/agent/ValidateInternals";
            return NetworkUtil.checkURL(urlstr, OpType.GET, NetworkUtil.CHECK_TIMEOUT);
        } catch (Exception e) {
            return false;
        }
    }


    private AgentState queryAgent(final String query, final String body,
            final NetworkUtil.OpType optype) throws Exception {
        return marshallAgentState(getJSON(query, body, optype));
    }


    private AgentState marshallAgentState(final JSONObject json) throws Exception {
        // Retrieve the base result object from the JSON Agent State object
        AgentState astate = new AgentState();
        if (json.has("progress")) {
            astate.setProgress(json.getInt("progress"));
        }
        if (json.has("status")) {
            astate.setStatus(json.getString("status"));
        }
        if (json.has("result")) {
            astate.setStatus(json.getString("result"));
        }
        if (json.has("error")) {
            astate.setError(json.getInt("error"));
        }
        if (json.has("errorMsg")) {
            astate.setErrorMsg(json.getString("errorMsg"));
        }

        return astate;
    }

    private JSONObject getJSON(String query, String body, NetworkUtil.OpType optype) throws Exception {
        try {
            HttpEntity entity = (body == null) ? null : new StringEntity(body, "UTF-8");
            String resp = NetworkUtil.web(new URL(query), entity,
                optype, null, null, null, null, null,
                NetworkUtil.DATA_TIMEOUT, true);
            if (resp == null) {
                throw new Exception("Network request to Agent failed.");
            }
            return JSONObject.fromObject(resp);
        } catch (Exception e) {
            LOG.ERROR(this, e, "Failure querying agent: " + query);
            throw new Exception("Failure querying agent: " + query);
        }
    }
}
