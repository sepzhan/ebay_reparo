package com.ebay.cloud.reparo.switchconfig;

import java.net.URL;

import net.sf.json.JSONObject;

import org.apache.commons.httpclient.HttpStatus;
import org.apache.commons.lang.StringUtils;
import org.apache.http.HttpEntity;
import org.apache.http.entity.StringEntity;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.util.SSHManager;
import com.ebay.cloud.reparo.util.NetworkUtil.NetworkResponse;
import com.ebay.cloud.reparo.util.SSHManager.SSHResponse;

public class NetRangerManager {

	private final String nrServer;
	private final String sshKeyPath = PaasContext.getHome() + "/WEB-INF/classes/config/ssh/";
	private final int NETRANGER_SSH_TIMEOUT = PaasContext.getIntProperty("nas.netranger.ssh.timeout", 180);
	private final String NETRANGER_USER_NAME = "root";
	private final String NETRANGER_ADD_INVENTORY = PaasContext.getProperty("nas.addinventory.command","/usr/local/www/cgi-bin/netranger/util/nrinventory.pl");
	private final String NETRANGER_RESTART_POLLER = PaasContext.getProperty("nas.restartpoller.command","/usr/local/www/cgi-bin/netranger/genpoll.sh");
	private static String NETRANGER_RESTART_POLLER_ENDPOINT = PaasContext.getProperty("nas.flask.endpoint", "http://lvs2b1c-9824.stratus.lvs.ebay.com:5000/flaskapp/cyclade/configure");
	private static int NETRANGER_RESTART_TIMEOUT = PaasContext.getIntProperty("nas.netranger.restart.timeout", 180);
	
	public NetRangerManager (String nrServer) {
		this.nrServer = nrServer;
	}

	public String updateInventory (String deviceId) {
		if (deviceId == null) {
			return null;
		}
		return sshExec("add_inventory", deviceId, null);
	}
	
	public String restartPoller (String ticketId) {
		return sshExec ("restart_poller", null,ticketId);
	}
	
	public static boolean lookupPollerList(String deviceId, String nrServer){
		
		try {
			JSONObject request = buildPostBodyLookupPoller(deviceId, nrServer);
			StringEntity stEntity = new StringEntity(request.toString(), "UTF-8");
			LOG.INFO(request.toString(), "Lookup poller payload");
			stEntity.setContentType("application/json");
			HttpEntity hEntity = stEntity;
			NetworkResponse response = NetworkUtil.call(new URL(NETRANGER_RESTART_POLLER_ENDPOINT), hEntity, 
					NetworkUtil.OpType.POST, null, null, null, null,null, NETRANGER_RESTART_TIMEOUT);
			if (response != null && response.getStatusCode() == HttpStatus.SC_OK 
					&& StringUtils.containsIgnoreCase(response.getBody(), "true")) {
				return true;
			}
			return false;
		} catch (Exception e) {
			LOG.ERROR(e, "Failed to restart poller: "+nrServer);
			return false;
		}
	}
	
	public static boolean restartPollerRestCall(String ticketId, String nrServer) {
		
		try {
			JSONObject request = buildPostBodyRestartPoller(ticketId, nrServer);
			StringEntity stEntity = new StringEntity(request.toString(), "UTF-8");
			LOG.INFO(request.toString(), "Restart poller payload");
			stEntity.setContentType("application/json");
			HttpEntity hEntity = stEntity;
			NetworkResponse response = NetworkUtil.call(new URL(NETRANGER_RESTART_POLLER_ENDPOINT), hEntity, 
					NetworkUtil.OpType.POST, null, null, null, null,null, NETRANGER_RESTART_TIMEOUT);
			if (response != null && response.getStatusCode() == HttpStatus.SC_OK 
					&& StringUtils.containsIgnoreCase(response.getBody(), "success")) {
				return true;
			}
			return false;
		} catch (Exception e) {
			LOG.ERROR(e, "Failed to restart poller: "+nrServer);
			return false;
		}
		
	}
	
	public static boolean updateInventoryRestCall(String deviceId, String device, String nrServer) {
		
		try {
			JSONObject request = buildPostBodyUpdateInventory(deviceId, nrServer);
			StringEntity stEntity = new StringEntity(request.toString(), "UTF-8");
			LOG.INFO(request.toString(), "Update inventory payload");
			stEntity.setContentType("application/json");
			HttpEntity hEntity = stEntity;
			String response = NetworkUtil.perform(NETRANGER_RESTART_POLLER_ENDPOINT, hEntity, 
	                NetworkUtil.OpType.POST, null, null, null, null, 
	                null, NETRANGER_RESTART_TIMEOUT, false);
			//NetworkResponse response = NetworkUtil.call(new URL(NETRANGER_RESTART_POLLER_ENDPOINT), hEntity, 
				//	NetworkUtil.OpType.POST, null, null, null, null,NETRANGER_RESTART_TIMEOUT);
			
			if (response != null && response.contains("Processing "+device)) {
				return true;
			}
			LOG.ERROR(NetRangerManager.class,"Update Inventory Response: "+ response);
			return false;
		} catch (Exception e) {
			LOG.ERROR(e, "Failed to add device: "+device+" to inventory: "+nrServer);
			return false;
		}
	}
	
	private String sshExec(String action, String device, String ticketId) {
		SSHManager ssh = null;
		try {
			ssh = connect(nrServer);
			if (ssh == null) {
				LOG.DEBUG(this, "CONNERROR: SSH connect failed " + nrServer);
				return "CONNERROR: SSH connect to Netranger server failed " + nrServer;
			}
			String command = null;
			if ("add_inventory".equalsIgnoreCase(action)) {
				command = NETRANGER_ADD_INVENTORY + " " + device;
			}
			if ("restart_poller".equalsIgnoreCase(action)) {
				command = NETRANGER_RESTART_POLLER + " " + ticketId +",pty=True";
			}
			LOG.DEBUG(this, "Netranger ssh command (ssh " + ssh.getIP() + "): " + command);
			return  sshExec(ssh, command, NETRANGER_SSH_TIMEOUT);
					
			
		} catch (Exception ex) {
			LOG.DEBUG(this, "CONNERROR ssh [" + action + "]: " + 
					" Error: " + ex.toString());
			return "CONNERROR checking status: " +
					" Error: " + ex.toString();
		} finally {
			if (ssh != null) {
				ssh.logout();
			}
		}
	}

	private String sshExec(final SSHManager ssh, final String sshCommand, int timeout) {
		try {
            SSHResponse resp = ssh.sendCommand(sshCommand, timeout);
			if (resp == null || StringUtils.isBlank(resp.getResponse())) {
				return "No status response: " + sshCommand;
			}

			LOG.DEBUG(this, "SSH response [" + sshCommand + "]: " + resp.toString());
			return resp.getResponse();
		} catch (Exception ex) {
			String error = " Error: " + ex.toString();
			if (error.indexOf("TimeoutException") > 0) {
				error = " Error: Netranger server timed out after " + timeout + " sec";
			} else if (ex.getCause() != null) {
				error = ex.getCause().getMessage();
			}
			LOG.DEBUG(this, "SSH exec failure: " + 
					" Error: " + 
					(ex.getCause() != null ? ex.getCause().getMessage() : ex.toString()));
			return "CONNERROR checking status: " + sshCommand + error;
		} 
	}

	private SSHManager connect(final String nrServer) throws Exception {

		final String NETRANGER_SSH_KEY = PaasContext.isProduction() ? sshKeyPath + "netranger.id_rsa": sshKeyPath + "netrangerqa.id_rsa";

		final SSHManager ssh =  new SSHManager(NETRANGER_USER_NAME ,nrServer);
		ssh.setKey(NETRANGER_SSH_KEY, null);

		try {
            return (ssh.login(NETRANGER_SSH_TIMEOUT) ? ssh : null);
		} catch (Exception e) {
			LOG.ERROR(this, "Failure SSHing to server using SSH key; " +
					" Error: " + 
					(e.getCause() != null ? e.getCause().getMessage() : e.toString()));
			return null;
		}
	}

	private static JSONObject buildPostBodyLookupPoller(String deviceId, String nrServer) {
		JSONObject request = new JSONObject();
		request.put("local", "fab");
		request.put("args", String.format("-u root lookup_poller:%s,host=%s", deviceId, nrServer));
		return request;

	}
	private static JSONObject buildPostBodyRestartPoller(String ticketId, String nrServer) {
		JSONObject request = new JSONObject();
		request.put("local", "fab");
		request.put("args", String.format("-u root restart_netranger:%s,host=%s", ticketId, nrServer));
		return request;

	}
	
	private static JSONObject buildPostBodyUpdateInventory(String deviceId, String nrServer) {
		JSONObject request = new JSONObject();
		request.put("local", "fab");
		request.put("args", String.format("-u root add_inventory:%s,host=%s", deviceId, nrServer));
		return request;
	}
}
