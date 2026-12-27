package com.ebay.cloud.reparo.jobs.tasks;

import java.util.Date;

import org.apache.commons.lang3.StringUtils;

import net.sf.json.JSONObject;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStateData;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.TaskStatusData;
import com.ebay.cloud.reparo.snow.service.TraceAndSnowService;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

/**
 * @author pritsingh
 */
public class CreateSecurTicketTask {
	private static final RollingTimer Task = RollingTimer.getTimer("JobsManager.createSecurTicket", "CREATE_SECUR_TICKET");

    public static Entity describe() {
        return DescribeUtils.describeStage("CreateSecurTicketTask",
            Entity.TRACE_SERVICE,
            "Open a Trace ticket to the netsec team for firewall access.");
    }
	
	public boolean execute(JobContext ctx) throws Exception {
		RollingTimer rt = Task.copy();
		try {
			rt.start();
			final JobStateData jobStateData = ctx.getJobStateData();
			final JSONObject jsonResult = ctx.getJsonResult();
			final JSONObject jsonInput = ctx.getJsonInput();
			
			jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_CREATE_SECUR_TICKET);
			ctx.setResult(jsonResult);
			
			String srcfqdn = "";
			if (jsonInput.containsKey(JobConstants.SECUR_SOURCE_FQDN)) {
				srcfqdn = jsonInput.getString(JobConstants.SECUR_SOURCE_FQDN);
			}
			String dstfqdns = "";
			if (jsonResult.containsKey(JobConstants.NEW_FLEXEDUP_TARGETS)) {
				dstfqdns = jsonResult.getString(JobConstants.NEW_FLEXEDUP_TARGETS);
			}
			String cos = "";
			if (jsonInput.containsKey(JobConstants.CLASS_OF_SERVICE)) {
				cos = jsonInput.getString(JobConstants.CLASS_OF_SERVICE);
			}
			String user = jobStateData.getOwner();
			
			String target = jsonInput.getString(JobConstants.TARGETS);
			if (StringUtils.isBlank(target)) {
				jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
				ctx.setResult(jsonResult);
				ctx.changeJobData(JobStatusEnum.ERROR, "Targets not found");
				return false;
			}
			
			try {
				TraceAndSnowService ts = TraceAndSnowService.getService();
				String ticketId = ts.createSECUR(srcfqdn, dstfqdns, cos, user);
				if (!StringUtils.isEmpty(ticketId) && !StringUtils.startsWithIgnoreCase(ticketId, "Failure creating ticket")) {
				    ctx.changeJobData(JobStatusEnum.EXECUTING, "Created SECUR ticket: " + ticketId);					
				} else {
				    ctx.changeJobData(JobStatusEnum.EXECUTING, "Creation of SECUR ticket failed");
				}
			} catch (Exception e) {
				LOG.ERROR(this, e.getMessage());
				ctx.changeJobData(JobStatusEnum.ERROR, e, "Creation of SECUR ticket failed");
			}
			return true;
		} finally {
			rt.stop();
		}
	}
}
