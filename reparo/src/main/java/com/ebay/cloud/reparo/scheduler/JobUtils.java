package com.ebay.cloud.reparo.scheduler;

import java.io.IOException;
import java.io.StringWriter;
import java.text.DateFormat;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.TimeZone;
import java.util.UUID;

import net.sf.json.JSON;
import net.sf.json.JSONArray;
import net.sf.json.JSONException;
import net.sf.json.JSONNull;
import net.sf.json.JSONObject;

import org.quartz.JobDataMap;
import org.quartz.JobDetail;

import com.ebay.cloud.reparo.util.LOG;

public final class JobUtils {

    // Keys for job state map
    static final String KEY_JOBCLASS = "@jobclass";
    public static final String KEY_JOBSTATUS = "@jobstatus";
    static final String KEY_JOBSTATUSMSG = "@jobstatusmsg";
    static final String KEY_JOBSTAGE = "@jobstage";
    static final String KEY_JOBINPUT = "@jobinput";
    static final String KEY_JOBRESULT = "@jobresult";
    static final String KEY_JOBCREATEDATE = "@jobcreatedate";
    public static final String KEY_JOBSTARTDATE = "@jobstartdate";
    public static final String KEY_JOBENDDATE = "@jobenddate";
    static final String KEY_JOBOWNER = "@jobowner";
    static final String KEY_JOBTARGET = "@jobtarget";
    static final String KEY_JOBACTION = "@jobaction";
    static final String JOBSTATUSUPDATE_PREFIX = "@job/statusupdate";
    static final String KEY_STATUSUPDATECREATED = "created";
    static final String KEY_STATUSUPDATEMESSAGE = "statusmessage";
    static final String KEY_STATUSUPDATEEXECUTIONSTATUS = "executionstatus";
    
    public static final String KEY_IS_REPLACE_JOB = "@jobisreplace";
    
    public static final String KEY_JOBRUNSONHOST_V2 = "@jobrunsonhost";
    public static final String KEY_BUSINESS_ID_KEY_V2 = "@jobbusinessidkey";

    static final String KEY_TASKS = "@tasks";
    // static final String KEY_TASK = "@tasks/%s";
    static final String KEY_TASK_NAME = "@tasks/%s/@name";
    static final String KEY_TASK_ACTION = "@tasks/%s/@action";
    static final String KEY_TASK_TARGET = "@tasks/%s/@target";
    static final String KEY_TASK_RESULT = "@tasks/%s/@result";
    static final String KEY_TASK_CREATED = "@tasks/%s/@created";
    static final String KEY_TASK_STARTTIME = "@tasks/%s/@starttime";
    static final String KEY_TASK_ENDTIME = "@tasks/%s/@endtime";
    static final String KEY_TASK_STATUS = "@tasks/%s/@status";
    // static final String KEY_TASK_STATUS_UPDATES_COUNT = "@tasks/%s/statuses/@count";
    // static final String KEY_TASK_STATUS_UPDATES_PREFIX = "@tasks/%s/@statuses/%s";
    static final String KEY_COUNT = "count";
    static final String KEY_STATUSES = "statuses";

    static final String CONTEXT_KEY_PREFIX = "@@";
    
	// public static final String CONTEXT_KEY_SEACH_CLASS = "$search_class";
	
	/**
	 * This key must be used to the set the searchable context, and also searchable 
     * context must be 
	 */
	// public static final String CONTEXT_KEY_SEARCHABLE_CLASS = "$SearchableClazzCtx";
	
	/**
	 * The JSON key in jobInput for the environment value
	 */
	public static final String JOB_INPUT_KEY_ENVIRONEMNT = "@jobenvironment";
    public static final String JOB_INPUT_JOBNAME = "@jobName";
    public static final String JOB_INPUT_FLOW_INPUT = "qd_wf_input";
    public static final String JOB_INPUT_FLOW_INPUT_KEY = "qd_wf_in_key";
	static final String TRIGGER_NAME_PREFIX = "Trigger-";
	public static final String TRIGGER_GROUP_CRON = "CronTriggers";
	public static final String TRIGGER_GROUP_CRON_RUNNOW = "CronTriggersRunNow";

    static final String DATE_FORMAT_STR = "yyyy-MM-dd-HH:mm:ss.SSS'z'Z";  // use GMT-7
    static final TimeZone s_timeZone = TimeZone.getTimeZone("GMT-7");
    static final String ID_FORMAT = "%s/%s";
    
    public static final String CONTEXT_KEY_JSON_INPUT_MONGO_CLASS = "$json_input_mongo";
    
    // public static final String UNDEFINED_HOST = "UNDEFINED_HOST";
    
    // JSON utilities
    
    public static JSONObject toJsonObject(JSON input) {
    	JSONObject jsonObject = null;
    	
        if(!(input == null || input == JSONNull.getInstance())) {
        	jsonObject = (JSONObject)input;
        }
        
        return jsonObject;
    }

    public static JSON jsonFromText(String text) {
        if (text == null) {
            return JSONNull.getInstance();
        }

        JSON result;

        try {
            result = JSONObject.fromObject(text);
        } catch (JSONException e) {
            try {
                // object didn't work, try array
                result = JSONArray.fromObject(text);
            } catch (JSONException ee) {
                // give up
                throw new IllegalArgumentException("Unrecognized JSON string: " + text, ee);
            }
        }

        return result;
    }

    public static String textFromJson(JSON json) {
        if (json == null) {
            return textFromJson(JSONNull.getInstance());
        }
        StringWriter w = new StringWriter();
        json.write(w);
        w.flush();
        try {
            w.close();
        } catch (IOException e) {
            throw new JSONException("error writing JSON object to string " + w.toString(), e);
        }
        return w.toString();
    }

    static Date parseDate(DateFormat df, String s) {
        if (s == null) {
            return null;
        }
        Date result = null;
        try {
            result = df.parse(s);
        } catch (Exception e) {
            LOG.WARN(JobUtils.class, e, "Error parsing date " + s);
        }
        return result;
    }

    static Date parseDate(String s) {
        if (s == null) {
            return null;
        }
        DateFormat df = new SimpleDateFormat(DATE_FORMAT_STR);
        df.setTimeZone(s_timeZone);
        Date result = null;
        try {
            result = df.parse(s);
        } catch (Exception e) {
            LOG.WARN(JobUtils.class, e, "Error parsing date " + s);
        }
        return result;
    }

    static Date parseDateFromString(String s) {
        SimpleDateFormat df = new SimpleDateFormat(DATE_FORMAT_STR);
        df.setTimeZone(s_timeZone);
        return parseDate(df, s);
    }

    static Date parseDateFromShortString(String s) {
        SimpleDateFormat df = new SimpleDateFormat("yyyy-MM-dd");
        df.setTimeZone(s_timeZone);
        return parseDate(df, s);
    }

    public static String dateAsString(Date d) {
        DateFormat df = new SimpleDateFormat(DATE_FORMAT_STR);
        df.setTimeZone(s_timeZone);

        return df.format(d);
    }

    static String dateAsShortString(Date d) {
        DateFormat df = new SimpleDateFormat("yyyy-MM-dd");
        df.setTimeZone(s_timeZone);

        return df.format(d);
    }

    static String dateAsTimeString(Date d) {
        DateFormat df = new SimpleDateFormat("HH:mm:ss.SSS'z'Z");
        df.setTimeZone(s_timeZone);

        return df.format(d);
    }

    static void populateStatus(JobStatusDetails result, JobDetail d) {
        populateStatus(result, d.getJobDataMap());
    }
    
    static void populateStatus(JobStatusDetails result, JobDataMap map) {
        DateFormat df = new SimpleDateFormat(DATE_FORMAT_STR);
        df.setTimeZone(s_timeZone);

        result.setCreated(parseDate(df, map.getString(KEY_JOBCREATEDATE)));
        result.setStartTime(parseDate(df, map.getString(KEY_JOBSTARTDATE)));
        result.setEndTime(parseDate(df, map.getString(KEY_JOBENDDATE)));
        result.setResult(map.getString(KEY_JOBRESULT));

        JobStatusEnum status = JobStatusEnum.UNKNOWN;
        String statusStr = map.getString(KEY_JOBSTATUS);
        if (statusStr != null) {
            try {
                status = JobStatusEnum.valueOf(statusStr);
            } catch (Exception e) {
                LOG.WARN(JobUtils.class, e, "Error parsing status " + statusStr);
            }
        }
        result.setStatus(status);

        result.setStatusMsg(map.getString(KEY_JOBSTATUSMSG));

        String owner = map.getString(KEY_JOBOWNER);
        if (owner == null) {
            owner = "anonymous";
        }
        result.setOwner(owner);
    }

    static JobStatusEnum getStatus(String key, JobDataMap map) {
        JobStatusEnum status = JobStatusEnum.UNKNOWN;
        String statusStr = map.getString(key);
        if (statusStr != null) {
            try {
                status = JobStatusEnum.valueOf(statusStr);
            } catch (Exception e) {
                LOG.WARN(JobUtils.class, e, "Error parsing status " + statusStr);
            }
        }

        return status;
    }

    static JSONArray getJobStatusUpdateIds(String key, JobDataMap map) {
        String ids_value = map.getString(key);
        JSONArray ids = new JSONArray();
        if (ids_value != null && !ids_value.isEmpty()) {
            ids = JSONArray.fromObject(ids_value);
        }
        return ids;
    }

    static String generateId(String prefix) {
        return String.format(ID_FORMAT, prefix, UUID.randomUUID().toString());
    }

    static String generateKeyName(String id, String key) {
        return String.format(ID_FORMAT, id, key);
    }
}
