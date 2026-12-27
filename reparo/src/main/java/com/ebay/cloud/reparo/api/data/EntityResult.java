package com.ebay.cloud.reparo.api.data;

import java.io.Serializable;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.apache.commons.lang.StringUtils;
import org.apache.commons.lang.exception.ExceptionUtils;
import org.apache.commons.lang3.ObjectUtils;

import com.ebay.cloud.reparo.cache.CacheManager;
import com.ebay.cloud.reparo.index.BuildIndex;
import com.ebay.cloud.reparo.multisku.SkuFirmwareVersionCache;
import com.ebay.cloud.reparo.multisku.SkuFirmwareVersionMaps;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.google.common.base.Splitter;
import com.thoughtworks.xstream.annotations.XStreamAlias;

@XStreamAlias("result")
final public class EntityResult implements Serializable {
    private static final long serialVersionUID = 6236053809759237990L;
    protected int totalNum = 0;
    protected int totalScanned = 0;
    protected long lastModifiedTime = 0;
    protected long indexTime = 0;
    protected List<Entity> result;
    protected Entity metadata;
    protected transient Throwable error;
    protected transient String errorContext;

    public EntityResult() {
        setLastModifiedTime();
    }

    public EntityResult(List<Entity> result, int totalNum) {
        setLastModifiedTime();
        setResult(result);
        if (result == null || totalNum > result.size()) {
            this.totalNum = totalNum;
        }
    }
    
    public EntityResult(List<Entity> result) {
        setLastModifiedTime();
        setResult(result);
    }

    public EntityResult(Entity result) {
        setLastModifiedTime();
        setResult(result);
    }

    /**
     * Records that the lookup which produced this result failed (e.g. a backend connectivity
     * failure), rather than genuinely finding nothing. {@code context} is a short label for what
     * was being looked up (e.g. "CMS query failed") — the caller supplies it because only the
     * caller knows which backend/operation it was; this class is backend-agnostic.
     * <p>
     * {@link #getFirst()}/{@link #getSingle()} still return {@code null} either way — this class
     * is used too widely to safely start throwing from those. A caller that needs to distinguish a
     * real failure from "not found" should check {@link #hasError()} itself and throw, e.g.:
     * <pre>
     * EntityResult r = StateServer.getInstance().asset(rackid, assetId, SOURCE.DEFAULT);
     * if (r != null &amp;&amp; r.hasError()) {
     *     throw new DataException(r.errorMessage(), r.getError());
     * }
     * </pre>
     */
    public void setError(String context, Throwable cause) {
        this.errorContext = context;
        this.error = cause;
    }

    public Throwable getError() {
        return error;
    }

    public boolean hasError() {
        return error != null;
    }

    /**
     * A message describing {@link #getError()}, for callers that check {@link #hasError()} and
     * decide for themselves whether to throw — see the class javadoc on {@link #setError}.
     */
    public String errorMessage() {
        String context = (errorContext != null) ? errorContext : "Query failed";
        return context + ": " + ExceptionUtils.getRootCauseMessage(error);
    }

    public Entity getFirst() {
        if (result != null) {
            if (result.size() >= 1) {
                return result.get(0);
            }
        }
        return null;
    }

    public EntityResult shallowClone(){
    	EntityResult res = new EntityResult();
    	for(Entity en: this.result){
    		res.appendResult(en.shallowClone());
    	}
    	return res;
    }

    public Entity getSingle() {
        if (result != null) {
            if (result.size() > 1) {
                throw new DataException("More than one entity found");
            } else if (result.size() == 1) {
                return result.get(0);
            }
        }
        return null;
    }

    public int getTotalNum() {
        return this.totalNum;
    }
    public void setTotalNum(int num) {
        this.totalNum = num;
    }

    public int getTotalScanned() {
        return this.totalScanned;
    }
    public void setTotalScanned(int scanned) {
        this.totalScanned = scanned;
    }

    public long getIndexTime() {
        return this.indexTime;
    }
    public void setIndexTime(long indexTime) {
        this.indexTime = indexTime;
    }

    public void setLastModifiedTime() {
        Calendar c = Calendar.getInstance();
        this.lastModifiedTime = c.getTime().getTime() / 1000;
    }

    public Entity getMetadata() {
        return this.metadata;
    }
    public void setMetadata(Entity metadata) {
        this.metadata = metadata;
    }
    public void setMetadata(final String name, final String value) {
        if (this.metadata == null) {
            this.metadata = new Entity("metrics", null, null);
        }
        this.metadata.set(name, value);
    }
    public void addMetadata(Entity metadata) {
        if (this.metadata == null) {
            this.metadata = metadata;
        } else if (metadata != null) {
            this.metadata.putAll(metadata.getAll());
        }
    }

    public List<Entity> getResult() {
        return this.result;
    }

    public void setResult(Entity entity) {
        if (entity == null) {
            return;
        }
        List<Entity> list = new ArrayList<Entity>();
        list.add(entity);
        setResult(list);
    }

    public void setResult(List<Entity> result) {
        this.result = result;
        if (result != null) {
            this.totalNum = result.size();
        } else {
            this.totalNum = 0;
        }
    }

    public void appendResult(List<Entity> result) {
        if (result == null) {
            return;
        }
        if (this.result == null) {
            setResult(result);
        } else {
        	this.result.addAll(result);
        }
        this.totalNum = this.result.size();
    }

    public void appendResult(Entity entity) {
        if (entity == null) {
            return;
        }
        if (this.result == null) {
            setResult(entity);
        } else {
        	this.result.add(entity);
        }
        this.totalNum = this.result.size();
    }

    public int countContains(String attribute) {
        if (result == null)
            return 0;
        int count = 0;
        for (Entity e : result) {
            if (e.contains(attribute)) {
                count++;
            }
        }
        return count;
    }
    
    public int countService(String service) {
        if (result == null)
            return 0;
        int count = 0;
        for (Entity e : result) {
            if (StringUtils.equalsIgnoreCase(e.getService(), service)) {
                count++;
            }
        }
        return count;
    }
    
    public int countContains(String attribute, String service) {
        if (result == null)
            return 0;
        int count = 0;
        for (Entity e : result) {
            if (e.contains(attribute) && StringUtils.equalsIgnoreCase(e.getService(), service)) {
                count++;
            }
        }
        return count;
    }

    public boolean containsEntity(String attribute, String value) {
        if (result == null) {
            return false;
        }
        for (Entity e : result) { 
            if (e.matches(attribute, value)) {
                return true;
            }
        }
        return false;
    }
    
    public int countEntities(String attribute, String value) {
        if (result == null) {
            return 0;
        }
        int count = 0;
        for (Entity e : result) { 
            if (e.matches(attribute, value)) {
                count++;
            }
        }
        return count;
    }
    
    public int countEntities(String attribute, String value, String attribute2, String value2) {
        if (result == null) {
            return 0;
        }
        int count = 0;
        for (Entity e : result) { 
            if (e.matches(attribute, value) && e.matches(attribute2, value2)) {
                count++;
            }
        }
        return count;
    }
    
    public int countEntities(String attribute, String value, String service) {
        if (result == null) {
            return 0;
        }
        int count = 0;
        for (Entity e : result) { 
            if (e.matches(attribute, value) && StringUtils.equalsIgnoreCase(e.getService(), service) ) {
                count++;
            }
        }
        return count;
    }
    

    public int countEntitiesLike(String attribute, String value) {
        if (result == null) {
            return 0;
        }
        int count = 0;
        for (Entity e : result) { 
            if (e.like(attribute, value)) {
                count++;
            }
        }
        return count;
    }
    
    public Map<String, Long[]> getAveMap(String field, String field2) {
        if (this.result == null)
            return null;
        Map<String, Long[]> map = new HashMap<String, Long[]>();
        
        for (Entity e : this.result) {
            String value = e.get(field);
            if (StringUtils.isBlank(value)) {
                continue;                
            }
            String value2 = e.get(field2);
            long days = -1;
            try{
            	days = Long.parseLong(value2);
            }catch(Exception ignore){}
        
            Long[] list = map.get(value);
            if (list == null) {
                list = new Long[3];
                list[0] = 1L;
                if(days>0){
	                list[1] = days;
	                list[2] = 1L;
                }
            } else {
            	list[0] += 1;
            	if(days>0){            		
            		list[1] += days;
            		list[2] += 1;            			
            	}
            }
            
            map.put(value, list);   
                                   
        }
        return map;
    }
    
    public Map<String, Integer> getMap(String field, boolean inclEmpty, boolean split) {
        if (this.result == null)
            return null;
        Map<String, Integer> map = new HashMap<String, Integer>();
        for (Entity e : this.result) {
            String value = e.get(field);
            if (StringUtils.isBlank(value)) {
                if (!inclEmpty) {
                    continue;
                }
                value = "none";
            }
            if (split) {
                for (String svalue : StringUtils.split(value, ',')) {
                    Integer i = map.get(svalue.trim());
                    if (i == null) {
                        i = new Integer(1);
                    } else {
                        i++;
                    }
                    map.put(svalue.trim(), i);
                }
            } else {
                Integer i = map.get(value);
                if (i == null) {
                    i = new Integer(1);
                } else {
                    i++;
                }
                map.put(value, i);
            }
        }
        return map;
    }
    
    public static Map<String, String> splitToMap(String in) {
        return Splitter.on(",").withKeyValueSeparator(":").split(in);
    }
    /**
     * deal with filter with dual keys
     * @param filter filter=alert:*PSU,alert:*VOLT
     * @param orfilters
     * @return
     */
    public EntityResult applyMutipleValueFilter(String filter,boolean orfilters){
    	String parameterString[] = filter.split(",");
    	EntityResult filterResult = null;
    	for(String subFilter : parameterString){
    		filterResult = applyFilter(subFilter, orfilters);
    		result = filterResult.getResult();
    	}
    	return filterResult;
    	
    }

    /**
     * Checks whether a filter requests BIOS or BMC firmware-match evaluation.
     * <p>
     * The check follows the case-insensitive key matching used by the filter evaluator below.
     *
     * @param filter filter expression to inspect
     * @return {@code true} when the expression contains {@code biosmatch} or {@code bmcmatch}
     */
    private static boolean filterNeedsSkuVersionMaps(String filter) {
        return StringUtils.containsIgnoreCase(filter, "biosmatch")
                || StringUtils.containsIgnoreCase(filter, "bmcmatch");
    }

    public EntityResult applyFilter(String filter, boolean orfilters) {
        if (result != null) {
            if (StringUtils.isBlank(filter) || "all".equalsIgnoreCase(filter)) {
                return this;
            }
            
			boolean needsSkuVersionMaps = filterNeedsSkuVersionMaps(filter);
			Map<String,String> biosVersionMap = null;
			Map<String,String> bmcVersionMap = null;
    		HashMap<String,String> assetUserDataMap = null;
    		Map<String,String> rackAZMap = null;
			if (needsSkuVersionMaps) {
				SkuFirmwareVersionMaps skuVersionMaps = SkuFirmwareVersionCache.getVersionMaps();
				biosVersionMap = skuVersionMaps.getBiosVersions();
				bmcVersionMap = skuVersionMaps.getBmcVersions();
			}
            
			
			if(StringUtils.containsIgnoreCase(filter, "harvest")){
				try {
					assetUserDataMap = (HashMap<String,String>)CacheManager.getInstance().get("assetUserDataMap");
					if(assetUserDataMap==null) {
						assetUserDataMap = new HashMap<String,String>(); 
						List<Entity> entities = StateServer.getInstance().getAllReparoUserData();
			    	    for (Entity asset : entities) {
			    	    	String userData = asset.get(StateConstants.USERDATA);
			    	    	String id = asset.get("resourceId");
			    	    	assetUserDataMap.put(id, userData);
			    	    }
			    	    CacheManager.getInstance().set("assetUserDataMap", assetUserDataMap, 600);
					}
					
	        	}catch(Exception ignore) {}
			}
			
			if(StringUtils.containsIgnoreCase(filter, "availabilityZone")){
				try {
					rackAZMap = (HashMap<String,String>)CacheManager.getInstance().get("rackAZMap");
					if(rackAZMap==null) {
						rackAZMap = StateServer.getInstance().getRackAZMap();
						if(rackAZMap!=null && rackAZMap.size()>0) {
							CacheManager.getInstance().set("rackAZMap", rackAZMap, 3600*12);
						}
					}
					
	        	}catch(Exception ignore) {}
			}
			if(rackAZMap==null) {
	        	rackAZMap = new HashMap<String, String>();
	        }
            
            List<Entity> resultList = new ArrayList<Entity>();            
            Map<String, String> map = splitToMap(filter);
            int filterSize = map.size();
            for (Entity e : result) { 
                int count = 0;
                String biosWISB = null;
                String bmcWISB = null;
                if (needsSkuVersionMaps) {
                    biosWISB = biosVersionMap.get(e.get(StateConstants.SKU));
                    e.set(StateConstants.BIOSVERSION_WISB, biosWISB);
                    bmcWISB = bmcVersionMap.get(e.get(StateConstants.SKU));
                    e.set(StateConstants.BMCVERSION_WISB, bmcWISB);
                }
                Iterator it = map.entrySet().iterator();
                while (it.hasNext()) {
                    Map.Entry pairs = (Map.Entry)it.next();
                    if (StringUtils.isNotBlank(String.valueOf(pairs.getKey())) && 
                            StringUtils.isNotBlank(String.valueOf(pairs.getValue()))) {
                    	
                        String attr = e.get(String.valueOf(pairs.getKey()));
                        String opVal = String.valueOf(pairs.getValue());
                        if(opVal.indexOf("__")>-1){
                        	opVal=opVal.replaceAll("__", ":");
                        }
                        String op = opVal.substring(0,1);
                        String value = opVal.substring(1);
                        
                        if ((value.length() >= 2) && 
                            (value.charAt(0) == '"') && 
                            (value.charAt(value.length() - 1) == '"')) {
                            value = value.substring(1, value.length() - 1);
                        } else {
                            String opVals[] = value.split("-");
                            if (opVals.length >= 2) {
                                for (String opValString : opVals) {
                                    if (!StringUtils.isBlank(attr) &&
                                        attr.equalsIgnoreCase(opValString)) {
                                        value = opValString;
                                    }
                                }
                             
                            } 
                        }

						if (StringUtils.isBlank(attr)
								&& !(StringUtils.equalsIgnoreCase(String.valueOf(pairs.getKey()), "owner")
										&& StringUtils.equalsIgnoreCase(op, "!")
										&& StringUtils.equalsIgnoreCase(value, "ironic"))) {
							if ("null".equalsIgnoreCase(value) || StringUtils.isBlank(value)) {
								count++;
							} else if("ticketed".equalsIgnoreCase(String.valueOf(pairs.getKey()))){
                            	if("yes".equalsIgnoreCase(value) && !e.contains(StateConstants.TICKET)){
                            		continue;
                            	}else if("no".equalsIgnoreCase(value) && e.contains(StateConstants.TICKET)){
                            		continue;
                            	}else{
                            		count++;
                            	}
                            } else if("datacenter".equalsIgnoreCase(String.valueOf(pairs.getKey()))){
                            	if(e.get(StateConstants.RACKID).toLowerCase().contains(value.toLowerCase())){
                            		count++;
                            	}else{
                            		continue;
                            	}
                            } else if("biosmatch".equalsIgnoreCase(String.valueOf(pairs.getKey()))){
                            	if("all".equalsIgnoreCase(value)) {
                            		count++;
                            	} else if("yes".equalsIgnoreCase(value) && (StringUtils.containsIgnoreCase(biosWISB, e.get(StateConstants.BIOSVERSION)) 
                            			|| StringUtils.isBlank(biosWISB) || StringUtils.equalsIgnoreCase(biosWISB, "n/a") || StringUtils.equalsIgnoreCase(biosWISB, "null"))){
                            		count++;
                            	} else if("no".equalsIgnoreCase(value) && !(StringUtils.containsIgnoreCase(biosWISB, e.get(StateConstants.BIOSVERSION)) 
                            			|| StringUtils.isBlank(biosWISB) || StringUtils.equalsIgnoreCase(biosWISB, "n/a") || StringUtils.equalsIgnoreCase(biosWISB, "null"))){
                            		count++;
                            	} else{
                            		continue;
                            	}
                            } else if("bmcmatch".equalsIgnoreCase(String.valueOf(pairs.getKey()))){
                            	if("all".equalsIgnoreCase(value)) {
                            		count++;
                            	} else if("yes".equalsIgnoreCase(value) && (StringUtils.containsIgnoreCase(bmcWISB, e.get(StateConstants.BMCVERSION)) 
                            			|| StringUtils.isBlank(bmcWISB) || StringUtils.equalsIgnoreCase(bmcWISB, "n/a") || StringUtils.equalsIgnoreCase(bmcWISB, "null")) ){
                            		count++;
                            	} else if("no".equalsIgnoreCase(value) && !(StringUtils.containsIgnoreCase(bmcWISB, e.get(StateConstants.BMCVERSION)) 
                            			|| StringUtils.isBlank(bmcWISB) || StringUtils.equalsIgnoreCase(bmcWISB, "n/a") || StringUtils.equalsIgnoreCase(bmcWISB, "null")) ){
                            		count++;
                            	} else{
                            		continue;
                            	}
                            } else if("harvest".equalsIgnoreCase(String.valueOf(pairs.getKey()))){
                            	if("all".equalsIgnoreCase(value)) {
                            		count++;
                            	} else if("yes".equalsIgnoreCase(value) && assetUserDataMap!=null && StringUtils.containsIgnoreCase(assetUserDataMap.get(e.get(StateConstants.ASSETID)),"harvest_open\":true")){
                            		try {
                            			Pattern p = Pattern.compile(".*harvest_part\":\"(.*?)\".*?\"time\":(.*?)}.*");
	                            		Matcher m = p.matcher(assetUserDataMap.get(e.get(StateConstants.ASSETID)));
	                            		if(m.matches()) {
	                            			String part = m.group(1);
	                            			e.set(StateConstants.HARVEST_PART, part);
	                            			String time = m.group(2);
	                            			Date date = new Date(Long.parseLong(time));	                            			
	                            			SimpleDateFormat formatter = new SimpleDateFormat("yyyy-MM-dd");
	                            			e.set(StateConstants.HARVEST_DATE, formatter.format(date));
	                            		}
                            		}catch(Exception ignore) {}
                            		count++;
                            	} else if("no".equalsIgnoreCase(value) && !(assetUserDataMap!=null && StringUtils.containsIgnoreCase(assetUserDataMap.get(e.get(StateConstants.ASSETID)),"harvest_open\":true")) ){
                            		count++;
                            	} else{
                            		continue;
                            	}
                            } else if("availabilityZone".equalsIgnoreCase(String.valueOf(pairs.getKey()))){
                                if("all".equalsIgnoreCase(value)) {
                                    count++;
                                } else if(StringUtils.isNotBlank(value)) {
                                    if (matchesAvailabilityZone(e.get(StateConstants.RACKID), rackAZMap, value)) {
                                        count++;
                                    } else {
                                        continue;
                                    }
                                } else {
                                    continue;
                                }
                            } else if("adminstatus".equalsIgnoreCase(String.valueOf(pairs.getKey()))){
                                if("NORMAL".equalsIgnoreCase(value)&&"!".equalsIgnoreCase(op)) {
                                    count++;
                                }
                            }
						} else if ("=".equals(op)) {
                            String filterKey = String.valueOf(pairs.getKey());
                            String[] values = value.split(";");
                            for (String v : values) {
                                String vTrim = v.trim();
                                if (StateConstants.RESERVED_RESOURCE.equalsIgnoreCase(filterKey)
                                        && BuildIndex.UNKNOWN.equalsIgnoreCase(vTrim)) {
                                    if (StringUtils.isBlank(attr) || "none".equalsIgnoreCase(attr)
                                            || BuildIndex.UNKNOWN.equalsIgnoreCase(attr)) {
                                        count++;
                                        break;
                                    }
                                } else if (StringUtils.equalsIgnoreCase(attr, vTrim)) {
                                    count++;
                                    break;
                                }
                            }
                        } else if ("!".equals(op)) {
                            if (!(StringUtils.equalsIgnoreCase(attr, value))) {
                                count++;
                            }  
                        } else if ("%".equals(op)) {
                            if (attr.toLowerCase().startsWith(value.toLowerCase())) {
                                count++;
                            }
                        } else if ("*".equals(op)) {
                            if (attr.toLowerCase().indexOf(value.toLowerCase()) >= 0) {
                                count++;
                            }
                        } else if ("~".equals(op)) {
                            if (attr.startsWith(value)) {
                                count++;
                            }
                        } else if ("@".equals(op)) {
                        	if (value.toLowerCase().indexOf(attr.toLowerCase()) >= 0) {
                                count++;
                            }
                        }                        
                    }
                }
                if (count == filterSize || (orfilters && count > 0)) {
                    resultList.add(e);
                }
            } 
            EntityResult nresult = new EntityResult(resultList);
            nresult.setIndexTime(getIndexTime());
            nresult.setTotalScanned(getTotalScanned());
            nresult.setMetadata(getMetadata());
            return nresult;
        }
        return this;
    }

    /**
     * Projects this result down to a fixed field whitelist, building a new Entity per match with
     * only those fields copied over. Used by API endpoints that return a reduced view of each
     * entity (e.g. SKU.java's skuFirmwareAssets) rather than the full backend record.
     *
     * @param fields attribute names to retain on each trimmed Entity
     * @return a new EntityResult with one trimmed Entity per Entity in this result; this result
     *         unchanged if it has no entities or no fields were given
     */
    public EntityResult selectFields(String[] fields) {
        if (Objects.isNull(this.result) || ObjectUtils.isEmpty(fields)) {
            return this;
        }

        List<Entity> trimmedList = new ArrayList<>();
        for (Entity e : this.result) {
            Entity trimmed = new Entity(e.getService(), e.getType(), e.getName());
            for (String field : fields) {
                trimmed.set(field, e.get(field));
            }
            trimmedList.add(trimmed);
        }

        EntityResult trimmedResult = new EntityResult(trimmedList);
        trimmedResult.setIndexTime(getIndexTime());
        trimmedResult.setTotalScanned(getTotalScanned());
        trimmedResult.setMetadata(getMetadata());
        return trimmedResult;
    }

    /** Same region key as {@link com.ebay.cloud.reparo.helpers.Usage#usageOverviewV2}. */
    private static String resolveUsageRegion(String rackId, Map<String, String> rackAZMap) {
        if (StringUtils.isBlank(rackId)) {
            return null;
        }
        String region = rackAZMap != null ? rackAZMap.get(rackId) : null;
        if (StringUtils.isBlank(region)) {
            region = StateServerUtil.getRackTLA(rackId);
        }
        return region;
    }

    /**
     * Full AZ (e.g. RNOAZ07) matches {@link #resolveUsageRegion} exactly.
     * TLA (e.g. rno, up to 4 chars) matches usage rows keyed by TLA: same region, or no map AZ and rack TLA equals filter.
     */
    private static boolean matchesAvailabilityZone(String rackId, Map<String, String> rackAZMap,
            String filterValue) {
        if (StringUtils.isBlank(filterValue) || StringUtils.isBlank(rackId)) {
            return false;
        }
        String usageRegion = resolveUsageRegion(rackId, rackAZMap);
        String[] azValues = filterValue.split("-");
        if (azValues.length > 1) {
            for (String azValue : azValues) {
                if (StringUtils.equalsIgnoreCase(usageRegion, azValue.trim())) {
                    return true;
                }
            }
            return false;
        }
        if (StringUtils.equalsIgnoreCase(usageRegion, filterValue)) {
            return true;
        }
        if (filterValue.length() <= 4) {
            String mapAz = rackAZMap != null ? rackAZMap.get(rackId) : null;
            if (StringUtils.isBlank(mapAz)) {
                return StringUtils.equalsIgnoreCase(StateServerUtil.getRackTLA(rackId), filterValue);
            }
        }
        return false;
    }
}
