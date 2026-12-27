package com.ebay.cloud.reparo.multisku.validators;

import net.sf.json.JSONObject;

import org.apache.commons.lang3.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.multisku.FactsEnum;
import com.ebay.cloud.reparo.multisku.SKUReport;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.util.ConverterUtils;
import com.ebay.cloud.reparo.util.LOG;

public class BIOSValidator extends Validator{
    
    @Override
    public FaultReport.STATUS validate(SKUReport report, Entity yamlEntity, Entity skuInfo, 
            Entity odbattributes, Entity payloadattributes, final Entity m_status, boolean reportFault) {
        
        String biosVersion = yamlEntity.contains(FactsEnum.BIOS_VERSION.getKey()) ? 
                yamlEntity.get(FactsEnum.BIOS_VERSION.getKey()) : "";
        if(StringUtils.isBlank(biosVersion)) {
            if (reportFault) {
                report.addFault(FaultReport.FAULT.BIOS, 
                        "bios_failure", "No bios version found.",
                        "Cannot find bios version in payload.");
            }
            return FaultReport.STATUS.DOWN;
        }
        biosVersion = biosVersion.trim();
        if (skuInfo == null) {
            report.addFault(FaultReport.FAULT.ODB, 
                    "odb_failure", "No ODB/CMS Configuration found for this SKU.",
                    "Cannot find ODB/CMS configuration for this SKU");
            return FaultReport.STATUS.DOWN;
        } 
        String biosOdbVersions = skuInfo.get("biosversions");
        JSONObject biosVersions = ConverterUtils.convertToJSONObject(biosOdbVersions);
        String latestVersion = biosVersions.containsKey(StateConstants.LATEST_VERSION) ? 
                biosVersions.getString(StateConstants.LATEST_VERSION) : "";
        String versions = biosVersions.containsKey(StateConstants.VERSIONS) ? 
                biosVersions.getString(StateConstants.VERSIONS) : "";
                
        //add attributes
        addAttributes(odbattributes, "biosversions", biosOdbVersions);
        addAttributes(payloadattributes, "biosversions", biosVersion);
        
        try {                         
            
            if(StringUtils.isBlank(biosOdbVersions)) {
                if (reportFault) {
                    report.addFault(FaultReport.FAULT.ODB, 
                            "bios_failure", "No bios version found in ODB/CMS.",
                            "Cannot find bios version in ODB/CMS.");  
                } 
              return FaultReport.STATUS.DOWN;
            }             
            return compareVersions(report, latestVersion, versions, biosVersion, "bios", reportFault);              
        } catch(Exception ex) {            
              LOG.ERROR(this, "Exception while trying to validate the BIOS version " + ex);
              if(reportFault) {
	              report.addFault(FaultReport.FAULT.BIOS, 
	                      "bios_failure", "Exception while trying to validate the BIOS version.",
	                      "Exception while trying to validate the BIOS version.");
              }
              return FaultReport.STATUS.DOWN;
        }
    }

}
