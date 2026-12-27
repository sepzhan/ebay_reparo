package com.ebay.cloud.reparo.workflow.tasks;

import java.util.List;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.util.NetworkUtil.NetworkResponse;
import com.ebay.cloud.reparo.util.NetworkUtil.OpType;
import com.ebay.cloud.reparo.workflow.util.JsonPathService;

import net.sf.json.JSONArray;
import net.sf.json.JSONObject;

@TaskDescription(description = "Query Foreman using the given rest api", mockable = true, outputExample = "[" + "{"
		+ "\"hostgroup\": {" + "    \"name\": \"mysql-db-galera\"," + "    \"id\": 125," + "    \"subnet_id\": null,"
		+ "    \"operatingsystem_id\": null," + "    \"domain_id\": null," + "    \"environment_id\": 3,"
		+ "    \"ancestry\": null," + "    \"parameters\": {}," + "    \"puppetclass_ids\": []" + "}" + "}]")
public class ForemanQueryTask extends BaseTask {

	@TaskInput(required = true, description = "Foreman Query API, such as \"hostgroups?search=host+%3D+${fqdn}\"")
	private String query;

	@TaskInput(required = false, description = "Foreman endpoint, such as https://os-foreman.vip.lvs01.ebayc3.com")
	private String endpoint;

	@Override
	public boolean validateInput(TaskContext taskContext) throws Exception {
		query = taskContext.getTaskStringFormProperty("query");
		endpoint = taskContext.getTaskStringFormProperty("endpoint");
		return validateRequiredInputs(taskContext);
	}

	@Override
	public TaskExecutionResult process(TaskContext taskContext, TaskOutput taskOutput) throws Exception {

		String result = queryForeman(query);
		return new TaskExecutionResult(TaskExecutionStatus.COMPLETED, result);
	}

	private String queryForeman(String query) {
		String authKey = PaasContext.getProperty("foreman.api.authKey");
		if (StringUtils.isBlank(authKey)) {
			LOG.ERROR(this, "Failed to find auth key for foreman");
			return null;
		}

		if (StringUtils.isNotBlank(endpoint)) {
			String url = endpoint + "/api/" + query;
			return queryForeman(url, authKey);
		} else {
			List<String> azList = PaasContext.getListByComma("nova.region.list");
			for (String az : azList) {
				String foremanUrl = PaasContext.getProperty("foreman." + az + ".uri");
				String url = foremanUrl + "/api/" + query;
				String response = queryForeman(url, authKey);
				if (response != null) {
					return response;
				}
			}
		}
		return null;
	}

	private String queryForeman(String url, String authKey) {
		try {

			NetworkResponse resp = NetworkUtil.performForeman(url, null, OpType.GET, authKey,
					NetworkUtil.FOREMAN_TIMEOUT, true);

			if (resp != null && resp.getStatusCode() == 200) {
				String responseStr = resp.getBody();
				LOG.DEBUG(this, "request url is " + url + " and foreman response:" + responseStr);
				if (isValidResult(responseStr)) {
					return responseStr;
				}
			}
		} catch (Exception e) {
			LOG.DEBUG(this, e, "query foreman error:" + url);

		}
		return null;
	}

	private boolean isValidResult(String response) {
		boolean isArray = false;
		boolean isJson = false;
		JSONArray jsonArray = null;
		JSONObject jsonObject = null;
		try {
			jsonArray = JSONArray.fromObject(response);
			if (jsonArray.isArray() && !jsonArray.isEmpty()) {
				isArray = true;
			}
		} catch (Exception e) {
			LOG.DEBUG(this, "valid result, not json array");
			try {
				jsonObject = JSONObject.fromObject(response);
				if (!jsonObject.isNullObject()) {
					isJson = true;
				}

			} catch (Exception ee) {
				LOG.DEBUG(this, "valid result, not json object");
			}
		}

		if (isArray) {
			return true;
		} else if (isJson) {
			JSONArray groups = jsonObject.getJSONArray("results");
			if (groups.isEmpty()) {
				return false;
			} else {
				return true;
			}
		} else {
			return false;
		}
	}
}
