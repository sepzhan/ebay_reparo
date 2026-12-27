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

public class CheckAssetHealthTask {

    private static final RollingTimer Task = RollingTimer.getTimer("JobsManager.CheckAssetHealthTask", "ASSET_HEALTH_CHECK");

    public static Entity describe() {
        return DescribeUtils.describeStage("CheckAssetHealthTask", Entity.SALT_SERVICE, "Call Salt to check if Asset is healthy.");
    }

    public boolean execute(JobContext ctx) throws Exception {
        RollingTimer rt = Task.copy();
        final JSONObject jsonResult = ctx.getJsonResult();
        final JSONObject jsonInput = ctx.getJsonInput();        
        String target = jsonInput.getString(JobConstants.TARGETS);               
        String fqdn = jsonInput.containsKey(JobConstants.NODE_SERVER) ? jsonInput.getString(JobConstants.NODE_SERVER) : "";
		if (StringUtils.isNotBlank(fqdn)) {
			if (!NetworkUtil.ping(fqdn, 1)) {								
				jsonResult.put(JobConstants.REASON, FaultReport.FAULT.PING.toString());
				jsonResult.put(JobConstants.RESCHEDULE_REASON, "Server is not pingable");
				ctx.setResult(jsonResult);
				ctx.changeJobData(JobStatusEnum.EXECUTING, "Server is not pingable. Target fqdn: " + fqdn);
				return false;
			}
		}else {			
			try {
				fqdn = SaltManager.getInstance().buildMinosUrl(target);
				if(StringUtils.isNotBlank(fqdn)) {
					jsonResult.put(JobConstants.MINIOS_FQDN, fqdn);
					ctx.setResult(jsonResult);
				}
			}catch(Exception ignore) {}	        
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
            
        
			// perform health check only if salt is online
			PaasResponse p = new PaasResponse("saltStatus", fqdn, null, null, null);
			HashMap<String, String> smap = SaltManager.getInstance().checkSaltStatus(p, fqdn);
			if (!StringUtils.equalsIgnoreCase("online", smap.get(fqdn))) {				
				ctx.changeJobData(JobStatusEnum.EXECUTING, "Salt is offline for " + fqdn + ". We need it to check Wiri BMC/BIOS versions for this asset");
				jsonResult.put(JobConstants.REASON, FaultReport.FAULT.SALT.toString());
				jsonResult.put(JobConstants.RESCHEDULE_REASON, "Salt is offline");
				ctx.setResult(jsonResult);
				return false;
			}
			
			PaasResponse r = null;
			boolean healthy = false;
			boolean biosExists = false;
			boolean bmcExists = false;
			String biosVersion = null;
			String bmcVersion = null;
			ctx.changeJobData(JobStatusEnum.EXECUTING, "Checking Wiri BMC/BIOS versions through salt api. Target fqdn: " + fqdn);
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
						if (ent.contains("biosversion") && StringUtils.isNotBlank(ent.get("biosversion"))) {
							biosVersion = ent.get("biosversion");
							jsonResult.put(JobConstants.BIOS_VERSION, ent.get("biosversion"));
							ctx.setResult(jsonResult);
							biosExists = true;
						}
						if (ent.contains("bmcversion") && StringUtils.isNotBlank(ent.get("bmcversion"))) {
							jsonResult.put(JobConstants.BMC_VERSION, ent.get("bmcversion"));
							bmcVersion = ent.get("bmcversion");
							ctx.setResult(jsonResult);
							bmcExists = true;
						}
						break;
					}
				} else {
					failed = true;
				}
				if(failed) {
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Wiri BMC/BIOS versions check attempt: " + counter + ". No response received from salt job: " + sjid);
				}
			} while (counter<SaltManager.RETRIES && failed);
			
			if (!biosExists || !bmcExists) {
				String failureMsg = "Asset Wiri BMC/BIOS versions check through salt api failed for: " + fqdn + " : "
						+ ((r != null) ? r.getStatus().getMessage() : null);
				jsonResult.put(JobConstants.REASON, FaultReport.FAULT.SALT.toString());
				ctx.setResult(jsonResult);
				LOG.ERROR(this, failureMsg);
				ctx.changeJobData(JobStatusEnum.EXECUTING, failureMsg);
				jsonResult.put(JobConstants.RESCHEDULE_REASON, "Health check failed");
				ctx.setResult(jsonResult);
				return false;
			} else {
				ctx.changeJobData(JobStatusEnum.EXECUTING, "Salt api returned Asset Wiri BMC/BIOS versions: "+bmcVersion+"/"+biosVersion);				
			}
			
			return true;
                
                 
        } catch (Exception xe) {
            String exMsg = "Exception checking Asset health for asset: " + target;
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
