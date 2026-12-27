package com.ebay.cloud.reparo.multisku.validators;

import java.util.List;

import org.apache.commons.lang3.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport.FAULT;
import com.ebay.cloud.reparo.diagnostics.FaultReport.STATUS;
import com.ebay.cloud.reparo.multisku.FactsEnum;
import com.ebay.cloud.reparo.multisku.SKUHelper;
import com.ebay.cloud.reparo.multisku.SKUReport;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

public class GPUValidator extends Validator {

	public GPUValidator() {
		
	}

	@Override
	public STATUS validate(SKUReport report, Entity yamlEntity, Entity skuInfo, Entity odbattributes,
			Entity payloadattributes, Entity m_status, boolean reportFault) {
		String gpu = yamlEntity.contains(FactsEnum.GPU_KEYWORD.getKey()) ? yamlEntity.get(FactsEnum.GPU_KEYWORD.getKey()) : null;
		String gpuCount = yamlEntity.contains(FactsEnum.GPU_COUNT.getKey()) ? (StringUtils.equalsIgnoreCase(yamlEntity.get(FactsEnum.GPU_COUNT.getKey()) , "0") ? null : yamlEntity.get(FactsEnum.GPU_COUNT.getKey())): null;
		String gpuDeviceId = yamlEntity.contains(FactsEnum.GPU_DEVICE_ID.getKey()) ? yamlEntity.get(FactsEnum.GPU_DEVICE_ID.getKey()) : null;
		
		if (StringUtils.isNotBlank(gpu)) {
			addAttributes(payloadattributes, FactsEnum.GPU_KEYWORD.getKey(), "true");
		}
		if(StringUtils.isNotBlank(gpuCount)) {
			addAttributes(payloadattributes, FactsEnum.GPU_COUNT.getKey(), gpuCount);
		}
		if(StringUtils.isNotBlank(gpuDeviceId)) {
			addAttributes(payloadattributes, FactsEnum.GPU_DEVICE_ID.getKey(), gpuDeviceId);
		}
		String sku = skuInfo.getName();
		String skuWisbPropertyExistKey = String.format("%s.%s", sku, FactsEnum.GPU_KEYWORD.getKey());
		String skuWisbPropertyCountKey = String.format("%s.%s", sku, FactsEnum.GPU_COUNT.getKey());
		String skuWisbPropertyTypeKey = String.format("%s.%s", sku,FactsEnum.GPU_DEVICE_ID.getKey());
		
		String gpuWisb = PaasContext.getProperty(skuWisbPropertyExistKey);
		String gpuCountWisb = PaasContext.getProperty(skuWisbPropertyCountKey);
		String gpuDeviceIdWisb = PaasContext.getProperty(skuWisbPropertyTypeKey);
		
		try {
			JsonParser jParser = new JsonParser();
			Entity skuconfig = SKUHelper.getSkuConfiguration(sku);
			if(skuconfig!=null) {
				List<Entity> eList = skuconfig.getChildren("ComponentConfigurations");
				if(eList!=null) {
					for(Entity e: eList) {
						if(StringUtils.equalsIgnoreCase(e.getName(), sku+"-GPU")) {
							List<Entity> cpDetails = e.getChildren("configurationDetails");
							if (null != cpDetails && cpDetails.size() != 0) {
								for (Entity it : cpDetails) {
									String detail = it.get("value");
									if (StringUtils.isNotBlank(detail)) {										
										JsonObject cpDetailsJsonObject = jParser.parse(detail).getAsJsonObject();																				
										gpuWisb = cpDetailsJsonObject.get("nvidia_3d_controller").getAsString();
										gpuCountWisb = cpDetailsJsonObject.get("nvidia_3d_count").getAsString();
										gpuDeviceIdWisb = cpDetailsJsonObject.get("nvidia_3d_type").getAsString();										
									}
								}
							}
						}
					}
				}
			}
			
		}catch(Exception ignore) {}
		
		if(StringUtils.equalsIgnoreCase(gpu, gpuWisb)  && 
				StringUtils.equalsIgnoreCase(gpuCount, gpuCountWisb) &&
				(StringUtils.equalsIgnoreCase(gpuDeviceIdWisb, gpuDeviceId) || StringUtils.containsIgnoreCase(gpuDeviceIdWisb, gpuDeviceId))) {
			if(StringUtils.isNotBlank(gpuWisb)) {
				addAttributes(odbattributes, FactsEnum.GPU_KEYWORD.getKey(), gpuWisb);
				addAttributes(odbattributes, FactsEnum.GPU_COUNT.getKey(), gpuCountWisb);
				addAttributes(odbattributes, FactsEnum.GPU_DEVICE_ID.getKey(), gpuDeviceIdWisb);
			}
			return STATUS.OK;
		} else {
			if (reportFault) {
				report.addFault(FAULT.GPU, "payload_failure", "GPU not matched",
                        "GPU not matched");
			}
		}
		if(StringUtils.isNotBlank(PaasContext.getProperty(skuWisbPropertyExistKey))) {
			addAttributes(odbattributes, FactsEnum.GPU_KEYWORD.getKey(),PaasContext.getProperty(skuWisbPropertyExistKey));
			addAttributes(odbattributes, FactsEnum.GPU_COUNT.getKey(), PaasContext.getProperty(skuWisbPropertyCountKey));
			addAttributes(odbattributes, FactsEnum.GPU_DEVICE_ID.getKey(), PaasContext.getProperty(skuWisbPropertyTypeKey));
		}
		return STATUS.DOWN;
	}

}
