package com.ebay.cloud.reparo.workflow.tasks;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.apache.commons.lang3.StringUtils;

import com.ebay.cloud.reparo.snow.service.TraceAndSnowService;
import com.ebay.cloud.reparo.workflow.util.ParserUtil;
import com.google.gson.JsonObject;

import net.sf.json.JSONObject;

@TaskDescription(description = "query trace ticket status for different ticket service", mockable = true, outputExample = "{\"ticketId\":\"SASRV41023348\",\"ticketStatus\":\"Resolved\"}")
public class TraceTicketStatusQueryTask extends BaseTask {
	
	@TaskInput(required = true, description = "trace ticketId need to query")
	private String ticketId;
	
	@TaskInput(required = false, description = "trace ticket service from which to query status")
	private String ticketService;
	

	@Override
	public boolean validateInput(TaskContext taskContext) throws Exception {
		ticketId = taskContext.getTaskStringFormProperty("ticketid");
		ticketService = taskContext.getTaskStringFormProperty("ticketservice");
		return StringUtils.isNotBlank(ticketId);
	
	}

	@Override
	public TaskExecutionResult process(TaskContext workerTaskContext, TaskOutput workerTaskOutput) throws Exception{
		try {
			String prefix = "FIND_";
			String servicename = "";
			if(StringUtils.isBlank(ticketService)){
				String regex = "(\\d+$)";
				servicename = ticketId.replaceAll(regex, "");
				servicename = prefix+servicename;
			}else{
				servicename = prefix+ticketService.toUpperCase();
			}
			if(StringUtils.isNotBlank(servicename)){
				String status = TraceAndSnowService.getService().getTicketStatusForWorkflow(ticketId, servicename);
				if(StringUtils.isNotBlank(status)){
					JsonObject result = new JsonObject();
					result.addProperty("ticketId", ticketId);
					result.addProperty("ticketStatus", status);
					return new TaskExecutionResult(TaskExecutionStatus.COMPLETED, result.toString());
				}else{
					return new TaskExecutionResult(TaskExecutionStatus.FAILED, "failure to retrieve ticket status from trace");
				}
			}else{
				return new TaskExecutionResult(TaskExecutionStatus.FAILED, "no ticket service provided, can not retrieve ticket status");
			}
		} catch (Exception e) {
			return new TaskExecutionResult(TaskExecutionStatus.FAILED, "fail to retrieve trace ticket status,"+e);
		}
		
	}

}
