package com.ebay.cloud.reparo.multisku.validators;

import java.util.ArrayList;
import java.util.List;

import org.apache.commons.lang3.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.diagnostics.FaultReport.STATUS;
import com.ebay.cloud.reparo.multisku.FactsEnum;
import com.ebay.cloud.reparo.multisku.SKUReport;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.util.LOG;

public class ProcessorValidator extends Validator{
    
    @Override
    public STATUS validate(SKUReport report, Entity yamlEntity, Entity skuInfo, 
            Entity odbattributes, Entity payloadattributes, final Entity m_status, boolean reportFault) {
        try {
            String wisbProcessors = skuInfo.contains(StateConstants.PROCESSORS) ? 
                    skuInfo.get(StateConstants.PROCESSORS) : "";
            if (StringUtils.isBlank(wisbProcessors)) {
                return FaultReport.STATUS.OK;
            }
            List<String> processorsList = PayloadValidatorUtil.tokenizeString(wisbProcessors, ",");    
            List<String> payloadProcessorList = new ArrayList<String>();
            List<AssetProcessor> assetProcessors = getProcessors(yamlEntity); 
            if (assetProcessors == null) {
                report.addFault(FaultReport.FAULT.SKU, 
                    "hardware_failure", "No processors found while validating registration payload.",
                    "Error validating the processor."); 
                return FaultReport.STATUS.DOWN;
            }

            for (AssetProcessor processor : assetProcessors) {
                boolean foundProcessor = false;
                for (String wisbProcessor : processorsList) {
                    wisbProcessor = wisbProcessor.replaceAll("\\s", "");
                    if(processor.getProcessorDetails() != null) {
                        payloadProcessorList.add(processor.getProcessorDetails());
                        if(wisbProcessor.equalsIgnoreCase(
                                processor.getProcessorDetails().replaceAll("\\s", ""))) {
                            foundProcessor = true;
                            break;
                        }
                    } else {
                        foundProcessor = true; //Nothing to compare  
                    }
                }
                if (!foundProcessor) {
                    if (reportFault) {
                        report.addFault(FaultReport.FAULT.SKU, 
                                "hardware_failure", "Processor details does not match.",
                                String.format("The processor %s does not match the possible values in the " +
                                        "wisb model", processor.getProcessorDetails()));
                    }
                    return FaultReport.STATUS.DOWN;
                }
            }
            addAttributes(odbattributes, "processors", wisbProcessors);
            addAttributes(payloadattributes, "processors", payloadProcessorList.toString());

            return FaultReport.STATUS.OK;
        } catch (Exception ex) {            
            LOG.ERROR(this, ex, "Exception while trying to validate the hardware model.");
            report.addFault(FaultReport.FAULT.SKU, 
                    "hardware_failure", "Exception while validating the processor.",
                    "Exception while validating the processor."); 
            return FaultReport.STATUS.DOWN;
        }
    }
    
    public Integer getPhysicalProcessorCount(Entity yamlEntity) {
        String count = yamlEntity.get(FactsEnum.PhysicalProcessor_count.getKey()); 
        if (count != null) {
            return new Integer(count);
        }
        return null;
    }

    public Integer getProcessorCount(Entity yamlEntity) {
        String count = yamlEntity.get(FactsEnum.Processor_count.getKey()); 
        if(count != null) {
            return new Integer(count);
        }
        return null;
    }

    public List<AssetProcessor> getProcessors(Entity yamlEntity) {
        Integer phyProcesscorCount = getPhysicalProcessorCount(yamlEntity);
        Integer processorCount = getProcessorCount(yamlEntity);
        if(phyProcesscorCount == null || processorCount == null) {
          return null;    
        }
        int totProcessorCount = phyProcesscorCount*processorCount;
        List<AssetProcessor> processors = new ArrayList<AssetProcessor>();
        for (int i = 0;i < totProcessorCount; i++) {
            AssetProcessor processor = new AssetProcessor();
            String processorString = yamlEntity.contains(String.format(FactsEnum.processor.getKey(), i)) ? 
                    yamlEntity.get(String.format(FactsEnum.processor.getKey(), i)) : "";
            if (StringUtils.isNotBlank(processorString)) {
                processor.setProcessorDetails(processorString);
                processors.add(processor); 
            }           
        }
        return processors;        
    }
    
    public class AssetProcessor {

        private String processorDetails;

        public String getProcessorDetails() {
            return processorDetails;
        }

        public void setProcessorDetails(String processorDetails) {
            this.processorDetails = processorDetails;
        }


    }

}
