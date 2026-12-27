package com.ebay.cloud.reparo.jobs.diskcleanup;

import com.ebay.cloud.reparo.util.StringEncrypter;

import org.apache.commons.lang3.StringUtils;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.SSHManager;
import org.hsqldb.lib.StringUtil;

import java.util.List;

public class SSHManagerUtil {
	
	private static int CONNECT_TIMEOUT = 20;
	public static SSHManager getSSHManager(String fqdn, String az) {
		if(StringUtils.isBlank(fqdn)) {
			throw new IllegalArgumentException("fqdn is null");
		}
		if(StringUtils.isBlank(az)) {
			throw new IllegalArgumentException("az is null");
		}
		az = az.toLowerCase().trim();
		String reg = null;
		List<String> azList = PaasContext.getListProperty("ctx.datacenters");

		for(String azItem : azList){
			if(StringUtils.equalsIgnoreCase(az,azItem.trim())){
				reg=az.toLowerCase().trim();
				break;
			}
		}
		if(StringUtils.isBlank(reg)) {
			throw new IllegalArgumentException("az is invalid");
		}

		try {
			String username = PaasContext.getProperty("c3.ssh.username");
			String password = PaasContext.getProperty("c3.ssh.password");
			password = StringEncrypter.strDecrypt(password);
			final SSHManager ssh = new SSHManager(username, password, fqdn);
			String socksProxyHost = PaasContext.getProperty("socks.proxy.host");
			String socksProxyPort = PaasContext.getProperty("socks.proxy.port");
			if(!StringUtils.isBlank(socksProxyHost)) {
				ssh.setSocksProxy(socksProxyHost, Integer.parseInt(socksProxyPort));
			}
			
			return ssh;
		} catch (Exception e) {
			LOG.ERROR(SSHManagerUtil.class, "Failure SSHing to server using SSH key: " + " Error: " + (e.getCause() != null ? e.getCause().getMessage() : e.toString()));
		}
		return null;
	}
	
	
	public static SSHManager getBMCRestSSHManager(String tar){
		SSHManager sshManager = getCloudmgrSSHManagerByPrivateKey(tar);
		if(null == sshManager){
			sshManager = getRelmgmtSSHManager(tar);
		}
		return sshManager;
		
	}
	
	public static SSHManager getCloudmgrSSHManagerByPrivateKey(String tar){
		
		String username = PaasContext.getProperty("ipmi.username", "cloudmgr");
		final SSHManager ssh = new SSHManager(username, tar);
		String keypath = PaasContext.getHome() + "/WEB-INF/classes/config/osp/cloudmgr_phx.pkey";
		LOG.DEBUG(SSHManagerUtil.class, "Keypath is " + keypath + ".");
		try {
			ssh.setKey(keypath, null);
		} catch (Exception e) {
			LOG.ERROR(SSHManagerUtil.class, e, "Key setting failed.");
			return null;
		}
		try {
			return (ssh.login(CONNECT_TIMEOUT) ? ssh : null);
		} catch (Exception e) {
			LOG.ERROR(SSHManagerUtil.class, e, "LogIn failed.");
			return null;
		}
	}
	
	public static SSHManager getRelmgmtSSHManager(String tar){
		try {
			String username = PaasContext.getProperty("ipmi.bmcreset.username", "relmgmt");
			String password = PaasContext.getProperty("ipmi.bmcreset.password");
			
			final SSHManager ssh = new SSHManager(username, password, tar);
			String socksProxyHost = PaasContext.getProperty("socks.proxy.host");
			String socksProxyPort = PaasContext.getProperty("socks.proxy.port");
			if(!StringUtils.isBlank(socksProxyHost)) {
				ssh.setSocksProxy(socksProxyHost, Integer.parseInt(socksProxyPort));
			}
			
			return (ssh.login(CONNECT_TIMEOUT) ? ssh : null);
		} catch (Exception e) {
			LOG.ERROR(SSHManagerUtil.class, "Failure SSHing to server using SSH key: " + " Error: " + (e.getCause() != null ? e.getCause().getMessage() : e.toString()));
			return null; 
		}
		
	}
}
