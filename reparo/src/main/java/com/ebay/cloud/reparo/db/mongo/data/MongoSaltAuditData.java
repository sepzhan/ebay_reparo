package com.ebay.cloud.reparo.db.mongo.data;

import com.ebay.cloud.reparo.salt.SaltConstants;
import com.ebay.cloud.reparo.workflow.util.JacksonUtil;
import com.mongodb.BasicDBObject;
import net.sf.json.JSONObject;
import org.apache.commons.lang.StringUtils;
import org.mongodb.morphia.annotations.Entity;
import org.mongodb.morphia.annotations.Id;
import org.mongodb.morphia.annotations.Indexed;

import java.text.SimpleDateFormat;
import java.util.Date;

@Entity("mongosaltauditdata")
public class MongoSaltAuditData  extends BasicDBObject {
    @Id
    private String _id;
    @Indexed
    protected Date createDate;
    private String host;
    private String jobid;
    private Date startTime;
    private Date endTime = new Date(Long.MIN_VALUE);
    private boolean timeout;
    private boolean complete;
    private String jobresult="";
    private int exitcode=-1;

    public String get_id() {
        if(StringUtils.isBlank(_id)){
            _id = super.getString("_id");
        }
        return _id;
    }

    public void set_id(Object _id) {
        this._id = _id.toString();
        super.put("_id",_id);

    }

    public String gethost() {
        if(StringUtils.isBlank(host)){
            host = super.getString("actionName");
        }
        return host;
    }

    public void sethost(String host) {
        this.host = host;
        super.put("host",host);
    }

    public String getjobid() {
        if(StringUtils.isBlank(jobid)){
            jobid = super.getString("jobid");
        }
        return jobid;
    }

    public void setjobid(String jobid) {
        this.jobid = jobid;
        super.put("jobid",jobid);
    }

    public Date getstartTime() {
        if(startTime==null){
            startTime = super.getDate("startTime");
        }
        return startTime;
    }

    public void setstartTime(Date startTime) {
        this.startTime = startTime;
        super.put("startTime",startTime);
    }

    public Date getendTime() {
        if(endTime==null){
            endTime = super.getDate("endTime");
        }
        return endTime;
    }

    public void setendTime(Date endTime) {
        this.endTime = endTime;
        super.put("endTime",endTime);
    }

    public boolean istimeout() {
        timeout = super.getBoolean("timeout");
        return timeout;
    }

    public void settimeout(boolean timeout) {
        this.timeout = timeout;
        super.put("timeout",timeout);
    }

    public String getjobresult() {
        if(StringUtils.isBlank(jobresult)){
            jobresult = super.getString("jobresult");
        }
        return jobresult;
    }

    public void setjobresult(String jobresult) {
        this.jobresult = jobresult;
        super.put("jobresult",jobresult);
    }

    public boolean iscomplete() {
        complete = super.getBoolean("complete");
        return complete;
    }

    public void setcomplete(boolean complete) {
        this.complete = complete;
        super.put("complete",complete);
    }

    public void setexitcode(int exitcode){
        this.exitcode = exitcode;
        super.put("exitcode",exitcode);
    }

    public int getexitcode(int exitcode){
        this.exitcode=super.getInt("exitcode");
        return this.exitcode;
    }

    public Date getCreateDate() {
        if(createDate ==null){
            createDate = super.getDate("createDate");
        }
        return createDate;
    }

    public void setCreateDate(Date createDate) {
        super.put("createDate", this.createDate);
        this.createDate = createDate;
    }

    static class MongoSaltAuditDataBuilder{
        private String host;
        private String jobid;
        private Date startTime;
        private Date endTime;
        private boolean timeout;
        private boolean complete;
        private String jobresult;
        private int exitCode=-9999;


        public MongoSaltAuditData.MongoSaltAuditDataBuilder setHost(String host) {
            this.host = host;
            return this;
        }

        public MongoSaltAuditData.MongoSaltAuditDataBuilder setJobId(String jobid) {
            this.jobid = jobid;
            return this;
        }

        public MongoSaltAuditData.MongoSaltAuditDataBuilder setStartTime(Date startTime) {
            this.startTime = startTime;
            return this;
        }

        public MongoSaltAuditData.MongoSaltAuditDataBuilder setEndTime(Date endTime) {
            this.endTime = endTime;
            return this;
        }

        public MongoSaltAuditData.MongoSaltAuditDataBuilder isTimeout(boolean timeout) {
            this.timeout = timeout;
            return this;
        }

        public MongoSaltAuditData.MongoSaltAuditDataBuilder isComplete(boolean complete) {
            this.complete = complete;
            return this;
        }

        public MongoSaltAuditData.MongoSaltAuditDataBuilder setExitCode(int exitCode) {
            this.exitCode = exitCode;
            return this;
        }

        public MongoSaltAuditData.MongoSaltAuditDataBuilder setjobresult(String jobresult) {
            this.jobresult = jobresult;
            return this;
        }

        public MongoSaltAuditData build(){
            MongoSaltAuditData auditData = new MongoSaltAuditData();
            auditData.sethost(host);
            auditData.setjobid(jobid);
            auditData.set_id(jobid);
            auditData.setcomplete(complete);
            auditData.setstartTime(startTime);
            auditData.setendTime(endTime);
            auditData.settimeout(timeout);
            auditData.setexitcode(exitCode);
            auditData.setjobresult(jobresult);
            auditData.setCreateDate(startTime);
            return auditData;
        }

        public static MongoSaltAuditData.MongoSaltAuditDataBuilder newInstance(){
            return new MongoSaltAuditData.MongoSaltAuditDataBuilder();
        }

        public static MongoSaltAuditData.MongoSaltAuditDataBuilder newInstance(String jobDetails){
            if(StringUtils.isBlank(jobDetails)){
                return new MongoSaltAuditData.MongoSaltAuditDataBuilder();
            }
            JSONObject jsonObject = JacksonUtil.readValue(jobDetails,JSONObject.class);
            if(jsonObject==null||!jsonObject.containsKey("return")){
                return new MongoSaltAuditData.MongoSaltAuditDataBuilder();
            }
            JSONObject returnData = (JSONObject) jsonObject.getJSONArray("return").get(0);
            String host = returnData.getString("Query");
            Boolean completed = returnData.getBoolean("Complete");
            String jobId = returnData.getString("jid");
            String startTimeStr = returnData.getString("StartTime");
            Date startTime= null;
            if(StringUtils.isNotBlank(startTimeStr)){
                try{
                    startTime = new SimpleDateFormat("yyyy, MMM dd HH:mm:ss.SSSSSS").parse(startTimeStr);
                }catch (Exception e){
                    //ignore
                }
            }

            JSONObject jobResult = returnData.getJSONObject("Result");
            if(jobResult.containsKey(host)){
                jobResult = jobResult.getJSONObject(host);
            }
            int returnCode = jobResult.containsKey(SaltConstants.JOB_RESULT_RETURN_CODE)?jobResult.getInt(SaltConstants.JOB_RESULT_RETURN_CODE):-9999;
            String returnLog = jobResult.containsKey(SaltConstants.JOB_RESULT_RETURN_RESULT)?jobResult.getString(SaltConstants.JOB_RESULT_RETURN_RESULT):"";

            MongoSaltAuditData.MongoSaltAuditDataBuilder builder = new MongoSaltAuditData.MongoSaltAuditDataBuilder();
            builder.setHost(host);
            builder.setJobId(jobId);
            builder.setExitCode(returnCode);
            builder.setStartTime(startTime);
            builder.setjobresult(returnLog);
            builder.isComplete(completed);

            return builder;
        }

    }
}
