package com.ebay.cloud.reparo.messaging.kafka;

import java.util.concurrent.Future;

import org.apache.kafka.clients.producer.RecordMetadata;

public interface IKafkaProducerManager {
	public void start();

	public void shutdown();

	public Boolean isStarted();

	public Future<RecordMetadata> send(String topic, String message);
}
