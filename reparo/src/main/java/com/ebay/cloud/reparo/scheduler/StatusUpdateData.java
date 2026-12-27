package com.ebay.cloud.reparo.scheduler;

import java.util.Date;

import org.apache.commons.lang.StringUtils;
import org.quartz.JobDataMap;

/**
 * @author Aleksei Kornev
 */
public class StatusUpdateData {
    private final JobDataMap jobDataMap;
    private final String id;
    private String formattedId;

    public StatusUpdateData(JobDataMap jobDataMap, String id) {
        this.jobDataMap = jobDataMap;
        this.id = id;
        formattedId = id;
        if(StringUtils.contains(formattedId, ".")) {
        	formattedId = StringUtils.replace(formattedId, ".", "_");
        }
        storeCreatedDate();
    }

    public Date getCreated() {
        return JobUtils.parseDate(getDataString());
    }

    private String getDataString() {
        return jobDataMap.getString(JobUtils.generateKeyName(formattedId, JobUtils.KEY_STATUSUPDATECREATED));
    }

    private void storeCreatedDate() {
        if (getDataString() == null) {
            jobDataMap.put(JobUtils.generateKeyName(formattedId, JobUtils.KEY_STATUSUPDATECREATED), JobUtils.dateAsString(new Date()));
        }
    }

    public String getStatusMessage() {
        return jobDataMap.getString(JobUtils.generateKeyName(formattedId, JobUtils.KEY_STATUSUPDATEMESSAGE));
    }

    public void setStatusMessage(String msg) {
        jobDataMap.put(JobUtils.generateKeyName(formattedId, JobUtils.KEY_STATUSUPDATEMESSAGE), msg);
    }

    public JobStatusEnum getExecutionStatus() {
        return JobUtils.getStatus(JobUtils.generateKeyName(formattedId, JobUtils.KEY_STATUSUPDATEEXECUTIONSTATUS), jobDataMap);
    }

    public void setExecutionStatus(JobStatusEnum status) {
        jobDataMap.put(JobUtils.generateKeyName(formattedId, JobUtils.KEY_STATUSUPDATEEXECUTIONSTATUS), status.toString());
    }
    
    public void remove() {
    	jobDataMap.remove(JobUtils.generateKeyName(formattedId, JobUtils.KEY_STATUSUPDATEEXECUTIONSTATUS));
    	jobDataMap.remove(JobUtils.generateKeyName(formattedId, JobUtils.KEY_STATUSUPDATEMESSAGE));
    	jobDataMap.remove(JobUtils.generateKeyName(formattedId, JobUtils.KEY_STATUSUPDATECREATED));
    }
}
