package unit.com.ebay.cloud.reparo.domainconfig;

import static org.mockito.Matchers.anyString;
import static org.mockito.Matchers.any;

import java.io.InputStream;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;

import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;
import org.mockito.Mockito;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.domainconfig.*;

import unit.com.ebay.cloud.reparo.config.PaasContextInit;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.index.SearchIndex;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.util.EntityUtil;


public class DomainConfigManagerTest {

	@Before
	public void init() throws Exception {
		//PaasContextInit.init();
		
	}
	
	@Test
	public void getDomainConfigOptions() {
		Collection<DomainConfigOption> options = DomainConfigManager.getInstance().getDomainConfigOptions();
		Assert.assertTrue(!options.isEmpty());
	}

	@Test
	public void testFindDomainForAsset() {
		IndexManager client = Mockito.mock(IndexManager.class);		
		IndexManager.setInstance(client);
		SearchIndex index = Mockito.mock(SearchIndex.class);
	
		StateServer stateServer = Mockito.mock(StateServer.class);
		StateServer.setInstance(stateServer);
		
		
		Map<String, Entity> mapAssets = loadMockObjects("/test_domainconfig.json","assetid");
		Map<String, Entity> mapNodeServers = loadMockObjects("/test_domainconfig_nodeservers.json","assetid");
		

		Mockito.when(client.getIndex(anyString(), anyString())).thenReturn(index);

		DomainConfigManager dcm = DomainConfigManager.getInstance();
		
		Entity mockRR = new Entity("CMS", "ReservedResources", "RR-Hadoop");
		mockRR.set("resourceId", "RR-Hadoop");
		for(String assetId:mapAssets.keySet()){
			//Entity asset = mapAssets.get(assetId);
			
			Mockito.when(stateServer.reservedResourceOnAsset(anyString(), any(StateServer.SOURCE.class))).thenReturn(mockRR);
			
			Entity server = mapNodeServers.get(assetId);
			
			Mockito.when(stateServer.nodeServerLogicalOnAsset(anyString(), any(StateServer.SOURCE.class)))
				.thenReturn(new EntityResult(server));
			
			//test target function 
			Domain domain = dcm.findDomain(assetId);
			
			Assert.assertEquals("Hadoop",domain.getName());
		}
	}
	@Test
	public void testFindDomainByRR(){
	    DomainConfigManager dcm = DomainConfigManager.getInstance();
	    
	    Domain domain = dcm.findDomainbyRR("RR-Hadoop");
	    Assert.assertEquals("Hadoop",domain.getName());
	    
	    domain = dcm.findDomainbyRR(null);
        Assert.assertEquals(dcm.getDefaultDomain(),domain);
        domain = dcm.findDomainbyRR("RR-DONOTEXIST");
        Assert.assertEquals(dcm.getDefaultDomain(),domain);
	}
	
	private Map<String, Entity> loadMockObjects(String file, String keyName) {
		InputStream jsonAssets = DomainConfigManagerTest.class.getResourceAsStream(file);
		EntityResult poolAssets = (EntityResult) EntityUtil.jsonLoad(jsonAssets);
		Map<String,Entity> map = new HashMap<>();
		for(Entity en: poolAssets.getResult())
			map.put(en.get(keyName), en);
		return map;
	}
}
