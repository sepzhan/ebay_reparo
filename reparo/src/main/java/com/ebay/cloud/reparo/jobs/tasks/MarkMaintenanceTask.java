package com.ebay.cloud.reparo.jobs.tasks;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.iaas.FaultMap;
import com.ebay.cloud.reparo.iaas.IaasManager;
import com.ebay.cloud.reparo.iaas.IaasFaults;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStateData;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.TaskStatusData;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.stateserver.StateUpdate;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;
import net.sf.json.JSONObject;
import org.apache.commons.lang.StringUtils;

import java.util.Date;

public class MarkMaintenanceTask {

    private static final RollingTimer Task = RollingTimer.getTimer(
            "JobsManager.MarkMaintenance", "IAAS MARK_MAINTENANCE");

    public static Entity describe() {
        return DescribeUtils.describeStage("MarkMaintenanceTask",
            Entity.CMS_SERVICE,
            "Mark the asset health status to maintenance.");
    }
    
    public boolean execute(JobContext ctx, boolean flipToMaintenance) throws Exception {
        RollingTimer rt = Task.copy();
        try {
            rt.start();

            final JobStateData jobStateData = ctx.getJobStateData();
            final JSONObject jsonResult = ctx.getJsonResult();
            final JSONObject jsonInput = ctx.getJsonInput();
            jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_MARK_MAINTENANCE);
            jsonResult.put(JobConstants.ACTIVATE_TIME, (new Date()).getTime() / 1000);

            String target = jsonInput.getString(JobConstants.TARGETS);
            if (StringUtils.isBlank(target)) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR, "Asset not found");
                return false;
            }

            final String assetId = jsonInput.getString(JobConstants.ID);
            if (StringUtils.isBlank(assetId)) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR, "No Asset Id found");
                return false;
            }
           
            try {
                StateUpdate.setHealthstatus(assetId, "Maintenance",
                        ctx.getJobStateData().getOwner(), 
                        "Job Failed. Moving the asset back to Maintenance");
                
                //dual write for sddz cms - update healthstatus
                try {
                	boolean needDualWrite = jsonResult.containsKey(JobConstants.SDDZ_DUALWRITE) && jsonResult.getBoolean(JobConstants.SDDZ_DUALWRITE);
                	if(needDualWrite) {
                		StateUpdate.sddzSetHealthstatus(assetId, "Maintenance", ctx.getJobStateData().getOwner(), "Job Failed. Moving the asset back to Maintenance");
                		ctx.changeJobData(JobStatusEnum.EXECUTING, 
                                "sddz setting the asset to Maintenance");
                	}                	
                }catch(Exception e) {
                	String errMsg = "sddz Exception occured while setting health status to maintenance for asset:" + assetId;
                	ctx.changeJobData(JobStatusEnum.EXECUTING, errMsg);
                    LOG.ERROR(this, errMsg+ " "+ e.getMessage());
                }
                
                if(jsonResult.containsKey(JobConstants.HEALTH)){
                	String health = jsonResult.getString(JobConstants.HEALTH);
	                if(StringUtils.isNotBlank(health)){
	                	StateUpdate.setHealth(assetId, health, ctx.getJobStateData().getOwner(), "health automation change");
	                	//dual write for sddz cms - update healthstatus
	                    try {
	                    	boolean needDualWrite = jsonResult.containsKey(JobConstants.SDDZ_DUALWRITE) && jsonResult.getBoolean(JobConstants.SDDZ_DUALWRITE);
	                    	if(needDualWrite) {
	                    		StateUpdate.sddzSetHealth(assetId, health, ctx.getJobStateData().getOwner(), "health automation change");  
	                    		ctx.changeJobData(JobStatusEnum.EXECUTING, 
	                                    "sddz setting the asset health to "+health);
	                    	}
	                    }catch(Exception e) {
	                    	String errMsg = "sddz Exception occured while setting health to:" + health;
	                    	ctx.changeJobData(JobStatusEnum.EXECUTING, errMsg);
	                        LOG.ERROR(this, errMsg+ " "+ e.getMessage());
	                    }
	                }
                }
                ctx.changeJobData(JobStatusEnum.EXECUTING, 
                        "Job Failed. Moving the asset back to Maintenance"); 
                return true;
            } catch (Exception xe) {
                String message = "Failure moving to maintenance on " + assetId;
                LOG.ERROR(this, xe, message);
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.CMS.toString());
                ctx.changeJobData(JobStatusEnum.EXECUTING, xe, message); 
                return false;
            }

        } finally {
            rt.stop();
        }        
    }
}
