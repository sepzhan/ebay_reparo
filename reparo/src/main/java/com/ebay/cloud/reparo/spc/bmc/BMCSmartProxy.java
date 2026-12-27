package com.ebay.cloud.reparo.spc.bmc;

import java.net.URLEncoder;
import java.util.HashMap;
import java.util.Map;

import org.apache.axis.encoding.Base64;
import org.apache.commons.httpclient.HttpException;
import org.apache.commons.lang3.StringUtils;
import org.apache.http.HttpResponse;
import org.apache.http.client.methods.HttpGet;
import org.apache.http.util.EntityUtils;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.ipmi.BMC;
import com.ebay.cloud.reparo.ipmi.BMCLogContext;
import com.ebay.cloud.reparo.spc.SPCApi;
import com.ebay.cloud.reparo.spc.common.SmartProxy;
import com.ebay.cloud.reparo.util.CustomHttpClient;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.util.StringEncrypter;

import net.sf.json.JSONObject;

public class BMCSmartProxy extends SmartProxy {

	private static class ClassHolder {
		private static final BMCSmartProxy s_instance = new BMCSmartProxy();
	}
	
	public static BMCSmartProxy getInstance() {
		return ClassHolder.s_instance;
	}

	private BMCSmartProxy() {
		
	}
	
	/**
	 * boot device with different types which includes pxe, disk, bios and cdrom
	 * @param ip
	 * @param type
	 * @return
	 * @throws Exception
	 */
	public boolean boot(String spcep, String ip, Boot type, boolean efi) {
		if(StringUtils.equalsIgnoreCase(ip, "0.0.0.0")) {
			return false;
		}
		String querypath = ip + "/chassis/config/bootdevice/" + type.toString()+(efi?"&efi=true":"");
		boolean res = false;
		try {
			res = (boolean) this.put(ip, spcep, querypath, "reboot=true");
		} catch (Exception e) {
			LOG.ERROR(this, "BMC boot API failed when perform ["+type.toString()+"] for ["+ip+"],"+e.getMessage());
		}
		return res;
	}
	
	public boolean bootSkipReboot(String spcep, String ip, Boot type) {
		if(StringUtils.equalsIgnoreCase(ip, "0.0.0.0")) {
			return false;
		}
		String querypath = ip + "/chassis/config/bootdevice/" + type.toString();
		boolean res = false;
		try {
			res = (boolean) this.put(ip, spcep, querypath, "test"); //passing random string in body to skip reboot
		} catch (Exception e) {
			LOG.ERROR(this, "BMC boot API failed when perform ["+type.toString()+"] for ["+ip+"],"+e.getMessage());
		}
		 return res;
	}
	
	/**
	 * reset with cold or hot which included in the body of the http request.
	 * @param ip
	 * @param type
	 * @return
	 * @throws Exception
	 */
	public boolean reset(String spcep, String ip, ResetType type) {
		if(StringUtils.equalsIgnoreCase(ip, "0.0.0.0")) {
			return false;
		}
		StringBuilder sb = new StringBuilder();
		sb.append("type=" + type.toString());
		String querypath = ip + "/bmc/reset";
		boolean res = false;
		try {
			res = (boolean) this.put(ip, spcep, querypath,sb.toString());
		} catch (Exception e) {
			LOG.ERROR(this, e, logPrefix() + "BMC reset API call failed for lomIp [" + ip + "] via SPC [" + spcep + "].");
		}
		 return res;
	}
	
	/**
	 * power cycle control which includes on, off, cycle, soft, reset
	 * @param ip
	 * @param powercycle
	 * @return
	 * @throws Exception
	 */
	public boolean powercycle(String spcep, String ip, PowerCycle powercycle) {
		if(StringUtils.equalsIgnoreCase(ip, "0.0.0.0")) {
			return false;
		}
		String querypath = ip + "/chassis/power/" + powercycle.toString();
		boolean res = false;
		try {
			res = (boolean) this.put(ip, spcep, querypath, "reboot=true");
		} catch (Exception e) {
			LOG.ERROR(this, e, "BMC powercycle API failed.");
		}
		return res;
	}
	
	/**
	 * 
	 * @param ip
	 * @param powercycle
	 * @return
	 * @throws Exception
	 */
	public boolean identify(String spcep, String ip, Identify type) {
		if(StringUtils.equalsIgnoreCase(ip, "0.0.0.0")) {
			return false;
		}
		String querypath = ip + "/chassis/identify/" + type.toString();
		boolean res = false;
		try {
			res = (boolean) this.put(ip, spcep, querypath, "reboot=true");
		} catch (Exception e) {
			LOG.ERROR(this, e, "BMC identify API failed.");
		}
		return res;
	}
	
	public boolean test(String spcep, String ip) {
		if(StringUtils.equalsIgnoreCase(ip, "0.0.0.0")) {
			LOG.WARN(this, logPrefix() + "BMC test skipped: invalid lomIp [" + ip + "] via SPC [" + spcep + "].");
			return false;
		}
		String querypath = ip + "/test";
		boolean res = false;
		long startTime = System.currentTimeMillis();
		try {
			res = (boolean) this.get(ip, spcep, querypath);
			LOG.INFO(this, logPrefix() + "BMC test completed: lomIp=[" + ip + "], spc=[" + spcep
					+ "], result=[" + res + "], elapsedMs=[" + (System.currentTimeMillis() - startTime) + "].");
		} catch (Exception e) {
			LOG.ERROR(this, e, logPrefix() + "BMC test failed: lomIp=[" + ip + "], spc=[" + spcep
					+ "], elapsedMs=[" + (System.currentTimeMillis() - startTime) + "].");
		}
		return res;
	}
	
	public boolean ping(String spcep, String ip) {
		if(StringUtils.equalsIgnoreCase(ip, "0.0.0.0")) {
			return false;
		}
		String querypath = "ping/"+ip;
		boolean res = false;
		try {
			res = (boolean) this.get(ip, spcep, querypath);
		} catch (Exception e) {
			LOG.ERROR(this, e, ip+" BMC ping API failed: "+e.getMessage());
		}
		return res;
	}
	
	public boolean sel(String spcep, String ip, SelType type) {
		if(StringUtils.equalsIgnoreCase(ip, "0.0.0.0")) {
			return false;
		}
		String querypath = ip + "/chassis/power/" + type.toString();
		boolean res = false;
		try {
			res = (boolean) this.get(ip, spcep, querypath);
		} catch (Exception e) {
			LOG.ERROR(this, e, "BMC Test API failed.");
		}
		return res;
	}
	
	public boolean raw(String spcep,String ip){
		if(StringUtils.equalsIgnoreCase(ip, "0.0.0.0")) {
			return false;
		}
		String querypath = ip +"/raw";
	    boolean res = false;
	    try {
			res = (boolean)this.put(ip, spcep, querypath, "cmd=0x00 0x08 0x03 0x08");
		} catch (Exception e) {
			LOG.ERROR(this, "send raw command failed for ip "+ip+" using spc "+spcep);
		}
	    return res;
		
	}
	/**
	 * get status of the chassis
	 * @param ip
	 * @param query
	 * @return	on, off or true/false
	 * @throws Exception
	 */
	public String chassisStatus(String spcep, String ip, ChassisStatusQuery query) {
		if(StringUtils.equalsIgnoreCase(ip, "0.0.0.0")) {
			return null;
		}
		String querypath = ip + "/chassis/power/" + query.toString();
		String res = null;
		try {
			res = this.get(ip, spcep, querypath).toString();
		} catch (Exception e) {
			LOG.ERROR(this, e, "BMC Chassis Status API failed.");
		}
		return res;
	}
	
	public String identifyStatus(String spcep, String ip) {
		if(StringUtils.equalsIgnoreCase(ip, "0.0.0.0")) {
			return null;
		}
		String querypath = ip + "/chassis/identify/status";
		String res = null;
		try {
			res = this.get(ip, spcep, querypath).toString();
		} catch (Exception e) {
			LOG.ERROR(this, e, "BMC Chassis Status API failed.");
		}
		return res;
	}
	
	public String lanStatus(String spcep, String ip, LanStatusQuery query) {
		if(StringUtils.equalsIgnoreCase(ip, "0.0.0.0")) {
			return null;
		}
		String querypath =  ip + "/lan/" + query.toString();
		String res = null;
		try {
			res = this.get(ip, spcep, querypath).toString();
		} catch (Exception e) {
			LOG.ERROR(this, e, "BMC Chassis Status API failed.");
		}
		return res;
	}
	
	public String fruStatus(String spcep, String ip, FruStatusQuery query) {
		if(StringUtils.equalsIgnoreCase(ip, "0.0.0.0")) {
			return null;
		}
		String querypath =  ip + "/fru/" + query.toString();
		String res = null;
		try {
			res = this.get(ip, spcep, querypath).toString();
		} catch (Exception e) {
			LOG.ERROR(this, e, "BMC Chassis Status API failed.");
		}
		return res;
	}
	
	public String run(String spcep, String ip, String command) {
		if(StringUtils.equalsIgnoreCase(ip, "0.0.0.0")) {
			return null;
		}
		String res = null;
		try {
			JSONObject obj = (JSONObject)this.put(ip, spcep, ip+"/run", "cmd="+command);
			if(obj!=null) {
				return obj.get("output").toString();
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "BMC run command failed.");
		}
		return res;
	}

	/**
	 * activate or deactivate Serial-over-LAN (SOL) sessions
	 * @param ip
	 * @param operation
	 * @return
	 * @throws Exception
	 */
	public String sol(String spcep, String ip, SolOperation operation) {
		if(StringUtils.equalsIgnoreCase(ip, "0.0.0.0")) {
			return null;
		}
		String querypath = ip + "/sol/" + operation.toString();
		String res = null;
		try {
			JSONObject obj = (JSONObject)this.put(ip, spcep, querypath, "");
			if(obj == null) {
				LOG.ERROR(this, "BMC SOL " + operation.toString() + " failed. No response from BMC.");
				return "Failed to " + operation.toString() + " SOL. No response from BMC.";
			}
			if(obj.get("success").equals(true)) {
				LOG.DEBUG(this, "BMC SOL " + operation.toString() + " result: " + obj.get("output").toString());
				if (operation == SolOperation.ACTIVATE) {
					res = "SOL activated successfully. View logs at: " + "https://console.sherlock.io/explore?schemaVersion=1&panes=%7B%22faq%22%3A%7B%22datasource%22%3A%22ctGRFcsGz%22%2C" +
							"%22queries%22%3A%5B%7B%22expr%22%3A%22%7B_namespace_%3D%5C%22spc%5C%22%2C+container%3D%5C%22smart-proxy%5C%22%7D+%7C%3D+%5C%22" + ip +
							"%3A%5C%22%22%2C%22refId%22%3A%22A%22%2C%22datasource%22%3A%7B%22type%22%3A%22loki%22%2C%22uid%22%3A%22ctGRFcsGz%22%7D%2C" +
							"%22editorMode%22%3A%22code%22%2C%22queryType%22%3A%22range%22%2C%22direction%22%3A%22forward%22%7D%5D%2C" +
							"%22panelsState%22%3A%7B%22logs%22%3A%7B%22visualisationType%22%3A%22logs%22%7D%7D%7D%7D&orgId=1";
				} else {
					res = "SOL deactivated successfully.";
				}
			} else {
				LOG.ERROR(this, "BMC SOL " + operation.toString() + " failed. Error: " + obj.get("error").toString());
				res = "Failed to " + operation.toString() + " SOL. Error: " + obj.get("error").toString();
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, ip + " BMC SOL " + operation.toString() + " API failed.");
		}
		return res;
	}

	public String bmcStatus(String spcep, String ip, BmcStatusQuery query) {
		if(StringUtils.equalsIgnoreCase(ip, "0.0.0.0")) {
			return null;
		}
		String querypath =  ip + "/bmc/" + query.toString();
		String res = null;
		try {
			res = this.get(ip, spcep, querypath).toString();
		} catch (Exception e) {
			LOG.ERROR(this, e, "BMC Chassis Status API failed.");
		}
		return res;
	}
	
	
	public String getDhcpLog(String spcep) {
		if(StringUtils.isNotBlank(spcep)) {
			spcep = spcep.replaceFirst("https", "http");
			spcep = spcep.replaceFirst("\\.com.*", ".com:8000");
		}
		String querypath =  "dhcp/dhcp.log";
		String res = null;
		try {
			res = this.get(spcep, querypath).toString();
		} catch (Exception e) {
			LOG.ERROR(this, e, "DHCP get log failed.");
		}
		return res;
	}
	
	public String sensorStatus(String spcep, String ip, SensorStatusQuery query) {
		if(StringUtils.equalsIgnoreCase(ip, "0.0.0.0")) {
			return null;
		}
		String querypath =  ip + "/sensor/" + query.toString();
		String res = null;
		try {
			res = this.get(ip, spcep, querypath).toString();
		} catch (Exception e) {
			LOG.ERROR(this, e, "BMC Chassis Status API failed.");
		}
		return res;
	}
	
	public String selStatus(String spcep, String ip, SelStatusQuery query) {
		if(StringUtils.equalsIgnoreCase(ip, "0.0.0.0")) {
			return null;
		}
		String querypath = ip + "/sel/" + query.toString();
		String res = null;
		try {
			res = this.get(ip, spcep, querypath).toString();
		} catch (Exception e) {
			LOG.ERROR(this, e, "BMC Chassis Status API failed.");
		}
		return res;
	}
	
	
	public String deleteIPXE(String spcep,String macAddr,String lomIp){
		if(StringUtils.equalsIgnoreCase(lomIp, "0.0.0.0")) {
			JSONObject json = new JSONObject();
			json.put("result", "failure to delete ipxe file");
			return json.toString();
		}
		String deleteUrl1 = spcep+"/tftp/ipxe/"+macAddr;
		String deleteUrl2 = spcep+"/tftp/"+macAddr;
		
		Map<String, String> header = new HashMap<String, String>();
		if(!StringUtils.containsIgnoreCase(spcep, ".sddz.")) {
			String auth = auth(lomIp);
			if (auth==null || auth.isEmpty()) {
				LOG.ERROR(BMCSmartProxy.class, "Authorization missing.");
				JSONObject json = new JSONObject();
				json.put("result", "Authorization missing.");
				return json.toString();
			}
			header.put("Authorization", auth);
		}else {
			try {
				String username = PaasContext.getProperty("ipmi.username");
				String pwd = BMC.getLatestIPMIPassword("sddz", 2);
				String uncrypt = username + ":" + pwd;
				String auth = Base64.encode(uncrypt.getBytes());
				header.put("Authorization", "Basic "+ auth);
			}catch(Exception ignore) {}
		}
		try {
			String res1 = SPCApi.delete(deleteUrl1, null, header,  CA_CERT_PATH, PRIVATE_KEY_PATH, CERT_PATH, true);
			LOG.INFO(this, String.format("delete response '%s'  with url %s", res1,deleteUrl1));

			String res2 = SPCApi.delete(deleteUrl2, null, header,  CA_CERT_PATH, PRIVATE_KEY_PATH, CERT_PATH, true);
			LOG.INFO(this, String.format("delete response '%s'  with url %s", res2,deleteUrl2));

			return "ipxe file deleted";
		} catch (HttpException e) {
			LOG.ERROR(this,e,"failure to delete ipxe file for "+macAddr);
		}
		JSONObject json = new JSONObject();
		json.put("result", "failure to delete ipxe file");
		return json.toString();
		
	}
	private Object get(String lomIp, String spcep, String querypath) throws Exception {
		if(StringUtils.equalsIgnoreCase(lomIp, "0.0.0.0")) {
			LOG.WARN(this, logPrefix() + "SPC GET skipped: invalid lomIp [" + lomIp + "] via SPC [" + spcep + "].");
			JSONObject json = new JSONObject();
			json.put("result", "lomIp invalid");
			return json.toString();
		}
		Map<String, String> header = new HashMap<String, String>();
		if(!StringUtils.containsIgnoreCase(spcep, ".sddz.")) {
			String auth = auth(lomIp);
			if (auth==null || auth.isEmpty()) {
				LOG.ERROR(BMCSmartProxy.class, logPrefix() + "SPC GET authorization missing: lomIp=[" + lomIp
						+ "], spc=[" + spcep + "], queryPath=[" + querypath + "].");
				JSONObject json = new JSONObject();
				json.put("result", "Authorization missing.");
				return json;
			}
			header.put("Authorization", auth);
		}else {
			String username = PaasContext.getProperty("ipmi.username");
			//String pwd = StringEncrypter.strDecrypt(PaasContext.getProperty("ipmi.password"));	
			String pwd = BMC.getLatestIPMIPassword("sddz", 2);
			String uncrypt = username + ":" + pwd;
			String auth = Base64.encode(uncrypt.getBytes());
			header.put("Authorization", "Basic "+ auth);
		}
		String url = buildUrl(spcep, querypath);
		String res = SPCApi.get(url, header, CA_CERT_PATH, PRIVATE_KEY_PATH, CERT_PATH, true);
		LOG.DEBUG(this, "Result of " + url + " is " + res + ".");
		if(StringUtils.containsIgnoreCase(url, ".sddz.") && !PaasContext.isDev()) {
			LOG.INFO(this, lomIp+" sddz BMC Test API result: "+res);
		}
		JSONObject json = JSONObject.fromObject(res);
		if(StringUtils.startsWith(querypath, "ping/")) {
			return json.get("alive");
		}
		Object result = json.get("result");
		if(StringUtils.endsWith(querypath, "/test")) {
			LOG.INFO(this, logPrefix() + "SPC GET completed: httpStatus=[200], lomIp=[" + lomIp + "], url=[" + url
					+ "], result=[" + result + "], response=[" + res + "].");
		}
		return result;
	}
	
	private String get(String spcep, String querypath) throws Exception{		
		String url = buildUrl(spcep, querypath);
		int retry = 10;
		CustomHttpClient client = null;
		try {
			HttpResponse resp = null;
			client = NetworkUtil.getHttpClient(60000, true);	        	      
	        HttpGet method = new HttpGet(url);
	        while(retry>0) {
	        	retry --;
	        	resp = client.execute(method);
	        	if(resp!=null && resp.getStatusLine().getStatusCode()==200) {
	        		String res = EntityUtils.toString(resp.getEntity());
	        		if(StringUtils.isNotBlank(res)) {
	        			return res;
	        		}
	        	}
	        }
		}finally {
			if(client!=null) {
				try{
					client.cleanup();
				}catch(Exception ignore) {}
			}
		}
        return null;		
	}
	
	/**
	 * Best-effort "asset=&lt;id&gt;, " prefix for log lines in this class, sourced from
	 * {@link BMCLogContext} rather than a method parameter (see that class's javadoc for why).
	 * Empty when no caller higher up the stack has set an asset id for the current thread -
	 * e.g. a {@code put()}/{@code reset()} call made outside the {@code BMCSPCIntegrationService}
	 * entry points that populate it.
	 */
	private static String logPrefix() {
		String assetId = BMCLogContext.getAssetId();
		return assetId != null ? "asset=" + assetId + ", " : "";
	}

	private Object put(String lomIp, String spcep, String querypath, String body) throws Exception {
		if(StringUtils.equalsIgnoreCase(lomIp, "0.0.0.0")) {
			return false;
		}
		Map<String, String> header = new HashMap<String, String>();
		if(!StringUtils.containsIgnoreCase(spcep, ".sddz.")) {
			String auth = auth(lomIp);
			if (auth==null || auth.isEmpty()) {
				LOG.ERROR(BMCSmartProxy.class, logPrefix() + "Authorization missing for lomIp [" + lomIp + "] via SPC [" + spcep + "].");
				JSONObject json = new JSONObject();
				json.put("result", "Authorization missing.");
				return json;
			}
			header.put("Authorization", auth);
		}else {
			String username = PaasContext.getProperty("ipmi.username");
			String pwd = BMC.getLatestIPMIPassword("sddz", 2);
			String uncrypt = username + ":" + pwd;
			String auth = Base64.encode(uncrypt.getBytes());
			header.put("Authorization", "Basic "+ auth);
		}
		String url = buildUrl(spcep, querypath);
		header.put("Content-Type", "application/x-www-form-urlencoded");
		String res = SPCApi.put(url, body, header, CA_CERT_PATH, PRIVATE_KEY_PATH, CERT_PATH, true);
		LOG.INFO(this, "Result of " + url + " is " + res + ".");
		if (res==null || res.isEmpty()) {
			LOG.WARN(this, logPrefix() + "SPC PUT [" + querypath + "] via [" + spcep
					+ "] returned a " + (res==null ? "null" : "empty") + " response body - treating as failed.");
			return false;
		} else {
			try {
				JSONObject json = JSONObject.fromObject(res);
				if (json.containsKey("result")) {
					return json.get("result");
				}
				LOG.WARN(this, logPrefix() + "SPC PUT [" + querypath + "] via [" + spcep
						+ "] response had no \"result\" field, raw response: " + res);
				return false;
			} catch (Exception e) {
				LOG.WARN(this, e, logPrefix() + "SPC PUT [" + querypath + "] via [" + spcep
						+ "] returned a non-JSON response, raw response: " + res);
				return false;
			}
		}
	}

	private String buildUrl(String spcep, String querypath) {
		String endpoint = spcep;
		String endpointQuery = null;
		int queryIndex = spcep.indexOf("?");
		if(queryIndex >= 0) {
			endpoint = spcep.substring(0, queryIndex);
			endpointQuery = spcep.substring(queryIndex + 1);
		}
		String url = endpoint + (endpoint.endsWith("/")?"":"/") + querypath;
		if(StringUtils.isNotBlank(endpointQuery)) {
			url += (url.contains("?") ? "&" : "?") + endpointQuery;
		}
		return url;
	}
	
	public enum SelStatusQuery {
		INFO("info"), LIST("list"), ELIST("elist"), TIME("time"), GET("get");
		private String val;
		private SelStatusQuery(String v) {
			this.val = v;
		}
		@Override
		public String toString() {
			return val;
		}
	}
	
	public enum SensorStatusQuery {
		LIST("info"), COUNT("guid"), NAMES("version"), FANLIST("fanlist"), TEMPLIST("templist"), GET("get");
		private String val;
		private SensorStatusQuery(String v) {
			this.val = v;
		}
		@Override
		public String toString() {
			return val;
		}
	}
	
	public enum BmcStatusQuery {
		INFO("info"), GUID("guid"), VERSION("version");
		private String val;
		private BmcStatusQuery(String v) {
			this.val = v;
		}
		@Override
		public String toString() {
			return val;
		}
	}
	
	public enum FruStatusQuery {
		LIST("list"), SERIAL("serial"), MANUFACTURER("manufacturer"), PRODUCT("product"), ASSET_TAG("asset_tag");
		private String val;
		private FruStatusQuery(String v) {
			this.val = v;
		}
		@Override
		public String toString() {
			return val;
		}
	}
	
	public enum LanStatusQuery {
		IP("ip"), NETMASK("netmask"), MAC("mac"), GATEWAY("gateway"), IPSRC("ipsrc"), PRINT("print");
		private String val;
		private LanStatusQuery(String v) {
			this.val = v;
		}
		@Override
		public String toString() {
			return val;
		}
	}
	
	public enum ChassisStatusQuery {
		ON("on"), OFF("off"), STATUS("status");
		private String val;
		private ChassisStatusQuery(String v) {
			this.val = v;
		}
		@Override
		public String toString() {
			return val;
		}
	}
	
	public enum Boot {
		PXE("pxe"), DISK("disk"), BIOS("bios"), CDROM("cdrom");
		private String val;
		private Boot(String v) {
			this.val = v;
		}
		@Override
		public String toString() {
			return val;
		}
	}
	
	public enum ResetType {
		COLD("cold"), HOT("hot");
		private String val;
		private ResetType(String v) {
			this.val = v;
		}
		@Override
		public String toString() {
			return val;
		}
	}
	
	public enum PowerCycle {
		ON("on"), OFF("off"), CYCLE("cycle"), SOFT("soft"), RESET("reset");
		private String val;
		private PowerCycle(String v) {
			this.val = v;
		}
		@Override
		public String toString() {
			return val;
		}
	}

	public enum SolOperation {
		ACTIVATE("activate"), DEACTIVATE("deactivate");
		private String val;
		private SolOperation(String v) {
			this.val = v;
		}
		@Override
		public String toString() {
			return val;
		}
	}

	public enum Identify {
		ON("on"), OFF("off");
		private String val;
		private Identify(String v) {
			this.val = v;
		}
		@Override
		public String toString() {
			return val;
		}
	}
	
	public enum SelType {
		CLEAR("clear"), DELTE("delete");
		private String val;
		private SelType(String v) {
			this.val = v;
		}
		@Override
		public String toString() {
			return val;
		}
	}
	
}
