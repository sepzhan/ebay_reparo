/**
 * 
 */
package com.ebay.cloud.reparo.util.log;

import com.ebay.cloud.reparo.util.Logger;
import static com.ebay.cloud.reparo.util.Logger.SEV_INFO;


import com.ebay.cloud.reparo.config.PaasContext;

/**
 * used to track specific log
 * @author lege
 *
 */
public class TrackLOG implements TrackLogger{

	private Logger g_logger;
	private static final String TRACK = "track";
	
	
	private static class InstanceHolder {
		static TrackLogger logger_instance = new TrackLOG();
	}
	/**
	 * @param appName
	 */
	private TrackLOG() {
		initTrackLogger();
	}
	private void initTrackLogger() {
		g_logger = new Logger(TRACK);
        g_logger.open(PaasContext.getProperties());
        try {
			track(this, TRACK , "track usage initialized");
		} catch (Exception e) {
			// ignore
		}
	}

	@Override
	public void track(final Object obj, final String trackName, final String msg) {
		if (null != g_logger) {
			String content = trackName +" - " + msg;
			g_logger.write(obj, null, content, SEV_INFO);
		}
	}
	
	public static TrackLogger TrackLogger() {
		return InstanceHolder.logger_instance;
	}

}
