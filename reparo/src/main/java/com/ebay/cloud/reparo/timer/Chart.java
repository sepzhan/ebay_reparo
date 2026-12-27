package com.ebay.cloud.reparo.timer;

/*
 * Licensed to the Apache Software Foundation (ASF) under one
 * or more contributor license agreements.  See the NOTICE file
 * distributed with this work for additional information
 * regarding copyright ownership.  The ASF licenses this file
 * to you under the Apache License, Version 2.0 (the
 * "License"); you may not use this file except in compliance
 * with the License.  You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing,
 * software distributed under the License is distributed on an
 * "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 * KIND, either express or implied.  See the License for the
 * specific language governing permissions and limitations
 * under the License.
 */

import java.io.IOException;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Iterator;
import java.util.List;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.workflow.util.JacksonUtil;

public class Chart {
	private String chatName;
	private List<String> names = new ArrayList<>();
	private List<String> colors = new ArrayList<>();
	private String m_type;
	private Boolean percentArea = false;

	public Chart(String type, String name) {
		chatName = name;
		this.m_type = type;
		names.add(name);
	}

	public Chart(String chatName, String type, String name) {
		this.chatName = name;
		this.m_type = type;
		names.add(name);
	}

	public Chart(String chatName, String type, List<String> names) {
		this.chatName = chatName;
		this.m_type = type;
		if (names != null && !names.isEmpty()) {
			this.names.addAll(names);
		}
	}

	public Chart(String chatName, String type, List<String> names, List<String> colors) {
		this.chatName = chatName;
		this.m_type = type;
		if (names != null && !names.isEmpty()) {
			this.names.addAll(names);
		}
		if (colors != null && !colors.isEmpty()) {
			this.colors.addAll(colors);
		}
	}

	public Chart(String chatName, String type, List<String> names, List<String> colors, Boolean percentArea) {
		this.chatName = chatName;
		this.m_type = type;
		if (names != null && !names.isEmpty()) {
			this.names.addAll(names);
		}
		if (colors != null && !colors.isEmpty()) {
			this.colors.addAll(colors);
		}
		this.percentArea = percentArea;
	}

	/*
	 ** Requires www.highcharts.com 3.0
	 */
	public void generate(java.io.Writer w) throws Exception {
		try {
			List<DataSet> dataSets = new ArrayList<>();
			List<String> labels = new ArrayList<>();
			for (int i = 0; i < names.size(); i++) {
				String name = names.get(i);
				String label = m_type;
				DataSet ds = null;
				// boolean average = false;
				try {
					if ("counter".equals(m_type)) {
						RollingCounter rc = RollingCounter.getCounter(name);
						ds = rc.getDataSet();
						// average = rc.shouldAverage();
						label = rc.getDescription();
						LOG.INFO(this, "generate rolling counter " + name);
					} else if ("timerCounter".equals(m_type)) {
						RollingTimer rt = RollingTimer.getTimer(name);
						RollingCounter rc = rt.getCounter();
						ds = rc.getDataSet();
						label = rt.getDescription();
					} else {
						/* timer */
						RollingTimer rt = RollingTimer.getTimer(name);
						ds = rt.getDataSet();
						label = rt.getDescription();
					}
				} catch (Exception e) {
					// Ignore chart-not-found
				}

				dataSets.add(ds);
				labels.add(label);
			}

			if (!dataSets.isEmpty()) {
				chartArea(dataSets, labels, w);
			}
		} catch (IOException ioe) {
			LOG.ERROR(this, "exception happens when generate rooling counter " + chatName + "," + ioe.getMessage());
			// ignore client timeout
		}
	}

	private void chartArea(List<DataSet> dataSets, List<String> labels, java.io.Writer w) throws IOException {
		long utcdelta = getLocalToUtcDelta();
		List<StringBuffer> serieses = new ArrayList<>();
		for (DataSet ds : dataSets) {
			StringBuffer series = new StringBuffer();
			Iterator<?> i = ds.getDataPoints();
			while (i.hasNext()) {
				DataPoint dp = (DataPoint) i.next();
				// Trim the final interval if it is 0
				if (!i.hasNext() && dp.getY() == 0) {
					continue;
				}
				if (series.length() > 0) {
					series.append(",");
				}
				series.append("[" + (((long) ((dp.getX() - utcdelta) / 60000)) * 60000)).append(",");
				series.append(Long.toString(dp.getY())).append("]");
			}
			serieses.add(series);
		}

		String m_name = chatName;
		String container = StringUtils.remove(m_name.replace('.', '-') + m_type, " ");

		w.write("<div id='" + container + "' style='min-width: 400px; height: 400px; margin: 0 auto'></div>\n");
		w.write("<script type='text/javascript'>\n");
		w.write("$(function () {\n");
		w.write("$('#" + container + "').highcharts({\n");
		w.write("chart: {zoomType: 'x', spacingRight: 20 },");
		w.write("title: { text: '" + m_name + "' },");
		w.write("subtitle: { text: '' },");

		w.write("legend: {enabled: false },");

		if (percentArea) {
			w.write("tooltip: { pointFormat: '<span style=\"color:{series.color}\">{series.name}</span>: <b>{point.percentage:.1f}%</b> ({point.y:,.0f})<br/>', split: true },");
			w.write("xAxis: { tickmarkPlacement: 'on', type: 'datetime' },");
		} else {
			w.write("tooltip: {shared: true },");
			w.write("xAxis: { type: 'datetime' },");
		}

		w.write("yAxis: { min: 0, labels: { formatter: function() {return this.value;}},");
		w.write("title: {text: " + ("timer".equals(m_type) ? "'msec timings'" : null) + "} },");
		if (serieses.size() > 1) {
			if (percentArea) {
				w.write("plotOptions: { area: { stacking: 'percent', lineColor: '#ffffff', lineWidth: 1, marker: { lineWidth: 1, lineColor: '#ffffff' } } },");
			} else {
				w.write("plotOptions: { area: { marker: { enabled: false, symbol: 'circle', radius: 2, states: { hover: { enabled: true } } } } },");
			}
		} else {
			w.write("plotOptions: { area: { fillColor: { linearGradient: { x1: 0, y1: 0, x2: 0, y2: 1}, stops: [ [0, Highcharts.getOptions().colors[0]], [1, Highcharts.Color(Highcharts.getOptions().colors[0]).setOpacity(0).get('rgba')] ] },");
			w.write(" lineWidth: 1, marker: { enabled: false }, shadow: false, states: { hover: { lineWidth: 1 } }, threshold: null } },");
		}
		if (!colors.isEmpty()) {
			w.write("colors: " + JacksonUtil.toJSon(colors) + ",");
		}
		w.write("series: [");
		for (int i = 0; i < serieses.size(); i++) {
			if (i > 0) {
				w.write(",");
			}
			String label = labels.get(i);
			StringBuffer series = serieses.get(i);
			w.write("{ type: 'area', name: '" + label + "', data: [");
			w.write(series.toString());
			w.write("] }");
		}
		w.write("]");
		w.write("});\n});\n</script>\n");
	}

	private long getLocalToUtcDelta() {
		Calendar local = Calendar.getInstance();
		local.clear();
		local.set(1970, Calendar.JANUARY, 1, 0, 0, 0);
		return local.getTimeInMillis();
	}
}
