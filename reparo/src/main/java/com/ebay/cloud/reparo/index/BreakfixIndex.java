package com.ebay.cloud.reparo.index;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.util.LOG;

import org.apache.commons.lang.StringUtils;
import java.util.Map;
import java.util.ArrayList;

final public class BreakfixIndex extends Index {
    private Map<String, Entity> m_index;

    public BreakfixIndex(final long indexTime, final Map<String, Entity> index, 
        final String description) {
        super(indexTime, IndexManager.BREAKFIX_INDEX, description, index.size());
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

    // Update the Search index with any breakfix found
    public void postLoadUpdate(IndexManager indexManager, final String source) {
        if ((m_index == null) ||
            !indexManager.hasIndex(source, IndexManager.TYPEAHEAD_INDEX)) {
            return;
        }

        SearchIndex sindex = (SearchIndex)indexManager.getIndex(source, 
            IndexManager.TYPEAHEAD_INDEX);
        if (sindex != null) {
            sindex.clearFaults();
        }
        TicketIndex tindex = (TicketIndex)indexManager.getIndex(source, 
            IndexManager.TICKETS_INDEX);
        if (tindex != null) {
            tindex.clear(StateConstants.FAULT);
        }

        for (Entity e : m_index.values()) {
            String faultcode = e.get(StateConstants.FAULTCODE);
            String faultaction = e.get(StateConstants.FAULTACTION);
            String fault = e.get(StateConstants.FAULT);
            String fqdn = e.get(StateConstants.FQDN);
            if (!StringUtils.isBlank(faultcode) &&
                !StringUtils.isBlank(fault)) {
                Entity asset = sindex.get(e.getName(), IndexManager.ASSET);
                if (asset != null) {
                    asset.set(StateConstants.FAULT, fault);
                    asset.set(StateConstants.FAULTACTION, faultaction);
                    asset.set(StateConstants.FAULTCODE, faultcode);
                } else {
                    LOG.DEBUG(this, "Asset " + e.getName() +
                        " not found for fault " + faultcode);
                }

                if (tindex != null) {
                    Entity ticket = tindex.get(e.getName());
                    if (ticket != null) {
                        ticket.set(StateConstants.FAULT, fault);
                        if (asset != null) {
                            ticket.set(StateConstants.HEALTHSTATUS, 
                                asset.get(StateConstants.HEALTHSTATUS));
                        }
                    }
                }

                if (!StringUtils.isBlank(fqdn)) {
                    boolean found = false;
                    EntityResult r = indexManager.find(source, fqdn.toLowerCase(), 1, false);
                    if (r != null && r.getResult() != null) {
                        for (Entity s : r.getResult()) {
                            found = true;
                            s.set(StateConstants.FAULT, fault);
                            s.set(StateConstants.FAULTACTION, faultaction);
                            s.set(StateConstants.FAULTCODE, faultcode);
                        }
                    }

                    if (!found) {
                        LOG.DEBUG(this, "Server " + fqdn +
                            " not found for fault " + faultcode);
                    }
                }
            }
        }
        LOG.INFO(this, "Breakfix index post load update complete for: " + source);
    }
}
