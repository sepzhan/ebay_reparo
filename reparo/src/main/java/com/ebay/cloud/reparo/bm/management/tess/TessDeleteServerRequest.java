package com.ebay.cloud.reparo.bm.management.tess;

import java.util.Map;

import org.apache.commons.lang.StringUtils;
import org.apache.commons.lang.Validate;
import org.codehaus.jettison.json.JSONObject;

import com.ebay.cloud.cms.typsafe.entity.ICMSEntity;
import com.ebay.cloud.reparo.auth.Authenticate;
import com.ebay.cloud.reparo.bm.management.BMManageConstants;
import com.ebay.cloud.reparo.bm.management.DefaultPerfromRequest;
import com.ebay.cloud.reparo.bm.management.PerformRequest;
import com.ebay.cloud.reparo.bm.management.PerformResponse;
import com.ebay.cloud.reparo.cms.CMSUpdate;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.ironic.IronMan;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.util.LOG;
import com.sun.jersey.api.client.Client;
import com.sun.jersey.api.client.ClientResponse;
import com.sun.jersey.api.client.config.ClientConfig;
import com.sun.jersey.api.client.config.DefaultClientConfig;
import com.sun.jersey.api.client.filter.LoggingFilter;

public class TessDeleteServerRequest extends DefaultPerfromRequest{
	
	private String serverId;
	private String assetId;
	
	
	public TessDeleteServerRequest(PerformRequest request) {
		super(request);
		this.serverId = request.getTarget();
		this.assetId = request.getAssetId();
	}
	
	
	public PerformResponse perform(PerformResponse performResponse){
		Client client = null;
		try {
			ClientConfig config = new DefaultClientConfig();
			client = Client.create(config);
			client.addFilter(new LoggingFilter());
			
			String endpoint = this.endPoint;
			if(StringUtils.isBlank(endpoint)) {
				endpoint = TessProvisonService.getEndpoint(assetId, serverId, this);
				this.endPoint = endpoint;
			}
			if (StringUtils.isBlank(endpoint)) {
				throw new IllegalArgumentException(this + " endpoint not found for " + serverId);
			}
			String token = DefaultPerfromRequest.getTrustFabricToken();
			//String token = AuthManager.getInstance().getProdAuthToken();
			ClientResponse response = null;			
			response = client.resource(endpoint).accept("application/json").type("application/json").header("X-EBAY-TF-AUTHORIZATION", "Bearer "+token).delete(ClientResponse.class);
			//response = client.resource(endpoint).accept("application/json").type("application/json").header("Authorization", "Bearer "+token).delete(ClientResponse.class);
			String resp = response.getEntity(String.class);
			JSONObject o = new JSONObject(resp);
			if (!(response.getStatus() == 201 || response.getStatus() == 200)) {
				performResponse.setResponse(serverId, false, response.getStatus()+" returned. " + (String)o.get("message"));
			}else{				
				performResponse.setResponse(serverId, true, "request accepted");
			}	
		} catch (Exception e) {
			performResponse.setResponse(null,false, e.getMessage());
		} finally{
			if(client!=null){
				client.destroy();
			}
		}
		return performResponse;
	}

}
