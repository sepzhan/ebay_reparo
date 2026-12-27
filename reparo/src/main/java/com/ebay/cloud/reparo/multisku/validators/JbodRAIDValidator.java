package com.ebay.cloud.reparo.multisku.validators;

import java.math.BigInteger;
import java.util.Collection;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import net.sf.json.JSONObject;

import org.apache.commons.lang3.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.multisku.FactsEnum;
import com.ebay.cloud.reparo.multisku.SKUReport;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.util.ConverterUtils;
import com.ebay.cloud.reparo.util.LOG;



public class JbodRAIDValidator extends Validator{
    
    @Override
    public FaultReport.STATUS validate(SKUReport report, Entity yamlEntity, Entity skuinfo, 
            Entity odbattributes, Entity payloadattributes, Entity m_status, boolean reportFault) {
    	try {
    		boolean jsonFormatjbod = false;
    		
            //odb attributes
            String raidCtrlVersionsOdb = skuinfo.contains("raidctrlversions") ? 
                    skuinfo.get("raidctrlversions") : "";
            String raidCtrlRaidLevelsOdb = skuinfo.contains("raidctrlraidlevels") ? 
                    skuinfo.get("raidctrlraidlevels") : "";
                    
            String logicalDiskCountOdb = skuinfo.contains("logicaldiskCount") ? 
                    skuinfo.get("logicaldiskCount") : "";
            String raidCtrlCountOdb = skuinfo.contains("raidctrlcount") ? 
                    skuinfo.get("raidctrlcount") : "";
            String raidCtrlDeviceOdb = skuinfo.contains("raidctrldevice") ? skuinfo.get("raidctrldevice") : "";

            addAttributes(odbattributes, "raidctrlversions", raidCtrlVersionsOdb);
            addAttributes(odbattributes, "raidctrlraidlevels", raidCtrlRaidLevelsOdb);
            addAttributes(odbattributes, "raidctrldevice", raidCtrlDeviceOdb);
            
            JSONObject raidCtrlDetailOdb = ConverterUtils.convertToJSONObject(raidCtrlRaidLevelsOdb);
    		if(null != raidCtrlDetailOdb){
    			LOG.DEBUG(JbodRAIDValidator.class, "new json format jbod");
    			jsonFormatjbod = true;
        	}else{
        		LOG.DEBUG(JbodRAIDValidator.class, "old list array format jbod");
        	} 
            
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

            String raidCtrlCount = yamlEntity.contains(FactsEnum.RAID_COUNT.getKey()) ? 
                    yamlEntity.get(FactsEnum.RAID_COUNT.getKey()) : "";
            
            List<Map<String, String>> raidControllers = PayloadValidatorUtil.getRaidControllers(yamlEntity);
            if (raidControllers.isEmpty()) {
                if (StringUtils.isNotBlank(raidCtrlCountOdb) && Integer.parseInt(raidCtrlCountOdb) == 0) {
                    return FaultReport.STATUS.OK;
                } else {
                    if (reportFault) {
                        report.addFault(FaultReport.FAULT.PAYLOAD, 
                                "payload_failure", "The raid controller count is not reported in the payload.",
                                "The raid controller count is not reported in the payload.");  
                        LOG.DEBUG(this, "Raid controller count is not  reported in the payload.");
                    }
                    return FaultReport.STATUS.DOWN;
                }              
            }
            
            boolean diskCountMatched = false;
            String totallogicalDiskCount = yamlEntity.contains(FactsEnum.Disk_count.getKey()) ? 
                    yamlEntity.get(FactsEnum.Disk_count.getKey()) : "";
            addAttributes(payloadattributes, "logicaldiskCount", totallogicalDiskCount);
			if(jsonFormatjbod){
				 diskCountMatched = validateLogicalDiskCount(raidCtrlRaidLevelsOdb,raidControllers,odbattributes,report);
		           
			}else {
				diskCountMatched = totallogicalDiskCount.equals(logicalDiskCountOdb);
			}
			if(!diskCountMatched){
	            	if (reportFault) {
	                    report.addFault(FaultReport.FAULT.RAID, 
	                            "payload_failure", "Payload logicalDiskCount value does not match with ODB/CMS value.",
	                            "Payload logicalDiskCount value does not match with ODB/CMS value.");  
	                    LOG.DEBUG(this, "Payload logicalDiskCount value does not match with ODB/CMS value.");
	                }
	                return FaultReport.STATUS.DOWN;
	            } 	
           
            
            //match raid controller count
            if (StringUtils.isBlank(raidCtrlCount)) {
                if (!raidControllers.isEmpty()) {
                    report.addFault(FaultReport.FAULT.SKU, 
                            "payload_failure", "The raid controller count is not reported in the payload.",
                            "The raid controller count is not reported in the payload."); 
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
                        if(isJbodRaidCtrl(raidDetailMap, index)){
                        	raidLevel="jbod";
                        }
                        Boolean found = false;
                        if(jsonFormatjbod){
                        	found = validateRaidLevel(raidCtrlRaidLevelsOdb,raidLevel);
                        }else{
                        	found = PayloadValidatorUtil.splitStringToCompare(raidCtrlRaidLevelsOdb, raidLevel);
                        }
                        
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
            	boolean raiddiskstatus = validateRaidCtrlTotalLogicalDiskSize(yamlEntity, raidCtrlDeviceOdb, payloadattributes,
						report, odbattributes,raidCtrlRaidLevelsOdb, jsonFormatjbod, reportFault);
				if (!raiddiskstatus) {
					if (reportFault) {
						report.addFault(FaultReport.FAULT.PAYLOAD, 
	                            "payload_failure", "The sum of raid logical disk size reported by the payload doesnt match with CMS.",
	                            String.format("The sum of raid logical disk size reported by payload doesnt match with cms"));
					}
					return FaultReport.STATUS.DOWN;
				}
            }
        } catch (Exception ex) {
            LOG.ERROR(this,"Exception while trying to validate the RAID controller values "+ ex);
            if(reportFault) {
	            report.addFault(FaultReport.FAULT.PAYLOAD, 
	                    "raid_failure", "Exception occured while validating raid.",
	                    "Exception occured while validating raid.");
            }
            return FaultReport.STATUS.DOWN;
        }
        return FaultReport.STATUS.OK;
    } 
    
    public boolean validateRaidCtrlTotalLogicalDiskSize(Entity yamlEntity, String raidCtrlDeviceOdb, Entity payloadattributes,
    		SKUReport report, Entity odbattributes, String raidCtrlRaidLevelsOdb, boolean jsonFormatJbod, boolean reportFault) {

    	LOG.DEBUG(JbodRAIDValidator.class, "valid jbod total logical disk size");

    	boolean diskSizeValidationResult = false;
    	
    	BigInteger payloadTotalLogicalDiskSize = BigInteger.valueOf(0);
    	BigInteger totalCMSLogicalDiskSize = BigInteger.valueOf(0);
    	String payloadRaidlevel = null;
    			
    	//get the payload raidcontrollers
    	List<Map<String, String>> raidControllers = PayloadValidatorUtil.getRaidControllers(yamlEntity);
    	
    	if (raidControllers != null && raidControllers.size() > 0 && yamlEntity.contains(FactsEnum.Disk_count.getKey())) {
	    	
	    	payloadRaidlevel = determineRaidLevel(raidControllers, report);
	    	if (StringUtils.isBlank(payloadRaidlevel)) {
	    		return diskSizeValidationResult;
	    	}
	    	if(jsonFormatJbod){
	    		LOG.DEBUG(JbodRAIDValidator.class, "valid logical disk size with json format jbod:proceeding original totalLogicalDiskSize validation");
	    		JSONObject raidCtrlRaidLevelDetail = ConverterUtils.convertToJSONObject(raidCtrlRaidLevelsOdb);
	    		payloadTotalLogicalDiskSize = getPayloadTotalDiskSize(yamlEntity);
	    		totalCMSLogicalDiskSize = getTotalCMSDiskSizeOfJsonFormatJbod(raidCtrlRaidLevelDetail);
	    		if(compareDiskSizes(totalCMSLogicalDiskSize,payloadTotalLogicalDiskSize)){
	    			return true;
	    		}else{
	    			LOG.DEBUG(JbodRAIDValidator.class, "valid logical disk size with json format jbod:proceeding totalLogicalDiskSize validation per raid");
	    			Map<String, BigInteger> payloadTotalLogicalDiskSizeMap = getTotalDiskSizeRaidMap(yamlEntity);
			    	String[] raids = payloadRaidlevel.split("_");
			    	if(null != raids && raids.length > 0){
						for(String raid : raids){
							payloadTotalLogicalDiskSize = payloadTotalLogicalDiskSizeMap.get(raid);
							if(StringUtils.isNotBlank(raid)){
								JSONObject diskDetail = raidCtrlRaidLevelDetail.getJSONObject(raid);
								if(null != diskDetail){
									totalCMSLogicalDiskSize = new BigInteger((String) diskDetail.getString("TotalLogicalDiskSize"));
								}else{
									break;
								}
								if(!compareDiskSizes(totalCMSLogicalDiskSize, payloadTotalLogicalDiskSize)){
									break;
								}
							}
						}
						diskSizeValidationResult = true;
					}
	    		}
	    	}else{
	    		LOG.DEBUG(JbodRAIDValidator.class, "valid logical disk size with list array format jbod");
	    		payloadTotalLogicalDiskSize = getPayloadTotalDiskSize(yamlEntity);
	    		payloadRaidlevel = payloadRaidlevel+"_TotalLogicalDiskSize";
	    		Map<String, Object> raidCtrlCMSDeviceMap = ConverterUtils.convertJSONObjectToMapObject(raidCtrlDeviceOdb.trim());
		        if (raidCtrlCMSDeviceMap != null && payloadRaidlevel != null && raidCtrlCMSDeviceMap.containsKey(payloadRaidlevel)) {
					//Map < String, String > cmsraiddiskmap = (Map<String, String>) raidCtrlDeviceMap.get(devicename);
					if (raidCtrlCMSDeviceMap.containsKey(payloadRaidlevel)) {
						totalCMSLogicalDiskSize = new BigInteger((String) raidCtrlCMSDeviceMap.get(payloadRaidlevel));
						addAttributes(payloadattributes, "totallogicaldisksize", payloadTotalLogicalDiskSize.toString());
		        		addAttributes(odbattributes, "totallogicaldisksize", totalCMSLogicalDiskSize.toString());
		        		if(compareDiskSizes(totalCMSLogicalDiskSize, payloadTotalLogicalDiskSize)){
		        			diskSizeValidationResult = true;
		        		}
					} else {
						if (reportFault) {
							report.addFault(FaultReport.FAULT.PAYLOAD, "payload_failure",
								"raidx_totaldisksize expected in CMS " + payloadRaidlevel + " is not found in sku definition in CMS",
								"raidx_totaldisksize expected in CMS " + payloadRaidlevel + " is not found in sku definition in CMS");
						}
						LOG.DEBUG(this, "raidx_totaldisksize expected in CMS " + payloadRaidlevel + " is not found in sku definition in CMS");
						
					}
				}
	    	}
	    	if(!diskSizeValidationResult){
	    		if (reportFault) {
        			report.addFault(FaultReport.FAULT.PAYLOAD, "payload_failure",
        				"TotalLogicalDiskSize from payload is - " + payloadTotalLogicalDiskSize +
        				" is not in 5% range of TotalCMSLogicalDiskSize - " + totalCMSLogicalDiskSize +".",
        				"TotalLogicalDiskSize from payload is - " + payloadTotalLogicalDiskSize +
        				" is not in 5% range of TotalCMSLogicalDiskSize - " + totalCMSLogicalDiskSize);
    			}
    			LOG.DEBUG(this, "TotalLogicalDiskSize from payload is - " + payloadTotalLogicalDiskSize +
    				" is not in the range of TotalCMSLogicalDiskSize - " + totalCMSLogicalDiskSize);
	    	}
	       
	    } else {
	    	diskSizeValidationResult = true;
	    	
    	}
    	return diskSizeValidationResult;
    }
    
    public boolean compareDiskSizes(BigInteger totalCMSLogicalDiskSize, BigInteger payloadTotalLogicalDiskSize) {
    	if (totalCMSLogicalDiskSize != null) {
    		BigInteger fivePercentValue = totalCMSLogicalDiskSize.multiply(new BigInteger("5")).divide(new BigInteger(
    			"100"));
    		if (totalCMSLogicalDiskSize.subtract(fivePercentValue).compareTo(payloadTotalLogicalDiskSize) < 0) {
    			return true;
    		} 
    	}
    	return false;
    }
    
    public BigInteger getPayloadTotalDiskSize(Entity yamlEntity) {
    	BigInteger payloadTotalLogicalDiskSize = BigInteger.valueOf(0);
    	try {
	    	int diskcount = Integer.valueOf(yamlEntity.get(FactsEnum.Disk_count.getKey()));
	   
	    	//Step1: calculate totaldisksize from payload.
	    	for (int i = 1; i<=diskcount; i++) {
	    		if (yamlEntity.contains(String.format(FactsEnum.Disk_size.getKey(), i))) {
	    			String disksize = yamlEntity.get(String.format(FactsEnum.Disk_size.getKey(), i));
	    			BigInteger diskSizeInt = new BigInteger(disksize);
	    			payloadTotalLogicalDiskSize = payloadTotalLogicalDiskSize.add(diskSizeInt);
				} else {
					//ignore
					LOG.DEBUG(this, "Missing disksize from payload : " + String.format(FactsEnum.Disk_size.getKey(), i));
				}
	    	}
    	} catch (Exception e) {
    		LOG.ERROR(this, "Failed to calcuate totallogicaldisksize "+e.getMessage());
    	}
    	return payloadTotalLogicalDiskSize;
    }
    
    
    
    public BigInteger getTotalCMSDiskSizeOfJsonFormatJbod(JSONObject raidCtrlRaidLevelDetail){
    	BigInteger payloadTotalLogicalDiskSize = BigInteger.valueOf(0);
    	if(null != raidCtrlRaidLevelDetail){
    		Iterator<String> keys = raidCtrlRaidLevelDetail.keys();
    		while(keys.hasNext()){
    			String key = keys.next();
    			JSONObject diskDetail = raidCtrlRaidLevelDetail.getJSONObject(key);
    			payloadTotalLogicalDiskSize = payloadTotalLogicalDiskSize.add(new BigInteger(diskDetail.getString("TotalLogicalDiskSize")));
    		}
    	}
    	return payloadTotalLogicalDiskSize;
    	
    }
    /**
     * @desc different raidlevel with different disksize  {"raid0":xxxxx,"raid1":"xxxx"...}
     * @param yamlEntity
     * @return
     */
    public Map<String, BigInteger> getTotalDiskSizeRaidMap(Entity yamlEntity){
    	Map<String, BigInteger> raidDiskSizeMap = new HashMap<>();
    	try {
    		List<Map<String, String>> raidCtrls = PayloadValidatorUtil.getRaidControllers(yamlEntity);
    		int index = 0;
    		int logicalDiskIndex = 1;
    		for(Map<String, String> raid: raidCtrls){
    			String raidlevel = raid.get(String.format(FactsEnum.RAIDCTRL_RAID_LEVEL.getKey(), index+1,1));
    			if(isJbodRaidCtrl(raid, index)){
    				raidlevel = "jbod";
    			}
    			int logicalDiskCount = Integer.parseInt(raid.get(String.format(FactsEnum.RAIDCTRL_LD_COUNT.getKey(), index+1)));
    			BigInteger raidDiskSize = BigInteger.valueOf(0);
    			for(int i = logicalDiskIndex; i<(logicalDiskIndex+logicalDiskCount); i++){
    				String disksize = yamlEntity.get(String.format(FactsEnum.Disk_size.getKey(), i));
	    			BigInteger diskSize = new BigInteger(disksize);
	    			raidDiskSize = raidDiskSize.add(diskSize);
    			}
    			raidDiskSizeMap.put(raidlevel, raidDiskSize);
    			logicalDiskIndex+=logicalDiskCount;
    			++index;
    		}
		} catch (Exception e) {
			LOG.ERROR(JbodRAIDValidator.class, "Failed to calcuate totallogicaldisksize "+e.getMessage());
		}
    	return raidDiskSizeMap;
    }
    /**
     * @desc valid all raidctrl logical disk count
     * @param raidCtrlRaidLevelsOdb
     * @param raidControllers
     * @param odbattributes
     * @param report
     * @return
     */
    private boolean validateLogicalDiskCount(String raidCtrlRaidLevelsOdb,List<Map<String, String>> raidControllers,Entity odbattributes,SKUReport report){
    	LOG.DEBUG(JbodRAIDValidator.class, "valid json format job logical disk count");
    	boolean diskCountMatched = false;
    	String payloadRaidLevels = determineRaidLevel(raidControllers, report);
    	
    	if(StringUtils.isNotBlank(payloadRaidLevels)){
    		// just determine whether raidlevel for the same raidctrl is same, null indicates raidlevel error
    		JSONObject raidCtrlDetailOdb = ConverterUtils.convertToJSONObject(raidCtrlRaidLevelsOdb);
    		for(int index = 0; index < raidControllers.size();index++){
        		Map<String,String> raidCtrl = raidControllers.get(index);
        		Integer logicalDiskCountPayload = Integer.parseInt(raidCtrl.get(String.format(FactsEnum.RAIDCTRL_LD_COUNT.getKey(), index+1)));
        		Integer logicalDiskCountOdb;
        		
    			if(isJbodRaidCtrl(raidCtrl,index)){
        			LOG.DEBUG(JbodRAIDValidator.class, "compare jbod logical disk count");
        			logicalDiskCountOdb = raidCtrlDetailOdb.getJSONObject("jbod").getInt("LogicalDiskCount");
        			
        		}else{
        			logicalDiskCountOdb = raidCtrlDetailOdb.getJSONObject(raidCtrl.get(String.format(FactsEnum.RAIDCTRL_RAID_LEVEL.getKey(), index+1,1))).
            				getInt("LogicalDiskCount");
        		}
        		addAttributes(odbattributes, "logicaldiskCount", String.valueOf(logicalDiskCountOdb)); 
        		if(!logicalDiskCountPayload.equals(logicalDiskCountOdb)){
        			break;
        		}
        		
        	}
    		diskCountMatched = true;
    	}
    	
    	return diskCountMatched;
    }
    
    
    public static boolean isJbodRaidCtrl(Map<String, String> raidctrl, int index){
		String logicaldiskcount = raidctrl.get(String.format(FactsEnum.RAIDCTRL_LD_COUNT.getKey(), index+1));
		String physicaldiskcount = raidctrl.get(String.format(FactsEnum.RAIDCTRL_PD_COUNT.getKey(), index+1));
		
		if(StringUtils.isNotBlank(logicaldiskcount) && StringUtils.isNotBlank(physicaldiskcount) && 
				(Integer.parseInt(logicaldiskcount) == (Integer.parseInt(physicaldiskcount))
				) || logicaldiskcount.trim().equals(physicaldiskcount.trim())){
			for(int i = 0;i<Integer.parseInt(logicaldiskcount);i++){
				String raidlevel = raidctrl.get(String.format(FactsEnum.RAIDCTRL_RAID_LEVEL.getKey(), index+1,i+1));
				if(i == 0 && "raid0".equals(raidlevel)){
					continue;
				}else if(!"raid0".equals(raidlevel)){
					return false;
				}
			}
			LOG.DEBUG(Validator.class, "JBOD raidctrl found in raid device:"+raidctrl.get(String.format(FactsEnum.RAID_device.getKey(), index+1)));
			return true;
		}
    	return false;
    }
    
    
    private boolean validateRaidLevel(String raidCtrlRaidLevelsOdb, String raidLevel){
    	boolean found = false;
    	JSONObject raidCtrlRaidLevelsOdbJSONObject = ConverterUtils.convertToJSONObject(raidCtrlRaidLevelsOdb);
    	Iterator<String>  keys = raidCtrlRaidLevelsOdbJSONObject.keys();
    	while (keys.hasNext()) {
			String raid = keys.next();
			if(raid.equals(raidLevel)){
				found = true;
				break;
			}
		}
    	return found;
    }
    
    /**
     * @desc determine whether exists jbod raidctrl
     * @param raidControllers
     * @param report
     * @return
     */
    public String determineRaidLevel(List<Map<String, String>> raidControllers, SKUReport report) {
    	LOG.INFO(JbodRAIDValidator.class, "determine jbod raid level");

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
				} 
    		}
    		if(isJbodRaidCtrl(raidDetailMap, index)){
    			raidlevel = "jbod";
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

        if(payloadRaidlevel.length() > 0){
        	return payloadRaidlevel.substring(0, payloadRaidlevel.length() -1);
        	
        }
        return null;

    }
    
    public static boolean isJbodYaml(Entity yamlEntity){
    	List<Map<String, String>> raidctrls = PayloadValidatorUtil.getRaidControllers(yamlEntity);
    	try {
    		
    		int diskCount = StringUtils.isNotBlank(yamlEntity.get(FactsEnum.Disk_count.getKey()))? 
                    Integer.parseInt(yamlEntity.get(FactsEnum.Disk_count.getKey()) ): 0;
            int totallogicalDiskCount = 0;      
    		for(int index = 0; index < raidctrls.size(); index++){
    			
        		Map<String, String> raidctrl = raidctrls.get(index);
        		int logicaldiskcount = 0;
        		try {
        			logicaldiskcount = Integer.parseInt(raidctrl.get(String.format(FactsEnum.RAIDCTRL_LD_COUNT.getKey(), index+1)).trim());
				} catch (Exception e) {
					
				}
        		totallogicalDiskCount += logicaldiskcount;
        		if(!isJbodRaidCtrl(raidctrl, index)){
        			return false;
        		}
        		
        	}
    		if(totallogicalDiskCount == diskCount){
    			return true;
    		}
        		
		} catch (Exception e) {
			LOG.ERROR(JbodRAIDValidator.class, "exception happens when determine jbod raid,"+e);
		}
    	
    	return false;
    }
    
    
   	public static boolean isJBODSku(Entity skuInfo){
   		try {
   			if(null != skuInfo){
   	       		String raidctrl = skuInfo.get(StateConstants.RAID_CTRL_RAIDLEVELS);
   	       		LOG.DEBUG(JbodRAIDValidator.class, "raid level:"+raidctrl);
   	       		JSONObject raidctrljsonobject = ConverterUtils.convertToJSONObject(raidctrl);
   	       		if(null != raidctrljsonobject && raidctrljsonobject.containsKey("jbod")){
   	       			//support format {"raid0":{"TotalLogicalDiskSize:xx,LogicalDiskCount:xx"},"jbod":{"TotalLogicalDiskSize:xx,LogicalDiskCount:xx"}}
   	       			LOG.DEBUG(JbodRAIDValidator.class, "jbod json:"+raidctrljsonobject);
   	       			return true;
   	       		}else if(PayloadValidatorUtil.splitStringToCompare(raidctrl, "jbod")){
   	       			//support format [raid0, raid5, jbod]
   	       			return true;
   	       		}
   	       	}
		} catch (Exception e) {
			LOG.ERROR(JbodRAIDValidator.class, "determine jbod error:"+e);
		}
       
       	return false;
       }
}
