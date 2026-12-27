package com.ebay.cloud.reparo.config;

import java.lang.management.ManagementFactory;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;

import javax.management.MBeanServer;
import javax.management.ObjectName;

import com.ebay.cloud.reparo.util.LOG;

public final class TomcatJmxMonitor {

	private static final Object LOCK = new Object();
	private static ScheduledExecutorService executor;

	private TomcatJmxMonitor() {
	}

	public static void start() {
		if (!PaasContext.getBooleanProperty("tomcat.jmx.monitor.enable", true)) {
			return;
		}
		synchronized (LOCK) {
			if (executor != null && !executor.isShutdown()) {
				return;
			}
			final long intervalMs = Math.max(5000, PaasContext.getLongProperty("tomcat.jmx.monitor.interval.ms", 10000));
			executor = Executors.newSingleThreadScheduledExecutor(new ThreadFactory() {
				@Override
				public Thread newThread(Runnable r) {
					Thread t = new Thread(r, "tomcat-jmx-monitor");
					t.setDaemon(true);
					return t;
				}
			});
			executor.scheduleWithFixedDelay(new Runnable() {
				@Override
				public void run() {
					checkThreadPools();
				}
			}, intervalMs, intervalMs, TimeUnit.MILLISECONDS);
			LOG.INFO(TomcatJmxMonitor.class, "Tomcat JMX monitor started with intervalMs=" + intervalMs);
		}
	}

	public static void stop() {
		synchronized (LOCK) {
			if (executor != null) {
				executor.shutdownNow();
				executor = null;
			}
		}
	}

	private static void checkThreadPools() {
		try {
			MBeanServer mBeanServer = ManagementFactory.getPlatformMBeanServer();
			Set<ObjectName> threadPools = mBeanServer.queryNames(new ObjectName("*:type=ThreadPool,*"), null);
			for (ObjectName threadPool : threadPools) {
				checkThreadPool(mBeanServer, threadPool);
			}
		} catch (Exception e) {
			LOG.ERROR(TomcatJmxMonitor.class, e, "Tomcat JMX monitor failed");
		}
	}

	private static void checkThreadPool(MBeanServer mBeanServer, ObjectName threadPool) {
		try {
			Integer busyThreads = getIntegerAttribute(mBeanServer, threadPool, "currentThreadsBusy");
			Integer currentThreads = getIntegerAttribute(mBeanServer, threadPool, "currentThreadCount");
			Integer maxThreads = getIntegerAttribute(mBeanServer, threadPool, "maxThreads");
			Long connectionCount = getLongAttribute(mBeanServer, threadPool, "connectionCount");
			Long maxConnections = getLongAttribute(mBeanServer, threadPool, "maxConnections");
			Integer keepAliveCount = getIntegerAttribute(mBeanServer, threadPool, "keepAliveCount");

			boolean busyHigh = maxThreads != null && maxThreads > 0 && busyThreads != null
					&& busyThreads * 100L > maxThreads * PaasContext.getIntProperty("tomcat.jmx.monitor.busy.threshold.percent", 80);
			boolean busyExhausted = maxThreads != null && maxThreads > 0 && busyThreads != null && busyThreads >= maxThreads;
			boolean connectionsNearMax = maxConnections != null && maxConnections > 0 && connectionCount != null
					&& connectionCount * 100L >= maxConnections * PaasContext.getIntProperty("tomcat.jmx.monitor.connection.threshold.percent", 80);

			if (busyHigh || busyExhausted || connectionsNearMax) {
				LOG.WARN(TomcatJmxMonitor.class, "Tomcat connector pressure detected connector=" + threadPool.getKeyProperty("name")
						+ ", busyThreads=" + busyThreads
						+ ", currentThreads=" + currentThreads
						+ ", maxThreads=" + maxThreads
						+ ", connectionCount=" + connectionCount
						+ ", maxConnections=" + maxConnections
						+ ", keepAliveCount=" + keepAliveCount
						+ ", busyHigh=" + busyHigh
						+ ", busyExhausted=" + busyExhausted
						+ ", connectionsNearMax=" + connectionsNearMax);
			}
		} catch (Exception e) {
			LOG.ERROR(TomcatJmxMonitor.class, e, "Tomcat JMX monitor failed for " + threadPool);
		}
	}

	private static Integer getIntegerAttribute(MBeanServer mBeanServer, ObjectName objectName, String attribute) {
		Number value = getNumberAttribute(mBeanServer, objectName, attribute);
		return value == null ? null : value.intValue();
	}

	private static Long getLongAttribute(MBeanServer mBeanServer, ObjectName objectName, String attribute) {
		Number value = getNumberAttribute(mBeanServer, objectName, attribute);
		return value == null ? null : value.longValue();
	}

	private static Number getNumberAttribute(MBeanServer mBeanServer, ObjectName objectName, String attribute) {
		try {
			Object value = mBeanServer.getAttribute(objectName, attribute);
			if (value instanceof Number) {
				return (Number) value;
			}
		} catch (Exception ignore) {
		}
		return null;
	}
}