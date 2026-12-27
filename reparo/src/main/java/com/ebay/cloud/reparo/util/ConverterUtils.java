package com.ebay.cloud.reparo.util;

import java.lang.reflect.Type;
import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.regex.Matcher;

import net.sf.json.JSON;
import net.sf.json.JSONNull;
import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;
import org.apache.commons.lang.math.NumberUtils;
import org.yaml.snakeyaml.DumperOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import org.yaml.snakeyaml.representer.Representer;

import com.ebay.cloud.reparo.api.Bootstrap;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;


public class ConverterUtils {

	
	public static Map<String, String> mapping_items = new HashMap<String,String>(){
		{
			put("memory::system::total","memorytotal");
			put("dmi::product::name","productname");
			put("dmi::manufacturer","manufacturer");
			put("dmi::product::serial_number","serialnumber");
			put("processors::count","processorcount");
			put("processors::physicalcount","physicalprocessorcount");
		}
	};
	
	public static List<String> refine_items = Arrays.asList("processor");
	
	
    public static Object getObject(JSONObject entity, String name) {
        if (!entity.containsKey(name) || entity.isNullObject() || entity.isArray() || entity.isEmpty()) {
            return null;
        }

        Object pval = entity.get(name);
        if (pval instanceof JSONNull) {
            return null;
        }

        return pval;
    }

    public static String getString(JSONObject entity, String name) {
        if (!entity.containsKey(name) || entity.isNullObject() || entity.isArray() || entity.isEmpty()) {
            return null;
        }

        if (entity.get(name) instanceof String) {
            return entity.getString(name);
        } else {
            return String.valueOf(entity.get(name));
        }
    }

    public static JSONObject convertToJSONObject(final JSON json) {
        if (json == null) {
            return null;
        } else if (json == JSONNull.getInstance() || json.isArray()) {
            return new JSONObject();
        } else {
            return (JSONObject) json;
        }
    }

    public static JSONObject convertToJSONObject(final String str) {
        if (StringUtils.isBlank(str)) {
            return null;
        }
        try {
            return JSONObject.fromObject(str);
        } catch (Exception e) {
            LOG.DEBUG(ConverterUtils.class, "Failure parsing JSON [" + e.getMessage() + "]: " + str);
        }

        return null;
    }
    
    public static Map<String, String> convertToJSONMap(final String str) {
        if (StringUtils.isBlank(str)) {
            return null;
        }
        try {
            Type type = new TypeToken<Map<String, String>>(){}.getType();
            Gson gson = new Gson();
            return gson.fromJson(str, type);
        } catch (Exception e) {
            LOG.DEBUG(ConverterUtils.class, "Failure parsing JSON [" + e.getMessage() + "]: " + str);
        }

        return null;
    }
    
    public static Map<String, Map<String, String>> convertJSONObjectToMap(final String str) {
        if (StringUtils.isBlank(str)) {
            return null;
        }
        try {
            Type type = new TypeToken<Map<String, Map<String, String>>>(){}.getType();
            Gson gson = new Gson();
            return gson.fromJson(str, type);
        } catch (Exception e) {
            LOG.DEBUG(ConverterUtils.class, "Failure parsing JSON [" + e.getMessage() + "]: " + str);
        }

        return null;
    }
    
    public static Map<String, Object> convertJSONObjectToMapObject(final String str) {
        if (StringUtils.isBlank(str)) {
            return null;
        }
        try {
            Type type = new TypeToken<Map<String, Object>>(){}.getType();
            Gson gson = new Gson();
            return gson.fromJson(str, type);
        } catch (Exception e) {
            LOG.DEBUG(ConverterUtils.class, "Failure parsing JSON [" + e.getMessage() + "]: " + str);
        }

        return null;
    }
    
    public static String convertMapToJsonString(final Object obj) {
        try {
            Gson gson = new Gson();
            return gson.toJson(obj);
        } catch (Exception e) {
            LOG.DEBUG(ConverterUtils.class, "Failure converting to json string " + obj);
        }

        return null;
    }

    public static String escapeJSONToString(final String str, final String element,
        final String offsetElement) {
        if (StringUtils.isBlank(str)) {
            return null;
        }

        StringBuffer result = new StringBuffer();
        int tail = 0;
        boolean finished = false;
        if (offsetElement != null) {
            int pos = str.indexOf("\"" + offsetElement + "\": {", tail);
            if (pos < 0) {
                finished = true;
            } else {
                result.append(str.substring(tail, pos + offsetElement.length() + 4));
                tail = pos + offsetElement.length() + 4;
            }
        }

        while (!finished && tail < str.length()) {
            int pos = str.indexOf("\"" + element + "\": {", tail);
            if (pos < 0) {
                finished = true;
                continue;
            }

            result.append(str.substring(tail, pos + element.length() + 4));
            tail = pos + element.length() + 4;
            if ((tail + 1 >= str.length()) ||
                (str.charAt(tail) == '{' && str.charAt(tail+1) == '}')) {
                finished = true;
                continue;
            }
            result.append('"');
            int depth = 0;
            boolean done = false;
            while (!done && tail < str.length()) {
                char c = str.charAt(tail);
                tail++;
                if (c == '"') {
                    result.append('\\');
                } else if (c == '\\') {
                    result.append('\\');
                } else if (c == '{') {
                    depth++;
                } else if (c == '}') {
                    depth--;
                    if (depth == 0) {
                        done = true;
                    }
                }
                result.append(c);
                if (done) {
                    result.append('"');
                }
            }
            if (!done) {
                LOG.ERROR(ConverterUtils.class, "Failure escaping JSON block");
                return str;
            }
        }
        result.append(str.substring(tail));
        return result.toString();
    }

    public static long sizeFromString(String size) {
        try {
            Pattern p = Pattern.compile("([\\d.]+)\\s?([GMkb ])", Pattern.CASE_INSENSITIVE);
            Matcher matcher = p.matcher(size);
            Map<String, Integer> powerMap = new HashMap<String, Integer>();
            powerMap.put("T", 4);
            powerMap.put("G", 3);
            powerMap.put("M", 2);
            powerMap.put("K", 1);
            powerMap.put("B", 0);
            powerMap.put(" ", 0);
            if (matcher.find()) {
                String number = matcher.group(1);
                int pow = powerMap.get(matcher.group(2).toUpperCase());
                BigDecimal bytes = new BigDecimal(number);
                if (pow > 0) {
                    bytes = bytes.multiply(BigDecimal.valueOf(1024).pow(pow));
                }
                return bytes.longValue();
            } 
            return NumberUtils.toLong(size);
        } catch (Exception ex) {
            LOG.WARN(ConverterUtils.class, "Failure parsing string: " + 
                size + " Error: " + ex.getMessage());
        }
        return -1;
    }

    public static String readableSize(long size, boolean showUnits) {
        if (size <= 0) 
            return "0";
        final String[] units = new String[] { "B", "kB", "MB", "GB", "TB" };
        int digitGroups = (int) (Math.log10(size)/Math.log10(1024));
        if (showUnits) {
            return new DecimalFormat("#,##0.#").format(size/Math.pow(1024, digitGroups)) + " " + units[digitGroups];
        } else {
            return new DecimalFormat("#,##0.#").format(size/Math.pow(1024, digitGroups));
        }       
    }
    
    public static EntityResult convertYaml(String yamlString, String assetid) {
        if (StringUtils.isBlank(yamlString)) {
            return null;
        }
        //support json payload
        JSONObject fact = Bootstrap.retrieveFact(yamlString);
	    if(null != fact){
	    	 yamlString = ConverterUtils.convertYamlStringFromJson(fact);
	    }
    	
        Entity payLoad = new Entity(Entity.NOVA_SERVICE, "yamlData", assetid);
        try {
            Yaml yaml = new Yaml(new SafeConstructor(), new Representer(), new DumperOptions(),
                    new CustomResolver());
            Map<Object, Object> map = (Map<Object, Object>) yaml.load(yamlString);
            for( Object key : map.keySet()) {
              if(map.get(key) != null) {
                payLoad.set((String)key,map.get(key).toString());
              }
            }
            return payloadconvert(new EntityResult(payLoad));
        } catch (Exception ex) {
            LOG.WARN(ConverterUtils.class, "Failure converting yamlString: " + 
                    yamlString + " Error: " + ex.getMessage());
        }
        return null;
    }

    public static EntityResult convertJson(String jsonString, String assetid) {
        if (StringUtils.isBlank(jsonString)) {
            return null;
        }
        Entity payLoad = new Entity(Entity.NOVA_SERVICE, "jsonData", assetid);
        try {
            JSONObject json = convertToJSONObject(jsonString);
            if (json == null) {
                LOG.WARN(ConverterUtils.class, "Failure parsing jsonString: " + jsonString);
                return null;
            }
            flattenJson(payLoad, "", json);
            return payloadconvert(new EntityResult(payLoad));
        } catch (Exception ex) {
            LOG.WARN(ConverterUtils.class, "Failure converting jsonString: " +
                    jsonString + " Error: " + ex.getMessage());
        }
        return null;
    }

    /**
     * Recursively flattens a JSON object into the Entity, joining nested keys
     * with "::" to match the payload convention used across reparo (e.g.
     * {@code dmi::product::name}, {@code memory::system::total}). Nested objects
     * are descended into; arrays and scalars are stored as their string value.
     */
    private static void flattenJson(Entity payLoad, String prefix, JSONObject json) {
        for (Object keyObj : json.keySet()) {
            String key = (String) keyObj;
            String fullKey = StringUtils.isBlank(prefix) ? key : prefix + "::" + key;
            Object value = json.get(key);
            if (value instanceof JSONObject) {
                flattenJson(payLoad, fullKey, (JSONObject) value);
            } else {
                payLoad.set(fullKey, getString(json, key));
            }
        }
    }
    
    public static String convertYamlStringFromJson(JSONObject jObject){
    	if(null == jObject) return null;
    	try {
    		Yaml yaml = new Yaml(new SafeConstructor(), new Representer(), new DumperOptions(),
                    new CustomResolver());
    		return yaml.dump(yaml.load(jObject.toString()));
		} catch (Exception e) {
			LOG.ERROR(ConverterUtils.class, "Failure converting yamlString from jsonObject");
		}
    	return null;
    }
    
    /**
     * @desc convert json str to yaml str
     * @param jsonStr
     *
     * @return
     */
    public static String convertToYamlString(String jsonStr){
    	if(null == jsonStr) return null;
    	try {
    		Yaml yaml = new Yaml(new SafeConstructor(), new Representer(), new DumperOptions(),
                    new CustomResolver());
    		return yaml.dump(yaml.load(jsonStr));
		} catch (Exception e) {
			LOG.ERROR(ConverterUtils.class, "Failure converting yamlString from string");
		}
    	return null;
    }
    public static String getHealthMsg(final String errorCode, final String faultdesc, final String faultcode,
            final String user) {
        JSONObject health = new JSONObject();
        health.put("errorCode", errorCode);
        health.put("exceptionDesc", faultdesc);
        health.put("faultCode", faultcode);
        health.put("owner", user);
        return health.toString();
    }

    public static Double tryParseToDouble(String val){
        try{
            return Double.parseDouble(val);
        }catch (NumberFormatException ex){
            //ignore
            return 0D;
        }
    }
    public static Float tryParseToFloat(String val){
        try{
            return Float.parseFloat(val);
        }catch (NumberFormatException ex){
            //ignore
            return 0F;
        }
    }
    public static Integer tryParseToInteger(String val){
        try{
            return Integer.parseInt(val);
        }catch (NumberFormatException ex){
            //ignore
            return 0;
        }
    }
    
    
    /**
     * convert new version payload to traditional format
     * https://jirap.corp.ebay.com/browse/CLCM-4765
     * @param payload
     * @param assetid
     * @return
     */
    public static EntityResult payloadconvert(EntityResult assetEntityResult){
    	
    	if (null != assetEntityResult && assetEntityResult.getTotalNum() == 1){
    		Entity fact_entity = assetEntityResult.getSingle();
    		for(String str_key : mapping_items.keySet()){
    			if (fact_entity.contains(str_key)){
    				String mapping_str = mapping_items.get(str_key);
    				LOG.INFO(ConverterUtils.class, String.format("item %s need mapping to %s", str_key,mapping_str));
    				fact_entity.set(mapping_str, fact_entity.get(str_key));
    			}
    		}
    		for(String refine_key : refine_items){
    			String  pattern_key = null;
    			if(StringUtils.equalsIgnoreCase(refine_key, "processor")){
    				 pattern_key = refine_key+"0";
    			}else{
    				 pattern_key = refine_key+"1";
    			}
    			if (!fact_entity.contains(pattern_key)){
					LOG.INFO(ConverterUtils.class, String.format("refine item %s to old format", refine_key));
					fact_entity.set(pattern_key, fact_entity.get(refine_key));
				}
    		}
    		
    	}
    	return assetEntityResult;
    }
}
