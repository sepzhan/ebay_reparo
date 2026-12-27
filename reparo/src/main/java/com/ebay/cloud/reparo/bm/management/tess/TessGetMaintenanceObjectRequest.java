package com.ebay.cloud.reparo.bm.management.tess;

import java.util.List;

import org.apache.commons.lang.StringUtils;
import org.apache.http.HttpResponse;
import org.apache.http.client.methods.HttpGet;
import org.apache.http.util.EntityUtils;
import org.codehaus.jettison.json.JSONArray;
import org.codehaus.jettison.json.JSONObject;

import com.ebay.cloud.reparo.bm.management.DefaultPerfromRequest;
import com.ebay.cloud.reparo.bm.management.DefaultPerfromResponse;
import com.ebay.cloud.reparo.bm.management.PerformResponse;
import com.ebay.cloud.reparo.bm.management.ProvisionType;
import com.ebay.cloud.reparo.util.CustomHttpClient;
import com.ebay.cloud.reparo.util.NetworkUtil;

public class TessGetMaintenanceObjectRequest extends DefaultPerfromRequest{
	
	private String az;
	private String name;
	
	public TessGetMaintenanceObjectRequest(String az, String name) {
		this.az = az;		
    	this.name = name;
		
	}
	
	public PerformResponse perform(){
		DefaultPerfromResponse performResponse = new DefaultPerfromResponse(az,
				ProvisionType.GET_METADATA);
		CustomHttpClient client = null;
		try {	
			
			if(StringUtils.isBlank(az)) {
				target = "all_az";
				JSONArray result = new JSONArray();
				List<String> azList = ExpiringTMEndpointCache.getAZs();
				client = NetworkUtil.getHttpClient(5000, false);
				String msg = "";
				if(azList!=null) {
					String tfToken = DefaultPerfromRequest.getTrustFabricToken();
					//String keystoneToken = AuthManager.getInstance().getProdAuthToken();

					for(String az: azList) {
						try {
							String endpoint = TessProvisonService.getMaintenanceEndpoint(az, name);
							HttpGet method = new HttpGet(endpoint);
					        method.addHeader("Content-Type", "application/json");	        
					        method.addHeader("X-EBAY-TF-AUTHORIZATION", "Bearer "+tfToken);
					        //method.addHeader("Authorization", "Bearer "+keystoneToken);

					        HttpResponse resp = client.execute(method); 
					        String content = EntityUtils.toString(resp.getEntity());
							JSONObject o = new JSONObject(content);
							JSONArray items = o.getJSONArray("items");
							if(items!=null){
								for (int i = 0; i < items.length(); i++) {
								    result.put(items.getJSONObject(i));
								}							
							}
						}catch(Exception e) {
							msg += e.getMessage()+";";
						}
					}
				}
				if(result.length()>0){
					performResponse.setResponse(target, true, result.toString());
				}else if(StringUtils.isBlank(msg)){
					performResponse.setResponse(target, false, "Get maintenance objects for all az succeed but no items found.");	
				}else {
					performResponse.setResponse(target, false, "Get maintenance objects for all az failed with error: " + msg);
				}
			}else {
			
				target = az+(StringUtils.isBlank(name)?"":("_"+name));
				String endpoint = this.endPoint;
				if(StringUtils.isBlank(endpoint)) {
					endpoint = TessProvisonService.getMaintenanceEndpoint(az, name);
					this.endPoint = endpoint;
				}
				if (StringUtils.isBlank(endpoint)) {
					throw new IllegalArgumentException(this + " endpoint not found for " + az+" "+name);
				}
				String tfToken = DefaultPerfromRequest.getTrustFabricToken();			
		        client = NetworkUtil.getHttpClient(5000, false);	        	      
		        HttpGet method = new HttpGet(endpoint);
		        method.addHeader("Content-Type", "application/json");	        
		        method.addHeader("X-EBAY-TF-AUTHORIZATION", "Bearer "+tfToken);
		        HttpResponse resp = client.execute(method); 
		        String content = EntityUtils.toString(resp.getEntity());
				JSONObject o = new JSONObject(content);
				if (!(resp.getStatusLine().getStatusCode() == 201 || resp.getStatusLine().getStatusCode() == 200)) {
					performResponse.setResponse(target, false, "Get "+endpoint+" "+resp.getStatusLine().getStatusCode()+" returned. " + (String)o.get("message"));
				}else{	
					if(StringUtils.isBlank(name)) {
						if(o.getJSONArray("items")!=null){
							performResponse.setResponse(target, true, o.getJSONArray("items").toString());
						}else{
							performResponse.setResponse(target, false, "Get "+endpoint+" succeed but no items found.");	
						}
					}else {
						performResponse.setResponse(target, true, o.toString());
					}
				}	
			}
			
			
		} catch (Exception e) {
			performResponse.setResponse(null,false, e.getMessage());
		} finally{
			if(client!=null){
				client.cleanup();
			}
		}
		
		return performResponse;
	}

}
