package unit.com.ebay.cloud.reparo.util;

import java.util.ArrayList;
import java.util.List;

import org.apache.commons.lang3.StringUtils;
import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;

import com.ebay.cloud.reparo.api.data.Entity;
import unit.com.ebay.cloud.reparo.config.PaasContextInit;
import com.ebay.cloud.reparo.net.RackNetValidator;
import com.ebay.cloud.reparo.net.RackNetValidator.RackNetResult;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.trace.TraceAndSnowService;
import com.ebay.cloud.reparo.trace.validation.vip.tw7.teamworks.webservices.teamworks.webservices.OPSPAMP.iLOMCheck_tws.ErrorAssetList;
import com.ebay.cloud.reparo.util.LOG;

public class NetdbValidationTest {

	@Before
	public void init() throws Exception {
		PaasContextInit.init();
	}
	@Test
	public void testingSwitch() {
		
		try {
			
			/*RackNetValidator rnv = new RackNetValidator();
			RackNetResult result = rnv.validateRackNetConfig("SLC01-02-001-1903");
			if(result==null){
				System.out.println("Null result");
				return;
			}
			System.out.println(result.expand());
			System.out.println("Done");*/
		} catch (Exception e) {
			LOG.ERROR(this, "Netdb validation Test Failed"+e.getMessage());
		}



	}
}
