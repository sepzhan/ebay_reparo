package com.ebay.cloud.reparo.jobs.tasks;

import java.text.DateFormat;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.TimeZone;

import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.iaas.FaultMap;
import com.ebay.cloud.reparo.iaas.IaasFaults;
import com.ebay.cloud.reparo.ipmi.BMC;
import com.ebay.cloud.reparo.ipmi.BMCSPCIntegrationService;
import com.ebay.cloud.reparo.ipmi.BMCSPCIntegrationService.BMCOperation;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStateData;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

public class BiosBootTask {

    private static final RollingTimer Task = RollingTimer.getTimer(
            "JobsManager.BiosBoot", "BMC BIOS_BOOT");

    public static Entity describe() {
        return DescribeUtils.describeStage("BiosBootTask",
            Entity.IPMI_SERVICE,
            "Use the LOM to boot the server to BIOS for debugging.");
    }

    public boolean execute(JobContext ctx) throws Exception {
        RollingTimer rt = Task.copy();
        try {
            rt.start();

            final JobStateData jobStateData = ctx.getJobStateData();
            final JSONObject jsonResult = ctx.getJsonResult();
            final JSONObject jsonInput = ctx.getJsonInput();
            jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_BIOS_BOOT);
            jsonResult.put(JobConstants.ACTIVATE_TIME, (new Date()).getTime() / 1000);
            jsonResult.put(JobConstants.ACTIVATE_TIME_MST, getGMTTime());

            // Only a single target is expected for reboot
            final String target = jsonInput.getString(JobConstants.TARGETS);
            if (StringUtils.isBlank(target)) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR, "Asset not found");
                return false;
            }
            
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
            String bmc_ip = null;
            if (jsonInput.containsKey(JobConstants.BMC_IP)) {
                bmc_ip = jsonInput.getString(JobConstants.BMC_IP);
            }
            String rackid = jsonInput.getString(JobConstants.PARENT);
            try {
                PaasResponse r = new PaasResponse("biosBootAsset", target, null, null, null);
               
                BMC bmc = new BMC(rackid, target, manufacturer, 
                    mac, null, null, bmc_ip, null);
//                if (!bmc.bmcBiosBoot()) {
                boolean isBoot = Boolean.valueOf(BMCSPCIntegrationService.getInstance().bmcApi(bmc, BMCOperation.BMCBIOSBOOT));
                	if (!isBoot) {
                    String message = "Failure to boot asset to bios: " + target;

                    LOG.ERROR(this, message);
                    FaultMap fmap = IaasFaults.find(r.getStatus().getMessageCode());
                    FaultReport.FAULT fault = FaultReport.FAULT.MINIOS;
                    if (fmap != null) {
                        fault = fmap.getFault();
                    }
                    jsonResult.put(JobConstants.REASON, fault.toString());
                    ctx.changeJobData(JobStatusEnum.EXECUTING, message);
                    ctx.setResult(jsonResult);
                    return false;
                } else {
                    ctx.changeJobData(JobStatusEnum.EXECUTING, "Bios boot Started");
                    ctx.setResult(jsonResult);
                    return true;
                }
            } catch (Exception xe) {
                String message = "Exception occured while bios booting asset:" + target;
                LOG.ERROR(this, xe, message);
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.MINIOS.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.EXECUTING, xe, message);
                return false;
            }

        } finally {
            rt.stop();
        }
    }
    
    public String getGMTTime() {
        Date date = new Date();
        DateFormat df = new SimpleDateFormat("yyyy-MM-dd-HH-mm");
        df.setTimeZone(TimeZone.getTimeZone("GMT"));
        return df.format(date);
    }
}
