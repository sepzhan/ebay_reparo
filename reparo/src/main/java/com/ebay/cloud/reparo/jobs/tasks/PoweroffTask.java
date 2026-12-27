package com.ebay.cloud.reparo.jobs.tasks;

import net.sf.json.JSONObject;

import java.util.List;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.db.alerts.Alert;
import com.ebay.cloud.reparo.db.alerts.AlertAccess;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.ipmi.BMC;
import com.ebay.cloud.reparo.ipmi.BMCPowerOperationService;
import com.ebay.cloud.reparo.ipmi.BMCPowerOperationService.PowerOperationMethod;
import com.ebay.cloud.reparo.ipmi.BMCPowerOperationService.PowerOperationResult;
import com.ebay.cloud.reparo.ipmi.BMCSPCIntegrationService.BMCOperation;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.JobUtil;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStateData;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.snow.SnowClient;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.stateserver.StateUpdate;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;

public class PoweroffTask {
    private static final RollingTimer Task = RollingTimer.getTimer(
        "JobsManager.poweroff", "POWEROFF_SERVER");
    private static final int LOCAL_IPMI_POWER_OFF_TIMEOUT = 15;
    private static final int LOCAL_IPMI_POWER_OFF_RETRY = 2;

    public static Entity describe() {
        return DescribeUtils.describeStage("PoweroffTask",
            Entity.IPMI_SERVICE,
            "Call local IPMI command first, then BMC SPC integration to power off the asset.");
    }

    public boolean execute(JobContext ctx) throws Exception {
        RollingTimer rt = Task.copy();
        try {
            rt.start();
            final JobStateData jobStateData = ctx.getJobStateData();
            final JSONObject jsonResult = ctx.getJsonResult();
            final JSONObject jsonInput = ctx.getJsonInput();
			final boolean needDualWrite = jsonResult.containsKey(JobConstants.SDDZ_DUALWRITE)
					&& jsonResult.getBoolean(JobConstants.SDDZ_DUALWRITE);
            
            jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_POWEROFF);
            jsonResult.put(JobConstants.JOB_TYPE, "Poweroff");
            jsonResult.put(JobConstants.REMEDIATE_C3_HYPERVISOR_OPERATION, "power off hypervisor");
            jsonResult.put(JobConstants.REMEDIATE_C3_HYPERVISOR_EXCEPTION_NOTIFY, true);
            
            final String target = jsonInput.getString(JobConstants.TARGETS);
            if (StringUtils.isBlank(target)) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR, 
                    "There are no server(s) available to be powered off");
                return false;
            }

            String rackid = jsonInput.getString(JobConstants.PARENT);
            String mac = null;
            if (jsonInput.containsKey(JobConstants.MAC)) {
                mac = jsonInput.getString(JobConstants.MAC);
            }
            if(jsonResult.containsKey(StateConstants.NEW_LOM_MAC) && StringUtils.isNotBlank(jsonResult.getString(StateConstants.NEW_LOM_MAC))){
            	mac = jsonResult.getString(StateConstants.NEW_LOM_MAC);
            }
            String manufacturer = null;
            if (jsonInput.containsKey(JobConstants.MANUFACTURER)) {
                manufacturer = jsonInput.getString(JobConstants.MANUFACTURER);
            }
            String bmcip = null;
            if (jsonInput.containsKey(JobConstants.BMC_IP)) {
                bmcip = jsonInput.getString(JobConstants.BMC_IP);
            }
            String fqdn = jsonInput.containsKey(JobConstants.FQDN) ? jsonInput.getString(JobConstants.FQDN) : 
                (jsonResult.containsKey(JobConstants.FQDN) ? jsonResult.getString(JobConstants.FQDN) : target);
            
            String ip = jsonInput.containsKey(JobConstants.NODE_SERVER_IP) ? jsonInput.getString(JobConstants.NODE_SERVER_IP) :
                (jsonResult.containsKey(JobConstants.NODE_SERVER_IP) ? jsonResult.getString(JobConstants.NODE_SERVER_IP) : fqdn);

            //Retrieveing ip if it is an FQDN.
            if ((ip == null || !Validator.isIPAddress(ip) ) && fqdn.contains("ebay.com")) {
            	EntityResult ipResult = StateServer.getInstance().getIPFromFQDN(fqdn);
                if (ipResult == null || ipResult.getTotalNum() == 0) {
                	ctx.changeJobData(JobStatusEnum.ERROR, "Unable to retrieve ip from FQDN.");
                	return false;
                }
                ip = ipResult.getFirst().getName();
            }
            boolean skipPingCheck = jsonInput.containsKey(JobConstants.REBOOT_SKIP_PINGCHECK);
            boolean graceful = jsonInput.containsKey(JobConstants.GRACEFUL);
            boolean pingable = false;
            if(!skipPingCheck)
            	pingable = NetworkUtil.ping(ip);
			if (!pingable) {
                BMC bmc = new BMC(rackid, target, manufacturer, mac, null, null, bmcip, null);
                String lomIP = jsonResult.containsKey(StateConstants.NEW_LOM_IP)
                        ? jsonResult.getString(StateConstants.NEW_LOM_IP) : null;
                if (StringUtils.isNotBlank(lomIP)) {
                    bmc.setLomIp(lomIP);
                } else {
                    lomIP = jsonInput.containsKey(StateConstants.NEW_LOM_IP)
                            ? jsonInput.getString(StateConstants.NEW_LOM_IP) : null;
                    if (StringUtils.isNotBlank(lomIP)) {
                        bmc.setLomIp(lomIP);
                    }
                }

                BMCOperation operation = graceful ? BMCOperation.BMCREBOOT : BMCOperation.BMCPOWEROFF;
                PowerOperationResult powerOffResult = BMCPowerOperationService.getInstance().performPowerOperation(
                        bmc, operation, LOCAL_IPMI_POWER_OFF_TIMEOUT, LOCAL_IPMI_POWER_OFF_RETRY);
                LOG.INFO(this, String.format("Power off result for %s: success=%s, method=%s, commandAccepted=%s, stateVerified=%s",
                        target, powerOffResult.isSuccess(), powerOffResult.getMethod(),
                        powerOffResult.isPowerCommandAccepted(), powerOffResult.isPowerStateVerified()));

                if (powerOffResult.isSuccess()) {
                    if (PowerOperationMethod.BMC_SPC_INTEGRATION.equals(powerOffResult.getMethod())
                            && powerOffResult.isPowerCommandAccepted()) {
                        if(!graceful) {
                            ctx.changeJobData(JobStatusEnum.EXECUTING, "Start to power off the server");
                        } else {
                            ctx.changeJobData(JobStatusEnum.EXECUTING, "Start to gracefully power off the server");
                        }
                        ctx.setResult(jsonResult);
                    }

                    if (powerOffResult.isPowerStateVerified()) {
                        ctx.changeJobData(JobStatusEnum.EXECUTING, "Powered off the server successfully");
                        ctx.setResult(jsonResult);
                        String assetid = null;
                        if (Validator.isFQDN(target)) {
                            EntityResult result = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(), "server:" + target, 1, false);
                            if (result.getTotalNum() == 1) {
                                Entity nodeserver = result.getSingle();
                                assetid = nodeserver.get(StateConstants.ASSETID);
                            }
                        } else {
                            assetid = target;
                        }

                        if(!graceful) {
                            try {
                                if(Validator.isAsset(target)) {
                                    String ns = StateServer.getInstance().getNodeServer(target, StateServer.SOURCE.DEFAULT);
                                    if(StringUtils.isBlank(ns)) {
                                        List<Entity> entities = SnowClient.getService().queryWCStateById(target);
                                        if(entities!=null && entities.size()>0) {
                                            String state = entities.get(0).get("x_ebay_dc_asset_u_capacity_state");
                                            if(StringUtils.isBlank(state) || StringUtils.equalsIgnoreCase(state, "Warm Cache") || StringUtils.equalsIgnoreCase(state, "WarmCache")) {
                                                String requester = StringUtils.isNotBlank(ctx.getJobStateData().getOwner()) ? ctx.getJobStateData().getOwner() : "PoweroffTask";
                                                requester = JobUtil.getRequesterWithJobSource(requester, ctx);
                                                String updateReason = "requester: " + requester + "; reason: Set ColdCache after successful poweroff";
                                                SnowClient.getService().updateWCState(target, "ColdCache", null, updateReason);
                                                ctx.changeJobData(JobStatusEnum.EXECUTING, "Updated capacity state from "+StringUtils.defaultIfBlank(state, "N/A")+" to ColdCache");
                                            }else {
                                                ctx.changeJobData(JobStatusEnum.EXECUTING, "Skip updating capacity state to ColdCache as current value is "+state);
                                            }
                                        }
                                    }
                                }
                            } catch (Exception e) {}
                        }
                        StateUpdate.setPowerStatus(assetid, StateServerUtil.POWERSTATUS.off.toString(), ctx.getJobStateData().getOwner(), "Power status changed by "+ctx.getJobStateData().getOwner());
                        if (needDualWrite) {
                            try {
                                StateUpdate.sddzSetPowerStatus(assetid, StateServerUtil.POWERSTATUS.off.toString(), ctx.getJobStateData().getOwner(), "Power status changed by "+ctx.getJobStateData().getOwner());
                            } catch (Exception e) {
                                LOG.ERROR(this, e, "sddz power status update failed for asset " + assetid);
                            }
                        }
                        return true;
                    }
                }

				jsonResult.put(JobConstants.REASON, FaultReport.FAULT.IPMI.toString());
				ctx.setResult(jsonResult);
				ctx.changeJobData(JobStatusEnum.EXECUTING, "Failure powering off the server");
				return false;
			} else {
				ctx.setResult(jsonResult);
				ctx.changeJobData(JobStatusEnum.EXECUTING, "Hypervisor: "+ fqdn + " self-recovered before reboot, skipping reboot.");
				Alert alert = AlertAccess.getLatestAlertByGroupAndTarget("Hypervisor", fqdn, "ACCEPTED");
				if (alert != null) {
					AlertAccess.update(alert.getAlertId(), "DECLINED");
					ctx.changeJobData(JobStatusEnum.COMPLETED, "Updated the record in DB to Declined.");
				} else {
					ctx.changeJobData(JobStatusEnum.COMPLETED, "No alert found, skipping update.");
				}
				return true;
			}
        } finally {
            rt.stop();
        }
    }
}
