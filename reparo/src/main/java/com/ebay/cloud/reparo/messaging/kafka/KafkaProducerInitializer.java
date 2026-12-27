package com.ebay.cloud.reparo.messaging.kafka;

import com.ebay.cloud.reparo.util.LOG;
import com.ebay.kernel.initialization.BaseInitializable;
import com.ebay.kernel.initialization.Initializable;
import com.ebay.kernel.initialization.InitializationContext;

public class KafkaProducerInitializer {
	private IKafkaProducerManager kafkaRheosManager;

	private static KafkaProducerInitializer s_instance = null;

	public KafkaRheosProducerManager getKafkaRheosManager() {
		return (KafkaRheosProducerManager) kafkaRheosManager;
	}

	private static Initializable s_initializable = null;

	public static boolean isAvailable() {
		return (s_instance != null);
	}

	public static KafkaProducerInitializer getInstance() {
		if (s_instance == null) {
			getInitializable();
		}
		return s_instance;
	}

	public static synchronized Initializable getInitializable() {
		if (s_initializable == null) {
			s_initializable = new BaseInitializable() {
				protected void initialize(final InitializationContext context) {
					try {
						s_instance = new KafkaProducerInitializer();
					} catch (Exception e) {
						LOG.ERROR(this, "Failure initializing Messaging Manager " + e.getMessage());
					}
				}

				protected void shutdown(final InitializationContext context) {
					s_initializable = null;
				}
			};
			return s_initializable;
		}
		return s_initializable;
	}

	public KafkaProducerInitializer() {
		startProducer();
	}

	public void shutdown() {
		kafkaRheosManager.shutdown();
	}

	public void startProducer() {
		try {
			if (KafkaRheosProducerManager.KAFKA_RHEOS_ENABLE) {
				if (null == kafkaRheosManager || !kafkaRheosManager.isStarted()) {
					kafkaRheosManager = new KafkaRheosProducerManager();
					kafkaRheosManager.start();
					LOG.INFO(this, "Started kafka producer manager.");
				}
			}

		} catch (Exception e) {
			LOG.ERROR(this, e, e.getMessage());
		}
	}
}
