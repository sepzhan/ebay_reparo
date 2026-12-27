package com.ebay.cloud.reparo.jobs.tasks;

import java.util.Date;

import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.iaas.FaultMap;
import com.ebay.cloud.reparo.iaas.IaasFaults;
import com.ebay.cloud.reparo.iaas.IaasManager;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

public class ShrinkVpoolTask {

    public static final int TIMEOUT = PaasContext.getIntProperty("iaas.deleteCompute.timeout", 180) * 60;
    private static final RollingTimer Task = RollingTimer.getTimer(
            "JobsManager.DeleteCompute", "IAAS DELETE_COMPUTE");

    public static Entity describe() {
        return DescribeUtils.describeStage("DeleteComputeTask",
            Entity.IAAS_SERVICE,
            "Call IAAS to delete the compute; used for both node servers and VMs.");
    }
    
    public boolean execute(JobContext ctx) throws Exception {
        RollingTimer rt = Task.copy();
        try {
            rt.start();
            int retries = PaasContext.getIntProperty("iaas.deleteCompute.retries", 3);
            int retryMsec = PaasContext.getIntProperty("iaas.deleteCompute.retrySec", 60) * 60;
            final JSONObject jsonResult = ctx.getJsonResult();
            final JSONObject jsonInput = ctx.getJsonInput();
            String assetId = null;
            
            jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_DELETE_COMPUTE);
            jsonResult.put(JobConstants.ACTIVATE_TIME, (new Date()).getTime() / 1000);
            jsonResult.put(JobConstants.VALIDATE_IAAS_JOB_TIME, TIMEOUT);
            jsonResult.put(JobConstants.JOB_TYPE, "ShrinkVpool");

            boolean force = false;
            if (jsonInput.containsKey(JobConstants.FORCE) || jsonResult.containsKey(JobConstants.FORCE)) {
                force = jsonInput.containsKey(JobConstants.FORCE) ? 
                		jsonInput.getBoolean(JobConstants.FORCE) : jsonResult.getBoolean(JobConstants.FORCE);
            }

            // Only a single target is expected for delete compute
            String target = jsonInput.getString(JobConstants.TARGETS);
            if(Validator.isRack(target)) {
            	target = jsonResult.getString(JobConstants.ASSET_TAG);
            }
            
            if (StringUtils.isBlank(target)) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR, "Asset tag not found");
                return false;
            }

            if(jsonInput.containsKey(JobConstants.ID)) {
            	assetId = jsonInput.getString(JobConstants.ID);
            } else if (jsonResult.containsKey(JobConstants.ID)) {
            	assetId = jsonResult.getString(JobConstants.ID);
            }
            
            if (StringUtils.isBlank(assetId)) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                return false;
            }

            try {
                PaasResponse r = new PaasResponse("ShrinkVpool", target, null, null, null);
                String computeip;
                if (jsonResult.containsKey(JobConstants.DELETE_IP)) {
                    computeip = jsonResult.getString(JobConstants.DELETE_IP);
                } else if (jsonInput.containsKey(JobConstants.COMPUTE_IP)) {
                    computeip = jsonInput.getString(JobConstants.COMPUTE_IP);
                } else {
                    computeip = jsonResult.getString(JobConstants.JOBID);
                }                
                if (StringUtils.isEmpty(computeip)) {               
                    jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                    ctx.setResult(jsonResult);
                    ctx.changeJobData(JobStatusEnum.ERROR,
                            "No IP address found for the node server");
                    return false;
                }
                if (jsonInput.containsKey(JobConstants.REASON) && StringUtils.isNotBlank(jsonInput.getString(JobConstants.REASON))) {
                    ctx.changeJobData(JobStatusEnum.EXECUTING,
                            String.format("Reason for Delete Compute: %s", jsonInput.getString(JobConstants.REASON)));
                }
                
                EntityResult result = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(), "server:"+computeip, 1, true);
                if (result.getTotalNum() != 1) {
                    return false;
                }
                Entity vm = result.getSingle();
                StateServer.getInstance().vpoolInfo(vm, StateServer.SOURCE.DEFAULT);
                if (!(vm.contains(JobConstants.VPOOL_LABEL)) || 
                    !(vm.contains(JobConstants.VPOOL_ENVIRONMENT))) {
                    String vpoolShrinkMsg = "Could not find vpool name or environment for vpoolshrink API call";                    
                    ctx.changeJobData(JobStatusEnum.ERROR, vpoolShrinkMsg);
                    ctx.setResult(jsonResult);
                    return false;
                }
                
                //retry 3 times if delete compute fails
                int tries = 0;
                boolean ok = false;
                while (tries < retries && !ok) {
                    tries++;
                    ok = IaasManager.getInstance().vpoolShrink(r, computeip, vm.get(JobConstants.VPOOL_LABEL),
                            vm.get(JobConstants.VPOOL_ENVIRONMENT), computeip); 
                    if (!ok) {
                        try {
                            Thread.sleep(retryMsec);
                        } catch (Exception e) {
                            //ignore
                        }
                    }
                }
                if (!ok) {
                    String message = "Failure in shrink vpool on" + assetId + 
                        " [" + computeip + "] : " + r.getStatus().getMessage();

                    LOG.ERROR(this, message);
                    FaultMap fmap = IaasFaults.find(r.getStatus().getMessageCode());
                    FaultReport.FAULT fault = FaultReport.FAULT.IAAS;
                    if (fmap != null) {
                        fault = fmap.getFault();
                    }
                    jsonResult.put(JobConstants.REASON, fault.toString());
                    ctx.setResult(jsonResult);
                    ctx.changeJobData(JobStatusEnum.EXECUTING,
                            message);
                    return false;
                } else {
                    ctx.changeJobData(JobStatusEnum.EXECUTING,
                        "Shrink vpool initiated on " + computeip + 
                        ". IAAS Job id:" + r.getId());
                    jsonResult.put(JobConstants.JOBID, r.getId());
                    ctx.setResult(jsonResult);
                    return true;
                }
            } catch (Exception xe) {
                String message = "Failure in shrink vpool on " + assetId;
                LOG.ERROR(this, xe, message);
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.EXECUTING, xe, message);
                return false;
            }

        } finally {
            rt.stop();
        }
    }
}
