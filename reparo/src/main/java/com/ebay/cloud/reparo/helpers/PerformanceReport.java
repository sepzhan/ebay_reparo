package com.ebay.cloud.reparo.helpers;

import net.sf.json.JSON;
import net.sf.json.JSONNull;
import net.sf.json.JSONObject;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.scheduler.JobStatusDetails;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.timer.RollingCounter;
import com.ebay.cloud.reparo.util.DateUtil;
import com.ebay.cloud.reparo.util.LOG;
import org.apache.commons.lang.StringUtils;

import java.util.*;

/**
 * Performance Report:  Generate a report template for performance for the previous 24 hours
 */
public class PerformanceReport {

    private final Entity m_report;

    public PerformanceReport() {
        m_report = new Entity(Entity.REPORTS_SERVICE, "performancereport", "*");
        addTimer("API.Requests");
        addCounter("API.Errors");
        addCounter("API.Faults");
        addCounter("LOG.Errors");
        addCounter("LOG.Warnings");
        addCounter("CMS.Updates");
        addCounter("CMS.Errors");
        addCounter("CMS.Failures");
        addTimer("IAAS.Requests");
        addCounter("IAAS.Failures");
        addTimer("Request.asset");
        addTimer("Request.assets");
        addTimer("Request.assetDiagnostics");
        addTimer("Request.jobs");
        addTimer("Request.jobsRecent");
        addTimer("Request.overview");
        addTimer("Request.rack");
        addTimer("Request.registerAsset");
        addTimerGroup("StateServer");
    }

    public Entity getReport() {
        return m_report;
    }

    private void addCounter(String name) {
        try {
            RollingCounter rc = RollingCounter.getCounter(name);
            m_report.set(name, Long.toString(rc.getTotal()));
        } catch (Exception re) {
            //ignore
        }
    }

    private void addTimer(String name) {
        try {
            RollingTimer rt = RollingTimer.getTimer(name);
            RollingCounter rc = rt.getCounter();
            m_report.set(name, Long.toString(rc.getTotal()));
            m_report.set(name + ".MSEC", Long.toString(rt.getAverage() * rc.getTotal()));
        } catch (Exception re) {
            //ignore
        }
    }

    private void addTimerGroup(String group) {
        long msec = 0;
        long total = 0;
        for (String name : RollingTimer.getAllTimerNames()) {
            if (!name.startsWith(group)) {
                continue;
            }

            try {
                RollingTimer rt = RollingTimer.getTimer(name);
                RollingCounter rc = rt.getCounter();
                msec += (rt.getAverage() * total);
                total += rc.getTotal();
            } catch (Exception e) {
                //ignore
            }
        }

        m_report.set(group, Long.toString(total));
        m_report.set(group + ".MSEC", Long.toString(msec));
    }
}
