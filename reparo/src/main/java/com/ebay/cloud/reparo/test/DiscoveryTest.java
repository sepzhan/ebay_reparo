package com.ebay.cloud.reparo.test;

import java.util.List;

import org.junit.Test;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.util.DiscoveryUtil;

/**
 * Discovery test class. 
 */
public class DiscoveryTest {
	private static final TestManager s_tm = TestManager.getInstance();
	
	@Test
	public void agentStatusTest() throws Exception {
		s_tm.addStatus("Discovery Test starting ...");
		EntityResult rr = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(), "server*", 1000, true);
		if (rr != null && rr.getTotalNum() > 0) {
			List<Entity> list = rr.getResult();
			for (Entity en : list) {
				String name = en.get("_name");
				en.set("agent_status_uri", "https://" + name + ":12020/agent/ValidateInternals");
			}
			long start = System.currentTimeMillis();
			DiscoveryUtil.getDetails("agentStatus", list, 
                PaasContext.getIntProperty("discovery.batch.maxSec", 3600));
			DiscoveryUtil.getDetails("sshStatus", list, 
                PaasContext.getIntProperty("discovery.batch.maxSec", 3600));
            int agentNone = 0;
            int agentOk = 0;
            int agentDown = 0;
            int agentOS = 0;
            int sshRoot = 0;
            int sshFailed = 0;
            int sshDown = 0;
            for (Entity en : list) {
                if (en.contains("os")) {
                    agentOS++;
                }  
                if (en.contains("ssh_status")) {
                    if ("root".equals(en.get("ssh_status"))) {
                        sshRoot++;
                    } else if ("Login failed".equals(en.get("ssh_status"))) {
                        sshFailed++;
                    } else if ("Server down".equals(en.get("ssh_status"))) {
                        sshDown++;
                    }
                }
                if (FaultReport.STATUS.OK.toString().equals(en.get(StateConstants.AGENTSTATUS))) {
                    agentOk++;
                } else if (FaultReport.STATUS.DOWN.toString().equals(en.get(StateConstants.AGENTSTATUS))) {
                    agentDown++;
                } else {
                    agentNone++;
                }
            }
			long now = System.currentTimeMillis();
			s_tm.addStatus(" ... Agents OK: " + agentOk);
			s_tm.addStatus(" ... Agents OS Found: " + agentOS);
			s_tm.addStatus(" ... Agents DOWN: " + agentDown);
            if (agentNone > 0) {
			    s_tm.addStatus(" ... Agents w/o response: " + agentNone);
            }
			s_tm.addStatus(" ... SSH Root: " + sshRoot);
			s_tm.addStatus(" ... SSH Down: " + sshDown);
			s_tm.addStatus(" ... SSH Failed: " + sshFailed);
			s_tm.addStatus(" ... Time to get ssh and agent status on " + list.size() + 
                " servers = " + ((now - start) / 1000) + " seconds");
			s_tm.addStatus(" ... Expected time is 120 seconds or less");
		}
		s_tm.addStatus(" &rarr; DONE");
	}
}
