package com.ebay.cloud.reparo.jobs.maf.sharkactions;

import net.sf.json.JSONObject;
import java.util.ArrayList;
import java.util.List;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.bmmaintenance.MafDao;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.snow.service.TraceAndSnowService;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

public class UpdateAssetPartsReadyTask {

	private static final RollingTimer Task = RollingTimer.getTimer("JobsManager.UpdateAssetPartsReadyTask",
			"Execute MAF UpdateAssetPartsReadyTask Task");

	public static Entity describe() {
		return DescribeUtils.describeStage("UpdateAssetPartsReadyTask", Entity.TRACE_SERVICE,
				"Execute MAF UpdateAssetPartsReadyTask Task.");
	}

	public boolean execute(JobContext ctx) throws Exception {
		RollingTimer rt = Task.copy();
		JSONObject jsonResult = ctx.getJsonResult();
		
		try {
			rt.start();
			jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_UPDATE_PARTS_STATUS);
			ctx.setResult(jsonResult);
			if (MafDao.hasAssetsForPartReplacement()) {
				List<Entity> eassets = MafDao.GetAssetsWaitingForParts();
				List<String> assets = new ArrayList<String>();
				for (Entity easset: eassets) {
					String asset = easset.get("asset");
					String breakfix = easset.get("breakfix");
					String status = TraceAndSnowService.getService().getTicketStatusForWorkflow(breakfix, "FIND_SASRV");
					if("Pending/Planned".equalsIgnoreCase(status)) {
						MafDao.updateAssetBreakfix(asset, breakfix);
						assets.add(asset);
					}
				}
				if (assets.size() > 0) {
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Updated status for assets with parts_ready :" + assets.toString());
				}
			} else {
				ctx.changeJobData(JobStatusEnum.EXECUTING, "There are no assets in parts_pending status");
			}
			return true;
            
        } catch (Exception xe) {
            String msg = "Exception updating status for assets with parts ready";
            LOG.ERROR(this, xe, msg);
            jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
            ctx.setResult(jsonResult);
            ctx.changeJobData(JobStatusEnum.EXECUTING, xe, msg);
            return false;
        } finally {
            rt.stop();
        }
    }
	
}
