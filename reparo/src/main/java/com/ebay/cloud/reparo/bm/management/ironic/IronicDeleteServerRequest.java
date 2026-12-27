package com.ebay.cloud.reparo.bm.management.ironic;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.Map;

import org.apache.commons.lang.StringUtils;
import org.apache.commons.lang.Validate;

import com.ebay.cloud.cms.typsafe.entity.ICMSEntity;
import com.ebay.cloud.reparo.bm.management.BMManageConstants;
import com.ebay.cloud.reparo.bm.management.DefaultPerfromRequest;
import com.ebay.cloud.reparo.bm.management.PerformRequest;
import com.ebay.cloud.reparo.bm.management.PerformResponse;
import com.ebay.cloud.reparo.cms.CMSUpdate;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.ironic.IronMan;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.util.LOG;

public class IronicDeleteServerRequest extends DefaultPerfromRequest{
	
	private String ipAddress;
	private String hostName;
	private String serverId;
	private String tenant;
	
	public IronicDeleteServerRequest(PerformRequest request) {
		super(request);
		this.ipAddress = request.getStringValue(BMManageConstants.IP_ADDRESS);
		this.hostName = request.getStringValue(BMManageConstants.HOST_FQDN);
		this.serverId = request.getStringValue(BMManageConstants.SERVER_ID);
		this.tenant = request.getStringValue(BMManageConstants.TENANT);
	}
	
	
	public PerformResponse perform(PerformResponse performResponse){
		try {
			if(StringUtils.isBlank(hostName) && StringUtils.isBlank(ipAddress)){
				Validate.isTrue(StringUtils.isNotBlank(serverId),"serverId not provided");
				Validate.isTrue(StringUtils.isNotBlank(tenant),"tenant not provided");
				IronMan ironMan = IronMan.newInstance(defaultPerfromRequest.getAuthUrl(),defaultPerfromRequest.getAuthUser(), defaultPerfromRequest.getAuthPassord(),tenant);
				Map<String, ?> ironicNodeInfo = IronMan.getInstance().getIronicNodeInformation(getTarget());
				String region = "";
				if(null != ironicNodeInfo){
					region = (String)ironicNodeInfo.get("region") ;
				}
				Map result = ironMan.deleteIronicComputeByNova(region, tenant, serverId);
				performResponse.setResponse(serverId, true, result);
			}else{
				ICMSEntity nodeServerEntity = StateServer.getInstance().getNodeServerByFqdn(hostName);
				if(null == nodeServerEntity){
					nodeServerEntity = CMSUpdate.getNodeServer(ipAddress);
				}
				Validate.isTrue(null != nodeServerEntity, "server ["+hostName+","+ipAddress+"] not found in CMS");
				String ip = (String)nodeServerEntity.getFieldValue("resourceId");
				
				ICMSEntity tenantEntity  = StateServer.getInstance().getTenantOfNodeServerByFqdn(hostName);
				if(null == tenantEntity){
					tenantEntity = StateServer.getInstance().getTenantOfNodeServerByIP(ipAddress);
				}
				Validate.isTrue(null != tenantEntity, "server ["+hostName+","+ipAddress+"] no tenant found");
				String region = "";
				Map<String, ?> ironicNodeInfo = IronMan.getInstance().getIronicNodeInformation(getTarget());
				if(null != ironicNodeInfo){
					region = (String)ironicNodeInfo.get("region") ;
					LOG.INFO(this, "ironic node detail :  "+ironicNodeInfo);
				}
				if(StringUtils.isBlank(region)){
					ICMSEntity az = StateServer.getInstance().getAZthroughNodeServer(ip);
					Validate.isTrue(null != az, "server ["+hostName+","+ipAddress+"] no az found" );
					region = (String)az.getFieldValue("resourceId");
					region = region.toLowerCase();
				}
				String serverId = (String)nodeServerEntity.getFieldValue("uuid");
				String tenant = (String)tenantEntity.getFieldValue("label");
				LOG.INFO(this, "delete ironic Server "+hostName+" ["+serverId+","+tenant+","+region+"]");
				IronMan ironMan = IronMan.newInstance(defaultPerfromRequest.getAuthUrl(),defaultPerfromRequest.getAuthUser(), defaultPerfromRequest.getAuthPassord(),tenant);
				Map result = ironMan.deleteIronicComputeByNova(region, tenant, serverId);
				performResponse.setResponse(hostName, true, result);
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

}
