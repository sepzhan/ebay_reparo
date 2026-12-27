package com.ebay.cloud.reparo.helpers;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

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
 * Rack Report:  Generate a report template for ValidateRack jobs
 */
public class RackValidationReport {

    private static final String[] METRIC_BASE = { "completed", "errored" };
    private static final String[] METRIC_AREAS = { "", "7", "Month", "All" };
    private final static Pattern RACK_REGEX = Pattern.compile("(AMS|SYD|LUX|LVS|SLC|PHX):[A-Z0-9]{5}:[0-9\\-]{6}:[0-9]{2}:[0-9]{2}");

    private boolean m_recent;
    private Calendar m_now;
    private Calendar m_start;
    private Calendar m_year;
    private Calendar m_week;
    private Calendar m_yesterday;
    private final String m_source;
    private final String m_id;
    private final Entity m_report;
    
    public RackValidationReport(final String source, final String manufacturer) {
        m_now = Calendar.getInstance();
        m_start = (Calendar)m_now.clone();
        m_start.add(Calendar.DATE, -30);
        m_week = (Calendar)m_now.clone();
        m_week.add(Calendar.DATE, -7);
        m_yesterday = (Calendar)m_now.clone();
        m_yesterday.add(Calendar.DATE, -1);
        m_report = new Entity(Entity.REPORTS_SERVICE, "rackreport", (manufacturer == null ? "all" : manufacturer));
        m_source = source;
        m_id = manufacturer;
        m_year = (Calendar)m_now.clone();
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
        EntityResult filteredEntityResult;
        EntityResult manufacturerEntityResult;
        
        if (StringUtils.isBlank(m_id)) {
        	filteredEntityResult = mindex.find("#validate", 0, allMessList.size());
        }else {
        	manufacturerEntityResult = mindex.find("#validate", 0,
					allMessList.size());
			List<Entity> list = new ArrayList<Entity>();
			for (Entity message : manufacturerEntityResult.getResult()) {
				if (StringUtils.containsIgnoreCase(message.expand(),
						"mfg: " + m_id)) {
					list.add(message);
				}
			}
			filteredEntityResult = new EntityResult(list);
        }
            	
    	List<Entity> messageDetails = new ArrayList<Entity>();
    	List<Entity> filteredList = filteredEntityResult.getResult();
    	List<String> racklist = new ArrayList<String>();
    	
    	/* Iterate the filtered list in reverse order to consider only the first ValidateRackJob run on a rack */
    	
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
			
			String msg = message.get("message");
			String rack = "";
			Matcher matcher = RACK_REGEX.matcher(msg);
			if (matcher.find()) {
				rack = matcher.group();
			}
    		if (date.after(m_year.getTime())) {
    			if (!racklist.contains(rack)) {
    				racklist.add(rack);
    				Entity detail = MessagingUtil.buildRackDetailFromMessage(message);
            		if (detail != null) {
            			messageDetails.add(detail);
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
        for (String base : METRIC_BASE) {
            metrics.put(base, new Integer(0));
        }

        try {
            if (messageDetails != null && messageDetails.size() > 0) {
                LOG.DEBUG(this, "Rack report found " + messageDetails.size() + " ValidateRack jobs.");
                for (Entity jobDetail : messageDetails) {
                    Calendar jcal = Calendar.getInstance();
                    jcal.setTime(DateUtil.parse(jobDetail.get("date")));
                    
                    boolean isRecent = jcal.after(m_yesterday);
                    boolean isWeek = jcal.after(m_week);
                    boolean isMonth = jcal.after(m_start);
                    if (isRecent) {
                        m_recent = true;
                    }

                    String username = jobDetail.get("jobOwner");
                    if (StringUtils.isBlank(username)) {
                        continue;
                    }

                    if (!usernames.contains(username)) {
                        usernames.add(username);
                    }
                    increment(users, 1, username, isRecent, isWeek, isMonth);

                    String manufacturername = jobDetail.get("manufacturer").toUpperCase();
                    if (StringUtils.isBlank(manufacturername)) {
                        continue;
                    }

                    increment(metrics, "total", isRecent, isWeek, isMonth, false);
                    if ("COMPLETED".equals(jobDetail.get("executionStatus"))) {
                        increment(metrics, "completed", isRecent, isWeek, isMonth, false);
                        increment(metrics, manufacturername, isRecent, isWeek, isMonth, false);
                        if (!manufacturers.contains(manufacturername)) {
                        	manufacturers.add(manufacturername);
                        }                        
                        if (jobDetail.contains("faults")) {
                        	String faultList = jobDetail.get("faults");
        					for (String fault : faultList.split("[,\\s]+")) {
        						incrementFault(faults, faultnames, isRecent, isWeek,
        								isMonth, fault);
        					}
                        }                        
                    } else if ("ERROR".equals(jobDetail.get("executionStatus"))) {
                        increment(metrics, "errored", isRecent, isWeek, isMonth, false);
                        increment(metrics, manufacturername, isRecent, isWeek, isMonth, true);
                        if (!manufacturers.contains(manufacturername)) {
                        	manufacturers.add(manufacturername);
                        }                        
                        if (jobDetail.contains("faults")) {
                        	String faultList = jobDetail.get("faults");
        					for (String fault : faultList.split("[,\\s]+")) {
        						incrementFault(faults, faultnames, isRecent, isWeek,
        								isMonth, fault);
        					}
                        }  
                    }
                }
            }
        } catch (final Exception e) {
            LOG.ERROR(this, e, "Job report unexpected exception occurred");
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
        String subject = "Reparo Rack Report for " + DateUtil.day(m_yesterday);
        m_report.set("subject", subject);
        String msg = "Completed: " + metrics.get("completed") +
            " Errored: " + metrics.get("errored");
        m_report.set("message", msg);

    }

	public String getId() {
        return m_id;
    }

    private void increment(Map<String, Integer> metrics, String name,
        boolean isRecent, boolean isWeek, boolean isMonth, boolean error) {
        increment(metrics, 1, name, isRecent, isWeek, isMonth);
        if (error) {
            increment(metrics, 1, "errored" + name, isRecent, isWeek, isMonth);
        }
    }

    private void increment(Map<String, Integer> metrics, int amount, String name) {
        Integer val = metrics.get(name);
        if (val == null) {
            val = new Integer(0);
        }
        val += amount;
        metrics.put(name, val);
    }

    private void increment(Map<String, Integer> metrics, int amount, String name,
        boolean isRecent, boolean isWeek, boolean isMonth) {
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
        List<String> faultnames, boolean isRecent, boolean isWeek, boolean isMonth, String fault) {
        if (StringUtils.isBlank(fault) || "null".equals(fault)) {
        	fault = "";
        }
        String faultcode = fault.substring(0, fault.indexOf(":"));
        if (!faultnames.contains(faultcode)) {
        	faultnames.add(faultcode);
        }
        increment(faults, Integer.parseInt(fault.substring(fault.indexOf(":") + 1)), faultcode, isRecent, isWeek, isMonth);
    }

    private void setTotal(Map<String, Integer> metrics) {
        Entity data = new Entity(Entity.REPORTS_SERVICE, "jobs", (m_id == null ? "all" : m_id));
        m_report.addChild("jobs", data);
        for (String area : METRIC_AREAS) {
            int completed = 0;
            if (metrics.containsKey("completed" + area)) {
                completed = metrics.get("completed" + area);
            }
            int errored = 0;
            if (metrics.containsKey("errored" + area)) {
                errored = metrics.get("errored" + area);
            }            
            data.set(area + "completed", Integer.toString(completed));
            data.set(area + "errored", Integer.toString(errored));
        }
    }

    private void setManufacturers(Map<String, Integer> metrics, String manufacturer) {
        Entity data = new Entity(Entity.REPORTS_SERVICE, manufacturer, (m_id == null ? "all" : m_id));
        m_report.addChild(manufacturer, data);
        for (String area : METRIC_AREAS) {
            int jobs = 0;
            if (metrics.containsKey(manufacturer + area)) {
                jobs = metrics.get(manufacturer + area);
            }
            int errored = 0;
            if (metrics.containsKey("errored" + manufacturer + area)) {
                errored = metrics.get("errored" + manufacturer + area);
            }
            data.set(area + "jobs", Integer.toString(jobs));
            data.set(area + "completed", Integer.toString(jobs - errored));
            data.set(area + "errored", Integer.toString(errored));            
        }
    }

    private void setFaults(Map<String, Integer> metrics, 
        Map<String, Integer> faults, String faultname) {
        Entity data = new Entity(Entity.REPORTS_SERVICE, "fault", (m_id == null ? "all" : m_id));
        m_report.addChild(faultname, data);
        for (String area : METRIC_AREAS) {
            int failures = 0;
            if (faults.containsKey(faultname + area)) {
                failures = faults.get(faultname + area);
            }           
            data.set(area + "failed", Integer.toString(failures));
        }
    }

    private void setUsers(Map<String, Integer> metrics, 
        Map<String, Integer> users, String user) {
        Entity data = new Entity(Entity.REPORTS_SERVICE, "user", (m_id == null ? "all" : m_id));
        m_report.addChild(user, data);
        for (String area : METRIC_AREAS) {
            int jobs = 0;
            if (users.containsKey(user + area)) {
                jobs = users.get(user + area);
            }            
            data.set(area + "jobs", Integer.toString(jobs));            
        }
    }

}
