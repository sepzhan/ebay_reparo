package com.ebay.cloud.reparo.multisku;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.sf.json.JSONObject;

import org.apache.commons.lang3.StringUtils;
import org.jsoup.helper.Validate;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.multisku.validators.InterfaceSpeedValidator;
import com.ebay.cloud.reparo.multisku.validators.PayloadValidatorUtil;
import com.ebay.cloud.reparo.multisku.validators.ProcessorValidator;
import com.ebay.cloud.reparo.multisku.validators.ProcessorValidator.AssetProcessor;
import com.ebay.cloud.reparo.multisku.validators.RAIDValidator;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.util.ConverterUtils;
import com.ebay.cloud.reparo.util.LOG;

public class SKUUtil {
    public static void loadSKUInfo() {
        try {
            SKUManager.getInstance().loadSKUInfo(true);
            LOG.DEBUG(SKUUtil.class, "SKU information reloaded.");
        } catch (Exception e) {
            LOG.ERROR(SKUUtil.class, e, "Failure loading SKU information");
        }
    }

    public Entity buildSkuFromFacts(String payload) {
        if (StringUtils.isBlank(payload)) {
            LOG.WARN(this, "payload cannot be null");
            return null;
        }
        Entity payloadattributes = new Entity("payloadatt", "payload", "payloadattr");
        try {
        	EntityResult yamlEntityResult = ConverterUtils.convertYaml(payload, null);
            Validate.isTrue(yamlEntityResult.getTotalNum() == 1, "Invalid number of yaml entities");
            Entity yamlEntity = yamlEntityResult.getSingle();
            Entity raidattributes = mapraidctr(yamlEntity);

            //skuconfig
            String biosversion = yamlEntity.contains(FactsEnum.BIOS_VERSION.getKey()) ?
                yamlEntity.get(FactsEnum.BIOS_VERSION.getKey()) : "";
            if (biosversion != null && biosversion.length() > 0) {
                biosversion = convertVersionsToJson(biosversion);
            }
            addAttributes(payloadattributes, StateConstants.BIOS_VERSIONS, biosversion);

            String bmcversion = yamlEntity.contains(FactsEnum.BMC_VERSION.getKey()) ?
                yamlEntity.get(FactsEnum.BMC_VERSION.getKey()) : "";
            if (bmcversion != null && bmcversion.length() > 0) {
                bmcversion = convertVersionsToJson(bmcversion);
            }
            addAttributes(payloadattributes, StateConstants.BMC_VERSIONS, bmcversion);

            String raidctrlversion = raidattributes.contains(StateConstants.RAID_CTRL_VERSIONS) ?
                raidattributes.get(StateConstants.RAID_CTRL_VERSIONS) : "";
            String raidlatestversion = raidattributes.contains("latestraidversion") ?
                    raidattributes.get("latestraidversion") : "";
            if (raidctrlversion != null && raidctrlversion.length() > 0) {
                raidctrlversion = raidCtrlVersionToJson(raidctrlversion, raidlatestversion);
            }
            addAttributes(payloadattributes, StateConstants.RAID_CTRL_VERSIONS, raidctrlversion);

            String raidctrlraidlevel = raidattributes.contains(StateConstants.RAID_CTRL_RAIDLEVELS) ?
                raidattributes.get(StateConstants.RAID_CTRL_RAIDLEVELS).replace("[", "").replace("]", ""): "";
            addAttributes(payloadattributes, StateConstants.RAID_CTRL_RAIDLEVELS, raidctrlraidlevel);

            //ServerHWModel
            String logicaldiskcount = yamlEntity.contains(FactsEnum.Disk_count.getKey()) ?
                yamlEntity.get(FactsEnum.Disk_count.getKey()) : "";
            addAttributes(payloadattributes, StateConstants.LOGICAL_DISC_COUNT, logicaldiskcount);
            String manufacturer = yamlEntity.contains(FactsEnum.Manufacturer.getKey()) ?
                yamlEntity.get(FactsEnum.Manufacturer.getKey()) : "";
            addAttributes(payloadattributes, StateConstants.MANUFACTURER, manufacturer);
            String metadiskcount = yamlEntity.contains(FactsEnum.MetaDisk_count.getKey()) ?
                yamlEntity.get(FactsEnum.MetaDisk_count.getKey()) : "0";
            addAttributes(payloadattributes, StateConstants.META_DISC_COUNT, metadiskcount);
            String raidctrlcount = yamlEntity.contains(FactsEnum.RAID_COUNT.getKey()) ?
                yamlEntity.get(FactsEnum.RAID_COUNT.getKey()) : "0";
            addAttributes(payloadattributes, StateConstants.RAID_CTRL_COUNT, raidctrlcount);
            String productname = yamlEntity.contains(FactsEnum.ProductName.getKey()) ?
                yamlEntity.get(FactsEnum.ProductName.getKey()) : "0";
            addAttributes(payloadattributes, StateConstants.PRODUCT_NAME, productname);
            String processor = getProcessor(yamlEntity).toString().replaceAll("\\s+", " ")
                .replace("[", "").replace("]", "");
            addAttributes(payloadattributes, StateConstants.PROCESSORS, processor);
            String raidctrldevice = getRaidCtrlDevice(raidattributes, yamlEntity);
            addAttributes(payloadattributes, StateConstants.RAID_CTRL_DEVICE, raidctrldevice);
            String nicspeed = getNicSpeed(yamlEntity);
            addAttributes(payloadattributes, StateConstants.NIC_SPEEDS, nicspeed);

            //serversku
            String memorytotal = yamlEntity.contains(FactsEnum.Memory.getKey()) ?
                yamlEntity.get(FactsEnum.Memory.getKey()) : "";
            addAttributes(payloadattributes, StateConstants.MEMORY_TOTAL, memorytotal);
            String niccount = yamlEntity.contains((FactsEnum.Interface_count.getKey())) ?
                yamlEntity.get(FactsEnum.Interface_count.getKey()) : "";
            addAttributes(payloadattributes, StateConstants.NIC_COUNT, niccount);
            String phyprocessorcount = yamlEntity.contains(FactsEnum.PhysicalProcessor_count.getKey()) ?
                yamlEntity.get(FactsEnum.PhysicalProcessor_count.getKey()) : "";
            addAttributes(payloadattributes, StateConstants.PHYSICAL_PROCESSOR_COUNT, phyprocessorcount);
            String phydiskcount = yamlEntity.contains(FactsEnum.Disk_count.getKey()) ?
                yamlEntity.get(FactsEnum.Disk_count.getKey()) : "";
            addAttributes(payloadattributes, StateConstants.PHYSICAL_DISCS_COUNT, phydiskcount);
            String processorcount = yamlEntity.contains(FactsEnum.Processor_count.getKey()) ?
                yamlEntity.get(FactsEnum.Processor_count.getKey()) : "";
            addAttributes(payloadattributes, StateConstants.PROCESSOR_COUNT, processorcount);
            addDiskAttribute(payloadattributes,yamlEntity);

            return payloadattributes;
        } catch (Exception e) {
            LOG.ERROR(this, e, "Failure builiding sku from facts.yaml: " + e.getMessage());
        }
        return null;
    }

    private String convertVersionsToJson(String version) {
        if (version != null && version.length() > 0) {
            version = "{\"latestversion\":\"" + version + "\",\"versions\":\"" + version + "\"}";
        }
        return version;
    }
    
    private void addDiskAttribute(Entity payloadattributes,Entity yamlEntity){
    	String diskcount = yamlEntity.contains(FactsEnum.Disk_count.getKey()) ?
                yamlEntity.get(FactsEnum.Disk_count.getKey()) : "";
        addAttributes(payloadattributes, FactsEnum.Disk_count.getKey(), yamlEntity.get(FactsEnum.Disk_count.getKey()));       
        if(StringUtils.isNotBlank(diskcount)){
        	try {
				int count = Integer.valueOf(diskcount);
				for(int i = 1; i<= count ;i++){
					String attrName = String.format(FactsEnum.Disk_size.getKey(), i);
					addAttributes(payloadattributes, attrName, yamlEntity.get(attrName));
				}
			} catch (Exception e) {
				
			}
        }
    }
    
    private String raidCtrlVersionToJson(String version, String latestversion) {
        if (version != null && version.length() > 0) {
        	String v1 = version.replace("[", "").replace("]", "");
            version = "{\"latestversion\":\"" + latestversion + "\",\"versions\":\"" + v1 + "\"}";
        }
        return version;
    }

    public static Entity mapraidctr(Entity yamlEntity) {
        Entity payloadattributes = new Entity(Entity.MULTISKU_SERVICE, "payload", "payload");
        List < Map < String, String >> raidControllers = PayloadValidatorUtil.getRaidControllers(yamlEntity);
	    if (raidControllers != null && raidControllers.size() > 0) {
	        Set < String > raidlevel = new HashSet < String > ();
	        Set <String> raidversion = new HashSet<String> ();
	        String latestRaidVersion = null;
	        for (int index = 0; index < raidControllers.size(); index++) {
	            int ldIndex = 0;
	            Map < String, String > raidDetailMap = raidControllers.get(index);
	            //match raid controller device
	            String raidCtrlDevice = raidDetailMap.get(String.format(FactsEnum.RAID_device.getKey(), index + 1));
	            addAttributes(payloadattributes, String.format(FactsEnum.RAID_device.getKey(), index + 1), raidCtrlDevice);
	            if (!StringUtils.isBlank(raidCtrlDevice)) {
	                if (raidCtrlDevice != null) {
	                    String raidPhyDiskCount = raidDetailMap.get(String.format(FactsEnum.RAIDCTRL_PD_COUNT.getKey(),
	                        index + 1));
	                    addAttributes(payloadattributes, String.format(FactsEnum.RAIDCTRL_PD_COUNT.getKey(),
	                            index + 1), raidPhyDiskCount);
	                }
	            }
	
	            //match raid controller version
	            String raidCtrlVersion = raidDetailMap.get(String.format(FactsEnum.RAID_version.getKey(), index +
	                1));
	            raidversion.add(raidCtrlVersion);
	            //update the latest raid version
	            latestRaidVersion = raidCtrlVersion;
	            addAttributes(payloadattributes, "latestraidversion", latestRaidVersion);
	            
	
	            //match raid controller levels
	           // String raidLdCount = raidDetailMap.get(String.format(FactsEnum.RAIDCTRL_LD_COUNT.getKey(), index +
	               // 1));
	            raidlevel.add(raidDetailMap.get(String.format(FactsEnum.RAIDCTRL_RAID_LEVEL.getKey(), index + 1,
	                ldIndex + 1)));
	            ldIndex++;
	        }
	        if (raidlevel != null && raidlevel.size() > 0) {
	            addAttributes(payloadattributes, StateConstants.RAID_CTRL_RAIDLEVELS, raidlevel.toString());
	        }
	        if (raidversion != null && raidversion.size()>0) {
	        	addAttributes(payloadattributes, StateConstants.RAID_CTRL_VERSIONS, raidversion.toString());
	        }
	    }

        return payloadattributes;
    }

    public static void addAttributes(Entity e, String attrName, String attrValue) {
        e.set(attrName, attrValue);
    }

    public Set<String> getProcessor(Entity yamlEntity) {
        Set<String> payloadProcessorSet = new HashSet<String>();
        ProcessorValidator pv = new ProcessorValidator();
        List <AssetProcessor> assetProcessors = pv.getProcessors(yamlEntity);
        for (AssetProcessor processor: assetProcessors) {
            if (processor.getProcessorDetails() != null) {
                payloadProcessorSet.add(processor.getProcessorDetails());
            }
        }
        return payloadProcessorSet;
    }
    
    public static String getRaidCtrlDevice(Entity raidattributes, Entity yamlEntity) {
    	JSONObject obj = new JSONObject();
    	List < Map < String, String >> raidControllers = PayloadValidatorUtil.getRaidControllers(yamlEntity);
    	if (raidControllers != null && raidControllers.size() > 0) {
	    	int raidCtrlCount = raidControllers.size();
	    	for (int i =1; i <= raidCtrlCount; i++) {
	    		String key = raidattributes.get(String.format(FactsEnum.RAID_device.getKey(), i));
	    		JSONObject subobj = new JSONObject();
	    			String subobj_key = "PhyDiskCount";
	    		    String subobj_value = raidattributes.get(String.format(FactsEnum.RAIDCTRL_PD_COUNT.getKey(), i)); 
	    		subobj.put(subobj_key, subobj_value);  
	    		
	    		obj.put(key, subobj.toString());
	    	}
	    	
	    	//add the totaldisksizeobject
	    	RAIDValidator raidvalidator = new RAIDValidator();
	    	String key_raidlevel = raidvalidator.determineRaidLevel(raidControllers, null);
	    	String value_disksize = raidvalidator.getTotalDiskSize(yamlEntity).toString();
	    	
	    	if (key_raidlevel != null && value_disksize != null) {
	    		obj.put(key_raidlevel, value_disksize);
	    	}
	    	return obj.toString();
    	} else {
    		return null;
    	}
	}
    
    public static String getRaidCtrlDeviceNew(Entity raidattributes, Entity yamlEntity) {
    	JSONObject obj = new JSONObject();
    	List < Map < String, String >> raidControllers = PayloadValidatorUtil.getRaidControllers(yamlEntity);
    	if (raidControllers != null && raidControllers.size() > 0) {
	    	int raidCtrlCount = raidControllers.size();
	    	for (int i =1; i <= raidCtrlCount; i++) {
	    		String key = raidattributes.get(String.format(FactsEnum.RAID_device.getKey(), i));
	    		JSONObject subobj = new JSONObject();
	    			String subobj_key = "PhyDiskCount";
	    		    String subobj_value = raidattributes.get(String.format(FactsEnum.RAIDCTRL_PD_COUNT.getKey(), i)); 
	    		subobj.put(subobj_key, subobj_value);  
	    		
	    		obj.put(key, subobj.toString());
	    	}
	    	
	    	RAIDValidator raidvalidator = new RAIDValidator();
	    	String key_raidlevel = raidvalidator.determineRaidLevel(raidControllers, null);
	    	String value_disksize = raidvalidator.getTotalRaidDiskSize(yamlEntity).toString();
	    	
	    	if (key_raidlevel != null && value_disksize != null) {
	    		obj.put(key_raidlevel, value_disksize);
	    	}
	    	return obj.toString();
    	} else {
    		return null;
    	}
	}

    private String getNicSpeed(Entity yamlEntity) {
        String prefix = "{";
        String postfix = "}";
        StringBuilder payloadnicspeed = new StringBuilder();
        List < Map < String, String >> assetNicInterfaces = PayloadValidatorUtil.getInterfaces(yamlEntity);
        int i = 1;
        for (Map < String, String > nicInterfaceDetails: assetNicInterfaces) {
            String assetNicSpeed = nicInterfaceDetails.get(String.format(FactsEnum.Interface_speed.getKey(),
                i));
			if (StringUtils.isBlank(assetNicSpeed)) {				
				LOG.INFO(this, "Missing nic speed, considering it as unknown");
				assetNicSpeed = "unknown";
			}
            assetNicSpeed = assetNicSpeed.replaceAll("\\s", "");
            if (payloadnicspeed != null && payloadnicspeed.toString().length() > 1) {
                assetNicSpeed = ",\"nic" + i + "\":\"" + assetNicSpeed + "\"";
            } else {
                assetNicSpeed = "\"nic" + i + "\":\"" + assetNicSpeed + "\"";
            }
            payloadnicspeed.append(assetNicSpeed);
            i++;
        }

        return prefix + payloadnicspeed.toString() + postfix;
    }
}
