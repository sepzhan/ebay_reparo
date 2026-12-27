package com.ebay.cloud.reparo.lbms;

import java.net.URL;
import java.net.URLEncoder;

import net.sf.json.JSONArray;
import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;
import org.apache.http.HttpStatus;
import org.apache.http.entity.StringEntity;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.util.NetworkUtil.NetworkResponse;
import com.ebay.platform.security.trustfabric.client.core.TrustFabricClient;
import com.ebay.platform.security.trustfabric.client.core.TrustFabricClientFactory;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.ebay.cloud.reparo.util.ServletUtils;

public class LbmsRest {

    private static final int RETRIES = PaasContext.getIntProperty("lb.retries", 3);
    private static final long RETRY_SEC = PaasContext.getLongProperty("lb.retrySec", 10);

    private final String m_datacenter;
    private String m_serviceLocation;
    private String m_iaftoken;
    private String m_keystoneToken;
    private String m_user;
    private String m_tfToken;

    public LbmsRest(final String datacenter, String iaftoken, String keystoneToken, String user)
        throws Exception {
        m_datacenter = datacenter;
        m_serviceLocation = PaasContext.getProperty("lb.rest.auth.uri", "https://lbms.vip.ebay.com");
        m_iaftoken = iaftoken;
        m_keystoneToken=keystoneToken;
        m_tfToken = null;
        try {    			
			TrustFabricClient tfClient = TrustFabricClientFactory.getInstance();
			if (tfClient.isTokenAvailable()) {
				m_tfToken = tfClient.getTokenWithBearerPrefix("tac");					
				LOG.INFO(LbmsManager.class, "lbms tf token is "+m_tfToken);
			} else {
				LOG.INFO(LbmsManager.class, "lbms tf token is unavailable");
			}
		} catch (Exception e) {
			LOG.ERROR(e, "get lbms tf token error>>>"+e.getMessage());
		}
        m_user = user;
        if (StringUtils.isBlank(m_iaftoken) && StringUtils.isBlank(m_keystoneToken)) {
            throw new Exception("Failure generating LBMS auth token.");
        }
    }

    public boolean getLBStatus(Entity e, final String lbFQDN, 
        final String poolname, final String servicename, final String ip, 
        final String port) throws Exception {

		/*
		 URL Patterns for GET
		 	/loadbalancers/:lbip/pools/:poolname/services/:servicename
		 	/loadbalancers/:lb-fqdn/pools/:poolname/services/:servicename 
		 Example URL:
		 		http://lbms.stratus.phx.ebay.com/loadbalancers/phxlb228/pools/ns00001-app-2-8080/services/ns00001_phx5qa01c-1f55-8080
		Response Body:
		{
			service: {
				name: "ns00001_phx5qa01c-1f55-8080"
				ip: "10.109.148.30"
				port: 8080
				weight: 1
				connectionLimit: 0
				clientTimeout: 180
				monitors: [1]
					0:  "/loadbalancers/phxlb228/monitors/v3app_ecv"
				protocol: "HTTP"
				flushOnDown: false
				clientIpEnabled: true
				enabled: true
				status: "UP"
			}
		}
		*/
    	
        LOG.DEBUG(this, "LBMS service details: lbFQDN:" + lbFQDN + 
            " poolname:" + poolname +
            " servicename:" + servicename);
        final String query = m_serviceLocation + "/loadbalancers/" +
            URLEncoder.encode(lbFQDN, "UTF-8")  + "/pools/" +
            URLEncoder.encode(poolname, "UTF-8")  + "/services/";
        int tries = 0;
        do {
            if (tries > 0) {
                try {
                    Thread.sleep(RETRY_SEC * 1000);
                } catch (Exception ex) {
                    //ignore
                }
            }

            tries++;
            try {
                String resp = NetworkUtil.perform(query, null,
                    NetworkUtil.OpType.GET, null, null, m_iaftoken, m_keystoneToken, m_tfToken,
                    null, NetworkUtil.DATA_TIMEOUT, true);
                if (resp == null) {
                    throw new Exception("Network request to LB server: " + query);
                }

                // For F5, the servicename is lost so we need to filter the response on
                // IP and port to get the matching status
				JSONObject json = JSONObject.fromObject(resp);

                JSONObject service = null;
                Object svc = json.get("service");
                if (svc instanceof JSONArray) {
                    for (int i = 0; i < ((JSONArray)svc).size(); i++) {
                        json = ((JSONArray)svc).getJSONObject(i);
                        if (json.has("ip") && ip.equals(json.getString("ip")) &&
                            json.has("port") && port.equals(json.getString("port"))) {
                            service = json;
                            break;
                        }
                    }
                } else if (svc instanceof JSONObject) {
                    service = (JSONObject)svc;
                } else {
                    LOG.ERROR(this, "LB request did not return a service: " + query);
                    return false;
                }

				if (service != null && service.has("name")) {
                    e.set(servicename + "-name", service.getString("name"));
                    e.set(servicename + "-ipAddress",
                        service.has("ip") ? service.getString("ip") : null);
                    e.set(servicename + "-port",
                        service.has("port") ? service.getString("port") : null);
                    e.set(servicename + "-serviceEnabled",
                        service.has("enabled") ? service.getString("enabled") : Boolean.toString(false));
                    e.set(servicename + "-protocol",
                        service.has("protocol") ? service.getString("protocol") : "HTTP");
                    e.set(servicename + "-monitors",
                        service.has("monitors") ? service.getJSONArray("monitors").getString(0) : null);
                    e.set(servicename + "-clientTimeout",
                        service.has("clientTimeout") ? service.getString("clientTimeout") : null);
                    e.set(servicename + "-clientIpEnabled",
                        service.has("clientIpEnabled") ? service.getString("clientIpEnabled") : Boolean.toString(false));
                    e.set(servicename + "-status",
                        service.has("status") ? service.getString("status") : null);
                }

				return true;
            } catch (Exception se) {
                if (tries > RETRIES) {
                    throw se;
                } else {
                    LOG.WARN(this, se, "Failure querying LB server, retrying");
                }
            }
        } while (tries <= RETRIES);

        throw new Exception("LB get status failed after retrying: " + query);
    }

    public boolean setLBStatus(final String lbFQDN, 
        final String poolname, final String servicename, final String ip, 
        final String port, boolean enable) throws Exception {
		/*
		 URL Patterns for POST
		 	/loadbalancers/:lbip/pools/: poolname/services/
		 	/loadbalancers/:lbname/pools/: poolname/services/
		 Example URL:
			http://lbms-app-qa-001.vip.qa.ebay.com/loadbalancers/ns-vpx01b.qa.ebay.com/pools/lbms_test_pool_01/services/
		Request Body:
		{
		    "service": [{
		        "name": "ns_test_service_017_8081",
		         "enabled": true
		    },
		    {
		        "name": "ns_test_service_017_8081",
		         "enabled": true
		    }]
		}
		Response Body:
			["http://<LBMS instance>/loadbalancers/ns-vpx01b.qa.ebay.com/pools/lbms_test_pool_01/services/"]
		*/

        LOG.DEBUG(this, "LBMS service details: lbFQDN:" + lbFQDN + 
            " poolname:" + poolname +
            " servicename:" + servicename);
        final String query = m_serviceLocation + "/loadbalancers/" +
            URLEncoder.encode(lbFQDN, "UTF-8")  + "/pools/" +
            URLEncoder.encode(poolname, "UTF-8")  + "/services/";

		JSONObject reqJson = new JSONObject();
		JSONArray serviceObj = new JSONArray();
        JSONObject obj = new JSONObject();
        obj.put("name", servicename);
        obj.put("ip", ip);
        obj.put("port", port);
        obj.put("enabled", enable);
        serviceObj.add(obj);

		reqJson.put("service", serviceObj);
		String jsonStr = reqJson.toString();
		LOG.DEBUG(this, "LBMS enable / disable request payload: " + jsonStr);
		
		// Construct HTTP entity
		StringEntity httpEntity = new StringEntity(jsonStr, "UTF-8");
        httpEntity.setContentType("application/json");

		int tries = 0;
		do {
			if (tries > 0) {
				try {
                    Thread.sleep(RETRY_SEC * 1000);
				} catch (Exception e) {
					// ignore
				}
			}

			tries++;
			try {
                NetworkResponse resp = NetworkUtil.performPaas(query, httpEntity,
                    NetworkUtil.OpType.POST, null, null, m_iaftoken, m_keystoneToken, m_tfToken, null,
                    NetworkUtil.DATA_TIMEOUT, null);
				if (resp == null) {
					throw new Exception("Network request to LB server: " + query);
				}

                if (resp.getStatusCode() != HttpStatus.SC_OK &&
                    resp.getStatusCode() != HttpStatus.SC_ACCEPTED) {
                    throw new Exception("LBMS failure [" + resp.getStatusCode() + "] " +
                        query + " body: " + jsonStr + " response: " +
                        ServletUtils.formatString(resp.getBody(), 512, true));
                }

                // Received a valid HTTP 200 back. Safe to return
                LOG.DEBUG(this, "Lb enable / disable : " + query + " OK: " + resp.getBody());
                return true;
			} catch (Exception se) {
                if (tries > RETRIES) {
                    throw se;
                } else {
				    LOG.WARN(this, se, "Failure querying LB server, retrying");
                }
			}
		} while (tries <= RETRIES);

		throw new Exception("LB set status failed after retrying: " + query
				+ ", payload: " + jsonStr);
	}
    
    public boolean removeLBEntry(final String lbFQDN, 
            final String poolname, final String servicename, String ip, String port) throws Exception {
        LOG.DEBUG(this, "LBMS service details: lbFQDN:" + lbFQDN + 
            " poolname:" + poolname +
            " servicename:" + servicename);
        final String query = m_serviceLocation + "/loadbalancers/" +
            URLEncoder.encode(lbFQDN, "UTF-8")  + "/pools/" +
            URLEncoder.encode(poolname, "UTF-8")  + "/services/" + servicename;

            try {
                
                NetworkResponse resp = NetworkUtil.call(new URL(query), null, NetworkUtil.OpType.DELETE, 
                        null, null, m_iaftoken, m_keystoneToken, m_tfToken, null, NetworkUtil.DATA_TIMEOUT);
                if (resp == null) {
                    throw new Exception("Network request to LB server: " + query);
                }
                if (resp.getStatusCode() != HttpStatus.SC_OK && 
                        resp.getStatusCode() != HttpStatus.SC_MULTIPLE_CHOICES &&
                        resp.getStatusCode() != HttpStatus.SC_ACCEPTED &&
                        resp.getStatusCode() != HttpStatus.SC_NO_CONTENT) {
                        LOG.INFO(NetworkUtil.class, "Query failure [" +
                                resp.getBody() + "] " + query);
                        throw new Exception("Remove LB Entry failed: " + resp.getBody());
                }
                return true;
            } catch (Exception se) {                
                LOG.WARN(this, se, "Failure deleting LB entry" + se.getMessage());
            }
        throw new Exception("LB delete failed after retrying: " + query);  
    }
    
    public boolean removeLBEntriesByIP(final String ip) throws Exception {
        try {
        	EntityResult r = StateServer.getInstance().getLbmsInfoByIp(ip, StateServer.SOURCE.DEFAULT);
        	if(r!=null && r.getResult()!=null && r.getResult().size()>0) {
        		Entity e = r.getResult().get(0);
        		String lbInfo = e.get("networkAddress!LBMember");
				JsonArray lbMemberList = new JsonParser().parse(lbInfo.replace("[\"", "[").replaceAll("\", \"", ",").replace("\"]", "]")).getAsJsonArray();
				String lbName = null;
				for(int i=0;i<lbMemberList.size();i++){
					try {
						JsonObject lbMember = lbMemberList.get(i).getAsJsonObject();
						JsonArray lbMemberOfList = lbMember.get("lbMember!LBMemberOf").getAsJsonArray();
						for(int j=0;j<lbMemberOfList.size();j++){
							JsonObject lbMemberOf = lbMemberOfList.get(j).getAsJsonObject();
							String serviceName = lbMemberOf.get("label").getAsString();
							JsonArray lbPoolList = lbMemberOf.get("services!LBPool").getAsJsonArray();
							for(int k=0;k<lbPoolList.size();k++){
								JsonObject lbPool = lbPoolList.get(k).getAsJsonObject();
								String poolName = lbPool.get("label").getAsString();
								JsonObject lbService = lbPool.get("lbService").getAsJsonObject();
								lbName = lbService.get("alias").getAsString();
								if(StringUtils.isNotBlank(lbName) && StringUtils.isNotBlank(poolName) && StringUtils.isNotBlank(serviceName)) {
									String query = m_serviceLocation + "/loadbalancers/" +
								            URLEncoder.encode(lbName, "UTF-8")  + "/pools/" +
								            URLEncoder.encode(poolName, "UTF-8")  + "/services/" + serviceName;
									
									NetworkResponse resp = NetworkUtil.call(new URL(query), null, NetworkUtil.OpType.DELETE, 
					                        null, null, m_iaftoken, m_keystoneToken, m_tfToken, null, NetworkUtil.DATA_TIMEOUT);
					                if (resp == null || (resp.getStatusCode() != HttpStatus.SC_OK && resp.getStatusCode() != HttpStatus.SC_ACCEPTED &&
					                        resp.getStatusCode() != HttpStatus.SC_NO_CONTENT && resp.getStatusCode() != HttpStatus.SC_NOT_FOUND)) {
					                    return false;
					                }
								}
							}
						}
					}catch(Exception ex) {
						LOG.ERROR(this, ex, "Failure deleting LB entry for" + ip+">>>"+ex.getMessage());
						return false;
					}
				}
				
				if(StringUtils.isNotBlank(lbName)) {
					String query = m_serviceLocation + "/loadbalancers/" +
				            URLEncoder.encode(lbName, "UTF-8")  + "/servers/" + ip;
					NetworkResponse resp = NetworkUtil.call(new URL(query), null, NetworkUtil.OpType.DELETE, 
	                        null, null, m_iaftoken, m_keystoneToken, m_tfToken, null, NetworkUtil.DATA_TIMEOUT);
	                if (resp == null || (resp.getStatusCode() != HttpStatus.SC_OK && resp.getStatusCode() != HttpStatus.SC_ACCEPTED &&
	                        resp.getStatusCode() != HttpStatus.SC_NO_CONTENT && resp.getStatusCode() != HttpStatus.SC_NOT_FOUND)) {
	                    return false;
	                }
				}
        	}
        	
        } catch (Exception e) {   
			LOG.ERROR(this, e, "Failure deleting LB entry for" + ip+">>>"+e.getMessage());
			return false;
        }
        return true;
    }
}
