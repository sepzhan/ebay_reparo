package com.ebay.cloud.reparo.bm.management.ironic;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.Map;

import org.apache.commons.lang.StringUtils;
import org.apache.commons.lang.Validate;

import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.bm.management.BMManageConstants;
import com.ebay.cloud.reparo.bm.management.DefaultPerfromRequest;
import com.ebay.cloud.reparo.bm.management.PerformRequest;
import com.ebay.cloud.reparo.bm.management.PerformResponse;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.ironic.IronMan;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;
import com.ebay.cloud.reparo.util.LOG;

public class IronicServerStatusRequest extends DefaultPerfromRequest{
	
	private String serverId;
	private String tenant;
	
	public IronicServerStatusRequest(PerformRequest defaultRequest) {
		super(defaultRequest);
		this.serverId = defaultRequest.getStringValue(BMManageConstants.SERVER_ID);
		this.tenant = defaultRequest.getStringValue(BMManageConstants.TENANT);
	}
	
	public PerformResponse perform(PerformResponse performResponse){
		try {
			String az = "";
			String assetId = getTarget();
			Map<String, ?> ironicNode = IronMan.getInstance().getIronicNodeInformation(assetId);
			if(null != ironicNode){
				az = (String)ironicNode.get("region");
			}
			if(StringUtils.isBlank(az)){
				az = StateServer.getInstance().getavailabilityZone(assetId);
			}
			Validate.isTrue(StringUtils.isNotBlank(az), "az not found");
			IronMan ironMan = IronMan.newInstance(defaultPerfromRequest.getAuthUrl(), defaultPerfromRequest.getAuthUser(), defaultPerfromRequest.getAuthPassord(),tenant);
			Map result = ironMan.getIronicCompute(az, serverId,tenant);
			LOG.INFO(this, "server status :"+result);
			if(result.containsKey("server")){
				Map serverDetail = (Map) result.get("server");
				if(serverDetail.containsKey("links")){
					serverDetail.remove("links");
				}
				if(serverDetail.containsKey("image")){
					serverDetail.remove("image");
				}
			}
			performResponse.setResponse(serverId, true, result);
		} catch (Exception e) {
			StringWriter sWriter = new StringWriter();
        	PrintWriter printWriter = new PrintWriter(sWriter);
        	StringBuffer swBuffer = sWriter.getBuffer();
        	e.printStackTrace(printWriter);
        	swBuffer.append("\n");
			performResponse.setResponse(serverId, false, swBuffer.toString());
		}
		return performResponse;
	}

}
