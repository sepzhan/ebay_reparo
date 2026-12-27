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
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.paas.PaasManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStateData;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.TaskStatusData;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

public class CreateTopologyTask {

    private static PaasManager s_paasManager = PaasManager.getInstance();
    public static final int TIMEOUT = PaasContext.getIntProperty("createTopo.timeout", 20) * 60;
    private static final RollingTimer Task = RollingTimer.getTimer(
        "JobsManager.CreateTopology", "IAAS CREATE_TOPOLOGY");

    public static Entity describe() {
        return DescribeUtils.describeStage("CreateTopologyTask",
            Entity.PAAS_SERVICE,
            "Call PAAS to create a toplogy for the application service.");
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
            jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_CREATE_TOPOLOGY);
            jsonResult.put(JobConstants.VALIDATE_PAAS_JOB_TIME, TIMEOUT);
            jsonResult.put(JobConstants.ACTIVATE_TIME, (new Date()).getTime() / 1000);
            jsonResult.put(JobConstants.JOB_TYPE, "Create Topology");
            
            // Only a single target is expected for reboot
            String target = jsonInput.getString(JobConstants.TARGETS);
            if (StringUtils.isBlank(target)) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR, 
                    "There are no server(s) available for performing action");
                return false;
            }
            
            String nugget = "";
            String envi = "";
            String appsvc = "";
            if (jsonInput.containsKey(JobConstants.NUGGET_NAME)) {
                nugget = jsonInput.getString(JobConstants.NUGGET_NAME);
            }            
            if (jsonInput.containsKey(JobConstants.ENVIRONMENT_ID)) {
                envi = jsonInput.getString(JobConstants.ENVIRONMENT_ID);
            }           
            if (jsonInput.containsKey(JobConstants.APP_SERVICE_LABEL)) {
                appsvc = jsonInput.getString(JobConstants.APP_SERVICE_LABEL);
            }        
            try {
                PaasResponse r = new PaasResponse("createTopology", target, null, null, null);
                if (!s_paasManager.createTopoForDecommission(r, envi, nugget, appsvc)) {
                    String resetMsg = "Failure in creating topology:"+ 
                        r.getStatus().getMessage();
                    FaultMap fmap = IaasFaults.find(r.getStatus().getMessageCode());
                    FaultReport.FAULT fault = FaultReport.FAULT.PAAS;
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
                    jsonResult.put(JobConstants.JOBID, r.getId());
                    ctx.setResult(jsonResult);
                    ctx.changeJobData(JobStatusEnum.EXECUTING, 
                       "Creating topology of app initiated.Job id:" + r.getId());
                    return true;
                }
            } catch (Exception xe) {
                String instanceOpMsg = "Exception occured during creation of topology" + target;
                LOG.ERROR(this, xe, instanceOpMsg);
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.changeJobData(JobStatusEnum.EXECUTING, xe, instanceOpMsg);
                ctx.setResult(jsonResult);
                return false;
            }  
        } finally {
            rt.stop();
        }
    }
}
