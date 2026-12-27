package com.ebay.cloud.reparo.ar;

import net.sf.json.JSONArray;
import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;
import org.apache.http.HttpEntity;
import org.apache.http.entity.StringEntity;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.iaas.IaasManager;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.util.NetworkUtil.OpType;
import com.ebay.kernel.initialization.BaseInitializable;
import com.ebay.kernel.initialization.Initializable;
import com.ebay.kernel.initialization.InitializationContext;

public class ARManager {

    private static ARManager s_instance = null;
    private static Initializable s_initializable = null;
    private static final int RETRY_SEC = PaasContext.getIntProperty("ar.retrySec", 20);
    private static final int RETRIES = PaasContext.getIntProperty("ar.retries", 3);
    public static ARManager getInstance() {
        if (s_instance == null) {
            getInitializable();
        }
        if (s_instance == null) {
            LOG.FATAL(ARManager.class, Thread.currentThread().getStackTrace(),
                "AR manager is not initialized!");
        }
        return s_instance;
    }

    // Used with unit tests only!
    public static void setInstance(ARManager arManager) {
        s_instance = arManager;
    }

    public static synchronized Initializable getInitializable() {
        if (s_initializable == null) {
            BaseInitializable initializable = new BaseInitializable() {
                protected void initialize(final InitializationContext context) {
                    s_instance = new ARManager();
                }
                protected void shutdown(final InitializationContext context) {
                    s_initializable = null;
                }
            };
            s_initializable = initializable;
            return s_initializable;
        }
        return s_initializable;
    }

    public ARManager() {
        LOG.INFO(this, "ARManager initialized.");
    }

    private String getContactDetails(String appId, 
        String authtoken) {
        try {

            String query = PaasContext.getProperty("ar.rest.uri") + "/ar/repository/catalog/search";
            String request = "<?xml version='1.0' encoding='UTF-8' standalone='yes'?>"+
                                "<ns2:searchAssetsRequest "+
                                    "xmlns:ns2='http://www.ebay.com/marketplace/repository/v1/types'>"+
                                "<assetQuery>"+
                                    "<ns2:attributeCriteria>"+
                                        "<ns2:attributeCriterion>"+
                                            "<ns2:attributeValueString>"+appId+"</ns2:attributeValueString>"+
                                            "<ns2:attributeName>consumerID</ns2:attributeName>"+
                                        "</ns2:attributeCriterion>"+
                                    "</ns2:attributeCriteria>"+
                                "</assetQuery>"+
                                "<searchFilters>attribute</searchFilters>"+
                                "</ns2:searchAssetsRequest>";
            JSONObject result = getJSON(query, authtoken, request, NetworkUtil.OpType.POST);
            if (!result.containsKey("ack")) {
                return null;
            }
            String ack = result.getString("ack");

            if (!"Success".equalsIgnoreCase(ack)) {
                return null;
            }
            if (!result.containsKey("assetInfoList")) {
                return null;
            }
            JSONArray assetInfoJSON = result.getJSONArray("assetInfoList");
            if (assetInfoJSON.size() == 0) {
                return null;
            }
            JSONObject assetInfoFirstObj = (JSONObject) assetInfoJSON.get(0);
            if (!assetInfoFirstObj.containsKey("attributes")) {
                return null;
            }
            JSONArray attributes = assetInfoFirstObj.getJSONArray("attributes");
            for (Object attributeObj : attributes) {
                JSONObject attribute = (JSONObject) attributeObj;
                if (attribute.containsKey("attributeName") && "manager-owner".equalsIgnoreCase(attribute.getString("attributeName"))) {
                    return attribute.getString("attributeValueString");
                }
            }
            return null;

        } catch (Exception e) {           
            LOG.ERROR(this, e, "Failure check details via AR");
            return null;
        }
    }

    public void contactDetailsAR(Entity app) {
        try {
            IaasManager iaasManager = IaasManager.getInstance();
            final String authtoken = iaasManager.getAuth();
            if (StringUtils.isBlank(authtoken)) {
                LOG.ERROR(this, "Failure in authenticating");
            }
            String contact = getContactDetails(app.get("appId"), authtoken);
            app.set("userid", contact);
        } catch (Exception e) {
            LOG.ERROR(this, e, "Failure check status via IAAS: ");
        }
    }
    
    public JSONObject getJSON(String query, String iafToken, String request, OpType optype )
        throws Exception
    {
        HttpEntity httpEntity = null;
        if (request != null){          
            StringEntity stEntity = new StringEntity(request);
            stEntity.setContentType("application/xml");
            httpEntity = stEntity;
        }
        int tries = 0;
        do {
            if (tries > 0) {
                try {
                    Thread.sleep(RETRY_SEC * 1000);
                } catch (Exception e) {
                    //ignore
                }
            }
            tries++;

            try {
                String resp = IaasManager.getInstance().performWithAuth(query, httpEntity,
                    optype, iafToken, NetworkUtil.POST_TIMEOUT, true);
                if (!StringUtils.isBlank(resp)) {
                    return JSONObject.fromObject(resp);
                }
            } catch (Exception se) {
                if (tries > RETRIES) {
                    throw se;
                } else {
                    LOG.WARN(this, se, "Failure quering IAAS, retrying: " + query);
                }
            }
        } while (tries <= RETRIES && optype == NetworkUtil.OpType.GET);

        throw new Exception("Network request to AR failed after " + RETRIES + " retries");
    }
}
