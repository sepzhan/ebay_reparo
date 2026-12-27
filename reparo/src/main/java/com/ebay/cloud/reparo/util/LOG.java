package com.ebay.cloud.reparo.util;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.timer.RollingCounter;
import com.ebay.kernel.initialization.BaseInitializable;
import com.ebay.kernel.initialization.Initializable;
import com.ebay.kernel.initialization.InitializationContext;

import java.util.Map;
import java.lang.StackTraceElement;
import org.apache.commons.lang.StringUtils;

public class LOG extends Logger
{
    private static Logger g_logger;
    private static Initializable s_initializable = null;

    public static final class Counters {
        public static final RollingCounter
            LOGErrors = RollingCounter.getCounter("LOG.Errors", "Log errors", false),
            LOGWarnings = RollingCounter.getCounter("LOG.Warnings", "Log warnings", false);
    }

    private LOG() {
        m_logLevel = -1;
    }

    public static synchronized Initializable getInitializable() {
        if (s_initializable == null) {
            BaseInitializable initializable = new BaseInitializable() {
                protected void initialize(final InitializationContext context) {
                    // Open the default logger (log4j).  The properties object contains
                    // the log4j options.  The logger facility is fully initialized with
                    // our application preferences after we call 'init'.  Prior
                    // to that point, log messages will go to standard out.
                    LOG.init(PaasContext.getAppName(), PaasContext.getProperties());

                    // Purge old log files
                    LOG.INFO(LOG.class, "Logger initialized: " + 
                        PaasContext.getAppName() + " / " + PaasContext.getEnvironment() + " / " +
                        PaasContext.getBuildId());
                    LOG.DEBUG(LOG.class, "Purging old log files...");
                    g_logger.purgeOldLogs(PaasContext.getIntProperty("ctx.log.maxkeep", 14));
                }
                protected void shutdown(final InitializationContext context) {
                    s_initializable = null;
                    g_logger.close();
                }
            };
            s_initializable = initializable;
            return s_initializable;
        }
        return s_initializable;
    }

    static public boolean FATAL(final Object obj, StackTraceElement[] stack, final String msg) {
        PaasContext.setInitFailure();
        StringBuilder buf = new StringBuilder();
        buf.append(msg).append('\n');
        if (stack != null) {
            for (StackTraceElement ste : stack) {
                buf.append(ste).append('\n');
            }
        }
        return g_logger.write(obj, null, buf.toString(), SEV_ERROR);
    }

    static public boolean ERROR(final Object obj, final String msg) {
        Counters.LOGErrors.increment();
        return g_logger.write(obj, null, msg, SEV_ERROR);
    }

    static public boolean ERROR(final Object obj, final Throwable exc, final String msg) {
        Counters.LOGErrors.increment();
        return g_logger.write(obj, exc, msg, SEV_ERROR);
    }

    static public boolean AUDIT(final String action, final String guid, 
                                final String user, final String msg) {
        StringBuffer buf = new StringBuffer();
        if (!StringUtils.isBlank(guid))
            buf.append("{GUID ").append(guid).append("} ");
        if (!StringUtils.isBlank(user))
            buf.append("{USER ").append(user).append("} ");
        if (!StringUtils.isBlank(msg))
            buf.append(msg);
        return g_logger.write(action, null, buf.toString(), SEV_AUDIT);
    }

    static public boolean WARN(final Object obj, final String msg) {
        Counters.LOGWarnings.increment();
        return g_logger.write(obj, null, msg, SEV_WARN);
    }

    static public boolean WARN(final Object obj, final Throwable exc, final String msg) {
        Counters.LOGWarnings.increment();
        return g_logger.write(obj, exc, msg, SEV_WARN);
    }

    static public boolean INFO(final Object obj, final String msg) {
        return g_logger.write(obj, null, msg, SEV_INFO);
    }

    static public boolean INFO(final Object obj, final Throwable exc, final String msg) {
        return g_logger.write(obj, exc, msg, SEV_INFO);
    }

    static public boolean DEBUG(final Object obj, final String msg) {
        return g_logger.write(obj, null, msg, SEV_DEBUG);
    }

    static public boolean DEBUG(final Object obj, final Throwable exc, final String msg) {
        return g_logger.write(obj, exc, msg, SEV_DEBUG);
    }

    static public void purgeLogs() {
        LOG.INFO(LOG.class, "Purging old log files...");
        g_logger.purgeOldLogs(PaasContext.getIntProperty("ctx.log.maxkeep", 14));
    }

    static public Logger getLogger() {
        return g_logger;
    }

    static public void init(String appName, Map<String, String> props) {
        g_logger.setAppName(appName);
        g_logger.open(props);
    }

    // Make sure there's always a logger that we can use.
    // Initially the logger is setup to direct output to System.out.
    // After 'init' is called, output is directed to the
    // application specific log file.
    static {
        g_logger = new Logger();
        g_logger.open();
    }
}
