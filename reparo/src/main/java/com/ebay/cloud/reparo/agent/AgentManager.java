package com.ebay.cloud.reparo.agent;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import com.ebay.cloud.reparo.agent.client.AgentClient;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.kernel.initialization.BaseInitializable;
import com.ebay.kernel.initialization.Initializable;
import com.ebay.kernel.initialization.InitializationContext;

public class AgentManager
{
    private static AgentManager s_instance = null;
    private static Initializable s_initializable = null;
    private static volatile Map<String, Set<String> > s_blacks = null; // host to commandType map

    public static final String STATUS = "STATUS";
    public static final String RESTART = "RESTART";
    public static final String SHUTDOWN = "SHUTDOWN";
    public static final String DEACTIVATE = "DEACTIVATE";
    public static final String CLEANPROC = "CLEANPROC";
    public static final String VALIDATE_INTERNALS = "VALIDATE_INTERNALS";
    public static final String ENROLL = "ENROLL";

    public static final int IN_PROGRESS = 100;
    public static final int AGENT_APPERROR_MIN = 10000;
    public static final int AGENT_APPERROR_MAX = 10040;
    public static final int AGENT_RAPTORERROR_MIN = 10041;
    public static final int AGENT_RAPTORERROR_MAX = 10080;
    public static final int AGENT_AGENTERROR_MIN = 10081;
    public static final int AGENT_AGENTERROR_MAX = 10120;
    public static final int AGENT_SYSERROR_MIN = 10121;
    public static final int AGENT_SYSERROR_MAX = 10160;

    public static final String SERVICE_SEP = "|";
    public static final String AGENT_STATUS = "agentStatus";
    public static final String SERVICE_STATUS = "serviceStatus";
    public static final int AGENT_PORT = PaasContext.getIntProperty("agents.query.port", 12020);
    public static final String AGENT_SCHEME = PaasContext.getProperty("agents.query.scheme", "https");
    public static final String AGENT_VI = PaasContext.getProperty("agents.vi.uri", "/agent/ValidateInternals.html");
    public static final int MAX_THREADS = PaasContext.getIntProperty("agents.query.maxthreads", 40);
    public static final int VI_WAITSEC = PaasContext.getIntProperty("agents.vi.timeout", 10);
    public static final int DEACTIVATE_WAITSEC = PaasContext.getIntProperty("agents.deactivate.timeout", 5) * 60;
    public static final int DELETE_WAITSEC = PaasContext.getIntProperty("agents.delete.timeout", 5) * 60;
    public static final int WAIT_MSEC = PaasContext.getIntProperty("agents.waitSec", 15) * 1000;
    public static final int VI_PORT = PaasContext.getIntProperty("agents.vi.port", 8080);
    public static final String VI_DISABLE = PaasContext.getProperty("agents.vi.trafficDisable");

    private static final String ECV_DEFAULT = PaasContext.getProperty("sdsm.ecv.default", "r1");

    public static AgentManager getInstance() {
        if (s_instance == null) {
            getInitializable();
        }
        if (s_instance == null) {
            LOG.FATAL(AgentManager.class, Thread.currentThread().getStackTrace(),
                "AgentManager is not initialized!");
        }
        return s_instance;
    }

    // Used with unit tests only!
    public static void setInstance(AgentManager agentManager) {
        s_instance = agentManager;
    }

    public static synchronized Initializable getInitializable() {
        if (s_initializable == null) {
            BaseInitializable initializable = new BaseInitializable() {
                protected void initialize(final InitializationContext context) {
                    s_instance = new AgentManager();
                }
                protected void shutdown(final InitializationContext context) {
                    s_initializable = null;
                }
            };
            s_initializable = initializable;
            LOG.DEBUG(AgentManager.class, "After Initialization.."+s_initializable);
            return s_initializable;
        }
        return s_initializable;
    }

    public AgentManager() {
        LOG.INFO(this, "AgentManager initialized.");
    }

    // Static wrapper to make Mockito work cleanly
    public AgentClient getClient(String scheme, String host, int port) throws Exception {
        return new AgentClient("https".equalsIgnoreCase(scheme), host, port);
    }

    // Static wrapper to make Mockito work cleanly
    public boolean portActive(String host, int port, StringBuilder fault) throws Exception {
        return NetworkUtil.portActive(host, port, fault, NetworkUtil.CONNECT_TIMEOUT);
    }
    public boolean checkPackage(final String url) throws Exception {
        return NetworkUtil.checkURL(url, NetworkUtil.OpType.HEAD,
            NetworkUtil.CHECK_TIMEOUT);
    }
    public boolean pingURL(final String url) throws Exception {
        return NetworkUtil.checkURL(url, NetworkUtil.OpType.GET,
            NetworkUtil.CHECK_TIMEOUT);
    }

    public String mapReason(int errCode) {
        if (errCode < AGENT_APPERROR_MIN) {
            return "AGENTERROR";
        } else if (errCode >= AGENT_APPERROR_MIN && errCode <= AGENT_APPERROR_MAX) {
            return "APPERROR";
        } else if (errCode >= AGENT_RAPTORERROR_MIN && errCode <= AGENT_RAPTORERROR_MAX) {
            return "RAPTORERROR";
        } else if (errCode >= AGENT_AGENTERROR_MIN && errCode <= AGENT_AGENTERROR_MAX) {
            return "AGENTERROR";
        } else if (errCode >= AGENT_SYSERROR_MIN && errCode <= AGENT_SYSERROR_MAX) {
            return "SYSERROR";
        } else {
            return "PKGERROR";
        }
    }
}
