package com.ebay.cloud.reparo.jobs.tasks;

import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.util.NetworkUtil.OpType;

public class SyncCMSTask {

    private static final RollingTimer Task = RollingTimer.getTimer(
        "JobsManager.SyncCMS", "Kickoff cms sync script");

    public static Entity describe() {
        return DescribeUtils.describeStage("SyncCMSTask", 
            Entity.CMS_SERVICE,
            "Call the CMS Sync script to sync data from ODB to CMS");
    }

    public boolean execute(JobContext ctx, boolean isUnregister) throws Exception {

        RollingTimer rt = Task.copy();
        final JSONObject jsonResult = ctx.getJsonResult();
        final JSONObject jsonInput = ctx.getJsonInput();
        try {
            rt.start();
            
            if (!PaasContext.getBooleanProperty("cms.job.sync", false)) {
                return true;
            }
            jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_CMSSYNC);
            
            final String target = jsonInput.getString(JobConstants.TARGETS);
            if (StringUtils.isBlank(target)) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR, 
                    "Asset not found");
                return false;
            }
            
            EntityResult assetER = StateServer.getInstance().asset(jsonInput.getString(JobConstants.PARENT), target, SOURCE.DEFAULT);
            Entity asset = assetER.getSingle();
            if (!asset.contains(StateConstants.SERIAL)) {
                ctx.changeJobData(JobStatusEnum.SUBMITTED, 
                    "Skipping cms sync. Asset serial not available");
                ctx.setResult(jsonResult);
                return true;
            }
            final String assetSerial = asset.get(StateConstants.SERIAL);
            String api = "offboard";
            if (!isUnregister) {
                api = "redoTransfer";
            }
            try {
                String url = PaasContext.getProperty("cms.sync.url", 
                        "http://lvs2b1c-9824.stratus.lvs.ebay.com:8090/OnboardingWar/onboarding/servers/") + 
                        assetSerial + "/actions/"+api;
                LOG.DEBUG(this, "url:::::::::::::::::::::::::::::"+url);
                NetworkUtil.perform(url, null,
                        OpType.POST, null, null, null, null,
                        null, NetworkUtil.IAAS_TIMEOUT, true);
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.EXECUTING, 
                    "CMS Sync invoked.");
                return true;
            } catch (Exception xe) {
                String msg = "Error invoking cms sync " + target;
                LOG.ERROR(this, xe, msg);
                ctx.changeJobData(JobStatusEnum.EXECUTING, xe, msg);
            }
            return false;
        } catch (Exception e) {
            LOG.ERROR(this, e, "Error invoking cms sync ");
            ctx.changeJobData(JobStatusEnum.EXECUTING, e,
                "Error invoking cms sync");
            return false;
        } finally {
            rt.stop();
        }
    }
}
