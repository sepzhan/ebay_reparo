package com.ebay.cloud.reparo.diagnostics;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.domainconfig.DomainConfigConstants.DOMAIN;
import com.ebay.cloud.reparo.domainconfig.DomainConfigManager;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.SSHManager;

/**
 * SSH into the box for performing DISK or BMC reset commands
 */
public class SSH {

    private enum TYPE {
        UNKNOWN, ESX, CASSINI, HADOOP
    };

    private enum AUTH {
        UNKNOWN, CASSINI, HADOOP, ESXROOT, ESXQA
    };

    private final Entity m_asset;
    private final Entity m_server;
    private final boolean m_pingable;
    private AUTH m_auth = AUTH.UNKNOWN;
    private TYPE m_type = TYPE.UNKNOWN;
    private boolean m_connectFailed = false;

    public static final int CONNECT_TIMEOUT = PaasContext.getIntProperty("connect.timeout", 25);

    public SSH(final Entity asset, final Entity server, boolean pingable) {
        m_asset = asset;
        m_server = server;
        m_pingable = pingable;
    }

    public String getHost() {
        return m_server.getName();
    }

    public boolean canLogin() {
        if (m_connectFailed) {
            return false;
        }
        if (m_server == null) {
            m_connectFailed = true;
            return false;
        }

        // Have root for ESX and SSH key for cassini and voyager
        if (PaasContext.getBooleanProperty("ssh.esx.enable", true)) {
            if ("esxserver".equals(m_server.get(StateConstants.TYPE))) {
                m_type = TYPE.ESX;
                return true;
            }
        }

        if (PaasContext.getBooleanProperty("ssh.cassini.enable", false)) {
            final String computetype = m_server.get(StateConstants.COMPUTETYPE);
            if (DomainConfigManager.getInstance().isDomain(DOMAIN.CASSINI,m_asset.getName())) {
                m_type = TYPE.CASSINI;
                return true;
            }
        }

        if (PaasContext.getBooleanProperty("ssh.hadoop.enable", false)) {
            if (DomainConfigManager.getInstance().isDomain(DOMAIN.HADOOP,m_asset.getName())) {
                m_type = TYPE.HADOOP;
                return true;
            }
        }

        m_connectFailed = true;
        return false;
    }

    public boolean canPing() {
        return m_pingable;
    }

    public boolean isRoot() {
        return (m_auth == AUTH.ESXROOT || m_auth == AUTH.ESXQA);
    }

    public SSHManager connect() {
        // We've already tried and failed to SSH, don't try again
        if (m_connectFailed) {
            return null;
        }

        // If we can't Ping the box, we can't SSH to it so quick fail here
        if (!m_pingable) {
            m_connectFailed = true;
            return null;
        }

        if (m_type == TYPE.CASSINI) {
            SSHManager ssh = connect(
                PaasContext.getProperty("cassini.username"),
                PaasContext.getProperty("cassini.passphrase"),
                PaasContext.getHome() + "/WEB-INF/classes/config/ssh/cassini.id_rsa");
            if (ssh != null) {
                m_auth = AUTH.CASSINI;
                LOG.DEBUG(this, PaasContext.getProperty("cassini.username") + 
                    "@" + m_server.getName() + " connected [CASSINI]");
                return ssh;
            }
        } else if (m_type == TYPE.HADOOP) {
            SSHManager ssh = connect(
                PaasContext.getProperty("hadoop.username"),
                PaasContext.getProperty("hadoop.passphrase"),
                PaasContext.getHome() + "/WEB-INF/classes/config/ssh/hadoop.id_rsa");
            if (ssh != null) {
                m_auth = AUTH.HADOOP;
                LOG.DEBUG(this, PaasContext.getProperty("hadoop.username") + 
                    "@" + m_server.getName() + " connected [HADOOP]");
                return ssh;
            }
        } else if (m_type == TYPE.ESX) {

            if (!("Production".equalsIgnoreCase(m_asset.get(StateConstants.CLASS_OF_SERVICE)) ||
                  "Secure".equalsIgnoreCase(m_asset.get(StateConstants.CLASS_OF_SERVICE)))) {
                if ((m_auth == AUTH.UNKNOWN) || (m_auth == AUTH.ESXQA)) {
                    SSHManager ssh = connect(
                        PaasContext.getProperty("esxqa.username"),
                        PaasContext.getProperty("esxqa.password"));
                    if (ssh != null) {
                        m_auth = AUTH.ESXQA;
                        LOG.DEBUG(this, PaasContext.getProperty("esxqa.username") + 
                            "@" + m_server.getName() + " connected [ESXQA]");
                        return ssh;
                    }
                }
            }

            // Root is required for VCenter restart so attempt that first
            if ((m_auth == AUTH.UNKNOWN) || (m_auth == AUTH.ESXROOT)) {
                SSHManager ssh = connect(
                    PaasContext.getProperty("esxstratus.username"),
                    PaasContext.getProperty("esxstratus.password"));
                if (ssh != null) {
                    m_auth = AUTH.ESXROOT;
                    LOG.DEBUG(this, PaasContext.getProperty("esxstratus.username") + 
                        "@" + m_server.getName() + " connected [ESXROOT]");
                    return ssh;
                }
            }
        }

        m_connectFailed = true;
        return null;
    }

    public SSHManager connect(final String username, final String password) {
        final SSHManager ssh = new SSHManager(username, password, m_server.getName());
        return (ssh.login(CONNECT_TIMEOUT) ? ssh : null);
    }

    private SSHManager connect(final String username, final String passphrase,
        final String keyfile) {
        final SSHManager ssh = new SSHManager(username, m_server.getName());
        try {
            ssh.setKey(keyfile, passphrase);
        } catch (Exception ex) {
            LOG.DEBUG(this, "SSH set keyphrase failed [" + m_server.getName() + "] " + 
                username + " : " + (ex.getMessage() == null ? ex.toString() : ex.getMessage()));
            return null;
        }
        return (ssh.login(CONNECT_TIMEOUT) ? ssh : null);
    }
}
