package com.ebay.cloud.reparo.util;

import java.net.URL;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import net.sf.json.JSONObject;
import net.sf.json.JSONSerializer;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.util.NetworkUtil.NetworkResponse;

/**
 * Perform entity discovery.
 */
public class DiscoveryUtil {

    private static final int CONNECT_TIMEOUT = PaasContext.getIntProperty("discovery.ssh.timeout", 20);

	/**
	 * Populates the list of entities passed in with task specific attributes.
     *
	 * @param type       The task type.
	 * @param entities   List of entities.
	 * @throws Exception If an exception while processing.
	 */
	public static void getDetails(String type, List<Entity> entities) 
        throws Exception {
        if (entities == null || entities.size() == 0) {
            return;
        }

        int timeoutSec = PaasContext.getIntProperty("discovery.service.maxSec", 20);

        if (entities.size() > 1000) {
            timeoutSec = timeoutSec * 3;
        } else if (entities.size() > PaasContext.getIntProperty("discovery.maxThreads", 60)) {
            timeoutSec = timeoutSec * 2;
        }

	    getDetails(type, entities, timeoutSec);
    }

	public static void getDetails(String type, List<Entity> entities, int timeoutSec) 
        throws Exception {

        if (true) { //entities == null || entities.size() == 0) { //disabled as see tons of connection timeout exceptions in log to 12020
            return;
        }
        int poolsize = PaasContext.getIntProperty("discovery.maxThreads", 60);
        if (poolsize > entities.size()) {
            poolsize = entities.size();
        }

        ExecutorService executor = PaasContext.newFixedThreadPool(poolsize, 30000);
        Collection<Callable<Void>> tasks = new ArrayList<Callable<Void>>();

		for (final Entity e : entities) {
			if ("agentStatus".equalsIgnoreCase(type)) {
                tasks.add(new Callable<Void>() {
                    public Void call() throws Exception {
                        DiscoveryUtil.agentStatus(e);
                        return null;
                    }
                });
			} else if ("appStatus".equalsIgnoreCase(type)) {
                tasks.add(new Callable<Void>() {
                    public Void call() throws Exception {
                        DiscoveryUtil.appStatus(e);
                        return null;
                    }
                });
			} else if ("serviceStatus".equalsIgnoreCase(type)) {
                tasks.add(new Callable<Void>() {
                    public Void call() throws Exception {
                        DiscoveryUtil.serviceStatus(e);
                        return null;
                    }
                });
			} else if ("sshStatus".equalsIgnoreCase(type)) {
                tasks.add(new Callable<Void>() {
                    public Void call() throws Exception {
                        DiscoveryUtil.sshStatus(e);
                        return null;
                    }
                });
			} else if ("pingStatus".equals(type)) {
                tasks.add(new Callable<Void>() {
                    public Void call() throws Exception {
                        DiscoveryUtil.pingStatus(e);
                        return null;
                    }
                });
			}
		}

        try {
            executor.invokeAll(tasks, timeoutSec, TimeUnit.SECONDS);
            executor.shutdown();
        } catch (Exception e) {
            LOG.ERROR(DiscoveryUtil.class, e, "Failure executing " + type + " discovery");
        } finally {
            executor.shutdownNow();
        }
    }

    public static void agentStatus(Entity entity) {
        String fqdn = null;
        String url = entity.get("agent_status_uri");
        try {
            if (StringUtils.isBlank(url) || url.startsWith("Unsupported")) {
                entity.set(StateConstants.AGENTSTATUS, FaultReport.STATUS.WARNING.toString());
                entity.set(StateConstants.PINGSTATUS, String.valueOf(false));
                return;
            }

            int idx = url.indexOf("//");
            if (idx != -1 && url.lastIndexOf(":") != -1) {
                fqdn = url.substring(idx + 2, url.lastIndexOf(":"));
            }

            NetworkResponse resp = NetworkUtil.call(new URL(url), null, 
                NetworkUtil.OpType.GET, null, null, null, null, null, NetworkUtil.SERVICE_TIMEOUT);
            if (resp == null) {
                entity.set(StateConstants.AGENTSTATUS, FaultReport.STATUS.DOWN.toString());
                entity.set(StateConstants.PINGSTATUS, fqdn != null ? String.valueOf(NetworkUtil.ping(fqdn)) : String.valueOf(false));
            } else if (resp.getStatusCode() == 200) {
                entity.set(StateConstants.AGENTSTATUS, FaultReport.STATUS.OK.toString());
                entity.set(StateConstants.PINGSTATUS, String.valueOf(true));
                try {
                    Pattern pattern = Pattern.compile("\"Version\"[^\"]*\"(.*?)\"");
                    Matcher matcher = pattern.matcher(resp.getBody());
                    if (matcher.find()) {
                        entity.set("agent_status_version", matcher.group(1));
                    }
                } catch (Exception e) {
                    LOG.DEBUG(DiscoveryUtil.class, "Failure parsing VI from agent: " + url);
                }

                try {
                    JSONObject json = (JSONObject) JSONSerializer.toJSON(resp.getBody());
                    if (json != null) {
                        JSONObject osinfo = (JSONObject) json.get("OSInfo");
                        String os = osinfo.getString("os_distr");
                        if (!StringUtils.isBlank(os)) {
                            entity.set("os", os);
                        }
                    }
                } catch (Exception e) {
                    LOG.DEBUG(DiscoveryUtil.class, "Failure parsing agent OS version: " + url);
                    entity.set("os", "Unknown");
                }

            } else {
                entity.set("os", "Unknown");
                entity.set(StateConstants.AGENTSTATUS, FaultReport.STATUS.WARNING.toString());
                entity.set(StateConstants.PINGSTATUS, String.valueOf(true));
            }
        } catch (Exception e) {
            LOG.DEBUG(DiscoveryUtil.class, "Failure pinging agent: " + url + " : " + e.getMessage());
            entity.set("os", "Unknown");
            entity.set(StateConstants.AGENTSTATUS, FaultReport.STATUS.DOWN.toString());
            entity.set(StateConstants.PINGSTATUS, fqdn != null ? String.valueOf(NetworkUtil.ping(fqdn)) : String.valueOf(false));
        }
    }

    // Check the service first, and if that fails, ping the box for a dual check
    // of box and service.
    public static void appStatus(Entity entity) {
        final String url = entity.get("service_status_uri");
        final String validate = entity.get("validate");
        try {
            if (StringUtils.isBlank(url) || url.startsWith("Unsupported")) {
                entity.set(StateConstants.SERVICESTATUS, FaultReport.STATUS.WARNING.toString());
                entity.set("os", "Unknown");
                pingStatus(entity);
                return;
            }
            String resp = NetworkUtil.perform(url, NetworkUtil.SERVICE_TIMEOUT);
            if (resp == null) {
                pingStatus(entity);
                entity.set(StateConstants.SERVICESTATUS, FaultReport.STATUS.DOWN.toString());
            } else {
                entity.set(StateConstants.PINGSTATUS, String.valueOf(true));
                if (StringUtils.isBlank(validate) || resp.indexOf(validate) >= 0) {
                    entity.set(StateConstants.SERVICESTATUS, FaultReport.STATUS.OK.toString());
                } else {
                    LOG.DEBUG(DiscoveryUtil.class, "Validate " + validate + " NOT found: " + url);
                    entity.set(StateConstants.SERVICESTATUS, FaultReport.STATUS.WARNING.toString());
                }
            }
        } catch (Exception e) {
            LOG.DEBUG(DiscoveryUtil.class, "Failure pinging service: " + url + " : " + e.getMessage());
            pingStatus(entity);
            entity.set(StateConstants.SERVICESTATUS, FaultReport.STATUS.DOWN.toString());
        }
    }

    public static void serviceStatus(Entity entity) {
        final String url = entity.get("service_status_uri");
        final String validate = entity.get("validate");
        try {
            if (StringUtils.isBlank(url) || url.startsWith("Unsupported")) {
                entity.set(StateConstants.SERVICESTATUS, FaultReport.STATUS.WARNING.toString());
                entity.set("os", "Unknown");
                return;
            }
            String resp = NetworkUtil.perform(url, NetworkUtil.SERVICE_TIMEOUT);
            if (resp == null) {
                entity.set(StateConstants.SERVICESTATUS, FaultReport.STATUS.DOWN.toString());
            } else {
                if (StringUtils.isBlank(validate) || resp.indexOf(validate) >= 0) {
                    entity.set(StateConstants.SERVICESTATUS, FaultReport.STATUS.OK.toString());
                } else {
                    LOG.DEBUG(DiscoveryUtil.class, "Validate " + validate + " NOT found: " + url);
                    entity.set(StateConstants.SERVICESTATUS, FaultReport.STATUS.WARNING.toString());
                }
            }
        } catch (Exception e) {
            LOG.DEBUG(DiscoveryUtil.class, "Failure pinging service: " + url + " : " + e.getMessage());
            entity.set(StateConstants.SERVICESTATUS, FaultReport.STATUS.DOWN.toString());
        }
    }

    public static void sshStatus(Entity entity) {
        // We only attempt to connect to ESX servers
        if (!StateConstants.COMPUTETYPE_ESX.equalsIgnoreCase(entity.get(StateConstants.COMPUTETYPE))) {
            return;
        }

        String ip = entity.contains(StateConstants.IP) ?
            entity.get(StateConstants.IP) :
            entity.contains(StateConstants.SERVERIP) ?
                entity.get(StateConstants.SERVERIP) : entity.get(StateConstants.HOSTNAME);
        try {
            if (!NetworkUtil.ping(ip)) {
                entity.set("ssh_status", "Server down");
            } else {
                entity.set("ssh_status", 
                    DiscoveryUtil.sshConnect(entity, ip) ? "root" : "Login failed");
            }
        } catch (Exception e) {
            LOG.DEBUG(DiscoveryUtil.class, "Failure ssh: " + ip + " : " + e.getMessage());
            entity.set("ssh_status", "Server error");
        }
    }

    public static boolean sshConnect(Entity entity, final String ip) {
        String username;
        String password;
        if ("Production".equalsIgnoreCase(entity.get(StateConstants.CLASS_OF_SERVICE)) ||
            "Secure".equalsIgnoreCase(entity.get(StateConstants.CLASS_OF_SERVICE))) {
            username = PaasContext.getProperty("esxstratus.username");
            password = PaasContext.getProperty("esxstratus.password");
        } else {
            username = PaasContext.getProperty("esxqa.username");
            password = PaasContext.getProperty("esxqa.password");
        }

        final SSHManager ssh = new SSHManager(username, password, ip);
        try {
            return ssh.login(CONNECT_TIMEOUT);
        } catch (Exception ex) {
            LOG.DEBUG(DiscoveryUtil.class, "SSH login failed [" + username + "@" + ip + "] " +
                (ex.getCause() != null ? ex.getCause().getMessage() : ex.toString()));
        } finally {
            ssh.logout();
        }

        return false;
    }

    public static void pingStatus(Entity entity) {
        try {
            String ip = DiscoveryUtil.getIP(entity);
            if (StringUtils.isBlank(ip)) {
                entity.set(StateConstants.PINGSTATUS, String.valueOf(false));
            } else {
                // Nova servers can have multiple IPs
                if (ip.indexOf(',') > 0) {
                    ip = ip.substring(0, ip.indexOf(',')).trim();
                }
                entity.set(StateConstants.PINGSTATUS, String.valueOf(NetworkUtil.ping(ip)));
            }
        } catch (Exception e) {
            entity.set(StateConstants.PINGSTATUS, String.valueOf(false));
        }
    }

    public static String getIP(Entity entity) {
        return entity.contains(StateConstants.IP) ?
            entity.get(StateConstants.IP) :
            entity.contains(StateConstants.SERVERIP) ?
                entity.get(StateConstants.SERVERIP) : 
                entity.contains(StateConstants.IPADDRESS) ?
                    entity.get(StateConstants.IPADDRESS) : 
                    entity.contains(StateConstants.FQDN) ?
                        entity.get(StateConstants.FQDN) : 
                        entity.get(StateConstants.HOSTNAME);
    }
}
