package unit.com.ebay.cloud.reparo.jobs;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

import org.apache.commons.io.IOUtils;
import org.junit.Before;
import org.junit.Test;
import org.mockito.Mockito;

import com.ebay.cloud.cms.typsafe.entity.ICMSEntity;
import com.ebay.cloud.cms.typsafe.service.CMSClientContext;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.cms.CMSClient;
import com.ebay.cloud.reparo.cms.CMSManager;
import unit.com.ebay.cloud.reparo.config.PaasContextInit;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.messaging.MessagingManager;
import com.ebay.cloud.reparo.multisku.SKUManager;
import com.ebay.cloud.reparo.scheduler.JobId;
import com.ebay.cloud.reparo.scheduler.JobStatusDetails;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.trace.TraceAndSnowService;
import com.ebay.cloud.v1.common.types.ExecutionStatus;

public class RegisterAssetFlowTest {
	private StateServer stateServer;
	private MessagingManager messagingManager;
	private IndexManager indexManager;
	private CMSClient client;
	private TraceAndSnowService traceService;
	private SKUManager skuManager;
	
	@Before
	public void init() throws Exception {
		PaasContextInit.init();
		JobsManagerInit.init();
		
		this.initStateServer();
		this.initMessagingManager();
		this.initIndexManager();
		this.initCMSClient();
		this.initTraceService();
		this.initSKUManager();
	}
	
	private void initSKUManager() {
		this.skuManager = Mockito.spy(new SKUManager());
		SKUManager.setInstance(this.skuManager);
	}
	
	private void initStateServer() {
		stateServer = Mockito.spy(new StateServer());
		StateServer.setInstance(stateServer);
	}
	
	private void initMessagingManager() throws Exception {
		messagingManager = Mockito.spy(new MessagingManager());
		MessagingManager.setInstance(messagingManager);
	}
	
	private void initIndexManager() throws Exception {
		indexManager = Mockito.spy(new IndexManager());
		IndexManager.setInstance(indexManager);
	}
	
	private void initCMSClient() throws Exception {
		this.client = Mockito.mock(CMSClient.class);
		CMSManager.setCMSClient(this.client);
	}
	
	private void initTraceService() {
		this.traceService = Mockito.mock(TraceAndSnowService.class);
		TraceAndSnowService.setService(traceService);
	}
	
	private boolean isJobCompleted(ExecutionStatus status) {
		return ExecutionStatus.COMPLETED == status || ExecutionStatus.CANCEL_IN_PROGRESS == status || ExecutionStatus.CANCELLED == status || ExecutionStatus.FAILED == status;
	}
	
	//@Test
	public void testRegisterAssetFlow() throws Exception {
		//initial variables
		String rackId = "SLC:SLC01:02-001:18:20";
		String assetId = "ASSET00225289";
		String reservedResource = "reservedResource";
		String resourceCapability = "{\"cos\"=[\"Production\", \"Infrastructure\", \"Pre-Production\"]}";
		String skuName = "skuName";
		InputStream is = RegisterAssetFlowTest.class.getClassLoader().getResourceAsStream("test_payload.yaml");
		String payload = IOUtils.toString(is);
		boolean moveToIronic = false;
		
		//mock get assets
		List<Entity> assets = new ArrayList<Entity>();
		Entity asset = new Entity("service", "type", assetId);
		asset.set(StateConstants.RACKID, rackId);
		asset.set(StateConstants.SERIAL, "USE421062N");
		asset.set(StateConstants.SKU, skuName);
		assets.add(asset);
		
		EntityResult assetResult = new EntityResult(assets, assets.size());
		Mockito.when(stateServer.asset(Mockito.anyString(), Mockito.anyString(), Mockito.any(StateServer.SOURCE.class))).thenReturn(assetResult);
		
		//mock sku entity
		List<Entity> skus = new ArrayList<Entity>();
		Entity sku = new Entity("service", "type", skuName);
		sku.set(StateConstants.NIC_SPEEDS, "{\"nic1\"=\"unknown\", \"nic2\"=\"unknown\", \"nic3\"=\"10000Mb/s\", \"nic4\"=\"unknown\"}");
		sku.set(StateConstants.BIOS_VERSIONS, "{\"latestversion\"=\"P75\", \"versions\"=\"P75\"}");
		sku.set(StateConstants.BMC_VERSIONS, "{\"latestversion\"=\"1.20\", \"versions\"=\"1.20\"}");
		skus.add(sku);
		
		EntityResult skuResult = new EntityResult(skus, skus.size());
		Mockito.when(this.skuManager.loadSKUInfo(Mockito.anyBoolean())).thenReturn(skuResult);
		
		//mock reserved resource
		Entity rrEntity = new Entity("service", "type", "reservedResource");
		Mockito.when(stateServer.reservedResourceOnAsset(Mockito.anyString(), Mockito.any(StateServer.SOURCE.class))).thenReturn(rrEntity);
		
		//mock cms entity
		ICMSEntity cmsEntity = Mockito.mock(ICMSEntity.class);
		Mockito.when(this.client.getSingleEntity(Mockito.anyString(), Mockito.any(CMSClientContext.class))).thenReturn(cmsEntity);
		
		//start flow
		EntityResponse r = new EntityResponse("register_asset", assetId, null, null, null);
		JobsManager.getInstance().registerAsset(r, rackId, assetId, reservedResource, resourceCapability, payload, moveToIronic,false,false);
		String jobId = r.getId();
		JobId jobIdObj = JobId.createFromString(jobId);
		
		//monitor status
		ExecutionStatus status = null;
		JobStatusDetails details = null;
		String lastMessage = null;
		while(true) {
			details = JobsManager.getInstance().getJobDetails(jobIdObj, SchedulerManager.StatusDetailLevel.ALL);
			String message = details.getStatus().name() + ":" + details.getStatusMsg();
			if(!message.equals(lastMessage)) {
				System.out.println(message);
				lastMessage = message;
			}
			
			status = JobsManager.getInstance().getJobExecStatus(jobId);
			if(this.isJobCompleted(status)) {
				break;
			}
			
			Thread.sleep(1000);
		}
		
		//verify
	}
}