package com.ebay.cloud.reparo.util;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.StringTokenizer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.apache.commons.io.IOUtils;
import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.XStreamWriter;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.thoughtworks.xstream.XStream;

import net.sf.json.JSON;
import net.sf.json.JSONArray;
import net.sf.json.JSONNull;
import net.sf.json.JSONObject;

public class EntityUtil {

    private final static Pattern IP_REGEX = Pattern.compile("\\d{1,3}(?:\\.\\d{1,3}){3}");
    private final static Pattern ASSET_REGEX = Pattern.compile("ASSET[0-9]{6,10}");
    private final static Pattern RACK_REGEX = Pattern.compile("(RNO|AMS|SYD|LVS|SLC|PHX|LUX):[A-Z0-9]{5}:[0-9\\-]{6,7}:[0-9]{2}:[0-9]{2}");
    private final static Pattern LOCATION_REGEX = Pattern.compile("(AMS|SYD|LVS|SLC|PHX|CHD|LUX)[0-9]{2}-[0-9]{2}-[0-9]{3,4}-[0-9]{4}");
    private final static Pattern FQDN_REGEX = Pattern.compile("[a-zA-Z0-9\\-\\.]{0,61}(\\.ebay\\.com|\\.ebayc3\\.com|\\.paypal\\.com)");

    public static EntityResult filter(final EntityResult r, final String filter) {
        if (StringUtils.isBlank(filter) || r == null || r.getResult() == null) {
            return r;
        }
        List<Entity> results = new ArrayList<Entity>();
        for (Entity e : r.getResult()) {
            if (filter.indexOf(e.getName()) >= 0) {
                results.add(e);
            }
        }
        return new EntityResult(results);
    }


    public static String getLabel(Entity entity, String property, boolean applabel) {
        if (entity == null) {
            return null;
        }
        String label = null;
        try {
            if (property != null) {
                label = entity.get(property);
                if (!StringUtils.isBlank(label)) {
                    return label;
                }
            }
            label = entity.get("label");
            if (!StringUtils.isBlank(label)) {
                return label;
            }

            label = entity.getName();
            int pos =  label.lastIndexOf("/");
            if (pos > 0) {
                label = label.substring(pos + 1);
            }

            if (applabel) {
                pos = label.lastIndexOf("__");
                if (pos >= 0) {
                    return label.substring(0, pos);
                }
            } else {
                pos = label.lastIndexOf("__");
                if (pos >= 0) {
                    return label.substring(pos + 2);
                }
            }
        } catch (Exception xe) {
            //ignore extract exceptions
        }
        return label;
    }

    public static String getLabel(EntityResult results, String property, 
        boolean applabel, String dflt) {
        if (results == null || results.getTotalNum() < 1) {
            return null;
        }
        String label = getLabel(results.getResult().get(0), property, applabel);
        if (StringUtils.isBlank(label) && dflt != null) {
            label = dflt;
        }
        return label;
    }

    // Parse a JSON list
    public static List<String> parseList(final String list)
    {
        if (list == null)
            return null;
        String plist = list.trim();
        if (plist.startsWith("[") && plist.endsWith("]"))
            plist = plist.substring(1, plist.length() - 1);
        if (StringUtils.isBlank(plist) ||
            "null".equalsIgnoreCase(plist) ||
            "{}".equals(plist)) {
            return null;
        }

        StringTokenizer st = new StringTokenizer(plist, ",");
        List<String> slist = new ArrayList<String>();
        while (st.hasMoreTokens())
        {
            String tok = st.nextToken().trim();
            if (tok.startsWith("\"") && tok.endsWith("\""))
                tok = tok.substring(1, tok.length() - 1);
            slist.add(tok);
        }

        return slist;
    }

    public static List<String> getPropertyList(Entity e, String name) {
        return parseList(e.get(name));
    }

    public static Map<String, Entity> buildMap(EntityResult result) {
        Map<String, Entity> map = new HashMap<String, Entity>();
        if (result != null && result.getResult() != null) {
            for (Entity e : result.getResult()) {
                map.put(e.getName(), e);
            }
        }
        return map;
    }

    public static JSONArray buildArray(Map<String, Integer> map) {
        JSONArray arr = new JSONArray();
        for (Map.Entry<String, Integer> e : map.entrySet()) {
            final JSONObject obj = new JSONObject();
            obj.put(e.getKey(), Integer.toString(e.getValue()));
            arr.add(obj);
        }
        return arr;
    }

    public static EntityResult marshallEntity(final String path,
        Map<String, String> properties) {
        List<Entity> entities = new ArrayList<Entity>();
        Entity entity = new Entity(Entity.STATEHUB_SERVICE, "unknown", path);
        entity.putAll(properties);
        entities.add(entity);
        return new EntityResult(entities);
    }

    public static List<String> getServiceIds(final EntityResult result) {
        List<String> serviceIds = new ArrayList<String>();
        for (Entity e : result.getResult()) {
            String id = e.getName();
            if (null != id) {
                serviceIds.add(id);
            }
        }

        return serviceIds;
    }
    public static String jsonDump(EntityResult en){
        XStream xstream = XStreamWriter.getStreamJSON();
        xstream.setMode(XStream.NO_REFERENCES);
        return xstream.toXML(en);
    }
    
    public static Entity toEntity(JSONObject jobj){
    	Entity en = new Entity(jobj.getString("_service"), jobj.getString("_name"), jobj.getString("_name"));
    	for(Object o:jobj.keySet())
    		if(o instanceof String){ 
				String key = (String) o;
				if(key.startsWith("_"))
					continue;
				en.set(key, jobj.getString(key));
    	}
    	return en;
    }
    public static EntityResult jsonLoad(InputStream input){
    	EntityResult er = new EntityResult();
    	
    	String json;
		try {
			json = IOUtils.toString(input);
		} catch (IOException e) {
			return er;
		}
    	JSONArray jarray = JSONArray.fromObject(json);
    	
    	
    	for(int i =0; i < jarray.size(); i++){
    		Entity en = toEntity(jarray.getJSONObject(i));
    		er.appendResult(en);
    	}
    	
    	return er;

    }
    public static String getJSONString(JSONObject json, String name) {
        if (json == null) {
            return null;
        }

        Object o = json.get(name);
        if (o == null || o instanceof JSONNull) {
            return null;
        }
        if (o instanceof JSON) {
            return o.toString();
        }
        if (o instanceof Double) {
            return Double.toString((Double)o);
        }
        if (o instanceof Integer) {
            return Integer.toString((Integer)o);
        }
        if (o instanceof Boolean) {
            return Boolean.toString((Boolean)o);
        }
        if (o instanceof ArrayList) {
            return (((ArrayList) o).size() > 0 ? "[\"" : "[")
                    + StringUtils.join((ArrayList) o, "\", \"")
                    + (((ArrayList) o).size() > 0 ? "\"]" : "]");
        }
        return (String)o;
    }

    public static JSONObject getJSON(String value) {
        if (StringUtils.isBlank(value) || EntityUtil.isNull(value)) {
            return null;
        }
        try {
            return JSONObject.fromObject(value);
        } catch (Exception e) {
            LOG.ERROR(EntityUtil.class, "Failure decoding value: " + value + 
                " Error: " + e.getMessage());
        }
        return null;
    }

    public static String stringifyJSON(String value) {
        if (StringUtils.isBlank(value) || EntityUtil.isNull(value)) {
            return "";
        }
        try {
            JSONObject json = JSONObject.fromObject(value);
            return json.toString(4);
        } catch (Exception e) {
            LOG.DEBUG(EntityUtil.class, "Failure decoding JSON: " + value + 
                " Error: " + e.getMessage());
        }
        return value;
    }

    private static boolean isNull(final String val) {
        return (val == null || "null".equalsIgnoreCase(val));
    }

    public static boolean assignRackAndAsset(final Entity e, boolean assetOnly, 
        boolean assignRack) {
        IndexManager indexManager = IndexManager.getInstance();
        // Verify the title contains the RACK and ASSET or not a ticket we can use
        String title = e.get("title");
        if (!StringUtils.isBlank(title)) {

            Matcher matcher = ASSET_REGEX.matcher(title);
            while (matcher.find()) {
                final String asset = matcher.group();
                if (Validator.isAsset(asset)) {
                    String q = asset.trim().replaceAll(" +", " ").toLowerCase();
                    while (q.endsWith(".") || q.endsWith(","))
                        q = q.substring(0, q.length() - 1); 

                    EntityResult r = indexManager.find(indexManager.getMaster(), 
                        "asset:" + q, 1, false);
                    if (r != null && r.getTotalNum() == 1 && r.getSingle() != null) {
                        Entity s = r.getSingle();
                        e.set(StateConstants.RACKID, s.get(StateConstants.RACKID));
                        e.setName(s.getName());
                        return true;
                    }

                    // Don't assign this ticket to a RACK, must be an ASSET ticket
                    LOG.DEBUG(EntityUtil.class, "Asset " + q + " not found: " + title);
                    return false;
                }
            }

            boolean skiprack = false;
            matcher = FQDN_REGEX.matcher(title);
            while (matcher.find()) {
                final String fqdn = matcher.group();
                skiprack = true;
                EntityResult r = indexManager.find(indexManager.getMaster(),
                    "server:" + fqdn, 1, false);
                if (r != null && r.getTotalNum() == 1 && r.getSingle() != null) {
                    Entity s = r.getSingle();
                    e.set(StateConstants.RACKID, s.get(StateConstants.RACKID));
                    e.setName(s.get(StateConstants.ASSETID));
                    return true;
                }
            }

            // Try ti find the FQDN, then do a search for the Asset
            matcher = IP_REGEX.matcher(title);
            while (matcher.find()) {
                final String ip = matcher.group();
                if (Validator.isIPAddress(ip)) {
                    skiprack = true;
                    EntityResult r = indexManager.find(indexManager.getMaster(),
                        "server*" + ip, 1, true);
                    if (r != null && r.getTotalNum() == 1 && r.getSingle() != null) {
                        Entity s = r.getSingle();
                        e.set(StateConstants.RACKID, s.get(StateConstants.RACKID));
                        e.setName(s.get(StateConstants.ASSETID));
                        return true;
                    }
                }
            }

            if (!assetOnly && !skiprack) {
                matcher = RACK_REGEX.matcher(title);
                while (matcher.find()) {
                    final String rack = matcher.group();
                    if (Validator.isRack(rack)) {
                        String q = rack.trim().replaceAll(" +", " ").toLowerCase();
                        while (q.endsWith(".") || q.endsWith(","))
                            q = q.substring(0, q.length() - 1); 
    
                        EntityResult r = indexManager.find(indexManager.getMaster(),
                            "rack:" + q, 1, false);
                        if (r != null && r.getTotalNum() == 1 && r.getSingle() != null) {
                            Entity s = r.getSingle();
                            e.set(StateConstants.RACKID, s.getName());
                            e.setName(s.getName());
                            return true;
                        } else if (assignRack) {
                            e.set(StateConstants.RACKID, rack);
                            e.setName(rack);
                            return true;
                        }
                    }
                }

                matcher = LOCATION_REGEX.matcher(title);
                while (matcher.find()) {
                    final String location = matcher.group();
                    final String rack = Validator.getRack(location);
                    if (!StringUtils.isBlank(rack)) {
                        String q = rack.trim().replaceAll(" +", " ").toLowerCase();
                        while (q.endsWith(".") || q.endsWith(","))
                            q = q.substring(0, q.length() - 1); 
    
                        EntityResult r = indexManager.find(indexManager.getMaster(),
                            "rack:" + q, 1, false);
                        if (r != null && r.getTotalNum() == 1 && r.getSingle() != null) {
                            Entity s = r.getSingle();
                            e.set(StateConstants.RACKID, s.getName());
                            e.setName(s.getName());
                            return true;
                        } else if (assignRack) {
                            e.set(StateConstants.RACKID, rack);
                            e.setName(rack);
                            return true;
                        }
                    }
                }
            }

            LOG.DEBUG(EntityUtil.class, "No Rack/Location/Asset/FQDN/IP: " + title);
        }
        return false;
    }
}
