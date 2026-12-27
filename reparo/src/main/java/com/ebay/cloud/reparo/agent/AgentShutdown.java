package com.ebay.cloud.reparo.agent;

import java.util.concurrent.BlockingQueue;

import com.ebay.cloud.reparo.agent.client.AgentClient;
import com.ebay.cloud.reparo.agent.client.AgentState;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;

public class AgentShutdown extends AgentWorker
{
    public AgentShutdown(final BlockingQueue<AgentQuery> queue, String wtype, int id) {
        super(queue, wtype, id);
    }

    public AgentState command(AgentQuery q) throws Exception {
        StringBuilder buf = new StringBuilder();
        if (!AgentManager.getInstance().portActive(q.getHost(), q.getPort(), buf)) {
            AgentState astate = new AgentState();
            astate.setStatus("Agent Down");
            astate.setError(PaasStatus.ERROR);
            astate.setErrorMsg(buf.toString());
            return astate;
        } else {
            AgentClient client = AgentManager.getInstance().getClient(q.getScheme(), 
                q.getHost(), q.getPort());
            return client.restart(q.getServicePath().replace('/','.'));
        }
    }
}
