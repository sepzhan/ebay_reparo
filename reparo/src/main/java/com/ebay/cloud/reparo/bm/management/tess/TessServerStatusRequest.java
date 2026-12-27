package com.ebay.cloud.reparo.bm.management.tess;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.TimeZone;

import org.apache.commons.lang.StringUtils;
import org.codehaus.jettison.json.JSONArray;
import org.codehaus.jettison.json.JSONObject;

import com.ebay.cloud.reparo.bm.management.DefaultPerfromRequest;
import com.ebay.cloud.reparo.bm.management.DefaultPerfromResponse;
import com.ebay.cloud.reparo.bm.management.PerformRequest;
import com.ebay.cloud.reparo.bm.management.PerformResponse;
import com.ebay.cloud.reparo.bm.management.ProvisionType;
import com.ebay.cloud.reparo.util.LOG;
import com.sun.jersey.api.client.Client;
import com.sun.jersey.api.client.ClientResponse;
import com.sun.jersey.api.client.config.ClientConfig;
import com.sun.jersey.api.client.config.DefaultClientConfig;
import com.sun.jersey.api.client.filter.LoggingFilter;

public class TessServerStatusRequest extends DefaultPerfromRequest{
	
	private String serverId;
	private String assetId;
	
	public TessServerStatusRequest(PerformRequest defaultRequest) {
		super(defaultRequest);
		this.serverId = defaultRequest.getTarget();
		this.assetId = defaultRequest.getAssetId();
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
			response = client.resource(endpoint).accept("application/json").type("application/json").header("X-EBAY-TF-AUTHORIZATION", "Bearer "+token).get(ClientResponse.class);
			//response = client.resource(endpoint).accept("application/json").type("application/json").header("Authorization", "Bearer "+token).get(ClientResponse.class);
			String resp = response.getEntity(String.class);
			JSONObject o = new JSONObject(resp);
			if (!(response.getStatus() == 201 || response.getStatus() == 200)) {
				performResponse.setResponse(serverId, false, response.getStatus()+" returned. " + (String)o.get("message"));
			}else{
				String phase = null;
                try {
                    JSONObject status = (JSONObject) o.get("status");
                    phase = (String) status.get("phase");
                    String jobId = null;
                    try {
                    	jobId = ((DefaultPerfromResponse)performResponse).getTarget();
                    }catch(Exception ignore) {}
                    if(StringUtils.containsIgnoreCase(jobId,ProvisionType.REBOOT_SERVER.toString())) {
                    	String v1 = o.getJSONObject("metadata").getJSONObject("annotations").get("compute.tess.io/restart-count-status").toString();
                    	String v2 = o.getJSONObject("metadata").getJSONObject("annotations").get("compute.tess.io/restart-count").toString();
                    	if(StringUtils.isNotBlank(v1) && StringUtils.equalsIgnoreCase(v1, v2)) {
                    		phase = "completed";
                    	}else {
                    		phase = "rebooting";
                    	}
                    	
                    }else if ("provisioned".equalsIgnoreCase(phase)) {
                        JSONArray conditions = status.getJSONArray("conditions");
                        if (conditions != null) {
                            for (int i = 0; i < conditions.length(); i++) {
                                JSONObject condition = conditions.getJSONObject(i);
                                LOG.DEBUG(this, "Check probe status");
                                if ("ProbeSuccess".equalsIgnoreCase((String) condition.get("type"))) {
                                    String probe = (String) condition.get("status");
                                    LOG.DEBUG(this, "Probe status is " + probe);
                                    if ("True".equalsIgnoreCase(probe)) {
                                        String lastProbeTime = (String) condition.get("lastProbeTime");
                                        LOG.DEBUG(this, "Last probe time is " + lastProbeTime);
                                        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'");
                                        sdf.setTimeZone(TimeZone.getTimeZone("GMT"));
                                        Date lastProbe = sdf.parse(lastProbeTime);

                                        String trans = status.getString("instanceStateTransitionTime");
                                        Date transTime = sdf.parse(trans);
                                        LOG.DEBUG(this, "Last transition is " + trans);
                                        if (lastProbe.getTime() >= transTime.getTime()) {
                                            phase = "provisiond-ping-success";
                                            LOG.DEBUG(this, "Probe check success");
                                        } else {
                                            LOG.DEBUG(this, "Probe check failed. Too old");
                                        }
                                    }
                                }

                            }
                        }
                    }
                } catch (Exception ignore) {
                }			
				performResponse.setResponse(serverId, true, phase);
			}			
		} catch (Exception e) {
			performResponse.setResponse(serverId, false, e.getMessage());
		}  finally{
			if(client!=null){
				client.destroy();
			}
		}
		return performResponse;
	}

}
