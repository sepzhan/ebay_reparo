package com.ebay.cloud.reparo.api;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UnsupportedEncodingException;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.imageio.ImageIO;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.ws.rs.Consumes;
import javax.ws.rs.FormParam;
import javax.ws.rs.GET;
import javax.ws.rs.POST;
import javax.ws.rs.Path;
import javax.ws.rs.PathParam;
import javax.ws.rs.Produces;
import javax.ws.rs.QueryParam;
import javax.ws.rs.core.Context;
import javax.ws.rs.core.HttpHeaders;
import javax.ws.rs.core.MediaType;
import javax.ws.rs.core.Response;
import javax.ws.rs.core.UriInfo;

import org.apache.commons.fileupload.FileItem;
import org.apache.commons.fileupload.disk.DiskFileItemFactory;
import org.apache.commons.fileupload.servlet.ServletFileUpload;
import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.JobsResponse;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.api.data.WorkTasksReponse;
import com.ebay.cloud.reparo.api.data.WorkTasksResult;
import com.ebay.cloud.reparo.auth.AuthManager;
import com.ebay.cloud.reparo.auth.Authenticate;
import com.ebay.cloud.reparo.auth.LoginUtil;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.mongo.WorkflowInteractionTaskDAO;
import com.ebay.cloud.reparo.db.mongo.WorkflowInteractionTaskDo;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.messaging.MessagingManager;
import com.ebay.cloud.reparo.scheduler.JobId;
import com.ebay.cloud.reparo.scheduler.JobStatusDetails;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.snow.SnowClient;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.workflow.WorkflowConstants;
import com.ebay.cloud.reparo.workflow.WorkflowManager;
import com.ebay.cloud.reparo.workflow.entity.MapEntity;
import com.ebay.cloud.reparo.workflow.entity.ModelEntity;
import com.ebay.cloud.reparo.workflow.entity.ProjectMetadataEntity;
import com.ebay.cloud.reparo.workflow.entity.RoleAssignmentEntity;
import com.ebay.cloud.reparo.workflow.entity.UserProjectAndWorkflowInfo;
import com.ebay.cloud.reparo.workflow.entity.WorkTaskAppearenceDesc;
import com.ebay.cloud.reparo.workflow.entity.WorkerTaskEntity;
import com.ebay.cloud.reparo.workflow.entity.WorkflowDefinitionEntity;
import com.ebay.cloud.reparo.workflow.entity.WorkflowProjectEntity;
import com.ebay.cloud.reparo.workflow.tasks.TaskExecutionResult;
import com.ebay.cloud.reparo.workflow.util.EncryptionUtil;
import com.ebay.cloud.reparo.workflow.util.JacksonUtil;
import com.ebay.cloud.v1.common.types.ExecutionStatus;
import com.ebay.cloud.v1.common.types.JobStatus;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import net.sf.json.JSONArray;
import net.sf.json.JSONObject;

/**
 * Workflow APIs
 */
@Path("/workflow")
public class Workflow {
	private static final class Timers {
		public static final RollingTimer API = RollingTimer.getTimer("Workflow.Requests", "All workflow requests");
	}

	/**
	 * Handles GET /workflow/index
	 *
	 * @param message Optional query parameter: message
	 * @param errorMessage Optional query parameter: errorMessage
	 * @param deploymentId Optional query parameter: deploymentId
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request The HTTP servlet request
	 * @param response Request parameter
	 * @param uriInfo URI information for the request
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@GET
	@Path("/index")
	@Produces("application/json")
	public Response loadWorkflowConsole(@QueryParam("message") String message,
			@QueryParam("errorMessage") String errorMessage, @QueryParam("deploymentId") String deploymentId, 
			@QueryParam("output") String output, @QueryParam("callback") String callback, @Context final HttpHeaders headers,
			@Context HttpServletRequest request, @Context HttpServletResponse response, @Context final UriInfo uriInfo)
			throws Exception {
		RollingTimer rt = Timers.API.copy();
		rt.start();
		final EntityResponse r = new EntityResponse("ProcessDefinitionList", "ProcessDefinitionList", uriInfo, headers,
				request);

		try {
			List<Entity> entities = new ArrayList<>();

			UserProjectAndWorkflowInfo userProjectAndWorkflowInfo = WorkflowManager.instance()
					.getUserProjectAndWorkflowInfo(r.getUser());

			// WorkflowDefinition
			Collection<WorkflowDefinitionEntity> workflowDefinitions = userProjectAndWorkflowInfo
					.getWorkflowDefEntities();

			for (WorkflowDefinitionEntity workflowDefinitionEntity : workflowDefinitions) {
				entities.add(workflowDefinitionEntity.toEntity());
			}

			// Model
			Collection<ModelEntity> modelEntities = userProjectAndWorkflowInfo.getWorkflowModelEntities();
			for (ModelEntity entity : modelEntities) {
				entities.add(entity.toEntity());
			}

			// User Project
			Collection<WorkflowProjectEntity> workflowProjectEntities = userProjectAndWorkflowInfo.getProjectEntities();
			for (WorkflowProjectEntity entity : workflowProjectEntities) {
				entities.add(entity.toEntity());
			}

			// Roles
			Collection<RoleAssignmentEntity> roleAssignmentEntities = userProjectAndWorkflowInfo
					.getRoleAssignmentEntities();
			for (RoleAssignmentEntity entity : roleAssignmentEntities) {
				entities.add(entity.toEntity());
			}

			EntityResult result = new EntityResult();
			result.setResult(entities);
			result.setMetadata("deploymentId", deploymentId);
			r.setResult(result);
			r.setLabel("workflow");
			r.getStatus().setStatusCode(PaasStatus.OK);
			r.getStatus().setMessage(workflowDefinitions.size() + " Workflow Definitions found.");
			if (StringUtils.isNotBlank(errorMessage)) {
				r.getStatus().setErrorMessage(errorMessage);
			}
			if (StringUtils.isNotBlank(message)) {
				r.getStatus().setMessage(message);
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "Load Workflow Definitions Failed: " + uriInfo.getPath());
			return r.finish(output, callback, "/dashboard/workflow.jsp", e);
		}
		return r.finish(output, callback, "/dashboard/workflow.jsp");
	}

	/**
	 * Handles POST /workflow/project/{projectId}/workflow/{workflowDefinitionKey}/start
	 *
	 * @param projectId Path parameter: projectId
	 * @param workflowDefinitionKey Path parameter: workflowDefinitionKey
	 * @param workflowInputs Request parameter
	 * @param clusterName Optional query parameter: clusterName
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request The HTTP servlet request
	 * @param uriInfo URI information for the request
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@POST
	@Path("/project/{projectId}/workflow/{workflowDefinitionKey}/start")
	@Consumes(MediaType.APPLICATION_JSON)
	@Produces(MediaType.APPLICATION_JSON)
	public Response startFromAPI(@PathParam("projectId") final String projectId,
			@PathParam("workflowDefinitionKey") final String workflowDefinitionKey, String workflowInputs,
			@QueryParam("clusterName") String clusterName, @QueryParam("output") String output,
			@QueryParam("callback") String callback, @Context final HttpHeaders headers,
			@Context HttpServletRequest request, @Context final UriInfo uriInfo) {
		if (StringUtils.isBlank(output)) {
			output = "json";
		}
		
		if (StringUtils.equalsIgnoreCase(workflowDefinitionKey, "FixC3Hypervisor")){
			try {
				LOG.INFO(this, "forbid to kick off workflow Job: " + workflowDefinitionKey);
				final EntityResponse r = new EntityResponse(workflowDefinitionKey, "", uriInfo, headers, request);
				return r.finish(output, callback, "/dashboard/index.jsp",
						new Exception("forbid to kick off workflow Job: " + workflowDefinitionKey));
			}catch(Exception ignore) {}
		}
		
		return startWorkflow(clusterName, projectId, workflowDefinitionKey, workflowInputs, output, callback, headers,
				request, uriInfo);
	}

//	@POST
//	@Path("{clusterName}/project/{projectId}/workflow/{workflowDefinitionKey}/start")
//	@Consumes(MediaType.APPLICATION_JSON)
//	@Produces(MediaType.APPLICATION_JSON)
//	public Response startFromAPIByCluster(@PathParam("clusterName") String clusterName,
//			@PathParam("projectId") final String projectId,
//			@PathParam("workflowDefinitionKey") final String workflowDefinitionKey, String workflowInputs,
//			@QueryParam("output") String output, @QueryParam("callback") String callback,
//			@Context final HttpHeaders headers, @Context HttpServletRequest request, @Context final UriInfo uriInfo) {
//		if (StringUtils.isBlank(output)) {
//			output = "json";
//		}
//
//		if (StringUtils.equalsIgnoreCase(workflowDefinitionKey, "FixC3Hypervisor")){
//			try {
//				LOG.INFO(this, "forbid to kick off workflow Job: " + workflowDefinitionKey);
//				final EntityResponse r = new EntityResponse(workflowDefinitionKey, "", uriInfo, headers, request);
//				return r.finish(output, callback, "/dashboard/index.jsp",
//						new Exception("forbid to kick off workflow Job: " + workflowDefinitionKey));
//			}catch(Exception ignore) {}
//		}
//
//		return startWorkflow(clusterName, projectId, workflowDefinitionKey, workflowInputs, output, callback, headers,
//				request, uriInfo);
//	}
//
	/**
	 * Handles POST /workflow/project/{projectId}/workflow/start
	 *
	 * @param projectId Path parameter: projectId
	 * @param workflowDefinitionKey Form parameter: processDefinitionKey
	 * @param workflowInputs Form parameter: processInputs
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request The HTTP servlet request
	 * @param uriInfo URI information for the request
	 * @return the HTTP response
	 */
	@POST
	@Path("/project/{projectId}/workflow/start")
	public Response startFromWeb(@PathParam("projectId") final String projectId,
			@FormParam("processDefinitionKey") final String workflowDefinitionKey,
			@FormParam("processInputs") String workflowInputs, @QueryParam("output") String output,
			@QueryParam("callback") String callback, @Context final HttpHeaders headers,
			@Context HttpServletRequest request, @Context final UriInfo uriInfo) {
		try {
			if (StringUtils.equalsIgnoreCase(workflowDefinitionKey, "Put_Disk_Back_To_Traffic")
					|| StringUtils.equalsIgnoreCase(workflowDefinitionKey, "Take_Disk_Out_Of_Traffic")) {
				if (StringUtils.isNotBlank(workflowInputs)) {
					Pattern pattern = Pattern.compile(".*\"ticketnumber\":\"(.*?)\".*", Pattern.DOTALL);
					Matcher matcher = pattern.matcher(workflowInputs);
					if (matcher.matches()) {
						String tid = matcher.group(1);
						if (StringUtils.startsWithIgnoreCase(tid, "WFINC")) {
							String transId = SnowClient.getService().queryTransactionIdByWfincNumber(tid);
							if (StringUtils.isNotBlank(transId)) {
								workflowInputs = workflowInputs.replaceFirst(tid, transId);
							}
						}
					}
				}
			}else if (StringUtils.equalsIgnoreCase(workflowDefinitionKey, "FixC3Hypervisor")){
				try {
					LOG.INFO(this, "forbid to kick off workflow Job: " + workflowDefinitionKey);
					final EntityResponse r = new EntityResponse(workflowDefinitionKey, "", uriInfo, headers, request);
					return r.finish(output, callback, "/dashboard/index.jsp",
							new Exception("forbid to kick off workflow Job: " + workflowDefinitionKey));
				}catch(Exception ignore) {}
			}
		}catch(Exception ignore) {}

		return startWorkflow(null, projectId, workflowDefinitionKey, workflowInputs, output, callback, headers, request,
				uriInfo);
	}

	private Response startWorkflow(final String clusterName, final String projectId, final String workflowDefinitionKey,
			String workflowInputs, String output, String callback, final HttpHeaders headers,
			HttpServletRequest request, final UriInfo uriInfo) {
		RollingTimer rt = Timers.API.copy();
		rt.start();
		final EntityResponse r = new EntityResponse(workflowDefinitionKey, "", uriInfo, headers, request);

		try {
			ObjectNode inputs = JacksonUtil.readValue(workflowInputs, ObjectNode.class);
			if (inputs == null) {
				throw new Exception("Failed to convert the job inputs to json format: " + workflowInputs);
			}
			inputs.put(WorkflowConstants.WORKFLOW_OWNER, r.getUser());
			if (inputs != null && inputs.has(WorkflowConstants.WORKFLOW_SHRAK_CRON)
					&& StringUtils.isNotBlank(inputs.get(WorkflowConstants.WORKFLOW_SHRAK_CRON).asText())) {
				if (!AuthManager.getInstance().isSU(r.getUser())) {
					throw new Exception("403 Forbidden: "
							+ "You are not authorized to trigger cron job. Please contact DL-eBay-Cloud-Remediation <DL-eBay-Cloud-Remediation@ebay.com>");
				}

				// Example: WorkflowConstants.WORKFLOW_SHRAK_CRON 0 */30 * * * ?
				String cron = inputs.get(WorkflowConstants.WORKFLOW_SHRAK_CRON).asText();
				inputs.put(WorkflowConstants.WORKFLOW_TARGET, workflowDefinitionKey);
				inputs.put(WorkflowConstants.WORKFLOW_SHRAK_NAME, workflowDefinitionKey);
				inputs.put(WorkflowConstants.WORKFLOW_SHRAK_INPUT, workflowInputs);
				inputs.put(WorkflowConstants.WORKFLOW_SHRAK_PROJECT, projectId);
				JobId jobId = JobsManager.getInstance().getCronManager().scheduleWorkflowCron(workflowDefinitionKey,
						JSONObject.fromObject(inputs.toString()), cron, r.getUser());
				if (jobId != null)
					r.setId(jobId.toString());
			} else {
				Boolean scheduleResult = WorkflowManager.instance().scheduleWorkflow(r, clusterName, projectId,
						workflowDefinitionKey, inputs.toString());
				if (!scheduleResult) {
					throw new Exception(r.getStatus().getMessage());
				}
			}

			String jobid = r.getId();
			if (StringUtils.isNotBlank(jobid)
					&& (jobid.contains("WorkFlowJob") || jobid.contains("WorkflowSharkJob"))) {
				String message = String.format("workflow Job kicked off, Job id: %s for workflow %s", jobid,
						workflowDefinitionKey);
				LOG.INFO(this, message);
				if (MessagingManager.isAvailable()) {
					MessagingManager.getInstance().send(MessagingManager.CATEGORY.workflow,
							MessagingManager.TYPE.WORKFLOW, jobid, message, r.getUser());
				}

				if (!StringUtils.equalsIgnoreCase(output, "json")) {
					try {
						String redirectUrl = "/jobs/details/" + URLEncoder.encode(jobid, "UTF-8");
						return r.redirectSeeOther(redirectUrl);
					} catch (UnsupportedEncodingException e) {
						LOG.ERROR(this, e, "URLEncoder error: " + jobid);
						return r.finish(output, callback, "/dashboard/index.jsp", e);
					}
				} else {
					EntityResult result = new EntityResult();
					List<Entity> entities = new ArrayList<>();
					Entity entity = new Entity("Workflow", "WorkFlowJob", workflowDefinitionKey);
					entity.set("jobid", jobid);
					entity.set("owner", r.getUser());
					try {
						entity.set("jobdetail", PaasContext.getProperty("reparo.uri") + "/reparo/jobs/details/"
								+ URLEncoder.encode(jobid, "UTF-8") + "?output=json");
					} catch (UnsupportedEncodingException e) {
					}
					entities.add(entity);
					result.setResult(entities);
					r.setResult(result);
					r.setLabel(jobid);
					r.getStatus().setStatusCode(PaasStatus.OK);
					return r.finish(output, callback, "/dashboard/index.jsp");
				}

			} else {
				LOG.ERROR(this, "Could not kick off workflow Job: " + workflowDefinitionKey);
				return r.finish(output, callback, "/dashboard/index.jsp",
						new Exception("Could not kick off workflow Job: " + workflowDefinitionKey));
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "Could not kick off workflow Job: " + workflowDefinitionKey);
			return r.finish(output, callback, "/dashboard/index.jsp", e);
		} finally {
			rt.stop();
		}

	}

	/**
	 * Handles GET /workflow/project/{projectId}/workflow/{workflowDefinitionId}/{workflowInstanceId}/diagram
	 *
	 * @param projectId Path parameter: projectId
	 * @param workflowDefinitionId Path parameter: workflowDefinitionId
	 * @param workflowInstanceId Path parameter: workflowInstanceId
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request The HTTP servlet request
	 * @param response Request parameter
	 * @param uriInfo URI information for the request
	 * @return the HTTP response
	 */
	@GET
	@Path("/project/{projectId}/workflow/{workflowDefinitionId}/{workflowInstanceId}/diagram")
	public void loadWorkflowDiagram(@PathParam("projectId") final String projectId,
			@PathParam("workflowDefinitionId") final String workflowDefinitionId,
			@PathParam("workflowInstanceId") final String workflowInstanceId, @QueryParam("output") String output,
			@QueryParam("callback") String callback, @Context final HttpHeaders headers,
			@Context HttpServletRequest request, @Context HttpServletResponse response, @Context final UriInfo uriInfo)
			throws Exception {
		final EntityResponse r = new EntityResponse("Workflow diagram load", workflowDefinitionId, uriInfo, headers,
				request);

		RollingTimer rt = Timers.API.copy();
		rt.start();
		// String EXECUTION_ENGINE_ACCOUNT =
		// PaasContext.getProperty("workflow.engine.execution.account",
		// "_REPARO_ADMIN");
		boolean visible = false;
		WorkflowDefinitionEntity workflowDefinition = WorkflowManager.instance().getWorkflowMetadata(projectId,
				workflowDefinitionId, WorkflowConstants.WORKFLOW_EXECUTION_ENGINE_ADMIN_USER);
		if (null != workflowDefinition) {
			if (workflowDefinition.getMetadata().has("configuration")) {
				try {
					JSONArray configurations = JSONArray
							.fromObject(workflowDefinition.getMetadata().get("configuration").toString());
					if (null != configurations) {
						for (int i = 0; i < configurations.size(); i++) {
							JSONObject configuration = configurations.getJSONObject(i);
							if (configuration.containsKey("id") && configuration.getString("id")
									.equalsIgnoreCase(WorkflowConstants.WORKFLOW_VISIBLE_SCOPE)) {
								if (configuration.containsKey("value") && configuration.getString("value")
										.equalsIgnoreCase(WorkflowConstants.WORKFLOW_VISIBLE_SCOPE_PUBLIC)) {
									visible = true;
									break;
								}
							}
						}

					}
				} catch (Exception ignore) {

				}

			}
		}
		if (visible) {
			r.setUser(WorkflowConstants.WORKFLOW_EXECUTION_ENGINE_ADMIN_USER);
		}
		byte[] entity = (byte[]) WorkflowManager.instance().getWorkflowDiagram(projectId, workflowDefinitionId,
				workflowInstanceId, r.getUser());
		readImageFromBuffer(entity, response);
	}

	// Interaction

	/**
	 * Handles GET /workflow/job/{jobId}/manual
	 *
	 * @param jobId Path parameter: jobId
	 * @param style Optional query parameter: style
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request The HTTP servlet request
	 * @param response Request parameter
	 * @param uriInfo URI information for the request
	 * @return the HTTP response
	 */
	@GET
	@Path("/job/{jobId}/manual")
	public Response interactionTaskQuery(@PathParam("jobId") final String jobId, @QueryParam("style") String style,
			@QueryParam("output") String output, @QueryParam("callback") String callback,
			@Context final HttpHeaders headers, @Context HttpServletRequest request,
			@Context HttpServletResponse response, @Context final UriInfo uriInfo) {
		RollingTimer rt = Timers.API.copy();
		rt.start();
		final EntityResponse r = new EntityResponse("WorkflowInteraction", jobId, uriInfo, headers, request);

		try {
			JobStatusDetails jobDetails = SchedulerManager.getInstance().getJobStatus(JobId.createFromString(jobId));

			if (jobDetails == null) {
				throw new Exception("Job not found: " + jobId);
			}

			JSONObject jobResult = (JSONObject) jobDetails.getJobStateData().getJsonResult();
			if (!jobResult.containsKey(WorkflowConstants.WORKFLOW_LATEST_MANUAL_TASK_INFO)) {
				throw new Exception("No manual task found, please retry one moment later: " + jobId);
			}

			JSONObject taskInfo = jobResult.getJSONObject(WorkflowConstants.WORKFLOW_LATEST_MANUAL_TASK_INFO);

			String id = taskInfo.getString("id");
			WorkflowInteractionTaskDo workflowInteractionTaskDo = WorkflowInteractionTaskDAO.getInstance().findJob(id);
			if (workflowInteractionTaskDo == null) {
				throw new Exception("Failed to get the interaction task info from remote database.");
			}
			JsonNode questionnaireJson = JacksonUtil.readValue(workflowInteractionTaskDo.getQuestionnaire(),
					JsonNode.class);
			if (StringUtils.isNotBlank(workflowInteractionTaskDo.getResult())) {
				JsonNode result = JacksonUtil.readValue(workflowInteractionTaskDo.getResult(), JsonNode.class);
				((ObjectNode) questionnaireJson).put("value", result);
			}

			Entity entity = new Entity("Workflow", "WorkflowInteractionSchema", jobId);
			entity.set("introInfo", StringUtils.strip(workflowInteractionTaskDo.getIntroduction(), "\""));
			entity.set("questionnaire", questionnaireJson.toString());
			entity.set("projectId", taskInfo.getString("projectId"));
			entity.set("jobId", jobId);
			entity.set("taskDefKey", taskInfo.getString("taskDefKey"));
			entity.set("taskId", taskInfo.getString("taskId"));
			entity.set("lastUpdateAssignee",
					StringUtils.defaultString(workflowInteractionTaskDo.getLastUpdateAssignee()));

			List<Entity> entities = new ArrayList<>();
			entities.add(entity);
			EntityResult result = new EntityResult();
			result.setResult(entities);
			r.setResult(result);
			r.setLabel("workflow-interaction");
			r.getStatus().setStatusCode(PaasStatus.OK);

		} catch (Exception e) {
			LOG.ERROR(this, e, "Load Workflow Interaction Information Failed: " + uriInfo.getPath());
			if (StringUtils.equalsIgnoreCase(style, "workflow-interaction-embd")) {
				return r.finish(output, callback, "/dashboard/workflow-interaction-embd.jsp", e);
			} else {
				return r.finish(output, callback, "/dashboard/workflow-interaction.jsp", e);
			}
		}
		if (StringUtils.equalsIgnoreCase(style, "workflow-interaction-embd")) {
			return r.finish(output, callback, "/dashboard/workflow-interaction-embd.jsp");
		} else {
			return r.finish(output, callback, "/dashboard/workflow-interaction.jsp");
		}
	}

	/**
	 * Handles GET /workflow/project/{projectId}/job/{jobId}/interaction/{taskDefKey}/{taskId}
	 *
	 * @param projectId Path parameter: projectId
	 * @param jobId Path parameter: jobId
	 * @param taskDefKey Path parameter: taskDefKey
	 * @param taskId Path parameter: taskId
	 * @param style Optional query parameter: style
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request The HTTP servlet request
	 * @param response Request parameter
	 * @param uriInfo URI information for the request
	 * @return the HTTP response
	 */
	@GET
	@Path("/project/{projectId}/job/{jobId}/interaction/{taskDefKey}/{taskId}")
	public Response interactionTaskQuery(@PathParam("projectId") final String projectId,
			@PathParam("jobId") final String jobId, @PathParam("taskDefKey") final String taskDefKey,
			@PathParam("taskId") final String taskId, @QueryParam("style") String style,
			@QueryParam("output") String output, @QueryParam("callback") String callback,
			@Context final HttpHeaders headers, @Context HttpServletRequest request,
			@Context HttpServletResponse response, @Context final UriInfo uriInfo) {
		RollingTimer rt = Timers.API.copy();
		rt.start();
		final EntityResponse r = new EntityResponse("WorkflowInteraction", jobId, uriInfo, headers, request);

		try {
			String id = jobId + ":" + taskDefKey + ":" + taskId;
			WorkflowInteractionTaskDo workflowInteractionTaskDo = WorkflowInteractionTaskDAO.getInstance().findJob(id);
			if (workflowInteractionTaskDo == null) {
				throw new Exception("Failed to get the interaction task info from remote database.");
			}
			JsonNode questionnaireJson = JacksonUtil.readValue(workflowInteractionTaskDo.getQuestionnaire(),
					JsonNode.class);
			if (StringUtils.isNotBlank(workflowInteractionTaskDo.getResult())) {
				JsonNode result = JacksonUtil.readValue(workflowInteractionTaskDo.getResult(), JsonNode.class);
				((ObjectNode) questionnaireJson).put("value", result);
			}

			Entity entity = new Entity("Workflow", "WorkflowInteractionSchema", jobId);
			entity.set("introInfo", StringUtils.strip(workflowInteractionTaskDo.getIntroduction(), "\""));
			entity.set("questionnaire", questionnaireJson.toString());
			entity.set("projectId", projectId);
			entity.set("jobId", jobId);
			entity.set("taskDefKey", taskDefKey);
			entity.set("taskId", taskId);
			entity.set("lastUpdateAssignee",
					StringUtils.defaultString(workflowInteractionTaskDo.getLastUpdateAssignee()));

			List<Entity> entities = new ArrayList<>();
			entities.add(entity);
			EntityResult result = new EntityResult();
			result.setResult(entities);
			r.setResult(result);
			r.setLabel("workflow-interaction");
			r.getStatus().setStatusCode(PaasStatus.OK);

		} catch (Exception e) {
			LOG.ERROR(this, e, "Load Workflow Interaction Information Failed: " + uriInfo.getPath());
			if (StringUtils.equalsIgnoreCase(style, "workflow-interaction-embd")) {
				return r.finish(output, callback, "/dashboard/workflow-interaction-embd.jsp", e);
			} else {
				return r.finish(output, callback, "/dashboard/workflow-interaction.jsp", e);
			}
		}
		if (StringUtils.equalsIgnoreCase(style, "workflow-interaction-embd")) {
			return r.finish(output, callback, "/dashboard/workflow-interaction-embd.jsp");
		} else {
			return r.finish(output, callback, "/dashboard/workflow-interaction.jsp");
		}
	}
//
//	@POST
//	@Path("/project/{projectId}/job/{jobId}/interaction-web/{taskDefKey}/{taskId}")
//	public Response interactionTaskUpdateWeb(@PathParam("projectId") final String projectId,
//			@PathParam("jobId") final String jobId, @PathParam("taskDefKey") final String taskDefKey,
//			@PathParam("taskId") final String taskId, @FormParam("interactionResult") String interactionResult,
//			@QueryParam("output") String output, @QueryParam("callback") String callback,
//			@Context final HttpHeaders headers, @Context HttpServletRequest request,
//			@Context HttpServletResponse response, @Context final UriInfo uriInfo) throws Exception {
//		RollingTimer rt = Timers.API.copy();
//		rt.start();
//		return interactionTaskUpdate(projectId, jobId, taskDefKey, taskId, interactionResult, output, callback, headers,
//				request, response, uriInfo);
//	}
//
	/**
	 * Handles POST /workflow/job/{jobId}/manual
	 *
	 * @param jobId Path parameter: jobId
	 * @param formResult Request parameter
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request The HTTP servlet request
	 * @param response Request parameter
	 * @param uriInfo URI information for the request
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@POST
	@Path("/job/{jobId}/manual")
	@Consumes(MediaType.APPLICATION_JSON)
	@Produces(MediaType.APPLICATION_JSON)
	public Response interactionTaskUpdateAPI(@PathParam("jobId") final String jobId, String formResult,
			@QueryParam("output") String output, @QueryParam("callback") String callback,
			@Context final HttpHeaders headers, @Context HttpServletRequest request,
			@Context HttpServletResponse response, @Context final UriInfo uriInfo) throws Exception {
		RollingTimer rt = Timers.API.copy();
		rt.start();
		if (StringUtils.isBlank(output)) {
			output = "json";
		}

		JobStatusDetails jobDetails = SchedulerManager.getInstance().getJobStatus(JobId.createFromString(jobId));

		if (jobDetails == null) {
			throw new Exception("Job not found: " + jobId);
		}

		JSONObject jobResult = (JSONObject) jobDetails.getJobStateData().getJsonResult();
		if (!jobResult.containsKey(WorkflowConstants.WORKFLOW_LATEST_MANUAL_TASK_INFO)) {
			throw new Exception("No manual task found, please retry one moment later: " + jobId);
		}

		JSONObject taskInfo = jobResult.getJSONObject(WorkflowConstants.WORKFLOW_LATEST_MANUAL_TASK_INFO);

		String projectId = taskInfo.getString("projectId");
		String taskDefKey = taskInfo.getString("taskDefKey");
		String taskId = taskInfo.getString("taskId");
		return interactionTaskUpdate(projectId, jobId, taskDefKey, taskId, formResult, output, callback, headers,
				request, response, uriInfo);
	}

	/**
	 * Handles POST /workflow/project/{projectId}/job/{jobId}/interaction/{taskDefKey}/{taskId}
	 *
	 * @param projectId Path parameter: projectId
	 * @param jobId Path parameter: jobId
	 * @param taskDefKey Path parameter: taskDefKey
	 * @param taskId Path parameter: taskId
	 * @param interactionResult Request parameter
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request The HTTP servlet request
	 * @param response Request parameter
	 * @param uriInfo URI information for the request
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@POST
	@Path("/project/{projectId}/job/{jobId}/interaction/{taskDefKey}/{taskId}")
	@Consumes(MediaType.APPLICATION_JSON)
	@Produces(MediaType.APPLICATION_JSON)
	public Response interactionTaskUpdateAPI(@PathParam("projectId") final String projectId,
			@PathParam("jobId") final String jobId, @PathParam("taskDefKey") final String taskDefKey,
			@PathParam("taskId") final String taskId, String interactionResult, @QueryParam("output") String output,
			@QueryParam("callback") String callback, @Context final HttpHeaders headers,
			@Context HttpServletRequest request, @Context HttpServletResponse response, @Context final UriInfo uriInfo)
			throws Exception {
		RollingTimer rt = Timers.API.copy();
		rt.start();
		if (StringUtils.isBlank(output)) {
			output = "json";
		}
		return interactionTaskUpdate(projectId, jobId, taskDefKey, taskId, interactionResult, output, callback, headers,
				request, response, uriInfo);
	}

	private Response interactionTaskUpdate(final String projectId, final String jobId, final String taskDefKey,
			String taskId, String interactionResult, String output, String callback, final HttpHeaders headers,
			HttpServletRequest request, HttpServletResponse response, final UriInfo uriInfo) throws Exception {
		final JobsResponse r = new JobsResponse("WorkflowInteraction", jobId, uriInfo, headers, request);

		try {
			if (StringUtils.isBlank(interactionResult)) {
				throw new Exception("Empty interaction result is not allowed.");
			}

			JobStatus jobStatus = JobsManager.getInstance().details(jobId, SchedulerManager.StatusDetailLevel.ALL, 0,
					0);

			ExecutionStatus executionStatus = jobStatus.getExecutionStatus();
			if ((ExecutionStatus.COMPLETED.equals(executionStatus) || ExecutionStatus.CANCELLED.equals(executionStatus)
					|| ExecutionStatus.FAILED.equals(executionStatus))) {
				throw new Exception(
						"Job has been marked as " + executionStatus.toString() + ", no further action required.");
			}

			if (executionStatus != ExecutionStatus.PAUSED) {
				throw new Exception(
						"Job is not marked as " + ExecutionStatus.PAUSED + ", no interaction action allowed.");
			}

			String id = jobId + ":" + taskDefKey + ":" + taskId;
			WorkflowInteractionTaskDo workflowInteractionTaskDo = WorkflowInteractionTaskDAO.getInstance().findJob(id);
			if (workflowInteractionTaskDo == null) {
				throw new Exception("Failed to get the interaction task info from remote database.");
			}

			if (StringUtils.equalsIgnoreCase(workflowInteractionTaskDo.getStatus(), "DONE")) {
				throw new Exception("The interaction result has been submitted, no further action required.");
			}

			// Assignees
			Boolean found = false;
			String[] assignees = StringUtils.split(workflowInteractionTaskDo.getAssignees(), ";,");
			for (String assignee : assignees) {
				assignee = StringUtils.trim(assignee);
				if (StringUtils.contains(assignee, "@")) {
					assignee = StringUtils.trim(StringUtils.substringBefore(assignee, "@"));
				}
				if (StringUtils.equalsIgnoreCase(assignee, r.getUser())) {
					found = true;
					break;
				}
			}
			if (!found) {
				// Somebody wrong
				throw new Exception(
						String.format("Current user[%s] is not in assignee list[%s], further action is forbidden.",
								r.getUser(), workflowInteractionTaskDo.getAssignees()));
			}

			try {
				WorkflowInteractionTaskDo updateResult = WorkflowInteractionTaskDAO.getInstance().findJobAndModify(id,
						new String[] { "result", "updateDate", "lastUpdateAssignee", "status" },
						new Object[] { interactionResult, new Date(), r.getUser(), "DONE" });

				if (updateResult == null) {
					throw new Exception("Failed to update result to remote database, please retry later.");
				}
				// Resume Job
				JobsManager.getInstance().resume(r);

				String redirectUrl = "/jobs/details/" + URLEncoder.encode(jobId, "UTF-8");
				if (StringUtils.equalsIgnoreCase(output, "json")) {
					redirectUrl += "?output=json";
				}
				return r.redirectSeeOther(redirectUrl);
			} catch (Exception e) {
				throw e;
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "Process Workflow Interaction Information Failed: " + uriInfo.getPath());
			return r.finish(output, callback, "/dashboard/workflow-interaction.jsp", e);
		}
	}

	// Workflow definitions
	/**
	 * Handles GET /workflow/project/{projectId}/workflowdef/{workflowDefinitionId}/diagram
	 *
	 * @param projectId Path parameter: projectId
	 * @param workflowDefinitionId Path parameter: workflowDefinitionId
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request The HTTP servlet request
	 * @param response Request parameter
	 * @param uriInfo URI information for the request
	 * @return the HTTP response
	 */
	@GET
	@Path("/project/{projectId}/workflowdef/{workflowDefinitionId}/diagram")
	public void loadWorkflowDefDiagram(@PathParam("projectId") final String projectId,
			@PathParam("workflowDefinitionId") final String workflowDefinitionId, @QueryParam("output") String output,
			@QueryParam("callback") String callback, @Context final HttpHeaders headers,
			@Context HttpServletRequest request, @Context HttpServletResponse response, @Context final UriInfo uriInfo)
			throws Exception {
		RollingTimer rt = Timers.API.copy();
		rt.start();
		final EntityResponse r = new EntityResponse("Workflow definition diagram load", workflowDefinitionId, uriInfo,
				headers, request);

		byte[] entity = (byte[]) WorkflowManager.instance().getWorkflowDefDiagram(projectId, workflowDefinitionId,
				r.getUser());
		readImageFromBuffer(entity, response);
	}

	/**
	 * Handles POST /workflow/project/{projectId}/workflowdef/{workflowDefinitionKey}/delete
	 *
	 * @param projectId Path parameter: projectId
	 * @param workflowDefinitionKey Path parameter: workflowDefinitionKey
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request The HTTP servlet request
	 * @param uriInfo URI information for the request
	 * @return the HTTP response
	 */
	@POST
	@Path("/project/{projectId}/workflowdef/{workflowDefinitionKey}/delete")
	public Response deleteWorkflowDef(@PathParam("projectId") final String projectId,
			@PathParam("workflowDefinitionKey") final String workflowDefinitionKey, @QueryParam("output") String output,
			@QueryParam("callback") String callback, @Context final HttpHeaders headers,
			@Context HttpServletRequest request, @Context final UriInfo uriInfo) throws Exception {
		RollingTimer rt = Timers.API.copy();
		rt.start();
		final EntityResponse r = new EntityResponse("deleteWorkflowDefinition", workflowDefinitionKey, uriInfo, headers,
				request);

		WorkflowManager.instance().deleteWorkflowDefinition(projectId, workflowDefinitionKey, r.getUser());

		String message = "Workflow has been deleted successfully: " + workflowDefinitionKey;
		if (MessagingManager.isAvailable()) {
			MessagingManager.getInstance().send(MessagingManager.CATEGORY.workflow, MessagingManager.TYPE.WORKFLOW,
					workflowDefinitionKey, message, r.getUser());
		}
		return r.redirectSeeOther("/workflow/index?message=" + URLEncoder.encode(message, "UTF-8"));
	}

	/**
	 * Handles POST /workflow/project/{projectId}/workflowdef/{workflowDefinitionId}/rollback
	 *
	 * @param projectId Path parameter: projectId
	 * @param workflowDefinitionId Path parameter: workflowDefinitionId
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request The HTTP servlet request
	 * @param uriInfo URI information for the request
	 * @return the HTTP response
	 */
	@POST
	@Path("/project/{projectId}/workflowdef/{workflowDefinitionId}/rollback")
	public Response rollbackWorkflowDef(@PathParam("projectId") final String projectId,
			@PathParam("workflowDefinitionId") final String workflowDefinitionId, @QueryParam("output") String output,
			@QueryParam("callback") String callback, @Context final HttpHeaders headers,
			@Context HttpServletRequest request, @Context final UriInfo uriInfo) throws Exception {
		RollingTimer rt = Timers.API.copy();
		rt.start();

		final EntityResponse r = new EntityResponse("rollbackWorkflowDefinition", workflowDefinitionId, uriInfo,
				headers, request);

		WorkflowManager.instance().rollbackWorkflowDefinition(projectId, workflowDefinitionId, r.getUser());

		String message = "Workflow has been rollbacked successfully: " + workflowDefinitionId;
		MessagingManager.getInstance().send(MessagingManager.CATEGORY.workflow, MessagingManager.TYPE.WORKFLOW,
				workflowDefinitionId, message, r.getUser());
		return r.redirectSeeOther("/workflow/index?message=" + URLEncoder.encode(message, "UTF-8"));
	}

	/**
	 * Handles GET /workflow/project/{projectId}/workflowdef/{workflowDefinitionId}/json
	 *
	 * @param projectId Path parameter: projectId
	 * @param workflowDefinitionId Path parameter: workflowDefinitionId
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request The HTTP servlet request
	 * @param response Request parameter
	 * @param uriInfo URI information for the request
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@GET
	@Path("/project/{projectId}/workflowdef/{workflowDefinitionId}/json")
	@Produces("application/json")
	public Response workflowDefTaskPosition(@PathParam("projectId") final String projectId,
			@PathParam("workflowDefinitionId") final String workflowDefinitionId, @QueryParam("output") String output,
			@QueryParam("callback") String callback, @Context final HttpHeaders headers,
			@Context HttpServletRequest request, @Context HttpServletResponse response, @Context final UriInfo uriInfo)
			throws Exception {

		RollingTimer rt = Timers.API.copy();
		rt.start();
		final WorkTasksReponse r = new WorkTasksReponse("WorkerTasks", "WorkerTasks", uriInfo, headers, request);

		try {

			List<WorkTaskAppearenceDesc> workTasksAppearenceDesc = WorkflowManager.instance()
					.getTasksAppearenceDesc(projectId, workflowDefinitionId, r.getUser());
			WorkTasksResult result = new WorkTasksResult(workTasksAppearenceDesc);

			r.setResult(result);
			r.setLabel("taskDescs");
			r.getStatus().setStatusCode(PaasStatus.OK);
			return r.finish(output, callback, "/dashboard/workertasks.jsp");
		} catch (Exception e) {
			LOG.ERROR(this, e, "Load Workflow List Failed: " + uriInfo.getPath());

			return r.finish(output, callback, "/dashboard/workertasks.jsp", e);
		}
	}

	// Workflow Models
	// /v2/project/{projectId}/model
	/**
	 * Handles POST /workflow/project/{projectId}/model
	 *
	 * @param projectId Path parameter: projectId
	 * @param name Form parameter: modelName
	 * @param description Form parameter: modelDescription
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request The HTTP servlet request
	 * @param uriInfo URI information for the request
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@POST
	@Path("/project/{projectId}/model")
	@Produces(MediaType.APPLICATION_JSON)
	public Response createModel(@PathParam("projectId") final String projectId,
			@FormParam("modelName") final String name, @FormParam("modelDescription") final String description,
			@QueryParam("output") String output, @QueryParam("callback") String callback,
			@Context final HttpHeaders headers, @Context HttpServletRequest request, @Context final UriInfo uriInfo) {
		RollingTimer rt = Timers.API.copy();
		rt.start();
		final EntityResponse r = new EntityResponse("createModel", "createModel", uriInfo, headers, request);

		String modelId = WorkflowManager.instance().createModel(projectId, name, description, r.getUser());
		if (StringUtils.isNotBlank(modelId)) {
			String message = "Workflow model created with modelId: " + modelId;
			if (MessagingManager.isAvailable()) {
				MessagingManager.getInstance().send(MessagingManager.CATEGORY.workflow, MessagingManager.TYPE.WORKFLOW,
						modelId, message, r.getUser());
			}
			return r.redirectSeeOther(WorkflowManager.instance().getWorkflowEngineHost() + "/editor/model/" + modelId
					+ "?callback=" + PaasContext.getProperty("reparo.uri") + "/reparo/workflow/index?modelId=" + modelId
					+ "#workspace");
		}
		String errorMessage = "Workflow model create failed.";
		return r.redirectSeeOther("/workflow/index?errorMessage=" + errorMessage + "#workspace");
	}
//
	/**
	 * Handles POST /workflow/project/{projectId}/model/{modelId}/deploy
	 *
	 * @param projectId Path parameter: projectId
	 * @param modelId Path parameter: modelId
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request The HTTP servlet request
	 * @param uriInfo URI information for the request
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@POST
	@Path("/project/{projectId}/model/{modelId}/deploy")
	@Produces(MediaType.APPLICATION_JSON)
	public Response activateModel(@PathParam("projectId") final String projectId,
			@PathParam("modelId") final String modelId, @QueryParam("output") String output,
			@QueryParam("callback") String callback, @Context final HttpHeaders headers,
			@Context HttpServletRequest request, @Context final UriInfo uriInfo) throws UnsupportedEncodingException {
		RollingTimer rt = Timers.API.copy();
		rt.start();
		final EntityResponse r = new EntityResponse("activateModel", "activateModel", uriInfo, headers, request);

		String deploymentId = "";
		try {
			deploymentId = WorkflowManager.instance().deployModel(projectId, modelId, r.getUser());
		} catch (Exception e) {
			String errorMessage = "Workflow model activate failed: " + e.getMessage();
			return r.redirectSeeOther("/workflow/index?modelId=" + modelId + "&errorMessage="
					+ URLEncoder.encode(errorMessage, "UTF-8") + "#workspace");
		}
		String message = "Workflow model(" + modelId + ") activated with id = " + deploymentId;
		if (MessagingManager.isAvailable()) {
			MessagingManager.getInstance().send(MessagingManager.CATEGORY.workflow, MessagingManager.TYPE.WORKFLOW,
					modelId, message, r.getUser());
		}
		return r.redirectSeeOther(
				"/workflow/index?deploymentId=" + deploymentId + "&message=" + URLEncoder.encode(message, "UTF-8"));
	}
//
	/**
	 * Handles GET /workflow/project/{projectId}/model/{modelId}/edit
	 *
	 * @param projectId Path parameter: projectId
	 * @param modelId Path parameter: modelId
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request The HTTP servlet request
	 * @param uriInfo URI information for the request
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@GET
	@Path("/project/{projectId}/model/{modelId}/edit")
	@Produces(MediaType.APPLICATION_JSON)
	public Response editModel(@PathParam("projectId") final String projectId,
			@PathParam("modelId") final String modelId, @QueryParam("output") String output,
			@QueryParam("callback") String callback, @Context final HttpHeaders headers,
			@Context HttpServletRequest request, @Context final UriInfo uriInfo) {
		RollingTimer rt = Timers.API.copy();
		rt.start();
		final EntityResponse r = new EntityResponse("editModel", "editModel", uriInfo, headers, request);

		String message = "Workflow model in editing with modelId: " + modelId;
		if (MessagingManager.isAvailable()) {
			MessagingManager.getInstance().send(MessagingManager.CATEGORY.workflow, MessagingManager.TYPE.WORKFLOW,
					modelId, message, r.getUser());
		}
		return r.redirectSeeOther(WorkflowManager.instance().getWorkflowEngineHost() + "/api/v2/project/" + projectId
				+ "/model/" + modelId + "/edit?callback=" + PaasContext.getProperty("reparo.uri")
				+ "/reparo/workflow/index?modelId=" + modelId + "#workspace");
	}

	/**
	 * Handles GET /workflow/project/{projectId}/model/{modelId}/export/{type}
	 *
	 * @param projectId Path parameter: projectId
	 * @param modelId Path parameter: modelId
	 * @param type Path parameter: type
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request The HTTP servlet request
	 * @param response Request parameter
	 * @param uriInfo URI information for the request
	 * @return the HTTP response
	 */
	@GET
	@Path("/project/{projectId}/model/{modelId}/export/{type}")
	public Response exportModel(@PathParam("projectId") final String projectId,
			@PathParam("modelId") final String modelId, @PathParam("type") final String type,
			@QueryParam("output") String output, @QueryParam("callback") String callback,
			@Context final HttpHeaders headers, @Context HttpServletRequest request,
			@Context HttpServletResponse response, @Context final UriInfo uriInfo) {
		RollingTimer rt = Timers.API.copy();
		rt.start();
		final EntityResponse r = new EntityResponse("Export", modelId, uriInfo, headers, request);

		String urlstr = WorkflowManager.instance().getWorkflowEngineHost() + "/api/v2/project/" + projectId + "/model/"
				+ modelId + "/export/" + type;
		String message = "Workflow Model has been exported: " + modelId;
		if (MessagingManager.isAvailable()) {
			MessagingManager.getInstance().send(MessagingManager.CATEGORY.workflow, MessagingManager.TYPE.WORKFLOW,
					modelId, message, r.getUser());
		}
		return r.redirectSeeOther(urlstr);
	}

	/**
	 * Handles POST /workflow/project/{projectId}/model/{modelId}/delete
	 *
	 * @param projectId Path parameter: projectId
	 * @param modelId Path parameter: modelId
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request The HTTP servlet request
	 * @param uriInfo URI information for the request
	 * @return the HTTP response
	 */
	@POST
	@Path("/project/{projectId}/model/{modelId}/delete")
	public Response deleteModel(@PathParam("projectId") final String projectId,
			@PathParam("modelId") final String modelId, @QueryParam("output") String output,
			@QueryParam("callback") String callback, @Context final HttpHeaders headers,
			@Context HttpServletRequest request, @Context final UriInfo uriInfo) throws UnsupportedEncodingException {
		RollingTimer rt = Timers.API.copy();
		rt.start();
		final EntityResponse r = new EntityResponse("createModel", "createModel", uriInfo, headers, request);

		WorkflowManager.instance().deleteModel(projectId, modelId, r.getUser());

		String message = "Workflow Model has been deleted successfully: " + modelId;
		if (MessagingManager.isAvailable()) {
			MessagingManager.getInstance().send(MessagingManager.CATEGORY.workflow, MessagingManager.TYPE.WORKFLOW,
					modelId, message, r.getUser());
		}
		return r.redirectSeeOther("/workflow/index?message=" + URLEncoder.encode(message, "UTF-8") + "#workspace");
	}

	/**
	 * Handles POST /workflow/project/{projectId}/model/{modelId}/clone
	 *
	 * @param projectId Path parameter: projectId
	 * @param modelId Path parameter: modelId
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request The HTTP servlet request
	 * @param uriInfo URI information for the request
	 * @return the HTTP response
	 */
	@POST
	@Path("/project/{projectId}/model/{modelId}/clone")
	public Response cloneModel(@PathParam("projectId") final String projectId,
			@PathParam("modelId") final String modelId, @QueryParam("output") String output,
			@QueryParam("callback") String callback, @Context final HttpHeaders headers,
			@Context HttpServletRequest request, @Context final UriInfo uriInfo) throws UnsupportedEncodingException {
		RollingTimer rt = Timers.API.copy();
		rt.start();
		final EntityResponse r = new EntityResponse("cloneModel", "cloneModel", uriInfo, headers, request);

		try {
			String clonedId = WorkflowManager.instance().cloneModel(projectId, modelId, r.getUser());

			String message = "Workflow Model has been cloned successfully: " + modelId + " with new model id: "
					+ clonedId;
			if (MessagingManager.isAvailable()) {
				MessagingManager.getInstance().send(MessagingManager.CATEGORY.workflow, MessagingManager.TYPE.WORKFLOW,
						modelId, message, r.getUser());
			}
			return r.redirectSeeOther("/workflow/index?modelId=" + clonedId + "&message="
					+ URLEncoder.encode(message, "UTF-8") + "#workspace");
		} catch (Exception e) {
			String errorMessage = "Workflow model clone failed: " + e.getMessage();
			return r.redirectSeeOther("/workflow/index?modelId=" + modelId + "&errorMessage="
					+ URLEncoder.encode(errorMessage, "UTF-8") + "#workspace");
		}
	}

//	@GET
//	@Path("/project/{projectId}/model/{modelId}/diagram")
//	public void loadModelDiagram(@PathParam("projectId") final String projectId,
//			@PathParam("modelId") final String modelId, @QueryParam("output") String output,
//			@QueryParam("callback") String callback, @Context final HttpHeaders headers,
//			@Context HttpServletRequest request, @Context HttpServletResponse response, @Context final UriInfo uriInfo)
//			throws Exception {
//		RollingTimer rt = Timers.API.copy();
//		rt.start();
//		final EntityResponse r = new EntityResponse("Diagram Load", modelId, uriInfo, headers, request);
//		byte[] entity = (byte[]) WorkflowManager.instance().getModelDiagram(projectId, modelId, r.getUser());
//		readImageFromBuffer(entity, response);
//	}

	/**
	 * Handles GET /workflow/tasks
	 *
	 * @param taskName Optional query parameter: taskName
	 * @param message Optional query parameter: message
	 * @param errorMessage Optional query parameter: errorMessage
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request The HTTP servlet request
	 * @param response Request parameter
	 * @param uriInfo URI information for the request
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@GET
	@Path("/tasks")
	@Produces("application/json")
	public Response getWorkerTaskDescriptions(@QueryParam("taskName") final String taskName,
			@QueryParam("message") String message, @QueryParam("errorMessage") String errorMessage,
			@QueryParam("output") String output, @QueryParam("callback") String callback,
			@Context final HttpHeaders headers, @Context HttpServletRequest request,
			@Context HttpServletResponse response, @Context final UriInfo uriInfo) throws Exception {
		RollingTimer rt = Timers.API.copy();
		rt.start();
		final EntityResponse r = new EntityResponse("WorkerTasks", "WorkerTasks", uriInfo, headers, request);

		try {
			List<Entity> entities = new ArrayList<>();

			// Worker Task Definition
			Map<String, WorkerTaskEntity> workerTaskDescriptions = WorkflowManager.instance()
					.getWorkerTaskDescriptions();

			String[] workerTaskNames = workerTaskDescriptions.keySet().toArray(new String[0]);
			Arrays.sort(workerTaskNames);
			for (String workerTaskName : workerTaskNames) {
				Entity entity = new Entity("Workflow", "WorkerTask", workerTaskName);
				WorkerTaskEntity workerTaskEntity = workerTaskDescriptions.get(workerTaskName);
				entity.set("name", workerTaskName);
				entity.set("taskInputs", JacksonUtil.toJSon(workerTaskEntity.getTaskInputs()));
				entity.set("description", workerTaskEntity.getDescription());
				entity.set("mockable", workerTaskEntity.getMockable().toString());
				entity.set(WorkflowConstants.WORKFLOW_OUTPUT_EXAMPLE, workerTaskEntity.getOutputExample());
				entities.add(entity);
			}

			EntityResult result = new EntityResult();
			result.setResult(entities);
			r.setResult(result);
			r.setLabel("workertask");
			r.getStatus().setStatusCode(PaasStatus.OK);
			r.getStatus().setMessage(workerTaskDescriptions.size() + " Worker Task Definitions found.");
			if (StringUtils.isNotBlank(message)) {
				r.getStatus().setMessage(URLDecoder.decode(message, "UTF-8"));
			}
			if (StringUtils.isNotBlank(errorMessage)) {
				r.getStatus().setErrorMessage(URLDecoder.decode(errorMessage, "UTF-8"));
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "Load Worker Task List Failed: " + uriInfo.getPath());
			return r.finish(output, callback, "/dashboard/workertasks.jsp", e);
		}
		return r.finish(output, callback, "/dashboard/workertasks.jsp");
	}

	/**
	 * Handles POST /workflow/tasks/{taskname}/sync
	 *
	 * @param workerTaskName Path parameter: taskname
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request The HTTP servlet request
	 * @param response Request parameter
	 * @param uriInfo URI information for the request
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@POST
	@Path("/tasks/{taskname}/sync")
	@Produces("application/json")
	public Response syncTaskToWorkflowEngine(@PathParam("taskname") final String workerTaskName,
			@QueryParam("output") String output, @QueryParam("callback") String callback,
			@Context final HttpHeaders headers, @Context HttpServletRequest request,
			@Context HttpServletResponse response, @Context final UriInfo uriInfo) throws Exception {
		RollingTimer rt = Timers.API.copy();
		rt.start();
		final EntityResponse r = new EntityResponse("WorkerTasks", "WorkerTasks", uriInfo, headers, request);

		try {
			// Worker Task Definition
			Map<String, WorkerTaskEntity> workerTaskEntities = WorkflowManager.instance().getWorkerTaskDescriptions();
			if (!workerTaskEntities.containsKey(workerTaskName)) {
				throw new Exception("Worker Task not found: " + workerTaskName);
			}
			WorkerTaskEntity workerTaskEntity = workerTaskEntities.get(workerTaskName);
			String redirectUrl = "/workflow/tasks?taskName=" + workerTaskName;
			if (!WorkflowManager.instance().syncTaskToWorkflowEngine(workerTaskEntity, r.getUser())) {
				String errorMessage = "Sync worker task to workflow engine service failed: " + workerTaskName;
				redirectUrl += "&errorMessage=" + URLEncoder.encode(errorMessage, "UTF-8");
			} else {
				String message = "Sync worker task to workflow engine service successfully: " + workerTaskName;
				redirectUrl += "&message=" + URLEncoder.encode(message, "UTF-8");
				if (MessagingManager.isAvailable()) {
					MessagingManager.getInstance().send(MessagingManager.CATEGORY.workflow,
							MessagingManager.TYPE.WORKFLOW, workerTaskName, message, r.getUser());
				}
			}
			if (StringUtils.equalsIgnoreCase(output, "json")) {
				redirectUrl += "&output=json";
			}
			return r.redirectSeeOther(redirectUrl);
		} catch (Exception e) {
			LOG.ERROR(this, e, "Load Workflow List Failed: " + uriInfo.getPath());
			return r.finish(output, callback, "/dashboard/workertasks.jsp", e);
		}
	}

	/**
	 * Handles POST /workflow/tasks/sync
	 *
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request The HTTP servlet request
	 * @param response Request parameter
	 * @param uriInfo URI information for the request
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@POST
	@Path("/tasks/sync")
	@Produces("application/json")
	public Response syncTaskToWorkflowEngine(@QueryParam("output") String output,
			@QueryParam("callback") String callback, @Context final HttpHeaders headers,
			@Context HttpServletRequest request, @Context HttpServletResponse response, @Context final UriInfo uriInfo)
			throws Exception {
		RollingTimer rt = Timers.API.copy();
		rt.start();
		final EntityResponse r = new EntityResponse("WorkerTasks", "WorkerTasks", uriInfo, headers, request);

		try {
			// Worker Task Definition
			Map<String, WorkerTaskEntity> workerTaskEntities = WorkflowManager.instance().getWorkerTaskDescriptions();
			String redirectUrl = "/workflow/tasks";
			if (!WorkflowManager.instance().syncTasksToWorkflowEngine(workerTaskEntities.values(), r.getUser())) {
				String errorMessage = "Sync worker tasks to workflow engine service failed.";
				redirectUrl += "?errorMessage=" + URLEncoder.encode(errorMessage, "UTF-8");
			} else {
				String message = "Sync worker tasks to workflow engine service successfully.";
				redirectUrl += "?message=" + URLEncoder.encode(message, "UTF-8");
				if (MessagingManager.isAvailable()) {
					MessagingManager.getInstance().send(MessagingManager.CATEGORY.workflow,
							MessagingManager.TYPE.WORKFLOW, "WorkerTasks", message, r.getUser());
				}
			}
			if (StringUtils.equalsIgnoreCase(output, "json")) {
				redirectUrl += "&output=json";
			}
			return r.redirectSeeOther(redirectUrl);
		} catch (Exception e) {
			LOG.ERROR(this, e, "Sync worker tasks failed: " + uriInfo.getPath());
			return r.finish(output, callback, "/dashboard/workertasks.jsp", e);
		}
	}

	/**
	 * Handles POST /workflow/tasks/{taskname}/mock
	 *
	 * @param workerTaskName Path parameter: taskname
	 * @param taskInputsInJson Request parameter
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request The HTTP servlet request
	 * @param response Request parameter
	 * @param uriInfo URI information for the request
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@POST
	@Path("/tasks/{taskname}/mock")
	@Consumes(MediaType.APPLICATION_JSON)
	@Produces(MediaType.APPLICATION_JSON)
	public Response mockTask(@PathParam("taskname") final String workerTaskName, String taskInputsInJson,
			@QueryParam("output") String output, @QueryParam("callback") String callback,
			@Context final HttpHeaders headers, @Context HttpServletRequest request,
			@Context HttpServletResponse response, @Context final UriInfo uriInfo) throws Exception {
		RollingTimer rt = Timers.API.copy();
		rt.start();
		final EntityResponse r = new EntityResponse("MockWorkerTask", workerTaskName, uriInfo, headers, request);

		try {
			// Worker Task Definition
			TaskExecutionResult taskExecutionResult = WorkflowManager.instance().mockWorkerTask(workerTaskName,
					taskInputsInJson);

			if (MessagingManager.isAvailable()) {
				String message = "Task" + workerTaskName + " is in mock test with inputs: "
						+ EncryptionUtil.strEncrypt(taskInputsInJson);
				MessagingManager.getInstance().send(MessagingManager.CATEGORY.workflow, MessagingManager.TYPE.WORKFLOW,
						workerTaskName, message, r.getUser());
			}

			List<Entity> entities = new ArrayList<>();
			Entity entity = new Entity("MockWorkerTask", "TaskExecutionResult", workerTaskName);
			entity.set("taskExecutionResult", JacksonUtil.toJSon(taskExecutionResult));
			entities.add(entity);

			EntityResult result = new EntityResult();
			result.setResult(entities);
			r.setResult(result);
			r.getStatus().setStatusCode(PaasStatus.OK);
			return r.finish("json", callback, "/dashboard/workertasks.jsp");
		} catch (Exception e) {
			LOG.ERROR(this, e, "Load Workflow List Failed: " + uriInfo.getPath());
			return r.finish("json", callback, "/dashboard/workertasks.jsp", e);
		}
	}

	/**
	 * Handles POST /workflow/util/encrypt
	 *
	 * @param plainTextInJson Request parameter
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request The HTTP servlet request
	 * @param response Request parameter
	 * @param uriInfo URI information for the request
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@POST
	@Path("/util/encrypt")
	@Consumes(MediaType.APPLICATION_JSON)
	@Produces(MediaType.APPLICATION_JSON)
	public Response encryptText(String plainTextInJson, @QueryParam("output") String output,
			@QueryParam("callback") String callback, @Context final HttpHeaders headers,
			@Context HttpServletRequest request, @Context HttpServletResponse response, @Context final UriInfo uriInfo)
			throws Exception {
		RollingTimer rt = Timers.API.copy();
		rt.start();
		final EntityResponse r = new EntityResponse("EncryptText", "EncryptText", uriInfo, headers, request);

		try {
			// Worker Task Definition
			MapEntity variables = JacksonUtil.readValue(plainTextInJson, MapEntity.class);

			String encryptedString = EncryptionUtil.strEncrypt(variables.get("text").toString());

			List<Entity> entities = new ArrayList<>();
			Entity entity = new Entity("EncryptText", "Result", "Result");
			entity.set("result", encryptedString);
			entities.add(entity);

			EntityResult result = new EntityResult();
			result.setResult(entities);
			r.setResult(result);
			r.getStatus().setStatusCode(PaasStatus.OK);
			return r.finish("json", callback, "/dashboard/workertasks.jsp");
		} catch (Exception e) {
			LOG.ERROR(this, e, "Load Workflow List Failed: " + uriInfo.getPath());
			return r.finish("json", callback, "/dashboard/workertasks.jsp", e);
		}
	}

	/**
	 * Handles POST /workflow/util/generatekeystonetoken
	 *
	 * @param userInfo Request parameter
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request The HTTP servlet request
	 * @param response Request parameter
	 * @param uriInfo URI information for the request
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@POST
	@Path("/util/generatekeystonetoken")
	@Consumes(MediaType.APPLICATION_JSON)
	@Produces(MediaType.APPLICATION_JSON)
	public Response generateKeystoneToken(String userInfo, @QueryParam("output") String output,
			@QueryParam("callback") String callback, @Context final HttpHeaders headers,
			@Context HttpServletRequest request, @Context HttpServletResponse response, @Context final UriInfo uriInfo)
			throws Exception {
		RollingTimer rt = Timers.API.copy();
		rt.start();

		// Only json result supported
		output = "json";

		final EntityResponse r = new EntityResponse("GenerateWorkflowToken", "WorkflowToken", uriInfo, headers,
				request);

		try {
			MapEntity variables = JacksonUtil.readValue(userInfo, MapEntity.class);
			Map<String, String> tokenInfo = Authenticate.getKeystoneToken(null,
					variables.get("test_username").toString(), variables.get("test_password").toString(), null, false,
					null);
			String token = tokenInfo.get("token");

			List<Entity> entities = new ArrayList<>();
			Entity entity = new Entity("KeystoneToekn", "Result", "Result");
			entity.set("result", token);
			entities.add(entity);

			EntityResult result = new EntityResult();
			result.setResult(entities);
			r.setResult(result);
			r.getStatus().setStatusCode(PaasStatus.OK);
			return r.finish("json", callback, null);
		} catch (Exception e) {
			LOG.ERROR(this, e, "Generate Keystone Token Failed: " + uriInfo.getPath());
			return r.finish("json", callback, null, e);
		}
	}

	/**
	 * Handles GET /workflow/project/{projectId}/metadata
	 *
	 * @param projectId Path parameter: projectId
	 * @param message Optional query parameter: message
	 * @param errorMessage Optional query parameter: errorMessage
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request The HTTP servlet request
	 * @param response Request parameter
	 * @param uriInfo URI information for the request
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@GET
	@Path("/project/{projectId}/metadata")
	@Produces("application/json")
	public Response getProjectMetadata(@PathParam("projectId") final String projectId,
			@QueryParam("message") String message, @QueryParam("errorMessage") String errorMessage,
			@QueryParam("output") String output, @QueryParam("callback") String callback,
			@Context final HttpHeaders headers, @Context HttpServletRequest request,
			@Context HttpServletResponse response, @Context final UriInfo uriInfo) throws Exception {
		RollingTimer rt = Timers.API.copy();
		rt.start();
		final EntityResponse r = new EntityResponse("GetProjectMetadata", projectId, uriInfo, headers, request);
		output = "json"; // Only json result supported
		try {
			List<ProjectMetadataEntity> projectMetadataEntities = WorkflowManager.instance()
					.getProjectMetadata(projectId, r.getUser());

			List<Entity> entities = new ArrayList<>();

			for (ProjectMetadataEntity projectMetadataEntity : projectMetadataEntities) {
				entities.add(projectMetadataEntity.toEntity());
			}
			EntityResult result = new EntityResult();
			result.setResult(entities);
			r.setResult(result);
			r.setLabel("workflow");
			r.getStatus().setStatusCode(PaasStatus.OK);
			if (StringUtils.isNotBlank(errorMessage)) {
				r.getStatus().setErrorMessage(errorMessage);
			}
			if (StringUtils.isNotBlank(message)) {
				r.getStatus().setMessage(message);
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "Load Workflow Project Metadata Failed: " + uriInfo.getPath());
			return r.finish(output, callback, "/dashboard/workflow.jsp", e);
		}
		return r.finish(output, callback, "/dashboard/workflow.jsp");
	}

	/**
	 * Handles POST /workflow/project/{projectId}/metadata
	 *
	 * @param projectId Path parameter: projectId
	 * @param metadatasInJson Request parameter
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request The HTTP servlet request
	 * @param uriInfo URI information for the request
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@POST // Only POST and GET supported in ajax
	@Path("/project/{projectId}/metadata")
	@Consumes(MediaType.APPLICATION_JSON)
	@Produces(MediaType.APPLICATION_JSON)
	public Response createProjectMetadataFromAPI(@PathParam("projectId") final String projectId, String metadatasInJson,
			@QueryParam("output") String output, @QueryParam("callback") String callback,
			@Context final HttpHeaders headers, @Context HttpServletRequest request, @Context final UriInfo uriInfo) {
		return operateOnProjectMetadata(projectId, metadatasInJson, "Create", callback, headers, request, uriInfo);
	}
//
//	@POST // Only POST and GET supported in ajax
//	@Path("/project/{projectId}/metadata/update")
//	@Consumes(MediaType.APPLICATION_JSON)
//	@Produces(MediaType.APPLICATION_JSON)
//	public Response updateProjectMetadata(@PathParam("projectId") final String projectId, String metadatasInJson,
//			@QueryParam("output") String output, @QueryParam("callback") String callback,
//			@Context final HttpHeaders headers, @Context HttpServletRequest request, @Context final UriInfo uriInfo) {
//		return operateOnProjectMetadata(projectId, metadatasInJson, "Update", callback, headers, request, uriInfo);
//	}
//
	/**
	 * Handles POST /workflow/project/{projectId}/metadata/reset
	 *
	 * @param projectId Path parameter: projectId
	 * @param metadatasInJson Request parameter
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request The HTTP servlet request
	 * @param uriInfo URI information for the request
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@POST // Only POST and GET supported in ajax
	@Path("/project/{projectId}/metadata/reset")
	@Consumes(MediaType.APPLICATION_JSON)
	@Produces(MediaType.APPLICATION_JSON)
	public Response resetProjectMetadata(@PathParam("projectId") final String projectId, String metadatasInJson,
			@QueryParam("output") String output, @QueryParam("callback") String callback,
			@Context final HttpHeaders headers, @Context HttpServletRequest request, @Context final UriInfo uriInfo) {
		return operateOnProjectMetadata(projectId, metadatasInJson, "Reset", callback, headers, request, uriInfo);
	}
//
//	@POST // Only POST and GET supported in ajax
//	@Path("/project/{projectId}/metadata/delete")
//	@Consumes(MediaType.APPLICATION_JSON)
//	@Produces(MediaType.APPLICATION_JSON)
//	public Response deleteProjectMetadata(@PathParam("projectId") final String projectId,
//			@QueryParam("output") String output, @QueryParam("callback") String callback,
//			@Context final HttpHeaders headers, @Context HttpServletRequest request, @Context final UriInfo uriInfo) {
//		return operateOnProjectMetadata(projectId, null, "Delete", callback, headers, request, uriInfo);
//	}
//
//	@POST // Only POST and GET supported in ajax
//	@Path("/project/{projectId}/metadata/delete/{key}")
//	@Consumes(MediaType.APPLICATION_JSON)
//	@Produces(MediaType.APPLICATION_JSON)
//	public Response deleteProjectMetadataByKey(@PathParam("projectId") final String projectId,
//			@PathParam("key") final String key, @QueryParam("output") String output,
//			@QueryParam("callback") String callback, @Context final HttpHeaders headers,
//			@Context HttpServletRequest request, @Context final UriInfo uriInfo) {
//		return operateOnProjectMetadata(projectId, key, "DeleteByKey", callback, headers, request, uriInfo);
//	}

	public Response operateOnProjectMetadata(final String projectId, String metadatasInfo, String action,
			String callback, final HttpHeaders headers, HttpServletRequest request, final UriInfo uriInfo) {
		RollingTimer rt = Timers.API.copy();
		rt.start();
		final EntityResponse r = new EntityResponse(action, projectId, uriInfo, headers, request);
		try {
			Boolean operateResult = false;
			if (StringUtils.equalsIgnoreCase("create", action)) {
				operateResult = WorkflowManager.instance().createProjectMetadata(projectId, metadatasInfo, r.getUser());
			} else if (StringUtils.equalsIgnoreCase("Update", action)) {
				operateResult = WorkflowManager.instance().updateProjectMetadata(projectId, metadatasInfo, r.getUser());
			} else if (StringUtils.equalsIgnoreCase("Delete", action)) {
				operateResult = WorkflowManager.instance().deleteProjectMetadata(projectId, r.getUser());
			} else if (StringUtils.equalsIgnoreCase("DeleteByKey", action)) {
				operateResult = WorkflowManager.instance().deleteProjectMetadataByKey(projectId, metadatasInfo,
						r.getUser());
			} else if (StringUtils.equalsIgnoreCase("Reset", action)) {
				operateResult = WorkflowManager.instance().resetProjectMetadata(projectId, metadatasInfo, r.getUser());
			} else {
				throw new Exception("Invalid action found: " + action);
			}
			EntityResult result = new EntityResult();
			List<Entity> entities = new ArrayList<>();
			Entity entity = new Entity("ProjectMetadata", r.getAction(), projectId);
			entity.set(action.toLowerCase(), operateResult.toString());
			entity.set("owner", r.getUser());
			entities.add(entity);
			result.setResult(entities);
			r.setResult(result);
			r.setLabel(projectId);
			if (operateResult) {
				r.getStatus().setStatusCode(PaasStatus.OK);
			} else {
				r.getStatus().setStatusCode(PaasStatus.ERROR);
			}
			// Only json result supported
			return r.finish("json", callback, "/dashboard/index.jsp");
		} catch (Exception e) {
			LOG.ERROR(this, e, action + " Workflow Project Metadata Failed: " + uriInfo.getPath());
			// Only json result supported
			return r.finish("json", callback, "/dashboard/workflow.jsp", e);
		}
	}

	private void readImageFromBuffer(byte[] entity, HttpServletResponse response) throws IOException {
		response.setContentType("image/png");
		InputStream inputStream = null;
		OutputStream outputStream = null;
		try {
			inputStream = new ByteArrayInputStream(entity);
			outputStream = response.getOutputStream();

			BufferedImage buffImg = ImageIO.read(inputStream);
			ImageIO.write(buffImg, "png", outputStream);

			outputStream.flush();
		} finally {
			if (inputStream != null) {
				inputStream.close();
			}
			if (outputStream != null) {
				outputStream.close();
			}
		}
	}

	/**
	 * Handles POST /workflow/project/{projectId}/model/import
	 *
	 * @param projectId Path parameter: projectId
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request The HTTP servlet request
	 * @param uriInfo URI information for the request
	 * @return the HTTP response
	 */
	@POST
	@Path("/project/{projectId}/model/import")
	public Response importModel(@PathParam("projectId") final String projectId, @QueryParam("output") String output,
			@QueryParam("callback") String callback, @Context final HttpHeaders headers,
			@Context HttpServletRequest request, @Context final UriInfo uriInfo) throws UnsupportedEncodingException {
		RollingTimer rt = Timers.API.copy();
		rt.start();
		final EntityResponse r = new EntityResponse("importModel", "importModel", uriInfo, headers, request);

		try {
			if (!ServletFileUpload.isMultipartContent(request)) {
				throw new Exception("Not supported file: isMultipartContent=false");
			}

			ObjectNode objectNode = null;
			List<FileItem> multiparts = new ServletFileUpload(new DiskFileItemFactory()).parseRequest(request);
			FileItem targetFileItem = null;
			for (FileItem item : multiparts) {
				if (!item.isFormField()) {
					targetFileItem = item;
					break;
				}
			}

			objectNode = JacksonUtil.readValue(targetFileItem.getString(), ObjectNode.class);
			targetFileItem.delete();

			String modelId = WorkflowManager.instance().importModel(projectId, r.getUser(), objectNode);

			String message = "Workflow Model has been imported successfully: " + modelId;
			if (MessagingManager.isAvailable()) {
				MessagingManager.getInstance().send(MessagingManager.CATEGORY.workflow, MessagingManager.TYPE.WORKFLOW,
						modelId, message, r.getUser());
			}
			return r.redirectSeeOther("/workflow/index?modelId=" + modelId + "&message="
					+ URLEncoder.encode(message, "UTF-8") + "#workspace");
		} catch (Exception e) {
			String errorMessage = "Workflow model import failed: " + e.getMessage();
			return r.redirectSeeOther(
					"/workflow/index?errorMessage=" + URLEncoder.encode(errorMessage, "UTF-8") + "#workspace");
		}
	}
}

