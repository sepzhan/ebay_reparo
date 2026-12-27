package com.ebay.cloud.reparo.jobs.bmmaintenance;

import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.sf.json.JSONObject;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.ipmi.BMC;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.lbms.LbmsManager;
import com.ebay.cloud.reparo.salt.SaltManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServerApp;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.DiscoveryUtil;
import com.ebay.cloud.reparo.util.LOG;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import org.apache.commons.lang.StringUtils;

public class MafVerifyVersionsTask {
	
	public boolean preUpgrade = false;

	public MafVerifyVersionsTask(boolean pre) {
		preUpgrade = pre;
	}

    private final RollingTimer Task = RollingTimer.getTimer(
        "JobsManager.VerifyVersions", preUpgrade ? "Compare wiri versions returned from OS with wisb latest version defined in SKU model." 
        		: "Compare wiri versions returned from OS with wiri versions in assetserver object.");

    public Entity describe() {
        return DescribeUtils.describeStage("VerifyVersionstask", 
            Entity.CMS_SERVICE, preUpgrade ? "Compare wiri versions returned from OS with wisb latest version defined in SKU model." 
            		: "Compare wiri versions returned from OS with wiri versions in assetserver object.");
    }

    public boolean execute(JobContext ctx) throws Exception {

        RollingTimer rt = Task.copy(); 
        final JSONObject jsonInput = ctx.getJsonInput();
        final JSONObject jsonResult = ctx.getJsonResult();
        try {
            rt.start();
            String target = jsonInput.getString(JobConstants.TARGETS);
            String commands = jsonInput.containsKey(JobConstants.COMMAND) ? jsonInput.getString(JobConstants.COMMAND) : "";
            String fqdn = jsonInput.getString(JobConstants.NODE_SERVER);
            jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_VERIFYVERSIONS);
            ctx.setResult(jsonResult);
            
            boolean requireUpgrade = false;
            boolean requireCmsUpdate = false;
            Entity firmwareWisb = StateServer.getInstance().getAssetFirmwareWisb(target);
            
            if (preUpgrade) {
            	String biosWiri = jsonResult.containsKey(JobConstants.BIOS_VERSION) ? jsonResult.getString(JobConstants.BIOS_VERSION) : "";
            	String bmcWiri = jsonResult.containsKey(JobConstants.BMC_VERSION) ? jsonResult.getString(JobConstants.BMC_VERSION) : "";
            	
            	String bios = firmwareWisb.get("biosVersion");
				JSONObject jwisb = JSONObject.fromObject(bios);
				String biosWisb = jwisb.getString("latestversion");
				
				String bmc = firmwareWisb.get("bmcVersion");
				JSONObject jwisb2 = JSONObject.fromObject(bmc);
				String bmcWisb = jwisb2.getString("latestversion");
				
				boolean biosMismatch = false;
				boolean bmcMismatch = false;
				if (StringUtils.containsIgnoreCase(commands, "BIOS")) {
					if (!StringUtils.equals(biosWiri, biosWisb)) {
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Bios version mismatch, sku wisb: "+ biosWisb + ", OS wiri: "+ biosWiri);
						biosMismatch = true;
					}
				}
				if (StringUtils.containsIgnoreCase(commands, "BMC")) {
					if (!StringUtils.equals(bmcWiri, bmcWisb)) {
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Bmc version mismatch, sku wisb: "+ bmcWisb + ", OS wiri: "+ bmcWiri);
						bmcMismatch = true;
					}
				}
				
				if ((StringUtils.containsIgnoreCase(commands, "BIOS") && biosMismatch) || 
						(StringUtils.containsIgnoreCase(commands, "BMC") && bmcMismatch)) {
					requireUpgrade = true;
					return requireUpgrade;
				} else  {
					return requireUpgrade;
				}
				
            } else {
            	PaasResponse p = new PaasResponse("saltStatus", fqdn, null, null, null);
				HashMap<String, String> smap = SaltManager.getInstance().checkSaltStatus(p, fqdn);
				if (!StringUtils.equalsIgnoreCase("online", smap.get(fqdn))) {
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Salt is offline for " + fqdn);
					jsonResult.put(JobConstants.JOB_FAILURE, true);
					jsonResult.put(JobConstants.REASON, FaultReport.FAULT.SALT.toString());
					jsonResult.put(JobConstants.RESCHEDULE_REASON, "Salt is offline");
					ctx.setResult(jsonResult);
					return false;
				}
				
				PaasResponse r = null;
				boolean healthy = false;
				boolean biosExists = false;
				boolean bmcExists = false;
				ctx.changeJobData(JobStatusEnum.EXECUTING, "Checking BM health through salt api. Target fqdn: " + fqdn);
				SaltManager salt = SaltManager.getInstance();
				int counter = 0;
				boolean failed = false;

				String cmd = PaasContext.getProperty("salt.cmd.maf.health.check");
				String cloudmgrLatest = BMC.getLatestIPMIPassword("root", 2);
				cmd = "echo \'" + cloudmgrLatest + "\' > /var/tmp/.pass; " + cmd;
				
				do {
					if (counter > 0) {
						Thread.sleep(SaltManager.RETRY_SEC * 1000);
					}
					counter++;
					String sjid = salt.getJobId(fqdn, cmd);
					if (sjid != null) {
						Thread.sleep(PaasContext.getIntProperty("salt.health.check.delay", 5) * 1000);
						r = new PaasResponse("bmHealth", fqdn, null, null, null);
						Entity ent = salt.checkHealthStatus(r, fqdn, sjid);
						if(ent == null && r.getStatus().getStatusCode() == SaltManager.NORESPONSE) {
							failed = true;
						} else if (ent.contains("status")) {
							healthy = StringUtils.equals(ent.get("status"), "ok");
							//record bios and bmc versions in jsonresult
							if (ent.contains("biosversion")) {
								jsonResult.put(JobConstants.BIOS_VERSION, ent.get("biosversion"));
								ctx.setResult(jsonResult);
								biosExists = true;
							}
							if (ent.contains("bmcversion")) {
								jsonResult.put(JobConstants.BMC_VERSION, ent.get("bmcversion"));
								ctx.setResult(jsonResult);
								bmcExists = true;
							}
							break;
						}
					} else {
						failed = true;
					}
					if(failed) {
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Health check attempt: " + counter + ". No response received from salt job: " + sjid);
					}
				} while (counter<SaltManager.RETRIES && failed);
				
				if (!healthy) {
					String failureMsg = "BM health check through salt api failed for: " + fqdn + " : "
							+ ((r != null) ? r.getStatus().getMessage() : null);
					jsonResult.put(JobConstants.JOB_FAILURE, true);
					jsonResult.put(JobConstants.REASON, FaultReport.FAULT.SALT.toString());
					ctx.setResult(jsonResult);
					LOG.ERROR(this, failureMsg);
					ctx.changeJobData(JobStatusEnum.EXECUTING, failureMsg);
					jsonResult.put(JobConstants.RESCHEDULE_REASON, "Health check failed");
					ctx.setResult(jsonResult);
					return false;
				} else {
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Salt api returned BM is healthy.");
					if (!(biosExists && bmcExists)) {
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Missing bios and bmc versions in salt health check response, aborting.");
						jsonResult.put(JobConstants.JOB_FAILURE, true);
						jsonResult.put(JobConstants.REASON, FaultReport.FAULT.SALT.toString());
						jsonResult.put(JobConstants.RESCHEDULE_REASON, "Health check response did not return bios and bmc versions");
						ctx.setResult(jsonResult);
						return false;
					} else {
						//wiri from OS
						String biosNewWiri = jsonResult.containsKey(JobConstants.BIOS_VERSION) ? jsonResult.getString(JobConstants.BIOS_VERSION) : "";
		            	String bmcNewWiri = jsonResult.containsKey(JobConstants.BMC_VERSION) ? jsonResult.getString(JobConstants.BMC_VERSION) : "";
		            	
		            	//wiri from assetserver
		            	String jbioswiri = firmwareWisb.get("bios");
						JSONObject jsonbioswiri = JSONObject.fromObject(jbioswiri);
						String biosOldWiri = jsonbioswiri.getString("bios_version");
						
						String jbmcwiri = firmwareWisb.get("bmc");
						JSONObject jsonbmcwiri = JSONObject.fromObject(jbmcwiri);
						String bmcOldWiri = jsonbmcwiri.getString("bmc_version");
						
						boolean biosMismatch = false;
						boolean bmcMismatch = false;
						if (StringUtils.containsIgnoreCase(commands, "BIOS")) {
							if (!StringUtils.equals(biosNewWiri, biosOldWiri)) {
								ctx.changeJobData(JobStatusEnum.EXECUTING, "Bios version mismatch, assetserver wiri: "+ biosOldWiri + ", OS wiri: "+ biosNewWiri);
								biosMismatch = true;
							}
						}
						if (StringUtils.containsIgnoreCase(commands, "BMC")) {
							if (!StringUtils.equals(bmcNewWiri, bmcOldWiri)) {
								ctx.changeJobData(JobStatusEnum.EXECUTING, "Bmc version mismatch,  assetserver wiri: "+ bmcOldWiri + ", OS wiri: "+ bmcNewWiri);
								bmcMismatch = true;
							}
						}
						
						if ((StringUtils.containsIgnoreCase(commands, "BIOS") && biosMismatch) || 
								(StringUtils.containsIgnoreCase(commands, "BMC") && bmcMismatch)) {
							requireCmsUpdate = true;
							return requireCmsUpdate;
						} else  {
							return requireCmsUpdate;
						}		            			
					}
				}            	
            }
            /*jsonResult.put(JobConstants.JOB_FAILURE, true);
            jsonResult.put(JobConstants.REASON, FaultReport.FAULT.SALT.toString());
            jsonResult.put(JobConstants.RESCHEDULE_REASON, "Verifying firmware versions failed");
            ctx.setResult(jsonResult);
            ctx.changeJobData(JobStatusEnum.EXECUTING, "Verifying firmware versions failed");
            return false;*/
            
        }catch (Exception ex) {
            String status = "Verifying firmware versions failed";
            LOG.ERROR(this, ex, status);
            jsonResult.put(JobConstants.JOB_FAILURE, true);
            jsonResult.put(JobConstants.REASON, FaultReport.FAULT.SALT.toString());
            jsonResult.put(JobConstants.RESCHEDULE_REASON, "Verifying firmware versions failed");
            ctx.setResult(jsonResult);
            ctx.changeJobData(JobStatusEnum.EXECUTING, status);
            return false;
        } finally {
            rt.stop();
        }
    }
}
