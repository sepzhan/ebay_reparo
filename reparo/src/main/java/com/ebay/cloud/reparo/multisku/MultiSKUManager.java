package com.ebay.cloud.reparo.multisku;

import org.apache.commons.lang3.StringUtils;
import org.jsoup.helper.Validate;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.diagnostics.MiniOS;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.util.ConverterUtils;


/**
 * FaultReport to capture diagnostic inspection
 */
public class MultiSKUManager {
    
    private final Entity m_rack;
    private final Entity m_asset;
    public MultiSKUManager(final Entity rack, final Entity asset) {
        m_rack = rack;
        m_asset = asset;
    }
    
    public void generateSKUReport() {
        String yamlpayload = loadYamlPayload();
        if (StringUtils.isBlank(yamlpayload)) {
            return;
        }
        EntityResult yamlEntityResult = ConverterUtils.convertYaml(yamlpayload, m_asset.getName());
        Validate.isTrue(yamlEntityResult.getTotalNum() == 1, "Invalid number of yaml entities");
        Entity yamlEntity = yamlEntityResult.getSingle();
        
        SKUReport sku = new SKUReport("", yamlEntity);
        sku.run(null);
    }

    private String loadYamlPayload() {
        MiniOS miniOs = new MiniOS(m_rack.getName(), 
            m_asset.get(StateConstants.SERIAL), 
            m_asset.get(StateConstants.CLASS_OF_SERVICE),
            false);
        String dir = miniOs.getLogDir(null, false); 
        if (StringUtils.isBlank(dir)) {
            return null;
        }   
        
        String factsyaml = miniOs.processFactsYaml(null, dir);
        if (StringUtils.isBlank(factsyaml)) {
            return null;
        }
        return factsyaml;       
    }
}

