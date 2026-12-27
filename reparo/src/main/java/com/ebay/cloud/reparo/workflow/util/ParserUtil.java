package com.ebay.cloud.reparo.workflow.util;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.apache.commons.lang3.StringUtils;

import com.ebay.cloud.reparo.util.LOG;

public class ParserUtil {
	public static String stringParser(String val, Map<String, Object> variables) {
		if (!StringUtils.containsAny(val, "${}") || variables == null || variables.size() == 0) {
			return val;
		}

		String regex = "\\$\\{.*?\\}";
		String resolvedVal = resolve(val, regex, variables);
		if (Pattern.compile(regex).matcher(resolvedVal).find()) {
			LOG.ERROR(ParserUtil.class, "Val Resolve failed: " + val);
			return val;
		}
		return resolvedVal;
	}

	public static String resolve(String val, String regex, Map<String, Object> variables) {
		String resolvedVal = val;
		List<String> matchs = new ArrayList<>();

		Matcher matcher = Pattern.compile(regex).matcher(val);
		while (matcher.find()) {
			matchs.add(matcher.group());
		}

		for (String match : matchs) {
			String key = match.substring(2, match.length() - 1);
			String value = "";
			if (variables.containsKey(key)) {
				value = variables.get(key).toString();
			}

			if (StringUtils.isNotBlank(value)) {
				resolvedVal = resolvedVal.replace(match, value);
			}
		}
		return resolvedVal;
	}
}
