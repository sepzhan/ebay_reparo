package unit.com.ebay.cloud.reparo.jobs;

import java.util.ArrayList;
import java.util.List;

import org.junit.Before;
import org.junit.runner.RunWith;
import org.mockito.BDDMockito;
import org.mockito.Mockito;
import org.mockito.invocation.InvocationOnMock;
import org.mockito.stubbing.Answer;
import org.powermock.api.mockito.PowerMockito;
import org.powermock.core.classloader.annotations.PrepareForTest;
import org.powermock.modules.junit4.PowerMockRunner;

import com.ebay.cloud.cms.typsafe.entity.ICMSEntity;
import com.ebay.cloud.cms.typsafe.service.CMSClientContext;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.cms.CMSClient;
import com.ebay.cloud.reparo.cms.CMSManager;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.jobs.bootstrap.ValidateRackProfile;
import com.ebay.cloud.reparo.messaging.MessagingManager;
import com.ebay.cloud.reparo.scheduler.JobId;
import com.ebay.cloud.reparo.scheduler.JobStatusDetails;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.trace.TraceAndSnowService;
import com.ebay.cloud.v1.common.types.ExecutionStatus;
import com.ebay.cloud.v1.common.types.JobStatus;

import junit.framework.Assert;
import unit.com.ebay.cloud.reparo.config.PaasContextInit;

@RunWith(PowerMockRunner.class)
@PrepareForTest({
	ValidateRackProfile.class,
	})
public class BootstrapFlowTest {
	private StateServer stateServer;
	private MessagingManager messagingManager;
	private IndexManager indexManager;
	private CMSClient client;
	private TraceAndSnowService traceService;
	
	@Before
	public void init() throws Exception {
		PaasContextInit.init();
		JobsManagerInit.init();
		
		this.initStateServer();
		this.initMessagingManager();
		this.initIndexManager();
		this.initCMSClient();
		this.initTraceService();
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
	public void testBootstrapFlow() throws Exception {
		//initial variables
		String id = "SLC:SLC01:02-001:18:20";
		String rackId = "SLC:SLC01:02-001:18:20";
		String assetId = "assetId";
		String ticketId = "ticketId";
		String profile = "m2";
		String reservedResource = "reservedResource";
		String resourceCapability = "resourceCapability";
		String bootstrapPassCriteria = "50";
		boolean skipCreateCompute = true;
		boolean validateRack = false;
		
		//mock get assets
		List<Entity> assets = new ArrayList<Entity>();
		Entity asset = new Entity("service", "type", assetId);
		asset.set(StateConstants.RACKID, rackId);
		assets.add(asset);
		
		EntityResult assetResult = new EntityResult(assets, assets.size());
		Mockito.when(stateServer.assets(rackId, true, StateServer.SOURCE.DEFAULT)).thenReturn(assetResult);
		
		//mock get rack
		List<Entity> racks = new ArrayList<Entity>();
		Entity rack = new Entity("service", "type", rackId);
		rack.set(StateConstants.RACKID, rackId);
		rack.set(StateConstants.ID, rackId);
		racks.add(rack);
		
		EntityResult rackResult = new EntityResult(racks, racks.size());
		Mockito.when(stateServer.rack(rackId, true, StateServer.SOURCE.DEFAULT)).thenReturn(rackResult);
		
		//skip rack validation
		PowerMockito.mockStatic(ValidateRackProfile.class);
		BDDMockito.given(ValidateRackProfile.validateRackProfile(BDDMockito.anyString(), BDDMockito.anyString(), BDDMockito.any(JobContext.class))).willReturn(true);
		
		//mock register asset job
		Mockito.doNothing().when(JobsManager.getInstance()).registerAsset(Mockito.any(PaasResponse.class), Mockito.anyString(), Mockito.anyString(), Mockito.anyString(), Mockito.anyString(), Mockito.anyString(), Mockito.anyBoolean(),Mockito.anyBoolean(),Mockito.anyBoolean());
		
		//start flow
		EntityResponse r = new EntityResponse("bootstrap", id, null, null, null);
		JobsManager.getInstance().bootstrap(r, rackId, ticketId, profile, reservedResource, resourceCapability, bootstrapPassCriteria, skipCreateCompute, validateRack, false, false);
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
		Mockito.verify(JobsManager.getInstance()).registerAsset(Mockito.any(PaasResponse.class), Mockito.anyString(), Mockito.anyString(), Mockito.anyString(), Mockito.anyString(), Mockito.anyString(), Mockito.anyBoolean(),Mockito.anyBoolean(),Mockito.anyBoolean());
	}

	@SuppressWarnings("rawtypes")
	//@Test
	public void testBootstrapFlowCompleted() throws Exception {
		//initial variables
		String id = "SLC:SLC01:02-001:18:20";
		String rackId = "SLC:SLC01:02-001:18:20";
		String assetId = "assetId";
		String ticketId = "ticketId";
		String profile = "m2";
		String reservedResource = "reservedResource";
		String resourceCapability = "resourceCapability";
		String bootstrapPassCriteria = "50";
		boolean skipCreateCompute = true;
		boolean validateRack = false;
		
		//mock get assets
		List<Entity> assets = new ArrayList<Entity>();
		final Entity asset = new Entity("service", "type", assetId);
		asset.set(StateConstants.RACKID, rackId);
		assets.add(asset);
		
		EntityResult assetResult = new EntityResult(assets, assets.size());
		Mockito.when(stateServer.assets(rackId, true, StateServer.SOURCE.DEFAULT)).thenReturn(assetResult);
		
		//mock get rack
		List<Entity> racks = new ArrayList<Entity>();
		Entity rack = new Entity("service", "type", rackId);
		rack.set(StateConstants.RACKID, rackId);
		rack.set(StateConstants.ID, rackId);
		racks.add(rack);
		
		EntityResult rackResult = new EntityResult(racks, racks.size());
		Mockito.when(stateServer.rack(rackId, true, StateServer.SOURCE.DEFAULT)).thenReturn(rackResult);
		
		//skip rack validation
		PowerMockito.mockStatic(ValidateRackProfile.class);
		BDDMockito.given(ValidateRackProfile.validateRackProfile(BDDMockito.anyString(), BDDMockito.anyString(), BDDMockito.any(JobContext.class))).willReturn(true);
		
		//mock register asset job
		final JobId childJobIdObj = new JobId("group", "reparo", "clustername");
		Mockito.doAnswer(new Answer(){

			@Override
			public Object answer(InvocationOnMock invocation) throws Throwable {
				Object [] args = invocation.getArguments();
				PaasResponse r = (PaasResponse) args[0];
				r.setId(childJobIdObj.toString());
				
				asset.set(JobConstants.FAULTDOMAIN, "faultdomain");
				asset.set(JobConstants.HEALTHSTATUS, "Healthy");
				return null;
			}
			
		}).when(JobsManager.getInstance()).registerAsset(Mockito.any(PaasResponse.class), Mockito.anyString(), Mockito.anyString(), Mockito.anyString(), Mockito.anyString(), Mockito.anyString(), Mockito.anyBoolean(),Mockito.anyBoolean(),Mockito.anyBoolean());
		
		//return successful job status
		JobStatus jobStatus = new JobStatus();
		jobStatus.setExecutionStatus(ExecutionStatus.COMPLETED);
		jobStatus.setResult("test result");
		Mockito.when(JobsManager.getInstance().details(childJobIdObj.toString(), SchedulerManager.StatusDetailLevel.ALL, 0, 0)).thenReturn(jobStatus);
		
		//mock cms client
		ICMSEntity cmsEntity = Mockito.mock(ICMSEntity.class);
		Mockito.when(this.client.getSingleEntity(Mockito.anyString(), Mockito.any(CMSClientContext.class))).thenReturn(cmsEntity);
		Mockito.doNothing().when(this.client).updateEntity(Mockito.any(ICMSEntity.class), Mockito.any(CMSClientContext.class));
		
		//mock trace service
		Mockito.when(this.traceService.closeTicket(Mockito.anyString(), Mockito.anyString(),null)).thenReturn(true);
		
		//start flow
		EntityResponse r = new EntityResponse("bootstrap", id, null, null, null);
		JobsManager.getInstance().bootstrap(r, rackId, ticketId, profile, reservedResource, resourceCapability, bootstrapPassCriteria, skipCreateCompute, validateRack, false, false);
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
		Mockito.verify(JobsManager.getInstance()).registerAsset(Mockito.any(PaasResponse.class), Mockito.anyString(), Mockito.anyString(), Mockito.anyString(), Mockito.anyString(), Mockito.anyString(), Mockito.anyBoolean(),Mockito.anyBoolean(),Mockito.anyBoolean());
		Assert.assertTrue(ExecutionStatus.COMPLETED == status);
	}
}
