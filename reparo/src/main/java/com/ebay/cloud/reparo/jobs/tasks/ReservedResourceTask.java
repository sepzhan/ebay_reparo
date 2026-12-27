package com.ebay.cloud.reparo.jobs.tasks;

import java.util.Arrays;
import java.util.Date;
import java.util.Map;

import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.iaas.IaasManager;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.stateserver.StateUpdate;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

public class ReservedResourceTask {

    public static final int TIMEOUT = PaasContext.getIntProperty("iaas.reservedresources.timeout", 1200);

    private static final RollingTimer Task = RollingTimer.getTimer(
            "JobsManager.ReservedResourceTask", "ReservedResourceTask");

    public static Entity describe() {
        return DescribeUtils.describeStage("ReservedResourceTask",
            Entity.IAAS_SERVICE,
            "Call IAAS to change the reserved resource.");
    }
    
    public boolean execute(JobContext ctx) throws Exception {
        RollingTimer rt = Task.copy();
        try {
            rt.start();
            final JSONObject jsonResult = ctx.getJsonResult();
            final JSONObject jsonInput = ctx.getJsonInput();
            
            jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_RESERVED_RESOURCE);
            jsonResult.put(JobConstants.ACTIVATE_TIME, (new Date()).getTime() / 1000);
            jsonResult.put(JobConstants.VALIDATE_IAAS_JOB_TIME, TIMEOUT);
            
            final String assetid = jsonInput.getString(JobConstants.ID);
            if (StringUtils.isBlank(assetid)) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                return false;
            }

            if (!jsonInput.containsKey(JobConstants.RESERVED_RESOURCE) || (jsonInput.containsKey(JobConstants.RESERVED_RESOURCE) && 
                    StringUtils.isBlank(jsonInput.getString(JobConstants.RESERVED_RESOURCE)))) {
                return true;
            }

            String rr = jsonInput.getString(JobConstants.RESERVED_RESOURCE);
            PaasResponse r = new PaasResponse("changeReservedResource", null, null, null, null);
            try {     
            	Map<String,String> updateResult = StateUpdate.addOrUpdateReservedResource(Arrays.asList(assetid), rr, ctx.getJobStateData().getOwner());            
                if(updateResult==null || !StringUtils.equalsIgnoreCase("success", updateResult.get(assetid))) {
                //if (!IaasManager.getInstance().assetReservedResource(r, assetid, rr)) {
                    ctx.changeJobData(JobStatusEnum.EXECUTING,
                            "Failure in moving " + assetid + " to " + 
                                    rr + (updateResult==null?"":(" : "+updateResult.get(assetid))));
                } else {
                    ctx.changeJobData(JobStatusEnum.EXECUTING,
                            "Successfully changed the Reserved Resource of " + assetid + " to " + 
                                    rr);
                }               
            } catch (Exception xe) {
                String message = "Exception occured while moving Reserved resource on " + assetid;
                LOG.ERROR(this, xe, message);
                ctx.changeJobData(JobStatusEnum.EXECUTING,
                        "Failure in moving " + assetid + " to " + 
                                rr + " : " + xe.getMessage());
                return true;
            }

        } finally {
            rt.stop();
        }
        return true;
    }
}
