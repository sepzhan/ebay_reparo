package com.ebay.cloud.reparo.paas;

import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.List;

import org.apache.commons.lang.StringUtils;
import org.apache.http.HttpEntity;
import org.apache.http.NameValuePair;
import org.apache.http.client.entity.UrlEncodedFormEntity;
import org.apache.http.entity.StringEntity;
import org.apache.http.message.BasicNameValuePair;
import org.aspectj.org.eclipse.jdt.internal.core.search.processing.JobManager;

import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.iaas.IaasManager;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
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

public class PaasManager
{
	private static PaasManager s_instance = null;
	private static Initializable s_initializable = null;
	private static final int RETRY_SEC = PaasContext.getIntProperty("paas.retrySec", 20);
	private static final int RETRIES = PaasContext.getIntProperty("paas.retries", 3);
	private volatile long m_lastAuth = 0;
	private volatile String m_authToken = null;

	public static PaasManager getInstance() {
		if (s_instance == null) {
			getInitializable();
		}
		if (s_instance == null) {
			LOG.FATAL(PaasManager.class, Thread.currentThread().getStackTrace(),
					"Paas manager is not initialized!");
		}
		return s_instance;
	}

	// Used with unit tests only!
	public static void setInstance(PaasManager iaasManager) {
		s_instance = iaasManager;
	}

	public static synchronized Initializable getInitializable() {
		if (s_initializable == null) {
			BaseInitializable initializable = new BaseInitializable() {
				protected void initialize(final InitializationContext context) {
					s_instance = new PaasManager();
				}
				protected void shutdown(final InitializationContext context) {
					s_initializable = null;
				}
			};
			s_initializable = initializable;
			return s_initializable;
		}
		return s_initializable;
	}

	public PaasManager() {
		LOG.INFO(this, "PaasManager initialized.");
	}

	public boolean checkIfVMOnlyApp(PaasResponse r, final String topology) throws Exception{

		/*if(StringUtils.isBlank(topology)){
			LOG.ERROR(this, "Topology string empty");
			throw new Exception("Empty string passed for topology");
		}
		String[] parts = topology.split(":");
		if(parts.length != 2){
			LOG.ERROR(this, "Topology string not appropariate: " + topology);
			throw new Exception("Topology string not appropariate "+topology);
		}

		String topo = parts[0];
		String envi = parts[1];
		String query = PaasContext.getProperty("paas.rest.uri")+"/environments/"+envi+
				"/topologies/"+topo; 

		try {
			final String authtoken = getAuth();
			if (StringUtils.isBlank(authtoken)) {
				r.getStatus().setStatusCode(PaasStatus.ERROR);
				r.getStatus().setMessage("Failure generating IAAS auth to query if app is vm-only");
				LOG.ERROR(this, r.getStatus().getMessage());
				return false;
			}

			JSONObject result = getJSON(query, authtoken, null, NetworkUtil.OpType.GET, false);
			if(result != null){
				if(result.containsKey("attributes")){
					JSONObject attributes = result.getJSONObject("attributes");
					if(attributes !=null && attributes.containsKey("topologyType")){
						if("vmonly".equalsIgnoreCase(attributes.getString("topologyType"))){
							return true;
						}
					}
				}
			}

		} catch(Exception e){
			LOG.ERROR(this, "Failed identifying the app as vm-only app: "+query);
		}

		 */
		//always return false, todo evaluate we need it or not
		return false;
	}


	public boolean flexup(PaasResponse r, final String datacenterDetails, String envi, 
			final String appLbl, String appServiceId, final boolean isOpenStratus) throws Exception{

		final String query = PaasContext.getProperty("paas.rest.uri")+
				"/v1/appservices/"+getAppseriviceIdInQuery(envi,appLbl, appServiceId)+"/actions/flexup";

		PaasSchedulableRequest flexupRequest=new  PaasSchedulableRequest(
				"flexup",
				r,
				query,
				datacenterDetails,
				false,
				OpType.POST
				){
			@Override
			protected Object makeRequest() {
				String[] dc = datacenterDetails.split("-");
				if (dc.length != 2) {
					r.getStatus().setStatusCode(PaasStatus.ERROR);
					r.getStatus().setMessage("No datacenter details found in PAAS response: " + datacenterDetails);
					return false;
				}
				String[] datacenter = dc[0].split(",");
				String[] datacenterCount = dc[1].split(",");
				int count=0;
				JSONArray requestArray = new JSONArray();
				for(int i=0; i< datacenter.length; i++){
					count=Integer.parseInt(datacenterCount[i]);
					if (count>0){
						JSONObject request = new JSONObject();
						request.put("region",datacenter[i]);
						request.put("total", count);
						requestArray.add(request);
					}
				}
				LOG.DEBUG(this, "dc details:"+requestArray.toString());
				return requestArray;
			}
		};
		return flexupRequest.perform();
	}
	
	public boolean getJobDetails(PaasResponse r, String jobId) throws Exception {
		String jobUrl = getPaasJobDetailUrl(jobId);
		final String sessionid = getAuth();
		JSONObject result = getJSON(jobUrl, sessionid, null, NetworkUtil.OpType.GET,false);
		if(result.containsKey("status")){
			JSONObject resultStatus = result.getJSONObject("status");	
			if(resultStatus.containsKey("status") && resultStatus.get("status").equals("OK")) {
				if(result.containsKey("result") && result.getJSONObject("result").containsKey("result")) {
					JSONArray resultContent = result.getJSONObject("result").getJSONArray("result");
					if(resultContent != null && resultContent.size() > 0 && resultContent.getJSONObject(0).containsKey("executionStatus")) {
						return resultContent.getJSONObject(0).get("executionStatus").equals("COMPLETED") ||
							   resultContent.getJSONObject(0).get("executionStatus").equals("ERROR") ||
							   resultContent.getJSONObject(0).get("executionStatus").equals("CANCELLED") ||
                               resultContent.getJSONObject(0).get("executionStatus").equals("WARNING");
					}
				}
			}
			
		}
		r.getStatus().setStatusCode(PaasStatus.ERROR);
		return false;
	}

	public boolean getZebraJobStatus(PaasResponse r, String jobId) throws Exception {		
		final String query = PaasContext.getProperty("zebra.rest.uri")+
				"/v2/requests/"+jobId+"/instanceoperation/status";
		
		JSONObject result = getJSON(query, null, null, NetworkUtil.OpType.GET,false);
		
		if (result.containsKey("status")) {
			String statusMessage = result.getString("status");			

			JSONObject re = result.getJSONObject("results");
			if(re.keys().hasNext()) {
				re = result.getJSONObject("results").getJSONObject(re.keys().next().toString());
			}
			String executionStatus = re.getString("operationStatus");
			
			if ("COMPLETED".equalsIgnoreCase(executionStatus)) {
				r.setStatusMessage(PaasStatus.OK, statusMessage);
			} else if ("ERRORED".equalsIgnoreCase(executionStatus) || "FAILED".equalsIgnoreCase(executionStatus)
					|| "CANCELLED".equalsIgnoreCase(executionStatus) || "PAUSED".equalsIgnoreCase(executionStatus)) {
				r.setStatusMessage(PaasStatus.ERROR,statusMessage);
			} else {
				r.setStatusMessage(PaasStatus.INPROGRESS, statusMessage);
			}
			return true;
		}

		
		r.getStatus().setStatusCode(PaasStatus.ERROR);
		return false;
	}
	public boolean getJobStatus(PaasResponse r, String jobId) throws Exception {		
		String jobUrl=getPaasJobUrl(jobId);
		JSONObject result = getJSON(jobUrl, null, null, NetworkUtil.OpType.GET,false);
		
		if (result.containsKey("executionStatus")) {
			String executionStatus = result.getString("executionStatus");			

			String statusMessage = "";
			if (result.containsKey("error")) {
				JSONObject error = result.getJSONObject("error");
				statusMessage = error.containsKey("message") ? error.getString("message") : "";
			}
			statusMessage = statusMessage.isEmpty() && result.containsKey("statusMessage") ? result.getString("statusMessage") : statusMessage;
			if ("COMPLETED".equals(executionStatus)) {
				r.setStatusMessage(PaasStatus.OK, statusMessage);
			} else if ("ERRORED".equals(executionStatus) || "FAILED".equals(executionStatus)
					|| "CANCELLED".equals(executionStatus) || "PAUSED".equals(executionStatus)) {
				r.setStatusMessage(PaasStatus.ERROR,statusMessage);
			} else {
				r.setStatusMessage(PaasStatus.INPROGRESS, statusMessage);
			}
			return true;
		}

		/*  if (result.containsKey("executionStatus")) {
            String executionStatus = result.getString("executionStatus");
            if ("COMPLETED".equals(executionStatus)){
                if (result.containsKey("result")) {
                    String completedString = result.getString("result");
                    JSONObject completedresult = JSONObject.fromObject(completedString);
                    if (completedresult.containsKey("generalInfo")) {
                        JSONObject generalinfo = completedresult.getJSONObject("generalInfo");
                        if (generalinfo.containsKey("flexup")) {
                            JSONArray flexup = generalinfo.getJSONArray("flexup");
                            JSONObject flexupfirstObj = (JSONObject) flexup.get(0);
                            if (flexupfirstObj.containsKey("effectedServerNodes")) {
                                JSONArray effectiveNodesArray = flexupfirstObj.getJSONArray("effectedServerNodes");   
                                ArrayList<String> flexupNodes = new ArrayList<String>();
                                for (int i=0; i<effectiveNodesArray.size(); i++) {
                                    flexupNodes.add((String) effectiveNodesArray.get(i));
                                }                                
                                LOG.DEBUG(this, "Flexedup nodes:"+StringUtils.join(flexupNodes, ","));
                                r.setId(StringUtils.join(flexupNodes, ","));
                            }                           
                        }
                    }
                }
                r.getStatus().setStatusCode(PaasStatus.OK);
                r.getStatus().setMessage("Job successful");
            } else if ("PAUSED".equals(executionStatus) || "ERRORED".equals(executionStatus) || "FAILED".equals(executionStatus) || "CANCELLED".equals(executionStatus)){
                r.getStatus().setStatusCode(PaasStatus.ERROR);
                r.getStatus().setMessage("Job failed:"+result.getString("statusMessage"));
            } else {
                r.getStatus().setStatusCode(PaasStatus.INPROGRESS);
                r.getStatus().setMessage("Job in progress");
            }
            return true;
         }*/
		r.getStatus().setStatusCode(PaasStatus.ERROR);
		return false;
	}
	
	
	public boolean getAltusProvisionApiJobStatus(PaasResponse r, String jobId) throws Exception {		
		String jobUrl=getAltusProvisionApiJobUrl(jobId);
		JSONObject result = getJSON(jobUrl, null, null, NetworkUtil.OpType.GET,false);
		
		if (result.containsKey("executionStatus")) {
			String executionStatus = result.getString("executionStatus");			

			String statusMessage = "";
			if (result.containsKey("error")) {
				JSONObject error = result.getJSONObject("error");
				statusMessage = error.containsKey("message") ? error.getString("message") : "";
			}
			statusMessage = statusMessage.isEmpty() && result.containsKey("statusMessage") ? result.getString("statusMessage") : statusMessage;
			if ("COMPLETED".equals(executionStatus)) {
				r.setStatusMessage(PaasStatus.OK, statusMessage);
			} else if ("ERRORED".equals(executionStatus) || "FAILED".equals(executionStatus)
					|| "CANCELLED".equals(executionStatus) || "PAUSED".equals(executionStatus)) {
				r.setStatusMessage(PaasStatus.ERROR,statusMessage);
			} else {
				r.setStatusMessage(PaasStatus.INPROGRESS, statusMessage);
			}
			return true;
		}

		r.getStatus().setStatusCode(PaasStatus.ERROR);
		return false;
	}

	public JSONObject getJSON(String query, String sessionid, Object request, OpType optype, boolean deleteOperation )
			throws Exception
			{
		HttpEntity httpEntity = null;
		HashMap<String, String> headerHashMap = null;
		if(request != null && (request instanceof JSONObject || request instanceof JSONArray) ){          
			StringEntity stEntity = new StringEntity(request.toString(), "UTF-8");
			stEntity.setContentType("application/json");
			httpEntity = stEntity;           
		} else if (request != null && request instanceof ArrayList){
			
			UrlEncodedFormEntity entity = null;
			entity = new UrlEncodedFormEntity((ArrayList<NameValuePair>)request, "UTF-8");
			entity.setContentType("application/x-www-form-urlencoded");
			httpEntity = entity;
			
		} else if (request == null) {
			
		} else {
			throw new Exception("Wrong input request to PAAS");
		}

		if(deleteOperation) {
			headerHashMap = new HashMap<String,String>();
			headerHashMap.put("Operation", "allowDelete,forceDeleteLb");
			headerHashMap.put("forceDecom", "true");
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
				NetworkResponse resp = NetworkUtil.performCMPaas(query, httpEntity,
						optype, sessionid,
						NetworkUtil.POST_TIMEOUT, false, headerHashMap);
				if (resp == null) {
					throw new Exception("Network request to CLAW failed, no HTTP response.");
				}

				String respBody = resp.getBody();
				if (!StringUtils.isBlank(respBody)) {
					LOG.DEBUG(this, "Resp:"+respBody);
					return JSONObject.fromObject(respBody);
				}
			} catch (Exception se) {
				if (tries > RETRIES) {
					throw se;
				} else {
					LOG.WARN(this, se, "Failure quering PAAS, retrying: " + query);
				}
			}
		} while (tries <= RETRIES && optype == NetworkUtil.OpType.GET);       
		throw new Exception("Network request to PAAS failed after " + RETRIES + " retries");
			}

	public JSONArray getJSONArray(String query, Object request, OpType optype)
		throws Exception
	{
		HttpEntity httpEntity = null;
		HashMap<String, String> headerHashMap = null;
		if(request != null && (request instanceof JSONObject || request instanceof JSONArray) ){          
			StringEntity stEntity = new StringEntity(request.toString(), "UTF-8");
			stEntity.setContentType("application/json");
			httpEntity = stEntity;           
		} else if (request == null) {
			
		} else {
			throw new Exception("Wrong input request to PAAS");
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
				NetworkResponse resp = NetworkUtil.performCMPaas(query, httpEntity,
						optype, null, NetworkUtil.POST_TIMEOUT, false, headerHashMap);
				if (resp == null) {
					throw new Exception("Network request to PAAS failed, no HTTP response.");
				}
				String respBody = resp.getBody();
				if (!StringUtils.isBlank(respBody)) {
					LOG.DEBUG(this, "Resp:"+respBody);
					return JSONArray.fromObject(respBody);
				}
			} catch (Exception se) {
				if (tries > RETRIES) {
					throw se;
				} else {
					LOG.ERROR(this, se, "Failure quering PAAS, retrying: " + query);
				}
			}
		} while (tries <= RETRIES && optype == NetworkUtil.OpType.GET);       
			
		throw new Exception("Network request to PAAS failed after " + RETRIES + " retries");
	}
	
	public boolean flexdown(PaasResponse r, String envi, String appLbl, String appServiceId, final String fqdn) throws Exception {

		final String query = PaasContext.getProperty("paas.rest.uri")+
				"/v1/appservices/"+getAppseriviceIdInQuery(envi,appLbl, appServiceId)+"/actions/remove";

		PaasSchedulableRequest flexdownRequest=new  PaasSchedulableRequest(
				"flexdown",
				r,
				query,
				fqdn,
				true,
				OpType.POST
				){
			@Override
			protected Object makeRequest() {
				JSONArray targetString = new JSONArray();
				LOG.DEBUG(this, "target:"+fqdn);
				String[] targetsArray = fqdn.split(",");
				if (targetsArray.length > 1) {
					for (String targetSplit : targetsArray) {
						if (StringUtils.isNotBlank(targetSplit)) {
							targetString.add(targetSplit);
						}                   
					}
				} else {
					targetString.add(fqdn);
				}

				//String targetString = "{\""+target+"\"}";
				LOG.DEBUG(this, "Flex down targets:"+targetString.toString());
				LOG.DEBUG(this, "Flex down url:"+query);
				return targetString;
			}
		};
		return flexdownRequest.perform();

	}
	
	
	public boolean rebootvm(PaasResponse r, String envi, String appLbl, String appServiceId, final String ip) throws Exception {

		try {
			appLbl = StringUtils.replaceOnce(appLbl, "-app", "-topo");
			appServiceId = StringUtils.replaceOnce(appServiceId, "-app", "-topo");
		}catch(Exception ignore) {};

		final String query = PaasContext.getProperty("zebra.rest.uri","https://zebra.vip.ebay.com")+
				"/v2/topologies/"+getAppseriviceIdInQueryWithoutEncode(envi,appLbl, appServiceId)+"/instanceoperation";

		PaasSchedulableRequest rebootvmRequest=new  PaasSchedulableRequest(
				"rebootvm",
				r,
				query,
				ip,
				false,
				OpType.PUT
				){
			@Override
			protected Object makeRequest() {
				JSONObject request = new JSONObject();
				JSONArray hostnames = new JSONArray();
				hostnames.add(ip);
				request.put("hostnames", hostnames);
				request.put("action", "reset");
				return request;
			}
		};
		return rebootvmRequest.perform();

	}
	
	
	public boolean rebootpdlcvm(PaasResponse r, final String cluster, final String podName, final String appServiceId, final String namespace, final String requestor) throws Exception {
		final String query = PaasContext.getProperty("tess.pdlc.rest.uri","https://altusprovapi.vip.ebay.com/v2/pod/container/restart");
		
		final String app = StringUtils.substringBefore(appServiceId, "-");
		PaasSchedulableRequest rebootvmRequest=new  PaasSchedulableRequest(
				"rebootpdlcvm",
				r,
				query,
				podName,
				false,
				OpType.PUT
				){
			@Override
			protected Object makeRequest() {
				JSONObject request = new JSONObject();
				request.put("additionalProps", new JSONObject());				
				request.put("appserviceId", appServiceId);
				request.put("container", "app");
				request.put("namespace", namespace);								
				JSONObject podInfo = new JSONObject();
				podInfo.put("cluster", cluster);
				podInfo.put("name", podName);
				JSONArray podInfoGroup = new JSONArray();
				podInfoGroup.add(podInfo);
				JSONArray podInfoGroups = new JSONArray();
				podInfoGroups.add(podInfoGroup);
				request.put("podInfoGroups", podInfoGroups);
				request.put("requestor", requestor);					
				request.put("threshold", 1);							

				return request;
				
			}
		};
		return rebootvmRequest.perform();

	}
	
	
	public boolean checkLom(final String appServiceId) throws Exception {
		
		boolean isLom = false;
		try {        	
			final String query = PaasContext.getProperty("paas.rest.uri")
			+"/v1/appservices/"+URLEncoder.encode(appServiceId, "UTF-8");
			JSONObject jo = new PaasManager().getJSON(query, null, null, OpType.GET, true);
			LOG.DEBUG(this, "get lom result:"+jo);
			if (jo !=null && jo.get("remediation")!=null && ((String)jo.get("remediation")).equalsIgnoreCase("lom")){
				isLom = true;
			}
		} catch (Exception e) {
			LOG.ERROR(this, e.getMessage());
		}
		return isLom;

	}

	public boolean replacevm(PaasResponse r, final String envi, String appLbl, final String appServiceId, final String fqdn, final String serviceInstanceId) throws Exception {
		
		final String query = PaasContext.getProperty("cmpaas.rest.uri")+
				"/replacevm/service/"+URLEncoder.encode(String.format("/%s/%s", envi, appServiceId.replace(":", "__")), "UTF-8");
				
		PaasSchedulableRequest replacevmRequest=new  PaasSchedulableRequest(
				"replacevm",
				r,
				query,
				fqdn,
				true,
				OpType.POST
				){
			@Override
			protected Object makeRequest() {
				
				String target = String.format("/%s/%s/%s", envi, appServiceId.replace(":", "__"), serviceInstanceId.replace(":", "__"));
				
				List <NameValuePair> nvps = new ArrayList <NameValuePair>();
				nvps.add(new BasicNameValuePair("targets", target));
				nvps.add(new BasicNameValuePair("emailNotify", "jingzhang1@ebay.com"));

				
				LOG.DEBUG(this, "target:"+fqdn);
				
				LOG.DEBUG(this, "replace vm targets: "+target.toString());
				
				return nvps;
			}
		};
		return replacevmRequest.perform();

	}
	
	public boolean checkPoolLock(PaasResponse r, final String envi, final String appServiceId) throws Exception {
		
		final String query = PaasContext.getProperty("paas.lock.rest.uri")+
				"?resourceName=/"+envi + "/"+URLEncoder.encode(appServiceId.replace(":", "__"), "UTF-8") + ":appsrv_up";
		LOG.INFO(PaasManager.class, "PaaS checkPoolLock api query: " + query);
		
		JSONArray json = new PaasManager().getJSONArray(query, null, OpType.GET);
		LOG.INFO(PaasManager.class, "PaaS checkPoolLock api response: " + json.toString());
		if (json!=null && json.size()>0) {
			JSONObject result = json.getJSONObject(0);
			if (result!=null && result.containsKey("lock_expir")) {
				if(result.containsKey("owner")) {
					if (StringUtils.equalsIgnoreCase(result.getString("owner"), "Reparo")) {
						r.getStatus().setStatusCode(PaasStatus.OK);
					} else if (StringUtils.equalsIgnoreCase(result.getString("owner"), "_raptor_user")) {
						r.getStatus().setStatusCode(PaasStatus.INPROGRESS);
					}
				}
				return true;
			}
		} else {
			LOG.INFO(PaasManager.class, "No lock on pool");
			return false;
		}
		return false;

	}
	
	public String applyPoolLock(PaasResponse r, final String envi, final String appServiceId, 
			String reparoJobId, String owner) throws Exception {
		
		final String query = PaasContext.getProperty("paas.lock.rest.uri");
		
		JSONArray requestArray = new JSONArray();
		JSONObject request = new JSONObject();
		request.put("resourceName", "/"+envi + "/"+ appServiceId.replace(":", "__") + ":appsrv_up");
		request.put("owner", "Reparo");
		request.put("duration", PaasContext.getIntProperty("paas.lock.expiration.timeout", 1200));
		request.put("forceReserve", false);
		request.put("lockType", "EXCLUSIVE");
		request.put("lockKey", reparoJobId);
		request.put("masterKey", "REPARO_SECURE_KEY");
		request.put("clientInfo", "(" + reparoJobId + "@ReparoPatching@" + owner + ")");
		requestArray.add(request);
		
		JSONArray json = new PaasManager().getJSONArray(query, requestArray, OpType.POST);
		LOG.INFO(PaasManager.class, "PaaS applyPoolLock api response: " + json.toString());
		
		if (json!=null && json.size()>0) {
			JSONObject result = json.getJSONObject(0);
			if (result!=null && result.containsKey("lock_expir")) {
				if (result.containsKey("lockId")) {
					return result.getString("lockId");
				} else {
					LOG.INFO(PaasManager.class, "Pool is locked by other resource");
					r.getStatus().setMessage("Pool is locked by other resource");
					return null;
				}
			}
		} else {
			LOG.INFO(PaasManager.class, "Failed to lock pool");
			r.getStatus().setMessage("Failed to lock pool");
			return null;
		}
		return null;
	}
	
	public boolean releasePoolLock(PaasResponse r, final String envi, final String appServiceId, String lockId) throws Exception {
		
		final String query = PaasContext.getProperty("paas.lock.rest.uri") + "/release";
		
		JSONArray requestArray = new JSONArray();
		JSONObject request = new JSONObject();
		request.put("resourceName", "/"+envi + "/"+ appServiceId.replace(":", "__") + ":appsrv_up");
		request.put("lockId", lockId);
		requestArray.add(request);
		
		JSONArray json = new PaasManager().getJSONArray(query, requestArray, OpType.POST);
		LOG.INFO(PaasManager.class, "PaaS releasePoolLock api response: " + json.toString());
		
		if (json!=null && json.size()>0) {
			JSONObject result = json.getJSONObject(0);
			if (result!=null && result.containsKey("lockId") && result.containsKey("resourceName")
					&& StringUtils.equals(result.getString("lockId"), lockId)) {
				return true;
			}
		} else {
			LOG.INFO(PaasManager.class, "Failed to release lock");
			return false;
		}
		return false;
	}
    
	private String getAppseriviceIdInQuery(String envi, String appLbl, String appServiceId) throws Exception{	
		String result=appServiceId;
		if (result ==null || result.trim().length()==0){
			result=(((appLbl==null)?"":appLbl)+":"+((envi==null)?"":envi));
		}
		return  URLEncoder.encode(result, "UTF-8");
	}
	
	private String getAppseriviceIdInQueryWithoutEncode(String envi, String appLbl, String appServiceId) throws Exception{	
		String result=appServiceId;
		if (result ==null || result.trim().length()==0){
			result=(((appLbl==null)?"":appLbl)+":"+((envi==null)?"":envi));
		}
		return  result;
	}

	public synchronized String getAuth() throws Exception {
		Calendar c = Calendar.getInstance();
		long now = c.getTime().getTime() / 1000;
		if (m_authToken == null || m_lastAuth + PaasContext.getIntProperty("pass.auth.timeout", 3600) < now) {
			final String username = PaasContext.getProperty("iaas.auth.username");
			final String password = PaasContext.getProperty("paas.identity.pwd");
			final String env = PaasContext.getProperty("paas.identity.envi", "dev");
			String urlstr = PaasContext.getProperty("paas.identity.service") +"/v1/authenticate/"+ env + "/" + username;
			NetworkResponse resp = NetworkUtil.performCMPaasAuth(urlstr, password, NetworkUtil.POST_TIMEOUT, false);
			if (resp == null) {
				throw new Exception("Network request to PAAS failed, no HTTP response.");
			}

			String respBody = resp.getBody();
			JSONObject json = null;
			if (!StringUtils.isBlank(respBody)) {
				LOG.DEBUG(this, "Resp:"+respBody);
				json = JSONObject.fromObject(respBody);
			}

			if (json.containsKey("status") && "SUCCESS".equalsIgnoreCase(json.getString("status"))) {
				if (json.containsKey("data") && json.get("data") instanceof JSONObject) {
					JSONObject statusObject = (JSONObject)json.get("data");
					if (statusObject.containsKey("sessionID")) {                    
						m_authToken=statusObject.getString("sessionID"); 
						m_lastAuth = now;
					}     
				}
			}
		}
		return m_authToken;
	}

	public boolean decommissionApp(PaasResponse r, final String envi, final String appServiceLbl, String appServiceId) throws Exception{  
		String appservicesId=getAppseriviceIdInQuery(envi,appServiceLbl, appServiceId);
		PaasSchedulableRequest decommissionAppRequest = new PaasSchedulableRequest(
				"decommission app",
				r,
				PaasContext.getProperty("paas.rest.uri") +
				"/v1/appservices/" +
				appservicesId,
				appservicesId, true, OpType.DELETE

				) {
			@Override
			protected Object makeRequest() {
				return null;
			}
		};
		return decommissionAppRequest.perform();
	}

	public boolean createTopoForDecommission(PaasResponse r, final String envi, final String nugget, final String appsvc) {  
		//this is not applicable to new PaaS api anymore
		/*PaasSchedulableRequest createTopologyRequest = new PaasSchedulableRequest(
				"create applicaiton service",
				r,
				PaasContext.getProperty("paas.rest.uri") +
				"/environments" +
				envi + "/topologies/" + nugget + "-topo/appservices/"+appsvc.replaceAll(" ", "%20")+"/actions/convert",
				appsvc, false, OpType.POST

				) {
			@Override
			protected Object makeRequest() {
				return null;
			}
		};

		boolean result = createTopologyRequest.perform();

		if (result) {
			r.setId(createTopologyRequest.getJobId());
		}

		return result;*/
		//always return false
		return false;
	}


	public boolean getCMPassJobStatus(PaasResponse r, String jobId, String serviceId, boolean debug){
		try{
			if ("COMPLETED".equalsIgnoreCase(jobId)) {
				r.getStatus().setStatusCode(PaasStatus.OK);
				r.getStatus().setMessage("IAAS Job completed");
				return true;
			}
			final String authToken = getAuth();
			if (StringUtils.isBlank(authToken)) {
				r.getStatus().setStatusCode(PaasStatus.ERROR);
				r.getStatus().setMessage("Failure generating PASS auth to validate flexup");
				LOG.ERROR(this, r.getStatus().getMessage());
				return false;
			}
			JSONObject jobDetails = getJobStatusDetails(r, authToken, jobId, serviceId, debug);
			if(null == jobDetails){
				return false;
			}
			if(!jobDetails.containsKey("result")){
				r.getStatus().setStatusCode(PaasStatus.ERROR);
				r.getStatus().setMessage("No Status from PASS while checking status for job " + jobId + " : " +
						jobDetails);
				return false;
			}
			JSONObject result = jobDetails.getJSONObject("result").getJSONArray("result").getJSONObject(0);
			String statusCode = result.getString("executionStatus");
			if(null == statusCode){
				r.getStatus().setStatusCode(PaasStatus.ERROR);
				r.getStatus().setMessage("no execute status from PASS while checking status for job "+ jobId + " : " +
						jobDetails);
				return false;
			}
			if ("SCHEDULED".equalsIgnoreCase(statusCode)) {
				r.getStatus().setStatusCode(PaasStatus.ACCEPTED);
				r.getStatus().setMessage("PASS Job " + jobId + " scheduled");
				return true;
			}

			if ("RUNNING".equalsIgnoreCase(statusCode) || "PAUSED".equalsIgnoreCase(statusCode)) {
				r.getStatus().setStatusCode(PaasStatus.INPROGRESS);
				r.getStatus().setMessage("PASS Job " + jobId + " running");
				return true;
			}
			if ("CANCELLED".equalsIgnoreCase(statusCode)) {
				r.getStatus().setStatusCode(PaasStatus.ERROR);
				r.getStatus().setMessage("Job is cancelled in PASS for job " + jobId);
				return false;
			}
			if("FAILED".equalsIgnoreCase(statusCode)){
				r.getStatus().setStatusCode(PaasStatus.ERROR);
				String errorMsg = result.getJSONObject("result").getString("reason");
				if(null == errorMsg){
					errorMsg = "Unknow error while calling PASS for job "+ jobId + " : " + jobDetails;
				}
				r.getStatus().setMessage(errorMsg);
				return false;
			}
			if("COMPLETED".equalsIgnoreCase(statusCode)){
				r.getStatus().setStatusCode(PaasStatus.OK);
				r.getStatus().setMessage("PASS " + jobId + " completed");
				return true;
			}
			
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.getStatus().setMessage("Unknown status from PASS while checking status for job " + jobId + " : " +
					jobDetails);
			return false;
			
		}catch(Exception e){
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.getStatus().setMessage("Failure check status via IAAS [" + jobId + "]: " + e.getMessage());
			LOG.ERROR(this, e, "Failure check status via IAAS: " + jobId);
			return false;
		}
		
		
	}
	
	private JSONObject getJobStatusDetails(PaasResponse r,String authToken, String jobId,String serviceId, boolean debug){
		try {
			
			String query = PaasContext.getProperty("cmpaas.rest.uri")+"/jobs/details/v2/" + URLEncoder.encode(jobId, "UTF-8")+"?serviceid="+serviceId;
			LOG.DEBUG(this, "PASS check job status for id "+ jobId);
			JSONObject resp = getJSON(query, authToken, null, NetworkUtil.OpType.GET, false);
			if(debug){
				r.getStatus().setExceptionStack(resp.toString());
			}
			JSONObject status = resp.getJSONObject("status");
			if(!status.containsKey("status")){
				r.getStatus().setStatusCode(PaasStatus.ERROR);
				r.getStatus().setMessage("no ack from PASS while checking status for job "+jobId);
			    return null;
			}
			
			String statusCode = status.getString("status");
			if(!"OK".equalsIgnoreCase(statusCode)){
				r.getStatus().setStatusCode(PaasStatus.ERROR);
				r.getStatus().setMessage(status.getString("message"));
				return null;
			}
			return resp;
			
		} catch (Exception e) {
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.getStatus().setMessage("Failure check status via PASS [" + jobId + "]: " + e.getMessage());
			LOG.ERROR(this, e, "Failure check status via PASS: " + jobId);
			return null;
		}
		
	}
	private abstract class PaasSchedulableRequest {

		protected final String operation;
		protected final PaasResponse r;
		protected final String query;
		protected final String computeId;
		protected final boolean deleteOperation;
		protected final OpType operationType;
		protected String jobId;

		protected PaasSchedulableRequest(
				String operation,
				PaasResponse r,
				String query,
				String computeId,
				Boolean deleteOperation,
				OpType operationType
				) {
			this.operation = operation;
			this.r = r;
			this.query = query;
			this.computeId = computeId;
			this.deleteOperation = deleteOperation;
			this.operationType = operationType;
		}

		public String getJobId() {
			return jobId;
		}

		public boolean perform() {
			try {
				final String sessionid = getAuth();
				if (StringUtils.isBlank(sessionid)) {
					r.getStatus().setStatusCode(PaasStatus.ERROR);
					r.getStatus().setMessage("Failure generating session id ");
					LOG.ERROR(this, r.getStatus().getMessage());
					return false;
				}
				Object request = makeRequest();
				
				String appSvcId = "";
				if (query!=null&&query.indexOf("/replacevm/service/")>-1&&!query.endsWith("/replacevm/service/")){
					appSvcId = query.substring(query.indexOf("/replacevm/service/")+"/replacevm/service/".length());
				}
				
				JSONObject result = getJSON(query, sessionid, request, operationType, deleteOperation);
				LOG.DEBUG(this, "paas result:"+result);
				if (result !=null){
					if (result.containsKey("requestId")) {
						final String ack = result.getString("requestId");
						r.setId(ack);
						this.jobId= ack;
						return true;
					}else if (result.containsKey("jobId")) {
						final String ack = result.getString("jobId");
						r.setId(ack+"?serviceid="+appSvcId);
						this.jobId= ack+"?serviceid="+appSvcId;
						return true;
					}else if (result.containsKey("link")) {
						final String ack = result.getJSONObject("link").getString("rel");
						r.setId(ack);
						this.jobId= ack;
						return true;
					}else {
						r.getStatus().setStatusCode(PaasStatus.ERROR);
						r.getStatus().setMessage("No ACK message from PAAS on "+ (operation==null?"":operation)+": " + result.toString());
						return false;
					}
				} else {
					r.getStatus().setStatusCode(PaasStatus.ERROR);
					r.getStatus().setMessage("No ACK message from PAAS on "+ (operation==null?"":operation)+": ");
					return false;
				}
			} catch (Exception e) {
				r.getStatus().setStatusCode(PaasStatus.ERROR);
				r.getStatus().setMessage("Failure on "+ (operation==null?"":operation)+": " +
						e.getMessage());
				LOG.ERROR(this, e, "Failure on "+ (operation==null?"":operation)+": ");
				return false;
			}   
		}

		protected abstract Object makeRequest();
	}


	public String getPaasJobUrl(String id){
		final String query = PaasContext.getProperty("paas.rest.uri")+
				"/v1/requests/";
		try{
			//encode the part of jobId
			return (id==null?"": query+URLEncoder.encode(id, "UTF-8"));
		}catch (Exception e){
			return "";
		}

	}
	
	public String getAltusProvisionApiJobUrl(String id){
		final String query = PaasContext.getProperty("altus.provision.api.rest.uri","https://altusprovapitcp5.vip.ebay.com")+
				"/v1/requests/";
		try{
			//encode the part of jobId
			return (id==null?"": query+URLEncoder.encode(id, "UTF-8"));
		}catch (Exception e){
			return "";
		}

	}
	
	public String getZebraJobUrl(String id){
		final String query = PaasContext.getProperty("zebra.rest.uri")+
				"/v2/requests/"+id+"/instanceoperation/status";
		return query;

	}
	
	public String getPaasJobDetailUrl(String id){
		final String query = PaasContext.getProperty("paas.query.uri", "https://deploy.altus.vip.ebay.com")+
				"/swdeploy/jobs/details/";
		try{
			//encode the part of jobId
			return (id==null?"": query+id.replace("|", "%7C"));
		}catch (Exception e){
			return "";
		}

	}
}
