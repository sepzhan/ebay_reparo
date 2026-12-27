package com.ebay.cloud.reparo.index;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.util.Date;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.GZIPOutputStream;
import java.io.BufferedReader;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.BufferedWriter;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.jira.JiraClient;
import com.ebay.cloud.reparo.snow.SnowClient;
import com.ebay.cloud.reparo.snow.service.TraceAndSnowService;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.util.DateUtil;
import com.ebay.cloud.reparo.util.LOG;
/*
** Index Tickets
*/
public class BuildTickets extends Task implements Runnable {

    public static final String TRACE = "T";
    public static final String JIRA = "J";
    public static final String SNOW = "S";

    public static final String TYPE_BOOTSTRAP = "Bootstrap";
    public static final String TYPE_BREAKFIX = "BreakFix";
    public static final String TYPE_LIVEBREAKFIX = "LiveBreakFix";
    public static final String TYPE_SEARCHOPS = "SearchOps";
    public static final String TYPE_CLOUDOPS = "CloudOps";
    public static final String TYPE_CLOUDIAAS = "CloudIAAS";
    public static final String TYPE_CLOUDOTHER = "CloudOther";

    public static final String[] FORMATS = {
    	"SNOW Ticket assetid S|assetid|rackid|id|title|status|pendingon|date|type|subtype|assignee|requester|completed|tickettype|datedue|assignedgroup|resolution|resolution_subtype|wfinc_category|wfinc_number|sctask_number|disable_automation|l1task_number",
    	"TRACE Ticket assetid T|assetid|rackid|id|title|status|pendingon|date|type|subtype|assignee|requester|completed|tickettype|datedue|assignedgroup|resolution",
        "JIRA Ticket assetid J|assetid|rackid|id|title|status|date|type|assignee|created|requester|updated|tickettype"
    };

    public BuildTickets() {
        super(IndexManager.TICKETS_INDEX, "Remediation Index for SNOW Tickets and Jira Tickets. Build by TicketsSharkJob");
    }

    public boolean build() {
        OutputStream out = null;
        try {
            TraceAndSnowService traceService = TraceAndSnowService.getService();
            IndexManager indexManager = IndexManager.getInstance();
            File src = indexManager.getPath(indexManager.getMaster(),
                IndexManager.TICKETS_INDEX, false, true);
            File dst = indexManager.getPath(indexManager.getMaster(),
                IndexManager.TICKETS_INDEX, true, false);
            out = new GZIPOutputStream(new FileOutputStream(src));
            LoadUtil.headers(out, IndexManager.TICKETS_INDEX, FORMATS);

            if (!indexTraceAndSnow(out, traceService)) {
                return false;
            }

//        	if (!indexJira(out)) {
//                return false;
//            }

            LOG.INFO(this, "Done indexing tickets.");
            ((GZIPOutputStream)out).finish();
            ((GZIPOutputStream)out).flush();
            out.close();
            out = null;
            if (isCancelled()) { 
                return false;
            }

            src.renameTo(dst);
            boolean reloaded = indexManager.reloadIndex(indexManager.getMaster(),
                IndexManager.TICKETS_INDEX);
            if (reloaded) {
                LOG.DEBUG(this, "Index reloaded, now deploying index");
                indexManager.deployIndex(indexManager.getMaster(),
                    IndexManager.TICKETS_INDEX, null);
                LOG.INFO(this, "Ticket Index reloaded and deployed");
            }
            return true;
        } catch (Exception e) {
            LOG.ERROR(this, e, "Failure building tickets index");
        } finally {
            if (out != null) {
                try {
                    out.close();
                } catch (Exception oe) {
                    //ignore
                }
            }
        }

        return false;
    }
    
    

    private boolean indexTraceAndSnow(OutputStream out, TraceAndSnowService traceService) {
        LOG.DEBUG(this, "Indexing Trace tickets.");
        try {
            Set<String> tickets = new HashSet<String>();
            boolean traceError = false;
            boolean snowError = false;
            /*
            // Load all tickets
            indexTrace(out, tickets, TYPE_BOOTSTRAP,
                traceService.findOpenTickets("FIND_SASRV", "Bootstrap Request"));
            indexTrace(out, tickets, TYPE_BOOTSTRAP,
                traceService.findRecentTickets("FIND_SASRV", "Bootstrap Request",
                PaasContext.getProperty("trace.find.daysOld", "60")));
            int open = indexTrace(out, tickets, TYPE_BREAKFIX,
                traceService.findOpenTickets("FIND_SASRV", "BreakFix"));
            // Make sure Trace returns a min number of tickets
            if (open < PaasContext.getIntProperty("trace.breakfix.ticket.min", 10)) {
                LOG.WARN(this, "Failure indexing trace tickets, min open tickets: " + open);
                traceError = true;
            }
            if(!traceError){
	            indexTrace(out, tickets, TYPE_BREAKFIX,
	                traceService.findRecentTickets("FIND_SASRV", "BreakFix",
	                PaasContext.getProperty("trace.find.daysOld", "60")));
	            indexTrace(out, tickets, TYPE_LIVEBREAKFIX,
	                traceService.findOpenTickets("FIND_SASRV", "LiveBreakFix"));
	            indexTrace(out, tickets, TYPE_LIVEBREAKFIX,
	        		traceService.findRecentTickets("FIND_SASRV", "LiveBreakFix",
	                PaasContext.getProperty("trace.find.daysOld", "60")));
	            indexTrace(out, tickets, TYPE_BREAKFIX,
	                traceService.findOpenTickets("FIND_SASRV", "Hypervisor Repair"));
	            indexTrace(out, tickets, TYPE_BREAKFIX,
	                traceService.findRecentTickets("FIND_SASRV", "Hypervisor Repair",
	                PaasContext.getProperty("trace.find.daysOld", "60")));
	            EntityResult result = traceService.findOpenTickets("FIND_SASRV", 
	                TraceAndSnowService.SEARCH_TYPE, TraceAndSnowService.SEARCH_SUBTYPE);
	            if (result != null && result.getTotalNum() > 0) {
	                result = result.applyFilter("title:*Remediation", false);
	            }
	            indexTrace(out, tickets, TYPE_SEARCHOPS, result);
	            result = traceService.findOpenTickets("FIND_SASRV", 
	                TraceAndSnowService.SEARCH_TYPE, TraceAndSnowService.OTHER_SUBTYPE);
	            if (result != null && result.getTotalNum() > 0) {
	                result = result.applyFilter("requester_login:=" + 
	                    PaasContext.getProperty("trace.user.blacklist"), false);
	            }
	            indexTrace(out, tickets, TYPE_SEARCHOPS, result);
            }*/
            
            SnowClient sClient = SnowClient.getService();            
            if(sClient!=null && sClient.isSnowEnabled()){
            	try {
            		sClient.getOAuthToken();
            	}catch(Exception ignore) {}
                try{
                    IndexManager indexManager = IndexManager.getInstance();
                    TicketIndex existingIndex = null;
                    try {
                        existingIndex = (TicketIndex) indexManager.getIndex(indexManager.getMaster(), IndexManager.TICKETS_INDEX);
                    } catch (Exception ignore) {
                        // ignore
                    }
                    final int retentionDays = 60;
                    List<Entity> merged = existingIndex != null ? existingIndex.getList() : null;
                    logSnowTicketSamples("existing(before-normalize)", merged);
                    normalizeSnowTicketFields(merged);
                    logSnowTicketSamples("existing(after-normalize)", merged);

                    int existingSize = (existingIndex != null && existingIndex.getList() != null) ? existingIndex.getList().size() : 0;
                    LOG.INFO(this, "Snow index start: existingSize="+existingSize);

                    // Breakfix tickets
                    File wfincCheckpointFile = getWfincCheckpointFile(indexManager);
                    String wfincCheckpoint = normalizeCheckpointTimestamp(readCheckpoint(wfincCheckpointFile));
                    boolean canDeltaBreakfix = StringUtils.isNotBlank(wfincCheckpoint)
                            && merged != null
                            && !merged.isEmpty();

                    LOG.INFO(this, "Snow breakfix: canDelta="+canDeltaBreakfix+" checkpoint="+(wfincCheckpoint==null?"<null>":wfincCheckpoint));

                    if (canDeltaBreakfix) {
                        List<Entity> delta = sClient.queryBreakfixTicketsUpdatedSince(wfincCheckpoint);

                        logSnowTicketSamples("breakfix-delta(before-normalize)", delta);
                        normalizeSnowTicketFields(delta);
                        logSnowTicketSamples("breakfix-delta(after-normalize)", delta);
                        int deltaSize = delta != null ? delta.size() : 0;
                        LOG.INFO(this, "Snow breakfix delta fetched: deltaSize="+deltaSize+" baseMergedSize="+(merged==null?0:merged.size()));
                        merged = mergeTickets(merged, delta, retentionDays);

                        logSnowTicketSamples("after-merge(breakfix-delta)", merged);
                        String nextCheckpoint;
                        if (delta != null && !delta.isEmpty()) {
                            nextCheckpoint = maxUpdateTime(delta, wfincCheckpoint);
                            LOG.INFO(this, "Snow breakfix checkpoint advanced: from="+wfincCheckpoint+" to="+nextCheckpoint);
                        } else {
                            nextCheckpoint = wfincCheckpoint;
                            LOG.INFO(this, "Snow breakfix checkpoint unchanged (empty delta): from="+wfincCheckpoint+" to="+nextCheckpoint);
                        }
                        writeCheckpoint(wfincCheckpointFile, nextCheckpoint);
                        LOG.INFO(this, "Snow breakfix merged: mergedSize="+(merged==null?0:merged.size())+" deltaSize="+deltaSize);
                    } else {
                        EntityResult sBreakfix = null;
                        int i=5;
                        int attempts = 0;
                        while(i>0){
                            attempts++;
                            sBreakfix = new EntityResult(sClient.queryOpenBreakfixTicketOrCreatedInDays(retentionDays));
                            if(sBreakfix!=null && sBreakfix.getTotalNum()>0){
                                break;
                            }
                            i--;
                        }
                        if(sBreakfix != null && sBreakfix.getTotalNum()>0) {
                            logSnowTicketSamples("breakfix-full(before-normalize)", sBreakfix.getResult());
                            normalizeSnowTicketFields(sBreakfix.getResult());

                            logSnowTicketSamples("breakfix-full(after-normalize)", sBreakfix.getResult());
                            LOG.INFO(this, "Snow breakfix full fetch: attempts="+attempts+" total="+sBreakfix.getTotalNum()+" baseMergedSize="+(merged==null?0:merged.size()));
                            merged = mergeTickets(merged, sBreakfix.getResult(), retentionDays);

                            logSnowTicketSamples("after-merge(breakfix-full)", merged);
                            String nextCheckpoint = maxUpdateTime(sBreakfix.getResult(), wfincCheckpoint);
                            if (StringUtils.isBlank(nextCheckpoint)) {
                                nextCheckpoint = wfincCheckpoint;
                            }
                            writeCheckpoint(wfincCheckpointFile, nextCheckpoint);
                            LOG.INFO(this, "Snow breakfix checkpoint set: from="+(wfincCheckpoint==null?"<null>":wfincCheckpoint)+" to="+nextCheckpoint+" mergedSize="+(merged==null?0:merged.size()));
                        }else{
                            snowError = true;
                            LOG.ERROR(this, "cannot get tickets from Snow Service");
                        }
                    }

                    // Site tickets
                    File sctaskCheckpointFile = getSctaskCheckpointFile(indexManager);
                        String sctaskCheckpoint = normalizeCheckpointTimestamp(readCheckpoint(sctaskCheckpointFile));
                    boolean canDeltaSite = StringUtils.isNotBlank(sctaskCheckpoint)
                            && merged != null
                            && !merged.isEmpty();

                    LOG.INFO(this, "Snow site: canDelta="+canDeltaSite+" checkpoint="+(sctaskCheckpoint==null?"<null>":sctaskCheckpoint));

                    if (canDeltaSite) {
                        List<Entity> delta = sClient.querySiteTicketsUpdatedSince(sctaskCheckpoint);

                        logSnowTicketSamples("site-delta(before-normalize)", delta);
                        normalizeSnowTicketFields(delta);

                        logSnowTicketSamples("site-delta(after-normalize)", delta);
                        int deltaSize = delta != null ? delta.size() : 0;
                        LOG.INFO(this, "Snow site delta fetched: deltaSize="+deltaSize+" baseMergedSize="+(merged==null?0:merged.size()));
                        merged = mergeTickets(merged, delta, retentionDays);

                        logSnowTicketSamples("after-merge(site-delta)", merged);
                        String nextCheckpoint;
                        if (delta != null && !delta.isEmpty()) {
                            nextCheckpoint = maxUpdateTime(delta, sctaskCheckpoint);
                            LOG.INFO(this, "Snow site checkpoint advanced: from="+sctaskCheckpoint+" to="+nextCheckpoint);
                        } else {
                            nextCheckpoint = sctaskCheckpoint;
                            LOG.INFO(this, "Snow site checkpoint unchanged (empty delta): from="+sctaskCheckpoint+" to="+nextCheckpoint);
                        }
                        writeCheckpoint(sctaskCheckpointFile, nextCheckpoint);
                        LOG.INFO(this, "Snow site merged: mergedSize="+(merged==null?0:merged.size())+" deltaSize="+deltaSize);
                    } else {
                        EntityResult sSiteTickets = null;
                        int i=5;
                        int attempts = 0;
                        while(i>0){
                            attempts++;
                            sSiteTickets = new EntityResult(sClient.queryOpenSiteTicketOrCreatedInDays(retentionDays));
                            if(sSiteTickets!=null && sSiteTickets.getTotalNum()>0){
                                break;
                            }
                            i--;
                        }
                        if(sSiteTickets != null && sSiteTickets.getTotalNum()>0) {
                            logSnowTicketSamples("site-full(before-normalize)", sSiteTickets.getResult());
                            normalizeSnowTicketFields(sSiteTickets.getResult());

                            logSnowTicketSamples("site-full(after-normalize)", sSiteTickets.getResult());
                            LOG.INFO(this, "Snow site full fetch: attempts="+attempts+" total="+sSiteTickets.getTotalNum()+" baseMergedSize="+(merged==null?0:merged.size()));
                            merged = mergeTickets(merged, sSiteTickets.getResult(), retentionDays);

                            logSnowTicketSamples("after-merge(site-full)", merged);
                            String nextCheckpoint = maxUpdateTime(sSiteTickets.getResult(), sctaskCheckpoint);
                            if (StringUtils.isBlank(nextCheckpoint)) {
                                nextCheckpoint = sctaskCheckpoint;
                            }
                            writeCheckpoint(sctaskCheckpointFile, nextCheckpoint);
                            LOG.INFO(this, "Snow site checkpoint set: from="+(sctaskCheckpoint==null?"<null>":sctaskCheckpoint)+" to="+nextCheckpoint+" mergedSize="+(merged==null?0:merged.size()));
                        }else{
                            snowError = true;
                            LOG.ERROR(this, "cannot get site tickets from Snow Service");
                        }
                    }

                    if (!snowError && merged != null && !merged.isEmpty()) {                        
                        normalizeSnowTicketFields(merged);

                        logSnowTicketSamples("final-merged(after-normalize)", merged);
                        indexSnow(out, tickets, new EntityResult(merged));
                        LOG.INFO(this, "Snow final write: mergedSize="+merged.size()+" dedupeSetSize="+tickets.size());
                    }
                }catch(Exception e){
                    snowError = true;
                    LOG.ERROR(this, e, "cannot get tickets from Snow Service");
                }

    		}
            
            if(snowError){
            	return false;
            }
            return true;
        } catch (Exception e) {
            LOG.ERROR(this, e, "Failure indexing trace tickets: " + e.toString());
        }
        return false;
    }

    private int indexTrace(OutputStream out, Set<String> tickets, 
        final String tickettype, EntityResult r) throws Exception {
        if (r != null && r.getTotalNum() > 0) {
            for (Entity e : r.getResult()) {
                if (isCancelled()) {
                    break;
                }
                String taskid = e.get(StateConstants.TICKET_ID);
                if (tickets.contains(taskid)) {
                    continue;
                }
                tickets.add(taskid);
                StringBuilder buf = new StringBuilder();
                buf.append(e.getName()).append('|');
                addAttribute(buf, e, "rackid");
                addAttribute(buf, e, StateConstants.TICKET_ID);
                addAttribute(buf, e, "title");
                addAttribute(buf, e, "sysadminservice_status");
                addAttribute(buf, e, "pending_on");
                addAttribute(buf, e, "ops_original_commit_date");
                addAttribute(buf, e, "type");
                addAttribute(buf, e, "subtype");
                addAttribute(buf, e, "assignee");
                addAttribute(buf, e, "requester_login");
                addAttribute(buf, e, "actual_complete_time");
                buf.append(tickettype).append('|');
                addAttribute(buf, e, "requested_due_date");
                addAttribute(buf, e, "assigned_group");
                addAttribute(buf, e, "resolution");
                out.write(TRACE.getBytes());
                out.write('|');
                out.write(buf.toString().getBytes());
                out.write('\n');
            }
            return r.getTotalNum();
        }

        return 0;
    }
    
    private int indexSnow(OutputStream out, Set<String> tickets, 
             EntityResult r) throws Exception {
            if (r != null && r.getTotalNum() > 0) {
            	int openCount = 0;
            	int closedCount = 0;
                for (Entity e : r.getResult()) {
                    if (isCancelled()) {
                        break;
                    }
                    if(StringUtils.isBlank(e.get("sysadminservice_status"))) {
                    	LOG.INFO(this, "ticket index status is null for >>>"+e.getName());                    	
                    }
                    if(StringUtils.isBlank(e.get("type"))) {
                    	LOG.INFO(this, "ticket index type is null for >>>"+e.getName());                    	
                    }
                    String taskid = e.get(StateConstants.TICKET_ID);
                    if (tickets.contains(taskid)) {
                        continue;
                    }
                    tickets.add(taskid);
                    StringBuilder buf = new StringBuilder();
                    buf.append(e.getName()).append('|');
                    addAttribute(buf, e, "rackid");
                    addAttribute(buf, e, StateConstants.TICKET_ID);
                    addAttribute(buf, e, "title");
                    addAttribute(buf, e, "sysadminservice_status");
                    addAttribute(buf, e, "pending_on");
                    addAttribute(buf, e, "ops_original_commit_date");
                    addAttribute(buf, e, "type");
                    addAttribute(buf, e, "subtype");
                    addAttribute(buf, e, "assignee");
                    addAttribute(buf, e, "requester_login");
                    addAttribute(buf, e, "actual_complete_time");
                    addAttribute(buf, e, "type");
                    addAttribute(buf, e, "requested_due_date");
                    addAttribute(buf, e, "assigned_group");
                    addAttribute(buf, e, "resolution");
                    addAttribute(buf, e, "resolution_subtype");
                    addAttribute(buf, e, "wfinc_category");
                    addAttribute(buf, e, "wfinc_number");
                    addAttribute(buf, e, "sctask_number");
                    addAttribute(buf, e, "disable_automation");
                    addAttribute(buf, e, "l1task_number");
                    out.write(SNOW.getBytes());
                    out.write('|');
                    out.write(buf.toString().getBytes());
                    out.write('\n');
                    if(StringUtils.equalsIgnoreCase(e.get("sysadminservice_status"),"open")) {
                    	openCount++;
                    }else {
                    	closedCount++;
                    }
                    
                }
                LOG.INFO(this, "ticket open indexed>>>"+openCount+", ticket closed indexed>>>"+closedCount);
                return r.getTotalNum();
            }

            return 0;
        }

    private boolean indexJira(OutputStream out) {
        LOG.DEBUG(this, "Indexing Jira tickets.");
        try {
            Set<String> tickets = new HashSet<String>();
            // Load all tickets
            JiraClient jclient = JiraClient.getJiraClient();
            int open = 0;
            for (String project : PaasContext.getListProperty("jira.open.ticket.projects")) {
                open += indexJira(out, tickets, TYPE_CLOUDOPS, 
                    jclient.findOpenTickets(project));
            }
            if (open < PaasContext.getIntProperty("jira.open.ticket.min", 10)) {
                LOG.WARN(this, "Failure indexing jira tickets, min open tickets: " + open);
                //return false;
            }

            open = 0;
            for (String project : PaasContext.getListProperty("jira.support.ticket.projects")) {
                open += indexJira(out, tickets, TYPE_CLOUDOTHER,
                    jclient.findSupportTickets(project));
            }
            // Make sure Jira returns a min number of tickets
            if (open < PaasContext.getIntProperty("jira.support.ticket.min", 10)) {
                LOG.WARN(this, "Failure indexing jira tickets, min open support tickets: " + open);
                //return false;
            }

            for (String project : PaasContext.getListProperty("jira.recent.ticket.projects")) {
                indexJira(out, tickets, TYPE_CLOUDOPS,
                    jclient.findRecentTickets(project,
                    PaasContext.getIntProperty("jira.find.daysOld", 60)));
            }

            //return true;
        } catch (Exception e) {
            LOG.ERROR(this, e, "Failure indexing jira tickets.");
        }
        return true;
    }

    private int indexJira(OutputStream out, Set<String> tickets, 
        final String tickettype, EntityResult r) throws Exception {
        if (r != null && r.getTotalNum() > 0) {
            for (Entity e : r.getResult()) {
                if (isCancelled()) {
                    break;
                }
                String jiraid = e.get("jira_id");
                if (tickets.contains(jiraid)) {
                    continue;
                }
                tickets.add(jiraid);
                StringBuilder buf = new StringBuilder();
                buf.append(e.getName()).append('|');
                addAttribute(buf, e, "rackid");
                addAttribute(buf, e, "jira_id");
                addAttribute(buf, e, "title");
                addAttribute(buf, e, "status");
                addAttribute(buf, e, "sladate");
                addAttribute(buf, e, "type");
                addAttribute(buf, e, "assignee");
                addAttribute(buf, e, "created");
                addAttribute(buf, e, "reporter");
                addAttribute(buf, e, "updated");
                if (jiraid.startsWith("COMP")) {
                    buf.append(TYPE_CLOUDIAAS).append('|');
                } else {
                    buf.append(tickettype).append('|');
                }
                out.write(JIRA.getBytes());
                out.write('|');
                out.write(buf.toString().getBytes());
                out.write('\n');
            }

            return r.getTotalNum();
        }
        return 0;
    }

    private void addAttribute(final StringBuilder buf, final Entity e, final String name) {
        String val = e.get(name);
        if (StringUtils.isBlank(val)) {
            val = "";
        }
        buf.append(val.replace('|', '.').replace('\n', ' ').replace('\r', ' ').trim()).append('|');
    }

    private File getWfincCheckpointFile(IndexManager indexManager) {
        File ticketsIndex = indexManager.getPath(indexManager.getMaster(), IndexManager.TICKETS_INDEX, false, false);
        File dir = ticketsIndex.getParentFile();
        return new File(dir, IndexManager.TICKETS_INDEX + ".wfinc.updated.checkpoint");
    }

    private File getSctaskCheckpointFile(IndexManager indexManager) {
        File ticketsIndex = indexManager.getPath(indexManager.getMaster(), IndexManager.TICKETS_INDEX, false, false);
        File dir = ticketsIndex.getParentFile();
        return new File(dir, IndexManager.TICKETS_INDEX + ".sctask.updated.checkpoint");
    }

    private String readCheckpoint(File checkpointFile) {
        if (checkpointFile == null || !checkpointFile.exists()) {
            return null;
        }
        BufferedReader reader = null;
        try {
            reader = new BufferedReader(new FileReader(checkpointFile));
            String line = reader.readLine();
            return StringUtils.isBlank(line) ? null : line.trim();
        } catch (Exception e) {
            LOG.WARN(this, e, "Failure reading checkpoint file: " + checkpointFile);
            return null;
        } finally {
            if (reader != null) {
                try { reader.close(); } catch (Exception ignore) {}
            }
        }
    }

    private void writeCheckpoint(File checkpointFile, String checkpoint) {
        if (checkpointFile == null || StringUtils.isBlank(checkpoint)) {
            return;
        }
        BufferedWriter writer = null;
        try {
            File parent = checkpointFile.getParentFile();
            if (parent != null && !parent.exists()) {
                parent.mkdirs();
            }
            writer = new BufferedWriter(new FileWriter(checkpointFile, false));
            writer.write(checkpoint);
            writer.write("\n");
        } catch (Exception e) {
            LOG.WARN(this, e, "Failure writing checkpoint file: " + checkpointFile + " checkpoint=" + checkpoint);
        } finally {
            if (writer != null) {
                try { writer.close(); } catch (Exception ignore) {}
            }
        }
    }

    private String maxUpdateTime(List<Entity> entities, String fallback) {
        if (entities == null || entities.isEmpty()) {
            return normalizeCheckpointTimestamp(fallback);
        }
        Date best = null;
        String bestRaw = null;
        Date now = new Date();
        for (Entity e : entities) {
            if (e == null) {
                continue;
            }
            String t = e.get("update_time");
            if (StringUtils.isBlank(t)) {
                t = e.get("create_timestamp");
            }
            if (StringUtils.isBlank(t)) {
                t = e.get("created");
            }
            if (StringUtils.isBlank(t)) {
                continue;
            }
            try {
                Date d = DateUtil.parse(t);
                if (d == null) {
                    continue;
                }
                if (d.after(now)) {
                    d = now;
                }
                if (best == null || d.after(best)) {
                    best = d;
                    bestRaw = t;
                }
            } catch (Exception ignore) {
                // ignore
            }
        }
        if (best != null) {
            return DateUtil.day(best);
        }

        if (fallback != null) {
            return normalizeCheckpointTimestamp(fallback);
        }
        if (bestRaw != null) {
            return normalizeCheckpointTimestamp(bestRaw);
        }
        LOG.WARN(this, "Snow checkpoint cannot advance: no parseable update_time/create_timestamp/created in results");
        return null;
    }

    private String normalizeCheckpointTimestamp(String checkpoint) {
        if (StringUtils.isBlank(checkpoint)) {
            return null;
        }
        String trimmed = checkpoint.trim();
        if (trimmed.length() >= 10) {
            String prefix = trimmed.substring(0, 10);
            if (prefix.charAt(4) == '-' && prefix.charAt(7) == '-') {
                return prefix;
            }
        }
        try {
            Date d = DateUtil.parse(trimmed);
            if (d != null) {
                return DateUtil.day(d);
            }
        } catch (Exception ignore) {
            // ignore
        }
        return trimmed;
    }

    private void normalizeSnowTicketFields(List<Entity> tickets) {
        if (tickets == null || tickets.isEmpty()) {
            return;
        }
        for (Entity e : tickets) {
            normalizeSnowTicketFields(e);
        }
    }

    private void normalizeSnowTicketFields(Entity e) {
        if (e == null || !Entity.SNOW_SERVICE.equals(e.getService())) {
            return;
        }
        copyIfBlank(e, "pending_on", e.get("pendingon"));
        copyIfBlank(e, "sysadminservice_status", e.get("status"));
        copyIfBlank(e, "requester_login", e.get("requester"));
        copyIfBlank(e, "assigned_group", e.get("assignedgroup"));
        copyIfBlank(e, "requested_due_date", e.get("datedue"));
        copyIfBlank(e, "create_timestamp", e.get("created"));
        copyIfBlank(e, "ops_original_commit_date", e.get("date"));
        copyIfBlank(e, "actual_complete_time", e.get("completed"));
    }

    private void copyIfBlank(Entity e, String key, String value) {
        if (e == null || StringUtils.isBlank(key) || StringUtils.isBlank(value)) {
            return;
        }
        if (StringUtils.isBlank(e.get(key))) {
            e.set(key, value);
        }
    }


    private int getSnowSampleLogMax() {
        int max = PaasContext.getIntProperty("tickets.snow.samplelog.max", 2);
        if (max < 0) {
            return 0;
        }
        if (max > 5) {
            return 5;
        }
        return max;
    }

    private void logSnowTicketSamples(String label, List<Entity> tickets) {
        int size = tickets == null ? 0 : tickets.size();
        int max = getSnowSampleLogMax();
        LOG.INFO(this, "Snow sample ["+label+"]: size="+size+" max="+max);
        if (tickets == null || tickets.isEmpty() || max <= 0) {
            return;
        }
        int end = Math.min(size, max);
        for (int i = 0; i < end; i++) {
            Entity e = tickets.get(i);
            LOG.INFO(this, "Snow sample ["+label+"]["+i+"] " + summarizeSnowEntity(e));
        }
    }

    private String summarizeSnowEntity(Entity e) {
        if (e == null) {
            return "<null>";
        }
        String id = e.get(StateConstants.TICKET_ID);
        if (StringUtils.isBlank(id)) {
            id = e.get("id");
        }
        return "service="+safe(e.getService())
                +" name="+safe(e.getName())
                +" id="+safe(id)
                +" type="+safe(e.get("type"))
                +" subtype="+safe(e.get("subtype"))
                +" sysadminservice_status="+safe(e.get("sysadminservice_status"))
                +" create_timestamp="+safe(e.get("create_timestamp"))
                +" created="+safe(e.get("created"))
                +" resolved="+safe(e.get("resolved"))
                +" assignee="+safe(e.get("assignee"))
                +" assigned_group="+safe(e.get("assigned_group"))
                +" date="+safe(e.get("date"))
                +" datedue="+safe(e.get("datedue"))
                +" requested_due_date="+safe(e.get("requested_due_date"))
                +" ops_original_commit_date="+safe(e.get("ops_original_commit_date"))
                +" pendingon="+safe(e.get("pendingon"))
                +" pending_on="+safe(e.get("pending_on"))
                +" update_time="+safe(e.get("update_time"));
    }

    private String safe(String s) {
        if (s == null) {
            return "<null>";
        }
        String t = s.trim();
        if (t.length() == 0) {
            return "<blank>";
        }
        if (t.length() > 120) {
            return t.substring(0, 120) + "...";
        }
        return t;
    }

    private List<Entity> mergeTickets(List<Entity> base, List<Entity> delta, int retentionDays) {
        LinkedHashMap<String, Entity> merged = new LinkedHashMap<String, Entity>();
        int baseMergedCount = 0;
        if (base != null) {
            for (Entity e : base) {
                if (e == null) {
                    continue;
                }
                String id = e.get(StateConstants.TICKET_ID);
                String svc = e.getService();
                if (StringUtils.isBlank(id) || StringUtils.isBlank(svc)) {
                    continue;
                }
                String key = svc + "|" + id;
                if (!merged.containsKey(key)) {
                    merged.put(key, e);
                    baseMergedCount++;
                }
            }
        }
        int deltaMergedCount = 0;
        if (delta != null) {
            for (Entity e : delta) {
                if (e == null) {
                    continue;
                }
                String id = e.get(StateConstants.TICKET_ID);
                String svc = e.getService();
                if (StringUtils.isBlank(id) || StringUtils.isBlank(svc)) {
                    continue;
                }
                String key = svc + "|" + id;
                Entity existing = merged.get(key);
                if (existing == null) {
                    merged.put(key, e);
                } else {
                    merged.put(key, mergeEntity(existing, e));
                }
                deltaMergedCount++;
            }
        }
        LOG.INFO(this, "baseMergedCount>>>"+baseMergedCount+", deltaMergedCount>>>"+deltaMergedCount);
        Iterator<Map.Entry<String, Entity>> it = merged.entrySet().iterator();
        while (it.hasNext()) {
            Entity e = it.next().getValue();
            if (e == null) {
                it.remove();
                continue;
            }
            boolean resolved = "true".equalsIgnoreCase(e.get("resolved"));
            if (!resolved) {
                continue;
            }
            String created = e.get("create_timestamp");
            if (StringUtils.isBlank(created)) {
                created = e.get("created");
            }
            LOG.INFO(this, "ticket index created>>>"+created);
            if (StringUtils.isBlank(created)) {
                continue;
            }
            try {
                int days = DateUtil.daysBefore(created);
                if (days > retentionDays) {
                    it.remove();
                }
            } catch (Exception ignore) {
                // ignore
            }
        }
        return new java.util.ArrayList<Entity>(merged.values());
    }

    private Entity mergeEntity(Entity existing, Entity delta) {
        if (existing == null) {
            return delta;
        }
        if (delta == null) {
            return existing;
        }

        Entity out = existing.shallowClone();

        // Prefer delta's identity fields only when meaningful.
        String deltaName = delta.getName();
        if (StringUtils.isNotBlank(deltaName) && !"unknown".equalsIgnoreCase(deltaName)) {
            out.setName(deltaName);
        }
        String deltaType = delta.getType();
        if (StringUtils.isNotBlank(deltaType)) {
            out.setType(deltaType);
        }

        // Overlay delta attributes (does not remove existing keys).
        Map<String, String> deltaAttrs = delta.getAll();
        if (deltaAttrs != null && !deltaAttrs.isEmpty()) {
            out.putAll(deltaAttrs);
        }

        return out;
    }
}
