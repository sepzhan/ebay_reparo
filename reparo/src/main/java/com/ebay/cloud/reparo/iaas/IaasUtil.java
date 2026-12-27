package com.ebay.cloud.reparo.iaas;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.apache.commons.lang.StringUtils;

import net.sf.json.JSONArray;
import net.sf.json.JSONObject;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.util.EntityComparable;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;

public class IaasUtil
{
    public static final String OSPROFILE_NAME = "@name";
    public static final String OSPROFILE_VERSION = "@version";
    public static final String OSPROFILE_HREF = "@href";
    public static final String OSPROFILE_STATE = "state";
    public static final String OS_PROFILES ="os-profiles";
    public static final String OS_PROFILE ="os-profile";
    public static final String OS_PROFILE_TYPE = "os-profile-type";
    public static final String OS_FAMILY = "os-family";
    public static final String OSPROFILE_DESCRIPTION = "description";
    public static final String PROPERTIES ="properties";
    public static final String PROPERTY ="property";
    public static final String PROPERTY_NAME ="@name";
    public static final String PROPERTY_VALUE ="$";

    public static void loadOSProfiles() {
        try {
            IaasManager.getInstance().osProfiles(true, true);
            LOG.DEBUG(IaasUtil.class, "IAAS profiles reloaded.");
        } catch (Exception e) {
            LOG.ERROR(IaasUtil.class, e, "Failure loading OS profiles");
        }
    }

    public static EntityResult marshallOsProfiles(JSONObject json) throws Exception
    {
        // Retrieve the base result object from the JSON Entity object
        final JSONObject result = getResultForOsProfiles(json);
        if (result == null) {
            LOG.WARN(IaasUtil.class, "Failure marshalling entity: " + json.toString());
            return null;
        }

        int totalNum = result.getJSONArray("os-profile").size();
        List<Entity> entities = new ArrayList<Entity>();
        for (Object eresult : result.getJSONArray("os-profile")) {
            final JSONObject jsonResult = (JSONObject)eresult;
            
            Entity e = new Entity(Entity.IAAS_SERVICE, "osprofile", 
                jsonResult.getString(OSPROFILE_NAME));
            e.set("version", jsonResult.getString(OSPROFILE_VERSION));
            e.set("href", jsonResult.getString(OSPROFILE_HREF));
            e.set("state", jsonResult.getString(OSPROFILE_STATE));
            extractProperties(jsonResult.getString(OSPROFILE_HREF), e);
            entities.add(e);
        }
        Collections.sort(entities, new EntityComparable());
        return new EntityResult(entities, totalNum);
    }
    
    public static Entity blessedOSProfile(String profileName) throws Exception {
        String query = PaasContext.getProperty("iaas.osprofiles.query.uri") + 
                "filter=name='"+profileName+"'&state='BLESSED'&cos-supported='production'";
        String resp = IaasManager.getInstance().performWithAuth(query,
            null, NetworkUtil.OpType.GET, NetworkUtil.CHECK_TIMEOUT, true);
            if (!StringUtils.isBlank(resp)) {
                JSONObject json = JSONObject.fromObject(resp);
                final JSONObject result = getResultForOsProfiles(json);
                if (result == null) {
                    LOG.WARN(IaasUtil.class, "Failure marshalling entity: " + json.toString());
                    return null;
                }
                for (Object eresult : result.getJSONArray("os-profile")) {
                    final JSONObject jsonResult = (JSONObject)eresult;
                    if ("BLESSED".equalsIgnoreCase(jsonResult.getString(OSPROFILE_STATE))) {
                        Entity e = new Entity(Entity.IAAS_SERVICE, "osprofile", 
                                jsonResult.getString(OSPROFILE_NAME));
                        e.set("version", jsonResult.getString(OSPROFILE_VERSION));
                        e.set("href", jsonResult.getString(OSPROFILE_HREF));
                        e.set("state", jsonResult.getString(OSPROFILE_STATE));
                        return e;
                    }                   
                }
            }
       return null;
    }

    private static void extractProperties(String href, Entity e) {
        try {
            String resp = IaasManager.getInstance().performWithAuth(href,
                    null, NetworkUtil.OpType.GET, NetworkUtil.CHECK_TIMEOUT, true);
            if (resp != null) {
                JSONObject json = JSONObject.fromObject(resp);
                if (json == null || json.isNullObject()) {
                    LOG.WARN(IaasUtil.class, "No json data found.");
                    return;
                }
                if (!json.containsKey(OS_PROFILE)) {
                    return;
                }
                JSONObject osprofiles = json.getJSONObject(OS_PROFILE);                
                if (!osprofiles.containsKey(PROPERTIES)) {
                    return; 
                }
                JSONObject properties = osprofiles.getJSONObject(PROPERTIES);
                if (!properties.containsKey(PROPERTY)) {
                    return;
                }
                JSONArray property = properties.getJSONArray(PROPERTY);
                for (Object prop : property) {
                    JSONObject attribute = (JSONObject) prop;
                    if (OS_PROFILE_TYPE.equals(attribute.get(PROPERTY_NAME))) {
                        e.set("profile_type", attribute.getString(PROPERTY_VALUE));
                    }
                    
                    if (OSPROFILE_DESCRIPTION.equals(attribute.get(PROPERTY_NAME))) {
                        e.set("profile_desc", attribute.getString(PROPERTY_VALUE));
                    }
                    
                    if (OS_FAMILY.equals(attribute.get(PROPERTY_NAME))) {
                        e.set("profile_family", attribute.getString(PROPERTY_VALUE));
                    }
                }
            }
        } catch (Exception e1) {
            LOG.WARN(IaasUtil.class, "Unable to retrieve properties from:"+href);
        }
        
    }

    private static JSONObject getResultForOsProfiles(JSONObject json) throws Exception {
        if (json == null || json.isNullObject()) {
            LOG.WARN(IaasUtil.class, "Entity has no result object.");
            return null;
        }
        final JSONObject result = json.getJSONObject(OS_PROFILES);
        if (result == null || result.isNullObject()) {
            LOG.WARN(IaasUtil.class, "Entity result has no results.");
            return null;
        }
        return result;
    }
}
