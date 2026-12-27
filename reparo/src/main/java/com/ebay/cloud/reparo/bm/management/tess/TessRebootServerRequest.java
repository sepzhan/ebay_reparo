package com.ebay.cloud.reparo.bm.management.tess;

import org.apache.commons.lang.StringUtils;
import org.apache.http.HttpResponse;
import org.apache.http.client.methods.HttpPatch;
import org.apache.http.entity.ContentType;
import org.apache.http.entity.StringEntity;
import org.apache.http.util.EntityUtils;
import org.codehaus.jettison.json.JSONObject;

import com.ebay.cloud.reparo.bm.management.DefaultPerfromRequest;
import com.ebay.cloud.reparo.bm.management.PerformRequest;
import com.ebay.cloud.reparo.bm.management.PerformResponse;
import com.ebay.cloud.reparo.util.CustomHttpClient;
import com.ebay.cloud.reparo.util.NetworkUtil;

public class TessRebootServerRequest extends DefaultPerfromRequest{
	
	private String serverId;
	private String assetId;
	
	
	public TessRebootServerRequest(PerformRequest request) {
		super(request);
		this.serverId = request.getTarget();
		this.assetId = request.getAssetId();
	}
	
	
	public PerformResponse perform(PerformResponse performResponse){
		CustomHttpClient client = null;
		try {			
			String endpoint = this.endPoint;
			if(StringUtils.isBlank(endpoint)) {
				endpoint = TessProvisonService.getEndpoint(assetId, serverId, this);
				this.endPoint = endpoint;
			}
			if (StringUtils.isBlank(endpoint)) {
				throw new IllegalArgumentException(this + " endpoint not found for " + serverId);
			}
			String tfToken = DefaultPerfromRequest.getTrustFabricToken();
			//String keystoneToken = AuthManager.getInstance().getProdAuthToken();
			
			String input = "{"+
			"	\"metadata\": {"+
			"		\"annotations\": {"+
			"			\"compute.tess.io/restart-count\": \"2\","+
			"			\"compute.tess.io/restart-count-status\": \"1\""+
			"		}"+
			"	}"+
			"}";
			
	        client = NetworkUtil.getHttpClient(10000, false);	        	      
	        HttpPatch method = new HttpPatch(endpoint);
	        method.addHeader("Content-Type", "application/merge-patch+json");
	        method.addHeader("X-EBAY-TF-AUTHORIZATION", "Bearer "+tfToken);
	        //method.addHeader("Authorization", "Bearer "+keystoneToken);
	        StringEntity params = new StringEntity(input, ContentType.APPLICATION_JSON);
	        method.setEntity(params);
	        HttpResponse resp = client.execute(method); 
	        String content = EntityUtils.toString(resp.getEntity());
			JSONObject o = new JSONObject(content);
			if (!(resp.getStatusLine().getStatusCode() == 201 || resp.getStatusLine().getStatusCode() == 200)) {
				performResponse.setResponse(serverId, false, resp.getStatusLine().getStatusCode()+" returned. " + (String)o.get("message"));
			}else{				
				performResponse.setResponse(serverId, true, "request accepted");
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
