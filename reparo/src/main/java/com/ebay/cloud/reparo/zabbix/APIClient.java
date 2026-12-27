package com.ebay.cloud.reparo.zabbix;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.sf.json.JSONArray;
import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;
import org.apache.http.entity.StringEntity;
import org.jsoup.helper.Validate;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.util.NetworkUtil.NetworkResponse;
import com.ebay.cloud.reparo.zabbix.model.Host;
import com.ebay.cloud.reparo.zabbix.model.HostGroup;
import com.ebay.cloud.reparo.zabbix.model.Macro;
import com.ebay.cloud.reparo.zabbix.model.Template;

public class APIClient {

	public String zabbixAuth(String az) throws Exception {
		JSONObject params = new JSONObject();
		if (az.startsWith("test")) {
			params.put("user", PaasContext.getProperty("test.zabbix.user"));
			params.put("password",
					PaasContext.getProperty("test.zabbix.password"));
		} else {
			params.put("user", PaasContext.getProperty("opsview.zabbix.user"));
			params.put("password",
					PaasContext.getProperty("opsview.zabbix.password"));
		}
		String response = performCall(az, params, "user.login", null);
		return response;
	}

	private String performCall(String az, JSONObject params, String method,
			String authid) throws Exception {
		JSONObject json = getBaseRequestBody(method, authid);
		json.put("params", params);
		String urlstr = getAPIURL(az);
		LOG.INFO(this, "call zbbix for az "+az+" with url "+urlstr +"and body "+json.toString());
		NetworkResponse resp = NetworkUtil.performZabbix(urlstr,
				new StringEntity(json.toString()), NetworkUtil.OpType.POST,
				NetworkUtil.DATA_TIMEOUT);
		validateResponse(resp);
		String response = resp.getBody();
		LOG.INFO(this, "response for az "+az +" is "+response);
		if (StringUtils.isEmpty(response)) {
			LOG.ERROR(this, "Zabbix response does not have result String");
			throw new Exception("Zabbix response does not have result String");
		}
		JSONObject jsonresponse = JSONObject.fromObject(response);
		String result = jsonresponse.containsKey("result") ? jsonresponse
				.getString("result") : null;
				if (result == null) {
					LOG.ERROR(this, "Zabbix response does not have result String");
					throw new Exception("Zabbix response does not have result String");
				}
				return result;
	}

	private JSONObject performCallToGetJSONObject(String az, JSONObject params,
			String method, String authid) throws Exception {
		String response = this.performCall(az, params, method, authid);
		try {
			JSONObject jsonresponse = JSONObject.fromObject(response);
			return jsonresponse;
		} catch (Exception e) {
			LOG.ERROR(this,
					"Zabbix response does not have result as JSONObject");
			throw new Exception(
					"Zabbix response does not have result as JSONObject");
		}
	}

	private JSONArray performCallToGetJSONArray(String az, JSONObject params,
			String method, String authid) throws Exception {
		String jsonresponse = this.performCall(az, params, method, authid);
		try {
			JSONArray resultArray = JSONArray.fromObject(jsonresponse);
			return resultArray;
		} catch (Exception e) {
			LOG.ERROR(this, "Zabbix response does not have result json array");
			throw new Exception(
					"Zabbix response does not have result json array");
		}

	}

	private JSONObject getBaseRequestBody(String method, String authid) {
		JSONObject json = new JSONObject();
		json.put("jsonrpc", "2.0");
		json.put("method", method);
		json.put("id", PaasContext.getRandom(99999));
		if (authid != null) {
			json.put("auth", authid);
		}
		return json;
	}
	
	private List<Macro> _getMacros(String auth, String az,int id, int type) throws Exception{
		List<Macro> result = new ArrayList<Macro>();
		JSONObject params = new JSONObject();
		params.put("output", "extend");
		//host level 
		if (type==1){
			params.put("hostids", id + "");
		}
		//host group level
		if (type==2){
			params.put("groupids", id + "");
			
		}
		JSONArray response = this.performCallToGetJSONArray(az, params,
				"usermacro.get", auth);
		for (int i = 0; i < response.size(); i++) {
			Macro m = new Macro();
			JSONObject o = response.getJSONObject(i);
			m.setHostId(o.getInt("hostid"));
			m.setMacroId(o.getInt("hostmacroid"));
			m.setMacro(o.getString("macro"));
			m.setValue(o.getString("value"));
			result.add(m);
		}
		return result;
	}

	public List<Macro> getHostMacros(String auth, String az, Host aHost, boolean checkFallBackValue)
			throws Exception {
		List<Macro> result =_getMacros(auth, az, aHost.getHostId(),1);
		if (checkFallBackValue){
			Template aTemplate=this.getTemplateByHost(auth, az,aHost);
			List<Macro> templateMacros=aTemplate.getMacros();
			//merge with host level macros, the list wont be very long, do a simple merge
			for (int i=0;i<templateMacros.size();i++){
				boolean found=false;
				for (int j=0;j<result.size();j++){
					if (templateMacros.get(i).getMacro().equals(result.get(j).getMacro())){
						found=true;
						break;
					}
				}
				if (!found){
				//not found
				//change the host id of template host to be consistent with the host 	
				templateMacros.get(i).setHostId(aHost.getHostId());
				result.add(templateMacros.get(i));
				}
			}

		}
		return result;
	}

	private Template getTemplateByHost(String auth, String az, Host aHost) throws Exception{
		JSONObject params = new JSONObject();
		params.put("output", "extend");
		params.put("selectMacros", "extend");
		params.put("hostids", aHost.getHostId()+"");
		JSONArray response=this.performCallToGetJSONArray(az, params, "template.get", auth);
		JSONObject tResponse=response.getJSONObject(0);
		Template aTemplate=new Template();
		aTemplate.setTemplateId(tResponse.getInt("templateid"));
		aTemplate.setName(tResponse.getString("host"));
		//check has macro or not
		JSONArray mArr=tResponse.getJSONArray("macros");
		if(mArr !=null && mArr.size()>0){
			for (int i=0;i<mArr.size();i++){
				JSONObject mObj=mArr.getJSONObject(i);
				Macro aMacro=new Macro();
				aMacro.setMacro(mObj.getString("macro"));
				aMacro.setValue(mObj.getString("value"));
				aMacro.setHostId(mObj.getInt("hostid"));
				aTemplate.getMacros().add(aMacro);
			}
		}
		return aTemplate;
	}

	public List<Macro> getHostGroupMacros(String auth, String az,
			HostGroup aHostGroup) throws Exception{
		return _getMacros(auth,az, aHostGroup.getGroupId(),2);
	}

	/**
	 * 
	 * @param auth
	 * @param azList
	 * @param hostName
	 * @param checkFallbackValue set to true if want to get host group macro values if not existing in host level
	 * @return
	 * @throws Exception
	 */
	public Map<String, List<Macro>> getHostMacros(String auth,
			List<String> azList, String hostName,boolean checkFallbackValue) throws Exception {
		Map<String, List<Macro>> result = new HashMap<String, List<Macro>>();
		for (String az : azList) {
			result.put(az, this.getHostMacros(auth, az, hostName,checkFallbackValue));
		}
		return result;
	}

	/**
	 * 
	 * @param auth
	 * @param az
	 * @param hostName
	 * @param checkFallbackValue set to true if want to get host group macro values if not existing in host level
	 * @return
	 * @throws Exception
	 */
	public List<Macro> getHostMacros(String auth, String az, String hostName,boolean checkFallbackValue)
			throws Exception {
		Host aHost = this.getHostByName(auth, az, hostName);
		return this.getHostMacros(auth, az, aHost, checkFallbackValue);
	}

	public HostGroup getHostGroupByHost(String auth, String az, Host aHost) throws Exception {
		JSONObject params = new JSONObject();
		params.put("hostids",aHost.getHostId()+"");
		params.put("output", "extend");

		JSONArray result = this.performCallToGetJSONArray(az, params,
				"hostgroup.get", auth);
		JSONObject o = result.getJSONObject(0);
		HostGroup aHostGroup = new HostGroup();
		aHostGroup.setGroupId(o.getInt("groupid"));
		aHostGroup.setName(o.getString("name"));
		return aHostGroup;
	}

	public Host getHostByName(String auth, String az, String hostName)
			throws Exception {
		JSONObject params = new JSONObject();
		params.put("output", "extend");

		JSONObject filter = new JSONObject();
		JSONArray hosts = new JSONArray();
		hosts.add(hostName);
		filter.put("host", hosts);

		params.put("filter", filter);

		JSONArray result = this.performCallToGetJSONArray(az, params,
				"host.get", auth);
		JSONObject o = result.getJSONObject(0);
		Host aHost = new Host();
		aHost.setHost(o.getString("host"));
		aHost.setName(o.getString("name"));
		aHost.setHostId(o.getInt("hostid"));
		return aHost;
	}

	public Macro updateHostMacro(String auth, String az, Macro macro)
			throws Exception {
		if (macro.getHostId() <= 0) {
			throw new Exception("Host id must be provided");
		}

		if (macro.getMacro() == null) {
			throw new Exception("Macro name must be provided");
		}
		if (macro.getMacroId() <= 0) {
			JSONObject params = new JSONObject();
			params.put("hostid", macro.getHostId());
			params.put("macro", macro.getMacro());
			params.put("value", macro.getValue());
			JSONObject result = this.performCallToGetJSONObject(az, params,
					"usermacro.create", auth);
			JSONArray ids = result.getJSONArray("hostmacroids");
			macro.setMacroId(ids.getInt(0));
		}

		// update it
		JSONObject params = new JSONObject();
		params.put("hostmacroid", macro.getMacroId());
		params.put("value", macro.getValue());
		this.performCall(az, params, "usermacro.update", auth);
		return macro;
	}

	private void validateResponse(NetworkResponse resp) throws Exception {
		if (resp == null) {
			throw new Exception("Zabbix Server not available");
		}
		switch (resp.getStatusCode()) {
		case 200:
			return;
		case 400:
			LOG.ERROR(this,
					"Zabbix (" + resp.getStatusCode() + "): " + resp.getBody());
			throw new Exception("Zabbix Request Error (400)");
		case 500:
			LOG.ERROR(this,
					"Zabbix (" + resp.getStatusCode() + "): " + resp.getBody());
			throw new Exception("Zabbix Server Error (500)");
		default:
			LOG.ERROR(this,
					"Zabbix (" + resp.getStatusCode() + "): " + resp.getBody());
			throw new Exception(String.format("Zabbix Server Error (%d)",
					resp.getStatusCode()));
		}
	}

	private String getAPIURL(String az) {
		String urlstr = PaasContext.getProperty("zabbix." + az + ".uri")
				+ "/zabbix/api_jsonrpc.php";
		return urlstr;
	}

	public void zabbixTrigger(String az, String authid, String triggerid,
			JSONObject jsonInput) throws Exception {
		JSONObject params = new JSONObject();
		params.put("triggerids", triggerid);
		params.put("output", "extend");
		params.put("selectFunctions", "extend");

		JSONArray resultArray = this.performCallToGetJSONArray(az, params,
				"trigger.get", authid);

		JSONObject result = (JSONObject) resultArray.get(0);
		String expression = result.containsKey("expression") ? result
				.getString("expression") : null;
				if (expression == null) {
					LOG.ERROR(
							this,
							String.format(
									"Zabbix response does not have expression object. Payload is (%d)",
									params.toString()));
					throw new Exception(
							String.format(
									"Zabbix response does not have expression object. Payload is (%d)",
									params.toString()));
				}

				// parsing expressoin to get threshold value
				String temp_expression = expression
						.substring(expression.indexOf("<") + 1);
				Validate.isTrue(StringUtils.isNotBlank(temp_expression),
						"Failed calculating threshold: Unknown expression" + expression);
				String threshold = null;
				try {
					threshold = temp_expression.substring(0,
							temp_expression.indexOf(")"));
				} catch (Exception ex) {
					throw new Exception(
							String.format(
									"Could not parse the expression %s to get the threshold values ",
									expression));
				}
				Validate.isTrue(StringUtils.isNotBlank(threshold),
						"Threshold value cannot be null. Expression is " + expression);
				
				//Check if threshold value is of type int else get the macro value from zabbix.
				try {
				    Integer.parseInt(threshold);
				} catch (NumberFormatException e) {
				    //get the value from zabbix.
					String hostName = PaasContext.getProperty(
							"auto.capadd.hostname", "StackMetrics");
					List<Macro> macrolist = getHostMacros(authid, az, hostName, true);
					for (Macro macro : macrolist) {
						if (macro.getMacro().equalsIgnoreCase(threshold)) {
							if (macro.getValue() != null) {
								threshold = macro.getValue();
							}
						}
					}
				}

				JSONArray functionsArray = result.containsKey("functions")
						&& (result.get("functions") instanceof JSONArray) ? result
								.getJSONArray("functions") : null;
								if (functionsArray == null) {
									LOG.ERROR(
											this,
											String.format(
													"Zabbix response does not have functions json. Payload is (%d)",
													params.toString()));
									throw new Exception(
											String.format(
													"Zabbix response does not have functions json. Payload is (%d)",
													params.toString()));
								}
								JSONObject functions = (JSONObject) functionsArray.get(0);
								String itemid = functions.containsKey("itemid") ? functions
										.getString("itemid") : null;
										if (itemid == null) {
											LOG.ERROR(
													this,
													String.format(
															"Zabbix response does not have itemid object. Payload is (%d)",
															params.toString()));
											throw new Exception(
													String.format(
															"Zabbix response does not have itemid object. Payload is (%d)",
															params.toString()));
										}
										jsonInput.put("itemid", itemid);
										jsonInput.put("threshold", threshold);
										jsonInput.put("expression", expression);
	}

	public void zabbixItem(String az, String authid, String itemid,
			JSONObject jsonInput) throws Exception {

		JSONObject params = new JSONObject();
		params.put("itemids", itemid);
		params.put("output", "extend");
		params.put("selectFunctions", "extend");

		JSONArray resultArray = this.performCallToGetJSONArray(az, params,
				"item.get", authid);

		JSONObject result = (JSONObject) resultArray.get(0);
		String zabbixcount = result.containsKey("lastvalue") ? result
				.getString("lastvalue") : null;
				jsonInput.put("num", zabbixcount);
				String name = result.containsKey("name") ? result.getString("name")
						: null;

				String[] names = name.split("\\.");
				if (names.length > 5) {
					jsonInput.put("vpc", names[4]);
					jsonInput.put("flavor", names[5]);
				}
	}

	public static void main(String[] args) {
		APIClient client = new APIClient();
		try {
			// PaasContextInit.init();
			String authid = client.zabbixAuth("test");
			System.out.println(authid);
		} catch (Exception e) {
			e.printStackTrace();

		}

	}

}
