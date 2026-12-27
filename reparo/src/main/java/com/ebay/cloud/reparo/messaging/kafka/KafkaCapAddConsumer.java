package com.ebay.cloud.reparo.messaging.kafka;

import org.apache.commons.lang3.StringUtils;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.messaging.CapAddUtil;
import com.ebay.cloud.reparo.util.LOG;


public class KafkaCapAddConsumer implements IKafkaConsumer {
	public static final boolean KAFKA_CAPADD_LISTENER_ENABLE = PaasContext
			.getBooleanProperty("kafka.capadd.listener.enable", false);

	@Override
	public void process(String topic, byte[] message) {
		String strMsg = new String(message);
		LOG.INFO(this, String.format("[%s] Received: %s", topic, strMsg));
		processCapAdd(strMsg);
	}

	public void processCapAdd(final String message) {
		if (!StringUtils.isBlank(message)) {
			CapAddUtil capAddutil = new CapAddUtil();
            capAddutil.capAdd(message);
		}
	}

}
