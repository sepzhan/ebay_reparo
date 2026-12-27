package com.ebay.cloud.reparo.peers;

import com.ebay.cloud.reparo.util.LOG;
import com.hazelcast.core.HazelcastInstance;
import com.hazelcast.topic.ITopic;

public class PeersMessageManager {
	private boolean initialized = false;

	private PeersMessageManager() {
		try {
			initialize();
		} catch (Exception e) {
			LOG.ERROR(this, e, "Initalize Peers Message Manager failue.");
		}
	}

	private static class Instance {
		private static final PeersMessageManager INSTANCE = new PeersMessageManager();
	}

	public static PeersMessageManager instance() {
		return Instance.INSTANCE;
	}

	public synchronized boolean initialize() throws Exception {
		if (!initialized) {
			try {

				initialized = true;
			} catch (Exception e) {
				throw e;
			}
		}
		return initialized;
	}

	private HazelcastInstance getHazelcastInstance() {
		return PeersManager.getInstance().getCurrentClusterInstance();
	}

	public <T> void sendMessage(T message, String topicName) {
		ITopic<T> topic = getHazelcastInstance().getTopic(topicName);
		topic.publish(message);
	}
}
