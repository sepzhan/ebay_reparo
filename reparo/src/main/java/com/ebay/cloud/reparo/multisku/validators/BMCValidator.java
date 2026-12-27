package com.ebay.cloud.reparo.multisku.validators;

import net.sf.json.JSONObject;

import org.apache.commons.lang3.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.diagnostics.FaultReport.STATUS;
import com.ebay.cloud.reparo.multisku.FactsEnum;
import com.ebay.cloud.reparo.multisku.SKUReport;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.util.ConverterUtils;
import com.ebay.cloud.reparo.util.LOG;

public class BMCValidator extends Validator{
    
    @Override
    public STATUS validate(SKUReport report, Entity yamlEntity, Entity skuInfo, 
            Entity odbattributes, Entity payloadattributes, final Entity m_status, boolean reportFault) {
        if (skuInfo == null) {
            if (reportFault) {
                report.addFault(FaultReport.FAULT.ODB, 
                        "odb_failure", "No ODB/CMS Configuration found for this SKU.",
                        "Cannot find ODB/CMS configuration for this SKU");
            }
            
            return FaultReport.STATUS.DOWN;
        }
        
        String bmcVersion = yamlEntity.contains(FactsEnum.BMC_VERSION.getKey()) ? 
                yamlEntity.get(FactsEnum.BMC_VERSION.getKey()) : "";
        String bmcOdbVersions = skuInfo.get("bmcversions");
        JSONObject biosVersions = ConverterUtils.convertToJSONObject(bmcOdbVersions);
        String latestVersion = biosVersions.containsKey(StateConstants.LATEST_VERSION) ? 
                biosVersions.getString(StateConstants.LATEST_VERSION) : "";
        String versions = biosVersions.containsKey(StateConstants.VERSIONS) ? 
                biosVersions.getString(StateConstants.VERSIONS) : "";
        
        //add payload and odb attributes
        addAttributes(odbattributes, "bmcversions", bmcOdbVersions);
        addAttributes(payloadattributes, "bmcversions", bmcVersion);
     
        
        if(StringUtils.isBlank(bmcVersion)) {
            if (reportFault) {
                report.addFault(FaultReport.FAULT.BIOS, 
                        "bmc_failure", "No bmc version found.",
                        "Cannot find bmc version in payload.");
            }
            return FaultReport.STATUS.DOWN;
        }
        bmcVersion = bmcVersion.trim();
        try {            
            if(StringUtils.isBlank(bmcOdbVersions)) {
                if (reportFault) {
                    report.addFault(FaultReport.FAULT.ODB, 
                            "bmc_failure", "No bmc version found in ODB/CMS.",
                            "Cannot find bmc version in ODB/CMS.");  
                }   
              return FaultReport.STATUS.DOWN;
            }             
         
            return compareVersions(report, latestVersion, versions, bmcVersion, "bmc", reportFault);              
        } catch(Exception ex) {            
              LOG.ERROR(this, "Exception while trying to validate the BMC version " + ex);
              if(reportFault) {
	              report.addFault(FaultReport.FAULT.PAYLOAD, 
	                      "bmc_failure", "Exception while trying to validate the BMC version.",
	                      "Exception while trying to validate the BMC version.");
              }
              return FaultReport.STATUS.DOWN;
        }
    }
    
}
