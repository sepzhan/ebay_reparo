package com.ebay.cloud.reparo.jobs.tasks;

import java.util.Date;

import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.iaas.FaultMap;
import com.ebay.cloud.reparo.iaas.IaasFaults;
import com.ebay.cloud.reparo.iaas.IaasManager;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStateData;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.TaskStatusData;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServerApp;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

public class DecommissionEnvironmentTask {

    
    private static final RollingTimer Task = RollingTimer.getTimer(
        "JobsManager.DecommissionEnvironment", "IAAS DECOMMISSION_ENVIRONMENT");

    public static Entity describe() {
        return DescribeUtils.describeStage("DecommissionEnvironmentTask",
            Entity.PAAS_SERVICE,
            "If the enviornment does not contain any app services, Call PAAS to decommission the environment.");
    }

    public boolean execute(JobContext ctx) throws Exception {
        if (ctx != null) {
            ctx.changeJobData(com.ebay.cloud.reparo.scheduler.JobStatusEnum.ERROR, "this task is disabled");
            return false;
        }
        RollingTimer rt = Task.copy();
        try {
            rt.start();

            final JobStateData jobStateData = ctx.getJobStateData();
            final JSONObject jsonResult = ctx.getJsonResult();
            final JSONObject jsonInput = ctx.getJsonInput();
            jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_DECOMMISSION_ENVIRONMENT);
            
            
            // Only a single target is expected for reboot
            String target = jsonInput.getString(JobConstants.TARGETS);
            if (StringUtils.isBlank(target)) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR, 
                    "There are no server(s) available for performing action");
                return false;
            }
            
            String enviLbl = "";
            String enviOdbid = "";
            if (jsonInput.containsKey(JobConstants.ENVIRONMENT_LABEL)) {
                enviLbl = jsonInput.getString(JobConstants.ENVIRONMENT_LABEL);
            } 
            
            if (jsonInput.containsKey(JobConstants.ENVIRONMENT_ID)) {
                enviOdbid = jsonInput.getString(JobConstants.ENVIRONMENT_ID);
            } 

            try {
                StateServerApp stateApp = StateServer.getInstance().getStateServerApp();
                EntityResult appsvc = stateApp.applicationServices(enviOdbid.trim(),
                        null, null, false, false);
                if (appsvc.getTotalNum() != 0) {
                    ctx.changeJobData(JobStatusEnum.SUBMITTED, 
                            "Skipping decommissioning of environment as it found other application services running");
                    ctx.setResult(jsonResult);
                    return true;
                }
                PaasResponse r = new PaasResponse("decommissionEnvironment", target, null, null, null);
                if (!IaasManager.getInstance().decommissionEnvironment(r, enviLbl)) {
                    String resetMsg = "Failure in decommissioning environment:"+ 
                        r.getStatus().getMessage();
                    FaultMap fmap = IaasFaults.find(r.getStatus().getMessageCode());
                    FaultReport.FAULT fault = FaultReport.FAULT.IAAS;
                    if (fmap != null) {
                        fault = fmap.getFault();
                    }
                    jsonResult.put(JobConstants.REASON, fault.toString());
                    LOG.ERROR(this, resetMsg);
                    ctx.changeJobData(JobStatusEnum.EXECUTING, 
                            resetMsg);
                } else {
                    ctx.changeJobData(JobStatusEnum.EXECUTING, 
                            "Decommission of environment completed");
                }
            } catch (Exception xe) {
                String instanceOpMsg = "Failure decommissioning environment" + target;
                LOG.ERROR(this, xe, instanceOpMsg);
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.changeJobData(JobStatusEnum.EXECUTING, xe, instanceOpMsg);
            }

            ctx.setResult(jsonResult);
            return true;
        } finally {
            rt.stop();
        }
    }
}
