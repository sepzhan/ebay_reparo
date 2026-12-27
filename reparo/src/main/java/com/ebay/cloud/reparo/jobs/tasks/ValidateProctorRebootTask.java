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
import com.ebay.cloud.reparo.scheduler.JobException;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;

public class ValidateProctorRebootTask {

    private static final RollingTimer Task = RollingTimer.getTimer(
        "JobsManager.ValidateProctorRebootTask", "Proctor HV_REBOOT_STATUS");

    public static Entity describe() {
        return DescribeUtils.describeStage("ValidateProctorRebootTask",
            Entity.PROCTOR_SERVICE, "Call Proctor/Salt to check HV reboot status.");
    }

    private static String fault = FaultReport.FAULT.PROCTOR.toString();
    
    public boolean execute(JobContext ctx) throws Exception {
		if (ctx != null) {
			ctx.changeJobData(com.ebay.cloud.reparo.scheduler.JobStatusEnum.ERROR, "this task is disabled");
			return false;
		}
		RollingTimer rt = Task.copy();
        final JSONObject jsonResult = ctx.getJsonResult();
        final JSONObject jsonInput = ctx.getJsonInput();
        jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_HV_REBOOT_STATUS);
        ctx.setResult(jsonResult);
        
        String target = jsonInput.getString(JobConstants.TARGETS);
        String ip = jsonInput.getString(JobConstants.NODE_SERVER_IP);
        String lomip = jsonResult.containsKey(JobConstants.DHCP_LOM_IP) ? jsonResult.getString(JobConstants.DHCP_LOM_IP) : null;
        try {
            rt.start();
            
            if (StringUtils.isBlank(target)) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR, 
                    "There are no target(s) available for "+target);
                return false;
            }
            
            boolean isAlive = true;
            int timeAlive = 0;
            int maxAlive = 60;
            //wait 1min for HV to go down
			while (isAlive && (timeAlive < maxAlive)) {
				Thread.sleep(15000);
				isAlive = NetworkUtil.ping(target, 1);
				LOG.INFO(ValidateProctorRebootTask.class, "Waiting for HV to go down, isAlive: " + isAlive);
				timeAlive += 15;
			}
			if (isAlive && (timeAlive >= maxAlive)) {
				ctx.changeJobData(JobStatusEnum.EXECUTING, "HV did not go down in the process of reboot. Proceeding with ipmi reset. LOM ip: " + lomip);
				return false;
			}
			String action = null;
			if (PaasContext.getBooleanProperty("salt.api.hv.paf.enable", false)) {
				action = "salt-reboot";
			} else {
				action = "proctor-reboot";
			}
            return isHvHealthy(target, ip, ctx, jsonResult, action, lomip);
                
        } catch (Exception xe) {
            String exMsg = "Exception checking HV reboot status for host: " + target;
            LOG.ERROR(this, xe, exMsg);
            jsonResult.put(JobConstants.REASON, fault);
            ctx.setResult(jsonResult);
            ctx.changeJobData(JobStatusEnum.EXECUTING, xe, exMsg);
            return false;
        } finally {
            rt.stop();
        }
    }
    
    public static boolean isHvHealthy(String target, String ip, JobContext ctx, JSONObject jsonResult, String action, String lomip) throws Exception {
    	int timeNotAlive = 0;
        int maxNotAlive = PaasContext.getIntProperty("hv.post.reboot.delay", 600);
        boolean isAlive = false;
        //wait 10min for HV to come up
        while(!isAlive && (timeNotAlive < maxNotAlive)) {
        	Thread.sleep(30000);
        	isAlive = NetworkUtil.ping(target, 1);
        	LOG.INFO(ValidateProctorRebootTask.class, "Waiting for HV to come up, isAlive: "+ isAlive);
        	timeNotAlive += 30;
        }
        if(!isAlive && (timeNotAlive >= maxNotAlive)) {
        	ctx.changeJobData(JobStatusEnum.EXECUTING, "HV is not pingable after "+ action + ". Proceeding with ipmi reset. LOM ip: " + lomip);
        	return false;
        }
        
		if (isAlive) {
			/*Thread.sleep(20000);
			
			PaasResponse r = null;
			boolean healthCheck = false;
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
					String sjid = salt.getJobId(target, PaasContext.getProperty("salt.cmd.vm.reboot.status"));
					if (sjid != null) {
						Thread.sleep(PaasContext.getIntProperty("salt.health.check.delay", 5) * 1000);
						r = new PaasResponse("hvHealthPostReboot", target, null, null, null);
						Entity ent = salt.checkHealthStatus(r, target, sjid);
						if(ent == null && r.getStatus().getStatusCode() == SaltManager.NORESPONSE) {
							failed = true;
						} else if (ent.contains("status") && ent.contains("rebooted")) {
							healthCheck = StringUtils.equals(ent.get("status"), "ok") && StringUtils.equals(ent.get("rebooted"), "true");
							break;
						}
					} else {
						failed = true;
					}
					if(failed) {
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Post-reboot health check attempt: " + counter + ". No response received from salt job: " + sjid);
					}
				} while (counter<SaltManager.RETRIES && failed);
			} else {
				r = new PaasResponse("hvHealthPostReboot", target, null, null, null);
				healthCheck = ProctorManager.getInstance().checkHVHealth(r, target);
			}
			
			if (!healthCheck) {
				String failureMsg = "HV is pingable after " + action + ", but HV health check failed for: "
						+ target + " : " + r.getStatus().getMessage();
				jsonResult.put(JobConstants.REASON, fault);
				ctx.setResult(jsonResult);
				LOG.ERROR(ValidateProctorRebootTask.class, failureMsg);
				// code to send an email to Kalin and Srividya
				// notifyCRE(target, ip, r.getStatus().getMessage());
				ctx.changeJobData(JobStatusEnum.EXECUTING, failureMsg);
			} else {
				ctx.changeJobData(JobStatusEnum.EXECUTING,
						"HV " + action + " completed and " + tool +" returned HV is healthy.");
				return true;
			}*/
			ctx.changeJobData(JobStatusEnum.EXECUTING, "Verified HV is pingable after " + action);
			return true;
		}
        return false;
    }
    
    public static void notifyCRE(String hvfqdn, String hvip, String msg) throws Exception {
    	String emailTo = "knikolov@ebay.com";
    	String cc = "svenumbaka@ebay.com";
    	String subject = "HV reboot failed: " + hvfqdn;
    	String description = "The following C3 Hypervisor is pingable post-reboot, but HV health check failed.";
    	EmailNotify.notifyC3HVPatchingStatus(hvfqdn, hvip, emailTo, cc, subject, description, msg);
    }
}
