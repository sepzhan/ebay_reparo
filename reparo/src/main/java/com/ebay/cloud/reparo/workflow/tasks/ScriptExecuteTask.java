package com.ebay.cloud.reparo.workflow.tasks;

import java.util.HashMap;
import java.util.Map;

import javax.script.ScriptEngine;
import javax.script.ScriptEngineManager;
import javax.script.ScriptException;

import org.apache.commons.lang3.StringUtils;

import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.workflow.util.JacksonUtil;

public abstract class ScriptExecuteTask extends BaseTask {
	@TaskInput(required = true, description = "javascript to be executed")
	protected String script;
	@TaskInput(required = false, description = "variables return from script, splited by semicolon")
	protected String outputVariables;

	protected ScriptType scriptType;
	protected String jobName;
	protected String projectId;

	protected enum ScriptType {
		javascript, python, groovy
	};

	@Override
	public boolean validateInput(TaskContext taskContext) throws Exception {
		script = taskContext.getTaskStringFormProperty("script");
		outputVariables = taskContext.getTaskStringFormProperty("outputvariables");
		jobName = taskContext.getTaskStringFormProperty("name");
		projectId = taskContext.getTaskStringFormProperty("projectid");
		return validateRequiredInputs(taskContext);
	}

	@Override
	public TaskExecutionResult process(TaskContext workerTaskContext, TaskOutput workerTaskOutput) throws Exception {
		try {
			String user = getWorkflowJobOwner();
			LOG.INFO(this, "ScriptExecuteTask Exception user: " + user + " jobName: "+jobName+ " projectId: "+projectId);
			if(!StringUtils.containsIgnoreCase("elumactudjulmertrlucthangmraganitdeayersbrakane_cms_snuser", user)) {
				throw new Exception("Scripting engine disabled for NSE-8367");
			}
			Map<String, Object> resultMap = execute(null, scriptType, script, outputVariables);
			return new TaskExecutionResult(TaskExecutionStatus.COMPLETED, JacksonUtil.toJSon(resultMap));
		} catch (ScriptException e) {
			LOG.ERROR(this, e, "Exception happens when execute " + scriptType.toString() + " task");
			throw new Exception("Exception happens when execute " + scriptType.toString() + " task", e);
		}
	}

	public static Map<String, Object> execute(ScriptEngine scriptEngine, ScriptType scriptType, String script,
			String outputVariables) throws Exception {
		//throw new Exception("Scripting engine disabled for NSE-8367");
		if (scriptEngine == null) {
			ScriptEngineManager manager = new ScriptEngineManager();
			scriptEngine = manager.getEngineByName(scriptType.toString());
		}

		if (scriptEngine == null) {
			throw new Exception("Can't find scripting engine for '" + scriptType.toString() + "'");
		}

		scriptEngine.eval(script);

		Map<String, Object> resultMap = new HashMap<>();

		if (StringUtils.isNotBlank(outputVariables)) {
			String[] outputVars = StringUtils.split(outputVariables, ";, ");

			for (String outputVariable : outputVars) {
				Object result = scriptEngine.get(outputVariable);
				if (result instanceof Double) {
					Double raw = (Double) result;
					Long longV = raw.longValue();
					if (raw.compareTo((Double.valueOf(longV.toString()))) == 0) {
						result = longV;
					} else {
						result = raw;
					}
				}
				resultMap.put(outputVariable, result);
			}
		}
		return resultMap;
		
	}
}
