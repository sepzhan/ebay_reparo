package com.ebay.cloud.reparo.nuobject;

import java.net.URLEncoder;

import org.apache.commons.lang.StringUtils;
import org.apache.http.HttpStatus;
import org.apache.http.entity.StringEntity;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.util.NetworkUtil.NetworkResponse;

import net.sf.json.JSONObject;

public class NuobjectManager
{
	public NuobjectManager() {
		LOG.INFO(this, "NuobjectManager initialized.");
	}
	
	
	public static Entity callOutOfTraffic(String fqdn) {
		String endpoint = PaasContext.getProperty("nap.sds.endpoint", "https://storage-nap-nuobject2.vip.ebay.com");
		Entity ze = new Entity(Entity.ZSTORE_SERVICE, "hostout", fqdn);
		ze.set("success", "false");
		try {	
			String url = endpoint + "/api/v2/nuobject/hosts/" + encodePathSegment(fqdn) + "/out";
			NetworkResponse res = NetworkUtil.performZoom(url, null,
					NetworkUtil.OpType.PUT, PaasContext.getProperty("nuobject.api.key"), NetworkUtil.POST_TIMEOUT, false);
			if(res!=null) {
				LOG.INFO(NuobjectManager.class, "Nuobject host out result: " + res.getStatusCode() + ", " + res.getBody());
			}
			
			if(res!=null) {
				int status = res.getStatusCode();
				String body = res.getBody();				
				if (status == HttpStatus.SC_ACCEPTED) {
					JSONObject result = null;
					if (!StringUtils.isBlank(body)) {
						try {
							result = JSONObject.fromObject(body);
						}catch(Exception ignore) {}
					}
					
					if (result != null && result.containsKey("data") && result.getJSONObject("data").containsKey("jobId")) {
						String jobid = result.getJSONObject("data").getString("jobId");
						ze.set("jobid", jobid);
						String statusUrl = endpoint + "/api/v2/nuobject/hosts/" + encodePathSegment(jobid);
						for(int c=0;c<=6;c++) {
							res = NetworkUtil.performZoom(statusUrl, null,
									NetworkUtil.OpType.GET, PaasContext.getProperty("nuobject.api.key"), NetworkUtil.POST_TIMEOUT, false);
							if(res!=null) {
								LOG.INFO(NuobjectManager.class, "Nuobject host out status query result for id "+jobid+": " + res.getStatusCode() + ", " + res.getBody());
							}
							if(res!=null && res.getStatusCode()==HttpStatus.SC_OK) {
								ze.set("success", "true");
								return ze;
							}
							if (c < 6) {
								Thread.sleep(5*60*1000);
							}
						}
						ze.set("errormsg", "jobId process 30 min timeout: "+jobid);
						
					}else {
						String error = "no jobId in response: " + body;
						ze.set("errormsg", error);
					}
				} else {
					String error = "Status code: " + status + ", Response: " + body;
					ze.set("errormsg", error);
				}
			} else {				
				ze.set("errormsg", "no response from sds server");
			}
		} catch (Exception e) {
			ze.set("errormsg", "failed with exception: "+e.getMessage());
			LOG.INFO(NuobjectManager.class, e, "Exception Nuobject host out for: " + fqdn);
		}
		return ze;
	}
	
	
	
	public static Entity callPutInTraffic(String fqdn, String jobid) {
		String endpoint = PaasContext.getProperty("nap.sds.endpoint", "https://storage-nap-nuobject2.vip.ebay.com");
		Entity ze = new Entity(Entity.ZSTORE_SERVICE, "hostout", fqdn);
		ze.set("success", "false");
		try {	
			String url = endpoint + "/api/v2/nuobject/hosts/" + encodePathSegment(fqdn) + "/in";
			JSONObject data = new JSONObject();
			data.put("jobId", jobid);
			JSONObject request = new JSONObject();
			request.put("apiVersion", "v1");
			request.put("kind", "HostIn");
			request.put("data", data);
			StringEntity requestEntity = new StringEntity(request.toString(), "UTF-8");
			String status = null;
			String body = null;
			for(int c=0;c<=2;c++) {						
				NetworkResponse res = NetworkUtil.performZoom(url, requestEntity,
						NetworkUtil.OpType.PUT, PaasContext.getProperty("nuobject.api.key"), NetworkUtil.POST_TIMEOUT, false);
				if(res!=null) {
					LOG.INFO(NuobjectManager.class, "Nuobject host in result: " + res.getStatusCode() + ", " + res.getBody());
				}
				if(res!=null && res.getStatusCode()==HttpStatus.SC_OK) {
					ze.set("success", "true");
					return ze;
				}else if(res!=null) {
					status = res.getStatusCode()+"";
					body = res.getBody();
				}
				Thread.sleep(5*1000);
			}
			ze.set("errormsg", "failed with 3 retries. status code: "+status+", response: "+body);			
									
		} catch (Exception e) {
			ze.set("errormsg", "failed with exception: "+e.getMessage());
			LOG.INFO(NuobjectManager.class, e, "Exception Nuobject host in for: " + fqdn);
		}
		return ze;
	}

	public static String encodePathSegment(String value) {
		try {
			return URLEncoder.encode(value, "UTF-8").replace("+", "%20");
		} catch (Exception ignore) {}
		return value;
	}
	
	
	


	
	

}
