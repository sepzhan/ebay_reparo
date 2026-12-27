package com.ebay.cloud.reparo.jobs.tasks;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.agent.AgentManager;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStateData;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

public class TrafficDisableTask {

    private static final RollingTimer Task = RollingTimer.getTimer(
        "JobsManager.TrafficDisable", "Raptor/V3 Traffic disable");

    public static Entity describe() {
        return DescribeUtils.describeStage("RestartServiceTask",
            Entity.HEALTH_SERVICE,
            "Attempt to diable traffic via raptor/ebox: " +
            AgentManager.VI_PORT + AgentManager.VI_DISABLE);

    }

    public boolean execute(JobContext ctx) throws Exception {
        RollingTimer rt = Task.copy();
        try {
            rt.start();
            final JobStateData jobStateData = ctx.getJobStateData();
            final JSONObject jsonResult = ctx.getJsonResult();
            final JSONObject jsonInput = ctx.getJsonInput();
            jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_TRAFFIC_DISABLE);

            // Only a single target is expected for service restart
            String target = jsonInput.getString(JobConstants.TARGETS);
            if (StringUtils.isBlank(target)) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR, 
                    "There are no server(s) available to be restarted");
                return false;
            }

            String url = "http://" + target + ":" + 
                AgentManager.VI_PORT + AgentManager.VI_DISABLE;
            try {
                if (!AgentManager.getInstance().pingURL(url)) {
                    ctx.changeJobData(JobStatusEnum.EXECUTING, 
                        "Service traffic disable failed (ignoring): " + url);
                } else { 
                    ctx.changeJobData(JobStatusEnum.EXECUTING, 
                        "Service traffic disable succeeded: " + url);
                }
            } catch (Exception xe) {
                String msg = "Failure disabling service traffic: " + url;
                LOG.ERROR(this, xe, msg);
                ctx.changeJobData(JobStatusEnum.EXECUTING, xe, msg);
            }

            ctx.setResult(jsonResult);
            return true;
        } finally {
            rt.stop();
        }
    }
}
