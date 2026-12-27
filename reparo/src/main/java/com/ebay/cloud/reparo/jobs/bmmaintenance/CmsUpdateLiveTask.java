package com.ebay.cloud.reparo.jobs.bmmaintenance;

import net.sf.json.JSONObject;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import org.apache.commons.lang.StringUtils;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.cms.CMSClient;
import com.ebay.cloud.reparo.cms.CMSUpdate;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.cms.typsafe.entity.ICMSEntity;
import com.ebay.cloud.cms.typsafe.service.CMSClientContext;
import com.ebay.cloud.reparo.multisku.SKUReport;
import com.ebay.cloud.reparo.payload.Foreman;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.ProcessPayload;

public class CmsUpdateLiveTask {
	private static final RollingTimer Task = RollingTimer.getTimer("JobsManager.CmsUpdateTask", "CMS_UPDATE");

	public static Entity describe() {
		return DescribeUtils.describeStage("CmsUpdateTask", Entity.CMS_SERVICE, "Update bmc/bios wiri versions of an assetserver in CMS, with wiri versions fetched from OS.");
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

			jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_CMS_UPDATE);
			ctx.setResult(jsonResult);
			
			//wiri from OS
			String biosNewWiri = jsonResult.containsKey(JobConstants.BIOS_VERSION) ? jsonResult.getString(JobConstants.BIOS_VERSION) : "";
        	String bmcNewWiri = jsonResult.containsKey(JobConstants.BMC_VERSION) ? jsonResult.getString(JobConstants.BMC_VERSION) : "";
        	
        	//get bmc/bios/both jsons from assetserver object
        	ICMSEntity assetEntity = CMSUpdate.getAssetServer(target);
        	
        	String oldBiosValue = "";
        	String oldBmcValue = "";
        	
        	//edit the bios and bmc version values 
        	if (StringUtils.containsIgnoreCase(commands, "BIOS")) {
        		String biosInfo = assetEntity.getFieldValue("bios").toString();
    			JSONObject biosJson = JSONObject.fromObject(biosInfo);
    			oldBiosValue = biosJson.getString("bios_version");
    			biosJson.put("bios_version", biosNewWiri);		
    			assetEntity.setFieldValue("bios", CMSUpdate.getJSON(biosJson.toString()));
        	}
        	if (StringUtils.containsIgnoreCase(commands, "BMC")) {
        		String bmcInfo = assetEntity.getFieldValue("bmc").toString();
    			JSONObject bmcJson = JSONObject.fromObject(bmcInfo);
    			oldBmcValue = bmcJson.getString("bmc_version");
    			bmcJson.put("bmc_version", bmcNewWiri);	
    			assetEntity.setFieldValue("bmc", CMSUpdate.getJSON(bmcJson.toString()));
        	}
			
			CMSClientContext context = CMSUpdate.buildContext(ctx.getJobStateData().getOwner(), "Update asset attributes (firmware version)");
			CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();
			cmsClient.updateEntity(assetEntity, context);
			if (StringUtils.containsIgnoreCase(commands, "BIOS")) {
				ctx.changeJobData(JobStatusEnum.EXECUTING, "Updated assetserver bios wiri in CMS from " + oldBiosValue + " to " + biosNewWiri);
			}
			if (StringUtils.containsIgnoreCase(commands, "BMC")) {
				ctx.changeJobData(JobStatusEnum.EXECUTING, "Updated assetserver bmc wiri in CMS from " + oldBmcValue + " to " + bmcNewWiri);
			}
			return true;

		} catch (Exception e) {
			LOG.ERROR(this, e, "Exception occurred while updating bios/bmc wiri in CMS: " + e.getMessage());
			ctx.changeJobData(JobStatusEnum.EXECUTING, "Exception occurred while updating bios/bmc wiri in CMS: " + e.getMessage());
			return false;
		} finally {
			rt.stop();
		}
	}
	
}