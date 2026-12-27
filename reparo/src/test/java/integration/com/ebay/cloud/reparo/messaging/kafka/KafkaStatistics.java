package integration.com.ebay.cloud.reparo.messaging.kafka;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

public class KafkaStatistics {
	private static KafkaStatistics instance;
	private final ConcurrentMap<String, Long> topicMessageMap = new ConcurrentHashMap<>();
	
	public static KafkaStatistics getInstance() {
		if(instance == null) {
			synchronized(KafkaStatistics.class) {
				if(instance == null) {
					instance = new KafkaStatistics();
				}
			}
		}
		return instance;
	}
	
	public Long increaseMessageCount(String key) {
	    Long oldValue, newValue;
	    while (true) {
	        oldValue = topicMessageMap.get(key);
	        if (oldValue == null) {
	            // Add the key firstly, initial the value as 1
	            newValue = 1L;
	            if (topicMessageMap.putIfAbsent(key, newValue) == null) {
	                break;
	            }
	        } else {
	            newValue = oldValue + 1;
	            if (topicMessageMap.replace(key, oldValue, newValue)) {
	                break;
	            }
	        }
	    }
	    return newValue;
	}
	
	public Long getMessageCount(String key) {
		Long value = topicMessageMap.get(key);
        if (value == null) {
            return 0L;
        }
		return value;
	}
	
	public String describe() {
		return topicMessageMap.toString();
	}
}
