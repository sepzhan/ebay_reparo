package com.ebay.cloud.reparo.jobs.tasks;

import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.iaas.FaultMap;
import com.ebay.cloud.reparo.iaas.IaasFaults;
import com.ebay.cloud.reparo.iaas.IaasManager;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateUpdate;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

public class DeleteEnvironmentTask {

    private static final RollingTimer Task = RollingTimer.getTimer(
        "JobsManager.DeleteEnvironmentTask", "IAAS DELETE_ENVIRONMENT");

    public static Entity describe() {
        return DescribeUtils.describeStage("DeleteEnvironmentTask",
            Entity.IAAS_SERVICE,
            "Call IAAS to delete an environment used to perform test create/delete compute.");
    }

    public boolean execute(JobContext ctx, boolean flipToMaintenance) throws Exception {
        RollingTimer rt = Task.copy();
        try {
            rt.start();

            final JSONObject jsonResult = ctx.getJsonResult();
            final JSONObject jsonInput = ctx.getJsonInput();
            jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_CREATE_ENVIRONMENT);
            
            // Only a single target is expected for reboot
            String target = jsonInput.getString(JobConstants.TARGETS);
            if (Validator.isRack(target)) {
            	target = jsonResult.getString(JobConstants.ID);
            }  
            
            if (StringUtils.isBlank(target)) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR, 
                    "There are no target(s) available for "+target);
                return false;
            }
            
            String accountName = "";
            String accountLbl = "";
            if (jsonInput.containsKey(JobConstants.ACCOUNT_LABEL)) {
                accountLbl = jsonInput.getString(JobConstants.ACCOUNT_LABEL);
                accountName = jsonInput.getString(JobConstants.ACCOUNT_ODB_ID);
            } else if (jsonResult.containsKey(JobConstants.ACCOUNT_LABEL)) {
            	accountLbl = jsonResult.getString(JobConstants.ACCOUNT_LABEL);
            	accountName = jsonResult.getString(JobConstants.ACCOUNT_ODB_ID);
            }
            
            if (StringUtils.isNotBlank(accountLbl) && StringUtils.isNotBlank(accountName)) {
                ctx.changeJobData(JobStatusEnum.EXECUTING, 
                        "Test Environment: "+PaasContext.getProperty("iaas.createCompute.environment")+ target +
                                " deletion started on : "+ accountLbl + "(" + accountName +")");
            }
            
            String enviLbl = "";
            if (jsonInput.containsKey(JobConstants.ENVIRONMENT_LABEL)) {
                enviLbl = jsonInput.getString(JobConstants.ENVIRONMENT_LABEL);
            } else if (jsonResult.containsKey(JobConstants.ENVIRONMENT_LABEL)) {
                enviLbl = jsonResult.getString(JobConstants.ENVIRONMENT_LABEL);
            }
            
            try {
                if (flipToMaintenance) {
                    StateUpdate.setHealthstatus(target, "Maintenance",
                            ctx.getJobStateData().getOwner(), 
                            "Job Failed. Moving the asset back to Maintenance");
                    ctx.changeJobData(JobStatusEnum.EXECUTING, 
                            "Job Failed. Moving the asset back to Maintenance");
                } 
                
                
                PaasResponse r = new PaasResponse("deleteEnvironment", target, null, null, null);
                if (jsonResult.containsKey(JobConstants.ENVI_EXIST)) {
                    ctx.changeJobData(JobStatusEnum.EXECUTING, 
                            "Node Server already exists on the Environment. Skipping environment deletion");
                    return true;
                }
                if (!IaasManager.getInstance().deleteEnvironment(r, target, enviLbl)) {
                    String resetMsg = "Failure in performing delete environment:"+ target + " : " + 
                        r.getStatus().getMessage();
                    FaultMap fmap = IaasFaults.find(r.getStatus().getMessageCode());
                    FaultReport.FAULT fault = FaultReport.FAULT.IAAS;
                    if (fmap != null) {
                        fault = fmap.getFault();
                    }
                    jsonResult.put(JobConstants.REASON, fault.toString());
                    ctx.setResult(jsonResult);
                    LOG.ERROR(this, resetMsg);
                    ctx.changeJobData(JobStatusEnum.EXECUTING, 
                            resetMsg);
                    return false;
                } else {
                    ctx.changeJobData(JobStatusEnum.EXECUTING, 
                            "Environment deletion completed");
                }
                
                 
            } catch (Exception xe) {
                String instanceOpMsg = "Exception deleting environment: " + target;
                LOG.ERROR(this, xe, instanceOpMsg);
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.EXECUTING, xe, instanceOpMsg);
                return false;
            }
            return true;
        } finally {
            rt.stop();
        }
    }
}
