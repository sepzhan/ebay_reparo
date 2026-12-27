package com.ebay.cloud.reparo.workflow.tasks;

import java.util.ArrayList;
import java.util.List;

import org.apache.commons.lang3.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.workflow.util.JacksonUtil;
import com.ebay.cloud.reparo.workflow.util.JsonPathService;

@TaskDescription(description = "Query CMS using the given CMS expression", mockable = true, outputExample =
		"["
		+ "{"
		+ "    \"childrenKeys\": [],"
		+ "    \"hash\": 1275412038,"
		+ "    \"type\": \"NodeServer\","
		+ "    \"all\": {"
		+ "        \"label\": \"slc07dbgalerabackup.slc07.ebayc3.net\","
		+ "        \"ipaddress\": \"10.153.36.94\","
		+ "        \"_oid\": \"5862ec49e4b0aab68caee1c9\","
		+ "        \"type\": \"virtual\""
		+ "    },"
		+ "    \"service\": \"CMS\","
		+ "    \"children\": {},"
		+ "    \"name\": \"10.153.36.94\","
		+ "    \"keys\": ["
		+ "        \"label\","
		+ "        \"ipaddress\","
		+ "        \"_oid\","
		+ "        \"type\""
		+ "    ]"
		+ "}"
		+ "]")
public class CMSQueryTask extends BaseTask {

	@TaskInput(required = true, description = "CMS Query Expression, such as FQDN[@resourceId=\"${fqdn}\"].hostName!NodeServer.managementServer!AssetServer.nodeServer{@label, @uuid}")
	private String query;
	
	@TaskInput(required = false, description = "Optional. CMS Repo selected, default is cmsdb")
	private String repo;

	@Override
	public boolean validateInput(TaskContext taskContext) throws Exception {
		query = taskContext.getTaskStringFormProperty("query");
		repo = taskContext.getTaskStringFormProperty("repo");
		if(StringUtils.isBlank(repo)) {
        	repo = PaasContext.getProperty("cms.repo");
        }
		return validateRequiredInputs(taskContext);
	}

	@Override
	public TaskExecutionResult process(TaskContext taskContext, TaskOutput taskOutput) throws Exception {
		List<Entity> entities = new ArrayList<>();
		entities = StateServer.getInstance().getCMSManager().getWorkflowClient(repo).searchAllInRepo(query, repo);
		String result = JacksonUtil.toJSon(entities);
		return new TaskExecutionResult(TaskExecutionStatus.COMPLETED, result);
	}
}
