package com.ebay.cloud.reparo.jobs.tasks;

import java.util.Date;
import java.util.Stack;

import org.apache.commons.lang.StringUtils;
import org.codehaus.jackson.map.ObjectMapper;

import net.sf.json.JSONObject;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.ipmi.BMC;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.snow.SnowTools;
import com.ebay.cloud.reparo.snow.service.TraceAndSnowService;
import com.ebay.cloud.reparo.snow.validation.TicketPriority;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

public class RunFixNodeLomTask {

	public static final int TIMEOUT = PaasContext.getIntProperty("iaas.fixnodelom.timeout", 60) * 60;
	private static final RollingTimer Task = RollingTimer.getTimer(
			"JobsManager.FixFaultyLomRecursive", "Run fix node lom job for each asset in the chain of conflicting assets in LIFO order");

	public static Entity describe() {
		return DescribeUtils.describeStage("RunFixNodeLomTask",
            Entity.CMS_SERVICE,
            "Run fix node lom job for each asset in the chain of conflicting assets in LIFO order");
	}

	public boolean execute(JobContext ctx) throws Exception{

		RollingTimer rt = Task.copy();
		final JSONObject jsonResult = ctx.getJsonResult();
		
		
		try {

            jsonResult.put(JobConstants.ACTIVATE_TIME, (new Date()).getTime() / 1000);
            jsonResult.put(JobConstants.VALIDATE_IAAS_JOB_TIME, TIMEOUT);
            jsonResult.put(JobConstants.JOB_TYPE, "FixNodeLom");
			
			rt.start();
			
		Stack<String> faultyAssets = null;// (Stack)jsonResult.get("listOfAssets");
		if(jsonResult.containsKey("listOfAssets")){
			faultyAssets = new ObjectMapper().readValue(jsonResult.get("listOfAssets").toString(), Stack.class);
		}
		
		if(faultyAssets  == null){
			jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
			ctx.setResult(jsonResult);
			LOG.ERROR(this, "Failed launching fix node lom jobs - faulty asset list empty or not available");
			ctx.changeJobData(JobStatusEnum.ERROR, "Failed launching fix node lom jobs - faulty asset list " +
					"empty or not available");
			return false;
		}
		
		if (faultyAssets.size()>0) {
			String assetid = null;
			String dhcpLomIp = null;
			EntityResult assetResult = null;
			Entity assetEntity = null;
			BMC assetBMC  = null;
			
			while (StringUtils.isBlank(dhcpLomIp)){
				if (faultyAssets.size() == 0){
					ctx.changeJobData(JobStatusEnum.ERROR, "No more assets available to fix in the chain.");
			        ctx.setResult(jsonResult);
			        return true;
				}
				assetid = faultyAssets.pop();
				
				//Kick of fix node lom job for this asset
				 String rackid = StateServer.getInstance().rackOnAsset(assetid);
				 assetResult = StateServer.getInstance().asset(rackid, assetid, SOURCE.DEFAULT);
				 assetEntity = (assetResult == null || assetResult.getTotalNum() != 1)?null:assetResult.getSingle();
				
				 assetBMC = new BMC(StateServer.getInstance().rackOnAsset(assetid), assetid,
						 assetEntity.get(StateConstants.MANUFACTURER),
						 assetEntity.get(StateConstants.MAC),
						 assetEntity.get(StateConstants.ETHMAC),
		                 null, null, null);
				 dhcpLomIp = assetBMC.ospLookupIP(assetEntity.get(StateConstants.MAC));
				 if (StringUtils.isNotBlank(dhcpLomIp)) {
					 break;
				 }
				//This asset does not have a lom ip
				 //Delete its CMS model and open up a ticket
				 //Continue fixing other assets in chain
				if (!this.removeDependency(assetEntity, ctx.getJobStateData().getOwner(), ctx)){
					ctx.changeJobData(JobStatusEnum.ERROR, " Failed cleaning up lomip/fqdn form CMS/DNS for asset: "+assetid);
				}
			}

			 EntityResponse r = new EntityResponse("faultyNodeLomRecursive",
						assetid, null, null, null);
			 r.setUser(ctx.getJobStateData().getOwner());
			 JobsManager.getInstance().fixFaultyLom(r, assetid, StateServer.getInstance().rackOnAsset(assetid), assetid, dhcpLomIp, 
						assetEntity.get(StateConstants.CLASS_OF_SERVICE), assetEntity.get(StateConstants.MANUFACTURER), assetEntity.get(StateConstants.MAC), assetEntity.get(StateConstants.ETHMAC));
		       
				if(StringUtils.containsIgnoreCase(r.getId(), "Job")){
					jsonResult.put(JobConstants.JOBID, r.getId());
					jsonResult.put("listOfAssets", faultyAssets);
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Launched fix node lom for the asset: "+assetid);
			        ctx.setResult(jsonResult);
				} else {
					jsonResult.put("listOfAssets", faultyAssets);
					ctx.changeJobData(JobStatusEnum.ERROR, "Failed launching fix node lom job for the asset: "+assetid+" "+r.getStatus().getMessage());
			        ctx.setResult(jsonResult);
				}
		} else {
			ctx.changeJobData(JobStatusEnum.EXECUTING, "Completed fix node lom on all the assets");
			jsonResult.put("listOfAssets", faultyAssets);
			jsonResult.remove(JobConstants.JOBID);
	        ctx.setResult(jsonResult);
		}
		
			return true;
		} catch (Exception e) {
			jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
			ctx.setResult(jsonResult);
			LOG.ERROR(this, e, "Failed launching a fix node lom job: " + ctx.getJobId().toString());
			ctx.changeJobData(JobStatusEnum.ERROR, e, "Failed launching a fix nodelom job");
			return false;
		} finally {

			rt.stop();
		}

	}
	
	/*
	 * Break the chain of assets by removing its model from CMS/DNS for this asset 
	 * so that the job can continue fixing assets upstream.
	 * Asset which does not have a dhcp lom ip should be the input - the last asset in the chain
	 */
	public boolean removeDependency(Entity asset, String user, JobContext ctx){
		try{
			 DownGradeLomObjectTask dt = new DownGradeLomObjectTask();
			 String rackid = asset.get(StateConstants.RACKID);
			 String assetid = asset.getName();
			 if (dt.downgradeNodeLomSimple(rackid, assetid, user)){
				 LOG.INFO(this, "Downgrade succesful");
				 if(ctx != null) {
					 ctx.changeJobData(JobStatusEnum.EXECUTING, "Succesfully cleaned up lomip/fqdn form CMS/DNS for asset: "+asset.getName()+". Open up a breakfix ticket.");
				 }
				 try{
					 if (PaasContext.getBooleanProperty("fixnodelom.ticket.enable", false)){
						 
						 String description = "Asset does not have dhcp lom ip - Perform a complete power-cycle/reseat";
							
						 	String extraInfo = SnowTools.addExtraInfoForSASRVTikcet(assetid, rackid);
							description = description + "\n" + extraInfo;
							
							TraceAndSnowService.getService().createSASRV(rackid, assetid, asset.get(StateConstants.ASSETID), asset.get(StateConstants.IP), 
									 asset.get(StateConstants.CLASS_OF_SERVICE),  asset.get(StateConstants.RESERVED_RESOURCE), 
									 "Remediation (user "+user+") RACK:"+rackid+" "+assetid+" Asset does not have dhcp lom ip - Perform a complete power-cycle/reseat", 
									 description, "SASRVTICKET", "ILOM", null, "LOMIP", user, null, null, TicketPriority.STANDARD);
							
					 }
				 }catch(Exception e){
					 LOG.ERROR(this, "Failed opening ticket for asset: "+assetid);
				 }
				 return true;
			 }
		} catch(Exception e){
			LOG.ERROR(this, e.getMessage());
		}
		return false;
	}
}
