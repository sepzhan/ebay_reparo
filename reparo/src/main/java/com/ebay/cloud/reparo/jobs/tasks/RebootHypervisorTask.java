package com.ebay.cloud.reparo.jobs.tasks;

import java.util.Date;

import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jobs.EmailNotify;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.proctor.ProctorManager;
import com.ebay.cloud.reparo.salt.SaltManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

public class RebootHypervisorTask {

    private static final RollingTimer Task = RollingTimer.getTimer(
        "JobsManager.RebootHypervisorTask", "Proctor HV_REBOOT");

    public static Entity describe() {
        return DescribeUtils.describeStage("RebootHypervisorTask",
            Entity.PROCTOR_SERVICE, "Call Proctor/Salt to reboot HV.");
    }

    public boolean execute(JobContext ctx) throws Exception {
        if (ctx != null) {
            ctx.changeJobData(com.ebay.cloud.reparo.scheduler.JobStatusEnum.ERROR, "this task is disabled");
            return false;
        }
        RollingTimer rt = Task.copy();
        final JSONObject jsonResult = ctx.getJsonResult();
        final JSONObject jsonInput = ctx.getJsonInput();
        String target = jsonInput.getString(JobConstants.TARGETS);
        String ip = jsonInput.getString(JobConstants.NODE_SERVER_IP);
        String fault = FaultReport.FAULT.PROCTOR.toString();
        String lomip = jsonResult.containsKey(JobConstants.DHCP_LOM_IP) ? jsonResult.getString(JobConstants.DHCP_LOM_IP) : null;
        
        try {
            rt.start();
            jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_HV_REBOOT);
            ctx.setResult(jsonResult);
            
            if (StringUtils.isBlank(target)) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR, 
                    "There are no target(s) available for "+target);
                return false;
            }
            
            jsonResult.put(JobConstants.ACTIVATE_TIME, (new Date()).getTime() / 1000);
            PaasResponse r = null;
            boolean succeed = false;
            String tool = "Proctor";
			if (PaasContext.getBooleanProperty("salt.api.hv.paf.enable", false)) {
				tool = "Salt";
				fault = FaultReport.FAULT.SALT.toString();
				SaltManager salt = SaltManager.getInstance();
				int counter = 0;
				boolean failed = false;
				do {
					if (counter > 0) {
						Thread.sleep(SaltManager.RETRY_SEC * 1000);
					}
					counter++;
					String sjid = salt.getJobId(target, PaasContext.getProperty("salt.cmd.reboot"));
					if (sjid != null) {
						Thread.sleep(PaasContext.getIntProperty("salt.reboot.delay", 5) * 1000);
						r = new PaasResponse("hvReboot", target, null, null, null);
						succeed = salt.checkHostRebootStatus(r, target, sjid);
						if(r.getStatus().getStatusCode() == SaltManager.NORESPONSE) {
							failed = true;
						} else {
							break;
						}
					} else {
						failed = true;
					}
					if(failed) {
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Reboot attempt: " + counter + ". No response received from salt job: " + sjid);
					}
				} while (counter<SaltManager.RETRIES && failed);
			} else {
				r = new PaasResponse("hvReboot", target, null, null, null);
				succeed = ProctorManager.getInstance().HVReboot(r, target);
			}
            
			if (!succeed) {
                String failureMsg = "Failure submitting HV reboot through " + tool + " api for host: "+ target + " : " + 
                    r.getStatus().getMessage() + " Proceeding with ipmi reset. LOM ip: " + lomip;
                jsonResult.put(JobConstants.REASON, fault);
                ctx.setResult(jsonResult);
                LOG.ERROR(this, failureMsg);
                //code to send an email to Kalin and myself
                //notifyCRE(target, ip, r.getStatus().getMessage());
                ctx.changeJobData(JobStatusEnum.EXECUTING, failureMsg);
                return false;
            } else {
                ctx.changeJobData(JobStatusEnum.EXECUTING, "Started HV reboot through "+ tool + " api.");
            }
            return true;
            
        } catch (Exception xe) {
            String exMsg = "Exception submitting HV reboot for host: " + target;
            LOG.ERROR(this, xe, exMsg);
            jsonResult.put(JobConstants.REASON, fault);
            ctx.setResult(jsonResult);
            ctx.changeJobData(JobStatusEnum.EXECUTING, xe, exMsg);
            return false;
        } finally {
            rt.stop();
        }
    }
    
    public void notifyCRE(String hvfqdn, String hvip, String msg) throws Exception {
    	String emailTo = "knikolov@ebay.com";
    	String cc = "svenumbaka@ebay.com";
    	String subject = "Failure submitting HV reboot job: " + hvfqdn;
    	String description = "Failed to submit HV reboot job post-patching.";
    	EmailNotify.notifyC3HVPatchingStatus(hvfqdn, hvip, emailTo, cc, subject, description, msg);
    }
}
