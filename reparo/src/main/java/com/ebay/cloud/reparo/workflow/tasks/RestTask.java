package com.ebay.cloud.reparo.workflow.tasks;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.*;

import com.ebay.cloud.reparo.util.NetworkUtil;
import org.apache.commons.lang3.StringUtils;
import org.springframework.http.*;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.workflow.engine.RestTemplateService;
import com.ebay.cloud.reparo.workflow.util.JacksonUtil;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.web.client.*;

@TaskDescription(description = "Perform one Rest API call using this task.", mockable = true, outputExample = "{"
		+ "    \"headers\":{" + "        \"Server\":[" + "            \"Apache-Coyote/1.1\"" + "        ],"
		+ "        \"Content-Type\":[" + "            \"application/json\"" + "        ],"
		+ "        \"Transfer-Encoding\":[" + "            \"chunked\"" + "        ]," + "        \"Vary\":["
		+ "            \"Accept-Encoding\"" + "        ]," + "        \"Date\":["
		+ "            \"Wed, 03 May 2017 03:49:22 GMT\"" + "        ]" + "    }," + ""
		+ "    \"body\":{ \"status\": { \"statusCode\": 500, \"status\": \"ERROR\", \"message\": \"overview/usage\", \"user\": \"anonymous\", \"executionMsec\": 1, "
		+ "    \"reparoHealthy\": true, \"siteOutage\": false, \"systemTime\": 1493783362 }, \"source\": \"eBay\", \"host\": \"LM-SHC-10000000\", \"uri\": "
		+ "    \"/reparo/overview/usage?output=json\" }," + "" + "    \"statusCode\":\"OK\"" + "}")
public class RestTask extends BaseTask {
	public static final int REQUEST_TIMEOUT = PaasContext.getIntProperty("workflow.rest.task.query.timeout", 60);

	public static final int CONNECT_TIMEOUT = PaasContext.getIntProperty("networkutil.connect.timeout", 5000);
	public static RestTemplateService restTemplateService = new RestTemplateService();

	@TaskInput(required = true, description = "Http request url")
	private String url;

	@TaskInput(required = false, defaultValue = "GET", description = "Http request method, allowed values: GET, POST, HEAD, OPTIONS, PUT, PATCH, DELETE, TRACE")
	private String method;

	@TaskInput(required = false, description = "Http request headers, splited by semicolon, such as Accept:application/json;Content-Type:application/json;")
	private String headers;

	@TaskInput(required = false, description = "Http request body")
	private String body;

	@TaskInput(required = false, description = "Http request timeout in seconds")
	private Integer timeout;

	@TaskInput(required = false, description = "Enroll the error message from exception occurred during the execution")
	private boolean enrollErrorMessage = false;

	@Override
	public boolean validateInput(TaskContext taskContext) throws Exception {
		url = taskContext.getTaskStringFormProperty("url");
		method = taskContext.getTaskStringFormProperty("method");
		if (StringUtils.isBlank(method)) {
			method = "GET";
		}
		headers = taskContext.getTaskStringFormProperty("headers");
		body = taskContext.getTaskStringFormProperty("body");
		try {
			if (StringUtils.isBlank(taskContext.getTaskStringFormProperty("timeout"))) {
				timeout = REQUEST_TIMEOUT;
			} else {
				timeout = Integer.parseInt(taskContext.getTaskStringFormProperty("timeout"));
			}
		} catch (Exception e) {
			timeout = REQUEST_TIMEOUT;
		}
		if (!StringUtils.isEmpty(taskContext.getTaskStringFormProperty("enrollerrormessage"))) {
			enrollErrorMessage = Boolean.parseBoolean(taskContext.getTaskStringFormProperty("enrollerrormessage"));
		}
		return validateRequiredInputs(taskContext);
	}

	@Override
	public TaskExecutionResult process(TaskContext taskContext, TaskOutput taskOutput) throws Exception {
		final HttpHeaders httpHeaders = new HttpHeaders();
		if (StringUtils.isNotBlank(headers)) {
			for (String header : StringUtils.split(headers, ";")) {
				if (StringUtils.isNotBlank(header) && StringUtils.split(header, ":").length == 2) {
					String[] headerInfo = StringUtils.split(header, ":");
					httpHeaders.add(headerInfo[0], headerInfo[1]);
				}
			}
		}

		Future<ResponseEntity<String>> future = null;
		final ExecutorService executor = PaasContext.newSingleThreadExecutor(timeout * 1000);

		future = executor.submit(new Callable<ResponseEntity<String>>() {
			public ResponseEntity<String> call() throws Exception {
				HttpEntity<String> stringEntity = new HttpEntity<String>(body, httpHeaders);
				if(StringUtils.equalsIgnoreCase(HttpMethod.DELETE.toString(),method)
						&&StringUtils.isNotBlank(body)){
					NetworkUtil.NetworkResponse response = NetworkUtil.performDeleteWithBody(url,body,httpHeaders.toSingleValueMap(),timeout*1000);
					ResponseEntity<String> responseEntity = new ResponseEntity<String>(response.getBody(), HttpStatus.valueOf(response.getStatusCode()));
					return responseEntity;

				}else{
					return restTemplateService.exchange(url, HttpMethod.valueOf(method), stringEntity, String.class);
				}
			}
		});

		String output = "";
		ResponseEntity<String> resp = null;
		try {
			resp = future.get(timeout * 1000 + CONNECT_TIMEOUT + 2000, TimeUnit.MILLISECONDS);
			Map<String, Object> respMap = new HashMap<>();
			respMap.put("headers", resp.getHeaders());
			respMap.put("statusCode", resp.getStatusCode());
			String body = resp.getBody();
			JsonNode bodyJson = JacksonUtil.readValue(body, JsonNode.class);
			if (bodyJson != null) {
				respMap.put("body", bodyJson);
			} else {
				respMap.put("body", body);
			}
			output = JacksonUtil.toJSon(respMap);
		} catch (ExecutionException e) {
			Exception ex = (Exception) e.getCause();
			if (ex == null) {
				output = getErrorMessage("http request failure", e);
			} else if (ex instanceof RestClientException) {
				// if get business error when calling api
				if (ex instanceof ResourceAccessException) {
					output = getErrorMessage("Unable to reach the requested address.", ex);
				} else if (ex instanceof HttpStatusCodeException) {
					// Exception thrown when an HTTP 4xx or 5xx is received.
					HttpStatusCodeException hsce = (HttpStatusCodeException) ex;
					Map<String, Object> respMap = new HashMap<>();
					respMap.put("headers", hsce.getResponseHeaders());
					respMap.put("statusCode", hsce.getStatusCode());
					String body = hsce.getResponseBodyAsString();
					JsonNode bodyJson = JacksonUtil.readValue(body, JsonNode.class);
					if (bodyJson != null) {
						respMap.put("body", bodyJson);
					} else {
						respMap.put("body", body);
					}
					output = JacksonUtil.toJSon(respMap);
				} else {
					output = getErrorMessage("http request failure", ex);
				}
			} else if (ex instanceof TimeoutException) {
				output = getErrorMessage("http request timeout.", ex);
			} else if (ex instanceof Exception) {
				output = menageException(ex);
			} else {
				output = getErrorMessage("http request failure", ex);
			}
		} catch (InterruptedException e) {
			output = getErrorMessage("Execution has been interrupted while waiting", e);
		} catch (CancellationException e) {
			output = getErrorMessage("Execution has been cancelled", e);
		} catch (Exception e) {
			LOG.ERROR(this, "exception " + e);
			if (e instanceof TimeoutException) {
				output = getErrorMessage("http request timeout.", e);
			} else {
				output = menageException(e);
			}

			if (resp != null) {
				output += ". Response: " + resp.toString();
			}
		} finally {
			if (future != null && !future.isDone()) {
				future.cancel(true);
			}
			executor.shutdownNow();
		}
		return new TaskExecutionResult(TaskExecutionStatus.COMPLETED, output);
	}

	private String menageException(Exception e) {
		String output;
		if (StringUtils.isNotBlank(e.getMessage())) {
			String errorMsg = e.getMessage().toLowerCase();
			if (errorMsg.indexOf("connection refused") != -1) {
				output = getErrorMessage("http request Connection refused", e);
			} else if (errorMsg.indexOf("timeout") != -1) {
				output = getErrorMessage("http request timeout", e);
			} else {
				output = getErrorMessage("http request failure", e);
			}
		} else {
			output = getErrorMessage("http request failure", e);
		}
		return output;
	}

	private String getErrorMessage(String message, Throwable e) {
		if (enrollErrorMessage) {
			Map<String, Object> respMap = new HashMap<>();
			respMap.put("message", message);
			respMap.put("exceptionMessage", e.getMessage());
			return JacksonUtil.toJSon(respMap);
		} else {
			return message;
		}

	}
}
