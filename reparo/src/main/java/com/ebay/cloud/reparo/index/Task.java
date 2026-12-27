package com.ebay.cloud.reparo.index;

import com.ebay.cloud.reparo.util.DateUtil;
import com.ebay.cloud.reparo.util.LOG;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.Date;

abstract public class Task implements Comparable {
    private boolean m_run;
    private boolean m_running;
    private boolean m_cancelled;
    private boolean m_failed;
    private boolean m_interactive;
    private Date m_startTime;
    private Date m_completeTime;
    private Date m_cancelTime;
    private long m_duration;
    private String m_status;
    private Throwable m_throwable;
    private final String m_name;
    private final String m_description;

    public Task(String name, String description) {
        m_name = name;
        m_description = description;
    }

    abstract public boolean build();

    public void run() {
        start();
        m_cancelled = false;
        try {
            if (!build()) {
                setStatus("Failed building index.");
            } else {
                setStatus("Building index complete.");
            }
        } finally {
            done(false);
        }
    }

    public boolean isCancelled() {
        return m_cancelled;
    }

    public void interrupt() {
        m_cancelled = true;
    }

    public int compareTo(Object obj) {
        if (obj instanceof Task)
            return m_name.compareTo(((Task)obj).getName());
        return 0;
    }

    public void execute(Runnable task, boolean interactive) {
        if (isRunning())
            return;
        try
        {
            m_interactive = interactive;
            start();
            Thread thread = new Thread(task, getName());
            thread.setDaemon(true);
            thread.setPriority(Thread.NORM_PRIORITY-1);
            thread.start();
        } catch (Exception e) {
            m_interactive = false;
            LOG.ERROR(this, e, "Failure executing task: " + getName());
        }
    }

    public String getName() {
        return m_name;
    }

    public String getDescription() {
        return m_description;
    }

    public String getInfo() {
        if (m_running)
        {
            if (m_cancelled)
                return "Cancelling";
            else
                return "Running";
        }

        if (m_cancelled)
            return "Cancelled";

        if (m_failed)
            return "Failed";

        return "Idle";
    }

    public boolean hasRun() {
        return m_run;
    }

    public boolean isRunning() {
        return m_running;
    }

    public boolean isInteractive() {
        return m_interactive;
    }

    public boolean wasCancelled() {
        return m_cancelled;
    }

    public boolean hasFailed() {
        return m_failed;
    }

    public void start() {
        m_startTime = new Date();
        m_completeTime = null;
        m_cancelTime = null;
        m_run = true;
        m_running = true;
        m_cancelled = false;
        m_failed = false;
        m_throwable = null;
        m_duration = 0;
        m_status = "";
    }

    public void done(boolean notify) {
        if (m_startTime != null) {
            m_duration = (new Date().getTime()-m_startTime.getTime());
        }
        m_running = false;

        if (!m_cancelled || hasFailed()) {
            m_completeTime = new Date();
            if (hasFailed()) {
                LOG.ERROR(this, "Task " + getName() + " failed after " +
                   DateUtil.duration(getDuration()) + " : " + getStatus());
            } else if (!hasFailed()) {
                LOG.DEBUG(this, "Task " + getName() + " " + 
                    DateUtil.duration(getDuration()) + " : " + getStatus());
            }
        }

        m_cancelled = false;
        m_failed = false;
        m_interactive = false;
    }

    public void cancel() {
        if ((m_running) && (!m_cancelled)) {
            m_cancelled = true;
            m_cancelTime = new Date();
            interrupt();
        }
    }

    public void setFailed(boolean failed) {
        m_failed = failed;
    }

    public Date getStartTime() {
        return m_startTime;
    }

    public Date getCompletedTime() {
        return m_completeTime;
    }

    public Date getCancelledTime() {
        return m_cancelTime;
    }

    public long getDuration() {
        return m_duration;
    }

    public void setThrowable(Throwable e) {
        // Save the first throwable only!
        if (m_throwable == null)
            m_throwable = e;
    }

    public Throwable getThrowable() {
        return m_throwable;
    }

    public void setStatus(Throwable e, String status) {
        LOG.ERROR(this, e, status);
        m_throwable = e;
        m_failed = true;
        m_status = status;
        cancel();
    }

    public void setStatus(String status) {
        m_status = status;
        LOG.INFO(this, status);
    }

    public String getStatus() {
        if (m_status == null)
            m_status = "";

        if (m_throwable == null)
            return m_status;

        StringWriter sw = new StringWriter();
        PrintWriter pw = new PrintWriter(sw);
        StringBuffer tmp = sw.getBuffer();

        tmp.append(m_status);
        tmp.append('\n');    // start stack trace on its own line
        m_throwable.printStackTrace(pw);

        Throwable cause = m_throwable.getCause();
        if (cause != null)
            cause.printStackTrace(pw);

        return tmp.toString();
    }
}
