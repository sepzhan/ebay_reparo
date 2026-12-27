package com.ebay.cloud.reparo.messaging.kafka;

import net.sf.json.JSONObject;

public interface IKafkaConsumerManager {
	public Boolean submit(Class<? extends IKafkaConsumer> classType, String topic, int numThreads);

	public void start();

	public void shutdown();

	public Boolean pauseTopic(String topic);

	public Boolean resumeTopic(String topic);

	public JSONObject getKafkaConsumerProfiles();
	
	public Boolean isStarted();
}
