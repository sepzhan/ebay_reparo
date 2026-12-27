package com.ebay.cloud.reparo.bm.management.tess;

import java.util.Map;

import org.apache.commons.lang.StringUtils;
import org.apache.commons.lang.Validate;
import org.codehaus.jettison.json.JSONObject;
import org.jclouds.openstack.nova.v2_0.domain.Flavor;
import org.jclouds.openstack.nova.v2_0.domain.Image;
import org.jclouds.openstack.nova.v2_0.features.FlavorApi;
import org.jclouds.openstack.nova.v2_0.features.ImageApi;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.auth.Authenticate;
import com.ebay.cloud.reparo.bm.management.BMManageConstants;
import com.ebay.cloud.reparo.bm.management.DefaultPerfromRequest;
import com.ebay.cloud.reparo.bm.management.PerformRequest;
import com.ebay.cloud.reparo.bm.management.PerformResponse;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.ironic.IronMan;
import com.ebay.cloud.reparo.nova.NovaManager;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.util.LOG;
import com.google.common.collect.FluentIterable;
import com.sun.jersey.api.client.Client;
import com.sun.jersey.api.client.ClientResponse;
import com.sun.jersey.api.client.config.ClientConfig;
import com.sun.jersey.api.client.config.DefaultClientConfig;
import com.sun.jersey.api.client.filter.LoggingFilter;

public class TessCreateServerRequest extends DefaultPerfromRequest{
	
	private String serverId;
	private String assetId;
	
	public TessCreateServerRequest(PerformRequest defaultRequest){
		super(defaultRequest);
		this.assetId = defaultRequest.getAssetId();
		this.serverId = defaultRequest.getTarget();		
	}
	
	public PerformResponse perform(PerformResponse response){
		return createTessServer(response);
	}

	private PerformResponse createTessServer(PerformResponse performResponse){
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
				throw new IllegalArgumentException(this + " endpoint not found for " + assetId);
			}
			String token = DefaultPerfromRequest.getTrustFabricToken();
			//String token = AuthManager.getInstance().getProdAuthToken();
			
			ClientResponse response = null;
			String input = "{"+
				" \"kind\": \"ComputeNode\", "+
				" \"apiVersion\": \"compute.tess.io/v1alpha1\", "+
				" \"metadata\": { "+
				" 	\"name\": \"tess-reparo-"+assetId+"\", "+
				" 	\"creationTimestamp\": null "+
				" }, "+
				" \"spec\": { "+
				" 	\"flavor\": \"tess-common\", "+
				" 	\"osImage\": { "+
				" 	\"name\": \"centos-atomic\" "+
				" }, "+
				" \"sshKeys\": [{ "+
				" 	\"name\": \"id386\" "+
				" }], "+
				" \"provider\": \"foreman\", "+
				" \"assetSelector\": { "+
				" 	\"dedicated\": \"tesslab\", "+
				" 	\"managedBy\": \"tess\" "+
				" }, "+
				" \"assetName\": \""+assetId+"\" "+
				" }, "+
				" \"status\": { "+
				" 	\"computeAsset\": { "+
				" 		\"name\": \""+assetId+"\" "+
				" 	} "+
				" } "+
			"}"; 
			response = client.resource(endpoint).accept("application/json").type("application/json").header("X-EBAY-TF-AUTHORIZATION", "Bearer "+token).post(ClientResponse.class, input);
			//response = client.resource(endpoint).accept("application/json").type("application/json").header("Authorization", "Bearer "+token).post(ClientResponse.class, input);
			String resp = response.getEntity(String.class);
			JSONObject o = new JSONObject(resp);
			if (!(response.getStatus() == 201 || response.getStatus() == 200)) {
				performResponse.setResponse("tess-reparo-"+assetId, false, response.getStatus()+" returned. " + (String)o.get("message"));
			}else{				
				performResponse.setResponse("tess-reparo-"+assetId, true, "request accepted");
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
