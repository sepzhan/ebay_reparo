package com.ebay.cloud.reparo.api.data;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.List;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.config.Health;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.util.JsonUtil;
import com.ebay.cloud.reparo.util.LOG;
import com.thoughtworks.xstream.annotations.XStreamAlias;

@XStreamAlias("status")
final public class PaasStatus {

    public static final int OK = 200;
    public static final int ACCEPTED = 202;
    public static final int BADREQUEST = 400;
    public static final int NOTFOUND = 404;
    public static final int ERROR = 500;
    public static final int NOTSTRATUS = 503;
    public static final int INPROGRESS = 100;

    private int statusCode = ERROR;
    private String status = "ERROR";
    private String messageCode = null;
    private String message = null;
    private String errorMessage = null;
    private String redirectMessage = null;
    private String user = "anonymous";
    private int executionMsec = 0;
    private String exceptionStack = null;
    private boolean reparoHealthy;
    private boolean siteOutage;
    private List<PaasOutage> outages;
    private final long systemTime;

    public PaasStatus() {
        this.systemTime = System.currentTimeMillis() / 1000;
        JobsManager jobsManager = null;
        try {
            jobsManager = JobsManager.getInstance();
            this.siteOutage = PaasContext.isSiteOutage();
            this.reparoHealthy = PaasContext.isHealthy() && jobsManager != null && !jobsManager.isPaused();
        } catch (Exception e) {
            this.siteOutage = true;
            this.reparoHealthy = false;
            LOG.ERROR(this, e, "Failure initializing Site Outage or JobsManager");
        }

        if (this.siteOutage || !this.reparoHealthy) {
            this.outages = new ArrayList<PaasOutage>();
            if (this.siteOutage) {
                outages.add(new PaasOutage(Health.OUTAGE_MMI));
            }
            boolean jobsFound = false;
            List<Integer> codes = PaasContext.getOutageCodes();
            if (codes != null && codes.size() > 0) {
                for (int code : codes) {
                    if (code == Health.OUTAGE_JOBS) {
                        jobsFound = true;
                    }
                    outages.add(new PaasOutage(code));
                }
            }
            if (!jobsFound && (jobsManager == null || jobsManager.isPaused())) {
                outages.add(new PaasOutage(Health.OUTAGE_JOBS));
            }
        } else if (!StringUtils.isBlank(PaasContext.getProperty("ctx.notice"))) {
            // Show permanent notice.
            this.outages = new ArrayList<PaasOutage>();
            outages.add(new PaasOutage(1, PaasContext.getProperty("ctx.notice")));
        }
    }

    public int getStatusCode() {
        return this.statusCode;
    }
    public void setStatusCode(int statusCode) {
        this.statusCode = statusCode;

        if (statusCode == OK)
            this.status = "OK";
        else if (statusCode == ACCEPTED)
            this.status = "ACCEPTED";
        else if (statusCode == BADREQUEST)
            this.status = "BAD REQUEST";
        else
            this.status = "ERROR";
    }

    public String getStatus() {
        return this.status;
    }
    public boolean isSiteOutage() {
        return this.siteOutage;
    }
    public String getOutageMessage() {
        StringBuilder sb = new StringBuilder();
        if (this.outages != null) {
            for (PaasOutage outage : this.outages) {
                sb.append(outage.getErrorReason()).append(' ');
            }
        }
        return sb.toString();
    }
    public boolean isHealthy() {
        return this.reparoHealthy;
    }

    public String getMessageCode() {
        return messageCode;
    }

    public void setMessageCode(String messageCode) {
        this.messageCode = messageCode;
    }

    public String getMessage() {
        return this.message;
    }
    public void setMessage(String message) {
        this.message = JsonUtil.escapeMessage(message);
    }
    
    public void setPureMessage(String message) {
        this.message = message;
    }
    
    public String getErrorMessage() {
        return errorMessage;
    }

    public void setErrorMessage(String errorMessage) {
        this.errorMessage = errorMessage;
    }

    public String getUser() {
        return this.user;
    }
    public void setUser(String user) {
        this.user = user;
    }

    public long getSystemTime() {
        return this.systemTime;
    }

    public int getExecutionMsec() {
        return this.executionMsec;
    }
    public void setExecutionMsec(int sec) {
        this.executionMsec = sec;
    }

    public void setExceptionStack(String ex) {
        this.exceptionStack = JsonUtil.escape(ex);
    }
    public void setExceptionStack(Throwable ex) {
        if (ex != null) {
            StringWriter sw = new StringWriter();
            PrintWriter pw = new PrintWriter(sw);

            ex.printStackTrace(pw);
            StringBuffer tmp = sw.getBuffer();
            this.exceptionStack = JsonUtil.escape(tmp.toString());
        }
    }

    public String getExceptionStack() {
        return this.exceptionStack;
    }

	public String getRedirectMessage() {
		return redirectMessage;
	}

	public void setRedirectMessage(String redirectMessage) {
		this.redirectMessage = redirectMessage;
	}
}
