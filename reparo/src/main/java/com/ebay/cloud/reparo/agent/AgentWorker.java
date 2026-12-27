package com.ebay.cloud.reparo.agent;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.BlockingQueue;

import com.ebay.cloud.reparo.agent.client.AgentState;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.util.LOG;


public class AgentWorker extends Thread {
    protected final BlockingQueue<AgentQuery> m_queue;
    protected final int m_id;
    protected final String m_wtype;
    private boolean m_finished = false;
    private final List<AgentQuery> m_results = new ArrayList<AgentQuery>();

    

    private static final int RETRIES = PaasContext.getIntProperty("agent.retries", 3);
    private static final long RETRY_SEC = PaasContext.getLongProperty("agent.retrySec", 5);
    private static final int RETRY_CODE = PaasContext.getIntProperty("agent.retryCode", 300);

    public AgentWorker(final BlockingQueue<AgentQuery> queue, String wtype, int id) {
        this.m_queue = queue;
        this.m_wtype = wtype;
        this.m_id = id;
        this.setDaemon(true);
        this.setPriority(Thread.NORM_PRIORITY-1);
        this.setName("AgentWorker-" + wtype + "-" + id);
    }

    public synchronized void finish() {
        this.m_finished = true;
    }
    public synchronized boolean isFinished() {
        return this.m_finished;
    }
    public List<AgentQuery> getResults() {
        return this.m_results;
    }


    public AgentState command(AgentQuery q) throws Exception {
        // Override by real worker
        return null;
    }

    public void run() {
        try {
            // Don't retry traffic disabled requests
            List<AgentQuery> retryQueue = null;
           
            boolean done = false;
            while (!done) {
                AgentQuery q = this.m_queue.poll();
                if (q == null) {
                    if (this.isFinished()) {
                        done = true;
                    } else {
                        Thread.sleep(1000);
                    }
                    continue;
                }

                query(q, retryQueue);
            }

            int retry = 1;
            while (retry < RETRIES && retryQueue != null && retryQueue.size() > 0) {
                retry++;
                try {
                    Thread.sleep(RETRY_SEC * 1000);
                } catch (Exception e) {
                    //ignore
                }

                List<AgentQuery> queryQueue = new ArrayList<AgentQuery>(retryQueue);
                retryQueue = retry < RETRIES ? new ArrayList<AgentQuery>() : null;
                for (AgentQuery q : queryQueue) {
                    query(q, retryQueue);
                }
            }
        } catch (Throwable e) {
            this.finish();
            LOG.ERROR(this, e, "Agent worker failure: " + m_wtype + "-" + m_id);
        }
    }

    private void query(AgentQuery q, List<AgentQuery> retryQueue) {
        try
        {
            AgentState astate = command(q);
            if (astate == null) {
                astate = new AgentState();
                astate.setStatus("Agent Failure");
                astate.setError(PaasStatus.ERROR);
                astate.setErrorMsg("Agent command returned null!");
            }
            
            q.setResult(astate);
            if ((retryQueue != null) && (astate.getError() == RETRY_CODE)) {
                retryQueue.add(q);
            } else {
                m_results.add(q);
            }
        } catch (Exception e) {
            // In the event of network failure or other exception, retry if possible.
            LOG.DEBUG(this, "Failed in the Agent Worker query: retry queue:"+retryQueue);
            if (retryQueue != null) {
                retryQueue.add(q);
            } else {
                AgentState astate = new AgentState();
                astate.setStatus("Agent Failure");
                astate.setError(PaasStatus.ERROR);
                astate.setErrorMsg(e.getMessage());
                q.setResult(astate);
                m_results.add(q);
            }
            LOG.WARN(this, e, "Agent Queue failure: " + q.toString());
        }
    }
}
