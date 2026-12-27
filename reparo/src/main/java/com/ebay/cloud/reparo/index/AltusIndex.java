package com.ebay.cloud.reparo.index;

import java.util.ArrayList;
import java.util.Map;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;

public class AltusIndex extends Index {
	private final Map<String, Entity> m_amp;

	public AltusIndex(final long indexTime, final Map<String, Entity> map, 
			final String description) {
		super(indexTime, IndexManager.ALTUS_INDEX, description, map.size());
		m_amp = map;
	}
	
	public Map<String, Entity> getIndex() {
		return m_amp;
	}
	
	public void postLoadUpdate(IndexManager indexManager, final String source) {
		if (m_amp == null) {
			return;
		}
	}
	
	public Map<String, Entity> getMap() {
		return m_amp;
	}
	
	public EntityResult getEntities() {
        EntityResult result = new EntityResult(new ArrayList(m_amp.values()));
        result.setIndexTime(getIndexTime());
        return result;
    }
}