package com.ebay.cloud.reparo.config;

import com.ebay.cloud.reparo.crontab.Crontab;
import com.ebay.cloud.reparo.crontab.CrontabEntry;
import com.ebay.cloud.reparo.crontab.CrontabListenerI;
import com.ebay.cloud.reparo.timer.RollingCounter;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.ebox.system.config.SystemConfig;
import com.ebay.ebox.system.types.CalServiceType;
import com.ebay.kernel.logger.LogLevel;
import com.ebay.kernel.logger.Logger;

public class PaasConfig extends SystemConfig {

	public PaasConfig() throws Exception {
		super();

		setCalServiceType(CalServiceType.NONE);
		setLoggerResource(Logger.CONSOLE_LOGGING_NAME);
		setDefaultLogLevel(LogLevel.WARN);

		Crontab crontab = Crontab.getInstance();
		
		//crontab set is moved to StartupTasks.postStartupInit() to avoid init error
		
		//increase to 5 to allow application init properly
		int afterIntMin=5;
		// Perform startup tests via cron so these start in afterIntMin minute
		CrontabListenerI ctlStartup = new CrontabListenerI() {
			public void handleCrontabEntry(CrontabEntry entry) {
				if (PaasContext.isProduction() || PaasContext.isDev()) {
					StartupTasks.getInstance().postStartupInit();
				}else {
					StartupTasks task = StartupTasks.getInstance();
					if(task!=null) {
						task.postStartupInit();
					}
				}
			}
		};
		CrontabEntry oneStartup = crontab.addCrontabEntry(afterIntMin, false, ctlStartup);
		if (oneStartup == null) {
			LOG.ERROR(this, "oneStartup CrontabListenerI is null. Addition failed.");
		} else {
			oneStartup.setLabel("Startup checks");
			LOG.INFO(this, "Startup tasks scheduled to run in "+afterIntMin+" minutes.");
		}
		oneStartup.setLabel("Startup checks");
		LOG.INFO(this, "Startup tasks scheduled to run in "+afterIntMin+" minutes.");
	}
}
