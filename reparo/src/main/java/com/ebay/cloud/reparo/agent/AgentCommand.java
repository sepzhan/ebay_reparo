package com.ebay.cloud.reparo.agent;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;

import org.apache.commons.lang.time.DurationFormatUtils;

import com.ebay.cloud.reparo.agent.client.AgentState;
import com.ebay.cloud.reparo.util.LOG;

public final class AgentCommand {
    private long m_ms;
    private int m_numThreads = 1;
    private String m_wtype;
    private List<AgentWorker> m_workers;
    private final BlockingQueue<AgentQuery> m_queue;
    private final List<AgentQuery> m_maintenance = new ArrayList<AgentQuery>();
    private final List<AgentQuery> m_targets;

    public AgentCommand(final List<AgentQuery> targets) throws Exception {
        m_targets = targets;
        if (m_targets == null || m_targets.size() == 0) {
            throw new Exception("No targets specified for agent sync.");
        }

        m_ms = System.currentTimeMillis();
        m_numThreads = Math.min(m_targets.size(), AgentManager.MAX_THREADS);
        m_queue = new ArrayBlockingQueue<AgentQuery>(m_targets.size(), true);
        for (AgentQuery q : m_targets) {
            m_queue.put(q);
        }
    }

    public final void setupStatus() throws Exception {
        m_wtype = AgentManager.STATUS;
        try {
            m_workers = new ArrayList<AgentWorker>(m_numThreads);
            for (int i = 0; i < m_numThreads; i++) {
                AgentStatus worker = new AgentStatus(m_queue, m_wtype, i);
                m_workers.add(worker);
                worker.start();
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Failure initializing agent status query...");
        }
    }

    public final void setupRestart() throws Exception {

        m_wtype = AgentManager.RESTART;
        try {
            m_workers = new ArrayList<AgentWorker>(m_numThreads);
            for (int i = 0; i < m_numThreads; i++) {
                AgentRestart worker = new AgentRestart(m_queue, m_wtype, i);
                m_workers.add(worker);
                worker.start();
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Failure restarting agent service...");
        }
    }

    public final List<AgentQuery> run() throws Exception {
        List<AgentQuery> results = new ArrayList<AgentQuery>();
        try {
            if (m_targets != null && m_targets.size() > 0) {
                for (AgentWorker worker : this.m_workers) {
                    worker.finish();
                }
                for (AgentWorker worker : this.m_workers) {
                    try {
                        worker.join();
                    } catch (InterruptedException e) {
                        // Ignore
                    }

                    results.addAll(worker.getResults());
                }

                Long ms = System.currentTimeMillis() - m_ms;
                LOG.DEBUG(this, "Agent " + m_wtype + " complete: " + m_targets.size()
                    + " in " + DurationFormatUtils.formatDurationWords(ms, true, true));
            } else {
                LOG.INFO(this, "Agent " + m_wtype + " complete: No targets.");
            }

            results.addAll(m_maintenance);
        } catch (Exception e) {
            LOG.ERROR(this, e, "Failure executing agent commands...");
        }

        return results;
    }

    private List<AgentQuery> statusResults(List<AgentQuery> status,
        List<AgentQuery> results) {
        if (status == null || status.size() == 0) {
            return null;
        }

        List<AgentQuery> retry = new ArrayList<AgentQuery>();
        for (AgentQuery q : status) {
            AgentState astate = q.getResult();
            if ((astate == null) ||
                (0 != astate.getError()) ||
                (astate.getProgress() == 100)) {
                results.add(q);
            } else if (astate.getStatus() != null) {
                q.setCommand(astate.getStatus());
                retry.add(q);
            } else {
                results.add(q);
            }
        }

        return retry;
    }

    /*
     * This can be used when the previous call returns a status message in the
     * result and you wish to wait up to waitSec for the status result.  Usage
     * is of the form:
     *      list = agentCommand.waitStatus(agentCommand.run(), 300);
     */
    public final List<AgentQuery> waitStatus(List<AgentQuery> targets, int waitSec)
        throws Exception {

        if (targets == null || targets.size() == 0) {
            return targets;
        }

        List<AgentQuery> results = new ArrayList<AgentQuery>();
        List<AgentQuery> retry = new ArrayList<AgentQuery>(targets);

        long startMsec = System.currentTimeMillis() / 1000;
        try {
            boolean done = false;
            while (!done) {

                statusResults(targets, results);
                long endMsec = System.currentTimeMillis() / 1000;
                if (endMsec - startMsec > waitSec || retry.size() == 0) {
                    done = true;
                    if (retry != null  && retry.size() > 0) {
                        results.addAll(retry);
                    }
                } else {
                    try {
                        Thread.sleep(AgentManager.WAIT_MSEC);
                    } catch (Exception e) {
                        //ignore
                    }
                }
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Failure waiting for agent status...");
        }

        return results;
    }
}
