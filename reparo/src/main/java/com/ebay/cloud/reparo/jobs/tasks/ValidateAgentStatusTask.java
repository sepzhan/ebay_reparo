package com.ebay.cloud.reparo.jobs.tasks;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.agent.AgentCommand;
import com.ebay.cloud.reparo.agent.AgentManager;
import com.ebay.cloud.reparo.agent.AgentQuery;
import com.ebay.cloud.reparo.agent.client.AgentState;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateUpdate;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;


public class ValidateAgentStatusTask {

    private static final RollingTimer Task = RollingTimer.getTimer(
        "JobsManager.ValidateAgentStatusTask", "Agent task VALIDATE_AGENT_STATUS");


    public static Entity describe() {
        return DescribeUtils.describeStage("ValidateAgentStatusTask",
            Entity.AGENT_SERVICE,
            "Call Agent to verify that the service task has executed successfully. If there any faults, they are reported.");
    }

    public JobConstants.TASKSTATUS execute(JobContext ctx) throws Exception {
        RollingTimer rt = Task.copy();

        try {
            
            rt.start();

            final JSONObject jsonResult = ctx.getJsonResult();
            final JSONObject jsonInput = ctx.getJsonInput();
            int TIMEOUT = PaasContext.getIntProperty("agents.activate.timeout", 10) * 60;
            final long activateTime = Long.parseLong(jsonResult.getString(JobConstants.ACTIVATE_TIME));
            jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_VALIDATE_AGENT_STATUS);
            String instanceId = jsonInput.getString(JobConstants.INSTANCE_ID);
            String servicePath = jsonInput.getString(JobConstants.PATH);

            String target = jsonInput.getString(JobConstants.TARGETS);
            if (StringUtils.isBlank(target)) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR, "Agent service not found");
                return JobConstants.TASKSTATUS.ERROR;
            }

            if (((new Date()).getTime() / 1000) > activateTime + TIMEOUT) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.EXECUTING, "Timeout Waiting for the service to activate");
                LOG.ERROR(this, "Agent service restart timed out: " + ctx.getJobId());
                return JobConstants.TASKSTATUS.TIMEOUT;
            }

            final String uuid = jsonResult.getString(JobConstants.UUID);
            if (StringUtils.isBlank(uuid)) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR, "No Agent UUID found");
                return JobConstants.TASKSTATUS.ERROR;
            }

            boolean jobcompleted = false;
            try {
                PaasResponse r = new PaasResponse("agentResponse", null, null, null, null);
                List<AgentQuery> targetlist = new ArrayList<AgentQuery>();
                AgentQuery agentQuery = new AgentQuery(uuid, instanceId, servicePath, target);
                targetlist.add(agentQuery);
                AgentCommand command = new AgentCommand(targetlist);
                command.setupStatus();
                for (AgentQuery q : command.run()) {
                    AgentState validateState = q.getResult();
                    if (0 != validateState.getError()) {
                        String message = "Agent status validation failed for " + target +
                            " : " + validateState.getErrorMsg();
                        jsonResult.put(JobConstants.REASON, FaultReport.FAULT.AGENT.toString());
                        ctx.setResult(jsonResult);
                        ctx.changeJobData(JobStatusEnum.ERROR, message);
                        return JobConstants.TASKSTATUS.ERROR;
                    } else if (validateState.getProgress() == AgentManager.IN_PROGRESS) {
                        ctx.changeJobData(JobStatusEnum.EXECUTING, "Agent task completed");
                        jobcompleted = true;
                    }
                }

            } catch (Exception xe) {
                String validateJobMsg = "Agent task failed with Exception:" + xe.getMessage();
                LOG.ERROR(this, validateJobMsg+":"+target);
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.EXECUTING, xe, 
                    "Agent task exception occured on target: "+target);
                return JobConstants.TASKSTATUS.ERROR;
            }
            
            if (jobcompleted) {
                ctx.setResult(jsonResult);
                return JobConstants.TASKSTATUS.COMPLETED; 
            } else {
                ctx.setResult(jsonResult);
                return JobConstants.TASKSTATUS.IN_FLIGHT;
            }
        } finally {
            rt.stop();
        }
    }
}
