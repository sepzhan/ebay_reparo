package com.ebay.cloud.reparo.multisku.validators;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.sf.json.JSONObject;

import org.apache.commons.collections.CollectionUtils;
import org.apache.commons.lang3.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.multisku.SKUManager;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.util.ConverterUtils;
import com.ebay.cloud.reparo.util.LOG;

public class FactsSkuValidator {

    public boolean validatefactssku(Entity payloadEntity, Entity updateskuEntity) {
        try {
            EntityResult result = SKUManager.getInstance().loadSKUInfo(false);
            for (Entity sku: result.getResult()) {
            	if (payloadEntity.get(StateConstants.MANUFACTURER).equalsIgnoreCase(sku.get(StateConstants.MANUFACTURER)) &&
                    payloadEntity.get(StateConstants.PRODUCT_NAME).equalsIgnoreCase(sku.get(StateConstants.PRODUCT_NAME)) &&
                    payloadEntity.get(StateConstants.RAID_CTRL_COUNT).equalsIgnoreCase(sku.get(StateConstants
                        .RAID_CTRL_COUNT)) &&
                    payloadEntity.get(StateConstants.LOGICAL_DISC_COUNT).equalsIgnoreCase(sku.get(
                        StateConstants.LOGICAL_DISC_COUNT)) &&
                    payloadEntity.get(StateConstants.META_DISC_COUNT).equalsIgnoreCase(sku.get(StateConstants
                        .META_DISC_COUNT)) && isRaidCtrlDeviceExists(payloadEntity, sku, updateskuEntity)) {

                    LOG.INFO(this, "An existing sku can be updated with this payload : " + sku.getName());
                    addAttributes(updateskuEntity, StateConstants.MANUFACTURER, sku.get(StateConstants.MANUFACTURER));
                    addAttributes(updateskuEntity, StateConstants.PRODUCT_NAME, sku.get(StateConstants.PRODUCT_NAME));
                    addAttributes(updateskuEntity, StateConstants.RAID_CTRL_COUNT, sku.get(StateConstants.RAID_CTRL_COUNT));
                    addAttributes(updateskuEntity, StateConstants.LOGICAL_DISC_COUNT, sku.get(StateConstants.LOGICAL_DISC_COUNT));
                    addAttributes(updateskuEntity, StateConstants.META_DISC_COUNT, sku.get(StateConstants.META_DISC_COUNT));

                    StringBuilder m_status = new StringBuilder();
                    List<String> updatedFields = new ArrayList<String>();
                    //compare and update processors
                    if (!updateProcessors(payloadEntity, sku, updateskuEntity)) {
                    	updatedFields.add("processors");
                    }

                    //compare and update BIOS
                    if (!updateBIOS(payloadEntity, sku, updateskuEntity)) {
                    	updatedFields.add("biosversions");
                    }

                    //compare and update BMC
                    if (!updateBMC(payloadEntity, sku, updateskuEntity)) {
                    	updatedFields.add("bmcversions");
                    }

                    //compare and update raidctroversions
                    if (!updateRaidCtrlVersion(payloadEntity, sku, updateskuEntity)) {
                    	updatedFields.add("raidctrlversions");
                    }

                    //compare and update raidctrlraidlevels
                    if (!updateRaidCtrlRaidLevel(payloadEntity, sku, updateskuEntity)) {
                    	updatedFields.add("raidctrlraidlevels");
                    }

                    //compare and update nicspeeds
                    if (!updatenicspeed(payloadEntity, sku, updateskuEntity)) {
                    	updatedFields.add("nicspeeds");
                    }

                    //compare and update raidctrldevice
                    /*if (!updateRaidCtrlDevice(payloadEntity, sku, updateskuEntity)) {
                    	updatedFields.add("raidctrldevice");
                    }*/

                    updateskuEntity.setName(sku.getName());
                    updateskuEntity.set(StateConstants.HW_MODEL, sku.get(StateConstants.HW_MODEL));
                    updateskuEntity.set("m_status", m_status.toString());
                    updateskuEntity.set("updatedFields", updatedFields.toString().replaceAll("\\s+","")
                    		.replaceAll("\\[", "").replaceAll("\\]", ""));

                    return true;
                }
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Failure validating sku for the given payload: " + e.getMessage());
        }
        LOG.INFO(this, "payload doesnt match with any of the existing sku's so proceeding to create new sku");
        return false;
    }

    public Entity validateServerSku(Entity payloadEntity, Entity updateskuEntity) {
        PayloadValidator pv = new PayloadValidator();
        EntityResult availableSkus = StateServer.getInstance().listServerSku(StateServer.SOURCE.DEFAULT);
        if (availableSkus != null && availableSkus.getResult() != null && availableSkus.getTotalNum() > 0) {
            for (Entity serversku: availableSkus.getResult()) {
                if (serversku.get(StateConstants.NIC_COUNT) != null && payloadEntity.get(StateConstants.NIC_COUNT) !=
                    null) {
                    if (!compareIntegers(payloadEntity.get(StateConstants.NIC_COUNT), serversku.get(
                        StateConstants.NIC_COUNT))) {
                        continue;
                    }
                }
                if (serversku.get(StateConstants.PHYSICAL_PROCESSOR_COUNT) != null && payloadEntity.get(
                    StateConstants.PHYSICAL_PROCESSOR_COUNT) != null) {
                    if (!compareIntegers(payloadEntity.get(StateConstants.PHYSICAL_PROCESSOR_COUNT),
                        serversku.get(StateConstants.PHYSICAL_PROCESSOR_COUNT))) {
                        continue;
                    }
                }
                if (serversku.get(StateConstants.PHYSICAL_DISCS_COUNT) != null && payloadEntity.get(
                    StateConstants.PHYSICAL_DISCS_COUNT) != null) {
                    if (!compareIntegers(payloadEntity.get(StateConstants.PHYSICAL_DISCS_COUNT), serversku.get(
                        StateConstants.PHYSICAL_DISCS_COUNT))) {
                        continue;
                    }
                }
                if (serversku.get(StateConstants.PROCESSOR_COUNT) != null && payloadEntity.get(StateConstants
                    .PROCESSOR_COUNT) != null) {
                    if (!compareIntegers(payloadEntity.get(StateConstants.PROCESSOR_COUNT), serversku.get(
                        StateConstants.PROCESSOR_COUNT))) {
                        continue;
                    }
                }
                if (serversku.get(StateConstants.MEMORY_TOTAL) != null && payloadEntity.get(StateConstants.MEMORY_TOTAL) !=
                    null) {
                    int payloadmemory = pv.getNumericValue(payloadEntity.get(StateConstants.MEMORY_TOTAL).replaceAll(
                        "\\s", ""));
                    int dbmemory = pv.getNumericValue(serversku.get(StateConstants.MEMORY_TOTAL).replaceAll(
                        "\\s", ""));
                    int fivePercentValue = Math.round(dbmemory * 5 / 100); //Assets typically report less than wisb value possibly because of the 1024 vs 1000 blocks/sector discrepancy
                    if (((dbmemory - fivePercentValue) <= payloadmemory) && (payloadmemory <= (dbmemory +
                        fivePercentValue))) {
                    	// hack code to differentiate p2bg5,p3bg5, will remove once extended differentiation attribute added in serversku
                    	String serverSkuName = serversku.getName();
                        if(serverSkuName.equalsIgnoreCase("p2g5") || serverSkuName.equalsIgnoreCase("p2bg5") || serverSkuName.equalsIgnoreCase("p3bg5")){
                        	continue;
                        }
                    	updateskuEntity.set("serverskumatched", "true");
                    	
                        return serversku;
                    }
                }
            }
        }
        addAttributes(updateskuEntity, StateConstants.MEMORY_TOTAL, payloadEntity.get(StateConstants.MEMORY_TOTAL));
        addAttributes(updateskuEntity, StateConstants.NIC_COUNT, payloadEntity.get(StateConstants.NIC_COUNT));
        addAttributes(updateskuEntity, StateConstants.PHYSICAL_PROCESSOR_COUNT, payloadEntity.get(
            StateConstants.PHYSICAL_PROCESSOR_COUNT));
        addAttributes(updateskuEntity, StateConstants.PHYSICAL_DISCS_COUNT, payloadEntity.get(StateConstants.PHYSICAL_DISCS_COUNT));
        addAttributes(updateskuEntity, StateConstants.PROCESSOR_COUNT, payloadEntity.get(StateConstants.PROCESSOR_COUNT));
        return null;
    }

    private boolean isRaidCtrlDeviceExists(Entity payloadEntity, Entity sku, Entity updateskuEntity) {
    	boolean found = true;
        try {
            String payloadraidctrldevice = payloadEntity.get(StateConstants.RAID_CTRL_DEVICE);
            String dbraidctrldevice = sku.get(StateConstants.RAID_CTRL_DEVICE);
            
           //TODO: remove next4 lines once testing is done
            if(StringUtils.isNotBlank(dbraidctrldevice)){
            	if (PaasContext.getBooleanProperty("sku.readfrom.properties", false) && !dbraidctrldevice.contains("TotalLogicalDiskSize")) {
    	            if (dbraidctrldevice != null) {
    	            	String modifiedRaidDevice = PaasContext.getProperty(sku.getName());
    	            	if (modifiedRaidDevice != null) {
    	            		dbraidctrldevice = modifiedRaidDevice;
    	            	}
    	            }
                }
            }
            //End of remove
            Map < String, Object> dbmap = ConverterUtils.convertJSONObjectToMapObject(
                    dbraidctrldevice);
            
            if (StringUtils.isBlank(payloadraidctrldevice)) {
            	LOG.INFO(this, "should compare disk size if no raid ctrl found");
            	found =  false;
            	RAIDValidator raidvalidator = new RAIDValidator();
    	    	String value_disksize = raidvalidator.getTotalDiskSize(payloadEntity).toString();
    	    	if(null != dbmap){
    	    		for(String key : dbmap.keySet()){
    	    			if(key.contains("TotalLogicalDiskSize")){
    	    				BigInteger totalCMSLogicalDiskSize = BigInteger.valueOf(0);
                        	totalCMSLogicalDiskSize = new BigInteger((String) dbmap.get(key));
                        	boolean diskmatch = raidvalidator.compareDiskSizes(totalCMSLogicalDiskSize, new BigInteger(value_disksize));
                        	if(diskmatch){
                        		found =  true;
                        		break;
                        	}
    	    			}
    	    		}
    	    		
    	    		
    	    	}
    	    	if(!found){
    	    		if(PaasContext.getBooleanProperty("enable.sku.storage.validate", false)){
    	    			if(FaultReport.STATUS.OK.equals(raidvalidator.differentiateSkuByDiskComponent(payloadEntity, sku,null,true))){
    	    				found = true;
    	    			}
    	    		}
    	    		
    	    	}
    	    	
            	
            }else{
            	Map < String, Object> payloadmap = ConverterUtils.convertJSONObjectToMapObject(
                         payloadraidctrldevice);
            	if(null != dbmap){
            		 for (String key: payloadmap.keySet()) {
                         if (!dbmap.containsKey(key)) {
                             dbmap.put(key, payloadmap.get(key));
                             updateskuEntity.set("notindb-raidctrldevice", payloadraidctrldevice);
                             found = false;
                         } else if(key.contains("TotalLogicalDiskSize")){
                         	BigInteger payloadTotalLogicalDiskSize = BigInteger.valueOf(0);
                         	BigInteger totalCMSLogicalDiskSize = BigInteger.valueOf(0);
                         	
                         	totalCMSLogicalDiskSize = new BigInteger((String) dbmap.get(key));
                         	payloadTotalLogicalDiskSize = new BigInteger((String)payloadmap.get(key));
                         	
                         	RAIDValidator validator = new RAIDValidator();
                         	found = validator.compareDiskSizes(totalCMSLogicalDiskSize, payloadTotalLogicalDiskSize);
                         	
                         }
                         if (found == false) {
                         	break;
                         }
                     }
                     String jsonstr = ConverterUtils.convertMapToJsonString(dbmap);
                     addAttributes(updateskuEntity, StateConstants.RAID_CTRL_DEVICE, jsonstr);
            	}else{
            		 addAttributes(updateskuEntity, StateConstants.RAID_CTRL_DEVICE, payloadraidctrldevice);
                     found = false;
            	}
            }
           
        } catch (Exception e) {
            LOG.ERROR(this, "yamlsku - failed to update raidctrldevice : " + e.getMessage());
            //worse case set db values to the entity
            addAttributes(updateskuEntity, StateConstants.RAID_CTRL_DEVICE, sku.get(StateConstants.RAID_CTRL_DEVICE));
        }
        return found;
    }

    private boolean updatenicspeed(Entity payloadEntity, Entity sku, Entity updateskuEntity) { 
    	boolean found = true;
        try {
            String payloadnicspeed = payloadEntity.get(StateConstants.NIC_SPEEDS);
            String dbnicspeed = sku.get(StateConstants.NIC_SPEEDS);
            Map<String, String> payloadnicspeedmap = ConverterUtils.convertToJSONMap(payloadnicspeed);
            Map<String, String> dbnicspeedmap = ConverterUtils.convertToJSONMap(dbnicspeed);
            Map<String, String> notpresentmap = new HashMap<String, String>();
            if (dbnicspeedmap != null) {
                for (String key: payloadnicspeedmap.keySet()) {
                    if (dbnicspeedmap.containsKey(key)) {
                        List<String> payloadNicSpeeds = PayloadValidatorUtil.tokenizeString(
                            payloadnicspeedmap.get(key), ",");
                        List<String> dbNicSpeeds = PayloadValidatorUtil.tokenizeString(dbnicspeedmap.get(
                            key), ",");
                        for (String payloadspeed: payloadNicSpeeds) {
                            if (!dbNicSpeeds.contains(payloadspeed)) {
                                dbNicSpeeds.add(payloadspeed);
                                notpresentmap.put(key, payloadspeed);
                                found = false;
                            } 
                        }
                        dbnicspeedmap.put(key, dbNicSpeeds.toString().replace("[", "").replace("]", ""));
                        addAttributes(updateskuEntity, StateConstants.NIC_SPEEDS, ConverterUtils.convertMapToJsonString(
                            dbnicspeedmap));
                        if(notpresentmap != null && notpresentmap.size() > 0) {
                        	updateskuEntity.set("notindb-nicspeeds", notpresentmap.toString());
                        }
                    } else {
                        dbnicspeedmap.put(key, payloadnicspeedmap.get(key));
                        addAttributes(updateskuEntity, StateConstants.NIC_SPEEDS, ConverterUtils.convertMapToJsonString(
                            dbnicspeedmap));
                        found = false;
                    }
                }
            } else {
                addAttributes(updateskuEntity, StateConstants.NIC_SPEEDS, payloadEntity.get(StateConstants.NIC_SPEEDS));
                found = false;
            }
        } catch (Exception e) {
            LOG.ERROR(this, "yamlsku - failed to update nicspeed : " + e.getMessage());
            addAttributes(updateskuEntity, StateConstants.NIC_SPEEDS, sku.get(StateConstants.NIC_SPEEDS));
        }
        return found;
    }

    private boolean updateRaidCtrlRaidLevel(Entity payloadEntity, Entity sku, Entity updateskuEntity) {
    	boolean found = false;
        try {
            String payloadraidctrlraidlevel = payloadEntity.get(StateConstants.RAID_CTRL_RAIDLEVELS);
            String dbraidctrlraidlevel = sku.contains("raidctrlraidlevels") ? sku.get("raidctrlraidlevels") :
                "";
            if (StringUtils.isBlank(payloadraidctrlraidlevel)) {
            	return true;
            }

            if (!StringUtils.isBlank(dbraidctrlraidlevel)) {
                List < String > payloadlist = Arrays.asList(payloadraidctrlraidlevel.split("\\s*,\\s*"));
                List < String > dblist = Arrays.asList(dbraidctrlraidlevel.split("\\s*,\\s*"));
                List < String > pendinglist = compareListOfString(payloadlist, dblist);
                if (pendinglist != null && pendinglist.size() > 0) {
                    addAttributes(updateskuEntity, StateConstants.RAID_CTRL_RAIDLEVELS,
                        dbraidctrlraidlevel + "," + pendinglist.toString().replace("[", "").replace(
                            "]", ""));
                    updateskuEntity.set("notindb-raidctrlraidlevels", pendinglist.toString());
                } else {
                	found = true;
                    addAttributes(updateskuEntity, StateConstants.RAID_CTRL_RAIDLEVELS, dbraidctrlraidlevel);
                }
            } else {
                addAttributes(updateskuEntity, StateConstants.RAID_CTRL_RAIDLEVELS, 
                    payloadraidctrlraidlevel);
            }
        } catch (Exception e) {
            LOG.ERROR(this, "yamlsku - failed to update raidctrlraidlevel : " + e.getMessage());
            addAttributes(updateskuEntity, StateConstants.RAID_CTRL_RAIDLEVELS, sku.get(StateConstants.RAID_CTRL_RAIDLEVELS));
        }
        return found;
    }

    private boolean updateRaidCtrlVersion(Entity payloadEntity, Entity sku, Entity updateskuEntity) {
    	boolean found = false;
        try {
            String payloadtraidctrlversion = payloadEntity.get(StateConstants.RAID_CTRL_VERSIONS);
            String raidctrlversionsdb = sku.contains("raidctrlversions") ? sku.get("raidctrlversions") : "";
            if (StringUtils.isBlank(payloadtraidctrlversion)) {
            	return true;
            }

            if (!StringUtils.isBlank(raidctrlversionsdb)) {
                JSONObject dbraidctrlversion = ConverterUtils.convertToJSONObject(raidctrlversionsdb);
                JSONObject payloadraidctrlversion = ConverterUtils.convertToJSONObject(
                    payloadtraidctrlversion);
                String dbversion = dbraidctrlversion.containsKey(StateConstants.VERSIONS) ?
                    dbraidctrlversion.getString(StateConstants.VERSIONS) : "";
                String latestversion = dbraidctrlversion.containsKey(StateConstants.LATEST_VERSION) ?
                    dbraidctrlversion.getString(StateConstants.LATEST_VERSION) : "";
                String payloadversion = payloadraidctrlversion.containsKey(StateConstants.VERSIONS) ?
                    payloadraidctrlversion.getString(StateConstants.VERSIONS) : "";

                found = PayloadValidatorUtil.splitStringToCompare(dbversion, payloadversion);
                if (found == true) {
                    addAttributes(updateskuEntity, StateConstants.RAID_CTRL_VERSIONS,
                        raidctrlversionsdb);
                } else {
                    addAttributes(updateskuEntity, StateConstants.RAID_CTRL_VERSIONS,
                        convertVersionsToJson(latestversion, dbversion, payloadversion));
                    updateskuEntity.set("notindb-raidctrlversions", payloadversion);
                }
            } else {
                addAttributes(updateskuEntity, StateConstants.RAID_CTRL_VERSIONS, 
                    payloadtraidctrlversion);
            }
        } catch (Exception e) {
            LOG.ERROR(this, "yamlsku - failed to update raidctrlversion : " + e.getMessage());
            addAttributes(updateskuEntity, StateConstants.RAID_CTRL_VERSIONS, sku.get(StateConstants.RAID_CTRL_VERSIONS));
        }
        return found;
    }

    private boolean updateBMC(Entity payloadEntity, Entity sku, Entity updateskuEntity) {
    	boolean found = false;
        try {
            String bmcpayloadversion = payloadEntity.get(StateConstants.BMC_VERSIONS);
            String bmcdbversion = sku.get("bmcversions");

            if (!StringUtils.isBlank(bmcdbversion)) {
                JSONObject dbbmcversion = ConverterUtils.convertToJSONObject(bmcdbversion);
                JSONObject payloadbmcversion = ConverterUtils.convertToJSONObject(bmcpayloadversion);
                String dbversion = dbbmcversion.containsKey(StateConstants.VERSIONS) ?
                    dbbmcversion.getString(StateConstants.VERSIONS) : "";
                String latestversion = dbbmcversion.containsKey(StateConstants.LATEST_VERSION) ?
                    dbbmcversion.getString(StateConstants.LATEST_VERSION) : "";
                String payloadversion = payloadbmcversion.containsKey(StateConstants.VERSIONS) ?
                    payloadbmcversion.getString(StateConstants.VERSIONS) : "";

                found = PayloadValidatorUtil.splitStringToCompare(dbversion, payloadversion);
                if (found == true) {
                    addAttributes(updateskuEntity, StateConstants.BMC_VERSIONS, bmcdbversion);
                } else {
                    addAttributes(updateskuEntity, StateConstants.BMC_VERSIONS, convertVersionsToJson(
                        latestversion, dbversion, payloadversion));
                    updateskuEntity.set("notindb-bmcversions", payloadversion);
                }
            } else {
                addAttributes(updateskuEntity, StateConstants.BMC_VERSIONS,  bmcpayloadversion);
            }
        } catch (Exception e) {
            LOG.ERROR(this, "yamlsku - failed to update update bmc : " + e.getMessage());
            addAttributes(updateskuEntity, StateConstants.BMC_VERSIONS, sku.get(StateConstants.BMC_VERSIONS));
        }
        return found;
    }

    private boolean updateBIOS(Entity payloadEntity, Entity sku, Entity updateskuEntity) {
    	boolean found = false;
        try {
            String biospayloadversion = payloadEntity.get(StateConstants.BIOS_VERSIONS);
            String biosdbversion = sku.get("biosversions");

            if (!StringUtils.isBlank(biosdbversion)) {
                JSONObject dbbiosversion = ConverterUtils.convertToJSONObject(biosdbversion);
                JSONObject payloadbiosversion = ConverterUtils.convertToJSONObject(biospayloadversion);
                String dbversion = dbbiosversion.containsKey(StateConstants.VERSIONS) ?
                    dbbiosversion.getString(StateConstants.VERSIONS) : "";
                String latestversion = dbbiosversion.containsKey(StateConstants.LATEST_VERSION) ?
                    dbbiosversion.getString(StateConstants.LATEST_VERSION) : "";
                String payloadversion = payloadbiosversion.containsKey(StateConstants.VERSIONS) ?
                    payloadbiosversion.getString(StateConstants.VERSIONS) : "";

                found = PayloadValidatorUtil.splitStringToCompare(dbversion, payloadversion);
                if (found == true) {
                    addAttributes(updateskuEntity, StateConstants.BIOS_VERSIONS, biosdbversion);
                } else {
                    addAttributes(updateskuEntity, StateConstants.BIOS_VERSIONS,
                        convertVersionsToJson(latestversion, dbversion, payloadversion));
                    updateskuEntity.set("notindb-biosversions", payloadversion);
                }
            } else {
                addAttributes(updateskuEntity, StateConstants.BIOS_VERSIONS, 
                    biospayloadversion);
            }
        } catch (Exception e) {
            LOG.ERROR(this, "yamlsku - failed to update bios : " + e.getMessage());
            addAttributes(updateskuEntity, StateConstants.BIOS_VERSIONS, sku.get(StateConstants.BIOS_VERSIONS));
        }
        return found;
    }

    private boolean updateProcessors(Entity payloadEntity, Entity sku, Entity updateskuEntity) {
    	boolean found = false;
        try {
            String dbProcessor = sku.get(StateConstants.PROCESSORS);
            String payloadProcessor = payloadEntity.get(StateConstants.PROCESSORS);
            List < String > dbprocessorsList = PayloadValidatorUtil.tokenizeString(dbProcessor, ",");
            List < String > payloadprocessorsList = PayloadValidatorUtil.tokenizeString(
                payloadProcessor, ",");
            List < String > notpresentinDB = compareListOfString(payloadprocessorsList,
                dbprocessorsList);
            if (notpresentinDB != null && notpresentinDB.size() > 0) {
                addAttributes(updateskuEntity, StateConstants.PROCESSORS,
                    dbProcessor +","+ notpresentinDB.toString().replace("[", "").replace("]", ""));
                updateskuEntity.set("notindb-processors", notpresentinDB.toString());
            } else {
                addAttributes(updateskuEntity, StateConstants.PROCESSORS, dbProcessor);
                found = true;
            }
        } catch (Exception e) {
            LOG.ERROR(this, "yamlsku - failed to update processor : " + e.getMessage());
            addAttributes(updateskuEntity, StateConstants.PROCESSORS, sku.get(StateConstants.PROCESSORS));
            
        }
        return found;
    }
    
    public boolean compareIntegers(String s1, String s2) {
        if (Integer.parseInt(s1) == Integer.parseInt(s2)) {
            return true;
        }
        return false;
    }

    public List < String > compareListOfString(List < String > list1, List < String > list2) {
        List < String > uncommonList = (List < String > ) CollectionUtils.subtract(list1, list2);
        return uncommonList;
    }

    public void addAttributes(Entity e, String attrName, String attrValue) {
        e.set(attrName, attrValue);
    }

    private String convertVersionsToJson(String latestversion, String version, String newversion) {
        if (newversion == null && version != null && version.length() > 0) {
            version = "{\"latestversion\":\"" + latestversion + "\",\"versions\":\"" + version + "\"}";
        } else {
            version = "{\"latestversion\":\"" + latestversion + "\",\"versions\":\"" + version + "," +
                newversion + "\"}";
        }
        return version;
    }
}
