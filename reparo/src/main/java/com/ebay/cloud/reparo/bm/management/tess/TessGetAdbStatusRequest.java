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

public class TessGetAdbStatusRequest extends DefaultPerfromRequest{
	
	private ADB_ENV environment;
	private String namespace;
	private String adbName;
	
	
	public TessGetAdbStatusRequest(ADB_ENV environment, String namespace, String adbName) {
		this.environment = environment;
		this.namespace = namespace;
		this.adbName = adbName;
	}
	
	public PerformResponse perform(){
		DefaultPerfromResponse performResponse = new DefaultPerfromResponse(adbName,
				ProvisionType.GET_ADB_STATUS);
		CustomHttpClient client = null;
		String url = null;
		try {			
			if (this.environment == null) {
				performResponse.setResponse(ProvisionType.GET_ADB_STATUS.getType(), false, "environment is not valid "+environment);
				return performResponse;
			}	
			if (StringUtils.isBlank(namespace)) {
				performResponse.setResponse(ProvisionType.GET_ADB_STATUS.getType(), false, "namespace is not valid "+namespace);
				return performResponse;
			}	
			if (StringUtils.isBlank(adbName)) {
				performResponse.setResponse(ProvisionType.GET_ADB_STATUS.getType(), false, "adb name is not valid "+adbName);
				return performResponse;
			}	
			
			
			url = environment.getEnvEP()+"/apis/osupgrade.tess.io/v1alpha1/namespaces/"+namespace+"/applicationdisruptionbudgets/"+adbName;					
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
				performResponse.setResponse(ProvisionType.GET_ADB_STATUS.getType(), false, "Get "+url+" "+resp.getStatusLine().getStatusCode()+" returned. " + (String)o.get("message"));
			}else{				
				if(o!=null){
					performResponse.setResponse(ProvisionType.GET_ADB_STATUS.getType(), true, o.toString());
				}else{
					performResponse.setResponse(ProvisionType.GET_ADB_STATUS.getType(), false, "Get "+url+" succeed but no adb found.");	
				}
			}	
		} catch (Exception e) {
			performResponse.setResponse(ProvisionType.GET_ADB_STATUS.getType(),false, "Get url "+url+" failed with message "+e.getMessage());
		} finally{
			if(client!=null){
				client.cleanup();
			}
		}
		
		return performResponse;
	}

}
