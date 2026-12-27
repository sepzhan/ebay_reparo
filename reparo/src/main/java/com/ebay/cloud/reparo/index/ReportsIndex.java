package com.ebay.cloud.reparo.index;

import com.ebay.cloud.reparo.api.data.Entity;
import java.util.List;

final public class ReportsIndex extends Index {
    private final List<Entity> m_reports;

    public ReportsIndex(final long indexTime, final List<Entity> reports, 
        final String description) {
        super(indexTime, IndexManager.REPORTS_INDEX, description, reports.size());
        this.m_reports = reports;
    }

    public List<Entity> getList() {
        return m_reports;
    }
}
