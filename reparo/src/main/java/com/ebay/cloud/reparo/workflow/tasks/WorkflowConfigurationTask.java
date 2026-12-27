package com.ebay.cloud.reparo.workflow.tasks;

import java.util.Map;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.workflow.WorkflowConstants;
import com.ebay.cloud.reparo.workflow.util.ParserUtil;

import net.sf.json.JSON;
import net.sf.json.JSONArray;
import net.sf.json.JSONObject;

/**
 * parse workflow configuration
 * 
 * @author lege
 *
 */
@TaskDescription(description = "Use this task to configure the propeties of workflow", outputExample = "{"
		+ "\"whitelist\": \"rabbitmq-cluster,rabbitmq-cluster-01,rabbitmq-cluster-02,rabbitmq-cluster-03,mysql-db-galera\""
		+ "}")
public class WorkflowConfigurationTask extends BaseTask {

	@Override
	public boolean validateInput(TaskContext taskContext) throws Exception {
		return true;
	}

	@Override
	public TaskExecutionResult process(TaskContext workerTaskContext, TaskOutput workerTaskOutput) {
		try {
			Map<String, Object> taskFormProperties = workerTaskContext.getTaskFormProperties();

			JSONObject jsonObject = new JSONObject();
			for (Map.Entry<String, Object> entry : taskFormProperties.entrySet()) {
				String inputKey = entry.getKey();
				// if
				// (inputKey.equalsIgnoreCase(WorkflowConstants.WORKFLOW_OUTPUT)
				// ||
				// inputKey.equalsIgnoreCase(WorkflowConstants.WORKFLOW_INCLUDE_INPUT))
				// {
				// continue;
				// }
				if (entry.getValue() == null || StringUtils.isBlank(entry.getValue().toString())) {
					continue;
				}
				String inputValue = entry.getValue().toString();
				JSON jsonValue = parseInput(inputValue);
				if (null != jsonValue) {
					jsonObject.put(inputKey, jsonValue);
				} else {
					jsonObject.put(inputKey, inputValue);
				}

			}
			return new TaskExecutionResult(TaskExecutionStatus.COMPLETED, jsonObject.toString());
		} catch (Exception e) {
			LOG.ERROR(this, "exception happens when config user input:" + e);
		}
		return new TaskExecutionResult(TaskExecutionStatus.COMPLETED, "exception happens when config user input");

	}

	private JSON parseInput(String inupt) {
		try {

			return JSONObject.fromObject(inupt);
		} catch (Exception e) {
			try {
				return JSONArray.fromObject(inupt);
			} catch (Exception e2) {
				// TODO: handle exception
			}

		}
		return null;

	}
}
