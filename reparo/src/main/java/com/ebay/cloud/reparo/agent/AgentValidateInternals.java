package com.ebay.cloud.reparo.agent;

import java.util.concurrent.BlockingQueue;

import com.ebay.cloud.reparo.agent.client.AgentState;
import com.ebay.cloud.reparo.api.data.PaasStatus;

public class AgentValidateInternals extends AgentWorker
{
    // This uses VI page of the agent to verify it's up
    public AgentValidateInternals(final BlockingQueue<AgentQuery> queue, String wtype, int id) {
        super(queue, wtype, id);
    }

    public AgentState command(AgentQuery q) throws Exception {
        AgentState astate = new AgentState();
        String url = q.getScheme() + "://" + q.getHost() + ":" + q.getPort() + AgentManager.AGENT_VI;
        try {
            if (!AgentManager.getInstance().pingURL(url)) {
                astate.setError(PaasStatus.ERROR);
                astate.setErrorMsg("Failure validating internals: " + url);
            } else {
                astate.setError(0);
                astate.setStatus("ValidateInternals is UP");
            }
        } catch (Exception e) {
            astate.setError(PaasStatus.ERROR);
            astate.setErrorMsg("Failure validating internals: " + url + " - " + e.getMessage());
        }
        return astate;
    }
}
