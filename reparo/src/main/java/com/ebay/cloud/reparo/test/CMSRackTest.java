package com.ebay.cloud.reparo.test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import org.apache.commons.lang.time.DurationFormatUtils;
import org.junit.Assert;
import org.junit.Test;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;

public class CMSRackTest {
    private static final TestManager s_tm = TestManager.getInstance();

    private StringBuilder m_rackdiff;
    private StringBuilder m_assetdiff;
    private StringBuilder m_switchdiff;
    private StringBuilder m_rrdiff;
    private int assetpercentage;
    private int switchpercentage;
    private int rrpercentage;
    private HashMap<String, Integer> highlightmap;

    @Test
    public void testPhysical() throws Exception {
        m_rackdiff = new StringBuilder();
        m_assetdiff = new StringBuilder();
        m_rrdiff = new StringBuilder();
        highlightmap = s_tm.get_highlightnumbers();
        s_tm.addStatus("---------------Rack, Assets and Switches comparison ODB/CMS-------------------------------");
        Assert.assertTrue("CMSRackTest suite cannot be run in production!",
            !PaasContext.isProduction());
        StateServer stateserver = StateServer.getInstance();
        boolean match = compareRacks(stateserver);
        s_tm.addStatus("\n ................ RACK Report ................\n");
        s_tm.addStatus(m_rackdiff.toString());
        s_tm.addStatus("\n ................ ASSET Report ...............\n");
        s_tm.addStatus(m_assetdiff.toString());
        s_tm.addStatus("\n ................ SWITCHES Report ...............\n");
        s_tm.addStatus(m_switchdiff.toString());
        s_tm.addStatus("\n..........Reserved Resources report ............\n");
        s_tm.addStatus(m_rrdiff.toString());
        float avgpercent = (assetpercentage + switchpercentage + rrpercentage) / 3;
        s_tm.setPasspercentage(Float.toString(avgpercent));
        Assert.assertTrue("Racks from ODB and CMS match.", match);
        s_tm.addStatus(" &rarr; DONE");
        s_tm.set_highlightnumbers(highlightmap);
    }

    private boolean compareRacks(StateServer stateserver) throws Exception {
        long start = System.currentTimeMillis();
        EntityResult odbracks = stateserver.racks(StateServer.SOURCE.ODB);
        s_tm.addStatus("ODB Rack Read [" + odbracks.getTotalNum() + "] " +
            DurationFormatUtils.formatDurationHMS(System.currentTimeMillis() - start));;
        start = System.currentTimeMillis();
        EntityResult cmsracks = stateserver.racks(StateServer.SOURCE.CMS);
        s_tm.addStatus("CMS Rack Read [" + cmsracks.getTotalNum() + "] " +
            DurationFormatUtils.formatDurationHMS(System.currentTimeMillis() - start));;
        boolean match = CMSUtil.compareEntities("Racks", "-", odbracks, cmsracks, m_rackdiff, highlightmap);
        List<Entity> racks = CMSUtil.buildMatchList(CMSUtil.buildMap(odbracks), 
            CMSUtil.buildMap(cmsracks));
        if (!compareAssets(stateserver, racks)) {
            match = false;
        }
        if (!compareSwitches(stateserver, racks)) {
           match = false;
        }
        return match;
    }

    private boolean compareAssets(StateServer stateserver, List<Entity> racks) throws Exception {
        s_tm.addStatus("Comparing " + racks.size() + " matching Racks");
        int count = 0;
        long otime = 0;
        long ototal = 0;
        long ctime = 0;
        long ctotal = 0;
        int diffcount = 0;
        int rrdiffcount = 0;
        int totalracks = 0;
        boolean match = true;
        for (Entity rack : racks) {
        	count++;
            long start = System.currentTimeMillis();
            EntityResult odbassets = stateserver.assets(rack.getName(), 
                true, StateServer.SOURCE.ODB);
            ototal += odbassets.getTotalNum();
            otime += (System.currentTimeMillis() - start);;
            start = System.currentTimeMillis();
            EntityResult cmsassets = stateserver.assets(rack.getName(), 
                true, StateServer.SOURCE.CMS);
            ctime += (System.currentTimeMillis() - start);;
            ctotal += cmsassets.getTotalNum();
            if (!CMSUtil.compareEntities("Assets", rack.getName(), odbassets, cmsassets, m_assetdiff, highlightmap)) {
                diffcount++;
                match = false;
            }
            List<Entity> assets = CMSUtil.buildMatchList(CMSUtil.buildMap(odbassets), 
                     CMSUtil.buildMap(cmsassets));
            for (Entity asset : assets) {
            	EntityResult odbrrentityresult = new EntityResult();
            	EntityResult cmsrrentityresult = new EntityResult();
            	Entity odbrrentity = stateserver.reservedResourceOnAssetForTesting(asset.getName(), StateServer.SOURCE.ODB);
            	Entity cmsrrentity = stateserver.reservedResourceOnAssetForTesting(asset.getName(), StateServer.SOURCE.CMS);
            	odbrrentityresult.setResult(odbrrentity);
            	cmsrrentityresult.setResult(cmsrrentity);
            	if (!CMSUtil.compareEntities(StateConstants.RESERVED_RESOURCE, asset.getName(), odbrrentityresult, cmsrrentityresult, m_rrdiff, highlightmap)) {
            		rrdiffcount++;
            		match = false;
            	}
            }
        }
   
        totalracks = racks.size();
        s_tm.addStatus(" ODB Assets Read [" + ototal + "] " +
            DurationFormatUtils.formatDurationHMS(otime));;
        s_tm.addStatus(" CMS Assets Read [" + ctotal + "] " +
            DurationFormatUtils.formatDurationHMS(ctime));;
        s_tm.addStatus(" Racks with Asset differences: " + diffcount);
        s_tm.addStatus("Asset with reserved resources differences: " + rrdiffcount);
        assetpercentage = Math.round((totalracks - diffcount) * 100/totalracks);
        rrpercentage = Math.round((ototal - rrdiffcount) * 100/ototal);
        return match;
    }
    
    private boolean compareSwitches(StateServer stateserver, List<Entity> racks ) throws Exception {
    	m_switchdiff = new StringBuilder();
    	boolean match = true;
    	s_tm.addStatus("Comparing " + racks.size() + " matching Racks");
		int count = 0;
		long otime = 0;
		long ototal = 0;
		long ctime = 0;
		long ctotal = 0;
		int totalracks = 0;
		int diffcount = 0;
    	for(Entity rack : racks) {
    		count++;
    		long start = System.currentTimeMillis();
    		List<Entity> odblist = new ArrayList<Entity>();
    		List<Entity> cmslist = new ArrayList<Entity>();
    		EntityResult odbresult = new EntityResult();
    		EntityResult cmsresult = new EntityResult();
    		EntityResult oassets = StateServer.getInstance().assets(rack.getName(),
                 false, StateServer.SOURCE.ODB);
    		for(Entity asset : oassets.getResult()) {
    			if("Network Equipment".equalsIgnoreCase(asset.get(StateConstants.ASSETTYPE))) {
    				odblist.add(getSwitchDetails(asset, "ODB", StateServer.SOURCE.ODB));
    				ototal += 1;
    				otime += (System.currentTimeMillis() - start);
    			}
    		}
    		start = System.currentTimeMillis();
    		EntityResult cassets = StateServer.getInstance().assets(rack.getName(),
                    false, StateServer.SOURCE.CMS);
       		for(Entity asset : cassets.getResult()) {
       			if("Network Equipment".equalsIgnoreCase(asset.get(StateConstants.ASSETTYPE))) {
       				cmslist.add(getSwitchDetails(asset, "CMS", StateServer.SOURCE.CMS));
       				ctotal += 1;
       				ctime += (System.currentTimeMillis() - start);
       			}
       		}
    		odbresult.setResult(odblist);
    		cmsresult.setResult(cmslist);
    		if (!CMSUtil.compareEntities("Switches", rack.getName(), odbresult, cmsresult, m_switchdiff, highlightmap)) {
                diffcount++;
                match = false;
            }
    	}
    	totalracks = racks.size();
    	switchpercentage = Math.round((totalracks - diffcount) * 100/totalracks);
    	s_tm.addStatus(" ODB Switches Read [" + ototal + "] " +
                DurationFormatUtils.formatDurationHMS(otime));;
        s_tm.addStatus(" CMS Switches Read [" + ctotal + "] " +
                DurationFormatUtils.formatDurationHMS(ctime));;
        s_tm.addStatus(" Racks with Switches differences: " + diffcount);
    	return match;
    }
    
    private Entity getSwitchDetails(Entity asset, String service, SOURCE useSource) throws Exception {
    	String swtichName = null;
		String ip = null;
		String bubble = null;
		String bridgegroup = null;
		String vlan = null;
		String subnet = null;
    	Entity switchEntity = new Entity(service, "switch", asset.getName());
		swtichName = asset.getName();
		Entity deviceNode = StateServer.getInstance().getNodeDeviceBySwitch(swtichName, useSource);
		if ((deviceNode != null)) {
			ip = deviceNode.getName();
			if (ip != null){
				Entity bubbleEntity = StateServer.getInstance().getBubblebyNodeDevice(ip, useSource);
			    if (bubbleEntity != null) {
			    	bubble = bubbleEntity.getName();
			    }
			    Entity bridgeGroupEntity = StateServer.getInstance().getBridgeGroupByNodeDevice(deviceNode.getName(), useSource);
                 if (bridgeGroupEntity != null) {
                	 bridgegroup = bridgeGroupEntity.getName();
                	 EntityResult vLanResult = StateServer.getInstance().getVlanFromBridgeGroup(bridgeGroupEntity.getName(), useSource);
                     if (vLanResult != null && vLanResult.getTotalNum() > 0) {
                    	 for (Entity vLanEntity : vLanResult.getResult()) {
	                    	 vlan = vLanEntity.getName();
	                    	 EntityResult subnetResult = StateServer.getInstance().getSubnetFromvLan(vLanEntity.getName(), useSource);
	                         if(subnetResult != null && subnetResult.getTotalNum() > 0) {
	                        	 for (Entity subnetEntity : subnetResult.getResult()) {
	                        		 if (subnet == null) {
	                        			 subnet = subnetEntity.getName();
	                        		 } else {
	                        			 subnet = subnet + "," + subnetEntity.getName();
	                        		 }
	                        	 }
	                         }
                    	 }
                     }
                 }
			}
		}
		switchEntity.set(StateConstants.IP, ip);
		switchEntity.set(StateConstants.BUBBLE, bubble);
		switchEntity.set("bridgegroup", bridgegroup);
		switchEntity.set("vlan", vlan);
		switchEntity.set("subnet", subnet);
		
		return switchEntity;
    }
}
