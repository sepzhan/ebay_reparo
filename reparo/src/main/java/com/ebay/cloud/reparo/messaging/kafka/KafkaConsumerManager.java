package com.ebay.cloud.reparo.messaging.kafka;

import java.lang.reflect.Constructor;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.util.LOG;
import kafka.consumer.ConsumerIterator;
import kafka.consumer.KafkaStream;
import kafka.message.MessageAndMetadata;
import net.sf.json.JSONArray;
import net.sf.json.JSONObject;


public class KafkaConsumerManager implements IKafkaConsumerManager {
	public static final boolean KAFKA_ENABLE = PaasContext.getBooleanProperty("kafka.enable", false);

	private Properties connProps = null;
	private final kafka.javaapi.consumer.ConsumerConnector consumer;
	private final Map<String, KafkaConsumerProfile> kafkaConsumerProfiles;

	private ExecutorService executor;
	private volatile boolean started = false;

	public KafkaConsumerManager(String zookeeper, String groupId) {
		LOG.INFO(this, "Initializing KafkaConsumerManager with zoopker: " + zookeeper + ", groupId: " + groupId);
		kafka.consumer.ConsumerConfig config = createConsumerConfig(zookeeper, groupId);
		consumer = kafka.consumer.Consumer.createJavaConsumerConnector(config);
		kafkaConsumerProfiles = new HashMap<String, KafkaConsumerProfile>();
	}

	private kafka.consumer.ConsumerConfig createConsumerConfig(String zookeeper, String groupId) {
		connProps = new Properties();
		connProps.put("zookeeper.connect", zookeeper);
		connProps.put("group.id", groupId);
		connProps.put("zookeeper.session.timeout.ms", "5000");
		connProps.put("zookeeper.sync.time.ms", "250");
		connProps.put("auto.commit.interval.ms", "1000");
		connProps.put("auto.offset.reset", "smallest");

		return new kafka.consumer.ConsumerConfig(connProps);
	}

	
	public synchronized Boolean submit(Class<? extends IKafkaConsumer> classType, String topic, int numThreads) {
		if (started) {
			return false;
		}
		this.kafkaConsumerProfiles.put(topic, new KafkaConsumerProfile(classType, numThreads));
		return true;
	}

	public synchronized void start() {
		if (started) {
			LOG.WARN(this, "The consumer manager has started.");
			return;
		}
		started = true;

		int numThreads = 0;
		Map<String, Integer> topicPatitionCountMap = new HashMap<String, Integer>();
		for (Map.Entry<String, KafkaConsumerProfile> entry : kafkaConsumerProfiles.entrySet()) {
			topicPatitionCountMap.put(entry.getKey(), new Integer(entry.getValue().getNumThreads()));
			numThreads += entry.getValue().getNumThreads();
		}

		if (numThreads <= 0) {
			LOG.WARN(this, "Skip the consumer manager startup due to no topic submitted.");
			return;
		}

		executor = Executors.newFixedThreadPool(numThreads);
		Map<String, List<KafkaStream<byte[], byte[]>>> consumerMap = consumer
				.createMessageStreams(topicPatitionCountMap);

		for (Map.Entry<String, List<KafkaStream<byte[], byte[]>>> entry : consumerMap.entrySet()) {
			kafkaConsumerProfiles.get(entry.getKey()).setStreams(entry.getValue());
			startConsumeTopic(entry.getKey());
		}
	}

	public Map<String, KafkaConsumerProfile> getProfiles(){
		return kafkaConsumerProfiles;
	}
	private Boolean startConsumeTopic(final String topic) {
		final KafkaConsumerProfile profile = kafkaConsumerProfiles.get(topic);

		Constructor<?> constructor = null;
		try {
			constructor = profile.getClassType().getConstructor();
		} catch (Exception e) {
			LOG.ERROR(this, e, "Wrong in create cosumer constructor for topic: " + topic);
			return false;
		}

		for (final KafkaStream<byte[], byte[]> stream : profile.getStreams()) {
			try {
				final IKafkaConsumer kafkaConsumer = (IKafkaConsumer) constructor.newInstance();
				// consume the messages
				profile.addFuture(executor.submit(new Runnable() {
					public void run() {
						try {
							

							ConsumerIterator<byte[], byte[]> it = stream.iterator();

							while (hasNext(it)) {
								if (!profile.getEnabled()) {
									break;
								}

								MessageAndMetadata<byte[], byte[]> ite = it.next();
								kafkaConsumer.process(topic, ite.message());
								try {
									String strMsg = new String(ite.message());
									LOG.INFO(this, String.format("consumer old kafka message %s for topic %s", strMsg,topic ));
								} catch (Exception ignore) {}

								if (!profile.getEnabled()) {
									break;
								}
							}

							LOG.INFO(this, "Leaving the cosumer thread for topic: " + topic);
						} catch (Exception ex) {
							LOG.ERROR(this, ex,
									ex.getClass().getName() + " occured in Kafka consumer for topic: " + topic);
						}
					}

					public boolean hasNext(ConsumerIterator<byte[], byte[]> it) {
						int retry = 1;
						while (retry >= 0) {
							try {
								return profile.getEnabled() && it.hasNext();
							} catch (IllegalStateException exp) {
								it.resetState();
								LOG.ERROR(this, exp, "IllegalStateException occured in Kafka consumer for topic: "
										+ topic + ", retry one time.");
							}
							retry--;
						}
						return false;
					}
				}));
			} catch (Exception e) {
				LOG.ERROR(this, e, "Wrong in create cosumer thread for topic: " + topic);
				return false;
			}
		}
		return true;
	}
	
	@Override
	public Boolean isStarted() {
		return started;
	}

	public synchronized void shutdown() {
		if (!started) {
			LOG.WARN(this, "The consumer manager has not started.");
			return;
		}

		if (consumer != null)
			consumer.shutdown();
		if (executor != null)
			executor.shutdown();
		try {
			if (!executor.awaitTermination(5000, TimeUnit.MILLISECONDS)) {
				LOG.ERROR(this, "Timed out waiting for consumer threads to shut down, exiting uncleanly");
			}
		} catch (InterruptedException e) {
			LOG.ERROR(this, e, "Interrupted during shutdown, exiting uncleanly");
		}
		started = false;
	}

	public synchronized Boolean pauseTopic(String topic) {
		if (isTopicActive(topic)) {
			return kafkaConsumerProfiles.get(topic).pause();
		}
		return false;
	}

	public synchronized Boolean resumeTopic(String topic) {
		if (!isTopicActive(topic)) {
			KafkaConsumerProfile profile = kafkaConsumerProfiles.get(topic);
			profile.clearFutures();
			profile.setEnabled(true);
			return startConsumeTopic(topic);
		}
		return false;
	}

	public synchronized Boolean isTopicActive(String topic) {
		if (!kafkaConsumerProfiles.containsKey(topic)) {
			return false;
		}
		return kafkaConsumerProfiles.get(topic).isProfileActive();
	}

	public synchronized JSONObject getKafkaConsumerProfiles() {
		JSONObject profiles = new JSONObject();
		JSONArray jsonArray = new JSONArray();
		for (String topic : kafkaConsumerProfiles.keySet()) {
			JSONObject profile = new JSONObject();
			profile.put("topic", topic);
			profile.put("consumerThreadsCount", kafkaConsumerProfiles.get(topic).getNumThreads());
			profile.put("enabled", kafkaConsumerProfiles.get(topic).getEnabled());
			jsonArray.add(profile);
		}
		profiles.put("count", jsonArray.size());
		profiles.put("results", jsonArray);
		return profiles;
	}

	// KafkaConsumerProfile is a POJO
	class KafkaConsumerProfile {
		private final Class<?> classType;
		private final int numThreads;
		private List<KafkaStream<byte[], byte[]>> streams;
		private final List<Future<?>> futures;
		private volatile Boolean enabled;

		KafkaConsumerProfile(Class<?> classType, int numThreads) {
			this.classType = classType;
			this.numThreads = numThreads;
			this.futures = new ArrayList<>();
			this.enabled = true;
		}

		public Class<?> getClassType() {
			return classType;
		}

		public int getNumThreads() {
			return numThreads;
		}

		public List<KafkaStream<byte[], byte[]>> getStreams() {
			return streams;
		}

		public void setStreams(List<KafkaStream<byte[], byte[]>> streams) {
			this.streams = streams;
		}

		public Boolean getEnabled() {
			return enabled;
		}

		public void setEnabled(Boolean enabled) {
			this.enabled = enabled;
		}

		public Boolean isProfileActive() {
			if (!getEnabled()) {
				Boolean isTopicActive = false;
				for (Future<?> future : futures) {
					if (!future.isDone()) {
						isTopicActive = true;
					}
				}
				return isTopicActive;
			}
			return true;
		}

		public void addFuture(Future<?> future) {
			futures.add(future);
		}

		public void clearFutures() {
			futures.clear();
		}

		public Boolean pause() {
			setEnabled(false);
			for (Future<?> future : futures) {
				if (!future.isDone()) {
					future.cancel(true);
				}
			}
			return true;
		}
	}
}
