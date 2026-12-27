package com.ebay.cloud.reparo.messaging.kafka;

import java.io.UnsupportedEncodingException;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.ExecutionException;

import org.I0Itec.zkclient.ZkClient;
import org.I0Itec.zkclient.serialize.ZkSerializer;
import org.apache.kafka.clients.admin.CreatePartitionsResult;
import org.apache.kafka.clients.admin.DescribeTopicsResult;
import org.apache.kafka.clients.admin.KafkaAdminClient;
import org.apache.kafka.clients.admin.NewPartitions;
import org.apache.kafka.clients.admin.TopicDescription;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.common.KafkaFuture;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.util.LOG;

import kafka.admin.AdminUtils;
import kafka.api.TopicMetadata;

public class kafkaAdminUtils {

	public static Integer retrieveTopicPartitionCount(ZkClient zkClient, String topic) throws Exception {
		Integer topicPatitionCount = 0;

		try {
			TopicMetadata metaData = AdminUtils.fetchTopicMetadataFromZk(topic, zkClient);
			topicPatitionCount = metaData.partitionsMetadata().size();
		} catch (Exception e) {
			throw e;
		}

		return topicPatitionCount;
	}

	public static Integer retrieveTopicPartitionCount(String zookeeper, String topic) throws Exception {
		ZkClient zkClient = null;
		Integer topicPatitionCount = 0;

		try {
			zkClient = getZkClient(zookeeper);
			topicPatitionCount = retrieveTopicPartitionCount(zkClient, topic);

		} catch (Exception e) {
			throw e;
		} finally {
			if (zkClient != null) {
				zkClient.close();
			}
		}

		return topicPatitionCount;
	}
	
	
	public static Integer retrieveTopicPartitionCount(String topic) throws Exception{
		Properties props = new Properties();
		String bootServers = PaasContext.getProperty("kafka.rheos.boot.servers", "rheos-kafka-proxy-1.phx02.dev.ebayc3.com:9092,rheos-kafka-proxy-2.phx02.dev.ebayc3.com:9092,"
        		+ "rheos-kafka-proxy-3.phx02.dev.ebayc3.com:9092,rheos-kafka-proxy-1.lvs02.dev.ebayc3.com:9092,rheos-kafka-proxy-2.lvs02.dev.ebayc3.com:9092,"
        		+ "rheos-kafka-proxy-3.lvs02.dev.ebayc3.com:9092");
		String groupName = PaasContext.getProperty("kafka.rheos.group", "C3Remedy");
		String clientId = PaasContext.getProperty("kafka.rheos.client.id", "3de9a480-d7a1-4e9f-974f-8d8290840860");
		props.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG,bootServers);
		props.put(ConsumerConfig.GROUP_ID_CONFIG, groupName);
		props.put(ConsumerConfig.CLIENT_ID_CONFIG, clientId);
		KafkaAdminClient adminClient = (KafkaAdminClient) KafkaAdminClient.create(props);
		int partitionCount = 0 ;
		if(null != adminClient){
			DescribeTopicsResult topicDescResult = adminClient.describeTopics(Arrays.asList(topic));
			if(null != topicDescResult){
				Map<String, KafkaFuture<TopicDescription>> allResult = topicDescResult.values();
				if(allResult.containsKey(topic)){
					KafkaFuture<TopicDescription> topicFuture = allResult.get(topic);
					try {
						partitionCount = topicFuture.get().partitions().size();
					} catch (InterruptedException | ExecutionException e) {
						LOG.ERROR(kafkaAdminUtils.class, e,e.getMessage());
						throw new Exception(e.getMessage()+" failure to retrieve partition for topic "+topic);
					}
				}
			}
			try {
				adminClient.close();
			} catch (Exception ignore) {}
		}
		
		return partitionCount;
	}
	
	
	public static void setTopicPartitionCount(String topic,Integer patitionCount) throws InterruptedException, ExecutionException{
		
		Properties props = new Properties();
		String bootServers = PaasContext.getProperty("kafka.rheos.boot.servers", "rheos-kafka-proxy-1.phx02.dev.ebayc3.com:9092,rheos-kafka-proxy-2.phx02.dev.ebayc3.com:9092,"
        		+ "rheos-kafka-proxy-3.phx02.dev.ebayc3.com:9092,rheos-kafka-proxy-1.lvs02.dev.ebayc3.com:9092,rheos-kafka-proxy-2.lvs02.dev.ebayc3.com:9092,"
        		+ "rheos-kafka-proxy-3.lvs02.dev.ebayc3.com:9092");
		String groupName = PaasContext.getProperty("kafka.rheos.group", "C3Remedy");
		String clientId = PaasContext.getProperty("kafka.rheos.client.id", "3de9a480-d7a1-4e9f-974f-8d8290840860");
		props.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG,bootServers);
		props.put(ConsumerConfig.GROUP_ID_CONFIG, groupName);
		props.put(ConsumerConfig.CLIENT_ID_CONFIG, clientId);
		KafkaAdminClient adminClient = (KafkaAdminClient) KafkaAdminClient.create(props);
		Map<String, NewPartitions> partitions = new HashMap<>();
		partitions.put(topic, NewPartitions.increaseTo(patitionCount + 1));
		CreatePartitionsResult partitionResult = adminClient.createPartitions(partitions);
		Map<String, KafkaFuture<Void>> partitionResultFutureMap =  partitionResult.values();
		if(partitionResultFutureMap.containsKey(topic)){
			partitionResultFutureMap.get(topic).get();
		}
		
	}

	public static int setTopicPartitionCount(String zookeeper, String topic, Integer patitionCount) throws Exception {
		ZkClient zkClient = null;
		Integer topicPatitionCount = 0;

		try {
			zkClient = getZkClient(zookeeper);
			AdminUtils.addPartitions(zkClient, topic, patitionCount, "");

		} catch (Exception e) {
			throw e;
		} finally {
			if (zkClient != null) {
				zkClient.close();
			}
		}

		return topicPatitionCount;
	}

	public static ZkClient getZkClient(String zookeeper) throws Exception {
		int sessionTimeoutMs = 10000;
		int connectionTimeoutMs = sessionTimeoutMs;
		ZkClient zkClient = null;

		try {
			zkClient = new ZkClient(zookeeper, sessionTimeoutMs, connectionTimeoutMs, new ZKStringSerializer());
		} catch (Exception e) {
			throw e;
		}
		return zkClient;
	}

	public static class ZKStringSerializer implements ZkSerializer {
		public byte[] serialize(java.lang.Object o) throws org.I0Itec.zkclient.exception.ZkMarshallingError {
			try {
				return ((String) o).getBytes("UTF-8");
			} catch (UnsupportedEncodingException ex) {
				return null;
			}
		}

		public java.lang.Object deserialize(byte[] bytes) throws org.I0Itec.zkclient.exception.ZkMarshallingError {
			if (bytes == null)
				return null;
			try {
				return new String(bytes, "UTF-8");
			} catch (UnsupportedEncodingException ex) {
				return null;
			}
		}
	}
}
