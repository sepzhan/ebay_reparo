package com.ebay.cloud.reparo.workflow.tasks;

import java.util.Arrays;
import java.util.Iterator;
import java.util.List;

import org.apache.commons.lang3.StringUtils;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.snow.service.TraceAndSnowService;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.workflow.WorkflowConstants;

import net.sf.json.JSONObject;

@TaskDescription(description = "used to create trace ticket for different ticket type", mockable = true, outputExample = "SASRV41023348/CHNGE41747980/DECOM41741156")
public class TraceTicketCreateTask extends BaseTask {

	private static List<String> TICKET_SERVICE = Arrays.asList("CREATE_SASRV", "CREATE_CHNGE", "CREATE_SECUR",
			"CREATE_DECOM", "CREATE_NETWK", "CREATE_TMA_CLOUD_UPDATE");

	@TaskInput(required = true, description = "ticket service used to create trace ticket,CREATE_SASRV,CREATE_CHNGE,CREATE_SECUR,CREATE_DECOM,CREATE_NETWK.etc")
	private String ticketService;

	@TaskInput(required = true, description = "ticket type (BreakFix,Build,MOPS,DNS,etc) under different ticket service")
	private String type;

	@TaskInput(required = true, description = "ticket sub type (BootStrap) under specific ticket type")
	private String subtype;

	@TaskInput(required = true, description = "the environment (Production,QA) of system associated with this ticket ")
	private String environment;

	@TaskInput(required = true, description = "ticket priority (High,Standard,Urgent)")
	private String sysadminservice_priority;

	@TaskInput(required = false, description = "ticket title,indicate the summary of ticket")
	private String title;

	@TaskInput(required = false, description = "ticket detail description")
	private String detailed_description;

	@TaskInput(required = false, description = "params in json format when creating trace ticket")
	private String ticketParams;

	@TaskInput(required = false, description = "indicate the user who creates trace ticket")
	private String requester_login;

	@Override
	public boolean validateInput(TaskContext taskContext) throws Exception {
		ticketService = taskContext.getTaskStringFormProperty("ticketservice");
		type = taskContext.getTaskStringFormProperty("type");
		subtype = taskContext.getTaskStringFormProperty("subtype");

		requester_login = taskContext.getTaskStringFormProperty("requester_login");
		if (StringUtils.isBlank(requester_login)) {
			requester_login = getWorkflowJobOwner();
		}

		environment = taskContext.getTaskStringFormProperty("environment");
		title = taskContext.getTaskStringFormProperty("title");
		detailed_description = taskContext.getTaskStringFormProperty("detailed_description");
		sysadminservice_priority = taskContext.getTaskStringFormProperty("sysadminservice_priority");

		ticketParams = taskContext.getTaskStringFormProperty("ticketParams");
		if (StringUtils.isBlank(ticketService) || StringUtils.isBlank(environment)
				|| StringUtils.isBlank(requester_login) || StringUtils.isBlank(sysadminservice_priority)
				|| StringUtils.isBlank(type) || StringUtils.isBlank(subtype)) {
			return false;
		}

		ticketService = ticketService.toUpperCase();
		if (!TICKET_SERVICE.contains(ticketService)) {
			return false;
		}
		return true;
	}

	@Override
	public TaskExecutionResult process(TaskContext workerTaskContext, TaskOutput workerTaskOutput) throws Exception {
		try {
			JSONObject inputJSONObject = JSONObject.fromObject(TaskUtils.getValidatedInputs(this));
			try {
				JSONObject paramsJSONObject = JSONObject.fromObject(ticketParams);
				inputJSONObject.putAll(paramsJSONObject);
			} catch (Exception e) {
				LOG.DEBUG(this, "no extra params used to create trace ticket");
			}
			inputJSONObject.put("site", PaasContext.getProperty("trace.site", "eBay"));
			Iterator<String> keys = inputJSONObject.keys();
			JSONObject input = new JSONObject();
			while (keys.hasNext()) {
				String key = (String) keys.next();
				if (key.equalsIgnoreCase("ticketParams") || key.equalsIgnoreCase("ticketService")
						|| key.equalsIgnoreCase("includeinput") || key.equalsIgnoreCase("dryrun")) {
					LOG.DEBUG(this, "ignore key " + key);
				} else {
					input.put(key, inputJSONObject.get(key));
				}
			}

			String ticketId = TraceAndSnowService.getService().createTraceTicketForWorkflow(input, ticketService);
			if (StringUtils.isNotBlank(ticketId)) {
				return new TaskExecutionResult(TaskExecutionStatus.COMPLETED,
						"create trace ticket successfully: " + ticketId);
			} else {
				return new TaskExecutionResult(TaskExecutionStatus.FAILED, "failure to create trace ticket");
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "failure to create trace ticket");
			return new TaskExecutionResult(TaskExecutionStatus.FAILED, "failure to create trace ticket," + e);
		}

	}

}
