package com.ebay.cloud.reparo.util;

import org.apache.commons.lang3.StringUtils;

public final class IdParserUtil {

	private IdParserUtil() {
	}

	public static Integer parsePositiveInt(String value, String name) {
		if (StringUtils.isBlank(value)) {
			return null;
		}
		try {
			int id = Integer.parseInt(value);
			if (id <= 0) {
				throw new IllegalArgumentException(name + " must be positive: " + value);
			}
			return id;
		} catch (NumberFormatException e) {
			throw new IllegalArgumentException(name + " must be numeric: " + value, e);
		}
	}
}
