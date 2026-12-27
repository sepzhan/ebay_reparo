package com.ebay.cloud.reparo.multisku.validators;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;
import org.apache.commons.lang3.StringUtils;


import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.diagnostics.FaultReport.STATUS;
import com.ebay.cloud.reparo.multisku.FactsEnum;
import com.ebay.cloud.reparo.multisku.SKUManager;
import com.ebay.cloud.reparo.multisku.SKUReport;
import com.ebay.cloud.reparo.multisku.validators.ProcessorValidator.AssetProcessor;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.util.LOG;


public class HardwareModelValidator extends Validator{
    private Entity m_hardwareModel;
    
    @Override
    public STATUS validate(SKUReport report, Entity yamlEntity, Entity skuInfo, 
            Entity odbattributes, Entity payloadattributes, final Entity m_status, boolean reportFault) {
        LOG.INFO(this, "SkuReport - validating hwmodel");
        String manufacturer = yamlEntity.contains(FactsEnum.Manufacturer.getKey()) ? 
                yamlEntity.get(FactsEnum.Manufacturer.getKey()) : "";
        String productName = yamlEntity.contains(FactsEnum.ProductName.getKey()) ? 
                yamlEntity.get(FactsEnum.ProductName.getKey()) : "";
        String raidCtrlCount = yamlEntity.contains(FactsEnum.RAID_COUNT.getKey()) ? 
                yamlEntity.get(FactsEnum.RAID_COUNT.getKey()) : "";
        addAttributes(payloadattributes, "manufacturer", manufacturer);
        addAttributes(payloadattributes, "productName", productName);
        addAttributes(payloadattributes, "raidctrlCount", raidCtrlCount);

        if(StringUtils.isBlank(manufacturer) || StringUtils.isBlank(productName)) {
            report.addFault(FaultReport.FAULT.SKU, 
                    "payload_failure", "Incorrect payload.",
                    "Payload doesnt have one of these (manufacturer | productName | raidctrlcount | processor).");
            return FaultReport.STATUS.DOWN;
        }
        try {
			
            if (skuInfo == null) {
                EntityResult result = SKUManager.getInstance().loadSKUInfo(false);
                LOG.INFO(this, "SkuReport - size of SKU's loaded from CMS " + result.getTotalNum());
                for (Entity sku : result.getResult()) {                   
                    Entity tempSKUInfo = sku;
                    if (StringUtils.isBlank(raidCtrlCount)) {
                        raidCtrlCount = "0";
                    }
                    // CLCM-5430 DELL INC.
                    LOG.DEBUG(this, String.format("manufacturer %s:%s, productname %s:%s, raidctrl %s:%s", manufacturer, tempSKUInfo.get(StateConstants.MANUFACTURER), 
                    		productName, tempSKUInfo.get(StateConstants.PRODUCT_NAME),
                    		raidCtrlCount,tempSKUInfo.get(StateConstants.RAID_CTRL_COUNT) ));
                    if (StringUtils.isNotBlank(tempSKUInfo.get(StateConstants.MANUFACTURER)) && manufacturer.contains(tempSKUInfo.get(StateConstants.MANUFACTURER)) &&
                        StringUtils.isNotBlank(tempSKUInfo.get(StateConstants.PRODUCT_NAME)) && productName.equalsIgnoreCase(tempSKUInfo.get(StateConstants.PRODUCT_NAME))  &&  
                        StringUtils.isNotBlank(tempSKUInfo.get(StateConstants.RAID_CTRL_COUNT)) &&  raidCtrlCount.equalsIgnoreCase(tempSKUInfo.get(StateConstants.RAID_CTRL_COUNT))) {
                    	LOG.DEBUG(this, "possbile matched sku " + tempSKUInfo.getName());
                        report.clearFault();
                        //validate payload
                        PayloadValidator payloadValidator = new PayloadValidator();
                        STATUS payload = payloadValidator.validate(report, yamlEntity,
                                tempSKUInfo, odbattributes, payloadattributes, m_status, true);
                        //validate processor
                        ProcessorValidator processorValidator = new ProcessorValidator();
                        STATUS processor = processorValidator.validate(report, yamlEntity,
                                tempSKUInfo, odbattributes, payloadattributes, m_status, false);
                        
                        //validate interface
                        InterfaceSpeedValidator interfaceSpeedValidator = new InterfaceSpeedValidator();
                        STATUS validateInteraceSpeed = interfaceSpeedValidator.validate(report, yamlEntity, 
                                tempSKUInfo, odbattributes, payloadattributes, m_status, true);
                        
                        //validate bios
                        BIOSValidator biosValidator = new BIOSValidator();
                        STATUS bios = biosValidator.validate(report, yamlEntity,
                                tempSKUInfo, odbattributes, payloadattributes, m_status, (true && !StringUtils.startsWithIgnoreCase(tempSKUInfo.getName(), "HA")));
                        
                        //validate bmc
                        BMCValidator bmcValidator = new BMCValidator();
                        STATUS bmc = bmcValidator.validate(report, yamlEntity, 
                                tempSKUInfo, odbattributes, payloadattributes, m_status, (true && !StringUtils.startsWithIgnoreCase(tempSKUInfo.getName(), "HA")));
                        
                        //validate raid
                        STATUS raid  = null;
                        if(JbodRAIDValidator.isJBODSku(tempSKUInfo) && JbodRAIDValidator.isJbodYaml(yamlEntity)){
                        	LOG.DEBUG(HardwareModelValidator.class, "validate jbod sku:"+tempSKUInfo.getName());
                        	JbodRAIDValidator raidValidator = new JbodRAIDValidator();
                        	raid = raidValidator.validate(report, yamlEntity, 
                                    tempSKUInfo, odbattributes, payloadattributes, m_status, (true && !StringUtils.startsWithIgnoreCase(tempSKUInfo.getName(), "HA")));
                        	
                        }else{
                        	LOG.DEBUG(HardwareModelValidator.class, "validate normal sku:"+tempSKUInfo.getName());
                        	RAIDValidator raidValidator = new RAIDValidator();
                        	raid = raidValidator.validate(report, yamlEntity, 
                                    tempSKUInfo, odbattributes, payloadattributes, m_status, (true && !StringUtils.startsWithIgnoreCase(tempSKUInfo.getName(), "HA")));
                        	if(PaasContext.getBooleanProperty("enable.sku.storage.validate", false)){
                        		if(STATUS.OK.toString().equals(raid.toString()) && null != raidValidator.isSkuDiskComponentValidate(tempSKUInfo)){
                            		LOG.INFO(this, "validate sku disk component " + tempSKUInfo.getName());
                                 	raid = raidValidator.differentiateSkuByDiskComponent(yamlEntity, tempSKUInfo, raidValidator.isSkuDiskComponentValidate(tempSKUInfo) , false);
                                 }
                        	}
                        	 
                        }
                        
                        //validate GPU
                        GPUValidator gpuValidator = new GPUValidator();
                        STATUS gpu = gpuValidator.validate(report, yamlEntity, tempSKUInfo, odbattributes, payloadattributes, m_status, reportFault);
                        
                       LOG.DEBUG(this, String.format("payload : %s, process: %s, bios:%s, validateInteraceSpeed:%s, bmc:%s,raid:%s,gpu:%s", 
                    		   payload, processor, bios,validateInteraceSpeed,bmc,raid,gpu));
                        if(validateProcessor(tempSKUInfo, yamlEntity) && STATUS.OK.toString().equals(payload.toString()) &&
                                STATUS.OK.toString().equals(processor.toString()) &&
                                STATUS.OK.toString().equals(bios.toString()) &&
                                STATUS.OK.toString().equals(validateInteraceSpeed.toString()) &&
                                STATUS.OK.toString().equals(bmc.toString()) &&
                                STATUS.OK.toString().equals(raid.toString()) &&
                                STATUS.OK.toString().equals(gpu.toString())) {
                        	try {
                        		LOG.INFO(this, "SkuReport - sku from payload is "+yamlEntity.get("sku"));
	                        	if(StringUtils.containsIgnoreCase(yamlEntity.get("sku"),"ECP_FLEX6G11") && StringUtils.containsIgnoreCase(sku.getName(),"ECP_FLEX3G11")) {
	                        		LOG.INFO(this, "SkuReport - skip to choose "+sku.getName()+" as ECP_FLEX6G11 detected");
	                        		continue;
	                        	}
                        	}catch(Exception ignore) {}
                        
                            LOG.INFO(this, "SkuReport -  Successfully matched with sku " + sku);
                            this.setHardwareModel(sku);
                            skuInfo = sku;
                            addAttributes(odbattributes, "manufacturer", skuInfo.get(StateConstants.MANUFACTURER));
                            addAttributes(odbattributes, "productName", skuInfo.get(StateConstants.PRODUCT_NAME));
                            addAttributes(odbattributes, "raidctrlCount",  skuInfo.get(StateConstants.RAID_CTRL_COUNT));
                            m_status.set("validatepayload", payload.toString());
                            m_status.set("processor", processor.toString());
                            m_status.set("interfacespeed", validateInteraceSpeed.toString());
                            m_status.set("bios", bios.toString());
                            m_status.set("bmc", bmc.toString());
                            m_status.set("raid", raid.toString());
                            if (StringUtils.isNotBlank(yamlEntity.get(FactsEnum.GPU_KEYWORD.getKey())) ) {
                            	m_status.set("gpu", gpu.toString());
                            }
                            break;  
                        }                                            
                    }
                }
            } else {
            	LOG.INFO(HardwareModelValidator.class, "sku exists");
                if (manufacturer.contains(skuInfo.get(StateConstants.MANUFACTURER)) &&
                        productName.equalsIgnoreCase(skuInfo.get(StateConstants.PRODUCT_NAME))) {
                    
                    addAttributes(odbattributes, "manufacturer", skuInfo.get(StateConstants.MANUFACTURER));
                    addAttributes(odbattributes, "productName", skuInfo.get(StateConstants.PRODUCT_NAME));                    
                    LOG.INFO(HardwareModelValidator.class, "HW MODEL OK");
                    
                    if(raidCtrlCount.equalsIgnoreCase(skuInfo.get(StateConstants.RAID_CTRL_COUNT))){
                    	addAttributes(odbattributes, "raidctrlCount",  skuInfo.get(StateConstants.RAID_CTRL_COUNT));
                    }else {
                    	report.addFault(FaultReport.FAULT.PAYLOAD, 
                                "payload_failure", "Payload did not match with ODB/CMS data.",
                                "Payload hardware details(raidctrlcount) did not match with ODB/CMS hardware model.");                         
                        return FaultReport.STATUS.DOWN;
                    }                    
                    return FaultReport.STATUS.OK;
                }else{
                	report.addFault(FaultReport.FAULT.SKU, 
                            "payload_failure", "Payload did not match with ODB/CMS data.",
                            "Payload hardware details(manufacturer/productname) did not match with ODB/CMS hardware model.");                     
                    return FaultReport.STATUS.DOWN;
                }
                
            }
            if (skuInfo != null) {
                return FaultReport.STATUS.OK;
            }
            
        } catch (Exception ex) {            
              LOG.ERROR(this, ex,"Exception while trying to validate the hardware model " + ex);
              report.addFault(FaultReport.FAULT.PAYLOAD, 
                      "payload_failure", "Exception while validating the hardware model.",
                      "Exception while validating the hardware model(manufacturer,productname, raidctrlcount and processor)."); 
              return FaultReport.STATUS.DOWN;
        }
        report.addFault(FaultReport.FAULT.PAYLOAD, 
                "payload_failure", "Payload did not match with ODB/CMS data.",
                "Payload hardware details(manufacturer/productname/raidctrlcount/processor) did not match with ODB/CMS hardware model."); 
        
        return FaultReport.STATUS.DOWN;
    }
    
    public Entity getHardwareModel() {
        return this.m_hardwareModel;
    }

    public void setHardwareModel(Entity hardwareModel) {
        this.m_hardwareModel = hardwareModel;
    }
    
    public boolean validateProcessor(Entity skuInfo, Entity yamlEntity) {
        String wisbProcessors = skuInfo.contains(StateConstants.PROCESSORS) ? 
                skuInfo.get(StateConstants.PROCESSORS) : "";
        if (StringUtils.isBlank(wisbProcessors)) {
            return true;
        }
        List<String> processorsList = PayloadValidatorUtil.tokenizeString(wisbProcessors, ",");    
        List<String> payloadProcessorList = new ArrayList<String>();
        ProcessorValidator procValidator = new ProcessorValidator();
        List<AssetProcessor> assetProcessors = procValidator.getProcessors(yamlEntity); 
        for (AssetProcessor processor : assetProcessors) {
            for (String wisbProcessor : processorsList) {
                wisbProcessor = wisbProcessor.replaceAll("\\s", "");
                if(processor.getProcessorDetails() != null) {
                    payloadProcessorList.add(processor.getProcessorDetails());
                    if(wisbProcessor.equalsIgnoreCase(
                            processor.getProcessorDetails().replaceAll("\\s", ""))) {
                        return true;
                    }
                } else {
                    return true;  
                }
            }
        }
        return false;
    }
    
    
}
