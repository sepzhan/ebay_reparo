package com.ebay.cloud.reparo.jobs.tasks;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.ipmi.BMC;
import com.ebay.cloud.reparo.ipmi.BMCSPCIntegrationService;
import com.ebay.cloud.reparo.ipmi.BMCSPCIntegrationService.BMCOperation;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

import net.sf.json.JSONObject;

public class PowerStatusTask {
    public enum POWERSTATUS{
        ON,
        OFF,
        UNKNOWN
    }
    private static final RollingTimer Task = RollingTimer.getTimer(
            "JobsManager.powerstatus", "POWERSTATUS_SERVER");

        public static Entity describe() {
            return DescribeUtils.describeStage("PowerstatusTask",
                Entity.IPMI_SERVICE,
                "Call local IPMI command first, then BMC SPC integration to get the asset power status.");
        }

        public POWERSTATUS execute(JobContext ctx) throws Exception {
            RollingTimer rt = Task.copy();
            try {
                rt.start();
                final JSONObject jsonResult = ctx.getJsonResult();
                final JSONObject jsonInput = ctx.getJsonInput();
                
                final String target = jsonInput.getString(JobConstants.TARGETS);
                if (StringUtils.isBlank(target)) {
                    jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                    ctx.setResult(jsonResult);
                    ctx.changeJobData(JobStatusEnum.ERROR, 
                        "There are no server(s) available to get power status");
                    return POWERSTATUS.UNKNOWN;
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
                
                
                BMC bmc = new BMC(rackid, target, manufacturer, mac, null, null, bmcip, null);
                String lomIP = jsonResult.containsKey(StateConstants.NEW_LOM_IP)
                        ? jsonResult.getString(StateConstants.NEW_LOM_IP)
                        : null;
                if (StringUtils.isBlank(lomIP) && jsonInput.containsKey(StateConstants.NEW_LOM_IP)) {
                    lomIP = jsonInput.getString(StateConstants.NEW_LOM_IP);
                }
                if (StringUtils.isNotBlank(lomIP)) {
                    bmc.setLomIp(lomIP);
                }

                com.ebay.cloud.reparo.ipmi.BMCPowerOperationService.PowerOperationResult statusResult =
                        com.ebay.cloud.reparo.ipmi.BMCPowerOperationService.getInstance().performPowerOperation(
                        bmc, BMCOperation.BMCSTATUS, 15, 2);
                String powerStatus = statusResult.getPowerStatus();

                if (StringUtils.equalsIgnoreCase(powerStatus, "on")) {
                    ctx.changeJobData(JobStatusEnum.EXECUTING, "Verify power status is on.");
                    ctx.setResult(jsonResult);
                    return POWERSTATUS.ON;
                } else if (StringUtils.equalsIgnoreCase(powerStatus, "off")) {
                    ctx.changeJobData(JobStatusEnum.EXECUTING, "Verify power status is off.");
                    ctx.setResult(jsonResult);
                    return POWERSTATUS.OFF;
                }

                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.IPMI.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.EXECUTING, 
                        "Failure get power status on the server");
                return POWERSTATUS.UNKNOWN;
            } finally {
                rt.stop();
            }
        }
}
