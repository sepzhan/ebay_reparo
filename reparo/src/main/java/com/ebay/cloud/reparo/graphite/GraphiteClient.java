package com.ebay.cloud.reparo.graphite;

import java.io.OutputStream;
import java.io.PrintWriter;
import java.net.Socket;
import java.util.Map;
import java.util.Set;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.util.LOG;

public class GraphiteClient {
	private static final String GRAPHITE_SERVER = PaasContext.getProperty("graphite.server", "dummy");
	private static final int GRAPHITE_PORT = PaasContext.getIntProperty("graphite.port", 20);

	public void pushToGraphite(Map result, long ts) throws Exception {
		if (result == null || result.size() <= 0) {
			return;
		}
		try {
			Socket socket = new Socket(GRAPHITE_SERVER, GRAPHITE_PORT);
			OutputStream s = socket.getOutputStream();
			PrintWriter out = new PrintWriter(s, true);
			for (String key : (Set<String>) (result.keySet())) {
				Object val = result.get(key);
				if (val != null) {
					if (val instanceof Integer) {
						out.printf("%s %d %d%n", key, val, ts);
					} else {
						out.printf("%s %f %d%n", key, val, ts);
					}
				}
			}
			out.close();
			socket.close();
		} catch (Exception e) {
			LOG.ERROR(this, "Error connecting to graphite client");
		}
	}
	
	/**
	 * @param metricNames   array of metric name
	 * @param metricData    key is timestamp,value is array of metric data, the order is the same as metricNames
	 * @throws Exception
	 */
	public void pushToGraphite(String[] metricNames, Map metricData) throws Exception {
		if (metricData == null || metricData.size() <= 0) {
			return;
		}
		try {
			Socket socket = new Socket(GRAPHITE_SERVER, GRAPHITE_PORT);
			OutputStream s = socket.getOutputStream();
			PrintWriter out = new PrintWriter(s, true);
			for (Long ts : (Set<Long>) (metricData.keySet())) {
				Object[] md = (Object[])metricData.get(ts);
				if (md != null) {
					for (int i=0;i<metricNames.length;i++)
					if (md[i] instanceof Integer) {
						out.printf("%s %d %d%n", metricNames[i], md[i], ts);
					} else {
						out.printf("%s %f %d%n", metricNames[i], md[i], ts);
					}
				}
				//out.flush();
			}
			out.close();
			socket.close();
		} catch (Exception e) {
			LOG.ERROR(this, "Error connecting to graphite client");
		}
	}
}