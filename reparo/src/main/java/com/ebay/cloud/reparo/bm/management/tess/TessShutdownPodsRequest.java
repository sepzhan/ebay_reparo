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

public class TessShutdownPodsRequest extends DefaultPerfromRequest{
	
	private String serverId;
	private String assetId;
	private String shutdownCount;
	private boolean setShutdownStatus;
	
	public TessShutdownPodsRequest(String assetId, String shutdownCount, boolean setShutdownStatus) {
		this.assetId = assetId;
		this.serverId = TessProvisonService.getShortFQDN(assetId);
		this.shutdownCount = shutdownCount;
		this.setShutdownStatus = setShutdownStatus;
	}
	
	public PerformResponse perform(){
		DefaultPerfromResponse performResponse = new DefaultPerfromResponse(assetId, ProvisionType.SHUTDOWN_PODS);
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

			long time = new Date().getTime();
			String date = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX").format(new Date(time));
			
			String status = null;
			if (setShutdownStatus) {
				status = "			\"compute.tess.io/shutdown-kubelet-and-containers-count-status\": \"0\"";
			}
			
			String input = "{"+
			"	\"metadata\": {"+
			"		\"annotations\": {"+
			"			\"compute.tess.io/shutdown-kubelet-and-containers-count\": \""+shutdownCount + "\""+ 
			(status==null? "" : ("," + status)) +
			"," + "			\"compute.tess.io/shutdown-kubelet-and-containers-count-last-updated-at\": \""+date + "\""+
			"		}"+
			"}}";
			
			
	        client = NetworkUtil.getHttpClient(5000, false);
	        LOG.INFO(this, "TessShutdownPodsRequest endpoint for " + assetId + ">>>" + endpoint);
	        LOG.INFO(this, "-----TessShutdownPodsRequest input for " + assetId + ">>>" + input);
	        HttpPatch method = new HttpPatch(endpoint);
	        method.addHeader("Content-Type", "application/merge-patch+json");
	        method.addHeader("X-EBAY-TF-AUTHORIZATION", "Bearer "+tfToken);
	        //method.addHeader("Authorization", "Bearer "+keystoneToken);

	        StringEntity params = new StringEntity(input, ContentType.APPLICATION_JSON);
	        method.setEntity(params);
	        HttpResponse resp = client.execute(method);
        	String content = EntityUtils.toString(resp.getEntity());
        	JSONObject o = new JSONObject(content);
        	LOG.INFO(this, "TessShutdownPodsRequest resp code for " + assetId + ">>>" + resp.getStatusLine().getStatusCode());
        	LOG.INFO(this, "TessShutdownPodsRequest resp for " + assetId + ">>>" + o.toString());
			if (!(resp.getStatusLine().getStatusCode() == 201 || resp.getStatusLine().getStatusCode() == 200)) {
				performResponse.setResponse(serverId, false, "Shutdown pods "+endpoint+" "+resp.getStatusLine().getStatusCode()+" returned. " + (String)o.get("message"));
			}else{				
				performResponse.setResponse(serverId, true, "Shutdown pods "+endpoint+" request accepted");
			}	
		} catch (Exception e) {
			LOG.ERROR(this, "TessShutdownPodsRequest error for " + assetId + ">>>" + e.getMessage());
			performResponse.setResponse(null,false, e.getMessage());
		} finally{
			if(client!=null){
				client.cleanup();
			}
		}
		
		return performResponse;
	}

}
