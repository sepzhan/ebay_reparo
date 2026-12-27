package com.ebay.cloud.reparo.util;

import com.ebay.cloud.reparo.config.PaasContext;

import org.apache.commons.lang.StringUtils;
import org.apache.log4j.FileAppender;
import org.apache.log4j.PropertyConfigurator;

import java.io.*;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.regex.Pattern;

public class Logger {


    public static final int SEV_ERROR = 1,
            SEV_AUDIT = 2,
            SEV_WARN = 3,
            SEV_INFO = 4,
            SEV_DEBUG = 5;
    private static final String[] SEVERITY = {"EROR", "AUDT", "WARN", "INFO", "DEBG"};
            private static final Pattern MAC_ADDRESS_PATTERN = Pattern.compile(
                "(?i)(?<![0-9a-f])(?:(?:[0-9a-f]{2}[:-]){5}[0-9a-f]{2}|(?:[0-9a-f]{4}\\.){2}[0-9a-f]{4}|[0-9a-f]{12})(?![0-9a-f])");
            private static final String MASKED_MAC_ADDRESS = "[MASKED_MAC]";
    
	private static String logBaseDir = System.getProperty("catalina.base");

    public Logger() {
        this("");
    }

    public Logger(String appName) {
        if (m_dateFormatter == null) {
            m_dateFormatter = new SimpleDateFormat("yyyyMMdd.HHmmss.S ");
        }

        if (appName == null) {
            m_appname = "";
        } else {
            m_appname = appName;
        }
    }

    public void close()
    {
        // Don't really close it unless we explicitly opened it.
        if (m_autoClose) {
            flush();
            if (m_out != null) {
                m_out.close();
            }
        }

        m_fileName = "";
        m_out = null;
        m_log4j = null;
        m_autoClose = false;
    }

    @SuppressWarnings("unused")
	private org.apache.log4j.Logger getLogger(String className)
    {
        return org.apache.log4j.Logger.getLogger(m_appname + "." + className);
    }

    // Open log facility with given properties.
    // The 'props' argument may be null.
	public void open(Map<String, String> props) {
		if ((PaasContext.isProduction() || PaasContext.isStaging())) {
			try {
		    	String appWorkPath = PaasContext.getProperty("reparo.work.path", "/ebay/config");

				File tmp = new File(appWorkPath);
				String targetLogBaseDir = tmp.getAbsolutePath();
				if (tmp.exists()) {
					File targetLogDir = new File(tmp, "logs");
					if (!targetLogDir.exists()) {
						Boolean result = targetLogDir.mkdirs();
						if (result) {
							setLogBaseDir(targetLogBaseDir);
						} else {
							m_err.println("mkdir failed: " + targetLogDir);
						}
					} else {
						setLogBaseDir(targetLogBaseDir);
					}
				} else {
					m_err.println(targetLogBaseDir + " not existed");
				}
			} catch (Exception e) {
			}
		} else {
			String message = "Current Env is: " + PaasContext.getEnvironment() + ", LogBaseDir: " + getLogBaseDir();
			m_err.println(message);
		}
		configure(props);
		open();
	}

    // Open the default logger for the application.
    // Use log4j if enabled and we've already been configured.
    public void open()
    {
        close();
        if ((m_appname.length() != 0) && m_isConfigured) {
            m_log4j = org.apache.log4j.Logger.getLogger(m_appname);
            m_autoClose = true;
            setFileName(getRealFileName());
        } else {
            open(m_fileName);
        }
    }

    // Opens an explicit log file for writing.  This bypasses the log4j
    // interface.  If no filename is specified the default is to write
    // to System.out.
    public void open(String fileName)
    { //NOSONAR
        close();
        setFileName(fileName);

        try {
            if (m_fileName.length() != 0) {
                m_out = new PrintWriter(new BufferedWriter(
                        new FileWriter(m_fileName, true)), true);
                m_autoClose = true;
            }
        } catch (IOException ioe) {
            String err = "***Error opening logfile '" + m_fileName +
                         "' for writing***";

            m_fileName = "";
            m_out = new PrintWriter(System.out);
            m_err.println(err);
        }

        write(this, null, "Logger initialized", SEV_DEBUG);
    }

    public void setAppName(String appName) {
        if (appName == null) {
            m_appname = "";
        } else {
            m_appname = appName;
        }
    }

    public void setClassDelim(String delim) {
        if ((delim != null) && (delim.length() != 0)) {
            m_classDelim = delim;
        }
    }

    @SuppressWarnings("rawtypes")
	public boolean write(Object obj, Throwable ex, String msg, int severity) { //NOSONAR
        if (severity > getLogLevel()) {
            return false;
        }

        if (msg == null) {
            return false;
        }

        // We accept a string, object or class as the prefix
        String prefix = "";
        String className = "";

        if (obj instanceof String) {
            prefix = (String) obj;
            className = prefix;
        } else if (obj != null) {
            Class cl = (obj instanceof Class ? (Class) obj : obj.getClass());
            className = cl.getName();

            Package pkg = cl.getPackage();

            if (pkg == null) {
                prefix = className;
            } else {
                prefix = className.substring(pkg.getName().length() + 1) +
                         m_classDelim;
            }
        }

        Date today = new Date();
        StringBuffer buf = new StringBuffer(msg.length());

        // Display date/time.
        buf.append(m_dateFormatter.format(today));

        // Display application name or classname.
        buf.append("[");

        // Display severity and log level.
        buf.append(SEVERITY[severity - SEV_ERROR]);

        buf.append("] ");

        buf.append(prefix);
        buf.append(" ");
        buf.append(msg);

        // Print full stack trace unless disabled.
        // If disabled then just message and reason.
        if ((g_enableStackTrace) && (ex != null)) {
            StringWriter sw = new StringWriter();
            PrintWriter pw = new PrintWriter(sw);

            StringBuffer tmp = sw.getBuffer();
            tmp.append('\n');    // start stack trace on its own line
            ex.printStackTrace(pw);
            buf.append(" **** ");
            buf.append(tmp);
        }

        if (buf.length() != 0) {
                String str = PaasContext.getReference() != null && PaasContext.isProduction()
                    ? MAC_ADDRESS_PATTERN.matcher(buf).replaceAll(MASKED_MAC_ADDRESS)
                    : buf.toString();

            if (m_out != null) {
                 m_out.println(str);
            } else if (m_log4j != null) {
                // Log4j does its own synchronization.
                org.apache.log4j.Logger log4j = m_log4j;
                switch (severity)
                {
                    case (SEV_ERROR):
                        log4j.error(str);
                        break;
                    case (SEV_WARN):
                        log4j.warn(str);
                        break;
                    case (SEV_AUDIT):
                    case (SEV_INFO):
                    case (SEV_DEBUG):
                    default:
                        log4j.info(str);
                        break;
                }
            } else {
                m_err.println(str);
            }
            autoFlush(today.getTime());
        }

        return true;
    }

    public void flushAll() {
        // Flush our primary log file and System.out
        flush();
        synchronized (System.out) {
            System.out.flush();
        }
    }

    public void flush() {
        if (m_out != null) {
            m_out.flush();
        } else if (m_log4j == null) {
            System.out.flush();
        }
    }

    // Check if it's time to flush.
    // If autoFlushSec is zero then we flush after every write operation.
    private void autoFlush(long now) {
        int flushMS = (m_autoFlushSec == 0 ? g_autoFlushSec : m_autoFlushSec) * 1000;
        if ((now - m_lastAutoFlush) >= flushMS) {
            m_lastAutoFlush = now;
            flushAll();
        }
    }

    private void setFileName(String fileName) {
        if (fileName == null) {
            m_fileName = "";
        } else {
            m_fileName = fileName;
        }
    }

    // Convenience routines.
    public void setLogLevel(int level) {
        m_logLevel = level;
    }

    /**
     * Retrieve the current logging level.  You might want to do this if
     * you'd like "push" and "pop" the logging level.
     */
    public int getLogLevel() {
        if (m_logLevel < 0) {
            if (PaasContext.getReference() == null) {
                return SEV_INFO;
            } else {
                return PaasContext.getIntProperty("ctx.log.level", SEV_INFO);
            }
        } else {
            return m_logLevel;
        }
    }

    @SuppressWarnings("rawtypes")
	private String getRealFileName() {
        if (m_log4j != null) {
            // Use the first file appender we find.
            for (Enumeration e = m_log4j.getAllAppenders(); e.hasMoreElements();) {
                Object appender = e.nextElement();
                if (appender instanceof FileAppender) {
                    return ((FileAppender) appender).getFile();
                }
            }
        }
        return m_fileName;
    }

    public String getFileName() {
        return m_fileName;
    }

    public void purgeOldLogs(int maxkeep) { //NOSONAR
        try {
        	
            // Delete old logs files.
            File dir = new File(getLogBaseDir(), "logs");
            m_err.println("Logs path is: " + dir.toString());
            
            //Purge all ilom files
            if(PaasContext.getBooleanProperty("ctx.purge.ilomlogs.enable", false)){
                FilenameFilter filter = new FilenameFilter() {
                    public boolean accept(File dir, String name) {
                        return (name.startsWith("ilom") && name.contains(".log"));
                    }
                };
            	 File[] children = dir.listFiles(filter);
                 if (children != null) {
                	 Arrays.sort(children, new Comparator<File>() {
                         public int compare(File o1, File o2) {
                             return Long.valueOf(o1.lastModified()).compareTo(o2.lastModified());
                         }
                     });
                     
                     for (int i = 0; i < children.length - PaasContext.getIntProperty("ctx.purge.ilomlogs.maxkeep", 20); i++) {
                         File f = children[i];
                         LOG.INFO(this, "Deleting ilom log file: " + f.getAbsolutePath());
                         if (!f.delete()) {
                             LOG.WARN(this, "Failed to delete ilom log file: " + f.getAbsolutePath());
                         }
                     }
                 }
            }
            
            //For other reparo.log/ probe.log files
			FilenameFilter filter = new FilenameFilter() {
				public boolean accept(File dir, String name) {
					if (PaasContext.getBooleanProperty("ctx.purge.ilomlogs.enable", false)) {
						return ((!name.startsWith("ilom"))
								&& (name.startsWith(PaasContext.getAppName() + ".log.") || name.endsWith(".log")));
					}
					return (name.startsWith(PaasContext.getAppName() + ".log."));
				}
			};
            File[] children = getReparoLogFiles(filter);
            if (children != null) {
                for (int i = 0; i < children.length - maxkeep; i++) {
                    File f = children[i];
                    LOG.INFO(this, "Deleting log file: " + f.getAbsolutePath());
                    if (!f.delete()) {
                        LOG.WARN(this, "Failed to delete file: " + f.getAbsolutePath());
                    }
                }
            }
            
          
        } catch (Exception e) {
            LOG.ERROR(this, e, "Failure purging old log files.");
        }
    }

	public static File[] getReparoLogFiles(FilenameFilter filter) {
		File dir = new File(getLogBaseDir(), "logs");
		if (filter == null) {
			filter = new FilenameFilter() {
				public boolean accept(File dir, String name) {
					return (name.startsWith(PaasContext.getAppName() + ".log"));
				}
			};
		}

		File[] children = dir.listFiles(filter);
		if (children != null) {
			Arrays.sort(children, new Comparator<File>() {
				public int compare(File o1, File o2) {
					return Long.valueOf(o1.lastModified()).compareTo(o2.lastModified());
				}
			});
		}
		return children;
	}

    // Configure log4j.
    private void configure(Map<String, String> props) {
        if (m_isConfigured || (props == null)) {
            return;
        }

        Properties conf = new Properties();
        for (Map.Entry<String, String> e : props.entrySet()) {
            if (e.getKey() != null && e.getValue() != null) {
                conf.setProperty(e.getKey(), e.getValue());
            }
        }

        File dir = new File(getLogBaseDir(), "logs/" + m_appname + ".log");

        // The following properties MUST be defined.
        if (conf.getProperty("log4j.appender", null) == null) {
            conf.setProperty("log4j.appender",
                             "org.apache.log4j.DailyRollingFileAppender");
            conf.setProperty("log4j.appender.File", dir.getPath());
            conf.setProperty("log4j.appender.Append", "true");
            conf.setProperty("log4j.appender.layout", "org.apache.log4j.PatternLayout");
            conf.setProperty("log4j.additivity", "false");
        }

        // Make a copy of the log4j properties for this application
        // (if they don't already exist).
        if (conf.getProperty("log4j.logger." + m_appname, null) == null) {
            String loggerKey = "log4j.logger." + m_appname;
            String loggerValue = "INFO," + m_appname;
            conf.setProperty(loggerKey, loggerValue);
            props.put(loggerKey, loggerValue);
        }

        if (conf.getProperty("log4j.appender." + m_appname, null) == null) {
            String appenderKey = "log4j.appender." + m_appname;
            String fileKey = appenderKey + ".File";
            String appendKey = appenderKey + ".Append";
            String layoutKey = appenderKey + ".layout";
            String additivityKey = "log4j.additivity." + m_appname;

            String appenderValue = conf.getProperty("log4j.appender",
                    "org.apache.log4j.DailyRollingFileAppender");
            String appendValue = "true";
            String layoutValue = conf.getProperty("log4j.appender.layout",
                    "org.apache.log4j.PatternLayout");
            String additivityValue = conf.getProperty("log4j.additivity", "false");

            conf.setProperty(appenderKey, appenderValue);
            conf.setProperty(fileKey, dir.getPath());
            conf.setProperty(appendKey, appendValue);
            conf.setProperty(layoutKey, layoutValue);
            conf.setProperty(additivityKey, additivityValue);

            props.put(appenderKey, appenderValue);
            props.put(fileKey, dir.getPath());
            props.put(appendKey, appendValue);
            props.put(layoutKey, layoutValue);
            props.put(additivityKey, additivityValue);
        }

        PropertyConfigurator.configure(conf);
        m_isConfigured = true;
    }

	public static String getLogBaseDir() {
		return logBaseDir;
	}

	private static void setLogBaseDir(String logBaseDirNew) {
		logBaseDir = logBaseDirNew;
	}

    protected String m_appname = "";
    protected String m_classDelim = ".";
    protected int m_logLevel = -1;

    private boolean m_autoClose = false;    // only close if explicitly opened
    private boolean m_isConfigured = false;
    private SimpleDateFormat m_dateFormatter = null;
    private String m_fileName;
    private PrintWriter m_out = null;
    private PrintStream m_err = System.out;
    private org.apache.log4j.Logger m_log4j = null;
    private long m_lastAutoFlush;    // last time we flushed stream
    private int m_autoFlushSec = 0;    // how often to flush; default to static

    static public final int g_autoFlushSec = 60; // how often to flush; default=1 minute
    static public final boolean g_enableStackTrace = true;
}
