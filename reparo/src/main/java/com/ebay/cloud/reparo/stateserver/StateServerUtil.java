package com.ebay.cloud.reparo.stateserver;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;
import org.apache.commons.lang.Validate;
import org.jsoup.helper.StringUtil;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.index.BuildTickets;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.snow.service.TraceAndSnowService;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;
import com.ebay.cloud.reparo.util.ConverterUtils;
import com.ebay.cloud.reparo.util.LOG;

public class StateServerUtil {
    public final static int EXPIRES_NEVER = 9999;
    private final static Pattern EXPIRES_REGEX = Pattern.compile("ENV[0-9]{1,4}R");

    private final static String RESERVEDRESOURCES_SUPPORTED = PaasContext.getProperty("ReservedResources.supported");
    private final static Pattern REPARO_TICKET_REGEX = Pattern.compile("Remediation \\(user ([A-Z_a-z]*)\\)");
    
    private static final float COST_SIZE1 = PaasContext.getFloatProperty("cost.hour", .105f);

    public final static HashSet<String> BLACKLIST_RACKS = PaasContext.getSetProperty("stateserver.racks.blacklist");

    public enum LIFECYCLESTATUS {
		decom, live, prep, sunset
    };
    public enum RACKSTATUS {
    	Healthy, ServingTraffic, Maintenance, SeeDetail
    };
    public enum HEALTHSTATUS {
		Healthy, Maintenance, OnProbation, SeeDetail, Error
    };
    public enum POWERSTATUS {
		on, off, unknown
    };
    public enum ADMINSTATUS {
		BRCHECK, CMCHECK, DEBUG, NORMAL, SACHECK, SMOKE
    };
    public enum ASSETSTATUS {
		decommed, live, prep, sunset, cache
    };

    public static boolean isLifecyclestatus(String lifecyclestatus) {
        for (LIFECYCLESTATUS status : LIFECYCLESTATUS.values()) {
            if (status.toString().equals(lifecyclestatus)) {
                return true;
            }
        }
        return false;
    }

    public static boolean isHealthstatus(String healthstatus) {
        for (HEALTHSTATUS status : HEALTHSTATUS.values()) {
            if (status.toString().equals(healthstatus)) {
                return true;
            }
        }
        return false;
    }
    
    public static boolean isPowerStatus(String powerstatus) {
        for (POWERSTATUS status : POWERSTATUS.values()) {
            if (status.toString().equals(powerstatus)) {
                return true;
            }
        }
        return false;
    }

    public static String getCMSHealthState(final String state) throws Exception {
        if (StateServerUtil.RACKSTATUS.ServingTraffic.toString().equals(state)) {
            return "healthy";
        }
        if (HEALTHSTATUS.OnProbation.toString().equalsIgnoreCase(state)) {
            return "probation";
        }

        if ("Healthy".equalsIgnoreCase(state) ||
            "Maintenance".equalsIgnoreCase(state) ||
            "Unknown".equalsIgnoreCase(state) ||
            "Error".equalsIgnoreCase(state) ||
            "SeeDetail".equalsIgnoreCase(state)) {
            return state.toLowerCase();
        }

        throw new Exception("Unsupported CMS health state: " + state);
    }
    
    public static boolean isRackstatus(String rackstatus) {
        for (RACKSTATUS status : RACKSTATUS.values()) {
            if (status.toString().equals(rackstatus)) {
                return true;
            }
        }
        return false;
    }
    
    public static boolean isAdminstatus(String adminstatus) {
        for (ADMINSTATUS status : ADMINSTATUS.values()) {
            if (status.toString().equals(adminstatus)) {
                return true;
            }
        }
        return false;
    }
    
    public static boolean isAssetstatus(String assetstatus) {
        for (ASSETSTATUS status : ASSETSTATUS.values()) {
            if (status.toString().equals(assetstatus)) {
                return true;
            }
        }
        return false;
    }

    public static String extractEnvironment(String appServiceId) {
        try {
            return appServiceId.substring(appServiceId.lastIndexOf(":") + 1);
        } catch (Exception e) {
            throw new IllegalArgumentException("appServiceId is invalid (can't extract environment): " + appServiceId);
        }
    }

    public static String extractAppLabel(String appServiceId) {
        try {
            String label = appServiceId.substring(appServiceId.lastIndexOf("/") + 1);
            int pos = label.indexOf("__");
            if (pos > 0) {
                label = label.substring(0, pos);
            }
            return label;
        } catch (Exception e) {
            throw new IllegalArgumentException("appServiceId is invalid (can't extract label): " + appServiceId);
        }
    }

    public static String extractAppService(String instanceId) {
        try {
            return instanceId.substring(0, instanceId.lastIndexOf(":"));
        } catch (Exception e) {
            throw new IllegalArgumentException("instanceId is invalid (can't extract service): " + instanceId);
        }
    }

    public static String normalizeMac(final String mac) {
        if (StringUtils.isBlank(mac)) {
            return mac;
        }

        if (mac.length() == 12 && mac.indexOf(':') < 0) {
            StringBuilder smac = new StringBuilder(18);
            for (int i = 1; i <= mac.length(); i++) {
                smac.append(mac.charAt(i - 1));
                if ((i % 2 == 0) && (i < mac.length())) {
                    smac.append(':');
                }
            }
            return smac.toString();
        }

        return mac;
    }
    
    public static String extractLBInfo(String lbstatus) {
        if (StringUtils.isBlank(lbstatus)) {
            return lbstatus;
        }
        
        String lval = "";
        String[] lbms = lbstatus.split(",");
        for (int i = 0; i < lbms.length; i++) {
            String[] parts = lbms[i].split("=");
            if (parts.length != 2) {
                continue;
            }
            String[] subparts = parts[0].split(":");
            if (subparts.length != 2) {
                continue;
            }
            return parts[1];
        }
        return lbstatus;
    }

    /**
     * get CMS entity ID from input path 
     * @param path (i.e. /ENV/APP123__ENV)
     * @return
     */
    public static String getCMSId(String path) {
        if (StringUtils.isBlank(path)) { 
            return path;
        }

        int i = path.lastIndexOf("/");
        if (i == -1) {
            return path;
        }
        
        return path.substring(i+1).replaceAll("__", ":");
    }
    
    public static String extractAvailabilityZone(String rackId) {
        try {
            String[] rackIdSplit = rackId.split(":");
            String availabilityZone ="";
            if (rackIdSplit.length == 5) {
                availabilityZone = rackIdSplit[0]+":"+rackIdSplit[1];
            }
            return availabilityZone;
        } catch (Exception e) {
            throw new IllegalArgumentException("rackId is invalid (can't extract label): " + rackId);
        }
    }

    public static String extractDatacenter(String rackId) {
        try {
            String[] rackIdSplit = rackId.split(":");
            if (rackIdSplit.length > 2) {
                return rackIdSplit[1];
            }
        } catch (Exception e) {
            LOG.ERROR(StateServerUtil.class, e, 
                "rackId is invalid (can't extract label): " + rackId);
        }
        return null;
    }

    public static String extractODBId(final String runsOn) {
        Validate.notEmpty(runsOn, "runsOn value is empty, can't extract ODB ID");

        try {
            String id = runsOn.substring(runsOn.lastIndexOf("/") + 1);
            return id.replace("__", ":");
        } catch (Exception e) {
            throw new IllegalArgumentException("runsOn is invalid (can't extract ODB ID): " + runsOn);
        }
    }
    
    public static String extractlbinfo(String lb) {
        if (StringUtils.isBlank(lb)) {
            return null;
        }
        String[] lbSplit = lb.split("-map00");
        if (lbSplit.length == 2) {
            return lbSplit[0] + lbSplit[1];
        }
        return lb;
    }
    
    public static boolean checkClassOfService(String clazz) {
        return "PROD".equalsIgnoreCase(clazz) ||
            "PRODUCTION".equalsIgnoreCase(clazz) ||
            "Infrastructure".equalsIgnoreCase(clazz);
    }

    public static String getOdbId(Entity e) {
        if (e.contains("odbMoName")) {
            return e.get("odbMoName");
        }
        return e.getName();
    }

    public static boolean hasVMs(Entity e) {
    	return hasVMs(e, false);
    }

    public static boolean hasVMs(Entity e, Boolean useCachedComputeType) {
        if (e == null) {
            return false;
        }

        if (e.contains(StateConstants.TYPE) &&
            "esxserver".equalsIgnoreCase(e.get(StateConstants.TYPE))) {
            return true;
        }

        if (e.contains(StateConstants.SERVERTYPE) &&
            StateConstants.SERVERTYPE_ESX.equals(e.get(StateConstants.SERVERTYPE))) {
            return true;
        }

        if (e.contains(StateConstants.COMPUTETYPE) &&
            (StateConstants.COMPUTETYPE_ESX.equals(e.get(StateConstants.COMPUTETYPE)) ||
             StateConstants.COMPUTETYPE_OPENSTRATUS.equals(e.get(StateConstants.COMPUTETYPE)) ||
             StateConstants.COMPUTETYPE_HYPERVISOR.equals(e.get(StateConstants.COMPUTETYPE)) ||
             StateConstants.COMPUTETYPE_V3.equals(e.get(StateConstants.COMPUTETYPE)) ||
             StateConstants.COMPUTETYPE_VOYAGER.equals(e.get(StateConstants.COMPUTETYPE)) ||
             StateConstants.COMPUTETYPE_INFRA_HV.equals(e.get(StateConstants.COMPUTETYPE)))) {
            return true;
        }

        if (e.contains(StateConstants.SERVERTYPE) &&
            StateConstants.SERVERTYPE_OPENSTRATUS.equals(e.get(StateConstants.SERVERTYPE))) {
            return true;
        }
        
        //Worst case if the entity is a node server fetch its vm and check
        
        if(Validator.isFQDN(e.getName()) || Validator.isIPAddress(e.getName())){
        	List<Entity> vms = StateServer.getInstance().virtualMachinesOnServer(e.getName(), useCachedComputeType, StateServer.SOURCE.DEFAULT).getResult();
            if(vms != null && vms.size() > 0){
            	return true;
            }
        }
        
        return false;
    }

    public static boolean isVM(Entity e) {
        if (e == null || !e.contains(StateConstants.TYPE)) {
            return false;
        }
        final String type = e.get(StateConstants.TYPE);
        return (!StringUtils.isBlank(type) && type.toLowerCase().startsWith("vm"));
    }

    public static boolean isUnknownHypervisor(Entity e) {
        if (e.contains(StateConstants.COMPUTETYPE) &&
            StateConstants.COMPUTETYPE_HYPERVISOR.equals(e.get(StateConstants.COMPUTETYPE))) {
            return true;
        }
        return false;
    }

    public static boolean isOpenStratus(Entity e) {
        if (e.contains(StateConstants.SERVERTYPE) &&
            StateConstants.SERVERTYPE_OPENSTRATUS.equals(e.get(StateConstants.SERVERTYPE))) {
            return true;
        }
        if (e.contains(StateConstants.COMPUTETYPE) &&
            StateConstants.COMPUTETYPE_OPENSTRATUS.equals(e.get(StateConstants.COMPUTETYPE))) {
            return true;
        }
        return false;
    }
    
  //loops through all the instances of an appservice and builds a hashmap of datacenters and their counts
    public static Map<String, Integer> getDataCenterInfo(EntityResult appsvcEntity) {
        Map<String, Integer> datacentersMap = new HashMap<String, Integer>();
        Integer i;
        for (Entity entity : appsvcEntity.getResult()) { 
            if(StringUtil.isBlank(entity.get("datacenter"))) {
                continue;
            }
            i = datacentersMap.get(entity.get("datacenter"));
            if (i == null) {
                i = Integer.valueOf(1);
            } else {
                i++;
            }
            datacentersMap.put(entity.get("datacenter"), i);
        } 
        return datacentersMap;
    }

    public static boolean reservedResourcesSupported(EntityResult result) {
        if (result == null || result.getResult() == null || result.getTotalNum() == 0) {
            return false;
        }

        if (StringUtils.isBlank(RESERVEDRESOURCES_SUPPORTED)) {
            return false;
        }

        for (Entity entity : result.getResult()) {
            if (RESERVEDRESOURCES_SUPPORTED.indexOf(entity.getName()) >= 0) {
                return true;
            }
        }
        return false;
    }

    public static boolean isRackBlacklisted(final String rackid) {
        if (rackid == null) {
            return true;
        }
        if (BLACKLIST_RACKS == null || BLACKLIST_RACKS.size() == 0) {
            return false;
        }
        return BLACKLIST_RACKS.contains(rackid);
    }

    // Estimate the cost/month of the application service(s)
    public static void calculateCost(EntityResult r) throws Exception {
        for (Entity e : r.getResult()) {
            try {
                // Cassini architecture not handled (should we only do r1?)
                int serverSize = 2;
                final String arch = e.get(StateConstants.ARCHITECTURE);
                if ("srch".equals(arch) || "arch".equals(arch)) {
                    serverSize = 24;
                } else if ("QA".equals(e.get(StateConstants.CLASS_OF_SERVICE))) {
                    serverSize = 1;
                }

                if (e.contains(StateConstants.SIZE)) {
                    int numServers = Integer.parseInt(e.get(StateConstants.SIZE));
                    String price;
                    double cost = numServers * 24 * 31 * serverSize * StateServerUtil.COST_SIZE1;
                    if (Math.abs(Math.round(cost) - cost) < 0.004) {
                        price = String.format("%10.0f", cost);
                    } else {
                        price = String.format("%10.2f", cost);
                    }
                    e.set(StateConstants.COST, price.trim());
                } else {
                    e.set(StateConstants.COST, "000");
                }
            } catch (Exception ex) {
                LOG.ERROR(StateServerUtil.class, "Failure calculating cost: " + ex.toString());
                e.set(StateConstants.COST, "000");
            }
        }
    }
    
    public static void changeHealthAndHealthStatus(final String assetid, 
        JobContext ctx, JSONObject jsonInput, String msg) throws Exception{ 
    	EntityResult nodeServer = StateServer.getInstance().nodeServerLogicalOnAsset(assetid, SOURCE.DEFAULT);
    	if ( nodeServer == null || nodeServer.getTotalNum() <=0) {
    		//CLCM-5419 should not change health state out of faj
    		//StateUpdate.setHealthstatus(assetid, "Maintenance", 
    	    //        ctx.getJobStateData().getOwner(), "Maintenance change requested by "+ctx.getJobStateData().getOwner());
    	    /*   StateUpdate.setHealth(assetid, 
    	            ConverterUtils.getHealthMsg("9999", msg, "HARDWARE", 
    	            jsonInput.getString(JobConstants.SECURITY_USER_ID)), 
    	            ctx.getJobStateData().getOwner(),"health change requested by "+ctx.getJobStateData().getOwner());*/
    	} 
    }

    /* Per Sreekanth, we fill in the boot profile
     * #NGSS profile properties
     * ngss.assets = 96
     * ngss.interfaces = 2
     * ngss.switches = 4
     *
     * #HADOOP Profile Properties
     * hadoop.assets = 48
     * hadoop.interfaces = 1
     * hadoop.switches = 1
     *
     * #FEEDER profile
     * feeder.assets =96
     * feeder.interfaces = 4
     * feeder.switches = 8
     *
     * #INDEXER profile
     * indexer.assets = 96
     * indexer.interfaces = 3
     * indexer.switches = 6
     *
     *
     * #NGSS P1G2 profile
     * p1g2.assets = 96
     * p1g2.interfaces = 1
     * p1g2.switches = 2
     */
    public static String getBootProfile(int servers, int switches) {

        if (servers == 48 && switches == 1) {
            return "HADOOP";
        } else if (servers == 96 && switches == 8) {
            return "FEEDER";
        } else if (servers == 96 && switches == 6) {
            return "INDEXER";
        }
        return "NGSS";
    }

    public static String getRackTLA(final String rackid) {
        if (StringUtils.isBlank(rackid) || !Validator.isRack(rackid)) {
            return null;
        }

        String tla = null;
        int pos = rackid.indexOf(':');
        if (pos > 0) {
            tla = rackid.substring(0, pos).toLowerCase();
        } else {
            return null;
        }
        return getTLA(tla);
    }

    @Deprecated
    /**
     * use rack tla
     * @param locationcode
     * @return
     */
    public static String getLocationTLA(final String locationcode) {
        if (StringUtils.isBlank(locationcode) || !Validator.isLocation(locationcode)) {
            return null;
        }
        return getTLA(locationcode.substring(0,3));
    }

    // Try to find the datacenter based on the FQDN 
    // (i.e. slc4b01c-713383.stratus.slc.ebay.com)
    public static String getFQDNTLA(final String fqdn) {
        if (StringUtils.isBlank(fqdn) || (fqdn.length() < 5)) {
            return null;
        }
        String hostname = fqdn.toUpperCase();
        for (String datacenter : PaasContext.getListProperty("ctx.datacenters")) {
            if (hostname.indexOf("." + datacenter) > 0) {
                return datacenter;
            }
        }
        return null;
    }

    public static String getFaultdomainTLA(final String faultdomain) {
        if (StringUtils.isBlank(faultdomain) || (faultdomain.length() < 5)) {
            return null;
        }
        return getTLA(faultdomain.substring(0,3));
    }

    public static String getTLA(final String tla) {
        if (StringUtils.isBlank(tla) || (tla.length() != 3)) {
            return null;
        }

        if (tla.equalsIgnoreCase("CHD")) {
            return "phx";
        }

        return tla.toLowerCase();
    }

    public static String getTLADomain(final String rackid, final String tla) {
        if (PaasContext.isPaypal()) {
            return PaasContext.getProperty("dns.domain", "ebayc3.net");
        } else {
            //return "stratus." + tla + "." + 
            return tla + "." + 
                PaasContext.getProperty("dns.domain", "ebay.com");
        }
    }

    public static String getAvailabilityZone(final String rackid) {
        if (StringUtils.isBlank(rackid) || (rackid.length() < 4)) {
            return null;
        }
        int pos = rackid.indexOf(':', 4);
        if (pos < 0) {
            return null;
        }
        return rackid.substring(0, pos);
    }
    
    public static String getDataCenter(final String rackid) {
        if (StringUtils.isBlank(rackid) || (rackid.length() < 4)) {
            return null;
        }
        int pos = rackid.indexOf(':', 0);
        if (pos < 0) {
            return null;
        }
        return rackid.substring(0, pos);
    }
    
    public static String getRegion(final String rackid) {
        if (StringUtils.isBlank(rackid) || (rackid.length() < 4)) {
            return null;
        }
        int pos = rackid.indexOf(':', 4);
        if (pos < 0) {
            return null;
        }
        return rackid.substring(4, pos);
    }
    
    public static String extractTopology(final String topology) {
        if (StringUtils.isBlank(topology)) {
            return null;
        }
        String[] topologySplit = topology.split(":");
        if (topologySplit.length == 2) {
            return topologySplit[0];
        }
        return null;
    }
    
    public static Set<String> convertListToSet(List<Entity> azEntities){
    	
    	Set<String> azEntitySet = new HashSet<String>();
    	
        for (Entity azEntity : azEntities) {
        	if(azEntity != null){
        		String az = azEntity.getName();
        		azEntitySet.add(az);
        	}
        }
        
        return azEntitySet;
    }
    
}
