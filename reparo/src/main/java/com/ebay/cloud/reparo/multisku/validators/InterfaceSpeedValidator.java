package com.ebay.cloud.reparo.multisku.validators;

import java.util.List;
import java.util.Map;

import org.apache.commons.lang3.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.diagnostics.FaultReport.STATUS;
import com.ebay.cloud.reparo.multisku.FactsEnum;
import com.ebay.cloud.reparo.multisku.SKUReport;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.util.ConverterUtils;
import com.ebay.cloud.reparo.util.LOG;

import net.sf.json.JSONObject;

public class InterfaceSpeedValidator extends Validator {
    
    @Override
    public STATUS validate(SKUReport report, Entity yamlEntity, Entity skuInfo, 
            Entity odbattributes, Entity payloadattributes, final Entity m_status, boolean reportFault) {
         
        String nicspeeds = skuInfo.contains(StateConstants.NIC_SPEEDS) ? 
                skuInfo.get(StateConstants.NIC_SPEEDS) : "";
        addAttributes(odbattributes, "nicspeeds", nicspeeds);
        if (StringUtils.isBlank(nicspeeds)) {
            if (reportFault) {
                report.addFault(FaultReport.FAULT.PAYLOAD, 
                        "odb_failure", "ODB/CMS did not have nicspeeds.",
                        String.format("The nicspeed for %s is not there in odb.",nicspeeds));
            }
            return FaultReport.STATUS.DOWN;
        }
        try {
            Map<String,String> nicSpeedMap = ConverterUtils.convertToJSONMap(nicspeeds);
            List<Map<String,String>> assetNicInterfaces = PayloadValidatorUtil.getInterfaces(yamlEntity);
            int i = 1;
            JSONObject payloadNic = new JSONObject();
            for (Map<String,String> nicInterfaceDetails : assetNicInterfaces) {
                String nicSpeedKey = String.format(FactsEnum.Interface_keyword.getKey(), i);
                String nicSpeed = nicSpeedMap.get(nicSpeedKey);
                if (nicSpeed == null) {
                    continue; //Nothing to compare
                }
                String assetNicSpeed = nicInterfaceDetails.get(String.format(FactsEnum.Interface_speed.getKey(),i));
                if (StringUtils.isBlank(assetNicSpeed)) {
                		LOG.INFO(InterfaceSpeedValidator.class, "Missing nic speed, considering it as unknown");
                		assetNicSpeed = "unknown";
                }
                payloadNic.put(nicSpeedKey, assetNicSpeed);
                LOG.DEBUG(InterfaceSpeedValidator.class, "asset nic speed in payload "+assetNicSpeed);
//                addAttributes(payloadattributes, "nicspeeds", assetNicSpeed);
                if (StringUtils.isBlank(assetNicSpeed)){
                    if (reportFault) {
                        report.addFault(FaultReport.FAULT.SKU, 
                                "payload_failure", "Payload did not have nic speed.",
                                String.format("The speed for %s is not reported in the payload.",nicSpeedKey)); 
                    }
                    continue;
                }
                assetNicSpeed = assetNicSpeed.replaceAll("\\s", "");                
                List<String> posNicSpeeds = PayloadValidatorUtil.tokenizeString(nicSpeed, ",");
                boolean foundNicSpeed = false;
                for (String speed : posNicSpeeds) {
                    speed = speed.replaceAll("\\s", "");
                    if(assetNicSpeed.equalsIgnoreCase(speed) || (assetNicSpeed.toUpperCase().contains(UNKNOWN_SPEED) 
                            && nicSpeed.toUpperCase().contains(UNKNOWN_SPEED))) {
                        foundNicSpeed = true;
                        break;
                    } 
                }
                if (!foundNicSpeed) {
                    if (reportFault) {
                        report.addFault(FaultReport.FAULT.NIC, 
                                "payload_failure", "Payload did not have nic speed.",
                                String.format("The speed %s for %s does not match the possible values in the wisb model", 
                                        assetNicSpeed, nicSpeedKey));
                    } 
                    return FaultReport.STATUS.DOWN;
                }
                i++;
             }
            addAttributes(payloadattributes, "nicspeeds", payloadNic.toString());
        } catch (Exception ex) {            
            LOG.ERROR(this, "Exception while trying to validate the InterfaceSpeed " + ex);
            report.addFault(FaultReport.FAULT.PAYLOAD, 
                    "payload_failure", "Exception while validating the InterfaceSpeed.",
                    "Exception while validating the InterfaceSpeed."); 
            return FaultReport.STATUS.DOWN;
        }  
        
        return FaultReport.STATUS.OK;
    }
    
    

}
