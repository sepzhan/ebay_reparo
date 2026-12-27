package com.ebay.cloud.reparo.messaging;

import java.net.URLEncoder;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.ebay.cloud.reparo.jobs.JobsManager;
import org.apache.commons.codec.binary.Base64;
import org.apache.commons.lang3.StringUtils;

import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.XStreamReader;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;

import kafka.consumer.Consumer;
import kafka.consumer.ConsumerConfig;
import kafka.consumer.ConsumerIterator;
import kafka.consumer.KafkaStream;
import kafka.javaapi.consumer.ConsumerConnector;
import kafka.message.MessageAndMetadata;
import net.sf.json.JSONObject;

@Deprecated
public class KafkaDiskCleanupClient extends KafkaAbstractManager{


    /*private static KafkaDiskCleanupClient s_client = null;

    public static final boolean KAFKA_DISK_CLEANUP_LISTENER_ENABLE = PaasContext.getBooleanProperty("kafka.diskcleanup.listener.enable", false);
    private static ConsumerConnector consumer = null;

    public static KafkaDiskCleanupClient getInstance() {
        if (s_client == null) {
            s_client = new KafkaDiskCleanupClient();
            return s_client;
        }
        return s_client;
    }

    public KafkaDiskCleanupClient() {
        super();
        consumer = Consumer.createJavaConsumerConnector(new ConsumerConfig(connProps));
    }



    public void listenKafkaMessage(final String topic) {
        if (!KAFKA_DISK_CLEANUP_LISTENER_ENABLE) {
            return;
        }
        try {
            ListenMessageDetails worker = new ListenMessageDetails(topic);
            Thread t = new Thread(worker);
            t.start();
        } catch(Exception ex) {
            LOG.ERROR(this, ex, "Exception occured while listening to Kafka topic" + topic);
        }
    }

    public void shutdown() {
        try {
            if (consumer != null) {
                consumer.shutdown();
                LOG.INFO(KafkaDiskCleanupClient.class, "Kafka disk cleanup consumer is disabled.");
            }
        } catch (Exception e) {
            LOG.INFO(KafkaDiskCleanupClient.class, e, "Failure shutting down disk cleanup Kafka consumer.");
        }
    }

    class ListenMessageDetails implements Runnable {
        private String topic;

        public ListenMessageDetails(String topic) {
            this.topic = topic;
        }

        public void run() {
            try {
                LOG.INFO(this, "Enabling Kafka listner for " + topic);
                Map<String, Integer> topicPartitionCount = new HashMap<String, Integer>();
                topicPartitionCount.put(this.topic, Integer.valueOf(1));
                Map<String, List<KafkaStream<byte[], byte[]>>> messageStreams = consumer.createMessageStreams(topicPartitionCount);
                List<KafkaStream<byte[], byte[]>> streams = messageStreams.get(this.topic);
                LOG.INFO(this, "Enabled Kafka listner for " + topic);
                for (KafkaStream stream : streams) {
                    ConsumerIterator it = stream.iterator();
                    while (it.hasNext()) {
                        MessageAndMetadata msg = it.next();
                        String strMsg = new String((byte[]) msg.message());
                        LOG.DEBUG(this, "Received:" + strMsg);
                        processDiskCleanup(strMsg);
                    }
                }
                LOG.INFO(this, "Kafka listner enabled for " + topic);
            } catch (Exception ex) {
                LOG.ERROR(this, ex, "Exception occured in Kafka listener for " + topic);
            }

        }

    }

    public void processDiskCleanup(final String message) {
    	if(!StringUtils.isBlank(message)) {
    		JSONObject json = JSONObject.fromObject(message);
        	if(json != null && json.containsKey("hostname") && json.containsKey("name")){
                String hostname = json.getString("hostname");
                try {
                    String triggerName = json.getString("name");

                    String prefix = "Free disk space is less than ";
                    String infix = " on volume ";
                    int pos = triggerName.indexOf(infix);
                    if (pos < 0 || prefix.length() >= pos) {
                        LOG.ERROR(this, "Failed to parse trigger name [" + triggerName + "]");
                        return;
                    }
                    //convert from "xx%" to "xx"
                    String threshold = triggerName.substring(prefix.length(), pos - 1);
                    String root = triggerName.substring(pos + infix.length());

                    String az = json.getString("az");

                    String fqdn = hostname;
                    EntityResponse r = new EntityResponse("cleanupDisk", fqdn, null, null, null);
                    if (JobsManager.getInstance().isHealthy(r)) {
                        JobsManager.getInstance().cleanupDisk(r, fqdn, null, root, threshold, az);
                        LOG.INFO(KafkaDiskCleanupClient.class,
                                "Initiating diskCleanup job: " + r.getId() + " for " + fqdn);
                    }

                } catch (Exception xe) {
                    LOG.ERROR(KafkaDiskCleanupClient.class, xe, 
                        "Failure initiating diskCleanup job: " + hostname);
                }
            }
    	}
    }

	@Override
	public void listenRheosKafkaMessage(String topic) {
		// TODO Auto-generated method stub
		
	}*/
}
