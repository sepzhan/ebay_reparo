package com.ebay.cloud.reparo.jobs.bmmaintenance;

import net.sf.json.JSONObject;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import org.apache.commons.lang.StringUtils;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.JobUtil;
import com.ebay.cloud.reparo.multisku.SKUReport;
import com.ebay.cloud.reparo.payload.Foreman;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.ProcessPayload;

public class CmsUpdateTask {
	private static final RollingTimer Task = RollingTimer.getTimer("JobsManager.CmsUpdateTask", "CMS_UPDATE");

	public static Entity describe() {
		return DescribeUtils.describeStage("CmsUpdateTask", Entity.CMS_SERVICE, "Call SPC API to get the latest payload and update bmc/bios versions in CMS.");
	}

	public boolean execute(JobContext ctx) throws Exception {
		RollingTimer rt = Task.copy();
		try {
			rt.start();
			final JSONObject jsonResult = ctx.getJsonResult();
			final JSONObject jsonInput = ctx.getJsonInput();

			final String target = jsonInput.getString(JobConstants.TARGETS);
			final String rackid = jsonInput.getString(JobConstants.RACKID);
			String commands = jsonInput.containsKey(JobConstants.COMMAND) ? jsonInput.getString(JobConstants.COMMAND) : "";

			if (StringUtils.isBlank(target)) {
				jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
				ctx.setResult(jsonResult);
				ctx.changeJobData(JobStatusEnum.ERROR, "There are no server(s) available to be powered on");
				return false;
			}
			
			jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_CMS_UPDATE);
			ctx.setResult(jsonResult);
			
			String poweredOnStr = jsonResult.containsKey(JobConstants.POWEREDON_DATE) ? jsonResult.getString(JobConstants.POWEREDON_DATE) : null;
			if(StringUtils.isBlank(poweredOnStr)) {
				Calendar calendar = Calendar.getInstance();
				Date curDate = calendar.getTime();
				SimpleDateFormat formatter = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
				poweredOnStr = formatter.format(curDate);
			}
			Date poweredOn = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").parse(poweredOnStr);
			String payload = null;
			Date reportDate = null;
			
			long wait = System.currentTimeMillis();
			long maxwait = wait + (PaasContext.getIntProperty("post.poweron.delay", 600) * 1000);
			boolean latest = false;
			String trigger = null;
			try {
				if (ctx!=null && ctx.getJobId()!=null){
	        		String jobName = JobUtil.getJobName(ctx.getJobId().toString());
	        		String jobOwner = ctx.getJobStateData().getOwner();
	        		trigger = jobName+"_"+jobOwner;
	        	}
			}catch(Exception ignore) {}
			while (wait <= maxwait) {
				SKUReport report = new SKUReport(rackid, target);
				Entity res = Foreman.getPayloadFromSpc(report, null, rackid, target, trigger);
				if (res != null) {
					reportDate = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").parse(res.get("reportDateString"));
					payload = res.get("payload");
				}
				if (reportDate.after(poweredOn)) {
					latest = true;
					break;
				} else {
					Thread.sleep(60000);
					wait = System.currentTimeMillis();
				}
			}
			
			//wisb is from cms latest version, wiri is from asset payload
			if (latest && StringUtils.isNotBlank(payload)) {
				boolean biosMismatch = false;
				boolean bmcMismatch = false;
				ProcessPayload converter = new ProcessPayload(payload);
				Entity firmwareWisb = StateServer.getInstance().getAssetFirmwareWisb(target);
				if (StringUtils.containsIgnoreCase(commands, "BIOS")) {
					String biosWiri = converter.getBiosVersion(); 
					String bios = firmwareWisb.get("biosVersion");
					JSONObject jwisb = JSONObject.fromObject(bios);
					String biosWisb = jwisb.getString("latestversion");
					if (!StringUtils.equals(biosWiri, biosWisb)) {
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Bios version mismatch, wisb: "+ biosWisb + ", wiri: "+ biosWiri);
						biosMismatch = true;
					} else {
						converter.updateRegisterAssetWiriInfo(target, ctx.getJobStateData().getOwner(), ctx.getJsonResult());
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Updated bios wiri details in CMS.");
					}
				}
				if (StringUtils.containsIgnoreCase(commands, "BMC")) {
					String bmcWiri = converter.getBmcVersion();
					String bmc = firmwareWisb.get("bmcVersion");
					JSONObject jwisb = JSONObject.fromObject(bmc);
					String bmcWisb = jwisb.getString("latestversion");
					if (!StringUtils.equals(bmcWiri, bmcWisb)) {
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Bmc version mismatch, wisb: "+ bmcWisb + ", wiri: "+ bmcWiri);
						bmcMismatch = true;
					} else {
						converter.updateRegisterAssetWiriInfo(target, ctx.getJobStateData().getOwner(), ctx.getJsonResult());
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Updated bmc wiri details in CMS.");
					}
				}
				if (biosMismatch || bmcMismatch) {
					return false;
				}
			} else {
				ctx.changeJobData(JobStatusEnum.EXECUTING, "Failed to get the latest paylaod from SPC to update bios/bmc wiri in CMS.");
				return false;
			}
            return true;

		} catch (Exception e) {
			LOG.ERROR(this, e, "Exception occurred while comparing wiri vs wisb and updating bios/bmc wiri in CMS: " + e.getMessage());
			ctx.changeJobData(JobStatusEnum.EXECUTING, "Exception occurred while comparing wiri vs wisb and updating bios/bmc wiri in CMS: " + e.getMessage());
			return false;
		} finally {
			rt.stop();
		}
	}
	
}