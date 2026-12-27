package com.ebay.cloud.reparo.diagnostics;

import java.util.List;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.iaas.IaasFaults;
import com.ebay.cloud.reparo.iaas.FaultMap;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.util.EntityUtil;
import com.ebay.cloud.reparo.util.LOG;
import net.sf.json.JSONObject;
import org.apache.commons.lang.StringUtils;

/**
 * Process the health column of the asset to determine remediation steps.
 */
public class Health {

    private final Entity m_asset;
    private final Entity m_server;
    private final boolean m_hardcheck;

    public Health(final Entity asset, final Entity server, boolean hardcheck) {
        m_asset = asset;
        // If a NodeServer exists, this check can return an WARNING at most
        m_server = server;
        m_hardcheck = hardcheck;
    }

    public FaultReport.STATUS status(FaultReport report) {
        String health = m_asset.get(StateConstants.HEALTH);
        if (StringUtils.isBlank(health)) {
            report.addDetails("Asset has a fault domain and there are no provisioning errors.");
            return FaultReport.STATUS.OK;
        }
        health = health.trim();
        if (!health.startsWith("{") || !health.endsWith("}")) {
            report.addDetails("Asset has a fault domain and there is no readable provisioning errors.");
            return FaultReport.STATUS.OK;
        }

        try {
            JSONObject healthjson = EntityUtil.getJSON(health);
            if (!healthjson.containsKey("errorCode")) {
                report.addDetails("Asset has a fault domain and there is no readable provisioning errorCode.");
                return FaultReport.STATUS.OK;
            }
            String errorcode = healthjson.getString("errorCode");
            if (StringUtils.isBlank(errorcode) ||
                "null".equalsIgnoreCase(errorcode) ||
                "0".equals(errorcode)) {
                report.addDetails("Asset has a fault domain and there is no readable provisioning errorCode.");
                return FaultReport.STATUS.OK;
            }
            String desc = null;
            if (healthjson.containsKey("exceptionDesc")) {
                desc = healthjson.getString("exceptionDesc");
            } else if (healthjson.containsKey("errorCodeDesc")) {
                desc = healthjson.getString("errorCodeDesc");
            } else if (healthjson.containsKey("errCodeDesc")) {
                desc = healthjson.getString("errCodeDesc");
            }
            
            if (StringUtils.isBlank(desc) ||
                "null".equalsIgnoreCase(desc)) {
                report.addDetails("Asset has a fault domain and there is no readable provisioning error.");
                return FaultReport.STATUS.OK;
            }

            /*
            ** Ignore some error codes found in the health field if instructed to do so.
            ** Used for flipping boxes healthy after an IAAS error such as throwing 
            ** boxes into Maintenance with 10001 with invalid biz rule validation issues
            */ 
            List<String> ignoreCodes = PaasContext.getListProperty("diagnostics.health.errorCode.ignore");
            if (ignoreCodes != null && ignoreCodes.contains(errorcode)) {
                report.addDetails("Ignoring error code " + errorcode + " based on diagnostics override; error considered invalid at this time.");
                return FaultReport.STATUS.OK;
            }
            //due to abuse of errorCode 9999, we add a desc ignore check here

            List<String> ignoreDescs = PaasContext.getListByComma("diagnostics.health.description.ignore");
            if (desc != null && ignoreDescs != null) {
                for (String ignoreDesc : ignoreDescs) {
                    if (StringUtils.isBlank(ignoreDesc))
                        continue;

                    if (StringUtils.contains(desc, ignoreDesc)) {
                        report.addDetails("Ignoring error description with\" " + ignoreDesc
                                + "\" based on diagnostics override; error considered invalid at this time.");
                        return FaultReport.STATUS.OK;
                    }
                }
            }

            String faultcode = null;
            if (healthjson.containsKey("faultCode")) {
                faultcode = healthjson.getString("faultCode");
                try {
                    FaultReport.FAULT fval = FaultReport.FAULT.valueOf(faultcode);
                } catch (Exception evo) {
                    LOG.WARN(this, "Unknown faultcode: " + faultcode + 
                        " for asset " + m_asset.getName());
                    faultcode = null;
                }
            }
            
            report.addStatus("health_errorcode", errorcode);
            FaultMap fault = IaasFaults.find(errorcode);
            if (!StringUtils.isBlank(faultcode)) {
                if (m_hardcheck) {
                    String owner = (healthjson.containsKey("owner") ? 
                        healthjson.getString("owner") : "unknown");
                    report.addFault(FaultReport.FAULT.valueOf(faultcode), "health_failure", 
                        faultcode + " fault registered by " + owner,
                        desc + " [Fault: " + healthjson.getString("faultCode") + 
                        " via " + owner + "]");
                    return FaultReport.STATUS.DOWN;
                } else {
                    report.addStatus("health_failure", 
                        desc + " [Fault: " + healthjson.getString("faultCode") + "]");
                    return FaultReport.STATUS.WARNING;
                }
            } else if (fault != null) {
                if (m_server == null) {
                    report.addFault(fault.getFault(), "health_failure", 
                        fault.getDescription(), 
                        desc + " [ErrorCode: " + errorcode + "]");
                    return FaultReport.STATUS.DOWN;
                } else {
                    report.addStatus("health_failure", 
                        desc + " [ErrorCode: " + errorcode + "]");
                    return FaultReport.STATUS.WARNING;
                }
            }

            if (m_server == null) {
                report.addFault(FaultReport.FAULT.IAAS, "health_failure", 
                    "IAAS job failed " + errorcode + ".", desc);
                return FaultReport.STATUS.DOWN;
            } else {
                report.addStatus("health_failure", 
                    "IAAS job failed " + errorcode + ". " + desc);
                return FaultReport.STATUS.WARNING;
            }
        } catch (Exception ex) {
            LOG.ERROR(this, "Failure processing IAAS health error: " + health + 
                " Error: " + ex.getMessage());
        }
        report.addDetails("Asset has a fault domain and there is no readable provisioning errors.");
        return FaultReport.STATUS.OK;
    }

}
