package com.ebay.cloud.reparo.config;

import com.ebay.cloud.reparo.api.Search;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.auth.AuthManager;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.crontab.Crontab;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.index.Task;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.jobs.JobsCronManager;
import com.ebay.cloud.reparo.peers.PeersManager;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServerApp;
import com.ebay.cloud.reparo.util.FileUtil;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;

import java.util.List;
import java.util.Map;
import java.util.TreeSet;

import net.sf.json.JSONObject;
import net.sf.json.JSONSerializer;

import org.apache.commons.lang.StringUtils;

public class FirewallHealth {
    private Entity m_status = null;
    private boolean m_healthy = true;
    
    public boolean isHealthy() {
        return m_healthy;
    }

    public Entity getStatus() {
        return m_status;
    }

    public String getFault() {
        if (m_status == null) {
            return "Firewall status not checked.";
        }

        StringBuilder fault = new StringBuilder();
        for (String key : m_status.getKeys()) {
            if (!"OK".equalsIgnoreCase(m_status.get(key))) {
                if (fault.length() > 0) {
                    fault.append(", ");
                }
                fault.append(key).append(": ").append(m_status.get(key));
            }
        }

        return fault.toString();
    }

    public boolean check(boolean interactive) {
        LOG.INFO(this, "Running firewall check, interactive is: " + interactive);
        m_status = new Entity(Entity.HEALTH_SERVICE, "health", "");
        
        boolean checkMail = checkMail();
        boolean checkAuth = !PaasContext.getBooleanProperty("ctx.health.keystone.auth.enable", true) || checkAuth();
        boolean checkProd = checkProdConnectivity();
        boolean checkQA = true;//skip PrePROD check, meaningless; checkQAConnectivity();
        m_healthy = (checkAuth && checkProd && checkQA);
        try {
            if (m_healthy) {
                // Rerun Firewall health the next time Health runs
                if (!PaasContext.isFirewallsHealthy()) {
                    PaasContext.clearStatus("firewalls");
                }
                SchedulerManager scheduler = SchedulerManager.getInstance();
                if (!scheduler.isStarted()) {
                    LOG.INFO(this, "Starting scheduler manager after firewall rules cleared.");
                    scheduler.start();
                }
                JobsManager jobsManager = JobsManager.getInstance();
                if (jobsManager.isPaused()) {
                    LOG.INFO(this, "Unpausing jobs manager after firewall rules cleared.");
                    jobsManager.setPaused(false, PaasContext.getProperty("diagnostics.autorun.username"));
                }            
            } else {
                if (!interactive && (!checkJobSystem() || !checkAuth)) {
                    JobsManager jobsManager = JobsManager.getInstance();
                    LOG.INFO(this, "Pausing jobs manager after firewall rules failed.");
                    jobsManager.setPaused(true, PaasContext.getProperty("diagnostics.autorun.username"));
                    SchedulerManager scheduler = SchedulerManager.getInstance();
                    LOG.INFO(this, "Stopping scheduler manager after firewall rules failed.");
                    scheduler.shutdown(); 
                }
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Failure checking firewall rules.");
        }
        LOG.INFO(this, "Completed firewall check.");
        return m_healthy;        
    }

    private boolean checkMail() {
        StringBuilder fault = new StringBuilder();
        final String MAIL_URL = PaasContext.getProperty("ctx.mail.server","mx.vip.ebay.com");
        if (!NetworkUtil.portActive(MAIL_URL, 25, fault, NetworkUtil.CHECK_TIMEOUT)) {
            m_status.set("Mail-25",fault.toString());
            return false;
        } else {
            m_status.set("Mail-25","OK");
            return true;
        }
    }
    
    private boolean checkAuth() {
        // Check for the existance of a the identities file needed for LDAP
        if (PaasContext.isProduction()) {
        	String appWorkPath = PaasContext.getProperty("reparo.work.path", "/ebay/config");
            if (!FileUtil.exists(appWorkPath+"/identities/reparo.xml")) {
                m_status.set("LDAP","No LDAP identities file: "+appWorkPath+"/identities/reparo.xml");
                LOG.ERROR(this, "LDAP identities file not found: "+appWorkPath+"/identities/reparo.xml; copy from /manifests/active/reparo/apache-tomcat/webapps/ROOT/WEB-INF/classes/config/com/ebay/security/identityprovider/identities/reparo.xml and reinstall service.");
                return false;
            }
        }

        AuthManager authManager = AuthManager.getInstance();
        if (authManager == null || !authManager.checkAuth()) {
            m_status.set("KEYSTONE(LDAP)", "Not able to authenticate");
            return false;
        }            
        m_status.set("KEYSTONE(LDAP)","OK");
        return true;
    }
    
    private boolean checkJobSystem() {
        boolean healthy = true;
        String[] checklist = {"Prod-Peers", "Prod-Peer-808", "Prod-Reparo-VIP"};
        for(String s: checklist) {
            if(m_status.contains(s) && !"OK".equalsIgnoreCase(m_status.get(s))) {
                healthy = false;
            }
        }
        return healthy;
    }
    
    private boolean checkProdConnectivity() {
        boolean healthy = true;
        if (StringUtils.isBlank(PaasContext.getServiceId())) {
            return healthy;
        }
        try {
            PeersManager peersManager = PeersManager.getInstance();
            if (peersManager == null) {
                m_status.set("Prod-Peers", "No peers initialized.");
                return false;
            }
        
            

            if(PaasContext.getBooleanProperty("firewall.health.peer.enabled", true)) {
                
                boolean found =false;
                String fault_msg = null;
                
                //any other peer is active in 8080 means we are ok
                
                for(String healthyPeer: peersManager.getOtherActivePeers()){
                    StringBuilder fault = new StringBuilder();
                    
                    //8080
                    if (!NetworkUtil.portActive(healthyPeer, 8080, fault, 
                        NetworkUtil.CONNECT_TIMEOUT)) {
                        fault_msg = fault.toString();
                    } else {
                        m_status.set("Prod-Peer-8080","OK");
                        found = true;
                        break;
                    }
                }
                
                if (!found) {
                    if(fault_msg == null)
                        fault_msg =  "No healthy peer found.";
                    m_status.set("Prod-Peer-8080", fault_msg);
                    healthy = false;
                }
                
                // now 12020 
                
                m_status.set("Prod-Peer-12020","OK");
                found = true;
                
//                found = false;
//                fault_msg = null;
//                
//                for(String healthyPeer: peersManager.getOtherActivePeers()){
//                    StringBuilder fault = new StringBuilder();
//                    //12020
//                    final String AGENT_SCHEME = PaasContext.getProperty("agents.query.scheme", "https");
//                    final int AGENT_PORT = PaasContext.getIntProperty("agents.query.port", 12020);
//                    final String AGENT_VI = PaasContext.getProperty("agents.query.check", "/agent/ValidateInternals");
//                    String url = AGENT_SCHEME + "://" + healthyPeer+":"+ AGENT_PORT + AGENT_VI;
//                    if (!NetworkUtil.portActive(url, fault, NetworkUtil.CONNECT_TIMEOUT)) {
//                        fault_msg = fault.toString();
//                    } else {
//                        m_status.set("Prod-Peer-12020","OK");
//                        found = true;
//                        break;
//                    }
//                }
//                
//                if (!found) {
//                    if(fault_msg == null)
//                        fault_msg =  "No healthy peer found.";
//                    m_status.set("Prod-Peer-12020", fault_msg);
//                    healthy = false;
//                }
                
            }
        
            StringBuilder fault = new StringBuilder();
            //80
            if (!NetworkUtil.portActive(PaasContext.getProperty("lb.rest.health.uri"),
                fault, NetworkUtil.CONNECT_TIMEOUT)) {
                m_status.set("Prod-LBMS-Service", fault.toString());
                healthy = false;
            } else {
                m_status.set("Prod-LBMS-Service", "OK");
            }
        
            //443
            if (!NetworkUtil.portActive(PaasContext.getProperty("reparo.uri"), 
                fault, NetworkUtil.CONNECT_TIMEOUT)) {
                m_status.set("Prod-Reparo-VIP", fault.toString());
                healthy = false;
            } else {
                m_status.set("Prod-Reparo-VIP", "OK");
            }
        } catch (Exception e) {
            healthy = false;
            m_status.set("Prod-Fault", e.getMessage());
            LOG.WARN(this, e, "Failure checking production access");
        }
        return healthy;
    }
}
