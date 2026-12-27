package com.ebay.cloud.reparo.stateserver;

import org.apache.commons.lang.StringUtils;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;

/*
 * Architecture element used for ECV checks
 */
public class Architecture {
    private final String m_host;
    private final String m_arch;
    private final String m_computetype;
    private String m_scheme;
    private int m_port;
    private String m_ecvUri;
    private String m_ecvValidate;

    public Architecture(final String arch, final String computetype, 
        final String host) {
        m_arch = arch;
        m_computetype = computetype;
        m_host = host;
        if (!StringUtils.isBlank(arch) &&
            PaasContext.getProperty("arch." + arch + ".scheme") != null) {
            m_scheme = PaasContext.getProperty("arch." + arch + ".scheme");
            m_port = PaasContext.getIntProperty("arch." + arch + ".port", 0);
            m_ecvUri = PaasContext.getProperty("arch." + arch + ".ecv.uri");
            m_ecvValidate = PaasContext.getProperty("arch." + arch + ".ecv.validate");
        } else if (!StringUtils.isBlank(computetype) &&
            PaasContext.getProperty("computetype." + computetype + ".scheme") != null) {
            m_scheme = PaasContext.getProperty("computetype." + computetype + ".scheme");
            m_port = PaasContext.getIntProperty("computetype." + computetype + ".port", 0);
            m_ecvUri = PaasContext.getProperty("computetype." + computetype + ".ecv.uri");
            m_ecvValidate = PaasContext.getProperty("computetype." + computetype + ".ecv.validate");
        }
    }

    public String getDescription() {
        if (StringUtils.isBlank(m_ecvUri)) {
            return "No Traffic Check URI for arch/compute: " + 
                (m_arch != null ? m_arch : m_computetype);
        } else {
            return "Traffic Check URI [" + 
                (StringUtils.isBlank(m_ecvValidate) ? "200 status" : m_ecvValidate) + 
                "]: " + m_scheme + "://" + m_host + ":" + m_port + m_ecvUri;
        }
    }

    public boolean hasECV() {
        if (StringUtils.isBlank(m_scheme) ||
            StringUtils.isBlank(m_ecvUri) ||
            StringUtils.isBlank(m_ecvValidate) ||
            (m_port <= 0)) {
            return false;
        }
        return true;
    }

    public String getECVValidate() {
        return m_ecvValidate;
    }

    public String getECV() {
        return m_scheme + "://" + m_host + ":" + m_port + m_ecvUri;
    }

    public String getECVUri() {
        return m_ecvUri;
    }

    public FaultReport.STATUS checkECV(Entity e) {
        if (StringUtils.isBlank(m_scheme)) {
            LOG.DEBUG(this, "Missing scheme for architecture " + m_arch);
            return FaultReport.STATUS.WARNING;
        }
        if (m_port <= 0) {
            LOG.DEBUG(this, "Missing port for architecture " + m_arch);
            return FaultReport.STATUS.WARNING;
        }
        if (StringUtils.isBlank(m_ecvUri)) {
            LOG.INFO(this, "No ECV URI for architecture " + m_arch);
            return FaultReport.STATUS.WARNING;
        }
        if (StringUtils.isBlank(m_ecvValidate)) {
            return FaultReport.STATUS.WARNING;
        }

        String url = getECV();
        if (e != null) {
            e.set("ecv_uri", url);
        }
        try {
            String result = NetworkUtil.perform(url, null, NetworkUtil.OpType.GET, null, 
                null, null, null, null, NetworkUtil.CHECK_TIMEOUT, true);
            if (result != null &&
                (StringUtils.isBlank(m_ecvValidate) || 
                 result.indexOf(m_ecvValidate) >= 0)) {
                return FaultReport.STATUS.OK;
            } else if (result != null) {
                return FaultReport.STATUS.WARNING;
            } else {
                return FaultReport.STATUS.DOWN;
            }
        } catch (Exception ex) {
            LOG.WARN(this, "ECV failed: " + url + " : " + ex.getMessage());
        }
        return FaultReport.STATUS.DOWN;
    }
}
