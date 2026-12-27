package com.ebay.cloud.reparo.helpers;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;

import org.apache.commons.lang.StringUtils;
import org.jsoup.helper.StringUtil;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.cache.CacheManager;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.DBAccess;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.heatmap.pipeline.EventAlert;
import com.ebay.cloud.reparo.heatmap.sensor.PSUBlackList;
import com.ebay.cloud.reparo.iaas.IaasManager;
import com.ebay.cloud.reparo.index.BuildIndex;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.index.ReportsIndex;
import com.ebay.cloud.reparo.index.SearchIndex;
import com.ebay.cloud.reparo.ipmi.IPMIStatusAccess;
import com.ebay.cloud.reparo.ipmi.LOMStatus;
import com.ebay.cloud.reparo.payload.DBStorageManager.FAULTY_ALERTS_QUERY_TYPE;
import com.ebay.cloud.reparo.payload.StorageFactory;
import com.ebay.cloud.reparo.payload.StorageManager;
import com.ebay.cloud.reparo.snow.SnowClient;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.util.DateUtil;

import net.sf.json.JSONObject;

public class SiteOverview {
    
    public static void indexOverview(final String source, Entity e, boolean discovery) 
        throws Exception {
        SearchIndex sindex = (SearchIndex)IndexManager.getInstance().getIndex(source,
            IndexManager.TYPEAHEAD_INDEX);
        if (sindex == null || sindex.getList() == null) {
            return;
        }

        int totalRacks = 0;
        int totalAssets = 0;
        int totalAssetsWC = 0;
        int totalAssetsPS = 0;
        int totalServers = 0;
        int totalVMs = 0;
        int totalFaults = 0;
        int totalTickets = 0;
        int totalTicketsWC = 0;
        int totalTicketsPS = 0;
        int traceTickets = 0;
        int traceTicketsWC = 0;
        int traceTicketsPS = 0;
        int utotalFaults = 0;
        int utotalTickets = 0;
        int utraceTickets = 0;
        int slcRack = 0;
        int lvsRack = 0;
        int luxRack = 0;
        int amsRack = 0;
        int sydRack = 0;
        int phxRack = 0;
        int cosProd = 0;
        int cosQA = 0;
        int cosSandbox = 0;
        int cosSecure = 0;
        int totalApps = 0;
        int totalInst = 0;
        int maintenance = 0;
        int maintenanceWC = 0;
        int maintenancePS = 0;
        int onprobation = 0;
        int onprobationWC = 0;
        int onprobationPS = 0;
        int bootstrapping = 0;
        int bootstrappingWC = 0;
        int bootstrappingPS = 0;
        int unbootstrapped = 0;
        Map<String, Integer> appmap = new HashMap<String, Integer>();
        Map<String, Integer> instmap = new HashMap<String, Integer>();
        Map<String, Integer> servercos = new HashMap<String, Integer>();
        Map<String, Integer> osmap = new HashMap<String, Integer>();
        Map<String, Integer> serveroscos = new HashMap<String, Integer>();
        Map<String, Integer> vmcos = new HashMap<String, Integer>();
        Map<String, Integer> vmmap = new HashMap<String, Integer>();
        Map<String, Integer> vmoscos = new HashMap<String, Integer>();
        Map<String, Integer> faultmap = new HashMap<String, Integer>();
        Map<String, Integer> ufaultmap = new HashMap<String, Integer>();

        Map<String, Boolean> assetIsWCmap = new HashMap<String, Boolean>();
        
        for (Entity s : sindex.getList()) {
        	if (IndexManager.ASSET.equals(s.getType())) {
        		String assetId = s.getName();
        		if (assetIsWCmap.get(assetId)==null){
        			assetIsWCmap.put(assetId, true);
        		}
        	}else if (IndexManager.SERVER.equals(s.getType())) {
        		String assetId = s.get(StateConstants.ASSETID);
        		if (assetIsWCmap.get(assetId)==null){
        			assetIsWCmap.put(assetId, false);
        		}else if (assetIsWCmap.get(assetId)!=null && assetIsWCmap.get(assetId)){
        			assetIsWCmap.put(assetId, false);
        		}
        	}
        }
        
        
        for (Entity s : sindex.getList()) {
            if (IndexManager.RACK.equals(s.getType())) {
                totalRacks++;
                if (s.getName().startsWith("SLC")) {
                    slcRack++;
                } else if (s.getName().startsWith("LVS")) {
                    lvsRack++;
                } else if (s.getName().startsWith("LUX")) {
                    luxRack++;
                } else if (s.getName().startsWith("PHX")) {
                    phxRack++;
                } else if (s.getName().startsWith("AMS")) {
                	amsRack++;
                } else if (s.getName().startsWith("SYD")) {
                	sydRack++;
                }
            } else if (IndexManager.ASSET.equals(s.getType())) {
                totalAssets++;
                String assetId = s.getName();
        		if (assetIsWCmap.get(assetId)!=null && assetIsWCmap.get(assetId)){
        			totalAssetsWC++;
        		}else{
        			totalAssetsPS++;
        		}
                if ("Production".equals(s.get(StateConstants.CLASS_OF_SERVICE))) {
                    cosProd++;
                } else if ("QA".equals(s.get(StateConstants.CLASS_OF_SERVICE))) {
                    cosQA++;
                } else if ("Secure".equals(s.get(StateConstants.CLASS_OF_SERVICE))) {
                    cosSecure++;
                } else if ("Sandbox".equals(s.get(StateConstants.CLASS_OF_SERVICE))) {
                    cosSandbox++;
                }

                boolean nofaultdomain = false;
                if (StringUtils.isBlank(s.get(StateConstants.FAULTDOMAIN)) ||
                    BuildIndex.UNKNOWN.equals(s.get(StateConstants.FAULTDOMAIN))) {
                    nofaultdomain = true;
                    unbootstrapped++;
                }

                String healthstatus = s.get(StateConstants.HEALTHSTATUS);
                if ("Maintenance".equalsIgnoreCase(healthstatus)) {
                    maintenance++;
            		if (assetIsWCmap.get(assetId)!=null && assetIsWCmap.get(assetId)){
            			maintenanceWC++;
            		}else{
            			maintenancePS++;
            		}
                } else if ("OnProbation".equalsIgnoreCase(healthstatus) ||
                    "probation".equalsIgnoreCase(healthstatus)) {
                    onprobation++;
                    if (assetIsWCmap.get(assetId)!=null && assetIsWCmap.get(assetId)){
                    	onprobationWC++;
            		}else{
            			onprobationPS++;
            		}
                } else if (BuildIndex.UNKNOWN.equalsIgnoreCase(healthstatus) ||
                    StringUtils.isBlank(healthstatus)) {
                    bootstrapping++;
                    if (assetIsWCmap.get(assetId)!=null && assetIsWCmap.get(assetId)){
                    	bootstrappingWC++;
            		}else{
            			bootstrappingPS++;
            		}
                }

                if ("Maintenance".equalsIgnoreCase(healthstatus)) {
                    totalFaults++;
                    SiteOverview.incrFaultMap(s, faultmap);
                    if (nofaultdomain) {
                        utotalFaults++;
                        SiteOverview.incrFaultMap(s, ufaultmap);
                    }
                    if (s.contains(StateConstants.TICKET)) {
                        totalTickets++;
                        if (assetIsWCmap.get(assetId)!=null && assetIsWCmap.get(assetId)){
                        	totalTicketsWC++;
                		}else{
                			totalTicketsPS++;
                		}
                        if (nofaultdomain) {
                            utotalTickets++;
                        }
                        if (s.get(StateConstants.TICKET).startsWith("SASRV") || SnowClient.isSnowSCTicket(s.get(StateConstants.TICKET))) {
                            traceTickets++;
                            if (assetIsWCmap.get(assetId)!=null && assetIsWCmap.get(assetId)){
                            	traceTicketsWC++;
                    		}else{
                    			traceTicketsPS++;
                    		}
                            if (nofaultdomain) {
                                utraceTickets++;
                            }
                        }
                    }
                } else if (nofaultdomain &&
                    ("OnProbation".equalsIgnoreCase(healthstatus) ||
                     "probation".equalsIgnoreCase(healthstatus) ||
                     BuildIndex.UNKNOWN.equalsIgnoreCase(healthstatus) ||
                     StringUtils.isBlank(healthstatus))) {
                    SiteOverview.incrFaultMap(s, ufaultmap);
                    if (s.contains(StateConstants.TICKET)) {
                        utotalTickets++;
                        if (s.get(StateConstants.TICKET).startsWith("SASRV") || SnowClient.isSnowSCTicket(s.get(StateConstants.TICKET))) {
                            utraceTickets++;
                        }
                    }
                }
            } else if (IndexManager.SERVER.equals(s.getType())) {
                totalServers++;
                s.get(StateConstants.ASSETID);
                if (discovery) {
                    incrMap(servercos, s.get(StateConstants.CLASS_OF_SERVICE));
                    String osprofile = s.get(StateConstants.OSPROFILE);
                    incrMap(osmap, osprofile);
                    incrMap(serveroscos, s.get(StateConstants.COMPUTETYPE) + "*" +
                        s.get(StateConstants.CLASS_OF_SERVICE));
                }
            } else if (IndexManager.VM.equals(s.getType())) {
                totalVMs++;
                if (discovery) {
                    incrMap(vmcos, s.get(StateConstants.CLASS_OF_SERVICE));
                    String osprofile = s.get(StateConstants.OSPROFILE);
                    incrMap(vmmap, osprofile);
                    String cprofile = s.get(StateConstants.OSCOMPUTEPROFILE);
                    incrMap(vmoscos, cprofile + "*" +
                        s.get(StateConstants.CLASS_OF_SERVICE));
                }
            } else if (IndexManager.APPLICATION.equals(s.getType())) {
                totalApps++;
                if (discovery) {
                    String id = s.get(StateConstants.APPSERVICE_ID);
                    if (id != null && id.startsWith("cassini")) {
                        incrMap(appmap, "Cassini Applications" + "*" +
                            s.get(StateConstants.CLASS_OF_SERVICE));
                    } else {
                        incrMap(appmap, "Raptor Applications" + "*" +
                            s.get(StateConstants.CLASS_OF_SERVICE));
                    }
                }
            } else if (IndexManager.INSTANCE.equals(s.getType())) {
                totalInst++;
                if (discovery) {
                    String id = s.get(StateConstants.APPSERVICE_ID);
                    if (id != null && id.startsWith("cassini")) {
                        incrMap(instmap, "Cassini Instances" + "*" +
                            s.get(StateConstants.CLASS_OF_SERVICE));
                    } else {
                        incrMap(instmap, "Raptor Instances" + "*" +
                            s.get(StateConstants.CLASS_OF_SERVICE));
                    }
                }
            }
        }

        e.set("totalRacks", String.valueOf(totalRacks));
        e.set("slcrack", String.valueOf(slcRack));
        e.set("lvsrack", String.valueOf(lvsRack));
        e.set("luxrack", String.valueOf(luxRack));
        e.set("amsrack", String.valueOf(amsRack));
        e.set("sydrack", String.valueOf(sydRack));
        e.set("phxrack", String.valueOf(phxRack));
        e.set("cosProduction", String.valueOf(cosProd));
        e.set("cosQA", String.valueOf(cosQA));
        e.set("cosSandbox", String.valueOf(cosSandbox));
        e.set("cosSecure", String.valueOf(cosSecure));

        e.set("totalAssets", String.valueOf(totalAssets));
        e.set("totalServers", String.valueOf(totalServers));
        e.set("totalVMs", String.valueOf(totalVMs));

        e.set("managed", String.valueOf(totalAssets - unbootstrapped));
        e.set("onprobation", String.valueOf(onprobation));
        e.set("bootstrapping", String.valueOf(bootstrapping));
        e.set("unbootstrapped", String.valueOf(unbootstrapped));
        e.set("maintenance", String.valueOf(maintenance));
        float maintenancePercentage = 0;
        float unbootstrappedPercentage = 0;
        if (totalAssets > 0) {
            maintenancePercentage = (float)((maintenance / (float)totalAssets) * 100);
            unbootstrappedPercentage = (float)((unbootstrapped / (float)totalAssets) * 100);
        }
        e.set("maintenancePercentage", String.valueOf(maintenancePercentage));
        e.set("unbootstrappedPercentage", String.valueOf(unbootstrappedPercentage));
        
      
        float maintenancePercentageWC = 0;
        float maintenancePercentagePS = 0;
        if (totalAssetsWC > 0) {
        	maintenancePercentageWC = (float)((maintenanceWC / (float)totalAssetsWC) * 100);
        	
        }
        
        if (totalAssetsPS > 0) {
        	maintenancePercentagePS = (float)((maintenancePS / (float)totalAssetsPS) * 100);
        	
        }
        
        e.set("maintenancePercentageWC", String.valueOf(maintenancePercentageWC));
        e.set("maintenancePercentagePS", String.valueOf(maintenancePercentagePS));
        
        
        float ticketedPercentageWC = 0;
        if (maintenanceWC > 0) {
        	ticketedPercentageWC = (float)((totalTicketsWC / (float)maintenanceWC) * 100);
        }
        e.set("ticketedPercentageWC", String.valueOf(ticketedPercentageWC));
        
        float ticketedPercentagePS = 0;
        if (maintenancePS > 0) {
        	ticketedPercentagePS = (float)((totalTicketsPS / (float)maintenancePS) * 100);
        }
        e.set("ticketedPercentagePS", String.valueOf(ticketedPercentagePS));
        
        float ticketedPercentage = 0;
        if (maintenance > 0) {
            ticketedPercentage = (float)((totalTickets / (float)maintenance) * 100);
        }
        e.set("ticketed", String.valueOf(totalTickets));
        e.set("ticketedWC", String.valueOf(totalTicketsWC));
        e.set("ticketedPS", String.valueOf(totalTicketsPS));
        e.set("traceTickets", String.valueOf(traceTickets));
        e.set("traceTicketsWC", String.valueOf(traceTicketsWC));
        e.set("traceTicketsPS", String.valueOf(traceTicketsPS));
        e.set("jiraTickets", String.valueOf(totalTickets - traceTickets));
        e.set("jiraTicketsWC", String.valueOf(totalTicketsWC - traceTicketsWC));
        e.set("jiraTicketsPS", String.valueOf(totalTicketsPS - traceTicketsPS));
        e.set("ticketedPercentage", String.valueOf(ticketedPercentage));

        float uticketedPercentage = 0;
        if (unbootstrapped > 0) {
            uticketedPercentage = (float)((utotalTickets / (float)unbootstrapped) * 100);
        }
        e.set("uticketed", String.valueOf(utotalTickets));
        e.set("utraceTickets", String.valueOf(utraceTickets));
        e.set("ujiraTickets", String.valueOf(utotalTickets - utraceTickets));
        e.set("uticketedPercentage", String.valueOf(uticketedPercentage));

        e.set("totalAssets", String.valueOf(totalAssets));
        e.set("totalServers", String.valueOf(totalServers));
        e.set("totalVMs", String.valueOf(totalVMs));
        e.set("totalApps", String.valueOf(totalApps));
        e.set("totalInst", String.valueOf(totalInst));
        e.set("totalAssetsPS", String.valueOf(totalAssetsPS));
        e.set("totalAssetsWC", String.valueOf(totalAssetsWC));
        e.set("onprobationPS", String.valueOf(onprobationPS));
        e.set("onprobationWC", String.valueOf(onprobationWC));
        e.set("bootstrappingPS", String.valueOf(bootstrappingPS));
        e.set("bootstrappingWC", String.valueOf(bootstrappingWC));
        e.set("maintenancePS", String.valueOf(maintenancePS));
        e.set("maintenanceWC", String.valueOf(maintenanceWC));
        if (discovery) {
            SiteOverview.addMap(e, appmap, "appcos", totalApps, true);
            SiteOverview.addMap(e, instmap, "instcos", totalInst, true);
            SiteOverview.addMap(e, osmap, "serverprofile", totalServers, false);
            SiteOverview.addMap(e, servercos, "servercos", totalServers, false);
            SiteOverview.addMap(e, serveroscos, "serveroscos", totalServers, true);
            SiteOverview.checkBlessed(e, "serverprofile");
            SiteOverview.addMap(e, vmcos, "vmcos", totalVMs, false);
            SiteOverview.addMap(e, vmmap, "vmprofile", totalVMs, false);
            SiteOverview.addMap(e, vmoscos, "vmoscos", totalVMs, true);
            SiteOverview.checkBlessed(e, "vmprofile");
        }
        SiteOverview.addMap(e, faultmap, "faultmap", totalFaults, false);
        SiteOverview.addMap(e, ufaultmap, "ufaultmap", utotalFaults, false);
    }
    
    public static JSONObject faultyPercentage(final String source) {
        SearchIndex sindex = (SearchIndex)IndexManager.getInstance().getIndex(source,
            IndexManager.TYPEAHEAD_INDEX);
        if (sindex == null || sindex.getList() == null) {
            return null;
        }
        
        int totalAssets = 0;
        int maintenance = 0;
        float maintenancePercentage = 0;
        
        for (Entity s : sindex.getList()) {
            if (IndexManager.ASSET.equals(s.getType())) {
                totalAssets++;
                if ("Maintenance".equalsIgnoreCase(s.get(StateConstants.HEALTHSTATUS))) {
                    maintenance++;
                }
            } 
        }
        if (totalAssets > 0) {
            maintenancePercentage = (float)((maintenance / (float)totalAssets) * 100);
        }
        
        JSONObject faulty = new JSONObject();
        faulty.element("value", String.valueOf(maintenancePercentage));
        faulty.element("goal", PaasContext.getProperty("reparo.goal.faulty", "1.5"));
        faulty.element("swap", true);
        faulty.element("min", Integer.toString(0));
        faulty.element("max", PaasContext.getProperty("reparo.max.faulty", "5"));
        faulty.element("unit", "%");
        return faulty;
    }

    public static void reportOverview(final String source, Entity e) {
        ReportsIndex rindex = (ReportsIndex)IndexManager.getInstance().getIndex(source,
            IndexManager.REPORTS_INDEX);
        int totalJobs = 0;
        int totalHealthy = 0;
        int totalRebooted = 0;
        int totalVMReset = 0;
        int totalRemediated = 0;
        int totalComputes = 0;
        int totalInstances = 0;
        int totalBootstrapped = 0;
        if (rindex != null && rindex.getList() != null) {
            for (Entity r : rindex.getList()) {
                try {
                    totalHealthy += Integer.parseInt(r.get("marked_healthy"));
                    totalJobs += Integer.parseInt(r.get("breakfix_jobs"));
                    totalRemediated += Integer.parseInt(r.get("breakfix_completed"));
                    totalBootstrapped += Integer.parseInt(r.get("assets_bootstrapped"));
                    totalComputes += Integer.parseInt(r.get("computes_deleted"));
                    totalInstances += Integer.parseInt(r.get("instances_deleted"));
                    totalVMReset += Integer.parseInt(r.get("vms_reset"));
                    totalRebooted += Integer.parseInt(r.get("servers_reboot"));
                } catch (Exception nfe) {
                    //ignore
                }
            }
        }
        e.set("reportJobs", String.valueOf(totalJobs));
        e.set("reportHealthy", String.valueOf(totalHealthy));
        e.set("reportRecoveredComputes", String.valueOf(totalComputes));
        e.set("reportRecoveredInstances", String.valueOf(totalInstances));
        e.set("reportBootstrapped", String.valueOf(totalBootstrapped));
        e.set("reportRebooted", String.valueOf(totalRebooted));
        e.set("reportVMReset", String.valueOf(totalVMReset));
        e.set("reportRemediated", String.valueOf(totalRemediated));
    }
    
    
    public static void lomOverview(final String source, Entity e) {
    	
    	Integer prodTotal = 0;
    	Integer warmTotal = 0;
    	Integer prodPingable = 0;
    	Integer warmPingable = 0;
    	
    	try {
	    	prodTotal = (Integer)CacheManager.getInstance().get("lomstatus.prod.total");
	    	warmTotal = (Integer)CacheManager.getInstance().get("lomstatus.warm.total");
	    	prodPingable = (Integer)CacheManager.getInstance().get("lomstatus.prod.pingable");
	    	warmPingable = (Integer)CacheManager.getInstance().get("lomstatus.warm.pingable");
	    	if(prodTotal==null || warmTotal==null || prodPingable==null || warmPingable==null) {
	    		prodTotal = 0;
	        	warmTotal = 0;
	        	prodPingable = 0;
	        	warmPingable = 0;
	    		List<LOMStatus> lomStatusList = IPMIStatusAccess.getLatestLomStatus();
				
		  		
		  		final HashMap<String, Boolean> assetTypeMap = new HashMap<String, Boolean>();
		  		final HashMap<String, Boolean> assetStatusMap = new HashMap<String, Boolean>();
		  		EntityResult result = IndexManager.getInstance().find(PaasContext.getProperty("indexer.master", "eBay"),
		  	  		      "asset*", 999999, true);
	  			if(result!=null && result.getTotalNum()>0) {
	  		      for(Entity en : result.getResult()) {
	  		      	if(StringUtils.isNotBlank(en.get("assetid"))){
	  		      		try {
	  		      			assetTypeMap.put(en.get("assetid"), StringUtils.equalsIgnoreCase(en.get("computetype"),"Warm Cache"));
	  		      		}catch(Exception ignore) {}
		  		      	try {
	  		      			assetStatusMap.put(en.get("assetid"), (StringUtils.equalsIgnoreCase(en.get("healthstatus"),"seedetail") || StringUtils.equalsIgnoreCase(en.get("capacitysubstate"),"techrefresh")));
	  		      		}catch(Exception ignore) {}
	  		      	}
	  		      }
	  			}
		  		
		  		
		  		for(LOMStatus lomStatus: lomStatusList) {
		  			String assetid = lomStatus.getAssetid();
		  			if(StringUtils.isBlank(assetid)) {
		  				continue;
		  			}
		  			if(assetStatusMap.containsKey(assetid) && assetStatusMap.get(assetid)) {
		  				continue;
		  			}
		  			if(!assetTypeMap.containsKey(assetid) || assetTypeMap.get(assetid)) {
		  				warmTotal++;
		  				if(lomStatus.getStatus()==0 || lomStatus.getError_type()==3) {
		  					warmPingable++;
		  				}
		  			}else {
		  				prodTotal++;
		  				if(lomStatus.getStatus()==0 || lomStatus.getError_type()==3) {
		  					prodPingable++;
		  				}
		  			}
		  		}
		  		
		  		if(prodTotal>0 && warmTotal>0 && prodPingable>0 && warmPingable>0) {
		  			CacheManager.getInstance().set("lomstatus.prod.total", prodTotal, 3*3600);
		  			CacheManager.getInstance().set("lomstatus.warm.total", warmTotal, 3*3600);
		  			CacheManager.getInstance().set("lomstatus.prod.pingable", prodPingable, 3*3600);
		  			CacheManager.getInstance().set("lomstatus.warm.pingable", warmPingable, 3*3600);
		  		}		
			}
    	}catch(Exception ignore) {}
        e.set("prodTotalLoms", String.valueOf(prodTotal));
        e.set("prodUnPingableLoms", String.valueOf(prodTotal - prodPingable));
        e.set("prodUnPingableLomsPercentage", String.valueOf(((float)prodTotal - prodPingable)/prodTotal*100));
        e.set("warmTotalLoms", String.valueOf(warmTotal));
        e.set("warmUnPingableLoms", String.valueOf(warmTotal - warmPingable));
        e.set("warmUnPingableLomsPercentage", String.valueOf(((float)warmTotal - warmPingable)/warmTotal*100));
    }
    
    
    
public static void psuOverview(final String source, Entity e) {
    	
    	Integer prodTotal = 0;
    	Integer warmTotal = 0;
    	Integer prodAlerted = 0;
    	Integer warmAlerted = 0;
    	
    	try {
	    	prodTotal = (Integer)CacheManager.getInstance().get("psustatus.prod.total");
	    	warmTotal = (Integer)CacheManager.getInstance().get("psustatus.warm.total");
	    	prodAlerted = (Integer)CacheManager.getInstance().get("psustatus.prod.alerted");
	    	warmAlerted = (Integer)CacheManager.getInstance().get("psustatus.warm.alerted");
	    	if(prodTotal==null || warmTotal==null || prodAlerted==null || warmAlerted==null) {
	    		prodTotal = (Integer)CacheManager.getInstance().get("lomstatus.prod.total");
		    	warmTotal = (Integer)CacheManager.getInstance().get("lomstatus.warm.total");
		    	boolean countTotal = false;
		    	if(prodTotal==null || prodTotal==0 || warmTotal==null || warmTotal==0) {
		    		prodTotal = 0;
		    		warmTotal = 0;
		    		countTotal = true;
		    	}
		    	
	        	prodAlerted = 0;
	        	warmAlerted = 0;
	        	
	        	final HashMap<String, Boolean> assetTypeMap = new HashMap<String, Boolean>();
		  		final HashMap<String, Boolean> assetStatusMap = new HashMap<String, Boolean>();
		  		EntityResult result = IndexManager.getInstance().find(PaasContext.getProperty("indexer.master", "eBay"),
		  	  		      "asset*", 999999, true);
	  			if(result!=null && result.getTotalNum()>0) {
	  		      for(Entity en : result.getResult()) {
	  		      	if(StringUtils.isNotBlank(en.get("assetid"))){
	  		      		boolean isWarmcache = false;
	  		      		try {
	  		      			isWarmcache = StringUtils.equalsIgnoreCase(en.get("computetype"),"Warm Cache");
	  		      			assetTypeMap.put(en.get("assetid"), isWarmcache);
	  		      		}catch(Exception ignore) {}
		  		      	try {
		  		      		boolean isSeedetail = StringUtils.equalsIgnoreCase(en.get("healthstatus"),"seedetail") || StringUtils.equalsIgnoreCase(en.get("capacitysubstate"),"techrefresh");
	  		      			assetStatusMap.put(en.get("assetid"), isSeedetail);
	  		      			if(countTotal) {
		  		      			if(!isSeedetail) {
		  		      				if(isWarmcache) {
		  		      					warmTotal++;
		  		      				}else {
		  		      					prodTotal++;
		  		      				}
		  		      			}
	  		      			}
	  		      		}catch(Exception ignore) {}
	  		      	}
	  		      }
	  			}
	  			
	  			
	  			Date dateDB = null; 
	  			String sql = "SELECT max(createTime) as create_date FROM reparo_orch.reparo_asset_alert_event;";    		
	  			List<PSUBlackList> list = DBAccess.query(PSUBlackList.class,sql);
	  			for (PSUBlackList tr : list){
	  				dateDB = tr.getCreate_date();		    		
	  			}
	  			Calendar calendar = Calendar.getInstance();
	  			if(dateDB!=null){
	  				calendar.setTime(dateDB);
	  			}else{
	  				calendar.add(Calendar.DAY_OF_MONTH, -1);	
	  			}
	    			        	
		    	String date = DateUtil.formatLocal(calendar.getTime()).substring(0,10);
		    	String startDate = date+" 00:00:00";
	    		String endDate = date+" 23:59:59";
	        	StorageManager faultyStorageManager = StorageFactory.createStorageManager();
	        	Map<String, EventAlert> eMap = faultyStorageManager.getFaultEvents(null, Arrays.asList("sensor"), Arrays.asList("PSU"), null, startDate, endDate, FAULTY_ALERTS_QUERY_TYPE.ALL);
				if(null != eMap && !eMap.isEmpty()){
					for(EventAlert eAlert : eMap.values()){
						String assetid = eAlert.getTarget();
						if(StringUtils.isBlank(assetid)) {
			  				continue;
			  			}
			  			if(assetStatusMap.containsKey(assetid) && assetStatusMap.get(assetid)) {
			  				continue;
			  			}
			  			if(!assetTypeMap.containsKey(assetid) || assetTypeMap.get(assetid)) {			  							  			
			  				warmAlerted++;			  				
			  			}else {			  				
			  				prodAlerted++;			  				
			  			}
					}
				}
						
	        	if(prodTotal>0 && warmTotal>0 && prodAlerted>0 && warmAlerted>0) {
		  			CacheManager.getInstance().set("psustatus.prod.total", prodTotal, 3*3600);
		  			CacheManager.getInstance().set("psustatus.warm.total", warmTotal, 3*3600);
		  			CacheManager.getInstance().set("psustatus.prod.alerted", prodAlerted, 3*3600);
		  			CacheManager.getInstance().set("psustatus.warm.alerted", warmAlerted, 3*3600);
		  		}		
			}
    	}catch(Exception ignore) {}
        e.set("prodTotalPSUs", String.valueOf(prodTotal));
        e.set("prodAlertedPSUs", String.valueOf(prodAlerted));
        e.set("prodAlertedPSUsPercentage", String.valueOf(((float)prodAlerted)/prodTotal*100));
        e.set("warmTotalPSUs", String.valueOf(warmTotal));
        e.set("warmAlertedPSUs", String.valueOf(warmAlerted));
        e.set("warmAlertedPSUsPercentage", String.valueOf(((float)warmAlerted)/warmTotal*100));
    }
    
    private static HashMap<String, List<String>> initTicketMap() {
        HashMap<String, List<String>> map = new HashMap<String, List<String>>();
        String types = PaasContext.getProperty("pending.ticket.type", "DCTS,Networking,CLCM,CLDINFRA,C3,SITES,Hadoop,Vendor,Decom,Tess,IAAS,OOW,HWEng");
        if(!StringUtils.isBlank(types)) {
            for(String type:types.split(",")) {
                List<String> list = new LinkedList<String>();
                map.put(type, list);
                String subtypes = PaasContext.getProperty("pending.ticket.type" + "." + type);
                if(!StringUtil.isBlank(subtypes)) {
                    for(String subtype:subtypes.split(",")) {
                        list.add(subtype);
                    }
                }
            }
        }
        String other = PaasContext.getProperty("pending.ticket.type.Other", "Other");
        map.put(other, new LinkedList<String>());
        return map;
    }
    
    private static HashMap<String, Integer> initTicketPendingMap() {
        HashMap<String, Integer> map = new HashMap<String, Integer>();
        String types = PaasContext.getProperty("pending.ticket.type", "Vendor,Networking,CLCM,CLDINFRA,C3,SITES,Hadoop,Decom,Tess,IAAS,OOW,DCTS");
        if(!StringUtils.isBlank(types)) {
            for(String type:types.split(",")) {
                map.put(type, 0);
            }
        }
        String other = PaasContext.getProperty("pending.ticket.type.Other", "Other");
        map.put(other, 0);
        return map;
    }
    
    private static HashMap<String, Integer> initTicketVendorPendingMap() {
        HashMap<String, Integer> map = new HashMap<String, Integer>();
        String types = PaasContext.getProperty("pending.ticket.type.Vendor.category", "HP,HYVE,DELL,SUPERMICRO");
        if(!StringUtils.isBlank(types)) {
            for(String type:types.split(",")) {
                map.put(type, 0);
            }
        }
        return map;
    }
    
    private static boolean inSubtype(String subtype, List<String> list) {
        if (list == null || list.isEmpty() || StringUtils.isBlank(subtype)) {
            return false;
        }
        for (String s : list) {
            if (StringUtils.containsIgnoreCase(subtype, s)) {
                return true;
            }
        }
        return false;
    }
    
    
    
    public static class FindTypes implements Runnable {
		private final Entity item;
		private final String source;
		private final String[] keys;
		private final HashMap<String, List<String>> map;
		private final HashMap<String, Integer> vendorMap;
		private final String other;
		private final Map<String, Integer> pendingMap;

		public FindTypes(Entity item, String source, String[] keys, HashMap<String, List<String>> map, HashMap<String, Integer> vendorMap, String other, Map<String, Integer> pendingMap) {
			this.item = item;
			this.source = source;
			this.keys = keys;
			this.map = map;
			this.vendorMap = vendorMap;
			this.other = other;
			this.pendingMap = pendingMap;
		}

		@Override
		public void run() {
			try {
                String id = item.get("id");
                String assetid = item.getName();
                if ((id.startsWith("SASRV") || SnowClient.isSnowSCTicket(id)) && assetid.startsWith("ASSET")) {
                    String pending = item.get("pendingon");
                    if (!("Closed".equals(item.get("status")) || "Resolved".equals(item.get("status"))) && !StringUtils.isBlank(pending) && !"LiveBreakFix".equals(item.get("type"))) {
                        EntityResult asset = IndexManager.getInstance().find(source, "asset:" + assetid.toLowerCase(), 1, false);
                        if(asset != null && !asset.getResult().isEmpty() && asset.getSingle().get(StateConstants.HEALTHSTATUS) != null && "Maintenance".equalsIgnoreCase(asset.getSingle().get(StateConstants.HEALTHSTATUS))) {
                            
                            boolean find = false;
                            for(String key : keys) {
                                List<String> list = map.get(key);
                                String category = null;
                                SnowClient sClient = SnowClient.getService();
		                		if(sClient.isSnowSCTicket(pending)){
		                			category = sClient.getCategoryById(pending);
		                     	}
		                		if(StringUtils.isNotBlank(category)) {
		                			pending +="("+category+")";
		                		}
                                
                                
                                if(inSubtype(pending, list)) {
                                    find = true;
                                    synchronized (pendingMap){
                                    	pendingMap.put(key, pendingMap.get(key) + 1);
                                    }
                                    if("Vendor".equals(key)) {
                                        
                                        if(asset != null && !asset.getResult().isEmpty() && asset.getSingle().get(StateConstants.MANUFACTURER) != null) {
                                            vendorMap.put(asset.getSingle().get(StateConstants.MANUFACTURER).toUpperCase(), vendorMap.get(asset.getSingle().get(StateConstants.MANUFACTURER).toUpperCase()) + 1);
                                        }
                                    }
                                    break;
                                }
                            }
                            if(find == false) {
                            	synchronized (pendingMap){
                            		pendingMap.put(other, pendingMap.get(other) + 1);
                            	}
                            }
                        }
                    }
                }
            } catch (Exception ex) {
                //ignore
            }
		}

	}
    
    
    
    
    
    
    public static void ticketOverview(final String source, Entity e) {
        if (IndexManager.getInstance().hasIndex(source, IndexManager.TICKETS_INDEX)) {
            HashMap<String, List<String>> map = initTicketMap();
            Map<String, Integer> pendingMap = Collections.synchronizedMap(initTicketPendingMap());
            String[] keys = new String[] {};
            String types = PaasContext.getProperty("pending.ticket.type", "Vendor,Networking,CLCM,CLDINFRA,C3,SITES,Hadoop,Decom,Tess,IAAS,OOW,DCTS");
            if(!StringUtils.isBlank(types)) {
            	keys = types.split(",");
            }
            HashMap<String, Integer> vendorMap = initTicketVendorPendingMap();
            String other = PaasContext.getProperty("pending.ticket.type.Other", "Other");
            
            EntityResult tickets = IndexManager.getInstance().tickets(source);

            try {
	            ExecutorService executor = PaasContext.newFixedThreadPool(50,
						 90000);
	            for (Entity item : tickets.getResult()) {
	                if (item == null) {
	                    continue;
	                }
	                try {
	                	executor.submit( new FindTypes(item,  source,  keys, map, vendorMap, other, pendingMap));
	                }catch(Exception ignore) {}
	            }
	            executor.shutdown();
				executor.awaitTermination(5, TimeUnit.MINUTES);
            }catch(Exception ignore) {}
            
            List<Entity> pendingEntitys = new ArrayList<Entity>();
            for(String str:pendingMap.keySet()) {
                Entity item = new Entity("pendingDist", "pendingDist", str);
                item.set("pendingDist", str);
                item.set("num", pendingMap.get(str).toString());
                pendingEntitys.add(item);
            }
            e.addChildren("pendingDist", pendingEntitys);
            
            List<Entity> pendingVendorEntitys = new ArrayList<Entity>();
            for(String str:vendorMap.keySet()) {
                Entity item = new Entity("pendingVendorDist", "pendingVendorDist", str);
                item.set("pendingVendorDist", str);
                item.set("num", vendorMap.get(str).toString());
                pendingVendorEntitys.add(item);
            }
            e.addChildren("pendingVendorDist", pendingVendorEntitys);
            
            e.set("pendingVendor", pendingMap.get("Vendor").toString());
        }
    }

    public static void incrFaultMap(Entity e, Map<String, Integer> faultmap) {
        String faultcode = e.get(StateConstants.FAULTCODE);
        if (StringUtils.isBlank(faultcode) ||
            faultcode.equals(FaultReport.REMEDIATION.HEALTHY.toString())) {
            return;
        }
        for (String fault : StringUtils.split(faultcode, ',')) {
            Integer i = faultmap.get(fault.trim());
            if (i == null) {
                i = new Integer(1);
            } else {
                i++;
            }
            faultmap.put(fault.trim(), i);
        }
    }

    public static void incrMap(Map<String, Integer> map, String value) {
        if (!StringUtils.isBlank(value)) {
            Integer i = map.get(value.trim());
            if (i == null) {
                map.put(value.trim(), 1);
            } else {
                map.put(value.trim(), i+1);
            }
        }
    }

    public static void addMap(Entity e, Map<String, Integer> map, 
        String name, int total, boolean splittype) {
        if (map != null && map.size() > 0) {
            TreeSet<String> sorted = new TreeSet(map.keySet());
            int num = 0;
            for (String key : sorted) {
                Entity fe = null;
                if (splittype) {
                    String type = "Unknown";
                    String nkey = key;
                    int pos = nkey.lastIndexOf('*');
                    if (pos > 0) {
                        type = nkey.substring(pos + 1);
                        nkey = nkey.substring(0, pos);
                    }
                    fe = new Entity(Entity.DIAGNOSTICS_SERVICE, type, nkey);
                } else {
                    fe = new Entity(Entity.DIAGNOSTICS_SERVICE, name, key);
                }
                num += map.get(key);
                fe.set("count", Integer.toString(map.get(key)));
                fe.set("percent", String.valueOf(Math.round(((float)map.get(key) / (float)total) * 100)));
                e.addChild(name, fe);
            }
            e.set(name + "Total", Integer.toString(num));
        }
    }

    public static void checkBlessed(Entity e, String name) {
        if (e.getChildren(name) != null) {
            for (Entity fe : e.getChildren(name)) {
                fe.set(StateConstants.BLESSED,
                    Boolean.toString(IaasManager.getInstance().isBlessedProfile(fe.getName())));
                fe.set(StateConstants.COMPLIANT,
                    IaasManager.getInstance().getCompliance(fe.getName()));
            }
        }
    }
}
