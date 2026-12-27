package com.ebay.cloud.reparo.lcm;

import com.ebay.cloud.reparo.util.LOG;
import com.ebay.kernel.initialization.BaseInitializable;
import com.ebay.kernel.initialization.Initializable;
import com.ebay.kernel.initialization.InitializationContext;

/***
 * Service launcher for LifeCycleManager
 * 
 * @author xiwhuang
 *
 */
public class LifeCycleService {

	private static LifeCycleService s_instance = null;
	private static Initializable s_initializable = null;

	public static LifeCycleService getInstance() {
		if (s_instance == null) {
			getInitializable();
		}
		if (s_instance == null) {
			LOG.FATAL(LifeCycleService.class, Thread.currentThread().getStackTrace(),
					"LifeCycleService is not initialized!");
		}
		return s_instance;
	}

	public static synchronized Initializable getInitializable() {
		if (s_initializable == null) {
			s_initializable = new BaseInitializable() {
				protected void initialize(final InitializationContext context) {
					s_instance = new LifeCycleService();
				}

				protected void shutdown(final InitializationContext context) {
					s_initializable = null;
				}
			};
			return s_initializable;
		}
		return s_initializable;
	}

	public LifeCycleService() {
		LifeCycleManager.getInstance();
		LOG.INFO(this, "LifeCycleService initialized.");
	}
}
