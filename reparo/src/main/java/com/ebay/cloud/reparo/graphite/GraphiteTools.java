package com.ebay.cloud.reparo.graphite;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;
import com.ebay.cloud.reparo.util.LOG;

public class GraphiteTools {
	public static final String YEAR_KEY = "year";
	public static final String MONTH_KEY = "month";
	public static final String DAY_KEY = "day";
	public static final String TIMEDIM_D = "D";
	public static final String TIMEDIM_KEY = "time_dim";

	private long getTS(Map timeDim) {
		Calendar c = Calendar.getInstance();
		c.set(Integer.parseInt((String) timeDim.get(YEAR_KEY)),
			Integer.parseInt((String) timeDim
				.get(MONTH_KEY)) - 1, Integer
			.parseInt((String) timeDim
				.get(DAY_KEY)));
		long ts = c.getTimeInMillis() / 1000L;
		return ts;
	}

	public void pushOneDay(Map results) {
		try {
			Calendar calDate = Calendar.getInstance();
			Map timeDim = getDayTimeDim(calDate.getTime());
			long ts = getTS(timeDim);
			LOG.DEBUG(this, "Map details - " + results);
			GraphiteClient client = new GraphiteClient();
			client.pushToGraphite(results, ts);
		} catch(Exception e) {
			LOG.ERROR(this, "Failed to push data to graphite: "+e.getMessage());
		}
	}
	
	public String pushOneDay(Map results, long ts) {
		try {
			LOG.DEBUG(this,"time stamp - "+ts);
			LOG.DEBUG(this, "Map details - " + results);
			GraphiteClient client = new GraphiteClient();
			client.pushToGraphite(results, ts);
			return "SUCCESS";
		} catch(Exception e) {
			LOG.ERROR(this, "Failed to push data to graphite: "+e.getMessage());
			return "FAILED: "+e.getMessage();
		}
	}
	
	public void pushOneDayWithDate(Map results, Date date) {
		try {
			Calendar calDate = Calendar.getInstance();
			Map timeDim = getDayTimeDim(date);
			long ts = getTS(timeDim);
			LOG.DEBUG(this, "Map details - " + results);
			GraphiteClient client = new GraphiteClient();
			client.pushToGraphite(results, ts);
		} catch (Exception e) {
			LOG.ERROR(this, "Failed to push date to graphite: " +e.getMessage());
		}
	}

	public static Map <String, String> getDayTimeDim(Date aDate) {
		Map <String, String> result = new HashMap < String, String > ();
		result.put(TIMEDIM_KEY, TIMEDIM_D);
		String reportDate = getDateStr(aDate);
		result.put(YEAR_KEY, (reportDate.substring(0, 4)));
		result.put(MONTH_KEY, reportDate.substring(5, 7));
		result.put(DAY_KEY, reportDate.substring(8, 10));
		return result;
	}

	/*
	 * Returns the string in the standard date format used yyyy-MM-dd
	 */
	public static String getDateStr(Date d) {
		if (d == null) {
			return "";
		}
		SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd");
		String str = sdf.format(d);
		return str;
	}
}