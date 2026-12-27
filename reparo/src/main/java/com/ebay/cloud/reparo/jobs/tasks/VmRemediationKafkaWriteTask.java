package com.ebay.cloud.reparo.jobs.tasks;

import java.io.IOException;
import java.util.Properties;

import kafka.javaapi.producer.Producer;
import kafka.producer.KeyedMessage;
import kafka.producer.ProducerConfig;
import net.sf.json.JSONObject;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.vm.down.Topic;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

@Deprecated
public class VmRemediationKafkaWriteTask {

	private static final RollingTimer Task = RollingTimer.getTimer("VmRemediationKafkaWriteTask", "Try to log the remedaition result to Kafka.");

	public static Entity describe() {
		return DescribeUtils.describeStage("VmRemediationKafkaWriteTask", Entity.C3_SERVICE, "Try to log the remedaition result to Kafka.");
	}

	public final boolean execute(JobContext ctx) throws Exception {
		RollingTimer rt = Task.copy();
		try {
			JSONObject jsonResult = ctx.getJsonResult();
			boolean pingable = jsonResult.getBoolean(JobConstants.PINGABLE);
			Topic topic = pingable ? Topic.VM_FIXED_NOTIFICATION : Topic.VM_CANNOTFIX_NOTIFICATION;
			String topicName = topic.getName();
			String message = jsonResult.getString(JobConstants.RESPONSE);
			this.send(topicName, message);
			String msg  = "Data push to Kafka successfully.";
			ctx.changeJobData(JobStatusEnum.EXECUTING, msg);
			return true;
		} catch (Exception e) {
			String msg = "Data push to Kafka failed.";
			ctx.changeJobData(JobStatusEnum.EXECUTING, e, msg);
			LOG.ERROR(this, e, msg);
			return false;
		} finally {
			rt.stop();
		}
	}

	public void send(String topicName, String message) throws IOException {
		long events = 10;
		Properties properties = new Properties();
		String kafkaUrl = PaasContext.getProperty("kafka.prodcution.url", "http://10.64.252.223:9092");
		properties.put("metadata.broker.list", kafkaUrl);
		properties.put("serializer.class", "kafka.serializer.StringEncoder");
		properties.put("request.required.acks", "1");
		ProducerConfig config = new ProducerConfig(properties);
		Producer<String, String> producer = new Producer<String, String>(config);
		for (long nEvents = 0; nEvents < events; nEvents++) {
			KeyedMessage<String, String> data = new KeyedMessage<String, String>(topicName, message);
			producer.send(data);
		}
	}
	
//	public static void main(String[] args) {
//		KafkaVmRemediationClient client = KafkaVmRemediationClient.getInstance();
//		client.listenKafkaMessage(Topic.VM_FIXED_NOTIFICATION);
//		String topicName = Topic.VM_FIXED_NOTIFICATION.getName();
//		String message = "this is a testInfo";
//		long events = 10;
//		Properties properties = new Properties();
//		String kafkaUrl = PaasContext.getProperty("kafka.prodcution.url", "http://10.64.252.223:9092");
//		properties.put("metadata.broker.list", kafkaUrl);
//		properties.put("serializer.class", "kafka.serializer.StringEncoder");
//		properties.put("request.required.acks", "1");
//		ProducerConfig config = new ProducerConfig(properties);
//		Producer<String, String> producer = new Producer<String, String>(config);
//		for (long nEvents = 0; nEvents < events; nEvents++) {
//			KeyedMessage<String, String> data = new KeyedMessage<String, String>(topicName, message);
//			producer.send(data);
//		}
//	}

}
