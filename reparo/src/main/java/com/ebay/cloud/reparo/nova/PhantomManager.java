package com.ebay.cloud.reparo.nova;

import java.net.URLEncoder;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;

import com.ebay.cloud.reparo.api.Network;
import com.ebay.cloud.reparo.nova.phantom.*;
import com.ebay.cloud.reparo.workflow.engine.RestTemplateService;
import net.sf.json.JSONArray;
import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;
import org.apache.http.HttpEntity;
import org.apache.http.HttpStatus;
import org.apache.http.entity.StringEntity;
import org.apache.xml.security.encryption.AgreementMethod;
import org.bouncycastle.voms.VOMSAttribute.FQAN;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.auth.LoginUtil;
import com.ebay.cloud.reparo.cache.CacheManager;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.util.NetworkUtil.NetworkResponse;
import com.ebay.cloud.reparo.workflow.util.JacksonUtil;
import com.ebay.kernel.initialization.BaseInitializable;
import com.ebay.kernel.initialization.Initializable;
import com.ebay.kernel.initialization.InitializationContext;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;

/*
 * C3 Onboarding and remediation service
 */
public class PhantomManager {
	private static PhantomManager s_instance = null;
	private static Initializable s_initializable = null;
	private final Gson m_gson;
	
	private static final int RETRY_SEC = PaasContext.getIntProperty("iaas.retrySec", 20);
    private static final int RETRIES = PaasContext.getIntProperty("iaas.retries", 3);


	public static PhantomManager getInstance() {
		if (s_instance == null) {
			getInitializable();
		}
		if (s_instance == null) {
			LOG.FATAL(PhantomManager.class, Thread.currentThread().getStackTrace(),
					"PhantomManager is not initialized!");
		}
		return s_instance;
	}
	//test only 
	public static void setInstance(PhantomManager instance){
		s_instance = instance;
	}
	public static synchronized Initializable getInitializable() {
		if (s_initializable == null) {
			s_initializable = new BaseInitializable() {
				protected void initialize(final InitializationContext context) {
					try {
						s_instance = new PhantomManager();
					} catch (Exception e) {
						throw new RuntimeException("Failure initializing Phantom Manager", e);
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

	public PhantomManager() {
		GsonBuilder gsonBuilder = new GsonBuilder();
		gsonBuilder.registerTypeAdapter(AZCapacity.class, new AZCapacityDeserializer());
		m_gson = gsonBuilder.create();
		LOG.INFO(this, "Phantom Manager initialized.");
	}

	private boolean isPhantomEnabled() {
		return PaasContext.getBooleanProperty("phantom.enabled", true);
	}

	/**
	 * This method retrieves C3 supported AZs and their cell information through Phantom
	 * @return Map of az Name:List of cell names
	 */
	public Map<String,List<String>> getPhantomSupportedAZ(){
		if (!isPhantomEnabled()) return null;
		try {
			final String url = PaasContext.getProperty("phantom.status.uri");
			LOG.DEBUG(this, "Phantom AZ Request: " + url);
			NetworkResponse resp = NetworkUtil.performPhantom(url, null, NetworkUtil.OpType.GET, null,
					NetworkUtil.DATA_TIMEOUT);

			validateResponse(resp);
			AZStatus status = m_gson.fromJson(resp.getBody(), new TypeToken<AZStatus>() {
			}.getType());
			Map<String,List<String>> azs = new HashMap<String,List<String>>();
			for(AvailabilityZone az: status.getAvailabilityZones()){
				List<String> arlCell = new ArrayList<String>();
				for(AZCell cells: az.getCells()){
					arlCell.add(cells.getName());
				}
				azs.put(az.getName(),arlCell);
			}
			return azs;
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure retrieving Phantom status");
		}
		return null;
	}

	/**
	 * check if the asset corresponding to the fqdn is a cloud native at phantom side
	 * */
	public boolean isAssetCloudNativeInPhantom(String fqdn){
		if (!isPhantomEnabled()) return false;
		boolean isCloudNative=false;
		try{
			final String url = PaasContext.getProperty("phantom.hypervisor.diagnostics.uri")+fqdn+"/health";
			LOG.INFO(this,"C3 Hypervisor cloud native check "+url);
			NetworkResponse response = NetworkUtil.performPhantom(url,null,NetworkUtil.OpType.GET,null,NetworkUtil.DATA_TIMEOUT);

			validateResponse(response);
			HypervisorData data = m_gson.fromJson(response.getBody(),new TypeToken<HypervisorData>(){}.getType());
			HypervisorProperties properties = data.getProperties();
			if(properties!=null){
				String[] aggragates = properties.getHost_aggregates();
				if(aggragates!=null) {
					for (int i = 0; i < aggragates.length; i++) {
						if("cloud-native".equalsIgnoreCase(aggragates[i])){
							isCloudNative=true;
							break;
						}
					}
				}
			}
		}catch (Exception e){
			LOG.WARN(this, e, "Failure retrieving Phantom status");
		}
		return isCloudNative;
	}


	public EntityResult getStatus(final String az) {
		if (!isPhantomEnabled()) return null;
		try {
			final String url = PaasContext.getProperty("phantom.status.uri");
			LOG.DEBUG(this, "Status Request: " + url);
			NetworkResponse resp = NetworkUtil.performPhantom(url, null, NetworkUtil.OpType.GET, null,
					NetworkUtil.DATA_TIMEOUT);

			validateResponse(resp);
			AZStatus status = m_gson.fromJson(resp.getBody(), new TypeToken<AZStatus>() {
			}.getType());
			return status.getResult(az);
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure retrieving Phantom status");
		}
		return null;
	}

	public EntityResult hypervisorsHealthReport() {
		if (!isPhantomEnabled()) return null;
		try {
			final String url = PaasContext.getProperty("phantom.hypervisors.health.report.uri");
			LOG.DEBUG(this, "C3 Hypervisors Health Report Request: " + url);
			NetworkResponse resp = NetworkUtil.performPhantom(url, null, NetworkUtil.OpType.GET, null,
					NetworkUtil.DATA_TIMEOUT);

			validateResponse(resp);
			HypervisorHealth report = m_gson.fromJson(resp.getBody(), new TypeToken<HypervisorHealth>() {
			}.getType());
			return report.getResult();
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure retrieving C3 hypervisors health report.");
		}
		return null;
	}

	public String hypervisorDiagnostics(String fqdn) {
		if (!isPhantomEnabled()) return null;
		try {
			final String url = PaasContext.getProperty("phantom.hypervisor.diagnostics.uri") + fqdn + "/health";
			LOG.DEBUG(this, "C3 Hypervisor Diagnostics: " + url);
			NetworkResponse resp = NetworkUtil.performPhantom(url, null, NetworkUtil.OpType.GET, null,
					NetworkUtil.DATA_TIMEOUT);

			validateResponse(resp);
			HypervisorData errors = m_gson.fromJson(resp.getBody(), new TypeToken<HypervisorData>() {
			}.getType());
			if ((!errors.isPassed_all_tests()) && StringUtils.isNotBlank(errors.getErrors().toString())) {
				return errors.expandErrors(errors.getErrors());
			}
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure retrieving C3 hypervisor diagnostics.");
		}
		return null;
	}
	
	public boolean isHypervisorDisabled(String fqdn) {
		if (!isPhantomEnabled()) return false;
		try {
			final String url = PaasContext.getProperty("phantom.hypervisor.diagnostics.uri") + fqdn + "/health";
			LOG.DEBUG(this, "C3 Hypervisor health: " + url);
			NetworkResponse resp = NetworkUtil.performPhantom(url, null, NetworkUtil.OpType.GET, null, NetworkUtil.DATA_TIMEOUT);
			LOG.INFO(this, "isHypervisorDisabled response: " + resp.getBody());
			validateResponse(resp);
			HypervisorData data = m_gson.fromJson(resp.getBody(), new TypeToken<HypervisorData>() {}.getType());
			if (data.getProperties().isDisabled()) {
				return true;
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "Failure retrieving C3 hypervisor nova disable status.");
		}
		return false;
	}

	public HypervisorData hypervisorInfo(String fqdn) {
		if (!isPhantomEnabled()) return null;
		try {
			final String url = PaasContext.getProperty("phantom.hypervisor.diagnostics.uri") + fqdn + "/health";
			LOG.DEBUG(this, "C3 Hypervisor Info: " + url);
			NetworkResponse resp = NetworkUtil.performPhantom(url, null, NetworkUtil.OpType.GET, null,
					NetworkUtil.DATA_TIMEOUT);

			validateResponse(resp);
			HypervisorData data = m_gson.fromJson(resp.getBody(), new TypeToken<HypervisorData>() {
			}.getType());
			return data;
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure retrieving C3 hypervisor info.");
		}
		return null;
	}

	public boolean addCapacity(PaasResponse r, final int count, final String az, final String cell, final String vpc,
			final String flavor, final String sku, final String method, final JSONArray arrOfAssets, final String rack,
			final JSONArray arrOfHosts, final String osprofile, final String profilever) {
		if (!isPhantomEnabled()) return false;
		try {
			final String url = PaasContext.getProperty("phantom.capacity.uri");
			LOG.DEBUG(this, "Cap-add Request: " + url);
			JSONObject request = makeCapAddRequest(count, az, cell, vpc, flavor, sku, method, arrOfAssets, rack, arrOfHosts, osprofile, profilever);
			StringEntity stEntity;
			HttpEntity httpEntity = null;
			
			LOG.INFO(this, "Cap-add request payload: " + request.toString());
			if (request != null && (request instanceof JSONObject)) {
				stEntity = new StringEntity(request.toString(), "UTF-8");
				stEntity.setContentType("application/json");
				httpEntity = stEntity;
			}
			NetworkResponse resp = NetworkUtil.performPhantom(url, httpEntity, NetworkUtil.OpType.POST, null,
					NetworkUtil.DATA_TIMEOUT);

			validateResponse(resp);
		    LOG.INFO(this, "Add Capacity phantom response - "+resp.getBody());
			PhantomApiResponse response = m_gson.fromJson(resp.getBody(), new TypeToken<PhantomApiResponse>() {
			}.getType());
			r.setId(response.getUuid());
			return true;

		} catch (Exception e) {
			LOG.WARN(this, e, "Failure adding C3 capacity");
			r.getStatus().setMessage(e.getMessage());
			return false;
		}
	}


	public JSONObject makeCapAddRequest(int count, String az, String cell, String vpc, String flavor, String sku, String method, 
			JSONArray arrOfAssets, String rack, JSONArray arrOfHosts, String osprofile, String profilever) {
		JSONObject request = new JSONObject();
		request.put("count", count);
		request.put("az", az);
		request.put("cell", cell);
		request.put("vpc", vpc);
		request.put("flavor", flavor);
		request.put("sku", sku);
		request.put("provisioning_method", method.toLowerCase());
		if (!StringUtils.isBlank(osprofile)) {
			request.put("os_profile", osprofile.toLowerCase());
			if (!StringUtils.isBlank(profilever)) {
				request.put("os_version", profilever.toLowerCase());
			}
		}
		if(arrOfAssets != null && arrOfAssets.size() > 0){
			request.put("assets", arrOfAssets);
		}
		if(!StringUtils.isBlank(rack)){
			request.put("rack", rack);
		}
		if(arrOfHosts != null && arrOfHosts.size() > 0){
			request.put("hosts", arrOfHosts);
		}
		return request;
	}
	
	@SuppressWarnings("unchecked")
	public Map<String, String> getFlavorSkuMapping() {
		if (!isPhantomEnabled()) return null;
		Map<String, String> flavorSkuMap = new HashMap<String, String>();
		try {
			final String url = PaasContext.getProperty("phantom.flavormap.uri");
			LOG.DEBUG(this, "Flavor-sku mapping request: " + url);
			NetworkResponse resp = NetworkUtil.performPhantom(url, null,
					NetworkUtil.OpType.GET, null, NetworkUtil.DATA_TIMEOUT);
			validateResponse(resp);
			JSONObject result = JSONObject.fromObject(resp.getBody());
			Iterator<String> keys = result.keys();
			while (keys.hasNext()) {
				String key = keys.next();
				String val = result.getString(key);
				flavorSkuMap.put(key, val);
			}
			return flavorSkuMap;
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure retrieving Phantom flavor-sku mapping.");
		}
		return null;
	}
	
	public boolean offboardC3Hypervisor(PaasResponse r, final String host, boolean delete_compute) {
		if (!isPhantomEnabled()) return false;
		try {
			final String url = PaasContext.getProperty("phantom.uri") + "/hypervisor/" + host;
			String authKey = PaasContext.getProperty("phantom.api.authKey");
			LOG.DEBUG(this, "Offboard Hypervisor: " + url);
			JSONObject request = new JSONObject();
			request.put("delete_compute", delete_compute);
			//fix phantom call 400 issue, skip phantom nova db check which has dirty data, we should take cms as source of truth
			request.put("force_delete", true);
			StringEntity stEntity;
			HttpEntity httpEntity = null;
			if (request != null && (request instanceof JSONObject)) {
				stEntity = new StringEntity(request.toString(), "UTF-8");
				stEntity.setContentType("application/json");
				httpEntity = stEntity;
			}
			NetworkResponse resp = NetworkUtil.performPhantom(url, httpEntity, NetworkUtil.OpType.DELETE, authKey,
					NetworkUtil.DATA_TIMEOUT);
			LOG.INFO(this, "Phantom offboardC3HV api response for host: " + host + " is " + resp.toString());
			validateResponse(resp);
			PhantomApiResponse response = m_gson.fromJson(resp.getBody(), new TypeToken<PhantomApiResponse>() {
			}.getType());
			r.setId(response.getUuid());
			return true;
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure offboarding C3 hypervisor");
			r.getStatus().setMessage(e.getMessage());
			return false;
		}
	}

	public boolean disableC3Hypervisor(PaasResponse r, final String fqdn, final String reason, final String errorCode, boolean novaDisable) {
		if (!isPhantomEnabled()) return false;
		try {
			final String url = PaasContext.getProperty("phantom.uri") + "/hypervisor/" + fqdn;
			String authKey = PaasContext.getProperty("phantom.api.authKey");
			LOG.DEBUG(this, "Disable C3 Hypervisor: " + url);
			JSONObject request = new JSONObject();
			request.put("disable", true);
			request.put("reason", reason);
			request.put("nova_disable", novaDisable);
			request.put("cms_error_code", errorCode);
			StringEntity stEntity;
			HttpEntity httpEntity = null;
			if (request != null && (request instanceof JSONObject)) {
				stEntity = new StringEntity(request.toString(), "UTF-8");
				stEntity.setContentType("application/json");
				httpEntity = stEntity;
			}
			NetworkResponse resp = NetworkUtil.performPhantom(url, httpEntity, NetworkUtil.OpType.PUT, authKey, NetworkUtil.DATA_TIMEOUT);
			LOG.INFO(this, "Phantom disableC3HV api response for host: " + fqdn + " is " + resp.toString());
			validateResponse(resp);
			PhantomApiResponse response = m_gson.fromJson(resp.getBody(), new TypeToken<PhantomApiResponse>() {
				}.getType());
			r.setId(response.getUuid());
			return true;
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure disabling C3 hypervisor");
			r.getStatus().setMessage(e.getMessage());
			return false;
		}
	}
	
	public List<Entity> vmsOnC3Hypervisor(PaasResponse r, final String fqdn) {
		if (!isPhantomEnabled()) return null;
		List<Entity> vmEntities = new ArrayList<Entity>();
		try {
			final String url = PaasContext.getProperty("phantom.uri") + "/hypervisor/" + fqdn + "/vms";
			String authKey = PaasContext.getProperty("phantom.api.authKey");
			LOG.INFO(this, "Get VMs on a C3 Hypervisor: " + url);
			NetworkResponse resp = NetworkUtil.performPhantom(url, null, NetworkUtil.OpType.GET, authKey, NetworkUtil.DATA_TIMEOUT);
			validateResponse(resp);
			JSONObject result = JSONObject.fromObject(resp.getBody());
			if (result != null && result.containsKey("vms")) {
				JSONArray vms = result.getJSONArray("vms");
				for (int i=0; i<vms.size(); i++){
					JSONObject vm = vms.getJSONObject(i);
					Entity e = new Entity(Entity.PHANTOM_SERVICE, "c3vm", vm.getString("hostname"));
					e.set("fqdn", vm.getString("fqdn"));
					e.set("ips", vm.getString("ip"));
					e.set("vpc", vm.getString("vpc"));
					e.set("uuid", vm.getString("uuid"));
					e.set("az", vm.getString("az"));
					e.set("region", vm.getString("az").substring(0, 3));
					vmEntities.add(e);
				}
			}
			LOG.INFO(this, vmEntities.size() + " VMs found on C3 HV: " + fqdn);
			return vmEntities;
		} catch (Exception e) {
			LOG.ERROR(this, e, "Failure retrieving VM info for a C3 hypervisor");
			r.getStatus().setMessage(e.getMessage());
			return null;
		}
	}

	public boolean getJobStatus(PaasResponse r, String jobId, boolean debug, JSONObject jsonResult) {
		if (!isPhantomEnabled()) return false;
		try {
			final String url = PaasContext.getProperty("phantom.job.status.uri") + URLEncoder.encode(jobId, "UTF-8");
			LOG.DEBUG(this, "Phantom Job Status Request: " + url);
			
			int tries = 0;
			NetworkResponse resp = null;
			PhantomApiResponse response = null;
			do {
				if (tries > 0) {
					try {
						Thread.sleep(RETRY_SEC * 1000);
					} catch (Exception e) {
						//ignore
					}
				}
				tries ++;
				try {
					resp = NetworkUtil.performPhantom(url, null, NetworkUtil.OpType.GET, null,
							NetworkUtil.DATA_TIMEOUT);

					validateResponse(resp);
					LOG.INFO(this, "Addcapacity job json response - "+resp.getBody());
					
					response = m_gson.fromJson(resp.getBody(), new TypeToken<PhantomApiResponse>() {
					}.getType());
					if (response != null && response.getStatus() != null) {
						break;
					}
				} catch (Exception se) {
					if (tries > RETRIES) {
						throw se;
					} else {
						LOG.WARN(this, se, "Failure querying Phatom Job, retrying: " + jobId);
					}
				}
			} while (tries <= RETRIES);
			
			
			if (debug) {
				r.getStatus().setExceptionStack(resp.getBody());
			}
			String status = response.getStatus();
			Boolean isSkipped = response.getResult().getIs_skipped()==null?false:response.getResult().getIs_skipped();
			if(jsonResult!=null){
				jsonResult.put(JobConstants.JOB_SKIPPED,isSkipped);
			}

			String error = "";
			if ("SUCCESS".equalsIgnoreCase(status)) {
				r.getStatus().setStatusCode(PaasStatus.OK);
				r.getStatus().setMessage("Phantom Job id:" + jobId + " completed");
				//For addcapacity jobs only
				if (jsonResult != null && jobId.contains("OnboardBatchCapacityJob")) {
					jsonResult.put(JobConstants.HOST_COUNT, response.getResult().getCount());
					jsonResult.put(JobConstants.HYPERVISOR_FQDN, Arrays.toString(response.getResult().getHosts()));
				}
				return true;
			}

			if ("PENDING".equalsIgnoreCase(status)) {
				r.getStatus().setStatusCode(PaasStatus.INPROGRESS);
				r.getStatus().setMessage("Phantom Job id:" + jobId + " running");
				return true;
			}

			if ("FAILED".equalsIgnoreCase(status)) {
                r.getStatus().setStatusCode(PaasStatus.ERROR);
                if (!(response.getResult() == null)) {
                    error = response.getResult().getErrorMessage();
                }
                r.getStatus().setMessage(
                        "Phantom Job id:" + jobId + " failed. Error message: "
                                + error);
                // For addcapacity jobs only
                if (jsonResult != null
                        && jobId.contains("OnboardBatchCapacityJob")) {
                    PhantomApiResponse2[] childjobs = response.getChildren();
                    Set<String> hostnames = new HashSet<String>();
                    for(PhantomApiResponse2 childjob : childjobs) {
                        if (childjob.getStatus().equalsIgnoreCase("SUCCESS") && childjob.getTarget().length > 0) {
                            hostnames.add(childjob.getTarget()[0].getHost());
                        }
                    }
                    jsonResult.put(JobConstants.HOST_COUNT, response
                            .getResult().getCount());
                    jsonResult.put(JobConstants.HYPERVISOR_FQDN,
                            hostnames.toString());
                    jsonResult.put("successful_host_count", hostnames.size());
                }
                return true;//return true here to diff with other kind of failures since execution completed
            }

			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.getStatus().setMessage(
					"Unknown status from Phantom while checking status for Job id:" + jobId + " : " + status);
			return false;

		} catch (Exception e) {
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.getStatus().setMessage("Failure retrieving Phantom status for Job id:" + jobId + " : " + e.getMessage());
			LOG.ERROR(this, e, "Failure retrieving Phantom status for Job id:" + jobId);
			return false;
		}
	}

	/*
	 * * FIX THIS - sambar: Implement when APIs available* getDetail(region)*
	 * listJobs(region)
	 */

	private void validateResponse(NetworkResponse resp) throws Exception {
		if (resp == null) {
			LOG.ERROR(this, "Phantom resp is null");
			throw new Exception("Phantom Server not available");
		}
		switch (resp.getStatusCode()) {
		case 200:
			return;
		case 400:
			LOG.ERROR(this, "Phantom (" + resp.getStatusCode() + "): " + resp.getBody());
			throw new Exception("Phantom Request Error (400)"  + resp.getBody());
		case 500:
			LOG.ERROR(this, "Phantom (" + resp.getStatusCode() + "): " + resp.getBody());
			throw new Exception("Phantom Server Error (500)" + resp.getBody());
		default:
			LOG.ERROR(this, "Phantom (" + resp.getStatusCode() + "): " + resp.getBody());
			throw new Exception(String.format("Phantom Server Error (%d)", resp.getStatusCode()));
		}
	}
	public boolean isNeedToRetry(Exception e) {
		String message = e.getMessage();
		boolean needToRetry = false;
		if("Phantom Server not available".equalsIgnoreCase(message)){
			needToRetry=true;
		}else{
			String pattern = "^Phantom Server Error \\(5([0-9]{2})\\)";
			if(message.matches(pattern)){
				needToRetry=true;
			}
		}
		return needToRetry;
	}

	/**
	 * provision a vm on a hypervisor to see whether it could work
	 * 
	 * @author wennhe
	 * @return
	 */
	public boolean provisionVm(PaasResponse passResp, String fqdn) {
		if (!isPhantomEnabled()) return false;
		try {
			final String url = PaasContext.getProperty("phantom.uri") + "/hypervisor/" + fqdn;
			String authKey = PaasContext.getProperty("phantom.api.authKey");
			LOG.DEBUG(this, "Provsion vm on Hypervisor: " + url);
			JSONObject request = new JSONObject();
			request.put("disable", false);
			request.put("validate_vm_provisioning", true);
			request.put("reason", "test provision vm on HV");
			StringEntity stEntity;
			HttpEntity httpEntity = null;
			if (request != null && (request instanceof JSONObject)) {
				stEntity = new StringEntity(request.toString(), "UTF-8");
				stEntity.setContentType("application/json");
				httpEntity = stEntity;
			}
			NetworkResponse resp = NetworkUtil.performPhantom(url, httpEntity, NetworkUtil.OpType.PUT, authKey,
					NetworkUtil.DATA_TIMEOUT);
			validateResponse(resp);
			PhantomApiResponse response = m_gson.fromJson(resp.getBody(), new TypeToken<PhantomApiResponse>() {
			}.getType());
			passResp.setId(response.getUuid());
			return true;
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure provision vm on C3 hypervisor");
			passResp.getStatus().setMessage(e.getMessage());
			return false;
		}
	}

	/**
	 * enable a disabled hypervisor
	 * 
	 * @author wennhe
	 * @return
	 */
	public boolean enableHypervisor(PaasResponse r, String reason, String fqdn, boolean testVmProvision, boolean puppetRun,
			boolean zabbixValidation, boolean cmsValidation, boolean foremanValidation, boolean novaEnable) {
		if (!isPhantomEnabled()) return false;
		try {
			final String url = PaasContext.getProperty("phantom.uri") + "/hypervisor/" + fqdn;
			String authKey = PaasContext.getProperty("phantom.api.authKey");
			LOG.DEBUG(this, "Enable C3 Hypervisor: " + url);
			JSONObject request = new JSONObject();
			request.put("disable", false);
			request.put("reason", reason);
			request.put("validate_vm_provisioning", testVmProvision);
			request.put("enable_puppet_agent", puppetRun);
			request.put("validate_in_zabbix", zabbixValidation);
			request.put("validate_in_cms", cmsValidation);
			request.put("validate_in_foreman", foremanValidation);
			request.put("nova_enable", novaEnable);
			
			StringEntity stEntity;
			HttpEntity httpEntity = null;
			if (request != null && (request instanceof JSONObject)) {
				stEntity = new StringEntity(request.toString(), "UTF-8");
				stEntity.setContentType("application/json");
				httpEntity = stEntity;
			}
			NetworkResponse resp = NetworkUtil.performPhantom(url, httpEntity, NetworkUtil.OpType.PUT, authKey,
					NetworkUtil.DATA_TIMEOUT);
			LOG.INFO(this, "Phantom enableC3HV api response for host: " + fqdn + " is " + resp.toString());
			validateResponse(resp);
			PhantomApiResponse response = m_gson.fromJson(resp.getBody(), new TypeToken<PhantomApiResponse>() {
				}.getType());
			r.setId(response.getUuid());
			return true;
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure enabling C3 hypervisor");
			r.getStatus().setMessage(e.getMessage());
			return false;
		}
	}

	/**
	 * determine whether C3Hypervisor by phantom health check url 
	 * @param fqdn
	 * @return
	 * @throws Exception 
	 */
	public Boolean isHypervisor(String fqdn) throws Exception{
		if (!isPhantomEnabled()) return false;
		if(StringUtils.isBlank(fqdn)){
			return false;
		}

		final String url = PaasContext.getProperty("phantom.hypervisor.diagnostics.uri") + fqdn + "/health";
		LOG.INFO(this, "determine C3Hypervisor from " + url);
		NetworkResponse resp = NetworkUtil.performPhantom(url, null, NetworkUtil.OpType.GET, null,
				NetworkUtil.SERVICE_TIMEOUT);

		validateResponse(resp);

		HypervisorData hypervisor = m_gson.fromJson(resp.getBody(), new TypeToken<HypervisorData>() {
		}.getType());
		Boolean result = hypervisor != null && hypervisor.getFqdn() != null;
//		if(null == hypervisor || null == hypervisor.getFqdn())
//			return false;
//		else {
//			return true;
//		}
		cacheComputeType(fqdn, result);
		return result;
	}

	public void cacheComputeType(String fqdn, Boolean isHypervisor) {
		if (StringUtils.isBlank(fqdn)) {
			return;
		}
		// Cache token
		Integer computeTypeAge = PaasContext.getIntProperty("phantom.hypervisor.computetype.cache.age", 24 * 60 * 60);
		if (computeTypeAge > 24 * 60 * 60 || computeTypeAge < 0) {
			computeTypeAge = 24 * 60 * 60;
		}

		String computeTypeKey = PaasContext.getProperty("phantom.hypervisor.computetype.cache.key",
				"PhantomIsHypervisor");
		CacheManager.getInstance().set(computeTypeKey + ":" + fqdn, isHypervisor, computeTypeAge);
	}

	public Boolean getCachedComputeType(String fqdn) {		
		if (StringUtils.isBlank(fqdn)) {
			return null;
		}
		String computeTypeKey = PaasContext.getProperty("phantom.hypervisor.computetype.cache.key",
				"PhantomIsHypervisor");
		return (Boolean) CacheManager.getInstance().get(computeTypeKey + ":" + fqdn);
	}

	/**
	 * List Hypervisors with Specified Aggregate
	 * 
	 * @author xingczhang
	 * @return
	 * @throws Exception
	 */
	public List<AggregateData> getHypervisorsByAggregate(String aggregateName) throws Exception {
		if (!isPhantomEnabled()) return new ArrayList<>();
		if (!StringUtils.equalsIgnoreCase(aggregateName, StateConstants.CLOUD_NATIVE_AGGREGATE)) {
			throw new Exception("403 Forbidden, aggregate not supported(cloud-native): " + aggregateName);
		}

		List<AggregateData> aggregateDataList = new ArrayList<>();

		try {
			final String url = PaasContext.getProperty("phantom.uri") + "/hypervisor/aggregate/" + aggregateName;
			LOG.DEBUG(this, "C3 Hypervisor List by Aggregate: " + url);
			NetworkResponse resp = NetworkUtil.performPhantom(url, null, NetworkUtil.OpType.GET, null,
					NetworkUtil.DATA_TIMEOUT);

			validateResponse(resp);

			ArrayNode result = JacksonUtil.readValue(resp.getBody(), ArrayNode.class);
			for (JsonNode azLevel : result) {
				ObjectNode azNode = (ObjectNode) azLevel;
				String azName = azNode.fieldNames().next();

				AggregateData aggregateData = new AggregateData();
				aggregateData.setAz(azName);

				List<AggregateData.CellData> cells = new ArrayList<>();

				ArrayNode azDetail = (ArrayNode) azNode.get(azName);
				for (JsonNode cellLevel : azDetail) {
					ObjectNode cellNode = (ObjectNode) cellLevel;
					String cellName = cellNode.fieldNames().next();

					AggregateData.CellData cellData = new AggregateData.CellData();
					cellData.setCell(cellName);

					List<String> hosts = new ArrayList<>();
					ArrayNode cellDetail = (ArrayNode) cellNode.get(cellName);
					for (JsonNode hostName : cellDetail) {
						String fqdn = hostName.asText() + ".stratus." + StringUtils.substring(azName, 0, 3)
								+ ".ebay.com";
						hosts.add(fqdn);
					}
					cellData.setHosts(hosts);
					cells.add(cellData);
				}

				aggregateData.setCells(cells);
				aggregateDataList.add(aggregateData);
			}
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure retrieving hypervisors with specified aggregate.");
			throw e;
		}
		return aggregateDataList;
	}

	/**
	 * Add Aggregate to Hypervisors, or Remove Hypervisors from Aggregate
	 * 
	 * @author xingczhang
	 * @return
	 * @throws Exception
	 */
	public List<String> updateHypervisorAggregate(String aggregateName, List<String> fqdns, String action)
			throws Exception {
		// PUT http://phantom.stratus.ebay.com/hypervisor/aggregate/g2-standard
		// { "action":"add", "hypervisors":[ "rna03c-4mdv.stratus.rno.ebay.com",
		// "rna03c-4mwb.stratus.rno.ebay.com" ] }
		if (!isPhantomEnabled()) return new ArrayList<>();
		if (!StringUtils.equalsIgnoreCase(aggregateName, StateConstants.CLOUD_NATIVE_AGGREGATE)) {
			throw new Exception("403 Forbidden, aggregate not supported(cloud-native): " + aggregateName);
		}

		List<String> hypervisors = new ArrayList<>();

		if (StringUtils.isBlank(aggregateName)) {
			throw new IllegalArgumentException("Aggregate cannot be empty");
		}

		if (fqdns == null || fqdns.isEmpty()) {
			throw new IllegalArgumentException("fqdns cannot be empty");
		}

		if (StringUtils.isBlank(action)
				|| (!StringUtils.equals(action, "add") && !StringUtils.equals(action, "remove"))) {
			throw new IllegalArgumentException(
					"Arguments does not have enough details about action (add or remove) for updating aggregate");
		}

		try {
			final String url = PaasContext.getProperty("phantom.uri") + "/hypervisor/aggregate/" + aggregateName;
			String authKey = PaasContext.getProperty("phantom.api.authKey");

			JSONObject request = new JSONObject();
			request.put("action", action);
			JSONArray hypervisorArr = new JSONArray();
			hypervisorArr.addAll(fqdns);
			request.put("hypervisors", hypervisorArr);

			StringEntity stEntity;
			HttpEntity httpEntity = null;
			if (request != null && (request instanceof JSONObject)) {
				stEntity = new StringEntity(request.toString(), "UTF-8");
				stEntity.setContentType("application/json");
				httpEntity = stEntity;
			}

			LOG.INFO(this, "Add/Remove Hypervisors to/from aggregate: " + url + ", request: " + request.toString());

			NetworkResponse resp = NetworkUtil.performPhantom(url, httpEntity, NetworkUtil.OpType.PUT, authKey,
					NetworkUtil.DATA_TIMEOUT);

			LOG.INFO(this,
					"Add/Remove Hypervisors to/from aggregate: " + url + ", response: " + JacksonUtil.toJSon(resp));

			validateResponse(resp);

			// {'success': success, 'failed': failed}
			ObjectNode result = JacksonUtil.readValue(resp.getBody(), ObjectNode.class);

			for (JsonNode host : result.get("success")) {
				hypervisors.add(host.asText());
			}
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure updating hypervisor aggregate");
			throw e;
		}
		return hypervisors;
	}

	public String startValidateHypervisorJob(String fqdn,String vpc,String az){
		if (!isPhantomEnabled()) return "";
		String phantomUri = PaasContext.getProperty("phantom.uri");
		String validationJobEndpoint = PaasContext.getProperty("phantom.boottest.endpoint");
		validationJobEndpoint = validationJobEndpoint.replace("{fqdn}",fqdn);
		String requestUrl = phantomUri+validationJobEndpoint;
		JSONObject requestObject = new JSONObject();
		requestObject.put("vpc",vpc);
		if(StringUtils.isNotBlank(az)){
			requestObject.put("az",az);
		}
		HttpEntity body = new StringEntity(requestObject.toString(),"UTF-8");
		((StringEntity) body).setContentType("application/json");
		String authKey = PaasContext.getProperty("phantom.api.authKey");
		int tries = 0;
		do{
			try {
				NetworkResponse resp = NetworkUtil.performPhantom(requestUrl,body,NetworkUtil.OpType.POST,authKey,NetworkUtil.DATA_TIMEOUT);
				if(resp==null){
					if(tries>0){
						Thread.sleep(1000);
						tries++;
						continue;
					}
				}
				if(resp.getStatusCode()==HttpStatus.SC_OK){
					String responseBody = resp.getBody();
					JSONObject response = JacksonUtil.readValue(responseBody,JSONObject.class);
					String status = response.getString("status");
					if(StringUtils.equalsIgnoreCase(status,"FAILED")){
						return "";
					}else{
						String jobId = response.getString("uuid");
						LOG.INFO(this,"Phantom validation job for "+fqdn+" has been triggered with jobid :"+jobId);
						return jobId;
					}
				}else{
					LOG.ERROR(this,"Phantom validation job trigger failed with response code : "+resp.getStatusCode());
					return "";
				}
			} catch (Exception e) {
				LOG.ERROR(this,e,"Error occurred when triggering phantom validation job for server "+fqdn);
				return "";
			}
		}while (tries<RETRIES);
		LOG.ERROR(this,"Timeout when triggering phantom validation job for server "+fqdn);
		return "";
	}
}
