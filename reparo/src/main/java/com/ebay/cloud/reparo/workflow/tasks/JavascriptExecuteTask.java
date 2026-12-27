package com.ebay.cloud.reparo.workflow.tasks;

import java.util.Map;

import javax.script.ScriptException;

import org.apache.commons.lang3.StringUtils;

import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.workflow.entity.MapEntity;
import com.ebay.cloud.reparo.workflow.util.JacksonUtil;

@TaskDescription(description = "Javascript execute task", mockable = true, outputExample = "based on the outputVariables")
public class JavascriptExecuteTask extends ScriptExecuteTask {
	private String outVariable;

	JavascriptExecuteTask() {
		scriptType = ScriptType.javascript;
	}

	@Override
	public boolean validateInput(TaskContext taskContext) throws Exception {
		outVariable = taskContext.getTaskStringFormProperty("outvariable");
		return super.validateInput(taskContext);
	}

	@Override
	public TaskExecutionResult process(TaskContext workerTaskContext, TaskOutput workerTaskOutput) throws Exception {
		try {
			if (StringUtils.isBlank(outVariable)) {
				return super.process(workerTaskContext, workerTaskOutput);
			}

			outputVariables = outVariable;
			TaskExecutionResult taskExecutionResult = super.process(workerTaskContext, workerTaskOutput);
			Map<String, Object> resultMap = JacksonUtil.readValue(taskExecutionResult.getResult(), MapEntity.class);

			String result = JacksonUtil.toJSon(resultMap.get(outVariable));
			return new TaskExecutionResult(taskExecutionResult.getStatus(), result);
		} catch (ScriptException e) {
			LOG.ERROR(this, e, "exception happens when execute javascript task,");
			throw new Exception("exception happens when execute javascript task,", e);
		}
	}
}
