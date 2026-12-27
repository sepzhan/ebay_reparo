package com.ebay.cloud.reparo.messaging;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

import kafka.consumer.Consumer;
import kafka.consumer.ConsumerConfig;
import kafka.consumer.ConsumerIterator;
import kafka.consumer.KafkaStream;
import kafka.javaapi.consumer.ConsumerConnector;
import kafka.message.MessageAndMetadata;
import net.sf.json.JSONException;
import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.ConsumerRecords;
import org.apache.kafka.clients.consumer.KafkaConsumer;

import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.util.LOG;

@Deprecated
public class KafkaPuppetDriftClient extends KafkaAbstractManager {
    /*public static final boolean KAFKA_PUPPET_DRIFT_LISTENER_ENABLE = PaasContext.getBooleanProperty("kafka.puppet.drift.listener.enable", false);
    private static KafkaPuppetDriftClient s_client = null;
    
	public static KafkaPuppetDriftClient getInstance() {
        if (s_client == null) {
            s_client = new KafkaPuppetDriftClient();
            return s_client;
        }
        return s_client;
    }
	
	public void listenKafkaMessage(final String topic) {
        if (!KAFKA_PUPPET_DRIFT_LISTENER_ENABLE) {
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
                LOG.INFO(KafkaPuppetDriftClient.class, "Kafka consumer is disabled.");
            }
            if(rheosConsumer != null){
            	rheosConsumer.close();
            	LOG.INFO(KafkaPuppetDriftClient.class, "Rheos Kafka consumer is disabled.");
            }
        } catch (Exception e) {
            LOG.INFO(KafkaPuppetDriftClient.class, e, "Failure shutting down Kafka consumer.");
        }
    }
	
	class ListenMessageDetails implements Runnable {
        private String topic;

        public ListenMessageDetails(String topic) {
            this.topic = topic;
        }

        public void run() { 
            try {
            	if(null == consumer)
            		return;
                LOG.INFO(this, "Enabling Kafka listner for " + topic);
                Map<String, Integer> topicPartitionCount = new HashMap<String, Integer>();
                topicPartitionCount.put(this.topic, Integer.valueOf(1));
                Map<String, List<KafkaStream<byte[], byte[]>>> messageStreams = consumer.createMessageStreams(topicPartitionCount);
                List<KafkaStream<byte[], byte[]>> streams = messageStreams.get(this.topic);
                for (KafkaStream stream : streams) {
                    ConsumerIterator it = stream.iterator();
                    while (it.hasNext()) {
                        MessageAndMetadata msg = it.next();
                        String strMsg = new String((byte[]) msg.message());
                        LOG.INFO(this, "Received puppet Drift message: " + strMsg);
                        processPuppetDrift(strMsg);
                    }
                }
                LOG.INFO(this, "Kafka listner enabled for " + topic);
            } catch (Exception ex) {
                LOG.ERROR(this, ex, "Exception occured in Kafka listener for " + topic);
            }
            
        }      
        
    }
	class ListenRheosMessageDetails implements Runnable {
        private String topic;

        public ListenRheosMessageDetails(String topic) {
            this.topic = topic;
        }

        public void run() { 
            try {
            	if(null == rheosConsumer)
            		return;
                rheosConsumer.subscribe(Arrays.asList(topic));
                LOG.INFO(this, "Enabling Rheos Kafka listner for " + topic);
				while (true) {
					ConsumerRecords<String, String> records = rheosConsumer.poll(10000);
					LOG.INFO(this, "consumer rheos kafka for topic " + topic);
					if (null != records) {
						Iterator<ConsumerRecord<String, String>> recordIterator = records.iterator();
						while (recordIterator.hasNext()) {
							ConsumerRecord<String, String> record = recordIterator.next();
							try {
								final String recordTopic = record.topic();
								final String message = record.value();
								if (StringUtils.equalsIgnoreCase(recordTopic, topic)) {
									LOG.INFO(this, "Received Rheos message :" + message);
									processPuppetDrift(message);
								}
							} catch (Exception e) {
								LOG.ERROR(this, String.format("consumer data [%s] error %s", record.toString(),
										e.getMessage()));
							}
						}
					}else{
						LOG.INFO(this, "no rheos kafka message for topic "+topic);
					}
				}
            } catch (Exception ex) {
                LOG.ERROR(this, ex, "Exception occured in Kafka listener for " + topic);
            }
            
        }      
        
    }
	
	public void processPuppetDrift(final String message) {
		EntityResponse resp = new EntityResponse("remediatefPuppetDrift", "", null, null, null);
		try {
			// extract host name from inbounds message
			String host = null;
			JSONObject json = JSONObject.fromObject(message);
			if(json != null && json.containsKey("name")) {
				String triggerName = json.getString("name");
				if(!StringUtils.isBlank(triggerName)) {
					// triggerName format is like "Puppet agent not running on {HOST.NAME}"
					triggerName = triggerName.trim();
					host = triggerName.substring(triggerName.lastIndexOf(" ") + 1);
				}
			}
			if (!StringUtils.isBlank(host)) {
				JobsManager.getInstance().remediatePuppetDrift(host, resp, message);
				LOG.DEBUG(this, "Puppet drift remediation job successfully kicked off for :" + message);
			}
		} catch (JSONException e) {
			LOG.ERROR(this,	e, "Ignore this puppet drift remediation since failed to get host name from "
							+ message);
		} catch (Throwable ex) {
			LOG.ERROR(this, ex, "Error occur when remediate hypervisor puppet drift for " + message);
		}
	}

	@Override
	public void listenRheosKafkaMessage(String topic) {
		 if(rheosenable){
			try {
				ListenRheosMessageDetails rheosWorker = new ListenRheosMessageDetails(topic); 
	         	Thread rheosThread = new Thread(rheosWorker);
	         	rheosThread.start();  
			} catch(Exception e) {
				LOG.ERROR(this, e, "Exception occured while listening to rheos Kafka topic" + topic);
			}
         }
		
	}*/
}
