package com.ebay.cloud.reparo.messaging.kafka;

import net.sf.json.JSONArray;
import net.sf.json.JSONObject;

import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;

import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.ConsumerRecords;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.consumer.RoundRobinAssignor;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.util.LOG;


public class KafkaRheosConsumerManager implements IKafkaConsumerManager {
	public static final boolean KAFKA_RHEOS_ENABLE = PaasContext.getBooleanProperty("kafka.rheos.enable", false);
	
	private final Properties props ;
	private final Map<String, KafkaConsumerProfile> consumerProfile;
	private KafkaConsumer<String, String> kafkaConsumer;
	private List<String> topics;
	private ExecutorService executor;
	private volatile  boolean start = false;
	
	
	public KafkaRheosConsumerManager(){
		props = new Properties();
		consumerProfile = new HashMap<>();
		initConsumer();
	}
	
	private void initConsumer(){
		try {
			LOG.INFO(this, "initial rheos kafka consumer");
			String groupName = PaasContext.getProperty("kafka.rheos.group", "C3Remedy");
			String clientId = PaasContext.getProperty("kafka.rheos.client.id", "3de9a480-d7a1-4e9f-974f-8d8290840860");
			String bootServers = PaasContext.getProperty("kafka.rheos.boot.servers", "rheos-kafka-proxy-1.phx02.dev.ebayc3.com:9092,rheos-kafka-proxy-2.phx02.dev.ebayc3.com:9092,"
	        		+ "rheos-kafka-proxy-3.phx02.dev.ebayc3.com:9092,rheos-kafka-proxy-1.lvs02.dev.ebayc3.com:9092,rheos-kafka-proxy-2.lvs02.dev.ebayc3.com:9092,"
	        		+ "rheos-kafka-proxy-3.lvs02.dev.ebayc3.com:9092");
			topics = new ArrayList<>();
			props.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG,bootServers);
			props.put(ConsumerConfig.GROUP_ID_CONFIG, groupName);
	        props.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, "org.apache.kafka.common.serialization.StringDeserializer");
	        props.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, "org.apache.kafka.common.serialization.StringDeserializer");
	        props.put(ConsumerConfig.CLIENT_ID_CONFIG, clientId);
	        props.put(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, true);
	        props.put(ConsumerConfig.RECEIVE_BUFFER_CONFIG, 64 * 1024);
	        props.put(ConsumerConfig.MAX_PARTITION_FETCH_BYTES_CONFIG, 64 * 1024);
	        props.put(ConsumerConfig.AUTO_COMMIT_INTERVAL_MS_CONFIG, 500);
	        props.put(ConsumerConfig.PARTITION_ASSIGNMENT_STRATEGY_CONFIG, RoundRobinAssignor.class.getName());
	        kafkaConsumer = new KafkaConsumer<>(props);
		} catch (Exception e) {
			LOG.ERROR(this,e,e.getMessage());
		}
		
	}

	@Override
	public Boolean submit(Class<? extends IKafkaConsumer> classType, String topic, int numThreads) {
		if(!start){
			topics.add(topic);
			KafkaConsumerProfile kafkaConsumerProfile = new KafkaConsumerProfile(classType, numThreads);
			consumerProfile.put(topic, kafkaConsumerProfile);
			return true;
		}
		LOG.INFO(this, "consumer already start, ignore coming consumer request");
		return false;
	}

	@Override
	public synchronized void start() {	
	  if(start){
		  LOG.INFO(this, "consumer already start");
		  return;
	  }
	  start = true;
      kafkaConsumer.subscribe(topics);
      int numOfThreads = 0;
      for(Map.Entry<String, KafkaConsumerProfile> profile : consumerProfile.entrySet()){
    	  numOfThreads += profile.getValue().getNumOfThreads();
      }
      executor = PaasContext.newFixedThreadPool(numOfThreads,1000);
      new Thread(new Runnable() {
			@Override
			public void run() {
				while(true){
					if(!start) break;
					ConsumerRecords<String, String> records =  kafkaConsumer.poll(10000);
			    	 if(null != records){
			    		 LOG.DEBUG(this, "start to consumer record...");
			    		 Iterator<ConsumerRecord<String, String>> recordIterator=  records.iterator();
			    		 while(recordIterator.hasNext()){
			    			 ConsumerRecord<String, String> record = recordIterator.next();
			    			 try {
			        			 final String topic = record.topic();
			        			 final String message = record.value();
			        			 final byte[] messgeBytes = message.getBytes();
			        			 KafkaConsumerProfile profile = consumerProfile.get(topic);
			        			 if(profile.isAlive()){
			        				 final IKafkaConsumer consumer = profile.getConsumer();
			        				 LOG.INFO(this, String.format("consumerred rheos message %s for topic %s", message,topic));
			            			 if(null != consumer){
			            				 profile.addFuture(executor.submit(new Runnable() {
			     							@Override
			     							public void run() {
			     								consumer.process(topic, messgeBytes);
			     							}
			     						}));
			            			 }
			        			 }
							} catch (Exception e) {
								LOG.ERROR(this, String.format("consumer data [%s] error %s", record.toString(), e.getMessage()));
							}
			    		 }
			    	 }
				}
				
			}
		}).start();
		
	}

	@Override
	public synchronized void shutdown() {
		if(!start)
			return;
		try {
			if(null != kafkaConsumer){
				kafkaConsumer.close();
			}
			if(null != executor){
				executor.shutdown();
			}
		} catch (Exception e) {
			LOG.ERROR(this, "shut down kafka consumer error ,"+e.getMessage());
		}finally {
			start = false;
			kafkaConsumer = null;
		}
		
	}

	@Override
	public synchronized Boolean pauseTopic(String topic) {
		if(!start){
			return false;
		}
		KafkaConsumerProfile profile = consumerProfile.get(topic);
		if(null != profile){
			return profile.pause();
		}
		return false;
	}

	@Override
	public synchronized Boolean resumeTopic(String topic) {
		if(!start){
			return false;
		}
		if(consumerProfile.containsKey(topic)){
			KafkaConsumerProfile profile = consumerProfile.get(topic);
			return profile.resume();
		}
		return false;
		
	}

	@Override
	public JSONObject getKafkaConsumerProfiles() {
		JSONObject profiles = new JSONObject();
		JSONArray jsonArray = new JSONArray();
		for (String topic : consumerProfile.keySet()) {
			JSONObject profile = new JSONObject();
			profile.put("topic", topic);
			profile.put("consumerThreadsCount", consumerProfile.get(topic).getNumOfThreads());
			profile.put("enabled", consumerProfile.get(topic).isAlive());
			jsonArray.add(profile);
		}
		profiles.put("count", jsonArray.size());
		profiles.put("results", jsonArray);
		return profiles;
	}
	
	@Override
	public Boolean isStarted() {
		return start;
	}
	
	public Map<String, KafkaConsumerProfile> getProfiles(){
		return consumerProfile;
	}
	
	private class KafkaConsumerProfile{
		private Class<? extends IKafkaConsumer> consumerClass;
		private int numOfThreads;
		private IKafkaConsumer consumer;
		private List<Future<?>> futures;
		private volatile boolean alive;
		public KafkaConsumerProfile(Class<? extends IKafkaConsumer> consumer,int threads){
			this.consumerClass = consumer;
			this.numOfThreads = threads;
			futures = new ArrayList<>();
			alive = true;
		}
		
		public int getNumOfThreads(){
			return numOfThreads;
		}
		public void addFuture(Future<?> future){
			futures.add(future);
		}
		public void setAlive(boolean status){
			this.alive = status;
			
		}
		public boolean resume(){
			clearFutures();
			if(null != getConsumer()){
				setAlive(true);
				return true;
			}
			return false;
		}
		public boolean isAlive(){
			return alive;
		}
		public boolean pause(){
			for(Future<?> future: futures){
				try {
					if(!future.isDone()){
						future.cancel(true);
					}
				} catch (Exception ignore) {
					return false;
				}
				
			}
			setAlive(false);
			return true;
			
		}
		
		public void clearFutures() {
			futures.clear();
		}
		
		public IKafkaConsumer getConsumer(){
			if(null != consumer){
				return consumer;
			}
			try {
				Constructor<? extends IKafkaConsumer> constructor = consumerClass.getConstructor();
				consumer = (IKafkaConsumer) constructor.newInstance();
				return consumer;
			} catch (NoSuchMethodException | SecurityException | InstantiationException | IllegalAccessException | IllegalArgumentException | InvocationTargetException e) {
				LOG.ERROR(this, "consumer initilization error ,"+e.getMessage());
			}
			consumer = null;
			return consumer;
		}
	}

}
