package com.ebay.cloud.reparo.util;

import com.ebay.cloud.reparo.config.PaasContext;

public class TicketServiceUtils {
	enum TraceTicketStatus {
		Open, WorkInProgress, Resolved, Closed, Cancelled, NeedsAck, PendingImplementation, Unknown
	};

	public final static boolean SNOW_ENABLE = PaasContext.getBooleanProperty("snow.enable",  true);
	
	public static boolean isTicketingEnabled() {
		return SNOW_ENABLE;
	}

}
