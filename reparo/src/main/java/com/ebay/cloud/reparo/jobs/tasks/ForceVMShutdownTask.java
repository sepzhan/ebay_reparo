package com.ebay.cloud.reparo.jobs.tasks;

import java.util.Date;
import java.util.Iterator;

import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.ipmi.BMC;
import com.ebay.cloud.reparo.ipmi.BMCSPCIntegrationService;
import com.ebay.cloud.reparo.ipmi.BMCSPCIntegrationService.BMCOperation;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.proctor.ProctorManager;
import com.ebay.cloud.reparo.salt.SaltManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

public class ForceVMShutdownTask {

	private static final RollingTimer Task = RollingTimer.getTimer("JobsManager.VMShutdownTask", "Proctor FORCE_VM_SHUTDOWN");

	public static Entity describe() {
		return DescribeUtils.describeStage("ForceVMShutdownTask", Entity.PROCTOR_SERVICE,
				"Call Proctor/Salt to force shutdown VMs on a HV. Also checks if the LOM is reachable.");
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
		String assetid = jsonInput.getString(JobConstants.ASSET);
		String rackid = jsonInput.getString(JobConstants.RACKID);
		String fault = FaultReport.FAULT.PROCTOR.toString();
		EntityResult result = StateServer.getInstance().asset(rackid, assetid, StateServer.SOURCE.DEFAULT);
		Entity asset = result.getSingle();
		jsonResult.put(JobConstants.DHCP_LOM_IP, asset.get(StateConstants.BMC_IPADDRESS));
		
		try {
			rt.start();
			jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_FORCE_VM_SHUTDOWN);
			ctx.setResult(jsonResult);

			if (StringUtils.isBlank(target)) {
				jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
				ctx.setResult(jsonResult);
				ctx.changeJobData(JobStatusEnum.ERROR, "There are no target(s) available for " + target);
				return false;
			}

			if (jsonResult.containsKey(JobConstants.PING_MAP)) {
				PaasResponse r = null;
				boolean success = false;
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
						String sjid = salt.getJobId(target, PaasContext.getProperty("salt.cmd.vm.force.shutdown"));
						if (sjid != null) {
							Thread.sleep(PaasContext.getIntProperty("salt.vm.shutdown.delay", 5) * 1000);
							r = new PaasResponse("forceVmShutdown", target, null, null, null);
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
							ctx.changeJobData(JobStatusEnum.EXECUTING, "Force VM shutdown attempt: " + counter + ". No response received from salt job: " + sjid);
						}
					} while (counter < SaltManager.RETRIES && failed);
				} else {
					r = new PaasResponse("forceVmShutdown", target, null, null, null);
					success = ProctorManager.getInstance().VMShutdown(r, target, "destroy");
				}
				if (!success) {
					String failureMsg = "Failure submitting force VM shutdown through " + tool + " api on HV: " + target + " : " + r.getStatus().getMessage();
					jsonResult.put(JobConstants.REASON, fault);
					ctx.setResult(jsonResult);
					LOG.ERROR(this, failureMsg);
					ctx.changeJobData(JobStatusEnum.EXECUTING, failureMsg);
					return false;
				} else {
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Triggered force shutdown on all VMs on HV.");
					if (PaasContext.getBooleanProperty("patching.bmc.test.enable", false)) {
						BMC bmc = new BMC(rackid, assetid, asset.get(StateConstants.MANUFACTURER),asset.get(StateConstants.MAC), 
								asset.get(StateConstants.ETHMAC), null, asset.get(StateConstants.BMC_IPADDRESS), null);
						long wait = System.currentTimeMillis();
						long maxwait = wait + (PaasContext.getIntProperty("patching.ipmi.reset.delay", 60) * 1000);
						while (wait <= maxwait) {
							Thread.sleep(10000);
							String bmcTest = BMCSPCIntegrationService.getInstance().bmcApi(bmc, BMCOperation.BMCTEST);
							if(StringUtils.equalsIgnoreCase(bmcTest, "true")) {
								ctx.changeJobData(JobStatusEnum.EXECUTING, "Bmc test succeeded.");
								return true;
							} else if(StringUtils.equalsIgnoreCase(bmcTest, "false")){
								wait = System.currentTimeMillis();
							}
						}
						ctx.changeJobData(JobStatusEnum.EXECUTING, "LOM: "+ asset.get(StateConstants.BMC_IPADDRESS) + " is not reachable.");
						return false;
					}
				}
			}
			return true;

		} catch (Exception xe) {
			String exMsg = "Exception submitting force VM shutdown on HV: " + target;
			LOG.ERROR(this, xe, exMsg);
			jsonResult.put(JobConstants.REASON, fault);
			ctx.setResult(jsonResult);
			ctx.changeJobData(JobStatusEnum.EXECUTING, xe, exMsg);
			return false;
		} finally {
			rt.stop();
		}
	}

}
