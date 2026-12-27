/**
 * 
 */
package com.ebay.cloud.reparo.jobs.vm.down;

import java.util.Properties;

import com.ebay.cloud.reparo.config.PaasContext;

/**
 * @author wennhe
 *
 */
public abstract class KafkaAbstractManager {

	public Properties connProps = null;

	public KafkaAbstractManager() {
		connProps = new Properties();
		connProps.put("zookeeper.connect", PaasContext.getProperty("kafka.zookeeper.vip",
				"10.64.200.174:2181,10.64.200.172:2181,10.64.200.175:2181"));
		connProps.put("group.id", PaasContext.getProperty("kafka.cappadd.group.id", "test_cap_add"));
		connProps.put("zookeeper.session.timeout.ms", "5000");
		connProps.put("zookeeper.sync.time.ms", "250");
		connProps.put("auto.commit.interval.ms", "1000");
		connProps.put("auto.offset.reset", "smallest");
	}

	public abstract void listenKafkaMessage(final Topic topic);

	public abstract void shutdown();

}
