package com.ebay.cloud.reparo.bm.management.tess;

import org.apache.commons.lang.StringUtils;
import org.apache.http.HttpResponse;
import org.apache.http.client.methods.HttpPost;
import org.apache.http.entity.StringEntity;
import org.apache.http.util.EntityUtils;
import org.codehaus.jettison.json.JSONObject;

import com.ebay.cloud.reparo.bm.management.DefaultPerfromRequest;
import com.ebay.cloud.reparo.bm.management.DefaultPerfromResponse;
import com.ebay.cloud.reparo.bm.management.PerformResponse;
import com.ebay.cloud.reparo.bm.management.ProvisionType;
import com.ebay.cloud.reparo.util.CustomHttpClient;
import com.ebay.cloud.reparo.util.NetworkUtil;

public class TessCreateMaintenanceObjectRequest extends DefaultPerfromRequest{
	
	private String az;
	private String payload;
	
	public TessCreateMaintenanceObjectRequest(String az, String payload) {
		this.az = az;		
    	this.payload = payload;
		
	}
	
	public PerformResponse perform(){
		DefaultPerfromResponse performResponse = new DefaultPerfromResponse(az,
				ProvisionType.GET_METADATA);
		CustomHttpClient client = null;
		try {	
			target = az;
			String endpoint = this.endPoint;
			if(StringUtils.isBlank(endpoint)) {
				endpoint = TessProvisonService.getMaintenanceEndpoint(az, null);
				this.endPoint = endpoint;
			}
			if (StringUtils.isBlank(endpoint)) {
				throw new IllegalArgumentException(this + "maintenance endpoint not found for " + az);
			}
			String tfToken = DefaultPerfromRequest.getTrustFabricToken();
			//String keystoneToken = AuthManager.getInstance().getProdAuthToken();

	        client = NetworkUtil.getHttpClient(5000, false);	        	      
	        HttpPost method = new HttpPost(endpoint);
	        method.addHeader("Content-Type", "application/json");	        
	        method.addHeader("X-EBAY-TF-AUTHORIZATION", "Bearer "+tfToken);
	        //method.addHeader("Authorization", "Bearer "+keystoneToken);

	        
	        StringEntity params =new StringEntity(payload);
	        method.setEntity(params);
	        HttpResponse resp = client.execute(method); 
	        String content = EntityUtils.toString(resp.getEntity());
			JSONObject o = new JSONObject(content);
			if(o!=null) {
				try {
					target = o.getJSONObject("metadata").getString("name");
				}catch(Exception ignore) {}
			}
			
			if (!(resp.getStatusLine().getStatusCode() == 201 || resp.getStatusLine().getStatusCode() == 200)) {
				performResponse.setResponse(target, false, "Post "+endpoint+" "+resp.getStatusLine().getStatusCode()+" returned. " + (String)o.get("message"));
			}else{	
				performResponse.setResponse(target, true, o.toString());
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
