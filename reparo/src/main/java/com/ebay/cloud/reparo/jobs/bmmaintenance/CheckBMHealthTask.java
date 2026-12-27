package com.ebay.cloud.reparo.jobs.bmmaintenance;

import net.sf.json.JSONObject;

import java.util.HashMap;

import org.apache.commons.lang.StringUtils;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.cache.CacheManager;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.ipmi.BMC;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.salt.SaltManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;

public class CheckBMHealthTask {

    private static final RollingTimer Task = RollingTimer.getTimer("JobsManager.CheckBMHealthTask", "BM_HEALTH_CHECK");

    public static Entity describe() {
        return DescribeUtils.describeStage("CheckBMHealthTask", Entity.SALT_SERVICE, "Call Salt to check if BM is healthy.");
    }

    public boolean execute(JobContext ctx) throws Exception {
        RollingTimer rt = Task.copy();
        final JSONObject jsonResult = ctx.getJsonResult();
        final JSONObject jsonInput = ctx.getJsonInput();
        String type = jsonInput.getString(JobConstants.TYPE);
        String target = jsonInput.getString(JobConstants.TARGETS);
        String maintId = jsonInput.getString(JobConstants.MAINTENANCE_ID);
        String rr = jsonInput.getString(JobConstants.RESERVED_RESOURCE);
        String fqdn = jsonInput.containsKey(JobConstants.NODE_SERVER) ? jsonInput.getString(JobConstants.NODE_SERVER) : "";
		if (StringUtils.isNotBlank(fqdn)) {
			if (!NetworkUtil.ping(fqdn, 1)) {
				if (StringUtils.equals(maintId, "4") || StringUtils.equals(maintId, "5") || 
						StringUtils.equals(maintId, "10") || StringUtils.equals(maintId, "11")) {
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Server is not pingable. Target fqdn: " + fqdn);
					jsonResult.put(JobConstants.JOB_COMPLETE, true);
					ctx.setResult(jsonResult);
					return true;
				}					
				jsonResult.put(JobConstants.REASON, FaultReport.FAULT.PING.toString());
				jsonResult.put(JobConstants.RESCHEDULE_REASON, "Server is not pingable");
				ctx.setResult(jsonResult);
				ctx.changeJobData(JobStatusEnum.EXECUTING, "Server is not pingable. Target fqdn: " + fqdn);
				return false;
			}
		}
		String mfqdn = null;
		if (jsonResult.containsKey(JobConstants.MINIOS_FQDN)) {
			mfqdn = jsonResult.getString(JobConstants.MINIOS_FQDN);
		} else {
			mfqdn = SaltManager.getInstance().buildMinosUrl(target);
			jsonResult.put(JobConstants.MINIOS_FQDN, mfqdn);
			ctx.setResult(jsonResult);
		}
        if (StringUtils.equalsIgnoreCase(type, "Warmcache")) {
        		fqdn = mfqdn;
        }
        
        try {
            rt.start();
            jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_CHECK_BM_HEALTH);
            
            if (StringUtils.isBlank(fqdn)) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSMODEL.toString());
                jsonResult.put(JobConstants.RESCHEDULE_REASON, "Fqdn is null");
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.EXECUTING, "There are no target(s) available for fqdn");
                return false;
            }
            
            if ((StringUtils.equalsIgnoreCase(type, "Baremetal") && StringUtils.equalsIgnoreCase(rr, "RR-Zoom")) 
            		|| StringUtils.equals(maintId, "11") 
            		|| !(StringUtils.equalsIgnoreCase(type, "Baremetal") || StringUtils.equalsIgnoreCase(type, "TessNode"))) {
				// perform health check only if salt is online
				PaasResponse p = new PaasResponse("saltStatus", fqdn, null, null, null);
				HashMap<String, String> smap = SaltManager.getInstance().checkSaltStatus(p, fqdn);
				if (!StringUtils.equalsIgnoreCase("online", smap.get(fqdn))) {
					if (StringUtils.equals(maintId, "7") && jsonResult.containsKey(JobConstants.INITIAL_POWER_STATUS) && 
							StringUtils.equalsIgnoreCase(jsonResult.getString(JobConstants.INITIAL_POWER_STATUS), "off")) {
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Salt is offline for " + fqdn);
						jsonResult.put(JobConstants.JOB_COMPLETE, true);
						ctx.setResult(jsonResult);
						return true;
					}
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Salt is offline for " + fqdn + ". Please restart salt before proceeding with the maintenance");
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
				if (StringUtils.equals(maintId, "3") || StringUtils.equals(maintId, "6") || StringUtils.equals(maintId, "11")) {
					String cloudmgrLatest = BMC.getLatestIPMIPassword("root", 2);
					cmd = "echo \'" + cloudmgrLatest + "\' > /var/tmp/.pass; " + cmd;
				}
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
							if (StringUtils.equals(maintId, "11")) {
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
					jsonResult.put(JobConstants.REASON, FaultReport.FAULT.SALT.toString());
					ctx.setResult(jsonResult);
					LOG.ERROR(this, failureMsg);
					ctx.changeJobData(JobStatusEnum.EXECUTING, failureMsg);
					jsonResult.put(JobConstants.RESCHEDULE_REASON, "Health check failed");
					ctx.setResult(jsonResult);
					return false;
				} else {
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Salt api returned BM is healthy.");
					if (StringUtils.equals(maintId, "11")) {
						if (!(biosExists && bmcExists)) {
							ctx.changeJobData(JobStatusEnum.EXECUTING, "Missing bios and bmc versions in salt health check response, aborting.");
							return false;
						}
					}
				}
			}
			return true;
                
                 
        } catch (Exception xe) {
            String exMsg = "Exception checking BM health for host: " + fqdn;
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
