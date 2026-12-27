package com.ebay.cloud.reparo.peers;

import java.net.InetAddress;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.atomic.AtomicReference;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.cache.CacheConfigurator;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.scheduler.JobMessageManager;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServerApp;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.kernel.initialization.BaseInitializable;
import com.ebay.kernel.initialization.Initializable;
import com.ebay.kernel.initialization.InitializationContext;
import com.hazelcast.cluster.Member;
import com.hazelcast.config.Config;
import com.hazelcast.config.JoinConfig;
import com.hazelcast.config.MemberAttributeConfig;
import com.hazelcast.config.MemcacheProtocolConfig;
import com.hazelcast.config.MulticastConfig;
import com.hazelcast.config.NetworkConfig;
import com.hazelcast.config.TcpIpConfig;
import com.hazelcast.core.Hazelcast;
import com.hazelcast.core.HazelcastInstance;
import com.hazelcast.cp.CPSubsystemManagementService;


/***
 * The Reparo cluster Manager. Peers are managed via this manager. 
 * The new version relies on Hazelcast to do the work. 
 */
public class PeersManager
{
    private static PeersManager s_instance = null;
    public static String INSTANCE_STATUS_FQDN = "fqdn";
    public static String INSTANCE_STATUS_HEALTH = "health";
    private static Initializable s_initializable = null;
    private HazelcastInstance m_hazelcast = null;
    private List<String> m_peers;
    private Long lastRestartTime;

	private enum State {
		NEW, UNINITIALIZED, INITIALIZING, INITIALIZED
	};
	private AtomicReference<State> hazelcastState = new AtomicReference<State>(State.NEW);
    
    public static PeersManager getInstance() {
        if (s_instance == null) {
            getInitializable();
        }
        if (s_instance == null) {
            LOG.FATAL(PeersManager.class, Thread.currentThread().getStackTrace(),
                "Peers manager not initialized!");
        }
        return s_instance;
    }

    // Used with unit tests only!
    public static void setInstance(PeersManager peersManager) {
        s_instance = peersManager;
    }
    
    public HazelcastInstance getCurrentClusterInstance(){
        return m_hazelcast;
    }

    public static synchronized Initializable getInitializable() {
        if (s_initializable == null) {
            BaseInitializable initializable = new BaseInitializable() {
                protected void initialize(final InitializationContext context) {
                    s_instance = new PeersManager();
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

    protected void shutdown() {
        try {
            if (m_hazelcast != null) {
                Hazelcast.shutdownAll();
            }
        } catch (Exception e) {
            //ignore
        }
        m_hazelcast = null;
    }

    public PeersManager() {
    	hazelcastState.compareAndSet(State.NEW, State.INITIALIZING);
        initHazelcast();
    }
    
	private void initHazelcast() {
		try {
			if (m_peers == null) {
				m_peers = getInstanceListFromCMS();
				Collections.sort(m_peers);
			}
	        IInstanceConfigurationHook cacheConfig = new CacheConfigurator();
	        IInstanceConfigurationHook messageConfig = new JobMessageManager.JobMessageConfigurator();
	        

	        //for cluster management, we always initialize with all the peers, even they may be down
	        //Note that both CMS model and hazelcast cluster list may change after init

	        hazelcastInitialize(m_peers, cacheConfig, messageConfig);

	        LOG.INFO(this, "Initialized " + m_peers.size() + " peers: " + 
	            StringUtils.join(m_peers, ' '));
		} catch(Exception e) {
			LOG.ERROR(this, e, "PeersManager initialize failed.");
			hazelcastState.set(State.UNINITIALIZED);
		}
    }

	private List<String> getInstanceListFromCMS() throws Exception {
		List<String> peers = new ArrayList<String>();
		LOG.INFO(this, "start to get Peers from cms");
		boolean found = false;
		String serviceid = PaasContext.getServiceId();
		if (!StringUtils.isBlank(serviceid) && !PaasContext.getBooleanProperty("disable.peers.query", false)) {
			StateServerApp stateApp = StateServer.getInstance().getStateServerApp();
			EntityResult instances = stateApp.serviceComputes(serviceid);

			if (instances.getTotalNum() == 0 || instances.getResult() == null) {
				int retryCount = PaasContext.getIntProperty("peersmanager.cms.auth.retry.count", 5);
				while (retryCount > 0) {
					// Retry
					Thread.sleep(60 * 1000);
					instances = stateApp.serviceComputes(serviceid);
					if (instances.getTotalNum() == 0 || instances.getResult() == null) {
						retryCount--;
					} else {
						break;
					}
				}
			}

			if (instances.getTotalNum() == 0 || instances.getResult() == null) {
				throw new Exception("Failure querying for peers of serviceid: " + serviceid);
			}

			for (Entity entity : instances.getResult()) {
				String ip = entity.getName();
				String fqdn = ip;
//				for(int i=0;i<3;i++) {
//					try {
//						fqdn = InetAddress.getByName(ip).getHostName();
//					}catch(Exception ignore) {}
//					if(!StringUtils.equalsIgnoreCase(fqdn, ip) && !StringUtils.startsWith(fqdn, "10")) {
//						break;
//					}
//					LOG.INFO(this, "PeersManager get fqdn for " +ip +">>>"+fqdn);
//					Thread.sleep(5000);
//				}
				
				if (!StringUtils.isBlank(fqdn)) {
					peers.add(fqdn);
					if (isLocalhost(fqdn)) {
						found = true;
					}
				}
			}

			LOG.INFO(this, "Peers list is: " + StringUtils.join(peers, ' '));
			if (!found) {
				peers.clear();
				if(!PaasContext.isDev()) {
					throw new Exception(
							"Host " + PaasContext.getFQDN() + " not found in peers list of service '" + serviceid);
				}
			}
		}

		if (!found || peers.size() == 0) {
			LOG.INFO(this, "Started Cluster Manager with local instance");
			peers.add(PaasContext.getFQDN());
		}
		return peers;
	}

    /**
     * Return a list of peer instances that is defined by the deployment service (Altus)
     * @return
     * @throws Exception 
     */
    public List<String> getDeployedPeers() {
    	if (m_peers != null && !m_peers.isEmpty()) {
			return m_peers;
		}
    	try {
    		return getInstanceListFromCMS();
		} catch (Exception e) {
			return new ArrayList<String>();
		}
    }

    /***
     * Return a list of peer instances that is active in the cluster. 
     * 1. The instance is seen active in hazelcast cluster;
     * 2. The instance should be pingable since it is active;
     * 3. The instance may or may not have web service (8080) workable;
     * 4. The instance may or may not have LB traffic disabled;
     * 5. The instance may or may not have job scheduler stopped/paused;  
     * 6. The instance may or may not have proper CMS attribute sets;
     * @return
     */
    public List<String> getActivePeers() {
        return new ArrayList<String>(this.getInstanceAttributes(INSTANCE_STATUS_FQDN).values());
    }
    /**
     * return a list of active peer instances in the cluster except the current instance. 
     * @see getActivePeers()
     * @return
     */
    public List<String> getOtherActivePeers() {
        return new ArrayList<String>(this.getOtherInstanceAttributes(INSTANCE_STATUS_FQDN).values());
    }
    
    /**
     * get a peer instance other than the current one
     * @return
     */
    public String getOneActivePeer() {
        Set<Member> members = m_hazelcast.getCluster().getMembers();
        for(Member m: members){
            if (!m.localMember()){
                String fqdn = m.getAttribute(INSTANCE_STATUS_FQDN);
                if(!StringUtils.isBlank(fqdn))
                    return fqdn;
            }
        }
        return null;
    }

    public boolean isLocalhost(String fqdn) {
        if (StringUtils.isBlank(fqdn)) {
            return true;
        }
        String hostname = PaasContext.getHostname().toLowerCase();
        String address = null;
        try {
            InetAddress inet = InetAddress.getLocalHost();
            address = inet.getHostAddress();
        } catch (Exception ignore) {}
        return ((fqdn.toLowerCase().indexOf(hostname) >= 0) ||
            (fqdn.indexOf("127.0.0.1") >= 0) || StringUtils.equalsIgnoreCase(address, fqdn));
    }

	private void hazelcastInitialize(List<String> nodes, IInstanceConfigurationHook... configHooks) {
		final int port = PaasContext.getIntProperty("hazelcast.port", 8088);
		Config config = new Config();
		config.setProperty("hazelcast.mancenter.enabled", "false");
		config.setProperty("hazelcast.memcache.enabled", PaasContext.getProperty("hazelcast.memcache.enable", "true"));
		config.setProperty("hazelcast.map.remove.delay.seconds", "0");
		config.setProperty("hazelcast.rest.enabled", "false");
		config.setProperty("hazelcast.heartbeat.interval.seconds", "3");
		//config.setProperty(INSTANCE_STATUS_FQDN, PaasContext.getFQDN());
		MemberAttributeConfig memberAttributes = new MemberAttributeConfig();
        memberAttributes.setAttribute(INSTANCE_STATUS_FQDN, PaasContext.getFQDN());
        config.setMemberAttributeConfig(memberAttributes);





		// Network
		MemcacheProtocolConfig memcacheProtocolConfig = new MemcacheProtocolConfig();
		memcacheProtocolConfig.setEnabled(true);
		  
		NetworkConfig network = config.getNetworkConfig();
		network.setPort(port);
		network.setPortAutoIncrement(false);
		network.setMemcacheProtocolConfig(memcacheProtocolConfig);
		JoinConfig join = network.getJoin();
		MulticastConfig multicastConfig = join.getMulticastConfig();
		multicastConfig.setEnabled(false);

		// TcpIP
		TcpIpConfig tcpIpConfig = join.getTcpIpConfig();
		tcpIpConfig.setEnabled(true);
		for (String node : nodes) {
			tcpIpConfig.addMember(node + ":" + port);
		}

		// Hook
		for (IInstanceConfigurationHook configHook : configHooks) {
			if (configHook != null) {
				try {
					configHook.configureClusterInstance(config);
				} catch (Exception e) {
					LOG.ERROR(this, e, "Wrong in configure instance for " + configHook.getHookName());
				}
			}
		}

		// Group
		config.setClusterName("Reparo");



		//groupConfig.setPassword("Reparo");
		//config.setGroupConfig(groupConfig);

		// Initialize
		m_hazelcast = Hazelcast.newHazelcastInstance(config);

		// Finalize
		//m_hazelcast.getCluster().getLocalMember().setAttribute(INSTANCE_STATUS_FQDN, PaasContext.getFQDN());
		hazelcastState.getAndSet(State.INITIALIZED);
		
		try {
			CPSubsystemManagementService managementService = m_hazelcast.getCPSubsystem()
					.getCPSubsystemManagementService();
			CompletionStage<Void> future = managementService.promoteToCPMember();
			future.toCompletableFuture().get();
		} catch (Exception e) {
			LOG.ERROR(this, e, "promoteToCPMember failed: "+e.getMessage());
		}
	}

    /**
     * set a key-value pair for the current instance. An instance can only set values for itself, 
     * but can read values of other instances.
     * @param key 
     * @param value 
     */
//    public void setCurrentInstanceAttribute(String key, String value) {
//        if(m_hazelcast == null) 
//            return;
//        
//        m_hazelcast.getCluster().getLocalMember().setAttribute(key, value);
//    }
    /**
     * get a map (FQDN->value) for active instances in the cluster for given
     * key. 
     * @param key
     * @return map (FQDN -> value), value is null if not found for an instance
     */
    public Map<String, String> getInstanceAttributes(String key) {
        if(m_hazelcast == null) 
            return null;
        
        Set<Member> members = m_hazelcast.getCluster().getMembers();
        Map<String, String> result = new HashMap<>();
        for(Member m: members){
            String id = m.getAttribute(INSTANCE_STATUS_FQDN);
            String value = m.getAttribute(key);
            if(!StringUtils.isBlank(value))
                result.put(id, value);
            
        }
        return result;
    }
    
    /**
     * get a map (FQDN->value) for active instances in the cluster for given
     * key, excluding the current instance
     * @param key
     * @return map (FQDN -> value), value is null if not found for an instance
     */
    
    public Map<String, String> getOtherInstanceAttributes(String key) {
        if(m_hazelcast == null) 
            return null;
        
        Set<Member> members = m_hazelcast.getCluster().getMembers();
        Map<String, String> result = new HashMap<>();
        for(Member m: members){
            if(m.localMember())
                continue;
            String id = m.getAttribute(INSTANCE_STATUS_FQDN);
            String value = m.getAttribute(key);
            if(!StringUtils.isBlank(value))
                result.put(id, value);
            
        }
        return result;
    }

	public void restart() {
		Calendar c = Calendar.getInstance();
		long currentTime = c.getTime().getTime() / 1000;

		if (lastRestartTime == null || lastRestartTime
				+ PaasContext.getIntProperty("peers.hazelcast.restart.interval.seconds", 300) < currentTime) {
			if (hazelcastState.compareAndSet(State.INITIALIZED, State.INITIALIZING)
					|| hazelcastState.compareAndSet(State.UNINITIALIZED, State.INITIALIZING)) {
				LOG.INFO(this, "Start to restart hazelcast instance");

				shutdown();
				initHazelcast();

				lastRestartTime = currentTime;
			}
		} else {
			LOG.DEBUG(this, "Skip the restart hazelcast instance since the time is not out");
		}
	}

	
}
