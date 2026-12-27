/**
 * 
 */
package com.ebay.cloud.reparo.zabbix;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.SSHManager;
import com.ebay.cloud.reparo.util.SSHManager.SSHResponse;
import com.ebay.kernel.initialization.BaseInitializable;
import com.ebay.kernel.initialization.Initializable;
import com.ebay.kernel.initialization.InitializationContext;

/**
 * @author wennhe
 *
 */
public class ZabbixManager {

	private static ZabbixManager s_instance = null;

	private static Initializable s_initializable = null;

	public static ZabbixManager getInstance() {
		if (s_instance == null) {
			getInitializable();
		}
		if (s_instance == null) {
			LOG.FATAL(ZabbixManager.class, Thread.currentThread().getStackTrace(), "ZabbixManager is not initialized!");
		}
		return s_instance;
	}

	public static synchronized Initializable getInitializable() {
		if (s_initializable == null) {
			s_initializable = new BaseInitializable() {
				protected void initialize(final InitializationContext context) {
					try {
						s_instance = new ZabbixManager();
					} catch (Exception e) {
						throw new RuntimeException("Failure initializing ZabbixManager", e);
					}
				}

				protected void shutdown(final InitializationContext context) {
					s_initializable = null;
				}
			};
			return s_initializable;
		}
		return s_initializable;
	}

	public ZabbixManager() {
		LOG.INFO(ZabbixManager.class, "ZabbixManager initialized.");
	}

	/**
	 * Running puppet agent on Hypervisor to to install this Hypervisor in Zabbix.
	 * @see	use the user name and password of esxstratus
	 * @param az
	 * @param fqdn
	 * @return
	 */
	public boolean runpp(String az, String fqdn) {
		String cmd = "sudo puppet agent-t";
		SSHManager shellExe = null;
		try {
			shellExe = this.connect(fqdn, az);
		} catch (Exception e) {
			LOG.ERROR(ZabbixManager.class, "Failed to log in the box: " + fqdn + " in " + az + " casue of the exception:\n" + e.getMessage());
			return false;
		}
		if (shellExe!=null) {
			SSHResponse resp = shellExe.sendCommand(cmd, 30);
			if (resp == null || StringUtils.isBlank(resp.getResponse())) {
				return true;
			}
			if ((resp.getResponse().indexOf("CRITICAL") >= 0) || (resp.getResponse().indexOf("ERROR") >= 0)) {
				LOG.ERROR(ZabbixManager.class, "Failed to execute the cmd [" + cmd + "] on Hypervisor(fqdn:" + fqdn + "  | az:" + az + ") ");
				return false;
			}
			return true;
		} else {
			LOG.ERROR(ZabbixManager.class, "Failed to log in the box: " + fqdn + " in " + az);
			return false;
		}
	}

	public boolean isAgentInstalled(String az, String fqdn) {
		String cmd = "service zabbix-agent status";
		SSHManager shellExe = null;
		try {
			shellExe = this.connect(fqdn, az);
		} catch (Exception e) {
			LOG.ERROR(ZabbixManager.class, "Failed to log in the box: " + fqdn + " in " + az + " casue of the exception:\n" + e.getMessage());
			return false;
		}
		if (shellExe!=null) {
			SSHResponse resp = shellExe.sendCommand(cmd, 30);
			if (resp == null || StringUtils.isBlank(resp.getResponse())) {
				return true;
			}
			if ((resp.getResponse().indexOf("CRITICAL") >= 0) || (resp.getResponse().indexOf("ERROR") >= 0)) {
				LOG.ERROR(ZabbixManager.class, "Failed to execute the cmd [" + cmd + "] on Hypervisor(fqdn:" + fqdn + "  | az:" + az + ") ");
				return false;
			}
			String resInfo = resp.getResponse();
			if (resInfo == null || resInfo.isEmpty()) {
				LOG.ERROR(ZabbixManager.class, "The result of the command " + cmd + " is null or empty");
				return false;
			}
			LOG.INFO(ZabbixManager.class, "The result of the command " + cmd + " is " + resInfo);
			resInfo = resInfo.toLowerCase().trim();
			if (resInfo.contains("unrecognized service")) {
				return false;
			}
			return true;
		} else {
			LOG.ERROR(ZabbixManager.class, "Failed to login Hypervisor(fqdn: " + fqdn + "  |  az:" + az + ")");
			return false;
		}
	}

	public boolean isAgentRunning(String az, String fqdn) {
		String cmd = "service zabbix-agent status";
		SSHManager shellExe = null;
		try {
			shellExe = this.connect(fqdn, az);
		} catch (Exception e) {
			LOG.ERROR(ZabbixManager.class, "Failed to log in the box: " + fqdn + " in " + az + " casue of the exception:\n" + e.getMessage());
			return false;
		}
		if (shellExe!=null) {
			SSHResponse resp = shellExe.sendCommand(cmd, 30);
			if (resp == null || StringUtils.isBlank(resp.getResponse())) {
				return true;
			}
			if ((resp.getResponse().indexOf("CRITICAL") >= 0) || (resp.getResponse().indexOf("ERROR") >= 0)) {
				LOG.ERROR(ZabbixManager.class, "Failed to execute the cmd [" + cmd + "] on Hypervisor(fqdn:" + fqdn + "  | az:" + az + ") ");
				return false;
			}
			String resInfo = resp.getResponse();
			if (resInfo == null || resInfo.isEmpty()) {
				LOG.ERROR(ZabbixManager.class, "The result of the command " + cmd + " is null or empty");
				return false;
			}
			LOG.INFO(ZabbixManager.class, "The result of the command " + cmd + " is " + resInfo);
			resInfo = resInfo.toLowerCase().trim();
			if (resInfo.contains("unrecognized service")) {
				return false;
			}
			if (resInfo.contains("is running")) {
				return true;
			}
			return true;
		} else {
			LOG.ERROR(ZabbixManager.class, "Failed to login Hypervisor(fqdn: " + fqdn + "  |  az:" + az + ")");
			return false;
		}
	}

	public boolean restartAgent(String az, String fqdn) {
		String cmd = "service zabbix-agent restart"; // restart the zabbix agent
		SSHManager shellExe = null;
		try {
			shellExe = this.connect(fqdn, az);
		} catch (Exception e) {
			LOG.ERROR(ZabbixManager.class, "Failed to log in the box: " + fqdn + " in " + az + " casue of the exception:\n" + e.getMessage());
			return false;
		}
		if (shellExe!=null) {
			SSHResponse resp = shellExe.sendCommand(cmd, 30);
			if (resp == null || StringUtils.isBlank(resp.getResponse())) {
				return true;
			}
			if ((resp.getResponse().indexOf("CRITICAL") >= 0) || (resp.getResponse().indexOf("ERROR") >= 0)) {
				LOG.ERROR(ZabbixManager.class, "Failed to execute the cmd [" + cmd + "] on Hypervisor(fqdn:" + fqdn + "  | az:" + az + ") ");
				return false;
			}
			String resInfo = resp.getResponse();
			if (resInfo == null || resInfo.isEmpty()) {
				LOG.ERROR(ZabbixManager.class, "The result of the command " + cmd + " is null or empty");
				return false;
			}
			LOG.INFO(ZabbixManager.class, "The result of the command " + cmd + " is " + resInfo);
			resInfo = resInfo.toLowerCase().trim();
			if (resInfo.contains("unrecognized service")) {
				return false;
			}
			if (resInfo.contains("is running")) {
				return true;
			}
			return true;
		} else {
			LOG.ERROR(ZabbixManager.class, "Failed to login Hypervisor(fqdn: " + fqdn + "  |  az:" + az + ")");
			return false;
		}
	}

	public boolean startAgent(String az, String fqdn) {
		String cmd = "service zabbix-agent restart"; // start the zabbix agent
		SSHManager shellExe = null;
		try {
			shellExe = this.connect(fqdn, az);
		} catch (Exception e) {
			LOG.ERROR(ZabbixManager.class, "Failed to log in the box: " + fqdn + " in " + az + " casue of the exception:\n" + e.getMessage());
			return false;
		}
		if (shellExe!=null) {
			SSHResponse resp = shellExe.sendCommand(cmd, 30);
			if (resp == null || StringUtils.isBlank(resp.getResponse())) {
				return true;
			}
			if ((resp.getResponse().indexOf("CRITICAL") >= 0) || (resp.getResponse().indexOf("ERROR") >= 0)) {
				LOG.ERROR(ZabbixManager.class, "Failed to execute the cmd [" + cmd + "] on Hypervisor(fqdn:" + fqdn + "  | az:" + az + ") ");
				return false;
			}
			String resInfo = resp.getResponse();
			if (resInfo == null || resInfo.isEmpty()) {
				LOG.ERROR(ZabbixManager.class, "The result of the command " + cmd + " is null or empty");
				return false;
			}
			LOG.ERROR(ZabbixManager.class, "The result of the command " + cmd + " is " + resInfo);
			resInfo = resInfo.toLowerCase().trim();
			if (resInfo.contains("unrecognized service")) {
				return false;
			}
			if (resInfo.contains("is running")) {
				return true;
			}
			return true;
		} else {
			LOG.ERROR(ZabbixManager.class, "Failed to login Hypervisor(fqdn: " + fqdn + "  |  az:" + az + ")");
			return false;
		}
	}
	
	private SSHManager connect(String fqdn, String az) throws Exception {
		if (fqdn==null || fqdn.isEmpty()) {
			throw new NullPointerException("Input fqdn is null or empty!");
		}
		if (az==null || az.isEmpty()) {
			throw new NullPointerException("Input az is null or empty!");
		}
		az = az.toLowerCase().trim();
		String reg = null;
		if (az.contains("phx")) {
			reg = "phx";
		} else if (az.contains("slc")) {
			reg = "slc";
		} else if (az.contains("lvs")) {
			reg = "lvs";
		}
		if (reg==null || reg.isEmpty()) {
			throw new Exception("Input az(value:" + az + ") is invalid");
		}
		int CONNECT_TIMEOUT = PaasContext.getIntProperty("bmc.connect.timeout", 25);
		final SSHManager ssh = new SSHManager("cloudmgr", fqdn);
		ssh.setKey(PaasContext.getHome() + "/WEB-INF/classes/config/osp/cloudmgr_" + reg + ".pkey", null);
		try {
			return (ssh.login(CONNECT_TIMEOUT) ? ssh : null);
		} catch (Exception e) {
			LOG.ERROR(this, "Failure SSHing to server using clcmutils SSH key: " + " Error: " + (e.getCause() != null ? e.getCause().getMessage() : e.toString()));
		}
		return null;
	}
	
}