package com.ebay.cloud.reparo.workflow.util;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;

import com.ebay.cloud.reparo.util.LOG;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.type.TypeFactory;
import net.sf.json.JSONObject;

public class JacksonUtil {
	static ObjectMapper objectMapper;

	public static <T> T readValue(String content, Class<T> valueType) {
		if (objectMapper == null) {
			objectMapper = new ObjectMapper();
		}
		try {
			return objectMapper.readValue(content, valueType);
		} catch (Exception e) {
			// e.printStackTrace();
		}

		return null;
	}

	public static <T> T convertValue(Object fromValue, Class<T> toValueType) {
		if (objectMapper == null) {
			objectMapper = new ObjectMapper();
		}
		try {
			return objectMapper.convertValue(fromValue, toValueType);
		} catch (Exception e) {
			// e.printStackTrace();
		}

		return null;
	}

	public static String toJSon(Object object) {
		if (objectMapper == null) {
			objectMapper = new ObjectMapper();
		}
		if (object == null) {
			return null;
		} else if (object instanceof String) {
			return (String) object;
		} else if (object instanceof JSONObject){
			return  ((JSONObject) object).toString();
		}
		else {
			try {
				return objectMapper.writeValueAsString(object);
			} catch (Exception e) {
				LOG.ERROR(JacksonUtil.class, "Failed to parse object, details: " + e.getMessage());
				return null;
			}
		}
	}

	public static <T> List<T> toList(String content, Class<T> valueType) {
		ObjectMapper mapper = new ObjectMapper();
		try {
			T[] array = mapper.readValue(content, TypeFactory.defaultInstance().constructArrayType(valueType));
			return Arrays.asList(array);
		} catch (IOException e) {
			e.printStackTrace();
		}
		return null;
	}
}
