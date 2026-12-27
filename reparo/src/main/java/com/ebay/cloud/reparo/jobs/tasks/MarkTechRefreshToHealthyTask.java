package com.ebay.cloud.reparo.jobs.tasks;

import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.domainconfig.DomainConfigConstants.DOMAIN;
import com.ebay.cloud.reparo.domainconfig.DomainConfigManager;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.messaging.MessagingManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.stateserver.StateServerUtil.RACKSTATUS;
import com.ebay.cloud.reparo.stateserver.StateUpdate;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

public class MarkTechRefreshToHealthyTask {

	private static final RollingTimer Task = RollingTimer.getTimer("JobsManager.markTechRefreshToHealthy", 
			"Initiates marking the rack and asset servers in the rack to Healthy state.");

	public static Entity describe() {
		return DescribeUtils.describeStage("MarkTechRefreshToHealthyTask", Entity.CMS_SERVICE,
				"Updates the healthState field in CMS for the rack and asset servers in the rack to Healthy state. " +
				"Call PHANTOM to enable C3 hypervisors in the rack.");
	}

	public boolean execute(JobContext ctx) {
		//for unit test only 
		//String testRack=PaasContext.getProperty("job.MarkTechRefreshToHealthyJob.testRack");
		//String testAsset=PaasContext.getProperty("job.MarkTechRefreshToHealthyJob.testAsset");

		RollingTimer rt = Task.copy();
		final JSONObject jsonResult = ctx.getJsonResult();
		final JSONObject jsonInput = ctx.getJsonInput();

		rt.start();
		jsonResult.put(JobConstants.STAGE, JobConstants.MARK_TECH_REFRESH_TO_HEALTHY);
		String rack = null;
		String reason = null;
		String ticket = null;
		String owner=null;

		if (jsonInput.containsKey(JobConstants.RACKID)) {
			rack = jsonInput.getString(JobConstants.RACKID);
		}
		if (jsonInput.containsKey(JobConstants.REASON)) {
			reason = jsonInput.getString(JobConstants.REASON);
		}
		if (jsonInput.containsKey(JobConstants.CR_TICKET)) {
			ticket = jsonInput.getString(JobConstants.CR_TICKET);
		}
		
		owner=ctx.getJobStateData().getOwner();
		boolean result=true;
		try {
			PaasResponse r = new PaasResponse("markhealthy", rack, null, null, null);
			if (StateServer.getInstance().isHealthy(r)) {
				ctx.changeJobData(JobStatusEnum.EXECUTING, "Reason: " + reason + (StringUtils.isBlank(ticket) ? "" : ". [Associated CR ticket: " + ticket + "]"));
				result=markRack(ctx,rack,owner);
				if (result){
					result=markAssets(ctx,rack,owner,reason);
				}
			}else{
				result =false;
				jsonResult.put(JobConstants.REASON, FaultReport.FAULT.CMS.toString());
				ctx.changeJobData(JobStatusEnum.EXECUTING, "CMS error");
			}

		} catch (Exception e) {
			String message = "Failure marking the rack in TechRefresh state.";
			LOG.ERROR(this, e, message);
			jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
			ctx.changeJobData(JobStatusEnum.EXECUTING, e, message);
			result= false;
		} finally {
			rt.stop();
		}
		return result;
	}

	private boolean markAssets(JobContext ctx, String rack, String owner,String reason) throws Exception {
		int enableSuccess = 0, enableFailed = 0;
		int markSuccess = 0, markFailed = 0;
		StringBuilder enableSuccessHvs = new StringBuilder();
		StringBuilder enableFailedHvs = new StringBuilder();
		StringBuilder markSuccessAssets = new StringBuilder();
		StringBuilder markFailedAssets = new StringBuilder();
		EntityResult assets = StateServer.getInstance().assets(rack.trim(), true, StateServer.SOURCE.DEFAULT);

		if (assets != null && assets.getResult() != null) {
			//Assets.assetExtensions(r.getSource(), assets);
			for (Entity asset : assets.getResult()) {
				String assetid=asset.getName();
				String rackid=asset.get(StateConstants.RACKID);
				String cos=asset.get(StateConstants.CLASS_OF_SERVICE);
				String healthStatus=asset.get(StateConstants.HEALTHSTATUS);
				//skip the one already marked
				if (! StateServerUtil.HEALTHSTATUS.Healthy.toString().equalsIgnoreCase(healthStatus)){
					EntityResult noderesult = StateServer.getInstance().nodeServerLogicalOnAsset(asset.getName(), StateServer.SOURCE.DEFAULT);
					final Entity nodeServer = (noderesult!=null)?noderesult.getFirst():null;
					boolean enableSucceed=true;
					boolean markSucceed=true;
					if(nodeServer != null) {
						String fqdn=nodeServer.get(StateConstants.FQDN);
						String ipaddress=nodeServer.get(StateConstants.IPADDRESS);
						String computeType=nodeServer.get(StateConstants.COMPUTETYPE);
						//c3
						if( DomainConfigManager.getInstance().isDomain(DOMAIN.C3HV,assetid)) {
							//enableSucceed=enableC3Hypervisor(ctx,assetid, rackid, cos, fqdn, fqdn, ipaddress, computeType, reason, owner);
							if (enableSucceed){
								enableSuccessHvs.append(assetid);
								enableSuccessHvs.append(",");
								enableSuccess++;
							}
						}
					}else {
						LOG.INFO(this, "No node server found for " + asset.getName());	
					}
					if (enableSucceed){
						markSucceed=markOneAsset(ctx,assetid,owner);
						if (markSucceed){
							markSuccessAssets.append(assetid);
							markSuccessAssets.append(", ");
							markSuccess++;
						}else{
							markFailedAssets.append(assetid);
							markFailedAssets.append(", ");
							markFailed++;
						}
					}else{
						enableFailedHvs.append(assetid);
						enableFailedHvs.append(",");
						enableFailed++;
					}

				}
			}
			StringBuffer buf=new StringBuffer();
			buf.append( "Successfully enabled " + enableSuccess +" C3 hypervisors.");
			buf.append("Failed enabling " + enableFailed +" C3 hypervisors.");
			buf.append("Successfully marked healthy for " + markSuccess +" assets.");
			buf.append("Failed marking techrefresh for " +markFailed + " assets: ");
			ctx.changeJobData(JobStatusEnum.EXECUTING,buf.toString());
			//log of details
			LOG.INFO(this, "Succesfully enabled: " + enableSuccessHvs.toString());
			LOG.INFO(this, "Failed enabling: " + enableFailedHvs.toString());
			LOG.INFO(this, "Succesfully marked healthy: " + markSuccessAssets.toString());
			LOG.INFO(this, "Failed marking healthy: " + markFailedAssets.toString());

			if (markFailed>0 || enableFailed > 0){
				return false;
			}else{
				return true;
			}
		} 
		return true;
	}

	private boolean markOneAsset(JobContext ctx,String assetid,String owner) {
		try {
			StateUpdate.setAssetFromTechrefreshToHealthy(assetid, owner);
			//if success do not log to overflow the job steps
			//ctx.changeJobData(JobStatusEnum.EXECUTING, "Successfully updated the health status for " +assetid);
			MessagingManager.getInstance().send(MessagingManager.CATEGORY.techrefresh, MessagingManager.TYPE.ASSET, 
					assetid, "Marked the asset server in Healthy state", owner);

		} catch (Exception ex) {
			LOG.ERROR(ex, "fail to mark asset to healthy: "+assetid);
			ctx.changeJobData(JobStatusEnum.EXECUTING, "Fail to update the health status for " +assetid);
			return false;
		}

		return true;
	}

	/*
	private boolean enableC3Hypervisor(JobContext ctx,String assetid, String rackid,
			String cos, String fqdn, String fqdn2, String ipaddress,
			String computeType, String reason, String owner) {
		//trigger job to disable it in c3
		EntityResponse r = new EntityResponse("MarkTechRefresh", fqdn, null, null, null);
		r.setUser(owner);
		try{
			JobsManager.getInstance().enableC3Hypervisor(r, assetid, rackid, cos, fqdn, fqdn, ipaddress, computeType, reason);
			if (r.getStatus().getStatusCode() == PaasStatus.OK) {
				String jobId=r.getId();
				ctx.changeJobData(JobStatusEnum.EXECUTING, "EnableC3Hypervisor job schedule with Job id:"+jobId);
				//check job finished status
				while (!JobsManager.getInstance().isJobDone(jobId)){
					Thread.sleep(6000);
				}
				if (JobsManager.getInstance().isJobDoneSuccessfully(jobId)){
					//if succeed do not log to overflow the job steps
					//ctx.changeJobData(JobStatusEnum.EXECUTING, "Successfully enabled C3 hypervisor:"+fqdn);
					MessagingManager.getInstance().send(MessagingManager.CATEGORY.techrefresh, MessagingManager.TYPE.SERVER, 
							fqdn, "Enable C3 hypervisor due to capacity crunch", owner);
				}else{
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Failed to enable C3 hypervisor:"+fqdn);
					return false;
				}

			}else{
				throw new Exception("error scheduling enable C3 hypervisor job");
			}
		}catch(Exception e){
			LOG.ERROR(e, "Failed to enable c3 hypervisor: "+fqdn);
			ctx.changeJobData(JobStatusEnum.EXECUTING, "Failed to enable C3 hypervisor:"+fqdn);
			return false;
		}
		return true;
	}*/


	private boolean markRack(JobContext ctx, String rack, String owner) throws Exception {
		//check rack is already marked or not
		EntityResult entityResult = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(), "rack:"+rack, 1, true);
		Entity rackEntity=null;
		if (entityResult !=null && entityResult.getTotalNum()>0){
			rackEntity=entityResult.getFirst();
		}
		if (rackEntity==null){
			ctx.changeJobData(JobStatusEnum.EXECUTING, "Fail to find rack:"+rack);
			return false;
		}else{
			if (RACKSTATUS.Healthy.toString().equalsIgnoreCase(rackEntity.get(StateConstants.RACKSTATUS))){
				ctx.changeJobData(JobStatusEnum.EXECUTING, "Rack in healthy state already: "+rack);
				return true;
			}
		}
		StateUpdate.setRackFromTechrefreshToHealthy(rack, owner);
		ctx.changeJobData(JobStatusEnum.EXECUTING, "Updated the health status of the rack " + rack + " to Healthy and the health detail to null");
		MessagingManager.getInstance().send(MessagingManager.CATEGORY.techrefresh, MessagingManager.TYPE.RACK, 
				rack, "Marked the rack in Healthy state", owner);
		return true;
	}
}