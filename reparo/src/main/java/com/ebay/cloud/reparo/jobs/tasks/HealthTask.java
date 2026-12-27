package com.ebay.cloud.reparo.jobs.tasks;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.apache.commons.lang.StringUtils;

import net.sf.json.JSONObject;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.irc.IRCManager;
import com.ebay.cloud.reparo.irc.IRCUtil;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.JobUtil;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStateData;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.TaskStatusData;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServerApp;
import com.ebay.cloud.reparo.stateserver.PaginationUtil;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.StrategyUtil;



public class HealthTask {

    private static final int ECV_TIMEOUT = PaasContext.getIntProperty("health.ecv.timeout", 604800) * 60;
    private static final String ECV_THRESHOLD = PaasContext.getProperty("health.ecv.threshold", "80%");
    private static final RollingTimer Task = RollingTimer.getTimer(
        "JobsManager.HealthTask", "Perform health check of completed nodes");

    public static Entity describe() {
        return DescribeUtils.describeStage("HealthTask",
            Entity.JOB_SERVICE,
            "Perform health check on the flexed up nodes to ensure they come live.");
    }

    public JobConstants.TASKSTATUS execute(JobContext ctx) throws Exception {
        RollingTimer rt = Task.copy();
        try {
            rt.start();
            LOG.DEBUG(this, "Reached Health Check");

            final JobStateData jobStateData = ctx.getJobStateData();
            final JSONObject jsonInput = ctx.getJsonInput();
            final JSONObject jsonResult = ctx.getJsonResult();
            jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_HEALTH);
            final long healthTime = Long.parseLong(jsonResult.getString(JobConstants.VALIDATE_JOB_TIME));            
            
            if (((new Date()).getTime() / 1000) > healthTime + ECV_TIMEOUT) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR,
                    "Timeout waiting for job to be completed");
                LOG.ERROR(this, "Health Job timeout: " + ctx.getJobId());
                return JobConstants.TASKSTATUS.TIMEOUT;
            }

            
            final String target = jsonInput.getString(JobConstants.TARGETS);
            TaskStatusData taskStatus = jobStateData.getTaskStatus(target);
            if (StringUtils.isBlank(target) || taskStatus == null) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR, 
                    "There are no server(s) available to be flexedup");
                return JobConstants.TASKSTATUS.ERROR;
            }
            
            //create an hashmap of fqdn and health
            String appsvcid = jsonInput.getString(JobConstants.PARENT);
            StateServerApp stateApp = StateServer.getInstance().getStateServerApp();
            EntityResult result = stateApp.serviceInstances(appsvcid.trim());
            Map<String, String> healthMap = new HashMap<String, String>();
            for (Entity entity : result.getResult()) { 
                healthMap.put(entity.get("fqdn"), getLBStatus(entity.get("lbstatus")));
            }
            
            if(!jsonResult.containsKey(JobConstants.NEW_FLEXEDUP_TARGETS)) {
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR, 
                    "There are no new flexedup server(s) available to check health");
                 return JobConstants.TASKSTATUS.ERROR;
            }
            final String healthTargets = jsonResult.getString(JobConstants.NEW_FLEXEDUP_TARGETS);
            LOG.INFO(this, "healthTargets:"+healthTargets);
            
            //if new flexedup nodes list is empty, skip health check
            if (StringUtils.isEmpty(healthTargets)) {
                taskStatus.updateStatus(JobStatusEnum.EXECUTING, "New Flexedup targets list is empty. Skipping health check");
                ctx.changeJobData(JobStatusEnum.EXECUTING, 
                        "No targets found for health check");
                return JobConstants.TASKSTATUS.COMPLETED;
            }
            taskStatus.updateStatus(JobStatusEnum.EXECUTING, "Validating health of following flexedup targets:" + healthTargets);
            
            //validate if new flexedup nodes are up. If threshold reaches, mark the job as Completed
            if (thresholdCheck(healthMap, healthTargets, taskStatus, jsonResult)) {                 
                    ctx.setResult(jsonResult);
                    ctx.changeJobData(JobStatusEnum.EXECUTING, 
                        "Targets validated as healthy.");
                    return JobConstants.TASKSTATUS.COMPLETED;
            } else {
                ctx.setResult(jsonResult);
                return JobConstants.TASKSTATUS.IN_FLIGHT;
            }
        } finally {
            rt.stop();
        }
    }
    
    private boolean thresholdCheck(Map<String, String> healthMap, String target, TaskStatusData taskStatus, JSONObject jsonResult) throws Exception {
        ArrayList<String> healthyTargets = new ArrayList<String>();
        int count = 0;
        StrategyUtil strategy = new StrategyUtil();
        String[] healthCheckTargetArray = target.split(",");
        int threshold = strategy.getAbsNumber(ECV_THRESHOLD, healthCheckTargetArray.length);
        for(Map.Entry<String, String> health : healthMap.entrySet()){
            if (health.getKey().contains(target) && "up".equalsIgnoreCase(health.getValue())) {
                healthyTargets.add(health.getKey());
                count++; 
            }                                       
        }
        if (count >= threshold) {
            taskStatus.updateStatus(JobStatusEnum.EXECUTING, "Threshold reached and Health check completed for following targets:" + healthyTargets.toString());
            return true;
        }       
        return false;
    }

    private String getLBStatus(String lbStatus) {
        if (!StringUtils.isBlank(lbStatus) && !"null".equalsIgnoreCase(lbStatus)) { 
            String[] lbms = lbStatus.split(",");
            for (int i = 0; i < lbms.length; i++) {
                String[] parts = lbms[i].split("=");
                if (parts.length != 2) {
                    continue;
                }
                String[] subparts = parts[0].split(":");
                if (subparts.length != 2) {
                    continue;
                }
                return parts[1];
            }           
        } else {
            return "n/a";
        }
        return null;
    }
}
