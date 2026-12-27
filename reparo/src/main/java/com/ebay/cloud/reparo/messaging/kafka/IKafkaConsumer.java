package com.ebay.cloud.reparo.messaging.kafka;

public interface IKafkaConsumer {
	public void process(String topic, byte[] message);
}
