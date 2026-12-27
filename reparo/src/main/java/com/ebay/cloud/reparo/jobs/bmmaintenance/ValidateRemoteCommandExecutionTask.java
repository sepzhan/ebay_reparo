package com.ebay.cloud.reparo.jobs.bmmaintenance;

import java.util.Date;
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

public class ValidateRemoteCommandExecutionTask {

	//public static String type = null;

    private static final RollingTimer Task = RollingTimer.getTimer("ValidateRemoteCommandExecutionTask", "BM_CMND_EXEC_STATUS");

    public static Entity describe() {
        return DescribeUtils.describeStage("ValidateRemoteCommandExecutionTask", Entity.SALT_SERVICE, "Call Salt to check command execution status.");
    }

    public JobConstants.TASKSTATUS execute(JobContext ctx) throws Exception {
        RollingTimer rt = Task.copy();
        final JSONObject jsonResult = ctx.getJsonResult();
        final JSONObject jsonInput = ctx.getJsonInput();
        long activateTime = 0;
        jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_COMMAND_EXEC_STATUS);
        ctx.setResult(jsonResult);
        long timeout= PaasContext.getIntProperty("nova.hv.patch.timeout", 900);
        String target = jsonInput.containsKey(JobConstants.NODE_SERVER) ? jsonInput.getString(JobConstants.NODE_SERVER) : "";
        String type = jsonInput.getString(JobConstants.TYPE);
		if (StringUtils.equalsIgnoreCase(type, "Warmcache") || jsonResult.containsKey(JobConstants.PXE_SERVER)) {
			target = jsonResult.getString(JobConstants.MINIOS_FQDN);
		}
        
        try {
            rt.start();
            if (jsonResult.containsKey(JobConstants.ACTIVATE_TIME)) {
				activateTime = jsonResult.getLong(JobConstants.ACTIVATE_TIME);
			}

			if (((new Date()).getTime() / 1000) > (activateTime + timeout)) {
				ctx.changeJobData(JobStatusEnum.EXECUTING, "Timeout Waiting for remote command to finish execution.");
				LOG.ERROR(this, " Job timed out: " + ctx.getJobId());
				return JobConstants.TASKSTATUS.TIMEOUT;
			}
            String jobid = jsonResult.getString(JobConstants.CMND_JOBID);
            
            if (StringUtils.isBlank(target)) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR,  "There are no target(s) available for "+target);
                return JobConstants.TASKSTATUS.ERROR;
            }
            
			PaasResponse r = null;
			boolean succeed = false;
			SaltManager salt = SaltManager.getInstance();
			int counter = 0;
			boolean failed = false;
			do {
				if (counter > 0) {
					Thread.sleep(SaltManager.RETRY_SEC * 1000);
				}
				counter++;
				String cmd = PaasContext.getProperty("salt.cmd.maf.remote.exec.status") + " " + jobid;
				String sjid = salt.getJobId(target, cmd);
				if (sjid != null) {
					Thread.sleep(PaasContext.getIntProperty("salt.patch.status.delay", 5) * 1000);
					r = new PaasResponse("cmndExecStatus", target, null, null, null);
					succeed = salt.checkHostPatchStatus(r, target, sjid);
					if(r.getStatus().getStatusCode() == SaltManager.NORESPONSE) {
						failed = true;
					} else {
						break;
					}
				} else {
					failed = true;
				}
				if(failed) {
					LOG.INFO(this, "Poll cmnd execution status attempt: " + counter + ". No response received from salt job: " + sjid);
				}
			} while (counter<SaltManager.VALIDATE_PATCH_RETRIES && failed);
			
			if (!succeed && (r.getStatus().getStatusCode() == SaltManager.ERROR || r.getStatus().getStatusCode() == SaltManager.NORESPONSE)) {
				String failureMsg = "Cmnd execution status check through salt api failed for host: " + target + " : " + ((r != null) ? r.getStatus().getMessage() : null);
				jsonResult.put(JobConstants.REASON, FaultReport.FAULT.SALT.toString());
				ctx.setResult(jsonResult);
				LOG.ERROR(this, failureMsg);
				ctx.changeJobData(JobStatusEnum.EXECUTING, failureMsg);
			} else {
				if (r.getStatus().getStatusCode() == SaltManager.OK) {
					jsonResult.put(JobConstants.CMND_STATUS, "success");
					ctx.setResult(jsonResult);
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Remote command execution completed.");
					return JobConstants.TASKSTATUS.COMPLETED;
				} else if (r.getStatus().getStatusCode() == SaltManager.INPROGRESS) {
					return JobConstants.TASKSTATUS.IN_FLIGHT;
				} else if (r.getStatus().getStatusCode() == SaltManager.RETRY) {
					jsonResult.put(JobConstants.CMND_STATUS, "retry");
					ctx.setResult(jsonResult);
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Remote command returned retry, so command should be executed again post-reboot to finish the upgrade.");
					return JobConstants.TASKSTATUS.RETRY;
				}
			}
			return JobConstants.TASKSTATUS.ERROR;              
                 
        } catch (Exception xe) {
            String exMsg = "Exception checking cmnd execution status for host: " + target;
            LOG.ERROR(this, xe, exMsg);
            jsonResult.put(JobConstants.REASON, FaultReport.FAULT.SALT.toString());
            ctx.setResult(jsonResult);
            ctx.changeJobData(JobStatusEnum.EXECUTING, exMsg);
            return JobConstants.TASKSTATUS.ERROR;
        } finally {
            rt.stop();
        }
    }
    
}
