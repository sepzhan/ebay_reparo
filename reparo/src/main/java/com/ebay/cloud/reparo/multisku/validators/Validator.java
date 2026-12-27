package com.ebay.cloud.reparo.multisku.validators;


import org.apache.commons.lang3.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.multisku.SKUReport;

public abstract class Validator {
    
    public static final String UNKNOWN_SPEED = "UNKNOWN";
    public static final String REGEX_WHOLE_NUMBER = "(\\d*)(Gi?B)";
    public static final String REGEX_WHOLE_NUMBER_SPEED = "(\\d*)(Mb/s)";
    public static final String REGEX_DECIMAL_NUMBER = "(\\d*\\.\\d*)(Gi?B)";
    public static final String PHYSICAL_DISK_COUNT = "PhyDiskCount";
    
    
    abstract public FaultReport.STATUS validate(SKUReport report, Entity yamlEntity, 
            Entity skuInfo, Entity odbattributes, Entity payloadattributes,final Entity m_status, boolean reportFault);
    
    public static void addAttributes(Entity e, String attrName, String attrValue) {
    	if(null == e) return;
        e.set(attrName, attrValue);
    }
    protected FaultReport.STATUS compareVersions(SKUReport report, final String latestVersion, 
            final String versions, final String reportedVersion, final String versionType, final boolean reportFault) {
        
        Boolean found = false;
        if (!StringUtils.isBlank(latestVersion)) {
            found = PayloadValidatorUtil.splitStringToCompare(versions, reportedVersion);                
            if (found) {                 
                return FaultReport.STATUS.OK;
            } else {
                if(!StringUtils.isBlank(versions)) {
                  found = PayloadValidatorUtil.splitStringToCompare(versions, reportedVersion);
                  if (!found) {
                	  if(reportFault) {
	                      report.addFault(FaultReport.FAULT.SKU, 
	                              versionType+"_failure", "Payload version does not match with ODB SKU version",
	                              String.format("The %s version reported by the payload does not match " +
	                                    "the latest version or the versions provided in sku configuration. " +
	                                    "The version reported by the payload is %s. ", versionType, reportedVersion));
                	  }
                    return FaultReport.STATUS.DOWN;
                  } else {
                	  if(reportFault) {
	                      report.addFault(FaultReport.FAULT.BIOS, 
	                              versionType+"_failure", "Payload version does not match with ODB SKU version",
	                              String.format("The %s version reported by the payload is not the " +
	                                    "latest version provided in %s sku configuration " +
	                                    "It matches one of the existing versions. " +
	                                    "The version reported by the payload is %s. ", versionType, reportedVersion));
                	  }
                    return FaultReport.STATUS.WARNING;
                  }
                } 
            }
        } else { 
             if (!StringUtils.isBlank(versions)) {            
                  found = PayloadValidatorUtil.splitStringToCompare(versions, reportedVersion);
                  if (!found) {
                	  if(reportFault) {
	                      report.addFault(FaultReport.FAULT.SKU, 
	                              versionType+"_failure", "Payload version does not match with ODB SKU version",
	                              String.format("The %s version reported by the payload does not match the versions provided in " +
	                                    "sku configuration. At the same time the wisb model does not have the latest version.", versionType));
                	  }
                    return FaultReport.STATUS.DOWN;
                  } 
             }
        }
        return FaultReport.STATUS.DOWN;        
    }
    
    
}
