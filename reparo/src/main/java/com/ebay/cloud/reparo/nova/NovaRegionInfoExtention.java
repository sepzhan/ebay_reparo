package com.ebay.cloud.reparo.nova;

/**
 * This class is extention of NovaManager.
 * NovaManager is based on jclouds. Why adding this class is because:
 * 1. some api are not included in jclouds.
 * 2. need to use rest api to fetch enough info.
 * <p>
 * Useage of this class:
 * 1. need to put keystone-api endpoint.
 * 2. username.
 * 3. user-password.
 * 4. region.
 */

import java.util.*;
import java.lang.String;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.auth.Authenticate;
import com.ebay.cloud.reparo.exception.DependencyServiceUnavailableException;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.nova.phantom.HypervisorData;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import net.sf.json.JSONObject;
import net.sf.json.JSONArray;
import java.net.URLConnection;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.util.NetworkUtil.NetworkResponse;
import com.ebay.cloud.reparo.workflow.util.JacksonUtil;

import org.apache.commons.lang3.StringUtils;

/**
 * This class is used to store the region info of nova.
 */
public class NovaRegionInfoExtention {
	// Get static info from project settings.
	private static final int RETRIES = PaasContext.getIntProperty("nova.retries", 3);
	private final String _password = "a fake one";
	private final String _user = "_REPARO_ADMIN";
	private final String _tenantid = "197048c1b08545e59ba7633ac9e17b65";

	private String m_user = PaasContext.getProperty("nova.auth.username");
	private String m_password = PaasContext.getProperty("nova.auth.password");
	private String m_tenant = PaasContext.getProperty("nova.auth.tenantname");
	private String m_tenantid = PaasContext.getProperty("nova.auth.tenantid", _tenantid);

	// Info get from user's parameters.
	private String m_region = null;
	private String m_keystone_url = null;

	// vars to get the rest api results.
	private String m_token = null;
	private URLConnection m_con = null;
	private ArrayList<String> m_records = null;

	// Set user/password/tenant.
	public void setUserPasswordTenant(final String user, final String pass, final String tenant) {
		m_user = user;
		m_password = pass;
		m_tenant = tenant;
	}

	public String getRegion() {
		return m_region;
	}

	public NovaRegionInfoExtention(final String region) {
		setRegion(region);
	}

	public void setRegion(final String region) {
		m_region = region;
	}

	public void setKeystoneURL(final String keystone_url) {
		m_keystone_url = keystone_url;
	}

	/**
	 * Use to query keystone service.
	 * @param sub_url suburl of keystone service. such as /endpoints or /services etc.
	 * @param region_name which region's keystone.
	 * @return content in string.
	 * @throws Exception
	 */
	private String queryKeystoneService(final String sub_url, final String region_name) throws Exception {
		// Prepare to get compute url from keystone.
		String endpoint_uri = PaasContext.getProperty("keystone.uri") + sub_url;
		String token = getToken();
		// Generate url connection.
		// Begin to send out rest api request.
		// Begin to generate the headers.
		Map<String, String> headers = new HashMap<String, String>();
		headers.put("Content-Type", "application/json");
		headers.put("X-Auth-Token", token);

		// Begin to use NetworkUtil to send out get rest api.
		NetworkUtil getRestAPI = new NetworkUtil();
		String totalContent = getRestAPI.getRestAPI(endpoint_uri, headers);
		return totalContent;
	}

	/**
	 * get service list
	 */
	public String getServiceID(final String region_name, final String service_type) throws Exception {
		String totalContent = queryKeystoneService("/OS-KSADM/services", region_name);
		JSONObject json = JSONObject.fromObject(totalContent);
		JSONArray res = json.getJSONArray("OS-KSADM:services");
		for (Object o : res) {
			JSONObject r = JSONObject.fromObject(o);
			String is_enable = r.getString("enabled");
			if (is_enable.compareToIgnoreCase("true") == 0) {
				String _service_type = r.getString("type");
				if (_service_type.compareToIgnoreCase(service_type) == 0) {
					return r.getString("id");
				}
			}
		}
		// if the related service id can not found, raise exception.
		String error_message = "Error: " + region_name + "/" + service_type;
		error_message += "keystone service id not found.";
		// this exception would be handled by the caller.
		throw new DependencyServiceUnavailableException(error_message);
	}
	/**
	 * Get compute vip url for the given region.
	 */
	public String getComputeURL(final String region_name) throws Exception {
		// Prepare to get compute url from keystone.
		final String service_id = getServiceID(region_name,"compute");
		String totalContent = queryKeystoneService("/endpoints", region_name);

		// Update the old records.
		// Get the lines with json.
		JSONObject json = JSONObject.fromObject(totalContent);
		JSONArray res = json.getJSONArray("endpoints");
		for (Object o : res) {
			JSONObject r = JSONObject.fromObject(o);
			String region = r.getString("region");
			// if is the same region.
			if (region.compareToIgnoreCase(region_name) == 0) {
				if (r.getString("service_id").compareToIgnoreCase(service_id) == 0) {
					// get the right service.
					String uri = r.getString("publicurl");
					int pos = uri.indexOf("/$(tenant_id)s");
					if (pos != -1) {
						// delete "$(tenant_id)s
						return uri.substring(0, pos);
					}
				}
			}
		}
		// if the related compute url can not found.
		String error_message = "Error: " + region_name;
		error_message += " Compute URL can not found.";
		// this exception should be handled by the caller.
		throw new DependencyServiceUnavailableException(error_message);
	}

	/**
	 * Get the keystone URL by given URL
	 *
	 * @return the url with region for keystone.
	 */
	public String getKeystoneURL() {
		if (m_keystone_url != null) return m_keystone_url;
		return PaasContext.getProperty("keystone.uri");
	}

	/**
	 * Use to get the keystone request body.
	 *
	 * @return
	 */
	public String getKeystoneBody() {
		String body = "{'auth' : {'passwordCredentials' : {'username' : '" +
				"%s" +
				"', 'password' : '" +
				"%s" +
				"'}, 'tenantName' : '" +
				"%s" +
				"', 'region': '" +
				"%s" +
				"'} }";
		body = body.replace("'", "\"");
		body = String.format(body, m_user, m_password, m_tenant, m_region);
		JSONObject jObj = JSONObject.fromObject(body);
		return jObj.toString();
	}

	/**
	 * Given keystone response result, return the
	 * token. Input is the keystone response string.
	 *
	 * @return
	 */
	private String getTokenFromString(final String result) {
		JSONObject json = JSONObject.fromObject(result);
		return json.getJSONObject("access").getJSONObject("token").getString("id");
	}

	/**
	 * Use this function to get the token.
	 *
	 * @return
	 */
	public String refreshToken() throws Exception {
		Authenticate.ensureKeystoneTokenGenerationEnabled();
		// Clean the cached token.
		m_token = null;
		// Here begin to connect to keystone to get the token.
		String url = getKeystoneURL() + "/tokens";
		String body = getKeystoneBody();
		Map<String, String> headers = new HashMap<String, String>();
		headers.put("Content-Type", "application/json");

		NetworkUtil postRestAPI = new NetworkUtil();
		String totalResult = postRestAPI.postRestAPI(url, headers, body);

		m_token = getTokenFromString(totalResult);
		return m_token;
	}

	/**
	 * When the token expired, use this funciton to refresh the token.
	 *
	 * @return
	 */
	public String getToken() throws Exception {
		Authenticate.ensureKeystoneTokenGenerationEnabled();
		if (m_token != null) {
			return m_token;
		}

		m_token = refreshToken();
		return m_token;
	}

	private void refreshServiceListRecords() throws Exception {

		LOG.DEBUG(this, "Begin to refresh the service list.");

		// When refresh, refresh the token dirctly.
		refreshToken();
		ArrayList<String> lines = new ArrayList<String>();
		String url = getComputeURL(m_region);
		LOG.DEBUG(this, "Get the region = " + m_region + " url = " + url);

		if (url == null) return;
		// Get the example url: http://os-compute.vip.slc07.ebayc3.com:8774/v2
		// Try to get the service list.

		url = url + "/" + m_tenantid + "/os-services";
		LOG.DEBUG(this, "getNovaServiceList: 1. url = " + url);

		// Generate url connection.
		// Begin to send out rest api request.
		// Begin to generate the headers.
		Map<String, String> headers = new HashMap<String, String>();
		headers.put("Content-Type", "application/json");
		headers.put("X-Auth-Token", m_token);

		// Begin to use NetworkUtil to send out get rest api.
		NetworkUtil getRestAPI = new NetworkUtil();
		String totalContent = getRestAPI.getRestAPI(url, headers);

		// Update the old records.
		// Get the lines with json.
		JSONObject json = JSONObject.fromObject(totalContent);
		JSONArray res = json.getJSONArray("services");
		for (Object o : res) {
			JSONObject r = JSONObject.fromObject(o);
			lines.add(r.getString("host"));
		}
		m_records = lines;
	}

	public ArrayList<String> getNovaServiceList() throws Exception {
		if (m_records != null) return m_records;
		refreshServiceListRecords();
		return m_records;
	}

	public String getCellName(final String hostname) throws Exception {
		// Split and get the short name
		final String shortHostname = hostname.split("\\.")[0];
		LOG.DEBUG(this, "Get the shortHostname = " + shortHostname);

		// Usually the hostname is longer than 2.
		if (shortHostname.length() < 2) {
			return null;
		}

		// If no records here, get the records.
		boolean hasRefresh = false;
		if (m_records == null) {
			refreshServiceListRecords();
			hasRefresh = true;
		}

		String theRightLine = null;
		for (String line : m_records) {
			if (line.contains(shortHostname)) {
				theRightLine = line;
				LOG.DEBUG(this, "Has find out the line = " + theRightLine);
				break;
			}
		}

		// if not find, refresh the cache.
		// if not refresh before.
		if (theRightLine == null && !hasRefresh) {
			// refresh the records and find again.
			refreshServiceListRecords();
			for (String line : m_records) {
				if (line.contains(shortHostname)) {
					theRightLine = line;
					LOG.DEBUG(this, "Has find out the line = " + theRightLine);
					break;
				}
			}
		}

		if (theRightLine == null) return null;

		// then find the cell name.
		if (theRightLine.contains("cell")) {
			// If contains cell name.
			// the format should be: api!cell-01@lvt04c-6cof
			String cellName = theRightLine.split("\\!")[1].split("\\@")[0];
			cellName = cellName.replace("-", "_");
			return cellName;
		}

		return null;
	}

	/**
	 * Call C3 api to reset the status of the vm described by the uuid.
	 * @Return empty string if operation succeed, otherwise, an error message started by "error :" will be retured
	 * */
	public String novaResetVMState(final String vmUUID, String newState, String token) throws Exception{
		String responseString = "";
		String url = getComputeURL(m_region);
		url = url + "/" + m_tenantid + "/servers/" + vmUUID + "/action";
		LOG.DEBUG(this, "novaResetVMState: 1. url = " + url);

		if (token == null) {
			refreshToken();
			token = m_token;
		}

		/**
		 * /servers/{server_id}/action
		 *
		 * {
		 *     "os-resetState": {
		 *         "state": "active"
		 *     }
		 * }
		 * */
		Map<String, String> headers = new HashMap<String, String>();
		headers.put("Accept", "application/json");
		headers.put("Content-Type", "application/json");
		headers.put("X-Auth-Token", token);

		StringBuilder strBuilder = new StringBuilder("{\"os-resetState\":{");
		strBuilder.append("\"state\":\"");
		strBuilder.append(newState);
		strBuilder.append("\"}}");

		NetworkUtil postRestApi = new NetworkUtil();
		NetworkUtil.NetworkResponse response = postRestApi.postRestAPIResponse(url,headers,strBuilder.toString());


		if(response!=null&&response.getBody() !=null &&response.getBody().length()==0){
			int statusCode = response.getStatusCode();
			if(statusCode!=202){
				responseString="error : novaForceDeleteVM failed for "+vmUUID+", status code :"+statusCode;
			}
		}else {
			if(response!=null){
				int statusCode = response.getStatusCode();
				String status = response.getBody();
				responseString="error : novaResetVMState failed for "+vmUUID+", status code :"+statusCode+" message : "+status;
			}else{
				responseString="error : novaResetVMState failed for "+vmUUID+", api call failed.";
			}

		}
		return responseString;
	}



	/**
	 * Call C3 api to force delete the vm described by the uuid.
	 * @Return empty string if operation succeed, otherwise, an error message started by "error :" will be retured
	 * */
	public String novaForceDeleteVM(final String vmUUID, String token)throws Exception{
		String responseString = "";

		String url = getComputeURL(m_region);
		url = url + "/" + m_tenantid + "/servers/" + vmUUID + "/action";
		LOG.DEBUG(this, "novaForceDeleteVM: 1. url = " + url);

		if (token == null) {
			refreshToken();
			token = m_token;
		}

		/**
		 * /servers/{server_id}/action
		 * POST
		 * {
		 *     "forceDelete": null
		 * }
		 * */
		Map<String, String> headers = new HashMap<String, String>();
		headers.put("Accept", "application/json");
		headers.put("Content-Type", "application/json");
		headers.put("X-Auth-Token", token);

		String requestBody = "{\"forceDelete\": null}";

		NetworkUtil postRestApi = new NetworkUtil();
		NetworkUtil.NetworkResponse response = postRestApi.postRestAPIResponse(url,headers,requestBody);

		if(response!=null&&response.getBody() !=null &&response.getBody().length()==0){
			int statusCode = response.getStatusCode();
			if(statusCode!=202){
				responseString="error : novaForceDeleteVM failed for "+vmUUID+", status code :"+statusCode;
			}else{
				LOG.INFO(this,"novaForceDeleteVM : status code :"+statusCode+" , message :"+response.getBody());
			}
		}else {
			if(response!=null){
				int statusCode = response.getStatusCode();
				String status = response.getBody();
				responseString="error : novaForceDeleteVM failed for "+vmUUID+", status code :"+statusCode+" message : "+status;
			}else{
				responseString="error : novaForceDeleteVM failed for "+vmUUID+", api call failed.";
			}

		}
		return responseString;
	}

	public boolean novaEvacuateVM(final String vmUUID, String token) throws Exception {
		// Here we do not need cellVIP anymore.
		// Get the example url: http://os-compute.vip.slc07.ebayc3.com:8774/v2
		String url = getComputeURL(m_region);
		url = url + "/" + m_tenantid + "/servers/" + vmUUID + "/action";
		LOG.DEBUG(this, "novaEvacuateVM: 1. url = " + url);

		if (token == null) {
			refreshToken();
			token = m_token;
		}
		m_token = token;

		// Generate url connection.
		// Begin to send out rest api request.
		/*
		  -H "Accept: application/json"
          -H "Content-Type: application/json"
          -H "User-Agent: python-novaclient"
          -H "X-Auth-Project-Id: service"
          -H "X-Auth-Token: {SHA1}38f45301fb114722a4d5a79056a45eeb89eb7605"
         */
		// Create header
		Map<String, String> headers = new HashMap<String, String>();
		headers.put("Accept", "application/json");
		headers.put("Content-Type", "application/json");
		headers.put("X-Auth-Token", m_token);

		// Just RBD backend vm: set onSharedStorage = true.
		// Boot from volume vm: set onSharedStorage = false.
		JSONObject vmJSON = getNovaShowResult(vmUUID, token);
		boolean bOnSharedStorage = isBootFromRBDImage(vmJSON);
		String body = "{\"evacuate\":{\"onSharedStorage\":" + bOnSharedStorage + "}}";
		JSONObject jsonBody = JSONObject.fromObject(body);
		LOG.DEBUG(this, "EVACUATE VM: request body = " + jsonBody.toString());

		// Begin to send out Rest API request.
		NetworkUtil postRestAPI = new NetworkUtil();
		NetworkUtil.NetworkResponse resp = postRestAPI.postRestAPIResponse(url, headers, jsonBody.toString());

		// print enough debug info.
		String respDebugInfo = resp == null ? ("resp == null") :
			(resp.getBody() == null ? "resp.body == null" : resp.getBody());
		LOG.DEBUG(this, "Get response info = " + respDebugInfo);

		// strict condition for check evacuate success.
		if (resp != null && resp.getBody() != null && resp.getBody().length() == 0) {
			return true;
		}

		return false;
	}

	public JSONObject getNovaShowResult(final String vmUUID, String token) throws Exception {
		if (token == null) {
			refreshToken();
			token = m_token;
		}
		m_token = token;

		// Build access URL
		String computeURI = getComputeURL(m_region);
		String url = computeURI + "/" + m_tenantid + "/servers/" + vmUUID;
		LOG.DEBUG(this, "getNovaVMStatus: 1. url = " + url);

		// Begin to send out rest api request.
		// set the headers.
		Map<String, String> headers = new HashMap<String, String>();
		headers.put("Content-Type", "application/json");
		//headers.put("Request method", "GET");
		headers.put("X-Auth-Token", m_token);
		LOG.DEBUG(this, "getNovaVMStatus: 2. sent out the rest api.");

		NetworkUtil getRestAPI = new NetworkUtil();
		String totalContent = getRestAPI.getRestAPI(url, headers);

		// Begin to use json return the status string.
		try {
			JSONObject json = JSONObject.fromObject(totalContent);
			return json;
		} catch (Exception e) {
			LOG.DEBUG(this, "Catch exception to json: = " + e.getMessage());
			return null;
		}
	}
	
    public int getNovaShowExist(final String vmUUID, String token) throws Exception {
        if (token == null) {
            refreshToken();
            token = m_token;
        }
        m_token = token;

        // Build access URL
        String computeURI = getComputeURL(m_region);
        String url = computeURI + "/" + m_tenantid + "/servers/" + vmUUID;
        LOG.DEBUG(this, "getNovaVMStatus: 1. url = " + url);

        // Begin to send out rest api request.
        // set the headers.
        Map<String, String> headers = new HashMap<String, String>();
        headers.put("Content-Type", "application/json");
        //headers.put("Request method", "GET");
        headers.put("X-Auth-Token", m_token);
        LOG.DEBUG(this, "getNovaVMStatus: 2. sent out the rest api.");

        NetworkResponse resp = null;
        try {
            resp = NetworkUtil.getRestAPIResponse(url, headers);
        } catch(Exception e) {
            LOG.ERROR(this, e, "Error happens during get response from " + url);
            return -1;
        }
        
        if(resp == null) {
            LOG.ERROR(this, "Netowrk query fail " + url);
            return -1;
        }
        
        if(resp.getStatusCode() == 404) {
            LOG.INFO(this, "Nova show return 404. VM should not exist " + vmUUID);
            return resp.getStatusCode();
        }

        // Begin to use json return the status string.
        String totalContent = resp.getBody();
        JSONObject object = null;
        try {
            object = JSONObject.fromObject(totalContent);
        } catch (Exception e) {
            LOG.DEBUG(this, "Catch exception to json: = " + e.getMessage());
            return -1;
        }
        
        LOG.INFO(this, "nova show result is " + JacksonUtil.toJSon(object));
        try {
            if (object.containsKey("itemNotFound")) {
                JSONObject content = object.getJSONObject("itemNotFound");
                if (content.containsKey("code")) {
                    return content.getInt("code");
                }
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Error during parse object " + JacksonUtil.toJSon(object));
            return -1;
        }
        return -1;
    }

	public String getUserEmailFromJSONObject(JSONObject json, String token) throws Exception {
		String user_id = json.getJSONObject("server").getString("user_id");
		// send rest api to fetch user info.
		// curl -g -i -X GET
		// https://os-identity.vip.ebayc3.com:443/v2.0/users/b35ba5f04166415996ea1e3b39407c04
		// -H "User-Agent: python-keystoneclient"
		// -H "Accept: application/json"
		// -H "X-Auth-Token: {SHA1}abb80ef3e31250f89ad086824d93a4d539ee58aa"
		String url = getKeystoneURL();
		url = url + "/users/" + user_id;

		Map<String, String> headers = new HashMap<String, String>();
		headers.put("Content-Type", "application/json");
		headers.put("X-Auth-Token", token);
		headers.put("Accept", "application/json");

    	NetworkUtil getRestAPI = new NetworkUtil();
		try {
			String userInfo = getRestAPI.getRestAPI(url, headers);
			JSONObject userJSON = JSONObject.fromObject(userInfo);
			String emailAddress = userJSON.getJSONObject("user").getString("email");
			LOG.DEBUG(this, "Get user email address = " + emailAddress);

			return emailAddress;
		} catch (Exception e) {
			LOG.DEBUG(this, "Get error message = " + e.getMessage());
			return null;
		}
	}

	public String getNovaVMStatusFromJSONObject(JSONObject json) throws Exception {
		try {
			return json.getJSONObject("server").getString("status");
		} catch (Exception e) {
			LOG.DEBUG(this, "Catch exception in getNovaVMStatus()" + e.getMessage());
			return null;
		}
	}

	public String getNovaVMTaskStatusFromJSONObject(JSONObject json)throws Exception{
		try{
			return json.getJSONObject("server").getString("OS-EXT-STS:task_state");
		}catch(Exception e){
			LOG.DEBUG(this, "Catch exception in getNovaVMTaskStatusFromJSONObject()" + e.getMessage());
			return null;
		}
	}


	public String getNovaVMStatus(final String vmUUID, String token) throws Exception {
		// if no token provided, refresh the token, and get a new one.
		JSONObject json = getNovaShowResult(vmUUID, token);
		return getNovaVMStatusFromJSONObject(json);
	}

	public String getNovaVMPhysicalHostFromJSONObject(JSONObject json) throws Exception {
		// get json result first.
		try {
			return json.getJSONObject("server").getString("OS-EXT-SRV-ATTR:hypervisor_hostname");
		} catch (Exception e) {
			LOG.INFO(this, "Get the vm physical host meet error." + e.getMessage());
			return null;
		}
	}

	public String getNovaVMPhysicalHost(final String vmUUID, String token) throws Exception {
		JSONObject json = getNovaShowResult(vmUUID, token);
		return getNovaVMPhysicalHostFromJSONObject(json);
	}

	public String getVMIPFromJSONObject(JSONObject json) {
		// get the vm ip address
		try {
			JSONObject addresses = json.getJSONObject("server").getJSONObject("addresses");
			ArrayList<String> ips = new ArrayList<String>();
			Iterator it = addresses.keys();
			String ipTotal = "";
			while (it.hasNext()) {
				String key = (String) it.next();
				LOG.DEBUG(this, "address contains key = " + key);
				JSONArray ipList = addresses.getJSONArray(key);
				for (Object os : ipList) {
					JSONObject o = JSONObject.fromObject(os);
					String ip = o.getString("addr");
					LOG.DEBUG(this, "Get the ip address = " + ip);
					ips.add(ip);
					if (ipTotal.length() > 0) {
						ipTotal = ipTotal + "," + ip;
					} else {
						ipTotal = ip;
					}
				}
			}

			return ipTotal;
		} catch (Exception e) {
			// analysis json may get error.
			LOG.INFO(this, "Get IP address error : " + e.getMessage());
			return null;
		}
	}

	public String getVMFqdnFromJSONObject(JSONObject json) {
		try {
			JSONObject metaJson = json.getJSONObject("server").getJSONObject("metadata");
			return metaJson.getString("fqdn");
		} catch (Exception e) {
			LOG.INFO(this, "Can not find fqdn in json object" + e.getMessage());
			return null;
		}
	}

	public String getVMCosFromJSONObject(JSONObject json) {
		try {
			JSONObject metaJson = json.getJSONObject("server").getJSONObject("metadata");
			return metaJson.getString("project_cos");
		} catch (Exception e) {
			LOG.INFO(this, "Can not find fqdn in json object" + e.getMessage());
			return null;
		}
	}

	public boolean isBootFromRBDImage(JSONObject json) throws Exception {
		// recheck with nova show results.
		JSONObject metaJson = json.getJSONObject("server").getJSONObject("metadata");
		return metaJson.toString().indexOf("rbd") != -1;
	}

	public boolean isBootFromVolume(JSONObject fullJson) throws Exception {
		// To check this vm is boot from volume?
		JSONObject json = fullJson.getJSONObject("server");

		if (!json.containsKey("image") || json.getString("image").length() == 0) {
			final String volume = "os-extended-volumes:volumes_attached";
			// If it no volume attached.
			if (json.containsKey(volume)) {
				LOG.DEBUG(this, "Begin to check the volume_attached string");
				String volumeListStr = json.getString(volume);
				LOG.DEBUG(this, "get volume list = " + volumeListStr);
				if (volumeListStr.compareToIgnoreCase("[]") == 0) return false;
			} else {
				LOG.DEBUG(this, "isBootFromVolume: can not find " + volume);
				return false;
			}

			ArrayList<String> volumeList = new ArrayList<String>();
			JSONArray volume_list = json.getJSONArray(volume);
			for (Object o : volume_list) {
				JSONObject js = JSONObject.fromObject(o);
				String volume_id = js.getString("id");
				volumeList.add(volume_id);
			}

			// This is boot from volume.
			if (volumeList.size() >= 1) {
				return true;
			}
		}

		return false;
	}

	public String listAllVMInHost(String shortHostname, String token) throws Exception {
		// Here we do not need cellVIP anymore.
		// Get the example url: http://{nova-api-host}:8774/v2
		String url = getComputeURL(m_region);
		// The request sample.
		//curl -g -i -X GET \
		// url/{tenant_id}/servers/detail?host=${shortHostname}
		// Build the URL
		url = url + "/" + m_tenantid + "/" + "servers/detail?all_tenants=1&host=" + shortHostname;
		LOG.DEBUG(this, "novaEvacuateVM: 1. url = " + url);

		// check token
     	if (token == null) {
			refreshToken();
			token = m_token;
		}
		m_token = token;

		// Header example
		// -H "User-Agent: python-novaclient"
		// -H "Accept: application/json"
		// -H "X-Auth-Token: {SHA1}c27735cd00b0cdd478b70dd1902fcf287df2874b"
		Map<String , String> headers = new HashMap<String, String>();
		headers.put("Accept", "application/json");
		headers.put("Content-Type", "application/json");
		headers.put("X-Auth-Token", m_token);

		// Begin to call Get request.
		// Begin to use NetworkUtil to send out get rest api.
		NetworkUtil getRestAPI = new NetworkUtil();
		String totalContent = getRestAPI.getRestAPI(url, headers);

		return totalContent;
	}


	public static NovaRegionInfoExtention getNovaRegionInfo(String rackid, String assetid) throws Exception {
		NovaRegionInfoExtention regionInfo = null;//get rackId and asset Id
		String region = "";
		EntityResult result = StateServer.getInstance().asset(rackid,
				assetid, StateServer.SOURCE.DEFAULT);
		Entity asset = result.getSingle();
		String fqdn = asset.contains(StateConstants.FQDN) ? asset.get(StateConstants.FQDN) : "";
		if (StringUtils.isNotBlank(fqdn)) {
			HypervisorData hvData = PhantomManager.getInstance().hypervisorInfo(fqdn);
			region = (hvData==null)?"":hvData.getAz();
		}
		if (org.apache.commons.lang.StringUtils.isBlank(region)) {
			region = StateServer.getInstance().getAZThroughVCluster(assetid);
		}
		if (StringUtils.isNotBlank(region)) {
			region = region.toLowerCase();
			regionInfo = NovaManagerExtention.getInstance().getRegionInfo(region);
		}
		return regionInfo;
	}
}

