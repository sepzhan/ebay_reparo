package com.ebay.cloud.reparo.messaging.kafka;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.messaging.WsmClient;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.kernel.initialization.BaseInitializable;
import com.ebay.kernel.initialization.Initializable;
import com.ebay.kernel.initialization.InitializationContext;

import net.sf.json.JSONArray;
import net.sf.json.JSONObject;

public class KafkaConsumerInitializer {
	private IKafkaConsumerManager kafkaConsumerManager;
	private IKafkaConsumerManager kafkaRheosManager;

	private static KafkaConsumerInitializer s_instance = null;
	public KafkaConsumerManager getKafkaConsumerManager() {
		return (KafkaConsumerManager)kafkaConsumerManager;
	}

	public KafkaRheosConsumerManager getKafkaRheosManager() {
		return (KafkaRheosConsumerManager)kafkaRheosManager;
	}

	private static Initializable s_initializable = null;

	public static boolean isAvailable() {
		return (s_instance != null);
	}

	public static KafkaConsumerInitializer getInstance() {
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
						s_instance = new KafkaConsumerInitializer();
					} catch (Exception e) {
						LOG.ERROR(this, "Failure initializing Messaging Manager "+e.getMessage());
					}
				}

				protected void shutdown(final InitializationContext context) {
					s_initializable = null;
					if (WsmClient.WSM_ENABLE) {
						WsmClient.shutdown();
					}
				}
			};
			return s_initializable;
		}
		return s_initializable;
	}

	public KafkaConsumerInitializer() {
		// Initialize the kafkaConsumerManager(We can create more instances if
		// necessary).
		startConsumer();
	}

	
	
	public void shutdown() {
		kafkaConsumerManager.shutdown();
		kafkaRheosManager.shutdown();
	}

	public Boolean pauseTopic(String topic) {
		kafkaRheosManager.pauseTopic(topic);
		return kafkaConsumerManager.pauseTopic(topic);
	}

	public Boolean resumeTopic(String topic) {
		kafkaRheosManager.resumeTopic(topic);
		return kafkaConsumerManager.resumeTopic(topic);
	}
	
	public void startConsumer(){
		try {
			if(KafkaConsumerManager.KAFKA_ENABLE){
				if(null == kafkaConsumerManager || !kafkaConsumerManager.isStarted()){
					kafkaConsumerManager = new KafkaConsumerManager(
							PaasContext.getProperty("kafka.zookeeper.vip",
									"10.64.200.174:2181,10.64.200.172:2181,10.64.200.175:2181"),
							PaasContext.getProperty("kafka.cappadd.group.id", "reparo_prod_add_cap"));
					if (KafkaDeadHypervisorConsumer.KAFKA_DEADHYPERVISOR_CONSUMER_ENABLE) {
						LOG.INFO(this, "Enabling Kafka hypervisor down consumer with topic: "
								+ PaasContext.getProperty("kafka.deadhypervisor.down.topic", "down_hypervisor"));
						kafkaConsumerManager.submit(KafkaDeadHypervisorConsumer.class,
								PaasContext.getProperty("kafka.deadhypervisor.down.topic", "down_hypervisor"), 1);
		
						LOG.INFO(this, "Enabling Kafka hypervisor readonly consumer with topic: "
								+ PaasContext.getProperty("kafka.deadhypervisor.readonly.topic", "readonly_hypervisor"));
						kafkaConsumerManager.submit(KafkaDeadHypervisorConsumer.class,
								PaasContext.getProperty("kafka.deadhypervisor.readonly.topic", "readonly_hypervisor"), 1);
					}
					if (KafkaDiskCleanupConsumer.KAFKA_DISK_CLEANUP_CONSUMER_ENABLE) {
						LOG.INFO(this, "Enabling Kafka disk cleanup consumer with topic: "
								+ PaasContext.getProperty("kafka.diskcleanup.topic", "disk_cleanup"));
						kafkaConsumerManager.submit(KafkaDiskCleanupConsumer.class,
								PaasContext.getProperty("kafka.diskcleanup.topic", "disk_cleanup"), 1);
					}
					if(KafkaDownVmConsumer.KAFKA_DOWNVM_CONSUMER_ENABLE){
						LOG.INFO(this, "Enabling Kafka down vm down consumer with topic: "
						+ PaasContext.getProperty("kafka.downvm.topic", "down_vm"));
						kafkaConsumerManager.submit(KafkaDownVmConsumer.class,
						PaasContext.getProperty("kafka.downvm.topic", "down_vm"), 1);
					}
					if(KafkaCapAddConsumer.KAFKA_CAPADD_LISTENER_ENABLE){
						LOG.INFO(this, "Enabling Kafka add capacity  consumer with topic :"+PaasContext.getProperty("kafka.capacityadd.topic", "add_capacity"));
						kafkaConsumerManager.submit(KafkaCapAddConsumer.class, PaasContext.getProperty("kafka.capacityadd.topic", "add_capacity"), 1);
					}
					if(KafkaBootTestMetricsConsumer.KAFKA_BootTestMetrics_LISTENER_ENABLE){
						LOG.INFO(this, "Enabling Kafka boot test metric  consumer with topic :"+PaasContext.getProperty("kafka.boottestmetrics.topic", "boottest_metrics"));
						kafkaConsumerManager.submit(KafkaBootTestMetricsConsumer.class, PaasContext.getProperty("kafka.boottestmetrics.topic", "boottest_metrics"), 1);
					}
					/*
					if(KafkaDriftRemediationConsumer.KAFKA_DRIFT_LISTENER_ENABLE){
						LOG.INFO(this, "Enabling Kafka drift remediation consumer with topic :"+PaasContext.getProperty("kafka.driftremediation.topic", "hypervisor_drift"));
						kafkaConsumerManager.submit(KafkaDriftRemediationConsumer.class, PaasContext.getProperty("kafka.driftremediation.topic", "hypervisor_drift"), 1);
					}
					if(KafkaPuppetDriftConsumer.KAFKA_PUPPET_DRIFT_LISTENER_ENABLE){
						LOG.INFO(this, "Enabling Kafka puppet drift consumer with topic :"+PaasContext.getProperty("kafka.puppet.drift.topic", "puppet_drift"));
						kafkaConsumerManager.submit(KafkaPuppetDriftConsumer.class, PaasContext.getProperty("kafka.puppet.drift.topic", "puppet_drift"), 1);
					}*/
					kafkaConsumerManager.start();
					LOG.INFO(this, "Started kafka comumer manager.");
				}
				
			}
			
		} catch (Exception e) {
			LOG.ERROR(this,e,e.getMessage());
		}
		try {
			if(KafkaRheosConsumerManager.KAFKA_RHEOS_ENABLE){
				if(kafkaRheosManager == null || !kafkaRheosManager.isStarted()){
					kafkaRheosManager = new KafkaRheosConsumerManager();
					if (KafkaDeadHypervisorConsumer.KAFKA_DEADHYPERVISOR_CONSUMER_ENABLE) {
						LOG.INFO(this, "Enabling rheos kafka with topic "+PaasContext.getProperty("kafka.rheos.deadhypervisor.down.topic", "misc.crossdcs.c3.down_hypervisor"));
						kafkaRheosManager.submit(KafkaDeadHypervisorConsumer.class, PaasContext.getProperty("kafka.rheos.deadhypervisor.down.topic", "misc.crossdcs.c3.down_hypervisor"), 1);
						LOG.INFO(this, "Enabling rheos kafka with topic "+PaasContext.getProperty("kafka.rheos.deadhypervisor.readonly.topic", "misc.crossdcs.c3.readonly_hypervisor"));
						kafkaRheosManager.submit(KafkaDeadHypervisorConsumer.class,PaasContext.getProperty("kafka.rheos.deadhypervisor.readonly.topic", "misc.crossdcs.c3.readonly_hypervisor"), 1);
					}
					if (KafkaDiskCleanupConsumer.KAFKA_DISK_CLEANUP_CONSUMER_ENABLE) {
						LOG.INFO(this, "Enabling rheos Kafka with topic: "
								+ PaasContext.getProperty("kafka.rheos.diskcleanup.topic", "misc.crossdcs.c3.disk_cleanup"));
						kafkaRheosManager.submit(KafkaDiskCleanupConsumer.class,
								PaasContext.getProperty("kafka.rheos.diskcleanup.topic", "misc.crossdcs.c3.disk_cleanup"), 1);
					}
					if(KafkaDownVmConsumer.KAFKA_DOWNVM_CONSUMER_ENABLE){
						LOG.INFO(this, "Enabling rheos Kafka with topic: "
								+ PaasContext.getProperty("kafka.rheos.downvm.topic", "misc.crossdcs.c3.down_vm"));
						kafkaRheosManager.submit(KafkaDownVmConsumer.class,
								PaasContext.getProperty("kafka.rheos.downvm.topic", "misc.crossdcs.c3.down_vm"), 1);
					}
					
					if(KafkaCapAddConsumer.KAFKA_CAPADD_LISTENER_ENABLE){
						LOG.INFO(this, "Enabling rheos Kafka with topic :"+PaasContext.getProperty("kafka.rheos.capacityadd.topic", "misc.crossdcs.c3.add_capacity"));
						kafkaRheosManager.submit(KafkaCapAddConsumer.class, PaasContext.getProperty("kafka.rheos.capacityadd.topic", "misc.crossdcs.c3.add_capacity"), 1);
					}
					if(KafkaBootTestMetricsConsumer.KAFKA_BootTestMetrics_LISTENER_ENABLE){
						LOG.INFO(this, "Enabling rheos kafka with topic :"+PaasContext.getProperty("kafka.rheos.boottestmetrics.topic", "misc.crossdcs.c3.boottest_metrics"));
						kafkaRheosManager.submit(KafkaBootTestMetricsConsumer.class, PaasContext.getProperty("kafka.rheos.boottestmetrics.topic", "misc.crossdcs.c3.boottest_metrics"), 1);
					}
					/*
					if(KafkaDriftRemediationConsumer.KAFKA_DRIFT_LISTENER_ENABLE){
						LOG.INFO(this, "Enabling rheos Kafka with topic :"+PaasContext.getProperty("kafka.rheos.driftremediation.topic", "misc.crossdcs.c3.hypervisor_drift"));
						kafkaRheosManager.submit(KafkaDriftRemediationConsumer.class, PaasContext.getProperty("kafka.rheos.driftremediation.topic", "misc.crossdcs.c3.hypervisor_drift"), 1);
					}
					if(KafkaPuppetDriftConsumer.KAFKA_PUPPET_DRIFT_LISTENER_ENABLE){
						LOG.INFO(this, "Enabling rheos Kafka with topic :"+PaasContext.getProperty("kafka.rheos.puppet.drift.topic", "misc.crossdcs.c3.puppet_drift"));
						kafkaRheosManager.submit(KafkaPuppetDriftConsumer.class, PaasContext.getProperty("kafka.rheos.puppet.drift.topic", "misc.crossdcs.c3.puppet_drift"), 1);
					}*/
					if (KafkaTapperAlertConsumer.KAFKA_TAPPER_ALERT_CONSUMER_ENABLE) {
						LOG.INFO(this,
								"Enabling rheos Kafka with topic :"
										+ PaasContext.getProperty("kafka.rheos.tapper.alert.topic",
												KafkaRheosProducerManager.TOPIC_TAPPER_ALERTS));
						kafkaRheosManager.submit(KafkaTapperAlertConsumer.class, PaasContext.getProperty(
								"kafka.rheos.tapper.alert.topic", KafkaRheosProducerManager.TOPIC_TAPPER_ALERTS), 1);
					}
					kafkaRheosManager.start();
					LOG.INFO(this, "Started Rheos kafka consumer manager.");
				}
			}
		} catch (Exception e) {
			LOG.ERROR(this,e,e.getMessage());
		}
	}

	public JSONObject getKafkaConsumerProfiles() {
		JSONObject profile = new JSONObject();
		JSONArray result = new JSONArray();
		if(KafkaRheosConsumerManager.KAFKA_RHEOS_ENABLE){
			if(null != kafkaRheosManager){
				JSONObject rheosProfiles = kafkaRheosManager.getKafkaConsumerProfiles();
				if(rheosProfiles.containsKey("results")){
					result.addAll(rheosProfiles.getJSONArray("results"));
				}
			}
			
		}
		if(KafkaConsumerManager.KAFKA_ENABLE){
			if(null != kafkaConsumerManager){
				JSONObject consumerProfiles = kafkaConsumerManager.getKafkaConsumerProfiles();
				if(consumerProfiles.containsKey("results")){
					result.addAll(consumerProfiles.getJSONArray("results"));
				}
			}
			
		}
		profile.put("count", result.size());
		profile.put("results", result);
		return profile;
	}
	
}
