package com.ebay.cloud.reparo.workflow.tasks;

import java.util.HashMap;
import java.util.Map;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.snow.service.TraceAndSnowService;
import com.ebay.cloud.reparo.workflow.life.monitor.DefaultContextListener;
import com.ebay.cloud.reparo.workflow.life.monitor.WorkFlowTaskMonitorSupport;
import com.ebay.cloud.reparo.workflow.life.monitor.WorkflowSupportConstant;
import com.google.gson.JsonObject;

@TaskDescription(description = "resume the workflow job until trace ticket to reach some state", outputExample = "{\"ticketId\":\"SASRV449944\",\"status\":\"Resolved\",\"statusCondition\":\"Closed,Resolved\",\"needWait\":\"yes\",\"desc\":\"description\"}")
public class TraceTicketWaitStatusChangeTask extends BaseTask {
	@TaskInput(required = true, description = "trace ticket id")
	private String ticketId;

	@TaskInput(required = true, description = "ticket status condition to wake up workflow job")
	private String targetTicketStatus;

	private WorkFlowTaskMonitorSupport support = new WorkFlowTaskMonitorSupport(this);

	@Override
	public boolean validateInput(TaskContext taskContext) throws Exception {
		ticketId = taskContext.getTaskStringFormProperty("ticketid");
		targetTicketStatus = taskContext.getTaskStringFormProperty("targetticketstatus");
		return validateRequiredInputs(taskContext);
	}

	@Override
	public TaskExecutionResult process(TaskContext workerTaskContext, TaskOutput workerTaskOutput) throws Exception {
		JsonObject resultJson = new JsonObject();
		resultJson.addProperty("ticketId", ticketId);
		resultJson.addProperty("statusCondition", targetTicketStatus);

		if (!needwaitChange(resultJson)) {
			resultJson.addProperty("needWait", "no");
			resultJson.addProperty("desc", "ticket status is already matched the target status '" + targetTicketStatus
					+ "' no need to wait status change.");
			return new TaskExecutionResult(TaskExecutionStatus.COMPLETED, resultJson.toString());
		}
		resultJson.addProperty("needWait", "yes");
		resultJson.addProperty("desc",
				"should pause job until ticket status match '" + targetTicketStatus + "' criteria");
		support.addListener(new DefaultContextListener());

		Map<String, Object> data = new HashMap<>();

		data.put(WorkflowSupportConstant.WAKEUPJOB_ID, getWorkflowJobId());
		data.put(WorkflowSupportConstant.WAKEUP_TASK, WorkflowSupportConstant.TRACETICKET_STATUSQUERY_TASK);
		JsonObject taskInput = new JsonObject();
		taskInput.addProperty("ticketId", ticketId);
		data.put(WorkflowSupportConstant.WAKEUP_TASK_INPUT, taskInput.toString());
		JsonObject wakeupCondition = new JsonObject();
		wakeupCondition.addProperty("status", targetTicketStatus);
		data.put(WorkflowSupportConstant.WAKEUP_CONDITION, wakeupCondition.toString());

		// fire register call back event
		support.fireEvent(TaskLifeMonitor.REGISTERWAKEUP, data);
		// fire pause job event
		support.fireEvent(TaskLifeMonitor.PAUSE, data);

		return new TaskExecutionResult(TaskExecutionStatus.SCHEDULED, resultJson.toString());
	}

	private boolean needwaitChange(JsonObject result) throws Exception {
		String prefix = "FIND_";
		String servicename = "";
		String regex = "(\\d+$)";
		servicename = ticketId.replaceAll(regex, "");
		servicename = prefix + servicename;
		String status = TraceAndSnowService.getService().getTicketStatusForWorkflow(ticketId, servicename);
		if (StringUtils.isNotBlank(status)) {
			result.addProperty("status", status);
			return !StringUtils.containsIgnoreCase(targetTicketStatus, status);
		} else {
			throw new Exception("status not found for ticket :" + ticketId);
		}

	}

}
