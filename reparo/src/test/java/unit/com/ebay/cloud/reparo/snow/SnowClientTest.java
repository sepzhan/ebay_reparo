package unit.com.ebay.cloud.reparo.snow;
import org.aspectj.org.eclipse.jdt.internal.core.Assert;
import org.codehaus.jettison.json.JSONObject;
import org.junit.Before;
import org.junit.Test;

import unit.com.ebay.cloud.reparo.config.PaasContextInit;

import com.ebay.cloud.reparo.snow.SnowClient;

public class SnowClientTest {

    @Before
    public void init() throws Exception {
    	PaasContextInit.init();
    }

    @Test
    public void apiTest() throws Exception{
    	
    		
    	SnowClient sClient = SnowClient.getService();			
//		String tid = sClient.createCRTicket("test", SnowClient.Category.DataCenter, SnowClient.Type.Maintenance, SnowClient.SubType.Patching, 4*3600, new String[]{}, "imp", "vep", "rop", "bjp", SnowClient.Environment.Production, null, null, null, true, "comments");
//		Assert.isNotNull(tid);
//		Thread.sleep(20000);
		JSONObject sta = sClient.checkCRTicketStatus("a3a1d2c2-4148-4dc1-a3be-99822923cc44");
//		Assert.isTrue(sta!=null && sta.getString("number").startsWith("CHG"));
//		Assert.isTrue(sta!=null && sta.getString("state").equalsIgnoreCase("Implement"));
//		Assert.isNotNull(sta);
//		boolean re = sClient.closeCRTicket(tid);
//		sta = sClient.checkCRTicketStatus(tid);
		Assert.isNotNull(sta);
		Assert.isTrue(sta!=null && sta.getString("state").equalsIgnoreCase("Closed"));
    	
    }

    
}
