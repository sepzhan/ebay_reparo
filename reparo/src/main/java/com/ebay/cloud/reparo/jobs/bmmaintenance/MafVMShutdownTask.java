package com.ebay.cloud.reparo.jobs.bmmaintenance;

import net.sf.json.JSONObject;
import org.apache.commons.lang.StringUtils;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.salt.SaltManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

public class MafVMShutdownTask {

    private static final RollingTimer Task = RollingTimer.getTimer(
        "JobsManager.MafVMShutdownTask", "Salt VM_SHUTDOWN");

    public static Entity describe() {
        return DescribeUtils.describeStage("VMShutdownTask",
            Entity.SALT_SERVICE, "Call Salt api to shutdown VMs on a HV.");
    }

    public boolean execute(JobContext ctx) throws Exception {
        RollingTimer rt = Task.copy();
        final JSONObject jsonResult = ctx.getJsonResult();
        final JSONObject jsonInput = ctx.getJsonInput();
        String target = jsonInput.getString(JobConstants.NODE_SERVER);
        String fault = FaultReport.FAULT.SALT.toString();
        try {
            rt.start();
            jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_VM_SHUTDOWN);
            
            if (StringUtils.isBlank(target)) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR, 
                    "There are no target(s) available for "+target);
                return false;
            }
            
			if (jsonResult.containsKey(JobConstants.PING_MAP)) {
				PaasResponse r = null;
				boolean success = false;
				SaltManager salt = SaltManager.getInstance();
				int counter = 0;
				boolean failed = false;
				do {
					if (counter > 0) {
						Thread.sleep(SaltManager.RETRY_SEC * 1000);
					}
					counter++;
					String sjid = salt.getJobId(target, PaasContext.getProperty("salt.cmd.maf.vm.shutdown"));
					if (sjid != null) {
						Thread.sleep(PaasContext.getIntProperty("salt.vm.maf.shutdown.delay", 15) * 1000);
						r = new PaasResponse("vmShutdown", target, null, null, null);
						success = salt.checkVMShutdownStatus(r, target, sjid);
						if (r.getStatus().getStatusCode() == SaltManager.NORESPONSE) {
							failed = true;
						} else {
							break;
						}
					} else {
						failed = true;
					}
					if (failed) {
						ctx.changeJobData(JobStatusEnum.EXECUTING, "VM shutdown attempt: " + counter + ". No response received from salt job: " + sjid);
					}
				} while (counter < SaltManager.VM_SHUTDOWN_RETRIES && failed);
				
				if (!success) {
					String failureMsg = "Failure submitting VM shutdown through salt api on HV: " + target + " : "
							+ ((r != null) ? r.getStatus().getMessage() : null);
					jsonResult.put(JobConstants.REASON, fault);
					ctx.setResult(jsonResult);
					LOG.ERROR(this, failureMsg);
					ctx.changeJobData(JobStatusEnum.EXECUTING, failureMsg);
					return false;
				} else {
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Shutting down all VMs on HV gracefully through salt api.");
				}
			}
            return true;
            
        } catch (Exception xe) {
            String exMsg = "Exception submitting VM shutdown on HV: " + target;
            LOG.ERROR(this, xe, exMsg);
            jsonResult.put(JobConstants.REASON, fault);
            ctx.setResult(jsonResult);
            ctx.changeJobData(JobStatusEnum.EXECUTING, exMsg);
            return false;
        } finally {
            rt.stop();
        }
    }
    
}
