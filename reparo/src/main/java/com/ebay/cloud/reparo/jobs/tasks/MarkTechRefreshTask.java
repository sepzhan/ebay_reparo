package com.ebay.cloud.reparo.jobs.tasks;

import com.ebay.cloud.reparo.bm.management.PerformResponse;
import com.ebay.cloud.reparo.bm.management.tess.TessSetCordonRequest;
import com.ebay.cloud.reparo.snow.SnowClient;
import org.apache.commons.lang.StringUtils;

import net.sf.json.JSONObject;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.domainconfig.DomainConfigConstants.DOMAIN;
import com.ebay.cloud.reparo.domainconfig.DomainConfigManager;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.JobUtil;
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

public class MarkTechRefreshTask {

	private static final RollingTimer Task = RollingTimer.getTimer("JobsManager.markTechRefresh", 
			"Initiates marking the rack and asset servers in the rack to TechRefresh state.");

	public static Entity describe() {
		return DescribeUtils.describeStage("MarkTechRefreshTask", Entity.CMS_SERVICE,
				"Updates the healthState field in CMS for the rack and asset servers in the rack to TechRefresh state. ");
//				"Call PHANTOM to disable C3 hypervisors in the rack.");
	}

	public boolean execute(JobContext ctx) {
		//for unit test only 
		String testRack=PaasContext.getProperty("job.MarkTechRefreshJob.testRack");
		String testAsset=PaasContext.getProperty("job.MarkTechRefreshJob.testAsset");

		RollingTimer rt = Task.copy();
		final JSONObject jsonResult = ctx.getJsonResult();
		final JSONObject jsonInput = ctx.getJsonInput();

		rt.start();
		jsonResult.put(JobConstants.STAGE, JobConstants.MARK_TECH_REFRESH);
		String rack = null;
		String reason = null;
		String ticket = null;
		String errorCode = null;
		String owner=null;
		boolean markRackTechRefresh=false;
		boolean markEmptyAssetTechrefreshOnly=false;

		if (jsonInput.containsKey(JobConstants.RACKID)) {
			rack = jsonInput.getString(JobConstants.RACKID);
		}
		if (jsonInput.containsKey(JobConstants.REASON)) {
			reason = jsonInput.getString(JobConstants.REASON);
		}
		if (jsonInput.containsKey(JobConstants.CR_TICKET)) {
			ticket = jsonInput.getString(JobConstants.CR_TICKET);
		}
		if (jsonInput.containsKey(JobConstants.MARK_RACK_TECH_REFRESH)) {
			markRackTechRefresh = jsonInput.getBoolean(JobConstants.MARK_RACK_TECH_REFRESH);
		}
		
		if (jsonInput.containsKey(JobConstants.MARK_EMPTYASSET_TECHREFRESH_ONLY)) {
			markEmptyAssetTechrefreshOnly = jsonInput.getBoolean(JobConstants.MARK_EMPTYASSET_TECHREFRESH_ONLY);
		}
		
		
		
		errorCode = PaasContext.getProperty("phantom.offboard.false");
		owner=ctx.getJobStateData().getOwner();
		boolean result=true;
		try {
			PaasResponse r = new PaasResponse("marktechrefresh", rack, null, null, null);
			if (StateServer.getInstance().isHealthy(r)) {
				ctx.changeJobData(JobStatusEnum.EXECUTING, "Reason: " + reason + (StringUtils.isBlank(ticket) ? "" : ". [Associated CR ticket: " + ticket + "]"));
				result=markRack(ctx,rack,owner,testRack,markRackTechRefresh) ;
				if (result){
					result=markAssets(ctx,rack,owner,reason, ticket,errorCode,testAsset,markEmptyAssetTechrefreshOnly);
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

	private boolean markAssets(JobContext ctx, String rack, String owner,String reason, String ticket, String errorCode,String testAsset,boolean markEmptyAssetTechrefreshOnly) throws Exception {
		int disableSuccess = 0, disableFailed = 0;
		int markSuccess = 0, markFailed = 0;
		StringBuilder disableSuccessTess = new StringBuilder();
		StringBuilder disableFailedTess = new StringBuilder();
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
				boolean isAssetEmpty=false;
				//update capacity state and substate in snow
				String requester = StringUtils.isNotBlank(owner) ? owner : "MarkTechRefreshTask";
				String updateReason = "requester: " + JobUtil.getRequesterWithJobSource(requester, ctx)
						+ "; reason: " + (StringUtils.isNotBlank(reason) ? reason : "Mark asset TechRefresh during rack operation");
				SnowClient.getService().updateWCState(assetid, null, "TechRefresh", updateReason);
				//skip the one already marked
				if (! StateServerUtil.HEALTHSTATUS.SeeDetail.toString().equalsIgnoreCase(healthStatus) && (testAsset==null || assetid.equals(testAsset))){
					EntityResult noderesult = StateServer.getInstance().nodeServerLogicalOnAsset(asset.getName(), StateServer.SOURCE.DEFAULT);
					final Entity nodeServer = (noderesult!=null)?noderesult.getFirst():null;
					boolean disableSucceed=true;
					boolean markSucceed=true;
					boolean rnpci = false;
					if(nodeServer != null) {
						String fqdn=nodeServer.get(StateConstants.FQDN);
						String ipaddress=nodeServer.get(StateConstants.IPADDRESS);
						String computeType=nodeServer.get(StateConstants.COMPUTETYPE);
						//get osprofile
						String osprofile = nodeServer.contains(StateConstants.OSCOMPUTEPROFILE) ? nodeServer.get(StateConstants.OSCOMPUTEPROFILE) : null;
						if (StringUtils.containsIgnoreCase(osprofile, "nova-compute-xenial-rnpci")) {
							rnpci = true;
						}
						boolean isTess=StringUtils.equals(StateConstants.COMPUTETYPE_TESS, computeType);
						if (isTess) {
							TessSetCordonRequest setMWRequest = new TessSetCordonRequest(assetid, ticket);
							PerformResponse resp = setMWRequest.perform();
							if (!resp.getStatus()) {
								disableSucceed = false;
								LOG.INFO(this, "Failed to cordon the Tess node: " + assetid);
							} else {
								disableSuccessTess.append(assetid);
								disableSuccessTess.append(",");
								disableSuccess++;
							}
							//check in cms
							//if it has vms on it
							EntityResult vmr = StateServer.getInstance().virtualMachinesOnServer(fqdn,
									StateServer.SOURCE.DEFAULT);
							if (vmr != null && vmr.getTotalNum() > 0) {
								isAssetEmpty=false;
							}else{
								isAssetEmpty=true;
							}
						} else {
							isAssetEmpty=false;
						}
//						boolean isStratusESX=StringUtils.equals(StateConstants.COMPUTETYPE_ESX, computeType);
//						boolean isC3KVM=StringUtils.equals(StateConstants.COMPUTETYPE_OPENSTRATUS, computeType);
//						if (isStratusESX || isC3KVM ){
//							//check in cms
//							//if it has vms on it
//							EntityResult vmr = StateServer.getInstance().virtualMachinesOnServer(fqdn,
//									StateServer.SOURCE.DEFAULT);
//							if (vmr != null && vmr.getTotalNum() > 0) {
//								isAssetEmpty=false;
//							}else{
//								isAssetEmpty=true;
//							}
//
//						}else{
//							isAssetEmpty=false;
//						}
//
//						//c3 and osprofile is not rnpci/pci
//						if(isC3KVM && (isAssetEmpty || !markEmptyAssetTechrefreshOnly) && !rnpci) {
//							disableSucceed=disableC3Hypervisor(ctx,assetid, rackid, cos, fqdn, fqdn, ipaddress, computeType, reason, ticket, errorCode,owner);
//							if (disableSucceed){
//								disableSuccessHvs.append(assetid);
//								disableSuccessHvs.append(",");
//								disableSuccess++;
//							}
//						}
					}else {
						LOG.INFO(this, "No node server found for " + asset.getName());	
						isAssetEmpty=true;
					}
					if (disableSucceed && !rnpci){
						if (isAssetEmpty || !markEmptyAssetTechrefreshOnly){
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
						}
					}else{
//						disableFailedHvs.append(assetid);
//						disableFailedHvs.append(",");
						disableFailedTess.append(assetid);
						disableFailedTess.append(",");
						disableFailed++;
					}
				}
			}
			StringBuffer buf=new StringBuffer();
			buf.append( "Succeed disabled " + disableSuccess +" Tess cordon.");
			buf.append("Failed disabling " + disableFailed +" Tess cordon.");
			buf.append("Succeed marked techrefresh for " + markSuccess +" assets.");
			buf.append("Failed marking techrefresh for " +markFailed + " assets: ");
			ctx.changeJobData(JobStatusEnum.EXECUTING,buf.toString());

			if (markFailed>0 || disableFailed > 0){
				return false;
			}else{
				return true;
			}
		} 
		return true;
	}

	private boolean markOneAsset(JobContext ctx,String assetid,String owner) {
		try {
			StateUpdate.setAssetForTechrefresh(assetid, owner);
		} catch (Exception ex) {
			String msg=ex.getMessage();
			if (msg!=null && (msg.indexOf("Asset not found")>=0 || msg.indexOf("AssetServer not found")>=0)){
				//asset server is deleted already, do nothing	
				LOG.INFO(this,"no asset server found for asset: "+assetid);
				return true;
			}else{
				LOG.ERROR(ex, "fail to mark asset to techrefresh: "+assetid);
				ctx.changeJobData(JobStatusEnum.EXECUTING, "Fail to update the health status for " +assetid);
				return false;
			}
		}
		//if success do not log to overflow the job steps
		//ctx.changeJobData(JobStatusEnum.EXECUTING, "Successfully updated the health status for " +assetid);
		MessagingManager.getInstance().send(MessagingManager.CATEGORY.techrefresh, MessagingManager.TYPE.ASSET, 
				assetid, "Marked the asset server in TechRefresh state", owner);

		return true;
	}

//	private boolean disableC3Hypervisor(JobContext ctx,String assetid, String rackid,
//			String cos, String fqdn, String fqdn2, String ipaddress,
//			String computeType, String reason, String ticket,
//			String errorCode,String owner) {
//		//trigger job to disable it in c3
//		EntityResponse r = new EntityResponse("MarkTechRefresh", fqdn, null, null, null);
//		r.setUser(owner);
//		try{
//			JobsManager.getInstance().disableC3Hypervisor(r, assetid, rackid, cos, fqdn, fqdn, ipaddress, computeType, reason, ticket, errorCode, true);
//			if (r.getStatus().getStatusCode() == PaasStatus.OK) {
//				String jobId=r.getId();
//				ctx.changeJobData(JobStatusEnum.EXECUTING, "DisableC3Hypervisor job schedule with Job id:"+jobId);
//				//check job finished status
//				while (!JobsManager.getInstance().isJobDone(jobId)){
//					Thread.sleep(6000);
//				}
//				if (JobsManager.getInstance().isJobDoneSuccessfully(jobId)){
//					//if succeed do not log to overflow the job steps
//					//ctx.changeJobData(JobStatusEnum.EXECUTING, "Successfully disabled C3 hypervisor:"+fqdn);
//					MessagingManager.getInstance().send(MessagingManager.CATEGORY.techrefresh, MessagingManager.TYPE.SERVER,
//							fqdn, "Disable C3 hypervisor for TechRefresh", owner);
//				}else{
//					ctx.changeJobData(JobStatusEnum.EXECUTING, "Fail to disable C3 hypervisor:"+fqdn);
//					return false;
//				}
//
//			}else{
//				throw new Exception("error schedule disable C3 hypervisor job");
//			}
//		}catch(Exception e){
//			LOG.ERROR(e, "fail to disable c3 hypervisor: "+fqdn);
//			ctx.changeJobData(JobStatusEnum.EXECUTING, "Fail to disable C3 hypervisor:"+fqdn);
//			return false;
//		}
//		return true;
//	}


	private boolean markRack(JobContext ctx, String rack, String owner,String testRack,boolean markRack) throws Exception {
		if (!markRack){
			//do noting 
			return true;
		}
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
			if (RACKSTATUS.SeeDetail.toString().equalsIgnoreCase(rackEntity.get(StateConstants.RACKSTATUS))){
				ctx.changeJobData(JobStatusEnum.EXECUTING, "Rack in techrefresh already: "+rack);
				return true;
			}
		}
		if (testRack==null || testRack.equals(rack)){
			StateUpdate.setRackForTechrefresh(rack, owner);
			ctx.changeJobData(JobStatusEnum.EXECUTING, "Updated the health status of the rack " + rack + " to SeeDetail and the health detail to TechRefresh");
			MessagingManager.getInstance().send(MessagingManager.CATEGORY.techrefresh, MessagingManager.TYPE.RACK, 
					rack, "Marked the rack in TechRefresh state", owner);
		}
		return true;
	}
}