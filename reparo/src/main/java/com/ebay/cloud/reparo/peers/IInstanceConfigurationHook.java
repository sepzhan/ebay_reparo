package com.ebay.cloud.reparo.peers;

import com.hazelcast.config.Config;

/***
 * Hook interface for components to add extra configuration for cluster instances
 * @author xiwhuang
 *
 */
public interface IInstanceConfigurationHook {
    void configureClusterInstance(Config config);

    String getHookName();
}
