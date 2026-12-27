package com.ebay.cloud.reparo.jobs.bmmaintenance;

import net.sf.json.JSONObject;

import java.util.Date;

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
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

public class RemoteCommandExecutionTask {
	
	public String cmnd = null;
	public RemoteCommandExecutionTask(String command) {
		cmnd = command;
	}

    private static final RollingTimer Task = RollingTimer.getTimer("JobsManager.RemoteCommandExecutionTask", "Remote_Command_Execution");

    public static Entity describe() {
        return DescribeUtils.describeStage("RemoteCommandExecutionTask", Entity.SALT_SERVICE, "Execute the user specified command through Salt.");
    }

    public boolean execute(JobContext ctx) throws Exception {
        RollingTimer rt = Task.copy();
        final JSONObject jsonResult = ctx.getJsonResult();
        final JSONObject jsonInput = ctx.getJsonInput();
        String maintId = jsonInput.getString(JobConstants.MAINTENANCE_ID);
        String target = jsonInput.getString(JobConstants.TARGETS);
        String fqdn = jsonInput.containsKey(JobConstants.NODE_SERVER) ? jsonInput.getString(JobConstants.NODE_SERVER) : "";
        String type = jsonInput.getString(JobConstants.TYPE);
		if (StringUtils.equalsIgnoreCase(type, "Warmcache") || jsonResult.containsKey(JobConstants.PXE_SERVER)) {
			fqdn = jsonResult.getString(JobConstants.MINIOS_FQDN);
		}
        try {
            rt.start();
            jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_COMMAND_EXEC);
            
            if (StringUtils.isBlank(fqdn)) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR,  "There are no target(s) available for fqdn");
                return false;
            }
            
            jsonResult.put(JobConstants.ACTIVATE_TIME, (new Date()).getTime() / 1000);
            
            PaasResponse r = null;
            String jobid = null;
			ctx.changeJobData(JobStatusEnum.EXECUTING, "Executing the user specified command through salt.");
			SaltManager salt = SaltManager.getInstance();
			
			if (!StringUtils.equals(maintId, "11")) {
				//----Append counter and firmware wisb values to commands
				String metadata = "";
				String biosWisb = "";
				String bmcWisb = "";
				int count = 0;
				Entity firmwareWisb = StateServer.getInstance().getAssetFirmwareWisb(target);
				if (StringUtils.containsIgnoreCase(cmnd, "BIOS")) {
					String bios = firmwareWisb.get("biosVersion");
					JSONObject jwisb = JSONObject.fromObject(bios);
					biosWisb = jwisb.getString("latestversion");
				}
				if (StringUtils.containsIgnoreCase(cmnd, "BMC")) {
					String bmc = firmwareWisb.get("bmcVersion");
					JSONObject jwisb = JSONObject.fromObject(bmc);
					bmcWisb = jwisb.getString("latestversion");
				}
				if (jsonResult.containsKey(JobConstants.CMND_COUNTER)) {
					count = jsonResult.getInt(JobConstants.CMND_COUNTER);
				}
				metadata = ",counter=" + count;
				if (StringUtils.isNotBlank(biosWisb)) {
					metadata += ",wisb_bios=" + biosWisb;
				}
				if (StringUtils.isNotBlank(bmcWisb)) {
					metadata += ",wisb_bmc=" + bmcWisb;
				}
				if (StringUtils.isNotBlank(metadata)) {
					cmnd += metadata;
				}
			}
			
			//boolean succeed = false;
			int counter = 0;
			boolean failed = false;	
			String cmd = PaasContext.getProperty("salt.cmd.maf.remote.exec") + " \"" + cmnd + "\"";
			if(StringUtils.containsIgnoreCase(cmnd, "https://git")) {
				cmd = "echo " + cmd;
			}
				
			LOG.INFO(this, "MAF Remote command: for " + target + ">>" + cmd);
			do {
				if (counter > 0) {
					Thread.sleep(SaltManager.RETRY_SEC * 1000);
				}
				counter++;
				String sjid = salt.getJobId(fqdn, cmd);
				if (sjid != null) {
					Thread.sleep(PaasContext.getIntProperty("salt.patch.delay", 5) * 1000);
					r = new PaasResponse("remoteCmndExec", fqdn, null, null, null);
					jobid = salt.getPatchingJob(r, fqdn, sjid);
					if(jobid == null && r.getStatus().getStatusCode() == SaltManager.NORESPONSE) {
						failed = true;
					} else {
						break;
					}
				} else {
					failed = true;
				}
				if(failed) {
					LOG.INFO(this, "Command execution attempt: " + counter + ". No response received from salt job: " + sjid);
				}
			} while (counter<SaltManager.RETRIES && failed);

			if (jobid == null) {
				String failureMsg = "Failure starting remote cmnd execution for host: " + fqdn + " : "
						+ ((r != null) ? r.getStatus().getMessage() : null);
				jsonResult.put(JobConstants.REASON, FaultReport.FAULT.SALT.toString());
				ctx.setResult(jsonResult);
				LOG.ERROR(this, failureMsg);
				ctx.changeJobData(JobStatusEnum.EXECUTING, failureMsg);
				return false;
			} else {
				ctx.changeJobData(JobStatusEnum.EXECUTING, "Salt cmnd execution api returned job id: " + jobid);
				jsonResult.put(JobConstants.CMND_JOBID, jobid);
				ctx.setResult(jsonResult);
			}
            return true;
                
                 
        } catch (Exception xe) {
            String exMsg = "Exception executing the command for host: " + fqdn;
            LOG.ERROR(this, xe, exMsg);
            jsonResult.put(JobConstants.REASON, FaultReport.FAULT.SALT.toString());
            ctx.setResult(jsonResult);
            ctx.changeJobData(JobStatusEnum.EXECUTING, exMsg);
            return false;
        } finally {
            rt.stop();
        }
    }
    
}