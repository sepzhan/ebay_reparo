package com.ebay.cloud.reparo.messaging.kafka;


import org.apache.commons.lang3.StringUtils;
import org.codehaus.jackson.map.ObjectMapper;

import com.ebay.cloud.reparo.cms.CMSUpdate;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.controlplane.BootTestMetrics;
import com.ebay.cloud.reparo.util.LOG;


public class KafkaBootTestMetricsConsumer implements IKafkaConsumer {
	public static final boolean KAFKA_BootTestMetrics_LISTENER_ENABLE = PaasContext.getBooleanProperty("kafka.boottestmetrics.listener.enable", false);

	@Override
	public void process(String topic, byte[] message) {
		String strMsg = new String(message);
		LOG.INFO(this, String.format("[%s] Received: %s", topic, strMsg));
		processBootTestMetrics(strMsg);
	}

	public void processBootTestMetrics(final String message) {
    	LOG.INFO(this, "processBootTestMetrics");
    	if(!StringUtils.isBlank(message)){
    		try {
    			LOG.INFO(this, message);
    			ObjectMapper mapper = new ObjectMapper();
    			BootTestMetrics bootTestMetrics = mapper.readValue(message, BootTestMetrics.class);
    			CMSUpdate.availabilityZoneUpdateHealthdetail(bootTestMetrics, PaasContext.getProperty("kafka.fixc3hypervisor.username"));
			} catch (Exception e) {
				e.printStackTrace();
			}
    	}
        
    }

}
