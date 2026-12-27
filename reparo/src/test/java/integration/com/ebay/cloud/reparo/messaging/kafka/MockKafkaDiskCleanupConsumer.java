package integration.com.ebay.cloud.reparo.messaging.kafka;

import org.apache.commons.lang3.StringUtils;

import com.ebay.cloud.reparo.messaging.kafka.IKafkaConsumer;

import net.sf.json.JSONObject;

public class MockKafkaDiskCleanupConsumer implements IKafkaConsumer {
	@Override
	public void process(String topic, byte[] message) {
		KafkaStatistics.getInstance().increaseMessageCount(topic);
		String strMsg = new String(message);
		System.out.println(String.format("[%s] Received: %s", topic, strMsg));
		processDiskCleanup(topic, strMsg);
	}

	public void processDiskCleanup(String topic, final String message) {
		if (!StringUtils.isBlank(message)) {
			JSONObject json = JSONObject.fromObject(message);
			if (json != null && json.containsKey("hostname") && json.containsKey("name")) {
				String hostname = json.getString("hostname");
				try {
					String triggerName = json.getString("name");

					String prefix = "Free disk space is less than ";
					String infix = " on volume ";
					int pos = triggerName.indexOf(infix);
					if (pos < 0 || prefix.length() >= pos) {
						System.out.println("Failed to parse trigger name [" + triggerName + "]");
						return;
					}
					// convert from "xx%" to "xx"
					String threshold = triggerName.substring(prefix.length(), pos - 1);
					String root = triggerName.substring(pos + infix.length());

					String az = json.getString("az");

					String fqdn = hostname;

					System.out.println("initiating diskCleanup job: " + fqdn + ", az: " + az);

				} catch (Exception xe) {
					System.out.println("Failure initiating diskCleanup job: " + hostname);
				}
			}
		}
	}

	public static Long getTopicMessageCount(String topic) {
		return 0L;
	}

}
