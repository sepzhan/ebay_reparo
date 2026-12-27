package com.ebay.cloud.reparo.util;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.type.TypeFactory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;

public class JacksonUtils {
	private static ObjectMapper objectMapper;

	public static ObjectMapper getObjectMapper() {
		if (objectMapper == null) {
			synchronized (JacksonUtils.class) {
				if (objectMapper == null) {
					objectMapper = new ObjectMapper();
					objectMapper.configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
					objectMapper.configure(SerializationFeature.WRITE_NULL_MAP_VALUES, false);
				}
			}
		}
		return objectMapper;
	}

	public static <T> T readValue(String content, Class<T> valueType) {
		try {
			return getObjectMapper().readValue(content, valueType);
		} catch (Exception e) {
			// logger.error(e.getMessage(), e);
		}

		return null;
	}

	public static ObjectNode readValue(String content) {
		return readValue(content, ObjectNode.class);
	}

	public static <T> T readValue(File content, Class<T> valueType) {
		try {
			return getObjectMapper().readValue(content, valueType);
		} catch (Exception e) {
			// logger.error(e.getMessage());
		}

		return null;
	}

	public static <T> T readResource(String path, Class<T> valueType) throws IOException {
		ClassLoader classLoader = Thread.currentThread().getContextClassLoader();
		if (classLoader == null) {
			classLoader = JacksonUtils.class.getClassLoader();
		}
		return getObjectMapper().readValue(classLoader.getResourceAsStream(path), valueType);
	}

	public static String toJson(Object object) {
		try {
			if (object != null && object instanceof String) {
				return object.toString();
			}
			return getObjectMapper().writeValueAsString(object);
		} catch (Exception e) {
			LOG.ERROR(e, e.getMessage());
		}
		return null;
	}

	public static <T> List<T> readValueAsList(String content, Class<T> valueType) {
		try {
			T[] array = getObjectMapper().readValue(content,
					TypeFactory.defaultInstance().constructArrayType(valueType));
			return Arrays.asList(array);
		} catch (IOException e) {
			LOG.ERROR(e, e.getMessage());
		}
		return null;
	}

	public static <T> List<T> readResourceAsList(String path, Class<T> valueType) {

		try {
			ClassLoader classLoader = Thread.currentThread().getContextClassLoader();

			if (classLoader == null) {
				classLoader = JacksonUtils.class.getClassLoader();
			}
			T[] array = getObjectMapper().readValue(classLoader.getResourceAsStream(path),
					TypeFactory.defaultInstance().constructArrayType(valueType));
			return Arrays.asList(array);
		} catch (IOException e) {
			LOG.ERROR(e, e.getMessage());
		}
		return null;
	}
}