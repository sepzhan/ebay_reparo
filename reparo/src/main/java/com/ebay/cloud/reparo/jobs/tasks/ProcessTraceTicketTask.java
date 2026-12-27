package com.ebay.cloud.reparo.jobs.tasks;

import java.net.URLEncoder;
import java.util.ArrayList;

import net.sf.json.JSONObject;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.snow.service.TraceAndSnowService;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

public class ProcessTraceTicketTask {

	private static final RollingTimer Task = RollingTimer.getTimer(
			"JobsManager.processTraceTicket", "Close or reassign trace ticket after auto switch configuration");

	public static Entity describe() {
		return DescribeUtils.describeStage("ProcessTraceTicket",
				Entity.TRACE_SERVICE,
				"Close or reassign trace ticket after auto switch configuration");
	}
	
	public boolean execute(JobContext ctx) {
		RollingTimer rt = Task.copy();
		final JSONObject jsonResult = ctx.getJsonResult();
		final JSONObject jsonInput = ctx.getJsonInput();
		try {
			rt.start();
			String traceTicketId = jsonInput.containsKey(JobConstants.TICKET_ID) ? 
					jsonInput.getString(JobConstants.TICKET_ID) : null;
			if (traceTicketId == null) {
				LOG.INFO(null, "No ticket to close or re-assign");
				ctx.changeJobData(JobStatusEnum.EXECUTING, "No ticket to close or re-assign");
            	ctx.setResult(jsonResult);
            	return true;
			}
		
			StringBuilder job = new StringBuilder();
			job.append(PaasContext.getProperty("reparo.uri"));
			job.append("/reparo/jobs/details/");
			job.append(URLEncoder.encode(ctx.getJobId().toString(), "UTF-8")).append("\n");
			
			if (jsonResult.containsKey(JobConstants.REASON)) {
				StringBuilder details = new StringBuilder();
				details.append("Unable to auto-configure devices. Please refer: ");
				details.append(job);
				TraceAndSnowService.getService().closeNetworkTicket(traceTicketId, details.toString(), true);
				ctx.changeJobData(JobStatusEnum.EXECUTING, "Re-assigned: "+ traceTicketId+" due to one or more failures");
	        	ctx.setResult(jsonResult);
				return false;
			}
			
			StringBuilder tktDesc = new StringBuilder();
			/*//file new ticket for cyclade configuration of the switches
			String cycladeTraceTicket = null;
			if (jsonResult.containsKey(JobConstants.CYCLADE_CONFIG_SWITCHES)) {
				String cycladeConfSwitches = jsonResult.getString(JobConstants.CYCLADE_CONFIG_SWITCHES);
				if (cycladeConfSwitches != null) {
					cycladeTraceTicket = TraceService.getService().createCycladeNetwk(traceTicketId, cycladeConfSwitches);
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Filed ticket for cyclade configuration, ticketid: "+cycladeTraceTicket);
					ctx.setResult(jsonResult);
				}
			}
			if (cycladeTraceTicket != null) {
				tktDesc.append("Opened a ticket for cyclade configuration: "+jsonResult.getString(JobConstants.CYCLADE_CONFIG_SWITCHES)).append("\n");
				tktDesc.append("Ticket id: "+cycladeTraceTicket).append("\n");
			}*/
			tktDesc.append("Successfully configured all devices: "+job.toString());
			TraceAndSnowService.getService().closeNetworkTicket(traceTicketId,tktDesc.toString(), false);
			ctx.changeJobData(JobStatusEnum.EXECUTING, "Processed trace ticket: "+ traceTicketId+" successfully");
        	ctx.setResult(jsonResult);
			return true;
		} catch (Exception e) {
			jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
			ctx.changeJobData(JobStatusEnum.EXECUTING, e,
                "Unhandled exception while processing ticket");
			return false;
		} finally {
			rt.stop();
		}
		
	}
}
