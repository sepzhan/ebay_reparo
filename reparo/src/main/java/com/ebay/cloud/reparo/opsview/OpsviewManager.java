package com.ebay.cloud.reparo.opsview;

import java.util.Map;
import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.timer.RollingCounter;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.kernel.initialization.BaseInitializable;
import com.ebay.kernel.initialization.Initializable;
import com.ebay.kernel.initialization.InitializationContext;

public class OpsviewManager {
    private static Initializable s_initializable = null;
    public static OpsviewManager s_instance = null;

    private boolean m_enabled = false;
    private boolean m_pause = true;

    public final static boolean OPSVIEW_ENABLE =
        (PaasContext.getBooleanProperty("opsview.enable", false) &&
        PaasContext.getBooleanProperty("dbmanager.enable", false) &&
        PaasContext.getBooleanProperty("hazelcast.enable", false));
    public final static boolean OPSVIEW_UI_ENABLE = OPSVIEW_ENABLE &&
        PaasContext.getBooleanProperty("opsview.ui.enable", false);

    public final static String OPSVIEW_LOCK = "OpsviewLock";

    public static OpsviewManager getInstance() {
        if (s_instance == null) {
            getInitializable();
        }
        if (s_instance == null) {
            LOG.FATAL(OpsviewManager.class, Thread.currentThread().getStackTrace(),
                "Opsview not initialized!");
        }
        return s_instance;
    }

    public static synchronized Initializable getInitializable() {
        if (s_initializable == null) {
            BaseInitializable initializable = new BaseInitializable() {
                protected void initialize(final InitializationContext context) {
                    try {
                        s_instance = new OpsviewManager();
                    } catch (Exception e) {
                        LOG.ERROR(OpsviewManager.class, e,
                            "Failure initializing opsview manager.");
                        throw new RuntimeException("Can't init opsview manager", e);
                    }
                }
                protected void shutdown(final InitializationContext context) {
                    s_initializable = null;
                }
            };
            s_initializable = initializable;
            return s_initializable;
        }
        return s_initializable;
    }

    /**
     * Construct a Opsview Manager.
     */
    public OpsviewManager() throws Exception {
        if (PaasContext.getBooleanProperty("opsview.enable", false)) {
            if (!PaasContext.getBooleanProperty("hazelcast.enable", true)) {
                throw new RuntimeException("Opsview Manager requires Hazelcast be enabled");
            }

            if (!OpsviewModel.hasModel() &&
                !OpsviewModel.loadModel()) {
                throw new RuntimeException("Opsview Manager could not initialize model, check DB and Hazelcast");
            }

            m_enabled = true;
            m_pause = false;
            LOG.INFO(this, "Opsview manager enabled, model loaded.");
        } else {
            LOG.INFO(this, "Opsview manager not enabled");
        }
    }

    public boolean isEnabled() {
        return m_enabled;
    }

    public boolean isHealthy(PaasResponse r) {
        if (!isEnabled()) {
            r.getStatus().setStatusCode(PaasStatus.ERROR);
            r.getStatus().setMessage("The operations view console is not enabled.");
            return false;
        }
        return true;
    }

    public synchronized boolean isPaused() {
        return !isEnabled() || m_pause;
    }
    public synchronized void setPaused(boolean pause, String user) {
        LOG.INFO(this, "CacheManager " + (pause ? "Paused" : "Unpaused") + 
            " by " + user);
        m_pause = pause;
    }
}
