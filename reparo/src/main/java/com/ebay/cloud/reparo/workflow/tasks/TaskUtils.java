package com.ebay.cloud.reparo.workflow.tasks;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

import com.ebay.cloud.reparo.workflow.util.JacksonUtil;
import net.sf.json.JSONArray;
import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.workflow.tasks.TaskRepositoryService.ICallback;
import com.ebay.cloud.reparo.workflow.util.JsonPathService;

import net.sf.json.JSONObject;

public class TaskUtils {
	public static String getValidatedInputs(Task task) {
		JSONObject jsonObject = new JSONObject();
		getValidatedInputs(task, jsonObject, task.getClass());
		Class<?> superclass = task.getClass().getSuperclass();
		while (superclass != null) {
			getValidatedInputs(task, jsonObject, superclass);
			superclass = superclass.getSuperclass();
		}
		return jsonObject.toString();
	}

	private static JSONObject getValidatedInputs(Task task, JSONObject jsonObject, Class<?> clazz) {
		try {
			Field[] fields = clazz.getDeclaredFields();
			for (Field field : fields) {
				if (field.isAnnotationPresent(TaskInput.class)) {
					TaskInput taskInput = field.getAnnotation(TaskInput.class);
					String alias = taskInput.alias();
					if (StringUtils.isBlank(alias)) {
						alias = field.getName();
					}
					field.setAccessible(true);

					Object value = field.get(task);
					if (value instanceof String) {
						String strValue = (String) value;
						if (StringUtils.containsIgnoreCase(strValue, "-p")) {
							strValue = strValue.replaceAll(
									"(-P|-p|pass|-Pass)\\s*[A-Za-z0-9@#+_!%&',~;?()<>=\\*\\-\\$]{4,40}", "-P ****");
						} else if (StringUtils.containsIgnoreCase(strValue, "-password")) {
							strValue = strValue.replaceAll(
									"(-password|-Password)\\s*[A-Za-z0-9@#+_!%&',~;?()<>=\\*\\-\\$]{4,40}",
									"-password ****");
						} else if (StringUtils.containsIgnoreCase(strValue, "password")) {
							strValue = strValue.replaceAll(
									"(p|P)assword\":\\s*\"[A-Za-z0-9@#+_!%&',~;?()<>=\\*\\-\\$]{4,40}\"",
									"password\": \"****\"");
						}
						jsonObject.put(alias, strValue);
					} else {
						jsonObject.put(alias, value);
					}

				}
			}
		} catch (Exception e) {
			LOG.ERROR(TaskUtils.class, "fail to get field values," + e);
		}
		return jsonObject;
	}

	public static Boolean validateRequiredInputs(final BaseTask workerTask, TaskContext taskContext) throws Exception {
		final List<String> invalidFields = new ArrayList<>();

		TaskRepositoryService.visitWorkerTaskInputs(workerTask, new ICallback() {
			@Override
			public void visit(Field field) {
				TaskInput taskInput = field.getAnnotation(TaskInput.class);
				String inputName;
				if (StringUtils.isNotBlank(taskInput.alias())) {
					inputName = taskInput.alias();
				} else {
					inputName = field.getName();
				}

				if (taskInput.required()) {
					field.setAccessible(true);
					String fieldValue = "";
					try {
						fieldValue = (String) field.get(workerTask);
					} catch (IllegalArgumentException e) {
						// ignore
					} catch (IllegalAccessException e) {
						// ignore
					}
					if (StringUtils.isBlank(fieldValue) && StringUtils.isBlank(taskInput.defaultValue())) {
						invalidFields.add(inputName);
					}
				}
			}
		});

		if (!invalidFields.isEmpty()) {
			StringBuffer errorMessage = new StringBuffer();
			errorMessage.append("Illegal input detected in task \"").append(taskContext.getName() + "\": ");
			for (String field : invalidFields) {
				errorMessage.append("\"").append(field).append("\" ");
			}
			errorMessage.append("is empty");
			((TaskContextImpl) taskContext).setErrorMessage(errorMessage.toString());
			return false;
		}
		return true;
	}

	public static Object applyOutputFilter(String result, String outputKey, String jsonpath, String outputScript,
			String outputScriptVariables) {
		Object outputResult = result;
		if (StringUtils.isNotBlank(jsonpath)) {
			//jsonpath in json format
			JSONObject jsonPathObj = JacksonUtil.readValue(jsonpath,JSONObject.class);
			if(jsonPathObj!=null){
				JSONObject output = new JSONObject();
				for(Object key:jsonPathObj.keySet()){
					String jsonPathEle = jsonPathObj.getString(key.toString());
					Object filterResult = JsonPathService.filter(result,jsonPathEle);
					if(filterResult!=null){
						output.put(key,filterResult);
					}else{
						output.put(key,"");
					}
				}
				outputResult = output;
			}else{
				Object filterResult = JsonPathService.filter(result,jsonpath);
				if (filterResult != null) {
					outputResult = filterResult;
				}
			}
		} else if (StringUtils.isNotBlank(outputScript) && StringUtils.isNotBlank(outputScriptVariables)) {
			try {
				String searchString = "{{" + outputKey + "}}";
				if (StringUtils.contains(outputScript, searchString)) {
					outputScript = StringUtils.replace(outputScript, searchString, result);
					outputResult = ScriptExecuteTask.execute(null, ScriptExecuteTask.ScriptType.javascript,
							outputScript, outputScriptVariables);
				}
			} catch (Exception e) {
				LOG.ERROR(TaskUtils.class, e, "Failed to execute output scirpt");
			}
		}
		return outputResult;
	}

}
