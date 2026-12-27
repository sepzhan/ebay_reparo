package com.ebay.cloud.reparo.workflow.tasks;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;

import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.workflow.util.JacksonUtil;

import net.sf.json.JSONArray;
import net.sf.json.JSONObject;

public class TaskOutput extends HashMap<String, Object> {

	/**
	 * 
	 */
	private static final long serialVersionUID = 7087109417911752406L;

	private String outputKey;
	private Object outputValue;

	private boolean override = false;
	private boolean includeInput = false;

	public TaskOutput(String taskDefinitionKey) {
		outputKey = taskDefinitionKey + "_output";
	}

	public void setOutputKey(String key) {
		outputKey = key;
	}

	public Object getOutput() {
		return outputValue;
	}

	public String getOutputKey() {
		return outputKey;
	}

	public void setInputInclude(boolean includeInput) {
		this.includeInput = includeInput;
	}

	public boolean isInputIncluded() {
		return includeInput;
	}

	public boolean isOverride() {
		return override;
	}

	public void setOverride(boolean override) {
		this.override = override;
	}

	public void resetOutput(){
		outputValue=null;
	}

	public void setOutput(Object jsonOutput) {

		if (null != outputValue && !override) {
			JSONArray arrayResult = new JSONArray();
			addDataToJsonArray(arrayResult, outputValue);
			addDataToJsonArray(arrayResult, jsonOutput);
			outputValue = arrayResult.toString().trim();
		} else {
			if (jsonOutput instanceof String) {
				jsonOutput = ((String) jsonOutput).trim();
				outputValue = jsonOutput;
			} else if(jsonOutput instanceof net.minidev.json.JSONArray ||
					jsonOutput instanceof List){
				outputValue = jsonOutput;
			} else {
				outputValue = JacksonUtil.toJSon(jsonOutput);
			}

		}
		this.put(outputKey, outputValue);
	}

	private void addDataToJsonArray(JSONArray resultArray, Object data) {
		if (data == null) {
			return;
		}

		try {
			JSONArray jsonArray = JSONArray.fromObject(data);
			if (jsonArray.isArray()) {
				resultArray.addAll(JSONArray.fromObject(data));
			}
		} catch (Exception e1) {
			try {
				JSONObject jsonObject = JSONObject.fromObject(data);
				if (!jsonObject.isNullObject()) {
					resultArray.add(JSONObject.fromObject(data));
				}
			} catch (Exception e2) {
				try {
					data = JacksonUtil.toJSon(data);
					resultArray.addAll(JSONArray.fromObject("[\"" + data + "\"]"));
				} catch (Exception e3) {
					resultArray.addAll(Arrays.asList(data));
				}
			}
		}
	}
}
