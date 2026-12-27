package com.ebay.cloud.reparo.index;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.QuotedStringTokenizer;

import org.apache.commons.lang.StringUtils;
import java.util.ArrayList;
import java.util.List;

final public class MessagingIndex extends Index {
    private List<Entity> m_index;

    public MessagingIndex(final long indexTime, final List<Entity> index, 
        final String description) {
        super(indexTime, IndexManager.MESSAGING_INDEX, description, index.size());
        this.m_index = index;
    }

    public EntityResult find(final String filters, int skip, int limit) {
        List<Entity> list = null;
        if (StringUtils.isBlank(filters) || "*".equals(filters)) {
            list = m_index;
        } else {
            list = new ArrayList<Entity>();
            List<String> searches = new ArrayList<String>();
            QuotedStringTokenizer qst = new QuotedStringTokenizer(filters);
            while (qst.hasMoreElements()) {
                searches.add((String)qst.nextElement());
            }

            for (Entity e : m_index) {
                if (matches(e, searches)) {
                    list.add(e);
                }
            }
        }

        int size = 0;
        if (list != null) {
            size = list.size();
            if (size > skip) {
                list = list.subList(skip, Math.min(skip + limit, size));
            } else {
                list = null;
            }
        }
        EntityResult result = new EntityResult(list);
        result.setIndexTime(getIndexTime());
        result.setTotalNum(size);
        return result;
    }

    public List<Entity> getList() {
        return m_index;
    }

    public void postLoadUpdate(IndexManager indexManager, final String source) {
        LOG.INFO(this, "Messaging index post load update complete for: " + source);
    }

    private boolean matches(final Entity e, final List<String> searches) {
        final String m = e.get("message");
        for (String s : searches) {
            if (m.indexOf(s) < 0) {
                return false;
            }
        }
        return true;
    }

	public List<Entity> getIndex() {
		// TODO Auto-generated method stub
		return m_index;
	}
}
