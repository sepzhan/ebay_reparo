package com.ebay.cloud.reparo.scheduler;

import java.util.Date;

import net.sf.json.JSON;

import org.apache.commons.lang.StringUtils;
import org.quartz.JobDataMap;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.ServletUtils;

/**
 * @author vbalandin
 */
public class TaskStatusData {

    private final String id;
    private String formattedId;
    private final JobDataMap map;
    private final String updateNamespace;
    private final static int MAX_MSG = PaasContext.getIntProperty("job.maxMessage", 1024);
    private final static int MAX_TASK_RESULT = PaasContext.getIntProperty("job.maxTaskResult", 0);

    public TaskStatusData(String id, JobDataMap map) {
        this.id = id;
        formattedId = id;
        if(StringUtils.contains(formattedId, ".")) {
        	formattedId = StringUtils.replace(formattedId, ".", "_");
        }
        this.map = map;
        this.updateNamespace = JobUtils.generateKeyName(JobUtils.KEY_TASKS, JobUtils.generateKeyName(formattedId, JobUtils.KEY_STATUSES));
    }

    public String getId() {
        return id;
    }

    public String getName() {
        return map.getString(String.format(JobUtils.KEY_TASK_NAME, formattedId));
    }

    void setName(String name) {
        map.put(String.format(JobUtils.KEY_TASK_NAME, formattedId), name);
    }

    public Date getCreated() {
        return JobUtils.parseDateFromString(map.getString(String.format(JobUtils.KEY_TASK_CREATED, formattedId)));
    }

    void setCreated(Date created) {
        map.put(String.format(JobUtils.KEY_TASK_CREATED, formattedId), JobUtils.dateAsString(created));
    }

    public Date getStartTime() {
        return JobUtils.parseDateFromString(map.getString(String.format(JobUtils.KEY_TASK_STARTTIME, formattedId)));
    }

    public void setStartTime(Date startTime) {
        map.put(String.format(JobUtils.KEY_TASK_STARTTIME, formattedId), JobUtils.dateAsString(startTime));
    }

    public Date getEndTime() {
        return JobUtils.parseDateFromString(map.getString(String.format(JobUtils.KEY_TASK_ENDTIME, formattedId)));
    }

    public void setEndTime(Date endTime) {
        map.put(String.format(JobUtils.KEY_TASK_ENDTIME, formattedId), JobUtils.dateAsString(endTime));
    }

    public JobStatusEnum getExecutionStatus() {
        JobStatusEnum result = JobStatusEnum.UNKNOWN;
        
        String text = map.getString(String.format(JobUtils.KEY_TASK_STATUS, formattedId));
        
        try {
            result = JobStatusEnum.valueOf(text);
        } catch (RuntimeException e) {
            LOG.WARN(this, "Error parsing execution status from " + text);
        }
        return result;
    }

    public void setExecutionStatus(JobStatusEnum executionStatus) {
        map.put(String.format(JobUtils.KEY_TASK_STATUS, formattedId), executionStatus.name());
    }

    public String getTarget() {
        return map.getString(String.format(JobUtils.KEY_TASK_TARGET, formattedId));
    }

    public void setTarget(String target) {
        map.put(String.format(JobUtils.KEY_TASK_TARGET, formattedId), target);
    }

    public String getAction() {
        return map.getString(String.format(JobUtils.KEY_TASK_ACTION, formattedId));
    }

    public void setAction(String action) {
        map.put(String.format(JobUtils.KEY_TASK_ACTION, formattedId), action);
    }

    public JSON getResult() {
        return JobUtils.jsonFromText(map.getString(String.format(JobUtils.KEY_TASK_RESULT, formattedId)));
    }

    public void setResult(JSON json) throws JobException {
        String tresult = JobUtils.textFromJson(json);
        if (tresult != null && MAX_TASK_RESULT > 0 && tresult.length() > MAX_TASK_RESULT) {
            LOG.ERROR(this, "Task exceeds max: " + tresult);
            throw new JobException("Task result map exceeds max (" + 
                MAX_TASK_RESULT + "), internal code error");
        }
        map.put(String.format(JobUtils.KEY_TASK_RESULT, formattedId), tresult);
    }

    public StatusUpdateData updateStatus(JobStatusEnum executionStatus, String statusMessage) {
        final StatusUpdateData lastStatusUpdate = StatusUpdateDataUtil.getLastStatusUpdateDate(updateNamespace, map);

        if (lastStatusUpdate == null || 
            !lastStatusUpdate.getExecutionStatus().equals(executionStatus) || 
            !lastStatusUpdate.getStatusMessage().equals(statusMessage)) {

            StatusUpdateData result = StatusUpdateDataUtil.createStatusUpdate(updateNamespace, map);
            result.setExecutionStatus(executionStatus);
            result.setStatusMessage(ServletUtils.formatString(statusMessage, MAX_MSG, true));

            setExecutionStatus(executionStatus);
            
            return result;
        }

        return lastStatusUpdate;
    }

    public StatusUpdateData[] getStatusUpdates() {
        return StatusUpdateDataUtil.getStatusUpdateData(updateNamespace, map);
    }
    
    protected void remove() {
        map.remove(String.format(JobUtils.KEY_TASK_NAME, formattedId));
        map.remove(String.format(JobUtils.KEY_TASK_CREATED, formattedId));
        map.remove(String.format(JobUtils.KEY_TASK_STARTTIME, formattedId));
        map.remove(String.format(JobUtils.KEY_TASK_ENDTIME, formattedId));
        map.remove(String.format(JobUtils.KEY_TASK_RESULT, formattedId));
        map.remove(String.format(JobUtils.KEY_TASK_TARGET, formattedId));
        map.remove(String.format(JobUtils.KEY_TASK_ACTION, formattedId));
        map.remove(String.format(JobUtils.KEY_TASK_STATUS, formattedId));
        
        StatusUpdateData[] statusList = getStatusUpdates();
        
        for (StatusUpdateData statusData : statusList) {
        	statusData.remove();
        }
    }
}
