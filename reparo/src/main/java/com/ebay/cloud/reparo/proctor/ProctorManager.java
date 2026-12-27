package com.ebay.cloud.reparo.proctor;

import java.net.URL;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.apache.commons.codec.binary.Base64;
import org.apache.commons.lang.StringUtils;
import org.apache.http.HttpEntity;
import org.apache.http.HttpResponse;
import org.apache.http.HttpStatus;
import org.apache.http.entity.StringEntity;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.bm.management.DefaultPerfromRequest;
import com.ebay.cloud.reparo.cache.CacheManager;
import com.ebay.cloud.reparo.cmscleanup.CMSCleanupDao;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.jobs.bmmaintenance.MafDao;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.util.NetworkUtil.NetworkResponse;
import com.ebay.cloud.reparo.util.NetworkUtil.OpType;
import com.ebay.kernel.initialization.BaseInitializable;
import com.ebay.kernel.initialization.Initializable;
import com.ebay.kernel.initialization.InitializationContext;

import net.sf.json.JSONArray;
import net.sf.json.JSONObject;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;

public class ProctorManager
{
	private static ProctorManager s_instance = null;
	private static Initializable s_initializable = null;
	public static final int OK = 200;
	public static final int INPROGRESS = 100;
	public static final int ERROR = 500;
	private static final int RETRIES = PaasContext.getIntProperty("proctor.retries", 3);
	public static int ZRETRIES = PaasContext.getIntProperty("zoom.retries", 3);
	private String cephuser = PaasContext.getProperty("ceph.auth.username");
	private String cephpass = PaasContext.getProperty("ceph.auth.password");
	private String cephkey = new String(Base64.encodeBase64((cephuser + ":" + cephpass).getBytes()));
	private String nudatauser = PaasContext.getProperty("nudata.auth.username");
	private String nudatapass = PaasContext.getProperty("nudata.auth.password");
	private String nudatakey = new String(Base64.encodeBase64((nudatauser + ":" + nudatapass).getBytes()));

	public static ProctorManager getInstance() {
		if (s_instance == null) {
			getInitializable();
		}
		if (s_instance == null) {
			LOG.FATAL(ProctorManager.class, Thread.currentThread().getStackTrace(),
					"Proctor manager is not initialized!");
		}
		return s_instance;
	}

	// Used with unit tests only!
	public static void setInstance(ProctorManager proctorManager) {
		s_instance = proctorManager;
	}

	public ProctorManager() {
		LOG.INFO(this, "ProctorManager initialized.");
	}
	
	public static synchronized Initializable getInitializable() {
		if (s_initializable == null) {
			s_initializable = new BaseInitializable() {
				protected void initialize(final InitializationContext context) {
					try {
						s_instance = new ProctorManager();
					} catch (Exception e) {
						LOG.ERROR(ProctorManager.class, "Exception msg: " + e.getMessage());
						throw new RuntimeException("Failure initializing Proctor Manager", e);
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


	
	public boolean checkHVHealth(PaasResponse r, final String host) {
		
		final String query = PaasContext.getProperty("proctor.rest.uri") + "cmd/exec.json?library=maint_tl&" +
			"task=reparo_patching&data=health-status&basedOn=host&target="+ host + "&type=Cronus&env=All";
		
		try {
			String response = getResponse(query);
			LOG.INFO(ProctorManager.class, "Proctor HV health check api response for host: " + host + " - "+response);
			//convert response to json format, process the response and retrieve json_output
			JSONObject result = null;
			if (!StringUtils.isBlank(response)) {
				LOG.DEBUG(ProctorManager.class, "Resp:" + response);
				result = JSONObject.fromObject(response);
			}
			if (result != null && result.containsKey("readableResponse")) {
				String actualResult = result.getString("readableResponse");
				if (actualResult.indexOf("json_output:") > 0) {
					String neededResult = actualResult.substring(actualResult.indexOf("json_output:")+13, actualResult.length()-2);
					JSONObject neededJson = JSONObject.fromObject(neededResult);
					if(neededJson.containsKey("health_status")) {
						if (StringUtils.equals("ok", neededJson.getString("health_status"))) {
							return true;	
						} else if (StringUtils.equals("failed", neededJson.getString("health_status"))) {
							r.getStatus().setMessage("Failure_msg returned by proctor api: "+ neededJson.getString("failure_msg"));
							return false;
						}
					}
				}
			}
			r.getStatus().setMessage("No response received from proctor health_check api.");
			return false;
		} catch (Exception e) {
			LOG.INFO(this, e, "Exception checking the HV health through proctor api.");
			r.getStatus().setMessage("Exception: " + e.getMessage());
			return false;
		}
	}
	
public boolean checkHostHealth(PaasResponse r, final String host) {
		
		final String query = PaasContext.getProperty("proctor.rest.uri") + "cmd/exec.json?library=maint_tl&" +
			"task=reparo_patching&data=health-status&basedOn=host&target="+ host + "&type=Cronus&env=All";
		
		try {
			String response = getResponse(query);
			LOG.INFO(ProctorManager.class, "Proctor host health check api response for host: " + host + " - "+response);
			//convert response to json format, process the response and retrieve json_output
			JSONObject result = null;
			if (!StringUtils.isBlank(response)) {
				LOG.DEBUG(ProctorManager.class, "Resp:" + response);
				result = JSONObject.fromObject(response);
			}
			if (result != null && result.containsKey("readableResponse")) {
				String actualResult = result.getString("readableResponse");
				if (actualResult.indexOf("json_output:") > 0) {
					String neededResult = actualResult.substring(actualResult.indexOf("json_output:")+13, actualResult.length()-2);
					JSONObject neededJson = JSONObject.fromObject(neededResult);
					if(neededJson.containsKey("health_status") && neededJson.containsKey("rebooted")) {
						if (StringUtils.equals("ok", neededJson.getString("health_status")) && 
								StringUtils.equals("true", neededJson.getString("rebooted"))) {
							return true;	
						} else if (StringUtils.equals("failed", neededJson.getString("health_status"))) {
							r.getStatus().setMessage("Failure_msg returned by proctor api: "+ neededJson.getString("failure_msg"));
							return false;
						}
					}
				}
			}
			r.getStatus().setMessage("No response received from proctor health_check api.");
			return false;
		} catch (Exception e) {
			LOG.INFO(this, e, "Exception checking the host health through proctor api.");
			r.getStatus().setMessage("Exception: " + e.getMessage());
			return false;
		}
	}
	
	
	public String HVPatch(PaasResponse r, final String host) {
		
		final String query = PaasContext.getProperty("proctor.rest.uri") + "cmd/exec.json?library=maint_tl&" +
			"task=reparo_patching&data=bg-upgrade&basedOn=host&target="+ host + "&type=Cronus&env=All";
		
		try {
			String response = getResponse(query);
			LOG.INFO(ProctorManager.class, "Proctor HV patching api response for host: " + host + " - "+response);
			JSONObject result = null;
			if (!StringUtils.isBlank(response)) {
				LOG.DEBUG(ProctorManager.class, "Resp:" + response);
				result = JSONObject.fromObject(response);
			}
			if (result != null && result.containsKey("readableResponse")) {
				String actualResult = result.getString("readableResponse");
				if (actualResult.indexOf("json_output:") > 0) {
					String neededResult = actualResult.substring(actualResult.indexOf("json_output:")+13, actualResult.length()-2);
					JSONObject neededJson = JSONObject.fromObject(neededResult);
					if(neededJson.containsKey("status")) {
						if (StringUtils.equals("success", neededJson.getString("status"))) {
							return neededJson.getString("job");	
						} else if (StringUtils.equals("failed", neededJson.getString("status"))) {
							r.getStatus().setMessage("Failure_msg returned by proctor api: "+ neededJson.getString("failure_msg"));
							return null;
						}
					}
				}
			}
			r.getStatus().setMessage("No response received from proctor patching api.");
			return null;
		} catch (Exception e) {
			LOG.INFO(this, e, "Exception starting HV patching through proctor api.");
			r.getStatus().setMessage("Exception: " + e.getMessage());
			return null;
		}
	}
	
	public boolean HVPatchStatus(PaasResponse r, final String host, String jobid) {
		
		final String query = PaasContext.getProperty("proctor.rest.uri") + "cmd/exec.json?library=maint_tl&" +
			"task=reparo_patching&data=job-status+" + jobid + "&basedOn=host&target="+ host + "&type=Cronus&env=All";
		
		try {
			String response = getResponse(query);
			LOG.INFO(ProctorManager.class, "Proctor HV patching status api response for host: " + host + " - "+response);
			JSONObject result = null;
			if (!StringUtils.isBlank(response)) {
				LOG.DEBUG(ProctorManager.class, "Resp:" + response);
				result = JSONObject.fromObject(response);
			}
			if (result != null && result.containsKey("readableResponse")) {
				String actualResult = result.getString("readableResponse");
				if (actualResult.indexOf("json_output:") > 0) {
					String neededResult = actualResult.substring(actualResult.indexOf("json_output:")+13, actualResult.length()-2);
					JSONObject neededJson = JSONObject.fromObject(neededResult);
					if(neededJson.containsKey("status")) {
						if (StringUtils.equals("success", neededJson.getString("status"))) {
							r.getStatus().setStatusCode(OK);
							return true;	
						} else if (StringUtils.equals("in_progress", neededJson.getString("status"))) {
							r.getStatus().setStatusCode(INPROGRESS);
							return true;
						} else if (StringUtils.equals("failed", neededJson.getString("status"))) {
							r.getStatus().setStatusCode(ERROR);
							r.getStatus().setMessage("Failure_msg returned by proctor api: " + neededJson.getString("failure_msg"));
							return false;
						}
					}
				}
			}
			r.getStatus().setMessage("No response received from proctor patching status api.");
			return false;
		} catch (Exception e) {
			LOG.INFO(this, e, "Exception checking Proctor HV patching status.");
			r.getStatus().setStatusCode(ERROR);
			r.getStatus().setMessage("Exception: " + e.getMessage());
			return false;
		}
	}
	
	public boolean HVReboot(PaasResponse r, final String host) {
		
		final String query = PaasContext.getProperty("proctor.rest.uri") + "cmd/exec.json?library=maint_tl&" +
			"task=linux_reboot&basedOn=host&target="+ host + "&type=Cronus&env=All";
		
		try {
			String response = getResponse(query);
			LOG.INFO(ProctorManager.class, "Proctor HV reboot api response for host: " + host + " - "+response);
			JSONObject result = null;
			if (!StringUtils.isBlank(response)) {
				LOG.DEBUG(ProctorManager.class, "Resp:" + response);
				result = JSONObject.fromObject(response);
			}
			if (result != null && result.containsKey("readableResponse")) {
				String actualResult = result.getString("readableResponse");
				if (actualResult.indexOf("json_output:") > 0) {
					String neededResult = actualResult.substring(actualResult.indexOf("json_output:")+13, actualResult.length()-2);
					JSONObject neededJson = JSONObject.fromObject(neededResult);
					if(neededJson.containsKey("status")) {
						if (StringUtils.equals("success", neededJson.getString("status"))) {
							return true;	
						} else {
							r.getStatus().setMessage("No response received from proctor reboot api.");
							return false;
						}
					}
				}
			}
			r.getStatus().setMessage("No response received from proctor reboot api.");
			return false;
		} catch (Exception e) {
			LOG.INFO(this, e, "Exception rebooting the HV through proctor api.");
			r.getStatus().setMessage("Exception: " + e.getMessage());
			return false;
		}
	}
	
	public boolean VMShutdown(PaasResponse r, final String host, String data) {
		
		final String query = PaasContext.getProperty("proctor.rest.uri") + "cmd/exec.json?library=maint_tl&" +
			"task=c3_vm_shutdown&data=" + data + "&basedOn=host&target="+ host + "&type=Cronus&env=All";
		
		try {
			String response = getResponse(query);
			LOG.INFO(ProctorManager.class, "Proctor VM shutdown api response for host: " + host + " - "+response);
			JSONObject result = null;
			if (!StringUtils.isBlank(response)) {
				LOG.DEBUG(ProctorManager.class, "Resp:" + response);
				result = JSONObject.fromObject(response);
			}
			if (result != null && result.containsKey("readableResponse")) {
				String actualResult = result.getString("readableResponse");
				if (actualResult.indexOf("json_output:") > 0) {
					String neededResult = actualResult.substring(actualResult.indexOf("json_output:")+13, actualResult.length()-2);
					JSONObject neededJson = JSONObject.fromObject(neededResult);
					if(neededJson.containsKey("status")) {
						if (StringUtils.equals("success", neededJson.getString("status"))) {
							return true;	
						} else {
							r.getStatus().setMessage("No response received from proctor VM shutdown api.");
							return false;
						}
					}
				}
			}
			r.getStatus().setMessage("No response received from proctor VM shutdown api.");
			return false;
		} catch (Exception e) {
			LOG.INFO(this, e, "Exception while performing VM shutdown through proctor api.");
			r.getStatus().setMessage("Exception: " + e.getMessage());
			return false;
		}
	}
	
	public boolean fixVM(PaasResponse r, final String host, String uuid, String vmType) {
		
		final String query = PaasContext.getProperty("proctor.rest.uri") + "cmd/exec.json?library=maint_tl&" +
			"task=c3_vm_guestmount&data="+vmType+"+"+ uuid +"&basedOn=host&target="+ host + "&type=Cronus&env=All";
		
		try {
			String response = getResponse(query);
			LOG.INFO(ProctorManager.class, "Proctor fix VM api response for host: " + host + " - "+response);
			JSONObject result = null;
			if (!StringUtils.isBlank(response)) {
				LOG.DEBUG(ProctorManager.class, "Resp:" + response);
				result = JSONObject.fromObject(response);
			}
			if (result != null && result.containsKey("readableResponse")) {
				String actualResult = result.getString("readableResponse");
				if (actualResult.indexOf("json_output:") > 0) {
					String neededResult = actualResult.substring(actualResult.indexOf("json_output:")+13, actualResult.length()-2);
					JSONObject neededJson = JSONObject.fromObject(neededResult);
					if(neededJson.containsKey("status")) {
						if (StringUtils.equals("success", neededJson.getString("status"))) {
							return true;	
						} else if (StringUtils.equals("failed", neededJson.getString("status"))){
							r.getStatus().setMessage("Failure_msg returned by proctor api: "+ neededJson.getString("failure_msg"));
							return false;
						}
					}
				}
			}
			r.getStatus().setMessage("No response received from proctor fix VM api.");
			return false;
		} catch (Exception e) {
			LOG.INFO(this, e, "Exception fixing the VM through proctor api.");
			r.getStatus().setMessage("Exception: " + e.getMessage());
			return false;
		}
	}
	
	public String getResponse(String query) {
		int counter = 0;
		boolean failed = false;
		String response = null;
		do {
			counter++;
			try {
				response = NetworkUtil.performProctor(query, null,
						NetworkUtil.OpType.GET, PaasContext.getProperty("proctor.auth.token"), null,null,null, 
						null, NetworkUtil.POST_TIMEOUT, false);
				LOG.INFO(ProctorManager.class, "Proctor api response in attempt: "+counter + " -" + response);
			} catch (Exception e) {
				LOG.INFO(this, e, e.getMessage());
			}
			failed = StringUtils.isBlank(response) || response.indexOf("json_output:")<0 ||
					response.indexOf("could not get valid URL")>0 || response.indexOf("permission")>0;
		} while (counter<RETRIES && failed);
		return response;
	}
	
	public boolean checkDbClusterHealth(PaasResponse r, String type, String cluster, String vpc) {
		
		String query = PaasContext.getProperty("db.cluster.health.uri") + type + "&cluster_name=" + cluster;
		if (StringUtils.equalsIgnoreCase(type, "mysql") && StringUtils.equalsIgnoreCase(vpc, "tcp")) {
			query = PaasContext.getProperty("db.tcp.cluster.health.uri") + type + "&cluster_name=" + cluster;
		}
		
		try {
			String response = getResp(query, null, NetworkUtil.OpType.GET);
			LOG.INFO(ProctorManager.class, "DB cluster health check api response for cluster: " + cluster + " - "+response);
			JSONObject result = null;
			if (!StringUtils.isBlank(response)) {
				result = JSONObject.fromObject(response);
			}
			if (result != null && result.containsKey("healthy")) {
				if (result.getBoolean("healthy")) {
					return true;	
				} else {
					r.getStatus().setMessage("DB cluster health check api returned " + type + " cluster: " + cluster + " is not healthy");
					return false;
				}
			}
			r.getStatus().setMessage("No response received from DB cluster health check api for " + type + " cluster: " + cluster);
			return false;
		} catch (Exception e) {
			LOG.INFO(this, e, "Exception checking DB cluster health.");
			r.getStatus().setMessage("Exception checking DB cluster [" + cluster + "] health: " + e.getMessage());
			return false;
		}
	}
	
	public HashMap<String, String> getNosqlTessPodClusterMapping(String type) {
		
		HashMap<String, String> podClusterMap = new HashMap<String, String>();
		final String query = PaasContext.getProperty("db.hosts.uri") + type;
		
		try {
			String response = getResp(query, null, NetworkUtil.OpType.GET);
			JSONArray result = null;
			if (!StringUtils.isBlank(response)) {
				result = JSONArray.fromObject(response);
				LOG.INFO(ProctorManager.class, "Number of DB hosts of type: " + type + " - " + result.size());
				for(int i = 0; i < result.size() ; i++){
					JSONObject enode = result.getJSONObject(i);
					if (StringUtils.equalsIgnoreCase(type, "mongo")) {
						String host = enode.getString("host");
						String cluster = enode.getString("replica_set_name");
						podClusterMap.put(host, cluster);
					} else {
						String host = enode.getString("host_name");
						String cluster = enode.getString("cluster_name");
						podClusterMap.put(host, cluster);
					}
				}
			}
		} catch (Exception e) {
			LOG.INFO(this, e, "Exception fetching DB hosts of tyype: " + type);
		}
		return podClusterMap;
	}
	
	public boolean checkDbTessClusterHealth(String type, String cluster) {
		
		final String query = PaasContext.getProperty("db.tess.cluster.health.uri") + type + "&cluster_name=" + cluster;
		
		try {
			String response = getResp(query, null, NetworkUtil.OpType.GET);
			LOG.INFO(ProctorManager.class, "DB on Tess cluster health check api response for cluster: " + cluster + " - "+response);
			JSONObject result = null;
			if (!StringUtils.isBlank(response)) {
				result = JSONObject.fromObject(response);
			}
			if (result != null && result.containsKey("healthy")) {
				if (result.getBoolean("healthy")) {
					return true;	
				}
			}
		} catch (Exception e) {
			LOG.INFO(this, e, "Exception checking DB cluster health.");
		}
		return false;
	}
	
	public String getLatestEbossRelease(String os) {
		
		final String query = PaasContext.getProperty("eboss.version.uri") + os + "/main/raw/latest/eboss-release";
		String version = null;
		
		try {
			String response = getResp(query, null, NetworkUtil.OpType.GET);
			/*
			 EBOSS_RELEASE=eboss-2022m03
			 EBOSS_DATE=2022-03-01
			 
			 */
			LOG.INFO(ProctorManager.class, "Installsvc eboss api response for OS: " + os + " - "+response);
			
			response = response.replaceAll("\n", ",");
			version = response.substring(response.indexOf("=")+1, response.indexOf(","));
			
		} catch (Exception e) {
			LOG.INFO(this, e, "Exception checking latest eboss version for OS: " + os);
		}
		return version;
	}
	
	public String tessHealthMonitor(String scheme, String host, String path, String key) {
		
		final String query = scheme + "://" + host+ path;	
		try {
			String response = getResp(query, null, NetworkUtil.OpType.GET);
			LOG.INFO(ProctorManager.class, "Tess health monitor real time check response for: " + query + " - "+response);
			JSONObject result = null;
			if (!StringUtils.isBlank(response)) {
				result = JSONObject.fromObject(response);
			}
			if (result != null && result.containsKey(key)) {
				return result.getString(key);
			}
		} catch (Exception e) {
			LOG.INFO(this, e, "Exception checking tess health for component: " + query);
		}
		return null;
	}
	
	public boolean checkPaasAppHealth(PaasResponse r, String app, List<String> vms) {
		
		final String query = PaasContext.getProperty("paas.app.health.uri") + app;

		try {
			JSONObject request = new JSONObject();
			request.put("hosts", vms);
			StringEntity stEntity;
			HttpEntity httpEntity = null;
			if (request != null && (request instanceof JSONObject)) {
				stEntity = new StringEntity(request.toString(), "UTF-8");
				stEntity.setContentType("application/json");
				httpEntity = stEntity;
			}
			String response = getResp(query, httpEntity, NetworkUtil.OpType.POST);
			LOG.INFO(ProctorManager.class, "PaaS app health check response for app: " + app + " - "+response);
			JSONObject result = null;
			if (!StringUtils.isBlank(response)) {
				result = JSONObject.fromObject(response);
			}
			if (result != null && result.containsKey("healthy")) {
				String actualResult = result.getString("healthy");
				if (StringUtils.equals("true", actualResult)) {
					return true;	
				} else {
					r.getStatus().setMessage("PaaS app health check api returned app: " + app + " is not healthy");
					return false;
				}
			}
			r.getStatus().setMessage("No response received from PaaS app health check api.");
			return false;
		} catch (Exception e) {
			LOG.INFO(this, e, "Exception checking PaaS app health.");
			r.getStatus().setMessage("Exception: " + e.getMessage());
			return false;
		}
	}
	
	public String getResp(String query, HttpEntity httpEntity, OpType op) {
		int counter = 0;
		boolean failed = false;
		String response = null;
		do {
			counter++;
			try {
				response = NetworkUtil.perform(query, httpEntity, op, null, null,null,null, 
						null, NetworkUtil.POST_TIMEOUT, false);
				LOG.INFO(ProctorManager.class, "Api response in attempt: "+counter + " -" + response);
			} catch (Exception e) {
				LOG.INFO(this, e, e.getMessage());
			}
			failed = StringUtils.isBlank(response);
		} while (counter<RETRIES && failed);
		return response;
	}
	
	public Entity checkPaasAppHealthMaf(String app, List<String> vms) {
		int totalNormal = 0;
		int nodesToStop = 0;
		Entity res = new Entity(Entity.CMS_SERVICE, "app", app);
		Entity eapp = StateServer.getInstance().getAppData(app);
		if (eapp == null) {
			res.set("status", "unknown");
			res.set("healthyPercent", "0%");
			LOG.INFO(ProctorManager.class, "PaaS app health check returned app: " + app + " health is unknown.");
			return res;
		}
		int tier = Integer.parseInt(eapp.get("tier"));
		String env = eapp.get("env");
		String status = "unhealthy";
		String healthyPercent = "100%";
		
		if (!StringUtils.equalsIgnoreCase(env, "production")) {
			LOG.INFO(ProctorManager.class, "PaaS app health check returned app: " + app + " is not in production, considering it as healthy.");
			status = "healthy";
			res.set("status", status);
			res.set("healthyPercent", healthyPercent);
			return res;
		}
		
		HashMap<String, String> adminStatusMap = new HashMap<String, String>();
		EntityResult result = StateServer.getInstance().getAppInstances(app);
		if (result != null) {
			int totalNodes = result.getResult().size();
			for (Entity instance : result.getResult()) {
				adminStatusMap.put(instance.get("label"), instance.get("adminstatus"));
				if (StringUtils.equals(instance.get("adminstatus"), "NORMAL")) {
					totalNormal++;
				}
			}
			
			for (String vm : vms) {
				if(StringUtils.equals(adminStatusMap.get(vm), "NORMAL")) {
					nodesToStop++;
				}
			}

			int newDownPercent = 0;
			//int total = totalNodes;
			//totalNodes = totalNormal;
			int newDownNodes = totalNodes - (totalNormal - nodesToStop);
			if ( totalNodes > 0 ) {
				newDownPercent = Math.round((((float)newDownNodes) / (float)totalNodes) * 100);
				healthyPercent = (100 - newDownPercent) + "%";
			}
			
			LOG.INFO(ProctorManager.class, "App: " + app + ", tier: " + tier + ", totalNodes: " + totalNodes
					+ ", totalNormal: " + totalNormal + ", nodesToStop: " + nodesToStop + ", newDownNodes: " + newDownNodes + ", newDownPercent: " + newDownPercent);
			
			if (nodesToStop == 0) {
				status = "healthy";
			} else if (totalNodes >= 21 && newDownPercent <= 15) {
				status = "healthy";
			} else if (tier >= 4) {
				if (totalNodes <= 3 && newDownNodes <= 1) {
					status = "healthy";
				} else if (totalNodes >= 4 && totalNodes <= 8 && newDownNodes <= 2) {
					status = "healthy";
				} else if (totalNodes >= 9 && totalNodes <= 20 && newDownNodes <= 3) {
					status = "healthy";
				}
			} else if (tier == 3) {
				if (totalNodes >= 2 && totalNodes <= 6 && newDownNodes <= 1) {
					status = "healthy";
				} else if (totalNodes >= 7 && totalNodes <= 11 && newDownNodes <= 2) {
					status = "healthy";
				} else if (totalNodes >= 12 && totalNodes <= 20 && newDownNodes <= 3) {
					status = "healthy";
				}
			} else if (tier <= 2) {
				if (totalNodes >= 3 && totalNodes <= 6 && newDownNodes <= 1) {
					status = "healthy";
				} else if (totalNodes >= 7 && totalNodes <= 14 && newDownNodes <= 2) {
					status = "healthy";
				} else if (totalNodes >= 15 && totalNodes <= 20 && newDownNodes <= 3) {
					status = "healthy";
				}
			}
		} else {
			status = "healthy";
		}
		if (StringUtils.equalsIgnoreCase(status, "unhealthy")) {
			LOG.INFO(ProctorManager.class, "PaaS app health check returned app: " + app + " is not healthy");
		}
		
		res.set("status", status);
		res.set("healthyPercent", healthyPercent);
		return res;
	}
	
	public boolean checkPaasAppHealth(String app, List<String> vms) {
		int totalNormal = 0;
		int nodesToStop = 0;
		Entity eapp = StateServer.getInstance().getAppData(app);
		int tier = Integer.parseInt(eapp.get("tier"));
		String env = eapp.get("env");
		
		if (!StringUtils.equalsIgnoreCase(env, "production")) {
			LOG.INFO(ProctorManager.class, "PaaS app health check returned app: " + app + " is not in production");
			return true;
		}
		
		HashMap<String, String> adminStatusMap = new HashMap<String, String>();
		EntityResult result = StateServer.getInstance().getAppInstances(app);
		if (result != null) {
			int totalNodes = result.getResult().size();
			for (Entity instance : result.getResult()) {
				adminStatusMap.put(instance.get("label"), instance.get("adminstatus"));
				if (StringUtils.equals(instance.get("adminstatus"), "NORMAL")) {
					totalNormal++;
				}
			}
			
			for (String vm : vms) {
				if(StringUtils.equals(adminStatusMap.get(vm), "NORMAL")) {
					nodesToStop++;
				}
			}

			int newDownPercent = 0;
			//int total = totalNodes;
			//totalNodes = totalNormal;
			int newDownNodes = totalNodes - (totalNormal - nodesToStop);
			if ( totalNodes > 0 ) {
				newDownPercent = Math.round((((float)newDownNodes) / (float)totalNodes) * 100);
			}
			
			LOG.INFO(ProctorManager.class, "App: " + app + ", tier: " + tier + ", totalNodes: " + totalNodes
					+ ", totalNormal: " + totalNormal + ", nodesToStop: " + nodesToStop + ", newDownNodes: " + newDownNodes + ", newDownPercent: " + newDownPercent);
			
			if (nodesToStop == 0) {
				return true;
			} else if (totalNodes >= 21 && newDownPercent <= 15) {
				return true;
			} else if (tier >= 4) {
				if (totalNodes <= 3 && newDownNodes <= 1) {
					return true;
				} else if (totalNodes >= 4 && totalNodes <= 8 && newDownNodes <= 2) {
					return true;
				} else if (totalNodes >= 9 && totalNodes <= 20 && newDownNodes <= 3) {
					return true;
				}
			} else if (tier == 3) {
				if (totalNodes >= 2 && totalNodes <= 6 && newDownNodes <= 1) {
					return true;
				} else if (totalNodes >= 7 && totalNodes <= 11 && newDownNodes <= 2) {
					return true;
				} else if (totalNodes >= 12 && totalNodes <= 20 && newDownNodes <= 3) {
					return true;
				}
			} else if (tier <= 2) {
				if (totalNodes >= 3 && totalNodes <= 6 && newDownNodes <= 1) {
					return true;
				} else if (totalNodes >= 7 && totalNodes <= 14 && newDownNodes <= 2) {
					return true;
				} else if (totalNodes >= 15 && totalNodes <= 20 && newDownNodes <= 3) {
					return true;
				}
			}
		} else {
			return true;
		}
		LOG.INFO(ProctorManager.class, "PaaS app health check returned app: " + app + " is not healthy");
		return false;
	}
	
	public Entity checkPaasAppHealthNew(String app, List<String> vms) {
		int totalNodes = 0;
		int totalNormal = 0;
		int nodesToStop = 0;
		Entity eapp = StateServer.getInstance().getAppData(app);
		int tier = Integer.parseInt(eapp.get("tier"));
		String env = eapp.get("env");
		String status = "unhealthy";
		String healthyPercent = "100%";
		Entity res = new Entity(Entity.CMS_SERVICE, "app", app);
		
		if (!StringUtils.equalsIgnoreCase(env, "production")) {
			LOG.INFO(ProctorManager.class, "PaaS app health check returned app: " + app + " is not in production, considering it as healthy.");
			status = "healthy";
			res.set("status", status);
			res.set("healthyPercent", healthyPercent);
			return res;
		}
		
		HashMap<String, String> adminStatusMap = new HashMap<String, String>();
		HashMap<String, String> assetStatusMap = new HashMap<String, String>();
		HashMap<String, String> lbStatusMap = new HashMap<String, String>();
		HashMap<String, Boolean> finalLbStatusMap = new HashMap<String, Boolean>();
		
		EntityResult result = StateServer.getInstance().getAppInstancesNew(app);
		lbStatusMap = StateServer.getInstance().getInstancesLbStatus(app);
		
		if (result != null) {
			for (Entity instance : result.getResult()) {
				String fqdn = instance.get("label");
				String si = instance.get("_oid");
				String adminstatus = instance.get("adminStatus");
				String assetstatus = instance.get("assetStatus");
				boolean isLbUp = true;
				adminStatusMap.put(fqdn, adminstatus);
				assetStatusMap.put(fqdn, assetstatus);
				if (lbStatusMap.containsKey(si) && !StringUtils.equalsIgnoreCase(lbStatusMap.get(si), "up")) {
					isLbUp = false;
				}
				finalLbStatusMap.put(fqdn, isLbUp);
				//flexcheck or sunset/decom should not be counted in total
				if (!StringUtils.equalsIgnoreCase(adminstatus, "FLEXCHECK")) {
					totalNodes++;
				}
				if (StringUtils.equalsIgnoreCase(adminstatus, "NORMAL") && isLbUp && 
						(StringUtils.equalsIgnoreCase(assetstatus, "live") || StringUtils.equalsIgnoreCase(assetstatus, "prep"))) {
					totalNormal++;
				}
			}
			
			LOG.INFO(ProctorManager.class, "App: " + app + ", adminStatusMap: " + adminStatusMap + 
					", assetStatusMap: " + assetStatusMap + ", finalLbStatusMap: " + finalLbStatusMap);
			
			for (String vm : vms) {
				if(StringUtils.equals(adminStatusMap.get(vm), "NORMAL") && finalLbStatusMap.get(vm) && 
						(StringUtils.equalsIgnoreCase(assetStatusMap.get(vm), "live") || StringUtils.equalsIgnoreCase(assetStatusMap.get(vm), "prep"))) {
					nodesToStop++;
				}
			}

			int newDownPercent = 0;
			//int total = totalNodes;
			//totalNodes = totalNormal;
			int newDownNodes = totalNodes - (totalNormal - nodesToStop);
			if ( totalNodes > 0 ) {
				newDownPercent = Math.round((((float)newDownNodes) / (float)totalNodes) * 100);
				healthyPercent = (100 - newDownPercent) + "%";
			}
			
			LOG.INFO(ProctorManager.class, "App: " + app + ", tier: " + tier + ", totalNodes: " + totalNodes
					+ ", totalHealthy: " + totalNormal + ", nodesToStop: " + nodesToStop + ", newDownNodes: " + newDownNodes + ", newDownPercent: " + newDownPercent);
			
			if (nodesToStop == 0) {
				status = "healthy";
			} else if (totalNodes >= 21 && newDownPercent <= 15) {
				status = "healthy";
			} else if (tier >= 4) {
				if (totalNodes <= 3 && newDownNodes <= 1) {
					status = "healthy";
				} else if (totalNodes >= 4 && totalNodes <= 8 && newDownNodes <= 2) {
					status = "healthy";
				} else if (totalNodes >= 9 && totalNodes <= 20 && newDownNodes <= 3) {
					status = "healthy";
				}
			} else if (tier == 3) {
				if (totalNodes >= 2 && totalNodes <= 6 && newDownNodes <= 1) {
					status = "healthy";
				} else if (totalNodes >= 7 && totalNodes <= 11 && newDownNodes <= 2) {
					status = "healthy";
				} else if (totalNodes >= 12 && totalNodes <= 20 && newDownNodes <= 3) {
					status = "healthy";
				}
			} else if (tier <= 2) {
				if (totalNodes >= 3 && totalNodes <= 6 && newDownNodes <= 1) {
					status = "healthy";
				} else if (totalNodes >= 7 && totalNodes <= 14 && newDownNodes <= 2) {
					status = "healthy";
				} else if (totalNodes >= 15 && totalNodes <= 20 && newDownNodes <= 3) {
					status = "healthy";
				}
			}
			
			res.set("status", status);
			res.set("healthyPercent", healthyPercent);
			res.set("tier", String.valueOf(tier));
			res.set("newDownPercent", newDownPercent + "%");
			res.set("newDownNodes", String.valueOf(newDownNodes));
			res.set("totalNodes", String.valueOf(totalNodes));
			
		} else {
			status = "healthy";
			res.set("status", status);
			res.set("healthyPercent", healthyPercent);
		}
		
		if (StringUtils.equalsIgnoreCase(status, "unhealthy")) {
			LOG.INFO(ProctorManager.class, "PaaS app health check returned app: " + app + " is not healthy");
		}
			
		return res;
	}
	
	public boolean checkPaasVmValiateInternals(String fqdn) {

		final String query = "http://" + fqdn + ":8083/admin/v3console/ViewConfigCategoryXml?id=ebay.kernel.ServeTraffic&forceXml=true";
		try {
			NetworkResponse response = NetworkUtil.call(new URL(query), null, NetworkUtil.OpType.GET, null, null, null,
					null, null, NetworkUtil.PROXY_TIMEOUT);
			int scode = response.getStatusCode();
			LOG.INFO(ProctorManager.class, "Validate Internals response code for VM: " + fqdn + " - " + scode);

			if (scode == HttpStatus.SC_OK) {
				return true;
			}
		} catch (Exception e) {
			LOG.INFO(this, e, "Exception checking paas vm validate internals: " + fqdn);
		}
		return false;
	}
	
	public boolean setPaasVmTraffic(String fqdn, String status) {

		final String query = "http://" + fqdn + ":8083/admin/v3console/UpdateConfigCategory?id=ebay.kernel.ServeTraffic&Value=Traffic" + status;
		try {
			NetworkResponse response = NetworkUtil.call(new URL(query), null, NetworkUtil.OpType.GET, null, null, null,
					null, null, NetworkUtil.PROXY_TIMEOUT);
			int scode = response.getStatusCode();
			LOG.INFO(ProctorManager.class, (StringUtils.equalsIgnoreCase(status, "Disabled") ? "Disable" : "Enable") + " traffic response code for VM: " + fqdn + " - " + scode);

			if (scode == HttpStatus.SC_OK) {
				return true;
			}
		} catch (Exception e) {
			LOG.INFO(this, e, "Exception " + (StringUtils.equalsIgnoreCase(status, "Disabled") ? "disabling" : "enabling") + " traffic for VM: " + fqdn);
		}
		return false;
	}
	
	public Entity checkProntoVmStatus(PaasResponse r, String nugget, String ip) {
		
		final String query = PaasContext.getProperty("pronto.maintenance.uri") + nugget + "/" + ip;
		
		try {
			String response = getResp(query, null, NetworkUtil.OpType.GET);
			LOG.INFO(ProctorManager.class, "Pronto maintenance api response for nugget: " + nugget + ", ip: "+ ip + " - " + response);
			JSONObject result = null;
			if (!StringUtils.isBlank(response)) {
				result = JSONObject.fromObject(response);
			}
			Entity res = null;
			if (result != null && result.containsKey("is_managed") && result.containsKey("maintenance_ready") && result.containsKey("in_evacuation")) {
				res = new Entity(Entity.PRONTO_SERVICE, "vm", ip);
				res.set("isPronto", result.getString("is_managed"));
				res.set("isReady", result.getString("maintenance_ready"));
				res.set("inProgress", result.getString("in_evacuation"));
			}
			r.getStatus().setMessage("No response received from pronto api.");
			return res;
		} catch (Exception e) {
			LOG.INFO(this, e, "Exception checking pronto vm status.");
			r.getStatus().setMessage("Exception checking pronto VM status: " + e.getMessage());
			return null;
		}
	}
	
	public String checkProntoClusterHealth(PaasResponse r, String fqdn) {
		
		final String query = "http://" + fqdn + ":9200/_cluster/health";
		
		try {
			String response = getResp(query, null, NetworkUtil.OpType.GET);
			LOG.INFO(ProctorManager.class, "Pronto cluster health api response for VM: " + fqdn + " - " + response);
			JSONObject result = null;
			if (!StringUtils.isBlank(response)) {
				result = JSONObject.fromObject(response);
			}
			String status = null;
			if (result != null && result.containsKey("status")) {
				status = result.getString("status");
			}
			r.getStatus().setMessage("No response received from pronto cluster health api for " + fqdn);
			return status;
		} catch (Exception e) {
			LOG.INFO(this, e, "Exception checking pronto vm cluster health for " + fqdn);
			r.getStatus().setMessage("Exception checking pronto VM cluster health: " + e.getMessage());
			return null;
		}
	}
	
	//-----------Zstore/NuObject Health Check API-----------
	public String checkZstoreHealth(String[] fqdns) {

		//String bearerToken = getZstoreAuthToken();
		String url = PaasContext.getProperty("zstore.auth.url") + "/ok-to-stop/check";
		try {
			/* Request:
				{
					"hosts": ["zstore-prod-slc-k2r8m.stratus.slc.ebay.com", 
	                          "zstore-prod-slc-vbfz9.stratus.slc.ebay.com", 
	                          "zstore-prod-lvs-8tpbz.stratus.lvs.ebay.com"
	                         ]
				}		
				Response:
				{
	  				"check-result": "failure",
	  				"error-msg": "rsID:3605271 get replica info failed"
				}
				OR
				{
	  				"check-result": "pass",
	  				"error-msg": ""
				}
			 */
			JSONObject request = new JSONObject();
			request.put("hosts", fqdns);
			LOG.INFO(this, "Zstore health check API input: " + request.toString());

			StringEntity stEntity;
			HttpEntity httpEntity = null;
			if (request != null && (request instanceof JSONObject)) {
				stEntity = new StringEntity(request.toString(), "UTF-8");
				stEntity.setContentType("application/json");
				httpEntity = stEntity;
			}
			NetworkResponse res = NetworkUtil.performZoom(url, httpEntity,
					NetworkUtil.OpType.POST, null, NetworkUtil.POST_TIMEOUT, false);
			LOG.INFO(this, "Zstore health check API result: " + res.getStatusCode() + ", " + res.getBody());

			int status = res.getStatusCode();
			String body = res.getBody();

			if (status == HttpStatus.SC_OK) {
				return body;
			}
		} catch (Exception e) {
			LOG.INFO(this, e, "Exception submitting Zstore health check API");
		}
		return null;
	}
	
	public Entity callZoomOutOfTraffic(String endpoint, String fqdn, String cr, String jobowner) {
		
		String url = endpoint + "/api/v1/rem/HostServiceJobs";
		Entity ze = new Entity(Entity.ZSTORE_SERVICE, "hostout", fqdn);
		try {
			/*{"apiVersion":"v1",
				  "kind":"HostServicingJob",
				   "data":{"hostname":"${hostname}",
				               "description":"${ticketnumber}",
				                "email":"${email}"
				    }
			}*/
			JSONObject request = new JSONObject();
			request.put("apiVersion", "v1");
			request.put("kind", "HostServicingJob");
			JSONObject data = new JSONObject();
			data.put("hostname", fqdn);
			data.put("description", cr);
			data.put("email", "DL-eBay-Platform-zStoreDev@ebay.com" + "," + jobowner);
			request.put("data", data);
			
			StringEntity stEntity;
			HttpEntity httpEntity = null;
			if (request != null && (request instanceof JSONObject)) {
				stEntity = new StringEntity(request.toString(), "UTF-8");
				stEntity.setContentType("application/json");
				httpEntity = stEntity;
			}
			NetworkResponse res = NetworkUtil.performZoom(url, httpEntity,
					NetworkUtil.OpType.POST, PaasContext.getProperty("zoom.api.key"), NetworkUtil.POST_TIMEOUT, false);
			LOG.INFO(this, "Zoom host out result: " + res.getStatusCode() + ", " + res.getBody());
			
			int status = res.getStatusCode();
			String body = res.getBody();
			
			if (status == HttpStatus.SC_CREATED) {
				JSONObject result = null;
				if (!StringUtils.isBlank(body)) {
					result = JSONObject.fromObject(body);
				}
				if (result != null && result.containsKey("data") && result.getJSONObject("data").containsKey("id")) {
					String jobid = result.getJSONObject("data").getString("id");
					ze.set("zjobid", jobid);
				}
			} else {
				String error = "Status code: " + status + ", Response: " + body;
				ze.set("errormsg", error);
			}
		} catch (Exception e) {
			LOG.INFO(this, e, "Exception notifying Zoom for: " + fqdn);
		}
		return ze;
	}
	
	public Entity callZoomBackInTraffic(String endpoint, String fqdn, String cr, String jobowner) {
		
		String url = endpoint + "/api/v1/rem/HostServiceJobs";
		Entity ze = new Entity(Entity.ZSTORE_SERVICE, "hostin", fqdn);
		try {
			/*{
				"apiVersion": "v1",
				"kind": "WorkDoneNotification",
				"data": {
					"hostname": "lvt08c-5fal.lvs02.dev.ebayc3.com",
			                "description": "MAF-test-completed",
			                "email": "DL-eBay-Platform-zStoreDev@ebay.com"
				}
			}*/
			JSONObject request = new JSONObject();
			request.put("apiVersion", "v1");
			request.put("kind", "WorkDoneNotification");
			JSONObject data = new JSONObject();
			data.put("hostname", fqdn);
			data.put("description", cr);
			data.put("email", "DL-eBay-Platform-zStoreDev@ebay.com" + "," + jobowner);
			request.put("data", data);
			
			StringEntity stEntity;
			HttpEntity httpEntity = null;
			if (request != null && (request instanceof JSONObject)) {
				stEntity = new StringEntity(request.toString(), "UTF-8");
				stEntity.setContentType("application/json");
				httpEntity = stEntity;
			}
			NetworkResponse res = NetworkUtil.performZoom(url, httpEntity,
					NetworkUtil.OpType.POST, PaasContext.getProperty("zoom.api.key"), NetworkUtil.POST_TIMEOUT, false);
			LOG.INFO(this, "Zoom host in result: " + res.getStatusCode() + ", " + res.getBody());
			
			int status = res.getStatusCode();
			String body = res.getBody();
			
			if (status == HttpStatus.SC_CREATED) {
				JSONObject result = null;
				if (!StringUtils.isBlank(body)) {
					result = JSONObject.fromObject(body);
				}
				if (result != null && result.containsKey("data")) {
					String jobid = result.getString("data");
					ze.set("zjobid", jobid);
				}
			} else {
				String error = "Status code: " + status + ", Response: " + body;
				ze.set("errormsg", error);
			}
		} catch (Exception e) {
			LOG.INFO(this, e, "Exception notifying Zoom for: " + fqdn);
		}
		return ze;
	}
	
	public String getZoomJobStatus(String endpoint, String jobid) {
		
		String url = endpoint + "/api/v1/rem/HostServiceJobs/" + jobid + "/status";
		try {
			NetworkResponse res = NetworkUtil.performZoom(url, null,
					NetworkUtil.OpType.GET, PaasContext.getProperty("zoom.api.key"), NetworkUtil.POST_TIMEOUT, false);
			LOG.INFO(this, "Zoom job status: " + res.getStatusCode() + ", " + res.getBody());
			
			int status = res.getStatusCode();
			String body = res.getBody();
			
			if (status == HttpStatus.SC_OK) {
				JSONObject result = null;
				if (!StringUtils.isBlank(body)) {
					result = JSONObject.fromObject(body);
				}
				if (result != null && result.containsKey("data") && result.getJSONObject("data").containsKey("status")) {
					return result.getJSONObject("data").getString("status");
				}
			}
		} catch (Exception e) {
			LOG.INFO(this, e, "Exception checking Zoom job: " + jobid);
		}
		return null;
	}
	
	public boolean postAlertaMsg(String fqdn, String msg) {
		
		final String query = PaasContext.getProperty("db.alerta.notify");
		try {
			JSONObject request = new JSONObject();
			request.put("resource", "Reparo");
			request.put("event", "Patch and reboot");
			request.put("group", "DL-eBay-c3-cre-paf");
			request.put("severity", "high");
			request.put("environment", "Reparo Production");
			request.put("service", fqdn);
			request.put("text", msg);
			request.put("value", "");
			StringEntity stEntity;
			HttpEntity httpEntity = null;
			if (request != null && (request instanceof JSONObject)) {
				stEntity = new StringEntity(request.toString(), "UTF-8");
				stEntity.setContentType("application/json");
				httpEntity = stEntity;
			}
			String response = getResp(query, httpEntity, NetworkUtil.OpType.POST);
			LOG.INFO(this, "Posted Alerta message to notify SEC for: " + fqdn + " - " + response);
			JSONObject result = null;
			if (!StringUtils.isBlank(response)) {
				result = JSONObject.fromObject(response);
			}
			if (result != null && result.containsKey("status") && StringUtils.equals(result.getString("status"), "received")) {
				return true;
			}
		} catch (Exception e) {
			LOG.INFO(this, e, "Exception posting Alerta msg to notify SEC for: " + fqdn);
		}
		return false;
	}
	
	public Map<String, Object> genericHealthCheck(String url) {
		Map<String, Object> respMap = new HashMap<String, Object>();
		try {
			String response = getResp(url, null, NetworkUtil.OpType.GET);
			//----comment the log stmt after spades health check is ready as the response is huge
			LOG.INFO(ProctorManager.class, "GenericHealthCheck response: " + response);
			if (!StringUtils.isBlank(response)) {
				String str = response.trim();
				if (str.startsWith("[") && str.endsWith("]")) {
					str = str.substring(1, str.length()-1);
				}
				iterateJson(JSONObject.fromObject(str), respMap);
				//----leaving this code here in case we want to switch to jackson parser in the near future
				/*final ObjectMapper mapper = new ObjectMapper();
				mapper.configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
				//respMap = mapper.readValue(response, new TypeReference<Map<String, Object>>(){});
				List<Map<String, Object>> myList = mapper.readValue(response , new TypeReference<List<Map<String, Object>>>(){});
				for (Map<String, Object> m : myList) {
					respMap.putAll(m);
				}*/
			}
		} catch (Exception e) {
			LOG.INFO(this, e, "Exception performing generic health check.");
		}
		LOG.INFO(ProctorManager.class, "JSON parsed into hashmap: " + respMap);
		return respMap;
	}
	
	private void iterateJson(JSONObject obj, Map<String, Object> map) {
		for(Object key : obj.keySet()){
			if(obj.get(key.toString()) instanceof JSONObject) {
				iterateJson(obj.getJSONObject(key.toString()), map);
			} else if(obj.get(key.toString()) instanceof JSONArray) {
				JSONArray aj = (JSONArray) obj.get(key.toString());
				for (int i=0; i < aj.size(); i++) {
					iterateJson(aj.getJSONObject(i), map);
				}
			} else {
				map.put(key.toString(), obj.get(key.toString()));
			}
		}
	}
	
	//-----------CEPH APIs-----------
	
	//get Ceph auth token and expiry
	public String getCephAuthToken() {
		String token = null;
		int expiry = 0;
		String url = PaasContext.getProperty("ceph.auth.url") + "api/v1/auth";
		try {
			token = (String) CacheManager.getInstance().get("ceph.bearer.token");
			
			if (StringUtils.isBlank(token)) {
				
				NetworkResponse res = NetworkUtil.call(new URL(url), null, NetworkUtil.OpType.POST, cephkey, null, null,
						null, null, NetworkUtil.PROXY_TIMEOUT);				
				LOG.INFO(this, "Ceph auth response: " + res.getStatusCode() + ", " + res.getBody());
				
				int status = res.getStatusCode();
				String body = res.getBody();
				
				if (status == HttpStatus.SC_OK) {
					JSONObject result = null;
					if (!StringUtils.isBlank(body)) {
						result = JSONObject.fromObject(body);
					}
					if (result != null && result.containsKey("data") && result.getJSONObject("data").containsKey("accessToken")) {
						JSONObject data = result.getJSONObject("data");
						token = data.getString("accessToken");
						expiry = data.getInt("expiresIn") - 3600;
						CacheManager.getInstance().set("ceph.bearer.token", token, expiry);
					}
				}
			}
		} catch (Exception e) {
			LOG.INFO(this, e, "Exception generating Ceph auth token");
		}
		return token;
	}
	
	//Ceph shutdown/bringup post call - should return 202
	public String submitCephCall(String fqdn, String service, String jid, String type) {
		
		String bearerToken = getCephAuthToken();
		String url = PaasContext.getProperty("ceph.auth.url") + "api/v1/node/patch";
		try {
			/*
			{
			  "apiVersion": "v1",
			  "kind": "Patch",
			  "data": {
			    "id": "pafjobid",
			    "from": "paf",
			    "type": "pre",
			    "fqdn": "xxx.corp.ebay.com"
			  }
			}
			*/
			JSONObject request = new JSONObject();
			request.put("apiVersion", "v1");
			request.put("kind", "Patch");
			JSONObject data = new JSONObject();
			data.put("id", jid);
			data.put("from", service);
			data.put("type", type);
			data.put("fqdn", fqdn);
			request.put("data", data);
			
			StringEntity stEntity;
			HttpEntity httpEntity = null;
			if (request != null && (request instanceof JSONObject)) {
				stEntity = new StringEntity(request.toString(), "UTF-8");
				stEntity.setContentType("application/json");
				httpEntity = stEntity;
			}
			NetworkResponse res = NetworkUtil.performZoom(url, httpEntity,
					NetworkUtil.OpType.POST, bearerToken, NetworkUtil.POST_TIMEOUT, false);
			LOG.INFO(this, "Ceph API result: " + res.getStatusCode() + ", " + res.getBody());
			
			int status = res.getStatusCode();
			String body = res.getBody();
			
			if (status == HttpStatus.SC_ACCEPTED) {
				JSONObject result = null;
				if (!StringUtils.isBlank(body)) {
					result = JSONObject.fromObject(body);
				}
				if (result != null && result.containsKey("data") && result.getJSONObject("data").containsKey("napJobId")) {
					return result.getJSONObject("data").getString("napJobId");
				}
			}
		} catch (Exception e) {
			LOG.INFO(this, e, "Exception submitting Ceph" + type + " post call for: " + fqdn);
		}
		return null;
	}
	
	//get status - should return inprogress/302 or completed/200
	public int getCephCallStatus(String napjobid) {
		
		String bearerToken = getCephAuthToken();
		int status = 0;
		String url = PaasContext.getProperty("ceph.auth.url") + "api/v1/node/patch/" + napjobid;
		try {
			NetworkResponse res = NetworkUtil.performZoom(url, null,
					NetworkUtil.OpType.GET, bearerToken, NetworkUtil.POST_TIMEOUT, false);
			LOG.INFO(this, "Ceph job status: " + res.getStatusCode() + ", " + res.getBody());
			
			status = res.getStatusCode();
			String body = res.getBody();
			
		} catch (Exception e) {
			LOG.INFO(this, e, "Exception checking Ceph status: " + napjobid);
		}
		return status;
	}
	
	//-----------NUDATA APIs-----------
	
	// get NuData auth token and expiry
	public String getNudataAuthToken(String vpc) {
		String token = null;
		int expiry = 0;
		String endpoint = null;
		if (StringUtils.equalsIgnoreCase(vpc, "prod")) {
			endpoint = PaasContext.getProperty("nudata.prod.auth.url");
		} else if (StringUtils.equalsIgnoreCase(vpc, "rnpci")) {
			endpoint = PaasContext.getProperty("nudata.rnpci.auth.url");
		}
		String url = endpoint + "api/v1/auth";
		LOG.INFO(this, "Nudata auth token url: " + url);
		try {
			token = (String) CacheManager.getInstance().get("nudata." + vpc + ".bearer.token");

			LOG.INFO(this, "Nudata auth token from cache: " + token);
			if (StringUtils.isBlank(token)) {

				NetworkResponse res = NetworkUtil.call(new URL(url), null, NetworkUtil.OpType.POST, nudatakey, null,
						null, null, null, NetworkUtil.PROXY_TIMEOUT);
				LOG.INFO(this, "Nudata " + vpc + " auth response: " + res.getStatusCode() + ", " + res.getBody());

				int status = res.getStatusCode();
				String body = res.getBody();

				if (status == HttpStatus.SC_OK) {
					JSONObject result = null;
					if (!StringUtils.isBlank(body)) {
						result = JSONObject.fromObject(body);
					}
					if (result != null && result.containsKey("data")
							&& result.getJSONObject("data").containsKey("accessToken")) {
						JSONObject data = result.getJSONObject("data");
						token = data.getString("accessToken");
						expiry = data.getInt("expiresIn") - 3600;
						CacheManager.getInstance().set("nudata." + vpc + ".bearer.token", token, expiry);
					}
				}
				LOG.INFO(this, "Nudata auth token real time: " + token);
			}
		} catch (Exception e) {
			LOG.INFO(this, e, "Exception generating Nudata auth token");
		}
		return token;
	}

	// nudata markdown/markup api
	public Entity submitNudataActionByCluster(String action, String az, String cluster, String nodes) {

		String endpoint = PaasContext.getProperty("nudata.prod.auth.url");
		String vpc = "prod";
		if (PaasContext.getListProperty("nudata.rnpci.clusters").contains(cluster)) {
			endpoint = PaasContext.getProperty("nudata.rnpci.auth.url");
			vpc = "rnpci";
		}
		String bearerToken = getNudataAuthToken(vpc);
		String tfToken = "Bearer " + DefaultPerfromRequest.getTrustFabricToken();
		
		// ?zone=RNO&cluster=26&nodes=fqdn1,fqdn2
		String url = endpoint + "api/v1/nudata/MAF/" + action;
		
		Entity ne = new Entity(Entity.NUDATA_SERVICE, action, nodes);
		
		LOG.INFO(this, "Nudata " + action + " API url: " + url);
		
		String kind = "MAFMarkDown";
		if(StringUtils.containsIgnoreCase(action, "markup")) {
			kind = "MAFMarkUp";
		}
		try {
			
			JSONObject request = new JSONObject();
			request.put("apiVersion", "v1");
			request.put("kind", kind);
			JSONObject data = new JSONObject();
			data.put("zone", az);
			data.put("resourceType", "Machine");
			data.put("cluster", cluster);
			data.put("resourceIds", nodes.split(","));
			request.put("data", data);
			
			LOG.INFO(this, "Nudata " + action + " request payload: " + request.toString());
			
			StringEntity stEntity;
			HttpEntity httpEntity = null;
			stEntity = new StringEntity(request.toString(), "UTF-8");
			stEntity.setContentType("application/json");
			httpEntity = stEntity;
			
			// NetworkResponse res = NetworkUtil.performZoom(url, httpEntity, NetworkUtil.OpType.POST, bearerToken,
			// 		NetworkUtil.POST_TIMEOUT, false);
			NetworkResponse res = NetworkUtil.performZoom(url, httpEntity, NetworkUtil.OpType.POST, bearerToken, tfToken,
					NetworkUtil.POST_TIMEOUT, false);
			LOG.INFO(this, "Nudata " + action + " API result: " + res.getStatusCode() + ", " + res.getBody());

			int status = res.getStatusCode();
			String body = res.getBody();

			JSONObject result = null;
			if (!StringUtils.isBlank(body)) {
				result = JSONObject.fromObject(body);
			}
			if (status == HttpStatus.SC_OK) {
				if (result != null && result.containsKey("data") && result.getJSONObject("data").containsKey("id")) {
					String jid = result.getJSONObject("data").getString("id");
					MafDao.recordNudataJob(jid, vpc);
					ne.set("njid", jid);
				}
			} else {
				if (result != null && result.containsKey("error") && result.getJSONObject("error").containsKey("message")) {
					String error = result.getJSONObject("error").getString("message");
					ne.set("errormsg", error);
				}
			}
		} catch (Exception e) {
			LOG.INFO(this, e, "Exception submitting Nudata" + action + " post call for: " + nodes);
		}
		return ne;
	}
	
//	public String submitNudataActionByRack(String action, String az, String rack) {
//
//		String endpoint = PaasContext.getProperty("nudata.prod.auth.url");
//		String vpc = "prod";
//		/*if (PaasContext.getListProperty("nudata.rnpci.clusters").contains(cluster)) {
//			endpoint = PaasContext.getProperty("nudata.rnpci.auth.url");
//			vpc = "rnpci";
//		}
//	    String bearerToken = getNudataAuthToken(vpc);*/
//		// ?zone=RNO&rack=rack1
//		String url = endpoint + "api/v1/nudata/MAF/" + action + "?zone=" + az
//				+ "&rack=" + rack;
//		try {
//			NetworkResponse res = NetworkUtil.performZoom(url, null, NetworkUtil.OpType.POST, bearerToken,
//					NetworkUtil.POST_TIMEOUT, false);
//			LOG.INFO(this, "Nudata " + action + " API result: " + res.getStatusCode() + ", " + res.getBody());
//
//			int status = res.getStatusCode();
//			String body = res.getBody();
//
//			if (status == HttpStatus.SC_OK) {
//				JSONObject result = null;
//				if (!StringUtils.isBlank(body)) {
//					result = JSONObject.fromObject(body);
//				}
//				if (result != null && result.containsKey("data") && result.getJSONObject("data").containsKey("id")) {
//					String jid = result.getJSONObject("data").getString("id");
//					MafDao.recordNudataJob(jid, vpc);
//					return jid;
//				}
//			}
//		} catch (Exception e) {
//			LOG.INFO(this, e, "Exception submitting Nudata" + action + " post call for: " + rack);
//		}
//		return null;
//	}

	// get nudata job status
	public String getNudataJobStatus(String nudataJobid) {

		String status = null;
		try {
			String vpc = MafDao.getVpcForNudataJob(nudataJobid);
			String bearerToken = getNudataAuthToken(vpc);
			String tfToken = "Bearer " + DefaultPerfromRequest.getTrustFabricToken();
			String endpoint = PaasContext.getProperty("nudata." + vpc + ".auth.url");
			String url = endpoint + "api/v1/nudata/MAF?id=" + nudataJobid;
			LOG.INFO(this, "Nudata job status check url: " + url);
			// NetworkResponse res = NetworkUtil.performZoom(url, null, NetworkUtil.OpType.GET, bearerToken,
			// 		NetworkUtil.POST_TIMEOUT, false);
			NetworkResponse res = NetworkUtil.performZoom(url, null, NetworkUtil.OpType.GET, bearerToken, tfToken,
					NetworkUtil.POST_TIMEOUT, false);
			LOG.INFO(this, "Nudata job status: " + res.getStatusCode() + ", " + res.getBody());

			String body = res.getBody();
			JSONObject result = null;
			if (!StringUtils.isBlank(body)) {
				result = JSONObject.fromObject(body);
			}
			if (result != null && result.containsKey("data") && result.getJSONObject("data").containsKey("progress")) {
				return result.getJSONObject("data").getString("progress");
			}

		} catch (Exception e) {
			LOG.INFO(this, e, "Exception checking status of Nudata jobid: " + nudataJobid);
		}
		return status;
	}
	
	// get the list of marked down nodes from both prod and rnpci clusters
	public List<String> getNudataMarkedDownList() {

		List<String> totalList = new ArrayList<String>();
		try {
			String vpcs[] = {"prod", "rnpci"};
			for (String vpc : vpcs) {
				String endpoint = PaasContext.getProperty("nudata." + vpc + ".auth.url");
				String bearerToken = getNudataAuthToken(vpc);
				String tfToken = "Bearer " + DefaultPerfromRequest.getTrustFabricToken();
				
				String url = endpoint + "api/v1/nudata/MAF/listMarkedDownResources";
				LOG.INFO(this, "Nudata " + vpc + " vpc - get marked down list url: " + url);
				// NetworkResponse res = NetworkUtil.performZoom(url, null, NetworkUtil.OpType.GET, bearerToken,
				// 		NetworkUtil.POST_TIMEOUT, false);
				NetworkResponse res = NetworkUtil.performZoom(url, null, NetworkUtil.OpType.GET, bearerToken, tfToken,
						NetworkUtil.POST_TIMEOUT, false);
				LOG.INFO(this, "Nudata " + vpc + " vpc - get marked down list response: " + res.getStatusCode() + ", " + res.getBody());

				String body = res.getBody();
				JSONObject result = null;
				if (!StringUtils.isBlank(body)) {
					result = JSONObject.fromObject(body);
				}
				if (result != null && result.containsKey("data")) {
					JSONArray nArr = result.getJSONArray("data");
					for (int i = 0; i < nArr.size(); i++) {
						String node = nArr.getString(i);
						totalList.add(node);
					}
				}
			}

		} catch (Exception e) {
			LOG.INFO(this, e, "Exception fetching marked down list from nudata.");
		}
		return totalList;
	}

	//---------------------------------------------------------------------------
	
	// submit DB switchover
	public boolean startDbSwitchover(String endpoint, String bearerToken, String adbname, JSONArray clusters) {

		try {
			JSONObject request = new JSONObject();
			request.put("kind", "MAFNotification");
			request.put("action", "Start");
			request.put("adb", adbname);
			request.put("clusters", clusters);
			
			LOG.INFO(this, "DB switchover request payload: " + request.toString());
			
			StringEntity stEntity;
			HttpEntity httpEntity = null;
			stEntity = new StringEntity(request.toString(), "UTF-8");
			stEntity.setContentType("application/json");
			httpEntity = stEntity;
			
			NetworkResponse res = NetworkUtil.performZoom(endpoint, httpEntity, NetworkUtil.OpType.POST, bearerToken,
					NetworkUtil.POST_TIMEOUT, false);
			if (res != null) {
				int status = res.getStatusCode();
				LOG.INFO(this, "DB switchover API result for ADB " + adbname + ": " + status + ", " + res.getBody());
				if (status == HttpStatus.SC_OK) {
					return true;
				}				
			} else {
				LOG.INFO(this, "DB switchover API result for ADB " + adbname + ": null");
			}
		} catch (Exception e) {
			LOG.INFO(this, e, "Exception starting DB switchover for ADB: " + adbname);
		}
		return false;
	}
	
	public List<Entity> getEsObjects(String type, String user) {

		String url = PaasContext.getProperty("es.ceilometer.url");
		List<Entity> objects = new ArrayList<Entity>();

		try {
			Entity efilter = CMSCleanupDao.getFiltersByType(type);
			String fields = efilter.get("fields");
			String filters = efilter.get("filters");
			// get fields to display
			String[] fieldsList = fields.split(",");
			String[] filtersList = filters.split(",");
			// frame json input paylod
			JSONObject reqJson = new JSONObject();
			JSONObject queryJson = new JSONObject();
			JSONObject parentBool = new JSONObject();

			JSONArray must = new JSONArray();
			for (String filter : filtersList) {
				String[] filterPair = filter.split(":");
				String key = filterPair[0];
				String value = filterPair[1];

				if (StringUtils.equalsIgnoreCase(key, "applicationDT")
						&& StringUtils.equalsIgnoreCase(value, "<dtbyuser>")) {
					// get DT list by user
					List<String> dtList = CMSCleanupDao.getDTByUser(user);
					if (dtList.size() > 0) {
						JSONObject bool = new JSONObject();
						JSONObject should = new JSONObject();
						JSONArray shouldArr = new JSONArray();
						for (String dt : dtList) {
							JSONObject term = new JSONObject();
							JSONObject subJson = new JSONObject();
							subJson.put(key, dt);
							term.put("term", subJson);
							shouldArr.add(term);
						}
						should.put("should", shouldArr);
						bool.put("bool", should);
						must.add(bool);
					}else if(!StringUtils.equalsIgnoreCase(user, "_REPARO_ADMIN")) {
						return new ArrayList<Entity>();
					}
				} else {
					JSONObject term = new JSONObject();
					JSONObject subJson = new JSONObject();
					subJson.put(key, value);
					term.put("term", subJson);
					must.add(term);
				}
			}

			JSONArray mustNot = new JSONArray();
			JSONObject term = new JSONObject();
			JSONObject managedBy = new JSONObject();
			managedBy.put("managedBy", "tess_models");
			term.put("term", managedBy);
			mustNot.add(term);

			parentBool.put("must", must);
			parentBool.put("must_not", mustNot);
			queryJson.put("bool", parentBool);
			reqJson.put("_source", fieldsList);
			reqJson.put("query", queryJson);

			LOG.INFO(this, "payload: " + reqJson.toString());

			HttpEntity httpEntity = null;
			StringEntity stEntity = new StringEntity(reqJson.toString(), "UTF-8");
			stEntity.setContentType("application/json");
			httpEntity = stEntity;

			String resp = NetworkUtil.perform(url, httpEntity, NetworkUtil.OpType.POST,
					PaasContext.getProperty("reparo.api.key"), null, null, null, null, NetworkUtil.DATA_TIMEOUT, true);
			LOG.INFO(this, "ES Ceilometer API response: " + resp.toString());

			if (StringUtils.isNotBlank(resp)) {
				JSONObject result = JSONObject.fromObject(resp);
				if (result.containsKey("hits") && result.getJSONObject("hits").containsKey("hits")) {
					// parse result
					JSONArray hitsArr = result.getJSONObject("hits").getJSONArray("hits");
					for (int i = 0; i < hitsArr.size(); i++) {
						JSONObject object = hitsArr.getJSONObject(i);
						Entity eobj = new Entity(Entity.ES_SERVICE, "asset", object.getString("_id"));
						JSONObject src = object.getJSONObject("_source");
						for (String field : fieldsList) {
							eobj.set(field, src.getString(field));
						}
						objects.add(eobj);
					}
				}
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "Exception calling ES Ceilometer api to fetch CMS objects to be deleted - " + e.getMessage());
		}
		return objects;

	}

}
