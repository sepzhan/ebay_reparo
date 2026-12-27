package com.ebay.cloud.reparo.messaging;

import java.util.Properties;

import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.consumer.RoundRobinAssignor;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.util.LOG;

@Deprecated
public abstract class KafkaAbstractManager {

    /*public Properties connProps = null;
    public Properties rheosProps = null;
    protected boolean rheosenable = PaasContext.getBooleanProperty("kafka.rheos.enable", true);
    protected kafka.javaapi.consumer.ConsumerConnector consumer = null;
    protected KafkaConsumer<String, String> rheosConsumer = null;
    public static final boolean KAFKA_ENABLE = PaasContext.getBooleanProperty("kafka.enable", false);
    

	public KafkaAbstractManager() {
		try {
			LOG.INFO(this, "initial consumer " + this.getClass().getSimpleName());
			connProps = new Properties();
			connProps.put("zookeeper.connect", PaasContext.getProperty("kafka.zookeeper.vip",
					"10.64.200.174:2181,10.64.200.172:2181,10.64.200.175:2181"));
			connProps.put("group.id", PaasContext.getProperty("kafka.cappadd.group.id", "reparo_add_capacity"));
			connProps.put("zookeeper.session.timeout.ms", "5000");
			connProps.put("zookeeper.sync.time.ms", "250");
			connProps.put("auto.commit.interval.ms", "1000");
			connProps.put("auto.offset.reset", "smallest");
			consumer = kafka.consumer.Consumer
					.createJavaConsumerConnector(new kafka.consumer.ConsumerConfig(connProps));
		} catch (Exception e) {
			LOG.ERROR(this, e, "initial consumer error");
		}
		try {
			if (this.rheosenable) {
				LOG.INFO(this, "initial rheos consumer " + this.getClass().getSimpleName());
				String groupName = PaasContext.getProperty("kafka.rheos.group", "C3Remedy");
				String clientId = PaasContext.getProperty("kafka.rheos.client.id",
						"3de9a480-d7a1-4e9f-974f-8d8290840860");
				String bootServers = PaasContext.getProperty("kafka.rheos.boot.servers",
						"rheos-kafka-proxy-1.phx02.dev.ebayc3.com:9092,rheos-kafka-proxy-2.phx02.dev.ebayc3.com:9092,"
								+ "rheos-kafka-proxy-3.phx02.dev.ebayc3.com:9092,rheos-kafka-proxy-1.lvs02.dev.ebayc3.com:9092,rheos-kafka-proxy-2.lvs02.dev.ebayc3.com:9092,"
								+ "rheos-kafka-proxy-3.lvs02.dev.ebayc3.com:9092");
				rheosProps = new Properties();
				rheosProps.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, bootServers);
				rheosProps.put(ConsumerConfig.GROUP_ID_CONFIG, groupName);
				rheosProps.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG,
						"org.apache.kafka.common.serialization.StringDeserializer");
				rheosProps.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG,
						"org.apache.kafka.common.serialization.StringDeserializer");
				rheosProps.put(ConsumerConfig.CLIENT_ID_CONFIG, clientId);
				rheosProps.put(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, true);
				rheosProps.put(ConsumerConfig.RECEIVE_BUFFER_CONFIG, 64 * 1024);
				rheosProps.put(ConsumerConfig.MAX_PARTITION_FETCH_BYTES_CONFIG, 64 * 1024);
				rheosProps.put(ConsumerConfig.AUTO_COMMIT_INTERVAL_MS_CONFIG, 500);
				rheosProps.put(ConsumerConfig.PARTITION_ASSIGNMENT_STRATEGY_CONFIG, RoundRobinAssignor.class.getName());
				rheosConsumer = new KafkaConsumer<>(rheosProps);
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "initial rheos consumer error");
		}
	}
    public abstract void listenKafkaMessage(final String topic);
    
    public abstract void listenRheosKafkaMessage(final String topic);
    
    public abstract void shutdown();*/
  
}
