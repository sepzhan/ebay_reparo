package com.ebay.cloud.reparo.index;

import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.util.LOG;

public class AppmonIndex extends Index {
	private final Map<String, Entity> m_map;
	private final Map<String, Entity> m_webtiers;

	public AppmonIndex(final long indexTime, final Map<String, Entity> map, 
        final Map<String, Entity> webtiers, final String description) {
		super(indexTime, IndexManager.APPMON_INDEX, description, map.size());
		m_map = map;
		m_webtiers = webtiers;
	}
	
	public Map<String, Entity> getMap() {
		return m_map;
	}
	public Map<String, Entity> getWebTiers() {
		return m_webtiers;
	}

	public int getDownLive() {
        if (m_map == null) {
            return 0;
        }
        int down = 0;
        for (Entity e : m_map.values()) {
            if (!e.contains("downLive")) {
                continue;
            }
            try {
                down += Integer.parseInt(e.get("downLive"));
            } catch (NumberFormatException nfe) {
                //ignore
            }
        }
        return down;
	}

    public Entity get(String fqdn) {
        if (m_map == null) {
            return null;
        }
        return m_map.get(fqdn);
    }

    public void postLoadUpdate(IndexManager indexManager, final String source) {
        if (m_map == null) {
            return;
        }

        // Update the main typeahead index with new health metrics if the index is
        // older than this one.
        SearchIndex sindex = (SearchIndex)indexManager.getIndex(source, IndexManager.TYPEAHEAD_INDEX);
        if (sindex == null || 
            sindex.getList() == null || 
            sindex.getIndexTime() > getIndexTime()) {
            return;
        }

        int num = 0;
        try {
            for (Entity e : m_map.values()) {
                if (!e.contains(StateConstants.APPSERVICE)) {
                    continue;
                }
                String appid = URLEncoder.encode(e.getName(), "UTF-8");
                EntityResult r = indexManager.find(source, "app:" + 
                    e.get(StateConstants.APPSERVICE).toLowerCase(), 
                    20, true);
                if (r != null && r.getResult() != null) {
                    boolean found = false;
                    for (Entity s : r.getResult()) {
                        if (appid.equalsIgnoreCase(s.get(StateConstants.APPSERVICE_ID))) {
                            found = true;
                            s.set(StateConstants.HEALTHSTATUS, e.get(StateConstants.HEALTHSTATUS));
                        }
                    }
                    if (found) {
                        num++;
                    } 
                }
            }
            LOG.INFO(this, "Appmon index post load update complete [" + num + 
                " of " + m_map.size() + " updated, " + m_webtiers.size() + 
                " webtiers loaded] for " + source);
        } catch (Exception ee) {
            LOG.ERROR(this, ee, "Failure processing appmon index for: " + source);
        }
    }
}
