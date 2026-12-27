/**
 * 
 */
package com.ebay.cloud.reparo.jobs.foreman;

import java.util.ArrayList;
import java.util.List;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.util.SSHManager;
import com.ebay.cloud.reparo.util.NetworkUtil.NetworkResponse;
import com.ebay.cloud.reparo.util.NetworkUtil.OpType;
import com.ebay.cloud.reparo.util.SSHManager.SSHResponse;
import com.ebay.kernel.initialization.BaseInitializable;
import com.ebay.kernel.initialization.Initializable;
import com.ebay.kernel.initialization.InitializationContext;

import net.sf.json.JSONArray;
import net.sf.json.JSONObject;

/**
 * @author wennhe
 *
 */
public class ForemanManager {

	private static ForemanManager s_instance = null;

	private static Initializable s_initializable = null;

	public static ForemanManager getInstance() {
		if (s_instance == null) {
			getInitializable();
		}
		if (s_instance == null) {
			LOG.FATAL(ForemanManager.class, Thread.currentThread().getStackTrace(), "ForemanManager is not initialized!");
		}
		return s_instance;
	}

	public static synchronized Initializable getInitializable() {
		if (s_initializable == null) {
			s_initializable = new BaseInitializable() {
				protected void initialize(final InitializationContext context) {
					try {
						s_instance = new ForemanManager();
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

	public ForemanManager() {
		LOG.INFO(ForemanManager.class, "ForemanManager initialized.");
	}

	/**
	 *  Add the Hypervisor into Foreman by running puppet class
	 * @param az
	 * @param fqdn
	 * @return
	 */
	public boolean add(String az, String fqdn) {
		String cmd = "sudo puppet agent-t";
		String pwd = PaasContext.getProperty("ipmi.password");
		SSHManager shellExe = new SSHManager("cloudmgr", pwd, fqdn);
		boolean logined = shellExe.login(30);
		if (logined) {
			SSHResponse resp = shellExe.sendCommand(cmd, 30);
			if (resp == null || StringUtils.isBlank(resp.getResponse())) {
				return true;
			}
			if ((resp.getResponse().indexOf("CRITICAL") >= 0) || (resp.getResponse().indexOf("ERROR") >= 0)) {
				LOG.ERROR(ForemanManager.class, "Failed to execute the cmd [" + cmd + "] on Hypervisor(fqdn:" + fqdn + "  | az:" + az + ") ");
				return false;
			}
			return true;
		} else {
			LOG.ERROR(ForemanManager.class, "Failed to login Hypervisor(fqdn: " + fqdn + "  |  az:" + az + ")");
			return false;
		}
	}

	/**
	 * Get the host group of the fqdn
	 * 
	 * @param fqdn
	 * @return
	 * @throws Exception 
	 */
	public String getHostGroup(String fqdn, String az) throws Exception {
		if(StringUtils.isBlank(fqdn)) {
			return null;
		}
		
		List<String> allAZs = PaasContext.getListByComma("nova.region.list");
		List<String> possibleAZs = new ArrayList<String>();
		if(StringUtils.isNotBlank(az)) {
			for(String allAZ : allAZs) {
				if(allAZ.contains(az)) {
					possibleAZs.add(allAZ);
				}
			}
		}
		
		if(possibleAZs.isEmpty()) {
			String assetId = StateServer.getInstance().findAsset(fqdn);
			if(StringUtils.isBlank(assetId)) {
				LOG.ERROR(this, "Failed to find asset from fqdn [" + fqdn + "]");
				return null;
			}
			
			az = StateServer.getInstance().getAZThroughVCluster(assetId);
			if(StringUtils.isBlank(az)) {
				LOG.ERROR(this, "Failed to get AZ from assetId [" + assetId + "]");
				return null;
			}
			
			az = az.toLowerCase();
			possibleAZs.add(az);
		}
		
		String authKey = PaasContext.getProperty("foreman.api.authKey");
		if(StringUtils.isBlank(authKey)) {
			LOG.ERROR(this, "Failed to find auth key for foreman");
			return null;
		}

		for(String possibleAZ : possibleAZs) {
			String foremanUrl = PaasContext.getProperty("foreman." + possibleAZ + ".uri");
			if(StringUtils.isBlank(foremanUrl)) {
				LOG.ERROR(this, "Failed to find foreman uri for az [" + possibleAZ + "]");
				return null;
			}
			
			try {
				String url = foremanUrl + "/api/hosts?search=name=" + fqdn;
				NetworkResponse resp = NetworkUtil.performForeman(url, null, OpType.GET, authKey, NetworkUtil.FOREMAN_TIMEOUT, true);
				
				if(resp != null) {
					String content = resp.getBody();
					
					String hostgroup = this.getHostGroupFromForemanNew(content);
					if(hostgroup == null) {
						hostgroup = this.getHostGroupFromForemanOld(content, foremanUrl, authKey);
					}
					if(hostgroup != null) {
						return hostgroup;
					}
					else {
						LOG.ERROR(this, "Failed to find any matching hosts for [" + fqdn + "]");
					}
				}
				else {
					LOG.ERROR(this, "Failed to query foreman for [" + fqdn + "]");
				}
			}
			catch(Exception e) {
				//ignore exceptions here as we are guessing to locate the real foreman
			}
		}
		
		return null;
	}
	
	/**
	 * For foreman v1.7.1
	 * 
	 * @param content
	 * @param foremanUrl
	 * @param authKey
	 * @return
	 */
	private String getHostGroupFromForemanOld(String content, String foremanUrl, String authKey) throws Exception {
		try {
			JSONArray array = JSONArray.fromObject(content);
			if(!array.isEmpty()) {
				JSONObject obj = array.getJSONObject(0);
				JSONObject hostObj = obj.getJSONObject("host");
				if(hostObj != null) {
					int hostGroupId = hostObj.getInt("hostgroup_id");
					
					String url = foremanUrl + "/api/hostgroups/" + hostGroupId;
					NetworkResponse resp = NetworkUtil.performForeman(url, null, OpType.GET, authKey, NetworkUtil.FOREMAN_TIMEOUT, true);
					if(resp != null) {
						content = resp.getBody();
						
						obj = JSONObject.fromObject(content);
						JSONObject hostGroupObj = obj.getJSONObject("hostgroup");
						String hostGroup = hostGroupObj.getString("name");
						return hostGroup;
					}
				}
			}
		}
		catch(Exception e) {
		}
		
		return null;
	}
	
	/**
	 * For foreman v1.13.1
	 * 
	 * @param content
	 * @return
	 */
	private String getHostGroupFromForemanNew(String content) throws Exception {
		try {
			JSONObject obj = JSONObject.fromObject(content);
			JSONArray results = obj.getJSONArray("results");
			if(results.size() > 0) {
				JSONObject result = results.getJSONObject(0);
				String hostGroup = result.getString("hostgroup_name");
				return hostGroup;
			}
		}
		catch(Exception e) {
		}
		
		return null;
	}
}
