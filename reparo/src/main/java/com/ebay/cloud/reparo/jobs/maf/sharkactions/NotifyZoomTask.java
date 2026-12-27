package com.ebay.cloud.reparo.jobs.maf.sharkactions;

import net.sf.json.JSONObject;
import java.util.List;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.delos.DelosManager;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jobs.EmailNotify;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.bmmaintenance.MafDao;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;
import org.apache.commons.lang.StringUtils;

public class NotifyZoomTask {

	private static final RollingTimer Task = RollingTimer.getTimer("JobsManager.NotifyZoomTask",
			"Execute MAF NotifyZoomTask Task");

	public static Entity describe() {
		return DescribeUtils.describeStage("NotifyZoomTask", Entity.JOB_SERVICE,
				"Notify Zoom DL on maintenance completion.");
	}

	public boolean execute(JobContext ctx) throws Exception {
		RollingTimer rt = Task.copy();
		JSONObject jsonResult = ctx.getJsonResult();
		JSONObject jsonInput = ctx.getJsonInput();
		
		try {
			rt.start();
			jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_NOTIFY_ZOOM);
			jsonResult.put(JobConstants.ID, jsonInput.getString(JobConstants.ID));
			ctx.setResult(jsonResult);
			
			List<Entity> zoomList = MafDao.getCompletedZoomAssets();
			if (zoomList.size() > 0 ) {
				notifyZoom(zoomList);
				ctx.changeJobData(JobStatusEnum.EXECUTING, "Sent maintenance-completed notification to Zoom team.");
			}
			return true;
            
        } catch (Exception xe) {
            String msg = "Exception notifying Zoom team.";
            LOG.ERROR(this, xe, msg);
            jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
            ctx.setResult(jsonResult);
            ctx.changeJobData(JobStatusEnum.EXECUTING, xe, msg);
            return false;
        } finally {
            rt.stop();
        }
    }
	
	public static void notifyZoom(List<Entity> assets) throws Exception {
		String to = PaasContext.getProperty("ctx.mail.maf.zoom.notify.to", "DL-eBay-Platform-zStoreDev@ebay.com");
		String bcc = PaasContext.getProperty("ctx.mail.maf.notify.to");
		String subject = "Planned Maintenance Completed";
		EmailNotify.notifyMaintenanceCompleted("Peripheral Maintenance", assets, to, bcc, subject);
	}
	
}
