package com.ebay.cloud.reparo.iaas;

import com.ebay.cloud.reparo.diagnostics.FaultReport;

public class FaultMap {
    final int m_errorCode;
    final FaultReport.FAULT m_fault;
    final String m_description;

    public FaultMap(int errorCode, FaultReport.FAULT fault, String description) {
        m_errorCode = errorCode;
        m_fault = fault;
        m_description = description;
    }

    public boolean matches(String errorCode) {
        try {
            return (this.m_errorCode == Integer.parseInt(errorCode));
        } catch (Exception nfe) {
            //ignore
        }
        return false;
    }

    public FaultReport.FAULT getFault() {
        return m_fault;
    }

    public String getDescription() {
        return m_description;
    }
}
