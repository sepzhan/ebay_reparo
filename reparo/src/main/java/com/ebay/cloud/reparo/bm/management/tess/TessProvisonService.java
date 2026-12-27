package com.ebay.cloud.reparo.bm.management.tess;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.ebay.cloud.reparo.cache.CacheManager;
import com.ebay.cloud.reparo.ipmi.LOMStatus;
import com.ebay.cloud.reparo.util.NetworkUtil;
import org.apache.commons.lang3.StringUtils;
import org.apache.http.HttpResponse;
import org.apache.http.client.methods.HttpGet;
import org.apache.http.util.EntityUtils;
import org.codehaus.jettison.json.JSONArray;
import org.codehaus.jettison.json.JSONObject;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.bm.management.DefaultPerfromRequest;
import com.ebay.cloud.reparo.bm.management.PerformRequest;
import com.ebay.cloud.reparo.bm.management.PerformResponse;
import com.ebay.cloud.reparo.bm.management.ProvisionService;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;
import com.sun.jersey.api.client.Client;
import com.sun.jersey.api.client.ClientResponse;
import com.sun.jersey.api.client.config.ClientConfig;
import com.sun.jersey.api.client.config.DefaultClientConfig;
import com.sun.jersey.api.client.filter.LoggingFilter;
import scala.actors.threadpool.Arrays;

public class TessProvisonService implements ProvisionService{

	@Override
	public void createServer(PerformRequest request,PerformResponse response) {
		TessCreateServerRequest tessCreateServerRequest = new TessCreateServerRequest(request);
		response = tessCreateServerRequest.perform(response);
	}

	@Override
	public void deleteServer(PerformRequest request,PerformResponse response) {
		TessDeleteServerRequest tessDeleteServerRequest = new TessDeleteServerRequest(request);
		tessDeleteServerRequest.perform(response);
	}

	@Override
	public void rebootServer(PerformRequest request,PerformResponse response) {
		
	}

	@Override
	public void shrinkPool(PerformRequest request,PerformResponse response) {
		
	}

	@Override
	public void reimageServer(PerformRequest request, PerformResponse response) {
	
	}

	@Override
	public void serverStatus(PerformRequest request, PerformResponse response) {
		TessServerStatusRequest tessServerStatusRequest = new TessServerStatusRequest(request);
		tessServerStatusRequest.perform(response);
	}
	
	public static String getShortFQDN(String assetId) {
		String sfqdn = getNodeServerFQDN(assetId);
		if(sfqdn!=null && sfqdn.indexOf(".")>0){
			sfqdn=sfqdn.substring(0, sfqdn.indexOf("."));
			String[] arr = sfqdn.split("-");
			if(arr!=null && arr.length>3 && arr[arr.length-1].toLowerCase().startsWith("tess")){
				sfqdn=sfqdn.substring(0,sfqdn.lastIndexOf("-"));
			}
		}
		return sfqdn;
	}

	private static String getNodeServerFQDN(String assetId) {
		String fqdn = null;
		try{
			EntityResult noderesult = StateServer.getInstance().nodeServerLogicalOnAsset(assetId, StateServer.SOURCE.DEFAULT);
			Entity nodeServer = noderesult.getFirst();
			if (nodeServer != null) {
				fqdn = nodeServer.get(StateConstants.FQDN);
			}
		}catch(Exception ignore){}
		return fqdn;
	}

	private static boolean isTess908(String assetId, String target) {
		String fqdn = getNodeServerFQDN(assetId);
		if (StringUtils.isNotBlank(fqdn)) {
			return StringUtils.endsWithIgnoreCase(StringUtils.substringBefore(fqdn, "."), "-tess908");
		}
		return StringUtils.containsIgnoreCase(target, "908");
	}
	
	public static String getMaintenanceEndpoint(String az, String objectName){
		String endpoint = ExpiringTMEndpointCache.getDefaultEndpointByAZ(az);
		if(endpoint!=null){			
			if(StringUtils.isNotBlank(objectName)){
				endpoint += ("/maintenances/"+objectName);
			}else{
				endpoint += "/maintenances";
			}
		}
		return endpoint;
	}
	
	public static String getEndpoint(String assetId, String target, PerformRequest request){
		String endpoint = null;
		if(PaasContext.isDev()) {
			if(isTess908(assetId, target)) {
				endpoint = "https://tessmaster.sddz.tess.io/apis/compute.tess.io/v1alpha1/namespaces/tess908";
			}else {
				endpoint = "https://tessmaster.sddz.tess.io/apis/compute.tess.io/v1alpha1/namespaces/tess991";
			}
		}else {
			endpoint = ExpiringTMEndpointCache.getEndpoint(assetId, target);
		}
		if(endpoint!=null){			
			if(request instanceof TessServerStatusRequest){
				endpoint += ("/computenodes/"+target.toLowerCase());
			}else if(request instanceof TessCreateServerRequest){
				endpoint += "/apis/compute.tess.io/v1alpha1/namespaces/default/computenodes";
			}else if(request instanceof TessDeleteServerRequest){
				endpoint += ("/computenodes/"+target.toLowerCase());
			}else if (request instanceof TessReimageServerRequest || request instanceof TessRebootServerRequest){
				endpoint += ("/computenodes/"+target.toLowerCase());
			}else if (request instanceof TessSetStateRequest){
				endpoint += ("/apis/infra.tess.io/v1alpha1/namespaces/default/computeassets/"+assetId.toLowerCase());
			}else if (request instanceof TessSetMaintenanceWindowRequest || request instanceof TessPowerOffRequest 
					|| request instanceof TessShutdownPodsRequest || request instanceof TessStartPodsRequest){
				if(StringUtils.containsIgnoreCase(endpoint, "namespaces")) {
					endpoint += ("/computenodes/"+target.toLowerCase());
				}else {
					endpoint += ("/apis/infra.tess.io/v1alpha1/namespaces/default/computeassets/"+assetId.toLowerCase());
				}
			}else if (request instanceof TessSetCordonRequest){
				endpoint += ("/computenodes/"+target.toLowerCase());
			}else if (request instanceof TessSetDrainRequest){
				endpoint += ("/computenodes/"+target.toLowerCase());
			}else if (request instanceof TessGetMetadataRequest){
				if(StringUtils.isNotBlank(target)){
					endpoint += ("/computenodes/"+target.toLowerCase());
				}else{
					endpoint += ("/apis/infra.tess.io/v1alpha1/namespaces/default/computeassets/"+assetId.toLowerCase());
				}
			}
		}
		return endpoint;
	}
	
	public static List<String> getPortEPList(){
		List<String> result = (List<String>) CacheManager.getInstance().get("tess.port.eplist");
		if(result!=null){
			return result;
		}
		String[] pClusters = {"103", "107", "111", "112", "115", "128", "142", "147", "150", "151", "152", "153", "154", "155", "156", "157",
				"158", "159", "160", "161", "231", "241", "258", "261", "271", "281", "61", "62", "64", "65",
				"66", "67", "68", "73", "74", "803", "804", "805", "833", "834", "835", "87", "88", "99"};
		result = Arrays.asList(pClusters);
		try {
			ClientConfig config = new DefaultClientConfig();
			Client client = Client.create(config);
			String gdEndpoint = PaasContext.getProperty("tess.global.discovery.endpoint.clusters", "https://tessmasterglobal.vip.ebay.com/apis/k8s.tess.io/v1alpha1/namespaces/default/k8sclusters?limit=1000");
			String token = DefaultPerfromRequest.getTrustFabricToken();
			//String token = AuthManager.getInstance().getProdAuthToken();
			ClientResponse response = null;
			response = client.resource(gdEndpoint).accept("application/json").type("application/json").header("X-EBAY-TF-AUTHORIZATION", "Bearer " + token).get(ClientResponse.class);
			//response = client.resource(gdEndpoint).accept("application/json").type("application/json").header("Authorization", "Bearer " + token).get(ClientResponse.class);
			String resp = response.getEntity(String.class);
			JSONObject o = new JSONObject(resp);
			
			if ((response.getStatus() == 201 || response.getStatus() == 200)) {
				result = new ArrayList<String>();
				JSONObject item = null;
				JSONArray list = o.getJSONArray("items");
				if (list.length() > 0) {
					for (int i = 0; i < list.length(); i++) {
						try {
							item = (JSONObject) ((JSONObject) list.get(i)).get("metadata");
							if(((JSONObject) list.get(i)).get("status").toString().contains("6443")) {
								String name = item.getString("name");
								result.add(name);
							}
						} catch (Exception e) {
							continue;
						}
					}
				}
				if(result.size()>0){
					CacheManager.getInstance().set("tess.port.eplist", result, 24*3600);
				}
			}
			
		}catch(Exception ignore){}
		return result;
	}

	
}
