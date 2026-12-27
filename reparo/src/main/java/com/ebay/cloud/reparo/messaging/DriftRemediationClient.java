package com.ebay.cloud.reparo.messaging;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.text.DateFormat;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Date;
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
import net.sf.json.JSONArray;
import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.ConsumerRecords;
import org.apache.kafka.clients.consumer.KafkaConsumer;

import com.ebay.cloud.reparo.api.Remediate;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.index.MessagingIndex;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.util.C3Drift;
import com.ebay.cloud.reparo.util.LOG;
@Deprecated
public class DriftRemediationClient extends KafkaAbstractManager {
    /*public static final boolean KAFKA_DRIFT_LISTENER_ENABLE = PaasContext.getBooleanProperty("kafka.drift.listener.enable", false);
    
	protected String ip;
	
	protected String consumerGroupId;
	
	protected String timeout;
	
	protected String syncTime;
	
	protected String interval;
	
	protected String topicName;
	
	protected boolean closed = false;
	private static DriftRemediationClient s_client = null;
	
	public static DriftRemediationClient getInstance() {
        if (s_client == null) {
            s_client = new DriftRemediationClient();
            return s_client;
        }
        return s_client;
    }
	
	public void listenKafkaMessage(final String topic) {
        if (!KAFKA_DRIFT_LISTENER_ENABLE) {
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
                LOG.INFO(KafkaCapAddClient.class, "Kafka consumer is disabled.");
            }
            if(rheosConsumer != null){
            	rheosConsumer.close();
            	LOG.INFO(KafkaPuppetDriftClient.class, "Rheos Kafka consumer is disabled.");
            }
        } catch (Exception e) {
            LOG.INFO(KafkaCapAddClient.class, e, "Failure shutting down Kafka consumer.");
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
                LOG.INFO(this, "Enabled Kafka listner for " + topic);
                for (KafkaStream stream : streams) {
                    ConsumerIterator it = stream.iterator();
                    while (it.hasNext()) {
                        MessageAndMetadata msg = it.next();
                        String strMsg = new String((byte[]) msg.message());
                        LOG.INFO(this, "Received Drift remedation message:" + strMsg);
                        regDrift(strMsg);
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
            	LOG.INFO(this, "Enabling rheos Kafka listener for " + topic);
				rheosConsumer.subscribe(Arrays.asList(topic));
				while (true) {
					ConsumerRecords<String, String> records = rheosConsumer.poll(10000);
					if (null != records) {
						LOG.INFO(this, "consumer rheos kafka for topic " + topic);
						Iterator<ConsumerRecord<String, String>> recordIterator = records.iterator();
						while (recordIterator.hasNext()) {
							ConsumerRecord<String, String> record = recordIterator.next();
							try {
								final String recordTopic = record.topic();
								final String message = record.value();
								if (StringUtils.equalsIgnoreCase(recordTopic, topic)) {
									LOG.INFO(this, "Received Rheos message :" + message);
									regDrift(message);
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
                LOG.ERROR(this, ex, "Exception occured in Rheos Kafka listener for " + topic);
            }
            
        }      
        
    }  
	
	public void regDrift(String jsonstr) {
		LOG.INFO(DriftRemediationClient.class, "hypervisor registration drift remediation begins!");
		LOG.INFO(DriftRemediationClient.class, (jsonstr==null ? "Failed" : "Successful") + " to "
				+ "get the input json: " + jsonstr);
		EntityResponse resp = new EntityResponse("regdrift", jsonstr, null, null, null);
		JSONObject json = null;
		try {
			json = checkAndTransform(jsonstr);
		} catch (Exception e) {
			LOG.ERROR(DriftRemediationClient.class, e.getMessage());
			return ;
		}
		if (json==null) {
			String msg = "Failed to Transform json from String: " + jsonstr;
			throw new NullPointerException(msg);
		}
		final String fqdn = json.getString("host_name");
		boolean doDrift = PaasContext.getBooleanProperty("hv.drift.isRemediation", false);
		if (!doDrift) {
			String msg = "Drift remediation job  for hypervisor[fqdn:" + fqdn + "]has not been set"
					+ " up cause remediation feature is closed.";
			LOG.INFO(DriftRemediationClient.class, msg);
			return ;
		}
		Map<C3Drift, Boolean> isRemediationMap = null;
		try {
			isRemediationMap = checkThreshold(json);
		} catch (Exception e1) {
			LOG.ERROR(DriftRemediationClient.class, "Failed to check the input drift for "
					+ "hypervisor [fqdn:" + fqdn + "] cause of the exception.\n" + e1.getMessage());
		}
		if (isRemediationMap==null || isRemediationMap.isEmpty()) {
			String msg= "Missing the result of check for hypervisor[fqdn:" + fqdn + "].";
			LOG.ERROR(DriftRemediationClient.class, msg);
			throw new NullPointerException(msg);
		}
		try {
			JobsManager.getInstance().regDrift(fqdn, resp, jsonstr, isRemediationMap);
		} catch (Exception e) {
			String msg = "Failed to start the drift remediation job for hypervisor[fqdn:" + fqdn + 
					"].\n" + e.getMessage();
			LOG.ERROR(DriftRemediationClient.class, msg);
			return;
		}
		String msg = "Drift remediation job for hypervisor[fqdn:" + fqdn + "] has been set up!";
		LOG.INFO(DriftRemediationClient.class, msg);
		return ;
	}
	
	*//**
	 *  check the validation of input String and Transform to json object and return it.
	 * @param jsonStr
	 * @return
	 *//*
	private JSONObject checkAndTransform(String jsonStr) throws Exception{
		JSONObject json = null;
		try {
			json = JSONObject.fromObject(jsonStr);
		} catch (Exception e) {
			LOG.ERROR(Remediate.class, "Failed to Transform string " + json + " to json cause of "
					+ "the exception.\n" + e.getMessage());
			throw new Exception("String: " + jsonStr + " is not valid json." + e.getMessage());
		}
		if (json==null) {
			LOG.ERROR(Remediate.class, "Failed to Transform string " + json + " to json.");
			throw new Exception("String: " + jsonStr + " is not valid json.");
		}
		if (!json.containsKey("az") || !(json.get("az") instanceof String)) {
			String msg = "Json(" +jsonStr+") is missing the information of AvailabilityZone.";
			LOG.ERROR(Remediate.class, msg);
			throw new Exception(msg);
		}
		if (!json.containsKey("time") || !(json.get("time") instanceof String)) {
			String msg = "Json(" +jsonStr+") is missing the information of time.";
			LOG.ERROR(Remediate.class, msg);
			throw new Exception(msg);
		}
		if (!json.containsKey("host_name") || !(json.get("host_name") instanceof String)) {
			String msg = "Json(" +jsonStr+") is missing the information of host name.";
			LOG.ERROR(Remediate.class, msg);
			throw new Exception(msg);
		}
		if (!json.containsKey("drift_types") || !(json.get("drift_types") instanceof JSONArray) 
				|| (json.getJSONArray("drift_types")==null)) {
			String msg = "Json(" +jsonStr+") is missing the information of drift_types.";
			LOG.ERROR(Remediate.class, msg);
			throw new Exception(msg);
		}
		return json;
	}
	
	*//**
	 * check the input drift json to see whether each type of drifts' amount is over the threshold
	 * @param json
	 * @return
	 * @throws Exception 
	 *//*
	private Map<C3Drift, Boolean> checkThreshold(JSONObject json) throws Exception {
		JSONArray array = json.getJSONArray("drift_types");
		String fqdn = json.getString("host_name");
		String time = json.getString("time");
		String inputOnlyDate = getDateOnly(time);
		MessagingIndex mindex = (MessagingIndex) 
				IndexManager.getInstance().getIndex(IndexManager.getInstance().getMaster(), 
				IndexManager.MESSAGING_INDEX);
		EntityResult jobResult = new EntityResult();
		Map<C3Drift, Boolean> types = this.setCheck(fqdn, array, true);
		if (mindex == null) {
			LOG.WARN(Remediate.class, "message index in null!");
			return types;
		}
		List<Entity> allMessList = mindex.getList();
		jobResult = mindex.find(fqdn, 0, allMessList.size());
		if (jobResult==null) {
			return types;
		}
		List<Entity> entities = jobResult.getResult(); // all the entities in the msg q
		if (entities==null || entities.isEmpty()) {
			return types;
		}
		DateFormat dateFormat = new SimpleDateFormat("yyyy-MM-dd");
		for (int i = 0; i < entities.size(); i++) {
			Entity entity = entities.get(i);
			String msg = entity.get("message");
			String date = entity.get("date");
			String onlyDate = getDateOnly(date); // date for the each entity in the q
			if (StringUtils.isBlank(onlyDate)) {
				continue;
			}
			if (dateFormat.parse(onlyDate).before(dateFormat.parse(inputOnlyDate))) {
				continue;
			}
			for (int j = 0; j < array.size(); j++) { // loop the drift type from the input
				JSONObject driftCatJson = array.getJSONObject(j);
				String driftType = driftCatJson.getString("drift_category");
				if (msg.contains(driftType)) { // if the hv has been remediate with same drift type, it will be skipped this time.
					C3Drift type = null;
					try {
						type = C3Drift.valueOf(driftType);
					} catch (Exception e) {
						LOG.ERROR(DriftRemediationClient.class, "transform failed from String: " + driftType);
					}
					if (type == null) {
						type = C3Drift.transform(driftType);
						if (type==null) {
							continue;
						}
					}
					types.put(type, false);
					LOG.INFO(Remediate.class, "The hypervisor:" + fqdn + " has been remediate "
							+ "with same drift type: " + driftType + " so it will be skipped this time.");
				} else {
					C3Drift type = null;
					try {
						type = C3Drift.valueOf(driftType);
					} catch (Exception e) {
						LOG.ERROR(DriftRemediationClient.class, "transform failed from String: " + driftType);
					}
					if (type == null) {
						type = C3Drift.transform(driftType);
						if (type==null) {
							continue;
						}
					}
					types.put(type, true);
				}
			}
		}
		return types;
	}
	
	private Map<C3Drift, Boolean> setCheck(final String fqdn, final JSONArray array, 
			boolean isRemediated) {
		Map<C3Drift, Boolean> isRemediationMap = new HashMap<C3Drift, Boolean>(16);
		for (int i=0; i<array.size(); i++) {
			JSONObject driftCatJson = array.getJSONObject(i);
			String driftType = driftCatJson.getString("drift_category");
			C3Drift type = null;
			try {
				type = C3Drift.valueOf(driftType);
			} catch (Exception e) {
				LOG.ERROR(DriftRemediationClient.class, "transform failed from String: " + driftType);
			}
			if (type == null) {
				type = C3Drift.transform(driftType);
				if (type==null) {
					continue;
				}
			}
			isRemediationMap.put(type, true);
		}
		return isRemediationMap;
	}
	
	public static String getDateOnly(String dateWithTime) {
		try {
			Date d = new SimpleDateFormat("yyyy-MM-dd").parse(dateWithTime);
			SimpleDateFormat format1 = new SimpleDateFormat("yyyy-MM-dd");
			return format1.format(d);
		} catch (Exception e) {
			return null;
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
