package com.ebay.cloud.reparo.jobs.tasks;

import org.apache.commons.lang.StringUtils;
import org.apache.commons.lang.Validate;

import com.ebay.cloud.reparo.api.Assets;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.domainconfig.Domain;
import com.ebay.cloud.reparo.domainconfig.DomainConfig;
import com.ebay.cloud.reparo.domainconfig.DomainConfigConstants;
import com.ebay.cloud.reparo.domainconfig.DomainConfigManager;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

import net.sf.json.JSONObject;

public class RunFAJValidationJobTask {
	public static final String TASK_NAME = RunFAJValidationJobTask.class.getName();	
	private static final RollingTimer Task = RollingTimer.getTimer(
			"JobsManager." + TASK_NAME, "Schedule a FAJ job as child job");

	public static Entity describe() {
		return DescribeUtils.describeStage(TASK_NAME, Entity.INDEX_SERVICE, "Schedule a FAJ job as child job");
	}


	public boolean execute(JobContext ctx, boolean preserveData, boolean extended, String clean) throws Exception{

		RollingTimer rt = Task.copy();
		final JSONObject jsonInput = ctx.getJsonInput();
		final JSONObject jsonResult = ctx.getJsonResult();
		
		if(Boolean.parseBoolean(PaasContext.getProperty("hw.diagnostic.dryrun", "true"))) {
		    ctx.changeJobData(JobStatusEnum.EXECUTING, "dryrun, skip hw diagnostic check");
		    return true;
		} else if(!jsonResult.containsKey(JobConstants.RUN_HWVALIDATION) || !jsonResult.getBoolean(JobConstants.RUN_HWVALIDATION)) {
		    ctx.changeJobData(JobStatusEnum.EXECUTING, "domain not configured to run hw diagnostic check, skip");
		    return true;
		}
				
		try {

			rt.start();
			
			final String target = jsonInput.getString(JobConstants.TARGETS);
			if (StringUtils.isBlank(target)) {
				jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
				ctx.setResult(jsonResult);
				ctx.changeJobData(JobStatusEnum.ERROR, "Asset not found");
				return false;
			}

			
			EntityResponse r = new EntityResponse(TASK_NAME,
					target, null, null, null);
			r.setUser(ctx.getJobStateData().getOwner());
			
			
			String id = target;
			String rackid = StateServer.getInstance().getRack(id, SOURCE.DEFAULT);
			
			EntityResult result = StateServer.getInstance().asset(rackid, id, 
                    StateServer.SOURCE.DEFAULT);
            r.setResult(result);
            Validate.isTrue((result.getTotalNum() == 1),
                String.format("Asset '%s' doesn't exist in CMS", id));
            Entity asset = result.getSingle();
            
            Assets.assetExtensions(r.getSource(), asset);                
            String assetTag = asset.get("tag");                
            String ipaddress = null;
            String serverType = null;
            String adminStatus = null;
            String computeType = null;
            boolean hasCapacity = false;
            boolean hasVMs = false;
            if (StringUtils.isBlank(computeType)) {
                computeType = asset.get(StateConstants.COMPUTETYPE);
            }
            String availabilityZone = StateServerUtil.extractAvailabilityZone(rackid.trim());				
			JobsManager.getInstance().fixAsset(r, id, rackid, null, 
                    asset.get(StateConstants.SERIAL), asset.get(StateConstants.MAC), 
                    asset.get(StateConstants.MANUFACTURER), 
                    asset.get(StateConstants.ETHMAC),
                    asset.get(StateConstants.BMC_IPADDRESS), 
                    asset.get(StateConstants.CLASS_OF_SERVICE), 
                    assetTag, ipaddress, 
                    asset.get(StateConstants.RESERVED_RESOURCE),
                    asset.get(StateConstants.ACCOUNT_LABEL),
                    asset.get(StateConstants.ACCOUNT_ODB_ID),
                    availabilityZone, hasVMs, hasCapacity, serverType, adminStatus,
                    asset.get(StateConstants.SKU), computeType,
                    asset.get(StateConstants.MODEL), null, null, null, null, null, null, null, null, null, null);
			
			
			String jobid = r.getId();
										
			ctx.changeJobData(JobStatusEnum.EXECUTING, 
					String.format("Started the FAJ %s on asset %s",  
							jobid, target));
			jsonResult.put(JobConstants.CHILD_JOB_ID, jobid);
	        ctx.setResult(jsonResult);
			return true;

		} catch (Exception e) {
			jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
			ctx.setResult(jsonResult);
			LOG.ERROR(this, e, "Failed launching a FAJ job " + ctx.getJobId().toString());
			ctx.changeJobData(JobStatusEnum.ERROR, e, "Failed launching a FAJ "+e.getMessage());
			return false;
		} finally {

			rt.stop();
		}

	}
	

}

