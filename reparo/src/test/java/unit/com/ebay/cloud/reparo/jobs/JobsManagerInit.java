package unit.com.ebay.cloud.reparo.jobs;

import org.mockito.Mockito;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.util.LOG;


/**
 * @author Tod Sambar
 */
public class JobsManagerInit {

    private static volatile boolean initialized = false;
    private static JobsManager jobsManager = null;

    public static JobsManager init() throws Exception {
        if (!initialized) {

            try {
                if (!SchedulerManager.hasInstance()) {
                    SchedulerManager.setInstance(new SchedulerManager());
                    SchedulerManager.getInstance().start();
                }
            } catch (Exception e) {
                LOG.ERROR(JobsManagerInit.class, e,
                    "Failure initializing Job scheduler.");
            }

            jobsManager = Mockito.spy(new JobsManager());
            JobsManager.setInstance(jobsManager);
            LOG.DEBUG(JobsManagerInit.class, "Jobs manager initialized");
            initialized = true;
        }
        return jobsManager;
    }
}
