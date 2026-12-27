package com.ebay.cloud.reparo.test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import org.apache.commons.lang3.StringUtils;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.stateserver.StateConstants;

public class CMSUtil {
	private static final String[] HIGHLIGHT_FIELDS = {
        StateConstants.RESERVED_RESOURCE, StateConstants.ETHMAC, StateConstants.MAC, StateConstants.FAULTDOMAIN, 
        StateConstants.TAG, StateConstants.RESOURCECAPABILITY, StateConstants.ASSETTYPE, StateConstants.RAID_CTRL_VERSIONS, 
        StateConstants.BMC_VERSIONS, StateConstants.BIOS_VERSIONS , "Assets", "VirtualMachine", "NodeServer",
        StateConstants.FQDN, StateConstants.OSCOMPUTEPROFILE};

    public static boolean compareEntities(final String type, final String parent,
        final EntityResult odb, final EntityResult cms, 
        StringBuilder report, HashMap<String, Integer> highlightMap) {
    	boolean match = true;
        if (odb.getTotalNum() != cms.getTotalNum()) {
            match = false;
            if (parent != null) {
                report.append(" ").append(parent);
            }
            report.append(" SH/ODB ").append(type);
            report.append(" [" + odb.getTotalNum() + "] != ");
            report.append("CMS ").append(type).append("[" + cms.getTotalNum() + "]\n");
        }

        if (odb.getResult() == null) {
            if (parent != null) {
                report.append(" ").append(parent);
            }
            report.append(" No SH/ODB " + type + " entities, exiting.\n");
            return false;
        }

        if (cms.getResult() == null) {
            if (parent != null) {
                report.append(" ").append(parent);
            }
            report.append(" No CMS " + type + " entities, exiting.\n");
            if (Arrays.asList(HIGHLIGHT_FIELDS).contains(type)) {
            	addToList(type, highlightMap);
            }
            return false;
        }

        // Build a hashmap of each and perform a diff report.
        Map<String, Entity> odbmap = CMSUtil.buildMap(odb);
        Map<String, Entity> cmsmap = CMSUtil.buildMap(cms);

        if (!CMSUtil.findMissing(type, "SH/ODB", "CMS", odbmap, cmsmap, report, parent, highlightMap)) {
            match = false;
        }
        if (!CMSUtil.findMissing(type, "CMS", "SH/ODB", cmsmap, odbmap, report, parent, highlightMap)) {
            match = false;
        }

        // Those in both where SH/ODB != CMS at an entity element level (individual diff report).
        if (!CMSUtil.findDifferent(type, odbmap, cmsmap, report, parent, highlightMap)) {
            match = false;
        }
  
        if (!match) {
        	report.append(" ------------------------------------------\n");
        }
        
        return match;
    }
    
    

    public static Map<String, Entity> buildMap(final EntityResult result) {
        if (result == null) {
            return new HashMap<String, Entity>();
        }
        return buildMap(result.getResult());
    }

    public static Map<String, Entity> buildMap(List<Entity> list) {
        Map<String, Entity> map = new HashMap<String, Entity>();
        if (list != null) {
            for (Entity entity : list) {
                map.put(entity.getName(), entity);
            }
        }
        return map;
    }

    public static Map<String, Entity> buildMap(Map<String, List<Entity>> children) {
        Map<String, Entity> map = new HashMap<String, Entity>();
        CMSUtil.buildMap(map, null, children);
        return map;
    }

    public static void buildMap(Map<String, Entity> map,
        final String prefix, Map<String, List<Entity>> children) {

        if (children == null) {
            return;
        }

        for (Map.Entry<String, List<Entity>> entry : children.entrySet()) {
            String key = entry.getKey();
            for (Entity entity : entry.getValue()) {
                String name = (prefix != null ? prefix : "") + key + ".";
                map.put(name + entity.getName(), entity);
                if (entity.hasChildren()) {
                    CMSUtil.buildMap(map, name, entity.getChildren());
                }
            }
        }
    }

    public static List<Entity> buildMatchList(Map<String, Entity> src, 
        Map<String, Entity> dst) {
        List<Entity> entities = new ArrayList<Entity>();
        for (Entity entity : src.values()) {
            if (dst.containsKey(entity.getName())) {
                entities.add(entity);
            }
        }
        return entities;
    }

    public static boolean findMissing(final String type, final String srcType, 
        final String dstType, Map<String, Entity> src, Map<String, Entity> dst,
        StringBuilder report, String parent, HashMap<String, Integer> highlightmap) {
        boolean match = true;
        for (Entity entity : src.values()) {
            if (!dst.containsKey(entity.getName())) {
                if (match) {
                	report.append("------------------------------------------\n");
                    report.append(parent).append("-").append(srcType).append(' ');
                    report.append(type).append(" not found in ").append(dstType).append('\n');
                    match = false;
                    if (dstType.equalsIgnoreCase("CMS") && Arrays.asList(HIGHLIGHT_FIELDS).contains(type)) {
                    	addToList(type, highlightmap);
                    }
                }
                report.append(" ! ").append(entity.getName()).append('\n');
            }
        }

        return match;
    }

    public static boolean findDifferent(final String type,
        Map<String, Entity> src, Map<String, Entity> dst,
        StringBuilder report, String parent, HashMap<String, Integer> highlightmap) {
    	
        boolean match = true;
        for (Entity sentity : src.values()) {
            Entity dentity = dst.get(sentity.getName());
            if (dentity == null) {
                continue;
            }

            StringBuilder diffs = new StringBuilder();
            for (String key : sentity.getKeys()) {
            	if (StateConstants.ACCOUNT_ODB_ID.equalsIgnoreCase(key) || StateConstants.UPDATED.equalsIgnoreCase(key) || 
            			StateConstants.MODIFIED.equalsIgnoreCase(key) || StateConstants.ACTIVE_MANIFEST_DATE.equalsIgnoreCase(key) ||
        				StateConstants.CREATED.equalsIgnoreCase(key) || StateConstants.LAST_MODIFIED.equalsIgnoreCase(key) || 
        				StateConstants.STATUS_DATE.equalsIgnoreCase(key) || "usedcapacity".equalsIgnoreCase(key) ||
        				StateConstants.RESOURCECAPABILITY.equalsIgnoreCase(key)) {
        			continue;
        		}
            	if ("Racks".equalsIgnoreCase(type)) {
            		if (key.equalsIgnoreCase(StateConstants.ADMINSTATUS)
            			&& "ServingTraffic".equals(sentity.get(key))) {
                        sentity.set(key, "Healthy");
                    }
            	}
            	if ("Assets".equalsIgnoreCase(type) || "ReservedResources".equalsIgnoreCase(type)) {
            		if (StateConstants.RESOURCECAPABILITY.equalsIgnoreCase(key)) {
            			String rc = sentity.get(key);
            			String drc = dentity.get(key);
            			if (rc != null) {
            				rc = rc.replace("\'", "\"");
            				sentity.set(key, rc);
            			}
            			if (drc != null) {
            				drc = drc.replace("\'", "\"");
            				dentity.set(key, drc);
            			}
            		}
            	}
            	if ("NodeServer".equalsIgnoreCase(type)) {
            		if (StateConstants.MODEL.equalsIgnoreCase(key)) {
            			continue;
            		}
            	}
            	if ("Apps".equalsIgnoreCase(type) || ("Environments").equalsIgnoreCase(type)) {
            		if (StateConstants.STATUS_DATE.equalsIgnoreCase(key)) {
            			continue;
            		}
            	}
            	if ("ServiceInstance".equalsIgnoreCase(type)) {
            		if (StateConstants.RUNS_ON.equalsIgnoreCase(key)|| StateConstants.LABEL.equalsIgnoreCase(key)) {
            			continue;
            		}
            	}
            	if ("VirtualMachine".equalsIgnoreCase(type)) {
            		if (StateConstants.MANAGER.equalsIgnoreCase(key)) {
            			continue;
            		}
            	}
            	String oval = sentity.get(key) != null ? sentity.get(key).trim() : sentity.get(key);
            	String cval = dentity.get(key) != null ? dentity.get(key).trim() :  dentity.get(key);
            	boolean iskeyverfied = false;
            	if (StateConstants.MANAGER.equalsIgnoreCase(key)) {
            		if(!StringUtils.isBlank(oval) && !StringUtils.isBlank(cval)) {
            			iskeyverfied = true;
            		}
            	} else if(StateConstants.HEALTHSTATUS.equalsIgnoreCase(key)) { 
            		if ("OnProbation".equalsIgnoreCase(oval) && "probation".equalsIgnoreCase(cval)) {
            			iskeyverfied = true;
            		}
            	} else if (StateConstants.LBSTATUS.equalsIgnoreCase(key)) {
        			if (oval.contains(",") && cval.contains(",")) {
        				oval = oval.toLowerCase();
        				cval = cval.toLowerCase();
	            		String[] olbarray = oval.split(",");
	            		String[] clbarray = cval.split(",");
	            		Arrays.sort(olbarray);
	            		Arrays.sort(clbarray);
	            		iskeyverfied = Arrays.equals(olbarray, clbarray);
            		}
        		} 
            	if (!iskeyverfied && !oval.equalsIgnoreCase(cval)) {
                    if (diffs.length() > 0) {
                        diffs.append(", ");
                    }
                    diffs.append(key);
                    diffs.append("--"+oval+" != "+cval);
                    if (Arrays.asList(HIGHLIGHT_FIELDS).contains(key)) {
                    	addToList(key, highlightmap);
                    }
                }
            }

            if (diffs.length() > 0) {
                if (match) {
                	report.append("\n" + parent +" - ").append(type).append(" diff for SH/ODB and CMS\n");
                    match = false;
                }
                report.append(" ! ").append(sentity.getName());
                report.append(" diffs: ").append(diffs.toString()).append('\n');
            }
        }

        return match;
    }
    
    public static String correctMac(String ifMac){
		String correctMac = "";
		int i=0;
		if(StringUtils.isBlank(ifMac)){
			return ifMac;
		}
		if(!ifMac.contains(":")){
			for( ;i<(ifMac.length())-2;){
				correctMac = correctMac + ifMac.substring(i, i+2) + ":";
				i=i+2;
			}
			return (correctMac+ifMac.substring(i,i+2)).toUpperCase();
		} else {
			return ifMac;
		}
	}
    
    public synchronized static void addToList(String mapkey, HashMap<String, 
    		Integer> highlightmap) {
    	if (highlightmap.containsKey(mapkey)) {
    		highlightmap.put(mapkey, highlightmap.get(mapkey) + 1);
    	} else {
    		highlightmap.put(mapkey, 1);
    	}
    }
}
