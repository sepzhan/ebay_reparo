package unit.com.ebay.cloud.reparo.config;

import java.util.Map;

import org.powermock.core.classloader.annotations.PowerMockIgnore;

import com.ebay.cloud.reparo.auth.AuthManager;
import com.ebay.cloud.reparo.irc.IRCManager;
import com.ebay.cloud.reparo.cache.CacheManager;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.peers.PeersManager;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.kernel.presentation.config.ServeTrafficCfg;

/**
 * @author Tod Sambar
 */
@PowerMockIgnore({"javax.crypto.*"})
public class PaasContextInit {
    private static volatile boolean initialized = false;

    public static void init() throws Exception {
        if (!initialized) {
            System.setProperty("ctx.environment", "dev");
            if (PaasContext.getReference() == null) {
                PaasContext.init("src/main/webapp");

                // Always disable email
                Map<String, String> properties = PaasContext.getProperties();

                properties.put("Jobsched.scheduler_type", "IN_MEMORY_SCHEDULER");
                properties.put("ctx.mail.enable", "false");
                properties.put("ctx.mail.notify.jobreport.template", "/../src/main/resources/email/jobreport.html");
                properties.put("classOfService.always", "false");
                properties.put("cache.enable", "false");
                properties.put("irc.enable", "false");
                properties.put("messaging.enable", "false");
                properties.put("opsview.enable", "false");
                properties.put("cms.enable", "true");
                properties.put("nova.enable", "false");
                properties.put("auth.security.enable", "false");
                properties.put("auth.cleanup.minutes", "0");
                properties.put("reparo.uri", "https://reparo.vip.ebay.com");
                properties.put("trace.enable", "true");
                properties.put("ctx.sherlock.enable", "false");
                LOG.init(PaasContext.getAppName(), PaasContext.getProperties());
                LOG.INFO(PaasContextInit.class, "TEST PaasContext home: " + PaasContext.getHome());
                
                PeersManager.setInstance(new PeersManager());
                CacheManager.setInstance(new CacheManager());
                AuthManager.setInstance(new AuthManager());
                IRCManager.setInstance(new IRCManager());
                ServeTrafficCfg.init();
            }
            initialized = true;
        }
    }
}
