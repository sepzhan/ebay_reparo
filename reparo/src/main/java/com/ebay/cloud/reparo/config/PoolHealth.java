package com.ebay.cloud.reparo.config;

import java.util.List;

import net.sf.json.JSONArray;
import net.sf.json.JSONObject;
import net.sf.json.JSONSerializer;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.peers.PeersManager;
import com.ebay.cloud.reparo.util.ConverterUtils;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;

public class PoolHealth {
	public static final int EVPS_QUERY_TIMEOUT = PaasContext.getIntProperty("evps.query.timeout", 5000); 
	
    /*
    ** Note: We are not presently using this module and instead relying on
    ** Peer diagnostics and metrics rather than EVPS.
    */
    public static void check() {

    	try {
    		String evpsURI = PaasContext.getProperty("evps.uri");
    		List<String> peers = PeersManager.getInstance().getDeployedPeers();
            // Fewer than 2 boxes means this is some form of dev system running
            // with a production configuration.  Not likely to be in EVPS 
            // monitoring.
            if (peers == null || peers.size() < 2) {
                return;
            }
    		
    		double totalCpuUsage = 0;
    		double totalMemoryUsage = 0;
    		
    		for (String peer : peers) {
    			// Calculate average CPU usage across all peers. We do this by
    			// first querying EVPS to get the average CPU usage for each peer
    			// in a 30-minute window. Next we add this average number from each 
    			// peer and take the average of that to compute the final CPU average 
    			// usage of our system.
    			Entity cpu = getLatestDataPoint(evpsURI + "/q?" + PaasContext.getProperty("evps.cpu") + "%7Bfqdn=" + peer + "%7D&format=json");
    			if (cpu != null) {
    				totalCpuUsage += Double.parseDouble(cpu.get("value"));
    			}
    			
    			// Calculate average memory usage across all peers. We do this by
    			// first querying EVPS to get the average memory usage for each peer
    			// in a 30-minute window. Next we add this average number from each 
    			// peer and take the average of that to compute the final memory average 
    			// usage of our system.
    			Entity memory = getLatestDataPoint(evpsURI + "/q?" + PaasContext.getProperty("evps.memory") + "%7Bfqdn=" + peer + "%7D&format=json");
    			if (memory != null) {
    				totalMemoryUsage += Double.parseDouble(memory.get("value"));
    			}
    		}
    	
    		double averageCpuUsage = Math.round((totalCpuUsage / peers.size()) * 100.0d) / 100.0d;
    		if (averageCpuUsage > 0) {
    			PaasContext.setStatus("cpu.average.usage", String.valueOf(averageCpuUsage) + "%");
    		}
        
    		double averageMemoryUsage = Math.round((totalMemoryUsage / peers.size()) * 100.0d) / 100.0d;
    		if (averageMemoryUsage > 0) {
    			String avgMemUsage = ConverterUtils.readableSize((long) averageMemoryUsage * 1024, true);
    			PaasContext.setStatus("memory.average.usage", String.valueOf(avgMemUsage));
    		}
    	} catch (Exception e) {
    		LOG.DEBUG(PoolHealth.class, e, "Pool health check failure");
    	}
    }

    private static Entity getLatestDataPoint(String uri) {
        try {
            String response = NetworkUtil.perform(uri, EVPS_QUERY_TIMEOUT);
            if (response != null) {
            	try {
            		JSONArray json = (JSONArray) JSONSerializer.toJSON(new String(response));
            		if (json != null && json.size() > 0) {
            			JSONObject js = json.getJSONObject(0);
            			if (js != null) {
            				JSONArray dataPoints = (JSONArray) js.get("DataPoints");
            				if (dataPoints != null) {
            					int size = dataPoints.size();
            					long maxtimestamp = 0;
            					double maxValue = 0;
            					for (int i = 0; i < size; i++) {
            						JSONArray obj = dataPoints.getJSONArray(i);
            						long timestamp = obj.getLong(0);
            						double value = obj.getDouble(1);
            						if (timestamp > maxtimestamp) {
            							maxtimestamp = timestamp;
            							maxValue = value;;
            						}
            					}
            					Entity entity = new Entity("evps", null, null);
            					entity.set("timestamp", String.valueOf(maxtimestamp));
            					entity.set("value", String.valueOf(maxValue));
            					return entity;
            				}
            			}
            		}
            	} catch (Exception e) {
            		LOG.DEBUG(PoolHealth.class, e, "Failure parsing JSON: " + uri);
            	}
            }
        } catch (Exception e) {
            LOG.DEBUG(PoolHealth.class, e, "EVPS query failure: " + uri + " Error: " + e.getMessage());
        }
        return null;
	}
}
