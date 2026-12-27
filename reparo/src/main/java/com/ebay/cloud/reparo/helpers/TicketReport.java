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
import com.ebay.cloud.reparo.index.TicketIndex;
import com.ebay.cloud.reparo.messaging.MessagingUtil;
import com.ebay.cloud.reparo.util.DateUtil;
import com.ebay.cloud.reparo.util.LOG;

/**
 * Ticket Report: Generate a report template for the breakfix tickets opened
 */
public class TicketReport {

	private static final String[] METRIC_AREAS = { "", "7", "Month", "All" };

	private boolean m_recent;
	private Calendar m_now;
	private Calendar m_start;
	private Calendar m_year;
	private Calendar m_week;
	private Calendar m_yesterday;
	private final String m_source;
	private final String m_id;
	private final Entity m_report;

	public TicketReport(final String source, final String manufacturer) {
		m_now = Calendar.getInstance();
		m_start = (Calendar) m_now.clone();
		m_start.add(Calendar.DATE, -30);
		m_week = (Calendar) m_now.clone();
		m_week.add(Calendar.DATE, -7);
		m_yesterday = (Calendar) m_now.clone();
		m_yesterday.add(Calendar.DATE, -1);
		m_report = new Entity(Entity.TRACE_SERVICE, "ticketreport",
				(manufacturer == null ? "all" : manufacturer));
		m_source = source;
		m_id = manufacturer;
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

	public EntityResult customReport(String filter) {
        if (!IndexManager.getInstance().hasIndex(m_source, IndexManager.TICKETS_INDEX)) {
            return null;
        }
        TicketIndex tindex = (TicketIndex)IndexManager.getInstance().getIndex(m_source,
            IndexManager.TICKETS_INDEX);
        List<Entity> ticketsResult = tindex.getList();
        EntityResult tResult;
        tResult = new EntityResult(ticketsResult);
        tResult = tResult.applyFilter(filter, false);
        return tResult;
    }
	
	public void buildReport() {

		IndexManager indexManager = IndexManager.getInstance();
		if (!indexManager.hasIndex(m_source, IndexManager.MESSAGING_INDEX)) {
			return;
		}
		MessagingIndex mindex = (MessagingIndex)indexManager.getIndex(m_source, 
            IndexManager.MESSAGING_INDEX);

		List<Entity> allMessList = mindex.getList();
		EntityResult filteredEntityResult;
		EntityResult manufacturerEntityResult;

		if (StringUtils.isBlank(m_id)) {
			filteredEntityResult = mindex.find("#ticket", 0, allMessList.size());
		} else {
			manufacturerEntityResult = mindex.find("#ticket", 0,
					allMessList.size());
			List<Entity> list = new ArrayList<Entity>();
			for (Entity message : manufacturerEntityResult.getResult()) {
				if (StringUtils.containsIgnoreCase(message.expand(),
						"affects " + m_id)) {
					list.add(message);
				}
			}
			filteredEntityResult = new EntityResult(list);
		}

		List<Entity> ticketDetails = new ArrayList<Entity>();
        if (filteredEntityResult.getResult() != null) {
		    for (Entity message : filteredEntityResult.getResult()) {
			    String dateInString = message.get("date");
			    SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
			    Date date;
			    try {
				    date = sdf.parse(dateInString);
			    } catch (ParseException e) {
				    continue;
			    }

			    if (date.after(m_year.getTime())) {
				    Entity detail = MessagingUtil
						    .buildTicketDetailFromMessage(message);
				    if (detail != null) {
					    ticketDetails.add(detail);
				    }
			    }
		    }
        }

		List<String> manufacturers = new ArrayList<String>();
		List<String> faultnames = new ArrayList<String>();
		List<String> usernames = new ArrayList<String>();
		Map<String, Integer> metrics = new HashMap<String, Integer>();
		Map<String, Integer> faults = new HashMap<String, Integer>();
		Map<String, Integer> users = new HashMap<String, Integer>();
		metrics.put("Opened", new Integer(0));

		try {
			if (ticketDetails != null && ticketDetails.size() > 0) {
				LOG.DEBUG(this, "Ticket report found " + ticketDetails.size()
						+ " breakfix tickets.");
				for (Entity ticketDetail : ticketDetails) {
					Calendar jcal = Calendar.getInstance();
					jcal.setTime(DateUtil.parse(ticketDetail.get("date")));

					boolean isRecent = jcal.after(m_yesterday);
					boolean isWeek = jcal.after(m_week);
					boolean isMonth = jcal.after(m_start);
					if (isRecent) {
						m_recent = true;
					}

					String username = ticketDetail.get("ticketOwner");
					if (StringUtils.isBlank(username)) {
						continue;
					}

					if (!usernames.contains(username)) {
						usernames.add(username);
					}
					increment(users, 1, username, isRecent, isWeek, isMonth);

					String manufacturername = ticketDetail.get("manufacturer")
							.toUpperCase();
					if (StringUtils.isBlank(manufacturername)) {
						continue;
					}

					increment(metrics, "Opened", isRecent, isWeek, isMonth);

					String faultList = ticketDetail.get("faults");
					for (String fault : faultList.split("[,\\s]+")) {
						incrementFault(faults, faultnames, isRecent, isWeek,
								isMonth, fault);
					}

					increment(metrics, manufacturername, isRecent, isWeek,
							isMonth);
					if (!manufacturers.contains(manufacturername)) {
						manufacturers.add(manufacturername);
					}

				}
			}
		} catch (final Exception e) {
			LOG.ERROR(this, e, "Ticket report unexpected exception occurred");
		}

		setTotal(metrics);
		for (String name : manufacturers) {
			setManufacturers(metrics, name);
		}
		for (String name : faultnames) {
			setFaults(metrics, faults, name);
		}
		for (String name : usernames) {
			setUsers(metrics, users, name);
		}

		m_report.set("startDate", DateUtil.day(m_now));
		String subject = "Reparo Breakfix Ticket Report for "
				+ DateUtil.day(m_yesterday);
		m_report.set("subject", subject);
		String msg = "Total Breakfix tickets: " + metrics.get("Opened");
		m_report.set("message", msg);

	}

	public String getId() {
		return m_id;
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

	private void incrementFault(Map<String, Integer> faults,
			List<String> faultnames, boolean isRecent, boolean isWeek,
			boolean isMonth, String fault) {
		if (StringUtils.isBlank(fault) || "null".equals(fault)) {
			fault = "";
		}
		if (!faultnames.contains(fault)) {
			faultnames.add(fault);
		}
		increment(faults, 1, fault, isRecent, isWeek, isMonth);
	}

	private void setTotal(Map<String, Integer> metrics) {
		Entity data = new Entity(Entity.TRACE_SERVICE, "tickets",
				(m_id == null ? "all" : m_id));
		m_report.addChild("tickets", data);
		for (String area : METRIC_AREAS) {
			int opened = 0;
			if (metrics.containsKey("Opened" + area)) {
				opened = metrics.get("Opened" + area);
			}
			data.set(area + "Opened", Integer.toString(opened));
		}
	}

	private void setManufacturers(Map<String, Integer> metrics,
			String manufacturer) {
		Entity data = new Entity(Entity.TRACE_SERVICE, manufacturer,
				(m_id == null ? "all" : m_id));
		m_report.addChild(manufacturer, data);
		for (String area : METRIC_AREAS) {
			int tickets = 0;
			if (metrics.containsKey(manufacturer + area)) {
				tickets = metrics.get(manufacturer + area);
			}
			data.set(area + "mtickets", Integer.toString(tickets));
		}
	}

	private void setFaults(Map<String, Integer> metrics,
			Map<String, Integer> faults, String faultname) {
		Entity data = new Entity(Entity.TRACE_SERVICE, "fault",
				(m_id == null ? "all" : m_id));
		m_report.addChild(faultname, data);
		for (String area : METRIC_AREAS) {
			int faultcount = 0;
			if (faults.containsKey(faultname + area)) {
				faultcount = faults.get(faultname + area);
			}
			data.set(area + "failed", Integer.toString(faultcount));
		}
	}

	private void setUsers(Map<String, Integer> metrics,
			Map<String, Integer> users, String user) {
		Entity data = new Entity(Entity.TRACE_SERVICE, "user",
				(m_id == null ? "all" : m_id));
		m_report.addChild(user, data);
		for (String area : METRIC_AREAS) {
			int usertickets = 0;
			if (users.containsKey(user + area)) {
				usertickets = users.get(user + area);
			}
			data.set(area + "utickets", Integer.toString(usertickets));
		}
	}

}
