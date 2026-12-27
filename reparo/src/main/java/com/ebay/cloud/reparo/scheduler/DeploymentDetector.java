package com.ebay.cloud.reparo.scheduler;

import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.kernel.initialization.BaseInitializable;
import com.ebay.kernel.initialization.Initializable;
import com.ebay.kernel.initialization.InitializationContext;

public class DeploymentDetector {
	private static DeploymentDetector s_instance = null;
	private static Initializable s_initializable = null;

	private static Boolean deploymentDetected = false;

	public static DeploymentDetector getInstance() {
		if (s_instance == null) {
			getInitializable();
		}
		if (s_instance == null) {
			LOG.FATAL(DeploymentDetector.class, Thread.currentThread().getStackTrace(),
					"Deployment Detector is not initialized!");
		}
		return s_instance;
	}

	public static synchronized Initializable getInitializable() {
		if (s_initializable == null) {
			s_initializable = new BaseInitializable() {
				protected void initialize(final InitializationContext context) {
					try {
						s_instance = new DeploymentDetector();
					} catch (Exception e) {
						throw new RuntimeException("Failure initializing Deployment Detector", e);
					}
				}

				protected void shutdown(final InitializationContext context) {
					if (s_instance != null) {
						s_instance.shutdown();
					}
					s_initializable = null;
				}
			};
			return s_initializable;
		}
		return s_initializable;
	}

	// // use for test
	// public static void setInstance(DeploymentDetector ins) {
	// s_instance = ins;
	// }

	public DeploymentDetector() throws Exception {
		if (PaasContext.getBooleanProperty("deploymentdetector.enable", true)) {
			LOG.INFO(this, "Deployment Detector initialized.");
		} else {
			LOG.INFO(this, "Deployment Detector is not enabled.");
		}
	}

	public void shutdown() {
		try {
			if (!PaasContext.getBooleanProperty("deploymentdetector.enable", true)) {
				return;
			}
			LOG.INFO(this, "Deployment is detected.");

			deploymentDetected = true;

			// Do immediate failover
			Future<Boolean> future = null;
			final ExecutorService executor = PaasContext.newSingleThreadExecutor(1 * 1000);
			future = executor.submit(new Callable<Boolean>() {
				public Boolean call() throws Exception {
					SchedulerManager.getInstance().immediateFailoverJobs();
					return true;
				}
			});
			executor.shutdown();
			try {
				Boolean result = future.get(2000, TimeUnit.MILLISECONDS);
			} catch (Exception e) {
				LOG.ERROR(this, e, "Do immediate failover failed.");
				if (future != null && !future.isDone()) {
					future.cancel(true);
				}
				executor.shutdownNow();
			}

			LOG.INFO(this, "Deployment tasks completed.");
		} catch (Exception e) {
			LOG.ERROR(this, e, "Failure stopping Deployment Detector.");
		}
	}

	public static Boolean getDeploymentDetected() {
		return deploymentDetected;
	}
}
