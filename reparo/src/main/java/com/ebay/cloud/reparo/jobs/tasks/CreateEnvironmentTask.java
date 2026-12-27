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
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

public class CreateEnvironmentTask {

    private static final RollingTimer Task = RollingTimer.getTimer(
        "JobsManager.CreateEnvironment", "IAAS CREATE_ENVIRONMENT");

    public static Entity describe() {
        return DescribeUtils.describeStage("CreateEnvironmentTask",
            Entity.IAAS_SERVICE,
            "Call IAAS to create an environment to perform test create/delete compute.");
    }

    public boolean execute(JobContext ctx) throws Exception {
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
            String cos = "";
            String enviLbl = "";
            if (jsonInput.containsKey(JobConstants.ACCOUNT_LABEL)) {
                accountLbl = jsonInput.getString(JobConstants.ACCOUNT_LABEL);
                accountName = jsonInput.getString(JobConstants.ACCOUNT_ODB_ID);
            } else if (jsonResult.containsKey(JobConstants.ACCOUNT_LABEL)) {
            	accountLbl = jsonResult.getString(JobConstants.ACCOUNT_LABEL);
            	accountName = jsonResult.getString(JobConstants.ACCOUNT_ODB_ID);
            }
            
            if (jsonResult.containsKey(JobConstants.CLASS_OF_SERVICE)) {
            	cos = jsonResult.getString(JobConstants.CLASS_OF_SERVICE);
            } else if (jsonInput.containsKey(JobConstants.CLASS_OF_SERVICE)) {
                cos = jsonInput.getString(JobConstants.CLASS_OF_SERVICE);
            } 
            
            enviLbl = PaasContext.getProperty("iaas.createCompute.environment")+target;
            ctx.changeJobData(JobStatusEnum.EXECUTING, 
                    "Test Environment: " +enviLbl+
                            " creation started on : "+ accountLbl + "(" + accountName + ")");
            
            try {
                PaasResponse r = new PaasResponse("createEnvironment", target, null, null, null);
                if (StateServer.getInstance().isEnvironmentExistOnAccount(accountName, 
                    enviLbl, StateServer.SOURCE.DEFAULT)) {
                    ctx.changeJobData(JobStatusEnum.EXECUTING, 
                            "Skipping create environment step as environment already exists.");
                    jsonResult.put(JobConstants.ENVI_EXIST, true);
                    ctx.setResult(jsonResult);
                    return true;
                }
                if (!IaasManager.getInstance().createEnvironment(r, accountLbl, cos, enviLbl)) {
                    String resetMsg = "Failure in performing create environment:"+ target + " : " + 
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
                    jsonResult.put(JobConstants.ENVIRONMENT_LABEL, enviLbl);
                    ctx.changeJobData(JobStatusEnum.EXECUTING, 
                        "Environment creation completed");
                    ctx.setResult(jsonResult);
                }
            } catch (Exception xe) {
                String instanceOpMsg = "Failure creating environment: " + target;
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
