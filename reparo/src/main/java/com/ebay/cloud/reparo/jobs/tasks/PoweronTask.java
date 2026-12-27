package com.ebay.cloud.reparo.jobs.tasks;

import net.sf.json.JSONObject;

import java.util.List;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.ipmi.BMCPowerOperationService;
import com.ebay.cloud.reparo.ipmi.BMCPowerOperationService.PowerOperationMethod;
import com.ebay.cloud.reparo.ipmi.BMCPowerOperationService.PowerOperationResult;
import com.ebay.cloud.reparo.ipmi.BMCSPCIntegrationService.BMCOperation;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.JobUtil;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.snow.SnowClient;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.stateserver.StateUpdate;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

public class PoweronTask {
    private static final RollingTimer Task = RollingTimer.getTimer(
        "JobsManager.poweron", "POWERON_SERVER");
    private static final int LOCAL_IPMI_POWER_ON_TIMEOUT = 15;
    private static final int LOCAL_IPMI_POWER_ON_RETRY = 2;

    public static Entity describe() {
        return DescribeUtils.describeStage("PoweronTask",
            Entity.IPMI_SERVICE,
            "Call local IPMI command first, then BMC SPC integration to power on the asset.");
    }

    public boolean execute(JobContext ctx) throws Exception {
        RollingTimer rt = Task.copy();
        try {
            rt.start();
            final JSONObject jsonResult = ctx.getJsonResult();
            final JSONObject jsonInput = ctx.getJsonInput();
            final boolean needDualWrite = jsonResult.containsKey(JobConstants.SDDZ_DUALWRITE)
                    && jsonResult.getBoolean(JobConstants.SDDZ_DUALWRITE);
            jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_POWERON);
            jsonResult.put(JobConstants.JOB_TYPE, "Poweron");
            jsonResult.put(JobConstants.REMEDIATE_C3_HYPERVISOR_OPERATION, "power on");
            jsonResult.put(JobConstants.REMEDIATE_C3_HYPERVISOR_EXCEPTION_NOTIFY, true);
            
            final String target = jsonInput.getString(JobConstants.TARGETS);
            if (StringUtils.isBlank(target)) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR, 
                    "There are no server(s) available to be powered on");
                return false;
            }

            String assetId = target;
            if (Validator.isFQDN(target) || Validator.isIPAddress(target)) {
                String foundAssetId = StateServer.getInstance().findAsset(target);
                if (StringUtils.isNotBlank(foundAssetId)) {
                    assetId = foundAssetId;
                }
            }

            PowerOperationResult powerOnResult = BMCPowerOperationService.getInstance().performPowerOperation(assetId,
                    BMCOperation.BMCPOWERON, LOCAL_IPMI_POWER_ON_TIMEOUT, LOCAL_IPMI_POWER_ON_RETRY);

            if (powerOnResult.isSuccess()) {
                if (PowerOperationMethod.BMC_SPC_INTEGRATION.equals(powerOnResult.getMethod())
                        && powerOnResult.isPowerCommandAccepted()) {
                    ctx.changeJobData(JobStatusEnum.EXECUTING, "Start to power on the server");
                    ctx.setResult(jsonResult);
                }
                if (powerOnResult.isPowerStateVerified()) {
                    ctx.changeJobData(JobStatusEnum.EXECUTING, "Powered on the server successfully");
                    if (PowerOperationMethod.BMC_SPC_INTEGRATION.equals(powerOnResult.getMethod())) {
                        ctx.setResult(jsonResult);
                    }
                    if (PowerOperationMethod.LOCAL_IPMI_COMMAND.equals(powerOnResult.getMethod())) {
                        try {
                            updatePowerOnState(target, ctx, needDualWrite, true);
                        } catch (Exception ignore) {
                        }
                    } else {
                        updatePowerOnState(target, ctx, needDualWrite, true);
                    }
                }
                return true;
            }

            jsonResult.put(JobConstants.REASON, FaultReport.FAULT.IPMI.toString());
            ctx.setResult(jsonResult);
            ctx.changeJobData(JobStatusEnum.EXECUTING,
                    "Failure powering on the server");
            return false;
        } finally {
            rt.stop();
        }
    }

    private void updatePowerOnState(String target, JobContext ctx, boolean needDualWrite, boolean updateWarmCache)
            throws Exception {
        String assetid = null;
        if (Validator.isFQDN(target)) {
            EntityResult result = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(),
                    "server:" + target, 1, false);
            if (result.getTotalNum() == 1) {
                Entity nodeserver = result.getSingle();
                assetid = nodeserver.get(StateConstants.ASSETID);
            }
        } else {
            assetid = target;
            if (updateWarmCache) {
                String ns = null;
                try {
                    ns = StateServer.getInstance().getNodeServer(assetid, StateServer.SOURCE.DEFAULT);
                    if (StringUtils.isBlank(ns)) {
                        List<Entity> entities = SnowClient.getService().queryWCStateById(assetid);
                        if (entities != null && entities.size() > 0) {
                            String state = entities.get(0).get("x_ebay_dc_asset_u_capacity_state");
                            if (StringUtils.equalsIgnoreCase(state, "ColdCache")
                                    || StringUtils.equalsIgnoreCase(state, "Cold Cache")) {
                                String requester = StringUtils.isNotBlank(ctx.getJobStateData().getOwner()) ? ctx.getJobStateData().getOwner() : "PoweronTask";
								requester = JobUtil.getRequesterWithJobSource(requester, ctx);
                                String updateReason = "requester: " + requester + "; reason: Set WarmCache after successful poweron";
                                SnowClient.getService().updateWCState(assetid, "WarmCache", null, updateReason);
                                ctx.changeJobData(JobStatusEnum.EXECUTING, "Updated capacity state from ColdCache to WarmCache");                                
                            }else {
                            	ctx.changeJobData(JobStatusEnum.EXECUTING, "Skip updating capacity state as already in WarmCache");
                            }
                        }
                    }
                } catch (Exception e) {
                }
            }
        }
        StateUpdate.setPowerStatus(assetid, StateServerUtil.POWERSTATUS.on.toString(),
                ctx.getJobStateData().getOwner(), "Power status changed by " + ctx.getJobStateData().getOwner());
        if (needDualWrite) {
            try {
                StateUpdate.sddzSetPowerStatus(assetid, StateServerUtil.POWERSTATUS.on.toString(),
                        ctx.getJobStateData().getOwner(),
                        "Power status changed by " + ctx.getJobStateData().getOwner());
            } catch (Exception e) {
                LOG.ERROR(this, e, "sddz power status update failed for asset " + assetid);
            }
        }
    }
}
