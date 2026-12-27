package integration.com.ebay.cloud.reparo.messaging.kafka;

import java.net.URLEncoder;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

import org.apache.commons.codec.binary.Base64;
import org.apache.commons.lang3.StringUtils;
import org.apache.http.entity.StringEntity;

import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.XStreamReader;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.DiagnosticsUtil;
import com.ebay.cloud.reparo.messaging.CapAddUtil;
import com.ebay.cloud.reparo.messaging.ZabbixTriggerMessageExtractor;
import com.ebay.cloud.reparo.messaging.kafka.IKafkaConsumer;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;

import net.sf.json.JSONObject;

public class MockKafkaDeadHypervisorConsumer implements IKafkaConsumer {
	
	@Override
	public void process(String topic, byte[] message) {
		KafkaStatistics.getInstance().increaseMessageCount(topic);
		String strMsg = new String(message);
		System.out.println(String.format("[%s] Received: %s", topic, strMsg));
		String host = ZabbixTriggerMessageExtractor.extractMessage(strMsg, "hostname", topic);
		processDeadHypervisor(host, topic, strMsg);
	}

	public void processDeadHypervisor(final String host, final String topic, final String message) {
		if (StringUtils.isBlank(host) || StringUtils.isBlank(message)) {
			return;
		}

		try {
			String type = topic;
			if (topic.equals(PaasContext.getProperty("kafka.deadhypervisor.down.topic", "down_hypervisor"))) {
				type = "HypervisorDown";
			} else if (topic
					.equals(PaasContext.getProperty("kafka.deadhypervisor.readonly.topic", "readonly_hypervisor"))) {
				type = "HypervisorReadOnly";
			}
			String baseurl = PaasContext.getProperty("reparo.uri") + "/reparo";
			baseurl = baseurl + "/remediate/fixC3Hypervisor/" + URLEncoder.encode(host, "UTF-8") + "?output=json&type="
					+ URLEncoder.encode(type, "UTF-8");
			
			System.out.println(String.format("[%s] initiating fixc3hypervisor job: %s", topic, baseurl));
			
		} catch (Exception e) {
			System.out.println("Failure initiating fixc3hypervisor job: " + host);
		}
	}

}
