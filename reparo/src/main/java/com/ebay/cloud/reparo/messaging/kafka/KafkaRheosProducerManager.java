package com.ebay.cloud.reparo.messaging.kafka;

import java.util.Properties;
import java.util.concurrent.Future;

import org.apache.commons.lang.StringUtils;
import org.apache.kafka.clients.producer.*;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.util.LOG;

public class KafkaRheosProducerManager implements IKafkaProducerManager {
	public static final boolean KAFKA_RHEOS_ENABLE = PaasContext.getBooleanProperty("kafka.rheos.producer.enable",
			false);
	public static final String TOPIC_TAPPER_ALERTS = "misc.crossdcs.c3.tapper_alerts";
	public static final String TOPIC_TAPPER_ALERTS_RESULT = "misc.crossdcs.c3.tapper_alerts_result";

	private Properties props;
	private volatile boolean isStarted = false;

	private KafkaProducer<String, String> producer;

	public KafkaRheosProducerManager() {
		String clientId = PaasContext.getProperty("kafka.rheos.client.producer.id",
				"49cd1431-9f09-40df-a434-b582919daf47");
		String bootServers = PaasContext.getProperty("kafka.rheos.boot.producer.servers",
				"rheos-kafka-proxy-1.phx02.dev.ebayc3.com:9092,rheos-kafka-proxy-2.phx02.dev.ebayc3.com:9092,"
						+ "rheos-kafka-proxy-3.phx02.dev.ebayc3.com:9092,rheos-kafka-proxy-1.lvs02.dev.ebayc3.com:9092,"
						+ "rheos-kafka-proxy-2.lvs02.dev.ebayc3.com:9092,rheos-kafka-proxy-3.lvs02.dev.ebayc3.com:9092");

		props = new Properties();
		// This is the proxy addresses
		props.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, bootServers);
		// This is client id registered in Rheos. This much match what is
		// stored in Rheos or no data can be produced
		props.put(ProducerConfig.CLIENT_ID_CONFIG, clientId);
		props.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, "org.apache.kafka.common.serialization.StringSerializer");
		props.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG,
				"org.apache.kafka.common.serialization.StringSerializer");
		props.put(ProducerConfig.ACKS_CONFIG, "all");
	}

	@Override
	public void start() {
		try {
			LOG.INFO(this, "Initialize and start rheos kafka producer");
			producer = new KafkaProducer<>(props);
			isStarted = true;
			LOG.INFO(this, "Initialized and start rheos kafka produer: " + Boolean.toString(isStarted));
		} catch (Exception e) {
			LOG.ERROR(this, e,
					"Initialize and start rheos kafka producer failed: " + StringUtils.defaultString(e.getMessage()));
		}
	}

	@Override
	public Future<RecordMetadata> send(String topic, String message) {
		// Send data to topic
		return send(topic, message, null);
	}

	public Future<RecordMetadata> send(String topic, String message, Callback callback) {
		if (!isStarted || StringUtils.isBlank(topic) || StringUtils.isBlank(message)) {
			return null;
		}
		// Send data to topic
		Future<RecordMetadata> future = producer.send(new ProducerRecord<String, String>(topic, message), callback);
		LOG.INFO(this, String.format("Kafka Message sent out to topic %s: %s", topic, message));
		return future;
	}

	@Override
	public void shutdown() {
		if (isStarted) {
			producer.close();
			isStarted = false;
		}
	}

	@Override
	public Boolean isStarted() {
		return isStarted;
	}

}
