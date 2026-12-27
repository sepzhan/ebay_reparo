package unit.com.ebay.cloud.reparo.zabbix;

import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;

import com.ebay.cloud.reparo.zabbix.APIClient;

import unit.com.ebay.cloud.reparo.config.PaasContextInit;



public class APIClientTest {
	APIClient client;
	
	@Before
	public void init() throws Exception {
		PaasContextInit.init();
		client = new APIClient();
	}

	//@Test
	//disable this case as zabbix server down will always fail it and shouldn't based on third party dependency.  
	public void testAuth() throws Exception{
		String authid=client.zabbixAuth("test");
		Assert.assertNotNull(authid);
	}

}
