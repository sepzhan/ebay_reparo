package com.ebay.cloud.reparo.bm.management.tess;

import java.io.FileInputStream;
import java.io.PrintWriter;
import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.Date;

import org.apache.commons.codec.binary.Base64;
import org.apache.commons.io.IOUtils;
import org.apache.commons.lang.StringUtils;
import org.apache.http.HttpResponse;
import org.apache.http.client.methods.HttpPatch;
import org.apache.http.entity.ContentType;
import org.apache.http.entity.StringEntity;
import org.apache.http.util.EntityUtils;
import org.codehaus.jettison.json.JSONObject;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.bm.management.DefaultPerfromRequest;
import com.ebay.cloud.reparo.bm.management.DefaultPerfromResponse;
import com.ebay.cloud.reparo.bm.management.PerformRequest;
import com.ebay.cloud.reparo.bm.management.PerformResponse;
import com.ebay.cloud.reparo.bm.management.ProvisionType;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.util.CustomHttpClient;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;

public class TessSetMaintenanceWindowRequest extends DefaultPerfromRequest{
	
	private String serverId;
	private String assetId;
	private Integer minutes;	
	
	public TessSetMaintenanceWindowRequest(String assetId, Integer minutes) {
		this.assetId = assetId;
		this.minutes = minutes;		
		this.serverId = TessProvisonService.getShortFQDN(assetId);
		
	}	
	
	public PerformResponse perform(){
		DefaultPerfromResponse performResponse = new DefaultPerfromResponse(assetId,
				ProvisionType.MAINTENANCE_WINDOW);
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

			String date = null;
			if(minutes!=null && minutes>0) {
				long time = new Date().getTime() + minutes * 60 * 1000;
				date = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX").format(new Date(time));
			}
			
			String input = "{"+
			"	\"metadata\": {"+
			"		\"annotations\": {"+
			"			\"infra.tess.io/proactive-maintenance-until\": "+(date==null?"null":("\""+date+"\""))+
			"		}"+
			"}}";
			
			
	        client = NetworkUtil.getHttpClient(5000, false);
	        LOG.INFO(this, "TessSetMaintenanceWindowRequest endpoint for " + assetId + ">>>" + endpoint);
	        HttpPatch method = new HttpPatch(endpoint);
	        method.addHeader("Content-Type", "application/merge-patch+json");
	        method.addHeader("X-EBAY-TF-AUTHORIZATION", "Bearer "+tfToken);
	        //method.addHeader("Authorization", "Bearer "+keystoneToken);

	        StringEntity params = new StringEntity(input, ContentType.APPLICATION_JSON);
	        method.setEntity(params);
	        HttpResponse resp = client.execute(method);
	        	String content = resp.getEntity() == null ? "" : EntityUtils.toString(resp.getEntity());
	        	int statusCode = resp.getStatusLine().getStatusCode();
	        	LOG.INFO(this, "TessSetMaintenanceWindowRequest resp code for " + assetId + ">>>" + statusCode);
			if (!(statusCode == 201 || statusCode == 200)) {
				String serviceMessage = content;
				try {
					JSONObject responseJson = new JSONObject(content);
					if (responseJson.has("message")) {
						serviceMessage = String.valueOf(responseJson.get("message"));
					}
				} catch (Exception ignore) {}
				performResponse.setResponse(serverId, false, "Patch "+endpoint+" "+statusCode+" returned. " + serviceMessage);
			}else{				
				performResponse.setResponse(serverId, true, "Patch "+endpoint+" request accepted");
			}	
		} catch (Exception e) {
			LOG.ERROR(this, "TessSetMaintenanceWindowRequest error for " + assetId + ">>>" + e.getMessage());
			performResponse.setResponse(null,false, e.getMessage());
		} finally{
			if(client!=null){
				client.cleanup();
			}
		}
		
		return performResponse;
	}

}
