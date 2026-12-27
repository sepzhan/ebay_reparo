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

import org.apache.commons.lang3.StringUtils;
import org.apache.http.HttpResponse;
import org.apache.http.client.methods.HttpGet;
import org.apache.http.util.EntityUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.bm.management.DefaultPerfromRequest;
import com.ebay.cloud.reparo.bm.management.DefaultPerfromResponse;
import com.ebay.cloud.reparo.bm.management.GetPodPerfromResponse;
import com.ebay.cloud.reparo.bm.management.PerformResponse;
import com.ebay.cloud.reparo.bm.management.ProvisionType;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.util.CustomHttpClient;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

public class TessGetPodRequest extends DefaultPerfromRequest{
	
	private String serverId;
	private String assetId;
	private TessGetPodRequest instance;
	
	public TessGetPodRequest(String assetId) {
		this.assetId = assetId;
		String sfqdn = null;
		try{
        	EntityResult noderesult = StateServer.getInstance().nodeServerLogicalOnAsset(assetId, StateServer.SOURCE.DEFAULT);
            Entity nodeServer = noderesult.getFirst();
            if (nodeServer != null) {
            	sfqdn = nodeServer.get(StateConstants.FQDN);
            }               
		}catch(Exception ignore){}
    	this.serverId = sfqdn;
		this.instance = this;
	}
	
	public PerformResponse perform(){
		final long start = (new Date()).getTime() / 1000;
		GetPodPerfromResponse performResponse = new GetPodPerfromResponse(assetId,
				ProvisionType.GET_POD);
		
		ExecutorService executor = Executors.newCachedThreadPool();
		Callable<GetPodPerfromResponse> task = new Callable<GetPodPerfromResponse>() {
			public GetPodPerfromResponse call() throws Exception {
				CustomHttpClient client = null;
				String url = null;
				try {			
					if (StringUtils.isBlank(serverId)) {
						performResponse.setResponse(assetId, false, "node server not found for asset "+assetId);
						return performResponse;
					}			
					String clusterId = null;
					Pattern p = Pattern.compile(".*-tess(\\d+)\\..*");
					Matcher m = p.matcher(serverId);
					if(m.matches()) {
						clusterId = m.group(1);
					}else {
						Pattern p2 = Pattern.compile(".*tess(\\d+).*");
						String endpoint = TessProvisonService.getEndpoint(assetId, TessProvisonService.getShortFQDN(assetId), instance);
						m = p2.matcher(endpoint);
						if(m.matches()) {
							clusterId = m.group(1);
						}else {
							throw new Exception("cluster id not found for server" + serverId);
						}
					}
					List<String> sClusters = TessProvisonService.getPortEPList();
					String endpoint = PaasContext.getProperty("tess.pod.query.endpoint", "https://api.system.svc.<id>.tess.io/api/v1/pods");
					if(sClusters.contains(clusterId)) {
						endpoint="https://api.system.svc.<id>.tess.io:6443/api/v1/pods";
					}
					endpoint = endpoint.replaceFirst("<id>", clusterId);
					
					url = endpoint +"?fieldSelector=spec.nodeName%3D"+serverId;					
					String tfToken = DefaultPerfromRequest.getTrustFabricToken();
					//String keystoneToken = AuthManager.getInstance().getProdAuthToken();

			        client = NetworkUtil.getHttpClient(5000, false);	        	      
			        HttpGet method = new HttpGet(url);
			        //LOG.INFO(this, "Tess get pod url: " + url);
			        method.addHeader("Content-Type", "application/json");	        
			        method.addHeader("X-EBAY-TF-AUTHORIZATION", "Bearer "+tfToken);
			        //method.addHeader("Authorization", "Bearer "+keystoneToken);
			        //LOG.INFO(this, "Tess get pod token: " + tfToken);
			        HttpResponse resp = client.execute(method); 	        	       
				        String content = EntityUtils.toString(resp.getEntity());
				        //LOG.INFO(this, "Tess get pod response: " + content);
				        JsonObject o = new JsonParser().parse(content).getAsJsonObject();
			    	
					if (!(resp.getStatusLine().getStatusCode() == 201 || resp.getStatusLine().getStatusCode() == 200)) {
						String message = o.has("message") && !o.get("message").isJsonNull() ? o.get("message").getAsString() : content;
						performResponse.setResponse(assetId, false, "Get "+url+" "+resp.getStatusLine().getStatusCode()+" returned. " + message);
					}else{				
						if(o.has("items") && o.get("items").isJsonArray()){
							performResponse.setResponse(assetId, true, o.getAsJsonArray("items"));
						}else{
							performResponse.setResponse(assetId, false, "Get "+url+" succeed but no pod found.");	
						}
					}	
				} catch (Exception e) {
					LOG.ERROR(this, "Tess get pod error: " + e.getMessage());
					performResponse.setResponse(assetId, false, "Tess GetPod url "+url+" failed with message "+e.getMessage());
				} finally{
					if(client!=null){
						client.cleanup();
					}
				}
				final long finish = (new Date()).getTime() / 1000;
		        LOG.INFO(this, "TessGetPodRequest take "+(finish-start)+" secs >>>"+assetId);
		        return performResponse;
			}
		};
		Future<GetPodPerfromResponse> future = executor.submit(task);
		try {
			GetPodPerfromResponse performResponse2 = future.get(60, TimeUnit.SECONDS);
			return performResponse2;
		} catch (Exception e) {
			performResponse.setResponse(assetId, false,
					"Tess GetPod timeout for "+assetId+" with message "+e.getMessage());
		}		
		return performResponse;
	}

}
