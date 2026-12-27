package com.ebay.cloud.reparo.messaging;

import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import net.sf.json.JSONObject;

// import org.apache.commons.codec.binary.Base64;
import org.apache.commons.lang3.StringUtils;
import org.apache.http.entity.StringEntity;

import kafka.consumer.Consumer;
import kafka.consumer.ConsumerConfig;
import kafka.consumer.ConsumerIterator;
import kafka.consumer.KafkaStream;
import kafka.javaapi.consumer.ConsumerConnector;
import kafka.message.MessageAndMetadata;

import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.XStreamReader;
import com.ebay.cloud.reparo.bm.management.DefaultPerfromRequest;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.DiagnosticsUtil;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;

@Deprecated
public class KafkaDeadHypervisorClient extends KafkaAbstractManager{


	/*private static KafkaDeadHypervisorClient s_client = null;
	private  ExecutorService executor;
	public static final boolean KAFKA_DEADHYPERVISOR_LISTENER_ENABLE = PaasContext.getBooleanProperty("kafka.deadhypervisor.listener.enable", false);
	private static ConsumerConnector consumer = null;

	public static KafkaDeadHypervisorClient getInstance() {
		if (s_client == null) {
			s_client = new KafkaDeadHypervisorClient();
			return s_client;
		}
		return s_client;
	}

	public KafkaDeadHypervisorClient() {
		super();
		consumer = Consumer.createJavaConsumerConnector(new ConsumerConfig(connProps));
	}



	public void listenKafkaMessage(final String topicList) {
		if (!KAFKA_DEADHYPERVISOR_LISTENER_ENABLE) {
			return;
		}
		if(topicList == null)
			return;
		try {

			String[] topics = topicList.split(",");
			Map<String, Integer> topicPartitionCount = new HashMap<String, Integer>();
			for(String topic:topics){
				if(StringUtils.isBlank(topic))
					continue;
				topicPartitionCount.put(topic, Integer.valueOf(1));
				LOG.INFO(this, "starting listen kafka for topic: " + topic);
			}

			Map<String, List<KafkaStream<byte[], byte[]>>> messageStreams = consumer.createMessageStreams(topicPartitionCount);

			executor = Executors.newFixedThreadPool(topicPartitionCount.size());
			for(String topic: topicPartitionCount.keySet()){
				List<KafkaStream<byte[], byte[]>> streams = messageStreams.get(topic);
				for (final KafkaStream<byte[], byte[]> stream : streams) {
					try{
						executor.submit(new ListenMessageDetails(topic, stream));
					}catch(Exception e){
						LOG.ERROR(this, e, "Wrong in create cosumer thread for topic " + topic);
					}
				}
			}

		} catch(Exception ex) {
			LOG.ERROR(this, ex, "Exception occured while starting threads for" + topicList);
		}
	}

	public void shutdown() {
		try {
			if (consumer != null) {
				consumer.shutdown();
				LOG.INFO(KafkaCapAddClient.class, "Kafka dead hypervisor consumer is disabled.");
			}
			if (executor != null) executor.shutdown();
			try {
				if (!executor.awaitTermination(5000, TimeUnit.MILLISECONDS)) {
					LOG.ERROR(this, "Timed out waiting for consumer threads to shut down, exiting uncleanly");
				}
			} catch (InterruptedException e) {
				LOG.ERROR(this, "Interrupted during shutdown, exiting uncleanly");
			}
		} catch (Exception e) {
			LOG.INFO(KafkaCapAddClient.class, e, "Failure shutting down dead hypervisor Kafka consumer.");
		}
	}

	class ListenMessageDetails implements Runnable {
		private String topic;
		private  KafkaStream<byte[],byte[] > stream;

		public ListenMessageDetails(String topic, KafkaStream<byte[],byte[] > stream) {
			this.topic = topic;
			this.stream = stream;
		}

		public void run() { 
			try {
				LOG.INFO(this, "Entering cosumer thread for for " + topic);

				ConsumerIterator<byte[], byte[]> it = stream.iterator();
				while (it.hasNext()) {
					MessageAndMetadata<byte[], byte[]> msg = it.next();
					String strMsg = new String(msg.message());
					LOG.INFO(this, String.format("[%s] Received: %s", this.topic, strMsg));
					String host = ZabbixTriggerMessageExtractor.extractMessage(strMsg, "hostname", topic);
					processDeadHypervisor(host, strMsg);
				}

				LOG.INFO(this, "Kafka listner enabled for " + topic);
			} catch (Exception ex) {
				LOG.ERROR(this, ex, "Exception occured in Kafka listener for " + topic);
			}

		}      

	}   

	public void processDeadHypervisor(final String host, final String message) {


		if(StringUtils.isBlank(host) || StringUtils.isBlank(message)){
			CapAddUtil capAddutil = new CapAddUtil();
			capAddutil.sendFailureEmailNotification(new Exception("Failure initiating fixc3hypervisor job corrupt message."), message);
			return;
		}


		try {

			String baseurl = PaasContext.getProperty("reparo.uri") + "/reparo";
			baseurl = baseurl + "/remediate/fixC3Hypervisor/" + URLEncoder.encode(host, "UTF-8") + "?output=json";

			// String authuser = PaasContext.getProperty("kafka.fixc3hypervisor.username", "_STRATUS_IAAS");
			// String authpass = PaasContext.getProperty("kafka.fixc3hypervisor.password", "eB@y#2016");
			// String authkey = new String(Base64.encodeBase64((authuser + ":" + authpass).getBytes()));
			String tfToken = DefaultPerfromRequest.getTrustFabricToken();
			if (StringUtils.isBlank(tfToken)) {
				throw new IllegalStateException("TrustFabric token is unavailable");
			}

			String params =  "reason=" + "KafkaEvent:"+host+" not reachable";
			StringEntity httpEntity = new StringEntity(params, "UTF-8");
			httpEntity.setContentType("application/x-www-form-urlencoded");

			// String result = NetworkUtil.perform(baseurl, httpEntity,
			// 		NetworkUtil.OpType.POST, authkey, authuser, null,
			// 		null, null, NetworkUtil.DATA_TIMEOUT, false);
			String result = NetworkUtil.perform(baseurl, httpEntity,
					NetworkUtil.OpType.POST, null, null, null,
					null, "Bearer " + tfToken, null, NetworkUtil.DATA_TIMEOUT, false);
			EntityResponse response = (EntityResponse) XStreamReader.fromJSON(EntityResponse.class, result);
			if (response == null) {
				LOG.ERROR(DiagnosticsUtil.class, "Failure initiating fixc3hypervisor job: " + baseurl);
				CapAddUtil capAddutil = new CapAddUtil();
				capAddutil.sendFailureEmailNotification(new Exception("Failure initiating fixc3hypervisor job"), message);
			} else {
				LOG.INFO(DiagnosticsUtil.class, 
						"Initiating fixc3hypervisor job: " + response.getId() + " for " + baseurl);
			}
		} catch (Exception xe) {
			LOG.ERROR(DiagnosticsUtil.class, xe, 
					"Failure initiating fixc3hypervisor job: " + host);
			CapAddUtil capAddutil = new CapAddUtil();
			capAddutil.sendFailureEmailNotification(xe, message);
		}
	}

	@Override
	public void listenRheosKafkaMessage(String topic) {
		// TODO Auto-generated method stub
		
	}*/
}
