package com.ebay.cloud.reparo.jobs;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.sf.json.JSONObject;
import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.scheduler.JobStatusDetails;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.workflow.util.JacksonUtil;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;


// Return details regarding active and inactive jobs
public class JobMap {

    public enum FILTER {
        ID, JOBNAME
    };

    private final HashMap<String, Integer> m_jobmap;
    private final String m_id;
    private final FILTER m_filter;
    private int m_jobCount;
    private Boolean isJobRunning = false;
    
    public JobMap(final FILTER jobfilter, final String id) {
    	this(jobfilter,id,-21);
    }

    public JobMap(final FILTER jobfilter, final String id,final int daysBefore) {
        m_filter = jobfilter;
        m_id = id;

        m_jobmap = new HashMap<String, Integer>();
        try {
            // Build the Job search filter
            final SchedulerManager.JobsListFilter filter = new SchedulerManager.JobsListFilter();
            filter.level = SchedulerManager.StatusDetailLevel.JOB_SUMMARY;
            if (!JobUtil.IN_MEMORY_SCHEDULER) {
                filter.skip = 0;
                if (m_filter == FILTER.ID) {
                    filter.limit = 40;
                } else {
                    filter.limit = 4000;
                }
            }

            Calendar c = Calendar.getInstance();
            //Tara: Modifying jobs from 7 to 21, as FaultyESXMigration runs for 
            //7 days if it has CLAW workloads.
            c.add(Calendar.DAY_OF_MONTH, daysBefore);
            filter.startDate = c.getTime();

            if (m_filter == FILTER.ID) {
                filter.searchNames = new String[] { JobConstants.ID };
                filter.values = new Object[] { m_id };
            }

            List<JobStatusDetails> jobDetails = SchedulerManager.getInstance().listJobs(filter);
            if (jobDetails != null && jobDetails.size() > 0) {
                for (JobStatusDetails jobDetail : jobDetails) {
                	String jobname = JobUtil.getJobName(jobDetail.getId().toString());
                    if (m_filter == FILTER.ID) {
                        if ((jobDetail.getStatus() == JobStatusEnum.SUBMITTED ||
                            jobDetail.getStatus() == JobStatusEnum.EXECUTING ||
                            jobDetail.getStatus() == JobStatusEnum.PAUSED) && 
                            !"TicketsJob".equalsIgnoreCase(jobname)) {
                        	isJobRunning = true;
                        }
                        m_jobCount++;
                        Integer attempts = m_jobmap.get(jobname);
                        if (attempts == null) {
                            attempts = new Integer(1);
                        } else {
                            attempts++;
                        }
                        m_jobmap.put(jobname, attempts);
                    } else if ((m_filter == FILTER.JOBNAME) &&
                        m_id.equalsIgnoreCase(jobname)) {
                        if (jobDetail.getResult() != null) {
                            String label = "";
                            try {
								JsonNode jresult = JacksonUtil.readValue(jobDetail.getResult(), JsonNode.class);
								if (jresult.has("name")) {
									label = jresult.get("name").asText();
								} else if (jresult.has("id")) {
									label = jresult.get("id").asText();
								}
                            } catch (Exception je) {
                                //ignore
                            }
                            if (!StringUtils.isBlank(label)) {
                                m_jobCount++;
                                Integer attempts = m_jobmap.get(label);
                                if (attempts == null) {
                                    attempts = new Integer(1);
                                } else {
                                    attempts++;
                                }
                                m_jobmap.put(label, attempts);
                            }
                        }
                    }
                }
            } 
        } catch (Exception e) {
            LOG.ERROR(this, e, "Failure querying for job details: " + m_id);
        }
    }

    public boolean isRunning() {
        return isJobRunning;
    }

    public int jobCount() {
        return m_jobCount;
    }
    public boolean hasJobs() {
        return (m_jobmap.size() > 0);
    }

    public List<Entity> getJobs() {
        List<Entity> jobs = new ArrayList<Entity>();
        for (Map.Entry<String, Integer> e : m_jobmap.entrySet()) {
            Entity job = new Entity(Entity.JOB_SERVICE, m_id, e.getKey());
            job.set("attempts", e.getValue().toString());
            jobs.add(job);
        }
        Collections.sort(jobs);
        return jobs;
    }

    public int getJobAttempts(String id) {
        if (m_jobmap.containsKey(id)) {
            return m_jobmap.get(id);
        }
        return 0;
    }
}
