package com.ebay.cloud.reparo.jobs.tasks;

import java.util.Date;
import java.util.List;
import java.util.Map;

import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;
import org.apache.commons.lang.Validate;

import com.ebay.cloud.reparo.api.Racks;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.DBAccess;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.diagnostics.RackReport;
import com.ebay.cloud.reparo.heatmap.sensor.PSUBlackList;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.ironic.IronMan;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.bootstrap.BootstrapContext;
import com.ebay.cloud.reparo.jobs.bootstrap.ValidateRackProfile;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStateData;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.TaskStatusData;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

public class BootstrapInitTask {
	private static final RollingTimer Task = RollingTimer.getTimer(
	        "JobsManager.BootstrapInitTask", "Initialize the rack for bootstrapping");

    public static Entity describe() {
        return DescribeUtils.describeStage("BootstrapInitTask", 
            Entity.CMS_SERVICE,
            "Validates rack profile, runs rack report, checks for fault domain and health status then sets asset subtask job status");
    }

	public boolean execute(JobContext ctx) throws Exception {
    	final JobStateData jobStateData = ctx.getJobStateData();
        final JSONObject jsonResult = ctx.getJsonResult();
        final JSONObject jsonInput = ctx.getJsonInput();
        
        RollingTimer rt = Task.copy();
        try {
            rt.start();
            
            jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_BOOTSTRAP_INIT);
            jsonResult.put(JobConstants.JOB_TYPE, JobConstants.BOOTSTRAP_RACK);
            // Only a single target (rackid) is expected for bootstrap rack
            final String target = jsonInput.getString(JobConstants.TARGETS);
            
            String blackList = PaasContext.getProperty("job.PowerManagementShark.racks.blacklist"); 
    		try {
				String sql = "select value as targets from reparo_properties where name = 'job.PowerManagementShark.racks.blacklist'";
				List<PSUBlackList> list = DBAccess.queryNewDB(PSUBlackList.class, sql);
				if(list!=null && list.size()>0){
					for(PSUBlackList ls: list){
						String v = ls.getTargets();
						if(StringUtils.isNotBlank(v)) {
							blackList = v;
							LOG.INFO(this, "reparo_properties value get for job.PowerManagementShark.racks.blacklist>>>"+v);
							break;
						}
					}
				}
			} catch (Exception ignore) {}
    		
    		String pendingRackList = null;//PaasContext.getProperty("job.Techrefresh.pending.racks"); 
    		/*
    		try {
    			String sql = "select value as targets from reparo_properties where name = 'job.Techrefresh.pending.racks'";
    			List<PSUBlackList> list = DBAccess.queryNewDB(PSUBlackList.class, sql);
    			if(list!=null && list.size()>0){
    				for(PSUBlackList ls: list){
    					String v = ls.getTargets();
    					if(StringUtils.isNotBlank(v)) {
    						pendingRackList = v;
    						LOG.INFO(this, "reparo_properties value get for job.Techrefresh.pending.racks>>>"+v);
    						break;
    					}
    				}
    			}
    		} catch (Exception ignore) {}*/
    		
            if (StringUtils.isBlank(target)) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR,
                    "There is no target to bootstrap");
                return false;
            }else if (StringUtils.containsIgnoreCase(pendingRackList, target)) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR,
                		target+" is not allowed to run bootstrap as it's in job.Techrefresh.pending.racks");
                return false;
            }else if (StringUtils.containsIgnoreCase(blackList, target)) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR,
                		target+" is not allowed to run bootstrap as it's in job.PowerManagementShark.racks.blacklist");
                return false;
            }
            
            //validate profile
            if (jsonInput.containsKey(JobConstants.PROFILE) && 
                StringUtils.isNotBlank(JobConstants.PROFILE)) {
                String rackProfile = jsonInput.getString(JobConstants.PROFILE);
	            if (StringUtils.isNotBlank(rackProfile)) {
	            	if (!ValidateRackProfile.validateRackProfile(rackProfile, target, ctx)) {
	            		return false;
	            	}
	            }
            }
            
            // Load the rack assets and pass to the rack report 
            EntityResult result = StateServer.getInstance().rack(target.trim(), true,
                StateServer.SOURCE.DEFAULT);
            Validate.isTrue((result.getTotalNum() == 1),
                String.format("Rack '%s' doesn't exist", target));
            Entity rack = result.getSingle();
            Racks.rackExtensions(IndexManager.getInstance().getMaster(), rack);

            EntityResult assets = null;
            if (Validator.isRack(target)) {
                assets = StateServer.getInstance().assets(target, 
                        true, StateServer.SOURCE.DEFAULT);
                if (assets == null || assets.getTotalNum() == 0) {
                    jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                    ctx.setResult(jsonResult);
                    ctx.changeJobData(JobStatusEnum.ERROR, "Rack assets not found");
                    return false;
                } 
            }
            
            //run rack report
            if (jsonInput.containsKey(JobConstants.VALIDATE_RACK) && jsonInput.getBoolean(JobConstants.VALIDATE_RACK)) {
            	LOG.INFO(this, "Bootstrap called from UI opted for rack validation");
            	RackReport report = new RackReport(rack, assets.getResult(),false, ctx.getJobStateData().getOwner());
            	report.run();
            }
            
            //update the taskstatus of individual assets based on report, faultdomain and healthstatus
            int bootstrappedCount = 0;
            int unbootstrappedCount = 0;
            int reportErrorCount = 0;
            int count = assets.getTotalNum();
            jsonResult.put(JobConstants.RACK_SIZE, Integer.valueOf(count));
            for (Entity entity : assets.getResult()) {
            	TaskStatusData taskStatus = jobStateData.getTaskStatus(entity.getName());
            	String faultDomain = entity.get(StateConstants.FAULTDOMAIN);
            	String healthStatus = entity.get(StateConstants.HEALTHSTATUS);
            	String faultCode = entity.get(StateConstants.FAULTCODE);
            	if (StringUtils.isBlank(faultCode)) {
            		if (StringUtils.isNotBlank(faultDomain) && 
                        StringUtils.isNotBlank(healthStatus) && 
                        (StringUtils.equalsIgnoreCase(healthStatus, "Healthy") ||  
                         StringUtils.equalsIgnoreCase(healthStatus, "OnProbation") ||
									StringUtils.equalsIgnoreCase(healthStatus, "probation"))) {
						if (ctx.isIronic()) {
							Map<String, ?> ironicNodeInfo = IronMan.getInstance()
									.getIronicNodeInformation(entity.getName());
							if (null == ironicNodeInfo) {
								taskStatus.updateStatus(JobStatusEnum.EXECUTING, "Asset needs to move to ironic");
								unbootstrappedCount++;
							} else {
								taskStatus.updateStatus(JobStatusEnum.COMPLETED, "Asset already bootstrapped");
								bootstrappedCount++;
							}
						} else {
							taskStatus.updateStatus(JobStatusEnum.COMPLETED, "Asset already bootstrapped");
							bootstrappedCount++;
						}

					} else {
                		taskStatus.updateStatus(JobStatusEnum.EXECUTING, "Asset needs to be registered"); //TODO: Change jobstatus to executing after integrating with register asset.
                		unbootstrappedCount++;
                	}
            	 } else {
                    if (StringUtils.isNotBlank(faultDomain) && 
                        StringUtils.isNotBlank(healthStatus) && 
                        (StringUtils.equalsIgnoreCase(healthStatus, "Healthy") || 
                         StringUtils.equalsIgnoreCase(healthStatus, "OnProbation") ||
                         StringUtils.equalsIgnoreCase(healthStatus, "probation"))) {
            		     
                 		taskStatus.updateStatus(JobStatusEnum.EXECUTING, 
                            "Asset already bootstrapped but report showed error" + (entity.get(StateConstants.FAULT)==null?(". "+faultCode):(". "+entity.get(StateConstants.FAULT)))); 
                 		bootstrappedCount++;
                 		reportErrorCount++;
                 	} else {
                 		taskStatus.updateStatus(JobStatusEnum.EXECUTING,
                 			"Asset needs to be registered but report showed error" + (entity.get(StateConstants.FAULT)==null?(". "+faultCode):(". "+entity.get(StateConstants.FAULT))));
                		unbootstrappedCount++;
                		reportErrorCount++;
                 	}
            	 }
            }
            
            if (bootstrappedCount == count) {
            	ctx.setResult(jsonResult);
            	ctx.changeJobData(JobStatusEnum.EXECUTING, "All assets bootstrapped should move to test compute");
            	BootstrapContext bctx = (BootstrapContext)ctx;
            	bctx.setCurrentStage(BootstrapContext.Stage.BOOTSTRAP_VALIDATE);
            } else if (unbootstrappedCount > 0) {
            	ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.EXECUTING, 
                    "Bootstrap init completed: Assets already bootstrapped - "+
                    bootstrappedCount + " Assets needing bootstrap - " + 
                    unbootstrappedCount + " Assets with hardware failures - " + 
                    reportErrorCount);
            } else {

            	ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR, 
                    "Bootstrap init task Failed: Assets already bootstrapped - "+
                    bootstrappedCount + " Assets needing bootstrap - " + 
                    unbootstrappedCount + " Assets with hardware failures - " + 
                    reportErrorCount);
                return false;
            }
            
            return true;
        } catch (Exception e) {
            jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
            ctx.setResult(jsonResult);
            LOG.ERROR(this, e, "bootstrap validation failure: " + ctx.getJobId().toString());
            ctx.changeJobData(JobStatusEnum.ERROR, e,
                "bootstrap validation failure");
            return false;
        } finally {
            rt.stop();
        }
    }
}
