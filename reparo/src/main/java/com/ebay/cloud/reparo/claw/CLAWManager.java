package com.ebay.cloud.reparo.claw;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;

import net.sf.json.JSONArray;
import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;
import org.apache.http.HttpEntity;
import org.apache.http.HttpStatus;
import org.apache.http.entity.StringEntity;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.config.Health;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.iaas.IaasManager;
import com.ebay.cloud.reparo.util.EntityComparable;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.util.NetworkUtil.NetworkResponse;
import com.ebay.cloud.reparo.util.NetworkUtil.OpType;
import com.ebay.cloud.reparo.util.ServletUtils;
import com.ebay.kernel.initialization.BaseInitializable;
import com.ebay.kernel.initialization.Initializable;
import com.ebay.kernel.initialization.InitializationContext;

public class CLAWManager
{
    private static CLAWManager s_instance = null;
    private static Initializable s_initializable = null;
    private volatile long m_lastNuggets = 0;
    private volatile EntityResult m_nuggets = null;
    private volatile HashSet<String> m_nuggetSet = null;
    
    public static CLAWManager getInstance() {
        if (s_instance == null) {
            getInitializable();
        }
        if (s_instance == null) {
            LOG.FATAL(CLAWManager.class, Thread.currentThread().getStackTrace(),
                "CLAW manager is not initialized!");
        }
        return s_instance;
    }

    // Used with unit tests only!
    public static void setInstance(CLAWManager clawManager) {
        s_instance = clawManager;
    }

    public static synchronized Initializable getInitializable() {
        if (s_initializable == null) {
            BaseInitializable initializable = new BaseInitializable() {
                protected void initialize(final InitializationContext context) {                   
                    s_instance = new CLAWManager();
                }
                protected void shutdown(final InitializationContext context) {
                    s_initializable = null;
                }
            };
            s_initializable = initializable;
            return s_initializable;
        }
        
        if (s_instance == null) {
            s_instance = new CLAWManager();
        }
        return s_initializable;
    }

    public CLAWManager() {
        LOG.INFO(this, "CLAWManager initialized.");
    }
    
    public boolean isHealthy(PaasResponse r) {
        if (!PaasContext.isCLAWHealthy()) {
            r.getStatus().setStatusCode(PaasStatus.ERROR);
            r.getStatus().setMessage(PaasContext.getProperty("ctx.outage." + Health.OUTAGE_CLAW));
            return false;
        }
        return true;
    }
    
    public boolean flexup(PaasResponse r, String targets) {
        final String query = PaasContext.getProperty("claw.rest.uri")+"/tech-refresh/request/ip/"
            + PaasContext.getProperty("claw.username","_STRATUS_IAAS")+ 
            "/PARALLEL_TASKS/false/true";
        try {
            final JSONObject request = new JSONObject();
            JSONArray ipArray = new JSONArray();
            String[] ipAddressArray = targets.split("[\\s,]+");
            if (ipAddressArray.length > 1) {
                for (String ipAddress : ipAddressArray) {
                    ipArray.add(ipAddress);
                }
            } else {
                ipArray.add(targets);
            }
            request.put("ipAddresses", ipArray);
            LOG.DEBUG(this, "request:"+request.toString());
            JSONObject result = getJSON(query, null, request, NetworkUtil.OpType.POST);
            LOG.DEBUG(this, "result:"+result.toString());
            if (result.containsKey("requestId")) {
                String requestId = result.getString("requestId");
                r.setId(requestId);
                return true;
            } else {
                r.getStatus().setStatusCode(PaasStatus.ERROR);
                r.getStatus().setMessage("No response message from CLAW on flexup: " + result.toString());
                return false;
            }
        } catch (Exception e) {
            r.getStatus().setStatusCode(PaasStatus.ERROR);
            r.getStatus().setMessage("Failure flexing up:" + e.getMessage());
            LOG.ERROR(this, e, "Failure flexing up: ");
            return false;
        }
    }
    
    public boolean techRefresh(PaasResponse r, String targets) {
        final String query = PaasContext.getProperty("claw.rest.uri")+"/tech-refresh/request/ip/"
            + PaasContext.getProperty("claw.username","_STRATUS_IAAS")+ 
            "/SEQUENTIAL_STOP_ON_FAILURE/false/true";
        try {
            final JSONObject request = new JSONObject();
            JSONArray ipArray = new JSONArray();
            String[] ipAddressArray = targets.split(",");
            if (ipAddressArray.length > 1) {
                for (String ipAddress : ipAddressArray) {
                    ipArray.add(ipAddress);
                }
            } else {
                ipArray.add(targets);
            }
            request.put("ipAddresses", ipArray);
            LOG.DEBUG(this, "request:"+request.toString());
            JSONObject result = getJSON(query, null, request, NetworkUtil.OpType.POST);
            LOG.DEBUG(this, "result:"+result.toString());
            if (result.containsKey("requestId")) {
                String requestId = result.getString("requestId");
                r.setId(requestId);
                return true;
            } else {
                r.getStatus().setStatusCode(PaasStatus.ERROR);
                r.getStatus().setMessage("No response message from CLAW on tech refresh: " + result.toString());
                return false;
            }
        } catch (Exception e) {
            r.getStatus().setStatusCode(PaasStatus.ERROR);
            r.getStatus().setMessage("Failure tech refreshing :" + e.getMessage());
            LOG.ERROR(this, e, "Failure tech refreshing : ");
            return false;
        }
    }
    
    public boolean flexdown(PaasResponse r, final String target, final String hostname, 
            final String nugget, final String loadBalancer, final JSONArray pools) {
        final String query = PaasContext.getProperty("claw.rest.uri")+"/workflow/start/cleanup/"
            + PaasContext.getProperty("claw.username","_STRATUS_IAAS");
        try {
            final JSONObject request = new JSONObject();
            JSONArray ipArray = new JSONArray();
            JSONObject ipaddress = new JSONObject();
            ipaddress.put("ipAddress", target);
            ipaddress.put("hostName", hostname);
            ipArray.add(ipaddress);
            request.put("nugget", nugget);
            request.put("autoConfirm", true);
            request.put("loadBalancer", loadBalancer);
            request.put("pools", pools);
            request.put("computes", ipArray);
            LOG.DEBUG(this, "request:"+request.toString());
            JSONObject result = getJSON(query, null, request, NetworkUtil.OpType.DELETE);
            LOG.DEBUG(this, "result:"+result.toString());
            if (result.containsKey("requestId")) {
                String requestId = result.getString("requestId");
                r.setId(requestId);
                if (StringUtils.isBlank(requestId) || "null".equalsIgnoreCase(requestId)) {
                    r.getStatus().setMessage("No response message from CLAW on cleanup: " + result.toString());
                }
                return true;
            } else {
                r.getStatus().setStatusCode(PaasStatus.ERROR);
                r.getStatus().setMessage("No response message from CLAW on cleanup: " + result.toString());
                return false;
            }
        } catch (Exception e) {
            r.getStatus().setStatusCode(PaasStatus.ERROR);
            r.getStatus().setMessage("Failure cleaning up:" + e.getMessage());
            LOG.ERROR(this, e, "Failure cleaning up: ");
            return false;
        }
    }

    public boolean getJobStatus(PaasResponse r, String jobid) throws Exception {
        final String query = PaasContext.getProperty("claw.rest.uri")+"/tech-refresh/request/"+jobid;
        IaasManager iaasManager = IaasManager.getInstance();
        JSONObject result = iaasManager.getJSON(query, null, null, NetworkUtil.OpType.GET);
        if (result.containsKey("status")) {
            String executionStatus = result.getString("status");
            if ("COMPLETED".equals(executionStatus)){
                r.getStatus().setStatusCode(PaasStatus.OK);
                r.getStatus().setMessage("Flexup successful");
            } else if ("ERRORED".equals(executionStatus) || "FAILED".equals(executionStatus) || "CANCELLED".equals(executionStatus)){
                r.getStatus().setStatusCode(PaasStatus.ERROR);
                r.getStatus().setMessage(result.getString("details"));
            } else {
                r.getStatus().setStatusCode(PaasStatus.INPROGRESS);
                r.getStatus().setMessage("Flexup in progress");
            }
            return true;
         }
         r.getStatus().setStatusCode(PaasStatus.ERROR);
         return false;
    }
    
    public boolean getWorkflowStatus(PaasResponse r, String jobid) throws Exception {
        final String query = PaasContext.getProperty("claw.rest.uri")+"/workflow/status/"+jobid;
        IaasManager iaasManager = IaasManager.getInstance();
        JSONObject result = iaasManager.getJSON(query, null, null, NetworkUtil.OpType.GET);
        if (result.containsKey("status")) {
            String executionStatus = result.getString("status");
            if ("COMPLETED".equals(executionStatus)){
                r.getStatus().setStatusCode(PaasStatus.OK);
                r.getStatus().setMessage("Flexup successful");
            } else if ("ERRORED".equals(executionStatus) || "FAILED".equals(executionStatus) || "CANCELLED".equals(executionStatus)){
                r.getStatus().setStatusCode(PaasStatus.ERROR);
                r.getStatus().setMessage(result.containsKey("details") ? result.getString("details") : 
                    (result.containsKey("message") ? result.getString("message") : ""));
            } else {
                r.getStatus().setStatusCode(PaasStatus.INPROGRESS);
                r.getStatus().setMessage("Flexup in progress");
            }
            return true;
         }
         r.getStatus().setStatusCode(PaasStatus.ERROR);
         return false;
    }
    
    public JSONObject getJSON(String query, String iafToken, Object request, OpType optype )
            throws Exception
    {
        HttpEntity httpEntity = null;
        if(request != null && (request instanceof JSONObject || request instanceof JSONArray) ){          
            StringEntity stEntity = new StringEntity(request.toString(), "UTF-8");
            stEntity.setContentType("application/json");
            httpEntity = stEntity;           
        } else {
            throw new Exception("Wrong input request to IAAS");
        }
        NetworkResponse resp = NetworkUtil.performPaas(query, httpEntity,
            optype, null, null, iafToken, null, null, NetworkUtil.POST_TIMEOUT, null);
        if (resp == null) {
            throw new Exception("Network request to CLAW failed, no HTTP response.");
        }

        if (resp.getStatusCode() != HttpStatus.SC_OK &&
            resp.getStatusCode() != HttpStatus.SC_ACCEPTED) {
            throw new Exception("CLAW failure [" + resp.getStatusCode() + "] " + 
                query + " body: " + request + " response: " + 
                ServletUtils.formatString(resp.getBody(), 512, true));
        }

        return JSONObject.fromObject(resp.getBody());
    }
    
    public EntityResult v3nuggets() {
        Calendar c = Calendar.getInstance();
        long now = c.getTime().getTime() / 1000;
        if (m_nuggets == null || 
            m_lastNuggets + PaasContext.getIntProperty("claw.v3nuggets.timeout", 3600) < now) {
            try {
                String resp = NetworkUtil.perform(PaasContext.getProperty("claw.v3nuggets.uri"), 
                    null, NetworkUtil.OpType.GET, null, null, 
                    null, null, null, NetworkUtil.CHECK_TIMEOUT, true);
                if (!StringUtils.isBlank(resp)) {
                    EntityResult nuggets = marshallNuggets(resp);
                    if (nuggets != null && nuggets.getTotalNum() > 0) {
                        m_nuggets = nuggets;
                        m_lastNuggets = now;
                    }
                }
            } catch (Exception e) {
                LOG.ERROR(this, "Error Marshalling the V3 nuggets " +  e.getMessage());
            }
        }
        return m_nuggets;
    }

    private EntityResult marshallNuggets(String resp) {
        resp = resp.substring(1, resp.length()-1);
        String[] nuggets = resp.split(",");
        int totalNum = nuggets.length;
        List<Entity> entities = new ArrayList<Entity>();
        int i = 0;
        while(i < totalNum) {
            String nugget =  nuggets[i].substring(1, nuggets[i].length() - 1);
            if (nugget.trim().length() > 0) {
                Entity e = new Entity(Entity.CLAW_SERVICE, "v3nuggets", 
                        nugget);
                entities.add(e);
                  
            }
            i++;
        }
        Collections.sort(entities, new EntityComparable());
        return new EntityResult(entities, totalNum);
    }
    
    
    public boolean hasNugget(String nuggetName) {
        if (StringUtils.isBlank(nuggetName)) {
            return false;
        }
        Calendar c = Calendar.getInstance();
        long now = c.getTime().getTime() / 1000;
        if (m_nuggets == null || 
            m_lastNuggets + PaasContext.getIntProperty("claw.v3nuggets.timeout", 3600) < now) {
            LOG.DEBUG(this, "Not taking from cache:");
            try {
                    EntityResult nuggets =v3nuggets();
                    if (nuggets != null && nuggets.getTotalNum() > 0) {
                        m_nuggets = nuggets;
                        m_lastNuggets = now;
                    }
            } catch (Exception e) {
                LOG.ERROR(this, "Error Marshalling the V3 nuggets " +  e.getMessage());
            }
        }
        if (m_nuggets != null && m_nuggets.getTotalNum() > 0) {
            for (Entity e : m_nuggets.getResult()) {
                if (nuggetName.equalsIgnoreCase(e.getName())) {
                    return true;
                }
            } 
        }      
        return false;
    }
}
