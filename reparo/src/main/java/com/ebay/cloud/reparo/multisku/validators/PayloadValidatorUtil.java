package com.ebay.cloud.reparo.multisku.validators;

import java.util.AbstractMap;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import org.apache.commons.lang3.StringUtils;
import org.jsoup.helper.StringUtil;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.multisku.FactsEnum;
import com.ebay.cloud.reparo.util.LOG;

public class PayloadValidatorUtil {
    public static final String UNDERSCORE = "_";
    
    protected static Boolean splitStringToCompare(String originalStr, String keyword) {   
        List<String> splitStrList = tokenizeString(originalStr, ",");
        if (splitStrList.contains(keyword)) {
           return true;
        } else {
            for (String str: splitStrList) {  //Check by ignoring cases
                if (keyword.trim().equalsIgnoreCase(str.trim())) {
                  return true;      
                } else if(keyword.trim().contains(str.trim())) {
                	return true;
                }
            }
            return false;
        }
    }
    
    protected static List<String> tokenizeString(String str, String delimiter) {
        String[] splitStrArray = str.split(delimiter);
        List<String> splitList = new ArrayList<String>();
        Collections.addAll(splitList, splitStrArray);
        return splitList;
    }
    
    public static List<Map<String, String>> getRaidControllers(Entity yamlEntity) {
        String raidCtrlCount = yamlEntity.contains(FactsEnum.RAID_COUNT.getKey()) ? 
                yamlEntity.get(FactsEnum.RAID_COUNT.getKey()) : "";
        if (StringUtil.isBlank(raidCtrlCount)) {
            return Collections.emptyList();
        }
        try {
            int count = Integer.parseInt(raidCtrlCount);
            List<Map<String, String>> raidControllers = new ArrayList<Map<String, String>>();
            for (int i =1; i <= count; i++) {    
               String keyWord = String.format(FactsEnum.RAID_KEYWORD.getKey(),i);
               Map<String, String> raidDetails = getPayloadUsingKeyword(keyWord + UNDERSCORE, yamlEntity);
               raidControllers.add(raidDetails);           
            }
           return raidControllers; 
        } catch (Exception ex) {            
            LOG.ERROR(PayloadValidatorUtil.class, "Exception while getting raid controllers " + ex);
            return Collections.emptyList();
        }          
    }
    
    public static Map <String, String> getRaidDiskDetails(Entity yamlEntity, int phyDiskSize) {
    	if (phyDiskSize == 0) {
    		return null;
    	}
    	Map <String, String> raidDiskDetailsMap = new HashMap <String, String> ();
    	try {
    		for (int i = 1; i <= phyDiskSize; i++) {
    			String sizekey = String.format(FactsEnum.Disk_size.getKey(), i);
    			String modelkey = String.format(FactsEnum.Disk_model.getKey(), i);
    			String vendorkey = String.format(FactsEnum.Disk_vendor.getKey(), i);
    			if (yamlEntity.contains(sizekey)) {
    				raidDiskDetailsMap.put(sizekey, yamlEntity.get(sizekey));
    			}
    			if (yamlEntity.contains(modelkey)) {
    				raidDiskDetailsMap.put(modelkey, yamlEntity.get(modelkey));
    			}
    			if (yamlEntity.contains(vendorkey)) {
    				raidDiskDetailsMap.put(vendorkey, yamlEntity.get(vendorkey));
    			}
    		}
    	} catch (Exception e) {
    		LOG.ERROR(PayloadValidatorUtil.class, "Exception while getting raid disk details " + e);
    		return null;
    	}
    	return raidDiskDetailsMap;
    }
    
    public static AbstractMap<String,String> getPayloadUsingKeyword(String keyWord, Entity yamlEntity) {
        Set<String> keySet = yamlEntity.getKeys();
        AbstractMap<String,String> keyValuePair = new TreeMap<String,String>();
        for (String key : keySet) {
            if (key.startsWith(keyWord)) {
                keyValuePair.put(key, yamlEntity.get(key));
            }
        }
        return keyValuePair;
    }
    
    public static List<Map<String, String>> getInterfaces(Entity yamlEntity) {
        String interfaceCount = yamlEntity.contains(FactsEnum.Interface_count.getKey()) ? 
                yamlEntity.get(FactsEnum.Interface_count.getKey()) : "";
        if (StringUtils.isBlank(interfaceCount)) {
            return Collections.emptyList();
        }  
        try {
            int count = Integer.parseInt(interfaceCount);
            List<Map<String, String>> interfaces = new ArrayList<Map<String, String>>();
            for (int i =1; i <= count; i++) {
                String keyWord = String.format(FactsEnum.Interface_keyword.getKey(),i);
                Map<String, String> interfaceDetails =  getPayloadUsingKeyword(keyWord + UNDERSCORE, yamlEntity);
                interfaceDetails.put(FactsEnum.Interface_index.getKey(), String.valueOf(i));
                LOG.DEBUG(PayloadValidator.class, "interface for "+i+ " is "+ interfaceDetails);
                interfaces.add(interfaceDetails);
            }
            return interfaces;
        } catch (Exception ex) {            
            LOG.ERROR(PayloadValidatorUtil.class, "Exception while getting interfaces " + ex);
            return Collections.emptyList();
        }        
    }
}
