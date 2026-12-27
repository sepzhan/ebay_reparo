package com.ebay.cloud.reparo.delos;

import java.text.SimpleDateFormat;
import java.util.*;
import org.apache.commons.codec.binary.Base64;
import org.apache.commons.lang.StringUtils;
import org.apache.http.HttpEntity;
import org.apache.http.entity.StringEntity;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.util.NetworkUtil.OpType;
import com.ebay.kernel.initialization.BaseInitializable;
import com.ebay.kernel.initialization.Initializable;
import com.ebay.kernel.initialization.InitializationContext;

import net.sf.json.JSONArray;
import net.sf.json.JSONObject;

public class DelosManager
{
	private static DelosManager d_instance = null;
	private static Initializable d_initializable = null;
	private String authuser = PaasContext.getProperty("delos.auth.username");
	private String authpass = PaasContext.getProperty("delos.auth.password");
	private String authkey = new String(Base64.encodeBase64((authuser + ":" + authpass).getBytes()));
	public static int POLL_RETRY_SEC = PaasContext.getIntProperty("delos.poll.retry.interval", 30);
	public static int RETRIES = PaasContext.getIntProperty("delos.retries", 3);
	public static final int OK = 200;
	public static final int INPROGRESS = 100;
	public static final int RETRY = 400;
	public static final int ERROR = 500;
	public static final int NORESPONSE = 300;
	public static final int INCONCLUSIVE = 600;

	public static DelosManager getInstance() {
		if (d_instance == null) {
			getInitializable();
		}
		if (d_instance == null) {
			LOG.FATAL(DelosManager.class, Thread.currentThread().getStackTrace(), "Delos manager is not initialized!");
		}
		return d_instance;
	}

	public static void setInstance(DelosManager delosManager) {
		d_instance = delosManager;
	}

	public static synchronized Initializable getInitializable() {
		if (d_initializable == null) {
			BaseInitializable initializable = new BaseInitializable() {
				protected void initialize(final InitializationContext context) {
					d_instance = new DelosManager();
				}
				protected void shutdown(final InitializationContext context) {
					d_initializable = null;
				}
			};
			d_initializable = initializable;
			return d_initializable;
		}
		return d_initializable;
	}

	public DelosManager() {
		LOG.INFO(this, "DelosManager initialized.");
	}
	
	private String getResp(String query, HttpEntity httpEntity, OpType op, String authkey) {
		int counter = 0;
		boolean failed = false;
		String response = null;
		do {
			try {
				if (counter > 0) {
					Thread.sleep(POLL_RETRY_SEC * 1000);
				}
				counter++;			
				response = NetworkUtil.perform(query, httpEntity, op, authkey, null,null,null, null, NetworkUtil.DATA_TIMEOUT, false);
				LOG.INFO(DelosManager.class, "Delos api response in attempt: "+counter + " -" + response);
			} catch (Exception e) {
				LOG.INFO(this, e, "Exception executing Delos api: " + e.getMessage());
			}
			failed = StringUtils.isBlank(response);
		} while ((counter<RETRIES && (StringUtils.containsIgnoreCase(query, "check") || StringUtils.containsIgnoreCase(query, "audit"))) && failed);
		return response;
	}
	
	public Entity execute(String action, String jobid, String user, String description, String[] assets) {
		String url = PaasContext.getProperty("delos.auth.url") + action;
		Entity ent = new Entity(Entity.DELOS_SERVICE, action, assets.toString());
		try {
			
			JSONObject request = new JSONObject();
			request.put("jobId", jobid);
			request.put("user", user);
			request.put("purpose", description);
			request.put("assetIdList", assets);
			
			StringEntity stEntity;
			HttpEntity httpEntity = null;			
			if (request != null && (request instanceof JSONObject)) {
				stEntity = new StringEntity(request.toString(), "UTF-8");
				stEntity.setContentType("application/json");
				httpEntity = stEntity;
			}
			String response = getResp(url, httpEntity, NetworkUtil.OpType.POST, authkey);
			
			LOG.INFO(DelosManager.class, "Delos "+ action + " api response for MAF jobid: " + jobid + ": " + response);
			JSONObject result = null;
			if (!StringUtils.isBlank(response)) {
				result = JSONObject.fromObject(response);
			}
			if (result != null) {
				if (result.containsKey("success")) {
					ent.set("success", String.valueOf(result.getBoolean("success")));
				}
				if (result.containsKey("message")) {
					ent.set("message", result.getString("message"));
				}
				if (StringUtils.equalsIgnoreCase(action, "precheck") && result.containsKey("estimatedTimestampToComplete")) {
					try {
						Long millis = result.getLong("estimatedTimestampToComplete");
						String dt = "0";
						if (millis > 0) {
							SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");					
							sdf.setTimeZone(TimeZone.getTimeZone("GMT-7"));
							Date date = new Date((Long)millis);
							dt = sdf.format(date);
						}					
						ent.set("estimate", dt);
					} catch (Exception e) {
						LOG.ERROR(this, e, "Failed to get estimatedTimestampToComplete");
					}
				}
				return ent;
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "Failed to submit the delos "+ action + " api");
		}
		return ent;
	}
	
	public Entity decomStatus(String[] assets) {
		String url = PaasContext.getProperty("delos.auth.url") + "checkdecomstatus";
		Entity ent = new Entity(Entity.DELOS_SERVICE, "checkdecomstatus", assets.toString());
		try {
			JSONObject request = new JSONObject();
			request.put("assetIdList", assets);
			
			StringEntity stEntity;
			HttpEntity httpEntity = null;			
			if (request != null && (request instanceof JSONObject)) {
				stEntity = new StringEntity(request.toString(), "UTF-8");
				stEntity.setContentType("application/json");
				httpEntity = stEntity;
			}
			String response = getResp(url, httpEntity, NetworkUtil.OpType.POST, authkey);
			
			LOG.INFO(DelosManager.class, "Delos decom status api response: " + response);
			JSONObject result = null;
			if (!StringUtils.isBlank(response)) {
				result = JSONObject.fromObject(response);
			}
			if (result != null) {
				if (result.containsKey("success")) {
					ent.set("success", String.valueOf(result.getBoolean("success")));
				}
				if (result.containsKey("message")) {
					ent.set("message", result.getString("message"));
				}
				String status = null;
				if (result.containsKey("decomStatus")) {
					status = result.getString("decomStatus");
					ent.set("decomStatus", status);
				}
				if (!StringUtils.equalsIgnoreCase(status, "completed")) {
					if (result.containsKey("details")) {
						List<String> inService = new ArrayList<String>();
						JSONArray details = result.getJSONArray("details");
						for(int i = 0; i < details.size() ; i++){
							JSONObject edetail = details.getJSONObject(i);
							String asset = edetail.getString("assetId");
							String astatus = edetail.getString("status");
							if (!StringUtils.equalsIgnoreCase(astatus, "decommissioned")) { //"in service"
								inService.add(asset);
							}						
						}
						if (inService.size() > 0) {
							ent.set("inServiceList", ". Assets still in service: " + inService.toString());
						}
					}
				}
				return ent;
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "Failed to submit the delos decom status api");
		}
		return ent;
	}
	
	public List<Entity> mafAudit() {
		String url = PaasContext.getProperty("delos.auth.url") + "audit";
		List<Entity> eassets = new ArrayList<Entity>();
		try {
			
			String response = getResp(url, null, NetworkUtil.OpType.GET, authkey);			
			LOG.INFO(DelosManager.class, "Delos audit api response: " + response);
			
			JSONObject result = null;
			if (!StringUtils.isBlank(response)) {
				result = JSONObject.fromObject(response);
			}
			if (result != null) {
				if (result.containsKey("success") && result.getBoolean("success")) {
					if (result.containsKey("details")) {
						JSONArray details = result.getJSONArray("details");
						for(int i = 0; i < details.size() ; i++){
							JSONObject edetail = details.getJSONObject(i);
							Entity easset = new Entity(Entity.DELOS_SERVICE, "mafaudit", "mafaudit");
							easset.set("asset", edetail.getString("assetId"));
							easset.set("status", edetail.getString("status"));						
							Long millis = edetail.getLong("timestamp");
							
							SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");					
							sdf.setTimeZone(TimeZone.getTimeZone("GMT-7"));
							Date date = new Date((Long)millis);
							String dt = sdf.format(date);
							
							easset.set("timestamp", dt);					
							eassets.add(easset);
						}
					}				
				}
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "Failed to fetch delos-maf audit result");
		}
		return eassets;
	}

}