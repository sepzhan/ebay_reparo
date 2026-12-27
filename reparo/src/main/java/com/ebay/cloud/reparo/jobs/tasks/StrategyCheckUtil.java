package com.ebay.cloud.reparo.jobs.tasks;

import java.util.ArrayList;
import java.util.List;

import net.sf.json.JSONObject;

import org.apache.commons.lang.Validate;

import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.scheduler.JobStateData;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.TaskStatusData;
import com.ebay.cloud.reparo.util.LOG;

public final class StrategyCheckUtil {

    public static boolean isTasksFailed(final JobStateData jobStateData, 
        final List<String> ids, final int threshold) {
        TaskStatusData[] tasks = jobStateData.getAllTaskStatuses();
        if (tasks == null || tasks.length == 0) {
            LOG.WARN(StrategyCheckUtil.class, "No task status found in JobStateData");
            return false;
        }

        if (threshold > ids.size()) {
            LOG.WARN(StrategyCheckUtil.class, "threshold(" + threshold
                + ") is larger than the total number of tasks(" + 
                ids.size() + "), skip...");
            return false;
        }

        int errorUpLimit = ids.size() - threshold;
        List<String> badIds = getBadTargetIds(jobStateData, ids);
        if (badIds.size() > errorUpLimit) {
            return true;
        }

        return false;
    }

    private static List<String> getBadTargetIds(final JobStateData jobStateData, 
        final List<String> ids) {
        List<String> badIds = new ArrayList<String>();

        TaskStatusData[] tasks = jobStateData.getAllTaskStatuses();
        if (tasks == null || tasks.length == 0) {
            LOG.WARN(StrategyCheckUtil.class, "No task status found in JobStateData");
            return badIds;
        }

        for (TaskStatusData task : tasks) {
            if (JobStatusEnum.ERROR == task.getExecutionStatus()) {
                if (ids.contains(task.getId())) {
                    badIds.add(task.getId());
                }
            }
        }

        return badIds;
    }
    
    public static boolean bootStrapProceed ( final JobContext ctx,
            final JobStatusEnum status, final String action) {
    	 TaskStatusData[] tasks = ctx.getJobStateData().getAllTaskStatuses();
    	 final JSONObject jsonInput = ctx.getJsonInput();
    	 
    	 LOG.INFO(StrategyCheckUtil.class, "Checking if bootstrap job has to proceed in task: " +action);
         if (tasks == null || tasks.length == 0) {
             LOG.WARN(StrategyCheckUtil.class, "No task status found in JobStateData");
             return true;
         }
         Validate.isTrue(null != status || null != action,
                 "Status and action can't be null at the same time when checking staging complete");
         // counting
         int failed = 0;
         for (TaskStatusData task : tasks) {
             if ((status == null || status == task.getExecutionStatus())) {
            	 failed += 1;
             }
         }
 
        int sPercentage = jsonInput.containsKey(JobConstants.BOOTSTRAP_PASS_CRITERIA) ? jsonInput.getInt(JobConstants.BOOTSTRAP_PASS_CRITERIA) : 90; 
      	if ((tasks.length - failed) >= Math.round(tasks.length*(sPercentage)/100)) { 
      		return true;
      	} else {
      		return false;
      	}
    }
    
    public static boolean waitCompleted(final List<String> targetIds, final JobStateData jobStateData,
            final JobStatusEnum status, final String action,
            JSONObject jsonResult) {
        TaskStatusData[] tasks = jobStateData.getAllTaskStatuses();
        if (0 == targetIds.size()) {
            LOG.WARN(StrategyCheckUtil.class, "No target id needs to be checked");
            return true;
        }

        if (tasks == null || tasks.length == 0) {
            LOG.WARN(StrategyCheckUtil.class, "No task status found in JobStateData");
            return true;
        }

        // validation
        Validate.isTrue(null != status || null != action,
                "Status and action can't be null at the same time when checking staging complete");
        Validate.notNull(jsonResult, "jsonResult can't be null");

        // counting
        int complete = 0;
        for (TaskStatusData task : tasks) {
            if (!targetIds.contains(task.getId())) {
                continue;
            }

            if ((status == null || status == task.getExecutionStatus())) {
                complete += 1;
            }
        }

        // all completed should never wait
        if (complete == targetIds.size()) {
            return true;
        }

        return false;
    }
    
    public static boolean IsIaasJobComplet(final List<String> targetIds, final JobStateData jobStateData,
        final JobStatusEnum status, final String action,
        JSONObject jsonResult) {
        TaskStatusData[] tasks = jobStateData.getAllTaskStatuses();
        if (0 == targetIds.size()) {
            LOG.WARN(StrategyCheckUtil.class, "No target id needs to be checked");
            return true;
        }

        if (tasks == null || tasks.length == 0) {
            LOG.WARN(StrategyCheckUtil.class, "No task status found in JobStateData");
            return true;
        }

        // validation
        Validate.isTrue(null != status || null != action,
            "Status and action can't be null at the same time when checking staging complete");
        Validate.notNull(jsonResult, "jsonResult can't be null");

        // counting
        int complete = 0;
        for (TaskStatusData task: tasks) {
            if (!targetIds.contains(task.getId())) {
                continue;
            }

            JSONObject taskResult = (JSONObject) task.getResult();
            if (taskResult.containsKey(JobConstants.STAGE_VALIDATE_IAAS_JOB)) {
                if (taskResult.getString(JobConstants.STAGE_VALIDATE_IAAS_JOB).equalsIgnoreCase(action)) {
                    complete += 1;
                }
            }
        }

        // all completed should never wait
        if (complete == targetIds.size()) {
            return true;
        }

        return false;
    }
}
