package com.ebay.cloud.reparo.ipmi;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;

import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.util.NetworkUtil;
import org.apache.commons.lang3.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.scheduler.TaskStatusData;
import com.ebay.cloud.reparo.spc.dhcp.DHCPSmartProxy;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.util.LOG;

import net.sf.json.JSONArray;
import net.sf.json.JSONObject;

public class DHCPSPCIntegrationService extends SPCCommonService {
	
	private DHCPSPCIntegrationService() {
	}
	
	private static class ClassHolder {
		private static final DHCPSPCIntegrationService s_instance = new DHCPSPCIntegrationService();
	}
	
	public static DHCPSPCIntegrationService getInstance() {
		return ClassHolder.s_instance;
	}

	public static JSONObject findIpByDhcpCgi(BMC bmc,String rackId, String mac) throws Exception {
		String res = null;
		String uri = "http://" + BMC.getDHCPServer(StateServerUtil.getRackTLA(rackId)) + "/cgi-bin/dhcp.cgi/get_ilom_ip?" + mac + "=";
		res = NetworkUtil.perform(uri, 60000);
		LOG.DEBUG(null, "Result of " + uri + " is " + res + ".");
		JSONObject json = new JSONObject();
		json.put("mac", mac);
		if (StringUtils.isBlank(res) || StringUtils.containsIgnoreCase(res, "not_found") || StringUtils.containsIgnoreCase(res, "not found")) {
			String ip = bmc.searchIPForEAZAndQA(mac);
			if(StringUtils.isNotBlank(ip)){
				json.put("ip", ip);
			}

		}else{
			String ip = res.substring(res.indexOf("=")+1).trim();
			if(Validator.isIPAddress(ip)){
				json.put("ip", res.substring(res.indexOf("=")+1));
			}
		}

		return json;
	}
	
	public boolean createReservation(String subnet, BMC bmc, Map<String, String> attributes, TaskStatusData task) {
		try {
			String spcendpoint = this.findEndpoint(bmc,null, "dhcp_fqdn");
			if (spcendpoint == null || spcendpoint.isEmpty()) {
				LOG.DEBUG(this, "DHCP script performed.");
				return bmc.createDHCP(bmc.getLOMFQDN());
			} else {
				if (StringUtils.isBlank(subnet)) { // if there is no sub-net passing in
					LOG.DEBUG(this, "Start to find out subnet from CMS");
					subnet = findSubnet(bmc);
					if (StringUtils.isBlank(subnet)) {
						LOG.ERROR(this, "Cannot find subnet for " + bmc.getLOMIP());
						return false;
					}
				}
				if (!spcendpoint.endsWith("dhcp") && !spcendpoint.endsWith("dhcp/")) {
					spcendpoint = spcendpoint + (spcendpoint.endsWith("/")?"":"/") + "dhcp";
				}
				LOG.DEBUG(this, "DHCP SPC API performed.");
				return DHCPSmartProxy.getInstance().createReservation(spcendpoint, subnet, attributes, task);
			}
		} catch (Exception e) {
			String msg = "CONNERROR SPC API failed.";
			LOG.ERROR(this, e, msg);
			return false;
		}
	}
	
	/**
	 * 
	 * @param subnet
	 * @param bmc
	 * @param addr	could be mac, lom ip or null
	 * @return
	 */
	public boolean deleteReservation(String subnet, BMC bmc, String addr) {
		try {
			String spcendpoint = this.findEndpoint(bmc,null, "dhcp_fqdn");
			if (spcendpoint == null || spcendpoint.isEmpty()) { // if there is no SPC end point found
				LOG.INFO(this, "DHCP script performed.");
				return bmc.removeDHCP(bmc.getLOMFQDN());
			} else {
				if (!spcendpoint.endsWith("dhcp") && !spcendpoint.endsWith("dhcp/")) {
					spcendpoint = spcendpoint + (spcendpoint.endsWith("/")?"":"/") + "dhcp";
				}
				LOG.DEBUG(this, "DHCP SPC API performed.");
				addr = (addr==null || addr.isEmpty()) ? bmc.getMAC() : addr;
				addr = (addr==null || addr.isEmpty()) ? bmc.getLOMIP() : addr;
				if (StringUtils.isNotBlank(addr)){
					addr=addr.toLowerCase();
				}
				
				boolean res = false;
				if (StringUtils.isBlank(subnet)) { // if there is no sub-net passing in
					LOG.DEBUG(this, "Start to find out subnet from CMS");
					subnet = findSubnet(bmc);
					if (StringUtils.isBlank(subnet)) {
						LOG.ERROR(this, "Cannot find subnet for " + bmc.getLOMIP());
						//return false;
					}
				}
				res = DHCPSmartProxy.getInstance().deleteReservation(spcendpoint, subnet, addr);
				String msg = "DHCP host record delete " + (res ? "successfully" : "failed") + ".";
				LOG.DEBUG(this, msg);
				return res;
			}
		} catch (Exception e) {
			String msg = "CONNERROR SPC API failed.";
			LOG.ERROR(this, e, msg);
			return false;
		}
	}
	
	/**
	 * Find the Sub-net from CMS by input LOM IP. 
	 * @param bmc
	 * @return	e.g. LOM IP is 10.130.68.254 and sub-net in CMS is 10.130.68.0/23, return 10.130.68.0
	 * @throws Exception
	 */
	public static String findSubnet(BMC bmc) throws Exception {
		String subnet = null;
		LOG.DEBUG(DHCPSPCIntegrationService.class, "Start to find out subnet from CMS");
//		Entity entity = StateServer.getInstance().subnetOfLomIp(bmc.getLOMIP());
		Entity entity = StateServer.getInstance().subnetOfNodeLom(bmc);
		if (entity == null) {
			LOG.ERROR(DHCPSPCIntegrationService.class, "CONNERROR SPC API failed.");
			LOG.ERROR(DHCPSPCIntegrationService.class, "Failed to find subnet by " + bmc.getAssetId() + ".");
			return null;
		}
		String resId = entity.get("resourceId");
		if (StringUtils.isBlank(resId)) {
			LOG.ERROR(DHCPSPCIntegrationService.class, "resourceId of " + entity.toString() + " is null.");
			return null;
		}
		if (resId.contains("/")) { // filter the sub-net to remove no needed part.
			subnet = resId.substring(0, resId.indexOf("/"));
		} else {
			subnet = resId;
		}
		if (StringUtils.isBlank(subnet)) {
			LOG.ERROR(DHCPSPCIntegrationService.class, "subnet from " + entity.toString() + " is null.");
			return null;
		}
		return subnet;
	}
	
	
	public static String findSubnetByIp(String ip) throws Exception {
		String subnet = null;
		LOG.DEBUG(DHCPSPCIntegrationService.class, "Start to find out subnet from CMS");
		Entity entity = StateServer.getInstance().subnetOfLomIp(ip);
		
		if (entity == null) {
			LOG.ERROR(DHCPSPCIntegrationService.class, "CONNERROR SPC API failed.");
			LOG.ERROR(DHCPSPCIntegrationService.class, "Failed to find subnet by " + ip + ".");
			return null;
		}
		String resId = entity.get("resourceId");
		if (StringUtils.isBlank(resId)) {
			LOG.ERROR(DHCPSPCIntegrationService.class, "resourceId of " + entity.toString() + " is null.");
			return null;
		}
		if (resId.contains("/")) { // filter the sub-net to remove no needed part.
			subnet = resId.substring(0, resId.indexOf("/"));
		} else {
			subnet = resId;
		}
		if (StringUtils.isBlank(subnet)) {
			LOG.ERROR(DHCPSPCIntegrationService.class, "subnet from " + entity.toString() + " is null.");
			return null;
		}
		return subnet;
	}
	
	
	public static String findLomFullSubnet(BMC bmc) throws Exception {
		String subnet = null;
		LOG.DEBUG(DHCPSPCIntegrationService.class, "Start to find out subnet from CMS");
//		Entity entity = StateServer.getInstance().subnetOfLomIp(bmc.getLOMIP());
		Entity entity = StateServer.getInstance().subnetOfLom(bmc);
		if (entity == null) {
			LOG.ERROR(DHCPSPCIntegrationService.class, "CONNERROR SPC API failed.");
			LOG.ERROR(DHCPSPCIntegrationService.class, "Failed to find subnet by " + bmc.getAssetId() + ".");
			return null;
		}
		String resId = entity.get("resourceId");
		if (StringUtils.isBlank(resId)) {
			LOG.ERROR(DHCPSPCIntegrationService.class, "resourceId of " + entity.toString() + " is null.");
			return null;
		}
		
		subnet = resId;
		
		if (StringUtils.isBlank(subnet)) {
			LOG.ERROR(DHCPSPCIntegrationService.class, "subnet from " + entity.toString() + " is null.");
			return null;
		}
		return subnet;
	}
	
	public boolean exist(BMC bmc, String addr) {
		try {
			String spcendpoint = this.findEndpoint(bmc,null,"dhcp_fqdn");
			if (spcendpoint == null || spcendpoint.isEmpty()) {
				LOG.DEBUG(this, "DHCP script performed.");
				/** perform exist command */
				return bmc.existsDHCP();
			} else {
				if (!spcendpoint.endsWith("dhcp") && !spcendpoint.endsWith("dhcp/")) {
					spcendpoint = spcendpoint + (spcendpoint.endsWith("/")?"":"/") + "dhcp";
				}
				LOG.DEBUG(this, "DHCP SPC API performed.");
				addr = (addr==null || addr.isEmpty()) ? bmc.getMAC() : addr;
				addr = (addr==null || addr.isEmpty()) ? bmc.getLOMIP() : addr;
				/** perform search API by SPC */
				String res = DHCPSmartProxy.getInstance().search(spcendpoint, addr);
				LOG.DEBUG(this, "Result of DHCP search API is " + res + ".");
				if (res==null || res.isEmpty() || res.trim().equals("null")) {
					return false;
				} else if (res.contains("mac") && res.contains("ip") && res.contains("hostname")) {
					return true;
				}
				return false;
			}
		} catch (Exception e) {
			String msg = "CONNERROR SPC API failed.";
			LOG.ERROR(this, e, msg);
			return false;
		}
	}
	
	/**
	 * if the input addr is null, the method try to mac or lomip from input bmc object as search criteria.
	 * @param bmc
	 * @param addr	support mac, lom ip, lom fqdn; could be null.
	 * @return	the formaiton of return string will be valid json string, which should be expected to contains hostname, ip, mac.
	 */
	public String search(BMC bmc, String addr) {
		String res = null;
		try {
			String spcendpoint = this.findEndpoint(bmc,null,"dhcp_fqdn");
			if (spcendpoint == null || spcendpoint.isEmpty()) { // perform DHCP command for search DHCP record
				LOG.DEBUG(this, "DHCP script performed.");
				/** perform search command */
				res = bmc.searchDHCP(addr);
			} else { // perform SPC API for search DHCP record
				if (!spcendpoint.endsWith("dhcp") && !spcendpoint.endsWith("dhcp/")) {
					spcendpoint = spcendpoint + (spcendpoint.endsWith("/")?"":"/") + "dhcp";
				}
				LOG.DEBUG(this, "DHCP SPC API performed.");
				addr = (addr==null || addr.isEmpty()) ? bmc.getMAC() : addr;
				addr = (addr==null || addr.isEmpty()) ? bmc.getLOMIP() : addr;
				/** perform search API by SPC */
				if (addr!=null){
					addr=addr.toLowerCase();
				}
				res = DHCPSmartProxy.getInstance().search(spcendpoint, addr);
				LOG.DEBUG(this, "Result of DHCP search API is " + res + ".");
			}
		} catch (Exception e) {
			String msg = "CONNERROR SPC API failed.";
			LOG.ERROR(this, e, msg);
			res = e.getMessage();
		}
		return analysisDHCPSearchResult(res, bmc);
	}
	
	
	public String searchDHCPScope(BMC bmc, String subnetId) {
		String res = null;
		try {
			String spcendpoint = this.findEndpoint(bmc,null,"dhcp_fqdn");
			if (spcendpoint == null || spcendpoint.isEmpty()) { // perform DHCP command for search DHCP record
				LOG.ERROR(this, "searchScope spc ep not found.");
				
			} else { // perform SPC API for search DHCP record
				if (!spcendpoint.endsWith("dhcp") && !spcendpoint.endsWith("dhcp/")) {
					spcendpoint = spcendpoint + (spcendpoint.endsWith("/")?"":"/") + "dhcp";
				}
				long searchKeaDHCPScopeStartTime = System.currentTimeMillis();
				res = DHCPSmartProxy.getInstance().searchKeaDHCPScope(spcendpoint, subnetId);
				long searchKeaDHCPScopeEndTime = System.currentTimeMillis();
				LOG.INFO(this, "search KeaDHCPScope completed in " + (searchKeaDHCPScopeEndTime - searchKeaDHCPScopeStartTime) + " ms");
			}
		} catch (Exception e) {
			String msg = "CONNERROR SPC API failed.";
			LOG.ERROR(this, e, msg);
			res = e.getMessage();
		}
		return res;
	}
	
	
	
	public String searchHRFirst(BMC bmc, String addr) {
		String res = null;
		try {
			String spcendpoint = this.findEndpoint(bmc,null,"dhcp_fqdn");
			if (spcendpoint == null || spcendpoint.isEmpty()) { // perform DHCP command for search DHCP record
				LOG.DEBUG(this, "DHCP script performed.");
				/** perform search command */
				res = bmc.searchDHCP(addr);
			} else { // perform SPC API for search DHCP record
				if (!spcendpoint.endsWith("dhcp") && !spcendpoint.endsWith("dhcp/")) {
					spcendpoint = spcendpoint + (spcendpoint.endsWith("/")?"":"/") + "dhcp";
				}
				LOG.DEBUG(this, "DHCP SPC API performed.");
				addr = (addr==null || addr.isEmpty()) ? bmc.getMAC() : addr;
				addr = (addr==null || addr.isEmpty()) ? bmc.getLOMIP() : addr;
				/** perform search API by SPC */
				if (addr!=null){
					addr=addr.toLowerCase();
				}
				res = DHCPSmartProxy.getInstance().searchHRFirst(spcendpoint, addr);
				LOG.DEBUG(this, "Result of DHCP search API is " + res + ".");
			}
		} catch (Exception e) {
			String msg = "CONNERROR SPC API failed.";
			LOG.ERROR(this, e, msg);
			res = e.getMessage();
		}
		return analysisDHCPSearchResult(res, bmc);
	}
	
	@SuppressWarnings("unchecked")
	public List<String> dhcpEndpoints() {
		EntityResult entityresult = StateServer.getInstance().spcEndpoints();
		List<String> dhcpEndpoints = new ArrayList<String>();
		if (entityresult!=null && entityresult.getResult()!=null && !entityresult.getResult().isEmpty()) {
			for (Entity entity :  entityresult.getResult()) {
				String spcep = SPCCommonService.fetchEndpoint(entity, "dhcp_fqdn");
				if (StringUtils.isBlank(spcep)) {
					continue;
				}
				if (!spcep.endsWith("dhcp") && !spcep.endsWith("dhcp/")) {
					spcep = spcep + (spcep.endsWith("/")?"":"/") + "dhcp";
				}
				LOG.DEBUG(this, "SPC endpoint is " + spcep + ".");
				dhcpEndpoints.add(spcep);
			}
		} else {
			String epVal = PaasContext.getProperty("spc.dhcp.endpoints.default", "spc.vip.slc.ebay.com/dhcp, spc.vip.phx.ebay.com/dhcp, spc.vip.lvs.ebay.com/dhcp, spc.vip.ams.ebay.com/dhcp, spc.vip.syd.ebay.com/dhcp, spc.vip.lux.ebay.com/dhcp, spc.vip.eaz.lvs.ebay.com/dhcp, spc.vip.phx.qa.ebay.com/dhcp, spc.vip.eaz.phx.ebay.com/dhcp");
			dhcpEndpoints.addAll(Arrays.asList(epVal.split(",")));
		}
		if (dhcpEndpoints.isEmpty()) {
			throw new NullPointerException("Cannot find any dhcp endpoints in CMS.");
		}
		return dhcpEndpoints;
	}
	
	
	public List<String> tftpEndpoints() {
		EntityResult entityresult = StateServer.getInstance().spcEndpoints();
		List<String> tftpEndpoints = new ArrayList<String>();
		if (entityresult!=null && entityresult.getResult()!=null && !entityresult.getResult().isEmpty()) {
			for (Entity entity :  entityresult.getResult()) {
				String spcep = SPCCommonService.fetchEndpoint(entity, "tftp_fqdn");
				if (StringUtils.isBlank(spcep)) {
					continue;
				}
				if (!spcep.endsWith("tftp") && !spcep.endsWith("tftp/")) {
					spcep = spcep + (spcep.endsWith("/")?"":"/") + "tftp";
				}
				LOG.DEBUG(this, "SPC endpoint is " + spcep + ".");
				tftpEndpoints.add(spcep);
			}
		} 
		if (tftpEndpoints.isEmpty()) {
			throw new NullPointerException("Cannot find any tftp endpoints in CMS.");
		}
		return tftpEndpoints;
	}
	
	public List<String> bmcEndpoints() {
		EntityResult entityresult = StateServer.getInstance().spcEndpoints();
		List<String> bmcEndpoints = new ArrayList<String>();
		if (entityresult!=null && entityresult.getResult()!=null && !entityresult.getResult().isEmpty()) {
			for (Entity entity :  entityresult.getResult()) {
				String spcep = SPCCommonService.fetchEndpoint(entity, "bmc_fqdn");
				if (StringUtils.isBlank(spcep)) {
					continue;
				}
				if (!spcep.endsWith("bmc") && !spcep.endsWith("bmc/")) {
					spcep = spcep + (spcep.endsWith("/")?"":"/") + "bmc";
				}
				LOG.DEBUG(this, "SPC endpoint is " + spcep + ".");
				bmcEndpoints.add(spcep);
			}
		}
		if (bmcEndpoints.isEmpty()) {
			throw new NullPointerException("Cannot find any bmc endpoints in CMS.");
		}
		return bmcEndpoints;
	}
	
	public Map<String, JSONObject> fuzzySearch(List<String> macs) {
		Map<String, JSONObject> result = new HashMap<String, JSONObject>();
		final List<String> dhcpEndpoints = this.dhcpEndpoints();
		ExecutorService executor = PaasContext.newFixedThreadPool(macs.size()*dhcpEndpoints.size(), 10000);
		List<Future<JSONObject>> futuresList = new ArrayList<Future<JSONObject>>();
		for (String mac : macs) {
			final String trim = mac.trim();
			for (final String spcep : dhcpEndpoints) {
				Future<JSONObject> lomFuture = executor.submit(new Callable<JSONObject>() {
					public JSONObject call() throws Exception {
						String response = null;
						try {
							response = DHCPSmartProxy.getInstance().search(spcep.trim(), trim.toLowerCase());
						} catch (Exception e) {
							response = "Failed to query DHCP record from " + spcep + " for " + trim + ".";
							LOG.ERROR(this, response);
							return null;
						}
						if (StringUtils.isBlank(response) || (response.contains("not") && response.contains("found"))) {
							LOG.DEBUG(this, "Result of [" + spcep + "] is " + response + ".");
							return null;
						} else {
							try {
								JSONObject formated = JSONObject.fromObject(response);
								String url = spcep + (spcep.endsWith("/") ? "" : "/") + "search/" + trim.toLowerCase();
								formated.put("search_url", url);
								return formated;
							} catch (Exception e) {
								LOG.ERROR(this, e, "Failed to transfrom " + response + " to JSONObject.");
							}
						}
						LOG.WARN(this, "Cannot find DHCP record for " + trim + " by SPC service in all regions.");
						return null;
					}
				});
				futuresList.add(lomFuture);
			}
		}
		for (Future<JSONObject> thread : futuresList) {
			try {
				JSONObject json = thread.get();
				String mac = json.getString("mac");
				if (!result.containsKey(mac)) {
					result.put(mac, json);
				}
			} catch (Exception e) {
				LOG.ERROR(this, "Failed to get result from the thread.");
			}
		}
		return result;
	}
	
	public JSONObject fuzzySearch(String mac) {
		final List<String> dhcpEndpoints = this.dhcpEndpoints();
		ExecutorService executor = PaasContext.newFixedThreadPool(dhcpEndpoints.size(), 10000);
		List<Future<JSONObject>> futuresList = new ArrayList<Future<JSONObject>>();
		final String trim = mac.trim();
		for (final String spcep : dhcpEndpoints) {
			Future<JSONObject> lomFuture = executor.submit(new Callable<JSONObject>() {
				public JSONObject call() throws Exception {
					String response = null;
					try {
						response = DHCPSmartProxy.getInstance().search(spcep.trim(), trim.toLowerCase());
					} catch (Exception e) {
						response = "Failed to query DHCP record from " + spcep + " for " + trim + ".";
						LOG.ERROR(this, response);
						return null;
					}
					if (StringUtils.isBlank(response) || (response.contains("not") && response.contains("found"))) {
						LOG.DEBUG(this, "Result of [" + spcep + "] is " + response + ".");
						return null;
					} else {
						try {
							JSONObject formated = JSONObject.fromObject(response);
							String url = spcep + (spcep.endsWith("/") ? "" : "/") + "search/" + trim.toLowerCase();
							formated.put("search_url", url);
							return formated;
						} catch (Exception e) {
							LOG.ERROR(this, e, "Failed to transfrom " + response + " to JSONObject.");
						}
					}
					LOG.WARN(this, "Cannot find DHCP record for " + trim + " by SPC service in all regions.");
					return null;
				}
			});
			futuresList.add(lomFuture);
		}
		for (Future<JSONObject> thread : futuresList) {
			try {
				JSONObject json = thread.get();
				if (json!=null && (json.containsKey("ip") || json.containsKey("mac") || json.containsKey("hostname"))) {
					return json;
				}
			} catch (Exception e) {
				LOG.ERROR(this, "Failed to get result from the thread.");
				continue;
			}
		}
		return null;
	}
	
	/**
	 * format result of dhcp search command like : 
	 * 84:8f:69:ff:54:2e=name=phx8b03c-c56d-sp hardware-address=84:8f:69:ff:54:2e hardware-type=1 ip-address=10.43.101.172 to be a json like 
	 * {"hostname":"phx8b03c-c56d-sp.stratus.slc.ebay.com","ip":"10.43.101.172","mac":"84:8f:69:ff:54:2e"}
	 * @param res
	 * @param bmc
	 * @return
	 */
	public static String analysisDHCPSearchResult(String res, BMC bmc) {
		LOG.DEBUG(DHCPSPCIntegrationService.class, "Start to analysis the result : " + res + ".");
		if(StringUtils.isNotBlank(res)){
			JSONObject json = new JSONObject();
			if (res.contains("hardware-address") && res.contains("ip-address")) {
				String[] splited = res.split(" ");
				for (String s : splited) {
					if (s.contains("name")) {
						String[] temp = s.split("=");
						if (temp!=null && temp.length==3) {
							String hostname = temp[2];
							hostname = hostname.endsWith(".ebay.com") ? hostname : (hostname+".stratus." + hostname.substring(0, 3) + ".ebay.com");
							json.put("hostname", hostname);
						}
					} else if (s.contains("hardware-address")) {
						String mac = s.substring(s.indexOf("=")+1);
						json.put("mac", mac);
					} else if (s.contains("ip-address")) {
						String ip = s.substring(s.indexOf("=")+1);
						if (!StringUtils.isBlank(ip)) {
							ip = ip.endsWith("\\n") ? ip.substring(0, ip.indexOf("\\n")) : ip;
							ip = ip.endsWith("\n") ? ip.substring(0, ip.indexOf("\n")) : ip;
						}
						json.put("ip", ip);
					}
				}
				res = json.toString();
				LOG.DEBUG(DHCPSPCIntegrationService.class, "transformed result : " + res);
			}
			if (res.contains("ip") && res.contains("mac")) {
					return res;
			} else {
				return res;
			}
		}else{
			return "no response when find dhcp record for asset :"+bmc.getAssetId();
		}
		
	}
	
}