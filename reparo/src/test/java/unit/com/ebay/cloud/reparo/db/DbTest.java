package unit.com.ebay.cloud.reparo.db;

import org.junit.Before;
import org.junit.Test;

import com.ebay.cloud.reparo.db.DBManager;
import com.ebay.cloud.reparo.lcm.LCMState;
import com.ebay.cloud.reparo.lifemanagement.AssetLifeManager;
import com.ebay.cloud.reparo.lifemanagement.LifeStatusDetail;
import com.ebay.cloud.reparo.lifemanagement.LifeStatusDetail.Operation;

import unit.com.ebay.cloud.reparo.config.PaasContextInit;

public class DbTest {

	@Before
	public void setUp() throws Exception{
		PaasContextInit.init();
	}
	
	@Test
	public void testquerydb(){
		try {
			DBManager dbManager = new DBManager();
			dbManager.setInstance(dbManager);
			String assetId = "ASSET1010101";
			LifeStatusDetail lifesatus =  AssetLifeManager.getInstance().getLatestLifeStatus(assetId);
			System.out.println(lifesatus);
			
		} catch (Exception e) {
			// TODO Auto-generated catch block
			e.printStackTrace();
		}
	}
//	@Test
	public void testupdatedb(){
		try {
			DBManager dbManager = new DBManager();
			dbManager.setInstance(dbManager);
			String assetId = "ASSET1010101";
			AssetLifeManager.getInstance().addLifeStatus(assetId, "fixassetjob", Operation.JOB, LCMState.Down, true, "test");
//			LifeStatusDetail lifesatus =  AssetLifeManager.getInstance().getLatestLifeStatus(assetId);
//			System.out.println(lifesatus);
		} catch (Exception e) {
			// TODO Auto-generated catch block
			e.printStackTrace();
		}
	}
}
