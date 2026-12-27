package integration.com.ebay.cloud.reparo.messaging.kafka;

import static junit.framework.Assert.assertFalse;
import static junit.framework.Assert.assertTrue;

import java.util.Properties;
import java.util.concurrent.Callable;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.messaging.kafka.IKafkaConsumer;
import com.ebay.cloud.reparo.messaging.kafka.IKafkaConsumerManager;
import com.ebay.cloud.reparo.messaging.kafka.KafkaConsumerManager;

import kafka.javaapi.producer.Producer;
import kafka.producer.KeyedMessage;
import kafka.producer.ProducerConfig;

public class KafkaConsumerTest {
	private static KafkaConsumerTest instance;
	private IKafkaConsumerManager kafkaConsumerManager;
	private Producer<String, String> producer;

	private String zookeeper;
	private String broker;

	public String getZookeeper() {
		return zookeeper;
	}

	public void setZookeeper(String zookeeper) {
		this.zookeeper = zookeeper;
	}

	public String getBroker() {
		return broker;
	}

	public void setBroker(String broker) {
		this.broker = broker;
	}

	public static KafkaConsumerTest getInstance() {
		if (instance == null) {
			instance = new KafkaConsumerTest();
		}
		return instance;
	}

	public KafkaConsumerTest startConsumer() {
		kafkaConsumerManager = new KafkaConsumerManager(getZookeeper(), "reparo-kafka-consumer-test-1");

		// Submit KAFAK tasks;
		System.out.println("Enabling Kafka dead hypervisor remediation consumer.");
		kafkaConsumerManager.submit((Class<? extends IKafkaConsumer>) MockKafkaDeadHypervisorConsumer.class,
				PaasContext.getProperty("kafka.deadhypervisor.down.topic", "down_hypervisor"), 1);
		kafkaConsumerManager.submit((Class<? extends IKafkaConsumer>) MockKafkaDeadHypervisorConsumer.class,
				PaasContext.getProperty("kafka.deadhypervisor.readonly.topic", "readonly_hypervisor"), 1);

		System.out.println("Enabling Kafka disk cleanup consumer.");
		kafkaConsumerManager.submit((Class<? extends IKafkaConsumer>) MockKafkaDiskCleanupConsumer.class,
				PaasContext.getProperty("kafka.diskcleanup.topic", "disk_cleanup"), 1);

		// Start the KAFKA consume tasks.
		System.out.println("Starting kafka comumer manager.");
		kafkaConsumerManager.start();
		return this;
	}

	public KafkaConsumerTest startProducer() {
		Properties props = new Properties();
		props.put("metadata.broker.list", getBroker());
		props.put("serializer.class", "kafka.serializer.StringEncoder");
		props.put("key.serializer.class", "kafka.serializer.StringEncoder");

		// request.required.acks
		// 0, which means that the producer never waits for an acknowledgement
		// from the broker (the same behavior as 0.7). This option provides the
		// lowest latency but the weakest durability guarantees (some data will
		// be lost when a server fails).
		// 1, which means that the producer gets an acknowledgement after the
		// leader replica has received the data. This option provides better
		// durability as the client waits until the server acknowledges the
		// request as successful (only messages that were written to the
		// now-dead leader but not yet replicated will be lost).
		// -1, which means that the producer gets an acknowledgement after all
		// in-sync replicas have received the data. This option provides the
		// best durability, we guarantee that no messages will be lost as long
		// as at least one in sync replica remains.
		props.put("request.required.acks", "-1");

		producer = new Producer<String, String>(new ProducerConfig(props));

		return this;
	}

	public void produce(String topic, String message) {
		KeyedMessage<String, String> data = new KeyedMessage<String, String>(topic, message);
		producer.send(data);
	}

	public void shutdown() {
		kafkaConsumerManager.shutdown();
		producer.close();
	}

	public static void startTest(String test) {
		System.out.println();
		System.out.println("[Started]" + test);
	}

	public static void finishTest(String test) {
		System.out.println("[Done]" + test);
		System.out.println();
	}

	// @BeforeClass
	public static void init() throws Exception {
		// PaasContextInit.init();
		System.out.println("Test Started");
		getInstance().setBroker("10.64.243.91:9092");
		getInstance().setZookeeper("10.64.243.92:2181");
		getInstance().startConsumer().startProducer();
	}

	// @AfterClass
	public static void done() throws Exception {
		getInstance().shutdown();
		System.out.println("Test Done.");
	}

	// @Test
	public void testConsumeMessage() throws Exception {
		startTest("Test consume message");
		getInstance().produce("down_hypervisor",
				"{\"version\":\"0.1\", \"hostname\":\"phx8b03c-5zta.stratus.phx.ebay.com\"}");
		getInstance().produce("readonly_hypervisor",
				"{\"version\":\"0.1\", \"hostname\":\"phx8b03c-5zta.stratus.phx.ebay.com\"}");
		getInstance().produce("disk_cleanup",
				"{\"hostname\": \"lvs02ctrlc03-02.lvs02.ebayc3.net\", \"az\": \"lvs02\", \"id\": \"1234\", \"version\": \"0.1\", \"name\": \"Free disk space is less than 5% on volume /\"}");
		assertTrue("No enough message received.", Utils.waitAndVerify(new Callable<Boolean>() {
			public Boolean call() throws Exception {
				boolean downHypervisorAlert = KafkaStatistics.getInstance().getMessageCount("down_hypervisor") >= 1;
				boolean readOnlyHypervisorAlert = KafkaStatistics.getInstance()
						.getMessageCount("readonly_hypervisor") >= 1;
				boolean diskCleanupAlert = KafkaStatistics.getInstance().getMessageCount("disk_cleanup") >= 1;
				System.out.println(KafkaStatistics.getInstance().describe());
				return downHypervisorAlert && readOnlyHypervisorAlert && diskCleanupAlert;
			}
		}, 30000));
		finishTest("Test consume message");
	}

	// @Test
	public void testPauseTopic() throws Exception {
		startTest("Test pause topic");
		getInstance().kafkaConsumerManager.pauseTopic("readonly_hypervisor");
		final Long messagCount = KafkaStatistics.getInstance().getMessageCount("readonly_hypervisor");
		getInstance().produce("readonly_hypervisor",
				"{\"version\":\"0.1\", \"hostname\":\"phx8b03c-5zta.stratus.phx.ebay.com\"}");
		assertFalse(Utils.waitAndVerify(new Callable<Boolean>() {
			public Boolean call() throws Exception {
				boolean readOnlyHypervisorAlert = KafkaStatistics.getInstance()
						.getMessageCount("readonly_hypervisor") > messagCount;
				return readOnlyHypervisorAlert;
			}
		}, 15000));
		finishTest("Test pause topic");
	}

	// @Test
	public void testResumeTopic() throws Exception {
		startTest("Test resume topic");
		final Long messagCount = KafkaStatistics.getInstance().getMessageCount("readonly_hypervisor");
		getInstance().kafkaConsumerManager.resumeTopic("readonly_hypervisor");
		assertTrue("No message received after resume.", Utils.waitAndVerify(new Callable<Boolean>() {
			public Boolean call() throws Exception {
				boolean readOnlyHypervisorAlert = KafkaStatistics.getInstance()
						.getMessageCount("readonly_hypervisor") > messagCount;
				System.out.println(KafkaStatistics.getInstance().describe());
				return readOnlyHypervisorAlert;
			}
		}, 15000));
		finishTest("Test resume topic");
	}

	// We can also run this test suit as java app instead of junit.
	public static void main(String[] args) {
		try {
			init();
			getInstance().testConsumeMessage();
			getInstance().testPauseTopic();
			getInstance().testResumeTopic();

		} catch (Exception e) {
			e.printStackTrace();
		} finally {
			try {
				done();
			} catch (Exception e) {
				e.printStackTrace();
			}
		}
	}
}
