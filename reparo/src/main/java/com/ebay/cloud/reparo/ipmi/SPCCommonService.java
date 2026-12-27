package com.ebay.cloud.reparo.ipmi;


import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.payload.DefaultPayloadPersist;
import com.ebay.cloud.reparo.payload.Foreman;
import com.ebay.cloud.reparo.payload.PayloadPersistService;
import com.ebay.cloud.reparo.payload.PayloadRecord;
import com.ebay.cloud.reparo.payload.StorageFactory;
import com.ebay.cloud.reparo.payload.StorageManager;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.ProcessPayload;

public class SPCCommonService {
	
	public static String spcEndpointByAssetId(String assetId,String address, String name) {
		String spcEp = null;
		if(StringUtils.isBlank(address)){
			spcEp = spcEndPointBylomMacAddressofAsset(assetId, name);
			if(StringUtils.isBlank(spcEp)){
				spcEp =  spcEndPointByEth0MacaddressOfAsset(assetId, name);
			}
		}else{
			spcEp =  spcEndPointByMacAddressOfAsset(assetId,address, name); 
		}
		
		if(StringUtils.isBlank(spcEp) && !StringUtils.containsIgnoreCase(name, "spc")) {
			if(StringUtils.isBlank(address)){
				spcEp = spcEndPointBylomMacAddressofAsset(assetId, "spc_fqdn");
				if(StringUtils.isBlank(spcEp)){
					spcEp =  spcEndPointByEth0MacaddressOfAsset(assetId, "spc_fqdn");
				}
			}else{
				spcEp =  spcEndPointByMacAddressOfAsset(assetId,address, "spc_fqdn"); 
			}
		}
		
		if(StringUtils.isBlank(spcEp)){
			EntityResult spcResult = StateServer.getInstance().getPolicyGroupByAccompanyAsset(assetId);
			if(null != spcResult){
				spcEp = spcEndpoint(spcResult, name);
				if(StringUtils.isBlank(spcEp) && !StringUtils.containsIgnoreCase(name, "spc")) {
					spcEp = spcEndpoint(spcResult, "spc_fqdn");
				}
				LOG.INFO(SPCCommonService.class, "loaded spc endpoint "+spcEp+" from rack level for asset "+assetId);
			}
		}
		
		// fall over to old payload
		if(StringUtils.isBlank(spcEp)){
			StorageManager storageManager = StorageFactory.createStorageManager();
			PayloadPersistService persistService = new DefaultPayloadPersist(storageManager);
			PayloadRecord payloadRecord = persistService.loadAssetLatestPayload(assetId);
			if (null != payloadRecord) {
				String factsyaml = payloadRecord.getPayload();
				ProcessPayload converter = new ProcessPayload(factsyaml);
				String rawSpc = converter.getSpcEpUrl();
				
				if(StringUtils.isNotBlank(rawSpc)){
					if (rawSpc.startsWith("https://")) {
						rawSpc = rawSpc.substring(8);
					}else if (rawSpc.startsWith("http://")) {
						rawSpc = rawSpc.substring(7);
					}
					if (rawSpc.endsWith(":8443")){
						rawSpc = rawSpc.substring(0,rawSpc.length()-5);
					}else if (rawSpc.endsWith(":8443/")){
						rawSpc = rawSpc.substring(0,rawSpc.length()-6);
					}
					spcEp = rawSpc;
					LOG.INFO(SPCCommonService.class, "loaded spc "+spcEp+" from old payload for asset:"+assetId);
				}
				Entity spcResult = StateServer.getInstance().getPolicyGroupById(rawSpc);
				if(null != spcResult){
					spcEp = spcEndpoint(spcResult, name);
					if(StringUtils.isBlank(spcEp) && !StringUtils.containsIgnoreCase(name, "spc")) {
						spcEp = spcEndpoint(spcResult, "spc_fqdn");
					}					
				}
				if(StringUtils.isBlank(spcEp)){
					rawSpc = converter.getSpcEpUrl();
					if(StringUtils.isNotBlank(rawSpc)){
						if (!rawSpc.startsWith("http"))
							rawSpc = "https://" + rawSpc;
						if (!rawSpc.endsWith("8443") && !rawSpc.endsWith("8443/"))
							rawSpc = rawSpc + ":8443";
						spcEp = rawSpc;
						LOG.INFO(SPCCommonService.class, "loaded spc "+spcEp+" from old payload for asset:"+assetId);
					}
				}
			}
		}
		
		return spcEp;
	}
	
	
	public static String spcEndpointFromSelectedSubnetOfAsset(String assetId,String subnet) {
		LOG.DEBUG(SPCCommonService.class, "get spc ep from selected subnet "+subnet+" of asset "+assetId);
		EntityResult spcResult = StateServer.getInstance().getPolicyGroupFromSelectedSubnetOfAsset(assetId, subnet);
		if(null != spcResult){
			return spcEndpoint(spcResult, "spc_fqdn");
		}
		return null;
	}
	
	public static String spcEndpointByLomIp(String lomIp) {
		Entity entity = StateServer.getInstance().getPolicyGroupsByLomIp(lomIp);
		if (entity == null) {
			EntityResult result = StateServer.getInstance().getPolicyGroupFromSubnetByLomIp(lomIp);
			if (result == null || result.getResult() == null || result.getResult().isEmpty()) {
				LOG.WARN(SPCCommonService.class, "Return value is null.");
				return null;
			} else {
				LOG.DEBUG(SPCCommonService.class, "Trying to find out spc endpoint.");
				return spcEndpoint(result, "spc_fqdn");
			}
		} else { // try to find out the information of spc endpoint from AssetServer
			LOG.DEBUG(SPCCommonService.class, "Trying to find out spc endpoint.");
			return fetchEndpoint(entity, "spc_fqdn");
		}
	}
	
	public static String spcEndpoint(EntityResult result, String name) {
		
		for (Entity entity : result.getResult()) {
			String resId = entity.get("resourceId");
			LOG.DEBUG(SPCCommonService.class, "resource Id of PolicyGroup is " + resId);
			if (resId == null || resId.isEmpty()) {
				entity = StateServer.getInstance().getPolicyGroup(entity.get("_oid"));
				resId = entity.get("resourceId");
				if (resId == null || resId.isEmpty())
					continue;
			}
			String policy = entity.get("policy");
			LOG.DEBUG(SPCCommonService.class, "policy Id of PolicyGroup is " + policy);
			if (policy == null || policy.isEmpty()) {
				LOG.ERROR(SPCCommonService.class, "Policy missing from in CMS.");
				continue;
			}
			String spcEndpoint = parsePolicyGroup(policy, name);
			return spcEndpoint;
		}
		return null;
	}
	
	
	public static String spcEndpoint(Entity entity, String name) {
		String resId = entity.get("resourceId");
		LOG.DEBUG(SPCCommonService.class, "resource Id of PolicyGroup is " + resId);
		if (resId == null || resId.isEmpty()) {
			entity = StateServer.getInstance().getPolicyGroup(entity.get("_oid"));
			resId = entity.get("resourceId");
			if (resId == null || resId.isEmpty()) {
				return null;
			}
		}
		String policy = entity.get("policy");
		LOG.DEBUG(SPCCommonService.class, "policy Id of PolicyGroup is " + policy);
		if (policy == null || policy.isEmpty()) {
			LOG.ERROR(SPCCommonService.class, "Policy missing from in CMS.");
			return null;
		}
		String spcEndpoint = parsePolicyGroup(policy, name);
		return spcEndpoint;				
	}
	
	private static String spcEndPointBylomMacAddressofAsset(String assetid, String name){
		EntityResult assetResult = StateServer.getInstance().asset(null, assetid, SOURCE.CMS);
		if(null != assetResult && assetResult.getTotalNum() == 1){
			Entity asset = assetResult.getSingle();
			String ilomMacAddress = asset.get(StateConstants.MAC);
			LOG.DEBUG(SPCCommonService.class, "try to get spc ep by ilommacadress :"+ilomMacAddress);
			return spcEndPointByMacAddressOfAsset(assetid,ilomMacAddress, name);
			
		}
		return null;
	}
	
	private static String spcEndPointByEth0MacaddressOfAsset(String assetid, String name){
		
		EntityResult assetResult = StateServer.getInstance().asset(null, assetid, SOURCE.CMS);
		if(null != assetResult && assetResult.getTotalNum() == 1){
			Entity asset = assetResult.getSingle();
			String eth0MacAddress = asset.get(StateConstants.ETHMAC);
			LOG.DEBUG(SPCCommonService.class, "try to get spc ep by eth0 :"+eth0MacAddress);
			return spcEndPointByMacAddressOfAsset(assetid,eth0MacAddress, name);
			
			
		}
		return null;
	}
	
	
	public static String spcEndPointByMacAddressOfAsset(String assetid,String address, String name){
		LOG.DEBUG(SPCCommonService.class, "try to get spc ep by mac address :"+address);
		Entity lomSpcEntity = StateServer.getInstance().getPolicyGroupFromSelectedNetworkCtrlSubnetOfAssetId(assetid,address);
		if(null != lomSpcEntity){
			return spcEndpoint(new EntityResult(lomSpcEntity), name);
		}
		return null;
		
	}
	public static String spcEndpoint(Entity result){
		return spcEndpoint(new EntityResult(result), "spc_fqdn");
		
	}
	
	public static String bmcEndpoint(Entity result){
		String ep = spcEndpoint(new EntityResult(result), "bmc_fqdn");
		if (StringUtils.isBlank(ep)) {
			ep = spcEndpoint(new EntityResult(result), "spc_fqdn");
		}
		return ep;
		
	}
	public static String fetchEndpoint(Entity entity, String name) {
		if (!entity.contains("policy")) {
			LOG.ERROR(SPCCommonService.class, "Policy missing");
			return null;
		}
		String policy = entity.get("policy");
		String spcEndpoint = parsePolicyGroup(policy, name);
		return spcEndpoint;
	}
	
	private static String parsePolicyGroup(String str, String name) {
		LOG.DEBUG(SPCCommonService.class, "Policy : " + str + ".");
		if (str==null || str.isEmpty()) {
			return null;
		}
		String[] seperated = str.split(",");
		if (seperated==null || seperated.length==0 || seperated.length==1) {
			LOG.ERROR(SPCCommonService.class, "content invalid formation: " + str);
			return null;
		}
		
		String dhcpType = null;
		if(StringUtils.equalsIgnoreCase(name, "dhcp_fqdn")) {
			for (String item : seperated) {
				if (item.toLowerCase().contains("dhcp_type")) {
					String[] pairs = item.split("=");
					if (pairs==null || pairs.length==0 || pairs.length==1) {
						pairs = item.split("\":\"");
					}
					if (pairs!=null && pairs.length==2) {
						dhcpType = pairs[1];
					}
				}
			}
		}
		for (String item : seperated) {
			if (item.toLowerCase().contains(name)) {
				
				String[] pairs = item.split("=");
				if (pairs==null || pairs.length==0 || pairs.length==1) {
					pairs = item.split("\":\"");
					if (pairs==null || pairs.length==0 || pairs.length==1) {
						LOG.ERROR(SPCCommonService.class, "content invalid formation: " + item);
						return null;
					}
				}
				String val = pairs[1];
				if (val!=null && !val.isEmpty()) {
					String ep = null;
					if (val.endsWith(",") || val.endsWith("\"") || val.endsWith("'")) // if val ends with invalid letter
						ep = val.substring(0, val.length()-1);
					else 
						ep = val;
					if (!ep.startsWith("http")) 
						ep = "https://" + ep;
					if (!ep.endsWith("8443") && !ep.endsWith("8443/")) 
						ep = ep + ":8443";
					LOG.INFO(SPCCommonService.class, "Endpoint is " + ep);
					if(StringUtils.containsIgnoreCase(dhcpType, "kea")) {
						ep="kea>>"+ep;
					}
					return ep;
				}
			}
		}
		LOG.ERROR(SPCCommonService.class, "foremanfqdn missing from " + str);
		return null;
	}
	
	protected String findEndpoint(BMC bmc,String address, String name) {
		String ep = spcEndpointByAssetId(bmc.getAssetId(),address, name);
		if(StringUtils.isBlank(ep) && !StringUtils.containsIgnoreCase(name, "spc")) {
			ep = spcEndpointByAssetId(bmc.getAssetId(),address, "spc_fqdn");
		}
		return ep;
	}
	
	
}