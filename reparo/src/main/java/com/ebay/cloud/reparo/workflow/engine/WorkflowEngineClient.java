package com.ebay.cloud.reparo.workflow.engine;

import java.io.IOException;
import java.io.UnsupportedEncodingException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.xml.stream.XMLStreamException;

import org.apache.commons.lang3.StringUtils;
import org.apache.http.entity.ContentType;
import org.apache.http.entity.StringEntity;
import org.jsoup.HttpStatusException;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.*;

import com.ebay.cloud.reparo.api.data.JobsResult;
import com.ebay.cloud.reparo.auth.AuthManager;
import com.ebay.cloud.reparo.auth.LoginUtil;
import com.ebay.cloud.reparo.bm.management.DefaultPerfromRequest;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.workflow.WorkflowEngineService;
import com.ebay.cloud.reparo.workflow.WorkflowEngineTask;
import com.ebay.cloud.reparo.workflow.WorkflowException;
import com.ebay.cloud.reparo.workflow.entity.MapEntity;
import com.ebay.cloud.reparo.workflow.entity.ModelEntity;
import com.ebay.cloud.reparo.workflow.entity.ProjectMetadataEntity;
import com.ebay.cloud.reparo.workflow.entity.UserProjectAndWorkflowInfo;
import com.ebay.cloud.reparo.workflow.entity.WorkTaskAppearenceDesc;
import com.ebay.cloud.reparo.workflow.entity.WorkTaskFormProperty;
import com.ebay.cloud.reparo.workflow.entity.WorkerTaskEntity;
import com.ebay.cloud.reparo.workflow.entity.WorkflowEngineTaskEntity;
import com.ebay.cloud.reparo.workflow.entity.WorkflowDefinitionEntity;
import com.ebay.cloud.reparo.workflow.entity.WorkflowInstanceEntity;
import com.ebay.cloud.reparo.workflow.entity.WorkflowProjectEntity;
import com.ebay.cloud.reparo.workflow.tasks.TaskContextImpl;
import com.ebay.cloud.reparo.workflow.util.JacksonUtil;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import edu.emory.mathcs.backport.java.util.Collections;

public class WorkflowEngineClient implements WorkflowEngineService {
	public static final int QUERY_TIMEOUT = PaasContext.getIntProperty("workflow.engine.query.timeout", 300 * 1000);
	public static final int QUERY_SUMMER_RETRY_COUNT = PaasContext
			.getIntProperty("workflow.engine.query.summer.retry.count", 3);
	public static final String EXECUTION_ENGINE_ACCOUNT = PaasContext.getProperty("workflow.engine.execution.account",
			"_REPARO_ADMIN");
	private static final String KEYSTONE_AUTH_HEADER = "X-Auth-Token";
	private static final String TRUSTFABRIC_AUTH_HEADER = "X-EBAY-TF-AUTHORIZATION";
	private RestTemplateService restTemplateService;

	public WorkflowEngineClient() {
		restTemplateService = new RestTemplateService();
	}

	@Override
	public String getWorkflowEngineHost() {
		return PaasContext.getProperty("workflow.engine.host", "http://summer.vip.ebay.com");
	}

	public Integer getWorkflowTaskCompleteRetryTimes() {
		return PaasContext.getIntProperty("workflow.engine.retry.task.complete", 3);
	}

	// UserProjectAndWorkflowInfo
	@Override
	public UserProjectAndWorkflowInfo getUserProjectAndWorkflowInfo(String userName) throws Exception {
		String urlstr = getWorkflowEngineHost() + "/api/v2/user/aggregate";
		NetworkResponse resp = getFromSummer(urlstr, userName);

		if (resp.getStatusCode() != HttpStatus.OK) {
			throw new Exception(resp.getBodyAsString());
		}
		return JacksonUtil.readValue(resp.getBodyAsString(), UserProjectAndWorkflowInfo.class);
	}

	// Workflow Definitions
	@Override
	public List<WorkflowDefinitionEntity> getWorkflowDefinitions(String userName) throws Exception {
		String urlstr = getWorkflowEngineHost() + "/api/v2/workflowdef?output=json";
		NetworkResponse resp = getFromSummer(urlstr, userName);

		if (resp.getStatusCode() != HttpStatus.OK) {
			throw new Exception(resp.getBodyAsString());
		}

		return JacksonUtil.toList(resp.getBodyAsString(), WorkflowDefinitionEntity.class);
	}

	// /api/v2/project/{projectId}/workflowdef/{workflowDefKey}/delete
	@Override
	public void deleteWorkflowDefinition(String projectId, String workflowDefinitionkey, String userName) {
		String urlstr = getWorkflowEngineHost() + "/api/v2/project/" + projectId + "/workflowdef/"
				+ workflowDefinitionkey + "/delete?output=json";
		updateSummer(urlstr, HttpMethod.DELETE, null, userName);
	}

	// /api/v2/project/{projectId}/workflowdef/{workflowDefId}/rollback
	@Override
	public void rollbackWorkflowDefinition(String projectId, String workflowDefinitionId, String userName) {
		String urlstr = getWorkflowEngineHost() + "/api/v2/project/" + projectId + "/workflowdef/"
				+ workflowDefinitionId + "/rollback?output=json";
		updateSummer(urlstr, HttpMethod.DELETE, null, userName);
	}

	// /api/v2/project/{projectId}/workflowdef/{workflowDefId}/diagram
	@Override
	public Object getWorkflowDefDiagram(String projectId, String workflowDefinitionId, String userName)
			throws Exception {
		String urlstr = getWorkflowEngineHost() + "/api/v2/project/" + projectId + "/workflowdef/"
				+ workflowDefinitionId + "/diagram";
		NetworkResponse resp = getFromSummer(urlstr, userName, byte[].class,QUERY_SUMMER_RETRY_COUNT);
		if (resp.getStatusCode() != HttpStatus.OK) {
			throw new Exception(resp.getBodyAsString());
		}
		return resp.getBody();
	}

	// /api/v2/project/{projectId}/workflowdef/{workflowDefId}/json
	@Override
	public List<WorkTaskAppearenceDesc> getWorkflowDefTasksAppearenceDesc(String projectId, String workflowDefinitionId,
			String userName) throws IOException {
		String urlstr = getWorkflowEngineHost() + "/api/v2/project/" + projectId + "/workflowdef/"
				+ workflowDefinitionId + "/json";
		NetworkResponse resp = getFromSummer(urlstr, userName);

		if (resp.getStatusCode() != HttpStatus.OK) {
			return new ArrayList<>();
		}
		List<WorkTaskAppearenceDesc> workTaskAppearenceDescs = new ArrayList<>();
		JsonParser parser = new JsonParser();
		JsonObject taskDescJSONObject = parser.parse(resp.getBodyAsString()).getAsJsonObject();
		JsonArray taskJSONArray = taskDescJSONObject.get("childShapes").getAsJsonArray();

		for (int i = 0; i < taskJSONArray.size(); i++) {
			boolean existoutput = false;
			JsonObject task = taskJSONArray.get(i).getAsJsonObject();
			String type = task.get("stencil").getAsJsonObject().get("id").getAsString();
			String taskKey = null;
			String taskName = null;
			Integer ux, uy, lx, ly;
			JsonObject taskFormJsonObject = task.get("properties").getAsJsonObject();
			List<WorkTaskFormProperty> workTaskFormProperties = new ArrayList<>();
			if ("StartNoneEvent".equals(type)) {
				taskKey = "Start";
				taskName = "Start";
			} else if ("EndNoneEvent".equals(type)) {
				taskKey = "END";
				taskName = "END";
			} else if ("UserTask".equals(type)) {
				taskKey = taskFormJsonObject.get("overrideid").getAsString();
				taskName = taskFormJsonObject.get("name").getAsString();

				if (!taskFormJsonObject.has("formproperties")) {
					LOG.DEBUG(this, "Null formproperties detected: " + taskKey + ": " + taskName);
				} else {
					JsonObject formProperties = taskFormJsonObject.get("formproperties").getAsJsonObject();
					if (!formProperties.isJsonNull()) {
						JsonArray properties = formProperties.get("formProperties").getAsJsonArray();

						for (int j = 0; j < properties.size(); j++) {
							JsonObject pro = properties.get(j).getAsJsonObject();
							WorkTaskFormProperty workTaskFormProperty = new WorkTaskFormProperty();
							String id = pro.get("id").isJsonNull() ? null : pro.get("id").getAsString();
							if ("output".equals(id)) {
								existoutput = true;
							}
							workTaskFormProperty.setId(pro.get("id").isJsonNull() ? null : pro.get("id").getAsString());
							workTaskFormProperty
									.setName(pro.get("name").isJsonNull() ? null : pro.get("name").getAsString());
							workTaskFormProperty.setExpression(
									pro.get("expression").isJsonNull() ? null : pro.get("expression").getAsString());
							workTaskFormProperty
									.setType(pro.get("type").isJsonNull() ? null : pro.get("type").getAsString());
							workTaskFormProperties.add(workTaskFormProperty);
						}
						if (!existoutput) {
							WorkTaskFormProperty outputProperty = new WorkTaskFormProperty();
							outputProperty.setId("output");
							outputProperty.setExpression(taskKey + "_output");
							workTaskFormProperties.add(outputProperty);
						}

					}
				}

			} else {
				continue;
			}
			JsonObject bounds = task.get("bounds").getAsJsonObject();
			ux = bounds.get("upperLeft").getAsJsonObject().get("x").getAsInt();
			uy = bounds.get("upperLeft").getAsJsonObject().get("y").getAsInt();
			lx = bounds.get("lowerRight").getAsJsonObject().get("x").getAsInt();
			ly = bounds.get("lowerRight").getAsJsonObject().get("y").getAsInt();

			WorkTaskAppearenceDesc workTaskAppearenceDesc = new WorkTaskAppearenceDesc(taskKey, taskName);
			workTaskAppearenceDesc.setUpperleftX(ux);
			workTaskAppearenceDesc.setUpperleftY(uy);
			workTaskAppearenceDesc.setLowerrightX(lx);
			workTaskAppearenceDesc.setLowerrightY(ly);
			// Disable this for security concern
			workTaskAppearenceDesc.setFormProperties(workTaskFormProperties);
			// workTaskAppearenceDesc.setFormProperties(new
			// ArrayList<WorkTaskFormProperty>());
			workTaskAppearenceDescs.add(workTaskAppearenceDesc);

		}

		return workTaskAppearenceDescs;
	}

	// Models
	@Override
	public List<ModelEntity> getModels(String userName) {
		String urlstr = getWorkflowEngineHost() + "/api/v2/model?output=json";
		NetworkResponse resp = getFromSummer(urlstr, userName);

		if (resp.getStatusCode() != HttpStatus.OK) {
			return new ArrayList<>();
		}

		return JacksonUtil.toList(resp.getBodyAsString(), ModelEntity.class);
	}

	// /api/v2/project/{projectId}/model
	@Override
	public String createModel(String projectId, String name, String description, String userName, String jsonNode) {
		Map<String, Object> map = new HashMap<String, Object>();
		map.put("name", name);
		map.put("description", description);
		if (StringUtils.isNotBlank(jsonNode)) {
			map.put("node", jsonNode);
		}
		String json = JacksonUtil.toJSon(map);
		String urlstr = getWorkflowEngineHost() + "/api/v2/project/" + projectId + "/model?output=json";
		NetworkResponse resp = updateSummer(urlstr, HttpMethod.POST, json, userName);

		if (resp.getStatusCode() != HttpStatus.OK || resp == null) {
			return null;
		}

		return getMapEntity(resp.getBodyAsString()).get("modelId").toString();
	}

	// /api/v2/project/{projectId}/model/{modelId}/deploy
	@Override
	public String deployModel(String projectId, String modelId, String userName) throws Exception {
		String urlstr = getWorkflowEngineHost() + "/api/v2/project/" + projectId + "/model/" + modelId
				+ "/deploy?output=json";
		NetworkResponse resp = updateSummer(urlstr, HttpMethod.POST, null, userName);

		if (resp.getStatusCode() != HttpStatus.OK) {
			throw new Exception("Caused by: " + resp.getStatusCode() + " " + resp.getBodyAsString());
		}

		// {"message":"Deploy success, deloyment
		// id=1185001","deploymentId":"1185001"}
		Map<String, Object> map = getMapEntity(resp.getBodyAsString());
		return map.get("deploymentId").toString();
	}

	// /api/v2/project/{projectId}/model/{modelId}/delete
	@Override
	public void deleteModel(String projectId, String modelId, String userName) {
		String urlstr = getWorkflowEngineHost() + "/api/v2/project/" + projectId + "/model/" + modelId
				+ "/delete?output=json";
		updateSummer(urlstr, HttpMethod.DELETE, null, userName);
	}

	// /api/v2/project/{projectId}/model/{modelId}/diagram
	@Override
	public Object getModelDiagram(String projectId, String modelId, String userName) throws Exception {
		String urlstr = getWorkflowEngineHost() + "/api/v2/project/" + projectId + "/model/" + modelId + "/diagram";
		NetworkResponse resp = getFromSummer(urlstr, userName, byte[].class,QUERY_SUMMER_RETRY_COUNT);
		if (resp.getStatusCode() != HttpStatus.OK) {
			throw new Exception(resp.getBodyAsString());
		}
		return resp.getBody();
	}

	// /api/v2/project/{projectId}/model/{modelId}/clone
	@Override
	public String cloneModel(String projectId, String modelId, String userName) throws Exception {
		String urlstr = getWorkflowEngineHost() + "/api/v2/project/" + projectId + "/model/" + modelId + "/clone";
		NetworkResponse resp = updateSummer(urlstr, HttpMethod.POST, null, userName);
		if (resp.getStatusCode() != HttpStatus.OK) {
			throw new Exception(resp.getBodyAsString());
		}
		Map<String, Object> map = getMapEntity(resp.getBodyAsString());
		return map.get("modelId").toString();
	}

	// Workflows
	@Override
	public WorkflowInstanceEntity startWorkflow(String projectId, String workflowDefinitionKey, String workflowInputs,
			String userName) throws Exception {
		String urlstr = getWorkflowEngineHost() + "/api/v2/project/" + projectId + "/workflow/" + workflowDefinitionKey
				+ "/start?output=json";
		if (PaasContext.getBooleanProperty("workflow.engine.execution.second.auth.enabled", true)) {
			userName = EXECUTION_ENGINE_ACCOUNT;
		}
		NetworkResponse resp;
		if (PaasContext.isDev() || PaasContext.isQa()) {
			resp = workflowOperation(urlstr, NetworkUtil.OpType.POST, workflowInputs, userName);
		} else {
			resp = updateSummer(urlstr, HttpMethod.POST, workflowInputs, userName, QUERY_SUMMER_RETRY_COUNT);
		}

		if (resp.getStatusCode() != HttpStatus.OK) {
			LOG.ERROR(this, "Failed to start workflow: " + resp.getBodyAsString());
			throw new Exception(resp.getBodyAsString());
		}

		return JacksonUtil.readValue(resp.getBodyAsString(), WorkflowInstanceEntity.class);
	}

	private NetworkResponse workflowOperation(String url, NetworkUtil.OpType opType, String requestBody, String userName) throws Exception {
		LOG.INFO(this, "Using customized rest client for qa to workflow operation: " + requestBody);
		final StringEntity strEntity = new StringEntity(requestBody, ContentType.APPLICATION_JSON);
		strEntity.setContentType("application/json");
		String keystoneToken = getKeystoneToken(userName);
		String trustFabricToken = getTrustFabricAuthorization();
		if (StringUtils.isBlank(keystoneToken) && StringUtils.isBlank(trustFabricToken)) {
			// Sleep and Retry
			Thread.sleep(5000);
			keystoneToken = getKeystoneToken(userName);
			trustFabricToken = getTrustFabricAuthorization();
		}
		if (StringUtils.isBlank(keystoneToken) && StringUtils.isBlank(trustFabricToken)) {
			return new NetworkResponse(HttpStatus.INTERNAL_SERVER_ERROR,
					"Neither Keystone nor TrustFabric authentication is available for user: " + userName);
		}
		String resp = NetworkUtil.perform(url, strEntity, opType, null, null, null,
				keystoneToken, trustFabricToken, null,
				NetworkUtil.POST_TIMEOUT, true);
		NetworkResponse networkResponse = JacksonUtil.readValue(resp, NetworkResponse.class);
		return networkResponse == null ? new NetworkResponse(HttpStatus.BAD_REQUEST, resp) : networkResponse;
	}

	@Override
	public WorkflowInstanceEntity getWorkflowById(String projectId, String workflowId, String userName) {
		String urlstr = getWorkflowEngineHost() + "/api/v2/project/" + projectId + "/workflow/" + workflowId
				+ "?output=json";
		NetworkResponse resp = getFromSummer(urlstr, userName);

		if (resp.getStatusCode() != HttpStatus.OK) {
			return new WorkflowInstanceEntity();
		}

		return JacksonUtil.readValue(resp.getBodyAsString(), WorkflowInstanceEntity.class);
	}

	@Override
	public void endWorkflowByWorkflowId(String projectId, String processInstanceId) {
		String urlstr = getWorkflowEngineHost() + "/api/v2/project/" + projectId + "/workflow/" + processInstanceId
				+ "/end?output=json";
		updateSummer(urlstr, HttpMethod.DELETE, null, EXECUTION_ENGINE_ACCOUNT, QUERY_SUMMER_RETRY_COUNT);
	}

	@Override
	public void endWorkflow(String projectId, String processDefinitionId, String executionId) {
		String urlstr = getWorkflowEngineHost() + "/api/v2/project/" + projectId + "/workflow/" + processDefinitionId
				+ "/" + executionId + "/end?output=json";
		updateSummer(urlstr, HttpMethod.PUT, null, EXECUTION_ENGINE_ACCOUNT, QUERY_SUMMER_RETRY_COUNT);
	}

	@Override
	public boolean isWorkflowDone(String projectId, String processInstanceId) {
		String urlstr = getWorkflowEngineHost() + "/api/v2/project/" + projectId + "/workflow/" + processInstanceId
				+ "/status";
		NetworkResponse resp = getFromSummer(urlstr, EXECUTION_ENGINE_ACCOUNT);

		if (resp.getStatusCode() != HttpStatus.OK) {
			return false;
		}

		Map<String, Object> map = getMapEntity(resp.getBodyAsString());
		return StringUtils.equalsIgnoreCase("true", map.get("status").toString());
	}

	@Override
	public Object getWorkflowDiagram(String projectId, String workflowDefinitionId, String workflowInstanceId,
			String userName) throws Exception {
		String urlstr = getWorkflowEngineHost() + "/api/v2/project/" + projectId + "/workflow/" + workflowDefinitionId
				+ "/" + workflowInstanceId + "/diagram";
		NetworkResponse resp = getFromSummer(urlstr, userName, byte[].class,QUERY_SUMMER_RETRY_COUNT);
		if (resp.getStatusCode() != HttpStatus.OK) {
			throw new Exception(resp.getBodyAsString());
		}
		return resp.getBody();
	}

	// Tasks
	@Override
	public WorkflowEngineTask findNextTask(String processInstanceId) {
		String urlstr = getWorkflowEngineHost() + "/task/" + processInstanceId + "/next";
		NetworkResponse resp = getFromSummer(urlstr, EXECUTION_ENGINE_ACCOUNT);

		if (resp.getStatusCode() != HttpStatus.OK) {
			return new TaskContextImpl(new WorkflowEngineTaskEntity());
		}

		WorkflowEngineTaskEntity entity = JacksonUtil.readValue(resp.getBodyAsString(), WorkflowEngineTaskEntity.class);
		return new TaskContextImpl(entity);
	}

	@Override
	public List<WorkflowEngineTask> findNextTasks(String processInstanceId) {
		String urlstr = getWorkflowEngineHost() + "/task/" + processInstanceId + "/nexts";
		NetworkResponse resp = getFromSummer(urlstr, EXECUTION_ENGINE_ACCOUNT);

		if (resp.getStatusCode() != HttpStatus.OK) {
			return new ArrayList<>();
		}

		List<WorkflowEngineTaskEntity> entities = JacksonUtil.toList(resp.getBodyAsString(),
				WorkflowEngineTaskEntity.class);
		List<WorkflowEngineTask> list = new ArrayList<>();
		if (null != entities && !entities.isEmpty()) {
			Collections.sort(entities);
			for (WorkflowEngineTaskEntity entity : entities) {
				list.add(new TaskContextImpl(entity));
			}
		}

		return list;
	}

	@Override
	public Boolean completeTask(String taskId, Map<String, Object> variables) throws Exception {
		String urlstr = getWorkflowEngineHost() + "/task/" + taskId + "/complete?output=json";
		String requestBody = JacksonUtil.toJSon(variables);

		NetworkResponse resp;
		if (PaasContext.isDev() || PaasContext.isQa()) {
			resp = workflowOperation(urlstr, NetworkUtil.OpType.PUT, requestBody, EXECUTION_ENGINE_ACCOUNT);
		} else {
			resp = updateSummer(urlstr, HttpMethod.PUT, requestBody, EXECUTION_ENGINE_ACCOUNT,
					getWorkflowTaskCompleteRetryTimes());
		}

		if (resp.getStatusCode() != HttpStatus.OK) {
			String errMessage = resp.getBodyAsString();

			LOG.ERROR(this, "Failed to complete task: " + errMessage);

			if (StringUtils.isNotBlank(errMessage) && errMessage.matches(".*error: task \\d+ doesn't exist.*")) {
				throw new WorkflowException.TaskNotExistsException(errMessage);
			} else {
				throw new Exception(errMessage);
			}
		}
		return true;
	}

	@Override
	public Map<String, Object> getTaskProperties(String taskId) {
		String urlstr = getWorkflowEngineHost() + "/task/" + taskId + "/propery";
		NetworkResponse resp = getFromSummer(urlstr, EXECUTION_ENGINE_ACCOUNT);

		if (resp.getStatusCode() != HttpStatus.OK) {
			return new HashMap<>();
		}

		return getMapEntity(resp.getBodyAsString());
	}

	// User
	@Override
	public List<WorkflowProjectEntity> getUserWorkflowProjects(String userName) throws Exception {
		String urlstr = getWorkflowEngineHost() + "/api/v2/project?output=json";
		NetworkResponse resp = getFromSummer(urlstr, userName);

		if (resp.getStatusCode() != HttpStatus.OK) {
			return new ArrayList<>();
		}

		return JacksonUtil.toList(resp.getBodyAsString(), WorkflowProjectEntity.class);
	}

	// Utils
	private NetworkResponse getFromSummer(String url, String userName) {
		return getFromSummer(url, userName, String.class, QUERY_SUMMER_RETRY_COUNT);
	}

	private <T> NetworkResponse getFromSummer(String url, String userName, Class<T> claz, int retryCount){
		if (retryCount <= 0) {
			return getFromSummer(url, userName, claz);
		} else if (retryCount > QUERY_SUMMER_RETRY_COUNT) {
			retryCount = QUERY_SUMMER_RETRY_COUNT;
		}
		while (retryCount > 0) {
			try {
				return getFromSummer(url, userName, claz);
			} catch (RestClientException e) {
				retryCount--;
				if (retryCount == 0) {
					throw e;
				}
				// Sleep 1 second before next try
				try {
					Thread.sleep(1000 * 1);
				} catch (InterruptedException ex) {
				}
			}
		}
		return new NetworkResponse(HttpStatus.INTERNAL_SERVER_ERROR, "Summer error on GET request for \"" + url);
	}

	private <T> NetworkResponse getFromSummer(String url, String userName, Class<T> claz) {
		try {
			HttpHeaders headers = new HttpHeaders();
			String keystoneToken = getKeystoneToken(userName);
			String trustFabricToken = getTrustFabricAuthorization();
			if (StringUtils.isBlank(keystoneToken) && StringUtils.isBlank(trustFabricToken)) {
				return new NetworkResponse(HttpStatus.INTERNAL_SERVER_ERROR,
						"Neither Keystone nor TrustFabric authentication is available for user: " + userName);
			}
			addSummerAuthHeaders(headers, keystoneToken, trustFabricToken);
			HttpEntity<String> stringEntity = new HttpEntity<String>(headers);


			ResponseEntity<T> resp = restTemplateService.exchange(url, HttpMethod.GET, stringEntity, claz);
			if (resp.getStatusCode() != org.springframework.http.HttpStatus.OK) {
				logSummerError(url, resp.getStatusCode(), resp.getBody().toString(), HttpMethod.GET);
			}
			if (resp.getBody() instanceof String) {
				String responseBody = (String) resp.getBody();
				NetworkResponse networkResponse = JacksonUtil.readValue(responseBody, NetworkResponse.class);
				if (networkResponse != null) {
					return networkResponse;
				}
			}
			return new NetworkResponse(resp.getStatusCode(), resp.getBody());
		} catch (RestClientException e) {
			if (e instanceof HttpStatusCodeException) {
				HttpStatus statusCode = ((HttpStatusCodeException) e).getStatusCode();
				String responseBody = ((HttpStatusCodeException) e).getResponseBodyAsString();
				logSummerError(url, statusCode, responseBody, HttpMethod.GET);
				if (HttpStatus.REQUEST_TIMEOUT.equals(statusCode) || HttpStatus.GATEWAY_TIMEOUT.equals(statusCode)) {
					throw e;
				} else {
					NetworkResponse networkResponse = JacksonUtil.readValue(responseBody, NetworkResponse.class);
					return networkResponse == null ? new NetworkResponse(statusCode, responseBody) : networkResponse;
				}
			}else if(e instanceof ResourceAccessException){
				logSummerError(url, null, e.getMessage(), HttpMethod.GET);
				throw e;
			}else{
				logSummerError(url, null, e.getMessage(), HttpMethod.GET);
				return new NetworkResponse(HttpStatus.INTERNAL_SERVER_ERROR, e.getMessage());
			}
		} catch (Exception e) {
			logSummerError(url, null, e.getMessage(), HttpMethod.GET);
			return new NetworkResponse(HttpStatus.INTERNAL_SERVER_ERROR, e.getMessage());
		}
	}

	private void logSummerError(String url, HttpStatus statusCode, String responseBody, HttpMethod httpMethod) {
		LOG.ERROR(this, "[SUMMER]["+httpMethod.toString() +"];"+
				"[PATH]:" + url + ";" +
				"[HTTP CODE]:" + statusCode + ";" +
				"[ERROR]: " + responseBody);
	}

	private NetworkResponse updateSummer(String url, HttpMethod httpMethod, String requestBody, String userName,
			int retryCount) {
		if (retryCount <= 0) {
			return updateSummer(url, httpMethod, requestBody, userName);
		} else if (retryCount > QUERY_SUMMER_RETRY_COUNT) {
			retryCount = QUERY_SUMMER_RETRY_COUNT;
		}
		while (retryCount > 0) {
			try {
				return updateSummer(url, httpMethod, requestBody, userName);
			} catch (RestClientException e) {
				retryCount--;
				if (retryCount == 0) {
					throw e;
				}
			}
			// Sleep 1 second before next try
			try {
				Thread.sleep(1000 * 1);
			} catch (InterruptedException e) {
			}
		}
		return new NetworkResponse(HttpStatus.INTERNAL_SERVER_ERROR,
				"Summer error on " + httpMethod.name() + " request for \"" + url);
	}
	
	private NetworkResponse updateSummer(String url, HttpMethod httpMethod, String requestBody, String userName) {
		try {
			HttpHeaders headers = new HttpHeaders();
			MediaType type = MediaType.parseMediaType("application/json; charset=UTF-8");
			headers.setContentType(type);
			headers.add("Accept", MediaType.APPLICATION_JSON.toString());
			String keystoneToken = getKeystoneToken(userName);
			String trustFabricToken = getTrustFabricAuthorization();
			if (StringUtils.isBlank(keystoneToken) && StringUtils.isBlank(trustFabricToken)) {
				// Sleep and Retry
				Thread.sleep(5000);
				keystoneToken = getKeystoneToken(userName);
				trustFabricToken = getTrustFabricAuthorization();
			}
			if (StringUtils.isBlank(keystoneToken) && StringUtils.isBlank(trustFabricToken)) {
				return new NetworkResponse(HttpStatus.INTERNAL_SERVER_ERROR,
						"Neither Keystone nor TrustFabric authentication is available for user: " + userName);
			}
			addSummerAuthHeaders(headers, keystoneToken, trustFabricToken);
			HttpEntity<String> stringEntity = new HttpEntity<String>(requestBody, headers);
			ResponseEntity<String> resp = restTemplateService.exchange(url, httpMethod, stringEntity, String.class);
			HttpStatus statusCode = resp.getStatusCode();
			String responseBody = resp.getBody();
			if (statusCode != org.springframework.http.HttpStatus.OK) {
				logSummerError(url, statusCode, responseBody, httpMethod);
			}
			NetworkResponse networkResponse = JacksonUtil.readValue(resp.getBody(), NetworkResponse.class);
			return networkResponse==null?new NetworkResponse(statusCode, resp.getBody()):networkResponse;
		} catch (RestClientException e) {
			if (e instanceof HttpStatusCodeException) {
				HttpStatus statusCode = ((HttpStatusCodeException) e).getStatusCode();
				String responseBody = ((HttpStatusCodeException) e).getResponseBodyAsString();
				logSummerError(url, statusCode, responseBody, httpMethod);
				if (HttpStatus.REQUEST_TIMEOUT.equals(statusCode) || HttpStatus.GATEWAY_TIMEOUT.equals(statusCode)) {
					throw e;
				} else {
					NetworkResponse networkResponse = JacksonUtil.readValue(responseBody, NetworkResponse.class);
					return networkResponse == null ? new NetworkResponse(statusCode, responseBody) : networkResponse;
				}
			}else if(e instanceof ResourceAccessException){
				logSummerError(url, null, e.getMessage(), httpMethod);
				throw e;
			}else{
				logSummerError(url, null, e.getMessage(), httpMethod);
				return new NetworkResponse(HttpStatus.INTERNAL_SERVER_ERROR, e.getMessage());
			}
		} catch (Exception e) {
			logSummerError(url, null, e.getMessage(), httpMethod);
			return new NetworkResponse(HttpStatus.INTERNAL_SERVER_ERROR, e.getMessage());
		}
	}

	private String getKeystoneToken(String userName) {
		if (StringUtils.equalsIgnoreCase(userName, EXECUTION_ENGINE_ACCOUNT)) {
			return AuthManager.getInstance().getAuthToken();
		}
		return LoginUtil.getUserKeystoneToken(userName);
	}

	private String getTrustFabricAuthorization() {
		try {
			String token = DefaultPerfromRequest.getTrustFabricToken();
			if (StringUtils.isBlank(token)) {
				LOG.WARN(this, "TrustFabric token is unavailable; Summer request may continue with Keystone authentication.");
				return null;
			}
			return "Bearer " + token;
		} catch (Exception e) {
			LOG.WARN(this, e, "Failed to get TrustFabric token; Summer request may continue with Keystone authentication.");
			return null;
		}
	}

	static void addSummerAuthHeaders(HttpHeaders headers, String keystoneToken, String trustFabricToken) {
		if (StringUtils.isNotBlank(keystoneToken)) {
			headers.add(KEYSTONE_AUTH_HEADER, keystoneToken);
		}
		if (StringUtils.isNotBlank(trustFabricToken)) {
			headers.add(TRUSTFABRIC_AUTH_HEADER, trustFabricToken);
		}
	}

	public Map<String, Object> getMapEntity(String content) {
		if (StringUtils.isBlank(content)) {
			return new HashMap<>();
		}
		return JacksonUtil.readValue(content, MapEntity.class);
	}

	public String convertWorkflowDefinitionToModel(String processDefinitionId, String userName)
			throws UnsupportedEncodingException, XMLStreamException {
		String urlstr = getWorkflowEngineHost() + "/workflow/convert2model/" + processDefinitionId + "?output=json";
		NetworkResponse resp = updateSummer(urlstr, HttpMethod.POST, null, userName);

		if (resp.getStatusCode() != HttpStatus.OK) {
			return null;
		}
		Map<String, Object> map = getMapEntity(resp.getBodyAsString());
		return map.get("modelId").toString();
	}

	@Override
	public Boolean syncTaskToWorkflowEngine(WorkerTaskEntity workerTaskEntity, String userName) {
		String urlstr = getWorkflowEngineHost() + "/execution_engine/reparo/worker_task";
		NetworkResponse resp = updateSummer(urlstr, HttpMethod.POST, JacksonUtil.toJSon(workerTaskEntity), userName);

		if (resp.getStatusCode() != HttpStatus.OK) {
			return false;
		}
		return true;
	}

	@Override
	public Boolean syncTasksToWorkflowEngine(Collection<WorkerTaskEntity> workerTaskEntities, String userName) {
		String urlstr = getWorkflowEngineHost() + "/execution_engine/reparo/worker_task/sync";
		NetworkResponse resp = updateSummer(urlstr, HttpMethod.POST, JacksonUtil.toJSon(workerTaskEntities), userName);

		if (resp.getStatusCode() != HttpStatus.OK) {
			return false;
		}
		return true;
	}

	// Project metadata
	@Override
	public List<ProjectMetadataEntity> getProjectMetadata(String projectId, String userName) throws Exception {
		String urlstr = getWorkflowEngineHost() + "/api/v2/project/" + projectId + "/metadata";
		NetworkResponse resp = getFromSummer(urlstr, userName);

		if (resp.getStatusCode() != HttpStatus.OK) {
			throw new Exception(resp.getBodyAsString());
		}

		return JacksonUtil.toList(resp.getBodyAsString(), ProjectMetadataEntity.class);
	}

	@Override
	public Boolean createProjectMetadata(String projectId, String metadatasInJson, String userName) {
		String urlstr = getWorkflowEngineHost() + "/api/v2/project/" + projectId + "/metadata";
		NetworkResponse resp = updateSummer(urlstr, HttpMethod.POST, metadatasInJson, userName);

		if (resp.getStatusCode() != HttpStatus.OK) {
			return false;
		}
		return true;
	}

	@Override
	public Boolean updateProjectMetadata(String projectId, String metadatasInJson, String userName) throws Exception {
		String urlstr = getWorkflowEngineHost() + "/api/v2/project/" + projectId + "/metadata";
		NetworkResponse resp = updateSummer(urlstr, HttpMethod.PUT, metadatasInJson, userName);

		if (resp.getStatusCode() != HttpStatus.OK) {
			return false;
		}
		return true;
	}

	@Override
	public Boolean resetProjectMetadata(String projectId, String metadatasInJson, String userName) throws Exception {
		String urlstr = getWorkflowEngineHost() + "/api/v2/project/" + projectId + "/metadata/reset";
		NetworkResponse resp = updateSummer(urlstr, HttpMethod.POST, metadatasInJson, userName);

		if (resp.getStatusCode() != HttpStatus.OK) {
			return false;
		}
		return true;
	}

	@Override
	public Boolean deleteProjectMetadata(String projectId, String userName) throws Exception {
		String urlstr = getWorkflowEngineHost() + "/api/v2/project/" + projectId + "/metadata";
		NetworkResponse resp = updateSummer(urlstr, HttpMethod.DELETE, null, userName);

		if (resp.getStatusCode() != HttpStatus.OK) {
			return false;
		}
		return true;
	}

	@Override
	public Boolean deleteProjectMetadataByKey(String projectId, String key, String userName) throws Exception {
		String urlstr = getWorkflowEngineHost() + "/api/v2/project/" + projectId + "/metadata/" + key;
		NetworkResponse resp = updateSummer(urlstr, HttpMethod.DELETE, null, userName);

		if (resp.getStatusCode() != HttpStatus.OK) {
			return false;
		}
		return true;
	}

	@Override
	public WorkflowDefinitionEntity getWorkflowMetadata(String projectId, String workflowDefinitionId, String userName)
			throws Exception {
		String urlstr = getWorkflowEngineHost() + "/api/v2/project/" + projectId + "/workflowdef/"
				+ workflowDefinitionId + "/metadata";
		NetworkResponse resp = getFromSummer(urlstr, userName);

		if (resp.getStatusCode() != HttpStatus.OK) {
			throw new Exception(resp.getBodyAsString());
		}

		return JacksonUtil.readValue(resp.getBodyAsString(), WorkflowDefinitionEntity.class);

	}

	public static class NetworkResponse {
		private HttpStatus statusCode;
		private Object body;
		private String hostname;

		NetworkResponse() {
			this.statusCode = org.springframework.http.HttpStatus.OK;
			this.body = "{}";
		}

		public NetworkResponse(HttpStatus statusCode, Object body) {
			this.statusCode = statusCode;
			this.body = body;
		}

		public Object getBody() {
			return body;
		}

		public void setBody(Object body) {
			this.body = body;
		}

		public HttpStatus getStatusCode() {
			return statusCode;
		}

		public void setStatusCode(HttpStatus statusCode) {
			this.statusCode = statusCode;
		}

		public String getBodyAsString() {
			if (body == null) {
				return "";
			}
			if (body instanceof String) {
				return body.toString();
			}
			return JacksonUtil.toJSon(body);
		}

		public String getHostname() {
			return hostname;
		}

		public void setHostname(String hostname) {
			this.hostname = hostname;
		}
	}
}
