package com.ebay.cloud.reparo.cache;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.peers.IInstanceConfigurationHook;
import com.hazelcast.config.Config;
import com.hazelcast.config.EvictionConfig;
import com.hazelcast.config.EvictionPolicy;
import com.hazelcast.config.MapConfig;
import com.hazelcast.config.MaxSizePolicy;
import com.hazelcast.config.NearCacheConfig;

public class CacheConfigurator implements IInstanceConfigurationHook{
    @Override
    public void configureClusterInstance(Config config) {
        for (String cache : CacheManager.CACHES) {
            MapConfig mapCfg = new MapConfig(); 
            mapCfg.setName(cache); 
            mapCfg.setBackupCount(2); 
            //mapCfg.getMaxSizeConfig().setSize(Integer.MAX_VALUE);
            mapCfg.setEvictionConfig(new EvictionConfig().setSize(Integer.MAX_VALUE).setMaxSizePolicy(MaxSizePolicy.PER_NODE));



            mapCfg.setTimeToLiveSeconds(0); 
            NearCacheConfig nearCacheConfig = new NearCacheConfig();
            //nearCacheConfig.setMaxSize(Integer.MAX_VALUE);
            nearCacheConfig.setEvictionConfig(new EvictionConfig().setSize(Integer.MAX_VALUE));
            nearCacheConfig.setMaxIdleSeconds(60);
            nearCacheConfig.setTimeToLiveSeconds(120);
            nearCacheConfig.setInvalidateOnChange(true);
            mapCfg.setNearCacheConfig(nearCacheConfig);
            config.addMapConfig(mapCfg); 
        }

		for (String cache : CacheManager.JOBCACHES) {
			MapConfig mapCfg = new MapConfig();
			mapCfg.setName(cache);
			mapCfg.setAsyncBackupCount(2);
			mapCfg.setReadBackupData(true);
			//mapCfg.getMaxSizeConfig().setMaxSizePolicy(MaxSizePolicy.PER_NODE)
			//		.setSize(PaasContext.getIntProperty("cache.map.jobdata.items.pernode.max.count", 10000));
			mapCfg.setEvictionConfig(new EvictionConfig()
                    .setSize(PaasContext.getIntProperty("cache.map.jobdata.items.pernode.max.count", 10000))
                    .setMaxSizePolicy(MaxSizePolicy.PER_NODE));
			mapCfg.setTimeToLiveSeconds(PaasContext.getIntProperty("job.prune.maxDays", 35) * 24 * 3600);
			mapCfg.setMaxIdleSeconds(48 * 3600);

			NearCacheConfig nearCacheConfig = new NearCacheConfig();
			//nearCacheConfig.setMaxSize(PaasContext.getIntProperty("cache.map.jobdata.items.max.count", 10000));
			nearCacheConfig.setEvictionConfig(new EvictionConfig()
                    .setSize(PaasContext.getIntProperty("cache.map.jobdata.items.max.count", 10000)));
			nearCacheConfig.setMaxIdleSeconds(60);
			nearCacheConfig.setTimeToLiveSeconds(120);
			nearCacheConfig.setInvalidateOnChange(true);
			mapCfg.setNearCacheConfig(nearCacheConfig);
			config.addMapConfig(mapCfg);
		}

        // Setup ALERT queues (TTL 30 minutes by default)
        for (String alert : CacheManager.ALERTS) {
            MapConfig mapCfg = new MapConfig(); 
            mapCfg.setName(alert); 
            mapCfg.setBackupCount(2); 
            //mapCfg.getMaxSizeConfig().setSize(9000);
            mapCfg.setEvictionConfig(new EvictionConfig().setSize(9000).setMaxSizePolicy(MaxSizePolicy.PER_NODE));



            mapCfg.setTimeToLiveSeconds(1800); 
            NearCacheConfig nearCacheConfig = new NearCacheConfig();
            //nearCacheConfig.setMaxSize(Integer.MAX_VALUE);
            nearCacheConfig.setEvictionConfig(new EvictionConfig().setSize(Integer.MAX_VALUE));
            nearCacheConfig.setMaxIdleSeconds(60);
            nearCacheConfig.setTimeToLiveSeconds(120);
            nearCacheConfig.setInvalidateOnChange(true);
            mapCfg.setNearCacheConfig(nearCacheConfig);
            config.addMapConfig(mapCfg); 
        }
        
        for (String cache : CacheManager.WORKFLOWPENDINGCACHE) {
			MapConfig mapCfg = new MapConfig();
			mapCfg.setName(cache);
			mapCfg.setBackupCount(2);
			//mapCfg.getMaxSizeConfig().setMaxSizePolicy(MaxSizePolicy.PER_NODE)
			//		.setSize(PaasContext.getIntProperty("cache.pending.workflow.items.max.count", 10000));
			mapCfg.setEvictionConfig(new EvictionConfig()
                    .setSize(PaasContext.getIntProperty("cache.pending.workflow.items.max.count", 10000))
                    .setMaxSizePolicy(MaxSizePolicy.PER_NODE));
			mapCfg.setTimeToLiveSeconds(PaasContext.getIntProperty("job.pendingTraceTicket.maxDays", 35) * 24 * 3600);
			NearCacheConfig nearCacheConfig = new NearCacheConfig();
			//nearCacheConfig.setMaxSize(PaasContext.getIntProperty("cache.pending.workflow.items.max.count", 10000));
			nearCacheConfig.setEvictionConfig(new EvictionConfig().setSize(PaasContext.getIntProperty("cache.pending.workflow.items.max.count", 10000)));
			nearCacheConfig.setMaxIdleSeconds(60);
			nearCacheConfig.setTimeToLiveSeconds(120);
			nearCacheConfig.setInvalidateOnChange(true);
			mapCfg.setNearCacheConfig(nearCacheConfig);
			config.addMapConfig(mapCfg);
		}
        for (String cache : CacheManager.NODELOM) {
			MapConfig mapCfg = new MapConfig();
			mapCfg.setName(cache);
			mapCfg.setBackupCount(2);
			//mapCfg.getMaxSizeConfig().setMaxSizePolicy(MaxSizePolicy.PER_NODE)
			//		.setSize(PaasContext.getIntProperty("cache.nodelom.items.max.count", 300000));
			mapCfg.setEvictionConfig(new EvictionConfig()
                    .setSize(PaasContext.getIntProperty("cache.nodelom.items.max.count", 300000))
                    .setMaxSizePolicy(MaxSizePolicy.PER_NODE));
			mapCfg.setTimeToLiveSeconds(PaasContext.getIntProperty("job.nodelom.maxDays", 4) * 24 * 3600);
			NearCacheConfig nearCacheConfig = new NearCacheConfig();
			//nearCacheConfig.setMaxSize(PaasContext.getIntProperty("cache.nodelom.items.max.count", 300000));
			nearCacheConfig.setEvictionConfig(new EvictionConfig().setSize(PaasContext.getIntProperty("cache.nodelom.items.max.count", 300000)));
			nearCacheConfig.setMaxIdleSeconds(60);
			nearCacheConfig.setTimeToLiveSeconds(120);
			nearCacheConfig.setInvalidateOnChange(true);
			mapCfg.setNearCacheConfig(nearCacheConfig);
			config.addMapConfig(mapCfg);
		}
        for (String cache : CacheManager.CIRCUITBREAKER) {
            MapConfig mapCfg = new MapConfig();
            mapCfg.setName(cache);
            mapCfg.setBackupCount(2);
            //mapCfg.getMaxSizeConfig().setMaxSizePolicy(MaxSizePolicy.PER_NODE)
            //       .setSize(3000);
            mapCfg.setEvictionConfig(new EvictionConfig()
                    .setSize(3000)
                    .setMaxSizePolicy(MaxSizePolicy.PER_NODE));
            mapCfg.setTimeToLiveSeconds(1800);
            NearCacheConfig nearCacheConfig = new NearCacheConfig();
            //nearCacheConfig.setMaxSize(3000);
            nearCacheConfig.setEvictionConfig(new EvictionConfig().setSize(3000));
            nearCacheConfig.setMaxIdleSeconds(60);
            nearCacheConfig.setTimeToLiveSeconds(120);
            nearCacheConfig.setInvalidateOnChange(true);
            mapCfg.setNearCacheConfig(nearCacheConfig);
            config.addMapConfig(mapCfg);
        }
    }

    @Override
    public String getHookName() {
        return "CacheManager";
    }
}
