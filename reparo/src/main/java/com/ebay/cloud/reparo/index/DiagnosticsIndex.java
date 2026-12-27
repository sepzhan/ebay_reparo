package com.ebay.cloud.reparo.index;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.util.LOG;

import org.apache.commons.lang.StringUtils;
import java.util.Map;
import java.util.ArrayList;

final public class DiagnosticsIndex extends Index {
    private Map<String, Entity> m_index;

    public DiagnosticsIndex(final long indexTime, final Map<String, Entity> index, 
        final String description) {
        super(indexTime, IndexManager.DIAGNOSTICS_INDEX, description, index.size());
        this.m_index = index;
    }

    public Entity get(final String assetid) {
        if (StringUtils.isBlank(assetid)) {
            return null;
        }
        return m_index.get(assetid);
    }

    public EntityResult getEntities() {
        EntityResult result = new EntityResult(new ArrayList(m_index.values()));
        result.setIndexTime(getIndexTime());
        return result;
    }

    public Map<String, Entity> getMap() {
        return m_index;
    }

    public void postLoadUpdate(IndexManager indexManager, final String source) {
        LOG.INFO(this, "Diagnostics index post load update complete for: " + source);
    }
}
