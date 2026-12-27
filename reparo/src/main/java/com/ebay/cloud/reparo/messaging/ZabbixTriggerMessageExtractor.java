package com.ebay.cloud.reparo.messaging;

import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

import org.apache.commons.collections.map.MultiKeyMap;
import org.apache.commons.lang3.StringUtils;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.util.LOG;

import net.sf.json.JSONObject;

public class ZabbixTriggerMessageExtractor {

	public static final String ALERT_PARSE_LIST = PaasContext.getProperty("kafka.alertparse.regex_list",
			"down_hypervisor:hostname:Host (.*) is down;;;readonly_hypervisor:hostname:Disk of (.*) is readonly");
	private final static MultiKeyMap patternMap = new MultiKeyMap();

	static {
		try {
			String[] topics = ALERT_PARSE_LIST.split(";;;");
			for (String topicPair : topics) {
				if (topicPair == null)
					continue;
				String[] thePair = topicPair.split(":");

				if (thePair.length < 3)
					continue;
				StringBuilder patternBuilder = new StringBuilder();
				// allow ":" to appear in pattern
				for (int i = 2; i < thePair.length; i++)
					patternBuilder.append(thePair[i]);
				try {
					Pattern pattern = Pattern.compile(patternBuilder.toString());
					patternMap.put(thePair[0], thePair[1], pattern);
				} catch (PatternSyntaxException ex) {
					LOG.ERROR(ZabbixTriggerMessageExtractor.class, ex,
							"Wrong pattern in parsing: " + patternBuilder.toString());
				}

			}

		} catch (Exception ex) {
			LOG.ERROR(ZabbixTriggerMessageExtractor.class, ex, "Wrong in parse alert pattern: " + ALERT_PARSE_LIST);
		}
	}

	public static String extractMessage(String message, String key, String topic) {

		if (StringUtils.isBlank(message))
			return null;
		try {
			JSONObject json = JSONObject.fromObject(message);
			if (json == null)
				return null;

			if (json.containsKey(key)) {
				return json.getString(key);
			}
			// we try to parse the trigger name based on topic
			if (!json.containsKey("name"))
				return null;

			String triggerName = json.getString("name");

			if (triggerName == null)
				return null;

			String result;
			triggerName = triggerName.trim();

			Pattern pattern = (Pattern) patternMap.get(topic, key);

			Matcher u = pattern.matcher(triggerName);
			if (u.find()) {
				result = u.group(1);
				if (result != null)
					result = result.trim();
				return result;
			}
		} catch (Exception ex) {
			LOG.ERROR(ZabbixTriggerMessageExtractor.class, "Cannot parse kafka message:" + message);
			return null;
		}
		return null;
	}

}
