package com.ebay.cloud.reparo.bm.management.tess;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;

import org.apache.commons.lang.StringUtils;
import org.codehaus.jettison.json.JSONArray;
import org.codehaus.jettison.json.JSONObject;

import com.ebay.cloud.reparo.bm.management.DefaultPerfromRequest;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.util.LOG;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.jersey.api.client.Client;
import com.sun.jersey.api.client.ClientResponse;
import com.sun.jersey.api.client.config.ClientConfig;
import com.sun.jersey.api.client.config.DefaultClientConfig;
import com.sun.jersey.client.urlconnection.HttpURLConnectionFactory;
import com.sun.jersey.client.urlconnection.URLConnectionClientHandler;

public class ExpiringTMEndpointCache {
	
	private static Map<String, String> endpointCache = new HashMap<String, String>();
	private static Map<String, ArrayList<String>> namespaceCache = new HashMap<String, ArrayList<String>>();
	private static long lastUpdate = 0;
	private static boolean lastUpateSucceeded = true;
	private static boolean inSyncProgress = false;

	static{
		endpointCache.put("lvs02", PaasContext.getProperty("tess.global.lvs02.endpoint", "https://api.master-lvs02.svc.22.tess.io"));		
		endpointCache.put("phx02", PaasContext.getProperty("tess.global.phx02.endpoint", "https://api.master-phx02.svc.21.tess.io"));
		endpointCache.put("rno01", PaasContext.getProperty("tess.global.rno01.endpoint", "https://api.master-rno.svc.22.tess.io"));
		endpointCache.put("slc07", PaasContext.getProperty("tess.global.slc07.endpoint", "https://api.master-slc07.svc.23.tess.io"));
	}
	
	synchronized private static boolean setSyncInprogress() {
		if(!inSyncProgress) {
			inSyncProgress = true;
			return true;
		}
		return false;
	}
	
	public static Map<String, String> getEPCache() {
		try {
			if((lastUpdate==0 || lastUpateSucceeded==false)){
				updateEPCache();
			}
			if (endpointCache!=null && endpointCache.size()>0) {
				return endpointCache;
			}
		}catch(Exception e) {
			LOG.ERROR(e, "get endpointCache error>>>"+e.getMessage());
		}
		return new HashMap<String, String>();
	}
	
	public static List<String> getAZs(){
		try {
			if((lastUpdate==0 || lastUpateSucceeded==false)){
				updateEPCache();
			}
			if (endpointCache!=null && endpointCache.size()>0) {
				List<String> azList = new ArrayList<String>();
				for (String az: endpointCache.keySet()) {
					if(StringUtils.startsWith(az, "lvs") || StringUtils.startsWith(az, "slc") || StringUtils.startsWith(az, "rno") || StringUtils.contains(az, "preprod") || StringUtils.contains(az, "soak")) {
						azList.add(az);
					}
				}
				return azList;
			}
		}catch(Exception e) {
			LOG.ERROR(e, "getAZs error>>>"+e.getMessage());
		}
		return null;
	}
	
	public static List<String> getNameSpacesByAz(String az){
		try {
			if((lastUpdate==0 || lastUpateSucceeded==false) && setSyncInprogress()){
				updateCache();
			}
			
			if (namespaceCache!=null && namespaceCache.size()>0) {
				List<String> nsList = new ArrayList<String>();
				List<String> allList = namespaceCache.get(endpointCache.get(az));
				if(allList!=null) {
					for (String ns: allList) {
						if(ns.matches("^tess\\d+")) {
							nsList.add(ns);
						}
					}
				}
				return nsList;
			}
		}catch(Exception e) {
			LOG.ERROR(e, "getNameSpacesByAz error>>>"+e.getMessage());
		}
		
		return null;
	}
	
	
	public static JsonArray getComputeNodes(String az, String ns, String label){
		Client client = null;
		String url = null;
		try {
			if((lastUpdate==0 || lastUpateSucceeded==false) && setSyncInprogress()){
				updateCache();
			}
			for(int i=0; i<600; i++){
				if(!inSyncProgress){
					break;
				}else if(namespaceCache!=null && namespaceCache.size()>0){
					break;
				}
				Thread.sleep(1000);
			}
			String ep = endpointCache.get(az);
			if (ep!=null && namespaceCache.get(endpointCache.get(az))!=null && namespaceCache.get(endpointCache.get(az)).contains(ns)) {
				ClientConfig config = new DefaultClientConfig();
				client = Client.create(config);
				if (PaasContext.isDev()){
					client = new Client(new URLConnectionClientHandler(
					        new HttpURLConnectionFactory() {
					    Proxy p = new Proxy(Proxy.Type.HTTP,new InetSocketAddress("127.0.0.1", 8118));
					    @Override
					    public HttpURLConnection getHttpURLConnection(URL url)
					            throws IOException {
					        return (HttpURLConnection) url.openConnection(p);
					    }
					}), config);
				}
				String token = DefaultPerfromRequest.getTrustFabricToken();
				//String token = AuthManager.getInstance().getProdAuthToken();
				try {
					url = ep + "/apis/compute.tess.io/v1alpha1/namespaces/" + ns
		                    + "/computenodes/";
					if(StringUtils.isNotBlank(label)) {
						url = ep + "/apis/compute.tess.io/v1alpha1/namespaces/" + ns
			                    + "/computenodes?labelSelector="+URLEncoder.encode(label, "UTF-8");
					}
				    ClientResponse response = client
				            .resource(url)
				            .accept("application/json").type("application/json")
					        .header("X-EBAY-TF-AUTHORIZATION", "Bearer " + token).get(ClientResponse.class);						            
					        //.header("Authorization", "Bearer " + token).get(ClientResponse.class);
				    if ((response.getStatus() == 201 || response.getStatus() == 200)) {
				    	String resp = response.getEntity(String.class);
				    					    			    	
				    	JsonObject o = new JsonParser().parse(resp).getAsJsonObject();
				    	JsonArray r = o.getAsJsonArray("items");
				    	
				    	//JSONObject o = new JSONObject(resp);
				    	//JSONArray r = o.getJSONArray("items");
				    	LOG.INFO(ExpiringTMEndpointCache.class,"Success in getComputeNodes for az "+az+", ns "+ns+">>"+r.size()+">>>"+url);
				    	return r;
				    }else {
				    	LOG.INFO(ExpiringTMEndpointCache.class,"Encountered error in getComputeNodes for az "+az+", ns "+ns+">>"+response.getEntity(String.class)+">>>"+url);
				    }
				} catch (Exception e) {
				    LOG.ERROR(e,"Encountered error in getComputeNodes for az "+az+", ns "+ns+">>"+e.getMessage()+">>>"+url);				    
				    Thread.sleep(5000);
				    try {
						ClientResponse response = client
					            .resource(url)
					            .accept("application/json").type("application/json")
					            //.header("Authorization", "Bearer " + token).get(ClientResponse.class);
					            .header("X-EBAY-TF-AUTHORIZATION", "Bearer " + token).get(ClientResponse.class);
					    if ((response.getStatus() == 201 || response.getStatus() == 200)) {
					    	String resp = response.getEntity(String.class);
					    	
					    	JsonObject o = new JsonParser().parse(resp).getAsJsonObject();
					    	JsonArray r = o.getAsJsonArray("items");
					    	
					    	//JSONObject o = new JSONObject(resp);
					    	//JSONArray r = o.getJSONArray("items");
					    	LOG.INFO(ExpiringTMEndpointCache.class,"Success in getComputeNodes for az "+az+", ns "+ns+">>"+r.size()+">>>"+url);
					    	return r;
					    }else {
					    	LOG.INFO(ExpiringTMEndpointCache.class,"Encountered error2 in getComputeNodes for az "+az+", ns "+ns+">>"+response.getEntity(String.class)+">>>"+url);
					    }
					} catch (Exception e2) {
					    LOG.ERROR(e2,"Encountered error2 in getComputeNodes for az "+az+", ns "+ns+">>"+e2.getMessage()+">>>"+url);
					    Thread.sleep(5000);
					    try {
							ClientResponse response = client
						            .resource(url)
						            .accept("application/json").type("application/json")
						            .header("X-EBAY-TF-AUTHORIZATION", "Bearer " + token).get(ClientResponse.class);
						            //.header("Authorization", "Bearer " + token).get(ClientResponse.class);
						    if ((response.getStatus() == 201 || response.getStatus() == 200)) {
						    	String resp = response.getEntity(String.class);
						    	
						    	JsonObject o = new JsonParser().parse(resp).getAsJsonObject();
						    	JsonArray r = o.getAsJsonArray("items");
						    	
						    	//JSONObject o = new JSONObject(resp);
						    	//JSONArray r = o.getJSONArray("items");
						    	LOG.INFO(ExpiringTMEndpointCache.class,"Success in getComputeNodes for az "+az+", ns "+ns+">>"+r.size()+">>>"+url);
						    	return r;
						    }else {
						    	LOG.INFO(ExpiringTMEndpointCache.class,"Encountered error3 in getComputeNodes for az "+az+", ns "+ns+">>"+response.getEntity(String.class)+">>>"+url);
						    }
						} catch (Exception e3) {
						    LOG.ERROR(e3,"Encountered error3 in getComputeNodes for az "+az+", ns "+ns+">>"+e3.getMessage()+">>>"+url);
						}
					}
				}
			}
		}catch(Exception e) {
			LOG.ERROR(e,"Encountered error0 in getComputeNodes for az "+az+", ns "+ns+">>"+e.getMessage()+">>>"+url);
		}
		finally {
			if(client!=null) {
				client.destroy();
			}
		}
		
		return null;
	}
	
	
	public static String getDefaultEndpointByAZ(String az){
		try{
			try {
				if((lastUpdate==0 || lastUpateSucceeded==false)){
					updateEPCache();
				}
			}catch(Exception ignore) {}
			if(endpointCache!=null && endpointCache.size()>0) {
				try {
					String ep = endpointCache.get(az.toLowerCase());
					if(StringUtils.isNotBlank(ep)) {
						return ep + "/apis/fleet.crd.tess.io/v1alpha1/namespaces/default";
					}
				}catch(Exception ignore) {}
			}
		}catch(Exception e){
			LOG.ERROR(e,"Encountered error in getDefaultEndpointByAZ for az "+az+". "+e.getMessage());
		}
		return null;
	}
	
	public static String getEndpoint(String assetId, String target){
		Client client = null;
		try{
			ClientConfig config = new DefaultClientConfig();
			client = Client.create(config);
			/*if (PaasContext.isDev()){
				client = new Client(new URLConnectionClientHandler(
				        new HttpURLConnectionFactory() {
				    Proxy p = new Proxy(Proxy.Type.HTTP,new InetSocketAddress("127.0.0.1", 8118));
				    @Override
				    public HttpURLConnection getHttpURLConnection(URL url)
				            throws IOException {
				        return (HttpURLConnection) url.openConnection(p);
				    }
				}), config);
			}*/
			try {
				if((lastUpdate==0 || lastUpateSucceeded==false)){
					updateEPCache();
					if(setSyncInprogress()) {
						new Thread(new Runnable() {
							@Override
							public void run() {
								updateCache();
							}
						}).start();
					}
				}
			}catch(Exception ignore) {}
			if(StringUtils.isNotBlank(target) && endpointCache!=null && endpointCache.size()>0) {
				try {
					TessComputeNode r = TessClusterInfoDBAccess.getClusterByAssetAndFqdn(assetId.toLowerCase(), target);
					if(r!=null && StringUtils.isNotBlank(r.getAz()) && StringUtils.isNotBlank(r.getCluster())) {
						String ns = "tess"+r.getCluster();
						String ep = endpointCache.get(r.getAz().toLowerCase());
						return ep + "/apis/compute.tess.io/v1alpha1/namespaces/" + ns;
					}						
				}catch(Exception ignore) {}
			}
			
			if((System.currentTimeMillis() - lastUpdate > 4 * 3600 * 1000) && setSyncInprogress()){
				new Thread(new Runnable() {
					@Override
					public void run() {
						updateCache();
					}
				}).start();
				//updateCache();
			}
			if(assetId!=null && assetId.indexOf("tess-reparo-")>-1){
				assetId=assetId.replace("tess-reparo-", "");
			}
			assetId = assetId.toUpperCase();
			String rackId = StateServer.getInstance().getRack(assetId, SOURCE.DEFAULT);
			String availabilityZone = StateServerUtil.extractAvailabilityZone(rackId.trim());
			String dataCenter = null;
			if(availabilityZone.indexOf(":")>-1){
				dataCenter = availabilityZone.substring(0,availabilityZone.indexOf(":"));
				availabilityZone = availabilityZone.substring(availabilityZone.indexOf(":")+1);
			}
			
			if(endpointCache.size()>0){
				ArrayList<String> epList = new ArrayList<String>(); 
				String endpoint = endpointCache.get(availabilityZone.toLowerCase());
				if(dataCenter!=null){
					for(String key:endpointCache.keySet()){
						if(key.toLowerCase().indexOf(dataCenter.toLowerCase())>-1){
							endpoint = endpointCache.get(key);
							epList.add(endpoint);
						}
					}
				}
				//CLCM-5104 add 2 endpoints to try anyway for tess testing env as discovery service not able to return them now by region.
				epList.add("https://apiserver.tm-soak.svc.11.tess.io");
				epList.add("https://apiserver.tm-preprod.svc.11.tess.io");
				epList.add("https://apiserver.tm-soak.svc.19.tess.io");
				epList.add("https://apiserver.tm-preprod.svc.19.tess.io");
				
				
				LOG.INFO(ExpiringTMEndpointCache.class, "tess endpoints are>>>"+epList.toString());
				
				
				
				if(StringUtils.isNotBlank(target)){
					for(int i=0; i<600; i++){
						if(!inSyncProgress){
							break;
						}else if(namespaceCache!=null && namespaceCache.size()>0){
							break;
						}
						Thread.sleep(1000);
					}
					
					for(int i=0; i<epList.size(); i++){
						String ep = epList.get(i);
						if(namespaceCache==null || namespaceCache.size()==0 ||namespaceCache.get(ep)==null || namespaceCache.get(ep).size()==0 ){
							LOG.INFO(ExpiringTMEndpointCache.class, ep+" namespaces is empty to query for "+assetId+">>>"+ep);	
							continue;
						}
						LOG.INFO(ExpiringTMEndpointCache.class, ep+" namespaces are>>>"+namespaceCache.get(ep).toString());
						for(int j=0; j<namespaceCache.get(ep).size();j++){
							String ns = namespaceCache.get(ep).get(j);
							//return ep + "/apis/compute.tess.io/v1alpha1/namespaces/" + ns;
							
							
							String token = DefaultPerfromRequest.getTrustFabricToken();
							//String token = AuthManager.getInstance().getProdAuthToken();
							try {
							    ClientResponse response = client
							            .resource(ep + "/apis/compute.tess.io/v1alpha1/namespaces/" + ns
							                    + "/computenodes/" + target.toLowerCase())
							            .accept("application/json").type("application/json")
							            .header("X-EBAY-TF-AUTHORIZATION", "Bearer " + token).get(ClientResponse.class);
							            //.header("Authorization", "Bearer " + token).get(ClientResponse.class);
							    if ((response.getStatus() == 201 || response.getStatus() == 200)) {
									LOG.INFO(ExpiringTMEndpointCache.class, "matched tess endpoint for "+assetId+">>>" + ep
											+ "/apis/compute.tess.io/v1alpha1/namespaces/" + ns+ "/computenodes/" + target.toLowerCase());
							        return ep + "/apis/compute.tess.io/v1alpha1/namespaces/" + ns;
							    }
							} catch (Exception e) {
							    LOG.ERROR(e,"Encountered error in getting tm endpoint " + ep + " for asset "+assetId+". "+e.getMessage());
							}
						}
					}
				}else{
					for(int i=0; i<epList.size(); i++){
						String ep = epList.get(i);
						//return ep;
						
						String token = DefaultPerfromRequest.getTrustFabricToken();
						//String token = AuthManager.getInstance().getProdAuthToken();
						try {
						    ClientResponse response = client.resource(ep+"/apis/infra.tess.io/v1alpha1/namespaces/default/computeassets/"+assetId.toLowerCase()).accept("application/json").type("application/json").header("X-EBAY-TF-AUTHORIZATION", "Bearer "+token).get(ClientResponse.class);
						    //ClientResponse response = client.resource(ep+"/apis/infra.tess.io/v1alpha1/namespaces/default/computeassets/"+assetId.toLowerCase()).accept("application/json").type("application/json").header("Authorization", "Bearer "+token).get(ClientResponse.class);
						    if ((response.getStatus() == 201 || response.getStatus() == 200)) {
						    	String r = response.getEntity(String.class);
						    	 if(StringUtils.containsIgnoreCase(r, "\"managedBy\":\"tess\"")){
							        LOG.INFO(ExpiringTMEndpointCache.class,
							                "matched tess endpoint is >>>" + ep
							                + "/apis/infra.tess.io/v1alpha1/namespaces/default/computeassets/"
							                + assetId.toLowerCase());
							        return ep;
						    	 }
						    }
						} catch (Exception e) {
                            LOG.ERROR(e,"Encountered error in getting tm endpoint " + ep + " for asset "+assetId+". "+e.getMessage());
                        }
					}
					
				}
				
				LOG.INFO(ExpiringTMEndpointCache.class, "no matched tess endpoint found for "+assetId);

				return null;
			}
			
		}catch(Exception e){
			LOG.ERROR(e,"Encountered error in getting tm endpoint for asset "+assetId+". "+e.getMessage());
		}finally {
			if(client!=null) {
				client.destroy();
			}
		}
		return null;
	}
	
	
	private static boolean updateEPCache(){
		
		boolean result = false;
		Client client = null;
		try{
			ClientConfig config = new DefaultClientConfig();
			client = Client.create(config);
			if (PaasContext.isDev()){
				client = new Client(new URLConnectionClientHandler(
				        new HttpURLConnectionFactory() {
				    Proxy p = new Proxy(Proxy.Type.HTTP,new InetSocketAddress("127.0.0.1", 8118));
				    @Override
				    public HttpURLConnection getHttpURLConnection(URL url)
				            throws IOException {
				        return (HttpURLConnection) url.openConnection(p);
				    }
				}), config);
			}
			String gdEndpoint = PaasContext.getProperty("tess.global.discovery.endpoint", "https://10.180.227.183/apis/infra.tess.io/v1alpha1/namespaces/default/availabilityzones");
			String token = DefaultPerfromRequest.getTrustFabricToken();
			//String token = AuthManager.getInstance().getProdAuthToken();
			ClientResponse response = null;
			response = client.resource(gdEndpoint).accept("application/json").type("application/json").header("X-EBAY-TF-AUTHORIZATION", "Bearer "+token).get(ClientResponse.class);
			//response = client.resource(gdEndpoint).accept("application/json").type("application/json").header("Authorization", "Bearer "+token).get(ClientResponse.class);
			String resp = response.getEntity(String.class);
			JSONObject o = new JSONObject(resp);
			Map<String,String> azEpMap = new HashMap<String,String>();			
			if ((response.getStatus() == 201 || response.getStatus() == 200)) {
				LOG.INFO(ExpiringTMEndpointCache.class, "tess master discovery api result success");
				JSONObject item = null;
				JSONArray list = o.getJSONArray("items");
				if(list.length()>0){		
					LOG.INFO(ExpiringTMEndpointCache.class, "tess master discovery api result size>>>"+list.length());
					for (int i=0; i<list.length(); i++){
						try{
							item = (JSONObject)((JSONObject)list.get(i)).get("metadata");
							JSONObject annotations = (JSONObject)item.get("annotations");
							String ep = (String)annotations.get("infra.tess.io/tm_endpoint");
							if(StringUtils.isNotBlank(ep)){
								String az = (String)item.get("name"); 
								if(StringUtils.isNotBlank(az)){
									azEpMap.put(az.toLowerCase(), ep);
									LOG.INFO(ExpiringTMEndpointCache.class, "tess master discovery api result itme>>>"+i+">>>"+az+">>>"+ep);
									result = true;																		
								}
							}
						}
						catch(Exception e){
							continue;
						}
					}
				}
			}
			if(result){
				endpointCache.clear();
				endpointCache=azEpMap;				
			}
		}catch(Exception e){
			LOG.ERROR(e,"Encountered error in parsing tess master discovery api result "+e.getMessage());
		}finally {
			if(client!=null) {
				client.destroy();
			}
		}
		
		return result;
	}
	
	public static boolean updateCache(){
		inSyncProgress = true;
		boolean result = false;
		Client client = null;
		try{
			ClientConfig config = new DefaultClientConfig();
			client = Client.create(config);
			if (PaasContext.isDev()){
				client = new Client(new URLConnectionClientHandler(
				        new HttpURLConnectionFactory() {
				    Proxy p = new Proxy(Proxy.Type.HTTP,new InetSocketAddress("127.0.0.1", 8118));
				    @Override
				    public HttpURLConnection getHttpURLConnection(URL url)
				            throws IOException {
				        return (HttpURLConnection) url.openConnection(p);
				    }
				}), config);
			}
			String gdEndpoint = PaasContext.getProperty("tess.global.discovery.endpoint", "https://10.180.227.183/apis/infra.tess.io/v1alpha1/namespaces/default/availabilityzones");
			String token = DefaultPerfromRequest.getTrustFabricToken();
			//String token = AuthManager.getInstance().getProdAuthToken();
			ClientResponse response = null;
			response = client.resource(gdEndpoint).accept("application/json").type("application/json").header("X-EBAY-TF-AUTHORIZATION", "Bearer "+token).get(ClientResponse.class);
			//response = client.resource(gdEndpoint).accept("application/json").type("application/json").header("Authorization", "Bearer "+token).get(ClientResponse.class);
			String resp = response.getEntity(String.class);
			JSONObject o = new JSONObject(resp);
			final Map<String,String> azEpMap = new ConcurrentHashMap<String,String>();
			final Map<String, ArrayList<String>> nsMap = new ConcurrentHashMap<String, ArrayList<String>>();
			if ((response.getStatus() == 201 || response.getStatus() == 200)) {				
				JSONObject item = null;
				JSONArray list = o.getJSONArray("items");
				LOG.INFO(ExpiringTMEndpointCache.class, "GetTessAZs size>>>"+list.length());
				if(list.length()>0){	
					ExecutorService executor = PaasContext.newFixedThreadPool(100, 90000);
					for (int i=0; i<list.length(); i++){
						try{
							item = (JSONObject)((JSONObject)list.get(i)).get("metadata");
							executor.submit(new GetTessNameSpaces(item, azEpMap, nsMap));
						}
						catch(Exception e){
							continue;
						}
					}
					executor.shutdown();
					executor.awaitTermination(1, TimeUnit.HOURS);
				}
			}
			if(azEpMap.size()>0){
				endpointCache.clear();
				endpointCache=azEpMap;
				namespaceCache = nsMap;
				result = true;
			}
		}catch(Exception e){
			LOG.ERROR(e,"Encountered error in parsing tess master discovery api result for az>>>"+e.getMessage());
		}finally {
			if(client!=null) {
				client.destroy();
			}
		}
		
		lastUpdate = System.currentTimeMillis();
		lastUpateSucceeded = result;
		inSyncProgress = false;
		return result;
	}
	
	
	public static class GetTessNameSpaces implements Runnable {
		private final JSONObject item;
		private final Map<String,String> azEpMap;
		private final Map<String, ArrayList<String>> nsMap;

		public GetTessNameSpaces(JSONObject item, Map<String,String> azEpMap, Map<String, ArrayList<String>> nsMap) {
			this.item = item;
			this.azEpMap = azEpMap;
			this.nsMap = nsMap;
		}

		@Override
		public void run() {
			Client client = null;
			try {
				ClientConfig config = new DefaultClientConfig();
				client = Client.create(config);
				if (PaasContext.isDev()){
					client = new Client(new URLConnectionClientHandler(
					        new HttpURLConnectionFactory() {
					    Proxy p = new Proxy(Proxy.Type.HTTP,new InetSocketAddress("127.0.0.1", 8118));
					    @Override
					    public HttpURLConnection getHttpURLConnection(URL url)
					            throws IOException {
					        return (HttpURLConnection) url.openConnection(p);
					    }
					}), config);
				}
				String token = DefaultPerfromRequest.getTrustFabricToken();
				//String token = AuthManager.getInstance().getProdAuthToken();
				JSONObject annotations = (JSONObject)item.get("annotations");
				String ep = (String)annotations.get("infra.tess.io/tm_endpoint");
				LOG.INFO(GetTessNameSpaces.class, "GetTessNameSpaces ep is>>>"+ep);
				if(StringUtils.isNotBlank(ep)){
					String az = (String)item.get("name"); 
					LOG.INFO(GetTessNameSpaces.class, "GetTessNameSpaces az is>>>"+az);
					if(StringUtils.isNotBlank(az)){
						azEpMap.put(az.toLowerCase(), ep);
						ArrayList<String> nsList = new ArrayList<String>();
						try{
							String gdEndpoint = ep+"/api/v1/namespaces";									
							ClientResponse response = client.resource(gdEndpoint).accept("application/json").type("application/json").header("X-EBAY-TF-AUTHORIZATION", "Bearer "+token).get(ClientResponse.class);
							//ClientResponse response = client.resource(gdEndpoint).accept("application/json").type("application/json").header("Authorization", "Bearer "+token).get(ClientResponse.class);
							String resp = response.getEntity(String.class);
							JSONObject o = new JSONObject(resp);
							LOG.INFO(GetTessNameSpaces.class, "GetTessNameSpaces ep resp>>>"+ep+">>>"+response.getStatus());
							if ((response.getStatus() == 201 || response.getStatus() == 200)) {	
								JSONObject item = null;
								JSONArray list = o.getJSONArray("items");
								
								if(list.length()>0){
									for (int j=0; j<list.length(); j++){
										try{
											item = (JSONObject)((JSONObject)list.get(j)).get("metadata");
											String name  = (String)item.get("name");
											LOG.INFO(GetTessNameSpaces.class, "GetTessNameSpaces ns>>>"+ep+">>>"+name);
											if(StringUtils.isNotBlank(name)){
												nsList.add(name);
											}
										}catch(Exception e){
											continue;
										}
									}
								}
							}
						}catch(Exception e){
							LOG.ERROR(e,"Encountered error in parsing tess master discovery api result for ns"+e.getMessage());
						}
						if(nsList.size()==0){
							nsList.add("default");
						}
						nsMap.put(ep, nsList);
					}
				}
				

			} catch (Exception e) {
				LOG.ERROR(this, "tess.computenode.refresh error for ns>>>"+e.getMessage());
			} finally {
				if(client!=null) {
					client.destroy();
				}
			}
		}

	}
    
    

}
