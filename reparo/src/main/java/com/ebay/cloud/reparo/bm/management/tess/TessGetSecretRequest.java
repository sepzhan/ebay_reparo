package com.ebay.cloud.reparo.bm.management.tess;

import org.apache.commons.lang3.StringUtils;
import org.apache.http.HttpResponse;
import org.apache.http.client.methods.HttpGet;
import org.apache.http.util.EntityUtils;
import org.codehaus.jettison.json.JSONObject;

import com.ebay.cloud.reparo.bm.management.DefaultPerfromRequest;
import com.ebay.cloud.reparo.bm.management.DefaultPerfromResponse;
import com.ebay.cloud.reparo.bm.management.PerformResponse;
import com.ebay.cloud.reparo.bm.management.ProvisionType;
import com.ebay.cloud.reparo.bm.management.tess.TessGetAdbListRequest.ADB_ENV;
import com.ebay.cloud.reparo.util.CustomHttpClient;
import com.ebay.cloud.reparo.util.NetworkUtil;

public class TessGetSecretRequest extends DefaultPerfromRequest{	
	private String namespace;
	private String secretName;
	
	
	public TessGetSecretRequest(String namespace, String secretName) {		
		this.namespace = namespace;
		this.secretName = secretName;
	}
	
	public PerformResponse perform(){
		DefaultPerfromResponse performResponse = new DefaultPerfromResponse(secretName,
				ProvisionType.GET_SECRET);
		CustomHttpClient client = null;
		String url = null;
		try {			
			if (StringUtils.isBlank(namespace)) {
				performResponse.setResponse(ProvisionType.GET_SECRET.getType(), false, "namespace is not valid "+namespace);
				return performResponse;
			}	
			if (StringUtils.isBlank(secretName)) {
				performResponse.setResponse(ProvisionType.GET_SECRET.getType(), false, "secret name is not valid "+secretName);
				return performResponse;
			}	
			
			
			url = ADB_ENV.FCP_PROD.getEnvEP()+"/api/v1/namespaces/"+namespace+"/secrets/"+secretName;					
			String tfToken = DefaultPerfromRequest.getTrustFabricToken();
			//String keystoneToken = AuthManager.getInstance().getProdAuthToken();
	        client = NetworkUtil.getHttpClient(60000, false);	        	      
	        HttpGet method = new HttpGet(url);
	        method.addHeader("Content-Type", "application/json");	        
	        method.addHeader("X-EBAY-TF-AUTHORIZATION", "Bearer "+tfToken);
	        //method.addHeader("Authorization", "Bearer "+keystoneToken);
	        HttpResponse resp = client.execute(method); 
	        String content = EntityUtils.toString(resp.getEntity());
			JSONObject o = new JSONObject(content);
			if (!(resp.getStatusLine().getStatusCode() == 201 || resp.getStatusLine().getStatusCode() == 200)) {
				performResponse.setResponse(ProvisionType.GET_SECRET.getType(), false, "Get "+url+" "+resp.getStatusLine().getStatusCode()+" returned. " + (String)o.get("message"));
			}else{				
				if(o!=null){
					performResponse.setResponse(ProvisionType.GET_SECRET.getType(), true, o.toString());
				}else{
					performResponse.setResponse(ProvisionType.GET_SECRET.getType(), false, "Get "+url+" succeed but no secret found.");	
				}
			}	
		} catch (Exception e) {
			performResponse.setResponse(ProvisionType.GET_SECRET.getType(),false, "Get url "+url+" failed with message "+e.getMessage());
		} finally{
			if(client!=null){
				client.cleanup();
			}
		}
		
		return performResponse;
	}

}
