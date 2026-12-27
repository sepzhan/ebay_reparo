package com.ebay.cloud.reparo.bm.management.ironic;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.Map;
import org.apache.commons.lang.StringUtils;
import org.apache.commons.lang.Validate;
import org.jclouds.openstack.nova.v2_0.domain.Flavor;
import org.jclouds.openstack.nova.v2_0.domain.Image;
import org.jclouds.openstack.nova.v2_0.features.FlavorApi;
import org.jclouds.openstack.nova.v2_0.features.ImageApi;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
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

public class IronicCreateServerRequest extends DefaultPerfromRequest{
	
	private String serverName;
	private String imageProfile;
	private String tenant;
	private String flavorName;
	
	public IronicCreateServerRequest(PerformRequest defaultRequest){
		super(defaultRequest);
		this.serverName = defaultRequest.getStringValue(BMManageConstants.SERVER_NAME);
		this.tenant = defaultRequest.getStringValue(BMManageConstants.TENANT);
		this.flavorName = defaultRequest.getStringValue(BMManageConstants.FLAVOR_NAME);
		this.imageProfile = defaultRequest.getStringValue(BMManageConstants.IMAGE_PROFILE);
		
	}
	
	public PerformResponse perform(PerformResponse response){
		return createIronicServer(response);
	}

	private PerformResponse createIronicServer(PerformResponse performResponse){
		try {
			checkNotNull();
			Map<String, ?> ironicNodeInfo = IronMan.getInstance().getIronicNodeInformation(getTarget());
		
			if (ironicNodeInfo != null) {
				String az = (String) ironicNodeInfo.get("region");

				EntityResult noderesult = StateServer.getInstance().nodeServerLogicalOnAsset(target,
						StateServer.SOURCE.DEFAULT);

				Validate.isTrue((noderesult.getTotalNum() == 0),
						String.format("NodeServer already exist in CMS", target));
				
				Entity serverSku = StateServer.getInstance().serverConfigByAsset(target);
				Validate.isTrue(null != serverSku, "can not find matched hw model for asset "+target);
				String hwModel = serverSku.getName();
				FlavorApi flavorApi = NovaManager.getInstance().getFlavorApi(az, az);
				FluentIterable<Flavor> flavors = flavorApi.listInDetail().concat();
				String flavorRef = "";
				for(Flavor flavor : flavors){
					String flavorName = flavor.getName();
					if(StringUtils.isBlank(this.flavorName)){
						LOG.INFO(this, "["+flavorName+","+hwModel+"]");
						if(StringUtils.equalsIgnoreCase(flavorName, hwModel)){
							flavorRef = flavor.getId();
							break;
						}
					}else{
						if(StringUtils.equalsIgnoreCase(flavorName,this.flavorName)){
							flavorRef = flavor.getId();
							break;
						}
					}
				}
				Validate.isTrue(StringUtils.isNotBlank(flavorRef), "no compatible flavor found for sku "+hwModel);
				String imageRef = PaasContext.getProperty("reparo.reimage.ironic.default_test_profile_ref", "ffdb6b2a-1feb-4a24-ab4e-5e20226a651d");
				if(StringUtils.isNotBlank(this.imageProfile)){
					ImageApi imageApi = NovaManager.getInstance().getImageApi(az, az);
					FluentIterable<Image> images = imageApi.listInDetail().concat();
					for(Image image : images){
						String imageName = image.getName();
						if(StringUtils.equalsIgnoreCase(imageName, imageProfile)){
							LOG.INFO(this, "image name is "+imageName+" matched with imageProfile "+imageProfile);
							imageRef = image.getId();
							break;
						}
					}
					Validate.isTrue(StringUtils.isNotBlank(imageRef),"failure to find imageRef for "+imageProfile);
				}
				
				LOG.INFO(this, "provision asset "+target+" with flavor "+flavorRef+",image "+imageRef+",tenant "+tenant);
				IronMan ironMan = IronMan.newInstance(defaultPerfromRequest.getAuthUrl(), defaultPerfromRequest.getAuthUser(), defaultPerfromRequest.getAuthPassord(), this.tenant);
				Map server = ironMan.provisionIronicNode(az, target, flavorRef, imageRef, serverName,
						this.tenant);
				if (server != null) {
					if(server.containsKey("server")){
						Map serverDetail = (Map) server.get("server");
						if (serverDetail.containsKey("adminPass")) {
							serverDetail.remove("adminPass");
						}
						String serverId =  (String)serverDetail.get("id");
					    performResponse.setResponse(serverId, true, server);
					}else{
						performResponse.setResponse(null, false, server);
					}
					
				}else{
					LOG.INFO(this, "provision failed for asset "+getTarget());
				}
			}else{
				throw new Exception("asset "+target+" is not an ironic node");
			}
		} catch (Exception e) {
			StringWriter sWriter = new StringWriter();
        	PrintWriter printWriter = new PrintWriter(sWriter);
        	StringBuffer swBuffer = sWriter.getBuffer();
        	e.printStackTrace(printWriter);
        	swBuffer.append("\n");
			performResponse.setResponse(null,false, swBuffer.toString());
		}
		return performResponse;
	}
	
	private void checkNotNull() {
		Validate.isTrue(StringUtils.isNotBlank(tenant), "no tenant provided");
		Validate.isTrue(StringUtils.isNotBlank(getTarget()),"no asset provided");
	}
}
