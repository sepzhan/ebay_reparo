package com.ebay.cloud.reparo.diagnostics;

import java.util.ArrayList;
import java.util.List;
import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.Assets;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.stateserver.Architecture;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.util.DiscoveryUtil;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.SherlockHealth;

/**
 * Perform service and agent-level checks against the server
 */
public class Service {

    private final Entity m_asset;
    private final Entity m_server;
    private final boolean m_pingable;

    private static final int AGENT_TIMEOUT = PaasContext.getIntProperty("agents.query.timeout", 10000);
    private static final int AGENT_PORT = PaasContext.getIntProperty("agents.query.port", 12020);
    private static final String AGENT_SCHEME = PaasContext.getProperty("agents.query.scheme", "https");
    private static final String AGENT_VI = PaasContext.getProperty("agents.query.check", "/agent/ValidateInternals");

    public Service(final Entity asset, final Entity server, boolean pingable) {
        m_asset = asset;
        m_server = server;
        m_pingable = pingable;
    }

    public FaultReport.STATUS status(FaultReport report) {
        boolean serviceok = true;
        List<Entity> services = new ArrayList<Entity>();
        if (!StateServerUtil.hasVMs(m_asset) && !StateServerUtil.hasVMs(m_server)) {
        	Service.buildAgentEcvURL(m_server);
        	Service.buildServiceEcvURL(m_server, false);
        	
        	List<Entity> entities = new ArrayList<Entity>();
        	entities.add(m_server);
        	
        	try {
                serviceok = serviceOk(entities);
        	} catch (Exception e) {
				serviceok = false;
                LOG.ERROR(this, e.getMessage());
			}
            services.add(m_server);
        } else {
            try {
            	List<Entity> entities = new ArrayList<Entity>();
                EntityResult r = StateServer.getInstance().virtualMachinesOnServer(m_server.getName(), StateServer.SOURCE.DEFAULT);
                if (r != null && r.getTotalNum() > 0) {
                	entities = r.getResult();
                    for (Entity e : entities) {     
                    	buildAgentEcvURL(e);
                        Assets.osExtensions(IndexManager.getInstance().getMaster(), e);
                        Assets.fqdnExtensions(IndexManager.getInstance().getMaster(), e);
                    	Service.buildServiceEcvURL(e, false);
                        e.set(StateConstants.TYPE, "vm");   
                        if (m_pingable) {
                            SherlockHealth sherlock = new SherlockHealth();
                            sherlock.sherlockHealthStatus(IndexManager.getInstance().getMaster(), e, true, PaasContext.getIntProperty("sherlock.time.duration", -120));                                                
                        }
                        services.add(e);
                    } 
                
                    serviceok = serviceOk(entities);
                }
            } catch (Exception ex) {
                serviceok = false;
                LOG.ERROR(this, ex, "Failure building VM status.");
            }
        }

        LOG.DEBUG(this, "Services check complete.");
        report.addChildren("services", services);
        return serviceok ? FaultReport.STATUS.OK : FaultReport.STATUS.WARNING;
    }

    private boolean serviceOk(List<Entity> entities) throws Exception {
        if (!m_pingable) {
            for (Entity e : entities) {
                e.set(StateConstants.PINGSTATUS, Boolean.toString(false));
                e.set(StateConstants.AGENTSTATUS, FaultReport.STATUS.DOWN.toString());
                e.set(StateConstants.SERVICESTATUS, FaultReport.STATUS.DOWN.toString());
            }
            return false;
        }

        DiscoveryUtil.getDetails("agentStatus", entities);
        DiscoveryUtil.getDetails("serviceStatus", entities);
                
        for (Entity e : entities) {
            if (FaultReport.STATUS.DOWN.toString().equals(e.get(StateConstants.AGENTSTATUS)) ||
                FaultReport.STATUS.DOWN.toString().equals(e.get(StateConstants.SERVICESTATUS))) {
                return false;
            }
        }

        return true;
    }
    
	public static void buildAgentEcvURL(Entity e) {
        String ip = DiscoveryUtil.getIP(e);
        if (StringUtils.isBlank(ip)) {
		    e.set("agent_status_uri", "Unsupported host");
        } else {
		    String url = AGENT_SCHEME + "://" + ip + ":" + AGENT_PORT + AGENT_VI;
		    e.set("agent_status_uri", url);
        }
	}
	
    public static boolean buildServiceEcvURL(Entity e, boolean defaultr1) {
        Architecture a = new Architecture(e.get(StateConstants.ARCHITECTURE), 
            e.get(StateConstants.COMPUTETYPE), e.get(StateConstants.FQDN));

        if (!a.hasECV() && defaultr1) {
            a = new Architecture("r1",
                e.get(StateConstants.COMPUTETYPE), e.get(StateConstants.FQDN));
        }

        if (!a.hasECV()) {
            e.set("service_status_uri", "Unsupported ECV: " + a.getDescription());
            return false;
        }
        
        e.set("validate", a.getECVValidate());
        e.set("service_status_uri", a.getECV());
        return true;
	}
}
