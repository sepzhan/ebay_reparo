package com.ebay.cloud.reparo.cache;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.io.ObjectStreamClass;
import java.net.InetSocketAddress;
import java.net.SocketAddress;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.Lock;

import org.apache.commons.lang3.StringUtils;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.peers.PeersManager;
import com.ebay.cloud.reparo.timer.RollingCounter;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.kernel.initialization.BaseInitializable;
import com.ebay.kernel.initialization.Initializable;
import com.ebay.kernel.initialization.InitializationContext;
import com.hazelcast.core.HazelcastInstance;
import com.hazelcast.core.HazelcastInstanceNotActiveException;
import com.hazelcast.map.IMap;
import com.hazelcast.cluster.Member;
import com.hazelcast.core.OperationTimeoutException;
import com.hazelcast.spi.exception.RetryableHazelcastException;

import net.spy.memcached.AddrUtil;
import net.spy.memcached.CASResponse;
import net.spy.memcached.CASValue;
import net.spy.memcached.ConnectionFactoryBuilder;
import net.spy.memcached.ConnectionFactoryBuilder.Locator;
import net.spy.memcached.ConnectionFactoryBuilder.Protocol;
import net.spy.memcached.FailureMode;
import net.spy.memcached.MemcachedClient;
import net.spy.memcached.transcoders.SerializingTranscoder;

public class CacheManager{
    public enum CacheLookupStatus {
        HIT,
        MISS,
        PAUSED,
        TIMEOUT,
        ERROR
    }

    public static class CacheLookupResult {
        private final CacheLookupStatus status;
        private final Object value;

        public CacheLookupResult(CacheLookupStatus status, Object value) {
            this.status = status;
            this.value = value;
        }

        public CacheLookupStatus getStatus() {
            return status;
        }

        public Object getValue() {
            return value;
        }
    }

    private static Initializable s_initializable = null;
    private static CacheManager s_instance = null;

    private Process m_process = null;
    private String m_memcachepath = null;
    private MemcachedClient m_memcache = null;
    private List<InetSocketAddress> m_caches = null;
    private SerializingTranscoder m_serialTranscoder = null;
    private boolean m_pause = true;
    private static ConcurrentHashMap<String, String> m_wsmapps = new ConcurrentHashMap<String, String>();
    private static ConcurrentHashMap<String, String> m_wsmentries = new ConcurrentHashMap<String, String>();

    private static final boolean MEMCACHE_CONSISTENTHASHING = PaasContext.getBooleanProperty("memcache.consistentHashing", true);
    private static final int MEMCACHE_TIMEOUT = PaasContext.getIntProperty("memcache.timeout", 3600);
    public static final int AUTH_TIMEOUT = PaasContext.getIntProperty("memcache.auth.timeout", 3600);
    public static final int INSTANCE_TIMEOUT = PaasContext.getIntProperty("memcache.instance.timeout", 7200);
    public static final int LABEL_TIMEOUT = PaasContext.getIntProperty("memcache.label.timeout", 4*3600);
    public static final int JOBLOCK_TIMEOUT = PaasContext.getIntProperty("memcache.joblock.timeout", 60);
    public static final int ADVISORYLOCK_TIMEOUT = PaasContext.getIntProperty("memcache.advisorylock.timeout", 1800);
    public static final int ADVISORYLOCK_HEALTHYASSET_TIMEOUT = PaasContext.getIntProperty("memcache.advisorylock.healthyasset.timeout", 7200);
    public static final int ADVISORYLOCK_MIGRATE_TIMEOUT = PaasContext.getIntProperty("memcache.advisorylock.migrate.timeout", 24*7*3600);
    public static final int ADVISORYLOCK_OFFBOARDC3HYPERVISOR_TIMEOUT = PaasContext.getIntProperty("memcache.advisorylock.migrate.timeout", 7200);
    public static final int ADVISORYLOCK_NUKE_TIMEOUT = PaasContext.getIntProperty("memcache.advisorylock.nuke.timeout", 24*3600);
    public static final int ADVISORYLOCK_FIXC3HYPERVISOR_TIMEOUT = PaasContext.getIntProperty("memcache.advisorylock.migrate.timeout", 7200);
    public static final int ADVISORYLOCK_PXE_TIMEOUT = PaasContext.getIntProperty("memcache.advisorypxe.timeout", 3600);
    
    // Reports run at most every hour
    public static final int REPORT_TIMEOUT = PaasContext.getIntProperty("memcache.report.timeout", 3600);
    
    //WSM timeout
    public static final int WSM_EXPIREAFTER = PaasContext.getIntProperty("wsm.expireAfter", 1200);

    public final static String CACHE_OPSVIEW_METADATA = "OpsviewMetadata";
    public final static String CACHE_OPSVIEW_MODEL = "OpsviewModel";
    public final static String CACHE_OPSVIEW_STATUS = "OpsviewStatus";
    
    public final static String CACHE_WORKFLOW_INTERACTION = "WorkflowInteraction";
    public final static String CACHE_JB_DATA = "QuartzJobDataV2";
    
    public final static String CACHE_WSM_ALERTS = "WSMAlerts";
    public final static String CACHE_PENDING_WORKFLOW = "WorkflowPending";
    public final static String CACHE_NODELOM_HEALTH = "NodeLomHeath";
    public final static String CACHE_HEATMAP_METRICS = "HeatMapMetrics_Alert"; // for sensor
    public final static String CACHE_HEATMAP_LOM_METRICS = "HeatMapMetrics_LOM_Metric";
    public final static String CACHE_HEATMAP_DISK_METRICS = "HeatMapMetrics_DISK_Metric";
    public final static String CACHE_CIRCUIT_BREAKER_REIMAGE = "CircuitBreakerReimage";

    public static final String[] CACHES = {
        CACHE_OPSVIEW_METADATA, CACHE_OPSVIEW_MODEL, CACHE_OPSVIEW_STATUS, CACHE_WORKFLOW_INTERACTION};
    

    public static final String[] JOBCACHES = {CACHE_JB_DATA };

    public static final String[] WORKFLOWPENDINGCACHE = {CACHE_PENDING_WORKFLOW};
    
    public static final String[] NODELOM = {CACHE_NODELOM_HEALTH,CACHE_HEATMAP_METRICS,CACHE_HEATMAP_LOM_METRICS,CACHE_HEATMAP_DISK_METRICS};

    public static final String[] CIRCUITBREAKER = {CACHE_CIRCUIT_BREAKER_REIMAGE};

    public static final String[] ALERTS = {
        CACHE_WSM_ALERTS };

    private static final class Counters {
        public static final RollingCounter
            Hit = RollingCounter.getCounter("Cache.HIT", "Cache HIT", false),
            Miss = RollingCounter.getCounter("Cache.MISS", "Cache MISS", false),
            Set = RollingCounter.getCounter("Cache.SET", "Cache Set", false),
            Delete = RollingCounter.getCounter("Cache.DELETE", "Cache Delete", false),
            Error = RollingCounter.getCounter("Cache.ERROR", "Cache Error", false),
            Timeout = RollingCounter.getCounter("Cache.TIMEOUT", "Cache Timeout", false);
    }

    public static CacheManager getInstance() {
        if (s_instance == null) {
            getInitializable();
        }
        if (s_instance == null) {
            LOG.FATAL(CacheManager.class, Thread.currentThread().getStackTrace(),
                "Cache not initialized!");
        }
        return s_instance;
    }

    // Used with unit tests only!
    public static void setInstance(CacheManager cacheManager) {
        s_instance = cacheManager;
    }

    public static synchronized Initializable getInitializable() {
        if (s_initializable == null) {
            BaseInitializable initializable = new BaseInitializable() {
                protected void initialize(final InitializationContext context) {
                    try {
                        s_instance = new CacheManager();
                    } catch (Exception e) {
                        LOG.ERROR(CacheManager.class, e,
                            "Failure initializing cache manager.");
                        throw new RuntimeException("Can't init cache manager", e);
                    }
                }
                protected void shutdown(final InitializationContext context) {
                    s_initializable = null;
                    if (s_instance != null) {
                        s_instance.shutdown();
                    }
                }
            };
            s_initializable = initializable;
            return s_initializable;
        }
        return s_initializable;
    }

    /**
     * Construct a Cache Manager.
     */
    public CacheManager() throws Exception {
        if (PaasContext.getBooleanProperty("cache.enable", true)) {
            if (PaasContext.getBooleanProperty("memcache.enable", true)) {
                try {
                    startMemcached();
                    LOG.INFO(this, "Memcache manager initialized");
                } catch (Exception e) {
                    LOG.ERROR(this, e, "Failure initializing memcache server.");
                }
                //for memcached we added all peers
                List<String> peers = PeersManager.getInstance().getDeployedPeers();
                this.initialize(peers);
            } else if (PaasContext.getBooleanProperty("hazelcast.enable", true)) {
                String fqdn = PaasContext.getFQDN();
                this.initialize(Arrays.asList(fqdn));
                LOG.INFO(this, "Cache Manager initialized. Initialized with local hazelcast instance:" + fqdn);
            } else {
                LOG.ERROR(this, "Cache manager not configured for memcache or hazelcast!");
            }
        } else {
            LOG.INFO(this, "Cache manager not enabled");
        }
    }

    // Called after Peers initialize
    public void initialize(List<String> nodes) {
        if (PaasContext.getBooleanProperty("cache.enable", true) &&
            (nodes != null && nodes.size() > 0)) {

            if (PaasContext.getBooleanProperty("memcache.enable", true) ||
                PaasContext.getBooleanProperty("hazelcast.memcache.enable", false)) {
                memcacheInitialize(nodes);
            }
        }
    }

    private void memcacheInitialize(List<String> nodes) {
        String port = PaasContext.getProperty("memcache.port");
        int maxnodes = PaasContext.getIntProperty("memcache.maxnodes", 3);
        // Memcache uses only 3 nodes, Hazelcast uses all
        if (PaasContext.getBooleanProperty("hazelcast.enable", false)) {
            port = PaasContext.getProperty("hazelcast.port");
            maxnodes = nodes.size();
        }
        try {
            StringBuilder peers = new StringBuilder();
            for (String node : (nodes.size() > maxnodes) ? nodes.subList(0, maxnodes) : nodes) {
                if (peers.length() > 0) {
                    peers.append(' ');
                }
                peers.append(node).append(':').append(port);
            }

            Properties props = System.getProperties();
            props.put("net.spy.log.LoggerImpl", "net.spy.memcached.compat.log.Log4JLogger");
            System.setProperties(props);

            ConnectionFactoryBuilder cfb = new ConnectionFactoryBuilder();
            cfb.setFailureMode(FailureMode.Redistribute);
            cfb.setDaemon(true);
            cfb.setOpTimeout(PaasContext.getLongProperty("memcache.timeout", 2000));
            cfb.setTimeoutExceptionThreshold(PaasContext.getIntProperty("memcache.timeout.threshold", 10));
            cfb.setProtocol(Protocol.TEXT);
            if (MEMCACHE_CONSISTENTHASHING) {
                cfb.setLocatorType(Locator.CONSISTENT);
            }
            cfb.setOpTimeout(MEMCACHE_TIMEOUT);
            m_caches = AddrUtil.getAddresses(peers.toString());
            m_memcache = new MemcachedClient(cfb.build(), m_caches);
            LOG.INFO(this, "Memcache servers: " + peers.toString());
            m_pause = false;

            m_serialTranscoder = new SerializingTranscoder() {
            @Override
            protected Object deserialize(byte[] data) {
                try {
                    return new ObjectInputStream(new ByteArrayInputStream(data)) {

                      @Override
                      protected Class<?> resolveClass(ObjectStreamClass desc)
                              throws IOException, ClassNotFoundException {
                          return Class.forName(desc.getName(), false, this.getClass().getClassLoader());
                      }
                    }.readObject();
                } catch (Exception e) {
                    LOG.ERROR(this, e, "Could not deserialize memcache object");
                }
                return null;
            }
  
            @Override
            protected byte[] serialize(Object object) {
              try {
                  ByteArrayOutputStream bos = new ByteArrayOutputStream();
                  new ObjectOutputStream(bos).writeObject(object);
                  return bos.toByteArray();
              } catch (IOException e) {
                  LOG.ERROR(this, e, "Could not serialize memcache object");
              }
              return null;
            }
            };
        } catch (Exception e) {
            m_memcache = null;
            LOG.ERROR(this, e, "Failure initializing memcache peers. " + e.getMessage());
        }
    }

    private void startMemcached() throws Exception {
        // Server configured to run on this host?
        LOG.INFO(this, "Starting MemCache server: " + PaasContext.getHostname());
        try {
            String[] command = { "bash", "-c", "./startup" };
            ProcessBuilder pb = new ProcessBuilder(command);
            Map<String, String> env = pb.environment();
            m_memcachepath = PaasContext.getHome();
            String exepath = null;
            if ("Mac OS X".equalsIgnoreCase(System.getProperty("os.name"))) { 
                exepath = PaasContext.getProperty("memcache.macosx.path");
                env.put("DYLD_LIBRARY_PATH", ".");
            } else {
                exepath = PaasContext.getProperty("memcache.ubuntu.path");
                env.put("LD_LIBRARY_PATH", ".");
            }
            File f = new File(m_memcachepath + exepath);
            if (!f.exists()) {
                // For dev environments, check only level up for executables
                f = new File(m_memcachepath + "/.." + exepath);
                if (!f.exists()) {
                    m_memcachepath += exepath;
                    LOG.ERROR(this, "Memcache directory does not exist: " + f.getPath());
                } else {
                    m_memcachepath += "/.." + exepath;
                }
            } else {
                m_memcachepath += exepath;
            }
            pb.directory(new File(m_memcachepath));
            m_process = pb.start();
            LOG.INFO(this, "Memcache enabled and service started: " + m_process);
        } catch (Exception e) {
            LOG.ERROR(this, "Failure starting memcache server (already running?): " + 
                e.getMessage());
        }
    }


    public void shutdown() {
        try {
            if (m_memcache != null) {
                m_memcache.shutdown();
            }
            // For production, we want to leave memcache running to keep reports etc.
            // on software deploy. 
            if (!PaasContext.getBooleanProperty("memcache.leaverunning", true) && 
                (m_process != null)) {
                m_process.destroy();

                String[] command = { "bash", "-c", "./shutdown" };
                ProcessBuilder pb = new ProcessBuilder(command);
                Map<String, String> env = pb.environment();
                pb.directory(new File(m_memcachepath));
                pb.start();
            }
        } catch (Exception e) {
            //ignore
        }
        m_process = null;
        m_memcache = null;


    }

    public boolean isRunning() {
        return (PaasContext.getBooleanProperty("cache.enable", true) && 
            (m_memcache != null));
    }
    public synchronized boolean isPaused() {
        return !isRunning() || m_pause;
    }
    public synchronized void setPaused(boolean pause, String user) {
        LOG.INFO(this, "CacheManager " + (pause ? "Paused" : "Unpaused") + 
            " by " + user);
        m_pause = pause;
    }

    public boolean isLeader() {

        // Leader is only available in hazelcast
        if (PeersManager.getInstance().getCurrentClusterInstance() == null) {
            return false;
        }

        try {
            // The first member in the set is the oldest member, this is the 
            // one that we will point out as leader
            Member oldestMember = PeersManager.getInstance().getCurrentClusterInstance().getCluster().getMembers().iterator().next();
            return oldestMember.localMember();
        } catch (Exception e) {
            LOG.WARN(this, e, "Failure determining leader from hazelcast.");
        }
        return false;
    }

    public List<InetSocketAddress> getCaches() {
        return m_caches;
    }

    private void hardReset(String mapname) {
        try {
            IMap map = getMap(mapname);
            if (map != null) {
                map.clear();
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Failure clearing cache map: " + mapname);
        }
    }

    public void hardReset() {
        for (String cache : CACHES) {
            hardReset(cache);
        }
        for (String alert : ALERTS) {
            hardReset(alert);
        }
    }

    @SuppressWarnings("unchecked")
    public Object get(final String key) {
        if (isPaused()) {
            return null;
        }
        try {
            Object o = m_memcache.get(key, m_serialTranscoder);
            if (o == null) {
                Counters.Miss.increment();
            } else {
                Counters.Hit.increment();
            }
            return o;
        } catch (net.spy.memcached.OperationTimeoutException toe) {
            Counters.Timeout.increment();
            LOG.DEBUG(this, "Timeout getting from memcached server: " + key);
            return null;
        } catch (Exception e) {
            Counters.Error.increment();
            LOG.DEBUG(this, "Get from memcached server fail: " + key + " : " + e.getMessage());
            return null;
        }
    }

    public CacheLookupResult getWithStatus(final String key) {
        if (isPaused()) {
            return new CacheLookupResult(CacheLookupStatus.PAUSED, null);
        }
        try {
            Object o = m_memcache.get(key, m_serialTranscoder);
            if (o == null) {
                Counters.Miss.increment();
                return new CacheLookupResult(CacheLookupStatus.MISS, null);
            } else {
                Counters.Hit.increment();
                return new CacheLookupResult(CacheLookupStatus.HIT, o);
            }
        } catch (net.spy.memcached.OperationTimeoutException toe) {
            Counters.Timeout.increment();
            LOG.DEBUG(this, "Timeout getting from memcached server: " + key);
            return new CacheLookupResult(CacheLookupStatus.TIMEOUT, null);
        } catch (Exception e) {
            Counters.Error.increment();
            LOG.DEBUG(this, "Get from memcached server fail: " + key + " : " + e.getMessage());
            return new CacheLookupResult(CacheLookupStatus.ERROR, null);
        }
    }

    public void set(final String key, final Object value, int timeoutSec) {
        if (isPaused() || value == null) {
            return;
        }
        try {
            m_memcache.set(key, timeoutSec, value, m_serialTranscoder);
            Counters.Set.increment();
        } catch (net.spy.memcached.OperationTimeoutException toe) {
            Counters.Timeout.increment();
            LOG.INFO(this, "Timeout setting to memcached server: " + key);
        } catch (Exception e) {
            Counters.Error.increment();
            LOG.INFO(this, "Set to memcached server fail: " + key + " : " + e.getMessage());
        }
    }
    
    public void increment(final String key){
    	try {
    		LOG.INFO(this, "increment key "+key);
        	CASValue<Object>  uniqueVal =  m_memcache.gets(key);
        	LOG.INFO(this, "increment key val"+uniqueVal);
        	CASResponse casResponse = m_memcache.cas(key, uniqueVal.getCas(), (Integer)uniqueVal.getValue()+1);
        	String strRes = casResponse.toString();
        	LOG.INFO(this, "increment key cas response "+strRes);
        	int retryCount = 3;
        	while(true){
        		if(StringUtils.equalsIgnoreCase(strRes, "OK") || StringUtils.equalsIgnoreCase(strRes, "STORED") ){
        			break;
        		}
        		uniqueVal =  m_memcache.gets(key);
            	casResponse = m_memcache.cas(key, uniqueVal.getCas(), (Integer)uniqueVal.getValue()+1);
            	strRes = casResponse.toString();
            	--retryCount;
            	LOG.INFO(this, "cas response "+strRes);
            	if(retryCount < 0) break;
        	}
		} catch (Exception e) {
			LOG.ERROR(this, e,"error increment key ");
		}
    	/*LOG.INFO(this, "increment key "+key);
    	CASValue<Object>  uniqueVal =  m_memcache.gets(key);
    	
    	CASResponse casResponse = m_memcache.cas(key, uniqueVal.getCas(), (Integer)uniqueVal.getValue()+1);
    	String strRes = casResponse.toString();
    	LOG.INFO(this, "cas response "+strRes);
    	int retryCount = 3;
    	while(true){
    		if(StringUtils.equalsIgnoreCase(strRes, "OK") || StringUtils.equalsIgnoreCase(strRes, "STORED") ){
    			break;
    		}
    		uniqueVal =  m_memcache.gets(key);
        	casResponse = m_memcache.cas(key, uniqueVal.getCas(), (Integer)uniqueVal.getValue()+1);
        	strRes = casResponse.toString();
        	--retryCount;
        	LOG.INFO(this, "cas response "+strRes);
        	if(retryCount < 0) break;
    	}*/
    	
    }

    // Note: Locks must be taken and released from the same thread!
    public Lock getLock(final String lockname) {
    	HazelcastInstance hazelcast = PeersManager.getInstance().getCurrentClusterInstance();
        if (!isRunning() || hazelcast == null) {
            return null;
        }

        return hazelcast.getCPSubsystem().getLock(lockname);
    }

	public IMap getMap(final String mapname) {
		HazelcastInstance hazelcast = PeersManager.getInstance().getCurrentClusterInstance();
		if (!isRunning() || hazelcast == null) {
			if (PaasContext.isProduction()) {
				return null;
			}
		}

		try {
			return hazelcast.getMap(mapname);
		} catch (OperationTimeoutException e) {
			LOG.DEBUG(this, e.getMessage() + " Will restart the hazelcast cache for operation timeout");
			PeersManager.getInstance().restart();
		} catch (HazelcastInstanceNotActiveException e) {
			LOG.DEBUG(this, e.getMessage() + " Will restart the hazelcast cache for instance not active");
			PeersManager.getInstance().restart();
		} catch (RetryableHazelcastException e) {
			if (StringUtils.containsIgnoreCase(e.getMessage(), "not active")) {
				LOG.ERROR(this, e,
						" Will restart the hazelcast cache for retryable operation timeout and instance not active");
				PeersManager.getInstance().restart();
			}
		} catch (Exception e) {
			LOG.ERROR(this, e.getMessage() + ", failed to get cache map: " + mapname);
		}
		return null;
	}

	public <K, V> Map<K, V> getAll(IMap<K, V> map, Set<K> keys) {
		if (map == null || keys == null || keys.isEmpty()) {
			return null;
		}
		try {
			return map.getAll(keys);
		} catch (OperationTimeoutException e) {
			LOG.DEBUG(this, e.getMessage() + " Will restart the hazelcast cache for operation timeout");
			PeersManager.getInstance().restart();
		} catch (HazelcastInstanceNotActiveException e) {
			LOG.DEBUG(this, e.getMessage() + " Will restart the hazelcast cache for instance not active");
			PeersManager.getInstance().restart();
		} catch (RetryableHazelcastException e) {
			if (StringUtils.containsIgnoreCase(e.getMessage(), "not active")) {
				LOG.ERROR(this, e,
						" Will restart the hazelcast cache for retryable operation timeout and instance not active");
				PeersManager.getInstance().restart();
			}
		} catch (Exception e) {
			LOG.ERROR(this, e.getMessage() + ", failed to get cached data from map: " + map.getName());
		}
		return null;
	}

	public <K, V> Object setAsync(IMap<K, V> map, K key, V value, long ttl, TimeUnit timeunit) {
		if (map == null || key == null || ttl < 0) {
			return null;
		}
		try {
			return map.setAsync(key, value, ttl, timeunit);
		} catch (OperationTimeoutException e) {
			LOG.DEBUG(this, e.getMessage() + " Will restart the hazelcast cache for operation timeout");
			PeersManager.getInstance().restart();
		} catch (HazelcastInstanceNotActiveException e) {
			LOG.DEBUG(this, e.getMessage() + " Will restart the hazelcast cache for instance not active");
			PeersManager.getInstance().restart();
		} catch (RetryableHazelcastException e) {
			if (StringUtils.containsIgnoreCase(e.getMessage(), "not active")) {
				LOG.ERROR(this, e,
						" Will restart the hazelcast cache for retryable operation timeout and instance not active");
				PeersManager.getInstance().restart();
			}
		} catch (Exception e) {
			LOG.ERROR(this, e.getMessage() + ", failed to cache data to map: " + map.getName());
		}
		return null;
	}

    public void flush() {
        if (!isRunning()) {
            return;
        }
        try {
            m_memcache.flush();
        } catch (Exception e) {
            LOG.DEBUG(this, "Clear of memcached server failed: " + e.getMessage());
        }
    }
  
    public void delete(String key) {
        if (isPaused()) {
            return;
        }
        try {
            m_memcache.delete(key);
            Counters.Delete.increment();
        } catch (Exception e) {
            Counters.Error.increment();
            LOG.DEBUG(this, "Delete on memcached server failed: " + key + " : " + e.getMessage());
        }
    }

    public Map<SocketAddress, Map<String, String>> getStats() {
        if (!isRunning()) {
            return null;
        }
        try {
            return m_memcache.getStats();
        } catch (Exception e) {
            LOG.DEBUG(this, "Failure retrieving memcached server stats: " + e.getMessage());
        }
        return null;
    }

    public Collection<SocketAddress> getAvailableServers() {
        if (!isRunning()) {
            return null;
        }
        try {
            return m_memcache.getAvailableServers();
        } catch (Exception e) {
            LOG.DEBUG(this, "Failure retrieving available memcached servers: " + e.getMessage());
        }
        return null;
    }

    public Collection<SocketAddress> getUnavailableServers() {
        if (!isRunning()) {
            return null;
        }
        try {
            return m_memcache.getUnavailableServers();
        } catch (Exception e) {
            LOG.DEBUG(this, "Failure retrieving unavailable memcached servers: " + e.getMessage());
        }
        return null;
    }
    
    public synchronized boolean isRollingCode(String id) {
        if (m_wsmapps == null || m_wsmentries == null) {
            return false;
        }
        return m_wsmapps.containsKey(id) || m_wsmentries.containsKey(id);
    }
    
    public synchronized int codeRollSize() {
        return m_wsmapps.size();
    }
    
    public synchronized void replaceCodeRoll(ConcurrentHashMap<String, String> appmap,
        ConcurrentHashMap<String, String> entrymap) {
        m_wsmapps = appmap;
        m_wsmentries = entrymap;
    }

   
}
