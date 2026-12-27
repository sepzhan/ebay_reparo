package com.ebay.cloud.reparo.stateserver;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.scheduler.JobId;
import com.ebay.cloud.reparo.util.LOG;

import org.apache.commons.lang.StringUtils;

public class Validator {

    private static Set<String> AVAILABILITY_ZONES = new HashSet<String>(PaasContext.getListProperty("ctx.availability.zones"));
    
    
    public static String cleanupPath(final String id) {
        int pos = id.indexOf(':');
        if (pos > 0 && pos < 16) {
            return id.substring(pos+1);
        }
        return id;
    }

    public static boolean isEnvironment(String id) {
        if (StringUtils.isBlank(id)) {
            return false;
        }

        if (PaasContext.getBooleanProperty("cms.enable", false)) {
            if (id.endsWith("/") || id.length() <= 1) {
                return false;
            }
            return true;
        } else {
            String path = Validator.cleanupPath(id);
            if (StringUtils.isBlank(path) || !path.startsWith("/") || path.endsWith("/") || path.length() <= 1) {
                return false;
            }
            return (StringUtils.countMatches(path, "/") == 1);
        }
    }
    
    public static boolean isStratusRack(final String owner) {
        if (StringUtils.isBlank(owner)) {
            return false;
        }
        if ("stratusrack".equalsIgnoreCase(owner)
        		|| "ironic".equalsIgnoreCase(owner)) {
            return true;
        }
        return false;    
    }

    public static boolean isIronicRack(final String owner) {
        if (StringUtils.isBlank(owner)) {
            return false;
        }
        if ("ironic".equalsIgnoreCase(owner)) {
            return true;
        }
        return false;    
    }
    
    public static boolean supportedAvailabilityZone(final String rackid, final Set<String> azEntities) {
        if (!PaasContext.getBooleanProperty("ctx.availability.zones.enable", false)) {
            return true;
        }
        String az = StateServerUtil.getAvailabilityZone(rackid);
        
        if (azEntities == null || StringUtils.isBlank(az)) {
            return false;
        }
        return azEntities.contains(az);
    }
    
    public static boolean areEnvironments(String list) {
        if (StringUtils.isBlank(list)) {
            return false;
        }
        for (String id : list.split("[\\s,]+")) {
            if (!isEnvironment(id)) {
                return false;
            }
        }
        return true;
    }

    public static boolean isAppService(String id) {
        if (StringUtils.isBlank(id)) {
            return false;
        }
        if (PaasContext.getBooleanProperty("cms.enable", false)) {
            if (id.endsWith("/") || id.length() <= 2) {
                return false;
            }
            return true;
        } else {
            String path = Validator.cleanupPath(id);
            if (StringUtils.isBlank(path) || !path.startsWith("/") || path.endsWith("/") || path.length() <= 2) {
                return false;
            }
            return (StringUtils.countMatches(path, "/") == 2);
        }
    }

    public static boolean areAppServices(String list) {
        if (StringUtils.isBlank(list)) {
            return false;
        }
        for (String id : list.split("[\\s,]+")) {
            if (!isAppService(id)) {
                return false;
            }
        }
        return true;
    }

    public static boolean isServiceInstance(String id) {
        if (StringUtils.isBlank(id)) {
            return false;
        }
        if (PaasContext.getBooleanProperty("cms.enable", false)) {
            if (id.endsWith("/") || id.length() <= 2) {
                return false;
            }
            return true;
        } else {
            String path = Validator.cleanupPath(id);
            if (StringUtils.isBlank(path) || !path.startsWith("/") || path.endsWith("/") || path.length() <= 3) {
                return false;
            }
            return (StringUtils.countMatches(path, "/") == 3);
        }
    }

    //i.e.  LVS:LVS01:01-400:16:05
    public static boolean isRack(String id) {
        if (StringUtils.isBlank(id)) {
            return false;
        }
        return (StringUtils.countMatches(id, ":") == 4);
    }
    
    //i.e.  LVS:LVS01:01-400:16
    public static boolean isRackRow(String id) {
        if (StringUtils.isBlank(id)) {
            return false;
        }
        return (StringUtils.countMatches(id, ":") == 3 && StringUtils.countMatches(id, "-") == 1);
    }
    
    //i.e.  LVS:LVS01:01-400
    public static boolean isRackRoom(String id) {
        if (StringUtils.isBlank(id)) {
            return false;
        }
        return (StringUtils.countMatches(id, ":") == 2 && StringUtils.countMatches(id, "-") == 1);
    }

    //i.e.  LVS01-01-400-1605
    public static boolean isLocation(String location) {
        if (StringUtils.isBlank(location) || !(location.length() == 17 || location.length() == 18)) {
        	if (!PaasContext.isPaypal()) {
        		return false;
        	}
        }
        if (StringUtils.countMatches(location, "-") != 3) {
            return false;
        }
        return true;
    }
    
    public static boolean isRoomLocation(String location) {
        if (StringUtils.isBlank(location) || !(location.length() == 13 || location.length() == 12)) {        	
        	return false;        	
        }
        if (StringUtils.countMatches(location, "-") != 2) {
            return false;
        }
        return true;
    }
    
    public static boolean isRowLocation(String location) {
        if (StringUtils.isBlank(location) || !(location.length() == 16 || location.length() == 15)) {        	
        	return false;        	
        }
        if (StringUtils.countMatches(location, "-") != 3) {
            return false;
        }
        return true;
    }
    
    public static String replaceLast(String string, String toReplace, String replacement) {
        int pos = string.lastIndexOf(toReplace);
        if (pos > -1) {
            return string.substring(0, pos)
                 + replacement
                 + string.substring(pos + toReplace.length());
        } else {
            return string;
        }
    }
    
    public static String getIdFromLocation(String location) {
        if (isRoomLocation(location) || isRowLocation(location)) {
        	location = location.toUpperCase();
        	if (isRoomLocation(location)){
        		location = StringUtils.replaceOnce(location, "-", ":");
        	}else {
        		location = StringUtils.replaceOnce(location, "-", ":");
        		location = replaceLast(location, "-", ":");        				
        	}
        	if(StringUtils.startsWith(location, "LVS")) {
        		location=("LVS:"+location);
        	}else if(StringUtils.startsWith(location, "SLC")) {
        		location=("SLC:"+location);
        	}else if(StringUtils.startsWith(location, "MCC")) {
        		location=("RNO:"+location);
        	}        	
        }
        return location;
    }

    //i.e.  LVS01-01-400-1605 //PHX:PHX02:03-250:01:02
    public static String getRack(String location) {
        if (!Validator.isLocation(location)) {
            return null;
        }

        String region = location.substring(0,3);
        String unformatRegion = PaasContext.getProperty("unformat.region."+region.toLowerCase());
        if(StringUtils.isNotBlank(unformatRegion)){
        	region = unformatRegion.toUpperCase();
        }
        LOG.INFO(Validator.class, "location code is "+location+" region is "+region);
        String[] tokens = location.split("-");
        String datacenter = tokens[0];
        String room = tokens[1];
        String cage = tokens[2];
        String row = tokens[3].substring(0, 2)+":"+tokens[3].substring(2);
        
        return region + ":" + datacenter + ":" + room + "-" + cage + ":" + row;
    }
    
  //i.e.  LVS01-01-400-1605 //PHX:PHX02:03-250:01:02
    public static String getRackLocation(String rackid) {
        if (!Validator.isRack(rackid)) {
            return null;
        }
        rackid = rackid.substring(4);
        //region = PHX02
        String region = rackid.substring(0,5);
        
        String[] tokens = rackid.split(":");
        
        //part2 = 03-250
        String part2 = tokens[1];
        //part3 = 01
        String part3 = tokens[2];
        //part4 = 02
        String part4 = tokens[3];
       return region+"-"+part2+"-"+part3+part4;
    }

    //i.e. ASSET00225250
    public static boolean isAsset(String id) {
        if (StringUtils.isBlank(id) || !id.toUpperCase().startsWith("ASSET")) {
            return false;
        }
        return (id.length() == 13);
    }
    
  //i.e. CHNGE12345678
    public static boolean isChangeRequest(String id) {
        if (!id.startsWith("CHNGE") && !id.startsWith("CHG")) {
            return false;
        }
        return (id.length() == 13 || id.length() == 10);
    }
    
  //i.e. ILCM-853
    public static boolean isILCM(String id) {
        if (StringUtils.isBlank(id) || !id.startsWith("ILCM-")) {
            return false;
        }
        return true;
    }    
    
    public static boolean isValidFlavor(String hostgroup, String flavor) {
    	if ((StringUtils.equals(hostgroup, "warm-cache") && StringUtils.equals(flavor, "high-mem")) ||
    		(StringUtils.equals(hostgroup, "highmem-prep") && StringUtils.equals(flavor, "std"))) {
            return false;
        }
        return true;
    }
    
    public static boolean isValidCount(String count, String availableCount) {
    	int enteredCount = Integer.parseInt(count);
    	int available = Integer.parseInt(availableCount);
        if (enteredCount > available) {
            return false;
        }
        return true;
    }
    
    private final static String FQDN_REGEX = "^([a-zA-Z0-9]|[a-zA-Z0-9][a-zA-Z0-9\\-]{0,61}[a-zA-Z0-9])(\\.([a-zA-Z0-9]|[a-zA-Z0-9][a-zA-Z0-9\\-]{0,61}[a-zA-Z0-9]))*(\\.com)$";

    public static boolean isFQDN(String host) {
        if (StringUtils.isBlank(host)) {
            return false;
        }
        return host.matches(FQDN_REGEX);
    }

    public static boolean isIPAddress(String ipAddress) {
        try {
            String[] parts = ipAddress.split("\\.");
            if ( parts.length != 4 ) {
                return false;
            }
            for ( String s : parts )
            {
                int i = Integer.parseInt( s );
                if ( (i < 0) || (i > 255) ) {
                    return false;
                }
            }
            return true;
        } catch (NumberFormatException nfe) {
            //ignore
        }
        return false;
    }

    public static boolean areTargets(String list) {
        if (StringUtils.isBlank(list) || "*".equals(list) || "all".equals(list)) {
            return true;
        }
        for (String id : list.split("[\\s,]+")) {
            if (!isServiceInstance(id)) {
                return false;
            }
        }
        return true;
    }

    public static boolean areServiceInstances(String list) {
        if (StringUtils.isBlank(list)) {
            return false;
        }
        for (String id : list.split("[\\s,]+")) {
            if (!isServiceInstance(id)) {
                return false;
            }
        }
        return true;
    }

    public static boolean isIAASJob(String id) {
        return (!StringUtils.isBlank(id) && (id.indexOf("IAAS") >= 0) &&
            StringUtils.countMatches(id, "|") == 2);
    }
    
    public static boolean isPhantomJob(String id) {
        return (!StringUtils.isBlank(id) && (id.indexOf("Phantom") >= 0) &&
            StringUtils.countMatches(id, "|") == 2);
    }
    
    public static boolean isReparoJob(String id) {
        return (!StringUtils.isBlank(id) && ((id.indexOf("reparo") >= 0) || (id.indexOf("TestLB") >= 0) || (id.indexOf("Maf") >= 0) || (id.indexOf("SensorCollection") >= 0) || (id.indexOf("TypeheaderIndex") >= 0)) &&
            StringUtils.countMatches(id, "|") == 2);
    }
    
    public static boolean isTessJob(String id) {
        return (!StringUtils.isBlank(id) && (id.indexOf("tess") >= 0 || id.startsWith("REBOOT_SERVER@") || id.startsWith("REIMAGE_SERVER@") || id.startsWith("DELETE_SERVER@") || id.startsWith("CREATE_SEVER@")));
    }

    public static boolean isJob(String id) {
        return (!StringUtils.isBlank(id) && JobId.isValidJobId(id));
    }

    public static boolean isCreateReservedResourcesJob(String id){
    	return isIAASJob(id) && StringUtils.containsIgnoreCase(id, "AsyncCommonJob");
    }
    public static boolean isPassJob(String id){
    	       return (!StringUtils.isBlank(id) && (id.indexOf("LSDSMraptor") >=0) &&
    	                StringUtils.countMatches(id, "|") == 2);
    }
    private final static String VIEW_REGEX = "^VIEW[0-9]{1,6}$";
    public static boolean isView(String id) {
        if (StringUtils.isBlank(id)) {
            return false;
        }
        return id.matches(VIEW_REGEX);
    }
    
    public static String validateAppName(String appName) {
    	if (StringUtils.isBlank(appName)) {
    		return appName;
    	}
    	if (StringUtils.endsWith(appName, "-app")) {
    		appName = appName.substring(0,(appName.length()-4));
    	}
    	return appName;
    }
    
    public static boolean isMacAddress(String address){
    	try {
			if(StringUtils.isBlank(address)){
				return false;
			}
			String macNumber[] = address.split(":");
			if(macNumber.length == 6){
				for(int i = 0 ;i < macNumber.length;i++){
					if(macNumber[i].length()  != 2 ){
						return false;
					}
				}
				return true;
			}
			return false;
		} catch (Exception e) {
			return false;
		}
    }
}
