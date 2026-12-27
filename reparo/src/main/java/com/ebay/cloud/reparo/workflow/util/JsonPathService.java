package com.ebay.cloud.reparo.workflow.util;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;

import org.apache.commons.lang3.StringUtils;

import com.ebay.cloud.reparo.util.LOG;
import com.jayway.jsonpath.JsonPath;

import net.minidev.json.JSONArray;

public class JsonPathService {
	public static Object filter(String json, String expression) {
		try {
			Object object = JsonPath.parse(json).read(expression);
			if (object instanceof JSONArray) {
				List<String> resultList = new ArrayList<>();
				for (Object jsonElement : (JSONArray) object) {
					if (jsonElement instanceof Map<?, ?>) {
						String stringElement = JacksonUtil.toJSon(jsonElement);
						if (StringUtils.isNotBlank(stringElement)) {
							resultList.add(stringElement);
						}
					}
				}
				if (resultList.size() > 0) {
					return resultList;
				}
			} else if (object instanceof Map<?, ?> || object instanceof Collection<?>) {
				return JacksonUtil.toJSon(object);
			}
			return object;
		} catch (Exception e) {
			LOG.ERROR(JsonPathService.class, e, "Error during filter workflow json result");
		}
		return null;
	}
}
