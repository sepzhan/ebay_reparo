package com.ebay.cloud.reparo.api;

import java.net.URLEncoder;
import java.text.DateFormat;
import java.text.SimpleDateFormat;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.*;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.ws.rs.*;
import javax.ws.rs.core.Context;
import javax.ws.rs.core.HttpHeaders;
import javax.ws.rs.core.MediaType;
import javax.ws.rs.core.Response;
import javax.ws.rs.core.UriInfo;
import javax.ws.rs.core.Response.Status;

import com.ebay.cloud.reparo.db.mongo.data.AssetHWFaultsDAO;
import com.ebay.cloud.reparo.heatmap.sensor.SENSOR;
import com.ebay.cloud.reparo.jobs.JobsCronManager;
import com.ebay.cloud.reparo.scheduler.*;
import com.ebay.cloud.reparo.util.StringEncrypter;
import com.ebay.cloud.reparo.workflow.util.EncryptionUtil;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.google.gson.JsonArray;
import com.google.gson.JsonParser;
import org.apache.commons.lang.StringUtils;
import org.apache.commons.lang.Validate;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.JobsResponse;
import com.ebay.cloud.reparo.api.data.JobsResult;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.auth.AuthManager;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.DBAccess;
import com.ebay.cloud.reparo.db.mongo.TapperJobDAO;
import com.ebay.cloud.reparo.db.mongo.TapperJobDo;
import com.ebay.cloud.reparo.iaas.IaasManager;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobUtil;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.nova.PhantomManager;
import com.ebay.cloud.reparo.paas.PaasManager;
import com.ebay.cloud.reparo.payload.PayloadRecord;
import com.ebay.cloud.reparo.scheduler.SchedulerManager.StatusDetailLevel;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServerApp;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.util.EntityUtil;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.workflow.WorkFlowJob;
import com.ebay.cloud.reparo.workflow.WorkflowConstants;
import com.ebay.cloud.reparo.workflow.WorkflowManager;
import com.ebay.cloud.reparo.workflow.entity.WorkflowDefinitionEntity;
import com.ebay.cloud.reparo.workflow.entity.WorkflowProjectEntity;
import com.ebay.cloud.reparo.workflow.util.JacksonUtil;
import com.ebay.cloud.v1.common.types.JobStatus;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import net.sf.json.JSONArray;
import net.sf.json.JSONObject;

/**
 * Scheduler jobs query
 */
@Path("/jobs")
public class Jobs {
	/**
	 * List jobs for a given asset or service.
	 *
	 * @param id
	 *            The application service to search under (i.e.
	 *            %2FENV12345%2Fabc-app_ENV12345) or asset (i.e. ASSET0123456)
	 * @param skip
	 *            The number of items to skip (paging)
	 * @param limit
	 *            The number of items to return (paging)
	 * @param startDate
	 *            The start date to bound the search
	 * @param endDate
	 *            The end date to bound the search
	 * @param createdBy
	 *            Filter the jobs by the createdBy user
	 * @param output
	 *            Optional output type: json | html (default)
	 * @param callback
	 *            The JSON callback method to be returned with the response
	 *            object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request
	 * @param uriInfo
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@GET
	@Path("{id}")
	@Produces("application/json")
	public Response jobsOfTarget(@PathParam("id") final String id, @DefaultValue("0") @QueryParam("skip") int skip,
	                             @DefaultValue("30") @QueryParam("limit") int limit, @QueryParam("startDate") Date startDate,
	                             @QueryParam("endDate") Date endDate, @QueryParam("createdBy") String createdBy,
	                             @QueryParam("output") String output, @QueryParam("callback") String callback, @Context HttpHeaders headers,
	                             @Context HttpServletRequest request, @Context UriInfo uriInfo) {
		LOG.INFO(this, "jobs query "+id+">>>start");
		JobsResponse r = new JobsResponse("jobs", id, uriInfo, headers, request);
		r.setLabel(id);
		try {
			if (Validator.isAsset(id)) {
				String rackid = StateServer.getInstance().getRack(id, StateServer.SOURCE.DEFAULT);
				r.setParent(rackid);
			}

			Validate.notEmpty(id, "serviceid may not be empty");
			Validate.isTrue(
					Validator.isAppService(id) || Validator.isServiceInstance(id) || Validator.isAsset(id)
							|| Validator.isRack(id) || Validator.isIPAddress(id),
					"The service path is malformed; expecting application service, asset, ip or rack");
			Validate.isTrue(skip >= 0, "skip must be greater than or equal to 0");
			Validate.isTrue(limit >= 0 && limit <= PaasContext.getIntProperty("job.limit.max", 200),
					"limit must be greater than or equal to 0 and less than or equal to "
							+ PaasContext.getIntProperty("job.limit.max", 200));

			if (JobsManager.getInstance().isHealthy(r)) {
				LOG.INFO(this, "jobs query "+id+">>>nudoc start");
				JobsResult result = JobsManager.getInstance().jobs(id.trim(),
						StatusDetailLevel.JOB_SUMMARY, startDate, endDate, skip, limit, createdBy,
						null, null, null, true);
				LOG.INFO(this, "jobs query "+id+">>>nudoc end");
				for (JobStatus jobStatus : result.getResult()) {
					jobStatus.setResult(simplifyJobResult(jobStatus.getResult()));
				}
				LOG.INFO(this, "jobs query "+id+">>>all done");
				r.setResult(result);
				r.getStatus().setStatusCode(PaasStatus.OK);
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
			return r.finish(output, callback, "/dashboard/appjobs.jsp", e);
		}

		return r.finish(output, callback, "/dashboard/appjobs.jsp");
	}
	
	/**
	 * List jobs for a given asset or service filtered by job type.
	 *
	 * @param id The application service to search under (i.e. %2FENV12345%2Fabc-app_ENV12345) or asset (i.e. ASSET0123456)
	 * @param jobtype The job type to filter on
	 * @param skip The number of items to skip (paging)
	 * @param limit The number of items to return (paging)
	 * @param startDate The start date to bound the search
	 * @param endDate The end date to bound the search
	 * @param createdBy Filter the jobs by the createdBy user
	 * @param status Optional job status filter
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request
	 * @param uriInfo
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@GET
    @Path("{id}/{jobtype}")
    @Produces("application/json")
    public Response jobtypeOfTarget(@PathParam("id") final String id, @PathParam("jobtype") final String jobtype, @DefaultValue("0") @QueryParam("skip") int skip,
            @DefaultValue("30") @QueryParam("limit") int limit, @QueryParam("startDate") Date startDate,
            @QueryParam("endDate") Date endDate, @QueryParam("createdBy") String createdBy,
            @QueryParam("status") String status,
            @QueryParam("output") String output, @QueryParam("callback") String callback, @Context HttpHeaders headers,
            @Context HttpServletRequest request, @Context UriInfo uriInfo) {
        long overallStart = System.currentTimeMillis();
        long validateStart = overallStart;
        JobsResponse r = new JobsResponse("jobs", id, uriInfo, headers, request);
        r.setLabel(id);
        try {
            if (Validator.isAsset(id)) {
                String rackid = StateServer.getInstance().getRack(id, StateServer.SOURCE.DEFAULT);
                r.setParent(rackid);
            }

            Validate.notEmpty(id, "serviceid may not be empty");
            Validate.isTrue(
                    Validator.isAppService(id) || Validator.isServiceInstance(id) || Validator.isAsset(id)
                            || Validator.isRack(id) || Validator.isIPAddress(id),
                    "The service path is malformed; expecting application service, asset, ip or rack");
            Validate.isTrue(skip >= 0, "skip must be greater than or equal to 0");
            if(limit<0) {
            	limit = PaasContext.getIntProperty("job.limit.max", 200);
            }
//            Validate.isTrue(limit >= 0 && limit <= PaasContext.getIntProperty("job.limit.max", 200),
//                    "limit must be greater than or equal to 0 and less than or equal to "
//                            + PaasContext.getIntProperty("job.limit.max", 200));
	        long validateEnd = System.currentTimeMillis();
	        LOG.INFO(this, "[NSE-8117] jobtypeOfTarget validate params cost: " + (validateEnd - validateStart) + " ms");
            if (JobsManager.getInstance().isHealthy(r)) {
                long jobsStart = System.currentTimeMillis();
                JobsResult result =  JobsManager.getInstance().jobs(id.trim(), SchedulerManager.StatusDetailLevel.JOB_SUMMARY,
                        startDate,endDate,
                        skip, limit, createdBy,
                        status,
                        jobtype,null,null);
                long jobsEnd = System.currentTimeMillis();
                LOG.INFO(this, "[NSE-8117] jobtypeOfTarget JobsManager.jobs cost: " + (jobsEnd - jobsStart) + " ms");

                long simplifyStart = System.currentTimeMillis();
                for (JobStatus jobStatus : result.getResult()) {
                    jobStatus.setResult(simplifyJobResult(jobStatus.getResult()));
                }
                long simplifyEnd = System.currentTimeMillis();
                LOG.INFO(this, "[NSE-8117] jobtypeOfTarget simplifyJobResult cost: " + (simplifyEnd - simplifyStart) + " ms");

                r.setResult(result);
                r.getStatus().setStatusCode(PaasStatus.OK);
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
            return r.finish(output, callback, "/dashboard/appjobs.jsp", e);
        }
        long overallEnd = System.currentTimeMillis();
        LOG.INFO(this, "[NSE-8117] jobtypeOfTarget overall cost: " + (overallEnd - overallStart) + " ms");

        return r.finish(output, callback, "/dashboard/appjobs.jsp");
    }

	/**
	 * List the last N jobs irrespective of application service.
	 *
	 * @param skip
	 *            The number of items to skip (paging)
	 * @param limit
	 *            The number of items to return (paging)
	 * @param startDate
	 *            The start date to bound the search
	 * @param endDate
	 *            The end date to bound the search
	 * @param createdBy
	 *            Filter jobs by created by user
	 * @param output
	 *            Optional output type: json | html (default)
	 * @param callback
	 *            The JSON callback method to be returned with the response
	 *            object (optional)
	 * @param jobtype
	 *            The optional job type to filter on: recent | running | paused
	 *            | failed | cron
	 * @param jobname
	 *            The optional job name to filter on, i.e. RestartServerJob
	 * @param excludejobname
	 *            The optional job name to exclude, i.e. RegisterAssetJob
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request
	 * @param uriInfo
	 * @param statusLevel Optional query parameter: JOB_SUMMARY
	 * @param targetid Optional query parameter: targetid
	 * @param minEndDate Optional query parameter: minEndDate
	 * @param jobAliasName Optional query parameter: jobAliasName
	 * @param clusterName Optional query parameter: clusterName
	 * @param longRunningInMinutes Optional query parameter: longRunningInMinutes
	 * @param searchFromHistorySite Optional query parameter: false
	 * @param ignoreStatusMessage Optional query parameter: false
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@GET
	@Produces("application/json")
	public Response jobsRecent(
			@DefaultValue("JOB_SUMMARY") @QueryParam("statusLevel") StatusDetailLevel statusLevel,
			@DefaultValue("0") @QueryParam("skip") int skip, @DefaultValue("30") @QueryParam("limit") int limit,
			@QueryParam("targetid") String targetid, @QueryParam("startDate") String startDate,
			@QueryParam("endDate") String endDate,@QueryParam("minEndDate")String minEndDate, @QueryParam("createdBy") String createdBy,
			@QueryParam("jobtype") String jobtype, @QueryParam("jobname") String jobname, @QueryParam("jobAliasName") String jobAliasName,
			@QueryParam("excludejobname") String excludejobname, @QueryParam("clusterName") String clusterName,
			@QueryParam("longRunningInMinutes") Integer longRunningInMinutes,
			@DefaultValue("false") @QueryParam("searchFromHistorySite") Boolean searchFromHistorySite,
			@DefaultValue("false") @QueryParam("ignoreStatusMessage") Boolean ignoreStatusMessage,
			@QueryParam("output") String output, @QueryParam("callback") String callback, @Context HttpHeaders headers,
			@Context HttpServletRequest request, @Context UriInfo uriInfo) {
		JobsResponse r = new JobsResponse("jobsRecent", null, uriInfo, headers, request);
		try {
			if (!AuthManager.getInstance().isSU(r.getUser())) {
				statusLevel = StatusDetailLevel.JOB_SUMMARY;
			}
			Validate.isTrue(skip >= 0, "skip must be greater than or equal to 0");
			
			if(limit<0) {
            	limit = PaasContext.getIntProperty("job.limit.max", 200);
            }
//			Validate.isTrue(limit > 0 && limit <= PaasContext.getIntProperty("job.limit.max", 200),
//					"limit must be greater than or equal to 0 and less than or equal to "
//							+ PaasContext.getIntProperty("job.limit.max", 200));

			if (JobsManager.getInstance().isHealthy(r)) {
				JobsResult result = JobsManager.getInstance().jobs(targetid, statusLevel, getDateFromString(startDate),
						getDateFromString(endDate), getDateFromString(minEndDate), skip, limit, createdBy, jobtype, jobname, jobAliasName, excludejobname,
						clusterName, longRunningInMinutes, searchFromHistorySite, null);

				if (StatusDetailLevel.JOB_SUMMARY == statusLevel) {
					for (JobStatus jobStatus : result.getResult()) {
						jobStatus.setResult(simplifyJobResult(jobStatus.getResult()));
						if (ignoreStatusMessage != null && ignoreStatusMessage
								&& StringUtils.isNotBlank(jobStatus.getStatusMessage())) {
							jobStatus.setStatusMessage("");
						}
					}
				}

				r.setResult(result);
				r.getStatus().setStatusCode(PaasStatus.OK);
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
			return r.finish(output, callback, "/dashboard/jobs.jsp", e);
		}
		long overallEnd = System.currentTimeMillis();
		return r.finish(output, callback, "/dashboard/jobs.jsp");
	}

    /**
     * List all cron jobs.
     *
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param request
     * @param uriInfo
	 * @param output Optional output type: json | html (default)
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
	@GET
    @Path("cronJobs")
	@Produces("application/json")
	public Response cronJobs(
			@QueryParam("output") String output,
			@Context HttpHeaders headers,
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo) {
		EntityResponse r = new EntityResponse("cronJobs", null, uriInfo, headers, request);

		JobsManager jobsManager = JobsManager.getInstance();
		JobsCronManager jobsCronManager = jobsManager.getCronManager();
		JobsCronManager.checkScheduledJobsLocally();
		Map<String, String> jobLastTriggerDate = new HashMap<String, String>();
		String url2 = "http://localhost:8080/reparo/v2/cluster/jobs/metrics/triggers";
		try {
			ArrayNode arr = LocalSchedulerMonitoring.retrieveRemoteEntityJson(url2);
			for(JsonNode node: arr) {
				String trigger = StringUtils.replace(node.get("_name").toString(),"\"","");
				if(StringUtils.isNotBlank(trigger)) {
					String jobName = StringUtils.substringBefore(node.get(trigger).get("job_NAME").toString(),".");
					if(StringUtils.isNotBlank(jobName)) {
						jobName = StringUtils.replace(StringUtils.removeEndIgnoreCase(jobName, "Job"),"\"","");
						String time = node.get(trigger).get("prev_FIRE_TIME").toString();
						if(StringUtils.isNotBlank(time)){
							LocalDateTime date = LocalDateTime.ofInstant(Instant.ofEpochMilli(Long.parseLong(time)), ZoneId.systemDefault());
							jobLastTriggerDate.put(jobName.toLowerCase(), date.toString());
						}
					}
				}
			}
		} catch (Exception ignore) {}
		List<Entity> resultList = new ArrayList<Entity>();
		for (String name : jobsCronManager.getJobs()) {
			Entity e = new Entity("cronJobs", null, null);
			String lastFire = null;
			String exp = PaasContext.getProperty("job."+name+".cron");
			if(StringUtils.isNotBlank(exp)){
				exp = StringUtils.replaceOnce(exp, " ?", "");
			}
			for(String key: jobLastTriggerDate.keySet()){
				if(StringUtils.containsIgnoreCase(key, name)){
					lastFire = jobLastTriggerDate.get(key);
					break;
				}
			}

			e.set("expression", exp);
			e.setName(name);
			e.set("lastFire", lastFire);
			e.set("isScheduled", String.valueOf(jobsCronManager.isScheduled(name)));
			resultList.add(e);
		}
		EntityResult entityResult = new EntityResult();
		entityResult.setResult(resultList);
		r.setResult(entityResult);
		r.getStatus().setStatusCode(PaasStatus.OK);
		return r.finish(output, null, null);
	}

	private String simplifyJobResult(String originResult) {
		try {
			JsonNode jresult = JacksonUtil.readValue(originResult, JsonNode.class);

			JSONObject simplifiedResult = new JSONObject();
			if (jresult.has("id")) {
				simplifiedResult.put("id", jresult.get("id").asText());
			}
			if (jresult.has("name")) {
				simplifiedResult.put("name", jresult.get("name").asText());
			}
			if (jresult.has("stage")) {
				simplifiedResult.put("stage", jresult.get("stage").asText());
			}
			if (!simplifiedResult.has("id") && jresult.has("input")) {
				ObjectNode jobInputs = (ObjectNode) jresult.get("input");
				if (jobInputs != null && jobInputs.has("id")) {
					simplifiedResult.put("id", jobInputs.get("id").asText());
				}
			}
			if (jresult.has(JobConstants.JOB_ADDITIONAL_DATA)) {
				try {
					ObjectNode additionalData = (ObjectNode) jresult.get(JobConstants.JOB_ADDITIONAL_DATA);
					if (additionalData.has(WorkflowConstants.WORKFLOW_DEFINITION_KEY)) {
						simplifiedResult.put(WorkflowConstants.WORKFLOW_DEFINITION_KEY,
								additionalData.get(WorkflowConstants.WORKFLOW_DEFINITION_KEY).asText());
					}
				} catch (Exception e) {
					// Ignore
				}
			} else if (jresult.has("input") && jresult.get("input").has(WorkflowConstants.WORKFLOW_DEFINITION_KEY)) {
				simplifiedResult.put(WorkflowConstants.WORKFLOW_DEFINITION_KEY,
						jresult.get("input").get(WorkflowConstants.WORKFLOW_DEFINITION_KEY).asText());
			}
			return simplifiedResult.toString();
		} catch (Exception e) {
			// Ignore
		}
		return null;
	}

	private Date getDateFromString(String dateString) {
		if (StringUtils.isBlank(dateString)) {
			return null;
		}

		String pattern = "yyyy-MM-dd HH:mm:ss.SSSZ";
		try {
			if (dateString.length() == "yyyy-MM-dd HH:mm:ss".length()) {
				pattern = "yyyy-MM-dd HH:mm:ss";
			} else {
				StringBuilder dateBuilder = new StringBuilder(dateString);
				Character character = dateBuilder.charAt(dateString.length() - 5);
				if (character.equals(' ')) {
					dateBuilder.setCharAt(dateString.length() - 5, '+');
					dateString = dateBuilder.toString();
				}
			}

			DateFormat df = new SimpleDateFormat(pattern);
			Date date = df.parse(dateString);
			return date;
		} catch (Exception e) {
			LOG.ERROR(this, e, String.format("Date format should be %s: %s", pattern, dateString));
		}
		return null;
	}

	/**
	 * Get summary (instance status) for a given job.
	 *
	 * @param jobid
	 *            The jobid to search under
	 * @param version
	 * 		  The API version
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@GET
	@Path("hwvalidationsummary/{jobid}")
	@Consumes(MediaType.APPLICATION_JSON)
	@Produces(MediaType.APPLICATION_JSON)
	public Response checkSummary(@PathParam("jobid") String jobid, @QueryParam("version") String version) throws Exception {
		Validate.notEmpty(jobid, "jobid may not be empty");
		JSONArray summary = null;
		try{
			summary = getSummary(jobid.trim(), StatusDetailLevel.valueOf("ALL"), 0, 0, version);
		} catch (Exception e){}
		return Response.ok(summary).build();
	}

	private JSONArray getSummary(String jobId, StatusDetailLevel statusLevel, int skip, int limit, String version) throws Exception {
		JobStatus j = JobsManager.getInstance().details(jobId.trim(), statusLevel, skip, limit);
		String jobName = JobUtil.getJobName(j.getJobId().getId());
		JsonNode jobResult = JacksonUtil.readValue(j.getResult(), JsonNode.class);
		JSONArray hwValidationCsvData = new JSONArray();

		if (jobName.equals("FixAssetJob") || jobName.equals("HealthyAssetJob")){
			String childId = jobResult.get(JobConstants.CHILD_HWV_JOB_ID) == null ? null : jobResult.get(JobConstants.CHILD_HWV_JOB_ID).asText();
			JsonNode HwValidationJobResult = null;
			if(childId!=null){
				JobStatus HwValidationJob = JobsManager.getInstance().details(childId.trim(), statusLevel, skip, limit);
				HwValidationJobResult = JacksonUtil.readValue(HwValidationJob.getResult(), JsonNode.class);
			}

			extractedScriptSummary(childId, HwValidationJobResult, hwValidationCsvData, version);
			extractedSensorSummary(jobId, jobResult, hwValidationCsvData, version);
			extractedSelSummary(jobId, jobResult, hwValidationCsvData, version);
			extractedPassThroughSummary(jobId, jobResult, hwValidationCsvData, version);
		}

		else if (jobName.equals("HWValidationJob")){
			extractedScriptSummary(jobId, jobResult, hwValidationCsvData, version);

		}
		else{
			LOG.WARN(this, "[NSE-7955]Job is not a HWValidationJob or FixAssetJob: " + jobId);
			throw new RuntimeException("Job is not a HWValidationJob or FixAssetJob: " + jobId);
		}

		return hwValidationCsvData;
	}

	private void extractedSensorSummary(String jobId, JsonNode jobResult,JSONArray hwValidationCsvData, String version) throws Exception {
		try{
			JSONObject row = new JSONObject();
			row.put("Component", "PSU (Sensor)");
			row.put("Pass/Fail", "not verified");
			row.put("Failure Summary", "N/a");
			row.put("Link to Log(s)", "no log entry");
			hwValidationCsvData.add(row);


		    String issue = jobResult.get(JobConstants.SENSOR_BATTERY_ISSUE) == null ? null : jobResult.get(JobConstants.SENSOR_BATTERY_ISSUE).asText();
			row = new JSONObject();
			row.put("Component", "Battery (Sensor)");
			row.put("Pass/Fail", "pass");
			row.put("Failure Summary", "no error found");
			row.put("Link to Log(s)", "no log entry");
			if(issue!=null) {
				JsonNode sensorRecord = jobResult.get(JobConstants.SENSOR_RECORD);
				if(sensorRecord.has(SENSOR.BATTERY.getName())){
					String sensorConsoleLogLink;
					if(version != null && version.equalsIgnoreCase("v2")){
						sensorConsoleLogLink = PaasContext.getProperty("reparo.frontend.uri", "https://reparo.muse.vip.ebay.com") + "/jobs/" + URLEncoder.encode(jobId, "UTF-8") + "?logType=sensor&sensorType=battery";
					}else {
						sensorConsoleLogLink = PaasContext.getProperty("reparo.uri", "https://reparo.stratus.ebay.com") + "/dashboard/sdrhistory.jsp?jobId=" + URLEncoder.encode(jobId, "UTF-8") + "&cbBattery=on";
					}
					row.put("Link to Log(s)", sensorConsoleLogLink);
				}

				if(StringUtils.startsWithIgnoreCase(issue,"PASS")){
					row.put("Pass/Fail", issue);
					row.put("Failure Summary", "no error found");
				}else{
					row.put("Pass/Fail", "failed");
					row.put("Failure Summary", issue);
					}
			}else{
				row.put("Pass/Fail", "not verified");
				row.put("Failure Summary", "N/a");
			}
			hwValidationCsvData.add(row);
		}
		catch(Exception e){
			LOG.ERROR(this, e, "[NSE-7955]Error occurred when processing Sensor summary for job: " + jobId);
		}
	}

	private void extractedSelSummary(String jobId, JsonNode jobResult, JSONArray hwValidationCsvData, String version) {
		try{
			List<AssetHWFaultsDAO.FaultComponent> selCheckComponents = Arrays.asList(
			        AssetHWFaultsDAO.FaultComponent.MEMORY,
			        AssetHWFaultsDAO.FaultComponent.DISK,
			        AssetHWFaultsDAO.FaultComponent.GPU,
			        AssetHWFaultsDAO.FaultComponent.CPU,
			        AssetHWFaultsDAO.FaultComponent.NIC,
			        AssetHWFaultsDAO.FaultComponent.RAID,
			        AssetHWFaultsDAO.FaultComponent.FAN,
			        AssetHWFaultsDAO.FaultComponent.MAINBOARD
			);
			for (AssetHWFaultsDAO.FaultComponent type : selCheckComponents) {
				JSONObject row = new JSONObject();
				row.put("Component", type.toString() + "(SEL)");
				row.put("Pass/Fail", "pass");
				row.put("Failure Summary", "no error found");
				row.put("Link to Log(s)", "no log entry");

				if (jobResult.get("SEL_" + type + "_ISSUE") != null) {
					String selLog = jobResult.get(JobConstants.SEL_LOG_RECORD) == null ? null : jobResult.get(JobConstants.SEL_LOG_RECORD).toString();
					if (selLog != null) {
						JsonParser jsonParser = new JsonParser();
						JsonArray selLogArray = jsonParser.parse(selLog).getAsJsonArray();
						if (!(selLogArray.size() == 0)) {
                            String selConsoleLogLink;
                            if(version != null && version.equalsIgnoreCase("v2")){
                                selConsoleLogLink = PaasContext.getProperty("reparo.frontend.uri", "https://reparo.muse.vip.ebay.com") + "/jobs/" + URLEncoder.encode(jobId, "UTF-8") + "?logType=sel";
								row.put("Link to Log(s)", selConsoleLogLink);
                            }
							else{
                                selConsoleLogLink = PaasContext.getProperty("reparo.uri", "https://reparo.stratus.ebay.com") + "/dashboard/selhistory.jsp?jobId=" + URLEncoder.encode(jobId, "UTF-8");
                            }
                            row.put("Link to Log(s)", selConsoleLogLink);

                        }
					}

					String selIssue = jobResult.get("SEL_" + type + "_ISSUE").asText();
					if(selIssue.equalsIgnoreCase("PASS")) {
						row.put("Pass/Fail", "pass");
						row.put("Failure Summary", "no error found");

					}else{
						row.put("Pass/Fail", "failed");
						row.put("Failure Summary", selIssue);
					}
				}else{
					row.put("Pass/Fail", "not verified");
					row.put("Failure Summary", "N/a");

				}
				hwValidationCsvData.add(row);
			}
		} catch (Exception e){
			LOG.ERROR(this, e, "[NSE-7955]Error occurred when processing SEL summary for job: " + jobId);
		}
	}

	private void extractedScriptSummary(String jobId, JsonNode jobResult, JSONArray hwValidationCsvData, String version) {
		try {
			String[] componentKeys = {
					JobConstants.HWVALIDATION_CPU_PERF_ERROR,
					JobConstants.HWVALIDATION_GPU_ERROR,
					JobConstants.HWVALIDATION_NVME_ERROR,
					JobConstants.HWVALIDATION_RAID_ERROR
			};
			String log = null;
			try {
				if(jobResult!=null){
					log = jobResult.get(JobConstants.SCRIPT_RECORD).asText();
				}
			} catch (Exception e) {
				LOG.WARN(this, e, "[NSE-7955]Error occurred when processing Script summary, No SCRIPT_RECORD for jobResult, job: " + jobId);
			}

			String hwValidationConsoleLogLink = "no log entry";
			for (String key : componentKeys) {
				String component = key;
				if (StringUtils.containsIgnoreCase(key, JobConstants.HWVALIDATION_CPU_PERF_ERROR)) {
					component = "CPU";
				} else if (StringUtils.containsIgnoreCase(key, JobConstants.HWVALIDATION_GPU_ERROR)) {
					component = "GPU";
				} else if (StringUtils.containsIgnoreCase(key, JobConstants.HWVALIDATION_NVME_ERROR)) {
					component = "NVME";
				} else if (StringUtils.containsIgnoreCase(key, JobConstants.HWVALIDATION_RAID_ERROR)) {
					component = "RAID";
				}
				if (log != null) {
					if(version != null && version.equalsIgnoreCase("v2")){
						hwValidationConsoleLogLink = PaasContext.getProperty("reparo.frontend.uri", "https://reparo.muse.vip.ebay.com") + "/jobs/" + URLEncoder.encode(jobId, "UTF-8") + "?logType=script&component=" + component;;
					}else{
					hwValidationConsoleLogLink = PaasContext.getProperty("reparo.uri", "https://reparo.stratus.ebay.com") + "/reparo/utilities/consolehistorylog/" + URLEncoder.encode(jobId, "UTF-8") + "/?component=" + component;
					}
				}

				JSONObject row = new JSONObject();
				row.put("Component", component + "(Script)");
				JsonNode summary = null;
				try{
					if(jobResult!=null){
						summary = jobResult.get(key);
					}
				}catch (Exception e){
					LOG.WARN(this, e, "[NSE-7955]Error occurred when get error info from jobResult during processing Script summary, job: " + jobId);
				}
				if (summary != null) {
					row.put("Link to Log(s)", hwValidationConsoleLogLink);
					if (summary.asText().equalsIgnoreCase("PASS")) {
						row.put("Pass/Fail", "pass");
						row.put("Failure Summary", "no error found");
					} else{
						row.put("Pass/Fail", "failed");
						row.put("Failure Summary", summary.asText());
					}
				} else {
					row.put("Pass/Fail", "not verified");
					row.put("Failure Summary", "N/a");
					row.put("Link to Log(s)", "no log entry");
				}
				hwValidationCsvData.add(row);
			}

			try{
				JSONObject row = new JSONObject();
				row.put("Component", "DISK(Script)");
				row.put("Pass/Fail", "not verified");
				row.put("Failure Summary", "N/a");
				row.put("Link to Log(s)", "no log entry");
				if(jobResult!=null){
					JsonNode diskErrorSummary = jobResult.get(JobConstants.HWVALIDATION_DISK_ERROR);
					JsonNode diskRWErrorSummary = jobResult.get(JobConstants.HWVALIDATION_DISK_RW_ERROR);
					if (diskErrorSummary != null || diskRWErrorSummary != null) {
						String diskLogLink = "no log entry";
						if (log != null) {
							if(version != null && version.equalsIgnoreCase("v2")){
								diskLogLink = PaasContext.getProperty("reparo.frontend.uri", "https://reparo.muse.vip.ebay.com") + "/jobs/" + URLEncoder.encode(jobId, "UTF-8") + "?logType=script&component=DISK";
							}else{
							diskLogLink =  PaasContext.getProperty("reparo.uri", "https://reparo.stratus.ebay.com") + "/reparo/utilities/consolehistorylog/" + URLEncoder.encode(jobId, "UTF-8") + "/?component=DISK";
							}
						}
						row.put("Link to Log(s)", diskLogLink);
						boolean isPass = true;
						String diskSummary = "";
						if (diskErrorSummary != null && !diskErrorSummary.asText().equalsIgnoreCase("PASS")) {
							isPass = false;
							diskSummary += diskErrorSummary.asText() + "; ";
						}
						if (diskRWErrorSummary != null && !diskRWErrorSummary.asText().equalsIgnoreCase("PASS")) {
							isPass = false;
							diskSummary += diskRWErrorSummary.asText() + "; ";
						}
						if (isPass) {
							row.put("Pass/Fail", "pass");
							row.put("Failure Summary", "no error found");
						} else {
							row.put("Pass/Fail", "failed");
							row.put("Failure Summary", StringUtils.removeEnd(diskSummary, "; "));
						}
					}
				}
				hwValidationCsvData.add(row);
			}catch (Exception e){
				LOG.WARN(this, e, "[NSE-7955]Error occurred when get error info from jobResult during processing Script DISK summary, job: " + jobId);
			}

		}catch (Exception e) {
			LOG.ERROR(this, e, "[NSE-7955]Error occurred when processing Script summary for job: " + jobId);
		}
	}

	private void extractedPassThroughSummary(String jobId, JsonNode jobResult, JSONArray hwValidationCsvData, String version) {
		try {
			String[] componentKeys = {
					JobConstants.PASSTHROUGH_ERROR
			};
			JsonNode log = null;
			try {
				if(jobResult!=null){
					log = jobResult.get(JobConstants.PASSTHROUGH_RECORD);
				}
			} catch (Exception e) {
				LOG.WARN(this, e, "Error occurred when processing Script summary, No PASSTHROUGH_RECORD for jobResult, job: " + jobId);
			}

			for (String key : componentKeys) {
				String component = key;
				JSONObject row = new JSONObject();
				row.put("Component", component);
				JsonNode summary = null;
				try{
					if(jobResult!=null){
						summary = log;
					}
				}catch (Exception e){
					LOG.WARN(this, e, "Error occurred when get error info from jobResult during processing passthrough summary, job: " + jobId);
				}
				if (summary != null) {
					row.put("Link to Log(s)", "no log entry");
					row.put("Pass/Fail", "failed");
					row.put("Failure Summary", summary.asText());
				} else {
					row.put("Pass/Fail", "not verified");
					row.put("Failure Summary", "N/a");
					row.put("Link to Log(s)", "no log entry");
				}
				hwValidationCsvData.add(row);
			}
		}catch (Exception e) {
			LOG.ERROR(this, e, "Error occurred when processing passthrough summary for job: " + jobId);
		}
	}

	/**
	 * List all details (instance status) for a given job.
	 *
	 * @param jobid
	 *            The jobid to search under
	 * @param statusLevel
	 *            The status level to search under (JOB|ALL)
	 * @param skip
	 *            The number of items to skip (paging)
	 * @param limit
	 *            The number of items to return (paging)
	 * @param serviceid
	 *            The application service the job is associated with (optional)
	 * @param output
	 *            Optional output type: json | html (default)
	 * @param callback
	 *            The JSON callback method to be returned with the response
	 *            object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request
	 * @param uriInfo
	 * @param type Optional query parameter: type
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@GET
	@Path("details/{jobid}")
	@Produces("application/json")
	public Response jobDetails(@PathParam("jobid") String jobid,
	                           @DefaultValue("ALL") @QueryParam("statusLevel") StatusDetailLevel statusLevel,
	                           @DefaultValue("0") @QueryParam("skip") int skip, @DefaultValue("0") @QueryParam("limit") int limit,
	                           @QueryParam("serviceid") String serviceid, @QueryParam("type") String type,
	                           @QueryParam("output") String output, @QueryParam("callback") String callback, @Context HttpHeaders headers,
	                           @Context HttpServletRequest request, @Context UriInfo uriInfo) {
		JobsResponse r = new JobsResponse("jobDetails", jobid, uriInfo, headers, request);
		String opage = "/dashboard/job.jsp";
		try {
			Validate.notEmpty(jobid, "jobid may not be empty");
			Validate.isTrue(skip >= 0, "skip must be greater than or equal to 0");
			Validate.isTrue(limit >= 0 && limit <= PaasContext.getIntProperty("job.limit.max", 200),
					"limit must be greater than or equal to 0 and less than or equal to "
							+ PaasContext.getIntProperty("job.limit.max", 200));

			if (Validator.isIAASJob(jobid)) {
				IaasManager.getInstance().getJobStatus(r, jobid, true);
				r.setId(jobid);
				return r.finish(output, callback, "/dashboard/iaasjob.jsp");
			} else if (Validator.isPhantomJob(jobid)) {
				PhantomManager.getInstance().getJobStatus(r, jobid, true, null);
				r.setId(jobid);
				return r.finish(output, callback, "/dashboard/phantomjob.jsp");
			} else if (Validator.isPassJob(jobid)) {
				PaasManager.getInstance().getCMPassJobStatus(r, jobid, serviceid, true);
				r.setId(jobid);
				r.setLabel(serviceid);
				return r.finish(output, callback, "/dashboard/paasjob.jsp");
			} else if (JobsManager.getInstance().isHealthy(r)) {
				if (StringUtils.equalsIgnoreCase(type, "tapper")) {
					// retrieve job id by tapper id
					TapperJobDo tapperJobDo = TapperJobDAO.getInstance().findJob(jobid);
					if (tapperJobDo != null && StringUtils.isNotBlank(tapperJobDo.getJobId())) {
						jobid = tapperJobDo.getJobId();
					} else {
						throw new Exception("Failed to retrieve the workflow job by tapper job id: " + jobid);
					}
				}
				JobStatus j = JobsManager.getInstance().details(jobid.trim(), statusLevel, skip, limit);
				if (j == null) {
					r.getStatus().setStatusCode(PaasStatus.ERROR);
					r.getStatus().setMessage("Job not found: " + jobid);
				} else {
					String jobName = JobUtil.getJobName(j.getJobId().getId());
					// Workflow Job
					if (StringUtils.equalsIgnoreCase(jobName, WorkFlowJob.class.getSimpleName())
							&& StringUtils.isNotBlank(j.getResult())) {
						JsonNode jobResult = JacksonUtil.readValue(j.getResult(), JsonNode.class);
						if (jobResult.has(WorkflowConstants.WORKFLOW_PROJECT_ID)) {
							Boolean found = true;
							String jobProjectId = jobResult.get(WorkflowConstants.WORKFLOW_PROJECT_ID).asText();
							List<WorkflowProjectEntity> workflowProjectEntities = WorkflowManager.instance()
									.getUserWorkflowProjects(r.getUser());

							for (WorkflowProjectEntity workflowProjectEntity : workflowProjectEntities) {
								if (StringUtils.equalsIgnoreCase(jobProjectId, workflowProjectEntity.getProjectId())) {
									found = true;
									break;
								}
							}

							if (!found) {
								if (jobResult.has(WorkflowConstants.WORKFLOW_DEFINITION_ID)
										|| jobResult.has(WorkflowConstants.WORKFLOW_DEFINITION_ID_LEGACY)) {
									String workflowDefinetionId = jobResult
											.has(WorkflowConstants.WORKFLOW_DEFINITION_ID)
													? jobResult.get(WorkflowConstants.WORKFLOW_DEFINITION_ID).asText()
													: jobResult.get(WorkflowConstants.WORKFLOW_DEFINITION_ID_LEGACY)
															.asText();

									WorkflowDefinitionEntity workflowDefinition = WorkflowManager.instance()
											.getWorkflowMetadata(jobProjectId, workflowDefinetionId,
													WorkflowConstants.WORKFLOW_EXECUTION_ENGINE_ADMIN_USER);
									if (null != workflowDefinition) {
										if (workflowDefinition.getMetadata().has("configuration")) {
											try {
												JSONArray configurations = JSONArray.fromObject(workflowDefinition
														.getMetadata().get("configuration").toString());
												if (null != configurations) {
													for (int i = 0; i < configurations.size(); i++) {
														JSONObject configuration = configurations.getJSONObject(i);
														if (configuration.containsKey("id")
																&& configuration.getString("id").equalsIgnoreCase(
																		WorkflowConstants.WORKFLOW_VISIBLE_SCOPE)) {
															if (configuration.containsKey("value") && configuration
																	.getString("value").equalsIgnoreCase(
																			WorkflowConstants.WORKFLOW_VISIBLE_SCOPE_PUBLIC)) {
																found = true;
																break;
															}
														}
													}

												}
											} catch (Exception ignore) {

											}

										}
									}

								}
							}

							if (!found) {
								throw new Exception("Forbidden: " + "You are not authorized to view job <strong>" + jobid
										+ "</strong>, it seems you are not in project <strong>" + jobProjectId
										+ "</strong>. Try to logout, then login.");
							}
						}
					}else {
						String jobId = j.getJobId().getId();
						try {							
							List<PayloadRecord> list = DBAccess.queryNewDB(PayloadRecord.class, "SELECT parent_name as payload FROM reparodb2.reparo_job_parent where job_id=?",jobId);
							LOG.INFO(this, "jpn read logging >>>success>>>"+jobId);
							for (PayloadRecord tr : list) {
								String parent = tr.getPayload();
								if(StringUtils.isNotBlank(parent)) {
									r.setParent(parent);
								}
							}							
						}catch(Exception e) {
							LOG.ERROR(this, e, "jpn read logging >>>fail>>>"+jobId);
						}
					}
					
					

					r.getStatus().setStatusCode(PaasStatus.OK);
					r.setResult(new JobsResult(j));
				}
				
				
				
				if (!StringUtils.isBlank(serviceid) && !"null".equals(serviceid)) {
					StateServerApp stateApp = StateServer.getInstance().getStateServerApp();
					r.setLabel(stateApp.getAppServiceProperty(serviceid.trim(), StateConstants.LABEL));
				} else {
					r.setLabel(jobid);
				}

				if (jobid.indexOf("ValidateRackJob") >= 0) {
					opage = "/dashboard/validaterack.jsp";
				}
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "Job failure: " + uriInfo.getPath());
			return r.finish(output, callback, "/dashboard/job.jsp", e);
		}

		return r.finish(output, callback, opage);
	}

	
	/**
	 * List all vendor job details (instance status) for a given job.
	 *
	 * @param jobid The jobid to search under
	 * @param statusLevel The status level to search under (JOB|ALL)
	 * @param skip The number of items to skip (paging)
	 * @param limit The number of items to return (paging)
	 * @param serviceid The application service the job is associated with (optional)
	 * @param type Optional type filter (e.g., tapper)
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request
	 * @param uriInfo
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@GET
	@Path("vendordetails/{jobid}")
	@Produces("application/json")
	public Response vendorJobDetails(@PathParam("jobid") String jobid,
			@DefaultValue("ALL") @QueryParam("statusLevel") SchedulerManager.StatusDetailLevel statusLevel,
			@DefaultValue("0") @QueryParam("skip") int skip, @DefaultValue("0") @QueryParam("limit") int limit,
			@QueryParam("serviceid") String serviceid, @QueryParam("type") String type,
			@QueryParam("output") String output, @QueryParam("callback") String callback, @Context HttpHeaders headers,
			@Context HttpServletRequest request, @Context UriInfo uriInfo) {
		JobsResponse r = new JobsResponse("jobDetails", jobid, uriInfo, headers, request);
		String opage = "/dashboard/vendorjob.jsp";
		try {
			Validate.notEmpty(jobid, "jobid may not be empty");
			Validate.isTrue(skip >= 0, "skip must be greater than or equal to 0");
			Validate.isTrue(limit >= 0 && limit <= PaasContext.getIntProperty("job.limit.max", 200),
					"limit must be greater than or equal to 0 and less than or equal to "
							+ PaasContext.getIntProperty("job.limit.max", 200));

			if (Validator.isIAASJob(jobid)) {
				IaasManager.getInstance().getJobStatus(r, jobid, true);
				r.setId(jobid);
				return r.finish(output, callback, "/dashboard/iaasjob.jsp");
			} else if (Validator.isPhantomJob(jobid)) {
				PhantomManager.getInstance().getJobStatus(r, jobid, true, null);
				r.setId(jobid);
				return r.finish(output, callback, "/dashboard/phantomjob.jsp");
			} else if (Validator.isPassJob(jobid)) {
				PaasManager.getInstance().getCMPassJobStatus(r, jobid, serviceid, true);
				r.setId(jobid);
				r.setLabel(serviceid);
				return r.finish(output, callback, "/dashboard/paasjob.jsp");
			} else if (JobsManager.getInstance().isHealthy(r)) {
				if (StringUtils.equalsIgnoreCase(type, "tapper")) {
					// retrieve job id by tapper id
					TapperJobDo tapperJobDo = TapperJobDAO.getInstance().findJob(jobid);
					if (tapperJobDo != null && StringUtils.isNotBlank(tapperJobDo.getJobId())) {
						jobid = tapperJobDo.getJobId();
					} else {
						throw new Exception("Failed to retrieve the workflow job by tapper job id: " + jobid);
					}
				}
				JobStatus j = JobsManager.getInstance().details(jobid.trim(), statusLevel, skip, limit);
				if (j == null) {
					r.getStatus().setStatusCode(PaasStatus.ERROR);
					r.getStatus().setMessage("Job not found: " + jobid);
				} else {
					String jobName = JobUtil.getJobName(j.getJobId().getId());
					// Workflow Job
					if (StringUtils.equalsIgnoreCase(jobName, WorkFlowJob.class.getSimpleName())
							&& StringUtils.isNotBlank(j.getResult())) {
						JsonNode jobResult = JacksonUtil.readValue(j.getResult(), JsonNode.class);
						if (jobResult.has(WorkflowConstants.WORKFLOW_PROJECT_ID)) {
							Boolean found = true;
							String jobProjectId = jobResult.get(WorkflowConstants.WORKFLOW_PROJECT_ID).asText();
							List<WorkflowProjectEntity> workflowProjectEntities = WorkflowManager.instance()
									.getUserWorkflowProjects(r.getUser());

							for (WorkflowProjectEntity workflowProjectEntity : workflowProjectEntities) {
								if (StringUtils.equalsIgnoreCase(jobProjectId, workflowProjectEntity.getProjectId())) {
									found = true;
									break;
								}
							}

							if (!found) {
								if (jobResult.has(WorkflowConstants.WORKFLOW_DEFINITION_ID)
										|| jobResult.has(WorkflowConstants.WORKFLOW_DEFINITION_ID_LEGACY)) {
									String workflowDefinetionId = jobResult
											.has(WorkflowConstants.WORKFLOW_DEFINITION_ID)
													? jobResult.get(WorkflowConstants.WORKFLOW_DEFINITION_ID).asText()
													: jobResult.get(WorkflowConstants.WORKFLOW_DEFINITION_ID_LEGACY)
															.asText();

									WorkflowDefinitionEntity workflowDefinition = WorkflowManager.instance()
											.getWorkflowMetadata(jobProjectId, workflowDefinetionId,
													WorkflowConstants.WORKFLOW_EXECUTION_ENGINE_ADMIN_USER);
									if (null != workflowDefinition) {
										if (workflowDefinition.getMetadata().has("configuration")) {
											try {
												JSONArray configurations = JSONArray.fromObject(workflowDefinition
														.getMetadata().get("configuration").toString());
												if (null != configurations) {
													for (int i = 0; i < configurations.size(); i++) {
														JSONObject configuration = configurations.getJSONObject(i);
														if (configuration.containsKey("id")
																&& configuration.getString("id").equalsIgnoreCase(
																		WorkflowConstants.WORKFLOW_VISIBLE_SCOPE)) {
															if (configuration.containsKey("value") && configuration
																	.getString("value").equalsIgnoreCase(
																			WorkflowConstants.WORKFLOW_VISIBLE_SCOPE_PUBLIC)) {
																found = true;
																break;
															}
														}
													}

												}
											} catch (Exception ignore) {

											}

										}
									}

								}
							}

							if (!found) {
								throw new Exception("Forbidden: " + "You are not authorized to view job <strong>" + jobid
										+ "</strong>, it seems you are not in project <strong>" + jobProjectId
										+ "</strong>. Try to logout, then login.");
							}
						}
					}else {
						String jobId = j.getJobId().getId();
						try {							
							List<PayloadRecord> list = DBAccess.queryNewDB(PayloadRecord.class, "SELECT parent_name as payload FROM reparodb2.reparo_job_parent where job_id=?",jobId);
							LOG.INFO(this, "jpn read logging >>>success>>>"+jobId);
							for (PayloadRecord tr : list) {
								String parent = tr.getPayload();
								if(StringUtils.isNotBlank(parent)) {
									r.setParent(parent);
								}
							}							
						}catch(Exception e) {
							LOG.ERROR(this, e, "jpn read logging >>>fail>>>"+jobId);
						}
					}
					
					

					r.getStatus().setStatusCode(PaasStatus.OK);
					r.setResult(new JobsResult(j));
				}
				
				
				
				if (!StringUtils.isBlank(serviceid) && !"null".equals(serviceid)) {
					StateServerApp stateApp = StateServer.getInstance().getStateServerApp();
					r.setLabel(stateApp.getAppServiceProperty(serviceid.trim(), StateConstants.LABEL));
				} else {
					r.setLabel(jobid);
				}

				if (jobid.indexOf("ValidateRackJob") >= 0) {
					opage = "/dashboard/validaterack.jsp";
				}
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "Job failure: " + uriInfo.getPath());
			return r.finish(output, callback, "/dashboard/job.jsp", e);
		}

		return r.finish(output, callback, opage);
	}
	
	
	/**
	 * Search all jobs for the term (or jobid provided)
	 *
	 * @param jobsearch
	 *            The IAAS or Reparo jobid or term to search under
	 * @param skip
	 *            The number of items to skip (paging)
	 * @param limit
	 *            The number of items to return (paging)
	 * @param jobtype
	 *            The optional job type to filter on: recent | running | paused
	 *            | failed | cron
	 * @param output
	 *            Optional output type: json | html (default)
	 * @param callback
	 *            The JSON callback method to be returned with the response
	 *            object (optional)
	 * @param headers
	 * @param request
	 * @param uriInfo
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	/**
	 * Search all jobs for the term (or jobid provided).
	 *
	 * @param jobsearch The IAAS or Reparo jobid or term to search under
	 * @param skip The number of items to skip (paging)
	 * @param limit The number of items to return (paging)
	 * @param jobname The optional job name to filter on
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request
	 * @param uriInfo
	 * @param jobName Optional query parameter: jobname
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@GET
	@Path("search/{jobsearch}")
	@Produces("application/json")
	public Response jobSearch(@PathParam("jobsearch") String jobsearch, @DefaultValue("0") @QueryParam("skip") int skip,
			@DefaultValue("30") @QueryParam("limit") int limit, @QueryParam("jobname") String jobName,
			@QueryParam("output") String output, @QueryParam("callback") String callback, @Context HttpHeaders headers,
			@Context HttpServletRequest request, @Context UriInfo uriInfo) {
		long overallStart = System.currentTimeMillis();
		jobsearch = StringUtils.trim(jobsearch);
		JobsResponse r = new JobsResponse("jobSearch", jobsearch, uriInfo, headers, request);
		r.setLabel(jobsearch);
		try {
			Validate.notEmpty(jobsearch, "jobsearch may not be empty");
			Validate.isTrue(skip >= 0, "skip must be greater than or equal to 0");
			Validate.isTrue(limit >= 0 && limit <= PaasContext.getIntProperty("job.limit.max", 200),
					"limit must be greater than or equal to 0 and less than or equal to "
							+ PaasContext.getIntProperty("job.limit.max", 200));

			if (Validator.isIAASJob(jobsearch)) {
				IaasManager.getInstance().getJobStatus(r, jobsearch, true);
				r.setId(jobsearch);
				return r.finish(output, callback, "/dashboard/iaasjob.jsp");
			} else if (Validator.isJob(jobsearch) && JobsManager.getInstance().isHealthy(r)) {
				JobStatus j = JobsManager.getInstance().details(jobsearch.trim(),
						StatusDetailLevel.ALL, skip, limit);
				if (j == null) {
					r.getStatus().setStatusCode(PaasStatus.ERROR);
					r.getStatus().setMessage("Job not found: " + jobsearch);
				} else {
					r.getStatus().setStatusCode(PaasStatus.OK);
					r.setResult(new JobsResult(j));
				}
			} else if (JobsManager.getInstance().isHealthy(r)) {
				JobsResult result = JobsManager.getInstance().searchJobs(jobsearch, skip, limit, jobName);
				// if(StatusDetailLevel.JOB_SUMMARY == statusLevel) {
				for (JobStatus jobStatus : result.getResult()) {
					jobStatus.setResult(simplifyJobResult(jobStatus.getResult()));
				}
				// }
				r.setResult(result);
				r.getStatus().setStatusCode(PaasStatus.OK);
				long overallEnd = System.currentTimeMillis();
				LOG.INFO(this, "[NSE-8117-jobSearch] jobSearch call next request cost: " + (overallEnd - overallStart) + " ms");
				return r.finish(output, callback, "/dashboard/jobs.jsp");
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "Job failure: " + uriInfo.getPath());
			return r.finish(output, callback, "/dashboard/job.jsp", e);
		}

		return r.finish(output, callback, "/dashboard/job.jsp");
	}

	/**
	 * Cancel a job.
	 *
	 * @param jobid
	 *            The jobid to cancel
	 * @param audit
	 *            An audit string to associate with this task (reason)
	 * @param serviceid
	 *            The application service the job is associated with (optional)
	 * @param output
	 *            Optional output type: json | html (default)
	 * @param callback
	 *            The JSON callback method to be returned with the response
	 *            object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request
	 * @param uriInfo
	 * @param response Request parameter
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@GET
	@Path("cancel/{jobid}")
	@Produces("application/json")
	public Response jobCancel(@PathParam("jobid") final String jobid, @QueryParam("audit") String audit,
			@QueryParam("serviceid") String serviceid, @QueryParam("output") String output,
			@QueryParam("callback") String callback, @Context HttpHeaders headers, @Context HttpServletRequest request,
			@Context HttpServletResponse response, @Context UriInfo uriInfo) {
		JobsResponse r = new JobsResponse("jobCancel", jobid, uriInfo, headers, request);
		try {
			Validate.notEmpty(jobid, "jobid may not be empty");

			if (!r.hasPermission(request, false)) {
				return r.finish(output, callback, "/dashboard/index.jsp");
			}

			if (!StringUtils.isBlank(serviceid) && !"null".equals(serviceid)) {
				StateServerApp stateApp = StateServer.getInstance().getStateServerApp();
				EntityResult result = stateApp.applicationService(serviceid.trim());
				Validate.isTrue((result.getTotalNum() == 1),
						String.format("App service '%s' doesn't exist in CMS", serviceid));
				r.setLabel(EntityUtil.getLabel(result, null, true, null));
			} else {
				r.setLabel(jobid);
			}

			if (JobsManager.getInstance().isHealthy(r)) {
				JobsManager.getInstance().cancel(r);
				if (!StringUtils.isBlank(audit)) {
					LOG.AUDIT("CANCEL", jobid, r.getUser(), audit);
				}
				return r.redirect("/jobs/details/" + URLEncoder.encode(jobid, "UTF-8"), true);
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "Job failure: " + uriInfo.getPath());
			return r.finish(output, callback, "/dashboard/jobs.jsp", e);
		}

		return r.finish(output, callback, "/dashboard/jobs.jsp");
	}

	/**
	 * Force cancel a job.
	 *
	 * @param jobid
	 *            The jobid to cancel
	 * @param output
	 *            Optional output type: json | html (default)
	 * @param callback
	 *            The JSON callback method to be returned with the response
	 *            object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request
	 * @param uriInfo
	 * @param response Request parameter
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@GET
	@Path("forceCancel/{jobid}")
	@Produces("application/json")
	public Response jobForceCancel(@PathParam("jobid") final String jobid, @QueryParam("output") String output,
			@QueryParam("callback") String callback, @Context HttpHeaders headers, @Context HttpServletRequest request,
			@Context HttpServletResponse response, @Context UriInfo uriInfo) {
		JobsResponse r = new JobsResponse("jobForceCancel", jobid, uriInfo, headers, request);
		r.setLabel(jobid);
		try {
			Validate.notEmpty(jobid, "jobid may not be empty");

			if (!r.hasPermission(request, false)) {
				return r.finish(output, callback, "/dashboard/index.jsp");
			}

			if (JobsManager.getInstance().isHealthy(r)) {
				JobsManager.getInstance().forceCancel(r);
				return r.redirect("/jobs/details/" + URLEncoder.encode(jobid, "UTF-8"), true);
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "Job failure: " + uriInfo.getPath());
			return r.finish(output, callback, "/dashboard/jobs.jsp", e);
		}

		return r.finish(output, callback, "/dashboard/jobs.jsp");
	}

	/**
	 * Resume a job.
	 *
	 * @param jobid
	 *            The jobid to resume
	 * @param audit
	 *            An audit string to associate with this task (reason)
	 * @param serviceid
	 *            The application service the job is associated with (optional)
	 * @param output
	 *            Optional output type: json | html (default)
	 * @param callback
	 *            The JSON callback method to be returned with the response
	 *            object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request
	 * @param uriInfo
	 * @param type Optional query parameter: type
	 * @param response Request parameter
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@POST
	@Path("resume/{jobid}")
	@Produces("application/json")
	public Response jobResume(@PathParam("jobid") String jobid, @QueryParam("audit") String audit,
			@QueryParam("serviceid") String serviceid, @QueryParam("type") String type,
			@QueryParam("output") String output, @QueryParam("callback") String callback, @Context HttpHeaders headers,
			@Context HttpServletRequest request, @Context HttpServletResponse response, @Context UriInfo uriInfo) {
		JobsResponse r = new JobsResponse("jobResume", jobid, uriInfo, headers, request);
		try {
			if (StringUtils.equalsIgnoreCase(type, "tapper")) {
				// retrieve job id by tapper id
				TapperJobDo tapperJobDo = TapperJobDAO.getInstance().findJob(jobid);
				if (tapperJobDo != null && StringUtils.isNotBlank(tapperJobDo.getJobId())) {
					jobid = tapperJobDo.getJobId();
					r.setId(jobid);
				} else {
					throw new Exception("Failed to retrieve the workflow job by tapper job id: " + jobid);
				}
			}
			Validate.notEmpty(jobid, "jobid may not be empty");
			if (!r.hasPermission(request, false)) {
				return r.finish("json", callback, "/dashboard/index.jsp");
			}

			Entity appEntity = null;
			if (!StringUtils.isBlank(serviceid) && !"null".equals(serviceid)) {
				StateServerApp stateApp = StateServer.getInstance().getStateServerApp();
				EntityResult result = stateApp.applicationService(serviceid.trim());
				Validate.isTrue((result.getTotalNum() == 1),
						String.format("App service '%s' doesn't exist in CMS", serviceid));
				r.setLabel(EntityUtil.getLabel(result, null, true, null));
				appEntity = result.getResult().get(0);
			}

			if (JobsManager.getInstance().isHealthy(r)) {
				JobsManager.getInstance().resume(r);
				r.setResult(null);
				if (!StringUtils.isBlank(audit))
					LOG.AUDIT("RESUME", jobid, r.getUser(), audit);

				r.setLabel(jobid);
				// return r.redirectSeeOther("/jobs/details/" +
				// URLEncoder.encode(id, "UTF-8"));
			}
			if (appEntity == null) {
				r.setLabel(jobid);
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "Job failure: " + uriInfo.getPath());
			return r.finish("json", callback, "/dashboard/jobs.jsp", e);
		}
		return r.finish("json", callback, "/dashboard/jobs.jsp");
	}

	/**
	 * Rerun a job
	 * 
	 * @param jobid
	 *            The jobid to rerun
	 * @param output
	 *            Optional output type: json | html (default)
	 * @param callback
	 *            The JSON callback method to be returned with the response
	 *            object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request
	 * @param uriInfo
	 * @param jobinput Form parameter: jobinput
	 * @param response Request parameter
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@POST
	@Path("rerun/{jobid}")
	@Produces("application/json")
	public Response rerunJob(@PathParam("jobid") final String jobid, @FormParam("jobinput") final String jobinput,
			@QueryParam("output") String output, @QueryParam("callback") String callback, @Context HttpHeaders headers,
			@Context HttpServletRequest request, @Context HttpServletResponse response, @Context UriInfo uriInfo) {
		JobsResponse r = new JobsResponse("jobRerun", jobid, uriInfo, headers, request);
		try {
			Validate.notEmpty(jobid, "jobid may not be empty");

			if (!r.hasPermission(request, false)) {
				return r.finish(output, callback, "/dashboard/index.jsp");
			}
			if (JobsManager.getInstance().isHealthy(r)) {
				JobsManager.getInstance().rerunJob(r, jobinput);
				if (r.getStatus().getStatusCode() == PaasStatus.OK) {
					r.setLabel(r.getId());
					
					if ("json".equals(output)) {
						JSONObject result = new JSONObject();
						result.put("id", jobid);
						result.put("jobId", r.getId());
						return Response.status(Status.OK).entity(JacksonUtil.toJSon(result))
								       .build();
					}else {
						return r.redirect("/jobs/details/" + URLEncoder.encode(r.getId(), "UTF-8"), false);
					}
				} else {
					LOG.INFO(this, "Failed rerunning job with user input");
					return r.finish(output, callback, "/dashboard/jobs.jsp");
				}
			}

		} catch (Exception e) {
			LOG.ERROR(this, e, "Job failure: " + uriInfo.getPath());
			return r.finish(output, callback, "/dashboard/jobs.jsp", e);
		}
		return r.finish(output, callback, "/dashboard/jobs.jsp");

	}

	private static final Set<String> VALIDATE_CRON_JOB_OPERATIONS =
			new LinkedHashSet<String>(Arrays.asList("schedule", "unSchedule", "runNow"));

	/**
	 * Operate a cron job: schedule, unSchedule, or runNow.
	 *
	 * @param operation The operation to perform: schedule | unSchedule | runNow
	 * @param jobName The cron job name
	 * @param userName The user initiating the operation
	 * @param output Optional output type: json | html (default)
	 * @param targetHost Optional target host for reassignment/run
	 * @param callback The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request
	 * @param response
	 * @param uriInfo
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@POST
	@Path("OperateCronJob/{operation}")
	@Produces("application/json")
	public Response OperateCronJob(@PathParam("operation") final String operation,
	                               @QueryParam("jobName") final String jobName, @QueryParam("userName") String userName,
	                               @QueryParam("output") String output,
	                               @QueryParam("targetHost") String targetHost, @QueryParam("callback") String callback,
	                               @Context HttpHeaders headers, @Context HttpServletRequest request, @Context HttpServletResponse response,
	                               @Context UriInfo uriInfo) {
		JobsResponse r = new JobsResponse("ScheduleCronJob", jobName, uriInfo, headers, request);
		try {
			output = "json";
			Validate.notEmpty(jobName, "job name may not be empty");
			AuthManager authManager = AuthManager.getInstance();
			if (authManager == null || !authManager.isNseTeamUser(r.getUser())) {
				return Response.status(Status.FORBIDDEN).entity("NSE team membership is required").build();
			}
			userName = r.getUser();

			if (StringUtils.isBlank(operation) || !VALIDATE_CRON_JOB_OPERATIONS.contains(operation)) {
				r.getStatus().setStatusCode(PaasStatus.ERROR);
				r.getStatus().setMessage("Invalid operation: " + operation + ". Supported: " + VALIDATE_CRON_JOB_OPERATIONS);
				return r.finish(output, null, null);
			}

			JobsManager jm = JobsManager.getInstance();
			JobsCronManager jcm = jm.getCronManager();

			if (jm.isHealthy(r)) {
				if (operation.equals("schedule") || operation.equals("runNow")) {
					JobId jobId;
					if (jcm.isScheduled(jobName)) {
						r.getStatus().setStatusCode(PaasStatus.ERROR);
						r.getStatus().setMessage("Cron job is already scheduled: " + jobName);
						return r.finish(output, null, null);
					}

					if (operation.equals("schedule")) {
						jobId = JobsManager.getInstance().getCronManager().schedule(jobName, userName);
					} else {
						jobId = JobsManager.getInstance().getCronManager().runNow(jobName, userName);
					}
					if (jobId != null) {
						JSONObject result = new JSONObject();
						result.put("jobId", jobId.toString());
						result.put("jobName", jobName);
						result.put("userName", userName);
						result.put("host", PaasContext.getFQDN());
						return Response.status(Status.OK).entity(JacksonUtil.toJSon(result))
								       .build();
					}
				}
				else {
					JobsManager.getInstance().getCronManager().unschedule(jobName, userName);
					r.getStatus().setStatusCode(PaasStatus.OK);
					r.getStatus().setMessage("Cron job unscheduled: " + jobName);
					return r.finish(output, null, null);
				}

				LOG.INFO(this, "Failed " + operation + " CronJob with user input");
				r.setStatusMessage(PaasStatus.ERROR, "Failed " + operation + " CronJob with user input: " + jobName);
				return r.finish(output, null, null);
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, operation + " CronJob failure: " + uriInfo.getPath());
			return r.finish(output, null, null);
		}
		return r.finish(output, null, null);
	}

//	@POST
//	@Path("reassignCronJob/{jobid}")
//	@Produces("application/json")
//	public Response reassignCronJob(@PathParam("jobid") final String id, @QueryParam("output") String output,
//			@QueryParam("targetHost") String targetHost, @QueryParam("callback") String callback,
//			@Context HttpHeaders headers, @Context HttpServletRequest request, @Context HttpServletResponse response,
//			@Context UriInfo uriInfo) {
//		JobsResponse r = new JobsResponse("JobReassign", id, uriInfo, headers, request);
//		try {
//			output = "json";
//			Validate.notEmpty(id, "jobid may not be empty");
//
//			if (!r.hasPermission(request, true)) {
//				return r.finish(output, callback, "/dashboard/index.jsp");
//			}
//
//			if (JobsManager.getInstance().isHealthy(r)) {
//				JobsManager.getInstance().reassignCronJob(r, targetHost);
//				if (r.getStatus().getStatusCode() == PaasStatus.OK) {
//					r.setLabel(r.getId());
//					JSONObject result = new JSONObject();
//					result.put("jobId", r.getId());
//					result.put("host", StringUtils.isBlank(targetHost) ? PaasContext.getFQDN() : targetHost);
//					return Response.status(javax.ws.rs.core.Response.Status.OK).entity(JacksonUtil.toJSon(result))
//							.build();
//				} else {
//					LOG.INFO(this, "Failed reassign job with user input");
//					return r.finish(output, callback, "/dashboard/jobs.jsp");
//				}
//			}
//		} catch (Exception e) {
//			LOG.ERROR(this, e, "Reassign Job failure: " + uriInfo.getPath());
//			return r.finish(output, callback, "/dashboard/jobs.jsp", e);
//		}
//		return r.finish(output, callback, "/dashboard/jobs.jsp");
//	}

//	@POST
//	@Path("scheduleCronJob/{jobName}/{userName}")
//	@Produces("application/json")
//	public Response scheduleCronJob(@PathParam("jobName") final String jobName,
//			@PathParam("userName") final String userName, @QueryParam("output") String output,
//			@QueryParam("targetHost") String targetHost, @QueryParam("callback") String callback,
//			@Context HttpHeaders headers, @Context HttpServletRequest request, @Context HttpServletResponse response,
//			@Context UriInfo uriInfo) {
//		JobsResponse r = new JobsResponse("ScheduleCronJob", jobName, uriInfo, headers, request);
//		try {
//			output = "json";
//
//			Validate.notEmpty(jobName, "job name may not be empty");
//
//			if (!r.hasPermission(request, true)) {
//				return r.finish(output, callback, "/dashboard/index.jsp");
//			}
//
//			if (!StringUtils.equals(r.getUser(), "_REPARO_ADMIN")) {
//				r.getStatus().setStatusCode(PaasStatus.ERROR);
//				r.getStatus().setMessage("You do not have permissions for this service.");
//				return r.finish(output, callback, "/dashboard/index.jsp");
//			}
//
//			if (JobsManager.getInstance().isHealthy(r)) {
//				JobId jobId = JobsManager.getInstance().getCronManager().schedule(jobName, userName);
//				if (jobId != null) {
//					r.setLabel(jobId.toString());
//					JSONObject result = new JSONObject();
//					result.put("jobId", jobId.toString());
//					result.put("jobName", jobName);
//					result.put("userName", userName);
//					result.put("host", PaasContext.getFQDN());
//					return Response.status(javax.ws.rs.core.Response.Status.OK).entity(JacksonUtil.toJSon(result))
//							.build();
//				} else {
//					LOG.INFO(this, "Failed Schedule CronJob with user input");
//					r.setStatusMessage(PaasStatus.ERROR, "Failed Schedule CronJob with user input: " + jobName);
//					return r.finish(output, callback, "/dashboard/jobs.jsp");
//				}
//			}
//
//		} catch (Exception e) {
//			LOG.ERROR(this, e, "Schedule CronJob failure: " + uriInfo.getPath());
//			return r.finish(output, callback, "/dashboard/jobs.jsp", e);
//		}
//		return r.finish(output, callback, "/dashboard/jobs.jsp");
//	}

	/**
	 * Check current host for overall job running status.
	 *
	 * @param output Optional output type: json | html (default)
	 * @param targetHost Optional target host to query for status
	 * @param callback The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request
	 * @param response
	 * @param uriInfo
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@GET
	@Path("checkJobRunningStatus")
	@Produces("application/json")
	public Response checkJobRunningStatus(@QueryParam("output") String output,
			@QueryParam("targetHost") String targetHost, @QueryParam("callback") String callback,
			@Context HttpHeaders headers, @Context HttpServletRequest request, @Context HttpServletResponse response,
			@Context UriInfo uriInfo) {
		JobsResponse r = new JobsResponse("CheckJobRunningStatus", "CheckJobRunningStatus", uriInfo, headers, request);
		try {
			output = "json";

			if (!r.hasPermission(request, true)) {
				return r.finish(output, callback, "/dashboard/index.jsp");
			}

			if (JobsManager.getInstance().isHealthy(r)) {
				String indexVersion = Long.toString(new Date().getTime());
				String url = PaasContext.getProperty("jobs.check.job.running.status.url",
						"http://localhost:8089/jobs/threads") + "?index_version=" + indexVersion;

				String resp = NetworkUtil.perform(url, null, NetworkUtil.OpType.GET, null, null, null, null, null,
						NetworkUtil.CHECK_TIMEOUT, true);

				ObjectNode jsonResp = JacksonUtil.readValue(resp, ObjectNode.class);
				if (jsonResp != null) {
					jsonResp.put("status", "OK");
					jsonResp.put("indexVersion", indexVersion);
					jsonResp.put("dashboardBaseUrl", PaasContext.getProperty(
							"jobs.check.job.running.status.dashboard.base.url",
							"http://10.169.106.42:5601/app/kibana#/dashboard/f0d55dc0-a464-11e8-9074-afaaf59a0ef5"));
				} else {
					jsonResp = new ObjectNode(JsonNodeFactory.instance);
					jsonResp.put("status", "Failure");
					jsonResp.put("message", "failed to check jobs running status");
				}
				return Response.status(Status.OK).entity(JacksonUtil.toJSon(jsonResp))
						       .build();
			}

		} catch (Exception e) {
			LOG.ERROR(this, e, "Check Job Running Status failure: " + uriInfo.getPath());
			return r.finish(output, callback, "/dashboard/jobs.jsp", e);
		}
		return r.finish(output, callback, "/dashboard/jobs.jsp");
	}

	/**
	 * Check whether a given job is currently running on this host.
	 *
	 * @param jobId The job id to check
	 * @param output Optional output type: json | html (default)
	 * @param targetHost Optional target host to check
	 * @param callback The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request
	 * @param response
	 * @param uriInfo
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@GET
	@Path("checkJobRunningStatus/{jobId}")
	@Produces("application/json")
	public Response checkJobRunningStatus(@PathParam("jobId") final String jobId, @QueryParam("output") String output,
			@QueryParam("targetHost") String targetHost, @QueryParam("callback") String callback,
			@Context HttpHeaders headers, @Context HttpServletRequest request, @Context HttpServletResponse response,
			@Context UriInfo uriInfo) {
		JobsResponse r = new JobsResponse("checkJobRunningStatus", jobId, uriInfo, headers, request);
		try {
			output = "json";

			Validate.notEmpty(jobId, "jobid may not be empty");

			if (!r.hasPermission(request, true)) {
				return r.finish(output, callback, "/dashboard/index.jsp");
			}

			if (!StringUtils.equals(r.getUser(), "_REPARO_ADMIN")) {
				r.getStatus().setStatusCode(PaasStatus.ERROR);
				r.getStatus().setMessage("You do not have permissions for this service.");
				return r.finish(output, callback, "/dashboard/index.jsp");
			}

			if (JobsManager.getInstance().isHealthy(r)) {
				JobStatusDetails jobDetails = SchedulerManager.getInstance()
						.getJobStatus(JobId.createFromString(jobId));

				if (jobDetails == null) {
					throw new Exception("Job not found: " + jobId);
				}
				if (!StringUtils.equalsIgnoreCase(PaasContext.getFQDN(),
						jobDetails.getJobStateData().getRunsOnHost())) {
					throw new Exception(String.format("Job[%s@%s] not running in host: %s", jobId,
							jobDetails.getJobStateData().getRunsOnHost(), PaasContext.getFQDN()));
				}

				Map<String, Long> jobRunningThreadInfoMap = SchedulerManager.getInstance().getJobRunningThreadInfo();
				JSONObject result = new JSONObject();
				result.put("jobId", jobId.toString());
				result.put("host", PaasContext.getFQDN());
				result.put("running", Boolean.toString(jobRunningThreadInfoMap.containsKey(jobId)));
				return Response.status(javax.ws.rs.core.Response.Status.OK).entity(JacksonUtil.toJSon(result)).build();
			}

		} catch (Exception e) {
			LOG.ERROR(this, e, "Schedule CronJob failure: " + uriInfo.getPath());
			return r.finish(output, callback, "/dashboard/jobs.jsp", e);
		}
		return r.finish(output, callback, "/dashboard/jobs.jsp");
	}

//	/**
//	 * Ensure indexes of mongodb
//	 *
//	 * @param type
//	 *            index in background: true | false
//	 * @param output
//	 *            Optional output type: json | html (default)
//	 * @param callback
//	 *            The JSON callback method to be returned with the response
//	 *            object (optional)
//	 * @param headers
//	 * @param request
//	 * @param uriInfo
//	 * @response.representation.200.mediaType application/json
//	 * @return the json status object
//	 */
//	@POST
//	@Path("ensureIndexes/{background}")
//	@Produces("application/json")
//	public Response ensureIndexes(@DefaultValue("false") @PathParam("background") final Boolean background,
//			@QueryParam("type") String type, @QueryParam("output") String output,
//			@QueryParam("callback") String callback, @Context HttpHeaders headers, @Context HttpServletRequest request,
//			@Context HttpServletResponse response, @Context UriInfo uriInfo) {
//		EntityResponse r = new EntityResponse("ensureIndexes", "ensureIndexes", uriInfo, headers, request);
//		try {
//			if (!AuthManager.getInstance().isSU(r.getUser())) {
//				throw new Exception("Operation declined, not super user: " + r.getUser());
//			}
//			if (StringUtils.isNotBlank(type) && "MongoDataDaoManager".equals(type)) {
//				MongoDataDaoManager.instance().ensureIndexes(null, background);
//			} else {
//				MongoDaoManager.instance().ensureIndexes(null, background);
//			}
//
//			List<Entity> entities = new ArrayList<>();
//			Entity entity = new Entity("Jobs", "database", "ensureIndexes");
//			entity.set("ensureIndexesResult", Boolean.toString(true));
//			entities.add(entity);
//
//			EntityResult result = new EntityResult();
//			result.setResult(entities);
//			r.setResult(result);
//			r.getStatus().setStatusCode(PaasStatus.OK);
//			r.setStatusMessage(PaasStatus.OK, "OK");
//		} catch (Exception e) {
//			LOG.ERROR(this, e, "Job failure: " + uriInfo.getPath());
//			return r.finish(output, callback, "/dashboard/jobs.jsp", e);
//		}
//		return r.finish(output, callback, "/dashboard/jobs.jsp");
//	}

//    @GET
//    @Path("circuitbreaker/{type}/{key}")
//    @Produces("application/json")
//    public Response circuitBreaker(@PathParam("type") final String type, @PathParam("key") final String key,
//            @Context HttpHeaders headers, @Context HttpServletRequest request, @Context HttpServletResponse response,
//            @Context UriInfo uriInfo) {
//        EntityResponse r = new EntityResponse("circuitBreaker", "circuitBreaker", uriInfo, headers, request);
//        try {
//            Breaker breaker = Breaker.getInstance();
//            Double score = breaker.getScore(type, key);
//            LOG.DEBUG(this, "Get circuit breaker score for type " + type + " key " + key + " score " + score);
//
//            boolean flag = breaker.isBreak(type, key);
//            List<Entity> entities = new ArrayList<>();
//            Entity entity = new Entity("circuitBreaker", type, key);
//            entity.set("score", score.toString());
//            entity.set("flag", flag?"true":"false");
//            entities.add(entity);
//
//            EntityResult result = new EntityResult();
//            result.setResult(entities);
//            r.setResult(result);
//            r.getStatus().setStatusCode(PaasStatus.OK);
//            r.setStatusMessage(PaasStatus.OK, "OK");
//        } catch (Exception e) {
//            LOG.ERROR(this, e, "circuitBreaker failure: " + uriInfo.getPath());
//            return r.finish("json", null, "/dashboard/jobs.jsp", e);
//        }
//
//        return r.finish("json", null, "/dashboard/jobs.jsp");
//    }
//
//    @GET
//    @Path("circuitbreaker/asset/{type}/{assetid}")
//    @Produces("application/json")
//    public Response circuitBreakerByAsset(@PathParam("type") final String type, @PathParam("assetid") final String assetid,
//            @Context HttpHeaders headers, @Context HttpServletRequest request, @Context HttpServletResponse response,
//            @Context UriInfo uriInfo) {
//        EntityResponse r = new EntityResponse("circuitBreaker", "circuitBreaker", uriInfo, headers, request);
//        try {
//            Breaker breaker = Breaker.getInstance();
//            Double score = breaker.getScoreByAssetid(type, assetid);
//            LOG.DEBUG(this, "Get circuit breaker score for type " + type + " asset " + assetid + " score " + score);
//
//            boolean flag = breaker.isBreakByAssetId(type, assetid);
//            List<Entity> entities = new ArrayList<>();
//            Entity entity = new Entity("circuitBreaker", type, assetid);
//            entity.set("score", score.toString());
//            entity.set("flag", flag?"true":"false");
//            entities.add(entity);
//
//            EntityResult result = new EntityResult();
//            result.setResult(entities);
//            r.setResult(result);
//            r.getStatus().setStatusCode(PaasStatus.OK);
//            r.setStatusMessage(PaasStatus.OK, "OK");
//        } catch (Exception e) {
//            LOG.ERROR(this, e, "circuitBreaker failure: " + uriInfo.getPath());
//            return r.finish("json", null, "/dashboard/jobs.jsp", e);
//        }
//
//        return r.finish("json", null, "/dashboard/jobs.jsp");
//    }
//
//    @GET
//    @Path("circuitbreaker/list/{type}/")
//    @Produces("application/json")
//    public Response circuitBreakerList(@PathParam("type") final String type,
//            @Context HttpHeaders headers, @Context HttpServletRequest request, @Context HttpServletResponse response,
//            @Context UriInfo uriInfo) {
//        EntityResponse r = new EntityResponse("circuitBreaker", "circuitBreaker", uriInfo, headers, request);
//        try {
//            Breaker breaker = Breaker.getInstance();
//            Map<String, Double> map = breaker.getScores(type);
//            LOG.DEBUG(this, "Get list for circuit breaker score for type " + type + " total " + map.size() + " entries");
//            List<Entity> entities = new ArrayList<>();
//
//            for(String key : map.keySet()) {
//                boolean flag = breaker.isBreak(type, key);
//                Entity entity = new Entity("circuitBreaker", type, key);
//                entity.set("score", map.get(key).toString());
//                entity.set("flag", flag?"true":"false");
//                entities.add(entity);
//            }
//
//            EntityResult result = new EntityResult();
//            result.setResult(entities);
//            r.setResult(result);
//            r.getStatus().setStatusCode(PaasStatus.OK);
//            r.setStatusMessage(PaasStatus.OK, "OK");
//        } catch (Exception e) {
//            LOG.ERROR(this, e, "circuitBreaker failure: " + uriInfo.getPath());
//            return r.finish("json", null, "/dashboard/jobs.jsp", e);
//        }
//
//        return r.finish("json", null, "/dashboard/jobs.jsp");
//    }
//
//    @GET
//    @Path("circuitbreaker/fqdn/{type}/{fqdn}")
//    @Produces("application/json")
//    public Response circuitBreakerByFqdn(@PathParam("type") final String type, @PathParam("fqdn") final String fqdn,
//            @Context HttpHeaders headers, @Context HttpServletRequest request, @Context HttpServletResponse response,
//            @Context UriInfo uriInfo) {
//        EntityResponse r = new EntityResponse("circuitBreaker", "circuitBreaker", uriInfo, headers, request);
//        try {
//
//            String assetid = StateServer.getInstance().findAsset(fqdn);
//            if (StringUtils.isBlank(assetid)){
//                EntityResult noderesult = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(), "server:"+ fqdn, 1, false);
//                Validate.isTrue(noderesult.getTotalNum() ==1,
//                        "Hypervisor not found." + fqdn);
//                Entity nodeserver = noderesult.getFirst();
//                assetid =  nodeserver.get(StateConstants.ASSETID);
//            }
//            List<Entity> entities = new ArrayList<>();
//
//            if (!StringUtils.isBlank(assetid)){
//
//                Breaker breaker = Breaker.getInstance();
//                Double score = breaker.getScoreByAssetid(type, assetid);
//                LOG.DEBUG(this, "Get circuit breaker score for type " + type + " asset " + assetid + " score " + score);
//
//                boolean flag = breaker.isBreakByAssetId(type, assetid);
//
//                Entity entity = new Entity("circuitBreaker", type, fqdn);
//                entity.set("score", score.toString());
//                entity.set("flag", flag?"true":"false");
//                entities.add(entity);
//
//            }
//
//            EntityResult result = new EntityResult();
//            result.setResult(entities);
//            r.setResult(result);
//            r.getStatus().setStatusCode(PaasStatus.OK);
//            r.setStatusMessage(PaasStatus.OK, "OK");
//        } catch (Exception e) {
//            LOG.ERROR(this, e, "circuitBreaker failure: " + uriInfo.getPath());
//            return r.finish("json", null, "/dashboard/jobs.jsp", e);
//        }
//
//        return r.finish("json", null, "/dashboard/jobs.jsp");
//    }
}

