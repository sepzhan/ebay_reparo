package com.ebay.cloud.reparo.heatmap.util;

import java.util.List;

import org.apache.commons.lang.StringUtils;
import org.apache.commons.pool.BaseKeyedPoolableObjectFactory;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.SSHManager;

public class PrivateKeyBasedSSHPoolManager extends PoolManager<SSHManager> {

	private static int CONNECT_TIMEOUT = 25;

	public static int DEFAULT_IDLE_INSTANCE = PaasContext.getIntProperty("pool.default.instances", 100);

	public static List<String>DHCP_SERVERS = PaasContext.getListByComma("heatmap.dhcp.servers");

	public static List<String>EAZ_DHCP_SERVERS = PaasContext.getListByComma("heatmap.dhcp.eaz.servers");
	
	public void startPool(int maxInstance){
		startPool(DHCP_SERVERS, DEFAULT_IDLE_INSTANCE,maxInstance,SSHManager.class);
	}
	
	@Override
	public BaseKeyedPoolableObjectFactory makePoolFactory() {
		return new PrivatekeyBasedSSHManagerFactory();
	}
	
	public void killHangProcess(String command){
		if(null != keys && !keys.isEmpty()){
			String username = PaasContext.getProperty("ipmi.username", "cloudmgr");
			for(String address : this.keys){
				SSHManager sshManager = new SSHManager(username, address);
				String keypath = PaasContext.getHome() + "/WEB-INF/classes/config/osp/cloudmgr_phx.pkey";
				try {
					sshManager.setKey(keypath, null);
					sshManager.sendCommand(command, 25);
				} catch (Exception e) {
					LOG.ERROR(this, e, "Key setting failed.");
				}
				
			}
		}	
	}
	
	private class PrivatekeyBasedSSHManagerFactory extends BaseKeyedPoolableObjectFactory {

		@Override
		public Object makeObject(Object key) throws Exception {
			String tar = (String) key;
			String[] splited = tar.split("\\.");
			String region = "";
			if (splited == null || splited.length == 0 || splited.length < 3) {
				LOG.ERROR(PrivatekeyBasedSSHManagerFactory.class,
						"Target for SPC endpoint(" + tar + ") is invalid and it will use the default one.");
				region = "phx";
			} else if (splited.length == 6) {
				LOG.INFO(PrivatekeyBasedSSHManagerFactory.class, "connect to eaz spc " + tar);
				if(StringUtils.containsIgnoreCase(tar, "qa")){
					region = "qa";
				}else if(StringUtils.containsIgnoreCase(tar, "eaz")){
					region = "eaz";
				}
				
			} else {
				region = splited[2];
			}
			String username = PaasContext.getProperty("ipmi.username", "cloudmgr");
			final SSHManager ssh = new SSHManager(username, tar);
			String keypath = PaasContext.getHome() + "/WEB-INF/classes/config/osp/cloudmgr_phx.pkey";
			LOG.DEBUG(PrivatekeyBasedSSHManagerFactory.class, "Keypath is " + keypath + "."+",region is :"+region);
			try {
				ssh.setKey(keypath, null);
			} catch (Exception e) {
				LOG.ERROR(PrivatekeyBasedSSHManagerFactory.class, e, "Key setting failed.");
			}
			ssh.login(CONNECT_TIMEOUT);
			LOG.DEBUG(this, "make new instance and ssh is connected for "+key+" : "+ssh.isConnected());
			return ssh;

		}

		@Override
		public void activateObject(Object key, Object obj) throws Exception {
			if(obj instanceof SSHManager){
				SSHManager sshManager = (SSHManager)obj;
				if(!sshManager.isConnected()){
					try {
						LOG.DEBUG(this, "session is down for "+key +",try re-connect");
						sshManager.raw_connect(CONNECT_TIMEOUT);
					} catch (Exception e) {
						LOG.ERROR(this, "re-connect error for "+key+","+e.getMessage());
					}
				}else{
					LOG.DEBUG(this, "session is on for "+key);
				}
			}
			super.activateObject(key, obj);
		}

		
		@Override
		public boolean validateObject(Object key, Object obj) {
			if(obj instanceof SSHManager){
				SSHManager sshManager = (SSHManager)obj;
				LOG.DEBUG(this, "validate sshmanager for key "+key);
				return sshManager.isConnected();
			}
			return super.validateObject(key, obj);
		}

		@Override
		public void destroyObject(Object key, Object obj) throws Exception {
			LOG.DEBUG(this, "fake to destory sshmanager for key "+key);
			super.destroyObject(key, obj);
		}
	}


	@Override
	public boolean needGroup() {
		if(PaasContext.getBooleanProperty("heatmap.debug", false)){
			return false;
		}
		return true;
	}
	
	@Override
	public boolean isHealthPool() {
		int threshold = this.perInstances / 3;
		int spcNotStableCount = 0;
		String spcNotStable = "";
		if(null != pool && null != keys){
			for(String key : keys){
				int idleInstance = pool.getNumIdle(key);
				LOG.INFO(this, "idle instance for key "+key +":"+idleInstance);
				if(idleInstance < threshold){
					LOG.ERROR(this, "initialized idle instances for key "+key+" is "+idleInstance+" and less than 1/3 perInstances which inidciate unhealthy pool");
					++spcNotStableCount;
					spcNotStable += key+",";
					if(spcNotStableCount > DHCP_SERVERS.size()/ 2){
						LOG.ERROR(this, "not stable spc endpoint is "+spcNotStable+" no need to do nodelom health check,clear the pool");
						pool.clear();
						return false;
					}
					
				}
			}
			return true;
		}
		return false;
	}
}
