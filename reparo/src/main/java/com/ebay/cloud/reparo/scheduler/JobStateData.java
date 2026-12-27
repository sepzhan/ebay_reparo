package com.ebay.cloud.reparo.scheduler;

import java.util.ArrayList;
import java.util.Date;
import java.io.StringWriter;
import java.io.PrintWriter;

import net.sf.json.JSON;
import net.sf.json.JSONArray;
import net.sf.json.JSONNull;

import org.quartz.JobDataMap;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.ServletUtils;

public class JobStateData {

    public static final int INITIAL_STAGE = 0;
    public static final int MAX_STAGE = 100000;

    // DB fails if messages are too large (write failure) so truncate to max
    public static final int MAX_MSG = PaasContext.getIntProperty("job.maxMessage", 1024);
    public static final int MAX_STACK = PaasContext.getIntProperty("job.maxStack", 512);
    public static final int MAX_JOB_RESULT = PaasContext.getIntProperty("job.maxJobResult", 0);

    final JobDataMap m_map;
    // JSONArray tasksJsonArray;
    // ArrayNode tasksJsonArrayV2;

    public JobStateData(JobDataMap _map) {
        if (_map == null) {
            throw new IllegalArgumentException("map cannot be null");
        }
        m_map = _map;
    }

    public synchronized StatusUpdateData changeJobData(final JobStatusEnum status, 
        final Throwable ex, final String msg) {
        final StatusUpdateData lastStatusUpdate = StatusUpdateDataUtil.getLastStatusUpdateDate(JobUtils.JOBSTATUSUPDATE_PREFIX, m_map);
        if (lastStatusUpdate == null || 
            !lastStatusUpdate.getExecutionStatus().equals(status) || 
            !lastStatusUpdate.getStatusMessage().equals(msg)) {

            setStatus(status);
            if ((ex != null) && !(ex instanceof java.lang.IllegalArgumentException)) {
                StringBuilder buf = new StringBuilder();
                buf.append(msg);
                StringWriter sw = new StringWriter();
                PrintWriter pw = new PrintWriter(sw);

                StringBuffer tmp = sw.getBuffer();
                tmp.append('\n');    // start stack trace on its own line
                ex.printStackTrace(pw);
                buf.append(" **** ");
                buf.append(ServletUtils.formatString(tmp.toString(), MAX_STACK, true));
                setStatusMsg(buf.toString());
            } else {
                setStatusMsg(msg);
            }
            return createStatusUpdateData();
        }
        return lastStatusUpdate;
    }
    
    public synchronized StatusUpdateData changeJobData(final JobStatusEnum status, 
        final Throwable ex, final String msg, int maxLength) {
        final StatusUpdateData lastStatusUpdate = StatusUpdateDataUtil.getLastStatusUpdateDate(JobUtils.JOBSTATUSUPDATE_PREFIX, m_map);
        if (lastStatusUpdate == null || 
            !lastStatusUpdate.getExecutionStatus().equals(status) || 
            !lastStatusUpdate.getStatusMessage().equals(msg)) {

            setStatus(status);
            if ((ex != null) && !(ex instanceof java.lang.IllegalArgumentException)) {
                StringBuilder buf = new StringBuilder();
                buf.append(msg);
                StringWriter sw = new StringWriter();
                PrintWriter pw = new PrintWriter(sw);

                StringBuffer tmp = sw.getBuffer();
                tmp.append('\n');    // start stack trace on its own line
                ex.printStackTrace(pw);
                buf.append(" **** ");
                buf.append(ServletUtils.formatString(tmp.toString(), MAX_STACK, true));
                setStatusMsg(buf.toString(),maxLength);
            } else {
                setStatusMsg(msg,maxLength);
            }
            return createStatusUpdateData();
        }
        return lastStatusUpdate;
    }

    public String getTarget() {
        return m_map.getString(JobUtils.KEY_JOBTARGET);
    }

    public synchronized void setTarget(String target) {
        m_map.put(JobUtils.KEY_JOBTARGET, target);
    }

    public String getAction() {
        return m_map.getString(JobUtils.KEY_JOBACTION);
    }

    public synchronized void setAction(String action) {
        m_map.put(JobUtils.KEY_JOBACTION, action);
    }


    private void setStatus(JobStatusEnum status) {
        if (status != null) {
            m_map.put(JobUtils.KEY_JOBSTATUS, status.toString());
        }
    }

    private void setStatusMsg(String msg) {
        if (msg != null) {
            m_map.put(JobUtils.KEY_JOBSTATUSMSG, 
                ServletUtils.formatString(msg, MAX_MSG, true));
        }
    }
    
    private void setStatusMsg(String msg, int maxLength) {
    	if(maxLength<1) {
    		maxLength = MAX_MSG;
    	}
        if (msg != null) {
            m_map.put(JobUtils.KEY_JOBSTATUSMSG, 
                ServletUtils.formatString(msg, maxLength, true));
        }
    }

    public int getJobStage() {
        String jobStage = m_map.getString(JobUtils.KEY_JOBSTAGE);
        int result = INITIAL_STAGE;
        if (jobStage != null) {
            try {
                result = Integer.parseInt(jobStage);
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("bad job stage " + jobStage, e);
            }
        }
        if (result < INITIAL_STAGE || result > MAX_STAGE) {
            throw new IllegalArgumentException("bad job stage " + jobStage);
        }
        return result;
    }

    public void setJobStage(int stage) {
        if (stage < INITIAL_STAGE || stage > MAX_STAGE) {
            throw new IllegalArgumentException("bad job stage " + stage);
        }
        synchronized(this) {
        	m_map.putAsString(JobUtils.KEY_JOBSTAGE, stage);
        }
    }

    public JSON getJsonResult() {
        String resultTxt = m_map.getString(JobUtils.KEY_JOBRESULT);
        return JobUtils.jsonFromText(resultTxt);
    }

    public void setJsonResult(JSON jsonResult) throws JobException {
        String tresult = JobUtils.textFromJson(jsonResult);
        if (tresult != null && MAX_JOB_RESULT > 0 && tresult.length() > MAX_JOB_RESULT) {
            LOG.ERROR(this, "Job exceeds max: " + tresult);
            throw new JobException("Job result map exceeds max (" +
                MAX_JOB_RESULT + "), internal code error");
        }
        synchronized(this) {
        	m_map.put(JobUtils.KEY_JOBRESULT, tresult);
        }
    }

    private StatusUpdateData createStatusUpdateData() {
        final StatusUpdateData statusUpdateData = StatusUpdateDataUtil.createStatusUpdate(JobUtils.JOBSTATUSUPDATE_PREFIX, m_map);
        statusUpdateData.setExecutionStatus(JobUtils.getStatus(JobUtils.KEY_JOBSTATUS, m_map));
        statusUpdateData.setStatusMessage(m_map.getString(JobUtils.KEY_JOBSTATUSMSG));
        return statusUpdateData;
    }


    public JSON getJsonInput() {
        String inputTxt = m_map.getString(JobUtils.KEY_JOBINPUT);
        return JobUtils.jsonFromText(inputTxt);
    }

//    void  setJsonInput(JSON jsonInput) {
//        String inputTxt = JobUtils.textFromJson(jsonInput);
//        m_map.put(JobUtils.KEY_JOBINPUT, inputTxt);
//    }
    
    public String getJbpmInputString() {
    	return m_map.getString(JobUtils.JOB_INPUT_FLOW_INPUT);
    }

    public String getOwner() {
        return m_map.getString(JobUtils.KEY_JOBOWNER);
    }

    public String getContextValue(String key) {
        if (key == null || key.trim().length() == 0) {
            return null;
        }
        return m_map.getString(JobUtils.CONTEXT_KEY_PREFIX + key.trim());
    }

    public void putContextValue(String key, String value) {
        if (key == null) {
            throw new NullPointerException("key cannot be null");
        }
        if (key.trim().length() == 0) {
            throw new IllegalArgumentException("key cannot be empty or only whitespace");
        }
        synchronized(this) {
        	m_map.put(JobUtils.CONTEXT_KEY_PREFIX + key.trim(), value);
        }
    }

    public synchronized void removeContxtKey(String key) {
        if (key != null && key.trim().length() > 0) {
            m_map.remove(JobUtils.CONTEXT_KEY_PREFIX + key.trim());
        }
    }

    public boolean containsContextKey(String key) {
        if (key == null || key.trim().length() == 0) {
            return false;
        }
        return m_map.containsKey(JobUtils.CONTEXT_KEY_PREFIX + key.trim());
    }

    public String[] getContextKeys() {
        ArrayList<String> result = new ArrayList<String>(m_map.size());
        for (Object key : m_map.keySet()) {
            if (!(key instanceof String) || key == null) {
                continue;
            }
            String keyStr = (String) key;
            if (keyStr.length() <= JobUtils.CONTEXT_KEY_PREFIX.length() ||
                    !(keyStr.startsWith(JobUtils.CONTEXT_KEY_PREFIX))) {
                continue;
            }
            result.add(keyStr.substring(JobUtils.CONTEXT_KEY_PREFIX.length()));
        }
        return result.toArray(new String[result.size()]);
    }

    public StatusUpdateData[] getStatusUpdates() {
        return StatusUpdateDataUtil.getStatusUpdateData(JobUtils.JOBSTATUSUPDATE_PREFIX, m_map);
    }

	private JSONArray getTasks() {
		JSON tasksJson = JSONNull.getInstance();
		try {
			tasksJson = JobUtils.jsonFromText(m_map.getString(JobUtils.KEY_TASKS));
		} catch (Exception e) {
			LOG.ERROR(this, e, "Failed to get tasks of job:" + e.getMessage());
		}

		if (tasksJson == JSONNull.getInstance() || !tasksJson.isArray()) {
			tasksJson = new JSONArray();
		}
		return (JSONArray) tasksJson;
	}

//    private ArrayNode getTasksV2() {
//		if (tasksJsonArrayV2 == null) {
//			tasksJsonArrayV2 = JacksonUtil.readValue(m_map.getString(JobUtils.KEY_TASKS), ArrayNode.class);
//			
//			if (tasksJsonArrayV2 == null) {
//				tasksJsonArrayV2 = JsonNodeFactory.instance.arrayNode();
//			}
//		}
//		return tasksJsonArrayV2;
//    }

    public synchronized TaskStatusData addTaskStatus(String taskId, String taskName) {
        JSONArray tasks = getTasks();
        
        if (tasks.contains(taskId)) {
            throw new RuntimeException("Job already has task with id: " + taskId);
        }
        
        tasks.add(taskId);
        
        m_map.put(JobUtils.KEY_TASKS, JobUtils.textFromJson(tasks));

        TaskStatusData taskStatus = new TaskStatusData(taskId, m_map);
        taskStatus.setName(taskName);
        taskStatus.setCreated(new Date());
        return taskStatus;
    }

    public TaskStatusData getTaskStatus(String taskId) {
        JSONArray tasks = getTasks();
        
        if (!tasks.contains(taskId)) {
            return null;
        }
        return new TaskStatusData(taskId, m_map);
    }

    public TaskStatusData[] getAllTaskStatuses() {
        JSONArray tasks = getTasks();
        TaskStatusData[] result = new TaskStatusData[tasks.size()];
        int index = 0;
        
        for (Object task : tasks) {
            if (!(task instanceof String) || 
                (task == null) ||
                (task instanceof net.sf.json.JSONNull)) {
                continue;
            }
            String id = (String) task;
            result[index] = new TaskStatusData(id, m_map);
            index++;
        }
        return result;
    }
    
    public synchronized void removeTaskStatus(TaskStatusData task) {
    	JSONArray tasks = getTasks();
    	
    	tasks.remove(task.getId());
    	
    	m_map.put(JobUtils.KEY_TASKS, JobUtils.textFromJson(tasks));
    	
    	((TaskStatusData)task).remove();
    }
    
    public String getRunsOnHost() {
        return m_map.getString(JobUtils.KEY_JOBRUNSONHOST_V2);
    }
}
