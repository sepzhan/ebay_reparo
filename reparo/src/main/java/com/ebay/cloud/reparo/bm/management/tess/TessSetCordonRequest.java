package com.ebay.cloud.reparo.bm.management.tess;

import java.text.SimpleDateFormat;
import java.util.Date;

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
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.util.CustomHttpClient;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;

public class TessSetCordonRequest extends DefaultPerfromRequest{
	
	private String serverId;
	private String assetId;
	private String ticketId;
	
	public TessSetCordonRequest(String assetId, String ticketId) {
		this.assetId = assetId;
		this.ticketId = ticketId;
		this.serverId = TessProvisonService.getShortFQDN(assetId);
		
	}
	
	public PerformResponse perform(){
		DefaultPerfromResponse performResponse = new DefaultPerfromResponse(assetId,
				ProvisionType.CORDON_STATUS);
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
			if(StringUtils.startsWithIgnoreCase(ticketId, "TESS-")) {
				ticketId = ticketId.toUpperCase();
				date = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX").format(new Date());
			}else if(StringUtils.isBlank(ticketId)) {
				ticketId = null;
			}else {
				throw new IllegalArgumentException(this + " invalid ticketId " + ticketId+ ", should start with TESS-");
			}
			String input = "{"+
			"	\"metadata\": {"+
			"		\"annotations\": {"+
			"			\"cordon-reason\": "+(ticketId==null?"null":("\""+ticketId+"\""))+","+
			"			\"cordon-date\": "+(date==null?"null":("\""+date+"\""))+
			"		}"+
			"}}";
			
	        client = NetworkUtil.getHttpClient(5000, false);	        	      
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
				performResponse.setResponse(serverId, false, "Patch "+endpoint+" "+resp.getStatusLine().getStatusCode()+" returned. " + (String)o.get("message"));
				LOG.ERROR(this, "Patch "+endpoint+" "+resp.getStatusLine().getStatusCode()+" returned. " + (String)o.get("message"));
			}else{				
				performResponse.setResponse(serverId, true, "Patch "+endpoint+" request accepted");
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
