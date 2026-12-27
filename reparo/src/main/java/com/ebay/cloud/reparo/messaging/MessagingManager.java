package com.ebay.cloud.reparo.messaging;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.Messages;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.index.SearchIndex;
import com.ebay.cloud.reparo.messaging.kafka.KafkaRheosConsumerManager;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.kernel.initialization.BaseInitializable;
import com.ebay.kernel.initialization.Initializable;
import com.ebay.kernel.initialization.InitializationContext;

public class MessagingManager {
	private static MessagingManager s_instance = null;
	private static Initializable s_initializable = null;

    private boolean m_enabled = false;

    public final static boolean MESSAGING_ENABLE = 
        (PaasContext.getBooleanProperty("dbmanager.enable", false) &&
        PaasContext.getBooleanProperty("messaging.enable", false));

    public enum CATEGORY {
        bootstrap, decom, msg, outage, remediate, status, ticket, validate, networkconfig, changereservedresource, fixc3hypervisor, unpingablevmshark, provision,techrefresh, hypervisorping, ironic, workflow, api, cloudnative, jobsystem
    };

    public enum TYPE {
        APP, ASSET, RACK, SERVER, SYSTEM, VIEW, SWITCH,VM,GENERICPOOLTECHREFRESHBATCH,STANDALONEVMTECHREFRESHBATCH,WORKFLOW,JOBSYSTEM
    };

    public final static int MESSAGE_MAX_LENGTH = 512;

    public static boolean isAvailable() {
        return (s_instance != null);
    }

	public static MessagingManager getInstance() {
		if (s_instance == null) {
			getInitializable();
		}
		return s_instance;
	}
	
	/**
	 * Used by unit test
	 * 
	 * @param instance
	 */
	public static void setInstance(MessagingManager instance) {
		s_instance = instance;
	}

	public static synchronized Initializable getInitializable() {
		if (s_initializable == null) {
			s_initializable = new BaseInitializable() {
				protected void initialize(final InitializationContext context) {
                    try {
					    s_instance = new MessagingManager();
                    } catch (Exception e) {
                    	LOG.ERROR(this, "Failure initializing Messaging Manager "+e.getMessage());
                    }
				}

				protected void shutdown(final InitializationContext context) {
					s_initializable = null;
                    if (WsmClient.WSM_ENABLE) {
                        WsmClient.shutdown();
                    }
				}
			};
			return s_initializable;
		}
		return s_initializable;
	}

	public MessagingManager() throws Exception {
        if (PaasContext.getBooleanProperty("dbmanager.enable", false) && 
                PaasContext.getBooleanProperty("messaging.enable", false)) {
        	try {
        		if (WsmClient.WSM_ENABLE) {
                    WsmClient.getInstance().listenAlarmMessage();
                }
               /* if (KafkaCapAddClient.KAFKA_ENABLE) {
                    LOG.INFO(this, "Enabling Kafka capadd listerner.");
                    KafkaCapAddClient.getInstance().listenKafkaMessage(PaasContext.getProperty("kafka.capacityadd.topic", "add_capacity"));
                }
                if (DriftRemediationClient.KAFKA_ENABLE) {
                    LOG.INFO(this, "Enabling Kafka drift remediation listener.");
                    DriftRemediationClient.getInstance().listenKafkaMessage(PaasContext.getProperty("kafka.driftremediation.topic", "hypervisor_drift"));
                }
    			if (KafkaPuppetDriftClient.KAFKA_PUPPET_DRIFT_LISTENER_ENABLE) {
                    LOG.INFO(this, "Enabling Kafka puppet drift remediation listener.");
                    KafkaPuppetDriftClient.getInstance().listenKafkaMessage(PaasContext.getProperty("kafka.puppet.drift.topic", "puppet_drift"));
                   
                }
                if (KafkaBootTestMetricsClient.KAFKA_ENABLE) {
                    LOG.INFO(this, "Enabling Kafka boottestmetrics listener.");
                    KafkaBootTestMetricsClient.getInstance().listenKafkaMessage(PaasContext.getProperty("kafka.boottestmetrics.topic", "boottest_metrics"));
                   
                }*/
                m_enabled = true;
                LOG.INFO(this, "Messaging Manager initialized.");
			} catch (Exception e) {
				LOG.ERROR(this, "initial messageManager error "+e.getMessage());
			}
        	/*try {
				if(KafkaRheosConsumerManager.KAFKA_RHEOS_ENABLE){
					 if (KafkaCapAddClient.KAFKA_ENABLE){
						 LOG.INFO(this, "Enabling rheos add capacity kafka listener");
						 KafkaCapAddClient.getInstance().listenRheosKafkaMessage(PaasContext.getProperty("kafka.rheos.capacityadd.topic", "misc.crossdcs.c3.add_capacity"));
					 }
					 if (DriftRemediationClient.KAFKA_ENABLE){
						 LOG.INFO(this, "Enabling rheos hypervisor drift kafka listener");
						 DriftRemediationClient.getInstance().listenRheosKafkaMessage(PaasContext.getProperty("kafka.rheos.driftremediation.topic", "misc.crossdcs.c3.hypervisor_drift"));
					 }
					 if (KafkaPuppetDriftClient.KAFKA_PUPPET_DRIFT_LISTENER_ENABLE){
						 LOG.INFO(this, "Enabling rheos puppet drift kafka listener");
						 KafkaPuppetDriftClient.getInstance().listenRheosKafkaMessage(PaasContext.getProperty("kafka.rheos.puppet.drift.topic", "misc.crossdcs.c3.puppet_drift"));
					 }
					 if (KafkaBootTestMetricsClient.KAFKA_ENABLE){
						 LOG.INFO(this, "Enabling rheos boottest_metrics kafka listener");
						 KafkaBootTestMetricsClient.getInstance().listenRheosKafkaMessage(PaasContext.getProperty("kafka.rheos.boottestmetrics.topic", "misc.crossdcs.c3.boottest_metrics"));
					 }
				}
			} catch (Exception e) {
				LOG.ERROR(this, "initial messageManager error "+e.getMessage());
			}*/
        } else {
		    LOG.INFO(this, "Messaging Manager or DB Manager not enabled.");
        }
	}

    public boolean isEnabled() {
        return m_enabled;
    }

    public static CATEGORY getCategory(String val) {
        for (CATEGORY category : CATEGORY.values()) {
            if (category.toString().equalsIgnoreCase(val)) {
                return category;
            }
        }
        return null;
    }

    public static TYPE getType(String val) {
        for (TYPE type : TYPE.values()) {
            if (type.toString().equalsIgnoreCase(val)) {
                return type;
            }
        }
        return null;
    }

    public void send(final CATEGORY category,
        final TYPE type, final String id, final String msg, 
        final String user) {

        if (!isEnabled() || StringUtils.isBlank(id)) {
            return;
        }

        StringBuilder affects = new StringBuilder();
        SearchIndex sindex = (SearchIndex)IndexManager.getInstance().getIndex(IndexManager.getInstance().getMaster(), IndexManager.TYPEAHEAD_INDEX);
        if (sindex != null) {
            if (type == TYPE.RACK) {
                affects.append(MessagingUtil.affectsRack(id));
            } else if (type == TYPE.ASSET) {
                affects.append(MessagingUtil.affectsAsset(id, true));
            } else if (type == TYPE.SERVER) {
                affects.append(MessagingUtil.affectsServer(id, true));
            }
        }

        StringBuilder message = new StringBuilder();
        message.append("#").append(category.toString());
        message.append(" of ").append(id);
        message.append(" ").append(msg);
        if (!StringUtils.isBlank(user)) {
            message.append(" (user: ").append(user).append(')');
        }

        if (affects.length() > 0) {
            message.append(" affects").append(affects);
        }
        Messages.insert(message.toString());       
    }
}
