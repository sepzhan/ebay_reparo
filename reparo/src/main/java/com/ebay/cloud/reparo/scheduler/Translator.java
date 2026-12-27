package com.ebay.cloud.reparo.scheduler;

import java.util.List;

import net.sf.json.JSONObject;

import com.ebay.cloud.reparo.scheduler.SchedulerManager.StatusDetailLevel;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.v1.common.types.JobStatus;
import com.ebay.cloud.v1.common.types.StatusUpdate;
import com.ebay.cloud.v1.common.types.TaskStatus;

public final class Translator {

    private final SchedulerManager m_scheduler;

    public Translator(SchedulerManager scheduler) {
        m_scheduler = scheduler;
    }

    public com.ebay.cloud.v1.common.types.JobId convert(JobId id) {
        if (id == null) {
            return null;
        }
        com.ebay.cloud.v1.common.types.JobId result = new com.ebay.cloud.v1.common.types.JobId();
        result.setId(id.toString());
        return result;
    }

    public JobId convert(com.ebay.cloud.v1.common.types.JobId id) {
        if (id == null || id.getId() == null) {
            return null;
        }

        // parse string form of input
        JobId result;
        try {
            result = JobId.createFromString(id.getId());
        } catch (Exception e) {
            throw new IllegalArgumentException("Bad input id" + id.getId());
        }
        return result;
    }
    
    public com.ebay.cloud.v1.common.types.JobStatus getStatus(JobStatusDetails status) 
        throws Exception {

        if (status == null) {
            return null;
        }
        JobStatus result = new JobStatus();

        final JobStateData jobStateData = status.getJobStateData();

        StatusDetailLevel level = status.getDetailLevel();
        
        if (level == null) {
            level = StatusDetailLevel.JOB_SUMMARY;
        }
        
        com.ebay.cloud.v1.common.types.StatusLevel statusLevel = translate(level);

        JobId intId = status.getId();

        result.setCreated(DateUtils.dateToXMLGregorianCalendar(status.getCreated()));
        result.setEndTime(DateUtils.dateToXMLGregorianCalendar(status.getEndTime()));
        result.setStartTime(DateUtils.dateToXMLGregorianCalendar(status.getStartTime()));
        result.setOwner(status.getOwner());
        result.setJobId(convert(intId));
        result.setExecutionStatus(translate(status.getStatus()));
        JSONObject jobInput = JobUtils.toJsonObject(jobStateData.getJsonInput());
        
        if(jobInput != null && jobInput.has(JobUtils.JOB_INPUT_JOBNAME)){
        	result.setName(jobInput.getString(JobUtils.JOB_INPUT_JOBNAME));
        } else {        
        	result.setName(intId == null ? null : intId.getName());
        }
        
        try {
            JSONObject jsonResult = null;
            if (status.getResult() != null) {
                jsonResult = JSONObject.fromObject(status.getResult());
            }
            if (jsonResult == null || jsonResult.isNullObject()) {
                jsonResult = new JSONObject();
            }

            if (jobInput != null) {
                jsonResult.put("input", jobInput);
            }

            result.setResult(String.valueOf(jsonResult));
        } catch (Exception je) {
            result.setResult(String.valueOf(status.getResult()));
            LOG.WARN(this, "Failure marshalling job status result: " + je.getMessage());
        }
        result.setStatusMessage(status.getStatusMsg());
        result.setStatusLevel(statusLevel);
        
        List<StatusUpdate> updateList;

        if (level == StatusDetailLevel.ALL) {
            final StatusUpdateData[] jobStatusUpdates = jobStateData.getStatusUpdates();

            if (jobStatusUpdates != null) {
            	StatusUpdate wsdlStatusUpdate;
            	updateList = result.getStatusUpdate();
            	
                for (StatusUpdateData statusUpdate : jobStatusUpdates) {
                    wsdlStatusUpdate = convertStatusUpdate(intId, statusUpdate);
                    updateList.add(wsdlStatusUpdate);
                }
            }
        }

        if (level == StatusDetailLevel.ALL || level == StatusDetailLevel.FINE) {
        	//move this here for listJob
            result.setAction(jobStateData.getAction());
            result.setTarget(jobStateData.getTarget());
            
            //returns the job inputs. 
            //If it has jbpm flow, return only the flow parameter.
            String jobInputStr = jobStateData.getJbpmInputString();
            
            //no jbpm flow input, not stored in FlowInputData table either
            if ((jobInputStr == null || jobInputStr.length() < 1)
            		&& jobInput != null 
            		&& !jobInput.has(JobUtils.JOB_INPUT_FLOW_INPUT_KEY)) {
            	//If it doesn't have jbpm flow, return the job input parameter.
            	jobInputStr = JobUtils.textFromJson(jobInput);
            }
            
            if (!(jobInputStr == null || jobInputStr.length() < 1)) {
            	result.setJobInput(jobInputStr);
            }

            TaskStatusData[] statusDataList = jobStateData.getAllTaskStatuses();
            
            if (statusDataList != null) {
            	TaskStatus taskStatus;
            	
                for (TaskStatusData taskData : statusDataList) {
                    if (taskData == null) {
                        continue;
                    }
                    taskStatus = new TaskStatus();
                    taskStatus.setTaskId(taskData.getId());
                    taskStatus.setName(taskData.getName());
                    taskStatus.setCreated(DateUtils.dateToXMLGregorianCalendar(taskData.getCreated()));
                    taskStatus.setStartTime(DateUtils.dateToXMLGregorianCalendar(taskData.getStartTime()));
                    taskStatus.setEndTime(DateUtils.dateToXMLGregorianCalendar(taskData.getEndTime()));
                    taskStatus.setExecutionStatus(translate(taskData.getExecutionStatus()));
                    taskStatus.setAction(taskData.getAction());
                    taskStatus.setTarget(taskData.getTarget());
                    
                    if(taskData.getResult() != null){
                    	taskStatus.setResult(taskData.getResult().toString());
                    }

                    if (level == StatusDetailLevel.ALL && taskData.getStatusUpdates() != null) {
                    	StatusUpdate statusUpdate;
                    	updateList = taskStatus.getStatusUpdate();
                    	
                        for (StatusUpdateData updateData : taskData.getStatusUpdates()) {
                            statusUpdate = convertStatusUpdate(intId, updateData);
                            updateList.add(statusUpdate);
                        }
                    }
                    result.getTaskStatus().add(taskStatus);
                }
            }
        }

        return result;
    }

    private com.ebay.cloud.v1.common.types.StatusUpdate convertStatusUpdate(JobId intId,
    		StatusUpdateData statusUpdate) {
    	
        com.ebay.cloud.v1.common.types.StatusUpdate wsdlStatusUpdate = new StatusUpdate();
        wsdlStatusUpdate.setCreated(DateUtils.dateToXMLGregorianCalendar(statusUpdate.getCreated()));
        wsdlStatusUpdate.setExecutionStatus(translate(statusUpdate.getExecutionStatus()));
        wsdlStatusUpdate.setId(intId.toString());
        wsdlStatusUpdate.setStatusMessage(statusUpdate.getStatusMessage());
        return wsdlStatusUpdate;
    }

    public com.ebay.cloud.v1.common.types.ExecutionStatus translate(JobStatusEnum s) {
        if (s == null) {
            return null;
        }
        com.ebay.cloud.v1.common.types.ExecutionStatus result =
                com.ebay.cloud.v1.common.types.ExecutionStatus.UNKNOWN;
        switch (s) {
            case SUBMITTED:
                result = com.ebay.cloud.v1.common.types.ExecutionStatus.SCHEDULED;
                break;
            case EXECUTING:
                result = com.ebay.cloud.v1.common.types.ExecutionStatus.RUNNING;
                break;
            case CANCEL_IN_PROGRESS:
                result = com.ebay.cloud.v1.common.types.ExecutionStatus.CANCEL_IN_PROGRESS;
                break;
            case PAUSED:
                result = com.ebay.cloud.v1.common.types.ExecutionStatus.PAUSED;
                break;
            case COMPLETED:
                result = com.ebay.cloud.v1.common.types.ExecutionStatus.COMPLETED;
                break;
            case ERROR:
                result = com.ebay.cloud.v1.common.types.ExecutionStatus.FAILED;
                break;
            case CANCELLED:
                result = com.ebay.cloud.v1.common.types.ExecutionStatus.CANCELLED;
                break;
            case UNKNOWN:
                result = com.ebay.cloud.v1.common.types.ExecutionStatus.UNKNOWN;
                break;
            case WARNING:
                result = com.ebay.cloud.v1.common.types.ExecutionStatus.WARNING;
                break;
        }
        return result;
    }
    
    public static JobStatusEnum translate(com.ebay.cloud.v1.common.types.ExecutionStatus s) {
        if (s == null) {
            return null;
        }
        JobStatusEnum result =  JobStatusEnum.UNKNOWN;
        switch (s) {
            case SCHEDULED:
                result = JobStatusEnum.SUBMITTED;
                break;
            case RUNNING:
                result = JobStatusEnum.EXECUTING;
                break;
            case CANCEL_IN_PROGRESS:
                result = JobStatusEnum.CANCEL_IN_PROGRESS;
                break;
            case PAUSED:
                result = JobStatusEnum.PAUSED;
                break;
            case COMPLETED:
                result = JobStatusEnum.COMPLETED;
                break;
            case FAILED:
                result = JobStatusEnum.ERROR;
                break;
            case CANCELLED:
                result = JobStatusEnum.CANCELLED;
                break;
            case UNKNOWN:
                result = JobStatusEnum.UNKNOWN;
                break;
            case WARNING:
                result = JobStatusEnum.WARNING;
                break;         	
        }
        return result;
    }   

    public com.ebay.cloud.v1.common.types.StatusLevel translate(StatusDetailLevel l) {
        if (l == null) {
            return null;
        }
        com.ebay.cloud.v1.common.types.StatusLevel result =
                com.ebay.cloud.v1.common.types.StatusLevel.JOB;
        switch (l) {
            case ALL:
                result = com.ebay.cloud.v1.common.types.StatusLevel.ALL;
                break;
            case FINE:
                result = com.ebay.cloud.v1.common.types.StatusLevel.TASK;
                break;
            case JOB_DETAIL:
            case JOB_SUMMARY:
                result = com.ebay.cloud.v1.common.types.StatusLevel.JOB;
                break;
        }
        return result;
    }
}
