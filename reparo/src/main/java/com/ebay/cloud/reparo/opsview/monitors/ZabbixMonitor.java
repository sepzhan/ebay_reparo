package com.ebay.cloud.reparo.opsview.monitors;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.apache.commons.lang.StringUtils;
import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.reflect.TypeToken;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import org.apache.http.client.utils.URIBuilder;
import org.apache.http.HttpEntity;
import org.apache.http.entity.FileEntity;
import org.apache.http.entity.InputStreamEntity;
import org.apache.http.entity.StringEntity;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.opsview.OpsviewUtil;
import com.ebay.cloud.reparo.opsview.monitors.zabbix.Authenticate;
import com.ebay.cloud.reparo.opsview.monitors.zabbix.Service;
import com.ebay.cloud.reparo.opsview.monitors.zabbix.ServiceSLA;
import com.ebay.cloud.reparo.opsview.monitors.zabbix.Services;
import com.ebay.cloud.reparo.opsview.monitors.zabbix.ServicesSLA;
import com.ebay.cloud.reparo.opsview.monitors.zabbix.Service.Dependency;
import com.ebay.cloud.reparo.opsview.monitors.zabbix.ZabbixCallAPI;
import com.ebay.cloud.reparo.opsview.monitors.zabbix.ZabbixResult;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.util.NetworkUtil.NetworkResponse;

/*
** Zabbix monitor utilizes IT Services query to retrieve the Control Plane and Data Plane metrics
** for C3 Zabbix servers to report availability.
*/
public class ZabbixMonitor extends BaseMonitor {

    private static final Gson s_gson = new Gson();

    public ZabbixMonitor(final String id, final String name, 
        final String type, final String serviceId, final String data)
        throws Exception {
        super(id, name, type, serviceId, data);
        if (m_entities == null || m_entities.size() != 1) {
            m_status.set(MonitorConstants.HEALTH_STATE,
                OpsviewUtil.HEALTH.Offline.toString());
            m_status.set(MonitorConstants.HEALTH,
                "Zabbix monitor has no Zabbix server configured.");
            return;
        }

        Entity zabbix = m_entities.get(0);
        String url = PaasContext.getProperty("opsview.zabbix.scheme", "http") +
            "://" + zabbix.getName() + 
            PaasContext.getProperty("opsview.zabbix.uri", "/api_jsonrpc.php");

        // Login to the Zabbix server(s)
        String authtoken = getAuthToken(zabbix, url);
        if (authtoken == null) {
            m_status.set(MonitorConstants.HEALTH_STATE,
                OpsviewUtil.HEALTH.Offline.toString());
            m_status.set(MonitorConstants.HEALTH,
                "Failure authenticating with Zabbix server: " + zabbix.getName());
            return;
        }

        checkZabbix(zabbix, url, authtoken);
    }

    private String getAuthToken(Entity zabbix, String url) {
        try {
            ZabbixCallAPI<Authenticate> zabbixCallAPI = new ZabbixCallAPI<Authenticate>(null,
                "user.authenticate", new Authenticate());
            String json = s_gson.toJson(zabbixCallAPI, 
                new TypeToken<ZabbixCallAPI<Authenticate>>() {}.getType());
            NetworkResponse resp = NetworkUtil.performZabbix(url, new StringEntity(json),
                NetworkUtil.OpType.POST, NetworkUtil.DATA_TIMEOUT);
            validateResponse(resp);
            ZabbixResult<String> zabbixResult  = s_gson.fromJson(resp.getBody(), 
                new TypeToken<ZabbixResult<String>>(){}.getType());
            return zabbixResult.getResponse();
        } catch (Exception e) {
            LOG.WARN(this, e, "Failure authenticating against Zabbix Server: " + zabbix.getName());
        }
        return null;
    }

    private void checkZabbix(Entity zabbix, String url, String authToken) {
        try {
            ZabbixCallAPI<Services> zabbixCallAPI = new ZabbixCallAPI<Services>(authToken,
                "service.get", new Services());
            String json = s_gson.toJson(zabbixCallAPI, 
                new TypeToken<ZabbixCallAPI<Services>>() {}.getType());
            LOG.DEBUG(this, "Services Request: " + json);
            NetworkResponse resp = NetworkUtil.performZabbix(url, new StringEntity(json),
                NetworkUtil.OpType.POST, NetworkUtil.DATA_TIMEOUT);

            validateResponse(resp);
            ZabbixResult<Service[]> zabbixResult = s_gson.fromJson(resp.getBody(), 
                new TypeToken<ZabbixResult<Service[]>>(){}.getType());
            Service[] services = zabbixResult.getResponse();
            if (services == null) {
                m_status.set(MonitorConstants.HEALTH_STATE,
                    OpsviewUtil.HEALTH.Offline.toString());
                m_status.set(MonitorConstants.HEALTH,
                    "Zabbix monitor returned no service list: " + zabbix.getName());
                return;
            }

            boolean found = false;
            for (Service s : services) {
                if (s.getName() == null || !s.getName().equalsIgnoreCase(zabbix.get("serviceid"))) {
                    continue;
                }

                ZabbixCallAPI<ServicesSLA> zabbixSLA = new ZabbixCallAPI<ServicesSLA>(authToken,
                    "service.getsla", new ServicesSLA(s.getServiceid()));
                json = s_gson.toJson(zabbixSLA, 
                    new TypeToken<ZabbixCallAPI<ServicesSLA>>() {}.getType());
                LOG.DEBUG(this, "Services SLA Request: " + json);
                resp = NetworkUtil.performZabbix(url, new StringEntity(json),
                    NetworkUtil.OpType.POST, NetworkUtil.DATA_TIMEOUT);

                validateResponse(resp);
                LOG.DEBUG(this, "ServicesSLA Response: " + resp.getBody());
                ZabbixResult<Map<String, ServiceSLA>> slaResult = s_gson.fromJson(resp.getBody(), 
                    new TypeToken<ZabbixResult<Map<String, ServiceSLA>>>(){}.getType());
                Map<String, ServiceSLA> servicesla = slaResult.getResponse();
                if (servicesla == null || servicesla.size() != 1) {
                    m_status.set(MonitorConstants.HEALTH_STATE,
                        OpsviewUtil.HEALTH.Offline.toString());
                    m_status.set(MonitorConstants.HEALTH,
                        "Zabbix monitor returned no service SLA: " + zabbix.get("serviceid"));
                    return;
                }

                for (Map.Entry<String, ServiceSLA> e : servicesla.entrySet()) {
                    ServiceSLA sla = e.getValue();
                    s.setStatus(sla.getStatus());
                    m_status.set(MonitorConstants.HEALTH_STATE, getHealth(s.getStatus()));
                    m_status.set(MonitorConstants.METRIC + "Service Status", s.getStatus());
                    m_status.set(MonitorConstants.HEALTH,
                        "Zabbix monitoring indicates " + zabbix.get("serviceid") + 
                        " status is " + getZabbixStatus(s.getStatus()));
                    checkDependencies(s.getName(), s, services, false);
                }
                return;
            }

            m_status.set(MonitorConstants.HEALTH_STATE,
                OpsviewUtil.HEALTH.Offline.toString());
            m_status.set(MonitorConstants.HEALTH,
                "Zabbix monitor has no service: " + zabbix.get("serviceid"));
        } catch (Exception e) {
            LOG.WARN(this, e, "Failure retrieving Zabbix details: " + zabbix.getName());
            m_status.set(MonitorConstants.HEALTH_STATE,
                OpsviewUtil.HEALTH.Offline.toString());
            m_status.set(MonitorConstants.HEALTH,
                "Zabbix monitor unavailable: " + zabbix.getName() + " / " + zabbix.get("serviceid"));
        }
    }

    private void checkDependencies(final String name, Service svc, 
        Service[] services, boolean alertOnly) {
        if (svc.getDependencies() == null) {
            return;
        }

        for (Dependency d : svc.getDependencies()) {
            if (!svc.getServiceid().equals(d.getServiceupid())) {
                continue;
            }

            for (Service s : services) {
                if (d.getServiceid() != null &&
                    d.getServiceid().equals(s.getServiceid())) {
                    String health = getHealth(s.getStatus());
                    if (!alertOnly || !OpsviewUtil.HEALTH.Healthy.toString().equals(health)) {
                        m_status.set(MonitorConstants.METRIC + 
                            name + " - " + s.getName(), health);
                    }
                    if (!OpsviewUtil.HEALTH.Healthy.toString().equals(health)) {
                        checkDependencies(name + " - " + s.getName(), s, services, true);
                    }
                }
            }
        }
    }

    public String getHealth(final String status) {
        if (StringUtils.isBlank(status) ||
            status.equals("0") ||
            status.equals("1")) {
            return OpsviewUtil.HEALTH.Healthy.toString();
        } else if (status.equals("2") || status.equals("3")) {
            return OpsviewUtil.HEALTH.Warning.toString();
        } else if (status.equals("4")) {
            return OpsviewUtil.HEALTH.Alert.toString();
        } else {
            return OpsviewUtil.HEALTH.Outage.toString();
        }
    }

    public String getZabbixStatus(final String status) {
        if (StringUtils.isBlank(status) ||
            status.equals("0") ||
            status.equals("1")) {
            return "Ok";
        } else if (status.equals("2")) {
            return "Warning";
        } else if (status.equals("3")) {
            return "Average";
        } else if (status.equals("4")) {
            return "High";
        } else {
            return "Disaster";
        }
    }

    private void validateResponse(NetworkResponse resp) throws Exception {
        if (resp == null) {
            throw new Exception("Zabbix Server not available");
        }
        switch (resp.getStatusCode()) {
            case 200:
                return;
            case 400:
                LOG.ERROR(this, "Zabbix (" + resp.getStatusCode() + "): " + resp.getBody());
                throw new Exception("Zabbix Request Error (400)");
            case 500:
                LOG.ERROR(this, "Zabbix (" + resp.getStatusCode() + "): " + resp.getBody());
                throw new Exception("Zabbix Server Error (500)");
            default:
                LOG.ERROR(this, "Zabbix (" + resp.getStatusCode() + "): " + resp.getBody());
                throw new Exception(String.format("Zabbix Server Error (%d)", resp.getStatusCode()));
        }
    }
}
