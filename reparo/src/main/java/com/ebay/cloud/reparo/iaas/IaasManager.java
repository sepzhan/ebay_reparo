package com.ebay.cloud.reparo.iaas;

import java.io.UnsupportedEncodingException;
import java.net.MalformedURLException;
import java.net.URL;
import java.net.URLEncoder;
import java.util.Arrays;
import java.util.Calendar;
import java.util.HashSet;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import net.sf.json.JSONArray;
import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;
import org.apache.http.HttpEntity;
import org.apache.http.HttpHost;
import org.apache.http.HttpResponse;
import org.apache.http.HttpStatus;
import org.apache.http.client.HttpClient;
import org.apache.http.client.methods.HttpGet;
import org.apache.http.client.methods.HttpRequestBase;
import org.apache.http.conn.params.ConnManagerPNames;
import org.apache.http.entity.StringEntity;
import org.apache.http.params.CoreConnectionPNames;
import org.apache.http.params.HttpParams;
import org.apache.http.util.EntityUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.auth.AuthManager;
import com.ebay.cloud.reparo.config.Health;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.DBAccess;
import com.ebay.cloud.reparo.messaging.MessagingManager;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.timer.RollingCounter;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.CustomHttpClient;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.util.NetworkUtil.OpType;
import com.ebay.kernel.initialization.BaseInitializable;
import com.ebay.kernel.initialization.Initializable;
import com.ebay.kernel.initialization.InitializationContext;
import com.ebay.platform.security.trustfabric.client.core.TrustFabricClient;
import com.ebay.platform.security.trustfabric.client.core.TrustFabricClientFactory;

public class IaasManager {

	private static IaasManager s_instance = null;
	private static Initializable s_initializable = null;

	private volatile long m_lastProfiles = 0;
	private volatile EntityResult m_profiles = null;
	private volatile HashSet<String> m_profileSet = null;

	private volatile long m_lastAuth = 0;
	private volatile String m_authToken = null;
	private volatile boolean m_useKeystoneToken = true;

	private static final int RETRY_SEC = PaasContext.getIntProperty("iaas.retrySec", 20);
	private static final int RETRIES = PaasContext.getIntProperty("iaas.retries", 3);

	private static final class Timers {   
		public static final RollingTimer
		API = RollingTimer.getTimer("IAAS.Requests", "All IAAS requests");
	}

	private static final class Counters {
		public static final RollingCounter
		FAILURE = RollingCounter.getCounter("IAAS.Failures", "Failed IAAS calls", false);
	}

	public static IaasManager getInstance() {
		if (s_instance == null) {
			getInitializable();
		}
		if (s_instance == null) {
			LOG.FATAL(IaasManager.class, Thread.currentThread().getStackTrace(),
					"Iaas manager is not initialized!");
		}
		return s_instance;
	}

	// Used with unit tests only!
	public static void setInstance(IaasManager iaasManager) {
		s_instance = iaasManager;
	}

	public static synchronized Initializable getInitializable() {
		if (s_initializable == null) {
			s_initializable = new BaseInitializable() {
				protected void initialize(final InitializationContext context) {
					s_instance = new IaasManager();
				}
				protected void shutdown(final InitializationContext context) {
					s_initializable = null;
				}
			};
			return s_initializable;
		}
		return s_initializable;
	}

	public IaasManager() {
		LOG.INFO(this, "IaasManager initialized.");
	}

	public boolean isHealthy(PaasResponse r) {
		if (!PaasContext.isIAASHealthy()) {
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.getStatus().setMessage(PaasContext.getProperty("ctx.outage." + Health.OUTAGE_IAAS));
			return false;
		}
		return true;
	}

	private JSONObject getJobStatusDetails(PaasResponse r, String jobId, 
			String authtoken, boolean debug) {

		RollingTimer rt = Timers.API.copy();
		try {
			rt.start();
			String query = PaasContext.getProperty("iaas.uri") + "job/status/" + URLEncoder.encode(jobId, "UTF-8");

			LOG.DEBUG(this, "IAAS check job status for id " + jobId);
			JSONObject result = getJSON(query, authtoken, null, NetworkUtil.OpType.GET);
			if (debug) {
				r.getStatus().setExceptionStack(result.toString());
			}

			if (!result.containsKey("getSimpleJobStatusResponse")) {
				r.getStatus().setStatusCode(PaasStatus.ERROR);
				r.getStatus().setMessage("No response message from IAAS while checking status for job " +
						jobId + " : " + result);
				return null;
			}
			JSONObject resp = result.getJSONObject("getSimpleJobStatusResponse");

			if (!resp.containsKey("ack")) {
				r.getStatus().setStatusCode(PaasStatus.ERROR);
				r.getStatus().setMessage("No ack from IAAS while checking status for job " + jobId + " : " + result);
				return null;
			}
			String ack = resp.getString("ack");

			if (!"Success".equalsIgnoreCase(ack)) {
				r.getStatus().setStatusCode(PaasStatus.ERROR);
				r.getStatus().setMessage("Ack failure from IAAS while checking status for job  " + jobId + " : " +
						result);
				return null;
			}

			return resp;

		} catch (Exception e) {
			Counters.FAILURE.increment();
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.getStatus().setMessage("Failure check status via IAAS [" + jobId + "]: " + e.getMessage());
			LOG.ERROR(this, e, "Failure check status via IAAS: " + jobId);
			return null;
		} finally {
			rt.stop();
		}

	}

	public boolean getJobStatus(PaasResponse r, String jobId, boolean debug) {

		try {
			// Some jobs never return a JobId, so if COMPLETED is set 
			// for the JobID, short-circuit here.
			if ("COMPLETED".equalsIgnoreCase(jobId)) {
				r.getStatus().setStatusCode(PaasStatus.OK);
				r.getStatus().setMessage("IAAS Job completed");
				return true;
			}

			final String authtoken = getAuth();
			if (StringUtils.isBlank(authtoken)) {
				r.getStatus().setStatusCode(PaasStatus.ERROR);
				r.getStatus().setMessage("Failure generating IAAS auth to validate flexup");
				LOG.ERROR(this, r.getStatus().getMessage());
				return false;
			}
			JSONObject jobStatusDetails = getJobStatusDetails(r, jobId, authtoken, debug);

			if (jobStatusDetails == null) {
				// Error details should already be set
				return false;
			}

			if (!jobStatusDetails.containsKey("status")) {
				r.getStatus().setStatusCode(PaasStatus.ERROR);
				r.getStatus().setMessage("No Status from IAAS while checking status for job " + jobId + " : " +
						jobStatusDetails);
				return false;
			}
			String status = jobStatusDetails.getString("status");

			if ("SCHEDULED".equalsIgnoreCase(status)) {
				r.getStatus().setStatusCode(PaasStatus.ACCEPTED);
				r.getStatus().setMessage("IAAS Job " + jobId + " scheduled");
				return true;
			}

			if ("RUNNING".equalsIgnoreCase(status) || "PAUSED".equalsIgnoreCase(status)) {
				r.getStatus().setStatusCode(PaasStatus.INPROGRESS);
				r.getStatus().setMessage("IAAS Job " + jobId + " running");
				return true;
			}

			if ("COMPLETED".equalsIgnoreCase(status)) {
				r.getStatus().setStatusCode(PaasStatus.OK);
				r.getStatus().setMessage("IAAS Job " + jobId + " completed");
				if(jobStatusDetails.containsKey("childStatus")) {
					JSONObject childJobStatus = (JSONObject) jobStatusDetails.getJSONArray("childStatus").get(0);
					if(childJobStatus.containsKey("compute")) {
						JSONObject compute = (JSONObject) childJobStatus.get("compute");
						if(compute.containsKey("ipaddress")) {
							r.setId(compute.getString("ipaddress"));
						}         
					}
				}
				return true;
			}

			if ("FAILED".equalsIgnoreCase(status)) {
				r.getStatus().setStatusCode(PaasStatus.ERROR);              
				if (jobStatusDetails.containsKey("childStatus") && jobStatusDetails.get("childStatus") instanceof JSONArray) {
					JSONArray childStatusArray = jobStatusDetails.getJSONArray("childStatus");
					int lastChild = childStatusArray.size() - 1;
					JSONObject lastChildJsonObject = (JSONObject) childStatusArray.get(lastChild);
					getIAASErrorDetails(r, lastChildJsonObject, jobId, jobStatusDetails.toString());
				} else if (jobStatusDetails.containsKey("childStatus") && jobStatusDetails.get("childStatus") instanceof JSONObject) {
					JSONObject lastChildJsonObject = jobStatusDetails.getJSONObject("childStatus");
					getIAASErrorDetails(r, lastChildJsonObject, jobId, jobStatusDetails.toString());
				} else {
					getIAASErrorDetails(r, jobStatusDetails, jobId, jobStatusDetails.toString());
				}  
				return true;//return true here to diff with other kind of failures as execution process completed
			} 

			if ("CANCELLED".equalsIgnoreCase(status)) {
				r.getStatus().setStatusCode(PaasStatus.ERROR);
				r.getStatus().setMessage("Job is cancelled in IAAS for job " + jobId);
				return false;
			}

			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.getStatus().setMessage("Unknown status from IAAS while checking status for job " + jobId + " : " +
					jobStatusDetails);
			return false;

		} catch (Exception e) {
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.getStatus().setMessage("Failure check status via IAAS [" + jobId + "]: " + e.getMessage());
			LOG.ERROR(this, e, "Failure check status via IAAS: " + jobId);
			return false;
		}
	}

	public boolean getIAASErrorDetails(PaasResponse r, 
			final JSONObject lastChildJsonObject, final String jobId,
			final String jobStatusDetails) {

		if (!lastChildJsonObject.containsKey("error")) {
			if (lastChildJsonObject.containsKey("statusMessage") && 
					(lastChildJsonObject.get("statusMessage") instanceof JSONObject)) {

				JSONObject errorStatusJSONObject = lastChildJsonObject.getJSONObject("statusMessage");
				String errorStatusMsg = errorStatusJSONObject.toString();
				if (errorStatusJSONObject.containsKey("exceptionDesc")) {
					errorStatusMsg = errorStatusJSONObject.getString("exceptionDesc");
				}
				r.getStatus().setStatusCode(PaasStatus.ERROR);
				r.getStatus().setMessage(
						jobId + " : " + errorStatusMsg);
				r.getStatus().setErrorMessage(lastChildJsonObject.getJSONObject("statusMessage").toString());
				return false;
			} else if (lastChildJsonObject.containsKey("statusMessage") && 
					(lastChildJsonObject.get("statusMessage") instanceof String)) {

				String errorStatusMsg = lastChildJsonObject.getString("statusMessage");
				r.getStatus().setStatusCode(PaasStatus.ERROR);
				r.getStatus().setMessage(jobId + " : " + errorStatusMsg);
				r.getStatus().setErrorMessage(errorStatusMsg);
				return false;
			}
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.getStatus().setMessage(
					"No Error from IAAS for a job failure while checking status for job " +
							jobId + " : " + jobStatusDetails);
			return false;
		}
		JSONObject error = lastChildJsonObject.getJSONObject("error");
		r.getStatus().setErrorMessage(error.toString());
		if (!error.containsKey("errorCode")) {
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.getStatus().setMessage(
					"No Error Code from IAAS for a job failure while checking status for job " +
							jobId + " : " + jobStatusDetails);
			return false;
		}
		String errorCode = error.getString("errorCode");
		r.getStatus().setMessageCode(errorCode);

		if (!error.containsKey("errCodeDesc")) {
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.getStatus().setMessage(
					"No Error Description from IAAS for a job failure while checking status for job " +
							jobId + " : " + jobStatusDetails);
			return false;
		}
		String consoleLogUrl = "";
		if (!lastChildJsonObject.containsKey("debug")) {
			JSONObject debug = lastChildJsonObject.getJSONObject("debug");
			if (debug.containsKey("consoleLogUrl")) {
				consoleLogUrl = debug.getString("consoleLogUrl");
			}
		}
		String errCodeDesc = error.getString("errCodeDesc");
		if (StringUtils.isNotBlank(consoleLogUrl)) {
			errCodeDesc += "Console log can be found at: "+consoleLogUrl;
		}                    
		r.getStatus().setMessage(errCodeDesc);
		return false;
	}

	public boolean rollback(PaasResponse r, final String computeId) {
		IaasSchedulableRequest rollbackRequest = new IaasSchedulableRequest(
				"rollback",
				r,
				PaasContext.getProperty("iaas.uri") + "servers/action/rollback",
				computeId,
				"rollbackComputeResponse"
				) {
			@Override
			protected JSONObject makeRequest() {
				JSONObject request = new JSONObject();

				JSONArray array = new JSONArray();
				array.addAll(Arrays.asList(computeId));
				request.put("computeId", array);
				request.put("computeType", "Physical");

				return request;
			}
		};

		boolean result = rollbackRequest.perform(OpType.POST);

		if (result) {
			r.setId(rollbackRequest.getJobId());
		}

		return result;

	}

	public boolean createCompute(PaasResponse r, final String computeId, 
			final String cos, final String sku, final String targetHost, final String availabilityZone) {  

		IaasSchedulableRequest createComputeRequest = new IaasSchedulableRequest(
				"create compute",
				r,
				PaasContext.getProperty("iaas.uri") +
				"environments/" +
				PaasContext.getProperty("iaas.createCompute.environment") + targetHost +
				"/servers",
				computeId,
				"createComputeResponse"

				) {
			@Override
			protected JSONObject makeRequest() {

				JSONObject request = new JSONObject();
				String profile = getCreateComputeProfile(sku);
                if (PaasContext.getProperty("iaas.createCompute.imageProfileName." + profile) == null) {
                    request.put("imageProfileName",
                            PaasContext.getProperty("iaas.createCompute.imageProfileName.default"));
                } else {
                    request.put("imageProfileName",
                            PaasContext.getProperty("iaas.createCompute.imageProfileName." + profile));
                }
                if (PaasContext.getProperty("iaas.createCompute.imageProfileVersion." + profile) == null) {
                    request.put("imageProfileVersion",
                            PaasContext.getProperty("iaas.createCompute.imageProfileVersion.default"));
                } else {
                    request.put("imageProfileVersion",
                            PaasContext.getProperty("iaas.createCompute.imageProfileVersion." + profile));
                }

				JSONArray array = new JSONArray();
				array.addAll(Arrays.asList(computeId));
				request.put("computeId", array);
				request.put("computeType", "Physical");
				request.put("computeSize", "Std");
				if (PaasContext.getBooleanProperty("iaas.createcompute.puppetconfig", false)) {
					request.put("puppetConfig", "{\"puppet-master\":\"reparo-test\",\"puppet-ca\":\"reparo-test\",\"puppet-environment\":\"reparo-test\",\"puppet-role\":\"reparo-test\"}");
				}
				if (availabilityZone != null){
					request.put("availabilityZone", availabilityZone);
				}

				return request;
			}
		};

		boolean result = createComputeRequest.perform(OpType.POST);

		if (result) {
			r.setId(createComputeRequest.getJobId());
		}

		return result;

	}

	public String getCreateComputeProfile(final String sku) {  
		if (!StringUtils.isBlank(sku)) {
			String skuVal = sku;  
			int idx = sku.indexOf("-");
			if (idx != -1) {
				idx = sku.indexOf("-", idx + 1);
				if (idx != -1) {
					skuVal = sku.substring(0, idx);
				}
			}

			HashSet<String> customs = PaasContext.getSetProperty("iaas.createCompute.images.custom");
			if (customs != null) {
				for (String custom : customs) {
					if (skuVal.equalsIgnoreCase(custom)) {
						return custom;
					}
				}
			}
		}
		return "default";
	}

	public String getProfileNameAndVersion(final String sku) {
		String profile = getCreateComputeProfile(sku);
		return PaasContext.getProperty("iaas.createCompute.imageProfileName." + profile) + 
				" " + PaasContext.getProperty("iaas.createCompute.imageProfileVersion." + profile);
	}

	public boolean rackReservedResource(PaasResponse r, final String rackid, 
			final String RRName) {  

		IaasSchedulableRequest moveToRREval = new IaasSchedulableRequest(
				"move to "+RRName,
				r,
				PaasContext.getProperty("iaas.uri") +
				"reservedresource/"+RRName+"/action/addrack",
				rackid,
				"addRackResponse"
				) {
			@Override
			protected JSONObject makeRequest() {

				JSONObject request = new JSONObject();
				request.put("rackname", rackid);
				return request;
			}
		};

		boolean result = moveToRREval.perform(OpType.POST);
		if (result) {
			r.setId(moveToRREval.getJobId());
		}
		return result;
	}

	public boolean assetReservedResource(PaasResponse r, final String assetid, 
			final String RRName) {  

		IaasSchedulableRequest moveToRREval = new IaasSchedulableRequest(
				"move to "+RRName,
				r,
				PaasContext.getProperty("iaas.uri") +
				"reservedresource/"+RRName+"/action/addassets",
				assetid,
				"addAssetsResponse"
				) {
			@Override
			protected JSONObject makeRequest() {

				JSONObject request = new JSONObject();
				JSONArray array = new JSONArray();
				array.addAll(Arrays.asList(assetid));
				request.put("assets", array);
				return request;
			}
		};

		boolean result = moveToRREval.perform(OpType.POST);
		if (result) {
			r.setId(moveToRREval.getJobId());
		}

		return result;
	}

	/*
	 * Adding list of assets to a reserved resource
	 */
	public boolean assetsReservedResource(PaasResponse r, final List assetsList,
			final String RRName) {

		IaasSchedulableRequest moveToRREval = new IaasSchedulableRequest(
				"move to "+RRName,
				r,
				PaasContext.getProperty("iaas.uri") +
				"reservedresource/"+RRName+"/action/addassets",
				(String)assetsList.get(0),
				"addAssetsResponse"
				) {
			@Override
			protected JSONObject makeRequest() {

				JSONObject request = new JSONObject();
				request.put("assets", assetsList);
				return request;
			}
		};

		boolean result = moveToRREval.perform(OpType.POST);
		if (result) {
			r.setId(moveToRREval.getJobId());
		}

		return result;
	}

	public boolean createVM(PaasResponse r, final String hypervisorHost, 
			final String cos, final String availabilityZone) {  

		IaasSchedulableRequest createComputeRequest = new IaasSchedulableRequest(
				"create compute",
				r,
				PaasContext.getProperty("iaas.uri") +
				"environments/" +
				PaasContext.getProperty("iaas.createCompute."+cos.toLowerCase()+".environment") +
				"/servers",
				hypervisorHost,
				"createComputeResponse"
				) {
			@Override
			protected JSONObject makeRequest() {

				JSONObject request = new JSONObject();

				request.put("availabilityZone", availabilityZone);
				request.put("imageProfileName", PaasContext.getProperty("iaas.createVM.imageProfileName"));
				request.put("computeType", "Virtual");
				request.put("computeSize", "Size_1");
				request.put("totalNumOfComputes", 1);
				request.put("hypervisorHost", hypervisorHost);

				return request;
			}
		};

		boolean result = createComputeRequest.perform(OpType.POST);

		if (result) {
			r.setId(createComputeRequest.getJobId());
		}

		return result;

	}

	public boolean bmprovision(PaasResponse r, final String target, 
			final String environment, final String profile, final String version, 
			final String cos, final String assetTag, final String availabilityZone) {  

		IaasSchedulableRequest bmProvisionRequest = new IaasSchedulableRequest(
				"create compute",
				r,
				PaasContext.getProperty("iaas.uri") +
				"environments/" +
				environment +
				"/servers",
				assetTag,
				"createComputeResponse"
				) {
			@Override
			protected JSONObject makeRequest() {

				JSONObject request = new JSONObject();
				JSONArray array = new JSONArray();
				array.addAll(Arrays.asList(assetTag));

				request.put("imageProfileName", profile);
				request.put("imageProfileVersion", version);
				request.put("computeId", array);
				request.put("computeType", "Physical");
				request.put("computeSize", "Std");
				if (availabilityZone != null){
					request.put("availabilityZone", availabilityZone);
				}

				return request;
			}
		};

		boolean result = bmProvisionRequest.perform(OpType.POST);

		if (result) {
			r.setId(bmProvisionRequest.getJobId());
		}

		return result;

	}

	public boolean deleteCompute(PaasResponse r, final String computeId, final String host,
			final boolean forceDelete) {
		if (MessagingManager.isAvailable()) {
			try {
				String track = logCurrentTrack();
				String message = "Compute " + computeId + "/" + host + " is being deleted, track: " + track;
				if (message.length() >= 500) {
					message = message.substring(0, 500);
				}
				MessagingManager.getInstance().send(MessagingManager.CATEGORY.api, MessagingManager.TYPE.VM, r.getId(),
						message, r.getUser());
			} catch (Exception e) {
			}
		}

		IaasSchedulableRequest rollbackRequest = new IaasSchedulableRequest(
				"delete",
				r,
				PaasContext.getProperty("iaas.uri") + "servers/action/delete",
				computeId,
				"deleteComputeResponse"
				) {
			@Override
			protected JSONObject makeRequest() {
				JSONObject request = new JSONObject();
				JSONObject ip = new JSONObject();
				if (Validator.isIPAddress(host)) {
					ip.put("ipAddress", host);
				} else {
					ip.put("hostname", host);
				}

				if (forceDelete) {
					ip.put("forceDelete", forceDelete);
					ip.put("forceSuccess", forceDelete);
					request.put("forceDeleteLb", forceDelete);
				}
				JSONArray array = new JSONArray();
				array.addAll(Arrays.asList(ip));
				request.put("entry", array);

				return request;
			}
		};

		boolean result = rollbackRequest.perform(OpType.POST);

		if (result) {
			r.setId(rollbackRequest.getJobId());
		}

		return result;
	}
	
	private String logCurrentTrack() {
		StackTraceElement[] st = Thread.currentThread().getStackTrace();
		if (st == null) {
			LOG.ERROR(this, "Failed to log Thread.currentThread().getStackTrace()");
			return "";
		}
		StringBuffer sbf = new StringBuffer();
		for (StackTraceElement e : st) {
			if (sbf.length() > 0) {
				sbf.append(" <- ");
				sbf.append(System.getProperty("line.separator"));
			}
			sbf.append(java.text.MessageFormat.format("{0}.{1}() {2}", e.getClassName(), e.getMethodName(),
					e.getLineNumber()));
		}
		LOG.INFO(this, sbf.toString());
		return sbf.toString();
	}


	public boolean vpoolShrink(PaasResponse r, final String computeId, 
			final String vpoolName, final String env, final String host) {

		IaasSchedulableRequest vpoolShrinkRequest = new IaasSchedulableRequest(
				"vpoolshrink",
				r,
				PaasContext.getProperty("iaas.uri") + "vpool/action/shrink",
				computeId,
				"shrinkVPoolResponse"
				) {
			@Override
			protected JSONObject makeRequest() {
				JSONObject request = new JSONObject();
				JSONObject ip = new JSONObject();
				request.put("tier", "APP");
				request.put("vpool", vpoolName);
				request.put("environment", env);
				if (Validator.isIPAddress(host)) {
					ip.put("ipAddress", host);					
				} else {
					ip.put("hostname", host);					
				}
				ip.put("forceDelete", true);
				JSONArray array = new JSONArray();
				array.addAll(Arrays.asList(ip));
				request.put("removeEntry", array);
				request.put("forceDeleteLb", true);

				return request;
			}
		};

		boolean result = vpoolShrinkRequest.perform(OpType.POST);

		if (result) {
			r.setId(vpoolShrinkRequest.getJobId());
		}

		return result;
	}

	public boolean createVpool(PaasResponse r) {

		IaasSchedulableRequest createVpoolRequest = new IaasSchedulableRequest(
				"createvpool",
				r,
				PaasContext.getProperty("iaas.uri") + "pool/action/create",
				"",
				"createVPoolResponse"
				) {
			@Override
			protected JSONObject makeRequest() {
				JSONObject request = new JSONObject();
				request.put("nuggetName", "");

				JSONObject accessPoint = new JSONObject();
				accessPoint.put("tier", "APP");
				accessPoint.put("accessPointFqdn", "");
				accessPoint.put("servicePort", "");
				accessPoint.put("serviceMonitorName", "");

				JSONObject clusterSpec = new JSONObject();
				clusterSpec.put("clusterEnvironment", "");
				clusterSpec.put("existingClusterLabel", "");


				request.put("accessPointSpecification", accessPoint);
				request.put("clusterSpecification", clusterSpec);
				return request;
			}
		};

		boolean result = createVpoolRequest.perform(OpType.POST);

		if (result) {
			r.setId(createVpoolRequest.getJobId());
		}

		return result;
	}

	public boolean removeVpool(PaasResponse r, final String computeId, 
			final String vpoolName, final String env, final String host) {

		IaasSchedulableRequest removeVpoolRequest = new IaasSchedulableRequest(
				"vpoolshrink",
				r,
				PaasContext.getProperty("iaas.uri") + "vpool/action/remove",
				computeId,
				"removeVPoolResponse"
				) {
			@Override
			protected JSONObject makeRequest() {
				JSONObject request = new JSONObject();
				request.put("tier", "APP");
				request.put("vpool", vpoolName);
				request.put("environment", env);
				
				return request;
			}
		};

		boolean result = removeVpoolRequest.perform(OpType.POST);

		if (result) {
			r.setId(removeVpoolRequest.getJobId());
		}

		return result;
	}

	public boolean vclusterShrink(PaasResponse r, final String computeId, 
			final String vclusterName, final String env, final String host, 
			final boolean forcedelete) throws UnsupportedEncodingException {

		IaasSchedulableRequest vpoolShrinkRequest = new IaasSchedulableRequest(
				"vclustershrink",
				r,
				PaasContext.getProperty("iaas.uri") + "cluster/"+
						URLEncoder.encode(vclusterName, "UTF-8")+"/action/shrink",
						computeId,
						"shrinkClusterResponse"
				) {
			@Override
			protected JSONObject makeRequest() {
				JSONObject request = new JSONObject();
				JSONObject ip = new JSONObject();
				request.put("clusterName", vclusterName);
				request.put("environment", env);
				
				if (Validator.isIPAddress(host)) {
					ip.put("ipAddress", host);
				} else {
					ip.put("hostname", host); 
				}
				if (forcedelete) {
					request.put("forceDeleteLb", true);
					ip.put("forceDelete", true);
				}
				JSONArray array = new JSONArray();
				array.addAll(Arrays.asList(ip));
				request.put("entry", array);

				
				return request;
			}
		};

		boolean result = vpoolShrinkRequest.perform(OpType.PUT);

		if (result) {
			r.setId(vpoolShrinkRequest.getJobId());
		}

		return result;
	}

	public boolean deleteVcluster(PaasResponse r, final String computeId, 
			final String vclusterName, final String env, final String host) {

		IaasSchedulableRequest deleteVclusterRequest = new IaasSchedulableRequest(
				"deleteVcluster",
				r,
				PaasContext.getProperty("iaas.uri") + "cluster/action/delete",
				computeId,
				"deleteClusterResponse"
				) {
			@Override
			protected JSONObject makeRequest() {
				JSONObject request = new JSONObject();

				JSONArray array = new JSONArray();
				array.addAll(Arrays.asList(vclusterName));               
				request.put("clusterName", array);
				request.put("environment", env);

				return request;
			}
		};

		boolean result = deleteVclusterRequest.perform(OpType.POST);

		if (result) {
			r.setId(deleteVclusterRequest.getJobId());
		}

		return result;
	}

	public boolean setLBStatus(PaasResponse r, final String lbIP, 
			final String poolname, final String servicename, final String ip, 
			final String port, final boolean enable) throws Exception{  
		RollingTimer rt = Timers.API.copy();
		try {
			rt.start();
			final String authtoken = getAuth();
			if (StringUtils.isBlank(authtoken)) {
				r.getStatus().setStatusCode(PaasStatus.ERROR);
				r.getStatus().setMessage("Failure generating IAAS auth to change lb status " + lbIP);
				LOG.ERROR(this, r.getStatus().getMessage());
				return false;
			}
			final String query = PaasContext.getProperty("iaas.lb.uri") +
					"/" +URLEncoder.encode(lbIP, "UTF-8")+ "/pools/" +URLEncoder.encode(poolname, "UTF-8")+ "/services";
			JSONObject request = new JSONObject();
			JSONArray serviceObj = new JSONArray();
			serviceObj.add(servicename);
			request.put("services", serviceObj);
			request.put("enabled", enable);
			LOG.INFO(this, "IAAS LB Query :" + query);
			LOG.INFO(this, "IAAS LB Request: " + request);
			return getOK(query, authtoken, request, NetworkUtil.OpType.POST);

		} catch (Exception e) {
			Counters.FAILURE.increment();
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.getStatus().setMessage("Failure flexing up:" +
					e.getMessage());
			LOG.ERROR(this, e, "Failure flexing up: ");
		} finally {
			rt.stop();
		}

		return false;
	}

	public boolean resetESX(PaasResponse r, final String computeId, final String host) {

		IaasSchedulableRequest resetESXRequest = new IaasSchedulableRequest(
				"reset",
				r,
				PaasContext.getProperty("iaas.uri") + "hypervisors/"+host+"/action/reset",
				computeId,
				"resetHypervisorResponse"
				) {
			@Override
			protected JSONObject makeRequest() {
				JSONObject request = new JSONObject();
				request.put("forceRemoveVM", true);
				request.put("forceRemoveCluster", true);
				request.put("forceRemovePool", true);
				return request;
			}
		};

		boolean result = resetESXRequest.perform(OpType.POST);

		if (result) {
			r.setId(resetESXRequest.getJobId());
		}

		return result;
	}


	public boolean reimageServer(PaasResponse r, final String fqdn, final String osprofile,
			final String version, final String raidConfig) {

		IaasSchedulableRequest reimageRequest = new IaasSchedulableRequest(
				"reimage",
				r,
				PaasContext.getProperty("iaas.uri") + "servers/"+fqdn+"/action/reimage",
				fqdn,
				"reimageComputeResponse"
				) {
			@Override
			protected JSONObject makeRequest() {
				JSONObject request = new JSONObject();
				request.put("imageProfileName", osprofile);
				request.put("imageProfileVersion", version);
				request.put("raidConfig", raidConfig);
				request.put("formatType", "boot-format");
				return request;
			}
		};

		boolean result = reimageRequest.perform(OpType.POST);

		if (result) {
			r.setId(reimageRequest.getJobId());
		}

		return result;
	}

	public boolean deleteEnvironment(PaasResponse r, final String host, String enviLbl) {

		final String op = "deleteEnvironment";
		RollingTimer rt = Timers.API.copy();
		try {
			rt.start();
			final String authtoken = getAuth();
			if (StringUtils.isBlank(authtoken)) {
				r.getStatus().setStatusCode(PaasStatus.ERROR);
				r.getStatus().setMessage("Failure generating IAAS auth to " + op +
						" host " + host);
				LOG.ERROR(this, r.getStatus().getMessage());
				return false;
			}

			final String query = PaasContext.getProperty("iaas.uri") + "environments/" + enviLbl;
			;
			LOG.INFO(this, "IAAS " + op + " for host " + host + " : " + query);
			JSONObject result = getJSON(query, authtoken, null,
					NetworkUtil.OpType.DELETE);
			return getActionResponse(r, result, op, host, "deleteEnvironmentResponse");
		} catch (Exception e) {
			Counters.FAILURE.increment();
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.getStatus().setMessage("Failure " + op + " via IAAS [" + host + "]: " +
					e.getMessage());
			LOG.ERROR(this, e, "Failure " + op + " via IAAS: " + host);
		} finally {
			rt.stop();
		}
		return false;
	}


	public boolean createEnvironment(PaasResponse r, final String accountName,
			final String cos, final String enviLbl) {

		final String op = "createEnvironment";
		RollingTimer rt = Timers.API.copy();
		try {
			rt.start();
			final String authtoken = getAuth();
			if (StringUtils.isBlank(authtoken)) {
				r.getStatus().setStatusCode(PaasStatus.ERROR);
				r.getStatus().setMessage("Failure generating IAAS auth to " + op +
						" host " + enviLbl);
				LOG.ERROR(this, r.getStatus().getMessage());
				return false;
			}

			final String query = PaasContext.getProperty("iaas.uri") + "environments";
			final JSONObject request = new JSONObject();
			request.put("account", accountName);
			request.put("cos", cos);
			request.put("label", enviLbl);

			request.put("description", "Reparo Test Compute");
			LOG.INFO(this, "IAAS " + op + " for host " + enviLbl + " : " + request);
			JSONObject result = getJSON(query, authtoken, request,
					NetworkUtil.OpType.POST);
			return getActionResponse(r, result, op, enviLbl, "createEnvironmentResponse");
		} catch (Exception e) {
			Counters.FAILURE.increment();
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.getStatus().setMessage("Failure " + op + " via IAAS [" + enviLbl + "]: " +
					e.getMessage());
			LOG.ERROR(this, e, "Failure " + op + " via IAAS: " + enviLbl);
		} finally {
			rt.stop();
		}
		return false;
	}

	public boolean asycnAction(final PaasResponse r, final String host,
			final String op) {

		IaasSchedulableRequest asyncAction = new IaasSchedulableRequest(
				"instanceOperation" + op, r, PaasContext.getProperty("iaas.uri.async")
				+ host +"/action/"+op, host, null) {
			@Override
			protected JSONObject makeRequest() {

				JSONObject request = new JSONObject();
				request.put("hostname", host);
				request.put("action", op);
				return request;
			}
		};

		LOG.INFO(this, "instanceoperation async action url"+PaasContext.getProperty("iaas.uri.async")
				+ host +"/action/"+op);

		boolean result = asyncAction.perform(OpType.POST);
		LOG.INFO(this, "instance operation result : "+result);
		if (result) {
			r.setId(asyncAction.getJobId());
			LOG.INFO(this, "instanceoperation async action response "+asyncAction.getJobId());
		}

		return result;
	}

	private boolean action(final PaasResponse r, final String host, final String op) {

		RollingTimer rt = Timers.API.copy();
		try {
			rt.start();
			final String authtoken = getAuth();
			if (StringUtils.isBlank(authtoken)) {
				r.getStatus().setStatusCode(PaasStatus.ERROR);
				r.getStatus().setMessage("Failure generating IAAS auth to " + op +
						" host " + host);
				LOG.ERROR(this, r.getStatus().getMessage());
				return false;
			}

			final String query = PaasContext.getProperty("iaas.uri") + "servers/action/instance";
			final JSONObject request = new JSONObject();
			request.put("hostname", host);
			request.put("operationType", op);
			LOG.INFO(this, "IAAS " + op + " for host " + host + " : " + request);
			JSONObject result = getJSON(query, authtoken, request,
					NetworkUtil.OpType.POST);
			return getActionResponse(r, result, op, host, "instanceOperationResponse");
		} catch (Exception e) {
			Counters.FAILURE.increment();
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.getStatus().setMessage("Failure " + op + " via IAAS [" + host + "]: " +
					e.getMessage());
			LOG.ERROR(this, e, "Failure " + op + " via IAAS: " + host);
		} finally {
			rt.stop();
		}
		return false;
	}

	public boolean getActionResponse(final PaasResponse r, final JSONObject result, final String op, final String host, 
			final String responseHeader) throws Exception{

		if (!result.containsKey(responseHeader)) {
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.getStatus().setMessage("No response message for IAAS on " + op + " of " + host + " : " + result);
			return false;
		}

		JSONObject resp = (JSONObject)result.get(responseHeader);
		if (!resp.containsKey("ack")) {
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.getStatus().setMessage("No ACK message for IAAS on " + op + " of " + host + " : " + result);
			return false;
		}

		final String ack = resp.getString("ack");
		if ("Success".equalsIgnoreCase(ack)) {
			r.getStatus().setStatusCode(PaasStatus.OK);
			r.getStatus().setMessage(op + " of " + host + " successful");
			return true;
		}

		r.getStatus().setStatusCode(PaasStatus.ERROR);
		if (!resp.containsKey("errorMessage")) {
			r.getStatus().setMessage("No error message for IAAS on " + op + 
					" failure of " + host + " : " + result);
			return false;
		}

		JSONObject errorMessage = resp.getJSONObject("errorMessage");
		if (!errorMessage.containsKey("error")) {
			r.getStatus().setMessage("No error object for IAAS on " + op + 
					" failure of " + host + " : " + result);
			return false;
		}

		Object error = errorMessage.get("error");
		JSONObject errorObj = null;
		if (error instanceof JSONArray) {
			JSONArray errorArr = (JSONArray) error;
			if (errorArr.size() == 0) {
				r.getStatus().setMessage("No error info in the array for IAAS on " + 
						op + " failure of " + host + " : " + result);
				return false;
			}

			errorObj = errorArr.getJSONObject(0);
		} else if (error instanceof JSONObject) {
			errorObj = (JSONObject) error;
		}

		if (errorObj == null) {
			r.getStatus().setMessage("Invalid error type for IAAS on " + op + 
					" failure of " + host + " : " + result);
			return false;
		}

		if (!errorObj.containsKey("errorId")) {
			r.getStatus().setMessage("No error id for IAAS on " + op + 
					" failure of " + host + " : " + result);
			return false;
		}

		r.getStatus().setMessageCode(errorObj.getString("errorId"));
		if (!errorObj.containsKey("message")) {
			r.getStatus().setMessage("No error message for IAAS on " + 
					op + " failure of " + host + " : " + result);
			return false;
		}
		r.getStatus().setMessage(errorObj.getString("message"));
		return false;
	}

	/*
	 ** IAAS Reboot: http://wiki2.arch.ebay.com/display/CLOUD/Instance+operation
	 **
	 ** Request URL:https://cmiaas.vip.ebay.com/cloud/services/v1/IaaSService/servers/action/instance
	 ** Method: POST
	 ** Request Body:
	 **  { "hostname":"<HOSTNAME>", "operationType":"start" }
	 ** Response:
	 **  { "instanceOperationResponse":{ "ack":"Success", "version":"1.0.0", "timestamp":"2012-03-01T01:14:18.779Z" } }
	 */
	public boolean reboot(final PaasResponse r, final String host) {
		if (PaasContext.getBooleanProperty("iaas.instanceoperation.sync", false)) {
			return action(r, host, "reboot");
		} else {
			return asycnAction(r, host, "reboot");
		}
	}

	public boolean instanceOperation(final PaasResponse r, final String host, final String action) {
		return asycnAction(r, host, action);
	}

	@Deprecated   
	public String authenticate(final String userName, final String password) {
		HttpEntity respEntity = null;
		CustomHttpClient client = null;
		try {
			String urlstr = PaasContext.getProperty("iaas.uri") +
					"/user/" + userName + "/token";
			URL url = new URL(urlstr);
			final String host = url.getHost();
			final int port = (url.getPort() > 0) ? url.getPort() : 80;            final String scheme = url.getProtocol();
			final HttpHost httpHost = new HttpHost(host, port, scheme);

			final HttpRequestBase method = new HttpGet(urlstr);
			method.addHeader("X-EBAY-SOA-OPERATION-NAME", "generateToken");
			method.addHeader("X-EBAY-SOA-SECURITY-PASSWORD", password);
			method.addHeader("X-EBAY-SOA-RESPONSE-DATA-FORMAT", "JSON");
			String tfToken = getTfAuth();
			if (StringUtils.isNotBlank(tfToken)) {
				method.addHeader("X-EBAY-TF-AUTHORIZATION", tfToken);
			}

			client = new CustomHttpClient();
			final HttpParams params = client.getParams();
			params.setIntParameter(CoreConnectionPNames.SO_TIMEOUT,
					NetworkUtil.DATA_TIMEOUT);
			params.setIntParameter(CoreConnectionPNames.SO_LINGER,
					NetworkUtil.DATA_TIMEOUT);
			params.setParameter(CoreConnectionPNames.CONNECTION_TIMEOUT,
					NetworkUtil.CONNECT_TIMEOUT);
			params.setLongParameter(ConnManagerPNames.TIMEOUT,
					NetworkUtil.CONNECT_TIMEOUT + 1000);
			final HttpResponse response = client.execute(httpHost, method);
			respEntity = response.getEntity();
			if (response.getStatusLine().getStatusCode() != HttpStatus.SC_OK ||
					respEntity == null) {
				return null;
			}

			JSONObject json = JSONObject.fromObject(EntityUtils.toString(respEntity, "UTF-8"));

			if (json.containsKey("generateTokenResponse")) {
				JSONObject resp = (JSONObject)json.get("generateTokenResponse");
				if (resp.containsKey("ack") &&
						resp.containsKey("token") &&
						"Success".equalsIgnoreCase(resp.getString("ack"))) {
					return resp.getString("token");
				}
			}

			LOG.INFO(this, "Auth failure " + userName + ": " + json);
		} catch (Exception e) {
			LOG.ERROR(this, e, "IaaS Service call GenrateToken failed: " + userName);
		} finally {
			if (respEntity != null) {
				try {
					EntityUtils.consume(respEntity);
				} catch (Exception ioe) {
					//ignore
				}
			}
			if (client != null) {
				try {
					client.cleanup();;
				} catch (Exception ioe) {
					//ignore
				}
			}
		}

		return null;
	}

	public JSONObject getJSON(String query, String authToken, JSONObject request, OpType optype )
			throws Exception
			{
		StringEntity httpEntity = null;
		if (request != null){          
			httpEntity = new StringEntity(request.toString(), "UTF-8");        
			httpEntity.setContentType("application/json");
		}
		int tries = 0;
		do {
			if (tries > 0) {
				try {
					Thread.sleep(RETRY_SEC * 1000);
				} catch (Exception e) {
					//ignore
				}
			}
			tries++;

			try {
				String resp=null;
				String tfToken = getTfAuth();
				if (m_useKeystoneToken) {
					resp = NetworkUtil.perform(query, httpEntity,
							optype, null, null, null, authToken,
							tfToken, null, NetworkUtil.IAAS_TIMEOUT, true);
				} else {
					resp = NetworkUtil.perform(query, httpEntity,
							optype, null, null, authToken, null,
							tfToken, null, NetworkUtil.IAAS_TIMEOUT, true);
				}
				
				try {
					String sql = String.format("insert into reparo_iaas_api_log (url, type, payload, response) values ('%s','%s','%s','%s')", query, optype.toString(), request.toString(), resp);            		
        			DBAccess.updateNewDB2(sql);
            	}catch(Exception ignore) {}
				
				if (!StringUtils.isBlank(resp)) {
					return JSONObject.fromObject(resp);
				}
			} catch (Exception se) {
				if (tries > RETRIES) {
					throw se;
				} else {
					LOG.WARN(this, se, "Failure quering IAAS, retrying: " + query);
				}
			}
		} while (tries <= RETRIES && optype == NetworkUtil.OpType.GET);

		throw new Exception("Network request to IAAS failed after " + RETRIES + " retries");
			}


	private boolean getOK(String query, String authToken, JSONObject request, OpType optype )
			throws Exception
			{
		StringEntity httpEntity = null;
		if (request != null){          
			httpEntity = new StringEntity(request.toString(), "UTF-8");        
			httpEntity.setContentType("application/json");
		}
		int tries = 0;
		do {
			if (tries > 0) {
				try {
					Thread.sleep(RETRY_SEC * 1000);
				} catch (Exception e) {
					//ignore
				}
			}
			tries++;

			try {
				String tfToken = getTfAuth();
				if (m_useKeystoneToken) {
					return NetworkUtil.performOK(query, httpEntity,
							optype, null, null, null, authToken,
							tfToken, null, NetworkUtil.IAAS_TIMEOUT, true);
				}
				return NetworkUtil.performOK(query, httpEntity,
						optype, null, null, authToken, null,
						tfToken, null, NetworkUtil.IAAS_TIMEOUT, true);
			} catch (Exception se) {
				if (tries > RETRIES) {
					throw se;
				} else {
					LOG.WARN(this, se, "Failure quering IAAS, retrying: " + query);
				}
			}
		} while (tries <= RETRIES && optype == NetworkUtil.OpType.GET);

		throw new Exception("Network request to IAAS failed after " + RETRIES + " retries");
			}

	public synchronized String getAuth() {
		m_useKeystoneToken = PaasContext.getBooleanProperty("iaas.auth.usekeystone", true);
		if (!m_useKeystoneToken) {
			Calendar c = Calendar.getInstance();
			long now = c.getTime().getTime() / 1000;
			if (m_authToken == null || m_lastAuth + PaasContext.getIntProperty("iaas.auth.timeout", 3600) < now) {
				final String username = PaasContext.getProperty("iaas.auth.username");
				final String password = PaasContext.getProperty("iaas.auth.password");
				try {
					final String authToken = authenticate(username, password);
					if (authToken != null) {
						LOG.INFO(this, "Generated IAAS auth token service changes: " + username);
						m_authToken = authToken;
						m_lastAuth = now;
					} else {
						LOG.ERROR(this, "Failed generating IAAS Admin Token: " + username +
								(m_authToken != null ? " [using old token]" : " [no old token]"));
					}
				} catch (Exception e) {
					LOG.ERROR(this, "Failed generating IAAS Admin Token: " + username +
							(m_authToken != null ? " [using old token]" : " [no old token]"));
				}
			}
			return m_authToken;
		}
		return null;
		//return AuthManager.getInstance().getAuthToken();		
	}

	private String getTfAuth() {
		try {
			TrustFabricClient tfClient = TrustFabricClientFactory.getInstance();
			if (tfClient.isTokenAvailable()) {
				return tfClient.getTokenWithBearerPrefix("zebraprod");
			}
			LOG.ERROR(this, "IAAS TrustFabric token is unavailable");
		} catch (Exception e) {
			LOG.ERROR(e, "Failed generating IAAS TrustFabric token: " + e.getMessage());
		}
		return null;
	}

	public String performWithAuth(String query, HttpEntity httpEntity, OpType optype,
			int timeout, boolean retry) throws Exception {
		return performWithAuth(query, httpEntity, optype, getAuth(), timeout, retry);
	}

	public String performWithAuth(String query, HttpEntity httpEntity, OpType optype,
			String authToken, int timeout, boolean retry) throws Exception {
		String tfToken = getTfAuth();
		if (m_useKeystoneToken) {
			return NetworkUtil.perform(query, httpEntity, optype, null, null, null,
					authToken, tfToken, null, timeout, retry);
		}
		return NetworkUtil.perform(query, httpEntity, optype, null, null, authToken,
				null, tfToken, null, timeout, retry);
	}

	public boolean decommissionEnvironment(PaasResponse r, String environment) {
		RollingTimer rt = Timers.API.copy();
		try {
			rt.start();
			final String authtoken = getAuth();
			if (StringUtils.isBlank(authtoken)) {
				r.getStatus().setStatusCode(PaasStatus.ERROR);
				r.getStatus().setMessage("Failure generating IAAS auth to unregister asset");
				LOG.ERROR(this, r.getStatus().getMessage());
				return false;
			}
			final String query = PaasContext.getProperty("iaas.uri") +
					"environments/"+environment;
			JSONObject result = getJSON(query, authtoken, null, NetworkUtil.OpType.DELETE);
			return getActionResponse(r, result, environment, environment, "deleteEnvironmentResponse");
		} catch (Exception e) {
			Counters.FAILURE.increment();
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.getStatus().setMessage("Exception occured while decommissioning environment:" +
					e.getMessage());
			LOG.ERROR(this, e, "Exception occured while decommissioning environment:"+environment);
		} finally {
			rt.stop();
		}

		return false;
	}



	public boolean getJobIdFromResponse(String responseHeader, String operation, String computeId, JSONObject result, PaasResponse r) {
		if (!result.containsKey(responseHeader)) {
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.getStatus().setMessage("No response message from IAAS on " + operation + " for compute " +
					computeId + " : " + result);
			return false;
		}
		JSONObject resp = result.getJSONObject(responseHeader);

		if (!resp.containsKey("ack")) {
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.getStatus().setMessage("No ack from IAAS on " + operation + " for compute " + computeId +
					" : " + result);
			return false;
		}
		String ack = resp.getString("ack");

		if (!"Success".equalsIgnoreCase(ack)) {
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.getStatus().setMessage("Ack failure from IAAS on " + operation + " for compute " + computeId +
					" : " + result);
			return false;
		}

		if (!resp.containsKey("jobStatus")) {
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.getStatus().setMessage("No jobStatus from IAAS on " + operation + " for compute " + computeId +
					" : " + result);
			return false;
		}
		JSONObject jobStatus = resp.getJSONObject("jobStatus");

		if (!jobStatus.containsKey("jobId")) {
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.getStatus().setMessage("No jobId from IAAS on " + operation + " for compute " + computeId +
					" : " + result);
			return false;
		}
		JSONObject jobIdObj = jobStatus.getJSONObject("jobId");

		if (!jobIdObj.containsKey("id")) {
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.getStatus().setMessage("No job id from IAAS on " + operation + " for compute " + computeId +
					" : " + result);
			return false;
		}
		r.setId(jobIdObj.getString("id"));
		r.getStatus().setStatusCode(PaasStatus.OK);
		r.getStatus().setMessage("IAAS operation on " + operation + " for compute " + computeId +
				" scheduled successfully. JobId: " + jobIdObj.getString("id"));
		return true;
	}

	public boolean flexup(PaasResponse r, String host) {
		RollingTimer rt = Timers.API.copy();
		try {
			rt.start();
			final String authtoken = getAuth();
			if (StringUtils.isBlank(authtoken)) {
				r.getStatus().setStatusCode(PaasStatus.ERROR);
				r.getStatus().setMessage("Failure generating IAAS auth to flexup host " + host);
				LOG.ERROR(this, r.getStatus().getMessage());
				return false;
			}
			final String query = PaasContext.getProperty("iaas.uri") +
					"servers/action/reimage";
			final JSONObject request = new JSONObject();
			request.put("fqdn", host);

			JSONObject result = getJSON(query, authtoken, request, NetworkUtil.OpType.PUT);
			if (result.containsKey("links")) {
				JSONObject resp = (JSONObject)result.get("links");
				if (resp.containsKey("href")) {
					final String ack = resp.getString("href");
					r.setId(ack);
					return true;
				} else {
					r.getStatus().setStatusCode(PaasStatus.ERROR);
					r.getStatus().setMessage("No ACK message from PAAS on flexup: " + result);
					return false;
				}
			} else {
				r.getStatus().setStatusCode(PaasStatus.ERROR);
				r.getStatus().setMessage("No response message from PAAS on flexup: " + result);
				return false;
			}
		} catch (Exception e) {
			Counters.FAILURE.increment();
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.getStatus().setMessage("Failure flexing up:" +
					e.getMessage());
			LOG.ERROR(this, e, "Failure flexing up: ");
		} finally {
			rt.stop();
		}

		return false;
	}

	private abstract class IaasSchedulableRequest {

		private final String operation;
		private final PaasResponse r;
		private final String query;
		private final String computeId;
		private final String responseHeader;

		private String jobId;

		protected IaasSchedulableRequest(
				String operation,
				PaasResponse r,
				String query,
				String computeId,
				String responseHeader
				) {
			this.operation = operation;
			this.r = r;
			this.query = query;
			this.computeId = computeId;
			this.responseHeader = responseHeader;
		}

		public String getJobId() {
			return jobId;
		}

		public boolean perform(OpType opType) {

			RollingTimer rt = Timers.API.copy();
			try {
				rt.start();
				String authToken = getAuth();
				if (StringUtils.isBlank(authToken)) {
					r.getStatus().setStatusCode(PaasStatus.ERROR);
					r.getStatus().setMessage("Failure generating IAAS auth to " + operation + " : "+ computeId);
					LOG.ERROR(this, r.getStatus().getMessage());
					return false;
				}

				JSONObject request = makeRequest();

				LOG.INFO(this, "IAAS " + operation + " for compute " + computeId + " : " + query);
				LOG.INFO(this, "IAAS " + operation + " for compute " + computeId + " : " + request);
				JSONObject result = getJSON(query, authToken, request, opType);

				if (StringUtils.isNotBlank(responseHeader)) {

					if (!result.containsKey(responseHeader)) {
						r.getStatus().setStatusCode(PaasStatus.ERROR);
						r.getStatus().setMessage("No response message from IAAS on " + operation + " for compute " +
								computeId + " : " + result);
						return false;
					}
					JSONObject resp = result.getJSONObject(responseHeader);

					if (!resp.containsKey("ack")) {
						r.getStatus().setStatusCode(PaasStatus.ERROR);
						r.getStatus().setMessage("No ack from IAAS on " + operation + " for compute " + computeId +
								" : " + result);
						return false;
					}
					String ack = resp.getString("ack");

					if (!"Success".equalsIgnoreCase(ack)) {
						r.getStatus().setStatusCode(PaasStatus.ERROR);
						r.getStatus().setMessage("Ack failure from IAAS on " + operation + " for compute " + computeId +
								" : " + result);
						return false;
					}

					if (!resp.containsKey("jobStatus") && !resp.containsKey("href")) {
						r.getStatus().setStatusCode(PaasStatus.ERROR);
						r.getStatus().setMessage("No jobStatus from IAAS on " + operation + " for compute " + computeId +
								" : " + result);
						return false;
					}
					if(resp.containsKey("href")) {
						String href = resp.getString("href");
						String[] urlsplit = href.split("IaaSService/job/");
						if(urlsplit.length == 2) {
							jobId = urlsplit[1];
						} else {
							r.getStatus().setStatusCode(PaasStatus.ERROR);
							r.getStatus().setMessage("No job id in href attribute from IAAS on " + operation + " for compute " + computeId +
									" : " + result);
							return false;
						}
					} else {
						JSONObject jobStatus = resp.getJSONObject("jobStatus");

						if (!jobStatus.containsKey("jobId")) {
							if (jobStatus.containsKey("executionStatus") &&
									"COMPLETED".equalsIgnoreCase(jobStatus.getString("executionStatus"))) {
								r.getStatus().setStatusCode(PaasStatus.OK);
								r.getStatus().setMessage("IAAS operation on " + operation + " for compute " + computeId + " completed successfully; no job created.");
								jobId = "COMPLETED";
								return true;
							}

							r.getStatus().setStatusCode(PaasStatus.ERROR);
							r.getStatus().setMessage("No jobId from IAAS on " + operation + " for compute " + computeId +
									" : " + result);
							return false;
						}
						JSONObject jobIdObj = jobStatus.getJSONObject("jobId");

						if (!jobIdObj.containsKey("id")) {
							r.getStatus().setStatusCode(PaasStatus.ERROR);
							r.getStatus().setMessage("No job id from IAAS on " + operation + " for compute " + computeId +
									" : " + result);
							return false;
						}
						jobId = jobIdObj.getString("id");
					}
				} else {
					if (!result.containsKey("status")) {
						r.getStatus().setStatusCode(PaasStatus.ERROR);
						r.getStatus().setMessage("No status from IAAS on " + operation + " for compute " + computeId +
								" : " + result);
						return false;
					}
					if (!result.containsKey("jobId")) {
						r.getStatus().setStatusCode(PaasStatus.ERROR);
						r.getStatus().setMessage("No jobid from IAAS on " + operation + " for compute " + computeId +
								" : " + result);
						return false;
					}
					jobId = result.getString("jobId");
					LOG.INFO(this, "instanceoperation job id - " + jobId);
				}

				r.getStatus().setStatusCode(PaasStatus.OK);
				r.getStatus().setMessage("IAAS operation on " + operation + " for compute " + computeId +
						" scheduled successfully. JobId: " + jobId);

				return true;
			} catch (Exception e) {
				Counters.FAILURE.increment();
				r.getStatus().setStatusCode(PaasStatus.ERROR);
				r.getStatus().setMessage("Failure " + operation + " via IAAS [" + computeId + "]: " + e.getMessage());
				LOG.ERROR(this, e, "Failure " + operation + " via IAAS: " + computeId);
				return false;
			} finally {
				rt.stop();
			}
		}

		protected abstract JSONObject makeRequest();
	}

	public String getCompliance(final String osprofile) {
		if (StringUtils.isBlank(osprofile) || "n/a".equalsIgnoreCase(osprofile)) {
			return "unknown";
		} else if(osprofile.indexOf("0.0.7") >= 0) {
			return Boolean.toString(false);
		} else {
			return Boolean.toString(true);
		}
	}

	public boolean isBlessedProfile(final String osprofile) {
		if (m_profileSet == null || 
				StringUtils.isBlank(osprofile) || 
				!m_profileSet.contains(osprofile)) {
			return false;
		}
		return true;
	}

	public EntityResult osProfiles(boolean forceReload, boolean waitReload) {
		Calendar c = Calendar.getInstance();
		long now = c.getTime().getTime() / 1000;
		if (!waitReload) {
			return m_profiles;
		}

		if (m_profiles == null || 
				forceReload ||
				m_lastProfiles + PaasContext.getIntProperty("iaas.osprofiles.timeout", 3600) < now) {
			try {
				String resp = null;
				String authToken = getAuth();
				String tfToken = getTfAuth();
				if (m_useKeystoneToken) {
					resp = NetworkUtil.perform(PaasContext.getProperty("iaas.osprofiles.uri"),
							null, NetworkUtil.OpType.GET, null, null, null, authToken,
							tfToken, null, NetworkUtil.CHECK_TIMEOUT, true);
				} else {
					resp = NetworkUtil.perform(PaasContext.getProperty("iaas.osprofiles.uri"),
							null, NetworkUtil.OpType.GET, null, null, authToken, null,
							tfToken, null, NetworkUtil.CHECK_TIMEOUT, true);
				}
				if (!StringUtils.isBlank(resp)) {
					JSONObject json = JSONObject.fromObject(resp);
					EntityResult profiles = IaasUtil.marshallOsProfiles(json);
					if (profiles != null && profiles.getTotalNum() > 0) {
						m_profiles = profiles;
						HashSet<String> profileSet = new HashSet<String>();
						for (Entity e : m_profiles.getResult()) {
							profileSet.add(e.getName() + " " + e.get("version"));
						}
						m_profileSet = profileSet;
						m_lastProfiles = now;
						LOG.INFO(this, "OS Profiles loaded: " + profileSet.size());
					}
				}
			} catch (Exception e) {
				LOG.ERROR(this, "Error Marshalling the IAAS OS PROFILES " +  e.getMessage());
			}
		}
		return m_profiles;
	}

	public boolean removeReservedResource(PaasResponse r, final String assetId,
			String rrName) {
		IaasSchedulableRequest removeRR = new IaasSchedulableRequest(
				"remove RR",
				r,
				PaasContext.getProperty("iaas.uri") + "reservedresource/" + rrName + "/action/removeassets",
				assetId, "removeAssetsResponse") {@
			Override
			protected JSONObject makeRequest() {
					JSONObject request = new JSONObject();
					request.put("assets", assetId);
					return request;
				}
		};

		boolean result = removeRR.perform(OpType.POST);
		if (result) {
			r.setId(removeRR.getJobId());
		}
		return result;
	}
}
