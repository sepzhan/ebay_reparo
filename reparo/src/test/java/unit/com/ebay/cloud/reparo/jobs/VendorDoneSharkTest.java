package unit.com.ebay.cloud.reparo.jobs;

import java.util.Map;

import junit.framework.Assert;

import org.junit.Before;

import com.ebay.cloud.reparo.config.PaasContext;
import unit.com.ebay.cloud.reparo.config.PaasContextInit;
import com.ebay.cloud.reparo.iaas.IaasManager;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.jobs.JobsCronManager;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.v1.common.types.ExecutionStatus;

public class VendorDoneSharkTest {
	@Before
	public void init() throws Exception {
		PaasContextInit.init();
		Map<String, String> properties = PaasContext.getProperties();
		properties.put("cms.enable", "true");
		properties.put("job.vendordonesharkjob.dryrun","true");

        JobsManagerInit.init();
        IaasManager.setInstance(new IaasManager());
        IndexManager.setInstance(new IndexManager());
        StateServer.setInstance(new StateServer());
	}
	
	
	//@Test
	public void testVendorDoneJob() throws Exception {
		JobsCronManager jobsCronManager = JobsManager.getInstance().getCronManager();
		jobsCronManager.runNow("VendorDoneShark", "_reparo");
		
		//verify
		boolean result = PaasContext.getBooleanProperty("job.vendordonesharkjob.dryrun",false);
		Assert.assertTrue(result);
		
	}
}