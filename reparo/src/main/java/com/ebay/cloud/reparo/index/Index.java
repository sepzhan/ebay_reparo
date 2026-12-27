package com.ebay.cloud.reparo.index;

import com.ebay.cloud.reparo.util.LOG;

abstract public class Index {
    private long m_indexTime;
    private int m_numNodes;
    private String m_name;
    private String m_description;

    public Index(long indexTime, String name, String description, int numNodes) {
        m_indexTime = indexTime;
        m_name = name;
        m_description = description;
        m_numNodes = numNodes;
        LOG.DEBUG(this, "Index " + name + " loaded with " + numNodes + " items.");
    }

    public long getIndexTime() {
        return m_indexTime;
    }
    public String getName() {
        return m_name;
    }
    public String getDescription() {
        return m_name;
    }
    public int numNodes() {
        return m_numNodes;
    }
}
