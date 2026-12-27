package unit.com.ebay.cloud.reparo.schedule;

import com.ebay.cloud.reparo.config.PaasContext;
import unit.com.ebay.cloud.reparo.config.PaasContextInit;
import com.ebay.cloud.reparo.jobs.JobsManager;
import unit.com.ebay.cloud.reparo.jobs.JobsManagerInit;
import com.ebay.cloud.reparo.jobs.diskcleanup.DiskCleanupJob;
import com.ebay.cloud.reparo.scheduler.JobId;
import net.sf.json.JSONObject;
import org.junit.Before;
import org.junit.Test;
import org.springframework.util.Assert;

import java.util.Date;

public class ScheduledRebootTest {
	@Before
	public void init() throws Exception {
		PaasContextInit.init();
	}

	@Test
	public void testScheduleJob() throws Exception {
		JobsManager jm = JobsManagerInit.init();
		JSONObject input = new JSONObject();
		JobId jId = jm.getScheduler().scheduleJob(DiskCleanupJob.class, input, "test_user", "test_id",
				PaasContext.getIntProperty("Jobsched.stage_interval", 10),
				PaasContext.getIntProperty("Jobsched.max_time_for_job", 604800), null, new Date(), null);
		Assert.notNull(jId);
	}
}
