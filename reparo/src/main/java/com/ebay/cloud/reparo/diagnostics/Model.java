package com.ebay.cloud.reparo.diagnostics;

import net.sf.json.JSON;
import net.sf.json.JSONNull;
import net.sf.json.JSONObject;

import java.lang.StringBuilder;
import java.util.List;
import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateConstants;

import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;

/**
 * Perform modal diagnostics on CMS/ODB model
 */
public class Model {

    private final Entity m_asset;
    private final Entity m_server;
    private final boolean m_assetonly;
    private String m_lomip;
    private String m_lomfqdn;

    public Model(final Entity asset, final Entity server, boolean assetonly) {
        m_asset = asset;
        m_server = server;
        m_assetonly = assetonly;
    }

    public String getLomIP() {
        return m_lomip;
    }
    public String getLomFQDN() {
        return m_lomfqdn;
    }

    public FaultReport.STATUS status(FaultReport report) {
        boolean modelok = true;
        odbLookupLOMIP(report);
        if (StringUtils.isBlank(m_lomip) && 
            !StringUtils.isBlank(m_asset.get(StateConstants.FAULTDOMAIN))) {
            report.addFault(FaultReport.FAULT.STRATUSMODEL,
                "model_failure", "No LOM object associated with Asset.",
                "The Stratus model does not have a LOM object attached to this asset.");
            report.addStatus("lom_notfound", m_asset.get(StateConstants.MAC));
            modelok = false;
        }

        if (!m_assetonly) {
            if ((StateConstants.USED.equals(m_asset.get(StateConstants.STATE))) &&
                (m_server == null)) {
                report.addFault(FaultReport.FAULT.STRATUSMODEL,
                    "model_failure", "Usedcapacity but no node server.",
                    "Usedcapacity is 1 but no node server is associated with asset.");
                modelok = false;
            }

            if ((StateConstants.FREE.equals(m_asset.get(StateConstants.STATE))) &&
                (m_server != null)) {
                report.addFault(FaultReport.FAULT.STRATUSMODEL,
                    "model_failure", "Node server but no usedcapacity.",
                    "A node server is associated with the asset, but the usedcapacity is 0.");
                modelok = false;
            }

            // No node server but managed... check for dangling node
            if ((m_server == null) &&
                !StringUtils.isBlank(m_asset.get(StateConstants.FAULTDOMAIN)) &&
                hasDanglingNode(report)) {
                modelok = false;
            }
        }

        if (m_server != null) {
            if (StringUtils.isBlank(m_server.get(StateConstants.FQDN))) {
                report.addFault(FaultReport.FAULT.STRATUSMODEL,
                    "model_failure", "Node server exists, but no FQDN found.",
                    "A node server is associated with the asset, but the node server has no FQDN.");
                modelok = false;
            }
            if (StringUtils.isBlank(m_asset.get(StateConstants.FAULTDOMAIN))) {
                report.addFault(FaultReport.FAULT.STRATUSMODEL,
                    "model_failure", "Node server exists, but no asset fault domain.",
                    "A node server is associated with the asset, but the asset has no fault domain.");
                modelok = false;
            }
        }

        if (modelok) {
            report.addDetails("Stratus model appears correct.");
        }

        return modelok ? FaultReport.STATUS.OK : FaultReport.STATUS.DOWN;
    }

    private void odbLookupLOMIP(FaultReport report) {
        try {
            EntityResult aresult = StateServer.getInstance().lomOnAsset(m_asset.getName(), StateServer.SOURCE.DEFAULT);
            if (aresult != null && aresult.getResult() != null) {
                Entity lom = aresult.getSingle();
                if (lom != null) {
                    if (!StringUtils.isBlank(lom.get(StateConstants.DESCRIPTION))) {
                        report.addStatus("lom_description", lom.get(StateConstants.DESCRIPTION));
                    }
                    if (!StringUtils.isBlank(lom.get(StateConstants.FQDN))) {
                        report.addStatus("lom_fqdn", lom.get(StateConstants.FQDN));
                    }
                    m_lomip = lom.getName();
                    m_lomfqdn = lom.get(StateConstants.FQDN);
                }
            }
        } catch (Exception e) {
            LOG.WARN(this, e, "Failure looking up LOM on asset: " + m_asset.getName());
        }
    }

    // See if there is a node server assocaited with the LOM fqdn
    private boolean hasDanglingNode(FaultReport report) {
        try {
            String fqdn = report.getStatus("lom_fqdn");
            if (StringUtils.isBlank(fqdn)) {
                return false;
            }

            // Check for up to 3 interfaces
            if (checkDangling(report, fqdn.replaceFirst("\\-sp\\.", "\\."), false) ||
                checkDangling(report, fqdn.replaceFirst("\\-sp\\.", "\\-2\\."), true) ||
                checkDangling(report, fqdn.replaceFirst("\\-sp\\.", "\\-3\\."), true)) {
                return true;
            }

        } catch (Exception e) {
            LOG.WARN(this, e, "Failure checking dangling node: " + m_asset.getName());
        }
        return false;
    }

    private boolean checkDangling(FaultReport report, String fqdn, boolean checkNode ) {
        List<Entity> dangling = StateServer.getInstance().searchFqdn(fqdn, StateServer.SOURCE.DEFAULT);
        if(!StateServer.getInstance().useCMS(StateServer.SOURCE.DEFAULT)) {
	        if (dangling != null && dangling.size() > 0) {
	            // Verify there is a Node object associated with the FQDN.
	            if (checkNode) {
	                List<Entity> dnodes = StateServer.getInstance().searchNode(fqdn, 
	                    StateServer.SOURCE.DEFAULT);
	                if (dnodes == null || dnodes.size() == 0) {
	                    return false;
	                }
	            }
	            report.addFault(FaultReport.FAULT.STRATUSMODEL,
	                    "model_failure", "Asset has a dangling node.",
	                    "The asset has a dangling node: " + fqdn + " Please open a COMP ticket to get this fixed.");
	            report.addStatus("lom_dangling", fqdn);
	            return true;  
	            
	        }
        }
        return false;
    }

}
