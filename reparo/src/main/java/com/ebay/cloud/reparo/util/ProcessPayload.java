package com.ebay.cloud.reparo.util;

import java.util.AbstractMap;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Pattern;

import org.apache.commons.lang.StringUtils;
import org.codehaus.jackson.map.ObjectMapper;
import org.jsoup.helper.Validate;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.cms.CMSUpdate;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.multisku.FactsEnum;
import com.ebay.cloud.reparo.multisku.InterfaceTags;
import com.ebay.cloud.reparo.multisku.validators.PayloadValidator;
import com.ebay.cloud.reparo.multisku.validators.PayloadValidatorUtil;
import com.ebay.cloud.reparo.multisku.validators.ProcessorValidator;
import com.ebay.cloud.reparo.multisku.validators.ProcessorValidator.AssetProcessor;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateUpdate;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import net.sf.json.JSONArray;
import net.sf.json.JSONObject;

public class ProcessPayload {
    private static final String UNDERSCORE = "_";
    private static final String SLASH = "/";

    private Entity miniOsDetails;
    private Map<String, String> attributes = new HashMap<String, String>();
    private static final String NIC_REGEX = "^nic\\d{1}_bootif";
    private static Pattern pattern = Pattern.compile(NIC_REGEX);
    public ProcessPayload(String miniOsPayload) {
        miniOsDetails = convertPayload(miniOsPayload);
    }
    
    private Entity convertPayload(String yamlpayload) {
        try {
            EntityResult yamlEntityResult = ConverterUtils.convertYaml(yamlpayload, null);
            Validate.isTrue(yamlEntityResult.getTotalNum() == 1, "Invalid number of yaml entities");
            return yamlEntityResult.getSingle();

        } catch (Exception ex) {
            LOG.WARN(ConverterUtils.class, "Failure converting yamlString: " + 
                    yamlpayload + " Error: " + ex.getMessage());
        }
        return null;
    }

    public String getAssetMemory() {
        return miniOsDetails.get(FactsEnum.Memory.getKey());
    }

     
    public String getAssetSerial() {
        return miniOsDetails.get(FactsEnum.SerialNumber.getKey());
    }
    
    public String getBmcUsers() {
        return miniOsDetails.get(FactsEnum.BMC_USERS.getKey());
    }
    
    public String getBiosVersion() {
        return miniOsDetails.get(FactsEnum.BIOS_VERSION.getKey());
    }
    
    public String getBmcVersion() {
        return miniOsDetails.get(FactsEnum.BMC_VERSION.getKey());
    }
     
    public Map<String, String> getBiosDetails() {
        return this.getPayloadUsingKeyword(FactsEnum.BIOS_KEYWORD
                .getKey() + UNDERSCORE, miniOsDetails);
    }

     
    public Map<String, String> getBmcDetails() {
        return this.getPayloadUsingKeyword(FactsEnum.BMC_KEYWORD
                .getKey() + UNDERSCORE, miniOsDetails);
    }
    public String getSpcEpUrl(){
    	String spc_url =  miniOsDetails.contains(StateConstants.SPC_EP)?miniOsDetails.get(StateConstants.SPC_EP):"";
    	return spc_url;
    }
    
    public String getBoardSerialNumber(){
    	String boardSerial =  miniOsDetails.contains(StateConstants.BOARD_SERIAL_NUMBER)?miniOsDetails.get(StateConstants.BOARD_SERIAL_NUMBER):"";
    	return boardSerial;
    }
    
    public List<String> getDimms(){
    	ArrayList<String> dimmList = new ArrayList<String>();
    	JsonParser parser = new JsonParser();
    	for (int i=0;i<30;i++) {
    		try {
    			String product =  miniOsDetails.contains("memory_slot_"+i+"::product")?miniOsDetails.get("memory_slot_"+i+"::product"):"";
    			String vendor =  miniOsDetails.contains("memory_slot_"+i+"::vendor")?miniOsDetails.get("memory_slot_"+i+"::vendor"):"";
    			String serial =  miniOsDetails.contains("memory_slot_"+i+"::serial")?miniOsDetails.get("memory_slot_"+i+"::serial"):"";
    			String size =  miniOsDetails.contains("memory_slot_"+i+"::size")?miniOsDetails.get("memory_slot_"+i+"::size"):"";
    			String slot =  miniOsDetails.contains("memory_slot_"+i+"::slot")?miniOsDetails.get("memory_slot_"+i+"::slot"):"";
    			String clock =  miniOsDetails.contains("memory_slot_"+i+"::clock")?miniOsDetails.get("memory_slot_"+i+"::clock"):"";
    			JsonObject res = new JsonObject();
				res.addProperty("product", product);
				res.addProperty("vendor", vendor);
				res.addProperty("serial", serial);
				res.addProperty("size", size);
				res.addProperty("slot", slot);
				res.addProperty("clock", clock);
				dimmList.add(res.toString());
    			/*
    			String dimmInfo =  miniOsDetails.contains("memory_slot_"+i+"::children")?miniOsDetails.get("memory_slot_"+i+"::children"):"";
	    		if(StringUtils.isNotBlank(dimmInfo)) {
	    			if(dimmInfo.contains("=>")) {
	    				dimmInfo = dimmInfo.replaceAll("=>", "=");
	    			}else {
	    				dimmInfo = dimmInfo.replaceAll("=", "\"=\"").replaceAll(", ", "\", \"").replaceAll("\\{", "{\"").replaceAll("\\}", "\"}").replaceAll("\\}\", \"\\{", "}, {");
	    			}
	    			JsonArray tempResult = parser.parse(dimmInfo).getAsJsonArray();
	    			if(tempResult!=null && tempResult.size()>0){
	    				for(JsonElement dimm: tempResult) {
	    					dimmList.add(dimm.toString());
	    				}
	    				
	    			}
	    		}*/
    		}catch(Exception ignore) {}
    	}
    	
    	return dimmList;
    }
    
    public String getMainNicSubnet() throws Exception{
    	
    	Map<String,String> attrs = miniOsDetails.getAll();
    	String mainNic = null;
    	String subnetResourceId = "";
    	for(Map.Entry<String, String> entry : attrs.entrySet()){
    		String key = entry.getKey();
    		if(pattern.matcher(key).find()){
    			if("yes".equalsIgnoreCase(miniOsDetails.get(key))){
    				mainNic = key;
    				break;
    			}
    		}
    		
    	}
    	if(StringUtils.isNotBlank(mainNic)){
    		String mainNicIndex = mainNic.substring(StateConstants.NIC_PREFIX.length(), StateConstants.NIC_PREFIX.length()+1);
    		String network = miniOsDetails.get(String.format(FactsEnum.Interface_network.getKey(), new Integer(mainNicIndex)));
    		String netmask = miniOsDetails.get(String.format(FactsEnum.Interface_netmask.getKey(), new Integer(mainNicIndex)));
    		String mask_fragList[] = netmask.split("\\.");
    		int count = 0;
    		for(String mask_frag : mask_fragList){
    			int value = Integer.parseInt(mask_frag);
    			for(;value != 0;++count){
    				value &= value - 1;
    			}
    		}
    		subnetResourceId = network+SLASH+String.valueOf(count);
    	}
    	return subnetResourceId.trim();
    }
    
    /**
     * get all linked subnets
     * @return
     */
    public List<String> getLinkedSubnets(){
    	Set<String> linkedSubnets = new HashSet<>();
    	try {
			List<Map<String,String>> sortedInterfaces = getSortedInterfaces(null);
			for(Map<String,String> interfaces : sortedInterfaces) {
	            String interfaceIndex = interfaces.get(FactsEnum.Interface_index.getKey());
	            String linkKeyword = interfaces.get(String.format( FactsEnum.Interface_link.getKey(), Integer.parseInt(interfaceIndex)));
	            String macAddress = interfaces.get(String.format(FactsEnum.Interface_macaddress.getKey(), Integer.parseInt(interfaceIndex)));
	            if(!StringUtils.equalsIgnoreCase(linkKeyword, "yes")){
	            	LOG.DEBUG(this, "not linked interface "+macAddress);
	            	continue;
	            }
	            String network = interfaces.get(String.format(FactsEnum.Interface_network.getKey(), Integer.parseInt(interfaceIndex)));
	            String netmask = interfaces.get(String.format(FactsEnum.Interface_netmask.getKey(), Integer.parseInt(interfaceIndex)));
	            String mask_fragList[] = netmask.split("\\.");
	    		int count = 0;
	    		for(String mask_frag : mask_fragList){
	    			int value = Integer.parseInt(mask_frag);
	    			for(;value != 0;++count){
	    				value &= value - 1;
	    			}
	    		}
	    		String subnetResourceId = network+SLASH+String.valueOf(count);
	    		linkedSubnets.add(subnetResourceId);
	        }
			try {
				Map<String, String> bmcDetails = getBmcDetails();
				String bmcIPAddress = bmcDetails.get(FactsEnum.BMC_IPADDRESS.getKey());
		        String bmcNetMask =  bmcDetails.get(FactsEnum.BMC_NETMASK.getKey());
		        String subnet = "";
				String[] ipStrings = bmcIPAddress.split("\\.");
				String [] maskStrs = bmcNetMask.split("\\.");
				int count = 0;
				for(int i = 0 ; i < ipStrings.length ; i++){
					int ipInt = Integer.parseInt(ipStrings[i]);
					int mInt = Integer.parseInt(maskStrs[i]);
					int subInt = ipInt&mInt;
					if(i < ipStrings.length - 1){
						subnet = subnet+String.valueOf(subInt)+".";
					}else{
						subnet = subnet+String.valueOf(subInt);
					}
					for(;mInt != 0;++count){
						mInt &= mInt - 1;
	    			}
				}
				subnet = subnet+SLASH+String.valueOf(count);
				linkedSubnets.add(subnet);
			} catch (Exception e) {
				LOG.ERROR(this, e,"error parsing bmc subnet");
			}
		} catch (Exception e) {
			LOG.ERROR(this, e,"error parsing linked subnets");
		}
    	LOG.INFO(this, "linked subnets :"+StringUtils.join(linkedSubnets, ","));
    	return new ArrayList<>(linkedSubnets);
    }
    public String getManufacturer() {
        String manif = miniOsDetails.get(FactsEnum.Manufacturer.getKey());
        if (manif != null && StringUtils.containsIgnoreCase(manif, "Oracle")) {
        	return "SUN";
        } else if (manif != null && StringUtils.containsIgnoreCase(manif, "dell")) {
        	return "DELL";
        }
        return manif;
    }
    
    public String getProductName() {
        return miniOsDetails.get(FactsEnum.ProductName.getKey());
    }
    
    public String getAssetTag() {
        return miniOsDetails.get(FactsEnum.AssetTag.getKey());
    }
    
    public String getEfi() {
        return miniOsDetails.get(FactsEnum.Efi.getKey());
    }
    
    public String getDomain() {
        String domain = miniOsDetails.contains(StateConstants.DOMAIN) ? miniOsDetails.get(StateConstants.DOMAIN) : "";
        if (StringUtils.isBlank(domain)) {
            return null;
        }
      return domain; 
    }
     
    public List<Map<String, String>> getDisks() {
        String diskCount = miniOsDetails.get(FactsEnum.Disk_count
                .getKey());
        if (diskCount == null)
            return Collections.emptyList();
        int count = Integer.parseInt(diskCount);
        List<Map<String, String>> assetDisks = new ArrayList<Map<String, String>>();
        for (int i = 1; i <= count; i++) {
            String keyWord = String.format(
                    FactsEnum.Disk_keyword.getKey(), i);
            Map<String, String> diskDetails = this
                    .getPayloadUsingKeyword(keyWord + UNDERSCORE, miniOsDetails);
            assetDisks.add(diskDetails);
        }
        return assetDisks;
    }
    
    public List<Map<String, String>> getRaidDisks() {
        String diskCount = miniOsDetails.get(FactsEnum.Disk_count
                .getKey());
        if (diskCount == null)
            return Collections.emptyList();
        int count = Integer.parseInt(diskCount);
        List<Map<String, String>> assetDisks = new ArrayList<Map<String, String>>();       
        String keyWord = String.format(FactsEnum.Disk_raid_keyword.getKey());
        Map<String, String> diskDetails = this
                .getPayloadUsingKeyword(keyWord + UNDERSCORE, miniOsDetails);            
        assetDisks.add(diskDetails);
        
        return assetDisks;
    }

     
    public List<Map<String, String>> getSortedInterfaces(
            List<Map<String, String>> interfaces) throws Exception {
        if (interfaces == null || interfaces.size() == 0)
            interfaces = PayloadValidatorUtil.getInterfaces(miniOsDetails);

        List<Map<String, String>> sortedInterfaces = new ArrayList<Map<String, String>>();
        Map<String, String> eth0 = new HashMap<String, String>();

        for (int j = 0; j < interfaces.size(); j++) {
            if (eth0.size() == 0) {
                // if nicX_bootif=yes, consider it to be the eth0 interface
                String bootifKeyword = String.format(
                        FactsEnum.Interface_bootIf.getKey(), j + 1);
                if (interfaces.get(j).containsKey(bootifKeyword)
                        && "yes".equalsIgnoreCase(interfaces.get(j).get(
                                bootifKeyword))) {
                    eth0 = interfaces.get(j);
                    continue;
                }
            }
            // check if nicX_link=yes, if not ignore the interface
            String linkKeyword = String.format(
                    FactsEnum.Interface_link.getKey(), j + 1);
            String speedKeyword = String.format(
                    FactsEnum.Interface_speed.getKey(), j + 1);
            
            if (!interfaces.get(j).containsKey(linkKeyword)
                    || !"yes".equalsIgnoreCase(interfaces.get(j).get(
                            linkKeyword))) {
                continue;
            }
            
			// If nic link is yes but speed is not specified, set it to unknown: CLCM-5981
			if (!interfaces.get(j).containsKey(speedKeyword)) {
				LOG.INFO(this, "Nic link set to yes but no nic speed specified: " + interfaces.get(j).toString());
				interfaces.get(j).put(speedKeyword, "unknown");
				LOG.INFO(this, "After setting speed as unknown: " + interfaces.get(j).toString());
				//throw new Exception("Nic link set to yes but no nic speed specified." + interfaces.get(j).toString());
			}
            sortedInterfaces.add(interfaces.get(j));
        }

        // sort the interfaces based on the nic speed value, higher value
        // precedes lower ones
        Collections.sort(sortedInterfaces,
                new Comparator<Map<String, String>>() {
                    public int compare(final Map<String, String> o1,
                            final Map<String, String> o2) {
                        String intIndex1 = o1
                                .get(FactsEnum.Interface_index.getKey());
                        String intIndex2 = o2
                                .get(FactsEnum.Interface_index.getKey());

                        String speed1 = o1.get(String.format(
                                FactsEnum.Interface_speed.getKey(),
                                new Integer(intIndex1)));
                        String speed2 = o2.get(String.format(
                                FactsEnum.Interface_speed.getKey(),
                                new Integer(intIndex2)));

                        if (speed1 != null && speed2 != null) {
                            speed1 = speed1.replaceAll("\\s", "");
                            speed2 = speed2.replaceAll("\\s", "");
                        }
                        PayloadValidator payloadValidator = new PayloadValidator();
                        Integer speed1NumValue = payloadValidator.getSpeedNumericValue(speed1);
                        Integer speed2NumValue = payloadValidator.getSpeedNumericValue(speed2);
                        return speed2NumValue.compareTo(speed1NumValue);
                    }
                });
        if (eth0.size() > 0)
            sortedInterfaces.add(0, eth0);
        int size = sortedInterfaces.size();
        for (int j = 0; j < interfaces.size(); j++) {
            String linkKeyword = String.format(
                    FactsEnum.Interface_link.getKey(), j + 1);
            if (interfaces.get(j).containsKey(linkKeyword)
                    && "no".equalsIgnoreCase(interfaces.get(j).get(linkKeyword))) {
                sortedInterfaces.add(size, interfaces.get(j));
                size++;
            }
        }
        return sortedInterfaces;
    }

    public JSONArray getAssetNetworkInfo() throws Exception {
        List<Map<String,String>> sortedInterfaces = getSortedInterfaces(null);
        JSONArray interfaceArray = new JSONArray();

        int ifindex = 1;
        for(Map<String,String> interfaces : sortedInterfaces) {
            JSONObject interfaceObject = new JSONObject();
            String interfaceIndex = interfaces.get(FactsEnum.Interface_index.getKey());
            String macAddress = interfaces.get(String.format(FactsEnum.Interface_macaddress.getKey(),Integer.parseInt(interfaceIndex)));
            if (StringUtils.isNotBlank(macAddress)) {
                interfaceObject.put(StateConstants.MAC, macAddress.toUpperCase());
                if (ifindex == 1) {
                    attributes.put(StateConstants.ETHMAC, macAddress.toUpperCase());
                }
            }
            interfaceObject.put(StateConstants.IP, 
                    interfaces.get(String.format(FactsEnum.Interface_ipaddress.getKey(),Integer.parseInt(interfaceIndex))));
            interfaceObject.put(StateConstants.INTERFACE_SPEED, 
                    interfaces.get(String.format(FactsEnum.Interface_speed.getKey(),Integer.parseInt(interfaceIndex))));
            interfaceObject.put(StateConstants.INTERFACE_LINK, 
                    interfaces.get(String.format(FactsEnum.Interface_link.getKey(),Integer.parseInt(interfaceIndex))));
            interfaceObject.put(StateConstants.INTERFACE_VERSION, 
                    interfaces.get(String.format(FactsEnum.Interface_version.getKey(),Integer.parseInt(interfaceIndex))));
            interfaceObject.put(StateConstants.INTERFACE_INDEX, String.valueOf(ifindex));
            ifindex++;
            interfaceArray.add(interfaceObject);
        }
        
        // Get the SP interface also
        JSONObject spObject = new JSONObject();
        Map<String, String> bmcDetails = getBmcDetails();
        String bmcMacAddress = bmcDetails.get(FactsEnum.BMC_MACADDRESS
                .getKey());
        if (StringUtils.isNotBlank(bmcMacAddress)) {
            spObject.put(StateConstants.MAC, bmcMacAddress.toUpperCase());
        }
        spObject.put(StateConstants.IP, bmcDetails.get(FactsEnum.BMC_IPADDRESS.getKey()));
        attributes.put(StateConstants.DHCP_LOM_IP, bmcDetails.get(FactsEnum.BMC_IPADDRESS.getKey()));
        spObject.put(StateConstants.INTERFACE_INDEX, InterfaceTags.sp.name());
        
        interfaceArray.add(spObject);
        return interfaceArray;     
    }
    

     
    public List<Map<String, String>> getMetaDisks() {
        String diskCount = miniOsDetails.get(FactsEnum.MetaDisk_count
                .getKey());
        if (diskCount == null)
            return Collections.emptyList();
        int count = Integer.parseInt(diskCount);
        List<Map<String, String>> metaDisks = new ArrayList<Map<String, String>>();
        for (int i = 1; i <= count; i++) {
            String keyWord = String.format(
                    FactsEnum.MetaDisk_keyword.getKey(), i);
            Map<String, String> diskDetails = 
                    PayloadValidatorUtil.getPayloadUsingKeyword(keyWord + UNDERSCORE, miniOsDetails);
            metaDisks.add(diskDetails);
        }
        return metaDisks;
    }
    
    public Map<String, String> getRootDiskDetails() {
        List<Map<String, String>> assetDisks = null;
        List<Map<String, String>> metaDisks = getMetaDisks();

        if (metaDisks != null && !metaDisks.isEmpty()) {
            assetDisks = metaDisks;
        } else {
            assetDisks = getDisks();
        }

        long minCapacity = 0;
        Map<String, String> rootDisk = null;
        int i = 1;
        String diskKey = null;
        for (Map<String, String> diskDetails : assetDisks) {
            if (metaDisks != null && !metaDisks.isEmpty()) {
                diskKey = String.format(
                        FactsEnum.MetaDisk_size.getKey(), i);
            } else {
                diskKey = String
                        .format(FactsEnum.Disk_size.getKey(), i);
            }

            if (diskDetails.get(diskKey) != null) {
                long diskSize = Long.parseLong(diskDetails.get(diskKey));
                if (minCapacity == 0) {
                    minCapacity = diskSize;
                    rootDisk = diskDetails;
                } else {
                    if (diskSize < minCapacity) {
                        minCapacity = diskSize;
                        rootDisk = diskDetails;
                    }
                }
            }
            i++;
        }
        return rootDisk;
    }

     
    public AbstractMap<String,String> getPayloadUsingKeyword(String keyWord, Entity yamlEntity) {
        Set<String> keySet = yamlEntity.getKeys();
        AbstractMap<String,String> keyValuePair = new TreeMap<String,String>();
        for (String key : keySet) {
            if (key.startsWith(keyWord)) {
                keyValuePair.put(key, yamlEntity.get(key));
            }
        }
        return keyValuePair;
    }
     
    public String getPropertyvalue(String key) {
        return miniOsDetails.get(key);
    }

     
    public String getMainInterfaceMacAddress() throws Exception {
        List<Map<String, String>> sortedList = this.getSortedInterfaces(null);
        Map<String, String> sortedInterface = sortedList.get(0);
        String index = sortedInterface.get(FactsEnum.Interface_index
                .getKey());
        String macAddress = sortedInterface.get(String.format(
                FactsEnum.Interface_macaddress.getKey(), new Integer(
                        index).intValue()));
        if (macAddress != null) {
            return macAddress.toUpperCase();
        } else {
            return null;
        }
    }

    public boolean validatePayload(StringBuilder errorMessage) {
        errorMessage
                .append("The following details are missing from the asset payload : ");
        boolean isSuccessful = true;
        if (StringUtils.isEmpty(this.getManufacturer())) {
            isSuccessful = false;
            errorMessage.append("manufacturer");
        }

        if (StringUtils.isEmpty(this.getProductName())) {
            if (!isSuccessful) {
                errorMessage.append(",");
            }
            isSuccessful = false;
            errorMessage.append("product name");
        }
        if (PayloadValidatorUtil.getInterfaces(miniOsDetails).isEmpty()) {
            if (!isSuccessful) {
                errorMessage.append(",");
            }
            isSuccessful = false;
            errorMessage.append("interfaces");
        }

        if (this.getDisks().isEmpty()) {
            if (!isSuccessful) {
                errorMessage.append(",");
            }
            isSuccessful = false;   
            errorMessage.append("disks");
        }

        if (this.getAssetMemory() == null) {
            if (!isSuccessful) {
                errorMessage.append(",");
            }
            isSuccessful = false;
            errorMessage.append("memory");
        }
        
        if (this.getBiosDetails().isEmpty()) {
            if (!isSuccessful) {
                errorMessage.append(",");
            }
            isSuccessful = false;
            errorMessage.append("bios");
        }
        
        if (this.getBmcDetails().isEmpty()) {
            if (!isSuccessful) {
                errorMessage.append(",");
            }
            isSuccessful = false;
            errorMessage.append("bmc");
        }
        
        if (StringUtils.isBlank(this.getAssetSerial())) {
            if (!isSuccessful) {
                errorMessage.append(",");
            }
            isSuccessful = false;
            errorMessage.append("serial");
        }
        
        return isSuccessful;
    }
    
    private void setDiskDetails()
            throws Exception {
        Map<String, Object> diskDetails = new HashMap<String, Object>();
        List<Map<String, String>> disks = this.getDisks();
        int diskCount = disks.size();
        diskDetails.put("diskCount", new Integer(diskCount));
        List<Map<String, String>> metaDisks = this.getMetaDisks();
        if (!metaDisks.isEmpty()) {
            int metaDiskCount = metaDisks.size();
            diskDetails.put("metadiskCount", new Integer(metaDiskCount));
        }
        int i = 1;
        for (Map<String, String> disk : disks) {
            String diskId = String.format("disk%d", i);
            diskDetails.put(diskId, disk);
            i++;
        }

        i = 1;
        for (Map<String, String> disk : metaDisks) {
            String diskId = String.format("metadisk%d", i);
            diskDetails.put(diskId, disk);
            i++;
        }
        String resultInJson = new ObjectMapper().writeValueAsString(diskDetails);
        attributes.put("diskdetails", resultInJson);
    }
    
    private void setRootDiskDetails()
            throws Exception {
        Map<String, String> rootDisk = this.getRootDiskDetails();
        if (rootDisk != null) {
	        for (String key : rootDisk.keySet()) {
	            if (key.contains("id")) {
	                String diskId = rootDisk.get(key);
	                attributes.put("rootdiskwwn", diskId);
	            }
	            if (key.contains("serial")) {
	                String diskSerialNumber = rootDisk.get(key);
	                attributes.put("rootdiskserialnumber", diskSerialNumber);
	            }
	        }
        }
    }
    
    private void setRaidControllers()
            throws Exception {

        Map<String, Object> raidDetails = new HashMap<String, Object>();
        List<Map<String, String>> raidControllers = PayloadValidatorUtil.getRaidControllers(miniOsDetails);
        int raidCount = raidControllers.size();
        if (raidCount <= 0)
            return;
        raidDetails.put("raidCount", new Integer(raidCount));
        int i = 1;
        for (Map<String, String> raidController : raidControllers) {
            String raidControllerId = String.format("raidController%d", i);
            raidDetails.put(raidControllerId, raidController);
            i++;
        }
        String resultInJson = new ObjectMapper().writeValueAsString(raidDetails);
        attributes.put("raidcontrollers", resultInJson);
    }
    
    public void setProcessors()
            throws Exception {
        ProcessorValidator processorValidator = new ProcessorValidator();
        Map<String, Object> processorDetails = new HashMap<String, Object>();
        Integer phyProcessorCount = processorValidator.getPhysicalProcessorCount(miniOsDetails);
        Integer processorCount = processorValidator.getProcessorCount(miniOsDetails);
        processorDetails.put("physicalProcessorCount", phyProcessorCount);
        processorDetails.put("processorCount", processorCount);
        List<AssetProcessor> processorList = processorValidator.getProcessors(miniOsDetails);
        Map<String, Integer> procMap = new HashMap<String, Integer>();
        for (AssetProcessor processor : processorList) {
            String procDetails = processor.getProcessorDetails();
            if (!StringUtils.isEmpty(procDetails)) {
                if (!procMap.containsKey(procDetails)) {
                    procMap.put(procDetails, new Integer(1));
                } else {
                    Integer count = procMap.get(procDetails);
                    count++;
                    procMap.put(procDetails, count);
                }
            }
        }
        String procMapAsString = ConverterUtils.convertMapToJsonString(procMap);       
        processorDetails.put("processors", procMapAsString);
        String resultInJson = new ObjectMapper().writeValueAsString(processorDetails);
        attributes.put("processors", resultInJson);
    }
   
    public Map<String, String> getAttributes() throws Exception {
        attributes.put(StateConstants.MEMORY, getAssetMemory());
        attributes.put(StateConstants.SERIAL, getAssetSerial());
        attributes.put(StateConstants.MANUFACTURER, getManufacturer());
        attributes.put(StateConstants.PRODUCT_NAME, getProductName());
        String assetTag = getAssetTag();
        if (StringUtils.isNotBlank(assetTag)) {
            attributes.put(StateConstants.TAG, assetTag);
        }
        String efi = getEfi();
        if (StringUtils.isNotBlank(efi)) {
            attributes.put(StateConstants.EFI, efi);
        }
        
        if (getBiosDetails() != null && getBiosDetails().size() > 0) {
            attributes.put("biosdetails", ConverterUtils.convertMapToJsonString(getBiosDetails()));
        }

        if (this.getBmcDetails() != null && this.getBmcDetails().size() > 0) {
            Map<String, String> bmcdetails = getBmcDetails();
            attributes.put("bmcdetails", ConverterUtils.convertMapToJsonString(getBmcDetails()));
            attributes.put(StateConstants.MAC, bmcdetails.get("bmc_macaddress"));
        }
        setRootDiskDetails();
        setDiskDetails();
        setRaidControllers();
        setProcessors();
        attributes.put("networkInterfaces", getAssetNetworkInfo().toString());    
        return attributes;
    }

    public void updateRegisterAssetWiriInfo(final String assetid, String user, JSONObject result) throws Exception {
    	JSONArray dimmList = null;
    	String mbSerialNumber = null;
        try {        	
	        if (result.containsKey(JobConstants.ASSET_BOARD_SERIAL_NUMBER)) {
	        	mbSerialNumber = result.getString(JobConstants.ASSET_BOARD_SERIAL_NUMBER);        	
	        }
	        if (result.containsKey(JobConstants.ASSET_DIMMS)) {
	        	dimmList = (JSONArray)result.get(JobConstants.ASSET_DIMMS);        	
	        }
        }catch(Exception ignore) {}
        StateUpdate.registerAssetUpdateWiri(assetid, getAttributes(), mbSerialNumber, dimmList, user);
    }
    
    public void sddzUpdateRegisterAssetWiriInfo(final String assetid, String user, JSONObject result) throws Exception {
    	JSONArray dimmList = null;
    	String mbSerialNumber = null;
        try {        	
	        if (result.containsKey(JobConstants.ASSET_BOARD_SERIAL_NUMBER)) {
	        	mbSerialNumber = result.getString(JobConstants.ASSET_BOARD_SERIAL_NUMBER);        	
	        }
	        if (result.containsKey(JobConstants.ASSET_DIMMS)) {
	        	dimmList = (JSONArray)result.get(JobConstants.ASSET_DIMMS);        	
	        }
        }catch(Exception ignore) {}
        CMSUpdate.sddzRegisterAssetUpdateWiri(assetid, getAttributes(), mbSerialNumber, dimmList, user);
    }
}
