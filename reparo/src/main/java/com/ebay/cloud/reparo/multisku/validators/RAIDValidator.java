package com.ebay.cloud.reparo.multisku.validators;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import net.sf.json.JSONObject;

import org.apache.commons.lang3.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.diagnostics.FaultReport.FAULT;
import com.ebay.cloud.reparo.multisku.FactsEnum;
import com.ebay.cloud.reparo.multisku.SKUReport;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.util.ConverterUtils;
import com.ebay.cloud.reparo.util.LOG;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

public class RAIDValidator extends Validator{
    
    @Override
    public FaultReport.STATUS validate(SKUReport report, Entity yamlEntity, Entity skuinfo, 
            Entity odbattributes, Entity payloadattributes,final Entity m_status, boolean reportFault) {
    	try {
            //odb attributes
            String raidCtrlVersionsOdb = skuinfo.contains("raidctrlversions") ? 
                    skuinfo.get("raidctrlversions") : "";
            String raidCtrlRaidLevelsOdb = skuinfo.contains("raidctrlraidlevels") ? 
                    skuinfo.get("raidctrlraidlevels") : "";
            String raidCtrlCountOdb = skuinfo.contains("raidctrlcount") ? 
                    skuinfo.get("raidctrlcount") : "";
            String raidCtrlDeviceOdb = skuinfo.contains("raidctrldevice") ? skuinfo.get("raidctrldevice") : "";
            String metaDiskcCountOdb = skuinfo.contains("metadiskcount") ? 
                    skuinfo.get("metadiskcount") : "";
            String logicalDiskCountOdb = skuinfo.contains("logicaldiskCount") ? 
                    skuinfo.get("logicaldiskCount") : "";
            addAttributes(odbattributes, "raidctrlversions", raidCtrlVersionsOdb);
            addAttributes(odbattributes, "raidctrlraidlevels", raidCtrlRaidLevelsOdb);
            addAttributes(odbattributes, "raidctrldevice", raidCtrlDeviceOdb);
            addAttributes(odbattributes, "metadiskcount", metaDiskcCountOdb);
            addAttributes(odbattributes, "logicaldiskCount", logicalDiskCountOdb);      
            
            if (StringUtils.isBlank(raidCtrlRaidLevelsOdb) && StringUtils.isBlank(raidCtrlVersionsOdb)) {
                return FaultReport.STATUS.OK;
            } 
            
            //TODO: remove next4 lines once testing is done
            if (PaasContext.getBooleanProperty("sku.readfrom.properties", false)) {
	            if (!StringUtils.isBlank(raidCtrlVersionsOdb) && PaasContext.getBooleanProperty("sku.totallogicaldisksize.enable", false) && 
	            		!raidCtrlDeviceOdb.contains("TotalLogicalDiskSize")) {
	            	String modifiedRaidDevice = PaasContext.getProperty(skuinfo.getName());
	            	if (modifiedRaidDevice != null) {
	            		raidCtrlDeviceOdb = modifiedRaidDevice;
	            		addAttributes(odbattributes, "raidctrldevice", raidCtrlDeviceOdb);
	            	} 
	            }
            }
            
            //yaml attributes
            String metaDiskCount = yamlEntity.contains(FactsEnum.MetaDisk_count.getKey()) ? 
                    yamlEntity.get(FactsEnum.MetaDisk_count.getKey()) : "";
            String raidCtrlCount = yamlEntity.contains(FactsEnum.RAID_COUNT.getKey()) ? 
                    yamlEntity.get(FactsEnum.RAID_COUNT.getKey()) : "";
            addAttributes(payloadattributes, "metadiskcount", metaDiskCount);
            
            
            List<Map<String, String>> raidControllers = PayloadValidatorUtil.getRaidControllers(yamlEntity);
            if (raidControllers.isEmpty()) {
                if (StringUtils.isNotBlank(raidCtrlCountOdb) && Integer.parseInt(raidCtrlCountOdb) == 0) {
                    return FaultReport.STATUS.OK;
                } else {
                    if (reportFault) {
                        report.addFault(FaultReport.FAULT.SKU, 
                                "payload_failure", "The raid controller count is not reported in the payload.",
                                "The raid controller count is not reported in the payload.");  
                        LOG.DEBUG(this, "Raid controller count is not  reported in the payload.");
                    }
                    return FaultReport.STATUS.DOWN;
                }              
            }
            
            //validate MDs and LDs respectively and report hardware error if either of them not matched.
//            if(!StringUtils.equals(metaDiskcCountOdb, metaDiskCount)){
//            	if(reportFault){
//            		report.addFault(FaultReport.FAULT.PAYLOAD, 
//                            "payload_failure", "Payload metaDiskCount value does not match with ODB/CMS value.",
//                            String.format("The meta disk count reported by the payload does not match the expected value" +
//                                    " in the wisb model. The expected value is %s but the reported value is %s ."
//                                      , metaDiskcCountOdb, metaDiskCount));  
//            	}
//            	return FaultReport.STATUS.DOWN;
//            }
           
            //if meta disk count is not matched then try to match the logical disk count
            String logicalDiskCount = yamlEntity.contains(FactsEnum.Disk_count.getKey()) ? 
                    yamlEntity.get(FactsEnum.Disk_count.getKey()) : "";
            addAttributes(payloadattributes, "logicaldiskCount", logicalDiskCount);
            
            if (StringUtils.isBlank(logicalDiskCount) || !logicalDiskCount.equals(logicalDiskCountOdb)) {
                if (reportFault) {
                	if(logicalDiskCount!=null && logicalDiskCount.trim().equalsIgnoreCase("0")){
                		report.addFault(FaultReport.FAULT.RAID, 
                                "payload_failure", "Payload logicalDiskCount value does not match with ODB/CMS value.",
                                String.format("The logical disk count reported by the payload does not match the expected value" +
                                        " in the wisb model. The expected value is %s but the reported value is %s ."
                                          , logicalDiskCountOdb, logicalDiskCount));  
                        LOG.DEBUG(this, "Payload logicalDiskCount value does not match with ODB/CMS value.");
                	}else{
                        report.addFault(FaultReport.FAULT.RAID, 
                                "payload_failure", "Payload logicalDiskCount value does not match with ODB/CMS value.",
                                String.format("The logical disk count reported by the payload does not match the expected value" +
                                        " in the wisb model. The expected value is %s but the reported value is %s ."
                                          , logicalDiskCountOdb, logicalDiskCount));  
                        LOG.DEBUG(this, "Payload logicalDiskCount value does not match with ODB/CMS value.");
                	}
                }
                return FaultReport.STATUS.DOWN;
            }
        
            
            //match raid controller count
            if (StringUtils.isBlank(raidCtrlCount)) {
                if (!raidControllers.isEmpty()) {
                	if(reportFault) {
	                    report.addFault(FaultReport.FAULT.SKU, 
	                            "payload_failure", "The raid controller count is not reported in the payload.",
	                            "The raid controller count is not reported in the payload.");
                	}
                    LOG.DEBUG(this, "The raid controller count is not reported in the payload");
                    return FaultReport.STATUS.DOWN;
                }
            } else {
                if (!raidCtrlCount.trim().equals(raidCtrlCountOdb)) {
                    if (reportFault) {
                        report.addFault(FaultReport.FAULT.SKU, 
                                "payload_failure", "The raid controller count is not reported in the payload..",
                                String.format("The raid controller count reported by the payload does not match the expected value" +
                                        " in the wisb model. The expected value is %s but the reported value is %s ."
                                          , raidCtrlCountOdb, raidCtrlCount)); 
                        LOG.DEBUG(this, "The raid controller count reported by the payload does not match the expected value" +
                                " in the wisb model. The expected value is "+raidCtrlCountOdb+" but the reported value is %s ."
                                 	+ raidCtrlCount);
                    }
                    return FaultReport.STATUS.DOWN;
                }
            }
            
            for (int index = 0; index < raidControllers.size(); index++) {
                Map<String, String> raidDetailMap = raidControllers.get(index);                                 
                //match raid controller device
                String raidCtrlDevice = raidDetailMap.get(String.format(FactsEnum.RAID_device.getKey(), index+1));
                addAttributes(payloadattributes, "raidctrldevice", raidCtrlDevice);
                if (StringUtils.isBlank(raidCtrlDevice)) {
                    if (reportFault) {
                        report.addFault(FaultReport.FAULT.SKU, 
                                "payload_failure", "The raid controller device is not reported in the payload.",
                                "The raid controller device is not reported in the payload.");
                    }
                    return FaultReport.STATUS.DOWN;
                } else {
                    //Map<String,Map<String, String>> raidCtrlDeviceMap = ConverterUtils.convertJSONObjectToMap(raidCtrlDeviceOdb.trim());
                    Map<String, Object> raidCtrlDeviceMap = ConverterUtils.convertJSONObjectToMapObject(raidCtrlDeviceOdb.trim());
                    String raidDevice = raidCtrlDevice.trim();
                    boolean matched = false;
                    if(StringUtils.equalsIgnoreCase(raidDevice, "Intel(R) Rapid Storage Technology enterprise")) {
                    	if(raidCtrlDevice != null && raidCtrlDeviceMap.containsKey("Intel(R) Matrix Storage Manager")) {
                    		matched = true;
                    		raidDevice = "Intel(R) Matrix Storage Manager";
                    	}
                    }
                    if ((raidCtrlDevice != null && raidCtrlDeviceMap.containsKey(raidDevice)) || matched) {                    	
                        Map<String, String> raidctrlDeviceDetails = (Map<String, String>) raidCtrlDeviceMap.get(raidDevice);
                        String wisbPhyDiskCount = (String)raidctrlDeviceDetails.get(PHYSICAL_DISK_COUNT);
                    	//String wisbPhyDiskCount = raidCtrlDeviceMap.getJSONObject(raidDevice).getString(PHYSICAL_DISK_COUNT);
                        if (wisbPhyDiskCount != null) {
                            String raidPhyDiskCount = raidDetailMap.get(String.format(FactsEnum.RAIDCTRL_PD_COUNT.getKey(), index+1));
                            addAttributes(payloadattributes, "raidphysicaldiskcount", raidPhyDiskCount);
                            addAttributes(odbattributes, "raidphysicaldiskcount", wisbPhyDiskCount);
                            if(raidPhyDiskCount != null) {
                                if(Integer.parseInt(wisbPhyDiskCount) != Integer.parseInt(raidPhyDiskCount)) {
                                    if (reportFault) {
                                        report.addFault(FaultReport.FAULT.RAID, 
                                                "payload_failure", "No physical disk counts have been reported for raid controller device.",
                                                String.format("The physical disks under the raid controller %s " +
                                                        "does not match the expected value ." +
                                                        "The expected value in the hardware model is %s while the " +
                                                        "reported value is %s", raidCtrlDevice, wisbPhyDiskCount, raidPhyDiskCount)); 
                                    }
                                    return FaultReport.STATUS.DOWN;
                                }                       
                            } else {
                                if (reportFault) {
                                    report.addFault(FaultReport.FAULT.RAID, 
                                            "payload_failure", "No physical disk counts have been reported for raid controller device.",
                                            String.format("No physical disk counts have been reported for " +
                                                    "raid controller device %s",raidCtrlDevice));
                                }
                                return FaultReport.STATUS.DOWN;
                            }
                      }
                    } else {
                        if (reportFault) {
                            report.addFault(FaultReport.FAULT.SKU, 
                                    "payload_failure", "The raid controller device reported by the " +
                                            "payload is either null or does not match the expected value of ODB/CMS",
                                    String.format("The raid controller device reported by the payload " +
                                            "is either null or does not match the expected value" +
                                            " in the wisb model. The expected devices are %s but " +
                                            "the reported device is %s ."
                                              , raidCtrlDeviceOdb, raidCtrlDevice));
                        }
                        return FaultReport.STATUS.DOWN;
                    }
                }
                
                //match raid controller version
                String raidCtrlVersion = raidDetailMap.get(String.format(FactsEnum.RAID_version.getKey(), index+1)); 
                addAttributes(payloadattributes, "raidctrlversions", raidCtrlVersion);
                if (StringUtils.isBlank(raidCtrlVersion)) {
                    if (reportFault) {
                        report.addFault(FaultReport.FAULT.PAYLOAD, 
                                "payload_failure", "The raid controller version is not reported in the payload.",
                                "The raid controller version is not reported in the payload.");
                    }  
                    return FaultReport.STATUS.DOWN;
                } else {
                    Map<String,String> bmcVersions = ConverterUtils.convertToJSONMap(raidCtrlVersionsOdb);
                    String latestVersion = bmcVersions.get(StateConstants.LATEST_VERSION);
                    String versions = bmcVersions.get(StateConstants.VERSIONS);
                    FaultReport.STATUS raidVersionStatus = compareVersions(report, latestVersion, versions, raidCtrlVersion, "raid", reportFault);
                    if (raidVersionStatus.equals(FaultReport.STATUS.DOWN)) {
                    	return FaultReport.STATUS.DOWN;
                    }
                }
                
                //match raid controller levels
                String raidLdCount = raidDetailMap.get(String.format(FactsEnum.RAIDCTRL_LD_COUNT.getKey(), index+1));
                addAttributes(payloadattributes, "raidctrlldcount", raidLdCount);
                if (raidLdCount == null) {
                    return FaultReport.STATUS.OK; //Nothing to compare
                }
                Integer logDriveCount = new Integer(raidLdCount);
                for (int ldIndex = 0 ; ldIndex < logDriveCount; ldIndex++) {
                    String raidLevel = raidDetailMap.get(String.format(FactsEnum.RAIDCTRL_RAID_LEVEL.getKey(), index+1,ldIndex+1));
                    if (StringUtils.isBlank(raidLevel)) {
                        if (reportFault) {
                            report.addFault(FaultReport.FAULT.RAID, 
                                    "payload_failure", "The raid controller levels is not reported in the payload.",
                                    "The raid controller levels is not reported in the payload."); 
                        }
                        return FaultReport.STATUS.DOWN;
                    } else {     
                        addAttributes(payloadattributes, "raidctrlraidlevels", raidLevel);
                        Boolean found = PayloadValidatorUtil.splitStringToCompare(raidCtrlRaidLevelsOdb, raidLevel);
                        if (!found) {
                            if (reportFault) {
                                report.addFault(FaultReport.FAULT.RAID, 
                                        "payload_failure", "The raid controller raid levels reported by the payload doesnt match with ODB/CMS.",
                                        String.format("The raid controller raid levels reported by the payload " +
                                                "does not match the expected value" +
                                                " in the wisb model. The expected raid level are %s " +
                                                "but the reported raid level is %s ."
                                                  , raidCtrlRaidLevelsOdb, raidLevel));
                            }
                            return FaultReport.STATUS.DOWN;
                        }
                    }
                }
            }
            
            //here goes the logic for the disksize validation
            if (PaasContext.getBooleanProperty("sku.totallogicaldisksize.enable", false)) {
            	List<String> exclusionList = PaasContext.getListProperty("totallogicialdisksize.exclusion.sku");
            	if (exclusionList != null && exclusionList.contains(skuinfo.getName())) {
            		return FaultReport.STATUS.OK;
            	}
				if (raidCtrlDeviceOdb.contains("TotalLogicalDiskSize")) {
					boolean raiddiskstatus = validateRaidCtrlTotalLogicalDiskSize(yamlEntity, raidCtrlDeviceOdb, payloadattributes,
							report, odbattributes, reportFault);
					if (!raiddiskstatus) {
						if (reportFault) {
							report.addFault(FaultReport.FAULT.RAID, 
		                            "payload_failure", "The sum of raid logical disk size reported by the payload doesnt match with CMS.",
		                            String.format("The sum of raid logical disk size reported by payload doesnt match with cms"));
						}
						return FaultReport.STATUS.DOWN;
					}
				} else {
					if(reportFault) {
						report.addFault(FaultReport.FAULT.RAID, 
		                        "payload_failure", "TotalLogicalDiskSize is missing for SKU - " + skuinfo.getName() +" in CMS.",
		                        String.format("TotalLogicalDiskSize is missing for SKU - " + skuinfo.getName() +" in CMS."));
					}
					return FaultReport.STATUS.DOWN;
				}
            }
        } catch (Exception ex) {
            LOG.ERROR(this,"Exception while trying to validate the RAID controller values "+ ex);
            if(reportFault) {
	            report.addFault(FaultReport.FAULT.RAID, 
	                    "raid_failure", "Exception occured while validating raid.",
	                    "Exception occured while validating raid.");
            }
            return FaultReport.STATUS.DOWN;
        }
        return FaultReport.STATUS.OK;
    } 
    
    public boolean validateRaidCtrlTotalLogicalDiskSize(Entity yamlEntity, String raidCtrlDeviceOdb, Entity payloadattributes,
    		SKUReport report, Entity odbattributes, boolean reportFault) {
    	BigInteger payloadTotalLogicalDiskSize = BigInteger.valueOf(0);
    	BigInteger totalCMSLogicalDiskSize = BigInteger.valueOf(0);
    	String payloadRaidlevel = null;
    			
    	//get the payload raidcontrollers
    	List<Map<String, String>> raidControllers = PayloadValidatorUtil.getRaidControllers(yamlEntity);
    	
    	if (raidControllers != null && raidControllers.size() > 0 && yamlEntity.contains(FactsEnum.Disk_count.getKey())) {
	    	//Step1: calculate totaldisksize from payload.
    		payloadTotalLogicalDiskSize = getTotalDiskSize(yamlEntity);
	    	
	    	//Step2: determine raidlevel
	    	payloadRaidlevel = determineRaidLevel(raidControllers, report);
	    	if (StringUtils.isBlank(payloadRaidlevel)) {
	    		return false;
	    	}
	        
	        
	    	//Step3: check if the raidlevel determined from payload is present in CMS 
	        Map<String, Object> raidCtrlCMSDeviceMap = ConverterUtils.convertJSONObjectToMapObject(raidCtrlDeviceOdb.trim());
	        if (raidCtrlCMSDeviceMap != null && payloadRaidlevel != null && raidCtrlCMSDeviceMap.containsKey(payloadRaidlevel)) {
				//Map < String, String > cmsraiddiskmap = (Map<String, String>) raidCtrlDeviceMap.get(devicename);
				if (raidCtrlCMSDeviceMap.containsKey(payloadRaidlevel)) {
					totalCMSLogicalDiskSize = new BigInteger((String) raidCtrlCMSDeviceMap.get(payloadRaidlevel));
					addAttributes(payloadattributes, "totallogicaldisksize", payloadTotalLogicalDiskSize.toString());
	        		addAttributes(odbattributes, "totallogicaldisksize", totalCMSLogicalDiskSize.toString());
				} else {
					if (reportFault) {
						report.addFault(FaultReport.FAULT.PAYLOAD, "payload_failure",
							"raidx_totaldisksize expected in CMS " + payloadRaidlevel + " is not found in sku definition in CMS",
							"raidx_totaldisksize expected in CMS " + payloadRaidlevel + " is not found in sku definition in CMS");
					}
					LOG.DEBUG(this, "raidx_totaldisksize expected in CMS " + payloadRaidlevel + " is not found in sku definition in CMS");
					return false;
				}
			}
	        
	        //Step4: Compare the disksize with variance of 5%
	        if (totalCMSLogicalDiskSize != null) {
        		BigInteger fivePercentValue = totalCMSLogicalDiskSize.multiply(new BigInteger("5")).divide(new BigInteger(
        			"100"));
        		if (totalCMSLogicalDiskSize.subtract(fivePercentValue).compareTo(payloadTotalLogicalDiskSize) < 0) {
        			return true;
        		} else {
        			//throw error mismatch
        			if (reportFault) {
	        			report.addFault(FaultReport.FAULT.PAYLOAD, "payload_failure",
	        				"TotalLogicalDiskSize from payload is - " + payloadTotalLogicalDiskSize +
	        				" is not in 5% range of TotalCMSLogicalDiskSize - " + totalCMSLogicalDiskSize +".",
	        				"TotalLogicalDiskSize from payload is - " + payloadTotalLogicalDiskSize +
	        				" is not in 5% range of TotalCMSLogicalDiskSize - " + totalCMSLogicalDiskSize);
        			}
        			LOG.DEBUG(this, "TotalLogicalDiskSize from payload is - " + payloadTotalLogicalDiskSize +
        				" is not in the range of TotalCMSLogicalDiskSize - " + totalCMSLogicalDiskSize);
        			return false;
        		}
        	} 
	    } else {
	    	return true;
    	}
    	return false;
    }
    
    public static boolean compareDiskSizes(BigInteger totalCMSLogicalDiskSize, BigInteger payloadTotalLogicalDiskSize) {
    	if (totalCMSLogicalDiskSize != null) {
    		BigInteger fivePercentValue = totalCMSLogicalDiskSize.multiply(new BigInteger("5")).divide(new BigInteger(
    			"100"));
    		if (totalCMSLogicalDiskSize.subtract(fivePercentValue).compareTo(payloadTotalLogicalDiskSize) < 0 &&
    			totalCMSLogicalDiskSize.add(fivePercentValue).compareTo(payloadTotalLogicalDiskSize) > 0) {
    			return true;
    		} 
    	}
    	return false;
    }
    
    public static FaultReport.STATUS differentiateSkuByDiskComponent(Entity yamlEntity, Entity skuinfo,JsonObject storageJsonObject,boolean create){
    	try {
    		if(null != storageJsonObject && !create){
    			return validateDiskComponent(yamlEntity, storageJsonObject, skuinfo, null, null);
    		}else if(create){
    			storageJsonObject = isSkuDiskComponentValidate(skuinfo);
    			if(null != storageJsonObject){
    				return validateDiskComponent(yamlEntity, storageJsonObject, skuinfo, null, null);
    			}
    			return FaultReport.STATUS.DOWN;
    		}
    		
		} catch (Exception e) {
			LOG.DEBUG(RAIDValidator.class,e, "differentiate sku by disk component error");
		}
    	return FaultReport.STATUS.OK;
    }
    
    public static FaultReport.STATUS differentiateSkuByDiskComponent(Entity yamlEntity, Entity skuinfo,JsonObject storageJsonObject,boolean create, Entity odbattributes,
            Entity payloadattributes){
    	try {
    		if(null != storageJsonObject && !create){
    			return validateDiskComponent(yamlEntity, storageJsonObject, skuinfo, odbattributes, payloadattributes);
    		}else if(create){
    			storageJsonObject = isSkuDiskComponentValidate(skuinfo);
    			if(null != storageJsonObject){
    				return validateDiskComponent(yamlEntity, storageJsonObject, skuinfo, odbattributes, payloadattributes);
    			}
    			return FaultReport.STATUS.DOWN;
    		}
    		
		} catch (Exception e) {
			LOG.DEBUG(RAIDValidator.class,e, "differentiate sku by disk component error");
		}
    	return FaultReport.STATUS.OK;
    }
    
    
    public static JsonObject isSkuDiskComponentValidate(Entity sku){
    	try {
    		if(null  != sku){
        		JsonParser jParser = new JsonParser();
        		JsonArray componenets = jParser.parse(sku.get("configurations")).getAsJsonArray();
        		for(int i = 0; i < componenets.size() ; i++){
        			JsonObject cp = componenets.get(i).getAsJsonObject();
        			String componentName = cp.get("component").getAsString();
    				String componetResourceId = cp.get("resourceId").getAsString();
    				if((StringUtils.isNotBlank(componentName) && componentName.equalsIgnoreCase("disk")) || 
    						(StringUtils.isNotBlank(componetResourceId) && componetResourceId.toLowerCase().contains("disk"))){
    					JsonObject cpDetailsJsonObject = cp.get("configurationDetails").getAsJsonObject();
    					if(null != cpDetailsJsonObject){
    						for(Map.Entry<String, JsonElement> elEntry : cpDetailsJsonObject.entrySet()){
    	        				String key = elEntry.getKey();
    	        				if(key.equalsIgnoreCase("storagesizes") || key.equalsIgnoreCase("nvme0n1")){
    	        					LOG.INFO(RAIDValidator.class, "compare disk size "+ sku.getName());
    	        					JsonObject storagesizeJsonObject = elEntry.getValue().getAsJsonObject();
    	        					if(null != storagesizeJsonObject){
    	        						return storagesizeJsonObject;
    	        					}
    	        					
    	        				}
    	        			
    	        			}
    					}
    				}
        		}
        	}
		} catch (Exception e) {
			LOG.ERROR(RAIDValidator.class, e,"retrieve disk component error");
		}
    	
    	return null;
    }
    
    
    
    
    private static FaultReport.STATUS validateDiskComponent(Entity yamlEntity, JsonObject storagesizeJsonObject,Entity skuinfo, Entity odbattributes,
            Entity payloadattributes){
    	BigInteger totalPayloadDiskSize = getTotalDiskSize(yamlEntity);
		for(Map.Entry<String, JsonElement> sEntry : storagesizeJsonObject.entrySet()){
			try {
				String size = sEntry.getValue().getAsString();
				BigInteger cmsDiskSize = new BigInteger(size);
				try {
					if (StringUtils.endsWithIgnoreCase(sEntry.getKey(),"_bytes")){
						cmsDiskSize = cmsDiskSize.divide(new BigInteger("1024"));
					}
				}catch(Exception ignore) {}				
				addAttributes(payloadattributes, "totaldisksize", totalPayloadDiskSize.toString());
        		addAttributes(odbattributes, "totaldisksize", cmsDiskSize.toString());			
				if(compareDiskSizes(cmsDiskSize, totalPayloadDiskSize)){
					return FaultReport.STATUS.OK;					
				}
			} catch (Exception e) {
				LOG.INFO(RAIDValidator.class, e, "compare disk size error "+ skuinfo.getName());
			}
			
		}
		return FaultReport.STATUS.DOWN;
    }
    public static BigInteger getTotalDiskSize(Entity yamlEntity) {
    	BigInteger payloadTotalLogicalDiskSize = BigInteger.valueOf(0);
    	try {
    		int diskcount  = Integer.valueOf(yamlEntity.get(FactsEnum.Disk_count.getKey()));
	    	//Step1: calculate totaldisksize from payload.
	    	for (int i = 1; i<=diskcount; i++) {
	    		if (yamlEntity.contains(String.format(FactsEnum.Disk_size.getKey(), i))) {
	    			String disksize = yamlEntity.get(String.format(FactsEnum.Disk_size.getKey(), i));
	    			BigInteger diskSizeInt = new BigInteger(disksize);
	    			payloadTotalLogicalDiskSize = payloadTotalLogicalDiskSize.add(diskSizeInt);
				} else {
					//ignore
					LOG.DEBUG(RAIDValidator.class, "Missing disksize from payload : " + String.format(FactsEnum.Disk_size.getKey(), i));
				}
	    	}
    	} catch (Exception e) {
    		LOG.ERROR(RAIDValidator.class, "Failed to calcuate totallogicaldisksize "+e.getMessage());
    	}
    	return payloadTotalLogicalDiskSize;
    }
    
    public BigInteger getTotalRaidDiskSize(Entity yamlEntity) {
    	BigInteger payloadTotalLogicalDiskSize = BigInteger.valueOf(0);
    	try {
    		int diskcount  = Integer.valueOf(yamlEntity.get(FactsEnum.Disk_count.getKey()));
	    	for (int i = 1; i<=diskcount; i++) {
	    		if (yamlEntity.contains(String.format(FactsEnum.Disk_size.getKey(), i))) {
	    			String dType = yamlEntity.get(String.format(FactsEnum.Disk_device.getKey(), i));
	    			if(StringUtils.containsIgnoreCase(dType, "NVME")) {
	    				continue;
	    			}
	    			String disksize = yamlEntity.get(String.format(FactsEnum.Disk_size.getKey(), i));
	    			BigInteger diskSizeInt = new BigInteger(disksize);
	    			payloadTotalLogicalDiskSize = payloadTotalLogicalDiskSize.add(diskSizeInt);
				} else {
					LOG.DEBUG(this, "Missing disksize from payload : " + String.format(FactsEnum.Disk_size.getKey(), i));
				}
	    	}
    	} catch (Exception e) {
    		LOG.ERROR(this, "Failed to calcuate totallogicaldisksize "+e.getMessage());
    	}
    	return payloadTotalLogicalDiskSize;
    }
    
    public String determineRaidLevel(List<Map<String, String>> raidControllers, SKUReport report) {
    	StringBuilder payloadRaidlevel = new StringBuilder();
    	Map<String, String> deviceRaidTreeMap = new TreeMap<String, String>();
    	for (int index = 0; index < raidControllers.size(); index++) {
    		Map<String, String> raidDetailMap = raidControllers.get(index);
    		String devicename = raidDetailMap.get(String.format(FactsEnum.RAID_device.getKey(), index + 1));
    		int logicalDiskCount = Integer.valueOf(raidDetailMap.get(String.format(FactsEnum.RAIDCTRL_LD_COUNT.getKey(), index + 1)));
    		//get the raid level and check if all the raid levels are matching 
    		String raidlevel = null;
    		for (int i = 1; i <= logicalDiskCount; i++) {
    			if (i == 1) {
					raidlevel = raidDetailMap.get(String.format(FactsEnum.RAIDCTRL_RAID_LEVEL.getKey(), index + 1, i));
				} else if (raidControllers.size() > 1 && !raidlevel.equalsIgnoreCase(raidDetailMap.get(String.format(FactsEnum.RAIDCTRL_RAID_LEVEL
						.getKey(), index + 1, i)))) {
					if (report != null) {
						report.addFault(FaultReport.FAULT.PAYLOAD,
							"payload_failure", "All the raidctrlraidlevel for raidCtrlDevice - " + devicename +
							" are not same in the payload",
							"All the raidctrlraidlevel for raidCtrlDevice - " + devicename + " are not same in the payload");
					}
					LOG.DEBUG(this, "All the raidctrlraidlevel for raidCtrlDevice - " + devicename +
						" are not same in the payload ");
					return null;
					//return false;
				} 
    		}
    		deviceRaidTreeMap.put(devicename, raidlevel);
        }
    	//determine the raidlevel string to be appended.
        Collection c = deviceRaidTreeMap.values();
        Iterator itr = c.iterator();
        while(itr.hasNext()) {
        	payloadRaidlevel.append(itr.next());
        	payloadRaidlevel.append("_");
		}
        payloadRaidlevel.append("TotalLogicalDiskSize");
        return payloadRaidlevel.toString();
    }
    
    public boolean validateRaidCtrlTotalLogicalDiskSize_old(Entity yamlEntity, String raidCtrlDeviceOdb, Entity payloadattributes,
        	SKUReport report, Entity odbattributes) {
        	List<Map<String, String>> raidControllers = PayloadValidatorUtil.getRaidControllers(yamlEntity);
        	List<Map<String, String>> payloadmap = new ArrayList<Map<String, String>> ();
        	List<Map<String, String>> cmsmap = new ArrayList<Map<String, String>> ();
        	BigInteger totalPayloadLogicalDiskSize = BigInteger.valueOf(0);
        	BigInteger totalCMSLogicalDiskSize = BigInteger.valueOf(0);
        	int totalLogicalDiskCounts = 0;
        	int diskcount = 1;
        	for (int index = 0; index < raidControllers.size(); index++) {
        		Map<String, String> payloadRaidDiskSize = new HashMap<String, String>();
        		Map<String, String> cmsloadRaidDiskSize = new HashMap<String, String>();
        		Map<String, String> raidDetailMap = raidControllers.get(index);
        		//match raid controller device
        		String raidCtrlDevice = raidDetailMap.get(String.format(FactsEnum.RAID_device.getKey(), index + 1));
        		Map<String, Object> raidCtrlDeviceMap = ConverterUtils.convertJSONObjectToMapObject(
        			raidCtrlDeviceOdb.trim());
        		String raidDevice = raidCtrlDevice.trim();
        		if (raidCtrlDevice != null && raidCtrlDeviceMap.containsKey(raidDevice)) {
        			String devicename = raidDevice;
        			String raidkey = null;
        			//Step2 : Calculate payload map Ex: {"raid0_TotalLogicalDiskSize":"23232"}
        			String logicaldiskcount = null;
        			if (raidControllers.size() == 1  && yamlEntity.contains(FactsEnum.Disk_count.getKey())) {
        					logicaldiskcount = yamlEntity.get(FactsEnum.Disk_count.getKey());
        			} else {
        				logicaldiskcount = raidDetailMap.get(String.format(FactsEnum.RAIDCTRL_LD_COUNT.getKey(), index + 1));
        			}
        			totalLogicalDiskCounts = totalLogicalDiskCounts + Integer.parseInt(logicaldiskcount);
        			String raidlevel = null;
        			BigInteger totalDiskSize = BigInteger.valueOf(0);
        			for (int i = 1; i <= Integer.parseInt(logicaldiskcount); i++) {
        				if (i == 1) {
        					raidlevel = raidDetailMap.get(String.format(FactsEnum.RAIDCTRL_RAID_LEVEL.getKey(), index + 1, i));
        				} else if (raidControllers.size() > 1 && !raidlevel.equalsIgnoreCase(raidDetailMap.get(String.format(FactsEnum.RAIDCTRL_RAID_LEVEL
        						.getKey(), index + 1, i)))) {
        					report.addFault(FaultReport.FAULT.PAYLOAD,
        						"payload_failure", "All the raidctrlraidlevel for raidCtrlDevice - " + devicename +
        						" are not same in the payload",
        						"All the raidctrlraidlevel for raidCtrlDevice - " + devicename + " are not same in the payload");
        					LOG.DEBUG(this, "All the raidctrlraidlevel for raidCtrlDevice - " + devicename +
        						" are not same in the payload ");
        					return false;
        				}
        				if (yamlEntity.contains(String.format(FactsEnum.Disk_size.getKey(), diskcount))) {
        					String raidsizeInString = yamlEntity.get(String.format(FactsEnum.Disk_size.getKey(), diskcount));
        					BigInteger raidSizeInInt = new BigInteger(raidsizeInString);
        					totalDiskSize = totalDiskSize.add(raidSizeInInt);
        					totalPayloadLogicalDiskSize = totalPayloadLogicalDiskSize.add(raidSizeInInt);
        				} else {
        					//ignore
        				}
        				diskcount++;
        			}
        			raidkey = raidlevel + "_TotalLogicalDiskSize";
        			payloadRaidDiskSize.put(raidlevel + "_TotalLogicalDiskSize", totalDiskSize.toString());
        			//Step3: calculate cms map Ex:{"raid0_TotalLogicalDiskSize":"323232"}
        			if (raidCtrlDeviceMap != null && raidCtrlDeviceMap.containsKey(devicename) && raidkey != null) {
        				//Map < String, String > cmsraiddiskmap = (Map<String, String>) raidCtrlDeviceMap.get(devicename);
        				if (raidCtrlDeviceMap.containsKey(raidkey)) {
        					cmsloadRaidDiskSize.put(raidkey, (String) raidCtrlDeviceMap.get(raidkey));
        					totalCMSLogicalDiskSize = totalCMSLogicalDiskSize.add(new BigInteger((String)raidCtrlDeviceMap.get(raidkey)));
        				} else {
        					report.addFault(FaultReport.FAULT.PAYLOAD, "payload_failure",
        						"The raidctrlraidlevel from payload is " + raidkey + " not found in sku definition in CMS",
        						"The raidctrlraidlevel from payload is " + raidkey + " not found in sku definition in CMS");
        					LOG.DEBUG(this, "The raidctrlraidlevel from payload is " + raidkey + " not found in sku definiton in CMS");
        					return false;
        				}
        			}
        		} else {
        			report.addFault(FaultReport.FAULT.PAYLOAD,
        				"payload_failure", "raidCtrlDevice found in payload - " + raidCtrlDevice + " not found in CMS",
        				"The raidCtrlDevice in payload is - " + raidCtrlDevice + " not found in CMS");
        			LOG.DEBUG(this, "The raidCtrlDevice in payload is - " + raidCtrlDevice + " not found in CMS");
        			return false;
        		}
        		payloadmap.add(payloadRaidDiskSize);
        		cmsmap.add(cmsloadRaidDiskSize);
        	}
        	//step4: Add and compare the logicaldisksize of the maps
        	if (totalCMSLogicalDiskSize != null) {
        		addAttributes(payloadattributes, "totallogicaldisksize", totalPayloadLogicalDiskSize.toString());
        		addAttributes(odbattributes, "totallogicaldisksize", totalCMSLogicalDiskSize.toString());
        		BigInteger fivePercentValue = totalCMSLogicalDiskSize.multiply(new BigInteger("5")).divide(new BigInteger(
        			"100"));
        		if (totalCMSLogicalDiskSize.subtract(fivePercentValue).compareTo(totalPayloadLogicalDiskSize) < 0 &&
        			totalCMSLogicalDiskSize.add(fivePercentValue).compareTo(totalPayloadLogicalDiskSize) > 0) {
        			return true;
        		} else {
        			//throw error mismatch
        			report.addFault(FaultReport.FAULT.PAYLOAD, "payload_failure",
        				"TotalLogicalDiskSize from payload is - " + totalPayloadLogicalDiskSize +
        				" is not in 5% range of TotalCMSLogicalDiskSize - " + totalCMSLogicalDiskSize +".",
        				"TotalLogicalDiskSize from payload is - " + totalPayloadLogicalDiskSize +
        				" is not in 5% range of TotalCMSLogicalDiskSize - " + totalCMSLogicalDiskSize);
        			LOG.DEBUG(this, "TotalLogicalDiskSize from payload is - " + totalPayloadLogicalDiskSize +
        				" is not in the range of TotalCMSLogicalDiskSize - " + totalCMSLogicalDiskSize);
        			return false;
        		}
        	}
        	return false;
        }
}
