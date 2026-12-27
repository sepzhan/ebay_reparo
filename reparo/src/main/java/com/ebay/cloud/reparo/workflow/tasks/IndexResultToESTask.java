package com.ebay.cloud.reparo.workflow.tasks;

import java.util.UUID;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.elasticsearch.ElasticSearchClient;
import com.ebay.cloud.reparo.util.LOG;
import com.google.gson.JsonObject;

/**
 * parse workflow configuration
 * 
 * @author lege
 *
 */
/*@TaskDescription(description = "Index document to elastic search", mockable = true, outputExample = "{"
		+ "\"EsResult\": \"http://c3-metrics.vip.ebay.com:80/infra-hv-blacklist/infrahv-down/_search?q=_id:328caa7f-890e-46f8-93ba-6b6be9b85488&pretty=true\""
		+ "}")
public class IndexResultToESTask extends BaseTask {

	@TaskInput(required = true, alias = "host", description = "The host of elastic search cluster, such as http://elastic-search.vip.ebay.com/")
	private String url;
	@TaskInput(required = true, description = "The target index to indexed")
	private String index;
	@TaskInput(required = true, description = "The document to indexed")
	private String content;
	@TaskInput(required = true, description = "The document type to indexed")
	private String type;
	@TaskInput(required = false, alias = "id", description = "The document id to indexed")
	private String docId;

	@Override
	public boolean validateInput(TaskContext taskContext) throws Exception {
		url = taskContext.getTaskStringFormProperty("host");
		index = taskContext.getTaskStringFormProperty("index");
		content = taskContext.getTaskStringFormProperty("content");
		type = taskContext.getTaskStringFormProperty("type");
		docId = taskContext.getTaskStringFormProperty("id");
		return validateRequiredInputs(taskContext);
	}

	@Override

	public TaskExecutionResult process(TaskContext taskContext, TaskOutput taskOutput) throws Exception{
		if (StringUtils.isBlank(docId)) {

			docId = UUID.randomUUID().toString();
		}
		ElasticSearchClient elasticSearchClient = new ElasticSearchClient(url);
		String link = url + index + "/" + type + "/_search?q=_id:" + docId + "&pretty=true";
		JsonObject jsonObject = new JsonObject();
		try {
			elasticSearchClient.addDocument(index, type, docId, content);
		} catch (Exception e) {
			jsonObject.addProperty("EsResult", e.toString());
			LOG.ERROR(this, "exception happens when index result to es," + e);
			return new TaskExecutionResult(TaskExecutionStatus.FAILED, e.toString());
		}
		jsonObject.addProperty("EsResult", link);
		return new TaskExecutionResult(TaskExecutionStatus.COMPLETED, jsonObject.toString());
	}
}*/
