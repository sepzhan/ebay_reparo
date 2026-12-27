package com.ebay.cloud.reparo.helpers;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.index.MessagingIndex;
import com.ebay.cloud.reparo.messaging.MessagingUtil;
import com.ebay.cloud.reparo.util.DateUtil;
import com.ebay.cloud.reparo.util.LOG;

/**
 * Outage Report: Generate a report template for all outages tracked by opsview/lumos
 */
public class OutageReport {

	public static final String[] METRIC_AREAS = { "", "7", "Month", "All" };
	public static final String[] OUTAGE_TYPES = { "Outage", "Alert", "DependencyAlert", "Warning" };

	private boolean m_recent;
	private Calendar m_now;
	private Calendar m_start;
	private Calendar m_year;
	private Calendar m_week;
	private Calendar m_yesterday;
	private final String m_source;
	private final String m_id;
	private final Entity m_report;

	public OutageReport(final String source, final String id) {
		m_now = Calendar.getInstance();
		m_start = (Calendar) m_now.clone();
		m_start.add(Calendar.DATE, -30);
		m_week = (Calendar) m_now.clone();
		m_week.add(Calendar.DATE, -7);
		m_yesterday = (Calendar) m_now.clone();
		m_yesterday.add(Calendar.DATE, -1);
		m_report = new Entity(Entity.OPSVIEW_SERVICE, "outagereport",
            (id == null ? "all" : id));
        m_source = source;
		m_id = id;
		m_year = (Calendar) m_now.clone();
		m_year.add(Calendar.DATE, -365);
		m_recent = false;
	}

	public Entity getReport() {
		return m_report;
	}

	public boolean hasRecent() {
		return m_recent;
	}

	public void buildReport() {

		if (!IndexManager.getInstance().hasIndex(m_source, 
            IndexManager.MESSAGING_INDEX)) {
			return;
		}
		MessagingIndex mindex = (MessagingIndex)IndexManager.getInstance().getIndex(m_source, IndexManager.MESSAGING_INDEX);

		List<Entity> allMessList = mindex.getList();
		EntityResult result;

		if (StringUtils.isBlank(m_id)) {
			result = mindex.find("#outage", 0, allMessList.size());
		} else {
			result = mindex.find("#outage", 0, allMessList.size());
			List<Entity> list = new ArrayList<Entity>();
			for (Entity e : result.getResult()) {
				if (e.get("message").indexOf(m_id) > 0) {
					list.add(e);
				}
			}
			result = new EntityResult(list);
		}

		List<Entity> details = new ArrayList<Entity>();		
        
		if (result.getResult() != null) {
			List<Entity> filteredList = result.getResult();			
			for (int i= filteredList.size() - 1; i >= 0; i--) {
				Entity message = filteredList.get(i);
			    String dateInString = message.get("date");
			    SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
			    Date date;
			    try {
				    date = sdf.parse(dateInString);
			    } catch (ParseException e) {
				    continue;
			    }
	
			    if (date.after(m_year.getTime())) {
				    Entity detail = MessagingUtil.buildOutageDetailFromMessage(message);
				    if (detail != null) {
					    details.add(detail);
				    }
			    }
		    }
		}

        List<String> views = new ArrayList<String>();
		Map<String, Integer> metrics = new HashMap<String, Integer>();
		Map<String, OutageDetails> logOutage = new HashMap<String, OutageDetails>();
		Map<String, OutageDetails> logAlert = new HashMap<String, OutageDetails>();
		Map<String, OutageDetails> logDependency = new HashMap<String, OutageDetails>();

		try {
			if (details != null && details.size() > 0) {
				LOG.DEBUG(this, "Outage report found " + details.size() + 
                    " messages.");
				for (Entity detail : details) {
					Calendar jcal = Calendar.getInstance();
					Date date = DateUtil.parse(detail.get("date"));
					jcal.setTime(date);

					boolean isRecent = jcal.after(m_yesterday);
					boolean isWeek = jcal.after(m_week);
					boolean isMonth = jcal.after(m_start);
					if (isRecent) {
						m_recent = true;
					}

					String viewid = detail.get("id");
					String view = detail.getName();
					String status = detail.get("status");
					
					if ("Outage".equals(status)) {
						logOutage.put(view, new OutageDetails(detail));
					} else if ("Alert".equals(status)) {
						logAlert.put(view, new OutageDetails(detail));
                        updateOutage(metrics, views, logOutage, view, date,
                            "Outage", isRecent, isWeek, isMonth);
                    } else if ("Dependency-Alert".equals(status)) {
						logDependency.put(view, new OutageDetails(detail));
					} else if ("Warning".equals(status) || "Healthy".equals(status)) {
					    if ("Warning".equals(status)) {
                            increment(metrics, "Warning", isRecent, isWeek, isMonth);
                        }

                        updateOutage(metrics, views, logOutage, view, date,
                            "Outage", isRecent, isWeek, isMonth);
                        updateOutage(metrics, views, logAlert, view, date,
                            "Alert", isRecent, isWeek, isMonth);
                        updateOutage(metrics, views, logDependency, view, date,
                            "DependencyAlert", isRecent, isWeek, isMonth);
					}
				}
			}
		} catch (final Exception e) {
			LOG.ERROR(this, e, "Outage report unexpected exception occurred");
		}

        for (String name : OUTAGE_TYPES) {
            setMetrics(metrics, name);
        }

        for (String name : views) {
            setViews(metrics, name);
        }

		m_report.set("startDate", DateUtil.day(m_now));
		String subject = "Reparo Outage Report for "
				+ DateUtil.day(m_yesterday);
		m_report.set("subject", subject);
	}

	public String getId() {
		return m_id;
	}

    private void updateOutage(Map<String, Integer> metrics, List<String> views,
        Map<String, OutageDetails> map, String view, Date date, String title,
        boolean isRecent, boolean isWeek, boolean isMonth) {

        if (!map.containsKey(view)) {
            return;
        }

        increment(metrics, title, isRecent, isWeek, isMonth);
        Date startTime = map.get(view).getM_time();
        increment(metrics, view + "-" + title, isRecent, isWeek, isMonth);
        int duration = (int) ((date.getTime() / 1000) - (startTime.getTime() / 1000));									
        increment(metrics, duration, view + "-" + title + "Duration", 
            isRecent, isWeek, isMonth);									
        map.remove(view);
        if (!views.contains(view + "-" + title)) {
            views.add(view + "-" + title);
        }
    }

	private void increment(Map<String, Integer> metrics, String name,
			boolean isRecent, boolean isWeek, boolean isMonth) {
		increment(metrics, 1, name, isRecent, isWeek, isMonth);
	}

	private void increment(Map<String, Integer> metrics, int amount, String name) {
		Integer val = metrics.get(name);
		if (val == null) {
			val = new Integer(0);
		}
		val += amount;
		metrics.put(name, val);
	}

	private void increment(Map<String, Integer> metrics, int amount,
			String name, boolean isRecent, boolean isWeek, boolean isMonth) {
		increment(metrics, amount, name + "All");
		if (isMonth) {
			increment(metrics, amount, name + "Month");
		}
		if (isWeek) {
			increment(metrics, amount, name + "7");
		}
		if (isRecent) {
			increment(metrics, amount, name);
		}
	}

    private void setMetrics(Map<String, Integer> metrics, String metric) {
        for (String area : METRIC_AREAS) {
            int outages = 0;
            if (metrics.containsKey(metric + area)) {
                outages = metrics.get(metric + area);
            }
            m_report.set(area + metric, Integer.toString(outages));
        }
    }

    private void setViews(Map<String, Integer> metrics, String view) {
        Entity data = new Entity(Entity.OPSVIEW_SERVICE, view,
            (m_id == null ? "all" : m_id));
        m_report.addChild(view, data);
        for (String area : METRIC_AREAS) {
            int outages = 0;
            if (metrics.containsKey(view + area)) {
                outages = metrics.get(view + area);
            }
            data.set(area + "outages", Integer.toString(outages));
            long total = 0;
            if (metrics.containsKey(view + "Duration" + area)) {
                total = metrics.get(view + "Duration" + area);
            }
            if (outages > 0 && total > 0) {
                data.set(area + "Duration", DateUtil.duration(total * 1000));
                int period = 0;
                if (StringUtils.isBlank(area)) {
                    period = 24 * 60 * 60;
                } else if ("7".equals(area)) {
                    period = 7 * 24 * 60 * 60;
                } else if ("Month".equals(area)) {
                    period = 30 * 24 * 60 * 60;
                }
                if (period > 0) {
                    if (total >= period) {
                        data.set(area + "Percent", "100%");
                    } else {
                        data.set(area + "Percent",
                            String.format("%.2f%%", (total/(float)period) * 100));
                    }
                }
            }
        }
    }

	public class OutageDetails {
		private String m_view = null, m_viewid = null, status = null;
		private Date m_time = null;

		public OutageDetails(Entity detail) {
			m_view = detail.get("view");
			m_viewid = detail.get("id");
			status = detail.get("status");
			m_time = DateUtil.parse(detail.get("date"));
		}

		public String getM_view() {
			return m_view;
		}

		public String getM_viewid() {
			return m_viewid;
		}

		public String getStatus() {
			return status;
		}

		public Date getM_time() {
			return m_time;
		}
	}
}
