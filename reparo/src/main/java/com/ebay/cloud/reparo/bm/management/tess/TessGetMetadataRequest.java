package com.ebay.cloud.reparo.bm.management.tess;

import java.util.Date;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.apache.commons.lang.StringUtils;
import org.apache.http.HttpResponse;
import org.apache.http.client.methods.HttpGet;
import org.apache.http.util.EntityUtils;

import com.ebay.cloud.reparo.auth.AuthManager;
import com.ebay.cloud.reparo.bm.management.DefaultPerfromRequest;
import com.ebay.cloud.reparo.bm.management.DefaultPerfromResponse;
import com.ebay.cloud.reparo.bm.management.PerformResponse;
import com.ebay.cloud.reparo.bm.management.ProvisionType;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.util.CustomHttpClient;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

public class TessGetMetadataRequest extends DefaultPerfromRequest{
	
	private String serverId;
	private String assetId;
	private String az;
	private String namespace;
	private TessGetMetadataRequest instance;
	
	public TessGetMetadataRequest(String assetId) {
		this.assetId = assetId;		
    	this.serverId = TessProvisonService.getShortFQDN(assetId);
    	this.instance = this;
	}
	
	
	public TessGetMetadataRequest(String az, String namespace) {
		this.az = az;
		this.namespace = namespace;
		String ep = ExpiringTMEndpointCache.getEPCache().get(az.toLowerCase());
		this.endPoint = ep + "/apis/compute.tess.io/v1alpha1/namespaces/" + namespace+"/computenodes";
		this.instance = this;
	}
	
	public PerformResponse perform(){		
		final long start = (new Date()).getTime() / 1000;
		DefaultPerfromResponse performResponse = new DefaultPerfromResponse(assetId,
				ProvisionType.GET_METADATA);
		
		
		
		
		ExecutorService executor = Executors.newCachedThreadPool();
		Callable<DefaultPerfromResponse> task = new Callable<DefaultPerfromResponse>() {
			public DefaultPerfromResponse call() throws Exception {
				CustomHttpClient client = null;
				String endpoint2 = null;
				try {			
					endpoint2 = endPoint;
					if(StringUtils.isBlank(endpoint2)) {
						endpoint2 = TessProvisonService.getEndpoint(assetId, serverId, instance);
						endPoint = endpoint2;
					}
					if (StringUtils.isBlank(endpoint2)) {
						throw new IllegalArgumentException(this + " endpoint not found for " + serverId);
					}
					String tfToken = DefaultPerfromRequest.getTrustFabricToken();
					//String keystoneToken = AuthManager.getInstance().getProdAuthToken();

			        client = NetworkUtil.getHttpClient(10000, false);	        	      
			        HttpGet method = new HttpGet(endpoint2);
			        method.addHeader("Content-Type", "application/json");	        
			        method.addHeader("X-EBAY-TF-AUTHORIZATION", "Bearer "+tfToken);
			        //method.addHeader("Authorization", "Bearer "+keystoneToken);
			        HttpResponse resp = client.execute(method); 
			        String content = EntityUtils.toString(resp.getEntity());
				        JsonObject responseJson = new JsonParser().parse(content).getAsJsonObject();
					
					if (!(resp.getStatusLine().getStatusCode() == 201 || resp.getStatusLine().getStatusCode() == 200)) {
						String message = responseJson.has("message") && !responseJson.get("message").isJsonNull()
								? responseJson.get("message").getAsString()
								: content;
						performResponse.setResponse(assetId, false, "Get "+endpoint2+" "+resp.getStatusLine().getStatusCode()+" returned. " + message);
					}else{	
						if(StringUtils.isNotBlank(namespace)) {
							performResponse.setResponse(namespace, true, responseJson);
						}else {
							if(responseJson.has("metadata") && !responseJson.get("metadata").isJsonNull()){
								performResponse.setResponse(assetId, true, responseJson.getAsJsonObject("metadata"));
							}else{
								performResponse.setResponse(assetId, false, "Get "+endpoint2+" succeed but no metadata found.");	
							}
						}
					}	
				} catch (Exception e) {
					performResponse.setResponse(assetId, false, "Tess getMetadata url "+endpoint2+" failed with message "+e.getMessage());
				} finally{
					if(client!=null){
						client.cleanup();
					}
				}
				final long finish = (new Date()).getTime() / 1000;
		        LOG.INFO(this, "TessGetMetadataRequest take "+(finish-start)+" secs >>>"+assetId);
		        return performResponse;
			}
		};
		Future<DefaultPerfromResponse> future = executor.submit(task);
		try {
			DefaultPerfromResponse performResponse2 = future.get(180, TimeUnit.SECONDS);
			return performResponse2;
		} catch (Exception e) {
			performResponse.setResponse(assetId, false,
					"Tess GetMetadataRequest timeout for "+assetId+" with message "+e.getMessage());
		}		
		
		return performResponse;
	}

}
