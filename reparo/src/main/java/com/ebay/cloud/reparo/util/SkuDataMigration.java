package com.ebay.cloud.reparo.util;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import org.apache.commons.lang3.StringUtils;

import com.ebay.cloud.cms.typsafe.entity.ICMSEntity;
import com.ebay.cloud.cms.typsafe.service.CMSClientContext;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.cms.CMSClient;
import com.ebay.cloud.reparo.cms.CMSUpdate;
import com.ebay.cloud.reparo.cms.cmsmodel.ComponentConfiguration;
import com.ebay.cloud.reparo.multisku.SKUManager;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;

import net.sf.json.JSONArray;
import net.sf.json.JSONObject;



public class SkuDataMigration {

	public static EntityResult loadSku(){
		
		EntityResult skuconfigList = null;
		try {
			skuconfigList = SKUManager.getInstance().loadSKUInfo(true);
		} catch (Exception e) {
			LOG.ERROR(SkuDataMigration.class, "exception happens when loading skus from CMS "+e);
		}
		return skuconfigList;
	}
	
	public static boolean migrationData() throws Exception{
		
		EntityResult skuResult = loadSku();
		boolean success = true;
		
		CMSClient client = StateServer.getInstance().getCMSManager().getOnboardAuth();
		CMSClientContext cmsClientContext = new CMSClientContext();
		cmsClientContext.setComment("_onboardmgr@ebay.com:reparo - " + "migrate old data to componentConfigruation");
		cmsClientContext.setUser("_onboardmgr");
		List<String> failedSkus = new ArrayList<>();
		if(null != skuResult && skuResult.getTotalNum() > 0){
			int size = skuResult.getTotalNum();
			List<Entity> skus = skuResult.getResult();
			for(int index = 0; index < size;index ++){
				try {
					Entity skuEntity = skus.get(index);
					String skuName = skuEntity.getName();
					String componetsString = skuEntity.get("configurations");
					
					ICMSEntity skuconfigurationentity = CMSUpdate.getSkuConfiguration(skuEntity.getName());
					
					LOG.INFO(SkuDataMigration.class, "trans sku:"+skuName+" start");
					if(StringUtils.isNotBlank(componetsString)){
						JSONArray componets = JSONArray.fromObject(componetsString);
						if(!componets.isEmpty()){
							LOG.INFO(SkuDataMigration.class, "sku alreay trans,no need to update");
							continue;
							
						}
						
					}
					List<ComponentConfiguration> componentConfigurations = new ArrayList<>();
					
					String bios = skuEntity.get(StateConstants.BIOS_VERSIONS);
					if(StringUtils.isNotBlank(bios)){
						ComponentConfiguration biosComponent = new ComponentConfiguration();
						biosComponent.setResourceId(skuName+"-"+"BIOS");
						biosComponent.setComponent("BIOS");
						biosComponent.setConfigurationDetails(CMSUpdate.getJSON(transVersion(bios)));
						componentConfigurations.add(biosComponent);
					}
					
					String bmc = skuEntity.get(StateConstants.BMC_VERSIONS);
					if(StringUtils.isNotBlank(bmc)){
						ComponentConfiguration bmcComponent = new ComponentConfiguration();
						bmcComponent.setResourceId(skuName+"-"+"BMC");
						bmcComponent.setComponent("BMC");
						bmcComponent.setConfigurationDetails(CMSUpdate.getJSON(transVersion(bmc)));
						componentConfigurations.add(bmcComponent);
					}
					String raidctrlversion = skuEntity.get(StateConstants.RAID_CTRL_VERSIONS);
					if(StringUtils.isNotBlank(raidctrlversion)){
						ComponentConfiguration raidComponent = new ComponentConfiguration();
						raidComponent.setResourceId(skuName+"-"+"RAID");
						raidComponent.setComponent("RAID");
						JSONObject componentConfiguration = JSONObject.fromObject(transVersion(raidctrlversion));
						
						String raidctrls = skuEntity.get(StateConstants.RAID_CTRL_RAIDLEVELS);
						if(StringUtils.isNotBlank(raidctrls)){
							componentConfiguration.put("raidLevel", transRaidCtrls(raidctrls));
						}
						
						
						String raidCtrlDevice = skuEntity.get(StateConstants.RAID_CTRL_DEVICE);
						if(StringUtils.isNotBlank(raidCtrlDevice)){
							JSONObject raidDetails = new JSONObject();
							JSONObject raidCtrlDeviceJSONObject = JSONObject.fromObject(raidCtrlDevice);
							Integer logicalDiskCount = Integer.parseInt(skuEntity.get( StateConstants.LOGICAL_DISC_COUNT));
							Iterator<String> raidKeyItertor = raidCtrlDeviceJSONObject.keys();
							while(raidKeyItertor.hasNext()){
								String key = raidKeyItertor.next();
								if(key.contains("TotalLogicalDiskSize")){
									String value = raidCtrlDeviceJSONObject.getString(key);
									String[] raid_totalDiskSize  = key.split("_");
									if(raid_totalDiskSize.length > 2){
										for(String rString : raid_totalDiskSize){
											if(!rString.contains("TotalLogicalDiskSize")){
												JSONObject detail = new JSONObject();
												detail.put("totalLogicDiskSize", value);
												detail.put("logicalDiskCount", logicalDiskCount);
												raidDetails.put(rString, detail);
											}
										}
										
									}else if(raid_totalDiskSize.length == 2){
										JSONObject detail = new JSONObject();
										detail.put("totalLogicDiskSize", value);
										detail.put("logicalDiskCount", logicalDiskCount);
										String raid = raid_totalDiskSize[0];
										raidDetails.put(raid, detail);
										
									}else{
										LOG.INFO(SkuDataMigration.class, "incorrect raiddevice format");
									}
								}
							}
							if(!raidDetails.isEmpty()){
								JSONObject raidlevel = componentConfiguration.getJSONObject("raidLevel");
								if(null != raidlevel){
									raidlevel.put("details", raidDetails);
								}
								componentConfiguration.put("raidLevel", raidlevel);
							
							}
						}
						
						
						raidComponent.setConfigurationDetails(CMSUpdate.getJSON(componentConfiguration.toString()));
						componentConfigurations.add(raidComponent);
					}
					skuconfigurationentity.setFieldValue("configurations", componentConfigurations);
					
					client.updateEntity(skuconfigurationentity, cmsClientContext);
					
					LOG.INFO(SkuDataMigration.class, "trans sku:"+skuName+" finish");
					
				} catch (Exception e) {
					failedSkus.add(skus.get(index).getName());
					LOG.ERROR(SkuDataMigration.class, "trans error "+e);
					success = false;
				}
				
			}
		}
		
		LOG.INFO(SkuDataMigration.class, "failed sku list:"+StringUtils.join(failedSkus, ","));
		return success;	
	}
	
	
	private static String transVersion(String source){
		
		JSONObject result = new JSONObject();
		JSONObject versionJSONObject = JSONObject.fromObject(source);
		String defaultVersion = versionJSONObject.getString("latestversion");
		String acceptVersions = versionJSONObject.getString("versions");
		JSONObject firmwareVersion = new JSONObject();
		firmwareVersion.put("accept", acceptVersions);
		firmwareVersion.put("default", defaultVersion);
		result.put("firmwareVersion", firmwareVersion);
		
		return result.toString();
	}
	
	private static String transRaidCtrls(String source){
		JSONObject raidlevel = new JSONObject();
		raidlevel.put("accept", source);
		return raidlevel.toString();
	}
	
}
