package com.ebay.cloud.reparo.agent;

import java.util.concurrent.BlockingQueue;

import com.ebay.cloud.reparo.agent.client.AgentClient;
import com.ebay.cloud.reparo.agent.client.AgentState;
import com.ebay.cloud.reparo.util.LOG;

public class AgentStatus extends AgentWorker {
    public AgentStatus(final BlockingQueue<AgentQuery> queue, String wtype, int id) {
        super(queue, wtype, id);
    }

    public AgentState command(AgentQuery q) throws Exception {
        AgentClient client = AgentManager.getInstance().getClient(q.getScheme(), q.getHost(),
            q.getPort());
        try {
            return client.getStatus(q.getCommand());
        } catch (Exception ce) {
            // Try to get the status at least twice
            LOG.ERROR(this, ce, "Failure getting agent status: " + q.toString() + 
                " (retrying)");
            try {
                Thread.sleep(5000);
            } catch (Exception e) {
                //ignore
            }
            return client.getStatus(q.getCommand());
        }
    }
}
