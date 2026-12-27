package com.ebay.cloud.reparo.cmpaas;


import java.net.URL;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;

import net.sf.json.JSONArray;
import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;
import org.apache.http.HttpEntity;
import org.apache.http.HttpHost;
import org.apache.http.HttpResponse;
import org.apache.http.HttpStatus;
import org.apache.http.client.HttpClient;
import org.apache.http.client.methods.HttpGet;
import org.apache.http.client.methods.HttpPost;
import org.apache.http.client.methods.HttpRequestBase;
import org.apache.http.conn.params.ConnManagerPNames;
import org.apache.http.entity.StringEntity;
import org.apache.http.params.CoreConnectionPNames;
import org.apache.http.params.HttpParams;
import org.apache.http.util.EntityUtils;

import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.api.data.XStreamReader;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.DiagnosticsUtil;
import com.ebay.cloud.reparo.iaas.IaasManager;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.TaskStatusData;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.util.CustomHttpClient;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.util.NetworkUtil.NetworkResponse;
import com.ebay.cloud.reparo.util.NetworkUtil.OpType;
import com.ebay.kernel.initialization.BaseInitializable;
import com.ebay.kernel.initialization.Initializable;
import com.ebay.kernel.initialization.InitializationContext;
import com.ebay.kernel.util.URLEncoder;

@Deprecated
/**
 * please use PaasManager instead
 *
 */
public class CMPaasManager
{
	private static CMPaasManager s_instance = null;
	private static Initializable s_initializable = null;
	private static final int RETRY_SEC = PaasContext.getIntProperty("paas.retrySec", 20);
	private static final int RETRIES = PaasContext.getIntProperty("paas.retries", 3);

	public static CMPaasManager getInstance() {
		if (s_instance == null) {
			getInitializable();
		}
		if (s_instance == null) {
			LOG.FATAL(CMPaasManager.class, Thread.currentThread().getStackTrace(),
			"Paas manager is not initialized!");
		}
		return s_instance;
	}

	// Used with unit tests only!
	public static void setInstance(CMPaasManager iaasManager) {
		s_instance = iaasManager;
	}

	public static synchronized Initializable getInitializable() {
		if (s_initializable == null) {
			BaseInitializable initializable = new BaseInitializable() {
				protected void initialize(final InitializationContext context) {
					s_instance = new CMPaasManager();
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

	public CMPaasManager() {
		LOG.INFO(this, "CMPaasManager initialized.");
	}
	
	public String authenticate() {
        HttpEntity respEntity = null;
        String userName = PaasContext.getProperty("iaas.auth.username","_REPARO_ADMIN");
        String password = PaasContext.getProperty("iaas.auth.password","");
        int minDelay = 5;
        Random rand = new Random();
        try {
        	int retryCount = 0;
        	int maxRetries = RETRIES;
            do{
            	String urlstr = PaasContext.getProperty("cmpaas.rest.uri") +"/login/"+ userName; //_STRATUS_IAAS
                
                NetworkResponse resp = NetworkUtil.performCMPaasAuth(urlstr, password, NetworkUtil.POST_TIMEOUT, true);
                if (resp != null) {
                	String respBody = resp.getBody();
        			JSONObject json = null;
        			if (!StringUtils.isBlank(respBody)) {
        				LOG.DEBUG(this, "Resp:"+respBody);
        				json = JSONObject.fromObject(respBody);
        			}
                    if (json.containsKey("status")) {
                        JSONObject statusObject = (JSONObject)json.get("status");
                        if (statusObject.containsKey("statusCode") && statusObject.containsKey("status") && "OK".equalsIgnoreCase(statusObject.getString("status"))) {
                        	if (json.containsKey("sessionId")){
                        		return json.getString("sessionId");
                        	}
                        }
                    }
                    LOG.DEBUG(this, "Auth failure for " +userName+ ": " + json);
    			}  
                int randomBackOff = rand.nextInt(10);
                Thread.sleep((minDelay+randomBackOff)*1000);
                retryCount++;
            }while(retryCount < maxRetries);
            LOG.INFO(this, "Auth failure for " +userName+ " after 3 retries");
            return null;
        } catch (Exception e) {
            LOG.ERROR(this, e, "CMPaas Service call generate sessionId failed: " + userName);
        } finally {
            if (respEntity != null) {
                try {
                    EntityUtils.consume(respEntity);
                } catch (Exception ioe) {
                    //ignore
                }
            }
        }

        return null;
    }



	public boolean flexup(PaasResponse r, final String datacenterDetails, final String appserviceid, final String contact) {
		try {
			final String authtoken = authenticate();
			if (StringUtils.isBlank(authtoken)) {
				r.getStatus().setStatusCode(PaasStatus.ERROR);
				r.getStatus().setMessage("Failure generating CMPAAS auth to flexup ");
				LOG.ERROR(this, r.getStatus().getMessage());
				return false;
			}

			String query = "";           
			String[] dc = datacenterDetails.split("-");
			if (dc.length != 2) {
				r.getStatus().setStatusCode(PaasStatus.ERROR);
				r.getStatus().setMessage("No datacenter details found in PAAS response: " + datacenterDetails);
				return false;
			}
			JSONObject result = new JSONObject();
			String[] datacenter = dc[0].split(",");
			String[] datacenterCount = dc[1].split(",");
			StringBuilder sb = new StringBuilder();
			for (String key: datacenter){
				sb.append(key+",");
			}

			String datacenterString = sb.toString();
			datacenterString = datacenterString.substring(0, datacenterString.length()-1);

			StringBuilder sbc = new StringBuilder();
			for (String key: datacenterCount){
				sbc.append(key+",");
			}

			String datacentercountString = sbc.toString();
			datacentercountString = datacentercountString.substring(0, datacentercountString.length()-1);

			String serviceId = "/"+appserviceid.split(":")[1]+"/"+appserviceid;
			query = PaasContext.getProperty("cmpaas.rest.uri")+"/flexup/"+URLEncoder.encode(serviceId);
			
			String params = "datacenters="+datacenterString+"&"+
			"flexupCount="+datacentercountString+"&"+"emailNotify="+contact;

			if(StringUtils.isNotBlank(PaasContext.getProperty("cmpaas.update.strategyValue"))) {
				params = params+"&"+PaasContext.getProperty("cmpaas.update.strategyKey")+"="+PaasContext.getProperty("cmpaas.update.strategyValue");
			}

			LOG.INFO(this, "Query to CMPAAS: "+query);

			result = getJSON(query, authtoken, params, NetworkUtil.OpType.POST, false);


			JSONObject statusObj = result.getJSONObject("status");
			if (!statusObj.containsKey("status")) {
				r.getStatus().setStatusCode(PaasStatus.ERROR);
				r.getStatus().setMessage("No ACK message from PAAS on flexup: " + result.toString());
				return false;
			}

			if (!("OK".equalsIgnoreCase((String)statusObj.get("status")))){
				LOG.ERROR(this, (String)statusObj.get("message"));
				r.getStatus().setStatusCode(PaasStatus.ERROR);
				r.getStatus().setMessage((String)statusObj.get("message"));
				return false;
			}

			if(result.containsKey("jobId")){
				r.setId(result.getString("jobId"));
				r.getStatus().setStatusCode(PaasStatus.OK);
				return true;
			} else {
				r.getStatus().setMessage((String)statusObj.get("message"));
				return false;
			}
		} catch (Exception e) {
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.getStatus().setMessage("Failure flexing up:" +
					e.getMessage());
			LOG.ERROR(this, e, "Failure flexing up: ");
			return false;
		}   
	}


	public JSONObject getJSON(String query, String sessionId, String request, OpType optype, boolean deleteOperation )
	throws Exception
	{	
		StringEntity httpEntity = null;
		if(request != null ){  
			if (request != null){          
				httpEntity = new StringEntity(request, "UTF-8");        
				httpEntity.setContentType("application/x-www-form-urlencoded");
			}          
		} else if (request == null) {
			LOG.INFO(this, "No paremeters");
			return null;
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
				//Flex up call dont add retry.
				NetworkResponse resp = NetworkUtil.performCMPaas(query, httpEntity, 
						OpType.POST, sessionId, NetworkUtil.POST_TIMEOUT, false, null);
				if (resp == null) {
					throw new Exception("Network request to CMPAAS failed, no HTTP response.");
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
					LOG.WARN(this, se, "Failure quering CMPAAS, retrying: " + query);
				}
			}
		} while (tries <= RETRIES && optype == NetworkUtil.OpType.GET);       
		throw new Exception("Network request to CMPAAS failed after " + RETRIES + " retries");
	}

	public JSONObject getJobStatusJSON(String query, String sessionId, Object request, OpType optype)
	throws Exception
	{
		HttpEntity httpEntity = null;
		if(request != null && (request instanceof JSONObject || request instanceof JSONArray) ){          
			StringEntity stEntity = new StringEntity(request.toString(), "UTF-8");
			stEntity.setContentType("application/json");
			httpEntity = stEntity;           
		} else if (request == null) {

		} else {
			throw new Exception("Wrong input request to IAAS");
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
						optype, sessionId, NetworkUtil.POST_TIMEOUT, true, null);
				if (resp == null) {
					throw new Exception("Network request to CMPAAS failed, no HTTP response.");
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
					LOG.WARN(this, se, "Failure quering CMPAAS, retrying: " + query);
				}
			}
		} while (tries <= RETRIES && optype == NetworkUtil.OpType.GET);       
		throw new Exception("Network request to CMPAAS failed after " + RETRIES + " retries");
	}
	

	public boolean getCMPaasJobStatus(PaasResponse r, String jobid, TaskStatusData task) {
		try {
			final String authtoken = authenticate();
			JSONObject taskResult = (JSONObject) task.getResult();
			final String appserviceid  = taskResult.containsKey(JobConstants.APP_SERVICE_LABEL)?taskResult.getString(JobConstants.APP_SERVICE_LABEL):null;
			if(StringUtils.isBlank(appserviceid)){
				throw new Exception("App service id passed is empty");
			}
			String serviceId = "/"+appserviceid.split(":")[1]+"/"+appserviceid;
			
			if (StringUtils.isBlank(authtoken)) {
				r.getStatus().setStatusCode(PaasStatus.ERROR);
				r.getStatus().setMessage("Failure generating CMPAAS sessionid to validate flexup");
				LOG.ERROR(this, r.getStatus().getMessage());
				return false;
			}
			if (StringUtils.isBlank(jobid)) {
				r.getStatus().setStatusCode(PaasStatus.ERROR);
				r.getStatus().setMessage("No job id present");
				LOG.ERROR(this, r.getStatus().getMessage());
				return false;
			}

			JSONObject response = getJobStatusJSON(PaasContext.getProperty("cmpaas.rest.uri")+"/jobs/details/"+URLEncoder.encode(jobid)+"?serviceid="+serviceId, authtoken, null, NetworkUtil.OpType.GET);
			JSONObject statusObj = response.getJSONObject("status");
			if (!statusObj.containsKey("status")) {
				return false;
			}

			if (!("OK".equalsIgnoreCase((String)statusObj.get("status")))){
				LOG.ERROR(this, (String)statusObj.get("message"));
				return false;
			}

			JSONObject resultObj = response.getJSONObject("result");
			JSONArray resultarr = resultObj.getJSONArray("result");
			JSONObject result = resultarr.getJSONObject(0);

			if (result == null) {
				r.getStatus().setStatusCode(PaasStatus.ERROR);
				r.getStatus().setMessage("Job does not exist in CMPaas for job " + jobid);
				return false;
			}

			String execstatus = result.getString("executionStatus");
			if ("SCHEDULED".equals(execstatus)) {
				r.getStatus().setStatusCode(PaasStatus.ACCEPTED);
				r.getStatus().setMessage("CMPaas Job " + jobid + " scheduled");
				return true;
			}

			if ("RUNNING".equalsIgnoreCase(execstatus)) {
				r.getStatus().setStatusCode(PaasStatus.INPROGRESS);
				r.getStatus().setMessage("CMPaas Job " + jobid + " running");
				return true;
			}

			if ("PAUSED".equalsIgnoreCase(execstatus)) {
				r.getStatus().setStatusCode(PaasStatus.ERROR);
				r.getStatus().setMessage("Job is paused in CMPaas for job " + jobid);
				return false;
			}

			if ("CANCELLED".equalsIgnoreCase(execstatus)) {
				r.getStatus().setStatusCode(PaasStatus.ERROR);
				r.getStatus().setMessage("Job is cancelled in CMPaas for job " + jobid);
				return false;
			}

			if ("COMPLETED".equalsIgnoreCase(execstatus)) {
				if (jobid.contains("FlexupServerJob")) {
					if (extractchildJobs(result, task)) {
						r.getStatus().setStatusCode(PaasStatus.OK);
						r.getStatus().setMessage("CMPaas Job " + jobid + " completed");
						return true;
					} else {
						r.getStatus().setStatusCode(PaasStatus.ERROR); 
						r.getStatus().setMessage("Child job failed or could not retrieve child jobs.");
						return false;
					}
				}
				r.getStatus().setStatusCode(PaasStatus.OK);
				r.getStatus().setMessage("CMPaas Job " + jobid + " completed");
				return true;
			}

			if ("COMPLETED".equals(execstatus)) {
				r.getStatus().setStatusCode(PaasStatus.OK);
				r.getStatus().setMessage("CMPaas Job completed");
			}

			if ("FAILED".equalsIgnoreCase(execstatus)) {
				r.getStatus().setStatusCode(PaasStatus.ERROR);  
				JSONObject jobResult = result.getJSONObject("result");
				r.getStatus().setMessage(jobResult.getString("reason"));
				return false;             
			} 

			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.getStatus().setMessage("Unknown status from CMPaas while checking status for job " + jobid);
			return false;
		} catch (Exception e) {
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.getStatus().setMessage("Failure check status via CMPaas [" + jobid + "]: " + e.getMessage());
			LOG.ERROR(this, e, "Failure check status via CMPaas: " + jobid);
			return false;
		}
	}

	private boolean extractchildJobs(JSONObject result, TaskStatusData task) throws Exception {
		try{
			JSONArray childJobs = result.containsKey("childJobStatus")?result.getJSONArray("childJobStatus"):null;
			String childjobid = null; 
			if (childJobs == null || childJobs.size() != 1) {
				LOG.ERROR(this, "Failed fetching child jobs for this flex up job");
				return false;
			} else {
				childjobid = ((JSONObject)childJobs.get(0)).getString("jobid");
			}
			if (StringUtils.isNotBlank(childjobid)) {

				if ("FAILED".equalsIgnoreCase(((JSONObject)childJobs.get(0)).getString("executionStatus"))) {
					LOG.ERROR(this, "Breakfixjob failed to deploy code.");
					task.updateStatus(JobStatusEnum.ERROR, "Breakfixjob failed to deploy code." +childjobid +
							" Some vms might have deployed check manually.");
					return false;
				}
				JSONArray childTaskStatus = ((JSONObject)childJobs.get(0)).getJSONArray("taskStatus");
				Map<String, Integer> dataCenterCount = new HashMap<String, Integer>();
				for (Object childtask: childTaskStatus) {
					if ("COMPLETED".equalsIgnoreCase(((JSONObject)childtask).getString("executionStatus"))) {
						JSONObject childresult = ((JSONObject)childtask).getJSONObject("result");
						JSONObject appInstance = childresult.getJSONObject("appservice-instance");
						String datacenter = appInstance.getString("datacenter");
						if (dataCenterCount.containsKey(datacenter)) {
							dataCenterCount.put(datacenter, dataCenterCount.get(datacenter)+1);
						} else {
							dataCenterCount.put(datacenter, 1);
						}
					}
				}
				String datacenters = "";
				String counters = "";
				for (String key: dataCenterCount.keySet()) {
					datacenters = datacenters + key + ",";
					counters = counters + dataCenterCount.get(key)+",";
				}

				JSONObject taskResult = (JSONObject) task.getResult();
				taskResult.put(JobConstants.FLEXDOWN_DATACENTER_COUNT, datacenters+"-"+counters);
				task.setResult(taskResult);

			} else {
				return false;
			}
			return true;
		} catch (Exception e) {
			LOG.INFO(this, "Failed fetching child job ids");
			return false;
		}
		
	}
	
}

