package unit.com.ebay.cloud.reparo.util;

import java.util.ArrayList;
import java.util.List;

import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.trace.TicketPriority;
import com.ebay.cloud.reparo.trace.TraceServiceCRAgent;
import com.ebay.trace.ws.client.common.vo.KeyValue;
import org.apache.commons.lang3.StringUtils;
import org.junit.Assert;
import org.junit.Before;
import org.junit.Ignore;
import org.junit.Test;

import unit.com.ebay.cloud.reparo.config.PaasContextInit;
import com.ebay.cloud.reparo.net.RackNetValidator;
import com.ebay.cloud.reparo.net.RackNetValidator.RackNetResult;
import com.ebay.cloud.reparo.trace.TraceAndSnowService;
import com.ebay.cloud.reparo.trace.validation.vip.tw7.teamworks.webservices.teamworks.webservices.OPSPAMP.iLOMCheck_tws.ErrorAssetList;
import com.ebay.cloud.reparo.util.LOG;

public class TraceTest {

	@Before
	public void init() throws Exception {
		PaasContextInit.init();
	}
	@Test
	public void postToTrace() {
		TraceAndSnowService traceService;
		try {
			traceService = TraceAndSnowService.getService();
			List<ErrorAssetList> faultyAssets = new ArrayList<ErrorAssetList>();

			faultyAssets.add(new ErrorAssetList("tag","err","msg"));
			ErrorAssetList[] fArray = faultyAssets.toArray(new ErrorAssetList[faultyAssets.size()]);
			
            // Tara - System.out - nooooooooooooo.  And please fix the API call.
	        // System.out.println(traceService.postRackValidationResultsToTrace(fArray, "123456"));
			//String response = traceService.postRackValidationResultsToTrace(fArray, "123456", "SUCCESS");
			//Assert.assertTrue(StringUtils.isNotBlank(response) && response.equalsIgnoreCase("SUCCESS"));
			
		} catch (Exception e) {
			LOG.ERROR(this, "Trace Test Failed"+e.getMessage());
		}



	}


	@Test
	public void updateResolutionWithARandomNumberTest() throws Exception {
		TraceAndSnowService traceService = TraceAndSnowService.getService();
		String updateResult = traceService.clearResolution("testTicket");

		//LOG.INFO(this,"update result:"+updateResult);
	}


	@Test
	public void readRecentTicketTest() throws Exception {
		EntityResult result = TraceAndSnowService.getService().findRecentTickets("FIND_SWPFA", null, Integer.toString(70));
	}

}
