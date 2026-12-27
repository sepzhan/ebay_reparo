package com.ebay.cloud.reparo.workflow.tasks;

import org.apache.commons.lang3.StringUtils;

import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.workflow.entity.MapEntity;
import com.ebay.cloud.reparo.workflow.util.JacksonUtil;

import java.util.Map;
import javax.script.ScriptException;

@TaskDescription(description = "Groovy execute task", mockable = true, outputExample = "based on the outputVariables")
public class GroovyscriptExecuteTask extends ScriptExecuteTask {
	private String outVariable;

	GroovyscriptExecuteTask() {
		scriptType = ScriptType.groovy;
	}

	@Override
	public boolean validateInput(TaskContext taskContext) throws Exception {
		outVariable = taskContext.getTaskStringFormProperty("outvariable");
		return super.validateInput(taskContext);
	}

	@Override
	public TaskExecutionResult process(TaskContext workerTaskContext, TaskOutput workerTaskOutput) throws Exception {
		throw new Exception("GroovyscriptExecuteTask disabled per NSE-8376");
		/*try {
			if (StringUtils.isBlank(outVariable)) {
				return super.process(workerTaskContext, workerTaskOutput);
			}

			outputVariables = outVariable;
			TaskExecutionResult taskExecutionResult = super.process(workerTaskContext, workerTaskOutput);
			Map<String, Object> resultMap = JacksonUtil.readValue(taskExecutionResult.getResult(), MapEntity.class);

			String result = JacksonUtil.toJSon(resultMap.get(outVariable));
			return new TaskExecutionResult(taskExecutionResult.getStatus(), result);
		} catch (ScriptException e) {
			LOG.ERROR(this, e, "exception happens when execute groovy script task,");
			throw new Exception("exception happens when execute groovy script task,", e);
		}*/
	}
}
