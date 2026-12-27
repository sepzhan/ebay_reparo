package com.ebay.cloud.reparo.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.ebay.cloud.reparo.agent.AgentManager;
import com.ebay.cloud.reparo.ar.ARManager;
import com.ebay.cloud.reparo.auth.AuthManager;
import com.ebay.cloud.reparo.cache.CacheManager;
import com.ebay.cloud.reparo.claw.CLAWManager;
import com.ebay.cloud.reparo.db.DBManager;
import com.ebay.cloud.reparo.db.DBManagerNewDB;
import com.ebay.cloud.reparo.delos.DelosManager;
import com.ebay.cloud.reparo.dns.DnsClient;
import com.ebay.cloud.reparo.fqdn.FQDNManager;
import com.ebay.cloud.reparo.iaas.IaasManager;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.ipmi.IPMIManager;
import com.ebay.cloud.reparo.irc.IRCManager;
import com.ebay.cloud.reparo.ironic.IronMan;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.jobs.foreman.ForemanManager;
import com.ebay.cloud.reparo.lbms.LbmsManager;
import com.ebay.cloud.reparo.lcm.LifeCycleService;
import com.ebay.cloud.reparo.messaging.MessagingManager;
import com.ebay.cloud.reparo.messaging.kafka.KafkaConsumerInitializer;
import com.ebay.cloud.reparo.messaging.kafka.KafkaProducerInitializer;
import com.ebay.cloud.reparo.multisku.SKUManager;
import com.ebay.cloud.reparo.net.NoSManager;
import com.ebay.cloud.reparo.network.NetworkManager;
import com.ebay.cloud.reparo.nova.NovaManager;
import com.ebay.cloud.reparo.nova.NovaManagerExtention;
import com.ebay.cloud.reparo.nova.PhantomManager;
import com.ebay.cloud.reparo.opsview.OpsviewManager;
import com.ebay.cloud.reparo.osisoft.OsiSoftManager;
import com.ebay.cloud.reparo.paas.PaasManager;
import com.ebay.cloud.reparo.peers.PeersManager;
import com.ebay.cloud.reparo.proctor.ProctorManager;
import com.ebay.cloud.reparo.ras.RASManager;
import com.ebay.cloud.reparo.rebootservice.RebootSelfServiceManager;
import com.ebay.cloud.reparo.resourcegroup.ResourceGroupManager;
import com.ebay.cloud.reparo.salt.SaltManager;
import com.ebay.cloud.reparo.scheduler.DeploymentDetector;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.stackstash.StackStashManager;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.test.TestManager;
import com.ebay.cloud.reparo.util.CleanupLeakResource;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.zabbix.ZabbixManager;
import com.ebay.kernel.component.Registration;
import com.ebay.kernel.initialization.BaseInitializationManager;
import com.ebay.kernel.initialization.BaseModule;
import com.ebay.kernel.initialization.InitializationException;
import com.ebay.kernel.initialization.ModuleInterface;
import com.ebay.kernel.presentation.config.ServeTrafficCfg;


public class Module extends BaseModule
{
    private static final Logger LOGGER = LoggerFactory.getLogger(Module.class);
    private static Module s_instance = new Module();

    public static ModuleInterface getInstance() {
        return s_instance;
    }

    private Module() {
        super(new Initializer());
        try {
            Class.forName("org.slf4j.LoggerFactory");
        } catch (Throwable th) {
            LOGGER.error("Failure loading LoggerFactory.", th);
        }
    }

    static class Initializer extends BaseInitializationManager
    {
        static final ModuleInterface[] DEPENDENT_MODULES = {
            com.ebay.kernel.service.invocation.client.smtp.Module.getInstance(),
        };

        Initializer() {
            super(DEPENDENT_MODULES);
            try {
                getInitializationHelper().add(LOG.getInitializable());

                getInitializationHelper().add(AgentManager.getInitializable());
                getInitializationHelper().add(CleanupLeakResource.getInitializable());
                getInitializationHelper().add(DBManager.getInitializable());
                getInitializationHelper().add(DBManagerNewDB.getInitializable());
                getInitializationHelper().add(SchedulerManager.getInitializable());
                getInitializationHelper().add(StateServer.getInitializable());
                getInitializationHelper().add(PeersManager.getInitializable());
                getInitializationHelper().add(CacheManager.getInitializable());
                
                getInitializationHelper().add(AuthManager.getInitializable());
                getInitializationHelper().add(JobsManager.getInitializable());
                getInitializationHelper().add(LbmsManager.getInitializable());
                getInitializationHelper().add(IaasManager.getInitializable());
                getInitializationHelper().add(PaasManager.getInitializable());
                getInitializationHelper().add(ProctorManager.getInitializable());
                getInitializationHelper().add(SaltManager.getInitializable());
                getInitializationHelper().add(DelosManager.getInitializable());
                getInitializationHelper().add(OsiSoftManager.getInitializable());
                //getInitializationHelper().add(CMPaasManager.getInitializable());
                getInitializationHelper().add(RASManager.getInitializable());
                getInitializationHelper().add(ARManager.getInitializable());
                getInitializationHelper().add(SKUManager.getInitializable());
                getInitializationHelper().add(FQDNManager.getInitializable());
                getInitializationHelper().add(TestManager.getInitializable());
                getInitializationHelper().add(IndexManager.getInitializable());
                getInitializationHelper().add(IPMIManager.getInitializable());
                getInitializationHelper().add(IRCManager.getInitializable());
                getInitializationHelper().add(NovaManager.getInitializable());
                getInitializationHelper().add(NovaManagerExtention.getInitializable());
                getInitializationHelper().add(PhantomManager.getInitializable());
                getInitializationHelper().add(CLAWManager.getInitializable());
                getInitializationHelper().add(NoSManager.getInitializable());

                getInitializationHelper().add(MessagingManager.getInitializable());
                getInitializationHelper().add(KafkaConsumerInitializer.getInitializable());
                getInitializationHelper().add(KafkaProducerInitializer.getInitializable());
                getInitializationHelper().add(DnsClient.getInitializable());
                getInitializationHelper().add(NetworkManager.getInitializable());
                getInitializationHelper().add(OpsviewManager.getInitializable());
                getInitializationHelper().add(ResourceGroupManager.getInitializable());
                getInitializationHelper().add(RASManager.getInitializable());
                getInitializationHelper().add(StackStashManager.getInitializable());
                getInitializationHelper().add(ZabbixManager.getInitializable());
                //getInitializationHelper().add(NsxManager.getInitializable());
                getInitializationHelper().add(ForemanManager.getInitializable());
                getInitializationHelper().add(IronMan.getInitializable());
                getInitializationHelper().add(RebootSelfServiceManager.getInitializable());
                getInitializationHelper().add(LifeCycleService.getInitializable());
                getInitializationHelper().add(DeploymentDetector.getInitializable());

                // This must come last.  Runs final startup tasks and enables
                // traffic once complete.
                getInitializationHelper().add(StartupTasks.getInitializable());

                Registration.registerComponent(new PaasHealthComponentStatus());
                Registration.registerComponent(new PaasHealthDiagnosticComponentStatus());

                ServeTrafficCfg.init();
            } catch (Exception e) {
                LOG.ERROR(this, e, "Failure in Service Context...");
                try {
                    ServeTrafficCfg.init();
                    ServeTrafficCfg.disableTraffic();
                } catch (Exception te) {
                    //ignore
                }
                throw new InitializationException("Can't configure service.", e);
            }
        }
    }
}
