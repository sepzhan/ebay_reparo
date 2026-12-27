package com.ebay.cloud.reparo.jobs.tasks;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.agent.AgentCommand;
import com.ebay.cloud.reparo.agent.AgentQuery;
import com.ebay.cloud.reparo.agent.client.AgentState;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.irc.IRCManager;
import com.ebay.cloud.reparo.irc.IRCUtil;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStateData;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

public class RestartServiceTask {

    private static final RollingTimer Task = RollingTimer.getTimer(
        "JobsManager.RestartService", "Agent RESTART_SERVICE");

    public static Entity describe() {
        return DescribeUtils.describeStage("RestartServiceTask",
            Entity.AGENT_SERVICE,
            "Use the cronus agent to restart the service on the server.");
    }

    public boolean execute(JobContext ctx) throws Exception {
        RollingTimer rt = Task.copy();
        boolean ircEnabled = PaasContext.getBooleanProperty("irc.enable", false);
        try {
            rt.start();

            final JobStateData jobStateData = ctx.getJobStateData();
            final JSONObject jsonResult = ctx.getJsonResult();
            final JSONObject jsonInput = ctx.getJsonInput();
            jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_RESTART_SERVICE);
            jsonResult.put(JobConstants.ACTIVATE_TIME, (new Date()).getTime() / 1000);
            String instanceId = jsonInput.getString(JobConstants.INSTANCE_ID);
            String servicePath = jsonInput.getString(JobConstants.PATH);

            // Only a single target is expected for service restart
            String target = jsonInput.getString(JobConstants.TARGETS);
            if (StringUtils.isBlank(target)) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR, 
                    "There are no server(s) available to be restarted");
                return false;
            }

            boolean ircSent = false;
            if (ircEnabled && ctx.isApplicableCOS()) {
                ircSent = IRCManager.getInstance().sendMessage("Restarting " + 
                    IRCUtil.formatRestartServiceMessage(ctx.getJobStateData().getOwner(), 
                    target, ctx.getJobId().toString()));
            }
            
            try {
                PaasResponse r = new PaasResponse("restartService", target, null, null, null);
                List<AgentQuery> targetlist = new ArrayList<AgentQuery>();
                AgentQuery agentQuery = new AgentQuery("agentRestart", instanceId, 
                    servicePath, target);
                targetlist.add(agentQuery);
                AgentCommand command = new AgentCommand(targetlist);
                command.setupRestart();
                for (AgentQuery q : command.run()) {
                    AgentState restartState = q.getResult();
                    if (0 != restartState.getError()) {
                        String message = "Agent restart failed for " + target + 
                            " : " + restartState.getErrorMsg();
                        jsonResult.put(JobConstants.REASON, FaultReport.FAULT.AGENT.toString());
                        ctx.setResult(jsonResult);
                        ctx.changeJobData(JobStatusEnum.ERROR, message);
                        return false;
                    } else if (restartState.getStatus() != null) {
                        jsonResult.put(JobConstants.UUID, restartState.getStatus());
                        String message = "Agent service restarting on " + target;
                        ctx.setResult(jsonResult);
                        ctx.changeJobData(JobStatusEnum.EXECUTING, message);
                    } else {
                        String message = "Agent service restart failed on " + target + 
                            ", no error/response from agent.";
                        ctx.setResult(jsonResult);
                        ctx.changeJobData(JobStatusEnum.ERROR, message);
                        return false;
                    }
                }
            } catch (Exception xe) {
                String restartMsg = "Failure restarting service on '" + target;
                LOG.ERROR(this, xe, restartMsg);
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.EXECUTING, xe, restartMsg);
                return false;
            }

            ctx.setResult(jsonResult);
            ctx.changeJobData(JobStatusEnum.EXECUTING, 
                "Service restart initiated, irc message is " + (ircSent ? "" : "not ") + "sent.");
            return true;
        } finally {
            rt.stop();
        }
    }
}
