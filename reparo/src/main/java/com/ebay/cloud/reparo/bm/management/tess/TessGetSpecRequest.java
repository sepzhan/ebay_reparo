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
import org.codehaus.jettison.json.JSONObject;

import com.ebay.cloud.reparo.bm.management.DefaultPerfromRequest;
import com.ebay.cloud.reparo.bm.management.DefaultPerfromResponse;
import com.ebay.cloud.reparo.bm.management.GetPodPerfromResponse;
import com.ebay.cloud.reparo.bm.management.PerformResponse;
import com.ebay.cloud.reparo.bm.management.ProvisionType;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.util.CustomHttpClient;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

public class TessGetSpecRequest extends DefaultPerfromRequest{
	
	private String serverId;
	private String assetId;
	private String az;
	private String namespace;
	private TessGetSpecRequest instance;
	
	public TessGetSpecRequest(String assetId) {
		this.assetId = assetId;		
    	this.serverId = TessProvisonService.getShortFQDN(assetId);
    	this.instance = this;
	}
	
	
	public TessGetSpecRequest(String az, String namespace) {
		this.az = az;
		this.namespace = namespace;
		String ep = ExpiringTMEndpointCache.getEPCache().get(az.toLowerCase());
		this.endPoint = ep + "/apis/compute.tess.io/v1alpha1/namespaces/" + namespace+"/computenodes";
		this.instance = this;
	}
	
	public PerformResponse perform(){		
		final long start = (new Date()).getTime() / 1000;
		DefaultPerfromResponse performResponse = new DefaultPerfromResponse(assetId,
				ProvisionType.GET_SPEC);
		
		
		
		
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
					
					if (!(resp.getStatusLine().getStatusCode() == 201 || resp.getStatusLine().getStatusCode() == 200)) {
						performResponse.setResponse(assetId, false, "Get "+endpoint2+" "+resp.getStatusLine().getStatusCode()+" returned. " + (String)new JSONObject(content).get("message"));
					}else{	
						if(StringUtils.isNotBlank(namespace)) {
							performResponse.setResponse(namespace, true, content);
						}else {
							JSONObject o = new JSONObject(content);
							if(o.get("spec")!=null){
								performResponse.setResponse(assetId, true, o.get("spec").toString());
							}else{
								performResponse.setResponse(assetId, false, "Get "+endpoint2+" succeed but no spec found.");	
							}
						}
					}	
				} catch (Exception e) {
					performResponse.setResponse(assetId, false, "Tess getSpec url "+endpoint2+" failed with message "+e.getMessage());
				} finally{
					if(client!=null){
						client.cleanup();
					}
				}
				final long finish = (new Date()).getTime() / 1000;
		        LOG.INFO(this, "TessGetSpecRequest take "+(finish-start)+" secs >>>"+assetId);
		        return performResponse;
			}
		};
		Future<DefaultPerfromResponse> future = executor.submit(task);
		try {
			DefaultPerfromResponse performResponse2 = future.get(120, TimeUnit.SECONDS);
			return performResponse2;
		} catch (Exception e) {
			performResponse.setResponse(assetId, false,
					"Tess GetSpecRequest timeout for "+assetId+" with message "+e.getMessage());
		}		
		
		return performResponse;
	}

}
