package com.ebay.cloud.reparo.api;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.StringTokenizer;
import java.util.TimeZone;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.Collections;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.ws.rs.DefaultValue;
import javax.ws.rs.FormParam;
import javax.ws.rs.GET;
import javax.ws.rs.POST;
import javax.ws.rs.Path;
import javax.ws.rs.PathParam;
import javax.ws.rs.Produces;
import javax.ws.rs.QueryParam;
import javax.ws.rs.core.Context;
import javax.ws.rs.core.HttpHeaders;
import javax.ws.rs.core.Response;
import javax.ws.rs.core.UriInfo;

import org.apache.commons.collections.ListUtils;
import org.apache.commons.lang.StringUtils;
import org.apache.commons.lang.Validate;
import org.apache.http.HttpEntity;
import org.apache.http.entity.StringEntity;
import org.codehaus.jettison.json.JSONException;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.JobsResponse;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.bm.management.GetPodPerfromResponse;
import com.ebay.cloud.reparo.bm.management.PerformResponse;
import com.ebay.cloud.reparo.bm.management.tess.TessAccountService;
import com.ebay.cloud.reparo.bm.management.tess.TessClusterInfoDBAccess;
import com.ebay.cloud.reparo.bm.management.tess.TessComputeNode;
import com.ebay.cloud.reparo.bm.management.tess.TessCreateMaintenanceObjectRequest;
import com.ebay.cloud.reparo.bm.management.tess.TessGetAdbListRequest;
import com.ebay.cloud.reparo.bm.management.tess.TessGetAdbListRequest.ADB_ENV;
import com.ebay.cloud.reparo.bm.management.tess.TessGetMaintenanceObjectRequest;
import com.ebay.cloud.reparo.bm.management.tess.TessGetMetadataRequest;
import com.ebay.cloud.reparo.bm.management.tess.TessGetPodRequest;
import com.ebay.cloud.reparo.bm.management.tess.TessSetCordonRequest;
import com.ebay.cloud.reparo.bm.management.tess.TessSetDrainRequest;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.DBAccess;
import com.ebay.cloud.reparo.delos.DelosManager;
import com.ebay.cloud.reparo.index.BuildTickets;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.ipmi.BMC;
import com.ebay.cloud.reparo.jira.JiraClient;
import com.ebay.cloud.reparo.jobs.EmailNotify;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.jobs.bmmaintenance.MafDao;
import com.ebay.cloud.reparo.payload.PayloadRecord;
import com.ebay.cloud.reparo.proctor.ProctorManager;
import com.ebay.cloud.reparo.salt.SaltManager;
import com.ebay.cloud.reparo.snow.SnowClient;
import com.ebay.cloud.reparo.snow.service.TraceAndSnowService;
import com.ebay.cloud.reparo.snow.validation.TicketPriority;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import net.sf.json.JSONArray;
import net.sf.json.JSONObject;

@Path ("/maf")
public class MAF {
	private static final int LOM_CHECK_TIMEOUT_SECONDS = PaasContext.getIntProperty("maf.lom.check.timeout.seconds", 30);
	private static final int MAF_EMAIL_NOTIFICATION_THREADS = PaasContext.getIntProperty("maf.email.notification.threads", 8);
	private static final int MAF_EMAIL_NOTIFICATION_TIMEOUT_MINUTES = PaasContext.getIntProperty("maf.email.notification.timeout.minutes", 3);
	private static final int MAF_VALIDATION_SALT_RETRIES = PaasContext.getIntProperty("maf.validation.salt.retries", 1);
	private static final int MAF_VALIDATION_SALT_TIMEOUT_MILLISECONDS = PaasContext.getIntProperty("maf.validation.salt.timeout.milliseconds", 30000);

	private List<String> getTessNotificationUsers(String group) {
		List<String> validUsers = new ArrayList<String>();
		String[] users = TessAccountService.getMembersByGroup(group);
		if (users == null) {
			return validUsers;
		}
		for (String user : users) {
			if (StringUtils.isBlank(user)) {
				continue;
			}
			String normalizedUser = user.trim();
			boolean validUserId = normalizedUser.matches("[A-Za-z0-9._-]+");
			boolean validEmail = normalizedUser.matches("[A-Za-z0-9.!#$%&'*+/=?^_`{|}~-]+@[A-Za-z0-9.-]+");
			if (validUserId || validEmail) {
				validUsers.add(normalizedUser);
			} else {
				LOG.ERROR(this, "Skipping invalid Tess notification user for group: " + group);
			}
		}
		return validUsers;
	}

	private void executeMafNotificationTasks(List<Callable<Void>> tasks, String notificationType) {
		if (tasks.isEmpty()) {
			return;
		}
		int threadCount = Math.min(Math.max(1, MAF_EMAIL_NOTIFICATION_THREADS), tasks.size());
		ExecutorService executor = PaasContext.newFixedThreadPool(threadCount, 3000);
		List<Future<Void>> futures = new ArrayList<Future<Void>>();
		try {
			for (Callable<Void> task : tasks) {
				futures.add(executor.submit(task));
			}
		} finally {
			executor.shutdown();
		}
		try {
			if (!executor.awaitTermination(MAF_EMAIL_NOTIFICATION_TIMEOUT_MINUTES, TimeUnit.MINUTES)) {
				LOG.ERROR(this, "Timed out sending " + notificationType + " notifications");
				executor.shutdownNow();
				return;
			}
			for (Future<Void> future : futures) {
				future.get();
			}
		} catch (InterruptedException e) {
			executor.shutdownNow();
			Thread.currentThread().interrupt();
			LOG.ERROR(this, e, "Interrupted while sending " + notificationType + " notifications");
		} catch (Exception e) {
			LOG.ERROR(this, e, "Exception while sending " + notificationType + " notifications");
		}
	}

	private static final class LomCheckResult {
		private final String status;
		private final boolean faulty;

		private LomCheckResult(String status, boolean faulty) {
			this.status = status;
			this.faulty = faulty;
		}
	}

	private LomCheckResult checkLom(final String rack, final String assetid, final Entity asset) {
		ExecutorService executor = PaasContext.newSingleThreadExecutor(3000);
		Future<LomCheckResult> future = null;
		try {
			future = executor.submit(new Callable<LomCheckResult>() {
				@Override
				public LomCheckResult call() throws Exception {
					BMC ebmc = new BMC(rack, assetid, asset.get(StateConstants.MANUFACTURER),
							asset.get(StateConstants.MAC), asset.get(StateConstants.ETHMAC), null,
							asset.get(StateConstants.BMC_IPADDRESS), null);

					String lomIP = ebmc.getOSPIP();
					if (StringUtils.isBlank(lomIP)) {
						EntityResult lresult = StateServer.getInstance().lomOnAsset(assetid, StateServer.SOURCE.DEFAULT);
						if (lresult != null && lresult.getResult() != null) {
							Entity lom = lresult.getSingle();
							if (lom != null) {
								lomIP = lom.getName();
								ebmc.setLomIp(lomIP);
							}
						}
					}

					if (StringUtils.isBlank(lomIP)) {
						LOG.INFO(MAF.this, "validatePeripheralTargetCore: Lom is missing for " + assetid);
						return new LomCheckResult("missing-lomip", true);
					}
					if (!NetworkUtil.ping(lomIP, 1)) {
						LOG.INFO(MAF.this, "validatePeripheralTargetCore: Lom is not pingable for " + assetid);
						return new LomCheckResult("down", true);
					}

					String ipmiresp = ebmc.exeCommonIPMICommand("power status", 5, 1);
					if (StringUtils.isNotBlank(ipmiresp) && ipmiresp.toLowerCase().contains("power is o")) {
						return new LomCheckResult("up", false);
					}
					LOG.INFO(MAF.this, "validatePeripheralTargetCore: Lom is pingable but ipmi cmd test failed for " + assetid);
					return new LomCheckResult("cmd-failure", true);
				}
			});
			return future.get(LOM_CHECK_TIMEOUT_SECONDS, TimeUnit.SECONDS);
		} catch (TimeoutException e) {
			LOG.INFO(this, "validatePeripheralTargetCore: Lom check timed out after "
					+ LOM_CHECK_TIMEOUT_SECONDS + " seconds for " + assetid);
			return new LomCheckResult("down", true);
		} catch (Exception e) {
			LOG.ERROR(this, e, "validatePeripheralTargetCore: Lom check failed for " + assetid);
			return new LomCheckResult("down", true);
		} finally {
			if (future != null && !future.isDone()) {
				future.cancel(true);
			}
			executor.shutdownNow();
		}
	}

	/**
     * Return a list of all hosts with maintenance status: completed, inprogress, scheduled, failed, rescheduled
     *
     * @param filter   Maintenance status to filter on from ui (optional).
     * @param page   Optional page to display output: /dashboard/maf/dashboard.jsp (default)
     * @param output   Optional output type: json | html (default)
     * @param callback   The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param request
     * @param response
     * @param uriInfo
	 * @param user Optional query parameter: user
	 * @param days Optional query parameter: days
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @GET
    @Path("dashboard")
    @Produces("application/json")
	public Response dashboard(@QueryParam("filter") String filter, 
			@QueryParam("user") String user,
			@QueryParam("days") String days,
			@QueryParam("page") String page,
			@QueryParam("output") String output, 
			@QueryParam("callback") String callback, 
			@Context HttpHeaders headers,
			@Context HttpServletRequest request, 
			@Context HttpServletResponse response, 
			@Context UriInfo uriInfo) {
    	
		EntityResponse r = new EntityResponse("hosts", "hosts", uriInfo, headers, request);
		r.setFilter(filter);

		String opage = "/dashboard/maf/dashboard.jsp";
		if (!StringUtils.isBlank(page) && page.startsWith("/dashboard")) {
			opage = page;
		}
		if (StringUtils.isBlank(days)) {
			days = "all";
		}

		try {
			HashMap<String, Entity> maintTypes = MafDao.getMaintTypes();
			List<Entity> completed = MafDao.getHosts("completed", maintTypes, user, null, days);
			List<Entity> inprogress = MafDao.getHosts("inprogress", maintTypes, user, null, days);
			List<Entity> scheduled = MafDao.getScheduled(maintTypes, user, null, days);
			List<Entity> paused = MafDao.getHosts("paused", maintTypes, user, null, days);
			List<Entity> failed = MafDao.getHosts("failed", maintTypes, user, null, days);
			List<Entity> rescheduled = MafDao.getHosts("rescheduled", maintTypes, user, null, days);
			List<Entity> canceled = MafDao.getHosts("canceled", maintTypes, user, null, days);
			@SuppressWarnings("unchecked")
			List<Entity> allcanceled = ListUtils.union(rescheduled, canceled);
			List<Entity> failedVms = MafDao.getFailedVmsForDashboard(days); //filter by user is not supported yet
			List<Entity> partReplacement = MafDao.getPartReplacementList(days); //filter by user is not supported yet

			Entity e = new Entity("metrics", null, null);
			e.set("user", user);
			e.set("days", days);
			e.set("completed", String.valueOf(completed.size()));
			e.set("inprogress", String.valueOf(inprogress.size()));
			e.set("scheduled", String.valueOf(scheduled.size()));
			e.set("paused", String.valueOf(paused.size()));
			e.set("failed", String.valueOf(failed.size()));
			e.set("allcanceled", String.valueOf(allcanceled.size()));
			e.set("failedVms", String.valueOf(failedVms.size()));
			e.set("partReplacement", String.valueOf(partReplacement.size()));

			EntityResult result = new EntityResult();
			List<Entity> hosts = new ArrayList<Entity>();
			
			if (StringUtils.isNotBlank(filter)) {
				if (StringUtils.equals(filter, "completed")) {
					result.setResult(completed);
				} else if (StringUtils.equals(filter, "inprogress")) {
					result.setResult(inprogress);
				} else if (StringUtils.equals(filter, "scheduled")) {
					result.setResult(scheduled);
				} else if (StringUtils.equals(filter, "paused")) {
					result.setResult(paused);
				} else if (StringUtils.equals(filter, "failed")) {
					result.setResult(failed);
				} else if (StringUtils.equals(filter, "allcanceled")) {
					result.setResult(allcanceled);
				} else if (StringUtils.equals(filter, "failedVms")) {
					result.setResult(failedVms);
				} else if (StringUtils.equals(filter, "partReplacement")) {
					result.setResult(partReplacement);
				}
				result.setMetadata(e);
				r.setResult(result);
			} else {
				result.setResult(hosts);
				result.setMetadata(e);
				r.setResult(result);
			}

			r.getStatus().setStatusCode(PaasStatus.OK);
		} catch (Exception e) {
			LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
			return r.finish(output, callback, opage, e);
		}

		return r.finish(output, callback, opage);
	}
    
    /**
     * Return a list of all MAF jobs
     *
     * @param filter  MAF job status to filter.
     * @param user   User who created the MAF job.
     * @param page   Optional page to display output: /dashboard/maf/jobs.jsp (default)
     * @param output   Optional output type: json | html (default)
     * @param callback   The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param request
     * @param response
     * @param uriInfo
	 * @param days Optional query parameter: days
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @GET
    @Path("jobs")
    @Produces("application/json")
	public Response jobs(@QueryParam("filter") String filter, @QueryParam("user") String user, @QueryParam("days") String days, @QueryParam("page") String page,
			@QueryParam("output") String output, @QueryParam("callback") String callback, @QueryParam("v2") String isv2, @Context HttpHeaders headers,
			@Context HttpServletRequest request, @Context HttpServletResponse response, @Context UriInfo uriInfo) {
    	
		EntityResponse r = new EntityResponse("jobs", "jobs", uriInfo, headers, request);
		if (StringUtils.isBlank(filter)) {
			filter = "all";
		}
		r.setFilter(filter);

		String opage = "/dashboard/maf/jobs.jsp";
		if (!StringUtils.isBlank(page) && page.startsWith("/dashboard")) {
			opage = page;
		}
		if (StringUtils.isBlank(days)) {
			days = "all";
		}

		try {
			List<Entity> jobs = MafDao.getMafJobs(user, "all", days);
			List<Entity> scheduled = MafDao.getMafJobs(user, "scheduled", days);
			List<Entity> inprogress = MafDao.getMafJobs(user, "inprogress", days);
			List<Entity> completed = MafDao.getMafJobs(user, "completed", days);
			List<Entity> canceled = MafDao.getMafJobs(user, "canceled", days);
			List<Entity> autocanceled = MafDao.getMafJobs(user, "autocanceled", days);
			Entity e = new Entity("metrics", null, null);
			if (StringUtils.isNotBlank(isv2)) {
				e.setV2(true);
				for(Entity en : jobs) {
					en.setV2(true);
				}
				for(Entity en : scheduled) {
					en.setV2(true);
				}
				for(Entity en : inprogress) {
					en.setV2(true);
				}
				for(Entity en : completed) {
					en.setV2(true);
				}
				for(Entity en : canceled) {
					en.setV2(true);
				}
				for(Entity en : autocanceled) {
					en.setV2(true);
				}
			}
			e.set("user", user);
			e.set("days", days);
			e.set("jobs", String.valueOf(jobs.size()));
			e.set("scheduled", String.valueOf(scheduled.size()));
			e.set("inprogress", String.valueOf(inprogress.size()));
			e.set("completed", String.valueOf(completed.size()));
			e.set("canceled", String.valueOf(canceled.size()));
			e.set("autocanceled", String.valueOf(autocanceled.size()));
			
			EntityResult result = new EntityResult();
			
			result.setResult(jobs);
			if (StringUtils.isNotBlank(filter)) {
				if (StringUtils.equals(filter, "all")) {
					result.setResult(jobs);
				} else if (StringUtils.equals(filter, "scheduled")) {
					result.setResult(scheduled);
				} else if (StringUtils.equals(filter, "inprogress")) {
					result.setResult(inprogress);
				} else if (StringUtils.equals(filter, "completed")) {
					result.setResult(completed);
				} else if (StringUtils.equals(filter, "canceled")) {
					result.setResult(canceled);
				} else if (StringUtils.equals(filter, "autocanceled")) {
					result.setResult(autocanceled);
				}
			} else {
				result.setResult(jobs);
			}
			
			result.setMetadata(e);
			r.setResult(result);
			r.getStatus().setStatusCode(PaasStatus.OK);
			
		} catch (Exception e) {
			LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
			return r.finish(output, callback, opage, e);
		}

		return r.finish(output, callback, opage);
	}
	
    
    /**
     * Return details of a MAF job including hosts with status: completed, inprogress, scheduled, failed, rescheduled
     *
     * @param filter   Maintenance status to filter
     * @param user   User who created the MAF job.
     * @param jobid   MAF job id.
     * @param page   Optional page to display output: /dashboard/maf/jobdetails.jsp (default)
     * @param output   Optional output type: json | html (default)
     * @param callback   The JSON callback method to be returned with the response object (optional)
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
    @Path("jobdetails")
    @Produces("application/json")
	public Response jobDetails(@QueryParam("filter") String filter, @QueryParam("user") String user, @QueryParam("jobid") String jobid, 
			@QueryParam("page") String page, @QueryParam("output") String output, @QueryParam("callback") String callback, @QueryParam("v2") String isv2,
		        @Context HttpHeaders headers,
			@Context HttpServletRequest request, @Context HttpServletResponse response, @Context UriInfo uriInfo) {
    	
		EntityResponse r = new EntityResponse("jobDetails", "jobDetails", uriInfo, headers, request);
		r.setFilter(filter);

		String opage = "/dashboard/maf/jobdetails.jsp";
		if (!StringUtils.isBlank(page) && page.startsWith("/dashboard")) {
			opage = page;
		}
		String days = "all";

		try {
			HashMap<String, Entity> maintTypes = MafDao.getMaintTypes();
			List<Entity> completed = MafDao.getHosts("completed", maintTypes, user, jobid, days);
			List<Entity> inprogress = MafDao.getHosts("inprogress", maintTypes, user, jobid, days);
			List<Entity> scheduled = MafDao.getScheduled(maintTypes, user, jobid, days);
			List<Entity> paused = MafDao.getHosts("paused", maintTypes, user, jobid, days);
			List<Entity> failed = MafDao.getHosts("failed", maintTypes, user, jobid, days);
			List<Entity> rescheduled = MafDao.getHosts("rescheduled", maintTypes, user, jobid, days);
			List<Entity> canceled = MafDao.getHosts("canceled", maintTypes, user, jobid, days);
			@SuppressWarnings("unchecked")
			List<Entity> allcanceled = ListUtils.union(rescheduled, canceled);

			Entity e = new Entity("metrics", null, null);
			if (StringUtils.isNotBlank(isv2)) {
				e.setV2(true);
			}
			e.set("user", user);
			e.set("jobid", jobid);
			e.set("completed", String.valueOf(completed.size()));
			e.set("inprogress", String.valueOf(inprogress.size()));
			e.set("scheduled", String.valueOf(scheduled.size()));
			e.set("paused", String.valueOf(paused.size()));
			e.set("failed", String.valueOf(failed.size()));
			e.set("allcanceled", String.valueOf(allcanceled.size()));

			EntityResult result = new EntityResult();
			List<Entity> hosts = new ArrayList<Entity>();
			
			if (StringUtils.isNotBlank(filter)) {
				if (StringUtils.equals(filter, "completed")) {
					result.setResult(completed);
				} else if (StringUtils.equals(filter, "inprogress")) {
					result.setResult(inprogress);
				} else if (StringUtils.equals(filter, "scheduled")) {
					result.setResult(scheduled);
				} else if (StringUtils.equals(filter, "paused")) {
					result.setResult(paused);
				} else if (StringUtils.equals(filter, "failed")) {
					result.setResult(failed);
				} else if (StringUtils.equals(filter, "allcanceled")) {
					result.setResult(allcanceled);
				}
				result.setMetadata(e);
				r.setResult(result);
			} else {
				result.setResult(hosts);
				result.setMetadata(e);
				r.setResult(result);
			}

			r.getStatus().setStatusCode(PaasStatus.OK);
		} catch (Exception e) {
			LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
			return r.finish(output, callback, opage, e);
		}

		return r.finish(output, callback, opage);
	}
	
	
	/**
	 * Create schedule in DB.
	 *
	 * @param run The run name provided by user
	 * @param grouphostcount The number of hosts per group
	 * @param totalgroups The max number of groups
	 * @param start The schedule_start datetime provided by user
	 * @param interval The interval between maintenance windows provided by user
	 * @param updatedb Boolean to create schedules in DB
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request
	 * @param uriInfo
	 * @param source Form parameter: source
	 * @param maintid Form parameter: maintid
	 * @param ctype Form parameter: ctype
	 * @param cmnd Form parameter: cmnd
	 * @param rackid Form parameter: rackid
	 * @param hosts Form parameter: hosts
	 * @param cmsquery Form parameter: cmsquery
	 * @param rstart Form parameter: rstart
	 * @param date Form parameter: date
	 * @param hour Form parameter: hour
	 * @param min Form parameter: min
	 * @param groupCount Form parameter: totalgroups
	 * @param hostCount Form parameter: grouphostcount
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@POST
	@Path("schedule")
	@Produces("application/json")
	public Response scheduleMaintenance(
			@FormParam("source") String source,
			@FormParam("maintid") String maintid,
			@FormParam("ctype") String ctype,
			@FormParam("cmnd") String cmnd,
			@FormParam("rackid") String rackid,
			@FormParam("hosts") String hosts,
			@FormParam("cmsquery") String cmsquery,
			@FormParam("rstart") String rstart,
			@FormParam("date") String date,
			@FormParam("hour") String hour,
			@FormParam("min") String min,
			@FormParam("totalgroups") String groupCount,
			@FormParam("interval") String interval,
			@FormParam("grouphostcount") String hostCount,
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers,
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		EntityResponse r = new EntityResponse("scheduleHosts", "scheduleHosts", uriInfo, headers, request);
		try {
			String user = r.getUser();
			Entity tc = MafDao.getTasks(maintid);
			String maintName = tc.getName();
			String description = null;

			if(StringUtils.equalsIgnoreCase(source, "rack")) {
				description = "Rack: " + rackid.trim();
				cmsquery = "Rack[@resourceId=\"" + rackid.trim() + "\"].assets[@assetType=\"Server\"]{@resourceId}";
				source = "cmsquery";
				hosts = StateServer.getInstance().getRackAssets(cmsquery);
			} else if(StringUtils.equalsIgnoreCase(source, "cmsquery")) {
				description = "CMS query: " + cmsquery;
				if (cmsquery.contains("Rack")) {
					hosts = StateServer.getInstance().getRackAssets(cmsquery);
				}
			} else {
				description = "Input list: " + hosts;
			}

			if (StringUtils.isNotBlank(cmnd)) {
				if (cmnd.contains("\n")) {
					cmnd = cmnd.replaceAll("\n", ",");
				}
			}
			String profileid = null;
			String jobid = null;

			if (hosts.contains("\n")) {
				hosts = hosts.replaceAll("\n", ",");
			}

			List<Entity> schedules = new ArrayList<Entity>();
			EntityResult entityresult = new EntityResult();
			String ename = "no_hosts";

			//Check if the user is trying to schedule non-OpenStratus provisioned server
			String rr = null;
			if (hosts.contains("ASSET")) {
				String[] hlist = hosts.split("[\\s,]+");
				for (String assetid : hlist) {
					String rack = StateServer.getInstance().getRack(assetid, SOURCE.DEFAULT);
					EntityResult result = StateServer.getInstance().asset(rack, assetid, StateServer.SOURCE.DEFAULT);
					Entity asset = result.getSingle();
					rr = asset.get(StateConstants.RESERVED_RESOURCE);
					break;
				}
			} else {
				String fqdns = hosts;
				String[] hlist = fqdns.split("[\\s,]+");
				for (String fqdn : hlist) {
					EntityResult result = IndexManager.getInstance().find(IndexManager.getInstance() .getMaster(), "server:" + fqdn, 1, false);
					if (result.getTotalNum() == 1) {
						Entity nodeserver = result.getSingle();
						String assetid = nodeserver.get(StateConstants.ASSETID);
						String rack = StateServer.getInstance().getRack(assetid, SOURCE.DEFAULT);
						EntityResult res = StateServer.getInstance().asset(rack, assetid, StateServer.SOURCE.DEFAULT);
						Entity asset = res.getSingle();
						rr = asset.get(StateConstants.RESERVED_RESOURCE);
						break;
					}
				}
			}
			if ((ctype.equalsIgnoreCase("Baremetal") && !(StringUtils.equalsIgnoreCase(rr, "RR-OpenStratus")
					|| StringUtils.equalsIgnoreCase(rr, "RR-Hadoop") || StringUtils.equalsIgnoreCase(rr, "RR-Cassini")
					|| StringUtils.equalsIgnoreCase(rr, "RR-Zoom") || StringUtils.equalsIgnoreCase(rr, "RR-Eval")))
					|| (ctype.equalsIgnoreCase("TessNode") && !(StringUtils.equalsIgnoreCase(rr, "RR-TessIO") || StringUtils.equalsIgnoreCase(rr, "RR-TessIO-ISO") ||
							StringUtils.equalsIgnoreCase(rr, "RR-NuData") || StringUtils.equalsIgnoreCase(rr, "RR-Pronto") || StringUtils.equalsIgnoreCase(rr, "RR-VectorDB") || StringUtils.equalsIgnoreCase(rr, "RR-NuSQL") ||
							StringUtils.equalsIgnoreCase(rr, "RR-Media") || StringUtils.equalsIgnoreCase(rr, "RR-SDS") ||
							StringUtils.equalsIgnoreCase(rr, "RR-AI-eBay") || StringUtils.equalsIgnoreCase(rr, "RR-AI-superpod") || 
							StringUtils.equalsIgnoreCase(rr, "RR-CDTRW") || StringUtils.equalsIgnoreCase(rr, "RR-Media-on-Edge") || 
							StringUtils.equalsIgnoreCase(rr, "RR-OpenStratus") || StringUtils.equalsIgnoreCase(rr, "RR-Eval")))) { //OR (!warmcache and owner=tess)
				ename = rr + " is not currently supported in MAF.";
			} else {
				String start = null;
				long msec = 0;
				if (StringUtils.equals(rstart, "now")) {
					Calendar c = Calendar.getInstance();
					c.set(Calendar.SECOND, 0);
					c.set(Calendar.MILLISECOND, 0);
					int mod = c.get(Calendar.MINUTE) % 10;
					c.add(Calendar.MINUTE, 10-mod);
					msec = c.getTimeInMillis();
					String cstart = new java.sql.Timestamp(msec).toString();
					start = cstart.substring(0, cstart.lastIndexOf("."));
				} else {
					SimpleDateFormat formatter = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
					if(StringUtils.isNotBlank(date) && StringUtils.isNotBlank(hour) && StringUtils.isNotBlank(min)) {
						start = date + " " + hour + ":" + min + ":00";
						msec = formatter.parse(start).getTime();
					}
				}
				long startMsec = msec;

				if (ctype.equalsIgnoreCase("C3Hypervisor")) {

					//convert input assets to fqdns
					String fqdnList = null;
					List<String> flist = new ArrayList<String>();
					if (hosts.contains("ASSET")) {
						String[] hlist = hosts.split("[\\s,]+");
						for (String assetid: hlist) {
							EntityResult noderesult = StateServer.getInstance().nodeServerLogicalOnAsset(assetid, StateServer.SOURCE.DEFAULT);
							String fqdn = null;
							if (noderesult != null && noderesult.getTotalNum() == 1) {
								Entity nodeServer = noderesult.getFirst();
								fqdn = nodeServer.get("fqdn");
								flist.add(fqdn);
							}
						}
						if (flist.size() > 0) {
							String str = flist.toString();
							fqdnList = str.substring(1, str.length()-1);
						}
					} else {
						fqdnList = hosts;
					}
					//create profile and MAF job
					profileid = MafDao.createProfile(null, cmnd, user + " - " + maintName, source, cmsquery, hosts, ctype, user);
					jobid = MafDao.createJob(profileid, ctype + " - " + maintName, description, user, null, null, null, null, null, null);
					schedules = getC3HVSchedule(jobid, start, groupCount, interval, hostCount, fqdnList, maintid);

				} else {
					boolean proceed = true;
					String decomType = null;
					String drainType = null;
					HashMap<String, String> assetTessJiras = new HashMap<String, String>();

					if (ctype.equalsIgnoreCase("Baremetal") && StringUtils.equalsIgnoreCase(rr, "RR-Hadoop")) {
						//----works only if hadoop input is assets (not fqdns)
						DelosManager delos = DelosManager.getInstance();
						String[] hlist = hosts.split("[\\s,]+");

						Entity dres = delos.execute("precheck", null, user, maintName, hlist);
						if (dres.contains("success") && StringUtils.equalsIgnoreCase(dres.get("success"), "true")) {
							if (Integer.parseInt(interval) <= 30) {
								if (hlist.length < 96) {
									decomType = "fulldecom";
								} else {
									decomType = "fulldecom";
								}
							} else {
								decomType = "fulldecom";
							}
							proceed = true;
						} else {
							proceed = false;
							ename = "Hadoop health check FAILED: " + (dres.contains("message") ? dres.get("message") : "") + ". Skipped scheduling. Please notify DL-eBay-Hadoop-Services-Alerts.";
						}
					}

					if (proceed) {
						//create profile and MAF job
						profileid = MafDao.createProfile(null, cmnd, user + " - " + maintName, source, cmsquery, hosts, ctype, user);
						String shutdownOption = null;
						if (StringUtils.equals(maintid, "11")) {
							shutdownOption = "skipshutdownall";
						}
						jobid = MafDao.createJob(profileid, ctype + " - " + maintName, description, user, null, shutdownOption, decomType, null, drainType, null);
					}

					if (proceed && ctype.equalsIgnoreCase("Baremetal") && StringUtils.equalsIgnoreCase(rr, "RR-Hadoop")) {
						//----works only if hadoop input is assets (not fqdns)
						DelosManager delos = DelosManager.getInstance();
						String[] hlist = hosts.split("[\\s,]+");

						if (StringUtils.equalsIgnoreCase(decomType, "fulldecom")) {
							Entity dres2 = delos.execute("decom", jobid, user, maintName, hlist);
							if (dres2.contains("success") && StringUtils.equalsIgnoreCase(dres2.get("success"), "true")) {
								proceed = true;
							} else {
								proceed = false;
								ename = "Hadoop decom request failed: "+ (dres2.contains("message") ? dres2.get("message") : "") + ". Skipped scheduling.";
							}
						} else {
							proceed = true;
						}
					}
					if (ctype.equalsIgnoreCase("TessNode")) {
						String eStart = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date(startMsec));
		 				long endMsec = startMsec + (Integer.parseInt(interval) * 60 * 1000);
		 				String eEnd = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date(endMsec));

						//----works only if tess input is assets (not fqdns)
						String[] hlist = hosts.split("[\\s,]+");
						for (String assetid : hlist) {
							String fqdn = null;
							EntityResult noderesult = StateServer.getInstance().nodeServerLogicalOnAsset(assetid, StateServer.SOURCE.DEFAULT);
 							if (noderesult != null && noderesult.getTotalNum() == 1) {
 								Entity nodeServer = noderesult.getFirst();
 								fqdn = nodeServer.get("fqdn");
 							}
 							String ticket = openTessTicket(assetid, fqdn, user, jobid, eStart, eEnd);
 							assetTessJiras.put(assetid, ticket);
							TessSetCordonRequest setMWRequest = new TessSetCordonRequest(assetid, ticket);
							PerformResponse resp = setMWRequest.perform();
							if (!resp.getStatus()) {
								//proceed = false;
								LOG.INFO(this, "Failed to cordon the Tess node: " + assetid);
								//ename = "Failed to cordon the Tess node. Skipped scheduling.";
								//break;
							}
						}
						/*if (proceed) {
							for (String assetid : hlist) {
								TessSetDrainRequest setMWRequest = new TessSetDrainRequest(assetid, "Reparo-MAF");
								PerformResponse resp = setMWRequest.perform();
								if (!resp.getStatus()) {
									proceed = false;
									ename = "Failed to start draining the Tess node. Skipped scheduling.";
									break;
								}
							}
							if (proceed) {
								drainType = "drain";
							}
						}*/
					}
					if (proceed) {
						String[] hlist = hosts.split("[\\s,]+");
						Map<Integer, List<String>> groups = new TreeMap<Integer, List<String>>();
						int groupid = 1;
						for (String assetid: hlist) {
							if (groups.size() == 0) {
								List<String> ghosts = new ArrayList<String>();
								ghosts.add(assetid);
								groups.put(groupid, ghosts);
								continue;
							}
							boolean isCorrectGroup = true;
							int lastGroup = groups.size();
							if (groups.get(lastGroup).size() >= Integer.parseInt(hostCount)) {
								isCorrectGroup = false;
							} else {
								List<String> ghosts = groups.get(lastGroup);
								ghosts.add(assetid);
								groups.put(lastGroup, ghosts);
								continue;
							}

							// New group is required
							if (!isCorrectGroup) {
								int group = groups.size();
								group++;
								List<String> ghosts = new ArrayList<String>();
								ghosts.add(assetid);
								groups.put(group, ghosts);
							}
						}
						LOG.INFO(this, "Total number of groups created: " + groups.size());

						List<String> extraHostsToSkip = new ArrayList<String>();
						for (Map.Entry<Integer, List<String>> entry : groups.entrySet()) {
							int key = entry.getKey();
							List<String> value = entry.getValue();
							if (StringUtils.isNotBlank(groupCount) && key > Integer.parseInt(groupCount)) {
								for (String s : value) {
									extraHostsToSkip.add(s);
								}
							}
						}
						//--------show the final groups on UI-------
			 			for (Map.Entry<Integer, List<String>> entry : groups.entrySet()) {
			 				int key = entry.getKey();
			 				List<String> value = entry.getValue();
							if (StringUtils.isNotBlank(groupCount) && key > Integer.parseInt(groupCount)) {
								Entity schedule = new Entity(Entity.MAF_SERVICE, "grouped_hosts", "Scheduled job successfully");
				 				schedule.set("timestamp", "not_scheduled");
				 				schedule.set("hosts", extraHostsToSkip.toString());
				 				schedules.add(schedule);
								break;
							}
			 				Entity schedule = new Entity(Entity.MAF_SERVICE, "grouped_hosts", "Scheduled job successfully");
			 				schedule.set("timestamp", new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date(msec)));
			 				schedule.set("hosts", value.toString());
			 				schedules.add(schedule);
			 				msec += Integer.parseInt(interval) * 60 * 1000;
			 			}

			 			// ------Create schedule in DB for the groups map created-------
		 				for (Map.Entry<Integer, List<String>> entry : groups.entrySet()) {
		 					int key = entry.getKey();
		 					List<String> value = entry.getValue();

		 					if(StringUtils.isNotBlank(groupCount) && key > Integer.parseInt(groupCount)) {
		 						break;
		 					}

		 					MafDao.createSchedule(jobid, new java.sql.Timestamp(startMsec), Integer.parseInt(interval), "scheduled");
	 						String scheduleId = MafDao.getMaxScheduleId();

		 					for (String host : value) {
		 						if (!MafDao.isHostInprogress(host)) {
		 							//collect asset details before adding to DB
		 							String assetid = null;
		 							String fqdn = null;
		 							if (Validator.isFQDN(host)) {
		 								fqdn = host;
		 								EntityResult result = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(), "server:" + host, 1, false);
		 								if (result.getTotalNum() == 1) {
		 									Entity nodeserver = result.getSingle();
		 									assetid = nodeserver.get(StateConstants.ASSETID);
		 								}
		 							} else {
		 								assetid = host;
		 								EntityResult noderesult = StateServer.getInstance().nodeServerLogicalOnAsset(assetid, StateServer.SOURCE.DEFAULT);
			 							if (noderesult != null && noderesult.getTotalNum() == 1) {
			 								Entity nodeServer = noderesult.getFirst();
			 								fqdn = nodeServer.get("fqdn");
			 							}
		 							}
		 							String rack = StateServer.getInstance().getRack(assetid, SOURCE.DEFAULT);
		 							EntityResult result = StateServer.getInstance().asset(rack, assetid, StateServer.SOURCE.DEFAULT);
		 							Entity asset = result.getSingle();
		 							String tessjira = null;
									if (assetTessJiras.containsKey(assetid)) {
										tessjira = assetTessJiras.get(assetid);
									}
		 							MafDao.addAsset(scheduleId, assetid, fqdn, null, ctype, asset.get(StateConstants.RESERVED_RESOURCE), null, null, maintid, tessjira);
		 						} else {
		 							LOG.INFO(this, "Skip scheduling host: " + host + ", as it is already in scheduled/progress/paused state.");
		 							continue;
		 						}
		 					}
		 					startMsec += Integer.parseInt(interval) * 60 * 1000;
		 				}
					} else {
						if (StringUtils.isNotBlank(jobid) && StringUtils.isNotBlank(profileid)) {
							//delete profileid and jobid
							MafDao.deleteJob(jobid);
							MafDao.deleteProfile(profileid);
							jobid=null;
						}
					}

				}
			}

 			if (StringUtils.isNotBlank(jobid) && schedules.size() > 0) {
 				entityresult.setMetadata("job_id", jobid);
 				//notify jobid to user who created the schedule
				StringBuilder desc = new StringBuilder();
				desc.append("This email is to confirm that you successfully scheduled " + maintName + ". ");
				if (StringUtils.isNotBlank(jobid)) {
					desc.append("Jobid is: " + jobid + ". ");
				}
				notifyJobidToUser(maintName +" Job Scheduled", desc.toString(), user);

				if (ctype.equalsIgnoreCase("C3Hypervisor")) {
					//-----notify schedule to all VM owners (one email per user)
					notifyMAFSchedule(maintName, schedules, interval, user);
				}
				if (ctype.equalsIgnoreCase("Baremetal") && StringUtils.equalsIgnoreCase(rr, "RR-Hadoop")) {
					String to = PaasContext.getProperty("ctx.mail.maf.hadoop.notify.to", "DL-eBay-Hadoop-Services-Alerts@ebay.com");
					notifyMAFHadoopSchedule(maintName, schedules, interval, user, to);
				}
				if (ctype.equalsIgnoreCase("Baremetal") && StringUtils.equalsIgnoreCase(rr, "RR-Cassini")) {
					String to = PaasContext.getProperty("ctx.mail.maf.cassini.notify.to", "DL-eBay-Ops-Search@ebay.com");
					notifyMAFHadoopSchedule(maintName, schedules, interval, user, to);
				}
				if (ctype.equalsIgnoreCase("Baremetal") && StringUtils.equalsIgnoreCase(rr, "RR-Zoom")) {
					String to = PaasContext.getProperty("ctx.mail.maf.zoom.notify.to", "DL-eBay-Platform-zStoreDev@ebay.com");
					notifyMAFHadoopSchedule(maintName, schedules, interval, user, to);
				}
				if (ctype.equalsIgnoreCase("TessNode")) {
					//-----notify schedule to all pod owners (one email per user)
					notifyMAFTessSchedule(maintName, schedules, interval, user);
				}
 			}

 			if (schedules.size() == 0) {
				Entity schedule = new Entity(Entity.MAF_SERVICE, "no_hosts", ename);
				schedules.add(schedule);
			}

			entityresult.setResult(schedules);
			r.setResult(entityresult);
			r.getStatus().setStatusCode(PaasStatus.OK);
		} catch (Exception e) {
			LOG.ERROR(this, e, "Exception while scheduling maintenance: "+ uriInfo.getPath());
			return r.finish(output, callback, "/dashboard/maf/schedule.jsp", e);
		}

		return r.finish(output, callback, "/dashboard/maf/schedule.jsp");
	}
	
	private boolean isNlaMafOwner(String owner) {
		return StringUtils.equalsIgnoreCase(owner, "nlastaging")
				|| StringUtils.equalsIgnoreCase(owner, "nla");
	}

	private String getMafNotifyRecipients(String owner) {
		String configuredRecipients = PaasContext.getProperty("ctx.mail.maf.notify.to");
		List<String> recipients = new ArrayList<String>();
		if (StringUtils.isNotBlank(configuredRecipients)) {
			for (String recipient : configuredRecipients.split(",")) {
				if (!StringUtils.equalsIgnoreCase(StringUtils.trim(recipient), "DL-eBay-IRT@ebay.com")) {
					recipients.add(StringUtils.trim(recipient));
				}
			}
		}
		if (isNlaMafOwner(owner)) {
			recipients.add("DL-eBay-IRT@ebay.com");
		}
		return StringUtils.join(recipients, ",");
	}

	private String getMafNotifyRecipientsForJob(String jobid) {
		try {
			Entity job = MafDao.getJobDetails(jobid);
			return getMafNotifyRecipients(job == null ? null : job.get("user"));
		} catch (Exception e) {
			LOG.ERROR(this, e, "Unable to resolve MAF job owner for notification filtering: " + jobid);
			return getMafNotifyRecipients(null);
		}
	}

	private void notifyJobidToUser(String subject, String description, String user) throws Exception {
		String emailTo = isNlaMafOwner(user)
				? "DL-eBay-NSE@ebay.com"
				: user+"@ebay.com";
		EmailNotify.notifyMafJobid(subject, description, emailTo, null);
	}
	
	/**
	 * Get firmware data.
	 *
	 * @param source The target type provided by user
	 * @param target The target provided by user
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request
	 * @param uriInfo
	 * @param filter Path parameter: filter
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@POST
	@Path("getfirmwaredata/{filter}")
	@Produces("application/json")
	public Response getFirmwareData(
			@PathParam("filter") String filter,
			@FormParam("source") String source,
			@FormParam("target") String target,
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers, 
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		EntityResponse r = new EntityResponse("getFirmwareData", "getFirmwareData", uriInfo, headers, request);
		r.setFilter(filter);
		//set redirect jsp page
		String rpage = "/dashboard/maf/validatefirmwaretarget.jsp";
		
		try {
			
			String hosts = null;
			if (StringUtils.equalsIgnoreCase(source, "rack")) {
				String[] racklist = target.trim().split("[\\s,]+");
				for (String rack: racklist) {
					String cmsquery = "Rack[@resourceId=\"" + rack + "\"].assets[@assetType=\"Server\"]{@resourceId}";
					String rhosts = StateServer.getInstance().getRackAssets(cmsquery);
					if (StringUtils.isBlank(hosts)) {
						hosts = rhosts;
					} else {
						hosts = hosts + ", " + rhosts;
					}
				}
			} else if (StringUtils.equalsIgnoreCase(source, "parenttag")) {
				String[] chassislist = target.trim().split("[\\s,]+");
				for (String chassis: chassislist) {
					String cmsquery = "Asset[@parentTag=\"" + chassis + "\"]{@resourceId}";
					String chosts = StateServer.getInstance().getChassisAssets(cmsquery);
					if (StringUtils.isBlank(hosts)) {
						hosts = chosts;
					} else {
						hosts = hosts + ", " + chosts;
					}
				}
			} else if (StringUtils.equalsIgnoreCase(source, "switch")) {
				String[] switchlist = target.trim().split("[\\s,]+");
				for (String iswitch: switchlist) {
					String cmsquery = "NetworkDevice[@switchLabel=\"" + iswitch + "\"].networkPorts.port!NetworkController.networkControllers!AssetServer.asset{@resourceId}";
					String shosts = StateServer.getInstance().getChassisAssets(cmsquery);
					if (StringUtils.isBlank(hosts)) {
						hosts = shosts;
					} else {
						hosts = hosts + ", " + shosts;
					}
				}
			} else if (StringUtils.equalsIgnoreCase(source, "asset")) {
				hosts = target.trim();
			} 

			String emsg = null;
			EntityResult result = new EntityResult();
			
			if (StringUtils.isBlank(hosts)) {
				emsg = "No assets found in CMS for the given input.";
				r.setResult(result);				
			} else {
				String[] hlist = hosts.split("[\\s,]+");
				List<Entity> allAssets = new ArrayList<Entity>();
				List<Entity> allCompliant = new ArrayList<Entity>();
				List<Entity> allNonCompliant = new ArrayList<Entity>();
				List<Entity> biosCompliant = new ArrayList<Entity>();
				List<Entity> biosNonCompliant = new ArrayList<Entity>();
				List<Entity> bmcCompliant = new ArrayList<Entity>();
				List<Entity> bmcNonCompliant = new ArrayList<Entity>();
				List<String> allNcAssets = new ArrayList<String>();
				List<String> biosNcAssets = new ArrayList<String>();
				List<String> bmcNcAssets = new ArrayList<String>();
				
				for (String assetid: hlist) {
					boolean biosMismatch = false;
					boolean bmcMismatch = false;
					boolean compliant = true;
					String rack = StateServer.getInstance().getRack(assetid, SOURCE.DEFAULT);
					EntityResult aresult = StateServer.getInstance().asset(rack, assetid, StateServer.SOURCE.DEFAULT);
					Entity asset = aresult.getSingle();
					String rr = asset.get(StateConstants.RESERVED_RESOURCE);
					EntityResult noderesult = StateServer.getInstance().nodeServerLogicalOnAsset(assetid, StateServer.SOURCE.DEFAULT);
					String fqdn = null;
					if (noderesult != null && noderesult.getTotalNum() == 1) {
						Entity nodeServer = noderesult.getFirst();
						fqdn = nodeServer.get("fqdn");
					} else {
						fqdn = "Warmcache";
					}
					Entity firmwareWisb = StateServer.getInstance().getAssetFirmwareWisb(assetid);
					LOG.INFO(this, "-----firmwareWisb entity from CMS: " + firmwareWisb.expand());
					
					String biosWisb = null;
					String biosWiri = null;
					String bmcWisb = null;
					String bmcWiri = null;
					
					if (firmwareWisb != null) {
						String jbioswisb = firmwareWisb.get("biosVersion");
						JSONObject jsonbioswisb = JSONObject.fromObject(jbioswisb);
						biosWisb = jsonbioswisb.getString("latestversion");
						
						String jbioswiri = firmwareWisb.get("bios");
						JSONObject jsonbioswiri = JSONObject.fromObject(jbioswiri);
						biosWiri = jsonbioswiri.getString("bios_version");
						
						String jbmcwisb = firmwareWisb.get("bmcVersion");
						JSONObject jsonbmcwisb = JSONObject.fromObject(jbmcwisb);
						bmcWisb = jsonbmcwisb.getString("latestversion");
						
						String jbmcwiri = firmwareWisb.get("bmc");
						JSONObject jsonbmcwiri = JSONObject.fromObject(jbmcwiri);
						bmcWiri = jsonbmcwiri.getString("bmc_version");
					}
					
					if (!StringUtils.equals(biosWiri, biosWisb)) {
						biosMismatch = true;
						}
					if (!StringUtils.equals(bmcWiri, bmcWisb)) {
						bmcMismatch = true;
					}
					if (biosMismatch || bmcMismatch) {
						compliant = false;
					}
					
					Entity easset = new Entity(Entity.MAF_SERVICE, "fwrecord", assetid);
					easset.set("assetid", assetid);
					easset.set("rackid", rack);
					easset.set("fqdn", fqdn);
					easset.set("rr", rr);
					easset.set("bioswisb", biosWisb);
					easset.set("bioswiri", biosWiri);
					easset.set("bmcwisb", bmcWisb);
					easset.set("bmcwiri", bmcWiri);
					easset.set("compliant", Boolean.toString(compliant));
					allAssets.add(easset);
					
					if (biosMismatch) {
						biosNonCompliant.add(easset);
						biosNcAssets.add(assetid);
					} else {
						biosCompliant.add(easset);
					}
					if (bmcMismatch) {
						bmcNonCompliant.add(easset);
						bmcNcAssets.add(assetid);
					} else {
						bmcCompliant.add(easset);
					}
					if (compliant) {
						allCompliant.add(easset);
					} else {
						allNonCompliant.add(easset);
						allNcAssets.add(assetid);
					}				
				}
				
				String sbiosnc = "";
				String sbmcnc = "";
				String sallnc = "";
				if (biosNcAssets.size() > 0) {
					String str = biosNcAssets.toString();
					sbiosnc = str.substring(1, str.length()-1);
				}
				if (bmcNcAssets.size() > 0) {
					String str = bmcNcAssets.toString();
					sbmcnc = str.substring(1, str.length()-1);
				}
				if (allNcAssets.size() > 0) {
					String str = allNcAssets.toString();
					sallnc = str.substring(1, str.length()-1);
				}
				Entity e = new Entity("metrics", null, null);
				e.set("filter", filter);
				e.set("source", source);
				e.set("target", target);
				e.set("all", String.valueOf(allAssets.size()));
				e.set("allCompliant", String.valueOf(allCompliant.size()));
				e.set("allNonCompliant", String.valueOf(allNonCompliant.size()));
				e.set("biosCompliant", String.valueOf(biosCompliant.size()));
				e.set("biosNonCompliant", String.valueOf(biosNonCompliant.size()));
				e.set("bmcCompliant", String.valueOf(bmcCompliant.size()));
				e.set("bmcNonCompliant", String.valueOf(bmcNonCompliant.size()));
				e.set("biosNcAssets", sbiosnc);
				e.set("bmcNcAssets", sbmcnc);
				e.set("allNcAssets", sallnc);

				if (StringUtils.equals(filter, "all")) {
					result.setResult(allAssets);
				} else if (StringUtils.equals(filter, "allCompliant")) {
					result.setResult(allCompliant);
				} else if (StringUtils.equals(filter, "allNonCompliant")) {
					result.setResult(allNonCompliant);
				} else if (StringUtils.equals(filter, "biosCompliant")) {
					result.setResult(biosCompliant);
				} else if (StringUtils.equals(filter, "biosNonCompliant")) {
					result.setResult(biosNonCompliant);
				} else if (StringUtils.equals(filter, "bmcCompliant")) {
					result.setResult(bmcCompliant);
				} else if (StringUtils.equals(filter, "bmcNonCompliant")) {
					result.setResult(bmcNonCompliant);
				}
				result.setMetadata(e);
				r.setResult(result);			
			}
			r.getStatus().setStatusCode(PaasStatus.OK);
			
		} catch (Exception e) {
			LOG.ERROR(this, e, "Failure fetching firmware data from CMS.");
			return r.finish(output, callback, rpage);
		}
		return r.finish(output, callback, rpage);
	}
	
	/**
	 * Filter firmware data AJAX call.
	 *
	 * @param filter The filter selected by user
	 * @param source The target type provided by user
	 * @param target The target provided by user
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
	@Path("filterfirmwaredata/{filter}/{source}/{target}")
	@Produces("application/json")
	public Response filterFirmwareData(
			@PathParam("filter") String filter,
			@PathParam("source") String source,
			@PathParam("target") String target,
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers,
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		EntityResponse r = new EntityResponse("getFirmwareData", "getFirmwareData", uriInfo, headers, request);
		//set redirect jsp page
		String rpage = "/dashboard/maf/validatefirmwaretarget.jsp";

		try {
			r.setFilter(filter);

			String hosts = null;
			if (StringUtils.equalsIgnoreCase(source, "rack")) {
				String[] racklist = target.trim().split("[\\s,]+");
				for (String rack: racklist) {
					String cmsquery = "Rack[@resourceId=\"" + rack + "\"].assets[@assetType=\"Server\"]{@resourceId}";
					String rhosts = StateServer.getInstance().getRackAssets(cmsquery);
					if (StringUtils.isBlank(hosts)) {
						hosts = rhosts;
					} else {
						hosts = hosts + ", " + rhosts;
					}
				}
			} else if (StringUtils.equalsIgnoreCase(source, "parenttag")) {
				String[] chassislist = target.trim().split("[\\s,]+");
				for (String chassis: chassislist) {
					String cmsquery = "Asset[@parentTag=\"" + chassis + "\"]{@resourceId}";
					String chosts = StateServer.getInstance().getChassisAssets(cmsquery);
					if (StringUtils.isBlank(hosts)) {
						hosts = chosts;
					} else {
						hosts = hosts + ", " + chosts;
					}
				}
			} else if (StringUtils.equalsIgnoreCase(source, "switch")) {
				String[] switchlist = target.trim().split("[\\s,]+");
				for (String iswitch: switchlist) {
					String cmsquery = "NetworkDevice[@switchLabel=\"" + iswitch + "\"].networkPorts.port!NetworkController.networkControllers!AssetServer.asset{@resourceId}";
					String shosts = StateServer.getInstance().getChassisAssets(cmsquery);
					if (StringUtils.isBlank(hosts)) {
						hosts = shosts;
					} else {
						hosts = hosts + ", " + shosts;
					}
				}
			} else if (StringUtils.equalsIgnoreCase(source, "asset")) {
				hosts = target.trim();
			}

			String emsg = null;
			EntityResult result = new EntityResult();

			if (StringUtils.isBlank(hosts)) {
				emsg = "No assets found in CMS for the given input.";
				r.setResult(result);
			} else {
				String[] hlist = hosts.split("[\\s,]+");
				List<Entity> allAssets = new ArrayList<Entity>();
				List<Entity> allCompliant = new ArrayList<Entity>();
				List<Entity> allNonCompliant = new ArrayList<Entity>();
				List<Entity> biosCompliant = new ArrayList<Entity>();
				List<Entity> biosNonCompliant = new ArrayList<Entity>();
				List<Entity> bmcCompliant = new ArrayList<Entity>();
				List<Entity> bmcNonCompliant = new ArrayList<Entity>();
				List<String> allNcAssets = new ArrayList<String>();
				List<String> biosNcAssets = new ArrayList<String>();
				List<String> bmcNcAssets = new ArrayList<String>();

				for (String assetid: hlist) {
					boolean biosMismatch = false;
					boolean bmcMismatch = false;
					boolean compliant = true;
					String rack = StateServer.getInstance().getRack(assetid, SOURCE.DEFAULT);
					EntityResult aresult = StateServer.getInstance().asset(rack, assetid, StateServer.SOURCE.DEFAULT);
					Entity asset = aresult.getSingle();
					String rr = asset.get(StateConstants.RESERVED_RESOURCE);
					EntityResult noderesult = StateServer.getInstance().nodeServerLogicalOnAsset(assetid, StateServer.SOURCE.DEFAULT);
					String fqdn = null;
					if (noderesult != null && noderesult.getTotalNum() == 1) {
						Entity nodeServer = noderesult.getFirst();
						fqdn = nodeServer.get("fqdn");
					} else {
						fqdn = "Warmcache";
					}
					Entity firmwareWisb = StateServer.getInstance().getAssetFirmwareWisb(assetid);

					String biosWisb = null;
					String biosWiri = null;
					String bmcWisb = null;
					String bmcWiri = null;

					if (firmwareWisb != null) {
						String jbioswisb = firmwareWisb.get("biosVersion");
						JSONObject jsonbioswisb = JSONObject.fromObject(jbioswisb);
						biosWisb = jsonbioswisb.getString("latestversion");

						String jbioswiri = firmwareWisb.get("bios");
						JSONObject jsonbioswiri = JSONObject.fromObject(jbioswiri);
						biosWiri = jsonbioswiri.getString("bios_version");

						String jbmcwisb = firmwareWisb.get("bmcVersion");
						JSONObject jsonbmcwisb = JSONObject.fromObject(jbmcwisb);
						bmcWisb = jsonbmcwisb.getString("latestversion");

						String jbmcwiri = firmwareWisb.get("bmc");
						JSONObject jsonbmcwiri = JSONObject.fromObject(jbmcwiri);
						bmcWiri = jsonbmcwiri.getString("bmc_version");
					}

					if (!StringUtils.equals(biosWiri, biosWisb)) {
						biosMismatch = true;
						}
					if (!StringUtils.equals(bmcWiri, bmcWisb)) {
						bmcMismatch = true;
					}
					if (biosMismatch || bmcMismatch) {
						compliant = false;
					}

					Entity easset = new Entity(Entity.MAF_SERVICE, "fwrecord", assetid);
					easset.set("assetid", assetid);
					easset.set("rackid", rack);
					easset.set("fqdn", fqdn);
					easset.set("rr", rr);
					easset.set("bioswisb", biosWisb);
					easset.set("bioswiri", biosWiri);
					easset.set("bmcwisb", bmcWisb);
					easset.set("bmcwiri", bmcWiri);
					easset.set("compliant", Boolean.toString(compliant));
					allAssets.add(easset);

					if (biosMismatch) {
						biosNonCompliant.add(easset);
						biosNcAssets.add(assetid);
					} else {
						biosCompliant.add(easset);
					}
					if (bmcMismatch) {
						bmcNonCompliant.add(easset);
						bmcNcAssets.add(assetid);
					} else {
						bmcCompliant.add(easset);
					}
					if (compliant) {
						allCompliant.add(easset);
					} else {
						allNonCompliant.add(easset);
						allNcAssets.add(assetid);
					}
				}

				String sbiosnc = "";
				String sbmcnc = "";
				String sallnc = "";
				if (biosNcAssets.size() > 0) {
					String str = biosNcAssets.toString();
					sbiosnc = str.substring(1, str.length()-1);
				}
				if (bmcNcAssets.size() > 0) {
					String str = bmcNcAssets.toString();
					sbmcnc = str.substring(1, str.length()-1);
				}
				if (allNcAssets.size() > 0) {
					String str = allNcAssets.toString();
					sallnc = str.substring(1, str.length()-1);
				}
				Entity e = new Entity("metrics", null, null);
				e.set("filter", filter);
				e.set("source", source);
				e.set("target", target);
				e.set("all", String.valueOf(allAssets.size()));
				e.set("allCompliant", String.valueOf(allCompliant.size()));
				e.set("allNonCompliant", String.valueOf(allNonCompliant.size()));
				e.set("biosCompliant", String.valueOf(biosCompliant.size()));
				e.set("biosNonCompliant", String.valueOf(biosNonCompliant.size()));
				e.set("bmcCompliant", String.valueOf(bmcCompliant.size()));
				e.set("bmcNonCompliant", String.valueOf(bmcNonCompliant.size()));
				e.set("biosNcAssets", sbiosnc);
				e.set("bmcNcAssets", sbmcnc);
				e.set("allNcAssets", sallnc);

				if (StringUtils.equals(filter, "all")) {
					result.setResult(allAssets);
				} else if (StringUtils.equals(filter, "allCompliant")) {
					result.setResult(allCompliant);
				} else if (StringUtils.equals(filter, "allNonCompliant")) {
					result.setResult(allNonCompliant);
				} else if (StringUtils.equals(filter, "biosCompliant")) {
					result.setResult(biosCompliant);
				} else if (StringUtils.equals(filter, "biosNonCompliant")) {
					result.setResult(biosNonCompliant);
				} else if (StringUtils.equals(filter, "bmcCompliant")) {
					result.setResult(bmcCompliant);
				} else if (StringUtils.equals(filter, "bmcNonCompliant")) {
					result.setResult(bmcNonCompliant);
				}
				result.setMetadata(e);
				r.setResult(result);
			}
			r.getStatus().setStatusCode(PaasStatus.OK);

		} catch (Exception e) {
			LOG.ERROR(this, e, "Failure fetching firmware data from CMS.");
			return r.finish(output, callback, rpage);
		}
		return r.finish(output, callback, rpage);
	}
	
	/**
	 * Get firmware data for no reboot case.
	 *
	 * @param source The target type provided by user
	 * @param target The target provided by user
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request
	 * @param uriInfo
	 * @param filter Path parameter: filter
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@POST
	@Path("getfirmwarenrdata/{filter}")
	@Produces("application/json")
	public Response getFirmwareNrData(
			@PathParam("filter") String filter,
			@FormParam("source") String source,
			@FormParam("target") String target,
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers, 
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		EntityResponse r = new EntityResponse("getFirmwareDataNr", "getFirmwareDataNr", uriInfo, headers, request);
		r.setFilter(filter);
		//set redirect jsp page
		String rpage = "/dashboard/maf/viewfirmwarenrdata.jsp";
		
		try {
			
			String hosts = null;
			if (StringUtils.equalsIgnoreCase(source, "rack")) {
				String[] racklist = target.trim().split("[\\s,]+");
				for (String rack: racklist) {
					String cmsquery = "Rack[@resourceId=\"" + rack + "\"].assets[@assetType=\"Server\"]{@resourceId}";
					String rhosts = StateServer.getInstance().getRackAssets(cmsquery);
					if (StringUtils.isBlank(hosts)) {
						hosts = rhosts;
					} else {
						hosts = hosts + ", " + rhosts;
					}
				}
			} else if (StringUtils.equalsIgnoreCase(source, "parenttag")) {
				String[] chassislist = target.trim().split("[\\s,]+");
				for (String chassis: chassislist) {
					String cmsquery = "Asset[@parentTag=\"" + chassis + "\"]{@resourceId}";
					String chosts = StateServer.getInstance().getChassisAssets(cmsquery);
					if (StringUtils.isBlank(hosts)) {
						hosts = chosts;
					} else {
						hosts = hosts + ", " + chosts;
					}
				}
			} else if (StringUtils.equalsIgnoreCase(source, "switch")) {
				String[] switchlist = target.trim().split("[\\s,]+");
				for (String iswitch: switchlist) {
					String cmsquery = "NetworkDevice[@switchLabel=\"" + iswitch + "\"].networkPorts.port!NetworkController.networkControllers!AssetServer.asset{@resourceId}";
					String shosts = StateServer.getInstance().getChassisAssets(cmsquery);
					if (StringUtils.isBlank(hosts)) {
						hosts = shosts;
					} else {
						hosts = hosts + ", " + shosts;
					}
				}
			} else if (StringUtils.equalsIgnoreCase(source, "asset")) {
				hosts = target.trim();
			} 

			String emsg = null;
			EntityResult result = new EntityResult();
			
			if (StringUtils.isBlank(hosts)) {
				emsg = "No assets found in CMS for the given input.";
				r.setResult(result);				
			} else {
				String[] hlist = hosts.split("[\\s,]+");
				List<Entity> allAssets = new ArrayList<Entity>();
				List<Entity> allCompliant = new ArrayList<Entity>();
				List<Entity> allNonCompliant = new ArrayList<Entity>();
				List<Entity> biosCompliant = new ArrayList<Entity>();
				List<Entity> biosNonCompliant = new ArrayList<Entity>();
				List<Entity> bmcCompliant = new ArrayList<Entity>();
				List<Entity> bmcNonCompliant = new ArrayList<Entity>();
				List<String> allNcAssets = new ArrayList<String>();
				List<String> biosNcAssets = new ArrayList<String>();
				List<String> bmcNcAssets = new ArrayList<String>();
				
				for (String assetid: hlist) {
					boolean biosMismatch = false;
					boolean bmcMismatch = false;
					boolean compliant = true;
					String rack = StateServer.getInstance().getRack(assetid, SOURCE.DEFAULT);
					EntityResult aresult = StateServer.getInstance().asset(rack, assetid, StateServer.SOURCE.DEFAULT);
					Entity asset = aresult.getSingle();
					String rr = asset.get(StateConstants.RESERVED_RESOURCE);
					EntityResult noderesult = StateServer.getInstance().nodeServerLogicalOnAsset(assetid, StateServer.SOURCE.DEFAULT);
					String fqdn = null;
					if (noderesult != null && noderesult.getTotalNum() == 1) {
						Entity nodeServer = noderesult.getFirst();
						fqdn = nodeServer.get("fqdn");
					} else {
						fqdn = "Warmcache";
					}
					Entity firmwareWisb = StateServer.getInstance().getAssetFirmwareWisb(assetid);
					LOG.INFO(this, "-----firmwareWisb entity from CMS: " + firmwareWisb.expand());
					
					String biosWisb = null;
					String biosWiri = null;
					String bmcWisb = null;
					String bmcWiri = null;
					
					if (firmwareWisb != null) {
						String jbioswisb = firmwareWisb.get("biosVersion");
						JSONObject jsonbioswisb = JSONObject.fromObject(jbioswisb);
						biosWisb = jsonbioswisb.getString("latestversion");
						
						String jbioswiri = firmwareWisb.get("bios");
						JSONObject jsonbioswiri = JSONObject.fromObject(jbioswiri);
						biosWiri = jsonbioswiri.getString("bios_version");
						
						String jbmcwisb = firmwareWisb.get("bmcVersion");
						JSONObject jsonbmcwisb = JSONObject.fromObject(jbmcwisb);
						bmcWisb = jsonbmcwisb.getString("latestversion");
						
						String jbmcwiri = firmwareWisb.get("bmc");
						JSONObject jsonbmcwiri = JSONObject.fromObject(jbmcwiri);
						bmcWiri = jsonbmcwiri.getString("bmc_version");
					}
					
					if (!StringUtils.equals(biosWiri, biosWisb)) {
						biosMismatch = true;
						}
					if (!StringUtils.equals(bmcWiri, bmcWisb)) {
						bmcMismatch = true;
					}
					if (biosMismatch || bmcMismatch) {
						compliant = false;
					}
					
					Entity easset = new Entity(Entity.MAF_SERVICE, "fwrecord", assetid);
					easset.set("assetid", assetid);
					easset.set("rackid", rack);
					easset.set("fqdn", fqdn);
					easset.set("rr", rr);
					easset.set("bioswisb", biosWisb);
					easset.set("bioswiri", biosWiri);
					easset.set("bmcwisb", bmcWisb);
					easset.set("bmcwiri", bmcWiri);
					easset.set("compliant", Boolean.toString(compliant));
					allAssets.add(easset);
					
					if (biosMismatch) {
						biosNonCompliant.add(easset);
						biosNcAssets.add(assetid);
					} else {
						biosCompliant.add(easset);
					}
					if (bmcMismatch) {
						bmcNonCompliant.add(easset);
						bmcNcAssets.add(assetid);
					} else {
						bmcCompliant.add(easset);
					}
					if (compliant) {
						allCompliant.add(easset);
					} else {
						allNonCompliant.add(easset);
						allNcAssets.add(assetid);
					}				
				}
				
				String sbiosnc = "";
				String sbmcnc = "";
				String sallnc = "";
				if (biosNcAssets.size() > 0) {
					String str = biosNcAssets.toString();
					sbiosnc = str.substring(1, str.length()-1);
				}
				if (bmcNcAssets.size() > 0) {
					String str = bmcNcAssets.toString();
					sbmcnc = str.substring(1, str.length()-1);
				}
				if (allNcAssets.size() > 0) {
					String str = allNcAssets.toString();
					sallnc = str.substring(1, str.length()-1);
				}
				Entity e = new Entity("metrics", null, null);
				e.set("filter", filter);
				e.set("source", source);
				e.set("target", target);
				e.set("all", String.valueOf(allAssets.size()));
				e.set("allCompliant", String.valueOf(allCompliant.size()));
				e.set("allNonCompliant", String.valueOf(allNonCompliant.size()));
				e.set("biosCompliant", String.valueOf(biosCompliant.size()));
				e.set("biosNonCompliant", String.valueOf(biosNonCompliant.size()));
				e.set("bmcCompliant", String.valueOf(bmcCompliant.size()));
				e.set("bmcNonCompliant", String.valueOf(bmcNonCompliant.size()));
				e.set("biosNcAssets", sbiosnc);
				e.set("bmcNcAssets", sbmcnc);
				e.set("allNcAssets", sallnc);

				if (StringUtils.equals(filter, "all")) {
					result.setResult(allAssets);
				} else if (StringUtils.equals(filter, "allCompliant")) {
					result.setResult(allCompliant);
				} else if (StringUtils.equals(filter, "allNonCompliant")) {
					result.setResult(allNonCompliant);
				} else if (StringUtils.equals(filter, "biosCompliant")) {
					result.setResult(biosCompliant);
				} else if (StringUtils.equals(filter, "biosNonCompliant")) {
					result.setResult(biosNonCompliant);
				} else if (StringUtils.equals(filter, "bmcCompliant")) {
					result.setResult(bmcCompliant);
				} else if (StringUtils.equals(filter, "bmcNonCompliant")) {
					result.setResult(bmcNonCompliant);
				}
				result.setMetadata(e);
				r.setResult(result);			
			}
			r.getStatus().setStatusCode(PaasStatus.OK);
			
		} catch (Exception e) {
			LOG.ERROR(this, e, "Failure fetching firmware data for no reboot case from CMS.");
			return r.finish(output, callback, rpage);
		}
		return r.finish(output, callback, rpage);
	}
	
	/**
	 * Filter firmware data for no reboot case AJAX call.
	 *
	 * @param filter The filter selected by user
	 * @param source The target type provided by user
	 * @param target The target provided by user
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
	@Path("filterfirmwarenrdata/{filter}/{source}/{target}")
	@Produces("application/json")
	public Response filterFirmwareNrData(
			@PathParam("filter") String filter,
			@PathParam("source") String source,
			@PathParam("target") String target,
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers,
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		EntityResponse r = new EntityResponse("getFirmwareDataNr", "getFirmwareDataNr", uriInfo, headers, request);
		//set redirect jsp page
		String rpage = "/dashboard/maf/viewfirmwarenrdata.jsp";

		try {
			r.setFilter(filter);

			String hosts = null;
			if (StringUtils.equalsIgnoreCase(source, "rack")) {
				String[] racklist = target.trim().split("[\\s,]+");
				for (String rack: racklist) {
					String cmsquery = "Rack[@resourceId=\"" + rack + "\"].assets[@assetType=\"Server\"]{@resourceId}";
					String rhosts = StateServer.getInstance().getRackAssets(cmsquery);
					if (StringUtils.isBlank(hosts)) {
						hosts = rhosts;
					} else {
						hosts = hosts + ", " + rhosts;
					}
				}
			} else if (StringUtils.equalsIgnoreCase(source, "parenttag")) {
				String[] chassislist = target.trim().split("[\\s,]+");
				for (String chassis: chassislist) {
					String cmsquery = "Asset[@parentTag=\"" + chassis + "\"]{@resourceId}";
					String chosts = StateServer.getInstance().getChassisAssets(cmsquery);
					if (StringUtils.isBlank(hosts)) {
						hosts = chosts;
					} else {
						hosts = hosts + ", " + chosts;
					}
				}
			} else if (StringUtils.equalsIgnoreCase(source, "switch")) {
				String[] switchlist = target.trim().split("[\\s,]+");
				for (String iswitch: switchlist) {
					String cmsquery = "NetworkDevice[@switchLabel=\"" + iswitch + "\"].networkPorts.port!NetworkController.networkControllers!AssetServer.asset{@resourceId}";
					String shosts = StateServer.getInstance().getChassisAssets(cmsquery);
					if (StringUtils.isBlank(hosts)) {
						hosts = shosts;
					} else {
						hosts = hosts + ", " + shosts;
					}
				}
			} else if (StringUtils.equalsIgnoreCase(source, "asset")) {
				hosts = target.trim();
			}

			String emsg = null;
			EntityResult result = new EntityResult();

			if (StringUtils.isBlank(hosts)) {
				emsg = "No assets found in CMS for the given input.";
				r.setResult(result);
			} else {
				String[] hlist = hosts.split("[\\s,]+");
				List<Entity> allAssets = new ArrayList<Entity>();
				List<Entity> allCompliant = new ArrayList<Entity>();
				List<Entity> allNonCompliant = new ArrayList<Entity>();
				List<Entity> biosCompliant = new ArrayList<Entity>();
				List<Entity> biosNonCompliant = new ArrayList<Entity>();
				List<Entity> bmcCompliant = new ArrayList<Entity>();
				List<Entity> bmcNonCompliant = new ArrayList<Entity>();
				List<String> allNcAssets = new ArrayList<String>();
				List<String> biosNcAssets = new ArrayList<String>();
				List<String> bmcNcAssets = new ArrayList<String>();

				for (String assetid: hlist) {
					boolean biosMismatch = false;
					boolean bmcMismatch = false;
					boolean compliant = true;
					String rack = StateServer.getInstance().getRack(assetid, SOURCE.DEFAULT);
					EntityResult aresult = StateServer.getInstance().asset(rack, assetid, StateServer.SOURCE.DEFAULT);
					Entity asset = aresult.getSingle();
					String rr = asset.get(StateConstants.RESERVED_RESOURCE);
					EntityResult noderesult = StateServer.getInstance().nodeServerLogicalOnAsset(assetid, StateServer.SOURCE.DEFAULT);
					String fqdn = null;
					if (noderesult != null && noderesult.getTotalNum() == 1) {
						Entity nodeServer = noderesult.getFirst();
						fqdn = nodeServer.get("fqdn");
					} else {
						fqdn = "Warmcache";
					}
					Entity firmwareWisb = StateServer.getInstance().getAssetFirmwareWisb(assetid);

					String biosWisb = null;
					String biosWiri = null;
					String bmcWisb = null;
					String bmcWiri = null;

					if (firmwareWisb != null) {
						String jbioswisb = firmwareWisb.get("biosVersion");
						JSONObject jsonbioswisb = JSONObject.fromObject(jbioswisb);
						biosWisb = jsonbioswisb.getString("latestversion");

						String jbioswiri = firmwareWisb.get("bios");
						JSONObject jsonbioswiri = JSONObject.fromObject(jbioswiri);
						biosWiri = jsonbioswiri.getString("bios_version");

						String jbmcwisb = firmwareWisb.get("bmcVersion");
						JSONObject jsonbmcwisb = JSONObject.fromObject(jbmcwisb);
						bmcWisb = jsonbmcwisb.getString("latestversion");

						String jbmcwiri = firmwareWisb.get("bmc");
						JSONObject jsonbmcwiri = JSONObject.fromObject(jbmcwiri);
						bmcWiri = jsonbmcwiri.getString("bmc_version");
					}

					if (!StringUtils.equals(biosWiri, biosWisb)) {
						biosMismatch = true;
						}
					if (!StringUtils.equals(bmcWiri, bmcWisb)) {
						bmcMismatch = true;
					}
					if (biosMismatch || bmcMismatch) {
						compliant = false;
					}

					Entity easset = new Entity(Entity.MAF_SERVICE, "fwrecord", assetid);
					easset.set("assetid", assetid);
					easset.set("rackid", rack);
					easset.set("fqdn", fqdn);
					easset.set("rr", rr);
					easset.set("bioswisb", biosWisb);
					easset.set("bioswiri", biosWiri);
					easset.set("bmcwisb", bmcWisb);
					easset.set("bmcwiri", bmcWiri);
					easset.set("compliant", Boolean.toString(compliant));
					allAssets.add(easset);

					if (biosMismatch) {
						biosNonCompliant.add(easset);
						biosNcAssets.add(assetid);
					} else {
						biosCompliant.add(easset);
					}
					if (bmcMismatch) {
						bmcNonCompliant.add(easset);
						bmcNcAssets.add(assetid);
					} else {
						bmcCompliant.add(easset);
					}
					if (compliant) {
						allCompliant.add(easset);
					} else {
						allNonCompliant.add(easset);
						allNcAssets.add(assetid);
					}
				}

				String sbiosnc = "";
				String sbmcnc = "";
				String sallnc = "";
				if (biosNcAssets.size() > 0) {
					String str = biosNcAssets.toString();
					sbiosnc = str.substring(1, str.length()-1);
				}
				if (bmcNcAssets.size() > 0) {
					String str = bmcNcAssets.toString();
					sbmcnc = str.substring(1, str.length()-1);
				}
				if (allNcAssets.size() > 0) {
					String str = allNcAssets.toString();
					sallnc = str.substring(1, str.length()-1);
				}
				Entity e = new Entity("metrics", null, null);
				e.set("filter", filter);
				e.set("source", source);
				e.set("target", target);
				e.set("all", String.valueOf(allAssets.size()));
				e.set("allCompliant", String.valueOf(allCompliant.size()));
				e.set("allNonCompliant", String.valueOf(allNonCompliant.size()));
				e.set("biosCompliant", String.valueOf(biosCompliant.size()));
				e.set("biosNonCompliant", String.valueOf(biosNonCompliant.size()));
				e.set("bmcCompliant", String.valueOf(bmcCompliant.size()));
				e.set("bmcNonCompliant", String.valueOf(bmcNonCompliant.size()));
				e.set("biosNcAssets", sbiosnc);
				e.set("bmcNcAssets", sbmcnc);
				e.set("allNcAssets", sallnc);

				if (StringUtils.equals(filter, "all")) {
					result.setResult(allAssets);
				} else if (StringUtils.equals(filter, "allCompliant")) {
					result.setResult(allCompliant);
				} else if (StringUtils.equals(filter, "allNonCompliant")) {
					result.setResult(allNonCompliant);
				} else if (StringUtils.equals(filter, "biosCompliant")) {
					result.setResult(biosCompliant);
				} else if (StringUtils.equals(filter, "biosNonCompliant")) {
					result.setResult(biosNonCompliant);
				} else if (StringUtils.equals(filter, "bmcCompliant")) {
					result.setResult(bmcCompliant);
				} else if (StringUtils.equals(filter, "bmcNonCompliant")) {
					result.setResult(bmcNonCompliant);
				}
				result.setMetadata(e);
				r.setResult(result);
			}
			r.getStatus().setStatusCode(PaasStatus.OK);

		} catch (Exception e) {
			LOG.ERROR(this, e, "Failure fetching firmware data from CMS.");
			return r.finish(output, callback, rpage);
		}
		return r.finish(output, callback, rpage);
	}

	/**
	 * Process firmware no reboot maintenance target.
	 *
	 * @param source The target type provided by user
	 * @param target The target provided by user
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request
	 * @param uriInfo
	 * @param mainttype Form parameter: mainttype
	 * @param valtype Form parameter: rvtype
	 * @param fwtarget Form parameter: fwtarget
	 * @param biosNcAssets Form parameter: biosNcAssets
	 * @param bmcNcAssets Form parameter: bmcNcAssets
	 * @param allNcAssets Form parameter: allNcAssets
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@POST
	@Path("processfirmwarenrtarget")
	@Produces("application/json")
	public Response processFirmwareNrTarget(
			@FormParam("source") String source,
			@FormParam("target") String target,
			@FormParam("mainttype") String mainttype,
			@FormParam("rvtype") String valtype,
			@FormParam("fwtarget") String fwtarget,
			@FormParam("biosNcAssets") String biosNcAssets,
			@FormParam("bmcNcAssets") String bmcNcAssets,
			@FormParam("allNcAssets") String allNcAssets,
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers,
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		EntityResponse r = new EntityResponse("validateTarget", "validateTarget", uriInfo, headers, request);

		//set redirect jsp page
		String rpage = "/dashboard/maf/schedulefirmwarenr.jsp";
		//mainttype is "Firmware"

		try {

			String user = r.getUser();
			String bios = "false";
			String bmc = "false";
			if (StringUtils.equalsIgnoreCase(fwtarget, "allnc")) {
				bios = "true";
				bmc = "true";
				target = allNcAssets;
			} else if (StringUtils.equalsIgnoreCase(fwtarget, "biosnc")) {
				bios = "true";
				target = biosNcAssets;
			} else if (StringUtils.equalsIgnoreCase(fwtarget, "bmcnc")) {
				bmc = "true";
				target = bmcNcAssets;
			}
			LOG.INFO(this, "MAF user: " + user + ", source: " + source + ", target: " + target + " validation started");

			String firmwaretype = "";
			if (StringUtils.equalsIgnoreCase(bios, "true")) {
				firmwaretype = "BIOS";
			}
			if (StringUtils.equalsIgnoreCase(bmc, "true")) {
				if (StringUtils.isNotBlank(firmwaretype)) {
					firmwaretype = firmwaretype + " & BMC";
				} else {
					firmwaretype = "BMC";
				}
			}
			String hosts = null;
			String description = null;
			String[] chassislist = null;
			if (StringUtils.equalsIgnoreCase(source, "rack")) {
				description = "Rack: " + target.trim();
				String[] racklist = target.trim().split("[\\s,]+");
				for (String rack: racklist) {
					String cmsquery = "Rack[@resourceId=\"" + rack + "\"].assets[@assetType=\"Server\"]{@resourceId}";
					String rhosts = StateServer.getInstance().getRackAssets(cmsquery);
					if (StringUtils.isBlank(hosts)) {
						hosts = rhosts;
					} else {
						hosts = hosts + ", " + rhosts;
					}
				}
			} else if (StringUtils.equalsIgnoreCase(source, "parenttag")) {
				description = "Chassis: " + target.trim();
				chassislist = target.trim().split("[\\s,]+");
				for (String chassis: chassislist) {
					String cmsquery = "Asset[@parentTag=\"" + chassis + "\"]{@resourceId}";
					String chosts = StateServer.getInstance().getChassisAssets(cmsquery);
					if (StringUtils.isBlank(hosts)) {
						hosts = chosts;
					} else {
						hosts = hosts + ", " + chosts;
					}
				}
			} else if (StringUtils.equalsIgnoreCase(source, "switch")) {
				description = "Switch: " + target.trim();
				String[] switchlist = target.trim().split("[\\s,]+");
				for (String iswitch: switchlist) {
					String cmsquery = "NetworkDevice[@switchLabel=\"" + iswitch + "\"].networkPorts.port!NetworkController.networkControllers!AssetServer.asset{@resourceId}";
					String shosts = StateServer.getInstance().getChassisAssets(cmsquery);
					if (StringUtils.isBlank(hosts)) {
						hosts = shosts;
					} else {
						hosts = hosts + ", " + shosts;
					}
				}
			} else if (StringUtils.equalsIgnoreCase(source, "asset")) {
				description = "Asset: " + target.trim();
				hosts = target.trim();
			}

			HashMap<String,Entity> eList = new HashMap<String,Entity>();
			boolean hasTess = false;
			boolean hasDintNode = false;
			boolean hasHadoopMaster = false;
			boolean hasFaultyLoms = false;
			//String testRr = null;
			String sourceRr = null;
			boolean multipleRr = false;
			List<String> totalLive = new ArrayList<String>();
			List<String> totalWarmcache = new ArrayList<String>();
			List<String> zoomFqdns = new ArrayList<String>();
			List<String> zoomLive = new ArrayList<String>();
			List<String> zoomWarmcache = new ArrayList<String>();
			List<String> cassiniFqdns = new ArrayList<String>();
			List<String> cassiniLive = new ArrayList<String>();
			List<String> cassiniWarmcache = new ArrayList<String>();
			List<String> hadoopFqdns = new ArrayList<String>();
			List<String> hadoopLive = new ArrayList<String>();
			List<String> hadoopWarmcache = new ArrayList<String>();
			List<String> c3Fqdns = new ArrayList<String>();
			List<String> c3Live = new ArrayList<String>();
			List<String> c3Warmcache = new ArrayList<String>();
			List<String> tessFqdns = new ArrayList<String>();
			List<String> tessLive = new ArrayList<String>();
			List<String> tessWarmcache = new ArrayList<String>();
			List<String> storageFqdns = new ArrayList<String>();
			List<String> storageLive = new ArrayList<String>();
			List<String> storageWarmcache = new ArrayList<String>();
			HashMap<String,String> fqdnEnvMap = new HashMap<String,String>();
			HashMap<String,List<String>> unsupportedRR = new HashMap<String,List<String>>();
			String unsupportedRRMsg = null;
			List<String> faultyLoms = new ArrayList<String>();

			String emsg = "";
			List<String> noFqdnList = new ArrayList<String>();
			try {
				if (hosts.equals("null") || StringUtils.isBlank(hosts)) {
					emsg = "No assets found in CMS for the given input.";
				}
			} catch (Exception ex) {
				LOG.ERROR(this, ex, "No assets found in CMS for the given input.");
				emsg = "No assets found in CMS for the given input.";
			}

			if (StringUtils.isNotBlank(hosts)) {
				LOG.INFO(this, "MAF user: " + user + ", source: " + source + ", target: " + target + ", fetched assets");
				String[] hlist = hosts.split("[\\s,]+");

				if (StringUtils.equalsIgnoreCase(mainttype, "Firmware")) {
					if (StringUtils.equalsIgnoreCase(bios, "false") && StringUtils.equalsIgnoreCase(bmc, "false")) {
						emsg = "Firmware type is not selected.";
					}
					if (StringUtils.isBlank(emsg)) {
						// get sku of all assets - should be same
						String sourceSku = null;
						String rasset = null;
						for (String assetid : hlist) {
							Entity esku = StateServer.getInstance().skuOnAsset(assetid, StateServer.SOURCE.DEFAULT);
							if (esku != null) {
								rasset = assetid;
								String sku = esku.getName();
								if (StringUtils.isBlank(sourceSku)) {
									sourceSku = sku;
								} else if (!StringUtils.equalsIgnoreCase(sourceSku, sku)) {
									emsg = "Please input assets of same SKU.";
									break;
								}
							}
						}
						// check if the SKU has firmware type upgrade git link defined in CMS
						if (StringUtils.isBlank(emsg)) {
							String biosUrl = null;
							String bmcUrl = null;
							String fwmsg = "";
							if (StringUtils.equalsIgnoreCase(bios, "true")) {
								Entity skuEntity = StateServer.getInstance().skuConfigDetailOnAsset(rasset, "BIOS");
								if (skuEntity != null) {
									JSONObject config = JSONObject.fromObject(skuEntity.get("configurationDetails").toString());
									JSONObject fwversions = config.getJSONObject("firmwareVersion");
									if (fwversions.containsKey("upgrade_script")) {
										biosUrl = fwversions.getString("upgrade_script");
									}
									if (StringUtils.isBlank(biosUrl)) {
										fwmsg = "BIOS upgrade script is not defined in CMS for: " + sourceSku + ". ";
									}
								}
							}
							if (StringUtils.equalsIgnoreCase(bmc, "true")) {
								Entity skuEntity = StateServer.getInstance().skuConfigDetailOnAsset(rasset, "BMC");
								if (skuEntity != null) {
									JSONObject config = JSONObject.fromObject(skuEntity.get("configurationDetails").toString());
									JSONObject fwversions = config.getJSONObject("firmwareVersion");
									if (fwversions.containsKey("upgrade_script")) {
										bmcUrl = fwversions.getString("upgrade_script");
									}
									if (StringUtils.isBlank(bmcUrl)) {
										fwmsg = fwmsg + "BMC upgrade script is not defined in CMS for: " + sourceSku + ".";
									}
								}
							}
							if (StringUtils.isNotBlank(fwmsg)) {
								emsg = fwmsg;
							}
						}
					}
				}
				if (StringUtils.isBlank(emsg)) {
					for (String assetid: hlist) {
						String rack = StateServer.getInstance().getRack(assetid, SOURCE.DEFAULT);
						EntityResult result = StateServer.getInstance().asset(rack, assetid, StateServer.SOURCE.DEFAULT);
						Entity asset = result.getSingle();
						String rr = asset.get(StateConstants.RESERVED_RESOURCE);
						String owner = asset.get(StateConstants.OWNER);

						if (!(StringUtils.equalsIgnoreCase(rr, "RR-OpenStratus") || StringUtils.equalsIgnoreCase(rr, "RR-Hadoop")
								|| StringUtils.equalsIgnoreCase(rr, "RR-Cassini") || StringUtils.equalsIgnoreCase(rr, "RR-TessIO") || StringUtils.equalsIgnoreCase(rr, "RR-TessIO-ISO")
								|| StringUtils.equalsIgnoreCase(rr, "RR-NuData") || StringUtils.equalsIgnoreCase(rr, "RR-Pronto") || StringUtils.equalsIgnoreCase(rr, "RR-VectorDB") || StringUtils.equalsIgnoreCase(rr, "RR-NuSQL")
								|| StringUtils.equalsIgnoreCase(rr, "RR-Media") || StringUtils.equalsIgnoreCase(rr, "RR-SDS")
								|| StringUtils.equalsIgnoreCase(rr, "RR-AI-superpod") || StringUtils.equalsIgnoreCase(rr, "RR-CDTRW") 
								|| StringUtils.equalsIgnoreCase(rr, "RR-Media-on-Edge")
								|| StringUtils.equalsIgnoreCase(rr, "RR-Eval") || StringUtils.equalsIgnoreCase(rr, "RR-Zoom")
								|| StringUtils.equalsIgnoreCase(rr, "RR-Storage") || StringUtils.equalsIgnoreCase(rr, "RR-TBZCloud")
								|| StringUtils.equalsIgnoreCase(rr, "RR-AI-eBay") || StringUtils.equalsIgnoreCase(rr, "RR-SLB"))) {

							if (unsupportedRR.containsKey(rr)) {
								List<String> rrAssets = unsupportedRR.get(rr);
								rrAssets.add(assetid);
								unsupportedRR.put(rr, rrAssets);
							} else {
								List<String> rrAssets = new ArrayList<String>();
								rrAssets.add(assetid);
								unsupportedRR.put(rr, rrAssets);
							}
							continue;
						} else {
							if (StringUtils.isBlank(sourceRr)) {
								sourceRr = rr;
							} else if (!StringUtils.equalsIgnoreCase(sourceRr, rr)){
								multipleRr = true;
							}
						}

						EntityResult noderesult = StateServer.getInstance().nodeServerLogicalOnAsset(assetid, StateServer.SOURCE.DEFAULT);
						String fqdn = null;
						String podfqdn = null;
						String computeType = "Warmcache";
						String az = null;
						if (noderesult != null && noderesult.getTotalNum() == 1) {
							Entity nodeServer = noderesult.getFirst();
							fqdn = nodeServer.get("fqdn");
							if (StringUtils.isBlank(fqdn)) {
								noFqdnList.add(assetid);
								continue;
							}
							totalLive.add(assetid);
							String env = StateServer.getInstance().getEnvLabel(fqdn);
							fqdnEnvMap.put(fqdn, env);
							//can show input source ptag/rack in health result from asset entity
							if ((StringUtils.equalsIgnoreCase(rr, "RR-TessIO") || StringUtils.equalsIgnoreCase(rr, "RR-TessIO-ISO") || StringUtils.equalsIgnoreCase(rr, "RR-OpenStratus")
									|| StringUtils.equalsIgnoreCase(rr, "RR-NuData") || StringUtils.equalsIgnoreCase(rr, "RR-Pronto") || StringUtils.equalsIgnoreCase(rr, "RR-VectorDB") || StringUtils.equalsIgnoreCase(rr, "RR-NuSQL")
									|| StringUtils.equalsIgnoreCase(rr, "RR-Media") || StringUtils.equalsIgnoreCase(rr, "RR-SDS")
									|| StringUtils.equalsIgnoreCase(rr, "RR-AI-eBay")
									|| StringUtils.equalsIgnoreCase(rr, "RR-AI-superpod") || StringUtils.equalsIgnoreCase(rr, "RR-CDTRW") 
									|| StringUtils.equalsIgnoreCase(rr, "RR-Media-on-Edge")
									|| StringUtils.equalsIgnoreCase(rr, "RR-Eval") || StringUtils.equalsIgnoreCase(rr, "RR-Storage")
									|| StringUtils.equalsIgnoreCase(rr, "RR-Hadoop") || StringUtils.equalsIgnoreCase(rr, "RR-Zoom")
									|| StringUtils.equalsIgnoreCase(rr, "RR-TBZCloud") || StringUtils.equalsIgnoreCase(rr, "RR-SLB"))
									&& StringUtils.startsWithIgnoreCase(env, "tess")) {
								computeType = "TessNode";
							} else {
								computeType = nodeServer.get(StateConstants.COMPUTETYPE);
								if (StringUtils.equals(computeType, "C3hypervisor")) {
									computeType = "C3Hypervisor";
									az = StateServer.getInstance().getHypervisorAZ(fqdn);
								} else {
									computeType = "Baremetal";
								}
							}

							if (StringUtils.equalsIgnoreCase(computeType, "TessNode")) {
								String dedicated = null;
								try {
									TessComputeNode tci = TessClusterInfoDBAccess.getClusterByAsset(assetid);
									dedicated = tci.getDedicated();
								} catch (Exception e) {
									LOG.ERROR(MAF.class, e, "Dedicated is null from DB for: " + assetid);
									//fetch from metadata
									try {
										TessGetMetadataRequest req = new TessGetMetadataRequest(assetid);
										PerformResponse resp = req.perform();
										if (resp.getStatus()) {
											JSONObject res = resp.getResult();
											JSONObject metadata = res.getJSONObject("response").getJSONObject("labels");
											dedicated = metadata.getString("dedicated");
										} else {
											LOG.ERROR(this, "GetMetadata request failed for " + assetid + ", response: " + resp.getResult());
										}
									} catch (Exception ex) {
										LOG.ERROR(this, ex, "Exception occurred while fetching Tess metadata for " + assetid);
									}
								}
								if (StringUtils.equalsIgnoreCase(dedicated, "hadoop") || StringUtils.equalsIgnoreCase(dedicated, "tokenization")) {
									hadoopLive.add(assetid);
									hadoopFqdns.add(fqdn);
									computeType = "Baremetal";
								} else {
									hasTess = true;
									tessLive.add(assetid);
									tessFqdns.add(fqdn);
								}
							} else if (StringUtils.equalsIgnoreCase(computeType, "C3Hypervisor")) {
								c3Live.add(assetid);
								c3Fqdns.add(fqdn);
							} else if (StringUtils.equalsIgnoreCase(computeType, "Baremetal")) {
								if (StringUtils.equalsIgnoreCase(rr, "RR-Zoom")) {
									zoomLive.add(assetid);
									zoomFqdns.add(fqdn);
								} else if (StringUtils.equalsIgnoreCase(rr, "RR-Storage")) {
									storageLive.add(assetid);
									storageFqdns.add(fqdn);
								} else if (StringUtils.equalsIgnoreCase(rr, "RR-Hadoop")) {
									hadoopLive.add(assetid);
									hadoopFqdns.add(fqdn);
								} else if (StringUtils.equalsIgnoreCase(rr, "RR-Cassini")) {
									cassiniLive.add(assetid);
									cassiniFqdns.add(fqdn);
								} else if (StringUtils.equalsIgnoreCase(rr, "RR-OpenStratus") || StringUtils.equalsIgnoreCase(rr, "RR-TessIO") || StringUtils.equalsIgnoreCase(rr, "RR-TessIO-ISO")
										|| StringUtils.equalsIgnoreCase(rr, "RR-NuData") || StringUtils.equalsIgnoreCase(rr, "RR-Pronto") || StringUtils.equalsIgnoreCase(rr, "RR-VectorDB") || StringUtils.equalsIgnoreCase(rr, "RR-NuSQL")
										|| StringUtils.equalsIgnoreCase(rr, "RR-AI-superpod") || StringUtils.equalsIgnoreCase(rr, "RR-CDTRW") 
										|| StringUtils.equalsIgnoreCase(rr, "RR-Media-on-Edge")
										|| StringUtils.equalsIgnoreCase(rr, "RR-Media") || StringUtils.equalsIgnoreCase(rr, "RR-SDS") || StringUtils.equalsIgnoreCase(rr, "RR-AI-eBay")
										|| StringUtils.equalsIgnoreCase(rr, "RR-Eval") || StringUtils.equalsIgnoreCase(rr, "RR-TBZCloud") || StringUtils.equalsIgnoreCase(rr, "RR-SLB")) {
									c3Live.add(assetid);
									c3Fqdns.add(fqdn);
								} else {
									emsg = rr + " of compute-type: " + computeType + "[" + assetid + "] is not currently supported in MAF.";
									break;
								}
							}
						} else {
							totalWarmcache.add(assetid);
							if (StringUtils.equalsIgnoreCase(rr, "RR-Zoom")) {
								zoomWarmcache.add(assetid);
							} else if (StringUtils.equalsIgnoreCase(rr, "RR-Storage")) {
								storageWarmcache.add(assetid);
							} else if (StringUtils.equalsIgnoreCase(rr, "RR-Hadoop")) {
								hadoopWarmcache.add(assetid);
							} else if (StringUtils.equalsIgnoreCase(rr, "RR-Cassini")) {
								cassiniWarmcache.add(assetid);
							} else if (StringUtils.equalsIgnoreCase(rr, "RR-OpenStratus") && !StringUtils.equalsIgnoreCase(owner, StateConstants.MANAGEDBY_Tess)) {
								c3Warmcache.add(assetid);
							} else if (StringUtils.equalsIgnoreCase(rr, "RR-TessIO") || StringUtils.equalsIgnoreCase(rr, "RR-TessIO-ISO") || StringUtils.equalsIgnoreCase(rr, "RR-TBZCloud")
										|| StringUtils.equalsIgnoreCase(rr, "RR-NuData") || StringUtils.equalsIgnoreCase(rr, "RR-Pronto") || StringUtils.equalsIgnoreCase(rr, "RR-VectorDB") || StringUtils.equalsIgnoreCase(rr, "RR-NuSQL")
									|| StringUtils.equalsIgnoreCase(rr, "RR-Media") || StringUtils.equalsIgnoreCase(rr, "RR-SDS")
									|| StringUtils.equalsIgnoreCase(rr, "RR-AI-superpod") || StringUtils.equalsIgnoreCase(rr, "RR-CDTRW") 
									|| StringUtils.equalsIgnoreCase(rr, "RR-Media-on-Edge")
									|| StringUtils.equalsIgnoreCase(rr, "RR-AI-eBay") || StringUtils.equalsIgnoreCase(rr, "RR-SLB")) {
								tessWarmcache.add(assetid);
							} else {
								if (StringUtils.equalsIgnoreCase(owner, StateConstants.MANAGEDBY_Tess)) {
									tessWarmcache.add(assetid);
								} else {
									LOG.INFO(this, "Skipping health check on warmcache asset: " + asset + ", RR: " + rr + ", owner: " + owner);
								}
							}
						}
						Entity easset = new Entity(Entity.MAF_SERVICE, "dbrecord", assetid);
						easset.set("fqdn", fqdn);
						easset.set("rackid", rack);
						easset.set("rr", rr);
						easset.set("owner", owner);
						easset.set("ctype", computeType);
						easset.set("az", az);
						eList.put(assetid, easset);
						LOG.INFO(this, "MAF user: " + user + ", source: " + source + ", target: " + target + ", processed asset: " + assetid);
					}
					if (unsupportedRR.size() > 0) {
						if (totalLive.size() > 0) {
							unsupportedRRMsg = "Skipped assets from unsupported RRs: " + unsupportedRR.toString() + ". Their health is UNKNOWN. Please contact respective RR owners. ";
						} else {
							emsg += "All assets from the given input belong to unsupported RRs: " + unsupportedRR.toString() + ". Their health is UNKNOWN. Please contact respective RR owners.";
						}
					}
				}
			}

			EntityResult result = new EntityResult();

			if (StringUtils.isNotBlank(emsg)) {
				r.getStatus().setStatusCode(PaasStatus.OK);
				Entity pdetails = new Entity(Entity.MAF_SERVICE, mainttype + " Maintenance", emsg);
				result.setResult(pdetails);
				r.setResult(result);
				r.getStatus().setMessage(emsg);
				return r.finish(output, callback, "/dashboard/maf/result.jsp");
			} else {
				Entity mdata = new Entity(Entity.MAF_SERVICE, mainttype + " Maintenance Metadata", description);
				mdata.set("source", source);
				mdata.set("target", target);
				mdata.set("hasTess", hasTess? "true" : "false");
				mdata.set("hasFaultyLoms", hasFaultyLoms? "true" : "false");
				mdata.set("mainttype", mainttype);
				mdata.set("bios", bios);
				mdata.set("bmc", bmc);
				if (StringUtils.isNotBlank(firmwaretype)) {
					mdata.set("firmwaretype", firmwaretype);
				}

				Entity pdetails = new Entity(Entity.MAF_SERVICE, mainttype + " Maintenance", description);
				String message = null;
				StringBuilder msb = new StringBuilder();

				if (StringUtils.isBlank(message)) {
					String temp = msb.toString();
					String prefix = null;
					String suffix = null;
					if (StringUtils.isNotBlank(unsupportedRRMsg)) {
						temp = temp + ". " + unsupportedRRMsg;
					}
					suffix = "Skipped health check as this is a no reboot case.";

					if (StringUtils.isNotBlank(unsupportedRRMsg)) {
						suffix = unsupportedRRMsg + suffix;
					}
					if (multipleRr) {
						prefix = "Given input has assets that belong to multiple RR. ";
						message = prefix + suffix;
					} else {
						message = suffix;
					}
					if(noFqdnList.size() > 0) {
						message += " Skipped assets with missing fqdn: " + noFqdnList;
					}
				}

				r.getStatus().setStatusCode(PaasStatus.OK);
				result.setMetadata(mdata);
				result.setResult(pdetails);
				r.setResult(result);
				r.getStatus().setMessage(message);
				LOG.INFO(this, "MAF user: " + user + ", source: " + source + ", target: " + target + " processing completed");

				//check if it was scheduled already
				String jobid = MafDao.getExistingJobid(mainttype + " Maintenance", description);
				if (jobid != null) {
					int count = MafDao.hasEnabledHosts(jobid);
					if (count > 0) {
						message = message + " " + description + " is already scheduled.";
						r.getStatus().setMessage(message);
						return r.finish(output, callback, "/dashboard/maf/rescheduleperipheral.jsp");
					} else {
						return r.finish(output, callback, "/dashboard/maf/schedulefirmwarenr.jsp");
					}
				} else {
					return r.finish(output, callback, "/dashboard/maf/schedulefirmwarenr.jsp");
				}
			}

		} catch (Exception e) {
			LOG.ERROR(this, e, "Exception while processing firmware no reboot target: "+ uriInfo.getPath());
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.getStatus().setMessage("Processing failed.");
			return r.finish(output, callback, rpage, e);
		}

		//return r.finish(output, callback, rpage);
	}

	/**
	 * Schedule firmware no reboot maintenance.
	 *
	 * @param source The target type provided by user
	 * @param target The target provided by user
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request
	 * @param uriInfo
	 * @param mainttype Form parameter: mainttype
	 * @param bios Form parameter: bios
	 * @param bmc Form parameter: bmc
	 * @param estimate Form parameter: estimate
	 * @param hasFaultyLoms Form parameter: hasfaultyloms
	 * @param action Form parameter: raction
	 * @param rstart Form parameter: rstart
	 * @param date Form parameter: date
	 * @param hour Form parameter: hour
	 * @param min Form parameter: min
	 * @param duration Form parameter: duration
	 * @param contact Form parameter: contact
	 * @param skippools Form parameter: skippools
	 * @param refcr Form parameter: refcr
	 * @param shutdownOption Form parameter: rshutdown
	 * @param drainOption Form parameter: rdrain
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@POST
	@Path("schedulefirmwarenrtarget")
	@Produces("application/json")
	public Response scheduleFirmwareNrTarget(
			@FormParam("mainttype") String mainttype,
			@FormParam("bios") String bios,
			@FormParam("bmc") String bmc,
			@FormParam("source") String source,
			@FormParam("target") String target,
			@FormParam("estimate") String estimate,
			@FormParam("hasfaultyloms") String hasFaultyLoms,
			@FormParam("raction") String action,
			@FormParam("rstart") String rstart,
			@FormParam("date") String date,
			@FormParam("hour") String hour,
			@FormParam("min") String min,
			@FormParam("duration") String duration,
			@FormParam("contact") String contact,
			@FormParam("skippools") String skippools,
			@FormParam("refcr") String refcr,
			@FormParam("rshutdown") String shutdownOption,
			@FormParam("rdrain") String drainOption,
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers,
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		EntityResponse r = new EntityResponse("schedule" + mainttype, "schedule" + mainttype, uriInfo, headers, request);
		try {

			String user = r.getUser();
			LOG.INFO(MAF.class, "MAF user: " + user + ", source: " + source + ", target: " + target + ", scheduling started");
			String hosts = null;
			String description = null;
			String subtype = null;
			String id = null;
			String[] chassislist = null;
			if (StringUtils.isBlank(action)) {
				action = "schedule";
			}

			if (StringUtils.equalsIgnoreCase(source, "rack")) {
				description = "Rack: " + target.trim();
				subtype = "Rack";
				id = target.trim();
				String[] racklist = target.trim().split("[\\s,]+");
				for (String rack: racklist) {
					String cmsquery = "Rack[@resourceId=\"" + rack + "\"].assets[@assetType=\"Server\"]{@resourceId}";
					String rhosts = StateServer.getInstance().getRackAssets(cmsquery);
					if (StringUtils.isBlank(hosts)) {
						hosts = rhosts;
					} else {
						hosts = hosts + ", " + rhosts;
					}
				}
			} else if (StringUtils.equalsIgnoreCase(source, "parenttag")) {
				description = "Chassis: " + target.trim();
				subtype = "Chassis";
				id = "Parent Tag " + target.trim();
				chassislist = target.trim().split("[\\s,]+");
				for (String chassis: chassislist) {
					String cmsquery = "Asset[@parentTag=\"" + chassis + "\"]{@resourceId}";
					String chosts = StateServer.getInstance().getChassisAssets(cmsquery);
					if (StringUtils.isBlank(hosts)) {
						hosts = chosts;
					} else {
						hosts = hosts + ", " + chosts;
					}
				}
			} else if (StringUtils.equalsIgnoreCase(source, "switch")) {
				description = "Switch: " + target.trim();
				subtype = "Switch";
				id = "Switch " + target.trim();
				String[] switchlist = target.trim().split("[\\s,]+");
				for (String iswitch: switchlist) {
					String cmsquery = "NetworkDevice[@switchLabel=\"" + iswitch + "\"].networkPorts.port!NetworkController.networkControllers!AssetServer.asset{@resourceId}";
					String shosts = StateServer.getInstance().getChassisAssets(cmsquery);
					if (StringUtils.isBlank(hosts)) {
						hosts = shosts;
					} else {
						hosts = hosts + ", " + shosts;
					}
				}
			} else if (StringUtils.equalsIgnoreCase(source, "asset")) {
				description = "Asset: " + target.trim();
				subtype = "Asset";
				id = target.trim();
				hosts = target.trim();
			}

			HashMap<String,Entity> eList = new HashMap<String,Entity>();
			List<String> totalLive = new ArrayList<String>();
			List<String> totalWarmcache = new ArrayList<String>();
			List<String> zoomFqdns = new ArrayList<String>();
			List<String> zoomLive = new ArrayList<String>();
			List<String> zoomWarmcache = new ArrayList<String>();
			List<String> cassiniFqdns = new ArrayList<String>();
			List<String> cassiniLive = new ArrayList<String>();
			List<String> cassiniWarmcache = new ArrayList<String>();
			List<String> hadoopFqdns = new ArrayList<String>();
			List<String> hadoopLive = new ArrayList<String>();
			List<String> hadoopWarmcache = new ArrayList<String>();
			List<String> c3Fqdns = new ArrayList<String>();
			List<String> c3Live = new ArrayList<String>();
			List<String> c3Warmcache = new ArrayList<String>();
			List<String> tessFqdns = new ArrayList<String>();
			List<String> tessLive = new ArrayList<String>();
			List<String> tessWarmcache = new ArrayList<String>();
			List<String> storageFqdns = new ArrayList<String>();
			List<String> storageLive = new ArrayList<String>();
			List<String> storageWarmcache = new ArrayList<String>();
			HashMap<String,String> fqdnEnvMap = new HashMap<String,String>();
			HashMap<String,List<String>> unsupportedRR = new HashMap<String,List<String>>();
			String unsupportedRRMsg = "";
			List<String> tessMasters = new ArrayList<String>();

			String[] hlist = hosts.split("[\\s,]+");
			String rasset = null;
			for (String assetid: hlist) {
				rasset = assetid;
				String rack = StateServer.getInstance().getRack(assetid, SOURCE.DEFAULT);
				EntityResult result = StateServer.getInstance().asset(rack, assetid, StateServer.SOURCE.DEFAULT);
				Entity asset = result.getSingle();
				String rr = asset.get(StateConstants.RESERVED_RESOURCE);
				String owner = asset.get(StateConstants.OWNER);
				EntityResult noderesult = StateServer.getInstance().nodeServerLogicalOnAsset(assetid, StateServer.SOURCE.DEFAULT);
				String fqdn = null;
				String podfqdn = null;
				String computeType = "Warmcache";
				String az = null;
				if (noderesult != null && noderesult.getTotalNum() == 1) {

					if (!(StringUtils.equalsIgnoreCase(rr, "RR-OpenStratus") || StringUtils.equalsIgnoreCase(rr, "RR-Hadoop")
							|| StringUtils.equalsIgnoreCase(rr, "RR-Cassini") || StringUtils.equalsIgnoreCase(rr, "RR-TessIO") || StringUtils.equalsIgnoreCase(rr, "RR-TessIO-ISO")
							|| StringUtils.equalsIgnoreCase(rr, "RR-NuData") || StringUtils.equalsIgnoreCase(rr, "RR-Pronto") || StringUtils.equalsIgnoreCase(rr, "RR-VectorDB") || StringUtils.equalsIgnoreCase(rr, "RR-NuSQL")
							|| StringUtils.equalsIgnoreCase(rr, "RR-Media") || StringUtils.equalsIgnoreCase(rr, "RR-SDS")
							|| StringUtils.equalsIgnoreCase(rr, "RR-Eval") || StringUtils.equalsIgnoreCase(rr, "RR-Zoom")
							|| StringUtils.equalsIgnoreCase(rr, "RR-AI-superpod") || StringUtils.equalsIgnoreCase(rr, "RR-CDTRW") 
							|| StringUtils.equalsIgnoreCase(rr, "RR-Media-on-Edge")
							|| StringUtils.equalsIgnoreCase(rr, "RR-Storage") || StringUtils.equalsIgnoreCase(rr, "RR-TBZCloud")
							|| StringUtils.equalsIgnoreCase(rr, "RR-AI-eBay") || StringUtils.equalsIgnoreCase(rr, "RR-SLB"))) {

						if (unsupportedRR.containsKey(rr)) {
							List<String> rrAssets = unsupportedRR.get(rr);
							rrAssets.add(assetid);
							unsupportedRR.put(rr, rrAssets);
						} else {
							List<String> rrAssets = new ArrayList<String>();
							rrAssets.add(assetid);
							unsupportedRR.put(rr, rrAssets);
						}
						continue;
					}

					Entity nodeServer = noderesult.getFirst();
					fqdn = nodeServer.get("fqdn");
					if (StringUtils.isBlank(fqdn)) {
						continue;
					}
					totalLive.add(assetid);
					String env = StateServer.getInstance().getEnvLabel(fqdn);
					//can show input source ptag/rack in health result from asset entity
					if ((StringUtils.equalsIgnoreCase(rr, "RR-TessIO") || StringUtils.equalsIgnoreCase(rr, "RR-TessIO-ISO") || StringUtils.equalsIgnoreCase(rr, "RR-OpenStratus")
							|| StringUtils.equalsIgnoreCase(rr, "RR-NuData") || StringUtils.equalsIgnoreCase(rr, "RR-Pronto") || StringUtils.equalsIgnoreCase(rr, "RR-VectorDB") || StringUtils.equalsIgnoreCase(rr, "RR-NuSQL")
							|| StringUtils.equalsIgnoreCase(rr, "RR-Media") || StringUtils.equalsIgnoreCase(rr, "RR-SDS")
							|| StringUtils.equalsIgnoreCase(rr, "RR-AI-eBay")
							|| StringUtils.equalsIgnoreCase(rr, "RR-AI-superpod") || StringUtils.equalsIgnoreCase(rr, "RR-CDTRW") 
							|| StringUtils.equalsIgnoreCase(rr, "RR-Media-on-Edge")
							|| StringUtils.equalsIgnoreCase(rr, "RR-Eval") || StringUtils.equalsIgnoreCase(rr, "RR-Storage")
							|| StringUtils.equalsIgnoreCase(rr, "RR-Hadoop") || StringUtils.equalsIgnoreCase(rr, "RR-Zoom")
							|| StringUtils.equalsIgnoreCase(rr, "RR-TBZCloud") || StringUtils.equalsIgnoreCase(rr, "RR-SLB"))
							&& StringUtils.startsWithIgnoreCase(env, "tess")) {
						computeType = "TessNode";
					} else {
						computeType = nodeServer.get(StateConstants.COMPUTETYPE);
						if (StringUtils.equals(computeType, "C3hypervisor")) {
							computeType = "C3Hypervisor";
							az = StateServer.getInstance().getHypervisorAZ(fqdn);
						} else {
							computeType = "Baremetal";
						}
					}

					if (StringUtils.equalsIgnoreCase(computeType, "TessNode")) {
						String dedicated = null;
						try {
							TessComputeNode tci = TessClusterInfoDBAccess.getClusterByAsset(assetid);
							dedicated = tci.getDedicated();
						} catch (Exception e) {
							LOG.ERROR(MAF.class, e, "Dedicated is null for: " + assetid);
							//fetch from metadata
							try {
								TessGetMetadataRequest req = new TessGetMetadataRequest(assetid);
								PerformResponse resp = req.perform();
								if (resp.getStatus()) {
									JSONObject res = resp.getResult();
									JSONObject metadata = res.getJSONObject("response").getJSONObject("labels");
									dedicated = metadata.getString("dedicated");
								} else {
									LOG.ERROR(this, "GetMetadata request failed for " + assetid + ", response: " + resp.getResult());
								}
							} catch (Exception ex) {
								LOG.ERROR(this, ex, "Exception occurred while fetching Tess metadata for " + assetid);
							}
						}
						if (StringUtils.equalsIgnoreCase(dedicated, "hadoop") || StringUtils.equalsIgnoreCase(dedicated, "tokenization")) {
							hadoopLive.add(assetid);
							hadoopFqdns.add(fqdn);
							computeType = "Baremetal";
						} else {
							tessLive.add(assetid);
							tessFqdns.add(fqdn);
						}
					} else if (StringUtils.equalsIgnoreCase(computeType, "C3Hypervisor")) {
						c3Live.add(assetid);
						c3Fqdns.add(fqdn);
					} else if (StringUtils.equalsIgnoreCase(computeType, "Baremetal")) {
						if (StringUtils.equalsIgnoreCase(rr, "RR-Zoom")) {
							zoomLive.add(assetid);
							zoomFqdns.add(fqdn);
						} else if (StringUtils.equalsIgnoreCase(rr, "RR-Storage")) {
							storageLive.add(assetid);
							storageFqdns.add(fqdn);
						} else if (StringUtils.equalsIgnoreCase(rr, "RR-Hadoop")) {
							hadoopLive.add(assetid);
							hadoopFqdns.add(fqdn);
						} else if (StringUtils.equalsIgnoreCase(rr, "RR-Cassini")) {
							cassiniLive.add(assetid);
							cassiniFqdns.add(fqdn);
						} else if (StringUtils.equalsIgnoreCase(rr, "RR-OpenStratus") || StringUtils.equalsIgnoreCase(rr, "RR-TessIO") || StringUtils.equalsIgnoreCase(rr, "RR-TessIO-ISO")
									|| StringUtils.equalsIgnoreCase(rr, "RR-NuData") || StringUtils.equalsIgnoreCase(rr, "RR-Pronto") || StringUtils.equalsIgnoreCase(rr, "RR-VectorDB") || StringUtils.equalsIgnoreCase(rr, "RR-NuSQL")
								|| StringUtils.equalsIgnoreCase(rr, "RR-Media") || StringUtils.equalsIgnoreCase(rr, "RR-SDS") || StringUtils.equalsIgnoreCase(rr, "RR-AI-eBay")
								|| StringUtils.equalsIgnoreCase(rr, "RR-AI-superpod") || StringUtils.equalsIgnoreCase(rr, "RR-CDTRW") 
								|| StringUtils.equalsIgnoreCase(rr, "RR-Media-on-Edge")
								|| StringUtils.equalsIgnoreCase(rr, "RR-Eval") || StringUtils.equalsIgnoreCase(rr, "RR-TBZCloud") || StringUtils.equalsIgnoreCase(rr, "RR-SLB")) {
							c3Live.add(assetid);
							c3Fqdns.add(fqdn);
						}
					}
				} else {
					totalWarmcache.add(assetid);
					if (StringUtils.equalsIgnoreCase(rr, "RR-Zoom")) {
						zoomWarmcache.add(assetid);
					} else if (StringUtils.equalsIgnoreCase(rr, "RR-Storage")) {
						storageWarmcache.add(assetid);
					} else if (StringUtils.equalsIgnoreCase(rr, "RR-Hadoop")) {
						hadoopWarmcache.add(assetid);
					} else if (StringUtils.equalsIgnoreCase(rr, "RR-Cassini")) {
						cassiniWarmcache.add(assetid);
					} else if (StringUtils.equalsIgnoreCase(rr, "RR-OpenStratus") && !StringUtils.equalsIgnoreCase(owner, StateConstants.MANAGEDBY_Tess)) {
						c3Warmcache.add(assetid);
					} else if (StringUtils.equalsIgnoreCase(rr, "RR-TessIO") || StringUtils.equalsIgnoreCase(rr, "RR-TessIO-ISO") || StringUtils.equalsIgnoreCase(rr, "RR-TBZCloud")
								|| StringUtils.equalsIgnoreCase(rr, "RR-NuData") || StringUtils.equalsIgnoreCase(rr, "RR-Pronto") || StringUtils.equalsIgnoreCase(rr, "RR-VectorDB") || StringUtils.equalsIgnoreCase(rr, "RR-NuSQL")
							|| StringUtils.equalsIgnoreCase(rr, "RR-Media") || StringUtils.equalsIgnoreCase(rr, "RR-SDS")
							|| StringUtils.equalsIgnoreCase(rr, "RR-AI-superpod") || StringUtils.equalsIgnoreCase(rr, "RR-CDTRW") 
							|| StringUtils.equalsIgnoreCase(rr, "RR-Media-on-Edge")
							|| StringUtils.equalsIgnoreCase(rr, "RR-AI-eBay") || StringUtils.equalsIgnoreCase(rr, "RR-SLB")) {
						tessWarmcache.add(assetid);
					} else {
						if (StringUtils.equalsIgnoreCase(owner, StateConstants.MANAGEDBY_Tess)) {
							tessWarmcache.add(assetid);
						} else {
							LOG.INFO(this, "Skipping health check on warmcache asset: " + asset + ", RR: " + rr + ", owner: " + owner);
						}
					}
				}
				Entity easset = new Entity(Entity.MAF_SERVICE, "dbrecord", assetid);
				easset.set("fqdn", fqdn);
				easset.set("rr", rr);
				easset.set("owner", owner);
				easset.set("ctype", computeType);
				easset.set("az", az);
				eList.put(assetid, easset);
			}
			if (unsupportedRR.size() > 0) {
				unsupportedRRMsg = "Skipped assets from unsupported RRs: " + unsupportedRR.toString() + ". ";
			}

			long startMsec = 0;
			String eStart = null;
			String eEnd = null;
			SimpleDateFormat formatter = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
			String start = null;

			if (StringUtils.equals(rstart, "now")) {
				Calendar c = Calendar.getInstance();
				c.set(Calendar.SECOND, 0);
				c.set(Calendar.MILLISECOND, 0);
				int mod = c.get(Calendar.MINUTE) % 10;
				c.add(Calendar.MINUTE, 10-mod); //if (tessLive.size() > 0 || 10-mod < 3/4m) { change to (20-mod)}
				startMsec = c.getTimeInMillis();
				String cstart = new java.sql.Timestamp(startMsec).toString();
				start = cstart.substring(0, cstart.lastIndexOf("."));
			} else {
				if(StringUtils.isNotBlank(date) && StringUtils.isNotBlank(hour) && StringUtils.isNotBlank(min)) {
					start = date + " " + hour + ":" + min + ":00";
					startMsec = formatter.parse(start).getTime();
				}
			}

			//long durationMsec = Integer.parseInt(duration) * 60 * 1000;
			//long endMsec = startMsec + durationMsec;
			//eStart = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date(startMsec));
			//eEnd = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date(endMsec));

			if (StringUtils.equalsIgnoreCase(action, "schedule")) {
				boolean schedule = true;
				String msg = "";

				// Get commands
				String command = "";
				if (StringUtils.equalsIgnoreCase(mainttype, "Firmware")) {
					String biosUrl = null;
					String bmcUrl = null;
					if (StringUtils.equalsIgnoreCase(bios, "true")) {
						Entity skuEntity = StateServer.getInstance().skuConfigDetailOnAsset(rasset, "BIOS");
						if (skuEntity != null) {
							JSONObject config = JSONObject.fromObject(skuEntity.get("configurationDetails").toString());
							biosUrl = config.getJSONObject("firmwareVersion").getString("upgrade_script");
							command = biosUrl;
						}
					}
					if (StringUtils.equalsIgnoreCase(bmc, "true")) {
						Entity skuEntity = StateServer.getInstance().skuConfigDetailOnAsset(rasset, "BMC");
						if (skuEntity != null) {
							JSONObject config = JSONObject.fromObject(skuEntity.get("configurationDetails").toString());
							bmcUrl = config.getJSONObject("firmwareVersion").getString("upgrade_script");
							if (StringUtils.isBlank(command)) {
								command = bmcUrl;
							} else {
								command = command + "," + bmcUrl;
							}
						}
					}
				}

				String profileid = null;
				String jobid = null;
				String decomType = null;
				String soption = null;
				String drainType = null;
				String mname = null;

				//Check Tess maintenance schedule to not overlap
				if (tessLive.size() > 0) {
					List<PayloadRecord> assetsInMaint = new ArrayList<PayloadRecord>();
					try {
						String assets = "";
						for (String assetid : tessLive) {
							assets += ("'"+assetid+"',");
						}
						if(assets.length()>0) {
							assets=assets.substring(0,assets.length()-1);
						}
						String sql = "select assetid from reparo_maf_nodes n where status in ('inprogress','paused','scheduled','validated') and assetid in ("+assets+");";
						assetsInMaint = DBAccess.query(PayloadRecord.class,sql);
						LOG.INFO(MAF.class, "MAF user: " + user + ", source: " + source + ", target: " + target + ", get AssetsInMaintenance success>>>"+sql);
					}catch(Exception e) {
						LOG.ERROR(MAF.class, e, "MAF user: " + user + ", source: " + source + ", target: " + target + ", get AssetsInMaintenance failed");
					}

					List<String> skip = new ArrayList<String>();
					for(PayloadRecord asset: assetsInMaint) {
						skip.add(asset.getAssetid());
					}

					if (skip.size() > 0) {
						schedule = false;
						msg = "Tess assets: " + skip.toString() + " are already scheduled for maintenance. Please schedule later.";
					}
				}
				if (schedule) {
					if (StringUtils.equalsIgnoreCase(drainOption, "drain")) {
						drainType = "drain";
					}
					mname = "Firmware Maintenance";
					soption = shutdownOption;
					profileid = MafDao.createProfile(null, command, mname, "hostlist", null, hosts, null, user);
					jobid = MafDao.createJob(profileid, mname, description, user, skippools, soption, decomType, refcr, drainType, "skip");

				}
				if (schedule) {
					int addedLiveCount = 0;
					int addedWarmcacheCount = 0;
					if (totalLive.size() > 0) {
						String maintid = "11";
						MafDao.createSchedule(jobid, new java.sql.Timestamp(startMsec), Integer.parseInt(duration), "scheduled");
						String scheduleId = MafDao.getMaxScheduleId();
						for (String host : totalLive) {
							if (!MafDao.isHostInprogress(host)) {
								Entity ehost = eList.get(host);
								String tessjira = null;
								MafDao.addAsset(scheduleId, host, ehost.get("fqdn"), ehost.get("az"), ehost.get("ctype"), ehost.get("rr"), null, null, maintid, tessjira);
								addedLiveCount++;
							}
						}
					}
					//skip scheduling warmcache
					/*if (totalWarmcache.size() > 0 && !StringUtils.equalsIgnoreCase(soption, "skipshutdownall")) { //dont have to schedule warmcache assets if "no shutdown"

					}*/

					//skip email notifications as we dont shutdown pods during maintenance
					/*if (addedLiveCount > 0) {
						//-----notify schedule to all live hosts owners (one email per user)
					}*/

					if (addedLiveCount > 0 || addedWarmcacheCount > 0) {
						//notify jobid to user who created the schedule
						StringBuilder desc = new StringBuilder();
						desc.append("This email is to confirm that you successfully scheduled " + mname + ". ");
						if (StringUtils.isNotBlank(jobid)) {
							msg = msg + unsupportedRRMsg + "Scheduled successfully.";
							desc.append("Maintenance jobid is: " + jobid + ". ");
							notifyJobidToUser(mname + " Job Scheduled", desc.toString(), user);
						}
					} else { //if (addedLiveCount == 0 && addedWarmcacheCount == 0) {
						if (StringUtils.isNotBlank(jobid) && StringUtils.isNotBlank(profileid)) {
							// delete profileid and jobid
							MafDao.deleteJob(jobid);
							MafDao.deleteProfile(profileid);
							jobid = null;
						}
						msg = "Hosts found in scheduled/inprogress state, skipped scheduling.";
					}

				} else {
					if (StringUtils.isNotBlank(jobid) && StringUtils.isNotBlank(profileid)) {
						// delete profileid and jobid
						MafDao.deleteJob(jobid);
						MafDao.deleteProfile(profileid);
						jobid = null;
					}
				}

				EntityResult result = new EntityResult();
				r.getStatus().setStatusCode(PaasStatus.OK);
				Entity pdetails = new Entity(Entity.MAF_SERVICE, mainttype + " Maintenance", description);
				pdetails.set("jobid", jobid);
				result.setResult(pdetails);
				r.setResult(result);
				r.getStatus().setMessage(msg);

			}
			LOG.INFO(MAF.class, "MAF user: " + user + ", source: " + source + ", target: " + target + ", scheduling completed");

		} catch (Exception e) {
			LOG.ERROR(this, e, "Exception while scheduling " + mainttype + " no reboot maintenance: "+ uriInfo.getPath());
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.getStatus().setMessage("Failed to schedule.");
			return r.finish(output, callback, "/dashboard/maf/result.jsp", e);
		}

		return r.finish(output, callback, "/dashboard/maf/result.jsp");
	}

	/**
	 * Validate peripheral maintenance target.
	 *
	 * @param source The target type provided by user
	 * @param target The target provided by user
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request
	 * @param uriInfo
	 * @param mainttype Form parameter: mainttype
	 * @param valtype Form parameter: rvtype
	 * @param fwtarget Form parameter: fwtarget
	 * @param biosNcAssets Form parameter: biosNcAssets
	 * @param bmcNcAssets Form parameter: bmcNcAssets
	 * @param allNcAssets Form parameter: allNcAssets
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@POST
	@Path("validateperipheraltarget")
	@Produces("application/json")
	public Response validatePeripheralTarget(
			@FormParam("source") String source,
			@FormParam("target") String target,
			@FormParam("mainttype") String mainttype,
			@FormParam("rvtype") String valtype,
			@FormParam("fwtarget") String fwtarget,
			@FormParam("biosNcAssets") String biosNcAssets,
			@FormParam("bmcNcAssets") String bmcNcAssets,
			@FormParam("allNcAssets") String allNcAssets,
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers,
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		EntityResponse r = new EntityResponse("validateTarget", "validateTarget", uriInfo, headers, request);

		//set redirect jsp page based on mainttype
		String rpage = null;
		boolean checkLom = true;
		if (StringUtils.equalsIgnoreCase(mainttype, "Peripheral")) {
			if (StringUtils.equalsIgnoreCase(valtype, "lomonly")) {
				checkLom = true;
				rpage = "/dashboard/maf/result.jsp";
			} else {
				if (StringUtils.equalsIgnoreCase(valtype, "schedulenoshutdown")) {
					checkLom = false;
				} else if (StringUtils.equalsIgnoreCase(valtype, "scheduleshutdown")) {
					checkLom = true;
				}
				rpage = "/dashboard/maf/validateperipheraltarget.jsp";
			}
		} else if (StringUtils.equalsIgnoreCase(mainttype, "Firmware")) {
			rpage = "/dashboard/maf/result.jsp";
		} else if (StringUtils.equalsIgnoreCase(mainttype, "Hardware")) {
			rpage = "/dashboard/maf/validatehardwaretarget.jsp";
		}

		try {

			String user = r.getUser();
			LOG.INFO(this, "MAF user: " + user + ", source: " + source + ", target: " + target + " validation started");
			String bios = "false";
			String bmc = "false";
			if (StringUtils.equalsIgnoreCase(fwtarget, "allnc")) {
				bios = "true";
				bmc = "true";
				target = allNcAssets;
			} else if (StringUtils.equalsIgnoreCase(fwtarget, "biosnc")) {
				bios = "true";
				target = biosNcAssets;
			} else if (StringUtils.equalsIgnoreCase(fwtarget, "bmcnc")) {
				bmc = "true";
				target = bmcNcAssets;
			}
			String firmwaretype = "";
			if (StringUtils.equalsIgnoreCase(bios, "true")) {
				firmwaretype = "BIOS";
			}
			if (StringUtils.equalsIgnoreCase(bmc, "true")) {
				if (StringUtils.isNotBlank(firmwaretype)) {
					firmwaretype = firmwaretype + " & BMC";
				} else {
					firmwaretype = "BMC";
				}
			}
			String hosts = null;
			String description = null;
			String[] chassislist = null;
			if (StringUtils.equalsIgnoreCase(source, "rack")) {
				description = "Rack: " + target.trim();
				String[] racklist = target.trim().split("[\\s,]+");
				for (String rack: racklist) {
					String cmsquery = "Rack[@resourceId=\"" + rack + "\"].assets[@assetType=\"Server\"]{@resourceId}";
					String rhosts = StateServer.getInstance().getRackAssets(cmsquery);
					if (StringUtils.isBlank(hosts)) {
						hosts = rhosts;
					} else {
						hosts = hosts + ", " + rhosts;
					}
				}
			} else if (StringUtils.equalsIgnoreCase(source, "parenttag")) {
				description = "Chassis: " + target.trim();
				chassislist = target.trim().split("[\\s,]+");
				for (String chassis: chassislist) {
					String cmsquery = "Asset[@parentTag=\"" + chassis + "\"]{@resourceId}";
					String chosts = StateServer.getInstance().getChassisAssets(cmsquery);
					if (StringUtils.isBlank(hosts)) {
						hosts = chosts;
					} else {
						hosts = hosts + ", " + chosts;
					}
				}
			} else if (StringUtils.equalsIgnoreCase(source, "switch")) {
				description = "Switch: " + target.trim();
				String[] switchlist = target.trim().split("[\\s,]+");
				for (String iswitch: switchlist) {
					String cmsquery = "NetworkDevice[@switchLabel=\"" + iswitch + "\"].networkPorts.port!NetworkController.networkControllers!AssetServer.asset{@resourceId}";
					String shosts = StateServer.getInstance().getChassisAssets(cmsquery);
					if (StringUtils.isBlank(hosts)) {
						hosts = shosts;
					} else {
						hosts = hosts + ", " + shosts;
					}
				}
			} else if (StringUtils.equalsIgnoreCase(source, "asset")) {
				description = "Asset: " + target.trim();
				hosts = target.trim();
			}
			PeripheralTargetValidationResult validationResult = validatePeripheralTargetCore(user, source, target,
					mainttype, valtype, bios, bmc, firmwaretype, description, hosts, chassislist, checkLom);

			EntityResult result = new EntityResult();
			if (StringUtils.isNotBlank(validationResult.emsg)) {
				r.getStatus().setStatusCode(PaasStatus.OK);
				Entity pdetails = new Entity(Entity.MAF_SERVICE, mainttype + " Maintenance", validationResult.emsg);
				result.setResult(pdetails);
				r.setResult(result);
				r.getStatus().setMessage(validationResult.emsg);
			} else {
				Entity mdata = validationResult.metadata;
				Entity pdetails = validationResult.details;
				String message = validationResult.message;

				r.getStatus().setStatusCode(PaasStatus.OK);
				result.setMetadata(mdata);
				result.setResult(pdetails);
				r.setResult(result);
				r.getStatus().setMessage(message);
				LOG.INFO(this, "MAF user: " + user + ", source: " + source + ", target: " + target + " validation completed");
				if (StringUtils.containsIgnoreCase(message, "SUCCEEDED")) {
					String jobid = MafDao.getExistingJobid(mainttype + " Maintenance", description);
					if (jobid != null) {
						int count = MafDao.hasEnabledHosts(jobid);
						if (count > 0) {
							message = message + " " + description + " is already scheduled.";
							r.getStatus().setMessage(message);
							return r.finish(output, callback, "/dashboard/maf/rescheduleperipheral.jsp");
						} else {
							return r.finish(output, callback, "/dashboard/maf/healthyperipheral.jsp");
						}
					} else {
						return r.finish(output, callback, "/dashboard/maf/healthyperipheral.jsp");
					}
				} else if (StringUtils.containsIgnoreCase(message, "FAILED") || StringUtils.containsIgnoreCase(message, "UNKNOWN")) {
					String jobid = MafDao.getExistingJobid(mainttype + " Maintenance", description);
					if (jobid != null) {
						int count = MafDao.hasEnabledHosts(jobid);
						if (count > 0) {
							message = message + " " + description + " is already scheduled.";
							r.getStatus().setMessage(message);
							return r.finish(output, callback, "/dashboard/maf/rescheduleperipheral.jsp");
						} else {
							return r.finish(output, callback, "/dashboard/maf/unhealthyperipheral.jsp");
						}
					} else {
						return r.finish(output, callback, "/dashboard/maf/unhealthyperipheral.jsp");
					}
				}
			}

		} catch (Exception e) {
			LOG.ERROR(this, e, "Exception while validating target: "+ uriInfo.getPath());
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.getStatus().setMessage("Validation failed.");
			return r.finish(output, callback, rpage, e);
		}

		return r.finish(output, callback, rpage);
	}
	private static final class PeripheralTargetValidationResult {
		private String emsg;
		private String message;
		private Entity metadata;
		private Entity details;
	}

	private PeripheralTargetValidationResult validatePeripheralTargetCore(String user, String source, String target,
			String mainttype, String valtype, String bios, String bmc, String firmwaretype, String description,
			String hosts, String[] chassislist, boolean checkLom) throws Exception {

		HashMap<String,Entity> eList = new HashMap<String,Entity>();
		Map<String, Entity> eListSync = Collections.synchronizedMap(eList);
		boolean hasTess = false;
		boolean hasDintNode = false;
		boolean hasHadoopMaster = false;
		boolean hasOvnGateways = false;
		boolean hasFaultyLoms = false;
		//String testRr = null;
		String sourceRr = null;
		boolean multipleRr = false;
		List<String> totalLive = Collections.synchronizedList(new ArrayList<String>());
		List<String> totalWarmcache = Collections.synchronizedList(new ArrayList<String>());
		List<String> zoomFqdns = Collections.synchronizedList(new ArrayList<String>());
		List<String> zoomLive = Collections.synchronizedList(new ArrayList<String>());
		List<String> zoomWarmcache = Collections.synchronizedList(new ArrayList<String>());
		List<String> cassiniFqdns = Collections.synchronizedList(new ArrayList<String>());
		List<String> cassiniLive = Collections.synchronizedList(new ArrayList<String>());
		List<String> cassiniWarmcache = Collections.synchronizedList(new ArrayList<String>());
		List<String> hadoopFqdns = Collections.synchronizedList(new ArrayList<String>());
		List<String> hadoopLive = Collections.synchronizedList(new ArrayList<String>());
		List<String> hadoopWarmcache = Collections.synchronizedList(new ArrayList<String>());
		List<String> c3Fqdns = Collections.synchronizedList(new ArrayList<String>());
		List<String> c3Live = Collections.synchronizedList(new ArrayList<String>());
		List<String> c3Warmcache = Collections.synchronizedList(new ArrayList<String>());
		List<String> tessFqdns = Collections.synchronizedList(new ArrayList<String>());
		List<String> tessLive = Collections.synchronizedList(new ArrayList<String>());
		List<String> tessWarmcache = Collections.synchronizedList(new ArrayList<String>());
		List<String> storageFqdns = Collections.synchronizedList(new ArrayList<String>());
		List<String> storageLive = Collections.synchronizedList(new ArrayList<String>());
		List<String> storageWarmcache = Collections.synchronizedList(new ArrayList<String>());
		HashMap<String,String> fqdnEnvMap = new HashMap<String,String>();
		Map<String, String> fqdnEnvMapSync = Collections.synchronizedMap(fqdnEnvMap);
		HashMap<String,List<String>> unsupportedRR = new HashMap<String,List<String>>();
		String unsupportedRRMsg = null;
		List<String> faultyLoms = Collections.synchronizedList(new ArrayList<String>());
		String faultyLomMsg = null;
		final HashMap<String,PerformResponse> assetMetadataMap = new HashMap<String,PerformResponse>();
		final HashMap<String,PerformResponse> assetPodsMap = new HashMap<String,PerformResponse>();
		final ConcurrentHashMap<String, Object> assetMetadataLockMap = new ConcurrentHashMap<String, Object>();
		final ConcurrentHashMap<String, Object> assetPodsLockMap = new ConcurrentHashMap<String, Object>();

		String emsg = "";
		List<String> noFqdnList = Collections.synchronizedList(new ArrayList<String>());
		try {
			if (hosts.equals("null") || StringUtils.isBlank(hosts)) {
				emsg = "No assets found in CMS for the given input.";
			}
		} catch (Exception ex) {
			LOG.ERROR(this, ex, "No assets found in CMS for the given input.");
			emsg = "No assets found in CMS for the given input.";
		}

		if (StringUtils.isNotBlank(hosts)) {
			LOG.INFO(this, "validatePeripheralTargetCore: MAF user: " + user + ", source: " + source + ", target: " + target + ", fetched assets");
			String[] hlist = hosts.split("[\\s,]+");
			LOG.INFO(this, "validatePeripheralTargetCore: MAF user: " + user + ", source: " + source + ", target: " + target + ", fetched asset count: " + hlist.length);
			LOG.INFO(this, "validatePeripheralTargetCore: MAF user: " + user + ", source: " + source + ", target: " + target + ", fetched asset ids: " + Arrays.toString(hlist));

			if (StringUtils.equalsIgnoreCase(mainttype, "Firmware")) {
				if (StringUtils.equalsIgnoreCase(bios, "false") && StringUtils.equalsIgnoreCase(bmc, "false")) {
					emsg = "Firmware type is not selected.";
				}
				if (StringUtils.isBlank(emsg)) {
					// get sku of all assets - should be same
					String sourceSku = null;
					String rasset = null;
					for (String assetid : hlist) {
						Entity esku = StateServer.getInstance().skuOnAsset(assetid, StateServer.SOURCE.DEFAULT);
						if (esku != null) {
							rasset = assetid;
							String sku = esku.getName();
							if (StringUtils.isBlank(sourceSku)) {
								sourceSku = sku;
							} else if (!StringUtils.equalsIgnoreCase(sourceSku, sku)) {
								emsg = "Please input assets of same SKU.";
								break;
							}
						}
					}
					// check if the SKU has firmware type upgrade git link defined in CMS
					if (StringUtils.isBlank(emsg)) {
						String biosUrl = null;
						String bmcUrl = null;
						String fwmsg = "";
						if (StringUtils.equalsIgnoreCase(bios, "true")) {
							Entity skuEntity = StateServer.getInstance().skuConfigDetailOnAsset(rasset, "BIOS");
							if (skuEntity != null) {
								JSONObject config = JSONObject.fromObject(skuEntity.get("configurationDetails").toString());
								JSONObject fwversions = config.getJSONObject("firmwareVersion");
								if (fwversions.containsKey("upgrade_script")) {
									biosUrl = fwversions.getString("upgrade_script");
								}
								if (StringUtils.isBlank(biosUrl)) {
									fwmsg = "BIOS upgrade script is not defined in CMS for: " + sourceSku + ". ";
								}
							}
						}
						if (StringUtils.equalsIgnoreCase(bmc, "true")) {
							Entity skuEntity = StateServer.getInstance().skuConfigDetailOnAsset(rasset, "BMC");
							if (skuEntity != null) {
								JSONObject config = JSONObject.fromObject(skuEntity.get("configurationDetails").toString());
								JSONObject fwversions = config.getJSONObject("firmwareVersion");
								if (fwversions.containsKey("upgrade_script")) {
									bmcUrl = fwversions.getString("upgrade_script");
								}
								if (StringUtils.isBlank(bmcUrl)) {
									fwmsg = fwmsg + "BMC upgrade script is not defined in CMS for: " + sourceSku + ".";
								}
							}
						}
						if (StringUtils.isNotBlank(fwmsg)) {
							emsg = fwmsg;
						}
					}
				}
			}
			if (StringUtils.isBlank(emsg)) {
				final boolean checkLomFinal = checkLom;
				final String userFinal = user;
				final String sourceFinal = source;
				final String targetFinal = target;
				final Object rrLock = new Object();
				final Object hasTessLock = new Object();
				final Object errorLock = new Object();
				final String[] sourceRrRef = new String[] { sourceRr };
				final boolean[] multipleRrRef = new boolean[] { multipleRr };
				final boolean[] hasTessRef = new boolean[] { hasTess };
				final String[] emsgRef = new String[] { emsg };

				ExecutorService executorService = PaasContext.newFixedThreadPool(100, 3000);
				List<Future<Void>> futures = new ArrayList<Future<Void>>();
				List<String> submittedAssetIds = new ArrayList<String>();
				try {
					for (final String assetid : hlist) {
						submittedAssetIds.add(assetid);
						futures.add(executorService.submit(new Callable<Void>() {
							@Override
							public Void call() throws Exception {
								long startTime = System.currentTimeMillis();
								try {
									synchronized (errorLock) {
										if (StringUtils.isNotBlank(emsgRef[0])) {
											return null;
										}
									}

									String rack = StateServer.getInstance().getRack(assetid, SOURCE.DEFAULT);
									EntityResult result = StateServer.getInstance().asset(rack, assetid, StateServer.SOURCE.DEFAULT);
									Entity asset = result.getSingle();
									String rr = asset.get(StateConstants.RESERVED_RESOURCE);
									String owner = asset.get(StateConstants.OWNER);

									if (!(StringUtils.equalsIgnoreCase(rr, "RR-OpenStratus") || StringUtils.equalsIgnoreCase(rr, "RR-Hadoop")
											|| StringUtils.equalsIgnoreCase(rr, "RR-Cassini") || StringUtils.equalsIgnoreCase(rr, "RR-TessIO") || StringUtils.equalsIgnoreCase(rr, "RR-TessIO-ISO")
											|| StringUtils.equalsIgnoreCase(rr, "RR-NuData") || StringUtils.equalsIgnoreCase(rr, "RR-Pronto") || StringUtils.equalsIgnoreCase(rr, "RR-VectorDB") || StringUtils.equalsIgnoreCase(rr, "RR-NuSQL")
											|| StringUtils.equalsIgnoreCase(rr, "RR-Media") || StringUtils.equalsIgnoreCase(rr, "RR-SDS")
											|| StringUtils.equalsIgnoreCase(rr, "RR-AI-superpod") || StringUtils.equalsIgnoreCase(rr, "RR-CDTRW") 
											|| StringUtils.equalsIgnoreCase(rr, "RR-Media-on-Edge")
											|| StringUtils.equalsIgnoreCase(rr, "RR-Eval") || StringUtils.equalsIgnoreCase(rr, "RR-Zoom")
											|| StringUtils.equalsIgnoreCase(rr, "RR-Storage") || StringUtils.equalsIgnoreCase(rr, "RR-TBZCloud")
											|| StringUtils.equalsIgnoreCase(rr, "RR-AI-eBay") || StringUtils.equalsIgnoreCase(rr, "RR-SLB"))) {

										synchronized (unsupportedRR) {
											if (unsupportedRR.containsKey(rr)) {
												List<String> rrAssets = unsupportedRR.get(rr);
												rrAssets.add(assetid);
												unsupportedRR.put(rr, rrAssets);
											} else {
												List<String> rrAssets = new ArrayList<String>();
												rrAssets.add(assetid);
												unsupportedRR.put(rr, rrAssets);
											}
										}
										return null;
									} else {
										synchronized (rrLock) {
											if (StringUtils.isBlank(sourceRrRef[0])) {
												sourceRrRef[0] = rr;
											} else if (!StringUtils.equalsIgnoreCase(sourceRrRef[0], rr)){
												multipleRrRef[0] = true;
											}
										}
									}

									String lping = "n/a";
									if (checkLomFinal) {
										LomCheckResult lomCheckResult = checkLom(rack, assetid, asset);
										lping = lomCheckResult.status;
										if (lomCheckResult.faulty) {
											faultyLoms.add(assetid);
										}
									}

									EntityResult noderesult = StateServer.getInstance().nodeServerLogicalOnAsset(assetid, StateServer.SOURCE.DEFAULT);
									String fqdn = null;
									String podfqdn = null;
									String computeType = "Warmcache";
									String az = null;
									if (noderesult != null && noderesult.getTotalNum() == 1) {
										Entity nodeServer = noderesult.getFirst();
										fqdn = nodeServer.get("fqdn");
										if (StringUtils.isBlank(fqdn)) {
											noFqdnList.add(assetid);
											return null;
										}
										totalLive.add(assetid);
										String env = StateServer.getInstance().getEnvLabel(fqdn);
										fqdnEnvMapSync.put(fqdn, env);
										//can show input source ptag/rack in health result from asset entity
										if ((StringUtils.equalsIgnoreCase(rr, "RR-TessIO") || StringUtils.equalsIgnoreCase(rr, "RR-TessIO-ISO") || StringUtils.equalsIgnoreCase(rr, "RR-OpenStratus")
												|| StringUtils.equalsIgnoreCase(rr, "RR-NuData") || StringUtils.equalsIgnoreCase(rr, "RR-Pronto") || StringUtils.equalsIgnoreCase(rr, "RR-VectorDB") || StringUtils.equalsIgnoreCase(rr, "RR-NuSQL")
												|| StringUtils.equalsIgnoreCase(rr, "RR-Media") || StringUtils.equalsIgnoreCase(rr, "RR-SDS")
												|| StringUtils.equalsIgnoreCase(rr, "RR-AI-eBay")
												|| StringUtils.equalsIgnoreCase(rr, "RR-AI-superpod") || StringUtils.equalsIgnoreCase(rr, "RR-CDTRW") 
												|| StringUtils.equalsIgnoreCase(rr, "RR-Media-on-Edge")
												|| StringUtils.equalsIgnoreCase(rr, "RR-Eval") || StringUtils.equalsIgnoreCase(rr, "RR-Storage")
												|| StringUtils.equalsIgnoreCase(rr, "RR-Hadoop") || StringUtils.equalsIgnoreCase(rr, "RR-Zoom")
												|| StringUtils.equalsIgnoreCase(rr, "RR-TBZCloud") || StringUtils.equalsIgnoreCase(rr, "RR-SLB"))
												&& StringUtils.startsWithIgnoreCase(env, "tess")) {
											computeType = "TessNode";
										} else {
											computeType = nodeServer.get(StateConstants.COMPUTETYPE);
											if (StringUtils.equals(computeType, "C3hypervisor")) {
												computeType = "C3Hypervisor";
												az = StateServer.getInstance().getHypervisorAZ(fqdn);
											} else {
												computeType = "Baremetal";
											}
										}

										if (StringUtils.equalsIgnoreCase(computeType, "TessNode")) {
											String dedicated = null;
											try {
												TessComputeNode tci = TessClusterInfoDBAccess.getClusterByAsset(assetid);
												dedicated = tci.getDedicated();
											} catch (Exception e) {
												LOG.ERROR(MAF.class, e, "validatePeripheralTargetCore: Dedicated is null from DB for: " + assetid);
												//fetch from metadata
												try {
													PerformResponse resp = getCachedTessMetadataResponse(assetid, assetMetadataMap, assetMetadataLockMap,
															"validatePeripheralTargetCore: MAF user: " + userFinal + ", source: " + sourceFinal + ", target: " + targetFinal);

													if (resp.getStatus()) {
														JSONObject res = resp.getResult();
														JSONObject metadata = res.getJSONObject("response").getJSONObject("labels");
														dedicated = metadata.getString("dedicated");
													} else {
														LOG.ERROR(MAF.this, "validatePeripheralTargetCore: GetMetadata request failed for " + assetid + ", response: " + resp.getResult());
													}
												} catch (Exception ex) {
													LOG.ERROR(MAF.this, ex, "validatePeripheralTargetCore: Exception occurred while fetching Tess metadata for " + assetid);
												}
											}
											if (StringUtils.equalsIgnoreCase(dedicated, "hadoop") || StringUtils.equalsIgnoreCase(dedicated, "tokenization")) {
												hadoopLive.add(assetid);
												hadoopFqdns.add(fqdn);
												computeType = "Baremetal";
											} else {
												synchronized (hasTessLock) {
													hasTessRef[0] = true;
												}
												tessLive.add(assetid);
												tessFqdns.add(fqdn);
											}
										} else if (StringUtils.equalsIgnoreCase(computeType, "C3Hypervisor")) {
											c3Live.add(assetid);
											c3Fqdns.add(fqdn);
										} else if (StringUtils.equalsIgnoreCase(computeType, "Baremetal")) {
											if (StringUtils.equalsIgnoreCase(rr, "RR-Zoom")) {
												zoomLive.add(assetid);
												zoomFqdns.add(fqdn);
											} else if (StringUtils.equalsIgnoreCase(rr, "RR-Storage")) {
												storageLive.add(assetid);
												storageFqdns.add(fqdn);
											} else if (StringUtils.equalsIgnoreCase(rr, "RR-Hadoop")) {
												hadoopLive.add(assetid);
												hadoopFqdns.add(fqdn);
											} else if (StringUtils.equalsIgnoreCase(rr, "RR-Cassini")) {
												cassiniLive.add(assetid);
												cassiniFqdns.add(fqdn);
											} else if (StringUtils.equalsIgnoreCase(rr, "RR-OpenStratus") || StringUtils.equalsIgnoreCase(rr, "RR-TessIO") || StringUtils.equalsIgnoreCase(rr, "RR-TessIO-ISO")
														|| StringUtils.equalsIgnoreCase(rr, "RR-NuData") || StringUtils.equalsIgnoreCase(rr, "RR-Pronto") || StringUtils.equalsIgnoreCase(rr, "RR-VectorDB") || StringUtils.equalsIgnoreCase(rr, "RR-NuSQL")
													|| StringUtils.equalsIgnoreCase(rr, "RR-AI-superpod") || StringUtils.equalsIgnoreCase(rr, "RR-CDTRW") 
													|| StringUtils.equalsIgnoreCase(rr, "RR-Media-on-Edge")
													|| StringUtils.equalsIgnoreCase(rr, "RR-Media") || StringUtils.equalsIgnoreCase(rr, "RR-SDS") || StringUtils.equalsIgnoreCase(rr, "RR-AI-eBay")
													|| StringUtils.equalsIgnoreCase(rr, "RR-Eval") || StringUtils.equalsIgnoreCase(rr, "RR-TBZCloud") || StringUtils.equalsIgnoreCase(rr, "RR-SLB")) {
												c3Live.add(assetid);
												c3Fqdns.add(fqdn);
											} else {
												synchronized (errorLock) {
													if (StringUtils.isBlank(emsgRef[0])) {
														emsgRef[0] = rr + " of compute-type: " + computeType + "[" + assetid + "] is not currently supported in MAF.";
													}
												}
												return null;
											}
										}
									} else {
									totalWarmcache.add(assetid);
									if (StringUtils.equalsIgnoreCase(rr, "RR-Zoom")) {
										zoomWarmcache.add(assetid);
									} else if (StringUtils.equalsIgnoreCase(rr, "RR-Storage")) {
										storageWarmcache.add(assetid);
									} else if (StringUtils.equalsIgnoreCase(rr, "RR-Hadoop")) {
										hadoopWarmcache.add(assetid);
									} else if (StringUtils.equalsIgnoreCase(rr, "RR-Cassini")) {
										cassiniWarmcache.add(assetid);
									} else if (StringUtils.equalsIgnoreCase(rr, "RR-OpenStratus") && !StringUtils.equalsIgnoreCase(owner, StateConstants.MANAGEDBY_Tess)) {
										c3Warmcache.add(assetid);
									} else if (StringUtils.equalsIgnoreCase(rr, "RR-TessIO") || StringUtils.equalsIgnoreCase(rr, "RR-TessIO-ISO") || StringUtils.equalsIgnoreCase(rr, "RR-TBZCloud")
												|| StringUtils.equalsIgnoreCase(rr, "RR-NuData") || StringUtils.equalsIgnoreCase(rr, "RR-Pronto") || StringUtils.equalsIgnoreCase(rr, "RR-VectorDB") || StringUtils.equalsIgnoreCase(rr, "RR-NuSQL")
										|| StringUtils.equalsIgnoreCase(rr, "RR-Media") || StringUtils.equalsIgnoreCase(rr, "RR-SDS")
										|| StringUtils.equalsIgnoreCase(rr, "RR-AI-superpod") || StringUtils.equalsIgnoreCase(rr, "RR-CDTRW") 
										|| StringUtils.equalsIgnoreCase(rr, "RR-Media-on-Edge")
										|| StringUtils.equalsIgnoreCase(rr, "RR-AI-eBay") || StringUtils.equalsIgnoreCase(rr, "RR-SLB")) {
										tessWarmcache.add(assetid);
									} else {
										if (StringUtils.equalsIgnoreCase(owner, StateConstants.MANAGEDBY_Tess)) {
											tessWarmcache.add(assetid);
										} else {
											LOG.INFO(MAF.this, "validatePeripheralTargetCore: Skipping health check on warmcache asset: " + asset + ", RR: " + rr + ", owner: " + owner);
										}
									}
								}
								Entity easset = new Entity(Entity.MAF_SERVICE, "dbrecord", assetid);
								easset.set("fqdn", fqdn);
								easset.set("rackid", rack);
								easset.set("rr", rr);
								easset.set("owner", owner);
								easset.set("ctype", computeType);
								easset.set("az", az);
								easset.set("lom_status", lping);
								eListSync.put(assetid, easset);
								LOG.INFO(MAF.this, "validatePeripheralTargetCore: MAF user: " + userFinal + ", source: " + sourceFinal + ", target: " + targetFinal + ", processed asset: " + assetid);
							} catch (Throwable t) {
								LOG.ERROR(MAF.this, t, "validatePeripheralTargetCore: Failure processing asset for MAF validation: " + assetid);
								synchronized (errorLock) {
									if (StringUtils.isBlank(emsgRef[0])) {
										emsgRef[0] = "Error occurred while validating assets.";
									}
								}
							} finally {
								long elapsedTime = System.currentTimeMillis() - startTime;
								LOG.INFO(MAF.this, "validatePeripheralTargetCore: MAF user: " + userFinal + ", source: " + sourceFinal + ", target: " + targetFinal + ", Common validation asset completed for " + assetid + " in " + elapsedTime + " ms");
							}
							return null;
						}
					}));
				}
			} finally {
				boolean terminated = false;
				try {
					executorService.shutdown();
					terminated = executorService.awaitTermination(3, TimeUnit.MINUTES);
				} catch (Exception ignore) {
					// ignore
				}
				if (!terminated) {
					List<String> timedOutAssetIds = new ArrayList<String>();
					for (int i = 0; i < futures.size() && i < submittedAssetIds.size(); i++) {
						if (!futures.get(i).isDone()) {
							timedOutAssetIds.add(submittedAssetIds.get(i));
						}
					}
					LOG.ERROR(MAF.class, "validatePeripheralTargetCore: Validation asset executor timed out for asset ids: " + timedOutAssetIds);
					synchronized (errorLock) {
						if (StringUtils.isBlank(emsgRef[0])) {
							emsgRef[0] = timedOutAssetIds.isEmpty() ? "Validation timed out."
									: "Validation timed out for asset ids: " + timedOutAssetIds + ".";
						}
					}
				}
			}
				sourceRr = sourceRrRef[0];
				multipleRr = multipleRrRef[0];
				hasTess = hasTessRef[0];
				emsg = emsgRef[0];
				if (faultyLoms.size() > 0) {
					LOG.INFO(this, "validatePeripheralTargetCore: All assets with faulty lom including warmcache for " + source + ": " + target + " - " + faultyLoms.toString());
					List<String> provisionedUp = new ArrayList<String>();
					for (String lasset : faultyLoms) {
						if (eList.containsKey(lasset) && !totalWarmcache.contains(lasset)) {
							String fqdn = eList.get(lasset).get("fqdn");
							if (!StringUtils.isBlank(fqdn)) {
								if (NetworkUtil.ping(fqdn, 1)) {
									provisionedUp.add(lasset);
								}
							}
						}
					}
					if (provisionedUp.size() > 0) {
						String list = provisionedUp.toString();
						String floms = list.substring(1, list.length()-1).replaceAll("\\s", "");
						String url = "https://reparo.stratus.ebay.com/reparo/maf/triggercreatebreakfix?assets=" + floms;
						faultyLomMsg = "Assets with faulty LOM: " + list + ". Please open a <a href=\""+ url + "\">breakfix ticket</a> if the maintenance requires shutdown. ";
						hasFaultyLoms = true;
						if (StringUtils.equalsIgnoreCase(valtype, "lomonly")) {
							emsg = faultyLomMsg;
						}
					} else {
						if (StringUtils.equalsIgnoreCase(valtype, "lomonly")) {
							emsg = "All the assets have healthy LOMs. ";
						}
					}
				} else {
					if (StringUtils.equalsIgnoreCase(valtype, "lomonly")) {
						emsg = "All the assets have healthy LOMs. ";
					}
				}
				if (unsupportedRR.size() > 0) {
					if (totalLive.size() > 0) {
						unsupportedRRMsg = "Skipped assets from unsupported RRs: " + unsupportedRR.toString() + ". Their health is UNKNOWN. Please contact respective RR owners. ";
					} else {
						emsg += "All assets from the given input belong to unsupported RRs: " + unsupportedRR.toString() + ". Their health is UNKNOWN. Please contact respective RR owners.";
					}
				}
			}
		}

		PeripheralTargetValidationResult validationResult = new PeripheralTargetValidationResult();
		validationResult.emsg = emsg;
		if (StringUtils.isBlank(emsg)) {

			Entity mdata = new Entity(Entity.MAF_SERVICE, mainttype + " Maintenance Metadata", description);
			mdata.set("source", source);
			mdata.set("target", target);
			mdata.set("hasTess", hasTess? "true" : "false");
			mdata.set("hasFaultyLoms", hasFaultyLoms? "true" : "false");
			mdata.set("mainttype", mainttype);
			mdata.set("bios", bios);
			mdata.set("bmc", bmc);
			if (StringUtils.isNotBlank(firmwaretype)) {
				mdata.set("firmwaretype", firmwaretype);
			}

			Entity pdetails = new Entity(Entity.MAF_SERVICE, mainttype + " Maintenance", description);
			String message = null;
			StringBuilder msb = new StringBuilder();

			/*if (totalLive.size() <= 0) {
				message = "There are no provisioned servers to check health.";
			}*/
			LOG.INFO(this, "validatePeripheralTargetCore: performing parallelPeripheralHealthCheck");
			long parallelHealthCheckCallStart = System.currentTimeMillis();
			message = runParallelPeripheralHealthChecks(mdata, pdetails, msb, message, user, source, target,
					mainttype, eList, zoomLive, zoomWarmcache, zoomFqdns, storageLive, storageWarmcache,
					hadoopLive, hadoopWarmcache, hadoopFqdns, cassiniLive, cassiniWarmcache, chassislist,
					fqdnEnvMap);
			long parallelHealthCheckCallStop = System.currentTimeMillis() - parallelHealthCheckCallStart; 
			LOG.INFO(this, "validatePeripheralTargetCore: parallelPeripheralHealthCheck took: " + parallelHealthCheckCallStop  + " ms");
			if (c3Live.size() > 0 || c3Warmcache.size() > 0) {
				LOG.INFO(this, "validatePeripheralTargetCore: MAF user: " + user + ", source: " + source + ", target: " + target + ", C3 health check started");
				String c3Message = null;
				boolean unhealthy = false;
				String c3hosts = null;
				if (c3Live.size() > 0) {
					String str = c3Fqdns.toString();
					c3hosts = str.substring(1, str.length()-1);
				}
				List<String> upools = new ArrayList<String>();
				List<Entity> c3HealthResult = checkPoolHealthNew(eList, c3hosts, c3Warmcache, upools);
				for (Entity ehealth : c3HealthResult) {
					if (!StringUtils.equals(ehealth.get("unhealthy_apps"), "-")) {
						unhealthy = true;
						break;
					}
				}
				if (unhealthy) {
					c3Message = "C3 health check FAILED";
				} else {
					int maxNotice = 0;
					for (Entity ehealth : c3HealthResult) {
						int notice = Integer.parseInt(ehealth.get("advance_notice"));
						if (notice > maxNotice) {
							maxNotice = notice;
						}
					}
					c3Message = "C3 health check SUCCEEDED, requires notice atleast " + maxNotice + " days in advance";
				}
				pdetails.set("c3HealthMessage", c3Message);
				msb.append(c3Message);
				pdetails.addChildren("c3HealthResult", c3HealthResult);
				LOG.INFO(this, "validatePeripheralTargetCore: MAF user: " + user + ", source: " + source + ", target: " + target + ", C3 health check completed");

			}
			if (tessLive.size() > 0 || tessWarmcache.size() > 0) {
				LOG.INFO(this, "validatePeripheralTargetCore: MAF user: " + user + ", source: " + source + ", target: " + target + ", Tess validation started");
				String tessMessage = null;
				List<Entity> tessHealthResult = Collections.synchronizedList(new ArrayList<Entity>());
				String fd = null;
				StringBuilder sb = new StringBuilder();
				boolean newfd = false;
				boolean invalidpool = false;
				boolean hasbatch = false;
				boolean invalidrole = false;
				boolean invalidnamespace = false;
				boolean missingMetadata = false;
				boolean missingPoddata = false;
				boolean multiRack = false;
				boolean exceedMaxMasters = false;

				List<String> blacklist = MafDao.getTessBlacklist();
				HashMap<String,List<String>> clusterRacks = new HashMap<String,List<String>>();
				HashMap<String,List<String>> clusterMasters = new HashMap<String,List<String>>();
				final String userFinal = user;
				final String sourceFinal = source;
				final String targetFinal = target;

				final Object fdLock = new Object();
				final Object flagsLock = new Object();
				final String[] fdRef = new String[] { fd };
				final boolean[] newfdRef = new boolean[] { newfd };
				final boolean[] hasbatchRef = new boolean[] { hasbatch };
				final boolean[] invalidnamespaceRef = new boolean[] { invalidnamespace };
				final boolean[] missingMetadataRef = new boolean[] { missingMetadata };
				final boolean[] missingPoddataRef = new boolean[] { missingPoddata };
				final boolean[] hasDintNodeRef = new boolean[] { hasDintNode };
				final boolean[] hasHadoopMasterRef = new boolean[] { hasHadoopMaster };
				final boolean[] hasOvnGatewaysRef = new boolean[] { hasOvnGateways };

				final boolean[] executorTimedOut = new boolean[] { false };
				ExecutorService executorService = PaasContext.newFixedThreadPool(100, 3000);
				List<Future<Void>> futures = new ArrayList<Future<Void>>();
				try {
					for (final String assetid : tessLive) {
						futures.add(executorService.submit(new Callable<Void>() {
							@Override
							public Void call() throws Exception {
								long startTime = System.currentTimeMillis();
								try {
									String rackid = eList.get(assetid).get("rackid");
									String role = null;
									String comments = null;
									String efd = null;
									String pool = null;
									String cluster = null;
									String dedicated = null;
									String fqdn = eList.get(assetid).get("fqdn");
									String sping = "down";
									if (NetworkUtil.ping(fqdn, 1)) {
										sping = "up";
									}
									Entity easset = new Entity(Entity.MAF_SERVICE, "tessrecord", assetid);

									try {
										PerformResponse resp = getCachedTessMetadataResponse(assetid, assetMetadataMap, assetMetadataLockMap,
												"validatePeripheralTargetCore: MAF user: " + userFinal + ", source: " + sourceFinal + ", target: " + targetFinal);
										if (resp.getStatus()) {
											JSONObject res = resp.getResult();
											JSONObject metadata = res.getJSONObject("response").getJSONObject("labels");
											efd = metadata.getString("failure-domain.tess.io/network-device");
											pool = "-";
											if (metadata.containsKey("nodepool")) {
												pool = metadata.getString("nodepool");
											}
											if (StringUtils.equalsIgnoreCase(pool, "node-pool-adi-etl-25-p2g8") ||
													StringUtils.equalsIgnoreCase(pool, "node-pool-adi-etl-57-p2g7")) {
												synchronized (flagsLock) {
													hasDintNodeRef[0] = true;
												}
											}

										if (metadata.containsKey("k8s.tess.io/role")) {
												role = metadata.getString("k8s.tess.io/role");
											}
											fqdn = metadata.getString("node.tess.io/node_fqdn");

											//get asset's cluster and dedicated
											try {
												TessComputeNode tci = TessClusterInfoDBAccess.getClusterByAsset(assetid);
												cluster = tci.getCluster();
												dedicated = tci.getDedicated();
											} catch (Exception e) {
												LOG.ERROR(MAF.class, e, "Cluster is null from DB for: " + assetid);
												dedicated = metadata.getString("dedicated");
												String env = fqdnEnvMap.get(fqdn);
												cluster = env.substring(4, env.length());
											}

										easset.set("assetid", assetid);
										easset.set("rackid", rackid);
										easset.set("fqdn", fqdn);
										easset.set("rr", eList.get(assetid).get("rr"));
										easset.set("ping_status", sping);
										easset.set("lom_status", eList.get(assetid).get("lom_status"));
										easset.set("faultdomain", efd);
										easset.set("nodepool", pool);
										easset.set("role", role);
										easset.set("cluster", cluster);
										easset.set("dedicated", dedicated);
									} else {
										LOG.ERROR(MAF.this, "validatePeripheralTargetCore: GetMetadata request failed for " + assetid + ", response: " + resp.getResult());
										comments = "GetMetadata request failed";
										easset.set("assetid", assetid);
										easset.set("rackid", rackid);
										easset.set("fqdn", fqdn);
										easset.set("rr", eList.get(assetid).get("rr"));
										easset.set("ping_status", sping);
										easset.set("lom_status", eList.get(assetid).get("lom_status"));
										easset.set("faultdomain", efd);
										easset.set("nodepool", pool);
										easset.set("role", role);
										easset.set("cluster", cluster);
										easset.set("dedicated", dedicated);
										easset.set("comments", comments);
										tessHealthResult.add(easset);
										synchronized (flagsLock) {
												missingMetadataRef[0] = true;
											}
										return null;
									}
								} catch (Exception e) {
									LOG.ERROR(MAF.this, e, "validatePeripheralTargetCore: Exception occurred while fetching Tess metadata for " + assetid);
									comments = "Exception occurred while fetching Tess metadata: " + e.getMessage();
									easset.set("assetid", assetid);
									easset.set("rackid", rackid);
									easset.set("fqdn", fqdn);
									easset.set("rr", eList.get(assetid).get("rr"));
									easset.set("ping_status", sping);
									easset.set("lom_status", eList.get(assetid).get("lom_status"));
									easset.set("faultdomain", efd);
									easset.set("nodepool", pool);
									easset.set("role", role);
									easset.set("cluster", cluster);
									easset.set("dedicated", dedicated);
									easset.set("comments", comments);
									tessHealthResult.add(easset);
									synchronized (flagsLock) {
											missingMetadataRef[0] = true;
										}
									return null;
								}

								if (StringUtils.equalsIgnoreCase(dedicated, "hadoop-master")) {
									synchronized (flagsLock) {
										hasHadoopMasterRef[0] = true;
									}
								}

								if (StringUtils.equalsIgnoreCase(dedicated, "ovn-gateway") || StringUtils.equalsIgnoreCase(dedicated, "ovn-ic-gateway")
										 || StringUtils.equalsIgnoreCase(dedicated, "ovn-central")) {
									synchronized (flagsLock) {
										hasOvnGatewaysRef[0] = true;
									}
								}

								if (StringUtils.isNotBlank(cluster)) {
									synchronized (clusterRacks) {
										if (clusterRacks.containsKey(cluster)) {
											List<String> racks = clusterRacks.get(cluster);
											if (!racks.contains(rackid)) {
												racks.add(rackid);
												clusterRacks.put(cluster, racks);
											}
										} else {
											List<String> racks = new ArrayList<String>();
											racks.add(rackid);
											clusterRacks.put(cluster, racks);
										}
									}
								}

								/*if (StringUtils.containsIgnoreCase(pool, "node-pool-generic-") || StringUtils.containsIgnoreCase(pool, "node-pool-raptor-")
										|| StringUtils.containsIgnoreCase(pool, "node-pool-soak")) {*/
								if (StringUtils.equalsIgnoreCase(role, "master") || StringUtils.equalsIgnoreCase(role, "salt-master")) {
									if (StringUtils.isNotBlank(cluster)) {
										synchronized (clusterMasters) {
											if (clusterMasters.containsKey(cluster)) {
												List<String> masters = clusterMasters.get(cluster);
												masters.add(fqdn);
												clusterMasters.put(cluster, masters);
											} else {
												List<String> masters = new ArrayList<String>();
												masters.add(fqdn);
												clusterMasters.put(cluster, masters);
											}
										}
									}
								}
								if (!(StringUtils.equalsIgnoreCase(role, "master") || StringUtils.equalsIgnoreCase(role, "salt-master"))) {
										GetPodPerfromResponse resp1 = (GetPodPerfromResponse) getCachedTessPodResponse(assetid, assetPodsMap, assetPodsLockMap,
												"validatePeripheralTargetCore: MAF user: " + userFinal + ", source: " + sourceFinal + ", target: " + targetFinal);
										final Set<String> ignoredPodNamespaces = PaasContext.getSetProperty("maf.ignore.pod.namespaces");
										if (resp1.getStatus()) {
											JsonObject res1 = resp1.getGsonResult();
											JsonArray pods = res1.getAsJsonArray("response");
											int podCount = pods.size();
											if (podCount > 0) {
												boolean hasBatchForAsset = false;
												boolean invalidNamespaceForAsset = false;
												for (int i = 0; i < podCount; i++) {
													try {
														JsonObject pod = pods.get(i).getAsJsonObject();
														JsonObject podMetadata = pod.getAsJsonObject("metadata");
														String namespace = podMetadata.get("namespace").getAsString();

														if (ignoredPodNamespaces.contains(namespace)) {
															continue;
														}

														//------verify if namespace is blacklisted
														if (!blacklist.contains("namespace/" + namespace)) {
															JsonObject status = pod.getAsJsonObject("status");
															String phase = status.get("phase").getAsString();
															if (StringUtils.equalsIgnoreCase(phase, "Running")) {
																JsonObject spec = pod.getAsJsonObject("spec");
																JsonArray containers = spec.getAsJsonArray("containers");
																int containerCount = containers.size();
																if (containerCount > 0) {
																	for (int j = 0; j < containerCount; j++) {
																		JsonObject container = containers.get(j).getAsJsonObject();
																		String image = container.get("image").getAsString();
																		if (StringUtils.startsWith(image, "hub.tess.io/raptorbatch/")) {
																			hasBatchForAsset = true;
																			break;
																		}
																	}
																}
																if (hasBatchForAsset) {
																	comments = "Contains batch pods";
																	break;
																}
															}
														} else {
															invalidNamespaceForAsset = true;
															comments = "Contains pods from blacklisted namespace (" + namespace + ")";
															break;
														}
													} catch (Exception e) {
														LOG.ERROR(MAF.this, e, "validatePeripheralTargetCore: Exception occurred while fetching one of the pods details for " + assetid);
														continue;
													}
												}
												if (hasBatchForAsset) {
													synchronized (flagsLock) {
														hasbatchRef[0] = true;
													}
												}
												if (invalidNamespaceForAsset) {
													synchronized (flagsLock) {
														invalidnamespaceRef[0] = true;
													}
												}
											}
										} else {
											LOG.ERROR(MAF.this, "validatePeripheralTargetCore: GetPods request failed for " + assetid + ", response: " + resp1.getGsonResult());
											comments = "GetPods request failed";
											synchronized (flagsLock) {
												missingPoddataRef[0] = true;
											}
								}
							}
							easset.set("comments", comments);
							tessHealthResult.add(easset);

							synchronized (fdLock) {
							if (StringUtils.isBlank(fdRef[0])) {
								fdRef[0] = efd;
							} else {
								if (!StringUtils.equals(efd, fdRef[0])) {
									newfdRef[0] = true;
								}
							}
						}
						/*if (!(StringUtils.containsIgnoreCase(pool, "node-pool-generic-") || StringUtils.containsIgnoreCase(pool, "node-pool-raptor-")
								|| StringUtils.containsIgnoreCase(pool, "node-pool-soak"))) {
							invalidpool = true;
						}*/
					} catch (Throwable t) {
						LOG.ERROR(MAF.this, t, "validatePeripheralTargetCore: Failure processing Tess validation asset: " + assetid);
						synchronized (flagsLock) {
							missingMetadataRef[0] = true;
						}
					} finally {
						long elapsedTime = System.currentTimeMillis() - startTime;
						LOG.INFO(MAF.this, "validatePeripheralTargetCore: MAF user: " + userFinal + ", source: " + sourceFinal + ", target: " + targetFinal + ", Tess validation asset completed for " + assetid + " in " + elapsedTime + " ms");
					}
					return null;
				}
			}));
		}
	} finally {
		boolean terminated = false;
		try {
			executorService.shutdown();
			terminated = executorService.awaitTermination(3, TimeUnit.MINUTES);
		} catch (Exception ignore) {
			// ignore
		}
		if (!terminated) {
			executorTimedOut[0] = true;
			try {
				executorService.shutdownNow();
			} catch (Exception ignore) {
				// ignore
			}
		}
	}

	fd = fdRef[0];
	newfd = newfdRef[0];
	hasbatch = hasbatchRef[0];
	invalidnamespace = invalidnamespaceRef[0];
	missingMetadata = missingMetadataRef[0];
	missingPoddata = missingPoddataRef[0];
	hasDintNode = hasDintNodeRef[0];
	hasHadoopMaster = hasHadoopMasterRef[0];
	hasOvnGateways = hasOvnGatewaysRef[0];

	if (executorTimedOut[0]) {
		LOG.ERROR(MAF.class, "validatePeripheralTargetCore: Tess validation asset executor timed out");
		sb.append("Tess validation timed out. ");
		missingMetadata = true;
		missingPoddata = true;
	}
				if (tessWarmcache.size() > 0) {
					for (String assetid : tessWarmcache) {
						Entity easset = new Entity(Entity.MAF_SERVICE, "dbrecord", assetid);
						easset.set("assetid", assetid);
						easset.set("rackid", eList.get(assetid).get("rackid"));
						easset.set("fqdn", "warmcache");
						easset.set("rr", eList.get(assetid).get("rr"));
						easset.set("ping_status", null);
						easset.set("lom_status", eList.get(assetid).get("lom_status"));
						easset.set("faultdomain", null);
						easset.set("nodepool", null);
						easset.set("role", null);
						easset.set("cluster", null);
						easset.set("dedicated", null);
						easset.set("comments", null);
						tessHealthResult.add(easset);
					}
				}

				String multiRackError = "";
				for (Map.Entry<String, List<String>> entry : clusterRacks.entrySet()) {
					String cluster = entry.getKey();
					List<String> racks = entry.getValue();
					if (racks.size()>1) {
						multiRack = true;
						multiRackError += "The input has assets from multiple racks " + racks.toString() + " and same cluster " + cluster + ". ";
					}
				}

				String maxMasterError = "";
				for (Map.Entry<String, List<String>> entry : clusterMasters.entrySet()) {
					String cluster = entry.getKey();
					List<String> masters = entry.getValue();
					int count = masters.size();
					if (count > 2) {
						exceedMaxMasters = true;
						maxMasterError += "The input has more than 2 Tess master nodes " + masters.toString() + " from cluster: " + cluster + ". ";
					}
				}

				if (missingMetadata) {
					sb.append("One or more assets are missing metadata. ");
				}
				if (missingPoddata) {
					sb.append("One or more assets are missing pod information. ");
				}
				if (newfd) {
					sb.append("One or more assets do not belong to same fault domain. ");
				}
				/*if (invalidpool) {
					sb.append("One or more assets do not belong to Generic/Raptor/Soak node pool. ");
				}*/
				if (invalidrole) {
					sb.append("One or more assets belong to blacklisted roles. ");
				}
				if (hasbatch) {
					sb.append("One or more assets contain batch pods. ");
				}
				if (invalidnamespace) {
					sb.append("One or more assets contain pods from blacklisted namespaces. ");
				}
				if (multiRack) {
					sb.append(multiRackError);
				}
				if (exceedMaxMasters) {
					message = maxMasterError + "Only 2 masters per cluster are allowed. Please contact DL-eBay-tess-fleet.";
					sb.append(maxMasterError + "Only 2 masters per cluster are allowed. ");
				}
				if (hasDintNode) {
					sb.append("<font color=\"red\">WARNING!</font> The input has DINT nodes. Assets cannot be scheduled until an approval is received from DL-eBay-DINT. ");
				}
				if (hasHadoopMaster) {
					sb.append("<font color=\"red\">WARNING!</font> The input has Hadoop master nodes. Assets cannot be scheduled until an approval is received from DL-eBay-Hadoop-Services. ");
				}
				if (hasOvnGateways) {
					sb.append("<font color=\"red\">WARNING!</font> The input has OVN gateways. Assets cannot be scheduled until an approval is received from DL-eBay-tessnet. ");
				}

				if (missingMetadata || missingPoddata || newfd || invalidrole || hasbatch || invalidnamespace ||
						multiRack || exceedMaxMasters || hasDintNode || hasHadoopMaster || hasOvnGateways) {
					sb.append("Tess health check FAILED. NOTE: Tess hosts should be scheduled atleast 24h in advance.");
				} else {
					if (PaasContext.getBooleanProperty("maf.tess.health.checks.enable", false)) {
						//done with filtering checks, check if there are any Tess-health violations
						HashMap<String,List<String>> unhealthyPools = new HashMap<String,List<String>>();
						int ufesPodCount = 0;
						LOG.INFO(this, "validatePeripheralTargetCore: MAF user: " + user + ", source: " + source + ", target: " + target + ", Tess health check started");
						boolean hasViolation = tessHealthCheck(tessLive, sb, unhealthyPools, ufesPodCount, " user: " + user + ", source: " + source + ", target: " + target,
								assetMetadataMap, assetPodsMap, assetMetadataLockMap, assetPodsLockMap);
						LOG.INFO(this, "validatePeripheralTargetCore: MAF user: " + user + ", source: " + source + ", target: " + target + ", Tess health check completed");
						if (ufesPodCount > 0) {
							sb.append("Given input has " + ufesPodCount + " UFES pods. ");
						}
						if (hasViolation) {
							sb.append("Tess health check FAILED. NOTE: Tess hosts should be scheduled atleast 24h in advance.");
						} else {
							sb.append("Tess health check SUCCEEDED. NOTE: Tess hosts should be scheduled atleast 24h in advance.");
						}
					} else {
						sb.append("Tess health check SUCCEEDED. NOTE: Tess hosts should be scheduled atleast 24h in advance.");
					}
				}
				tessMessage = sb.toString();
				pdetails.set("tessHealthMessage", tessMessage);
				msb.append(tessMessage);
				pdetails.addChildren("tessHealthResult", tessHealthResult);
				LOG.INFO(this, "validatePeripheralTargetCore: MAF user: " + user + ", source: " + source + ", target: " + target + ", Tess validation completed");

			}

			if (StringUtils.isBlank(message)) {
				String temp = msb.toString();
				String prefix = null;
				String suffix = null;
				if (StringUtils.isNotBlank(unsupportedRRMsg)) {
					temp = temp + ". " + unsupportedRRMsg;
				}
				if (StringUtils.containsIgnoreCase(temp, "FAILED")) {
					suffix = "Overall health check FAILED.";
				} else if (StringUtils.containsIgnoreCase(temp, "UNKNOWN")) {
					suffix = "Overall health is UNKNOWN.";
				} else {
					suffix = "Overall health check SUCCEEDED.";
				}
				if (StringUtils.isNotBlank(faultyLomMsg)) {
					suffix = faultyLomMsg + suffix;
				}
				if (StringUtils.isNotBlank(unsupportedRRMsg)) {
					suffix = unsupportedRRMsg + suffix;
				}
				if (multipleRr) {
					prefix = "Given input has assets that belong to multiple RR. ";
					message = prefix + suffix;
				} else {
					message = suffix;
				}
				if(noFqdnList.size() > 0) {
					message += " Skipped assets with missing fqdn: " + noFqdnList;
				}
			}

			mdata.set("hasDint", hasDintNode? "true" : "false");
			mdata.set("hasHadoopMaster", hasHadoopMaster? "true" : "false");
			validationResult.metadata = mdata;
			validationResult.details = pdetails;
			validationResult.message = message;
		}

		return validationResult;
	}

	
	/**
	 * Process maintenance input to view all targeted pods.
	 *
	 * @param source The target type provided by user
	 * @param target The target provided by user
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request
	 * @param uriInfo
	 * @param mainttype Form parameter: mainttype
	 * @param valtype Form parameter: rvtype
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@POST
	@Path("processtarget")
	@Produces("application/json")
	public Response processTarget(
			@FormParam("source") String source,
			@FormParam("target") String target,
			@FormParam("mainttype") String mainttype,
			@FormParam("rvtype") String valtype,
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers, 
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		EntityResponse r = new EntityResponse("processTarget", "processTarget", uriInfo, headers, request);
		
		//set redirect jsp page based on mainttype
		String rpage = null;
		boolean checkLom = true;
		if (StringUtils.equalsIgnoreCase(valtype, "schedulenoshutdown")) {
			checkLom = false;
		}
		rpage = "/dashboard/maf/viewpods.jsp";
		
		try {

			String user = r.getUser();
			LOG.INFO(this, "MAF user: " + user + ", source: " + source + ", target: " + target + " processing started");
			String hosts = null;
			String description = null;
			String[] chassislist = null;
			if (StringUtils.equalsIgnoreCase(source, "rack")) {
				description = "Rack: " + target.trim();
				String[] racklist = target.trim().split("[\\s,]+");
				for (String rack: racklist) {
					String cmsquery = "Rack[@resourceId=\"" + rack + "\"].assets[@assetType=\"Server\"]{@resourceId}";
					String rhosts = StateServer.getInstance().getRackAssets(cmsquery);
					if (StringUtils.isBlank(hosts)) {
						hosts = rhosts;
					} else {
						hosts = hosts + ", " + rhosts;
					}
				}
			} else if (StringUtils.equalsIgnoreCase(source, "parenttag")) {
				description = "Chassis: " + target.trim();
				chassislist = target.trim().split("[\\s,]+");
				for (String chassis: chassislist) {
					String cmsquery = "Asset[@parentTag=\"" + chassis + "\"]{@resourceId}";
					String chosts = StateServer.getInstance().getChassisAssets(cmsquery);
					if (StringUtils.isBlank(hosts)) {
						hosts = chosts;
					} else {
						hosts = hosts + ", " + chosts;
					}
				}
			} else if (StringUtils.equalsIgnoreCase(source, "switch")) {
				description = "Switch: " + target.trim();
				String[] switchlist = target.trim().split("[\\s,]+");
				for (String iswitch: switchlist) {
					String cmsquery = "NetworkDevice[@switchLabel=\"" + iswitch + "\"].networkPorts.port!NetworkController.networkControllers!AssetServer.asset{@resourceId}";
					String shosts = StateServer.getInstance().getChassisAssets(cmsquery);
					if (StringUtils.isBlank(hosts)) {
						hosts = shosts;
					} else {
						hosts = hosts + ", " + shosts;
					}
				}
			} else if (StringUtils.equalsIgnoreCase(source, "asset")) {
				description = "Asset: " + target.trim();
				hosts = target.trim();
			} 

			HashMap<String,Entity> eList = new HashMap<String,Entity>();
			boolean hasTess = false;
			boolean hasDintNode = false;
			boolean hasHadoopMaster = false;
			boolean hasFaultyLoms = false;
			//String testRr = null;
			String sourceRr = null;
			boolean multipleRr = false;
			List<String> totalLive = new ArrayList<String>();
			List<String> totalWarmcache = new ArrayList<String>();
			List<String> zoomFqdns = new ArrayList<String>();
			List<String> zoomLive = new ArrayList<String>();
			List<String> zoomWarmcache = new ArrayList<String>();
			List<String> cassiniFqdns = new ArrayList<String>();
			List<String> cassiniLive = new ArrayList<String>();
			List<String> cassiniWarmcache = new ArrayList<String>();
			List<String> hadoopFqdns = new ArrayList<String>();
			List<String> hadoopLive = new ArrayList<String>();
			List<String> hadoopWarmcache = new ArrayList<String>();
			List<String> c3Fqdns = new ArrayList<String>();
			List<String> c3Live = new ArrayList<String>();
			List<String> c3Warmcache = new ArrayList<String>();
			List<String> tessFqdns = new ArrayList<String>();
			List<String> tessLive = new ArrayList<String>();
			List<String> tessWarmcache = new ArrayList<String>();
			List<String> storageFqdns = new ArrayList<String>();
			List<String> storageLive = new ArrayList<String>();
			List<String> storageWarmcache = new ArrayList<String>();			
			HashMap<String,String> fqdnEnvMap = new HashMap<String,String>();
			HashMap<String,List<String>> unsupportedRR = new HashMap<String,List<String>>();
			String unsupportedRRMsg = null;
			List<String> faultyLoms = new ArrayList<String>();
			String faultyLomMsg = null;

			String emsg = "";
			List<String> noFqdnList = new ArrayList<String>();
			try {
				if (hosts.equals("null") || StringUtils.isBlank(hosts)) {
					emsg = "No assets found in CMS for the given input.";
				}
			} catch (Exception ex) {
				LOG.ERROR(this, ex, "No assets found in CMS for the given input.");
				emsg = "No assets found in CMS for the given input.";
			}
			
			if (StringUtils.isNotBlank(hosts)) {
				LOG.INFO(this, "MAF user: " + user + ", source: " + source + ", target: " + target + ", fetched assets");
				String[] hlist = hosts.split("[\\s,]+");
				
				if (StringUtils.isBlank(emsg)) {
					for (String assetid: hlist) {
						String rack = StateServer.getInstance().getRack(assetid, SOURCE.DEFAULT);
						EntityResult result = StateServer.getInstance().asset(rack, assetid, StateServer.SOURCE.DEFAULT);
						Entity asset = result.getSingle();
						String rr = asset.get(StateConstants.RESERVED_RESOURCE);
						String owner = asset.get(StateConstants.OWNER);
						
						if (!(StringUtils.equalsIgnoreCase(rr, "RR-OpenStratus") || StringUtils.equalsIgnoreCase(rr, "RR-Hadoop") 
								|| StringUtils.equalsIgnoreCase(rr, "RR-Cassini") || StringUtils.equalsIgnoreCase(rr, "RR-TessIO") || StringUtils.equalsIgnoreCase(rr, "RR-TessIO-ISO")
								|| StringUtils.equalsIgnoreCase(rr, "RR-NuData") || StringUtils.equalsIgnoreCase(rr, "RR-Pronto") || StringUtils.equalsIgnoreCase(rr, "RR-VectorDB") || StringUtils.equalsIgnoreCase(rr, "RR-NuSQL")
								|| StringUtils.equalsIgnoreCase(rr, "RR-Media") || StringUtils.equalsIgnoreCase(rr, "RR-SDS")
								|| StringUtils.equalsIgnoreCase(rr, "RR-AI-superpod") || StringUtils.equalsIgnoreCase(rr, "RR-CDTRW") 
								|| StringUtils.equalsIgnoreCase(rr, "RR-Media-on-Edge")
								|| StringUtils.equalsIgnoreCase(rr, "RR-Eval") || StringUtils.equalsIgnoreCase(rr, "RR-Zoom")
								|| StringUtils.equalsIgnoreCase(rr, "RR-Storage") || StringUtils.equalsIgnoreCase(rr, "RR-TBZCloud")
								|| StringUtils.equalsIgnoreCase(rr, "RR-AI-eBay") || StringUtils.equalsIgnoreCase(rr, "RR-SLB"))) {
							
							if (unsupportedRR.containsKey(rr)) {
								List<String> rrAssets = unsupportedRR.get(rr);
								rrAssets.add(assetid);
								unsupportedRR.put(rr, rrAssets);
							} else {
								List<String> rrAssets = new ArrayList<String>();
								rrAssets.add(assetid);
								unsupportedRR.put(rr, rrAssets);
							}
							continue;
						} else {
							if (StringUtils.isBlank(sourceRr)) {
								sourceRr = rr;
							} else if (!StringUtils.equalsIgnoreCase(sourceRr, rr)){
								multipleRr = true;
							}
						}
						
						String lping = "n/a";
						
						EntityResult noderesult = StateServer.getInstance().nodeServerLogicalOnAsset(assetid, StateServer.SOURCE.DEFAULT);
						String fqdn = null;
						String podfqdn = null;
						String computeType = "Warmcache";
						String az = null;
						if (noderesult != null && noderesult.getTotalNum() == 1) {
							Entity nodeServer = noderesult.getFirst();
							fqdn = nodeServer.get("fqdn");
							if (StringUtils.isBlank(fqdn)) {
								noFqdnList.add(assetid);
								continue;
							}
							totalLive.add(assetid);
							String env = StateServer.getInstance().getEnvLabel(fqdn);
							fqdnEnvMap.put(fqdn, env);
							//can show input source ptag/rack in health result from asset entity
							if ((StringUtils.equalsIgnoreCase(rr, "RR-TessIO") || StringUtils.equalsIgnoreCase(rr, "RR-TessIO-ISO") || StringUtils.equalsIgnoreCase(rr, "RR-OpenStratus") 
									|| StringUtils.equalsIgnoreCase(rr, "RR-NuData") || StringUtils.equalsIgnoreCase(rr, "RR-Pronto") || StringUtils.equalsIgnoreCase(rr, "RR-VectorDB") || StringUtils.equalsIgnoreCase(rr, "RR-NuSQL")
									|| StringUtils.equalsIgnoreCase(rr, "RR-Media") || StringUtils.equalsIgnoreCase(rr, "RR-SDS")
									|| StringUtils.equalsIgnoreCase(rr, "RR-AI-eBay")
									|| StringUtils.equalsIgnoreCase(rr, "RR-AI-superpod") || StringUtils.equalsIgnoreCase(rr, "RR-CDTRW") 
									|| StringUtils.equalsIgnoreCase(rr, "RR-Media-on-Edge")
									|| StringUtils.equalsIgnoreCase(rr, "RR-Eval") || StringUtils.equalsIgnoreCase(rr, "RR-Storage")
									|| StringUtils.equalsIgnoreCase(rr, "RR-Hadoop") || StringUtils.equalsIgnoreCase(rr, "RR-Zoom")
									|| StringUtils.equalsIgnoreCase(rr, "RR-TBZCloud") || StringUtils.equalsIgnoreCase(rr, "RR-SLB")) 
									&& StringUtils.startsWithIgnoreCase(env, "tess")) {
								computeType = "TessNode";
							} else {
								computeType = nodeServer.get(StateConstants.COMPUTETYPE);
								if (StringUtils.equals(computeType, "C3hypervisor")) {
									computeType = "C3Hypervisor";
									az = StateServer.getInstance().getHypervisorAZ(fqdn);
								} else {
									computeType = "Baremetal";
								}
							}
							
							if (StringUtils.equalsIgnoreCase(computeType, "TessNode")) {
								String dedicated = null;
								try {
									TessComputeNode tci = TessClusterInfoDBAccess.getClusterByAsset(assetid);
									dedicated = tci.getDedicated();
								} catch (Exception e) {
									LOG.ERROR(MAF.class, e, "Dedicated is null from DB for: " + assetid);
									//fetch from metadata
									try {
										TessGetMetadataRequest req = new TessGetMetadataRequest(assetid);
										PerformResponse resp = req.perform();
										if (resp.getStatus()) {
											JSONObject res = resp.getResult();
											JSONObject metadata = res.getJSONObject("response").getJSONObject("labels");
											dedicated = metadata.getString("dedicated");
										} else {
											LOG.ERROR(this, "GetMetadata request failed for " + assetid + ", response: " + resp.getResult());
										}
									} catch (Exception ex) {
										LOG.ERROR(this, ex, "Exception occurred while fetching Tess metadata for " + assetid);
									}
								}						
								if (StringUtils.equalsIgnoreCase(dedicated, "hadoop") || StringUtils.equalsIgnoreCase(dedicated, "tokenization")) {
									hadoopLive.add(assetid);
									hadoopFqdns.add(fqdn);
									computeType = "Baremetal";
								} else {
									hasTess = true;
									tessLive.add(assetid);
									tessFqdns.add(fqdn);
								}
							} else if (StringUtils.equalsIgnoreCase(computeType, "C3Hypervisor")) {
								c3Live.add(assetid);
								c3Fqdns.add(fqdn);
							} else if (StringUtils.equalsIgnoreCase(computeType, "Baremetal")) {
								if (StringUtils.equalsIgnoreCase(rr, "RR-Zoom")) {
									zoomLive.add(assetid);
									zoomFqdns.add(fqdn);
								} else if (StringUtils.equalsIgnoreCase(rr, "RR-Storage")) {
									storageLive.add(assetid);
									storageFqdns.add(fqdn);
								} else if (StringUtils.equalsIgnoreCase(rr, "RR-Hadoop")) {
									hadoopLive.add(assetid);
									hadoopFqdns.add(fqdn);
								} else if (StringUtils.equalsIgnoreCase(rr, "RR-Cassini")) {
									cassiniLive.add(assetid);
									cassiniFqdns.add(fqdn);
								} else if (StringUtils.equalsIgnoreCase(rr, "RR-OpenStratus") || StringUtils.equalsIgnoreCase(rr, "RR-TessIO") || StringUtils.equalsIgnoreCase(rr, "RR-TessIO-ISO")
											|| StringUtils.equalsIgnoreCase(rr, "RR-NuData") || StringUtils.equalsIgnoreCase(rr, "RR-Pronto") || StringUtils.equalsIgnoreCase(rr, "RR-VectorDB") || StringUtils.equalsIgnoreCase(rr, "RR-NuSQL")
										|| StringUtils.equalsIgnoreCase(rr, "RR-AI-superpod") || StringUtils.equalsIgnoreCase(rr, "RR-CDTRW") 
										|| StringUtils.equalsIgnoreCase(rr, "RR-Media-on-Edge")
										|| StringUtils.equalsIgnoreCase(rr, "RR-Media") || StringUtils.equalsIgnoreCase(rr, "RR-SDS") || StringUtils.equalsIgnoreCase(rr, "RR-AI-eBay")
										|| StringUtils.equalsIgnoreCase(rr, "RR-Eval") || StringUtils.equalsIgnoreCase(rr, "RR-TBZCloud") || StringUtils.equalsIgnoreCase(rr, "RR-SLB")) {
									c3Live.add(assetid);
									c3Fqdns.add(fqdn);
								} else {
									emsg = rr + " of compute-type: " + computeType + " is not currently supported in MAF.";
									break;
								}
							}
						} else {
							totalWarmcache.add(assetid);
							if (StringUtils.equalsIgnoreCase(rr, "RR-Zoom")) {
								zoomWarmcache.add(assetid);
							} else if (StringUtils.equalsIgnoreCase(rr, "RR-Storage")) {
								storageWarmcache.add(assetid);
							} else if (StringUtils.equalsIgnoreCase(rr, "RR-Hadoop")) {
								hadoopWarmcache.add(assetid);
							} else if (StringUtils.equalsIgnoreCase(rr, "RR-Cassini")) {
								cassiniWarmcache.add(assetid);
							} else if (StringUtils.equalsIgnoreCase(rr, "RR-OpenStratus") && !StringUtils.equalsIgnoreCase(owner, StateConstants.MANAGEDBY_Tess)) {
								c3Warmcache.add(assetid);
							} else if (StringUtils.equalsIgnoreCase(rr, "RR-TessIO") || StringUtils.equalsIgnoreCase(rr, "RR-TessIO-ISO") || StringUtils.equalsIgnoreCase(rr, "RR-TBZCloud") 
									|| StringUtils.equalsIgnoreCase(rr, "RR-NuData") || StringUtils.equalsIgnoreCase(rr, "RR-Pronto") || StringUtils.equalsIgnoreCase(rr, "RR-VectorDB") || StringUtils.equalsIgnoreCase(rr, "RR-NuSQL")
									|| StringUtils.equalsIgnoreCase(rr, "RR-Media") || StringUtils.equalsIgnoreCase(rr, "RR-SDS")
									|| StringUtils.equalsIgnoreCase(rr, "RR-AI-superpod") || StringUtils.equalsIgnoreCase(rr, "RR-CDTRW") 
									|| StringUtils.equalsIgnoreCase(rr, "RR-Media-on-Edge")
									|| StringUtils.equalsIgnoreCase(rr, "RR-AI-eBay") || StringUtils.equalsIgnoreCase(rr, "RR-SLB")) {
								tessWarmcache.add(assetid);
							} else {
								if (StringUtils.equalsIgnoreCase(owner, StateConstants.MANAGEDBY_Tess)) {
									tessWarmcache.add(assetid);
								} else {
									LOG.INFO(this, "Skipping health check on warmcache asset: " + asset + ", RR: " + rr + ", owner: " + owner);
								}
							}
						}
						Entity easset = new Entity(Entity.MAF_SERVICE, "dbrecord", assetid);
						easset.set("fqdn", fqdn);
						easset.set("rackid", rack);
						easset.set("rr", rr);
						easset.set("owner", owner);
						easset.set("ctype", computeType);
						easset.set("az", az);
						easset.set("lom_status", lping);
						eList.put(assetid, easset);
						LOG.INFO(this, "MAF user: " + user + ", source: " + source + ", target: " + target + ", processed asset: " + assetid);
					}
					
					if (unsupportedRR.size() > 0) {
						if (totalLive.size() > 0) {
							unsupportedRRMsg = "Skipped assets from unsupported RRs: " + unsupportedRR.toString() + ". Their health is UNKNOWN. Please contact respective RR owners. ";
						} else {
							emsg += "All assets from the given input belong to unsupported RRs: " + unsupportedRR.toString() + ". Their health is UNKNOWN. Please contact respective RR owners.";
						}
					}
				}
			}
			
			EntityResult result = new EntityResult();
			
			if (StringUtils.isNotBlank(emsg)) {
				r.getStatus().setStatusCode(PaasStatus.OK);
				Entity pdetails = new Entity(Entity.MAF_SERVICE, mainttype + " Maintenance", emsg);
				result.setResult(pdetails);
				r.setResult(result);
				r.getStatus().setMessage(emsg);
			} else {
				Entity mdata = new Entity(Entity.MAF_SERVICE, mainttype + " Maintenance Metadata", description);
				mdata.set("source", source);
				mdata.set("target", target);
				mdata.set("hasTess", hasTess? "true" : "false");
				mdata.set("mainttype", mainttype);
				
				Entity pdetails = new Entity(Entity.MAF_SERVICE, mainttype + " Maintenance", description);			
				String message = null;
				StringBuilder msb = new StringBuilder();		
				
				
				if (tessLive.size() > 0) {
					LOG.INFO(this, "MAF user: " + user + ", source: " + source + ", target: " + target + ", Tess processing started");
					
					HashMap<String, List<Entity>> userMap = new HashMap<String, List<Entity>>();
					HashMap<String, List<Entity>> podMap = new HashMap<String, List<Entity>>();
					List<Entity> allPodList = new ArrayList<Entity>();
					
					for (String assetid : tessLive) {
						String cluster = null;
						try {
							TessComputeNode tci = TessClusterInfoDBAccess.getClusterByAsset(assetid);
							cluster = tci.getCluster();
						} catch (Exception e) {
							LOG.ERROR(MAF.class, e, "Cluster is null for: " + assetid);
						}
						TessGetPodRequest req = new TessGetPodRequest(assetid);
						GetPodPerfromResponse resp = (GetPodPerfromResponse)req.perform();
						if (resp.getStatus()) {
							JsonObject res1 = resp.getGsonResult();
							JsonArray pods = res1.getAsJsonArray("response");
							if (pods.size() > 0) {
								for (int i=0; i < pods.size(); i++) {
									JsonObject pod = pods.get(i).getAsJsonObject();
									try {
										JsonObject podMetadata = pod.getAsJsonObject("metadata");
										String namespace = podMetadata.get("namespace").getAsString();
										
										if (PaasContext.getSetProperty("maf.ignore.pod.namespaces").contains(namespace)) {
											LOG.INFO(this, "Skipping pod from namespace: " + namespace + " - " + pod.getAsJsonObject("status").get("podIP").getAsString());
											continue;
										} else {										
											JsonObject annotations = podMetadata.getAsJsonObject("annotations");
											JsonObject status = pod.getAsJsonObject("status");
											String phase = status.get("phase").getAsString();
											if (StringUtils.equalsIgnoreCase(phase, "Running")) {
												String ip = status.get("podIP").getAsString();
												String fqdn = "-";
												if (annotations.has("naming.tess.io/assigned-fqdn")) {
													fqdn = annotations.get("naming.tess.io/assigned-fqdn").getAsString();
												} else {
													fqdn = podMetadata.get("name").getAsString();
												}
												String app = "-";
												if (annotations.has("application.tess.io/name")) {
													app = annotations.get("application.tess.io/name").getAsString();
												} //else fetch it from labels
												
												Entity epod = new Entity(Entity.TESS_SERVICE, "pod", ip);
												epod.set("asset", assetid);
												epod.set("fqdn", eList.get(assetid).get("fqdn"));
												epod.set("podip", ip);
												epod.set("podfqdn", fqdn);
												epod.set("namespace", namespace);
												epod.set("cluster", cluster);
												epod.set("app", app);
												allPodList.add(epod);
												if (podMap.containsKey(namespace)) {
													List<Entity> epods = podMap.get(namespace);
													epods.add(epod);
													podMap.put(namespace, epods);
												} else {
													List<Entity> epods = new ArrayList<Entity>();
													epods.add(epod);
													podMap.put(namespace, epods);
												}
											} else {
												LOG.INFO(this, "Skipping pod with status: " + phase + " - " + status.get("podIP").getAsString());
											}
										}
									} catch (Exception e) {
										//LOG.ERROR(this, e, "Exception occurred while fetching one of the pods details for " + assetid + " - " + pod.getJSONObject("status").getString("podIP"));
										LOG.ERROR(this, e, "Exception occurred while fetching one of the pods details for " + assetid);
										continue;
									}
								}
							}
						}
					}
					
					//get users for each namespace
					HashMap<String, List<String>> userNamespaceMap = new HashMap<String, List<String>>();
					for (Map.Entry<String, List<Entity>> entry : podMap.entrySet()) {
						String namespace = entry.getKey();
						try {
							String account = TessAccountService.getAccountByNamespace(namespace);
							String group = TessAccountService.getGroupByAccount(account);
							List<String> users = getTessNotificationUsers(group);
							for (String tuser : users) {
								if (userNamespaceMap.containsKey(tuser)) {
									List<String> ns = userNamespaceMap.get(tuser);
									ns.add(namespace);
									userNamespaceMap.put(tuser, ns);
								} else {
									List<String> ns = new ArrayList<String>();
									ns.add(namespace);
									userNamespaceMap.put(tuser, ns);
								}
							}
						} catch (Exception e) {
							LOG.ERROR(this, "Exception occurred while fetching users for namespace: " + namespace);
							continue;
						}
					}
					
					//prepare userPodMap
					for (Map.Entry<String, List<String>> entry : userNamespaceMap.entrySet()) {
						String tuser = entry.getKey();
						List<String> allns = entry.getValue();
						List<Entity> totalUserPodList = new ArrayList<Entity>();
						for (String ns : allns) {
							List<Entity> epods = podMap.get(ns);
							totalUserPodList.addAll(epods);
						}
						userMap.put(tuser, totalUserPodList);
					}
					LOG.INFO(this, "MAF user: " + user + ", source: " + source + ", target: " + target + "identified " + allPodList.size() + " pods in total");
					msb.append("Identified " + allPodList.size() + " pods in total");
					LOG.INFO(this, "MAF user: " + user + ", source: " + source + ", target: " + target + "identified " + userMap.size() + " users to be notified");
					
					pdetails.addChildren("podsResult", allPodList);
					LOG.INFO(this, "MAF user: " + user + ", source: " + source + ", target: " + target + ", Tess processing completed");					
				}
				
				if (StringUtils.isBlank(message)) {
					String temp = msb.toString();
					String prefix = null;
					String suffix = null;
					if (StringUtils.isNotBlank(unsupportedRRMsg)) {
						temp = temp + ". " + unsupportedRRMsg;
					}				
					if(noFqdnList.size() > 0) {
						message = temp + " Skipped assets with missing fqdn: " + noFqdnList;
					}
				}	
				
				r.getStatus().setStatusCode(PaasStatus.OK);
				result.setMetadata(mdata);
				result.setResult(pdetails);
				r.setResult(result);
				r.getStatus().setMessage(message);
				LOG.INFO(this, "MAF user: " + user + ", source: " + source + ", target: " + target + " processing completed");
				return r.finish(output, callback, "/dashboard/maf/viewpods.jsp");
				
			}

		} catch (Exception e) {
			LOG.ERROR(this, e, "Exception while processing target: "+ uriInfo.getPath());
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.getStatus().setMessage("Processing failed.");
			return r.finish(output, callback, rpage, e);
		}

		return r.finish(output, callback, rpage);
	}
	
	private static PerformResponse getCachedTessMetadataResponse(final String asset, HashMap<String,PerformResponse> metadataMap,
			ConcurrentHashMap<String, Object> metadataLockMap, String logNotes) throws Exception {
		PerformResponse resp = null;
		synchronized (metadataMap) {
			resp = metadataMap.get(asset);
		}
		if (resp != null) {
			LOG.INFO(MAF.class, "MAF" + logNotes + ", Tess getmetadata api reused for " + asset);
			return resp;
		}

		Object newLock = new Object();
		Object lock = metadataLockMap.putIfAbsent(asset, newLock);
		if (lock == null) {
			lock = newLock;
		}
		synchronized (lock) {
			synchronized (metadataMap) {
				resp = metadataMap.get(asset);
			}
			if (resp != null) {
				LOG.INFO(MAF.class, "MAF" + logNotes + ", Tess getmetadata api reused for " + asset);
				return resp;
			}
			long tessMDCallStart = System.currentTimeMillis();
			LOG.INFO(MAF.class, "MAF" + logNotes + ", Tess getmetadata api started for " + asset);
			TessGetMetadataRequest req = new TessGetMetadataRequest(asset);
			resp = req.perform();
			long tessMDCallStop = System.currentTimeMillis() - tessMDCallStart;
			LOG.INFO(MAF.class, "MAF" + logNotes + ", Tess getmetadata api completed for " + asset + " in " + tessMDCallStop + " ms");
			synchronized (metadataMap) {
				metadataMap.put(asset, resp);
			}
			return resp;
		}
	}

	private static PerformResponse getCachedTessPodResponse(final String asset, HashMap<String,PerformResponse> podsMap,
			ConcurrentHashMap<String, Object> podsLockMap, String logNotes) throws Exception {
		PerformResponse resp = null;
		synchronized (podsMap) {
			resp = podsMap.get(asset);
		}
		if (resp != null) {
			LOG.INFO(MAF.class, "MAF" + logNotes + ", Tess getpods api reused for " + asset);
			return resp;
		}

		Object newLock = new Object();
		Object lock = podsLockMap.putIfAbsent(asset, newLock);
		if (lock == null) {
			lock = newLock;
		}
		synchronized (lock) {
			synchronized (podsMap) {
				resp = podsMap.get(asset);
			}
			if (resp != null) {
				LOG.INFO(MAF.class, "MAF" + logNotes + ", Tess getpods api reused for " + asset);
				return resp;
			}
			long tessPodRequestStart = System.currentTimeMillis();
			LOG.INFO(MAF.class, "MAF" + logNotes + ", Tess getpods api started for " + asset);
			TessGetPodRequest req = new TessGetPodRequest(asset);
			resp = req.perform();
			long tessPodRequestStop = System.currentTimeMillis() - tessPodRequestStart;
			LOG.INFO(MAF.class, "MAF" + logNotes + ", Tess getpods api completed for " + asset + " in " + tessPodRequestStop + " ms");
			synchronized (podsMap) {
				podsMap.put(asset, resp);
			}
			return resp;
		}
	}

	private static boolean gsonArrayContainsString(JsonObject object, String memberName, String value) {
		JsonArray values = object.getAsJsonArray(memberName);
		if (values == null) {
			return false;
		}
		for (int i = 0; i < values.size(); i++) {
			if (StringUtils.equals(value, values.get(i).getAsString())) {
				return true;
			}
		}
		return false;
	}

	public static boolean tessHealthCheck(List<String> live, StringBuilder sb, HashMap<String,List<String>> uplist, int ufesPodCount, String logNotes,
			HashMap<String,PerformResponse> metadataMap, HashMap<String,PerformResponse> podsMap) {
		return tessHealthCheck(live, sb, uplist, ufesPodCount, logNotes, metadataMap, podsMap,
				new ConcurrentHashMap<String, Object>(), new ConcurrentHashMap<String, Object>());
	}

	public static boolean tessHealthCheck(List<String> live, StringBuilder sb, HashMap<String,List<String>> uplist, int ufesPodCount, String logNotes,
			HashMap<String,PerformResponse> metadataMap, HashMap<String,PerformResponse> podsMap,
			ConcurrentHashMap<String, Object> metadataLockMap, ConcurrentHashMap<String, Object> podsLockMap) {
		
		if (live.size() <= 0) {
			return false;
		}
		boolean hasViolation = false;
		
		HashMap<String,Integer> adbAllowedDown = new HashMap<String,Integer>();
		HashMap<String,List<String>> adbTargetedDown = new HashMap<String,List<String>>();
		
		HashMap<String,Integer> pdbAllowedDown = new HashMap<String,Integer>();
		HashMap<String,List<String>> pdbTargetedDown = new HashMap<String,List<String>>();
		
		//HashMap<String,PerformResponse> coveredADBs = new HashMap<String,PerformResponse>();
		//HashMap<String,String> coveredPDBs = new HashMap<String,String>();
		List<String> coveredNamespaceClusters = new ArrayList<String>();
		
		HashMap<String,Integer> appTotal = new HashMap<String,Integer>();
		HashMap<String,Integer> appAllowedDown = new HashMap<String,Integer>();
		HashMap<String,List<String>> appTargetedDown = new HashMap<String,List<String>>();
		HashMap<String,List<String>> ufesAppTargetedDown = new HashMap<String,List<String>>();
		final Object coveredNamespaceClustersLock = new Object();
		
		class TessHealthAccumulator {
			private final ConcurrentHashMap<String, Future<String>> accountByNamespace = new ConcurrentHashMap<String, Future<String>>();
			private final ConcurrentHashMap<String, Future<PerformResponse>> adbByEnvNamespace = new ConcurrentHashMap<String, Future<PerformResponse>>();
			private final ConcurrentHashMap<String, Future<String>> pdbByClusterNamespace = new ConcurrentHashMap<String, Future<String>>();
			private final ConcurrentHashMap<String, Future<JsonArray>> podsByClusterNamespace = new ConcurrentHashMap<String, Future<JsonArray>>();

			void addToListMap(HashMap<String,List<String>> map, String key, String value) {
				synchronized (map) {
					List<String> values = map.get(key);
					if (values == null) {
						values = new ArrayList<String>();
						map.put(key, values);
					}
					values.add(value);
				}
			}
			
			void incrementCount(HashMap<String,Integer> map, String key) {
				synchronized (map) {
					Integer value = map.get(key);
					map.put(key, value == null ? 1 : value + 1);
				}
			}
			
			void putAllowedDownIfAbsent(HashMap<String,Integer> map, String key, int value) {
				synchronized (map) {
					if (!map.containsKey(key)) {
						map.put(key, value);
					}
				}
			}
			String getAccountByNamespace(final String namespace) throws Exception {
				Future<String> future = accountByNamespace.get(namespace);
				if (future == null) {
					FutureTask<String> newFuture = new FutureTask<String>(new Callable<String>() {
						@Override
						public String call() throws Exception {
							LOG.INFO(MAF.class, "MAF" + logNotes + ", Tess getAccountByNamespace api started for namespace" + namespace);
							String account = TessAccountService.getAccountByNamespace(namespace);
							LOG.INFO(MAF.class, "MAF" + logNotes + ", Tess getAccountByNamespace api completed for namespace" + namespace);
							return account;
						}
					});
					future = accountByNamespace.putIfAbsent(namespace, newFuture);
					if (future == null) {
						future = newFuture;
						newFuture.run();
					}
				}
				try {
					return future.get();
				} catch (Exception e) {
					accountByNamespace.remove(namespace, future);
					throw e;
				}
			}

			PerformResponse getAdbList(final ADB_ENV adbEnv, final String namespace) throws Exception {
				String cacheKey = adbEnv.name() + "|" + namespace;
				Future<PerformResponse> future = adbByEnvNamespace.get(cacheKey);
				if (future == null) {
					FutureTask<PerformResponse> newFuture = new FutureTask<PerformResponse>(
							new Callable<PerformResponse>() {
								@Override
								public PerformResponse call() throws Exception {
									LOG.INFO(MAF.class, "MAF" + logNotes + ", Tess getADBList api started for namespace"
											+ namespace);
									TessGetAdbListRequest getListRequest = new TessGetAdbListRequest(adbEnv, namespace);
									PerformResponse adbresp = getListRequest.perform();
									LOG.INFO(MAF.class, "MAF" + logNotes
											+ ", Tess getADBList api completed for namespace" + namespace);
									return adbresp;
								}
							});
					future = adbByEnvNamespace.putIfAbsent(cacheKey, newFuture);
					if (future == null) {
						future = newFuture;
						newFuture.run();
					}
				}
				try {
					return future.get();
				} catch (Exception e) {
					adbByEnvNamespace.remove(cacheKey, future);
					throw e;
				}
			}

			String getPdbByClusterAndNamespace(final String cluster, final String namespace) throws Exception {
				String cacheKey = cluster + "|" + namespace;
				Future<String> future = pdbByClusterNamespace.get(cacheKey);
				if (future == null) {
					FutureTask<String> newFuture = new FutureTask<String>(new Callable<String>() {
						@Override
						public String call() throws Exception {
							LOG.INFO(MAF.class, "MAF" + logNotes
									+ ", Tess getPDBByClusterAndNamespace api started for namespace" + namespace);
							String pdbres = TessAccountService.getPDBByClusterAndNamespace(cluster, namespace);
							LOG.INFO(MAF.class, "MAF" + logNotes
									+ ", Tess getPDBByClusterAndNamespace api completed for namespace" + namespace);
							return pdbres;
						}
					});
					future = pdbByClusterNamespace.putIfAbsent(cacheKey, newFuture);
					if (future == null) {
						future = newFuture;
						newFuture.run();
					}
				}
				try {
					return future.get();
				} catch (Exception e) {
					pdbByClusterNamespace.remove(cacheKey, future);
					throw e;
				}
			}

			JsonArray getPodsByClusterAndNamespace(final String cluster,
					final String namespace) throws Exception {
				String cacheKey = cluster + "|" + namespace;
				Future<JsonArray> future = podsByClusterNamespace.get(cacheKey);
				if (future == null) {
					FutureTask<JsonArray> newFuture = new FutureTask<JsonArray>(
							new Callable<JsonArray>() {
								@Override
								public JsonArray call() throws Exception {
									LOG.INFO(MAF.class,
											"MAF" + logNotes
													+ ", Tess getPodsByClusterAndNamespace api started for namespace"
													+ namespace);
									JsonArray podsarr = TessAccountService
											.getPodsByClusterAndNamespace(cluster, namespace);
									LOG.INFO(MAF.class,
											"MAF" + logNotes
													+ ", Tess getPodsByClusterAndNamespace api completed for namespace"
													+ namespace);
									return podsarr;
								}
							});
					future = podsByClusterNamespace.putIfAbsent(cacheKey, newFuture);
					if (future == null) {
						future = newFuture;
						newFuture.run();
					}
				}
				try {
					return future.get();
				} catch (Exception e) {
					podsByClusterNamespace.remove(cacheKey, future);
					throw e;
				}
			}
		}
		final TessHealthAccumulator accumulator = new TessHealthAccumulator();
		
		ExecutorService executorService = PaasContext.newFixedThreadPool(100, 3000);
		ExecutorService podExecutorService = PaasContext.newFixedThreadPool(300, 3000);
		ExecutorService namespacePodExecutorService = PaasContext.newFixedThreadPool(300, 3000);
		List<Future<Void>> futures = new ArrayList<Future<Void>>();
		final boolean[] executorTimedOut = new boolean[] { false };
		final boolean[] podExecutorTimedOut = new boolean[] { false };
		final boolean[] namespacePodExecutorTimedOut = new boolean[] { false };
		try {
			for (final String asset : live) {
				futures.add(executorService.submit(new Callable<Void>() {
					@Override
					public Void call() throws Exception {
			String role = null;
			try {
				PerformResponse resp = getCachedTessMetadataResponse(asset, metadataMap, metadataLockMap, logNotes);
				if (resp.getStatus()) {
					JsonObject res = resp.getGsonResult();
					JsonObject metadata = res.getAsJsonObject("response").getAsJsonObject("labels");
					if (metadata.has("k8s.tess.io/role")) {
					        role = metadata.get("k8s.tess.io/role").getAsString();
					}
				}
			} catch (Exception e) {
				LOG.ERROR(MAF.class, e, "Exception occurred while fetching Tess metadata for " + asset);
			}
			if (StringUtils.equalsIgnoreCase(role, "master") || StringUtils.equalsIgnoreCase(role, "salt-master")) {
				return null;
			}
			//get asset's cluster
			String cluster = null;
			try {
				TessComputeNode tci = TessClusterInfoDBAccess.getClusterByAsset(asset);
				cluster = tci.getCluster();
			} catch (Exception e) {
				LOG.ERROR(MAF.class, e, "Cluster is null for: " + asset);
				//get cluster from env label from CMS
				EntityResult noderesult = StateServer.getInstance().nodeServerLogicalOnAsset(asset, StateServer.SOURCE.DEFAULT);
				String fqdn = null;
				if (noderesult != null && noderesult.getTotalNum() == 1) {
					Entity nodeServer = noderesult.getFirst();
					fqdn = nodeServer.get("fqdn");
					if (StringUtils.isNotBlank(fqdn)) {
						String env = StateServer.getInstance().getEnvLabel(fqdn);
						cluster = env.substring(4, env.length());
					}
				}
				if (StringUtils.isBlank(cluster)) {
					return null;
				}
			}
			
			//fetch ADB-ENV based on cluster
			ADB_ENV adbEnv = TessGetAdbListRequest.ADB_ENV.FCP_PROD; //default for all other clusters such as 22 23 37 38 45 etc
			if (StringUtils.equals(cluster, "53") || StringUtils.equals(cluster, "90")) {
				adbEnv = TessGetAdbListRequest.ADB_ENV.FCP_PREDEV;
			} else if (StringUtils.equals(cluster, "32") || StringUtils.equals(cluster, "33") ||
					StringUtils.equals(cluster, "75") || StringUtils.equals(cluster, "130") ||
					StringUtils.equals(cluster, "140")) {
				adbEnv = TessGetAdbListRequest.ADB_ENV.FCP_DEV;
			} else if (StringUtils.equals(cluster, "11") || StringUtils.equals(cluster, "12")) {
				adbEnv = TessGetAdbListRequest.ADB_ENV.FCP_PREPROD;
			}
			
			PerformResponse resp = getCachedTessPodResponse(asset, podsMap, podsLockMap, logNotes);
			if (resp.getStatus()) {
				JsonObject res = ((GetPodPerfromResponse)resp).getGsonResult();
				JsonArray pods = res.getAsJsonArray("response");
				LOG.INFO(MAF.class, "MAF" + logNotes + ", Tess getPodsByAsset: " + asset + ">>>" + pods.size());
				if (pods.size() > 0) {
					final JsonArray assetPods = pods;
					final String assetCluster = cluster;
					final ADB_ENV assetAdbEnv = adbEnv;
					for (int i=0; i < pods.size(); i++) {
						final int podIndex = i;
						podExecutorService.submit(new Callable<Void>() {
							@Override
							public Void call() throws Exception {
						try {
							JsonObject pod = assetPods.get(podIndex).getAsJsonObject();
							JsonObject podMetadata = pod.getAsJsonObject("metadata");
							String namespace = podMetadata.get("namespace").getAsString();
							if (PaasContext.getSetProperty("maf.ignore.pod.namespaces").contains(namespace)) {
								return null;
							}
							
							JsonObject annotations = podMetadata.getAsJsonObject("annotations");
							JsonObject labelsJson = podMetadata.getAsJsonObject("labels");
							JsonObject podstatus = pod.getAsJsonObject("status");
							String pip = podstatus.get("podIP").getAsString();
							LOG.INFO(MAF.class, "MAF" + logNotes + ", Tess checkPodsByAsset start: " + asset + ">>>" + pip);
							long start = System.currentTimeMillis();
							//Check if its a ufes pod
							String account = accumulator.getAccountByNamespace(namespace);
							LOG.INFO(MAF.class, "MAF" + logNotes + ", Tess checkPodsByAsset get account: " + asset + ">>>" + pip+">>>"+namespace+">>>"+account);
							if (StringUtils.equalsIgnoreCase(account, "ufes") || StringUtils.startsWith(account, "ufes")) {
								String asAttr = null;
								String asValue = null;
								if (annotations.has("applicationservice.cms.tess.io/resource-id")) {
									asAttr = "applicationservice.cms.tess.io/resource-id";
									asValue = annotations.get("applicationservice.cms.tess.io/resource-id").getAsString();
								} else if (annotations.has("apps.tess.io/application-service-name")) {
									asAttr = "apps.tess.io/application-service-name";
									asValue = annotations.get("apps.tess.io/application-service-name").getAsString();
								} else if (annotations.has("application.tess.io/name")) {
									asAttr = "application.tess.io/name";
									asValue = annotations.get("application.tess.io/name").getAsString();
								} 
								String targetedKey = namespace+"|"+assetCluster+"|"+asAttr+"|"+asValue+"|App";
								accumulator.addToListMap(ufesAppTargetedDown, targetedKey, pip);
								
								//------get total pods per ASattr|ASvalue Tess api
								String namespaceClusterKey = namespace+"|"+assetCluster;
								boolean scanNamespaceCluster = false;
								synchronized (coveredNamespaceClustersLock) {
									if (!coveredNamespaceClusters.contains(namespaceClusterKey)) {
										coveredNamespaceClusters.add(namespaceClusterKey);
										scanNamespaceCluster = true;
									}
								}
								if (scanNamespaceCluster) {
									LOG.INFO(MAF.class, "MAF" + logNotes + ", Tess getPodsByClusterAndNamespace api started for cluster " + assetCluster + ", namespace " + namespace);
									JsonArray podsarr = accumulator.getPodsByClusterAndNamespace(assetCluster, namespace);
									LOG.INFO(MAF.class, "MAF" + logNotes + ", Tess getPodsByClusterAndNamespace api completed for cluster " + assetCluster + ", namespace " + namespace);
									if (podsarr != null && podsarr.size() > 0) {
										final JsonArray namespacePods = podsarr;
										final String namespaceForTotal = namespace;
										final String assetClusterForTotal = assetCluster;
										final String assetForTotal = asset;
										LOG.INFO(MAF.class, "MAF" + logNotes + ", Tess ufes getPodsByClusterAndNamespace get pods size: " + namespacePods.size());
										for (int j = 0; j < namespacePods.size(); j++) {
											final int namespacePodIndex = j;
											namespacePodExecutorService.submit(new Callable<Void>() {
												@Override
												public Void call() throws Exception {
													try {
														//LOG.INFO(MAF.class, "MAF" + logNotes + ", Tess ufes processPodsByClusterAndNamespace pod started: " + namespacePodIndex);
														JsonObject npod = namespacePods.get(namespacePodIndex).getAsJsonObject();
														JsonObject npmetadata = npod.getAsJsonObject("metadata");
														JsonObject npannotations = npmetadata.getAsJsonObject("annotations");
														String npAsAttr = null;
														String npAsValue = null;
														if (npannotations.has("applicationservice.cms.tess.io/resource-id")) {
															npAsAttr = "applicationservice.cms.tess.io/resource-id";
															npAsValue = npannotations.get("applicationservice.cms.tess.io/resource-id").getAsString();
														} else if (npannotations.has("apps.tess.io/application-service-name")) {
															npAsAttr = "apps.tess.io/application-service-name";
															npAsValue = npannotations.get("apps.tess.io/application-service-name").getAsString();
														} else if (npannotations.has("application.tess.io/name")) {
															npAsAttr = "application.tess.io/name";
															npAsValue = npannotations.get("application.tess.io/name").getAsString();
														}
														String atKey = namespaceForTotal+"|"+assetClusterForTotal+"|"+npAsAttr+"|"+npAsValue+"|App";
														accumulator.incrementCount(appTotal, atKey);
														//LOG.INFO(MAF.class, "MAF" + logNotes + ", Tess ufes processPodsByClusterAndNamespace pod completed: " + namespacePodIndex);
													} catch (Exception e) {
														LOG.ERROR(MAF.class, e, "Exception occurred while counting namespace pod for " + namespaceForTotal + " on " + assetForTotal);
													}
													return null;
												}
											});
										}
									}
								}
								return null;
							}
							
							//check if the pod has ADB defined at cluster/global level
							//if ADB is not defined, fall back to PDB
							//if PDB is also not defined, fall back to app based pre-defined rules
							
							PerformResponse adbresp = accumulator.getAdbList(assetAdbEnv, namespace);
							boolean amatch = false;
							String adbuid = null;
							int aAllowedDown = 0;
							LOG.INFO(MAF.class, "MAF" + logNotes + ", Tess checkPodsByAsset get adb: " + asset + ">>>" + pip+">>>"+namespace+">>>"+assetAdbEnv+">>>"+adbresp.getStatus());

							if (adbresp.getStatus()) {
								JsonObject adbres = adbresp.getGsonResult();
								JsonArray adbs = adbres.getAsJsonArray("response");
								LOG.INFO(MAF.class, "MAF" + logNotes + ", Tess checkPodsByAsset get adb: " + asset + ">>>" + pip+">>>"+namespace+">>>"+assetAdbEnv+">>>adbs:"+adbs.size());

								if (adbs.size() > 0) {
									for (int a=0; a < adbs.size(); a++) {
										try {
											JsonObject adb = adbs.get(a).getAsJsonObject();
											JsonObject ametadata = adb.getAsJsonObject("metadata");
											String name = ametadata.get("name").getAsString();
											String uid = ametadata.get("uid").getAsString();
											
											//get labels, type (cluster/global), dbname from spec
											boolean dbmatch = false;
											String dbName = null;
											String dbType = null;
											JsonArray dbs = adb.getAsJsonObject("spec").getAsJsonArray("disruptionBudgets");
											LOG.INFO(MAF.class, "MAF" + logNotes + ", Tess checkPodsByAsset get adb: " + asset + ">>>" + pip+">>>"+namespace+">>>"+assetAdbEnv+">>>dbs:"+dbs.size());

											for (int d=0; d < dbs.size(); d++) {
												JsonObject db = dbs.get(d).getAsJsonObject();
												dbName = db.get("name").getAsString();
												dbType = db.get("type").getAsString();
												
												JsonObject amatchLabels = db.getAsJsonObject("disruptionBudget").getAsJsonObject("selector").getAsJsonObject("matchLabels");
												int totalLabels = amatchLabels.entrySet().size();
												LOG.INFO(MAF.class, "MAF" + logNotes + ", Tess checkPodsByAsset get adb: " + asset + ">>>" + pip+">>>"+namespace+">>>"+assetAdbEnv+">>>amatchLabels:"+totalLabels);

												int matchedLabels = 0;
												
												for (Map.Entry<String, com.google.gson.JsonElement> labelEntry : amatchLabels.entrySet()) {
													String key = labelEntry.getKey();
													String value = labelEntry.getValue().getAsString();
													if (labelsJson.has(key) && StringUtils.equals(value, labelsJson.get(key).getAsString())) {
														matchedLabels++;
													} else {
														break;
													}
												}
												if (matchedLabels == totalLabels) {
													boolean clusterMatch = false;
													if (StringUtils.equalsIgnoreCase(dbType, "Cluster")) {
														//get scopeIDs and see if this list contains asset's cluster
														if (gsonArrayContainsString(db, "scopeIDs", assetCluster)) {
															clusterMatch = true;
														}
													}
													if (StringUtils.equalsIgnoreCase(dbType, "Global") || clusterMatch) {
														dbmatch = true;
														break;
													} else {
														continue;
													}
												}
											}
											if (dbmatch) {
												String kcluster = null;
												if (StringUtils.equalsIgnoreCase(dbType, "Cluster")) {
													kcluster = assetCluster;
												} else { //Global
													kcluster = dbType;
												}
												adbuid = namespace+"|"+kcluster+"|"+name+"|"+uid+"|ADB";
												
												//get disruptionsAllowed of dbname & dbscope matched
												JsonArray allscopestatus = adb.getAsJsonObject("status").getAsJsonArray("scopeStatus");
												LOG.INFO(MAF.class, "MAF" + logNotes + ", Tess checkPodsByAsset get adb: " + asset + ">>>" + pip+">>>"+namespace+">>>"+assetAdbEnv+">>>allscopestatus:"+allscopestatus.size());

												for (int t=0; t < allscopestatus.size(); t++) {
													JsonObject scopestatus = allscopestatus.get(t).getAsJsonObject();
													String sname = scopestatus.get("name").getAsString();
													String stype = scopestatus.get("type").getAsString();
													boolean clusterMatch = false;
													if (StringUtils.equalsIgnoreCase(stype, "Cluster")) {
														if (gsonArrayContainsString(scopestatus, "scopeIDs", assetCluster)) {
															clusterMatch = true;
														}
													}
													if (StringUtils.equalsIgnoreCase(sname, dbName) && StringUtils.equalsIgnoreCase(stype, dbType)) {
														if (StringUtils.equalsIgnoreCase(dbType, "Global") || clusterMatch) {
															aAllowedDown = scopestatus.get("disruptionsAllowed").getAsInt();
															amatch = true;
															break;
														} else {
															continue;
														}
													}
												}
											}
											
											if (amatch) {
												break;
											}
											
										} catch (Exception e) {
											LOG.ERROR(MAF.class, e, "Exception occurred while fetching ADBs for a pod on " + asset);
											continue;
										}
									}
								}
							}
							
							if (amatch) { //found adb match										
								accumulator.putAllowedDownIfAbsent(adbAllowedDown, adbuid, aAllowedDown);
								accumulator.addToListMap(adbTargetedDown, adbuid, pip);
							} else {
								String pdbres = accumulator.getPdbByClusterAndNamespace(assetCluster, namespace);

								String status = "unavailable";
								JsonArray parr = new JsonParser().parse(pdbres).getAsJsonArray();
								LOG.INFO(MAF.class, "MAF" + logNotes + ", Tess checkPodsByAsset get adb: " + asset + ">>>" + pip+">>>"+namespace+">>>"+assetCluster+">>>pdbres:"+parr.size());

								if (parr.size() > 0) {
									status = "available";
								}
								boolean match = false;
								String pdbuid = null;
								int allowedDown = 0;
								
								if (StringUtils.equals(status, "available")) {
									for (int p = 0; p < parr.size(); p++) {
										try {
											JsonObject pdb = parr.get(p).getAsJsonObject();
											JsonObject pmetadata = pdb.getAsJsonObject("metadata");
											String name = pmetadata.get("name").getAsString();
											String uid = pmetadata.get("uid").getAsString();
											pdbuid = namespace+"|"+assetCluster+"|"+name+"|"+uid+"|PDB";
											
											JsonObject pstatus = pdb.getAsJsonObject("status");
											int curHealthy = pstatus.get("currentHealthy").getAsInt();
											int desHealthy = pstatus.get("desiredHealthy").getAsInt();
											allowedDown = curHealthy - desHealthy;
											
											JsonObject matchLabels = pdb.getAsJsonObject("spec").getAsJsonObject("selector").getAsJsonObject("matchLabels");
											int totalLabels = matchLabels.entrySet().size();
											int matchedLabels = 0;
											LOG.INFO(MAF.class, "MAF" + logNotes + ", Tess checkPodsByAsset get adb: " + asset + ">>>" + pip+">>>"+namespace+">>>"+assetCluster+">>>matchLabels:"+totalLabels);

											for (Map.Entry<String, com.google.gson.JsonElement> labelEntry : matchLabels.entrySet()) {
												String key = labelEntry.getKey();
												String value = labelEntry.getValue().getAsString();
												if (labelsJson.has(key) && StringUtils.equals(value, labelsJson.get(key).getAsString())) {
													matchedLabels++;
												} else {
													break;
												}
											}
											if (matchedLabels == totalLabels) {
												match = true;
												break;
											}
										} catch (Exception e) {
											LOG.ERROR(MAF.class, e, "Exception occurred while fetching PDBs for a pod on " + asset);
											continue;
										}
									}								
								}
								
								if (match) { //found PDB
									accumulator.putAllowedDownIfAbsent(pdbAllowedDown, pdbuid, allowedDown);
									accumulator.addToListMap(pdbTargetedDown, pdbuid, pip);
									
								} else { //use pre-defined rules to find app violations
									
									String asAttr = null;
									String asValue = null;
									if (annotations.has("applicationservice.cms.tess.io/resource-id")) {
										asAttr = "applicationservice.cms.tess.io/resource-id";
										asValue = annotations.get("applicationservice.cms.tess.io/resource-id").getAsString();
									} else if (annotations.has("apps.tess.io/application-service-name")) {
										asAttr = "apps.tess.io/application-service-name";
										asValue = annotations.get("apps.tess.io/application-service-name").getAsString();
									} else if (annotations.has("application.tess.io/name")) {
										asAttr = "application.tess.io/name";
										asValue = annotations.get("application.tess.io/name").getAsString();
									} 
									String targetedKey = namespace+"|"+assetCluster+"|"+asAttr+"|"+asValue+"|App";
									accumulator.addToListMap(appTargetedDown, targetedKey, pip);
									
									//------get total pods per ASattr|ASvalue Tess api
									String namespaceClusterKey = namespace+"|"+assetCluster;
									boolean scanNamespaceCluster = false;
									synchronized (coveredNamespaceClustersLock) {
										if (!coveredNamespaceClusters.contains(namespaceClusterKey)) {
											coveredNamespaceClusters.add(namespaceClusterKey);
											scanNamespaceCluster = true;
										}
									}
									LOG.INFO(MAF.class, "MAF" + logNotes + ", Tess checkPodsByAsset get adb: " + asset + ">>>" + pip+">>>"+namespace+">>>"+assetCluster+">>>scanNamespaceCluster:"+scanNamespaceCluster);

									if (scanNamespaceCluster) {
										LOG.INFO(MAF.class, "MAF" + logNotes + ", Tess getPodsByClusterAndNamespace api started for cluster " + assetCluster + ", namespace " + namespace);
										JsonArray podsarr = accumulator.getPodsByClusterAndNamespace(assetCluster, namespace);
										LOG.INFO(MAF.class, "MAF" + logNotes + ", Tess getPodsByClusterAndNamespace api completed for cluster " + assetCluster + ", namespace " + namespace);
										LOG.INFO(MAF.class, "MAF" + logNotes + ", Tess checkPodsByAsset get adb: " + asset + ">>>" + pip+">>>"+namespace+">>>"+assetCluster+">>>podsarr:"+podsarr.size());

										if (podsarr != null && podsarr.size() > 0) {
											final JsonArray namespacePods = podsarr;
											final String namespaceForTotal = namespace;
											final String assetClusterForTotal = assetCluster;
											final String assetForTotal = asset;
											LOG.INFO(MAF.class, "MAF" + logNotes + ", Tess getPodsByClusterAndNamespace get pods size: " + namespacePods.size());
											LOG.INFO(MAF.class, "MAF" + logNotes + ", Tess checkPodsByAsset get adb: " + asset + ">>>" + pip+">>>"+namespace+">>>"+assetCluster+">>>namespacePods:"+namespacePods.size());

											for (int j = 0; j < namespacePods.size(); j++) {
												final int namespacePodIndex = j;												
												namespacePodExecutorService.submit(new Callable<Void>() {
													@Override
													public Void call() throws Exception {
														try {
															//LOG.INFO(MAF.class, "MAF" + logNotes + ", Tess processPodsByClusterAndNamespace pod started: " + namespacePodIndex);
															JsonObject npod = namespacePods.get(namespacePodIndex).getAsJsonObject();
															JsonObject npmetadata = npod.getAsJsonObject("metadata");
															JsonObject npannotations = npmetadata.getAsJsonObject("annotations");
															String npAsAttr = null;
															String npAsValue = null;
															if (npannotations.has("applicationservice.cms.tess.io/resource-id")) {
																npAsAttr = "applicationservice.cms.tess.io/resource-id";
																npAsValue = npannotations.get("applicationservice.cms.tess.io/resource-id").getAsString();
															} else if (npannotations.has("apps.tess.io/application-service-name")) {
																npAsAttr = "apps.tess.io/application-service-name";
																npAsValue = npannotations.get("apps.tess.io/application-service-name").getAsString();
															} else if (npannotations.has("application.tess.io/name")) {
																npAsAttr = "application.tess.io/name";
																npAsValue = npannotations.get("application.tess.io/name").getAsString();
															}
															String atKey = namespaceForTotal+"|"+assetClusterForTotal+"|"+npAsAttr+"|"+npAsValue+"|App";
															accumulator.incrementCount(appTotal, atKey);
															//LOG.INFO(MAF.class, "MAF" + logNotes + ", Tess processPodsByClusterAndNamespace pod completed: " + namespacePodIndex);
														} catch (Exception e) {
															LOG.ERROR(MAF.class, e, "Exception occurred while counting namespace pod for " + namespaceForTotal + " on " + assetForTotal);
														}
														return null;
													}
												});
											}
										}
									}								
								}
							}
							long end = System.currentTimeMillis();
							LOG.INFO(MAF.class, "MAF" + logNotes + ", Tess checkPodsByAsset end: " + asset + ">>>" + pip+">>>"+(end-start)/1000L+" secs");
							
						} catch (Exception e) {
							LOG.ERROR(MAF.class, e, "Exception occurred while fetching one of the pods details for " + asset);
						}
						return null;
							}
						});
					}
				}
			}
						return null;
					}
				}));
			}
		} finally {
			boolean terminated = false;
			try {
				executorService.shutdown();
				terminated = executorService.awaitTermination(5, TimeUnit.MINUTES);
			} catch (Exception ignore) {
				// ignore
			}
			if (!terminated) {
				executorTimedOut[0] = true;
				try {
					executorService.shutdownNow();			
				} catch (Exception ignore) {
					// ignore
				}
				try {
					podExecutorService.shutdownNow();
				} catch (Exception ignore) {
					// ignore
				}
				try {
					namespacePodExecutorService.shutdownNow();
				} catch (Exception ignore) {
					// ignore
				}
			}else {
				try {
					podExecutorService.shutdown();
					if (!podExecutorService.awaitTermination(5, TimeUnit.MINUTES)) {
						podExecutorTimedOut[0] = true;
						podExecutorService.shutdownNow();
					}
				} catch (Exception ignore) {
					// ignore
				}
					try {
						namespacePodExecutorService.shutdown();
						if (!namespacePodExecutorService.awaitTermination(5, TimeUnit.MINUTES)) {
							namespacePodExecutorTimedOut[0] = true;
							namespacePodExecutorService.shutdownNow();
						}
					} catch (Exception ignore) {
						// ignore
					}
			}
		}
		if (executorTimedOut[0] || podExecutorTimedOut[0] || namespacePodExecutorTimedOut[0]) {
			LOG.ERROR(MAF.class, "Tess health check executor timed out>>>"+executorTimedOut[0]+","+podExecutorTimedOut[0]+","+namespacePodExecutorTimedOut[0]);
			sb.append("Tess health check timed out. ");
			hasViolation = true;
		}
		
		//--------Scan for ABD violations
		boolean hasAdbViolation = false;
		StringBuilder adbsb = new StringBuilder();
		for (Map.Entry<String, List<String>> entry : adbTargetedDown.entrySet()) {
			String key = entry.getKey();
			List<String> pips = entry.getValue();
			int targeted = pips.size();
			int allowed = adbAllowedDown.get(key);
			if (targeted > allowed) {
				adbsb.append(key + " targeted:" + targeted + " threshold:" + allowed + ", ");
				uplist.put(key+"|"+targeted+"|"+allowed, pips);
				hasAdbViolation = true;
			}
		}
		if (hasAdbViolation) {
			String adbsbs = adbsb.toString();
			sb.append("Violation detected for ADBs: [").append(adbsbs.substring(0, adbsbs.length()-2)).append("]. ");
		}
		
		//--------Scan for PBD violations
		boolean hasPdbViolation = false;
		StringBuilder pdbsb = new StringBuilder();
		for (Map.Entry<String, List<String>> entry : pdbTargetedDown.entrySet()) {
			String key = entry.getKey();
			List<String> pips = entry.getValue();
			int targeted = pips.size();
			int allowed = pdbAllowedDown.get(key);
			if (targeted > allowed) {
				pdbsb.append(key + " targeted:" + targeted + " threshold:" + allowed + ", ");
				uplist.put(key+"|"+targeted+"|"+allowed, pips);
				hasPdbViolation = true;
			}
		}
		if (hasPdbViolation) {
			String pdbsbs = pdbsb.toString();
			sb.append("Violation detected for PDBs: [").append(pdbsbs.substring(0, pdbsbs.length()-2)).append("]. ");
		}
		
		//--------Scan for App health violations
		for (Map.Entry<String, Integer> entry : appTotal.entrySet()) {
			String key = entry.getKey();
			int total = entry.getValue();
			try {			
				String[] nug = key.split("\\|");
				String namespace = nug[0];
				String cluster = nug[1];
				String asAttr = nug[2];
				String asValue = nug[3];
				
				int allowed = 0;
				String maxDownAllowed = null;
				HashMap<String, String> defaultRules = new HashMap<String, String>();
				
				//------calculate allowed down threshold based on DB rule queries
				defaultRules = MafDao.getDefaultRules();
				maxDownAllowed = MafDao.getMatchingRule(namespace, asAttr, asValue);
				
				if (StringUtils.isBlank(maxDownAllowed)) {
					if (total == 1) {
						maxDownAllowed = "0";
					} else if (total > 1 && total < 10) {
						maxDownAllowed = "1";
					} else if (total >= 10 && total <= 20) {
						maxDownAllowed = "2";
					} else if (total > 20) {
						maxDownAllowed = defaultRules.get(asAttr);
					}
				}			
				if (maxDownAllowed.contains("%")) {
					int allowedPercent = Integer.parseInt(maxDownAllowed.replace("%", ""));
					allowed = (allowedPercent*total)/100;
				} else {
					allowed = Integer.parseInt(maxDownAllowed);
				}			
				appAllowedDown.put(key, allowed);
				
			} catch (Exception e) {
				LOG.ERROR(MAF.class, e, "Exception while querying rules from DB");
			}
		}
		
		boolean hasAppViolation = false;
		StringBuilder appsb = new StringBuilder();
		for (Map.Entry<String, List<String>> entry : appTargetedDown.entrySet()) {
			String key = entry.getKey();
			List<String> pips = entry.getValue();
			int targeted = pips.size();
			if (appAllowedDown.containsKey(key)) {
				int allowed = appAllowedDown.get(key);
				if (targeted > allowed) {
					appsb.append(key + " targeted:" + targeted + " threshold:" + allowed + ", ");
					uplist.put(key+"|"+targeted+"|"+allowed, pips);
					hasAppViolation = true;
				}
			}
		}
		if (hasAppViolation) {
			String appsbs = appsb.toString();
			sb.append("Violation detected for Apps: [").append(appsbs.substring(0, appsbs.length()-2)).append("]. ");
		}
		
		//Show a warning msg if >33% of ufes app pods are targeted
		boolean hasUfesAppViolation = false;
		StringBuilder ufesappsb = new StringBuilder();
		for (Map.Entry<String, List<String>> entry : ufesAppTargetedDown.entrySet()) {
			String key = entry.getKey();
			List<String> pips = entry.getValue();
			int targeted = pips.size();
			ufesPodCount += targeted;
			int total = appTotal.get(key);
			int targetedPercent = Math.round(((float)targeted / (float)total) * 100);
			int allowedPercent = 33;
			int allowed = Math.round(((float)allowedPercent / 100) * (float)total);
			if (targetedPercent > allowedPercent) {
				ufesappsb.append(key + " targeted:" + targeted + " threshold:" + allowed + ", ");
				uplist.put(key+"|"+targeted+"|"+allowed, pips);
				hasUfesAppViolation = true;
			}
		}
		if (hasUfesAppViolation) {
			String appsbs = ufesappsb.toString();
			sb.append("Violation detected for UFES Apps: [").append(appsbs.substring(0, appsbs.length()-2)).append("]. Targeted >33% of the pool size, please contact DL-eBay-ufes-core-team for approval. ");
		}
		
		if (hasAdbViolation || hasPdbViolation || hasAppViolation || hasUfesAppViolation) {
			hasViolation = true;
		}
		return hasViolation;
	}
	
	public static boolean tessHealthMonitorsCheckPassed(List<String> live, List<String> flist) {
		
		if (live.size() <= 0) {
			return true;
		}
		
		HashMap<String,String> podComponentMap = new HashMap<String,String>();
		HashMap<String,List<String>> clusterNsComponentsMap = new HashMap<String,List<String>>();
		
		HashMap<String,PerformResponse> coveredADBs = new HashMap<String,PerformResponse>();
		HashMap<String,String> coveredPDBs = new HashMap<String,String>();
		
		for (String asset : live) {
			//get asset's cluster
			String cluster = null;
			try {
				TessComputeNode tci = TessClusterInfoDBAccess.getClusterByAsset(asset);
				cluster = tci.getCluster();
			} catch (Exception e) {
				LOG.ERROR(MAF.class, e, "Cluster is null for: " + asset);
				continue;
			}

			// fetch ADB-ENV based on cluster
			ADB_ENV adbEnv = TessGetAdbListRequest.ADB_ENV.FCP_PROD; // default for all other clusters such as 22 23 37 38 45 etc
			if (StringUtils.equals(cluster, "53") || StringUtils.equals(cluster, "90")) {
				adbEnv = TessGetAdbListRequest.ADB_ENV.FCP_PREDEV;
			} else if (StringUtils.equals(cluster, "32") || StringUtils.equals(cluster, "33")
					|| StringUtils.equals(cluster, "75") || StringUtils.equals(cluster, "130")
					|| StringUtils.equals(cluster, "140")) {
				adbEnv = TessGetAdbListRequest.ADB_ENV.FCP_DEV;
			} else if (StringUtils.equals(cluster, "11") || StringUtils.equals(cluster, "12")) {
				adbEnv = TessGetAdbListRequest.ADB_ENV.FCP_PREPROD;
			}
			
			TessGetPodRequest req = new TessGetPodRequest(asset);
			GetPodPerfromResponse resp = (GetPodPerfromResponse)req.perform();
			if (resp.getStatus()) {
				JsonObject res = resp.getGsonResult();
				JsonArray pods = res.getAsJsonArray("response");
				if (pods.size() > 0) {
					for (int i=0; i < pods.size(); i++) {
						try {
							JsonObject pod = pods.get(i).getAsJsonObject();
							JsonObject podMetadata = pod.getAsJsonObject("metadata");
							String namespace = podMetadata.get("namespace").getAsString();
							if (PaasContext.getSetProperty("maf.ignore.pod.namespaces").contains(namespace)) {
								continue;
							}
							JsonObject annotations = podMetadata.getAsJsonObject("annotations");
							JsonObject labelsJson = podMetadata.getAsJsonObject("labels");
							JsonObject status = pod.getAsJsonObject("status");
							String phase = status.get("phase").getAsString();
							if (StringUtils.equalsIgnoreCase(phase, "Running")) {
								String ip = status.get("podIP").getAsString();
								/*String fqdn = null;
								if (annotations.containsKey("naming.tess.io/assigned-fqdn")) {
									fqdn = annotations.getString("naming.tess.io/assigned-fqdn");
								}
								*/
								/*if (labelsJson.containsKey("componentName")) { //HM?
									String component = labelsJson.getString("componentName");
								}*/

								// check if the pod has ADB defined at cluster/global level
								// if ADB is not defined, fall back to PDB
								PerformResponse adbresp = null;
								if (coveredADBs.containsKey(adbEnv+"|"+namespace)) {
									adbresp = coveredADBs.get(adbEnv+"|"+namespace);
								} else {
									//------get ADBs Tess API
									TessGetAdbListRequest getListRequest = new TessGetAdbListRequest(adbEnv, namespace);   
									adbresp = getListRequest.perform();
									coveredADBs.put(adbEnv+"|"+namespace, adbresp);
								}
								boolean amatch = false;
								if (adbresp.getStatus()) {
									JSONObject adbres = adbresp.getResult();
									JSONArray adbs = adbres.getJSONArray("response");
									if (adbs.size() > 0) {
										for (int a=0; a < adbs.size(); a++) {
											try {
												JSONObject adb = adbs.getJSONObject(a);
												JSONObject ametadata = adb.getJSONObject("metadata");
												String name = ametadata.getString("name");
												String uid = ametadata.getString("uid");
												
												//get labels, type (cluster/global), dbname from spec
												String dbName = null;
												String dbType = null;
												JSONArray dbs = adb.getJSONObject("spec").getJSONArray("disruptionBudgets");
												for (int d=0; d < dbs.size(); d++) {
													JSONObject db = dbs.getJSONObject(d);
													dbName = db.getString("name");
													dbType = db.getString("type");
													
													JSONObject amatchLabels = db.getJSONObject("disruptionBudget").getJSONObject("selector").getJSONObject("matchLabels");									
													int totalLabels = amatchLabels.keySet().size();
													Iterator<String> keys = amatchLabels.keys();
													int matchedLabels = 0;
													
													while(keys.hasNext()){
														String key = keys.next();
														String value = amatchLabels.getString(key);
														if (labelsJson.has(key) && StringUtils.equals(value, labelsJson.get(key).getAsString())) {
															matchedLabels++;
														} else {
															break;
														}
													}
													if (matchedLabels == totalLabels) {
														boolean clusterMatch = false;
														if (StringUtils.equalsIgnoreCase(dbType, "Cluster")) {
															//get scopeIDs and see if this list contains asset's cluster
															@SuppressWarnings("unchecked")
															List<String> clusterList= (List<String>) db.get("scopeIDs");
															if (clusterList.contains(cluster)) {
																clusterMatch = true;
															}
														}
														if (StringUtils.equalsIgnoreCase(dbType, "Global") || clusterMatch) {
															JSONArray aHealthMonitors = db.getJSONObject("healthMonitorRefs").getJSONArray("healthMonitorRef");
															for (int hm=0; hm < aHealthMonitors.size(); hm++) {
																JSONObject ahm = aHealthMonitors.getJSONObject(hm);
																String cid = ahm.getString("id");
																if (StringUtils.equals(cid, cluster)) {
																	List<String> hmList= (List<String>) ahm.get("healthMonitors");
																	for (String m : hmList) {
																		//podComponentMap.put(ip, hmcomp); //more than 1 hmonitor for 1 pod?
																		String key = cluster+"|"+namespace;
																		if (clusterNsComponentsMap.containsKey(key)) {
																			List<String> val = clusterNsComponentsMap.get(key);
																			if (!val.contains(m)) {
																				val.add(m);
																			}
																			clusterNsComponentsMap.put(key, val);
																		} else {
																			List<String> val = new ArrayList<String>();
																			val.add(m);
																			clusterNsComponentsMap.put(key, val);
																		}
																	}
																	break;
																}
															}
															amatch = true;
															break;
														} else {
															continue;
														}
													}
												}
												if (amatch) {
													break;
												}
												
											} catch (Exception e) {
												LOG.ERROR(MAF.class, e, "Exception occurred while fetching ADBs for a pod on " + asset);
												continue;
											}
										}
									}
								}
								
								if (!amatch) {									
									//------get PDBs Tess API
									String pdbres = null;
									if (coveredPDBs.containsKey(cluster + "|" + namespace)) {
										pdbres = coveredPDBs.get(cluster + "|" + namespace);
									} else {
										// ------get PDBs Tess API
										pdbres = TessAccountService.getPDBByClusterAndNamespace(cluster, namespace);
										coveredPDBs.put(cluster + "|" + namespace, pdbres);
									}
									
									String pstatus = "unavailable";
									JSONArray parr = JSONArray.fromObject(pdbres);
									if (parr.size() > 0) {
										pstatus = "available";
									}
									boolean match = false;
									String hmcomp = null;
									
									if (StringUtils.equals(pstatus, "available")) {
										for (int p = 0; p < parr.size(); p++) {
											JSONObject pdb = parr.getJSONObject(p);
											JSONObject pmetadata = pdb.getJSONObject("metadata");
											String name = pmetadata.getString("name");
											JSONObject pannotations = pmetadata.getJSONObject("annotations");
											
											JSONObject matchLabels = pdb.getJSONObject("spec").getJSONObject("selector").getJSONObject("matchLabels");									
											int totalLabels = matchLabels.keySet().size();
											Iterator<String> keys = matchLabels.keys();
											int matchedLabels = 0;
											
											while(keys.hasNext()){
												String key = keys.next();
												String value = matchLabels.getString(key);
												if (labelsJson.has(key) && StringUtils.equals(value, labelsJson.get(key).getAsString())) {
													matchedLabels++;
												} else {
													break;
												}
											}
											if (matchedLabels == totalLabels) {
												match = true;
												if (pannotations.containsKey("health.tess.io/health-monitor")) {
													hmcomp = pannotations.getString("health.tess.io/health-monitor");
												}
												break;
											}
										}								
									}							
									if (match && StringUtils.isNotBlank(hmcomp)) { //found PDB and health monitor name
										podComponentMap.put(ip, hmcomp);
										String key = cluster+"|"+namespace;
										if (clusterNsComponentsMap.containsKey(key)) {
											List<String> val = clusterNsComponentsMap.get(key);
											if (!val.contains(hmcomp)) {
												val.add(hmcomp);
											}
											clusterNsComponentsMap.put(key, val);
										} else {
											List<String> val = new ArrayList<String>();
											val.add(hmcomp);
											clusterNsComponentsMap.put(key, val);
										}
									}								
								}
							}
						} catch (Exception e) {
							LOG.ERROR(MAF.class, e, "Exception occurred while fetching one of the pods details for " + asset);
							continue;
						}
					}
				}
			}
		}
		//Is <comp:<podslist>> map required?
		LOG.INFO(MAF.class, "For assets: " + live.toString() + " -> clusterNsComponentsMap: " + clusterNsComponentsMap.toString());
		//Run tess health monitor API for every cluster|namespace
		for (Map.Entry<String, List<String>> entry : clusterNsComponentsMap.entrySet()) {
			String key = entry.getKey();
			try {
				List<String> val = entry.getValue();
				String[] nug = key.split("\\|");
				String cluster = nug[0];
				String namespace = nug[1];
				
				String hmres =  TessAccountService.getHealthMonitorsByClusterAndNamespace(cluster, namespace);
				
				if (StringUtils.isBlank(hmres)) {
					LOG.INFO(MAF.class, "HM list result is null for: " + cluster + ", " + namespace);
					continue;
				}
				
				JSONArray carr = JSONArray.fromObject(hmres);
				if (carr.size() > 0) {
					for (int p = 0; p < carr.size(); p++) {
						try {
							JSONObject hm = carr.getJSONObject(p);
							JSONObject hmmeta = hm.getJSONObject("metadata");
							String ecomp = hmmeta.getString("name");
							
							if (val.contains(ecomp)) {
								JSONObject status = hm.getJSONObject("status");
								String ts = status.getString("lastProbeTimeStamp"); //2021-09-30T05:48:58Z
								String phase = status.getString("phase");
								boolean runrealtimecheck = false;
								boolean healthy = true;
								
								SimpleDateFormat utcFormat = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'");
								utcFormat.setTimeZone(TimeZone.getTimeZone("UTC"));
								Date date = utcFormat.parse(ts);
								Long diff = (System.currentTimeMillis() - date.getTime()) / 1000;
								if (diff <= 600) {
									if (!StringUtils.equalsIgnoreCase(phase, "Healthy")) {
										LOG.INFO(MAF.class, "Cached HM result is unhealthy for: " + key+"|"+ecomp);
										runrealtimecheck = true;
									} else {
										LOG.INFO(MAF.class, "Cached HM result is healthy for: " + key+"|"+ecomp);
									}
								} else {
									runrealtimecheck = true;
								}
								if (runrealtimecheck) {
									JSONObject spec = hm.getJSONObject("spec");
									String ekey = spec.getString("expectedPath").replace("$.", "");
									String eval = spec.getString("expectedValue");
									JSONObject apidetails = spec.getJSONObject("livenessProbe").getJSONObject("httpGet");
									String scheme = apidetails.getString("scheme").toLowerCase();
									String host = apidetails.getString("host");
									String path = apidetails.getString("path");
									String sval = ProctorManager.getInstance().tessHealthMonitor(scheme, host, path, ekey);
									LOG.INFO(MAF.class, "HM check expected value: " + eval + ", actual value: " + sval + " for: " + key+"|"+ecomp);
									if (!StringUtils.equals(eval, sval)) {
										LOG.INFO(MAF.class, "Real time HM check failed for: " + key+"|"+ecomp);
										healthy = false;
									} else {
										LOG.INFO(MAF.class, "Real time HM check succeeded for: " + key+"|"+ecomp);
									}
								}
								if (!healthy) {
									flist.add(key+"|"+ecomp);
								}
							} else {
								continue;
							}
						} catch (Exception e) {
							LOG.ERROR(MAF.class, e, "Exception occurred while checking health monitors for " + key);
							continue;
						}					
					}
				}
			} catch (Exception e) {
				LOG.ERROR(MAF.class, e, "Exception occurred while fetching health monitors for " + key);
				continue;
			}
		}
		if (flist.size() > 0) {
			LOG.INFO(MAF.class, "Failed health monitors list: " + flist.toString());
			return false;
		} else {
			return true;
		}
	}
	
	public static boolean storageHealthMonitorsCheckPassed(List<String> live, List<String> flist) {
		
		if (live.size() <= 0) {
			return true;
		}
		List<String> clist = new ArrayList<String>();
		for (String asset : live) {
			//get asset's cluster
			String cluster = null;
			String dedicated = null;
			try {
				TessComputeNode tci = TessClusterInfoDBAccess.getClusterByAsset(asset);
				cluster = tci.getCluster();
				dedicated = tci.getDedicated();
			} catch (Exception e) {
				LOG.ERROR(MAF.class, e, "Cluster is null for: " + asset);
				continue;
			}

			//get type of storage node
			if (StringUtils.equalsIgnoreCase(dedicated, "Nudata") || StringUtils.equalsIgnoreCase(dedicated, "NuKV") 
					|| StringUtils.equalsIgnoreCase(dedicated, "NuDocument") || StringUtils.equalsIgnoreCase(dedicated, "NuColumnar")) {
				if (!clist.contains(cluster)) {
					clist.add(cluster);
				}
			}
		}
		
		//Run tess health monitor API for every cluster|fixed namespace (for nudata set only)
		for (String cl : clist) {
			try {
				String hmres =  TessAccountService.getHealthMonitorsByClusterAndNamespace(cl, "monstor");		
				JSONArray carr = JSONArray.fromObject(hmres);
				if (carr.size() > 0) {
					for (int p = 0; p < carr.size(); p++) {
						JSONObject hm = carr.getJSONObject(p);
						JSONObject hmmeta = hm.getJSONObject("metadata");
						String ecomp = hmmeta.getString("name");
						if (StringUtils.equalsIgnoreCase(ecomp, "nudata-hm")) {
							JSONObject status = hm.getJSONObject("status");
							String ts = status.getString("lastProbeTimeStamp"); //2021-09-30T05:48:58Z
							String phase = status.getString("phase");
							boolean runrealtimecheck = false;
							boolean healthy = true;
							
							SimpleDateFormat utcFormat = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'");
							utcFormat.setTimeZone(TimeZone.getTimeZone("UTC"));
							Date date = utcFormat.parse(ts);
							Long diff = (System.currentTimeMillis() - date.getTime()) / 1000;
							if (diff <= 600) {
								if (!StringUtils.equalsIgnoreCase(phase, "Healthy")) {
									runrealtimecheck = true;
								}
							} else {
								runrealtimecheck = true;
							}
							if (runrealtimecheck) {
								JSONObject spec = hm.getJSONObject("spec");
								String ekey = spec.getString("expectedPath").replace("$.", "");
								String eval = spec.getString("expectedValue");
								JSONObject apidetails = spec.getJSONObject("livenessProbe").getJSONObject("httpGet");
								String scheme = apidetails.getString("scheme").toLowerCase();
								String host = apidetails.getString("host");
								String path = apidetails.getString("path");
								String sval = ProctorManager.getInstance().tessHealthMonitor(scheme, host, path, ekey);
								if (!StringUtils.equals(eval, sval)) {
									healthy = false;
								}
							}
							if (!healthy) {
								flist.add(cl+"|monstor|"+ecomp);
							}
						} else {
							continue;
						}
					}
				}
			} catch (Exception e) {
				LOG.ERROR(MAF.class, e, "Exception occurred while fetching health monitors for " + cl+"|monstor");
				continue;
			}
		}
		
		if (flist.size() > 0) {
			LOG.INFO(MAF.class, "Failed health monitors list: " + flist.toString());
			return false;
		} else {
			return true;
		}
	}
	
	/**
	 * Schedule peripheral maintenance.
	 *
	 * @param source The target type provided by user
	 * @param target The target provided by user
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request
	 * @param uriInfo
	 * @param mainttype Form parameter: mainttype
	 * @param bios Form parameter: bios
	 * @param bmc Form parameter: bmc
	 * @param estimate Form parameter: estimate
	 * @param hasFaultyLoms Form parameter: hasfaultyloms
	 * @param action Form parameter: raction
	 * @param rstart Form parameter: rstart
	 * @param ndate Form parameter: ndate
	 * @param nhour Form parameter: nhour
	 * @param nmin Form parameter: nmin
	 * @param nduration Form parameter: nduration
	 * @param ncontact Form parameter: ncontact
	 * @param sdate Form parameter: date
	 * @param shour Form parameter: hour
	 * @param smin Form parameter: min
	 * @param sduration Form parameter: duration
	 * @param scontact Form parameter: contact
	 * @param skippools Form parameter: skippools
	 * @param refcr Form parameter: refcr
	 * @param shutdownOption Form parameter: rshutdown
	 * @param drainOption Form parameter: rdrain
	 * @param hasDintApproval Form parameter: hasdintapproval
	 * @param hasHmApproval Form parameter: hashmapproval
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@POST
	@Path("scheduleperipheral")
	@Produces("application/json")
	public Response schedulePeripheral(
			@FormParam("mainttype") String mainttype,
			@FormParam("bios") String bios,
			@FormParam("bmc") String bmc,
			@FormParam("source") String source,
			@FormParam("target") String target,
			@FormParam("estimate") String estimate,
			@FormParam("hasfaultyloms") String hasFaultyLoms,
			@FormParam("raction") String action,
			@FormParam("rstart") String rstart,
			@FormParam("ndate") String ndate,
			@FormParam("nhour") String nhour,
			@FormParam("nmin") String nmin,
			@FormParam("nduration") String nduration,
			@FormParam("ncontact") String ncontact,
			@FormParam("date") String sdate,
			@FormParam("hour") String shour,
			@FormParam("min") String smin,
			@FormParam("duration") String sduration,
			@FormParam("contact") String scontact,
			@FormParam("skippools") String skippools,
			@FormParam("refcr") String refcr,
			@FormParam("rshutdown") String shutdownOption,
			@FormParam("rdrain") String drainOption,
			@FormParam("hasdintapproval") String hasDintApproval,
			@FormParam("hashmapproval") String hasHmApproval,
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers,
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		EntityResponse r = new EntityResponse("schedule" + mainttype, "schedule" + mainttype, uriInfo, headers, request);
		try {

			String user = r.getUser();
			LOG.INFO(MAF.class, "MAF user: " + user + ", source: " + source + ", target: " + target + ", scheduling started");
			if(StringUtils.isNotBlank(hasDintApproval)) {
				LOG.INFO(MAF.class, "MAF user: " + user + ", source: " + source + ", target: " + target + ", confirmed receiving approval from DINT team");
			}
			if(StringUtils.isNotBlank(hasHmApproval)) {
				LOG.INFO(MAF.class, "MAF user: " + user + ", source: " + source + ", target: " + target + ", confirmed receiving approval from Hadoop-Services team");
			}
			String hosts = null;
			String description = null;
			String subtype = null;
			String id = null;
			String[] chassislist = null;
			if (StringUtils.isBlank(action)) {
				action = "schedule";
			}

			if (StringUtils.equalsIgnoreCase(source, "rack")) {
				description = "Rack: " + target.trim();
				subtype = "Rack";
				id = target.trim();
				String[] racklist = target.trim().split("[\\s,]+");
				for (String rack: racklist) {
					String cmsquery = "Rack[@resourceId=\"" + rack + "\"].assets[@assetType=\"Server\"]{@resourceId}";
					String rhosts = StateServer.getInstance().getRackAssets(cmsquery);
					if (StringUtils.isBlank(hosts)) {
						hosts = rhosts;
					} else {
						hosts = hosts + ", " + rhosts;
					}
				}
			} else if (StringUtils.equalsIgnoreCase(source, "parenttag")) {
				description = "Chassis: " + target.trim();
				subtype = "Chassis";
				id = "Parent Tag " + target.trim();
				chassislist = target.trim().split("[\\s,]+");
				for (String chassis: chassislist) {
					String cmsquery = "Asset[@parentTag=\"" + chassis + "\"]{@resourceId}";
					String chosts = StateServer.getInstance().getChassisAssets(cmsquery);
					if (StringUtils.isBlank(hosts)) {
						hosts = chosts;
					} else {
						hosts = hosts + ", " + chosts;
					}
				}
			} else if (StringUtils.equalsIgnoreCase(source, "switch")) {
				description = "Switch: " + target.trim();
				subtype = "Switch";
				id = "Switch " + target.trim();
				String[] switchlist = target.trim().split("[\\s,]+");
				for (String iswitch: switchlist) {
					String cmsquery = "NetworkDevice[@switchLabel=\"" + iswitch + "\"].networkPorts.port!NetworkController.networkControllers!AssetServer.asset{@resourceId}";
					String shosts = StateServer.getInstance().getChassisAssets(cmsquery);
					if (StringUtils.isBlank(hosts)) {
						hosts = shosts;
					} else {
						hosts = hosts + ", " + shosts;
					}
				}
			} else if (StringUtils.equalsIgnoreCase(source, "asset")) {
				description = "Asset: " + target.trim();
				subtype = "Asset";
				id = target.trim();
				hosts = target.trim();
			}

			String date = null;
			String hour = null;
			String min = null;
			String duration = null;
			String contact = null;

			long startMsec = 0;
			String eStart = null;
			String eEnd = null;
			SimpleDateFormat formatter = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
			String start = null;

			if (StringUtils.equalsIgnoreCase(action, "schedule")) {
				duration = sduration;
				contact = scontact;
				if (StringUtils.equals(rstart, "now")) {
					Calendar c = Calendar.getInstance();
					c.set(Calendar.SECOND, 0);
					c.set(Calendar.MILLISECOND, 0);
					int mod = c.get(Calendar.MINUTE) % 10;
					c.add(Calendar.MINUTE, 10-mod); //if (tessLive.size() > 0 || 10-mod < 3/4m) { change to (20-mod)}
					startMsec = c.getTimeInMillis();
					String cstart = new java.sql.Timestamp(startMsec).toString();
					start = cstart.substring(0, cstart.lastIndexOf("."));
				} else {
					date = sdate;
					hour = shour;
					min = smin;
					if(StringUtils.isNotBlank(date) && StringUtils.isNotBlank(hour) && StringUtils.isNotBlank(min)) {
						start = date + " " + hour + ":" + min + ":00";
						startMsec = formatter.parse(start).getTime();
					}
				}
			} else if (StringUtils.equalsIgnoreCase(action, "notify")) {
				date = ndate;
				hour = nhour;
				min = nmin;
				duration = nduration;
				contact = ncontact;
				if(StringUtils.isNotBlank(date) && StringUtils.isNotBlank(hour) && StringUtils.isNotBlank(min)) {
					start = date + " " + hour + ":" + min + ":00";
					startMsec = formatter.parse(start).getTime();
				}
			}

			long durationMsec = Integer.parseInt(duration) * 60 * 1000;
			long endMsec = startMsec + durationMsec;
			eStart = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date(startMsec));
			eEnd = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date(endMsec));

			PeripheralScheduleResult scheduleResult = schedulePeripheralCore(user, source, target, action, mainttype,
					bios, bmc, estimate, hasFaultyLoms, shutdownOption, drainOption, duration, contact, skippools,
					refcr, hosts, description, subtype, id, startMsec, eStart, eEnd);
			if (scheduleResult.timedOut) {
				r.getStatus().setStatusCode(PaasStatus.ERROR);
				r.getStatus().setMessage(scheduleResult.message);
				return r.finish(output, callback, "/dashboard/maf/result.jsp");
			}

			EntityResult result = new EntityResult();
			r.getStatus().setStatusCode(PaasStatus.OK);
			if (StringUtils.equalsIgnoreCase(action, "schedule")) {
				Entity pdetails = new Entity(Entity.MAF_SERVICE, mainttype + " Maintenance", description);
				pdetails.set("jobid", scheduleResult.jobid);
				result.setResult(pdetails);
			} else if (StringUtils.equalsIgnoreCase(action, "notify")) {
				Entity pdetails = new Entity(Entity.MAF_SERVICE, mainttype + " Maintenance", target);
				result.setResult(pdetails);
			}
			r.setResult(result);
			r.getStatus().setMessage(scheduleResult.message);
			LOG.INFO(MAF.class, "MAF user: " + user + ", source: " + source + ", target: " + target + ", scheduling completed");

		} catch (Exception e) {
			LOG.ERROR(this, e, "Exception while scheduling " + mainttype + " maintenance: "+ uriInfo.getPath());
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.getStatus().setMessage("Failed to schedule.");
			return r.finish(output, callback, "/dashboard/maf/result.jsp", e);
		}

		return r.finish(output, callback, "/dashboard/maf/result.jsp");
	}

	private static final class PeripheralScheduleResult {
		private boolean timedOut;
		private String message;
		private String jobid;
	}

	private PeripheralScheduleResult schedulePeripheralCore(String user, String source, String target, String action,
			String mainttype, String bios, String bmc, String estimate, String hasFaultyLoms,
			String shutdownOption, String drainOption, String duration, String contact, String skippools,
			String refcr, String hosts, String description, String subtype, String id, long startMsec,
			String eStart, String eEnd) throws Exception {

		PeripheralScheduleResult scheduleResult = new PeripheralScheduleResult();
		HashMap<String,Entity> eList = new HashMap<String,Entity>();
		Map<String, Entity> eListSync = Collections.synchronizedMap(eList);
		List<String> totalLive = Collections.synchronizedList(new ArrayList<String>());
		List<String> totalWarmcache = Collections.synchronizedList(new ArrayList<String>());
		List<String> zoomFqdns = Collections.synchronizedList(new ArrayList<String>());
		List<String> zoomLive = Collections.synchronizedList(new ArrayList<String>());
		List<String> zoomWarmcache = Collections.synchronizedList(new ArrayList<String>());
		List<String> cassiniFqdns = Collections.synchronizedList(new ArrayList<String>());
		List<String> cassiniLive = Collections.synchronizedList(new ArrayList<String>());
		List<String> cassiniWarmcache = Collections.synchronizedList(new ArrayList<String>());
		List<String> hadoopFqdns = Collections.synchronizedList(new ArrayList<String>());
		List<String> hadoopLive = Collections.synchronizedList(new ArrayList<String>());
		List<String> hadoopWarmcache = Collections.synchronizedList(new ArrayList<String>());
		List<String> c3Fqdns = Collections.synchronizedList(new ArrayList<String>());
		List<String> c3Live = Collections.synchronizedList(new ArrayList<String>());
		List<String> c3Warmcache = Collections.synchronizedList(new ArrayList<String>());
		List<String> tessFqdns = Collections.synchronizedList(new ArrayList<String>());
		List<String> tessLive = Collections.synchronizedList(new ArrayList<String>());
		List<String> tessWarmcache = Collections.synchronizedList(new ArrayList<String>());
		List<String> storageFqdns = Collections.synchronizedList(new ArrayList<String>());
		List<String> storageLive = Collections.synchronizedList(new ArrayList<String>());
		List<String> storageWarmcache = Collections.synchronizedList(new ArrayList<String>());
		HashMap<String,String> fqdnEnvMap = new HashMap<String,String>();
		HashMap<String,List<String>> unsupportedRR = new HashMap<String,List<String>>();
		String unsupportedRRMsg = "";
		List<String> tessMasters = Collections.synchronizedList(new ArrayList<String>());
		final HashMap<String,PerformResponse> assetMetadataMap = new HashMap<String,PerformResponse>();
		final HashMap<String,PerformResponse> assetPodsMap = new HashMap<String,PerformResponse>();
		final ConcurrentHashMap<String, Object> assetMetadataLockMap = new ConcurrentHashMap<String, Object>();
		final ConcurrentHashMap<String, Object> assetPodsLockMap = new ConcurrentHashMap<String, Object>();

		String[] hlist = hosts.split("[\\s,]+");
		String rasset = (hlist != null && hlist.length > 0) ? hlist[hlist.length - 1] : null;
		final boolean[] executorTimedOut = new boolean[] { false };
		ExecutorService executorService = PaasContext.newFixedThreadPool(100, 3000);
		List<Future<Void>> futures = new ArrayList<Future<Void>>();
		try {
			for (final String assetid : hlist) {
				futures.add(executorService.submit(new Callable<Void>() {
					@Override
					public Void call() throws Exception {
						try {
							String rack = StateServer.getInstance().getRack(assetid, SOURCE.DEFAULT);
							EntityResult result = StateServer.getInstance().asset(rack, assetid, StateServer.SOURCE.DEFAULT);
							Entity asset = result.getSingle();
							String rr = asset.get(StateConstants.RESERVED_RESOURCE);
							String owner = asset.get(StateConstants.OWNER);
							EntityResult noderesult = StateServer.getInstance().nodeServerLogicalOnAsset(assetid, StateServer.SOURCE.DEFAULT);
							String fqdn = null;
							String computeType = "Warmcache";
							String az = null;
							if (noderesult != null && noderesult.getTotalNum() == 1) {
								if (!(StringUtils.equalsIgnoreCase(rr, "RR-OpenStratus") || StringUtils.equalsIgnoreCase(rr, "RR-Hadoop")
										|| StringUtils.equalsIgnoreCase(rr, "RR-Cassini") || StringUtils.equalsIgnoreCase(rr, "RR-TessIO") || StringUtils.equalsIgnoreCase(rr, "RR-TessIO-ISO")
										|| StringUtils.equalsIgnoreCase(rr, "RR-NuData") || StringUtils.equalsIgnoreCase(rr, "RR-Pronto") || StringUtils.equalsIgnoreCase(rr, "RR-VectorDB") || StringUtils.equalsIgnoreCase(rr, "RR-NuSQL")
										|| StringUtils.equalsIgnoreCase(rr, "RR-Media") || StringUtils.equalsIgnoreCase(rr, "RR-SDS")
										|| StringUtils.equalsIgnoreCase(rr, "RR-AI-superpod") || StringUtils.equalsIgnoreCase(rr, "RR-CDTRW")
										|| StringUtils.equalsIgnoreCase(rr, "RR-Media-on-Edge")
										|| StringUtils.equalsIgnoreCase(rr, "RR-Eval") || StringUtils.equalsIgnoreCase(rr, "RR-Zoom")
										|| StringUtils.equalsIgnoreCase(rr, "RR-Storage") || StringUtils.equalsIgnoreCase(rr, "RR-TBZCloud")
										|| StringUtils.equalsIgnoreCase(rr, "RR-AI-eBay") || StringUtils.equalsIgnoreCase(rr, "RR-SLB"))) {
									synchronized (unsupportedRR) {
										if (unsupportedRR.containsKey(rr)) {
											List<String> rrAssets = unsupportedRR.get(rr);
											rrAssets.add(assetid);
											unsupportedRR.put(rr, rrAssets);
										} else {
											List<String> rrAssets = new ArrayList<String>();
											rrAssets.add(assetid);
											unsupportedRR.put(rr, rrAssets);
										}
									}
									return null;
								}

								Entity nodeServer = noderesult.getFirst();
								fqdn = nodeServer.get("fqdn");
								if (StringUtils.isBlank(fqdn)) {
									return null;
								}
								totalLive.add(assetid);
								String env = StateServer.getInstance().getEnvLabel(fqdn);
								if ((StringUtils.equalsIgnoreCase(rr, "RR-TessIO") || StringUtils.equalsIgnoreCase(rr, "RR-TessIO-ISO") || StringUtils.equalsIgnoreCase(rr, "RR-OpenStratus")
										|| StringUtils.equalsIgnoreCase(rr, "RR-NuData") || StringUtils.equalsIgnoreCase(rr, "RR-Pronto") || StringUtils.equalsIgnoreCase(rr, "RR-VectorDB") || StringUtils.equalsIgnoreCase(rr, "RR-NuSQL")
										|| StringUtils.equalsIgnoreCase(rr, "RR-Media") || StringUtils.equalsIgnoreCase(rr, "RR-SDS")
										|| StringUtils.equalsIgnoreCase(rr, "RR-AI-eBay")
										|| StringUtils.equalsIgnoreCase(rr, "RR-AI-superpod") || StringUtils.equalsIgnoreCase(rr, "RR-CDTRW")
										|| StringUtils.equalsIgnoreCase(rr, "RR-Media-on-Edge")
										|| StringUtils.equalsIgnoreCase(rr, "RR-Eval") || StringUtils.equalsIgnoreCase(rr, "RR-Storage")
										|| StringUtils.equalsIgnoreCase(rr, "RR-Hadoop") || StringUtils.equalsIgnoreCase(rr, "RR-Zoom")
										|| StringUtils.equalsIgnoreCase(rr, "RR-TBZCloud") || StringUtils.equalsIgnoreCase(rr, "RR-SLB"))
										&& StringUtils.startsWithIgnoreCase(env, "tess")) {
									computeType = "TessNode";
								} else {
									computeType = nodeServer.get(StateConstants.COMPUTETYPE);
									if (StringUtils.equals(computeType, "C3hypervisor")) {
										computeType = "C3Hypervisor";
										az = StateServer.getInstance().getHypervisorAZ(fqdn);
									} else {
										computeType = "Baremetal";
									}
								}

								if (StringUtils.equalsIgnoreCase(computeType, "TessNode")) {
									String dedicated = null;
									try {
										TessComputeNode tci = TessClusterInfoDBAccess.getClusterByAsset(assetid);
										dedicated = tci.getDedicated();
									} catch (Exception e) {
										LOG.ERROR(MAF.class, e, "Dedicated is null for: " + assetid);
										try {
											PerformResponse resp = getCachedTessMetadataResponse(assetid, assetMetadataMap,
													assetMetadataLockMap, " schedulePeripheralCore");
											if (resp.getStatus()) {
												JsonObject res = resp.getGsonResult();
												JsonObject metadata = res.getAsJsonObject("response").getAsJsonObject("labels");
												dedicated = metadata.get("dedicated").getAsString();
											} else {
												LOG.ERROR(MAF.this, "GetMetadata request failed for " + assetid + ", response: " + resp.getResult());
											}
										} catch (Exception ex) {
											LOG.ERROR(MAF.this, ex, "Exception occurred while fetching Tess metadata for " + assetid);
										}
									}
									if (StringUtils.equalsIgnoreCase(dedicated, "hadoop") || StringUtils.equalsIgnoreCase(dedicated, "tokenization")) {
										hadoopLive.add(assetid);
										hadoopFqdns.add(fqdn);
										computeType = "Baremetal";
									} else {
										tessLive.add(assetid);
										tessFqdns.add(fqdn);
									}
								} else if (StringUtils.equalsIgnoreCase(computeType, "C3Hypervisor")) {
									c3Live.add(assetid);
									c3Fqdns.add(fqdn);
								} else if (StringUtils.equalsIgnoreCase(computeType, "Baremetal")) {
									if (StringUtils.equalsIgnoreCase(rr, "RR-Zoom")) {
										zoomLive.add(assetid);
										zoomFqdns.add(fqdn);
									} else if (StringUtils.equalsIgnoreCase(rr, "RR-Storage")) {
										storageLive.add(assetid);
										storageFqdns.add(fqdn);
									} else if (StringUtils.equalsIgnoreCase(rr, "RR-Hadoop")) {
										hadoopLive.add(assetid);
										hadoopFqdns.add(fqdn);
									} else if (StringUtils.equalsIgnoreCase(rr, "RR-Cassini")) {
										cassiniLive.add(assetid);
										cassiniFqdns.add(fqdn);
									} else if (StringUtils.equalsIgnoreCase(rr, "RR-OpenStratus") || StringUtils.equalsIgnoreCase(rr, "RR-TessIO") || StringUtils.equalsIgnoreCase(rr, "RR-TessIO-ISO")
											|| StringUtils.equalsIgnoreCase(rr, "RR-NuData") || StringUtils.equalsIgnoreCase(rr, "RR-Pronto") || StringUtils.equalsIgnoreCase(rr, "RR-VectorDB") || StringUtils.equalsIgnoreCase(rr, "RR-NuSQL")
											|| StringUtils.equalsIgnoreCase(rr, "RR-AI-superpod") || StringUtils.equalsIgnoreCase(rr, "RR-CDTRW")
											|| StringUtils.equalsIgnoreCase(rr, "RR-Media-on-Edge")
											|| StringUtils.equalsIgnoreCase(rr, "RR-Media") || StringUtils.equalsIgnoreCase(rr, "RR-SDS") || StringUtils.equalsIgnoreCase(rr, "RR-AI-eBay")
											|| StringUtils.equalsIgnoreCase(rr, "RR-Eval") || StringUtils.equalsIgnoreCase(rr, "RR-TBZCloud") || StringUtils.equalsIgnoreCase(rr, "RR-SLB")) {
										c3Live.add(assetid);
										c3Fqdns.add(fqdn);
									}
								}
							} else {
								totalWarmcache.add(assetid);
								if (StringUtils.equalsIgnoreCase(rr, "RR-Zoom")) {
									zoomWarmcache.add(assetid);
								} else if (StringUtils.equalsIgnoreCase(rr, "RR-Storage")) {
									storageWarmcache.add(assetid);
								} else if (StringUtils.equalsIgnoreCase(rr, "RR-Hadoop")) {
									hadoopWarmcache.add(assetid);
								} else if (StringUtils.equalsIgnoreCase(rr, "RR-Cassini")) {
									cassiniWarmcache.add(assetid);
								} else if (StringUtils.equalsIgnoreCase(rr, "RR-OpenStratus") && !StringUtils.equalsIgnoreCase(owner, StateConstants.MANAGEDBY_Tess)) {
									c3Warmcache.add(assetid);
								} else if (StringUtils.equalsIgnoreCase(rr, "RR-TessIO") || StringUtils.equalsIgnoreCase(rr, "RR-TessIO-ISO") || StringUtils.equalsIgnoreCase(rr, "RR-TBZCloud")
										|| StringUtils.equalsIgnoreCase(rr, "RR-NuData") || StringUtils.equalsIgnoreCase(rr, "RR-Pronto") || StringUtils.equalsIgnoreCase(rr, "RR-VectorDB") || StringUtils.equalsIgnoreCase(rr, "RR-NuSQL")
										|| StringUtils.equalsIgnoreCase(rr, "RR-Media") || StringUtils.equalsIgnoreCase(rr, "RR-SDS")
										|| StringUtils.equalsIgnoreCase(rr, "RR-AI-superpod") || StringUtils.equalsIgnoreCase(rr, "RR-CDTRW")
										|| StringUtils.equalsIgnoreCase(rr, "RR-Media-on-Edge")
										|| StringUtils.equalsIgnoreCase(rr, "RR-AI-eBay") || StringUtils.equalsIgnoreCase(rr, "RR-SLB")) {
									tessWarmcache.add(assetid);
								} else {
									if (StringUtils.equalsIgnoreCase(owner, StateConstants.MANAGEDBY_Tess)) {
										tessWarmcache.add(assetid);
									} else {
										LOG.INFO(MAF.this, "Skipping health check on warmcache asset: " + asset + ", RR: " + rr + ", owner: " + owner);
									}
								}
							}

							Entity easset = new Entity(Entity.MAF_SERVICE, "dbrecord", assetid);
							easset.set("fqdn", fqdn);
							easset.set("rr", rr);
							easset.set("owner", owner);
							easset.set("ctype", computeType);
							easset.set("az", az);
							eListSync.put(assetid, easset);
						} catch (Throwable t) {
							LOG.ERROR(MAF.this, t, "Failure processing asset for MAF scheduling: " + assetid);
						}
						return null;
					}
				}));
			}

		} finally {
			boolean terminated = false;
			try {
				executorService.shutdown();
				terminated = executorService.awaitTermination(2, TimeUnit.MINUTES);
			} catch (Exception ignore) {
				// ignore
			}
			if (!terminated) {
				executorTimedOut[0] = true;
			}
		}
		if (executorTimedOut[0]) {
			LOG.ERROR(MAF.class, "schedulePeripheral asset executor timed out");
			scheduleResult.timedOut = true;
			scheduleResult.message = "Scheduling timed out. Please retry.";
			return scheduleResult;
		}
		if (unsupportedRR.size() > 0) {
			unsupportedRRMsg = "Skipped assets from unsupported RRs: " + unsupportedRR.toString() + ". ";
		}

		if (StringUtils.equalsIgnoreCase(action, "schedule")) {
			boolean schedule = true;
			String msg = "";

			if (StringUtils.equalsIgnoreCase(mainttype, "Peripheral") && StringUtils.equalsIgnoreCase(source, "switch")
					&& StringUtils.equalsIgnoreCase(shutdownOption, "shutdownall") && StringUtils.equalsIgnoreCase(hasFaultyLoms, "true")) {
				schedule = false;
				msg = "Cannot schedule with shutdown option as the switch has assets with faulty LOMs. Please open a ticket to fix LOMs or schedule without shutdown option.";
			}

			String command = "";
			if (StringUtils.equalsIgnoreCase(mainttype, "Firmware")) {
				String biosUrl = null;
				String bmcUrl = null;
				if (StringUtils.equalsIgnoreCase(bios, "true")) {
					Entity skuEntity = StateServer.getInstance().skuConfigDetailOnAsset(rasset, "BIOS");
					if (skuEntity != null) {
						JSONObject config = JSONObject.fromObject(skuEntity.get("configurationDetails").toString());
						biosUrl = config.getJSONObject("firmwareVersion").getString("upgrade_script");
						command = biosUrl;
					}
				}
				if (StringUtils.equalsIgnoreCase(bmc, "true")) {
					Entity skuEntity = StateServer.getInstance().skuConfigDetailOnAsset(rasset, "BMC");
					if (skuEntity != null) {
						JSONObject config = JSONObject.fromObject(skuEntity.get("configurationDetails").toString());
						bmcUrl = config.getJSONObject("firmwareVersion").getString("upgrade_script");
						if (StringUtils.isBlank(command)) {
							command = bmcUrl;
						} else {
							command = command + "," + bmcUrl;
						}
					}
				}
			}

			String profileid = null;
			String jobid = null;
			String decomType = null;
			String soption = null;
			String drainType = null;
			String mname = null;
			HashMap<String, String> assetTessJiras = new HashMap<String, String>();

			if (schedule) {
				Date selected = new Date(startMsec);
				if (StringUtils.isNotBlank(estimate)) {
					long estimatedMsec = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").parse(estimate).getTime();
					Date estimated = new Date(estimatedMsec);
					if (selected.before(estimated)) {
						schedule = false;
						msg = "The selected start time is before the estimated decom completion time: " + estimate + ". Skipped scheduling.";
					}
				}
			}
			if (schedule) {
				int slotHostCount = MafDao.getHostsScheduledAt(eStart);
				if (slotHostCount >= 200) {
					schedule = false;
					msg = "There are already 200 or more hosts scheduled for the start time you selected. Please select a different time slot.";
				}
			}
			if (schedule && tessLive.size() > 0) {
				List<PayloadRecord> assetsInMaint = new ArrayList<PayloadRecord>();
				try {
					String assets = "";
					for (String assetid : tessLive) {
						assets += ("'" + assetid + "',");
					}
					if (assets.length() > 0) {
						assets = assets.substring(0, assets.length() - 1);
					}
					String sql = "select assetid from reparo_maf_nodes n where status in ('inprogress','paused','scheduled','validated') and assetid in (" + assets + ");";
					assetsInMaint = DBAccess.query(PayloadRecord.class, sql);
					LOG.INFO(MAF.class, "MAF user: " + user + ", source: " + source + ", target: " + target + ", get AssetsInMaintenance success>>>" + sql);
				} catch (Exception e) {
					LOG.ERROR(MAF.class, e, "MAF user: " + user + ", source: " + source + ", target: " + target + ", get AssetsInMaintenance failed");
				}

				List<String> skip = new ArrayList<String>();
				for (PayloadRecord asset : assetsInMaint) {
					skip.add(asset.getAssetid());
				}

				if (skip.size() > 0) {
					schedule = false;
					msg = "Tess assets: " + skip.toString() + " are already scheduled for maintenance. Please schedule later.";
				}
			}
			if (schedule) {
				if (hadoopLive.size() > 0) {
					if (Integer.parseInt(duration) <= 30) {
						if (hadoopLive.size() < 96) {
							decomType = "fulldecom";
						} else {
							decomType = "fulldecom";
						}
					} else {
						decomType = "fulldecom";
					}
				}
				if (StringUtils.equalsIgnoreCase(drainOption, "drain")) {
					drainType = "drain";
				}
				String cmnd = null;
				if (StringUtils.equalsIgnoreCase(mainttype, "Peripheral")) {
					mname = "Peripheral Maintenance";
					soption = shutdownOption;
				} else if (StringUtils.equalsIgnoreCase(mainttype, "Firmware")) {
					mname = "Firmware Maintenance";
					cmnd = command;
				} else if (StringUtils.equalsIgnoreCase(mainttype, "Hardware")) {
					mname = "Hardware Maintenance";
				}
				LOG.INFO(this, "maf start to create profile with cmnd>>>"+cmnd+",mname>>>"+mname+",hosts>>>"+hosts);
				profileid = MafDao.createProfile(null, cmnd, mname, "hostlist", null, hosts, null, user);
				LOG.INFO(this, "maf created profile>>>"+profileid+" with cmnd>>>"+cmnd+",mname>>>"+mname+",hosts>>>"+hosts);
				jobid = MafDao.createJob(profileid, mname, description, user, skippools, soption, decomType, refcr, drainType, null);
			}
			if (schedule && hadoopLive.size() > 0) {
				DelosManager delos = DelosManager.getInstance();
				if (StringUtils.equalsIgnoreCase(decomType, "fulldecom")) {
					String[] assetArr = hadoopLive.toArray(new String[hadoopLive.size()]);
					Entity dres = delos.execute("decom", jobid, user, mname, assetArr);
					if (!(dres.contains("success") && StringUtils.equalsIgnoreCase(dres.get("success"), "true"))) {
						schedule = false;
						msg = "Hadoop decom request failed: " + (dres.contains("message") ? dres.get("message") : "") + ". Skipped scheduling.";
					}
				}
			}

			if (schedule && tessLive.size() > 0) {
				List<String> cordoned = Collections.synchronizedList(new ArrayList<String>());
				Map<String,String> cordonedByMaf = Collections.synchronizedMap(new HashMap<String,String>());
				List<String> cordonedByOthers = Collections.synchronizedList(new ArrayList<String>());
				List<String> cordonQueryErrors = Collections.synchronizedList(new ArrayList<String>());
				ExecutorService cordonExecutorService = PaasContext.newFixedThreadPool(100, 3000);
				List<Future<Void>> cordonFutures = new ArrayList<Future<Void>>();
				try {
					for (final String assetid : tessLive) {
						cordonFutures.add(cordonExecutorService.submit(new Callable<Void>() {
							@Override
							public Void call() throws Exception {
								try {
									LOG.INFO(MAF.class, "MAF user: " + user + ", source: " + source + ", target: " + target + ", Tess getmetadata api started for " + assetid);
									PerformResponse resp = getCachedTessMetadataResponse(assetid, assetMetadataMap,
											assetMetadataLockMap, " schedulePeripheralCore");
									LOG.INFO(MAF.class, "MAF user: " + user + ", source: " + source + ", target: " + target + ", Tess getmetadata api completed for " + assetid);
									JsonObject res = resp.getGsonResult();
									JsonObject annotations = res.getAsJsonObject("response").getAsJsonObject("annotations");

									JsonObject labels = res.getAsJsonObject("response").getAsJsonObject("labels");
									String role = null;
									if (labels.has("k8s.tess.io/role")) {
										role = labels.get("k8s.tess.io/role").getAsString();
									}
									if (StringUtils.equalsIgnoreCase(role, "master") || StringUtils.equalsIgnoreCase(role, "salt-master")) {
										String cluster = null;
										try {
											TessComputeNode tci = TessClusterInfoDBAccess.getClusterByAsset(assetid);
											cluster = tci.getCluster();
										} catch (Exception e) {
											LOG.ERROR(MAF.class, e, "Cluster is null for: " + assetid);
											String fqdn = eList.get(assetid).get("fqdn");
											String env = StateServer.getInstance().getEnvLabel(fqdn);
											cluster = env.substring(4, env.length());
										}
										tessMasters.add(assetid + "/" + eList.get(assetid).get("fqdn") + "/" + cluster);
									}

									String reason = null;
									String cdate = null;
									if (annotations.has("cordon-reason")) {
										reason = annotations.get("cordon-reason").getAsString();
									}
									if (annotations.has("cordon-date")) {
										cdate = annotations.get("cordon-date").getAsString();
									}
									if (StringUtils.isNotBlank(reason) || StringUtils.isNotBlank(cdate)) {
										cordoned.add(assetid + "/" + reason + "/" + cdate);
										if (StringUtils.containsIgnoreCase(reason, "MAF_cordon")) {
											String oldMafTicket = reason.split(":")[0];
											cordonedByMaf.put(assetid, oldMafTicket);
										} else {
											cordonedByOthers.add(assetid);
										}
									}
								} catch (Exception e) {
									LOG.ERROR(MAF.this, e,  "Exception while querying cordon status for: " + assetid);
									cordonQueryErrors.add("Exception while querying cordon status for: " + assetid + ". ");
								}
								return null;
							}
						}));
					}
				} finally {
					try {
						cordonExecutorService.shutdown();
						cordonExecutorService.awaitTermination(2, TimeUnit.MINUTES);
					} catch (Exception ignore) {
						// ignore
					}
				}
				if (cordonQueryErrors.size() > 0) {
					for (String m : cordonQueryErrors) {
						msg = msg + m;
					}
				}
				if (cordoned.size() > 0) {
					msg = msg + "Targets found to be already cordoned: " + cordoned + ". ";
				}

				final String eStartFinal = eStart;
				final String eEndFinal = eEnd;
				final String jobidFinal = jobid;
				List<String> cordonActionErrors = Collections.synchronizedList(new ArrayList<String>());
				ExecutorService cordonActionExecutorService = PaasContext.newFixedThreadPool(100, 3000);
				List<Future<Void>> cordonActionFutures = new ArrayList<Future<Void>>();
				try {
					for (final String assetid : tessLive) {
						cordonActionFutures.add(cordonActionExecutorService.submit(new Callable<Void>() {
							@Override
							public Void call() throws Exception {
								try {
									if (cordonedByOthers.contains(assetid)) {
										LOG.INFO(MAF.class, "MAF user: " + user + ", source: " + source + ", target: " + target + ", skip cordon " + assetid + " as its already cordoned by others");
										return null;
									} else if (cordonedByMaf.containsKey(assetid)) {
										LOG.INFO(MAF.class, "MAF user: " + user + ", source: " + source + ", target: " + target + ", skip cordon " + assetid + " as its already cordoned by MAF");
										synchronized (assetTessJiras) {
											assetTessJiras.put(assetid, cordonedByMaf.get(assetid));
										}
										return null;
									}

									LOG.INFO(MAF.class, "MAF user: " + user + ", source: " + source + ", target: " + target + ", ticket creation to cordon started for " + assetid);
									String ticket = openTessTicket(assetid, eList.get(assetid).get("fqdn"), user, jobidFinal, eStartFinal, eEndFinal);
									LOG.INFO(MAF.class, "MAF user: " + user + ", source: " + source + ", target: " + target + ", ticket creation to cordon completed for " + assetid);
									LOG.INFO(MAF.class, "MAF user: " + user + ", source: " + source + ", target: " + target + ", cordon api started for " + assetid);
									TessSetCordonRequest setMWRequest = new TessSetCordonRequest(assetid, ticket + ":MAF_cordon");
									PerformResponse resp = setMWRequest.perform();
									LOG.INFO(MAF.class, "MAF user: " + user + ", source: " + source + ", target: " + target + ", cordon api completed for " + assetid);
									if (!resp.getStatus()) {
										cordonActionErrors.add("Failed to cordon the Tess node (" + assetid + "). ");
										JiraClient jclient = JiraClient.getJiraClient();
										boolean closed = jclient.closeJiraTicket(ticket, "Canceled maintenance, uncordoned " + assetid, user);
										LOG.INFO(MAF.this, "Failed to cordon the Tess node (" + assetid + "). Tess api response: "
												+ resp.getResult() + ". " + (closed ? "Closed " + ticket : ""));
									} else {
										synchronized (assetTessJiras) {
											assetTessJiras.put(assetid, ticket);
										}
									}
								} catch (Exception e) {
									LOG.ERROR(MAF.this, e,  "Exception while cordoning: " + assetid);
									cordonActionErrors.add("Exception while cordoning: " + assetid);
								}
								return null;
							}
						}));
					}
				} finally {
					try {
						cordonActionExecutorService.shutdown();
						cordonActionExecutorService.awaitTermination(2, TimeUnit.MINUTES);
					} catch (Exception ignore) {
						// ignore
					}
				}
				if (cordonActionErrors.size() > 0) {
					for (String m : cordonActionErrors) {
						msg = msg + m;
					}
				}
				if (StringUtils.equalsIgnoreCase(drainOption, "drain")) {
					List<String> drainActionErrors = Collections.synchronizedList(new ArrayList<String>());
					ExecutorService drainActionExecutorService = PaasContext.newFixedThreadPool(100, 3000);
					List<Future<Void>> drainActionFutures = new ArrayList<Future<Void>>();
					try {
						for (final String assetid : tessLive) {
							drainActionFutures.add(drainActionExecutorService.submit(new Callable<Void>() {
								@Override
								public Void call() throws Exception {
									try {
										LOG.INFO(MAF.class, "MAF user: " + user + ", source: " + source + ", target: " + target + ", drain api started for " + assetid);
										TessSetDrainRequest setMWRequest = new TessSetDrainRequest(assetid, "Reparo-MAF");
										PerformResponse resp = setMWRequest.perform();
										LOG.INFO(MAF.class, "MAF user: " + user + ", source: " + source + ", target: " + target + ", drain api completed for " + assetid);
										if (!resp.getStatus()) {
											drainActionErrors.add("Failed to start draining the Tess node(" + assetid + "). Skipped scheduling.");
											LOG.INFO(MAF.this, "Failed to drain the Tess node (" + assetid + "). Skipped scheduling. Tess api response: " + resp.getResult());
										}
									} catch (Exception e) {
										LOG.ERROR(MAF.this, e,  "Exception while draining: " + assetid);
										drainActionErrors.add("Exception while draining: " + assetid);
									}
									return null;
								}
							}));
						}
					} finally {
						try {
							drainActionExecutorService.shutdown();
							drainActionExecutorService.awaitTermination(2, TimeUnit.MINUTES);
						} catch (Exception ignore) {
							// ignore
						}
					}
					if (drainActionErrors.size() > 0) {
						schedule = false;
						msg = drainActionErrors.get(0);
					}
					if (!schedule && assetTessJiras.size() > 0) {
						LOG.INFO(MAF.class, "MAF user: " + user + ", source: " + source + ", target: " + target + ", uncordon started");
						uncordon(assetTessJiras, user);
						LOG.INFO(MAF.class, "MAF user: " + user + ", source: " + source + ", target: " + target + ", uncordon completed");
					}
				}
				if (!schedule && assetTessJiras.size() > 0) {
					LOG.INFO(MAF.class, "MAF user: " + user + ", source: " + source + ", target: " + target + ", uncordon started");
					uncordon(assetTessJiras, user);
					LOG.INFO(MAF.class, "MAF user: " + user + ", source: " + source + ", target: " + target + ", uncordon completed");
				}
			}

			if (schedule) {
				int addedLiveCount = 0;
				int addedWarmcacheCount = 0;
				if (totalLive.size() > 0) {
					String maintid = null;
					if (StringUtils.equalsIgnoreCase(mainttype, "Peripheral")) {
						if (StringUtils.equalsIgnoreCase(shutdownOption, "skipshutdownall")) {
							maintid = "10";
						} else {
							maintid = "4";
						}
					} else if (StringUtils.equalsIgnoreCase(mainttype, "Firmware")) {
						maintid = "3";
					} else if (StringUtils.equalsIgnoreCase(mainttype, "Hardware")) {
						maintid = "5";
					}
					MafDao.createSchedule(jobid, new java.sql.Timestamp(startMsec), Integer.parseInt(duration), "scheduled");
					String scheduleId = MafDao.getMaxScheduleId();
					for (String host : totalLive) {
						if (!MafDao.isHostInprogress(host)) {
							Entity ehost = eList.get(host);
							String tessjira = null;
							if (assetTessJiras.containsKey(host)) {
								tessjira = assetTessJiras.get(host);
							}
							MafDao.addAsset(scheduleId, host, ehost.get("fqdn"), ehost.get("az"), ehost.get("ctype"), ehost.get("rr"), null, null, maintid, tessjira);
							addedLiveCount++;
						}
					}
				}
				if (totalWarmcache.size() > 0 && !StringUtils.equalsIgnoreCase(soption, "skipshutdownall")) {
					String maintid = null;
					if (StringUtils.equalsIgnoreCase(mainttype, "Peripheral")) {
						maintid = "7";
					} else if (StringUtils.equalsIgnoreCase(mainttype, "Firmware")) {
						maintid = "6";
					} else if (StringUtils.equalsIgnoreCase(mainttype, "Hardware")) {
						maintid = "8";
					}
					MafDao.createSchedule(jobid, new java.sql.Timestamp(startMsec), Integer.parseInt(duration), "scheduled");
					String scheduleId = MafDao.getMaxScheduleId();
					for (String host : totalWarmcache) {
						if (!MafDao.isHostInprogress(host)) {
							Entity ehost = eList.get(host);
							MafDao.addAsset(scheduleId, host, ehost.get("fqdn"), null, ehost.get("ctype"), ehost.get("rr"), null, null, maintid, null);
							addedWarmcacheCount++;
						}
					}
				}

				if (addedLiveCount > 0) {
					String bcc = getMafNotifyRecipients(user);
					String subject = "Planned " + subtype + " " + mainttype + " Maintenance Notification";

					if (hadoopLive.size() > 0) {
						List<Entity> assets = new ArrayList<Entity>();
						for (String assetid : hadoopLive) {
							Entity easset = new Entity(Entity.MAF_SERVICE, "dbrecord", assetid);
							String fqdn = eList.get(assetid).get("fqdn");
							easset.set("fqdn", fqdn);
							assets.add(easset);
						}
						String to = PaasContext.getProperty("ctx.mail.maf.hadoop.notify.to", "DL-eBay-Hadoop-Services-Alerts@ebay.com");
						EmailNotify.notifyHadoopMaintenanceSchedule(jobid, mname, subtype, id, assets, to, bcc, subject, eStart + " PT", eEnd + " PT", duration, contact);
					}
					if (cassiniLive.size() > 0) {
						List<Entity> assets = new ArrayList<Entity>();
						for (String assetid : cassiniLive) {
							Entity easset = new Entity(Entity.MAF_SERVICE, "dbrecord", assetid);
							String fqdn = eList.get(assetid).get("fqdn");
							easset.set("fqdn", fqdn);
							assets.add(easset);
						}
						String to = PaasContext.getProperty("ctx.mail.maf.cassini.notify.to", "DL-eBay-Ops-Search@ebay.com");
						EmailNotify.notifyHadoopMaintenanceSchedule(jobid, mname, subtype, id, assets, to, bcc, subject, eStart + " PT", eEnd + " PT", duration, contact);
					}
					if (zoomLive.size() > 0) {
						List<Entity> assets = new ArrayList<Entity>();
						for (String assetid : zoomLive) {
							Entity easset = new Entity(Entity.MAF_SERVICE, "dbrecord", assetid);
							String fqdn = eList.get(assetid).get("fqdn");
							easset.set("fqdn", fqdn);
							assets.add(easset);
						}
						String to = PaasContext.getProperty("ctx.mail.maf.zoom.notify.to", "DL-eBay-Platform-zStoreDev@ebay.com");
						EmailNotify.notifyHadoopMaintenanceSchedule(jobid, mname, subtype, id, assets, to, bcc, subject, eStart + " PT", eEnd + " PT", duration, contact);
					}
					if (c3Live.size() > 0) {
						String str = c3Fqdns.toString();
						String hvlist = str.substring(1, str.length()-1);
						notifySchedule(jobid, mname, subtype, id, hvlist, eStart + " PT", eEnd + " PT", duration, contact);
					}
					if (tessMasters.size() > 0) {
						EmailNotify.notifyTessMastersSchedule(jobid, mname, subtype, id, tessMasters, "DL-eBay-tess-fleet@ebay.com", bcc, subject, eStart + " PT", eEnd + " PT", duration, contact);
					}
					if (tessLive.size() > 0) {
						notifyTessSchedule(jobid, mname, subtype, id, tessLive, eStart + " PT", eEnd + " PT", duration, contact);
					}
					if (storageLive.size() > 0) {
						notifyMAFStorageSchedule(jobid, mname, subtype, id, storageLive, eList, fqdnEnvMap, eStart + " PT", eEnd + " PT", duration, contact, subject, bcc);
					}
				}

				if (addedLiveCount > 0 || addedWarmcacheCount > 0) {
					StringBuilder desc = new StringBuilder();
					desc.append("This email is to confirm that you successfully scheduled " + mname + ". ");
					if (StringUtils.isNotBlank(jobid)) {
						msg = msg + unsupportedRRMsg + "Scheduled successfully.";
						desc.append("Maintenance jobid is: " + jobid + ". ");
						notifyJobidToUser(mname + " Job Scheduled", desc.toString(), user);
					}
				} else {
					if (StringUtils.isNotBlank(jobid) && StringUtils.isNotBlank(profileid)) {
						MafDao.deleteJob(jobid);
						MafDao.deleteProfile(profileid);
						jobid = null;
					}
					if (totalWarmcache.size() > 0 && StringUtils.equalsIgnoreCase(soption, "skipshutdownall")) {
						msg = "There is nothing to schedule in warmcache no-shutdown case.";
					} else {
						msg = "Hosts found in scheduled/inprogress state, skipped scheduling.";
					}
				}
			} else {
				if (StringUtils.isNotBlank(jobid) && StringUtils.isNotBlank(profileid)) {
					MafDao.deleteJob(jobid);
					MafDao.deleteProfile(profileid);
					jobid = null;
				}
			}

			scheduleResult.jobid = jobid;
			scheduleResult.message = msg;
		} else if (StringUtils.equalsIgnoreCase(action, "notify")) {
			String mname = null;
			if (StringUtils.equalsIgnoreCase(mainttype, "Peripheral")) {
				mname = "Peripheral Maintenance";
			} else if (StringUtils.equalsIgnoreCase(mainttype, "Firmware")) {
				mname = "Firmware Maintenance";
			} else if (StringUtils.equalsIgnoreCase(mainttype, "Hardware")) {
				mname = "Hardware Maintenance";
			}
			String message = "";
			if (c3Live.size() > 0 || tessLive.size() > 0) {
				if (c3Live.size() > 0) {
					List<Entity> healthResult = null;
					String str = c3Fqdns.toString();
					List<String> upools = new ArrayList<String>();
					healthResult = checkPoolHealthNew(eList, str.substring(1, str.length()-1), c3Warmcache, upools);
					HashMap<String, List<Entity>> pools = new HashMap<String, List<Entity>>();
					HashMap<String, List<Entity>> userPoolsMap = new HashMap<String, List<Entity>>();
					for (Entity ehealth : healthResult) {
						String epools = ehealth.get("unhealthy_apps");
						if (!StringUtils.equals(epools, "-")) {
							String hv = ehealth.get("hostname");
							String shortFqdn = hv.substring(0, hv.indexOf("."));
							StringTokenizer st = new StringTokenizer(epools, ",");
							List<String> lpools = new ArrayList<String>();
							while (st.hasMoreTokens()) {
								String epool = st.nextToken().trim();
								if (!epool.startsWith("db_cluster:")) {
									if (epool.contains("%")) {
										String spool = epool.substring(0, epool.indexOf("(") - 1);
										lpools.add(spool);
									} else {
										lpools.add(epool.trim());
									}
								}
							}

							if (!NetworkUtil.ping(hv, 1)) {
								continue;
							} else {
								String az = StateServer.getInstance().getHypervisorAZ(hv);
								if (StringUtils.isNotBlank(az)) {
									for (String pool : lpools) {
										try {
											List<Entity> vms = MafDao.getUnhealthyPoolVmDetails(az, shortFqdn, pool);
											if (pools.containsKey(pool)) {
												List<Entity> vmlist = pools.get(pool);
												for (Entity vm : vms) {
													vmlist.add(vm);
												}
												pools.put(pool, vmlist);
											} else {
												pools.put(pool, vms);
											}
										} catch (Exception e) {
											LOG.ERROR(this, "Exception occured while retrieving VMs from unhealthy pool: " + pool);
										}
									}
								}
							}
						}
					}
					for (Map.Entry<String, List<Entity>> entry : pools.entrySet()) {
						String pool = entry.getKey();
						try {
							List<Entity> vms = entry.getValue();
							String app = "ApplicationService[@resourceId=\"" + pool + "\"]";
							Entity uData = StateServer.getInstance().getAppUserData(app);
							boolean hasAuthRoles = false;
							String dlinfo = null;
							if (uData != null) {
								String managedBy = uData.get("managedBy");
								String authRoles = uData.get("authRoles");
								LOG.INFO(this, "App details: " + app + ", managedby: " + managedBy + ", authRoles: " + authRoles);
								if (StringUtils.isNotBlank(authRoles)) {
									dlinfo = authRoles;
									hasAuthRoles = true;
								}
							}
							if (!hasAuthRoles) {
								LOG.INFO(this, "Fetching escalation data from CMS since no userData found for app: " + app);
								dlinfo = StateServer.getInstance().getAppDL(app);
							}

							List<String> vmips = new ArrayList<String>();
							for (Entity vm : vms) {
								vmips.add(vm.get("ip"));
							}
							String vmipsListStr = vmips.toString();
							String vmipsStr = vmipsListStr.substring(1, vmipsListStr.length()-1);

							Entity epool = new Entity(Entity.C3_SERVICE, "pool", pool);
							epool.set("pool", pool);
							epool.set("ips", vmipsStr);

							if (StringUtils.isNotBlank(dlinfo)) {
								String[] userList = dlinfo.split("[\\s,]+");
								for (String auser : userList) {
									if (userPoolsMap.containsKey(auser)) {
										List<Entity> epools = userPoolsMap.get(auser);
										epools.add(epool);
										userPoolsMap.put(auser, epools);
									} else {
										List<Entity> epools = new ArrayList<Entity>();
										epools.add(epool);
										userPoolsMap.put(auser, epools);
									}
								}
							}
						} catch (Exception e) {
							LOG.ERROR(this, e, "Failed to fetch owners of unhealthy C3 pool: " + pool);
						}
					}

					String bcc = getMafNotifyRecipients(user) + "," + user + "@ebay.com";
					String subject = "Unhealthy C3 Pool Notification";
					for (Map.Entry<String, List<Entity>> entry : userPoolsMap.entrySet()) {
						String euser = entry.getKey();
						try {
							List<Entity> epools = entry.getValue();
							List<String> vmips = new ArrayList<String>();
							List<String> allpools = new ArrayList<String>();
							for (Entity epool : epools) {
								vmips.add(epool.get("ips"));
								allpools.add(epool.get("pool"));
							}
							EmailNotify.notifyUnhealthyPool(mname, subtype, id, epools, euser, bcc, subject, eStart + " PT", eEnd + " PT", duration, contact);
							try {
								MafDao.logMafScheduleEmail(null, subject, mname, subtype + " " + id, null, vmips.toString(), allpools.toString(), eStart + " PT", eEnd + " PT", euser, contact);
							} catch (Exception e) {
								LOG.ERROR(this, "Failed to log email sent to C3 pool owner in DB");
							}
						} catch (Exception e) {
							LOG.ERROR(this, e, "Failed to notify " + euser + " of unhealthy C3 pools");
						}
					}

					if (pools.size() > 0) {
						message = message + "Notified all the unhealthy C3 pool owners. ";
					} else {
						message = message + "No unhealthy C3 pools found. ";
					}
				}
				if (tessLive.size() > 0) {
					StringBuilder sb = new StringBuilder();
					HashMap<String,List<String>> tessUnhealthyPools = new HashMap<String,List<String>>();
					int ufesPodCount = 0;
					MAF.tessHealthCheck(tessLive, sb, tessUnhealthyPools, ufesPodCount, " " + user + " scheduling/notifying",
							assetMetadataMap, assetPodsMap, assetMetadataLockMap, assetPodsLockMap);
					HashMap<String, List<Entity>> userPoolsMap = new HashMap<String, List<Entity>>();

					for (Map.Entry<String, List<String>> entry : tessUnhealthyPools.entrySet()) {
						String pool = entry.getKey();
						List<String> pips = entry.getValue();
						String pipsListStr = pips.toString();
						String pipsStr = pipsListStr.substring(1, pipsListStr.length()-1);
						try {
							String[] nug = pool.split("\\|");
							String namespace = nug[0];
							String cluster = nug[1];
							String asAttr = nug[2];
							String asValue = nug[3];

							List<String> userList = new ArrayList<String>();
							try {
								String account = TessAccountService.getAccountByNamespace(namespace);
								String group = TessAccountService.getGroupByAccount(account);
								userList = getTessNotificationUsers(group);
							} catch (Exception e) {
								LOG.ERROR(this, e, "Exception fetching users for Tess pool: " + pool);
							}
							if (!(userList.size() > 0)) {
								String duser = PaasContext.getProperty("ctx.mail.maf.tess.notify.to", "DL-eBay-tess-fleet");
								userList.add(duser);
							}

							String spool = pool;
							if (asAttr.startsWith("applicationservice.cms.tess.io") || asAttr.startsWith("apps.tess.io") || asAttr.startsWith("application.tess.io")) {
								spool = asValue;
							} else {
								spool = asAttr;
							}
							Entity epool = new Entity(Entity.TESS_SERVICE, "pool", spool);
							epool.set("pool", spool);
							epool.set("ips", pipsStr);
							epool.set("namespace", namespace);
							epool.set("cluster", cluster);

							for (String auser : userList) {
								if (userPoolsMap.containsKey(auser)) {
									List<Entity> epools = userPoolsMap.get(auser);
									epools.add(epool);
									userPoolsMap.put(auser, epools);
								} else {
									List<Entity> epools = new ArrayList<Entity>();
									epools.add(epool);
									userPoolsMap.put(auser, epools);
								}
							}
						} catch (Exception e) {
							LOG.ERROR(this, e, "Failed to fetch owners of unhealthy Tess pool: " + pool);
						}
					}

					String bcc = getMafNotifyRecipients(user) + "," + user + "@ebay.com";
					String subject = "Unhealthy Tess Pool Notification";
					for (Map.Entry<String, List<Entity>> entry : userPoolsMap.entrySet()) {
						String euser = entry.getKey();
						try {
							List<Entity> epools = entry.getValue();
							List<String> pips = new ArrayList<String>();
							List<String> pools = new ArrayList<String>();
							for (Entity epool : epools) {
								pips.add(epool.get("ips"));
								String cluster = epool.get("cluster");
								String namespace = epool.get("namespace");
								String spool = epool.get("pool");
								pools.add(cluster + "|" + namespace + "|" + spool);
							}
							EmailNotify.notifyUnhealthyTessPool(mname, subtype, id, epools, euser, bcc, subject, eStart + " PT", eEnd + " PT", duration, contact);
							try {
								MafDao.logMafScheduleEmail(null, subject, mname, subtype + " " + id, null, pips.toString(), pools.toString(), eStart + " PT", eEnd + " PT", euser, contact);
							} catch (Exception e) {
								LOG.ERROR(this, "Failed to log email sent to tess pool owner in DB");
							}
						} catch (Exception e) {
							LOG.ERROR(this, e, "Failed to notify " + euser + " of unhealthy Tess pools");
						}
					}

					if (tessUnhealthyPools.size() > 0) {
						message = message + "Notified all the unhealthy Tess pool owners.";
					} else {
						message = message + "No unhealthy Tess pools found.";
					}
				}
			} else {
				message = "Notifying unhealthy pool owners is supported for C3 and Tess only.";
			}

			scheduleResult.message = message;
		}

		return scheduleResult;
	}

	/*
	private PeripheralScheduleResult schedulePeripheralCoreTest(String user, String source, String target, String action,
			String mainttype, String bios, String bmc, String estimate, String hasFaultyLoms,
			String shutdownOption, String drainOption, String duration, String contact, String skippools,
			String refcr, String hosts, String description, String subtype, String id, long startMsec,
			String eStart, String eEnd) throws Exception {

		LOG.INFO(this, "schedulePeripheralCoreTest: starting with source: " + source + " and target: " + target);
		PeripheralScheduleResult scheduleResult = new PeripheralScheduleResult();
		HashMap<String,Entity> eList = new HashMap<String,Entity>();
		Map<String, Entity> eListSync = Collections.synchronizedMap(eList);
		List<String> totalLive = Collections.synchronizedList(new ArrayList<String>());
		List<String> totalWarmcache = Collections.synchronizedList(new ArrayList<String>());
		List<String> zoomFqdns = Collections.synchronizedList(new ArrayList<String>());
		List<String> zoomLive = Collections.synchronizedList(new ArrayList<String>());
		List<String> zoomWarmcache = Collections.synchronizedList(new ArrayList<String>());
		List<String> cassiniFqdns = Collections.synchronizedList(new ArrayList<String>());
		List<String> cassiniLive = Collections.synchronizedList(new ArrayList<String>());
		List<String> cassiniWarmcache = Collections.synchronizedList(new ArrayList<String>());
		List<String> hadoopFqdns = Collections.synchronizedList(new ArrayList<String>());
		List<String> hadoopLive = Collections.synchronizedList(new ArrayList<String>());
		List<String> hadoopWarmcache = Collections.synchronizedList(new ArrayList<String>());
		List<String> c3Fqdns = Collections.synchronizedList(new ArrayList<String>());
		List<String> c3Live = Collections.synchronizedList(new ArrayList<String>());
		List<String> c3Warmcache = Collections.synchronizedList(new ArrayList<String>());
		List<String> tessFqdns = Collections.synchronizedList(new ArrayList<String>());
		List<String> tessLive = Collections.synchronizedList(new ArrayList<String>());
		List<String> tessWarmcache = Collections.synchronizedList(new ArrayList<String>());
		List<String> storageFqdns = Collections.synchronizedList(new ArrayList<String>());
		List<String> storageLive = Collections.synchronizedList(new ArrayList<String>());
		List<String> storageWarmcache = Collections.synchronizedList(new ArrayList<String>());
		HashMap<String,String> fqdnEnvMap = new HashMap<String,String>();
		HashMap<String,List<String>> unsupportedRR = new HashMap<String,List<String>>();
		String unsupportedRRMsg = "";
		List<String> tessMasters = Collections.synchronizedList(new ArrayList<String>());
		final HashMap<String,PerformResponse> assetMetadataMap = new HashMap<String,PerformResponse>();
		final HashMap<String,PerformResponse> assetPodsMap = new HashMap<String,PerformResponse>();
		final ConcurrentHashMap<String, Object> assetMetadataLockMap = new ConcurrentHashMap<String, Object>();
		final ConcurrentHashMap<String, Object> assetPodsLockMap = new ConcurrentHashMap<String, Object>();

		String[] hlist = hosts.split("[\\s,]+");
		String rasset = (hlist != null && hlist.length > 0) ? hlist[hlist.length - 1] : null;
		final boolean[] executorTimedOut = new boolean[] { false };
		ExecutorService executorService = PaasContext.newFixedThreadPool(100, 3000);
		List<Future<Void>> futures = new ArrayList<Future<Void>>();
		try {
			for (final String assetid : hlist) {
				futures.add(executorService.submit(new Callable<Void>() {
					@Override
					public Void call() throws Exception {
						try {
							String rack = StateServer.getInstance().getRack(assetid, SOURCE.DEFAULT);
							EntityResult result = StateServer.getInstance().asset(rack, assetid, StateServer.SOURCE.DEFAULT);
							Entity asset = result.getSingle();
							String rr = asset.get(StateConstants.RESERVED_RESOURCE);
							String owner = asset.get(StateConstants.OWNER);
							EntityResult noderesult = StateServer.getInstance().nodeServerLogicalOnAsset(assetid, StateServer.SOURCE.DEFAULT);
							String fqdn = null;
							String computeType = "Warmcache";
							String az = null;
							if (noderesult != null && noderesult.getTotalNum() == 1) {
								if (!(StringUtils.equalsIgnoreCase(rr, "RR-OpenStratus") || StringUtils.equalsIgnoreCase(rr, "RR-Hadoop")
										|| StringUtils.equalsIgnoreCase(rr, "RR-Cassini") || StringUtils.equalsIgnoreCase(rr, "RR-TessIO") || StringUtils.equalsIgnoreCase(rr, "RR-TessIO-ISO")
										|| StringUtils.equalsIgnoreCase(rr, "RR-NuData") || StringUtils.equalsIgnoreCase(rr, "RR-Pronto") || StringUtils.equalsIgnoreCase(rr, "RR-VectorDB") || StringUtils.equalsIgnoreCase(rr, "RR-NuSQL")
										|| StringUtils.equalsIgnoreCase(rr, "RR-Media") || StringUtils.equalsIgnoreCase(rr, "RR-SDS")
										|| StringUtils.equalsIgnoreCase(rr, "RR-AI-superpod") || StringUtils.equalsIgnoreCase(rr, "RR-CDTRW")
										|| StringUtils.equalsIgnoreCase(rr, "RR-Media-on-Edge")
										|| StringUtils.equalsIgnoreCase(rr, "RR-Eval") || StringUtils.equalsIgnoreCase(rr, "RR-Zoom")
										|| StringUtils.equalsIgnoreCase(rr, "RR-Storage") || StringUtils.equalsIgnoreCase(rr, "RR-TBZCloud")
										|| StringUtils.equalsIgnoreCase(rr, "RR-AI-eBay") || StringUtils.equalsIgnoreCase(rr, "RR-SLB"))) {
									synchronized (unsupportedRR) {
										if (unsupportedRR.containsKey(rr)) {
											List<String> rrAssets = unsupportedRR.get(rr);
											rrAssets.add(assetid);
											unsupportedRR.put(rr, rrAssets);
										} else {
											List<String> rrAssets = new ArrayList<String>();
											rrAssets.add(assetid);
											unsupportedRR.put(rr, rrAssets);
										}
									}
									return null;
								}

								Entity nodeServer = noderesult.getFirst();
								fqdn = nodeServer.get("fqdn");
								if (StringUtils.isBlank(fqdn)) {
									return null;
								}
								totalLive.add(assetid);
								String env = StateServer.getInstance().getEnvLabel(fqdn);
								if ((StringUtils.equalsIgnoreCase(rr, "RR-TessIO") || StringUtils.equalsIgnoreCase(rr, "RR-TessIO-ISO") || StringUtils.equalsIgnoreCase(rr, "RR-OpenStratus")
										|| StringUtils.equalsIgnoreCase(rr, "RR-NuData") || StringUtils.equalsIgnoreCase(rr, "RR-Pronto") || StringUtils.equalsIgnoreCase(rr, "RR-VectorDB") || StringUtils.equalsIgnoreCase(rr, "RR-NuSQL")
										|| StringUtils.equalsIgnoreCase(rr, "RR-Media") || StringUtils.equalsIgnoreCase(rr, "RR-SDS")
										|| StringUtils.equalsIgnoreCase(rr, "RR-AI-eBay")
										|| StringUtils.equalsIgnoreCase(rr, "RR-AI-superpod") || StringUtils.equalsIgnoreCase(rr, "RR-CDTRW")
										|| StringUtils.equalsIgnoreCase(rr, "RR-Media-on-Edge")
										|| StringUtils.equalsIgnoreCase(rr, "RR-Eval") || StringUtils.equalsIgnoreCase(rr, "RR-Storage")
										|| StringUtils.equalsIgnoreCase(rr, "RR-Hadoop") || StringUtils.equalsIgnoreCase(rr, "RR-Zoom")
										|| StringUtils.equalsIgnoreCase(rr, "RR-TBZCloud") || StringUtils.equalsIgnoreCase(rr, "RR-SLB"))
										&& StringUtils.startsWithIgnoreCase(env, "tess")) {
									computeType = "TessNode";
								} else {
									computeType = nodeServer.get(StateConstants.COMPUTETYPE);
									if (StringUtils.equals(computeType, "C3hypervisor")) {
										computeType = "C3Hypervisor";
										az = StateServer.getInstance().getHypervisorAZ(fqdn);
									} else {
										computeType = "Baremetal";
									}
								}

								if (StringUtils.equalsIgnoreCase(computeType, "TessNode")) {
									String dedicated = null;
									try {
										TessComputeNode tci = TessClusterInfoDBAccess.getClusterByAsset(assetid);
										dedicated = tci.getDedicated();
									} catch (Exception e) {
										LOG.ERROR(MAF.class, e, "Dedicated is null for: " + assetid);
										try {
											PerformResponse resp = getCachedTessMetadataResponse(assetid, assetMetadataMap,
													assetMetadataLockMap, " schedulePeripheralCoreTest");
											if (resp.getStatus()) {
												JsonObject res = resp.getGsonResult();
												JsonObject metadata = res.getAsJsonObject("response").getAsJsonObject("labels");
												dedicated = metadata.get("dedicated").getAsString();
											} else {
												LOG.ERROR(MAF.this, "GetMetadata request failed for " + assetid + ", response: " + resp.getResult());
											}
										} catch (Exception ex) {
											LOG.ERROR(MAF.this, ex, "Exception occurred while fetching Tess metadata for " + assetid);
										}
									}
									if (StringUtils.equalsIgnoreCase(dedicated, "hadoop") || StringUtils.equalsIgnoreCase(dedicated, "tokenization")) {
										hadoopLive.add(assetid);
										hadoopFqdns.add(fqdn);
										computeType = "Baremetal";
									} else {
										tessLive.add(assetid);
										tessFqdns.add(fqdn);
									}
								} else if (StringUtils.equalsIgnoreCase(computeType, "C3Hypervisor")) {
									c3Live.add(assetid);
									c3Fqdns.add(fqdn);
								} else if (StringUtils.equalsIgnoreCase(computeType, "Baremetal")) {
									if (StringUtils.equalsIgnoreCase(rr, "RR-Zoom")) {
										zoomLive.add(assetid);
										zoomFqdns.add(fqdn);
									} else if (StringUtils.equalsIgnoreCase(rr, "RR-Storage")) {
										storageLive.add(assetid);
										storageFqdns.add(fqdn);
									} else if (StringUtils.equalsIgnoreCase(rr, "RR-Hadoop")) {
										hadoopLive.add(assetid);
										hadoopFqdns.add(fqdn);
									} else if (StringUtils.equalsIgnoreCase(rr, "RR-Cassini")) {
										cassiniLive.add(assetid);
										cassiniFqdns.add(fqdn);
									} else if (StringUtils.equalsIgnoreCase(rr, "RR-OpenStratus") || StringUtils.equalsIgnoreCase(rr, "RR-TessIO") || StringUtils.equalsIgnoreCase(rr, "RR-TessIO-ISO")
											|| StringUtils.equalsIgnoreCase(rr, "RR-NuData") || StringUtils.equalsIgnoreCase(rr, "RR-Pronto") || StringUtils.equalsIgnoreCase(rr, "RR-VectorDB") || StringUtils.equalsIgnoreCase(rr, "RR-NuSQL")
											|| StringUtils.equalsIgnoreCase(rr, "RR-AI-superpod") || StringUtils.equalsIgnoreCase(rr, "RR-CDTRW")
											|| StringUtils.equalsIgnoreCase(rr, "RR-Media-on-Edge")
											|| StringUtils.equalsIgnoreCase(rr, "RR-Media") || StringUtils.equalsIgnoreCase(rr, "RR-SDS") || StringUtils.equalsIgnoreCase(rr, "RR-AI-eBay")
											|| StringUtils.equalsIgnoreCase(rr, "RR-Eval") || StringUtils.equalsIgnoreCase(rr, "RR-TBZCloud") || StringUtils.equalsIgnoreCase(rr, "RR-SLB")) {
										c3Live.add(assetid);
										c3Fqdns.add(fqdn);
									}
								}
							} else {
								totalWarmcache.add(assetid);
								if (StringUtils.equalsIgnoreCase(rr, "RR-Zoom")) {
									zoomWarmcache.add(assetid);
								} else if (StringUtils.equalsIgnoreCase(rr, "RR-Storage")) {
									storageWarmcache.add(assetid);
								} else if (StringUtils.equalsIgnoreCase(rr, "RR-Hadoop")) {
									hadoopWarmcache.add(assetid);
								} else if (StringUtils.equalsIgnoreCase(rr, "RR-Cassini")) {
									cassiniWarmcache.add(assetid);
								} else if (StringUtils.equalsIgnoreCase(rr, "RR-OpenStratus") && !StringUtils.equalsIgnoreCase(owner, StateConstants.MANAGEDBY_Tess)) {
									c3Warmcache.add(assetid);
								} else if (StringUtils.equalsIgnoreCase(rr, "RR-TessIO") || StringUtils.equalsIgnoreCase(rr, "RR-TessIO-ISO") || StringUtils.equalsIgnoreCase(rr, "RR-TBZCloud")
										|| StringUtils.equalsIgnoreCase(rr, "RR-NuData") || StringUtils.equalsIgnoreCase(rr, "RR-Pronto") || StringUtils.equalsIgnoreCase(rr, "RR-VectorDB") || StringUtils.equalsIgnoreCase(rr, "RR-NuSQL")
										|| StringUtils.equalsIgnoreCase(rr, "RR-Media") || StringUtils.equalsIgnoreCase(rr, "RR-SDS")
										|| StringUtils.equalsIgnoreCase(rr, "RR-AI-superpod") || StringUtils.equalsIgnoreCase(rr, "RR-CDTRW")
										|| StringUtils.equalsIgnoreCase(rr, "RR-Media-on-Edge")
										|| StringUtils.equalsIgnoreCase(rr, "RR-AI-eBay") || StringUtils.equalsIgnoreCase(rr, "RR-SLB")) {
									tessWarmcache.add(assetid);
								} else {
									if (StringUtils.equalsIgnoreCase(owner, StateConstants.MANAGEDBY_Tess)) {
										tessWarmcache.add(assetid);
									} else {
										LOG.INFO(MAF.this, "Skipping health check on warmcache asset: " + asset + ", RR: " + rr + ", owner: " + owner);
									}
								}
							}

							Entity easset = new Entity(Entity.MAF_SERVICE, "dbrecord", assetid);
							easset.set("fqdn", fqdn);
							easset.set("rr", rr);
							easset.set("owner", owner);
							easset.set("ctype", computeType);
							easset.set("az", az);
							eListSync.put(assetid, easset);
						} catch (Throwable t) {
							LOG.ERROR(MAF.this, t, "Failure processing asset for MAF scheduling: " + assetid);
						}
						return null;
					}
				}));
			}

		} finally {
			boolean terminated = false;
			try {
				executorService.shutdown();
				terminated = executorService.awaitTermination(2, TimeUnit.MINUTES);
			} catch (Exception ignore) {
				// ignore
			}
			if (!terminated) {
				executorTimedOut[0] = true;
			}
		}
		if (executorTimedOut[0]) {
			LOG.ERROR(MAF.class, "schedulePeripheralCoreTest: asset executor timed out");
			scheduleResult.timedOut = true;
			scheduleResult.message = "Scheduling timed out. Please retry.";
			return scheduleResult;
		}
		if (unsupportedRR.size() > 0) {
			unsupportedRRMsg = "Skipped assets from unsupported RRs: " + unsupportedRR.toString() + ". ";
		}

		if (StringUtils.equalsIgnoreCase(action, "schedule")) {
			boolean schedule = true;
			String msg = "";

			if (StringUtils.equalsIgnoreCase(mainttype, "Peripheral") && StringUtils.equalsIgnoreCase(source, "switch")
					&& StringUtils.equalsIgnoreCase(shutdownOption, "shutdownall") && StringUtils.equalsIgnoreCase(hasFaultyLoms, "true")) {
				schedule = false;
				msg = "Cannot schedule with shutdown option as the switch has assets with faulty LOMs. Please open a ticket to fix LOMs or schedule without shutdown option.";
			}

			String command = "";
			if (StringUtils.equalsIgnoreCase(mainttype, "Firmware")) {
				String biosUrl = null;
				String bmcUrl = null;
				if (StringUtils.equalsIgnoreCase(bios, "true")) {
					Entity skuEntity = StateServer.getInstance().skuConfigDetailOnAsset(rasset, "BIOS");
					if (skuEntity != null) {
						JSONObject config = JSONObject.fromObject(skuEntity.get("configurationDetails").toString());
						biosUrl = config.getJSONObject("firmwareVersion").getString("upgrade_script");
						command = biosUrl;
					}
				}
				if (StringUtils.equalsIgnoreCase(bmc, "true")) {
					Entity skuEntity = StateServer.getInstance().skuConfigDetailOnAsset(rasset, "BMC");
					if (skuEntity != null) {
						JSONObject config = JSONObject.fromObject(skuEntity.get("configurationDetails").toString());
						bmcUrl = config.getJSONObject("firmwareVersion").getString("upgrade_script");
						if (StringUtils.isBlank(command)) {
							command = bmcUrl;
						} else {
							command = command + "," + bmcUrl;
						}
					}
				}
			}

			String profileid = null;
			String jobid = null;
			String decomType = null;
			String soption = null;
			String drainType = null;
			String mname = null;
			HashMap<String, String> assetTessJiras = new HashMap<String, String>();

			if (schedule) {
				Date selected = new Date(startMsec);
				if (StringUtils.isNotBlank(estimate)) {
					long estimatedMsec = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").parse(estimate).getTime();
					Date estimated = new Date(estimatedMsec);
					if (selected.before(estimated)) {
						schedule = false;
						msg = "The selected start time is before the estimated decom completion time: " + estimate + ". Skipped scheduling.";
					}
				}
			}
			if (schedule) {
				int slotHostCount = MafDao.getHostsScheduledAt(eStart);
				if (slotHostCount >= 200) {
					schedule = false;
					msg = "There are already 200 or more hosts scheduled for the start time you selected. Please select a different time slot.";
				}
			}
			if (schedule && tessLive.size() > 0) {
				List<PayloadRecord> assetsInMaint = new ArrayList<PayloadRecord>();
				try {
					String assets = "";
					for (String assetid : tessLive) {
						assets += ("'" + assetid + "',");
					}
					if (assets.length() > 0) {
						assets = assets.substring(0, assets.length() - 1);
					}
					String sql = "select assetid from reparo_maf_nodes n where status in ('inprogress','paused','scheduled','validated') and assetid in (" + assets + ");";
					assetsInMaint = DBAccess.query(PayloadRecord.class, sql);
					LOG.INFO(MAF.class, "schedulePeripheralCoreTest: MAF user: " + user + ", source: " + source + ", target: " + target + ", get AssetsInMaintenance success>>>" + sql);
				} catch (Exception e) {
					LOG.ERROR(MAF.class, e, "schedulePeripheralCoreTest: MAF user: " + user + ", source: " + source + ", target: " + target + ", get AssetsInMaintenance failed");
				}

				List<String> skip = new ArrayList<String>();
				for (PayloadRecord asset : assetsInMaint) {
					skip.add(asset.getAssetid());
				}

				if (skip.size() > 0) {
					schedule = false;
					msg = "Tess assets: " + skip.toString() + " are already scheduled for maintenance. Please schedule later.";
				}
			}
			if (schedule) {
				if (hadoopLive.size() > 0) {
					if (Integer.parseInt(duration) <= 30) {
						if (hadoopLive.size() < 96) {
							decomType = "fulldecom";
						} else {
							decomType = "fulldecom";
						}
					} else {
						decomType = "fulldecom";
					}
				}
				if (StringUtils.equalsIgnoreCase(drainOption, "drain")) {
					drainType = "drain";
				}
				String cmnd = null;
				if (StringUtils.equalsIgnoreCase(mainttype, "Peripheral")) {
					mname = "Peripheral Maintenance";
					soption = shutdownOption;
				} else if (StringUtils.equalsIgnoreCase(mainttype, "Firmware")) {
					mname = "Firmware Maintenance";
					cmnd = command;
				} else if (StringUtils.equalsIgnoreCase(mainttype, "Hardware")) {
					mname = "Hardware Maintenance";
				}
				LOG.INFO(this, "schedulePeripheralCoreTest: maf start to create profile with cmnd>>>"+cmnd+",mname>>>"+mname+",hosts>>>"+hosts);
				profileid = MafDao.createProfile(null, cmnd, mname, "hostlist", null, hosts, null, user);
				LOG.INFO(this, "schedulePeripheralCoreTest: maf created profile>>>"+profileid+" with cmnd>>>"+cmnd+",mname>>>"+mname+",hosts>>>"+hosts);
				LOG.INFO(this, "schedulePeripheralCoreTest: creating maf job from profileid: "+ profileid + 
					", mname: " + mname + 
					", description: " + description + 
					", user: " + user + 
					", skippools: " + skippools + 
					", soption: " + soption +
					", decomType: " + decomType);
				jobid = MafDao.createJob(profileid, mname, description, user, skippools, soption, decomType, refcr, drainType, null);
				LOG.INFO(this, "schedulePeripheralCoreTest: maf jobid>>> "+ jobid);
			}
			if (schedule && hadoopLive.size() > 0) {
				DelosManager delos = DelosManager.getInstance();
				if (StringUtils.equalsIgnoreCase(decomType, "fulldecom")) {
					String[] assetArr = hadoopLive.toArray(new String[hadoopLive.size()]);
					Entity dres = delos.execute("decom", jobid, user, mname, assetArr);
					if (!(dres.contains("success") && StringUtils.equalsIgnoreCase(dres.get("success"), "true"))) {
						schedule = false;
						msg = "Hadoop decom request failed: " + (dres.contains("message") ? dres.get("message") : "") + ". Skipped scheduling.";
					}
				}
			}

			if (schedule && tessLive.size() > 0) {
				List<String> cordoned = Collections.synchronizedList(new ArrayList<String>());
				Map<String,String> cordonedByMaf = Collections.synchronizedMap(new HashMap<String,String>());
				List<String> cordonedByOthers = Collections.synchronizedList(new ArrayList<String>());
				List<String> cordonQueryErrors = Collections.synchronizedList(new ArrayList<String>());
				ExecutorService cordonExecutorService = PaasContext.newFixedThreadPool(100, 3000);
				List<Future<Void>> cordonFutures = new ArrayList<Future<Void>>();
				try {
					for (final String assetid : tessLive) {
						cordonFutures.add(cordonExecutorService.submit(new Callable<Void>() {
							@Override
							public Void call() throws Exception {
								try {
									LOG.INFO(MAF.class, "schedulePeripheralCoreTest: MAF user: " + user + ", source: " + source + ", target: " + target + ", Tess getmetadata api started for " + assetid);
									PerformResponse resp = getCachedTessMetadataResponse(assetid, assetMetadataMap,
											assetMetadataLockMap, " schedulePeripheralCoreTest");
									LOG.INFO(MAF.class, "schedulePeripheralCoreTest: MAF user: " + user + ", source: " + source + ", target: " + target + ", Tess getmetadata api completed for " + assetid);
									JsonObject res = resp.getGsonResult();
									JsonObject annotations = res.getAsJsonObject("response").getAsJsonObject("annotations");

									JsonObject labels = res.getAsJsonObject("response").getAsJsonObject("labels");
									String role = null;
									if (labels.has("k8s.tess.io/role")) {
										role = labels.get("k8s.tess.io/role").getAsString();
									}
									if (StringUtils.equalsIgnoreCase(role, "master") || StringUtils.equalsIgnoreCase(role, "salt-master")) {
										String cluster = null;
										try {
											TessComputeNode tci = TessClusterInfoDBAccess.getClusterByAsset(assetid);
											cluster = tci.getCluster();
										} catch (Exception e) {
											LOG.ERROR(MAF.class, e, "schedulePeripheralCoreTest: Cluster is null for: " + assetid);
											String fqdn = eList.get(assetid).get("fqdn");
											String env = StateServer.getInstance().getEnvLabel(fqdn);
											cluster = env.substring(4, env.length());
										}
										tessMasters.add(assetid + "/" + eList.get(assetid).get("fqdn") + "/" + cluster);
									}

									String reason = null;
									String cdate = null;
									if (annotations.has("cordon-reason")) {
										reason = annotations.get("cordon-reason").getAsString();
									}
									if (annotations.has("cordon-date")) {
										cdate = annotations.get("cordon-date").getAsString();
									}
									if (StringUtils.isNotBlank(reason) || StringUtils.isNotBlank(cdate)) {
										cordoned.add(assetid + "/" + reason + "/" + cdate);
										if (StringUtils.containsIgnoreCase(reason, "MAF_cordon")) {
											String oldMafTicket = reason.split(":")[0];
											cordonedByMaf.put(assetid, oldMafTicket);
										} else {
											cordonedByOthers.add(assetid);
										}
									}
								} catch (Exception e) {
									LOG.ERROR(MAF.this, e,  "schedulePeripheralCoreTest: Exception while querying cordon status for: " + assetid);
									cordonQueryErrors.add("Exception while querying cordon status for: " + assetid + ". ");
								}
								return null;
							}
						}));
					}
				} finally {
					try {
						cordonExecutorService.shutdown();
						cordonExecutorService.awaitTermination(2, TimeUnit.MINUTES);
					} catch (Exception ignore) {
						// ignore
					}
				}
				if (cordonQueryErrors.size() > 0) {
					for (String m : cordonQueryErrors) {
						msg = msg + m;
					}
				}
				if (cordoned.size() > 0) {
					msg = msg + "Targets found to be already cordoned: " + cordoned + ". ";
				}

				final String eStartFinal = eStart;
				final String eEndFinal = eEnd;
				final String jobidFinal = jobid;
				List<String> cordonActionErrors = Collections.synchronizedList(new ArrayList<String>());
				ExecutorService cordonActionExecutorService = PaasContext.newFixedThreadPool(100, 3000);
				List<Future<Void>> cordonActionFutures = new ArrayList<Future<Void>>();
				try {
					for (final String assetid : tessLive) {
						cordonActionFutures.add(cordonActionExecutorService.submit(new Callable<Void>() {
							@Override
							public Void call() throws Exception {
								try {
									if (cordonedByOthers.contains(assetid)) {
										LOG.INFO(MAF.class, "schedulePeripheralCoreTest: MAF user: " + user + ", source: " + source + ", target: " + target + ", skip cordon " + assetid + " as its already cordoned by others");
										return null;
									} else if (cordonedByMaf.containsKey(assetid)) {
										LOG.INFO(MAF.class, "schedulePeripheralCoreTest: MAF user: " + user + ", source: " + source + ", target: " + target + ", skip cordon " + assetid + " as its already cordoned by MAF");
										synchronized (assetTessJiras) {
											assetTessJiras.put(assetid, cordonedByMaf.get(assetid));
										}
										return null;
									}

									LOG.INFO(MAF.class, "schedulePeripheralCoreTest: MAF user: " + user + ", source: " + source + ", target: " + target + ", ticket creation to cordon started for " + assetid);
									String ticket = openTessTicket(assetid, eList.get(assetid).get("fqdn"), user, jobidFinal, eStartFinal, eEndFinal);
									LOG.INFO(MAF.class, "MAF user: " + user + ", source: " + source + ", target: " + target + ", ticket creation to cordon completed for " + assetid);
									LOG.INFO(MAF.class, "MAF user: " + user + ", source: " + source + ", target: " + target + ", cordon api started for " + assetid);
									TessSetCordonRequest setMWRequest = new TessSetCordonRequest(assetid, ticket + ":MAF_cordon");
									PerformResponse resp = setMWRequest.perform();
									LOG.INFO(MAF.class, "MAF user: " + user + ", source: " + source + ", target: " + target + ", cordon api completed for " + assetid);
									if (!resp.getStatus()) {
										cordonActionErrors.add("Failed to cordon the Tess node (" + assetid + "). ");
										JiraClient jclient = JiraClient.getJiraClient();
										boolean closed = jclient.closeJiraTicket(ticket, "Canceled maintenance, uncordoned " + assetid, user);
										LOG.INFO(MAF.this, "Failed to cordon the Tess node (" + assetid + "). Tess api response: "
												+ resp.getResult() + ". " + (closed ? "Closed " + ticket : ""));
									} else {
										synchronized (assetTessJiras) {
											assetTessJiras.put(assetid, ticket);
										}
									}
								} catch (Exception e) {
									LOG.ERROR(MAF.this, e,  "schedulePeripheralCoreTest: Exception while cordoning: " + assetid);
									cordonActionErrors.add("Exception while cordoning: " + assetid);
								}
								return null;
							}
						}));
					}
				} finally {
					try {
						cordonActionExecutorService.shutdown();
						cordonActionExecutorService.awaitTermination(2, TimeUnit.MINUTES);
					} catch (Exception ignore) {
						// ignore
					}
				}
				if (cordonActionErrors.size() > 0) {
					for (String m : cordonActionErrors) {
						msg = msg + m;
					}
				}
				if (StringUtils.equalsIgnoreCase(drainOption, "drain")) {
					List<String> drainActionErrors = Collections.synchronizedList(new ArrayList<String>());
					ExecutorService drainActionExecutorService = PaasContext.newFixedThreadPool(100, 3000);
					List<Future<Void>> drainActionFutures = new ArrayList<Future<Void>>();
					try {
						for (final String assetid : tessLive) {
							drainActionFutures.add(drainActionExecutorService.submit(new Callable<Void>() {
								@Override
								public Void call() throws Exception {
									try {
										LOG.INFO(MAF.class, "schedulePeripheralCoreTest: MAF user: " + user + ", source: " + source + ", target: " + target + ", drain api started for " + assetid);
										TessSetDrainRequest setMWRequest = new TessSetDrainRequest(assetid, "Reparo-MAF");
										PerformResponse resp = setMWRequest.perform();
										LOG.INFO(MAF.class, "MAF user: " + user + ", source: " + source + ", target: " + target + ", drain api completed for " + assetid);
										if (!resp.getStatus()) {
											drainActionErrors.add("Failed to start draining the Tess node(" + assetid + "). Skipped scheduling.");
											LOG.INFO(MAF.this, "Failed to drain the Tess node (" + assetid + "). Skipped scheduling. Tess api response: " + resp.getResult());
										}
									} catch (Exception e) {
										LOG.ERROR(MAF.this, e,  "Exception while draining: " + assetid);
										drainActionErrors.add("Exception while draining: " + assetid);
									}
									return null;
								}
							}));
						}
					} finally {
						try {
							drainActionExecutorService.shutdown();
							drainActionExecutorService.awaitTermination(2, TimeUnit.MINUTES);
						} catch (Exception ignore) {
							// ignore
						}
					}
					if (drainActionErrors.size() > 0) {
						schedule = false;
						msg = drainActionErrors.get(0);
					}
					if (!schedule && assetTessJiras.size() > 0) {
						LOG.INFO(MAF.class, "MAF user: " + user + ", source: " + source + ", target: " + target + ", uncordon started");
						uncordon(assetTessJiras, user);
						LOG.INFO(MAF.class, "MAF user: " + user + ", source: " + source + ", target: " + target + ", uncordon completed");
					}
				}
				if (!schedule && assetTessJiras.size() > 0) {
					LOG.INFO(MAF.class, "MAF user: " + user + ", source: " + source + ", target: " + target + ", uncordon started");
					uncordon(assetTessJiras, user);
					LOG.INFO(MAF.class, "MAF user: " + user + ", source: " + source + ", target: " + target + ", uncordon completed");
				}
			}

			if (schedule) {
				int addedLiveCount = 0;
				int addedWarmcacheCount = 0;
				if (totalLive.size() > 0) {
					String maintid = null;
					if (StringUtils.equalsIgnoreCase(mainttype, "Peripheral")) {
						if (StringUtils.equalsIgnoreCase(shutdownOption, "skipshutdownall")) {
							maintid = "10";
						} else {
							maintid = "4";
						}
					} else if (StringUtils.equalsIgnoreCase(mainttype, "Firmware")) {
						maintid = "3";
					} else if (StringUtils.equalsIgnoreCase(mainttype, "Hardware")) {
						maintid = "5";
					}
					MafDao.createSchedule(jobid, new java.sql.Timestamp(startMsec), Integer.parseInt(duration), "scheduled");
					String scheduleId = MafDao.getMaxScheduleId();
					for (String host : totalLive) {
						if (!MafDao.isHostInprogress(host)) {
							Entity ehost = eList.get(host);
							String tessjira = null;
							if (assetTessJiras.containsKey(host)) {
								tessjira = assetTessJiras.get(host);
							}
							MafDao.addAsset(scheduleId, host, ehost.get("fqdn"), ehost.get("az"), ehost.get("ctype"), ehost.get("rr"), null, null, maintid, tessjira);
							addedLiveCount++;
						}
					}
				}
				if (totalWarmcache.size() > 0 && !StringUtils.equalsIgnoreCase(soption, "skipshutdownall")) {
					String maintid = null;
					if (StringUtils.equalsIgnoreCase(mainttype, "Peripheral")) {
						maintid = "7";
					} else if (StringUtils.equalsIgnoreCase(mainttype, "Firmware")) {
						maintid = "6";
					} else if (StringUtils.equalsIgnoreCase(mainttype, "Hardware")) {
						maintid = "8";
					}
					MafDao.createSchedule(jobid, new java.sql.Timestamp(startMsec), Integer.parseInt(duration), "scheduled");
					String scheduleId = MafDao.getMaxScheduleId();
					for (String host : totalWarmcache) {
						if (!MafDao.isHostInprogress(host)) {
							Entity ehost = eList.get(host);
							MafDao.addAsset(scheduleId, host, ehost.get("fqdn"), null, ehost.get("ctype"), ehost.get("rr"), null, null, maintid, null);
							addedWarmcacheCount++;
						}
					}
				}

				if (addedLiveCount > 0) {
					String bcc = PaasContext.getProperty("ctx.mail.maf.notify.to");
					String subject = "Planned " + subtype + " " + mainttype + " Maintenance Notification";

					if (hadoopLive.size() > 0) {
						List<Entity> assets = new ArrayList<Entity>();
						for (String assetid : hadoopLive) {
							Entity easset = new Entity(Entity.MAF_SERVICE, "dbrecord", assetid);
							String fqdn = eList.get(assetid).get("fqdn");
							easset.set("fqdn", fqdn);
							assets.add(easset);
						}
						String to = PaasContext.getProperty("ctx.mail.maf.hadoop.notify.to", "DL-eBay-Hadoop-Services-Alerts@ebay.com");
						EmailNotify.notifyHadoopMaintenanceSchedule(jobid, mname, subtype, id, assets, to, bcc, subject, eStart + " PT", eEnd + " PT", duration, contact);
					}
					if (cassiniLive.size() > 0) {
						List<Entity> assets = new ArrayList<Entity>();
						for (String assetid : cassiniLive) {
							Entity easset = new Entity(Entity.MAF_SERVICE, "dbrecord", assetid);
							String fqdn = eList.get(assetid).get("fqdn");
							easset.set("fqdn", fqdn);
							assets.add(easset);
						}
						String to = PaasContext.getProperty("ctx.mail.maf.cassini.notify.to", "DL-eBay-Ops-Search@ebay.com");
						EmailNotify.notifyHadoopMaintenanceSchedule(jobid, mname, subtype, id, assets, to, bcc, subject, eStart + " PT", eEnd + " PT", duration, contact);
					}
					if (zoomLive.size() > 0) {
						List<Entity> assets = new ArrayList<Entity>();
						for (String assetid : zoomLive) {
							Entity easset = new Entity(Entity.MAF_SERVICE, "dbrecord", assetid);
							String fqdn = eList.get(assetid).get("fqdn");
							easset.set("fqdn", fqdn);
							assets.add(easset);
						}
						String to = PaasContext.getProperty("ctx.mail.maf.zoom.notify.to", "DL-eBay-Platform-zStoreDev@ebay.com");
						EmailNotify.notifyHadoopMaintenanceSchedule(jobid, mname, subtype, id, assets, to, bcc, subject, eStart + " PT", eEnd + " PT", duration, contact);
					}
					if (c3Live.size() > 0) {
						String str = c3Fqdns.toString();
						String hvlist = str.substring(1, str.length()-1);
						notifySchedule(jobid, mname, subtype, id, hvlist, eStart + " PT", eEnd + " PT", duration, contact);
					}
					if (tessMasters.size() > 0) {
						EmailNotify.notifyTessMastersSchedule(jobid, mname, subtype, id, tessMasters, "DL-eBay-tess-fleet@ebay.com", bcc, subject, eStart + " PT", eEnd + " PT", duration, contact);
					}
					if (tessLive.size() > 0) {
						notifyTessSchedule(jobid, mname, subtype, id, tessLive, eStart + " PT", eEnd + " PT", duration, contact);
					}
					if (storageLive.size() > 0) {
						notifyMAFStorageSchedule(jobid, mname, subtype, id, storageLive, eList, fqdnEnvMap, eStart + " PT", eEnd + " PT", duration, contact, subject, bcc);
					}
				}

				if (addedLiveCount > 0 || addedWarmcacheCount > 0) {
					StringBuilder desc = new StringBuilder();
					desc.append("This email is to confirm that you successfully scheduled " + mname + ". ");
					if (StringUtils.isNotBlank(jobid)) {
						msg = msg + unsupportedRRMsg + "Scheduled successfully.";
						desc.append("Maintenance jobid is: " + jobid + ". ");
						notifyJobidToUser(mname + " Job Scheduled", desc.toString(), user);
					}
				} else {
					if (StringUtils.isNotBlank(jobid) && StringUtils.isNotBlank(profileid)) {
						MafDao.deleteJob(jobid);
						MafDao.deleteProfile(profileid);
						jobid = null;
						LOG.INFO(this, "schedulePeripheralCoreTest: jobid is not blank but profileid is, jobid set to null as a result");
					}
					if (totalWarmcache.size() > 0 && StringUtils.equalsIgnoreCase(soption, "skipshutdownall")) {
						msg = "There is nothing to schedule in warmcache no-shutdown case.";
					} else {
						msg = "Hosts found in scheduled/inprogress state, skipped scheduling.";
					}
				}
			} else {
				if (StringUtils.isNotBlank(jobid) && StringUtils.isNotBlank(profileid)) {
					MafDao.deleteJob(jobid);
					MafDao.deleteProfile(profileid);
					jobid = null;
					LOG.INFO(this, "schedulePeripheralCoreTest: jobid not blank and profileid not blank, deleted job and set jobid to null");
				}
			}

			scheduleResult.jobid = jobid;
			LOG.INFO(this, "schedulePeripheralCoreTest: resulting jobid is " + jobid);

			scheduleResult.message = msg;
		} else if (StringUtils.equalsIgnoreCase(action, "notify")) {
			String mname = null;
			if (StringUtils.equalsIgnoreCase(mainttype, "Peripheral")) {
				mname = "Peripheral Maintenance";
			} else if (StringUtils.equalsIgnoreCase(mainttype, "Firmware")) {
				mname = "Firmware Maintenance";
			} else if (StringUtils.equalsIgnoreCase(mainttype, "Hardware")) {
				mname = "Hardware Maintenance";
			}
			String message = "";
			if (c3Live.size() > 0 || tessLive.size() > 0) {
				if (c3Live.size() > 0) {
					List<Entity> healthResult = null;
					String str = c3Fqdns.toString();
					List<String> upools = new ArrayList<String>();
					healthResult = checkPoolHealthNew(eList, str.substring(1, str.length()-1), c3Warmcache, upools);
					HashMap<String, List<Entity>> pools = new HashMap<String, List<Entity>>();
					HashMap<String, List<Entity>> userPoolsMap = new HashMap<String, List<Entity>>();
					for (Entity ehealth : healthResult) {
						String epools = ehealth.get("unhealthy_apps");
						if (!StringUtils.equals(epools, "-")) {
							String hv = ehealth.get("hostname");
							String shortFqdn = hv.substring(0, hv.indexOf("."));
							StringTokenizer st = new StringTokenizer(epools, ",");
							List<String> lpools = new ArrayList<String>();
							while (st.hasMoreTokens()) {
								String epool = st.nextToken().trim();
								if (!epool.startsWith("db_cluster:")) {
									if (epool.contains("%")) {
										String spool = epool.substring(0, epool.indexOf("(") - 1);
										lpools.add(spool);
									} else {
										lpools.add(epool.trim());
									}
								}
							}

							if (!NetworkUtil.ping(hv, 1)) {
								continue;
							} else {
								String az = StateServer.getInstance().getHypervisorAZ(hv);
								if (StringUtils.isNotBlank(az)) {
									for (String pool : lpools) {
										try {
											List<Entity> vms = MafDao.getUnhealthyPoolVmDetails(az, shortFqdn, pool);
											if (pools.containsKey(pool)) {
												List<Entity> vmlist = pools.get(pool);
												for (Entity vm : vms) {
													vmlist.add(vm);
												}
												pools.put(pool, vmlist);
											} else {
												pools.put(pool, vms);
											}
										} catch (Exception e) {
											LOG.ERROR(this, "Exception occured while retrieving VMs from unhealthy pool: " + pool);
										}
									}
								}
							}
						}
					}
					for (Map.Entry<String, List<Entity>> entry : pools.entrySet()) {
						String pool = entry.getKey();
						try {
							List<Entity> vms = entry.getValue();
							String app = "ApplicationService[@resourceId=\"" + pool + "\"]";
							Entity uData = StateServer.getInstance().getAppUserData(app);
							boolean hasAuthRoles = false;
							String dlinfo = null;
							if (uData != null) {
								String managedBy = uData.get("managedBy");
								String authRoles = uData.get("authRoles");
								LOG.INFO(this, "App details: " + app + ", managedby: " + managedBy + ", authRoles: " + authRoles);
								if (StringUtils.isNotBlank(authRoles)) {
									dlinfo = authRoles;
									hasAuthRoles = true;
								}
							}
							if (!hasAuthRoles) {
								LOG.INFO(this, "Fetching escalation data from CMS since no userData found for app: " + app);
								dlinfo = StateServer.getInstance().getAppDL(app);
							}

							List<String> vmips = new ArrayList<String>();
							for (Entity vm : vms) {
								vmips.add(vm.get("ip"));
							}
							String vmipsListStr = vmips.toString();
							String vmipsStr = vmipsListStr.substring(1, vmipsListStr.length()-1);

							Entity epool = new Entity(Entity.C3_SERVICE, "pool", pool);
							epool.set("pool", pool);
							epool.set("ips", vmipsStr);

							if (StringUtils.isNotBlank(dlinfo)) {
								String[] userList = dlinfo.split("[\\s,]+");
								for (String auser : userList) {
									if (userPoolsMap.containsKey(auser)) {
										List<Entity> epools = userPoolsMap.get(auser);
										epools.add(epool);
										userPoolsMap.put(auser, epools);
									} else {
										List<Entity> epools = new ArrayList<Entity>();
										epools.add(epool);
										userPoolsMap.put(auser, epools);
									}
								}
							}
						} catch (Exception e) {
							LOG.ERROR(this, e, "Failed to fetch owners of unhealthy C3 pool: " + pool);
						}
					}

					String bcc = PaasContext.getProperty("ctx.mail.maf.notify.to") + "," + user + "@ebay.com";
					String subject = "Unhealthy C3 Pool Notification";
					for (Map.Entry<String, List<Entity>> entry : userPoolsMap.entrySet()) {
						String euser = entry.getKey();
						try {
							List<Entity> epools = entry.getValue();
							List<String> vmips = new ArrayList<String>();
							List<String> allpools = new ArrayList<String>();
							for (Entity epool : epools) {
								vmips.add(epool.get("ips"));
								allpools.add(epool.get("pool"));
							}
							EmailNotify.notifyUnhealthyPool(mname, subtype, id, epools, euser, bcc, subject, eStart + " PT", eEnd + " PT", duration, contact);
							try {
								MafDao.logMafScheduleEmail(null, subject, mname, subtype + " " + id, null, vmips.toString(), allpools.toString(), eStart + " PT", eEnd + " PT", euser, contact);
							} catch (Exception e) {
								LOG.ERROR(this, "Failed to log email sent to C3 pool owner in DB");
							}
						} catch (Exception e) {
							LOG.ERROR(this, e, "Failed to notify " + euser + " of unhealthy C3 pools");
						}
					}

					if (pools.size() > 0) {
						message = message + "Notified all the unhealthy C3 pool owners. ";
					} else {
						message = message + "No unhealthy C3 pools found. ";
					}
				}
				if (tessLive.size() > 0) {
					StringBuilder sb = new StringBuilder();
					HashMap<String,List<String>> tessUnhealthyPools = new HashMap<String,List<String>>();
					int ufesPodCount = 0;
					MAF.tessHealthCheck(tessLive, sb, tessUnhealthyPools, ufesPodCount, " " + user + " scheduling/notifying",
							assetMetadataMap, assetPodsMap, assetMetadataLockMap, assetPodsLockMap);
					HashMap<String, List<Entity>> userPoolsMap = new HashMap<String, List<Entity>>();

					for (Map.Entry<String, List<String>> entry : tessUnhealthyPools.entrySet()) {
						String pool = entry.getKey();
						List<String> pips = entry.getValue();
						String pipsListStr = pips.toString();
						String pipsStr = pipsListStr.substring(1, pipsListStr.length()-1);
						try {
							String[] nug = pool.split("\\|");
							String namespace = nug[0];
							String cluster = nug[1];
							String asAttr = nug[2];
							String asValue = nug[3];

							List<String> userList = new ArrayList<String>();
							try {
								String account = TessAccountService.getAccountByNamespace(namespace);
								String group = TessAccountService.getGroupByAccount(account);
								userList = getTessNotificationUsers(group);
							} catch (Exception e) {
								LOG.ERROR(this, e, "Exception fetching users for Tess pool: " + pool);
							}
							if (!(userList.size() > 0)) {
								String duser = PaasContext.getProperty("ctx.mail.maf.tess.notify.to", "DL-eBay-tess-fleet");
								userList.add(duser);
							}

							String spool = pool;
							if (asAttr.startsWith("applicationservice.cms.tess.io") || asAttr.startsWith("apps.tess.io") || asAttr.startsWith("application.tess.io")) {
								spool = asValue;
							} else {
								spool = asAttr;
							}
							Entity epool = new Entity(Entity.TESS_SERVICE, "pool", spool);
							epool.set("pool", spool);
							epool.set("ips", pipsStr);
							epool.set("namespace", namespace);
							epool.set("cluster", cluster);

							for (String auser : userList) {
								if (userPoolsMap.containsKey(auser)) {
									List<Entity> epools = userPoolsMap.get(auser);
									epools.add(epool);
									userPoolsMap.put(auser, epools);
								} else {
									List<Entity> epools = new ArrayList<Entity>();
									epools.add(epool);
									userPoolsMap.put(auser, epools);
								}
							}
						} catch (Exception e) {
							LOG.ERROR(this, e, "Failed to fetch owners of unhealthy Tess pool: " + pool);
						}
					}

					String bcc = PaasContext.getProperty("ctx.mail.maf.notify.to") + "," + user + "@ebay.com";
					String subject = "Unhealthy Tess Pool Notification";
					for (Map.Entry<String, List<Entity>> entry : userPoolsMap.entrySet()) {
						String euser = entry.getKey();
						try {
							List<Entity> epools = entry.getValue();
							List<String> pips = new ArrayList<String>();
							List<String> pools = new ArrayList<String>();
							for (Entity epool : epools) {
								pips.add(epool.get("ips"));
								String cluster = epool.get("cluster");
								String namespace = epool.get("namespace");
								String spool = epool.get("pool");
								pools.add(cluster + "|" + namespace + "|" + spool);
							}
							EmailNotify.notifyUnhealthyTessPool(mname, subtype, id, epools, euser, bcc, subject, eStart + " PT", eEnd + " PT", duration, contact);
							try {
								MafDao.logMafScheduleEmail(null, subject, mname, subtype + " " + id, null, pips.toString(), pools.toString(), eStart + " PT", eEnd + " PT", euser, contact);
							} catch (Exception e) {
								LOG.ERROR(this, "Failed to log email sent to tess pool owner in DB");
							}
						} catch (Exception e) {
							LOG.ERROR(this, e, "Failed to notify " + euser + " of unhealthy Tess pools");
						}
					}

					if (tessUnhealthyPools.size() > 0) {
						message = message + "Notified all the unhealthy Tess pool owners.";
					} else {
						message = message + "No unhealthy Tess pools found.";
					}
				}
			} else {
				message = "Notifying unhealthy pool owners is supported for C3 and Tess only.";
			}

			scheduleResult.message = message;
		}

		return scheduleResult;
	}
	*/

	public void postMafScheduleToTess(List<String> tessLive, String eStart, String eEnd, String jobid, String mname,
			String subtype, String id, String contact, String user) {
		HashMap<String, List<String>> azAssetList = new HashMap<String, List<String>>();
		for (String assetid : tessLive) {
			String az = null;
			String cluster = null;
			try {
				TessComputeNode tci = TessClusterInfoDBAccess.getClusterByAsset(assetid);
				az = tci.getAz();
				cluster = tci.getCluster();
			} catch (Exception e) {
				LOG.ERROR(MAF.class, e, "Cluster/AZ is null for: " + assetid);
			}
			if (StringUtils.isNotBlank(az) && StringUtils.isNotBlank(cluster)) {
				String key = az+"|"+cluster;
				if (azAssetList.containsKey(key)) {
					List<String> acList = azAssetList.get(key);
					acList.add(assetid);
					azAssetList.put(key, acList);
				} else {
					List<String> acList = new ArrayList<String>();
					acList.add(assetid);
					azAssetList.put(key, acList);
				}
			}
		}
		
		SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");					
		sdf.setTimeZone(TimeZone.getTimeZone("GMT-7"));
		Date lsdate = null;
		Date ledate = null;
		try {
			lsdate = sdf.parse(eStart);
			ledate = sdf.parse(eEnd);
		} catch (ParseException e1) {
			LOG.ERROR(MAF.class, e1, "MT string to UTC string parse exception");
		}
		
		SimpleDateFormat utcFormat = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'");
		utcFormat.setTimeZone(TimeZone.getTimeZone("UTC"));
		String usdate = utcFormat.format(lsdate);
		String uedate = utcFormat.format(ledate);
		
		for (Map.Entry<String, List<String>> entry : azAssetList.entrySet()) {
			String key = entry.getKey();
			String[] nug = key.split("\\|");
			String az = nug[0];
			String cluster = nug[1];
			List<String> aList = entry.getValue();
			try {
				if(setTessAssetsInMaintenance("maf-job-"+jobid, mname+ " - " + subtype + " " + id, az, cluster,
						contact, user, usdate, uedate, aList)) {
					LOG.INFO(this, "Successfully posted MAF schedule to Tess for: " + az + "|" + cluster + "|" + aList.toString());
				} else {
					LOG.INFO(this, "Failed to post MAF schedule to Tess for: " + az + "|" + cluster + "|" + aList.toString());
				}
			} catch (Exception e) {
				LOG.ERROR(this, e, "Exception posting MAF schedule to Tess for: " + az + "|" + cluster + "|" + aList.toString());
			}
		}
	}
	
	/**
	 * Reschedule peripheral maintenance.
	 *
	 * @param source The target type provided by user
	 * @param target The target provided by user
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request
	 * @param uriInfo
	 * @param mainttype Form parameter: mainttype
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@POST
	@Path("rescheduleperipheral")
	@Produces("application/json")
	public Response reschedulePeripheral(
			@FormParam("mainttype") String mainttype,
			@FormParam("source") String source,
			@FormParam("target") String target,
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers, 
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		EntityResponse r = new EntityResponse("reschedulePeripheral", "reschedulePeripheral", uriInfo, headers, request);
		try {

			String description = null;
			
			if (StringUtils.equalsIgnoreCase(source, "rack")) {
				description = "Rack: " + target.trim();
			} else if (StringUtils.equalsIgnoreCase(source, "parenttag")) {
				description = "Chassis: " + target.trim();
			} else if (StringUtils.equalsIgnoreCase(source, "switch")) {
				description = "Switch: " + target.trim();
			} else if (StringUtils.equalsIgnoreCase(source, "asset")) {
				description = "Asset: " + target.trim();
			} 

			String message = reschedulePeripheralCore(mainttype, description);
			EntityResult result = new EntityResult();
			r.getStatus().setStatusCode(PaasStatus.OK);
			Entity pdetails = new Entity(Entity.MAF_SERVICE, mainttype + " Maintenance", description);
			result.setResult(pdetails);
			r.setResult(result);
			r.getStatus().setMessage(message);

		} catch (Exception e) {
			LOG.ERROR(this, e, "Exception while rescheduling " + mainttype + " maintenance: "+ uriInfo.getPath());
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.getStatus().setMessage("Failed to reschedule.");
			return r.finish(output, callback, "/dashboard/maf/result.jsp", e);
		}

		return r.finish(output, callback, "/dashboard/maf/result.jsp");
	}

	private String reschedulePeripheralCore(String mainttype, String description) throws Exception {
		String message = null;
		String jobid = MafDao.getExistingJobid(mainttype + " Maintenance", description);
		if (jobid != null) {
			int count = MafDao.hasEnabledHosts(jobid);
			if (count > 0) {
				String duration = MafDao.getExistingJobDuration(jobid);
				List<Entity> aList = MafDao.getRescheduledAssets(jobid);
				if (aList.size() > 0) {
					message = "Rescheduled successfully.";

					Calendar c = Calendar.getInstance();
					c.set(Calendar.SECOND, 0);
					c.set(Calendar.MILLISECOND, 0);
					int mod = c.get(Calendar.MINUTE) % 10;
					c.add(Calendar.MINUTE, 10-mod);
					long startMsec = c.getTimeInMillis();

					MafDao.createSchedule(jobid, new java.sql.Timestamp(startMsec), Integer.parseInt(duration), "scheduled");
					String scheduleId = MafDao.getMaxScheduleId();
					for (Entity host : aList) {
						String assetid = host.get("assetid");
						String maintid = host.get("maintid");
						String tessjira = host.get("tessjira");
						MafDao.addAsset(scheduleId, assetid, host.get("fqdn"), host.get("az"), host.get("type"), host.get("rr"), null, null, maintid, tessjira);
					}
				} else {
					message = "Did not find any assets in rescheduled/failed status.";
				}
			} else {
				message = "No active maintenance found for " + description;
			}
		} else {
			message = "No active maintenance found for " + description;
		}
		return message;
	}
	
	public static void uncordon(HashMap<String, String> amap, String user) {
		List<String[]> uncordonTargets = new ArrayList<String[]>();
		for (Map.Entry<String, String> entry : amap.entrySet()) {
			uncordonTargets.add(new String[] { entry.getKey(), entry.getValue() });
		}

		List<String> uncordonErrors = Collections.synchronizedList(new ArrayList<String>());
		ExecutorService uncordonExecutorService = PaasContext.newFixedThreadPool(100, 3000);
		List<Future<Void>> uncordonFutures = new ArrayList<Future<Void>>();
		try {
			for (final String[] target : uncordonTargets) {
				final String assetid = target[0];
				final String ticket = target[1];
				uncordonFutures.add(uncordonExecutorService.submit(new Callable<Void>() {
					@Override
					public Void call() throws Exception {
						try {
							//uncordon the node
							TessSetCordonRequest req = new TessSetCordonRequest(assetid, null);
							PerformResponse res = req.perform();
							
							String msg = "";
							if (!res.getStatus()) {
								if (StringUtils.isNotBlank(ticket)) {
									boolean updated = JiraClient.updateTicket(ticket, "Canceled maintenance, failed to uncordon "+assetid +
											": " + res.getResult());
									if (updated) {
										msg = "Updated and leaving " + ticket + " open.";
									} else {
										msg = "Leaving " + ticket + " open.";
									}
								}
								LOG.INFO(MAF.class, "Failed to uncordon the tess node: " + assetid + ". " + msg);
								uncordonErrors.add("Failed to uncordon: " + assetid);
							} else {
								//close jira
								if (StringUtils.isNotBlank(ticket)) {
									JiraClient jclient = JiraClient.getJiraClient();
									boolean closed = jclient.closeJiraTicket(ticket, "Canceled maintenance, uncordoned "+assetid, user);
									if (closed) {
										msg = "Closed " + ticket + ".";
									} else {
										msg = "Failed to close " + ticket + ".";
									}
								}
								LOG.INFO(MAF.class, "Uncordoned the tess node: " + assetid + ". " + msg);
							}
						} catch (Exception e) {
							LOG.ERROR(MAF.class, e, "Exception while uncordoning : " + assetid);
							uncordonErrors.add("Exception while uncordoning: " + assetid);
						}
						return null;
					}
				}));
			}
		} finally {
			try {
				uncordonExecutorService.shutdown();
				uncordonExecutorService.awaitTermination(2, TimeUnit.MINUTES);
			} catch (Exception ignore) {
				// ignore
			}
		}
		if (uncordonErrors.size() > 0) {
			LOG.INFO(MAF.class, "Uncordon errors: " + uncordonErrors);
		}
	}
	
	
	public static List<Entity> checkPoolHealth(String hosts, List<String> warmcache, List<String> uplist) {
		
		final String query = PaasContext.getProperty("maf.peripheral.health.uri");
		List<Entity> healthResult = new ArrayList<Entity>();

		try {
			if (hosts != null) {
				JSONObject request = new JSONObject();
				request.put("hostlist", hosts);
				StringEntity stEntity;
				HttpEntity httpEntity = null;
				if (request != null && (request instanceof JSONObject)) {
					stEntity = new StringEntity(request.toString(), "UTF-8");
					stEntity.setContentType("application/json");
					httpEntity = stEntity;
				}
				String response = null;
				try {
					response = NetworkUtil.perform(query, httpEntity, NetworkUtil.OpType.POST, null, null,null,null, 
							null, NetworkUtil.POST_TIMEOUT, false);
					LOG.INFO(MAF.class, "Peripheral health api response: " + response);
				} catch (Exception e) {
					LOG.INFO(MAF.class, e, e.getMessage());
				}
				JSONObject result = null;
				if (!StringUtils.isBlank(response)) {
					result = JSONObject.fromObject(response);
				}
				if (result != null && result.containsKey("result")) {
					JSONArray jarr = result.getJSONArray("result");				
					for(int i = 0; i < jarr.size() ; i++){
						JSONObject pkg = jarr.getJSONObject(i);
						String host = pkg.getString("hostname");
						if (!hosts.contains(host)) {
							continue;
						}
						String assetid = null;
						String rr = "RR-Openstratus";
						String sping = "down";
						if (NetworkUtil.ping(host, 1)) {
							sping = "up";
						}
						EntityResult res = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(), "server:" + host, 1, false);
						if (res.getTotalNum() == 1) {
							Entity nodeserver = res.getSingle();
							assetid = nodeserver.get(StateConstants.ASSETID);
							rr = nodeserver.get(StateConstants.RESERVED_RESOURCE);
						}
						Entity ehealth = new Entity(Entity.HEALTH_SERVICE, "status", host);
						ehealth.set("assetid", assetid);
						ehealth.set("hostname", host);
						ehealth.set("rr", rr);
						ehealth.set("ping_status", sping);
						ehealth.set("salt_status", pkg.getString("salt-status"));
						ehealth.set("app_status", pkg.getString("pool-health"));
						ehealth.set("unhealthy_apps", pkg.containsKey("unhealthy-pools") ? pkg.getString("unhealthy-pools") : "-");
						if (pkg.containsKey("unhealthy-pools")) {
							String epools = pkg.getString("unhealthy-pools");
							StringTokenizer st = new StringTokenizer(epools, ",");
							while (st.hasMoreTokens()) {
								String epool = st.nextToken().trim();
								if (!uplist.contains(epool)) {
									uplist.add(epool);
								}
							}
						}
						ehealth.set("advance_notice", pkg.getString("advance-notice"));
						ehealth.set("comment", pkg.getString("comment"));
						healthResult.add(ehealth);
					}
				}
			}
			
			if (warmcache.size() > 0) {
				for (String assetid : warmcache) {
					Entity ehealth = new Entity(Entity.HEALTH_SERVICE, "status", assetid);
					ehealth.set("assetid", assetid);
					ehealth.set("hostname", "warmcache");
					ehealth.set("rr", "RR-Openstratus");
					ehealth.set("ping_status", null);
					ehealth.set("salt_status", null);
					ehealth.set("app_status", null);
					ehealth.set("unhealthy_apps", "-");
					ehealth.set("advance_notice", "0");
					ehealth.set("comment", null);
					healthResult.add(ehealth);
				}
			}
			
			return healthResult;
		} catch (Exception e) {
			LOG.ERROR(MAF.class, e, "Exception checking peripheral pool health.");
			return null;
		}
	}
	
	public static List<Entity> checkPoolHealthNew(HashMap<String, Entity> eList, String hosts, List<String> warmcache, List<String> uplist) {

		List<Entity> healthResult = new ArrayList<Entity>();
		List<String> prodVpcs = PaasContext.getListProperty("patching.prod.vpcs");
		// hv/hosts->pools map, pools->targeted_vms map
		HashMap<String, List<String>> hvPoolsMap = new HashMap<String, List<String>>();
		HashMap<String, List<String>> poolsVmsMap = new HashMap<String, List<String>>();
		List<String> dbClusters = new ArrayList<String>();
		HashMap<String, String> poolHealth = new HashMap<String, String>();

		try {
			if (hosts != null) {
				// get salt status for all hosts
				String shosts = hosts.replaceAll("\\s", "");
				PaasResponse p = new PaasResponse("saltStatus", shosts, null, null, null);
				HashMap<String, String> smap = SaltManager.getInstance().checkSaltStatus(p, shosts);

				// for all HVs, get all vms and their pools/db_clusters fromn DB
				String[] inputlist = hosts.split("[\\s,]+");
				for (String host : inputlist) {
					String az = StateServer.getInstance().getHypervisorAZ(host);
					if (StringUtils.isNotBlank(az)) {
						try {
							String shortFqdn = host.substring(0, host.indexOf("."));
							List<Entity> vms = MafDao.getVmDetails(az, shortFqdn);
							for (Entity vm : vms) {
								String status = vm.get("status");
								String vpc = vm.get("vpc");
								String vmip = vm.get("ip");
								// if (StringUtils.equalsIgnoreCase(status, "error")) {
								if (!prodVpcs.contains(vpc)) {
									continue;
								} else {
									String type = vm.get("type");

									if (StringUtils.equalsIgnoreCase(type, "cms")) {
										String pool = vm.get("pool");

										List<String> poolList = new ArrayList<String>();
										if (hvPoolsMap.containsKey(host)) {
											poolList = hvPoolsMap.get(host);
										}
										if (!poolList.contains(pool)) {
											poolList.add(pool);
										}
										hvPoolsMap.put(host, poolList);

										String vmfqdn = null;
										EntityResult result = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(), "vm:" + vmip, 1, false);
										Entity vmIndex = result.getSingle();
										if (vmIndex != null) {
											vmfqdn = vmIndex.get(StateConstants.HOSTNAME);

											List<String> vmList = new ArrayList<String>();
											if (poolsVmsMap.containsKey(pool)) {
												vmList = poolsVmsMap.get(pool);
											}
											vmList.add(vmfqdn);
											poolsVmsMap.put(pool, vmList);
										}

									} else if (StringUtils.equalsIgnoreCase(type, "db")) {
										String dbtype = vm.get("attribute");
										String cluster = vm.get("pool");
										String pool = "db_cluster:" + cluster;
										dbClusters.add(dbtype + "/" + cluster + "/" + vpc);

										List<String> poolList = new ArrayList<String>();
										if (hvPoolsMap.containsKey(host)) {
											poolList = hvPoolsMap.get(host);
										}
										if (!poolList.contains(pool)) {
											poolList.add(pool);
										}
										hvPoolsMap.put(host, poolList);
									}
								}
							}
						} catch (Exception e) {
							LOG.ERROR(MAF.class, "Exception occured while retrieving VM info for HV: " + host);
						}
					}
				}

				// for all poolsVmsMap -> get health status and healthy %
				for (Map.Entry<String, List<String>> entry : poolsVmsMap.entrySet()) {
					String app = entry.getKey();
					List<String> vms = entry.getValue();
					Entity res = ProctorManager.getInstance().checkPaasAppHealthMaf(app, vms);
					String status = res.get("status");
					String healthypercent = res.get("healthyPercent");
					String response = null;
					if (StringUtils.equals(status, "healthy")) {
						response = status;
					} else {
						response = status + "/" + healthypercent;
					}
					poolHealth.put(app, response);
				}

				// for all dbClusters -> get health status
				for (String dbCluster : dbClusters) {
					String[] nug = dbCluster.split("/");
					String status = null;
					PaasResponse r = new PaasResponse("dbHealth", nug[1], null, null, null);
					if (ProctorManager.getInstance().checkDbClusterHealth(r, nug[0], nug[1], nug[2])) {
						status = "healthy";
					} else {
						status = "unhealthy";
					}
					poolHealth.put("db_cluster:" + nug[1], status);
				}

				for (String host : inputlist) {
					String assetid = null;
					String rr = "RR-Openstratus";
					String sping = "down";
					if (NetworkUtil.ping(host, 1)) {
						sping = "up";
					}
					EntityResult res = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(), "server:" + host, 1, false);
					if (res.getTotalNum() == 1) {
						Entity nodeserver = res.getSingle();
						assetid = nodeserver.get(StateConstants.ASSETID);
						rr = nodeserver.get(StateConstants.RESERVED_RESOURCE);
					}
					Entity ehealth = new Entity(Entity.HEALTH_SERVICE, "status", host);
					ehealth.set("assetid", assetid);
					ehealth.set("hostname", host);
					ehealth.set("rr", rr);
					ehealth.set("ping_status", sping);
					ehealth.set("lom_status", eList.get(assetid).get("lom_status"));
					ehealth.set("salt_status", smap.get(host));

					if (hvPoolsMap.containsKey(host)) {
						List<String> pools = hvPoolsMap.get(host);
						String status = "healthy";
						String advNotice = "1";
						String comment = null;
						List<String> unhealthyPools = new ArrayList<String>();
						for (String pool : pools) {
							try {
								String result = poolHealth.get(pool);
								if (!StringUtils.equals(result, "healthy")) {
									status = "unhealthy";
									if (pool.startsWith("db_cluster")) {
										unhealthyPools.add(pool);
										advNotice = "3";
										if (StringUtils.isBlank(comment)) {
											comment = "db vms";
										} else {
											if (!comment.contains("db vms")) {
												comment += ",db vms";
											}
										}
										if (!uplist.contains(pool)) {
											uplist.add(pool);
										}
									} else {
										String[] nug = result.split("/");
										advNotice = "2";
										if (StringUtils.equals(nug[0], "unknown")) {
											status = "unknown";
											if (StringUtils.isBlank(comment)) {
												comment = pool + " health is unknown";
											} else {
												comment += "," + pool + " health is unknown";
											}
										} else {
											String fpool = pool + " (" + nug[1] + ")";
											unhealthyPools.add(fpool);
											if (StringUtils.isBlank(comment)) {
												comment = "pool vms";
											} else {
												if (!comment.contains("pool vms")) {
													comment += ",pool vms";
												}
											}
											if (!uplist.contains(fpool)) {
												uplist.add(fpool);
											}
										}
									}
								}
							} catch (Exception e) {
								LOG.ERROR(MAF.class, e, "Exception parsing pool health result for: " + pool);
								continue;
							}
						}
						String unpools = "-";
						if (unhealthyPools.size() > 0) {
							String str = unhealthyPools.toString();
							unpools = str.substring(1, str.length() - 1);
						}
						ehealth.set("app_status", status);
						ehealth.set("unhealthy_apps", unpools);
						ehealth.set("advance_notice", advNotice);
						ehealth.set("comment", comment);
					} else {
						ehealth.set("app_status", "healthy");
						ehealth.set("unhealthy_apps", "-");
						ehealth.set("advance_notice", "1");
						ehealth.set("comment", null);
					}
					healthResult.add(ehealth);

				}
			}

			if (warmcache.size() > 0) {
				for (String assetid : warmcache) {
					Entity ehealth = new Entity(Entity.HEALTH_SERVICE, "status", assetid);
					ehealth.set("assetid", assetid);
					ehealth.set("hostname", "warmcache");
					ehealth.set("rr", "RR-Openstratus");
					ehealth.set("ping_status", null);
					ehealth.set("lom_status", eList.get(assetid).get("lom_status"));
					ehealth.set("salt_status", null);
					ehealth.set("app_status", null);
					ehealth.set("unhealthy_apps", "-");
					ehealth.set("advance_notice", "0");
					ehealth.set("comment", null);
					healthResult.add(ehealth);
				}
			}

			return healthResult;

		} catch (Exception e) {
			LOG.ERROR(MAF.class, e, "Exception checking C3 pool health.");
			return null;
		}
	}
	
	public static List<Entity> checkServerHealth(HashMap<String, Entity> eList, List<String> fqdns, List<String> warmcache, String rr) {
		return checkServerHealth(eList, fqdns, warmcache, rr, SaltManager.SALT_NORESP_RETRIES, NetworkUtil.DATA_TIMEOUT);
	}

	private static List<Entity> checkServerHealth(HashMap<String, Entity> eList, List<String> fqdns, List<String> warmcache,
			String rr, int saltRetries, int saltTimeout) {
		
		List<Entity> healthResult = new ArrayList<Entity>();

		try {
			if (fqdns.size() > 0) {
				String str = fqdns.toString();
				String shosts = str.substring(1, str.length()-1);
				String hosts = shosts.replaceAll("\\s", "");
				PaasResponse p = new PaasResponse("saltStatus", hosts, null, null, null);
				HashMap<String, String> smap = SaltManager.getInstance().checkSaltStatus(p, hosts, saltRetries, saltTimeout);
				
				for (String host : fqdns) {
					String assetid = null;
					String sping = "down";
					if (NetworkUtil.ping(host, 1)) {
						sping = "up";
					}
					EntityResult res = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(), "server:" + host, 1, false);
					if (res.getTotalNum() == 1) {
						Entity nodeserver = res.getSingle();
						assetid = nodeserver.get(StateConstants.ASSETID);
					}
					Entity ehealth = new Entity(Entity.HEALTH_SERVICE, "status", host);
					ehealth.set("assetid", assetid);
					ehealth.set("hostname", host);
					ehealth.set("rr", rr);
					ehealth.set("ping_status", sping);
					ehealth.set("lom_status", eList.get(assetid).get("lom_status"));
					ehealth.set("salt_status", smap.get(host));
					healthResult.add(ehealth);
				}
			}
			
			if (warmcache.size() > 0) {
				for (String assetid : warmcache) {
					Entity ehealth = new Entity(Entity.HEALTH_SERVICE, "status", assetid);
					ehealth.set("assetid", assetid);
					ehealth.set("hostname", "warmcache");
					ehealth.set("rr", rr);
					ehealth.set("ping_status", null);
					ehealth.set("lom_status", eList.get(assetid).get("lom_status"));
					ehealth.set("salt_status", null);
					healthResult.add(ehealth);
				}
			}
			return healthResult;
		} catch (Exception e) {
			LOG.ERROR(MAF.class, e, "Exception checking server health.");
			return null;
		}
	}
	
	private String openTessTicket(String asset, String fqdn, String user, String jobid, String start, String end) {
		
		String title = "MAF asset maintenance - Cordon request";
		StringBuilder desc = new StringBuilder();
		desc.append("Downtime is expected for the following asset during MAF Peripheral maintenance: ").append("\n\n");
		desc.append("Asset: ").append(asset).append("\n");
		desc.append("Fqdn: ").append(fqdn).append("\n\n");
		desc.append("MAF jobid: ").append(jobid).append("\n");
		desc.append("Maintenance start time: ").append(start).append(" PST").append("\n");
		desc.append("Maintenance end time: ").append(end).append(" PST").append("\n\n");
		desc.append("The node will be uncordoned by MAF once the maintenance is completed.");
		String description = desc.toString();
		String ticketId = null;
		try {
			JiraClient jclient = JiraClient.getJiraClient();
			ticketId = jclient.createTessTicket(JiraClient.TYPES.TESS, title, description, user);			
		} catch (Exception e) {
			LOG.ERROR(this, e, "Exception occured while creating MAF-tess ticket.");
		}
		return ticketId;
	}
	
	public void notifySchedule(String jobid, String maintType, String subtype, String id, String hvlist, String start, String end, String duration, String contact) {
		HashMap<String, List<Entity>> userMap = new HashMap<String, List<Entity>>();
		
		String[] hlist = hvlist.split("[\\s,]+");
		for (String fqdn : hlist) {
			if (!NetworkUtil.ping(fqdn, 1)) {
				continue;
			} else {
				String az = StateServer.getInstance().getHypervisorAZ(fqdn);
				if (StringUtils.isNotBlank(az)) {
					//get VM details and member information
					try {
						String shortFqdn = fqdn.substring(0, fqdn.indexOf("."));
						List<Entity> vms = MafDao.getVmDetails(az, shortFqdn);
						for (Entity vm : vms) {
							String status = vm.get("status");
							if (StringUtils.equalsIgnoreCase(status, "error")) {
								continue;
							} else {
								String type = vm.get("type");
								String pool = vm.get("pool");
								String pname = vm.get("pname");
								String dlinfo = null;
								
								if (StringUtils.equalsIgnoreCase(type, "cms")) {
									String app = "ApplicationService[@resourceId=\"" + pool + "\"]";
									Entity uData = StateServer.getInstance().getAppUserData(app);
									boolean hasAuthRoles = false;
									if (uData != null) {
										String managedBy = uData.get("managedBy");
										String authRoles = uData.get("authRoles");
										LOG.INFO(this, "App details: " + app + ", managedby: " + managedBy + ", authRoles: " + authRoles);
										if (StringUtils.isNotBlank(authRoles)) {
											dlinfo = authRoles;
											hasAuthRoles = true;
										}
									}
									// Get escalation object from CMS
									if (!hasAuthRoles) {
										LOG.INFO(this, "Fetching escalation data from CMS since no userData found for app: " + app);
										dlinfo = StateServer.getInstance().getAppDL(app);
									}
								} else if (StringUtils.equalsIgnoreCase(type, "project")) {
									dlinfo = MafDao.getProjectMembers(pname);
								}
								
								String[] userlist = dlinfo.split("[\\s,]+");
								for (String user : userlist) {
									user = user.trim();
									if (user.endsWith("@ebay.com")) {
										user = user.substring(0, user.indexOf("@ebay.com"));
									}
									if (userMap.containsKey(user)) {
										List<Entity> evms = userMap.get(user);
										evms.add(vm);
										userMap.put(user, evms);
									} else {
										List<Entity> evms = new ArrayList<Entity>();
										evms.add(vm);
										userMap.put(user, evms);
									}
								}
							}							
						}
					} catch (Exception e) {
						LOG.ERROR(this, "Exception occured while retrieving VM info for HV: " + fqdn);
					}
				}
			}		
		}
		
		final String notificationBcc = getMafNotifyRecipientsForJob(jobid);
		List<Callable<Void>> notificationTasks = new ArrayList<Callable<Void>>();
		for (Map.Entry<String, List<Entity>> entry : userMap.entrySet()) {
			String user = entry.getKey();
			if (PaasContext.getListProperty("maf.email.skip.users").contains(user)) {
				continue;
			} else {
				if (user.indexOf("@") < 0) {
					user = user + PaasContext.getProperty("ctx.mail.signature");
				}
				final String emailTo = user;
				final List<Entity> evms = new ArrayList<Entity>(entry.getValue());
				notificationTasks.add(new Callable<Void>() {
					@Override
					public Void call() throws Exception {
						String bcc = notificationBcc;
						String subject = "Planned " + subtype + " Maintenance Notification";
						try {
							EmailNotify.notifyMaintenanceSchedule(maintType, subtype, id, evms, emailTo, bcc, subject, start, end, duration, contact);
						} catch (Exception e) {
							LOG.ERROR(MAF.this, "Failed to notify maitenance schedule to VM owners");
						}
						List<String> vmips = new ArrayList<String>();
						for (Entity vm : evms) {
							vmips.add(vm.get("ip"));
						}
						try {
							MafDao.logMafScheduleEmail(jobid, subject, maintType, subtype + " " + id, null, vmips.toString(), null, start, end, emailTo, contact);
						} catch (Exception e) {
							LOG.ERROR(MAF.this, "Failed to log email sent to VM owner in DB");
						}
						return null;
					}
				});
			}
		}
		executeMafNotificationTasks(notificationTasks, "VM owner");
	}
	
	public void notifyTessSchedule(String jobid, String maintType, String subtype, String id, List<String> assets, String start, String end, String duration, String contact) {
		HashMap<String, List<Entity>> userMap = new HashMap<String, List<Entity>>();
		HashMap<String, List<Entity>> podMap = new HashMap<String, List<Entity>>();
		
		for (String assetid : assets) {
			String cluster = null;
			try {
				TessComputeNode tci = TessClusterInfoDBAccess.getClusterByAsset(assetid);
				cluster = tci.getCluster();
			} catch (Exception e) {
				LOG.ERROR(MAF.class, e, "Cluster is null for: " + assetid);
			}
			TessGetPodRequest req = new TessGetPodRequest(assetid);
			GetPodPerfromResponse resp = (GetPodPerfromResponse)req.perform();
			if (resp.getStatus()) {
				JsonObject res1 = resp.getGsonResult();
				JsonArray pods = res1.getAsJsonArray("response");
				if (pods.size() > 0) {
					for (int i=0; i < pods.size(); i++) {
						JsonObject pod = pods.get(i).getAsJsonObject();
						try {
							JsonObject podMetadata = pod.getAsJsonObject("metadata");
							String namespace = podMetadata.get("namespace").getAsString();
							
							if (PaasContext.getSetProperty("maf.ignore.pod.namespaces").contains(namespace)) {
								LOG.INFO(this, "Skipping pod from namespace: " + namespace + " - " + pod.getAsJsonObject("status").get("podIP").getAsString());
								continue;
							} else {										
								JsonObject annotations = podMetadata.getAsJsonObject("annotations");
								JsonObject status = pod.getAsJsonObject("status");
								String phase = status.get("phase").getAsString();
								if (StringUtils.equalsIgnoreCase(phase, "Running")) {
									String ip = status.get("podIP").getAsString();
									String fqdn = "-";
									if (annotations.has("naming.tess.io/assigned-fqdn")) {
										fqdn = annotations.get("naming.tess.io/assigned-fqdn").getAsString();
									} else {
										fqdn = podMetadata.get("name").getAsString();
									}
									Entity epod = new Entity(Entity.TESS_SERVICE, "pod", ip);
									epod.set("ip", ip);
									epod.set("fqdn", fqdn);
									epod.set("namespace", namespace);
									epod.set("cluster", cluster);
									if (podMap.containsKey(namespace)) {
										List<Entity> epods = podMap.get(namespace);
										epods.add(epod);
										podMap.put(namespace, epods);
									} else {
										List<Entity> epods = new ArrayList<Entity>();
										epods.add(epod);
										podMap.put(namespace, epods);
									}
								} else {
									LOG.INFO(this, "Skipping pod with status: " + phase + " - " + status.get("podIP").getAsString());
								}
							}
						} catch (Exception e) {
							//LOG.ERROR(this, e, "Exception occurred while fetching one of the pods details for " + assetid + " - " + pod.getJSONObject("status").getString("podIP"));
							LOG.ERROR(this, e, "Exception occurred while fetching one of the pods details for " + assetid);
							continue;
						}
					}
				}
			}
		}
		
		//get users for each namespace
		HashMap<String, List<String>> userNamespaceMap = new HashMap<String, List<String>>();
		for (Map.Entry<String, List<Entity>> entry : podMap.entrySet()) {
			String namespace = entry.getKey();
			try {
				String account = TessAccountService.getAccountByNamespace(namespace);
				String group = TessAccountService.getGroupByAccount(account);
				List<String> users = getTessNotificationUsers(group);
				if (users.isEmpty()) {
					users.add(PaasContext.getProperty("ctx.mail.maf.tess.notify.to", "DL-eBay-tess-fleet"));
				}
				for (String user : users) {
					if (userNamespaceMap.containsKey(user)) {
						List<String> ns = userNamespaceMap.get(user);
						ns.add(namespace);
						userNamespaceMap.put(user, ns);
					} else {
						List<String> ns = new ArrayList<String>();
						ns.add(namespace);
						userNamespaceMap.put(user, ns);
					}
				}
			} catch (Exception e) {
				LOG.ERROR(this, "Exception occurred while fetching users for namespace: " + namespace);
				continue;
			}
		}
		
		//prepare userPodMap
		for (Map.Entry<String, List<String>> entry : userNamespaceMap.entrySet()) {
			String user = entry.getKey();
			List<String> allns = entry.getValue();
			List<Entity> totalUserPodList = new ArrayList<Entity>();
			for (String ns : allns) {
				List<Entity> epods = podMap.get(ns);
				totalUserPodList.addAll(epods);
			}
			userMap.put(user, totalUserPodList);
		}
		
		final String notificationBcc = PaasContext.getProperty("ctx.mail.maf.notify.to");
		List<Callable<Void>> notificationTasks = new ArrayList<Callable<Void>>();
		for (Map.Entry<String, List<Entity>> entry : userMap.entrySet()) {
			String user = entry.getKey();
			if (PaasContext.getListProperty("maf.email.skip.users").contains(user)) {
				continue;
			} else {
				if (user.indexOf("@") < 0) {
					user = user + PaasContext.getProperty("ctx.mail.signature");
				}
				final String emailTo = user;
				final List<Entity> epods = new ArrayList<Entity>(entry.getValue());
				notificationTasks.add(new Callable<Void>() {
					@Override
					public Void call() throws Exception {
						String bcc = notificationBcc;
						String subject = "Planned " + subtype + " Maintenance Notification";
						try {
							EmailNotify.notifyTessMaintenanceSchedule(maintType, subtype, id, epods, emailTo, bcc, subject, start, end, duration, contact);
						} catch (Exception e) {
							LOG.ERROR(MAF.this, "Failed to notify maitenance schedule to Tess pod owners");
						}
						List<String> podips = new ArrayList<String>();
						for (Entity pod : epods) {
							podips.add(pod.get("ip"));
						}
						try {
							MafDao.logMafScheduleEmail(jobid, subject, maintType, subtype + " " + id, null, podips.toString(), null, start, end, emailTo, contact);
						} catch (Exception e) {
							LOG.ERROR(MAF.this, "Failed to log email sent to pod owner in DB");
						}
						return null;
					}
				});
			}
		}
		executeMafNotificationTasks(notificationTasks, "Tess pod owner");
	}
	
	public void notifyMAFSchedule(String maintType, List<Entity> schedules, String duration, String owner) {
		HashMap<String, List<Entity>> userMap = new HashMap<String, List<Entity>>();
		
		for (Entity schedule : schedules) {
			String stime = schedule.get("timestamp");
			String hvalist = schedule.get("hosts");
			String hvlist = hvalist.substring(1, hvalist.length()-1);
			if (StringUtils.equalsIgnoreCase(stime, "not_scheduled")) {
				continue;
			}
			String[] hlist = hvlist.split("[\\s,]+");
			for (String fqdn : hlist) {
				if (!NetworkUtil.ping(fqdn, 1)) {
					continue;
				} else {
					String az = StateServer.getInstance().getHypervisorAZ(fqdn);
					if (StringUtils.isNotBlank(az)) {
						//get VM details and member information
						try {
							String shortFqdn = fqdn.substring(0, fqdn.indexOf("."));
							List<Entity> vms = MafDao.getVmDetails(az, shortFqdn);
							for (Entity vm : vms) {
								String status = vm.get("status");
								if (StringUtils.equalsIgnoreCase(status, "error")) {
									continue;
								} else {
									vm.set("start", stime);
									String type = vm.get("type");
									String pool = vm.get("pool");
									String pname = vm.get("pname");
									String dlinfo = null;
									
									if (StringUtils.equalsIgnoreCase(type, "cms")) {
										String app = "ApplicationService[@resourceId=\"" + pool + "\"]";
										Entity uData = StateServer.getInstance().getAppUserData(app);
										boolean hasAuthRoles = false;
										if (uData != null) {
											String managedBy = uData.get("managedBy");
											String authRoles = uData.get("authRoles");
											LOG.INFO(this, "App details: " + app + ", managedby: " + managedBy + ", authRoles: " + authRoles);
											if (StringUtils.isNotBlank(authRoles)) {
												dlinfo = authRoles;
												hasAuthRoles = true;
											}
										}
										// Get escalation object from CMS
										if (!hasAuthRoles) {
											LOG.INFO(this, "Fetching escalation data from CMS since no userData found for app: " + app);
											dlinfo = StateServer.getInstance().getAppDL(app);
										}
									} else if (StringUtils.equalsIgnoreCase(type, "project")) {
										dlinfo = MafDao.getProjectMembers(pname);
									}
									
									String[] userlist = dlinfo.split("[\\s,]+");
									for (String user : userlist) {
										user = user.trim();
										if (user.endsWith("@ebay.com")) {
											user = user.substring(0, user.indexOf("@ebay.com"));
										}
										if (userMap.containsKey(user)) {
											List<Entity> evms = userMap.get(user);
											evms.add(vm);
											userMap.put(user, evms);
										} else {
											List<Entity> evms = new ArrayList<Entity>();
											evms.add(vm);
											userMap.put(user, evms);
										}
									}
								}
							}
						} catch (Exception e) {
							LOG.ERROR(this, "Exception occured while retrieving VM info for HV: " + fqdn);
						}
					}
				}
			}
		}
		
		//send email per user
		for (Map.Entry<String, List<Entity>> entry : userMap.entrySet()) {
			String user = entry.getKey();
			if (PaasContext.getListProperty("maf.email.skip.users").contains(user)) {
				continue;
			} else {
				if (user.indexOf("@") < 0) {
					user = user + PaasContext.getProperty("ctx.mail.signature");
				}
				List<Entity> evms = entry.getValue();
				String bcc = getMafNotifyRecipients(owner);
				String subject = "Planned " + maintType + " Maintenance Notification";
				try {
					EmailNotify.notifyMafSchedule(maintType, evms, user, bcc, subject, duration, owner);
				} catch (Exception e) {
					LOG.ERROR(this, "Failed to notify maitenance schedule to VM owners");
				}
			}
		}
	}
	
	public void notifyMAFTessSchedule(String maintType, List<Entity> schedules, String duration, String owner) {
		HashMap<String, List<Entity>> userMap = new HashMap<String, List<Entity>>();
		HashMap<String, List<Entity>> podMap = new HashMap<String, List<Entity>>();
		
		for (Entity schedule : schedules) {
			String stime = schedule.get("timestamp");
			String hvalist = schedule.get("hosts");
			String hvlist = hvalist.substring(1, hvalist.length()-1);
			if (StringUtils.equalsIgnoreCase(stime, "not_scheduled")) {
				continue;
			}
			String[] hlist = hvlist.split("[\\s,]+");
			for (String asset : hlist) {
				TessGetPodRequest req = new TessGetPodRequest(asset);
				GetPodPerfromResponse resp = (GetPodPerfromResponse)req.perform();
				if (resp.getStatus()) {
					JsonObject res1 = resp.getGsonResult();
					JsonArray pods = res1.getAsJsonArray("response");
					if (pods.size() > 0) {
						for (int i=0; i < pods.size(); i++) {
							try {
								JsonObject pod = pods.get(i).getAsJsonObject();
								JsonObject podMetadata = pod.getAsJsonObject("metadata");
								String namespace = podMetadata.get("namespace").getAsString();
								
								if (PaasContext.getSetProperty("maf.ignore.pod.namespaces").contains(namespace)) {
									continue;
								} else {										
									JsonObject annotations = podMetadata.getAsJsonObject("annotations");
									JsonObject status = pod.getAsJsonObject("status");
									String phase = status.get("phase").getAsString();
									if (StringUtils.equalsIgnoreCase(phase, "Running")) {
										String ip = status.get("podIP").getAsString();
										String fqdn = "-";
										if (annotations.has("naming.tess.io/assigned-fqdn")) {
											fqdn = annotations.get("naming.tess.io/assigned-fqdn").getAsString();
										} else {
											fqdn = podMetadata.get("name").getAsString();
										}
										Entity epod = new Entity(Entity.TESS_SERVICE, "pod", ip);
										epod.set("ip", ip);
										epod.set("fqdn", fqdn);
										epod.set("namespace", namespace);
										epod.set("start", stime);
										if (podMap.containsKey(namespace)) {
											List<Entity> epods = podMap.get(namespace);
											epods.add(epod);
											podMap.put(namespace, epods);
										} else {
											List<Entity> epods = new ArrayList<Entity>();
											epods.add(epod);
											podMap.put(namespace, epods);
										}
									}
								}
							} catch (Exception e) {
								LOG.ERROR(this, e, "Exception occurred while fetching one of the pods details for " + asset);
								continue;
							}
						}
					}
				}
			}							
		} //done iterating all batches (diff windows)
		
		//get users for each namespace
		HashMap<String, List<String>> userNamespaceMap = new HashMap<String, List<String>>();
		for (Map.Entry<String, List<Entity>> entry : podMap.entrySet()) {
			String namespace = entry.getKey();
			try {
				String account = TessAccountService.getAccountByNamespace(namespace);
				String group = TessAccountService.getGroupByAccount(account);
				List<String> users = getTessNotificationUsers(group);
				for (String user : users) {
					if (userNamespaceMap.containsKey(user)) {
						List<String> ns = userNamespaceMap.get(user);
						ns.add(namespace);
						userNamespaceMap.put(user, ns);
					} else {
						List<String> ns = new ArrayList<String>();
						ns.add(namespace);
						userNamespaceMap.put(user, ns);
					}
				}
			} catch (Exception e) {
				LOG.ERROR(this, "Exception occurred while fetching users for namespace: " + namespace);
				continue;
			}
		}
		
		//prepare userPodMap
		for (Map.Entry<String, List<String>> entry : userNamespaceMap.entrySet()) {
			String user = entry.getKey();
			List<String> allns = entry.getValue();
			List<Entity> totalUserPodList = new ArrayList<Entity>();
			for (String ns : allns) {
				List<Entity> epods = podMap.get(ns);
				totalUserPodList.addAll(epods);
			}
			userMap.put(user, totalUserPodList);
		}
		
		//send email per user
		for (Map.Entry<String, List<Entity>> entry : userMap.entrySet()) {
			String user = entry.getKey();
			List<Entity> epods = entry.getValue();
			if (PaasContext.getListProperty("maf.email.skip.users").contains(user)) {
				continue;
			} else {
				if (user.indexOf("@") < 0) {
					user = user + PaasContext.getProperty("ctx.mail.signature");
				}
				String bcc = getMafNotifyRecipients(owner);
				String subject = "Planned " + maintType + " Maintenance Notification";
				try {
					EmailNotify.notifyMafTessSchedule(maintType, epods, user, bcc, subject, duration, owner);
				} catch (Exception e) {
					LOG.ERROR(this, "Failed to notify maitenance schedule to pod owners");
				}
			}
		}
	}
	
	public void notifyMAFHadoopSchedule(String maintType, List<Entity> schedules, String duration, String owner, String to) {
		
		List<Entity> assets = new ArrayList<Entity>();
		for (Entity schedule : schedules) {
			String stime = schedule.get("timestamp");
			String hvalist = schedule.get("hosts");
			String hvlist = hvalist.substring(1, hvalist.length()-1);
			if (StringUtils.equalsIgnoreCase(stime, "not_scheduled")) {
				continue;
			}
			String[] hlist = hvlist.split("[\\s,]+");
			for (String asset : hlist) {
				Entity easset = new Entity(Entity.MAF_SERVICE, "dbrecord", asset);
				easset.set("start", stime);
				assets.add(easset);
			}
		}
		String bcc = getMafNotifyRecipients(owner);
		String subject = "Planned " + maintType + " Maintenance Notification";
		try {
			EmailNotify.notifyMafHadoopSchedule(maintType, assets, to, bcc, subject, duration, owner);
		} catch (Exception e) {
			LOG.ERROR(this, "Failed to notify hadoop maitenance schedule");
		}
	}
	
	public void notifyMAFStorageSchedule(String jobid, String maintType, String subtype, String id, List<String> storageLive, 
			HashMap<String,Entity> eList, HashMap<String,String> fqdnEnvMap,
			String eStart, String eEnd, String duration, String contact, String subject, String bcc) {
		try {
			List<Entity> assets = new ArrayList<Entity>();
			boolean hasNuBlox = false;
			boolean hasNuShare = false;
			boolean hasNuObject = false;
			boolean hasNuKV = false;
			boolean hasNuDocument = false;
			boolean hasNuData = false;
			boolean hasNuColumnar = false;
			boolean hasCeph = false;
			for (String assetid : storageLive) {
				Entity easset = new Entity(Entity.MAF_SERVICE, "dbrecord", assetid);
				String fqdn = eList.get(assetid).get("fqdn");
				easset.set("fqdn", fqdn);
				//Ceph cms query
				String arch = StateServer.getInstance().getHostArchitecture(fqdn);
				//Env label from CMS
				String env = fqdnEnvMap.get(fqdn);
				String ctype = eList.get(assetid).get("ctype");
				String dedicated = null;
				
				if (StringUtils.equalsIgnoreCase(ctype, "TessNode")) {
					if (StringUtils.equalsIgnoreCase(arch, "ceph")) {
						dedicated = "Ceph";
					} else {
						try {
							TessComputeNode tci = TessClusterInfoDBAccess.getClusterByAsset(assetid);
							dedicated = tci.getDedicated();
							if (StringUtils.equalsIgnoreCase(dedicated, "sds")) {
								dedicated = "NuBlox";
							}
						} catch (Exception e) {
							LOG.ERROR(MAF.class, e, "Dedicated is null from DB for: " + assetid);
							dedicated = env;
						}
					}
				} else if (StringUtils.equalsIgnoreCase(ctype, "Baremetal")) {
					if (StringUtils.equalsIgnoreCase(arch, "ceph")) {
						dedicated = "Ceph";
					} else {
						dedicated = env;
					}
				}
				if (StringUtils.equalsIgnoreCase(dedicated, "NuBlox")) {
					hasNuBlox = true;
				} else if (StringUtils.equalsIgnoreCase(dedicated, "NuShare")) {
					hasNuShare = true;
				} else if (StringUtils.equalsIgnoreCase(dedicated, "NuObject")) {
					hasNuObject = true;
				} else if (StringUtils.equalsIgnoreCase(dedicated, "NuKV")) {
					hasNuKV = true;
				} else if (StringUtils.equalsIgnoreCase(dedicated, "NuDocument")) {
					hasNuDocument = true;
				} else if (StringUtils.equalsIgnoreCase(dedicated, "Nudata")) {
					hasNuData = true;
				} else if (StringUtils.equalsIgnoreCase(dedicated, "NuColumnar")) {
					hasNuColumnar = true;
				} else if (StringUtils.equalsIgnoreCase(dedicated, "Ceph")) {
					hasCeph = true;
				}
				easset.set("storage_type", dedicated);
				assets.add(easset);
			}
			
			String to = "";
			if (hasNuBlox || hasNuShare || hasNuObject || hasNuKV || hasNuDocument || hasNuData || hasCeph) {
				StringBuilder sb = new StringBuilder();
				if (hasNuBlox || hasNuShare) {
					sb.append(PaasContext.getProperty("maf.sds.notify.to", "DL-eBay-SDS-Oncall@ebay.com") + ",");
				}
				if (hasNuObject) {
					sb.append(PaasContext.getProperty("maf.nuobject.notify.to", "DL-eBay-NuObject@ebay.com") + ",");
				}
				if (hasNuData || hasNuKV || hasNuDocument || hasNuColumnar) {
					sb.append(PaasContext.getProperty("maf.nudata.notify.to", "DL-eBay-NuData-Prod-Support@ebay.com") + ",");
				}
				if (hasCeph) {
					sb.append(PaasContext.getProperty("maf.ceph.notify.to", "DL-eBay-CloudStorage@ebay.com") + ",");
				}			
				//add swift and storageprod cases to notify (use a generic storage DL to notify all other cases?)
				String temp = sb.toString();
				to = temp.substring(0, temp.length() - 1);
			}
			
			EmailNotify.notifyStorageMaintenanceSchedule(maintType, subtype, id, assets, to, bcc, 
					subject, eStart, eEnd, duration, contact);
			
			//Log in DB
			MafDao.logMafScheduleEmail(jobid, subject, maintType, subtype + " " + id, storageLive.toString(), null, null,  eStart + " PT", eEnd + " PT", to, contact);
			
		} catch (Exception e) {
			LOG.ERROR(this, "Failed to notify storage maitenance schedule");
		}
	}
	
	public List<Entity> getC3HVSchedule(String jobid, String start, String groupCount, String interval, String hostCount, String fqdnList, String maintid) {
		List<Entity> schedules = new ArrayList<Entity>();
		String url = PaasContext.getProperty("maf.c3hv.schedule.url");
		try {
			JSONObject request = new JSONObject();
			request.put("jobid", Integer.parseInt(jobid));
			request.put("start-time", start);
			request.put("groups", Integer.parseInt(groupCount));
			request.put("duration", Integer.parseInt(interval));
			request.put("hosts", Integer.parseInt(hostCount));
			request.put("hostlist", fqdnList);
			request.put("maintid", maintid);
			
			StringEntity stEntity;
			HttpEntity httpEntity = null;
			if (request != null && (request instanceof JSONObject)) {
				stEntity = new StringEntity(request.toString(), "UTF-8");
				stEntity.setContentType("application/json");
				httpEntity = stEntity;
			}
			String response = NetworkUtil.perform(url, httpEntity, NetworkUtil.OpType.POST, null, null,null,null, 
					null, NetworkUtil.DATA_TIMEOUT, false);
			LOG.INFO(this, "MAF HV scheduler api response: " + response);
			JSONObject result = null;
			JSONArray arr = null;
			Map<String, List<String>> groups = new TreeMap<String, List<String>>();
			if (!StringUtils.isBlank(response)) {
				result = JSONObject.fromObject(response);
			}
			if (result != null && result.containsKey("results")) {
				arr = result.getJSONArray("results");
				for (int i=0; i < arr.size(); i++) {
					JSONObject obj = arr.getJSONObject(i);
					if (StringUtils.equals("not_scheduled", obj.getString("status"))) {
						if (groups.containsKey("not_scheduled")) {
							List<String> slist = groups.get("not_scheduled");
							slist.add(obj.getString("fqdn"));
							groups.put("not_scheduled", slist);
						} else {
							List<String> slist = new ArrayList<String>();
							slist.add(obj.getString("fqdn"));
							groups.put("not_scheduled", slist);
						}
					} else {
						String starttime = obj.getString("start_time");
						String fqdn = obj.getString("fqdn");
						if (groups.containsKey(starttime)) {
							List<String> slist = groups.get(starttime);
							slist.add(fqdn);
							groups.put(starttime, slist);
						} else {
							List<String> slist = new ArrayList<String>();
							slist.add(fqdn);
							groups.put(starttime, slist);
						}
					}
				}
			}
			for (Map.Entry<String, List<String>> entry : groups.entrySet()) {
 				String key = entry.getKey();
 				List<String> value = entry.getValue();
 				Entity schedule = new Entity(Entity.MAF_SERVICE, "grouped_hosts", "Scheduled job successfully");
 				schedule.set("timestamp", key);
 				schedule.set("hosts", value.toString());
 				schedules.add(schedule);
 			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "Failed to trigger MAF HV scheduler: " + e.getMessage());
		}
		return schedules;
	}
	
	/**
	 * Request parts for hardware replacement.
	 *
	 * @param source The input source selected by user
	 * @param rackid The rack id provided by user
	 * @param hosts The list of assets provided by user
	 * @param cmsquery The CMS query provided by user
	 * @param title SASRV ticket title
	 * @param description SASRV ticket description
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
	@POST
	@Path("requestparts")
	@Produces("application/json")
	public Response requestParts(
			@FormParam("source") String source,
			@FormParam("rackid") String rackid,
			@FormParam("hosts") String hosts,
			@FormParam("cmsquery") String cmsquery,
			@FormParam("title") String title,
			@FormParam("description") String description,
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers,
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		EntityResponse r = new EntityResponse("requestParts", title, uriInfo, headers, request);
		try {

			if(StringUtils.equalsIgnoreCase(source, "rack")) {
				cmsquery = "Rack[@resourceId=\"" + rackid.trim() + "\"].assets{@resourceId}";
				hosts = StateServer.getInstance().getRackAssets(cmsquery);
			} else if(StringUtils.equalsIgnoreCase(source, "cmsquery")) {
				if (cmsquery.contains("Rack")) {
					hosts = StateServer.getInstance().getRackAssets(cmsquery);
				}
			}
			if (hosts.contains("\n")) {
				hosts = hosts.replaceAll("\n", ",");
			}
			String[] hlist = hosts.split("[\\s,]+");
			List<Entity> ticketlist = new ArrayList<Entity>();
			for (String str : hlist) {
				String assetid = str.trim();
				if (!MafDao.isHostInprogress(assetid)) {
					String rack = StateServer.getInstance().getRack(assetid, SOURCE.DEFAULT);
					EntityResult result = StateServer.getInstance().asset(rack, assetid, StateServer.SOURCE.DEFAULT);
					Entity asset = result.getSingle();

					String user = r.getUser();
					title = "MAF: " + title;
					StringBuilder desc = new StringBuilder();
					desc.append(description).append("\n\n");
					desc.append("Asset: " + assetid).append("\n");
					desc.append("Rack: " + rack).append("\n");
					desc.append("Serial: " + asset.get(StateConstants.SERIAL)).append("\n");
					desc.append("Tag: " + asset.get(StateConstants.TAG)).append("\n");
					desc.append("ParentTag: " + asset.get(StateConstants.PARENTTAG)).append("\n");
					desc.append("Model: " + asset.get(StateConstants.MODEL)).append("\n");
					desc.append("SKU: " + asset.get(StateConstants.SKU)).append("\n");
					desc.append("COS: " + asset.get(StateConstants.CLASS_OF_SERVICE)).append("\n");
					desc.append("Reserved-Resource: " + asset.get(StateConstants.RESERVED_RESOURCE)).append("\n\n");

					desc.append("Please change the ticket status to \"Pending/Planned\" once the parts are ready.");
					String finalDesc = desc.toString();
					String ticket = "";
					try {
						ticket = TraceAndSnowService.getService().createSASRV(rack, assetid,
								asset.get(StateConstants.ASSETID), asset.get(StateConstants.IP),
								asset.get(StateConstants.CLASS_OF_SERVICE),
								asset.get(StateConstants.RESERVED_RESOURCE), title, finalDesc,
								BuildTickets.TYPE_LIVEBREAKFIX, "PreserveData", "Other", "HARDWARE", user, null, null,
								TicketPriority.STANDARD);
			            if(StringUtils.startsWithIgnoreCase(ticket, "Failure creating ticket")) {
			            	ticket = null;
			            }
						TraceAndSnowService.getService().updateTicket(ticket, "PARTS", "PendingImplementation", null);

						Entity ticketentity = new Entity(Entity.TRACE_SERVICE, "asset", assetid);
						ticketentity.set("sasrv", ticket);
						ticketlist.add(ticketentity);

						EntityResult noderesult = StateServer.getInstance().nodeServerLogicalOnAsset(assetid, StateServer.SOURCE.DEFAULT);
						String fqdn = null;
						String computeType = "Warmcache";
						String az = null;
						if (noderesult != null && noderesult.getTotalNum() == 1) {
							Entity nodeServer = noderesult.getFirst();
							fqdn = nodeServer.get("fqdn");
							computeType = nodeServer.get(StateConstants.COMPUTETYPE);
							if (StringUtils.equals(computeType, "C3hypervisor")) {
								computeType = "C3Hypervisor";
								az = StateServer.getInstance().getHypervisorAZ(fqdn);
							} else {
								computeType = "Baremetal";
							}
						}

						MafDao.addAsset(null, assetid, fqdn, az, computeType, asset.get(StateConstants.RESERVED_RESOURCE), ticket, "parts_pending", null, null);
					} catch (Exception e) {
						LOG.ERROR(this, e, "Failed to create a ticket for asset: " + assetid + ", " + e.getMessage());
					}
				} else {
					LOG.INFO(this, "Skip adding asset: " + assetid + ", as it is already in scheduled/progress/paused state.");
				}
			}

			r.getStatus().setStatusCode(PaasStatus.OK);
			r.setResult(new EntityResult(ticketlist));
		} catch (Exception e) {
			LOG.ERROR(this, e, "Failed to request parts: "+ uriInfo.getPath());
			return r.finish(output, callback, "/dashboard/maf/requestparts.jsp", e);
		}

		return r.finish(output, callback, "/dashboard/maf/requestparts.jsp");
	}
	
	/**
	 * Add asset with parts ready.
	 *
	 * @param assetid The asset with parts available and ready for maintenance
	 * @param ticket The SASRV ticket with hardware part details
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request
	 * @param uriInfo
	 * @param ticketid Form parameter: ticket
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@POST
	@Path("addassetwithparts")
	@Produces("application/json")
	public Response addAssetWithParts(
			@FormParam("assetid") String assetid,
			@FormParam("ticket") String ticketid,
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers,
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		EntityResponse r = new EntityResponse("addAsset", assetid, uriInfo, headers, request);
		try {
			String msg = null;
			if (MafDao.existsInDB(assetid)) {
				MafDao.updateAssetBreakfix(assetid, ticketid);
				msg = "Updated asset: " + assetid;
			} else {
				String rack = StateServer.getInstance().getRack(assetid, SOURCE.DEFAULT);
				EntityResult result = StateServer.getInstance().asset(rack, assetid, StateServer.SOURCE.DEFAULT);
				Entity asset = result.getSingle();
				String rr = asset.get(StateConstants.RESERVED_RESOURCE);
				EntityResult noderesult = StateServer.getInstance().nodeServerLogicalOnAsset(assetid, StateServer.SOURCE.DEFAULT);
				String fqdn = null;
				String computeType = "Warmcache";
				String az = null;
				if (noderesult != null && noderesult.getTotalNum() == 1) {
					Entity nodeServer = noderesult.getFirst();
					fqdn = nodeServer.get("fqdn");
					computeType = nodeServer.get(StateConstants.COMPUTETYPE);
					if (StringUtils.equals(computeType, "C3hypervisor")) {
						computeType = "C3Hypervisor";
						az = StateServer.getInstance().getHypervisorAZ(fqdn);
					} else {
						computeType = "Baremetal";
					}
				}
				MafDao.addAsset(null, assetid, fqdn, az, computeType, rr, ticketid, "parts_ready", null, null);
				msg = "Added asset: " + assetid;
			}
			Entity details = new Entity(Entity.MAF_SERVICE, "addAsset", assetid);
			r.setResult(new EntityResult(details));
			r.setStatusMessage(PaasStatus.OK, msg);
		} catch (Exception e) {
			LOG.ERROR(this, e, "Failed to add/update asset in MAF DB: "+ assetid + ". " + uriInfo.getPath());
			return r.finish(output, callback, "/dashboard/maf/addassetwithparts.jsp", e);
		}

		return r.finish(output, callback, "/dashboard/maf/addassetwithparts.jsp");
	}
	
	/**
	 * Resume all paused Reparo jobs in a MAF job.
	 *
	 * @param jobid The MAF jobid of the scheduled maintenance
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
	@Path("resumemafjob/{jobid}")
	@Produces("application/json")
	public Response resumeMafJob(
			@PathParam("jobid") String jobid,
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers, 
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		EntityResponse r = new EntityResponse("resumeMafJob", jobid, uriInfo, headers, request);
		String user = r.getUser();
		r.setFilter("all");
		
		try {
			//to re-load the same page ("My MAF Jobs" page)
			String days = PaasContext.getProperty("maf.jobs.history.days");
			List<Entity> jobs = MafDao.getMafJobs(user, "all", days);
			List<Entity> scheduled = MafDao.getMafJobs(user, "scheduled", days);
			List<Entity> inprogress = MafDao.getMafJobs(user, "inprogress", days);
			List<Entity> completed = MafDao.getMafJobs(user, "completed", days);
			List<Entity> canceled = MafDao.getMafJobs(user, "canceled", days);
			List<Entity> autocanceled = MafDao.getMafJobs(user, "autocanceled", days);
			
			Entity ent = new Entity("metrics", null, null);
			ent.set("user", user);
			ent.set("days", days);
			ent.set("jobs", String.valueOf(jobs.size()));
			ent.set("scheduled", String.valueOf(scheduled.size()));
			ent.set("inprogress", String.valueOf(inprogress.size()));
			ent.set("completed", String.valueOf(completed.size()));
			ent.set("canceled", String.valueOf(canceled.size()));
			ent.set("autocanceled", String.valueOf(autocanceled.size()));
			
			EntityResult result = new EntityResult();
			result.setResult(jobs);
			result.setMetadata(ent);
			r.setResult(result);
			
			List<Entity> pausedList = MafDao.getPausedPerMafJob(jobid);
			if (pausedList.size() > 0 ) {
				for (Entity e : pausedList) {
					try {
						String asset = e.get("asset");
						String rjobid = e.get("jobid");						
						JobsResponse jr = new JobsResponse("jobResume", rjobid, null, null, null);
						jr.setUser(user);
						JobsManager.getInstance().resume(jr);
						MafDao.resumeNodeStatus(asset, "inprogress");
						Thread.sleep(1000);
					} catch (Exception ex) {
						LOG.INFO(this, "Exception resuming job for asset: " + e.get("asset"));
						continue;
					}
				}
				r.setStatusMessage(PaasStatus.OK, "Resumed MAF job: " + jobid);				
			} else {
				r.setStatusMessage(PaasStatus.ERROR, "There are no paused Reparo jobs in MAF jobid: " + jobid);
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "Failed to resume MAF job: "+ jobid + ". " + uriInfo.getPath());
			return r.finish(output, callback, "/dashboard/maf/jobs.jsp", e);
		}

		return r.finish(output, callback, "/dashboard/maf/jobs.jsp");
	}
	
	/**
	 * Resume all paused Reparo jobs in a MAF job.
	 *
	 * @param jobid The MAF jobid of the scheduled maintenance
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
	@Path("resumemafjobid/{jobid}")
	@Produces("application/json")
	public Response resumeMafJobid(
			@PathParam("jobid") String jobid,
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers, 
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		EntityResponse r = new EntityResponse("resumeMafJobid", jobid, uriInfo, headers, request);
		String user = r.getUser();
		
		try {
			List<Entity> pausedList = MafDao.getPausedPerMafJob(jobid);
			if (pausedList.size() > 0 ) {
				for (Entity e : pausedList) {
					try {
						String asset = e.get("asset");
						String rjobid = e.get("jobid");						
						JobsResponse jr = new JobsResponse("jobResume", rjobid, null, null, null);
						jr.setUser(user);
						JobsManager.getInstance().resume(jr);
						MafDao.resumeNodeStatus(asset, "inprogress");
						Thread.sleep(1000);
					} catch (Exception ex) {
						LOG.INFO(this, "Exception resuming job for asset: " + e.get("asset"));
						continue;
					}
				}
				r.setStatusMessage(PaasStatus.OK, "Resumed MAF job: " + jobid);				
			} else {
				r.setStatusMessage(PaasStatus.ERROR, "There are no paused Reparo jobs in MAF jobid: " + jobid);
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "Failed to resume MAF job: "+ jobid + ". " + uriInfo.getPath());
			return r.finish(output, callback, "/dashboard/maf/index.jsp", e);
		}

		return r.redirect("/maf/jobdetails?user="+user+"&jobid="+jobid+"&filter=inprogress", false);
	}
	
	/**
	 * Initiate cancel assets.
	 *
	 * @param jobid The jobid of the scheduled maintenance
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
	@Path("triggerdisableassets/{jobid}")
	@Produces("application/json")
	public Response triggerDisableAssets(
			@PathParam("jobid") String jobid,
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers, 
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		EntityResponse r = new EntityResponse("triggerDisableAssets", jobid, uriInfo, headers, request);
		String user = r.getUser();
		r.setFilter(user);

		try {
			Entity ent = new Entity(Entity.MAF_SERVICE, "process disable assets input", jobid);
			ent.set("jobid", jobid);		
			EntityResult result = new EntityResult();
			result.setMetadata(ent);
			r.setResult(result);
			r.setStatusMessage(PaasStatus.OK, "");

		} catch (Exception e) {
			LOG.ERROR(this, e, "Failed to trigger disable assets from MAF job: "+ jobid + ". " + uriInfo.getPath());
			return r.finish(output, callback, "/dashboard/maf/cancelassets.jsp", e);
		}
		return r.finish(output, callback, "/dashboard/maf/cancelassets.jsp");
	}
	
	/**
	 * Cancel maintenance on few assets.
	 *
	 * @param jobid The jobid of the scheduled maintenance
	 * @param assets Assets from the MAF jobid to be canceled
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request
	 * @param uriInfo
	 * @param assetids Form parameter: assets
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@POST
	@Path("cancelassets")
	@Produces("application/json")
	public Response cancelAssets(
			@FormParam("jobid") String jobid,
			@FormParam("assets") String assetids,
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers, 
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		EntityResponse r = new EntityResponse("cancelAssets", jobid, uriInfo, headers, request);
		String user = r.getUser();
		r.setFilter("all");
		
		try {
			if (MafDao.hasScheduledHosts(jobid) > 0) {
				String[] alist = assetids.split("[\\s,]+");
				List<String> asList = Arrays.asList(alist);
							
				// Uncordon Tess nodes if any and close tickets
				HashMap<String,String> toBeUncordoned = MafDao.getAssetsToBeUncordoned(jobid);
				if (toBeUncordoned.size() > 0) {
					HashMap<String,String> selectedToUncordon = new HashMap<String,String>();
					for (Map.Entry<String, String> entry : toBeUncordoned.entrySet()) {
						String assetid = entry.getKey();
						String ticket = entry.getValue();
						if (asList.contains(assetid)) {
							selectedToUncordon.put(assetid, ticket);
						}
					}
					if (selectedToUncordon.size() > 0) {
						uncordon(selectedToUncordon, user);
					}
				}
				
				//Disable assets
				for (String asset : asList) {
					MafDao.disableAsset(jobid, asset);
				}
				
				//recom hadoop nodes if any
				List<String> preassets = MafDao.getLiveAssetsOfRR(jobid, "Baremetal", "RR-Hadoop");
				List<String> assets = new ArrayList<String>();
				if (preassets.size() > 0 ) {
					for (String a : preassets) {
						if (asList.contains(a)) {
							assets.add(a);
						}
					}
				}
				String recom = "";
				if (assets.size() > 0 ) {
					DelosManager delos = DelosManager.getInstance();
					String[] assetArr =  assets.toArray(new String[assets.size()]);
					Entity dres = delos.execute("recom", jobid, user, "canceled maintenance on few assets by user", assetArr);
					if (dres.contains("success") && StringUtils.equalsIgnoreCase(dres.get("success"), "true")) {
						for (String assetid : assets) {
							MafDao.updateRecomStatus(assetid);
						}
						recom = "Triggered hadoop recom request.";
					} else {
						recom = "Hadoop recom request failed, notified Hadoop team.";
						//notify hadoop team
						String to = PaasContext.getProperty("ctx.mail.maf.hadoop.notify.to", "DL-eBay-Hadoop-Services-Alerts@ebay.com");
						String cc = getMafNotifyRecipientsForJob(jobid) + "," + user + "@ebay.com";
						String subject = "Hadoop Recom Failure Notification";
						String description = "Assets: " + asList.toString() + " from MAF job " + jobid + " have been canceled by user: " + user + ". Recom request failed for: " + assets + ". Reason: " + (dres.contains("message") ? dres.get("message") : "");
						EmailNotify.notifyHadoopRecomFailure(subject, description, to, cc);
					}
				}
				
				//notify job owner
				Entity job = MafDao.getJobDetails(jobid);
				String to = job.get("user");
				if (to.indexOf("@") < 0) {
					to = to + PaasContext.getProperty("ctx.mail.signature");
				}
				String cc = getMafNotifyRecipientsForJob(jobid);
				String subject = "Canceled Assets MAF Notification";
				String description = "This email is to confirm that the assets: " + asList.toString() + " from MAF Job: " + jobid + " have been canceled by the user: " + user + ".";	
				EmailNotify.notifyCanceledMafJob(subject, description, to, cc, null);
				
				r.setStatusMessage(PaasStatus.OK, "Canceled assets " + asList.toString() + " from MAF job: " + jobid + ". " + recom);
			} else {
				r.setStatusMessage(PaasStatus.ERROR, "There are no scheduled hosts in MAF job: " + jobid);
			}
			//to re-load the same page ("My MAF Jobs" page)
			String days = PaasContext.getProperty("maf.jobs.history.days");
			List<Entity> jobs = MafDao.getMafJobs(user, "all", days);
			List<Entity> scheduled = MafDao.getMafJobs(user, "scheduled", days);
			List<Entity> inprogress = MafDao.getMafJobs(user, "inprogress", days);
			List<Entity> completed = MafDao.getMafJobs(user, "completed", days);
			List<Entity> canceled = MafDao.getMafJobs(user, "canceled", days);
			List<Entity> autocanceled = MafDao.getMafJobs(user, "autocanceled", days);
			
			Entity ent = new Entity("metrics", null, null);
			ent.set("user", user);
			ent.set("days", days);
			ent.set("jobs", String.valueOf(jobs.size()));
			ent.set("scheduled", String.valueOf(scheduled.size()));
			ent.set("inprogress", String.valueOf(inprogress.size()));
			ent.set("completed", String.valueOf(completed.size()));
			ent.set("canceled", String.valueOf(canceled.size()));
			ent.set("autocanceled", String.valueOf(autocanceled.size()));
			
			EntityResult result = new EntityResult();
			result.setResult(jobs);
			result.setMetadata(ent);
			r.setResult(result);
			
		} catch (Exception e) {
			LOG.ERROR(this, e, "Failed to cancel assets " + assetids + " from MAF job: "+ jobid + ". " + uriInfo.getPath());
			return r.finish(output, callback, "/dashboard/maf/jobs.jsp", e);
		}
		return r.finish(output, callback, "/dashboard/maf/jobs.jsp");
	}
	
	/**
	 * Initiate cancel maintenance.
	 *
	 * @param jobid The jobid of the scheduled maintenance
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
	@Path("triggercanceljob/{jobid}")
	@Produces("application/json")
	public Response triggerCancelJob(
			@PathParam("jobid") String jobid,
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers, 
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		EntityResponse r = new EntityResponse("triggerCanceljob", jobid, uriInfo, headers, request);
		String user = r.getUser();
		r.setFilter(user);

		try {
			Entity ent = new Entity(Entity.MAF_SERVICE, "process cancel input", jobid);
			ent.set("jobid", jobid);		
			EntityResult result = new EntityResult();
			result.setMetadata(ent);
			r.setResult(result);
			r.setStatusMessage(PaasStatus.OK, "");

		} catch (Exception e) {
			LOG.ERROR(this, e, "Failed to trigger MAF job cancel: "+ jobid + ". " + uriInfo.getPath());
			return r.finish(output, callback, "/dashboard/maf/canceljob.jsp", e);
		}
		return r.finish(output, callback, "/dashboard/maf/canceljob.jsp");
	}
	
	/**
	 * Cancel a maintenance schedule.
	 *
	 * @param jobid The jobid of the scheduled maintenance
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
	@Path("canceljob/{jobid}")
	@Produces("application/json")
	public Response cancelJob(
			@PathParam("jobid") String jobid,
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@QueryParam("v2") String isv2,
			@Context HttpHeaders headers, 
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		EntityResponse r = new EntityResponse("canceljob", jobid, uriInfo, headers, request);
		String user = r.getUser();
		r.setFilter("all");
		
		try {
			if (MafDao.hasScheduledHosts(jobid) > 0) {
				// Uncordon Tess nodes if any and close tickets
				HashMap<String,String> toBeUncordoned = MafDao.getAssetsToBeUncordoned(jobid);
				if (toBeUncordoned.size() > 0) {
					uncordon(toBeUncordoned, user);
				}
				MafDao.cancelSchedule(jobid);
				MafDao.disableHosts(jobid, "Canceled by user");
				MafDao.cancelJob(jobid, "canceled", "Canceled by user", null);
				
				//recom hadoop nodes if any
				List<String> assets = MafDao.getLiveAssetsOfRR(jobid, "Baremetal", "RR-Hadoop");
				String recom = "";
				if (assets.size() > 0 ) {
					DelosManager delos = DelosManager.getInstance();
					String[] assetArr =  assets.toArray(new String[assets.size()]);
					Entity dres = delos.execute("recom", jobid, user, "maintenance canceled by user", assetArr);
					if (StringUtils.isNotBlank("isv2")) {
						dres.setV2(true);
					}
					if (dres.contains("success") && StringUtils.equalsIgnoreCase(dres.get("success"), "true")) {
						for (String assetid : assets) {
							MafDao.updateRecomStatus(assetid);
						}
						recom = "Triggered hadoop recom request. ";
					} else {
						recom = "Hadoop recom request failed, notified Hadoop team. ";
						//notify hadoop team
						String to = PaasContext.getProperty("ctx.mail.maf.hadoop.notify.to", "DL-eBay-Hadoop-Services-Alerts@ebay.com");
						String cc = getMafNotifyRecipientsForJob(jobid) + "," + user + "@ebay.com";
						String subject = "Hadoop Recom Failure Notification";
						String description = "MAF job " + jobid + " has been canceled by user: " + user + ". Recom request failed for: " + assets + ". Reason: " + (dres.contains("message") ? dres.get("message") : "");
						EmailNotify.notifyHadoopRecomFailure(subject, description, to, cc);
					}
				}
				
				//markup nudata nodes if any
				String automarkup = "";
				Entity ejob = MafDao.getJobStatus(jobid);
				if (StringUtils.isNotBlank("isv2")) {
					ejob.setV2(true);
				}
				String ndjids = ejob.get("ndjids");
				String ndjstatus = ejob.get("ndjstatus");
				boolean markup = false;
				if (StringUtils.isNotBlank(ndjids)) {
					if (StringUtils.equalsIgnoreCase(ndjstatus, "markdown_inprogress")) {
						ProctorManager pm = ProctorManager.getInstance();
						boolean cancel = false;
						for (String ndjid : ndjids.split("[\\s,]+")) {
							String status = pm.getNudataJobStatus(ndjid);
							if (!StringUtils.equalsIgnoreCase(status, "Finished")) {
								cancel = true;
								break;
							}
						}
						if (!cancel) {
							markup = true;
						}
					} else if (StringUtils.equalsIgnoreCase(ndjstatus, "markdown_completed")) {
						markup = true;
					}						
				}
				if (markup) {
					HashMap<String, String> ndassets = MafDao.getAssetFqdnsOfType(jobid, "TessNode", "0");
					List<String> racks = new ArrayList<String>();
					HashMap<String, List<String>> azClusterAssets = new HashMap<String, List<String>>();
					List<String> ndJobs = new ArrayList<String>();
					for (Map.Entry<String, String> entry : ndassets.entrySet()) {
						String assetid = entry.getKey();
						String fqdn = entry.getValue();
						String dedicated = null;
						String az = null;
						String cluster = null;
						try {
							TessComputeNode tci = TessClusterInfoDBAccess.getClusterByAsset(assetid);
							dedicated = tci.getDedicated();							
							if (StringUtils.equalsIgnoreCase(dedicated, "Nudata")) {
								String rack = StateServer.getInstance().getRack(assetid, SOURCE.DEFAULT);
								if (!racks.contains(rack)) {
									racks.add(rack);
								}
								
								az = tci.getAz();
								if (az.startsWith("slc")) {
									az = "SLC";
								} else if (az.startsWith("lvs")) {
									az = "LVS";
								} else if (az.startsWith("rno")) {
									az = "RNO";
								} else {
									LOG.INFO(this, "Nudata asset from az: " + az + " is ignored");
									continue;
								}
								cluster = tci.getCluster();
								String key = az+"|"+cluster;
								if (azClusterAssets.containsKey(key)) {
									List<String> ndAssets = azClusterAssets.get(key);
									ndAssets.add(fqdn);
									azClusterAssets.put(key, ndAssets);
								} else {
									List<String> ndAssets = new ArrayList<String>();
									ndAssets.add(fqdn);
									azClusterAssets.put(key, ndAssets);
								}
							}
						} catch (Exception e) {
							LOG.ERROR(MAF.class, e, "Dedicated is null from DB for: " + assetid);
						}
					}
					if (racks.size() > 0) {
						LOG.INFO(this, jobid + " has nudata nodes");
						if (racks.size() > 1) {
							LOG.ERROR(this, "Failed to submit nudata markup for " + jobid + ". Nudata nodes are not in the same rack.");
							//notify nudata team
							String to = PaasContext.getProperty("ctx.mail.maf.nudata.notify.to", "xioyou@ebay.com,qiuyliu@ebay.com");
							String cc = getMafNotifyRecipientsForJob(jobid);
							String subject = "Nudata Markup Failure Notification";
							String description = "MAF job " + jobid + " has been canceled by user: " + user + ". Markup request failed for MAF job: " + jobid + 
									". Nudata nodes are not in the same rack.";
							EmailNotify.notifyNudataMarkupFailure(subject, description, to, cc);
						} else {
							if (azClusterAssets.size() > 0) {
								LOG.INFO(this, "Nudata assets identified in MAF job " + jobid + ": " + azClusterAssets.toString());
								ProctorManager pm = ProctorManager.getInstance();
								for (Map.Entry<String, List<String>> entry : azClusterAssets.entrySet()) {
									String key = entry.getKey();
									String[] nug = key.split("\\|");
									String az = nug[0];
									String cluster = nug[1];
									List<String> alist = entry.getValue();
									String str = alist.toString();
									String fqdns = str.substring(1, str.length() - 1).replaceAll("\\s", "");
									
									Entity ne = pm.submitNudataActionByCluster("markup", az, cluster, fqdns);
									if (StringUtils.isNotBlank("isv2")) {
										ne.setV2(true);
									}
									String ndjobid = null;
									if (ne.contains("njid")) {
										ndjobid = ne.get("njid");
									}			
									if (ndjobid != null) {
										ndJobs.add(ndjobid);
									} else {
										String emsg = null;
										if (ne.contains("errormsg")) {
											emsg = ne.get("errormsg");
										}
										LOG.ERROR(this, "Failed to submit nudata markup for " + jobid + " " + az+"|"+cluster + ", errormsg: " + emsg);
										//notify nudata team
										String to = PaasContext.getProperty("ctx.mail.maf.nudata.notify.to", "xioyou@ebay.com,qiuyliu@ebay.com");
										String cc = getMafNotifyRecipientsForJob(jobid);
										String subject = "Nudata Markup Failure Notification";
										String description = "MAF job " + jobid + " has been canceled by user: " + user + ". Markup request failed for MAF job: " + jobid + 
												". AZ: " + az + ", Cluster: " + cluster + ", Fqdns: " + alist + ". Error message from Nudata: " + emsg;
										EmailNotify.notifyNudataMarkupFailure(subject, description, to, cc);
									}
								}					
							}
						}
					} 
					if (ndJobs.size() > 0) {
						String jobStr = ndJobs.toString();
						String ndjid = jobStr.substring(1, jobStr.length() - 1);
						MafDao.recordNudataMarkupJob(jobid, ndjid);
						automarkup = "Submitted Nudata markup job.";
					} else {
						automarkup = "Markup call failed, notified Nudata team.";
						MafDao.updateNudataJobStatus(jobid, "markup_failed");
					}
				}
							
				//notify job owner
				Entity job = MafDao.getJobDetails(jobid);
				String to = job.get("user");
				if (to.indexOf("@") < 0) {
					to = to + PaasContext.getProperty("ctx.mail.signature");
				}
				String cc = getMafNotifyRecipientsForJob(jobid);
				String subject = "MAF Job Canceled Notification";
				String description = "This email is to confirm that the MAF Job: " + jobid + " has been canceled by the user: " + user + ". " + recom;
				EmailNotify.notifyCanceledMafJob(subject, description, to, cc, null);
				
				r.setStatusMessage(PaasStatus.OK, "Canceled MAF job: " + jobid + ". " + recom + automarkup);
			} else {
				r.setStatusMessage(PaasStatus.ERROR, "There are no scheduled hosts in MAF job: " + jobid);
			}
			//to re-load the same page ("My MAF Jobs" page)
			String days = PaasContext.getProperty("maf.jobs.history.days");
			List<Entity> jobs = MafDao.getMafJobs(user, "all", days);
			List<Entity> scheduled = MafDao.getMafJobs(user, "scheduled", days);
			List<Entity> inprogress = MafDao.getMafJobs(user, "inprogress", days);
			List<Entity> completed = MafDao.getMafJobs(user, "completed", days);
			List<Entity> canceled = MafDao.getMafJobs(user, "canceled", days);
			List<Entity> autocanceled = MafDao.getMafJobs(user, "autocanceled", days);
			
			Entity ent = new Entity("metrics", null, null);
			if (StringUtils.isNotBlank("isv2")) {
				ent.setV2(true);
			}
			ent.set("user", user);
			ent.set("days", days);
			ent.set("jobs", String.valueOf(jobs.size()));
			ent.set("scheduled", String.valueOf(scheduled.size()));
			ent.set("inprogress", String.valueOf(inprogress.size()));
			ent.set("completed", String.valueOf(completed.size()));
			ent.set("canceled", String.valueOf(canceled.size()));
			ent.set("autocanceled", String.valueOf(autocanceled.size()));
			
			EntityResult result = new EntityResult();
			result.setResult(jobs);
			result.setMetadata(ent);
			r.setResult(result);
			
		} catch (Exception e) {
			LOG.ERROR(this, e, "Failed to cancel MAF job: "+ jobid + ". " + uriInfo.getPath());
			return r.finish(output, callback, "/dashboard/maf/jobs.jsp", e);
		}
		return r.finish(output, callback, "/dashboard/maf/jobs.jsp");
	}
	
	/**
	 * Initiate reschedule maintenance.
	 *
	 * @param jobid The jobid of the scheduled maintenance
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
	@Path("triggerreschedulejob/{jobid}")
	@Produces("application/json")
	public Response triggerRescheduleJob(
			@PathParam("jobid") String jobid,
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers, 
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		EntityResponse r = new EntityResponse("triggerReschedulejob", jobid, uriInfo, headers, request);
		String user = r.getUser();
		r.setFilter(user);

		try {
			Entity ent = new Entity(Entity.MAF_SERVICE, "process reschedule input", jobid);
			ent.set("jobid", jobid);		
			EntityResult result = new EntityResult();
			result.setMetadata(ent);
			r.setResult(result);
			r.setStatusMessage(PaasStatus.OK, "");

		} catch (Exception e) {
			LOG.ERROR(this, e, "Failed to trigger MAF job rescheduling: "+ jobid + ". " + uriInfo.getPath());
			return r.finish(output, callback, "/dashboard/maf/reschedulejob.jsp", e);
		}
		return r.finish(output, callback, "/dashboard/maf/reschedulejob.jsp");
	}
	
	/**
	 * Reschedule maintenance
	 * 
	 * @param jobid The jobid of the maintenance
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request
	 * @param uriInfo
	 * @param sdate Form parameter: date
	 * @param shour Form parameter: hour
	 * @param smin Form parameter: min
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@POST
	@Path("reschedulejob")
	@Produces("application/json")
	public Response rescheduleJob(
			@FormParam("jobid") String jobid,
			@FormParam("date") String sdate,
			@FormParam("hour") String shour,
			@FormParam("min") String smin,
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers, 
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		EntityResponse r = new EntityResponse("reschedulejob", jobid, uriInfo, headers, request);
		String user = r.getUser();
		r.setFilter(user);
		String message = "MAF job " + jobid + " is not in scheduled/autocanceled state. Cannot reschedule.";
		
		try {
			long startMsec = 0;
			SimpleDateFormat formatter = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");			
			String start = null;
			if(StringUtils.isNotBlank(sdate) && StringUtils.isNotBlank(shour) && StringUtils.isNotBlank(smin)) {
				start = sdate + " " + shour + ":" + smin + ":00";
				startMsec = formatter.parse(start).getTime();
			}
			
			Entity ejob = MafDao.getJobStatus(jobid);
			String jstatus = ejob.get("status");
			String ndjids = ejob.get("ndjids");
			String ndjstatus = ejob.get("ndjstatus");
			if ((StringUtils.isBlank(jstatus) || StringUtils.equalsIgnoreCase(jstatus, "scheduled")) 
					&& MafDao.hasScheduledHosts(jobid) > 0) {
				//update start time in schedule table
				MafDao.enableSchedule(jobid, new java.sql.Timestamp(startMsec));
				message = "Updated start time for MAF job: " + jobid;
				
			} else if (StringUtils.equalsIgnoreCase(jstatus, "autocanceled")) {
				
				if (StringUtils.isBlank(ndjstatus) || StringUtils.equalsIgnoreCase(ndjstatus, "markdown_failed")) { //no nudata nodes or no markdown triggered already
					//change all 3 tables (jobs, schedule, nodes)
					MafDao.enableSchedule(jobid, new java.sql.Timestamp(startMsec));
					MafDao.enableHosts(jobid);
					MafDao.cancelJob(jobid, null, null, null);
					message = "Rescheduled MAF job: " + jobid;
					
				} else { //has nudata nodes
					//get date_modified from schedule table
					String sdateNotified = MafDao.getLastModified(jobid);
					Date dnotified = null;
					if (!StringUtils.isBlank(sdateNotified)) {
						dnotified = formatter.parse(sdateNotified);
					}
					
					Date todate = null;
					Calendar nowDate = Calendar.getInstance();
					nowDate.add(Calendar.HOUR, -2);
					Date d = nowDate.getTime();
					todate = formatter.parse(formatter.format(d)); //convert Calendar date to required date format
					
					if (dnotified.before(todate)) { //time difference is >2h
						message = "MAF job " + jobid + " cannot be rescheduled as it is past the 2h window, current nudata job status: " + ndjstatus + ". Please schedule a new MAF job with start time atleast 3h later from now.";
						
					} else { //time difference is < 2h (or ndjstatus startswith markdown)
						MafDao.enableSchedule(jobid, new java.sql.Timestamp(startMsec));
						MafDao.enableHosts(jobid);
						if (StringUtils.isNotBlank(ndjids) && !StringUtils.equalsIgnoreCase(ndjstatus, "markdown_completed")) {
							ProctorManager pm = ProctorManager.getInstance();
							boolean cancel = false;
							for (String ndjid : ndjids.split("[\\s,]+")) {
								String status = pm.getNudataJobStatus(ndjid);
								if (!StringUtils.equalsIgnoreCase(status, "Finished")) {
									cancel = true;
									break;
								}
							}
							if (!cancel) {
								MafDao.updateNudataJobStatus(jobid, "markdown_completed");
							}
						}
						MafDao.cancelJob(jobid, null, null, null);
						message = "Rescheduled MAF job: " + jobid;
					}
				}				
			}
			Entity ent = new Entity(Entity.MAF_SERVICE, "Reschedule DB update", jobid);
			ent.set("jobid", jobid);
			EntityResult result = new EntityResult();
			result.setMetadata(ent);
			r.setResult(result);
			r.setStatusMessage(PaasStatus.OK, message);
			
		} catch (Exception e) {
			LOG.ERROR(this, e, "Exception while rescheduling " + jobid + ": "+ uriInfo.getPath());
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.getStatus().setMessage("Failed to reschedule " + jobid);
			return r.finish(output, callback, "/dashboard/maf/reschedulejob.jsp", e);
		}
		return r.finish(output, callback, "/dashboard/maf/reschedulejob.jsp");
	}
	
	/**
	 * Check tess health monitors.
	 *
	 * @param jobid The jobid of the scheduled maintenance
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
	@Path("checkhealthmonitors/{jobid}")
	@Produces("application/json")
	public Response checkHealthMonitors(
			@PathParam("jobid") String jobid,
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers, 
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		EntityResponse r = new EntityResponse("checkHealthMonitors", jobid, uriInfo, headers, request);
		String user = r.getUser();
		r.setFilter("all");
		
		try {
			List<Entity> hmList = MafDao.getHealthMonitorsByJob(jobid);
			LOG.INFO(this, "HM list size for MAF job: " + jobid + " is " + hmList.size());
			
			for (Entity hm : hmList) {							
				String hmname = hm.get("hmname");
				String namespace = hm.get("namespace");
				String cluster = hm.get("cluster");
				String additionalInfo = hm.get("additionalInfo");
				String pointOfContact = hm.get("pointOfContact");
				String host = hm.get("host");
				String path = hm.get("path");
				String scheme = hm.get("scheme");
				String ekey = hm.get("expectedPath").replace("$.", "");
				String evalue = hm.get("expectedValue");
				String query = scheme + "://" + host+ path;
				hm.set("url", query);
				
				String avalue = ProctorManager.getInstance().tessHealthMonitor(scheme, host, path, ekey);
				hm.set("actualValue", avalue);
				if (StringUtils.isBlank(avalue)) {
					LOG.INFO(this, "No response from tess health monitor " + scheme + "://" + host+ path + ", host might be down, ignoring.");
					hm.set("status", "ignored");
				} else {
					if (!StringUtils.equals(evalue, avalue)) {
						hm.set("status", "failed");
					} else {
						hm.set("status", "succeeded");
					}
				}
			}
			String msg = "Completed checking tess health monitors for MAF job " + jobid;
			Entity ent = new Entity(Entity.MAF_SERVICE, "Check Health Monitors", jobid);
			ent.set("jobid", jobid);
			EntityResult result = new EntityResult();
			result.setResult(hmList);
			r.setResult(result);
			r.setStatusMessage(PaasStatus.OK, msg);
			
		} catch (Exception e) {
			LOG.ERROR(this, e, "Exception while checking health monitors for MAF job " + jobid + ": "+ uriInfo.getPath());
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.getStatus().setMessage("Failed to check health monitors for MAF job " + jobid);
			return r.finish(output, callback, "/dashboard/maf/hmresult.jsp", e);
		}
		return r.finish(output, callback, "/dashboard/maf/hmresult.jsp");
	}
	
	/**
	 * Check decom status.
	 *
	 * @param jobid The jobid of the scheduled maintenance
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
	@Path("checkdecomstatus/{jobid}")
	@Produces("application/json")
	public Response checkDecomStatus(
			@PathParam("jobid") String jobid,
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers, 
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		EntityResponse r = new EntityResponse("checkdecomstatus", jobid, uriInfo, headers, request);
		String user = r.getUser();
		r.setFilter("all");
		
		try {
			List<String> assets = MafDao.getHadoopDecommedAssets(jobid);
			if (assets.size() > 0) {
				DelosManager delos = DelosManager.getInstance();
				String[] assetArr =  assets.toArray(new String[assets.size()]);
				Entity dres = delos.decomStatus(assetArr);
				String decomStatus = null;
				String message = null;
				if (dres.contains("decomStatus")) {
					decomStatus = dres.get("decomStatus");
				}
				if (dres.contains("message")) {
					message = dres.get("message");
				}				
				String msg = (StringUtils.isNotBlank(decomStatus) ? decomStatus.toUpperCase() + " - " : "") + message;				
				
				if (StringUtils.equalsIgnoreCase(decomStatus, "completed")) {
					r.setStatusMessage(PaasStatus.OK, "Decom Status of MAF job: " + jobid + " is: " + msg);
				} else {
					r.setStatusMessage(PaasStatus.ERROR, "Decom Status of MAF job: " + jobid + " is: " + msg);
				}
				
			} else {
				r.setStatusMessage(PaasStatus.ERROR, "There are no Hadoop nodes in the process of decom in MAF job: " + jobid);
			}
			//to re-load the same page ("My MAF Jobs" page)
			String days = PaasContext.getProperty("maf.jobs.history.days");
			List<Entity> jobs = MafDao.getMafJobs(user, "all", days);
			List<Entity> scheduled = MafDao.getMafJobs(user, "scheduled", days);
			List<Entity> inprogress = MafDao.getMafJobs(user, "inprogress", days);
			List<Entity> completed = MafDao.getMafJobs(user, "completed", days);
			List<Entity> canceled = MafDao.getMafJobs(user, "canceled", days);
			List<Entity> autocanceled = MafDao.getMafJobs(user, "autocanceled", days);
			
			Entity ent = new Entity("metrics", null, null);
			ent.set("user", user);
			ent.set("days", days);
			ent.set("jobs", String.valueOf(jobs.size()));
			ent.set("scheduled", String.valueOf(scheduled.size()));
			ent.set("inprogress", String.valueOf(inprogress.size()));
			ent.set("completed", String.valueOf(completed.size()));
			ent.set("canceled", String.valueOf(canceled.size()));
			ent.set("autocanceled", String.valueOf(autocanceled.size()));
			
			EntityResult result = new EntityResult();
			result.setResult(jobs);
			result.setMetadata(ent);
			r.setResult(result);
			
		} catch (Exception e) {
			LOG.ERROR(this, e, "Failed to check decom status of MAF job: "+ jobid + ". " + uriInfo.getPath());
			return r.finish(output, callback, "/dashboard/maf/jobs.jsp", e);
		}
		return r.finish(output, callback, "/dashboard/maf/jobs.jsp");
	}
	
	/**
	 * Check markdown status.
	 *
	 * @param jobid    The jobid of the scheduled maintenance
	 * @param output   Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response
	 *                 object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request
	 * @param uriInfo
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@GET
	@Path("checkmarkdownstatus/{jobid}")
	@Produces("application/json")
	public Response checkMarkdownStatus(@PathParam("jobid") String jobid, @QueryParam("output") String output,
			@QueryParam("callback") String callback, @Context HttpHeaders headers, @Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		EntityResponse r = new EntityResponse("checkmarkdownstatus", jobid, uriInfo, headers, request);
		String user = r.getUser();
		r.setFilter("all");

		try {
			String ndjList = MafDao.getNudataMarkdownJobsByMafJobid(jobid);
			if (StringUtils.isNotBlank(ndjList)) {
				ProctorManager pm = ProctorManager.getInstance();
				String msg = null;
				for (String ndjid : ndjList.split("[\\s,]+")) {
					String status = pm.getNudataJobStatus(ndjid);
					if (!StringUtils.equalsIgnoreCase(status, "Finished")) {
						msg = "Nudata job " + ndjid + " status: " + status;
						break;
					}
				}
				if (StringUtils.isBlank(msg)) {
					r.setStatusMessage(PaasStatus.OK, "Markdown status of MAF job " + jobid + " is: Completed.");
				} else {
					r.setStatusMessage(PaasStatus.ERROR, "Markdown status of MAF job " + jobid + " is: " + msg);
				}
				
			} else {
				r.setStatusMessage(PaasStatus.ERROR, "There are no Nudata markdown jobs for MAF job: " + jobid);
			}

			// to re-load the same page ("My MAF Jobs" page)
			String days = PaasContext.getProperty("maf.jobs.history.days");
			List<Entity> jobs = MafDao.getMafJobs(user, "all", days);
			List<Entity> scheduled = MafDao.getMafJobs(user, "scheduled", days);
			List<Entity> inprogress = MafDao.getMafJobs(user, "inprogress", days);
			List<Entity> completed = MafDao.getMafJobs(user, "completed", days);
			List<Entity> canceled = MafDao.getMafJobs(user, "canceled", days);
			List<Entity> autocanceled = MafDao.getMafJobs(user, "autocanceled", days);
			
			Entity ent = new Entity("metrics", null, null);
			ent.set("user", user);
			ent.set("days", days);
			ent.set("jobs", String.valueOf(jobs.size()));
			ent.set("scheduled", String.valueOf(scheduled.size()));
			ent.set("inprogress", String.valueOf(inprogress.size()));
			ent.set("completed", String.valueOf(completed.size()));
			ent.set("canceled", String.valueOf(canceled.size()));
			ent.set("autocanceled", String.valueOf(autocanceled.size()));
			
			EntityResult result = new EntityResult();
			result.setResult(jobs);
			result.setMetadata(ent);
			r.setResult(result);

		} catch (Exception e) {
			LOG.ERROR(this, e, "Failed to check markdown status of MAF job: " + jobid + ". " + uriInfo.getPath());
			return r.finish(output, callback, "/dashboard/maf/jobs.jsp", e);
		}
		return r.finish(output, callback, "/dashboard/maf/jobs.jsp");
	}
	
	/**
	 * Trigger Nudata Markup Job
	 *
	 * @param jobid The jobid of the maintenance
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
	@Path("triggermarkup/{jobid}")
	@Produces("application/json")
	public Response triggerNudataMarkup(
			@PathParam("jobid") String jobid,
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers,
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		EntityResponse r = new EntityResponse("triggermarkup", jobid, uriInfo, headers, request);
		String user = r.getUser();
		r.setFilter("all");

		try {
			String curStatus = MafDao.getNudataJobStatus(jobid);
			if (StringUtils.equalsIgnoreCase(curStatus, "markup_inprogress") || StringUtils.equalsIgnoreCase(curStatus, "markup_completed")) {
				r.setStatusMessage(PaasStatus.ERROR, "Nudata nodes in MAF job " + jobid + " were already marked up.");
			} else {
				HashMap<String, String> assets = MafDao.getAssetFqdnsOfType(jobid, "TessNode", "0");
				List<String> racks = new ArrayList<String>();
				HashMap<String, List<String>> azClusterAssets = new HashMap<String, List<String>>();
				List<String> ndJobs = new ArrayList<String>();
				for (Map.Entry<String, String> entry : assets.entrySet()) {
					String assetid = entry.getKey();
					String fqdn = entry.getValue();
					String dedicated = null;
					String az = null;
					String cluster = null;
					try {
						TessComputeNode tci = TessClusterInfoDBAccess.getClusterByAsset(assetid);
						dedicated = tci.getDedicated();
						if (StringUtils.equalsIgnoreCase(dedicated, "Nudata")) {
							String rack = StateServer.getInstance().getRack(assetid, SOURCE.DEFAULT);
							if (!racks.contains(rack)) {
								racks.add(rack);
							}

							az = tci.getAz();
							if (az.startsWith("slc")) {
								az = "SLC";
							} else if (az.startsWith("lvs")) {
								az = "LVS";
							} else if (az.startsWith("rno")) {
								az = "RNO";
							} else {
								LOG.INFO(this, "Nudata asset from az: " + az + " is ignored");
								continue;
							}
							cluster = tci.getCluster();
							String key = az+"|"+cluster;
							if (azClusterAssets.containsKey(key)) {
								List<String> ndAssets = azClusterAssets.get(key);
								ndAssets.add(fqdn);
								azClusterAssets.put(key, ndAssets);
							} else {
								List<String> ndAssets = new ArrayList<String>();
								ndAssets.add(fqdn);
								azClusterAssets.put(key, ndAssets);
							}
						}
					} catch (Exception e) {
						LOG.ERROR(MAF.class, e, "Dedicated is null from DB for: " + assetid);
					}
				}
				if (racks.size() > 0) {
					if (racks.size() > 1) {
						//notify nudata team
						String to = PaasContext.getProperty("ctx.mail.maf.nudata.notify.to", "xioyou@ebay.com,qiuyliu@ebay.com");
						String cc = getMafNotifyRecipientsForJob(jobid);
						String subject = "Nudata Markup Failure Notification";
						String description = "User(" + user + ") request to markup nudata nodes failed for MAF job: " + jobid +
								". Nudata nodes are not in the same rack.";
						EmailNotify.notifyNudataMarkupFailure(subject, description, to, cc);
						r.setStatusMessage(PaasStatus.ERROR, "Failed to submit nudata markup for " + jobid + ". Nudata nodes are not in the same rack, notified Nudata team.");
					} else {
						if (azClusterAssets.size() > 0) {
							LOG.INFO(this, "Nudata assets identified in MAF job " + jobid + ": " + azClusterAssets.toString());
							ProctorManager pm = ProctorManager.getInstance();
							for (Map.Entry<String, List<String>> entry : azClusterAssets.entrySet()) {
								String key = entry.getKey();
								String[] nug = key.split("\\|");
								String az = nug[0];
								String cluster = nug[1];
								List<String> alist = entry.getValue();
								String str = alist.toString();
								String fqdns = str.substring(1, str.length() - 1).replaceAll("\\s", "");

								Entity ne = pm.submitNudataActionByCluster("markup", az, cluster, fqdns);
								String ndjobid = null;
								if (ne.contains("njid")) {
									ndjobid = ne.get("njid");
								}
								if (ndjobid != null) {
									ndJobs.add(ndjobid);
								} else {
									String emsg = null;
									if (ne.contains("errormsg")) {
										emsg = ne.get("errormsg");
									}
									LOG.ERROR(this, "Failed to submit nudata markup for " + jobid + ". " + key + ": " + str + ". Errormsg: " + emsg);
									//notify nudata team
									String to = PaasContext.getProperty("ctx.mail.maf.nudata.notify.to", "xioyou@ebay.com,qiuyliu@ebay.com");
									String cc = getMafNotifyRecipientsForJob(jobid);
									String subject = "Nudata Markup Failure Notification";
									String description = "User(" + user + ") request to markup nudata nodes failed for MAF job: " + jobid +
											". AZ: " + az + ", Cluster: " + cluster + ", Fqdns: " + alist + ". Error message from Nudata: " + emsg;
									EmailNotify.notifyNudataMarkupFailure(subject, description, to, cc);
								}
							}
						}
						if (ndJobs.size() > 0) {
							String jobStr = ndJobs.toString();
							String ndjid = jobStr.substring(1, jobStr.length() - 1);
							MafDao.recordNudataMarkupJob(jobid, ndjid);
							r.setStatusMessage(PaasStatus.OK, "Submitted markup for MAF job: " + jobid + ". Nudata jobid(s): " + jobStr);
						} else {
							MafDao.updateNudataJobStatus(jobid, "markup_failed");
							r.setStatusMessage(PaasStatus.ERROR, "Failed to submit Nudata markup for " + jobid + ", notified Nudata team.");
						}
					}
					MafDao.clearJobRollbackDueDate(jobid);
				} else {
					r.setStatusMessage(PaasStatus.ERROR, "No Nudata nodes found for MAF job: " + jobid);
				}
			}

			// to re-load the same page ("My MAF Jobs" page)
			String days = PaasContext.getProperty("maf.jobs.history.days");
			List<Entity> jobs = MafDao.getMafJobs(user, "all", days);
			List<Entity> scheduled = MafDao.getMafJobs(user, "scheduled", days);
			List<Entity> inprogress = MafDao.getMafJobs(user, "inprogress", days);
			List<Entity> completed = MafDao.getMafJobs(user, "completed", days);
			List<Entity> canceled = MafDao.getMafJobs(user, "canceled", days);
			List<Entity> autocanceled = MafDao.getMafJobs(user, "autocanceled", days);

			Entity ent = new Entity(Entity.MAF_SERVICE, "Submit markup", jobid);
			ent.set("user", user);
			ent.set("days", days);
			ent.set("jobs", String.valueOf(jobs.size()));
			ent.set("scheduled", String.valueOf(scheduled.size()));
			ent.set("inprogress", String.valueOf(inprogress.size()));
			ent.set("completed", String.valueOf(completed.size()));
			ent.set("canceled", String.valueOf(canceled.size()));
			ent.set("autocanceled", String.valueOf(autocanceled.size()));

			EntityResult result = new EntityResult();
			result.setResult(jobs);
			result.setMetadata(ent);
			r.setResult(result);

		} catch (Exception e) {
			LOG.ERROR(this, e, "Exception while submitting nudata markup for " + jobid + ": "+ uriInfo.getPath());
			r.setStatusMessage(PaasStatus.ERROR, "Failed to markup " + jobid);
			return r.finish(output, callback, "/dashboard/maf/jobs.jsp", e);
		}
		return r.finish(output, callback, "/dashboard/maf/jobs.jsp");
	}
	
	
	
	/**
	 * Trigger markup all for nudata
	 *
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
	@Path("triggermarkupall")
	@Produces("application/json")
	public Response triggerNudataMarkupAll(			
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers, 
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		EntityResponse r = new EntityResponse("triggermarkupall", "markupall", uriInfo, headers, request);
		String user = r.getUser();		
		
		try {
			
			List<String> nlist = ProctorManager.getInstance().getNudataMarkedDownList();			
			Set<String> jobs = new TreeSet<String>();			
			for (String fqdn : nlist) {
				Entity easset = MafDao.getMarkedDownAssetDetails(fqdn);
				if (easset != null) {
					String jid = easset.get("jobid");
					if(StringUtils.isNotBlank(jid)) {
						jobs.add(jid);
					}					
				}
			}
			String errorMsg = "";
			
			if(jobs.size()==0) {
				r.setStatusMessage(PaasStatus.ERROR, "no valid Maf job id found to markup");	
				return r.finish(callback);
			}
			
			for(String jobid: jobs) {
				String curStatus = MafDao.getNudataJobStatus(jobid);
				if (StringUtils.equalsIgnoreCase(curStatus, "markup_inprogress") || StringUtils.equalsIgnoreCase(curStatus, "markup_completed")) {
					continue;
				} else {
					HashMap<String, String> assets = MafDao.getAssetFqdnsOfType(jobid, "TessNode", "0");
					List<String> racks = new ArrayList<String>();
					HashMap<String, List<String>> azClusterAssets = new HashMap<String, List<String>>();
					List<String> ndJobs = new ArrayList<String>();
					
					for (Map.Entry<String, String> entry : assets.entrySet()) {
						String assetid = entry.getKey();
						String fqdn = entry.getValue();
						String dedicated = null;
						String az = null;
						String cluster = null;
						try {
							TessComputeNode tci = TessClusterInfoDBAccess.getClusterByAsset(assetid);
							dedicated = tci.getDedicated();							
							if (StringUtils.equalsIgnoreCase(dedicated, "Nudata")) {
								String rack = StateServer.getInstance().getRack(assetid, SOURCE.DEFAULT);
								if (!racks.contains(rack)) {
									racks.add(rack);
								}
								
								az = tci.getAz();
								if (az.startsWith("slc")) {
									az = "SLC";
								} else if (az.startsWith("lvs")) {
									az = "LVS";
								} else if (az.startsWith("rno")) {
									az = "RNO";
								} else {
									LOG.INFO(this, "Nudata asset from az: " + az + " is ignored");
									continue;
								}
								cluster = tci.getCluster();
								String key = az+"|"+cluster;
								if (azClusterAssets.containsKey(key)) {
									List<String> ndAssets = azClusterAssets.get(key);
									ndAssets.add(fqdn);
									azClusterAssets.put(key, ndAssets);
								} else {
									List<String> ndAssets = new ArrayList<String>();
									ndAssets.add(fqdn);
									azClusterAssets.put(key, ndAssets);
								}
							}
						} catch (Exception e) {
							LOG.ERROR(MAF.class, e, "Dedicated is null from DB for: " + assetid);
						}
					}
					if (racks.size() > 0) {
						if (racks.size() > 1) {
							//notify nudata team
							String to = PaasContext.getProperty("ctx.mail.maf.nudata.notify.to", "xioyou@ebay.com,qiuyliu@ebay.com");
							String cc = getMafNotifyRecipientsForJob(jobid);
							String subject = "Nudata Markup Failure Notification";
							String description = "User(" + user + ") request to markup nudata nodes failed for MAF job: " + jobid + 
									". Nudata nodes are not in the same rack.";
							EmailNotify.notifyNudataMarkupFailure(subject, description, to, cc);
							errorMsg += "Failed to submit nudata markup for all nodes in " + jobid + ". Nudata nodes are not in the same rack, notified Nudata team;";
							
						} else {
							if (azClusterAssets.size() > 0) {
								LOG.INFO(this, "Nudata assets identified in MAF job " + jobid + ": " + azClusterAssets.toString());
								ProctorManager pm = ProctorManager.getInstance();
								for (Map.Entry<String, List<String>> entry : azClusterAssets.entrySet()) {
									String key = entry.getKey();
									String[] nug = key.split("\\|");
									String az = nug[0];
									String cluster = nug[1];
									List<String> alist = entry.getValue();
									String str = alist.toString();
									String fqdns = str.substring(1, str.length() - 1).replaceAll("\\s", "");
									
									Entity ne = pm.submitNudataActionByCluster("markup", az, cluster, fqdns);
									String ndjobid = null;
									if (ne.contains("njid")) {
										ndjobid = ne.get("njid");
									}
									if (ndjobid != null) {
										ndJobs.add(ndjobid);
									} else {
										String emsg = null;
										if (ne.contains("errormsg")) {
											emsg = ne.get("errormsg");
										}
										LOG.ERROR(this, "Failed to submit nudata markup for " + jobid + ". " + key + ": " + str + ". Errormsg: " + emsg);
										//notify nudata team
										String to = PaasContext.getProperty("ctx.mail.maf.nudata.notify.to", "xioyou@ebay.com,qiuyliu@ebay.com");
										String cc = getMafNotifyRecipientsForJob(jobid);
										String subject = "Nudata Markup Failure Notification";
										String description = "User(" + user + ") request to markup nudata nodes failed for MAF job: " + jobid + 
												". AZ: " + az + ", Cluster: " + cluster + ", Fqdns: " + alist + ". Error message from Nudata: " + emsg;
										EmailNotify.notifyNudataMarkupFailure(subject, description, to, cc);
										errorMsg += "Failed to submit nudata markup for nodes in " + jobid + ". " + key + ": " + str + ". Errormsg: " + emsg + ", notified Nudata team;";
									}
								}					
							}
							if (ndJobs.size() > 0) {
								String jobStr = ndJobs.toString();
								String ndjid = jobStr.substring(1, jobStr.length() - 1);
								MafDao.recordNudataMarkupJob(jobid, ndjid);
								
							} else {
								if(assets!=null && assets.size()>0) {
									MafDao.updateNudataJobStatus(jobid, "markup_failed");								
									errorMsg += "Failed to submit nudata markup for all nodes in " + jobid +";";
								}else {
									errorMsg += "No markdownable assets(enabled=0) found in " + jobid +";";
								}
							}
						}
						MafDao.clearJobRollbackDueDate(jobid);
					}
				}
			}
			
			if(StringUtils.isNotBlank(errorMsg)) {
				r.setStatusMessage(PaasStatus.ERROR, errorMsg);				
			}else {				
				r.setStatusMessage(PaasStatus.OK, "All submitted successfully");
			}			
			
		} catch (Exception e) {
			LOG.ERROR(this, e, "Exception while submitting nudata markupall: "+ uriInfo.getPath());
			r.setStatusMessage(PaasStatus.ERROR, "Failed to mark up nudata nodes with exception: " + e.getMessage());
			return r.finish(callback, e);
		}
		return r.finish(callback);
	}
	
	@POST
	@Path("v2/validateperipheraltarget")
	@Produces("application/json")
	public Response validatePeripheralTargetV2(
			String body,
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers, 
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		final String PING_STATUS = "pingStatus";
		final String HEALTH_STATUS = "healthStatus";
		final String ADV_NOTICE = "advanceNotice";
		final String UNHEALTHY_APPS = "unhealthyApps";
		final String LOM_STATUS = "lomStatus";
		final String STORAGE_TYPE = "storageType";


		long methodStart = System.currentTimeMillis();
		String source = "";
		String target = "";
		String mainttype = "";
		String valtype = "";
		String fwtarget = "";
		String biosNcAssets = "";
		String bmcNcAssets = "";
		String allNcAssets = "";

		JSONObject input = JSONObject.fromObject(body);
		if (input.has("source")) {
			source = input.getString("source");
		}
		if (input.has("target")) {
			target = input.getString("target");
		}
		if (input.has("mainttype")) {
			mainttype = input.getString("mainttype");
		}
		if (input.has("rvtype")) {
			valtype = input.getString("rvtype");
		}
		if (input.has("fwtarget")) {
			fwtarget = input.getString("fwtarget");
		}
		if (input.has("biosNcAssets")) {
			biosNcAssets = input.getString("biosNcAssets");
		}
		if (input.has("bmcNcAssets")) {
			bmcNcAssets = input.getString("bmcNcAssets");
		}
		if (input.has("allNcAssets")) {
			allNcAssets = input.getString("allNcAssets");
		}


		LOG.INFO(this, "running V2 validateperipheraltarget");
		EntityResponse r = new EntityResponse("validateTarget", "validateTarget", uriInfo, headers, request);

		//set redirect jsp page based on mainttype
		String rpage = null;
		boolean checkLom = true;
		if (StringUtils.equalsIgnoreCase(mainttype, "Peripheral")) {
			if (StringUtils.equalsIgnoreCase(valtype, "lomonly")) {
				checkLom = true;
				rpage = "/dashboard/maf/result.jsp";
			} else {
				if (StringUtils.equalsIgnoreCase(valtype, "schedulenoshutdown")) {
					checkLom = false;
				} else if (StringUtils.equalsIgnoreCase(valtype, "scheduleshutdown")) {
					checkLom = true;
				}
				rpage = "/dashboard/maf/validateperipheraltarget.jsp";
			}
		} else if (StringUtils.equalsIgnoreCase(mainttype, "Firmware")) {
			rpage = "/dashboard/maf/result.jsp";
		} else if (StringUtils.equalsIgnoreCase(mainttype, "Hardware")) {
			rpage = "/dashboard/maf/validatehardwaretarget.jsp";
		}

		try {

			String user = r.getUser();
			LOG.INFO(this, "MAF user: " + user + ", source: " + source + ", target: " + target + " validation started");
			String bios = "false";
			String bmc = "false";
			if (StringUtils.equalsIgnoreCase(fwtarget, "allnc")) {
				bios = "true";
				bmc = "true";
				target = allNcAssets;
			} else if (StringUtils.equalsIgnoreCase(fwtarget, "biosnc")) {
				bios = "true";
				target = biosNcAssets;
			} else if (StringUtils.equalsIgnoreCase(fwtarget, "bmcnc")) {
				bmc = "true";
				target = bmcNcAssets;
			}
			String firmwaretype = "";
			if (StringUtils.equalsIgnoreCase(bios, "true")) {
				firmwaretype = "BIOS";
			}
			if (StringUtils.equalsIgnoreCase(bmc, "true")) {
				if (StringUtils.isNotBlank(firmwaretype)) {
					firmwaretype = firmwaretype + " & BMC";
				} else {
					firmwaretype = "BMC";
				}
			}
			String hosts = null;
			String description = null;
			String[] chassislist = null;
			if (StringUtils.equalsIgnoreCase(source, "rack")) {
				description = "Rack: " + target.trim();
				String[] racklist = target.trim().split("[\\s,]+");
				for (String rack: racklist) {
					String cmsquery = "Rack[@resourceId=\"" + rack + "\"].assets[@assetType=\"Server\"]{@resourceId}";
					String rhosts = StateServer.getInstance().getRackAssets(cmsquery);
					if (StringUtils.isBlank(hosts)) {
						hosts = rhosts;
					} else {
						hosts = hosts + ", " + rhosts;
					}
				}
			} else if (StringUtils.equalsIgnoreCase(source, "parenttag")) {
				description = "Chassis: " + target.trim();
				chassislist = target.trim().split("[\\s,]+");
				for (String chassis: chassislist) {
					String cmsquery = "Asset[@parentTag=\"" + chassis + "\"]{@resourceId}";
					String chosts = StateServer.getInstance().getChassisAssets(cmsquery);
					if (StringUtils.isBlank(hosts)) {
						hosts = chosts;
					} else {
						hosts = hosts + ", " + chosts;
					}
				}
			} else if (StringUtils.equalsIgnoreCase(source, "switch")) {
				description = "Switch: " + target.trim();
				String[] switchlist = target.trim().split("[\\s,]+");
				for (String iswitch: switchlist) {
					String cmsquery = "NetworkDevice[@switchLabel=\"" + iswitch + "\"].networkPorts.port!NetworkController.networkControllers!AssetServer.asset{@resourceId}";
					String shosts = StateServer.getInstance().getChassisAssets(cmsquery);
					if (StringUtils.isBlank(hosts)) {
						hosts = shosts;
					} else {
						hosts = hosts + ", " + shosts;
					}
				}
			} else if (StringUtils.equalsIgnoreCase(source, "asset")) {
				description = "Asset: " + target.trim();
				hosts = target.trim();
			}

			long validateTime = System.currentTimeMillis();
			PeripheralTargetValidationResult validationResult = validatePeripheralTargetCore(user, source, target,
					mainttype, valtype, bios, bmc, firmwaretype, description, hosts, chassislist, checkLom);

			long validateElapseTime = System.currentTimeMillis() - validateTime;
			LOG.INFO(this, "validateperipheraltarget: total core execution time took: " + validateElapseTime + " ms");
			EntityResult result = new EntityResult();
			if (StringUtils.isNotBlank(validationResult.emsg)) {
				r.getStatus().setStatusCode(PaasStatus.OK);
				Entity pdetails = new Entity(Entity.MAF_SERVICE, mainttype + " Maintenance", validationResult.emsg);
				result.setResult(pdetails);
				r.setResult(result);
				r.getStatus().setMessage(validationResult.emsg);
			} else {
				long postCoreStart = System.currentTimeMillis();
				Entity mdata = validationResult.metadata;
				Entity pdetails = validationResult.details;
				String message = validationResult.message;

				r.getStatus().setStatusCode(PaasStatus.OK);
				result.setMetadata(mdata);
				result.setResult(pdetails);
				r.setResult(result);
				r.getStatus().setMessage(message);
				LOG.INFO(this, "MAF user: " + user + ", source: " + source + ", target: " + target + " validation completed");
				if (StringUtils.containsIgnoreCase(message, "SUCCEEDED")) {
					String jobid = MafDao.getExistingJobid(mainttype + " Maintenance", description);
					if (jobid != null) {
						int count = MafDao.hasEnabledHosts(jobid);
						if (count > 0) {
							message = message + " " + description + " is already scheduled.";
							r.getStatus().setMessage(message);
							return r.finish(output, callback, "/dashboard/maf/rescheduleperipheral.jsp");
						} else {
							return r.finish(output, callback, "/dashboard/maf/healthyperipheral.jsp");
						}
					} else {
						return r.finish(output, callback, "/dashboard/maf/healthyperipheral.jsp");
					}
				} else if (StringUtils.containsIgnoreCase(message, "FAILED") || StringUtils.containsIgnoreCase(message, "UNKNOWN")) {
					String jobid = MafDao.getExistingJobid(mainttype + " Maintenance", description);
					if (jobid != null) {
						int count = MafDao.hasEnabledHosts(jobid);
						if (count > 0) {
							message = message + " " + description + " is already scheduled.";
							r.getStatus().setMessage(message);
							return r.finish(output, callback, "/dashboard/maf/rescheduleperipheral.jsp");
						} else {
							return r.finish(output, callback, "/dashboard/maf/unhealthyperipheral.jsp");
						}
					} else {
						return r.finish(output, callback, "/dashboard/maf/unhealthyperipheral.jsp");
					}
				}
				long postCoreElapse = System.currentTimeMillis() - postCoreStart;
				LOG.INFO(this, "validateperipheraltarget: post core execution took: " + postCoreElapse + " ms");
			}

		} catch (Exception e) {
			LOG.ERROR(this, e, "Exception while validating target: "+ uriInfo.getPath());
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.getStatus().setMessage("Validation failed.");
			return r.finish(output, callback, rpage, e);
		}

		long methodCompleteTime = System.currentTimeMillis() - methodStart;
		LOG.INFO(this, "validateperipheraltarget: total method execution took: " + methodCompleteTime + " ms");
		return r.finish(output, callback, rpage);
	}
	
	/**
	 * Schedule peripheral maintenance V2.
	 *
	 * @String body Request payload json string
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request
	 * @param uriInfo
	 * @param body Request parameter
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@POST
	@Path("v2/scheduleperipheral")
	@Produces("application/json")
	public Response schedulePeripheralV2(
			String body,
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers, 
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo) {
		EntityResponse r = new EntityResponse("schedulePeripheral", "schedulePeripheral", uriInfo, headers, request);
		try {

			String source;
			String target;
			String action = "schedule"; //optional, default is schedule, must mention for notify
			String skippools = ""; //optional
			String refcr = ""; //optional
			String duration = "10";
			String contact = "";
			String scontact = "";
			String start = null;
			String shutdownOption = "skipshutdownall"; //optional, default is shutdownall, must mention otherwise
			String drainOption = "skipdrain"; //optional, default is skipdrain, must mention otherwise
			String mainttype = "Peripheral"; 
			String estimate = ""; 
			String bmc = ""; 
			String smin = "";
			String nmin = "";
			String shour = "";
			String nhour = "";
			String ndate = "";
			String sdate = "";
			String nduration = "";
			String sduration = "";
			String ncontact = "";
			String rstart = "";
			String hasFaultyLoms = "";
			String bios = "";

			//read all input parameters from the request payload
			JSONObject input = JSONObject.fromObject(body);
			if (input.has("source")) {
				source = input.getString("source");
			} else {
				source = "";
			}
			if (input.has("target")) {
				target = input.getString("target");
			} else {
				target = "";
			}
			if (input.has("action")) {
				action = input.getString("action");
			}
			if (input.has("start")) {
				start = input.getString("start");
			}
			if (input.has("sduration")) {
				sduration = input.getString("sduration");
			}
			if (input.has("nduration")) {
				nduration = input.getString("nduration");
			}
			if (input.has("contact")) {
				scontact = input.getString("contact");
			}
			if (input.has("skippools")) {
				skippools = input.getString("skippools");
			}
			if (input.has("refcr")) {
				refcr = input.getString("refcr");
			}
			if (input.has("shutdownOption")) {
				shutdownOption = input.getString("shutdownOption");
			}
			if (input.has("drainOption")) {
				drainOption = input.getString("drainOption");
			}
			if (input.has("mainttype")) {
				mainttype = input.getString("mainttype");
			}
			if (input.has("estimate")) {
				estimate = input.getString("estimate");
			}
			if (input.has("bmc")) {
				bmc = input.getString("bmc");
			}
			if (input.has("ncontact")) {
				ncontact = input.getString("ncontact");
			}
			if (input.has("hour")) {
				shour = input.getString("hour");
			}
			if (input.has("nhour")) {
				nhour = input.getString("nhour");
			}
			if (input.has("min")) {
				smin = input.getString("min");
			}
			if (input.has("nmin")) {
				nmin = input.getString("nmin");
			}
			if (input.has("date")) {
				sdate = input.getString("date");
			}
			if (input.has("ndate")) {
				ndate = input.getString("ndate");
			}
			if (input.has("rstart")) {
				rstart = input.getString("rstart");
			}
			if (input.has("hasFaultyLoms")) {
				hasFaultyLoms = input.getString("hasFaultLoms");
			}
			if (input.has("bios")) {
				bios = input.getString("bios");
			}


			String user = r.getUser();
			LOG.INFO(MAF.class, "MAF user: " + user + ", source: " + source + ", target: " + target + ", scheduling started");
			String hosts = "";
			String description = null;
			String subtype = null;
			String id = null;
			String[] chassislist = null;
			if (StringUtils.isBlank(action)) {
				action = "schedule";
			}

			if (StringUtils.equalsIgnoreCase(source, "rack")) {
				description = "Rack: " + target.trim();
				subtype = "Rack";
				id = target.trim();
				String[] racklist = target.trim().split("[\\s,]+");
				for (String rack: racklist) {
					String cmsquery = "Rack[@resourceId=\"" + rack + "\"].assets[@assetType=\"Server\"]{@resourceId}";
					String rhosts = StateServer.getInstance().getRackAssets(cmsquery);
					if (StringUtils.isBlank(hosts)) {
						hosts = rhosts;
					} else {
						hosts = hosts + ", " + rhosts;
					}
				}
			} else if (StringUtils.equalsIgnoreCase(source, "parenttag")) {
				description = "Chassis: " + target.trim();
				subtype = "Chassis";
				id = "Parent Tag " + target.trim();
				chassislist = target.trim().split("[\\s,]+");
				for (String chassis: chassislist) {
					String cmsquery = "Asset[@parentTag=\"" + chassis + "\"]{@resourceId}";
					String chosts = StateServer.getInstance().getChassisAssets(cmsquery);
					if (StringUtils.isBlank(hosts)) {
						hosts = chosts;
					} else {
						hosts = hosts + ", " + chosts;
					}
				}
			} else if (StringUtils.equalsIgnoreCase(source, "switch")) {
				description = "Switch: " + target.trim();
				subtype = "Switch";
				id = "Switch " + target.trim();
				String[] switchlist = target.trim().split("[\\s,]+");
				for (String iswitch: switchlist) {
					String cmsquery = "NetworkDevice[@switchLabel=\"" + iswitch + "\"].networkPorts.port!NetworkController.networkControllers!AssetServer.asset{@resourceId}";
					String shosts = StateServer.getInstance().getChassisAssets(cmsquery);
					if (StringUtils.isBlank(hosts)) {
						hosts = shosts;
					} else {
						hosts = hosts + ", " + shosts;
					}
				}
			} else if (StringUtils.equalsIgnoreCase(source, "asset")) {
				description = "Asset: " + target.trim();
				subtype = "Asset";
				id = target.trim();
				hosts = target.trim();
			}

			String date = null;
			String hour = null;
			String min = null;

			long startMsec = 0;
			String eStart = null;
			String eEnd = null;
			SimpleDateFormat formatter = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");

			if (StringUtils.equalsIgnoreCase(action, "schedule")) {
				duration = sduration;
				contact = scontact;
				if (StringUtils.equals(rstart, "now")) {
					Calendar c = Calendar.getInstance();
					c.set(Calendar.SECOND, 0);
					c.set(Calendar.MILLISECOND, 0);
					int mod = c.get(Calendar.MINUTE) % 10;
					c.add(Calendar.MINUTE, 10-mod); //if (tessLive.size() > 0 || 10-mod < 3/4m) { change to (20-mod)}
					startMsec = c.getTimeInMillis();
					String cstart = new java.sql.Timestamp(startMsec).toString();
					start = cstart.substring(0, cstart.lastIndexOf("."));
				} else {
					date = sdate;
					hour = shour;
					min = smin;
					if(StringUtils.isNotBlank(date) && StringUtils.isNotBlank(hour) && StringUtils.isNotBlank(min)) {
						start = date + " " + hour + ":" + min + ":00";
						startMsec = formatter.parse(start).getTime();
					} else if(StringUtils.isNotBlank(start)) {
						startMsec = formatter.parse(start).getTime();
					}
				}
			} else if (StringUtils.equalsIgnoreCase(action, "notify")) {
				date = ndate;
				hour = nhour;
				min = nmin;
				duration = nduration;
				contact = ncontact;
				if(StringUtils.isNotBlank(date) && StringUtils.isNotBlank(hour) && StringUtils.isNotBlank(min)) {
					start = date + " " + hour + ":" + min + ":00";
					startMsec = formatter.parse(start).getTime();
				}
			}

			if(duration == null || duration.equals("")) {
			    duration = "10";
			}
			long durationMsec = Integer.parseInt(duration) * 60 * 1000;
			long endMsec = startMsec + durationMsec;
			eStart = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date(startMsec));
			eEnd = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date(endMsec));


			LOG.INFO(this, " schedulePeripheralV2: running schedulePeripheralCore...");
			PeripheralScheduleResult scheduleResult = schedulePeripheralCore(user, source, target, action, mainttype,
					bios, bmc, estimate, hasFaultyLoms, shutdownOption, drainOption, duration, contact, skippools,
					refcr, hosts, description, subtype, id, startMsec, eStart, eEnd);
			LOG.INFO(this, " schedulePeripheralV2: completed schedulePeripheralCore...");

			if (scheduleResult.timedOut) {
				r.getStatus().setStatusCode(PaasStatus.ERROR);
				r.getStatus().setMessage(scheduleResult.message);
				return r.finish(output, callback, "/dashboard/maf/result.jsp");
			}

			EntityResult result = new EntityResult();
			r.getStatus().setStatusCode(PaasStatus.OK);
			if (StringUtils.equalsIgnoreCase(action, "schedule")) {
				Entity pdetails = new Entity(Entity.MAF_SERVICE, mainttype + " Maintenance", description);
				LOG.INFO(this, " schedulePeripheralV2: jobid: " + scheduleResult.jobid); 
				if (scheduleResult.jobid == null ) {
					if( StringUtils.isBlank(scheduleResult.message) ) {
						scheduleResult.message = "JobID not created";
						r.getStatus().setStatusCode(PaasStatus.ERROR);
					}
				} else {
					pdetails.set("jobid", scheduleResult.jobid);
				}
				result.setResult(pdetails);
			} else if (StringUtils.equalsIgnoreCase(action, "notify")) {
				Entity pdetails = new Entity(Entity.MAF_SERVICE, mainttype + " Maintenance", target);
				result.setResult(pdetails);
			}
			r.setResult(result);
			r.getStatus().setMessage(scheduleResult.message);
			LOG.INFO(MAF.class, "MAF user: " + user + ", source: " + source + ", target: " + target + ", scheduling completed");

		} catch (Exception e) {
			LOG.ERROR(this, e, "schedulePeripheralV2: Exception (" + e.getMessage() + ") while scheduling maintenance: "+ uriInfo.getPath());
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.getStatus().setMessage("Failed to schedule.");
			return r.finish(output, callback, "/dashboard/maf/result.jsp", e);
		}

		return r.finish(output, callback, "/dashboard/maf/result.jsp");

	}
	
	/**
	 * Reschedule peripheral maintenance V2.
	 *
	 * @String body Request payload: json string
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request
	 * @param uriInfo
	 * @param body Request parameter
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@POST
	@Path("v2/rescheduleperipheral")
	@Produces("application/json")
	public Response reschedulePeripheralV2(
			String body,
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers,
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		LOG.INFO(this, "running V2 rescheduleperipheral");
				
		String jobid="";
		String sdate="";
		String shour="";
		String smin="";
		
		JSONObject input = JSONObject.fromObject(body);
		if (input.has("jobid")) {
			jobid = input.getString("jobid");
		}
		if (input.has("sdate")) {
			sdate = input.getString("sdate");
		}
		if (input.has("shour")) {
			shour = input.getString("shour");
		}
		if (input.has("smin")) {
			smin = input.getString("smin");
		}
		
		EntityResponse r = new EntityResponse("reschedulejob", jobid, uriInfo, headers, request);
		String user = r.getUser();
		r.setFilter(user);
		String message = "MAF job " + jobid + " is not in scheduled/autocanceled state. Cannot reschedule.";
		
		try {
			long startMsec = 0;
			SimpleDateFormat formatter = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");			
			String start = null;
			if(StringUtils.isNotBlank(sdate) && StringUtils.isNotBlank(shour) && StringUtils.isNotBlank(smin)) {
				start = sdate + " " + shour + ":" + smin + ":00";
				startMsec = formatter.parse(start).getTime();
			}
			
			Entity ejob = MafDao.getJobStatus(jobid);
			String jstatus = ejob.get("status");
			String ndjids = ejob.get("ndjids");
			String ndjstatus = ejob.get("ndjstatus");
			if ((StringUtils.isBlank(jstatus) || StringUtils.equalsIgnoreCase(jstatus, "scheduled")) 
					&& MafDao.hasScheduledHosts(jobid) > 0) {
				//update start time in schedule table
				MafDao.enableSchedule(jobid, new java.sql.Timestamp(startMsec));
				message = "Updated start time for MAF job: " + jobid;
				
			} else if (StringUtils.equalsIgnoreCase(jstatus, "autocanceled")) {
				
				if (StringUtils.isBlank(ndjstatus) || StringUtils.equalsIgnoreCase(ndjstatus, "markdown_failed")) { //no nudata nodes or no markdown triggered already
					//change all 3 tables (jobs, schedule, nodes)
					MafDao.enableSchedule(jobid, new java.sql.Timestamp(startMsec));
					MafDao.enableHosts(jobid);
					MafDao.cancelJob(jobid, null, null, null);
					message = "Rescheduled MAF job: " + jobid;
					
				} else { //has nudata nodes
					//get date_modified from schedule table
					String sdateNotified = MafDao.getLastModified(jobid);
					Date dnotified = null;
					if (!StringUtils.isBlank(sdateNotified)) {
						dnotified = formatter.parse(sdateNotified);
					}
					
					Date todate = null;
					Calendar nowDate = Calendar.getInstance();
					nowDate.add(Calendar.HOUR, -2);
					Date d = nowDate.getTime();
					todate = formatter.parse(formatter.format(d)); //convert Calendar date to required date format
					
					if (dnotified.before(todate)) { //time difference is >2h
						message = "MAF job " + jobid + " cannot be rescheduled as it is past the 2h window, current nudata job status: " + ndjstatus + ". Please schedule a new MAF job with start time atleast 3h later from now.";
						
					} else { //time difference is < 2h (or ndjstatus startswith markdown)
						MafDao.enableSchedule(jobid, new java.sql.Timestamp(startMsec));
						MafDao.enableHosts(jobid);
						if (StringUtils.isNotBlank(ndjids) && !StringUtils.equalsIgnoreCase(ndjstatus, "markdown_completed")) {
							ProctorManager pm = ProctorManager.getInstance();
							boolean cancel = false;
							for (String ndjid : ndjids.split("[\\s,]+")) {
								String status = pm.getNudataJobStatus(ndjid);
								if (!StringUtils.equalsIgnoreCase(status, "Finished")) {
									cancel = true;
									break;
								}
							}
							if (!cancel) {
								MafDao.updateNudataJobStatus(jobid, "markdown_completed");
							}
						}
						MafDao.cancelJob(jobid, null, null, null);
						message = "Rescheduled MAF job: " + jobid;
					}
				}				
			}
			Entity ent = new Entity(Entity.MAF_SERVICE, "Reschedule DB update", jobid);
			ent.set("jobid", jobid);
			EntityResult result = new EntityResult();
			result.setMetadata(ent);
			r.setResult(result);
			r.setStatusMessage(PaasStatus.OK, message);
			
		} catch (Exception e) {
			LOG.ERROR(this, e, "Exception while rescheduling " + jobid + ": "+ uriInfo.getPath());
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.getStatus().setMessage("Failed to reschedule " + jobid);
			return r.finish(output, callback, "/dashboard/maf/result.jsp", e);
		}
		return r.finish(output, callback, "/dashboard/maf/result.jsp");
		
	}

	/**
	 * Return a list of all racks proactively scanned by MAF
	 *
	 * @param filter Health status of the rack to filter from ui (optional).
	 * @param page Optional page to display output: /dashboard/maf/proactivescan.jsp (default)
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request
	 * @param response
	 * @param uriInfo
	 * @param skip Optional query parameter: 0
	 * @param limit Optional query parameter: 1000
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@GET
	@Path("proactivescan")
	@Produces("application/json")
	public Response racks(
			@QueryParam("filter") String filter, 
			@DefaultValue("0") @QueryParam("skip") int skip, 
			@DefaultValue("1000") @QueryParam("limit") int limit,
			@QueryParam("page") String page,
			@QueryParam("output") String output, @QueryParam("callback") String callback, @Context HttpHeaders headers,
			@Context HttpServletRequest request, @Context HttpServletResponse response, @Context UriInfo uriInfo) {

		EntityResponse r = new EntityResponse("racks", "racks", uriInfo, headers, request);
		r.setFilter(filter);

		String opage = "/dashboard/maf/proactivescan.jsp";
		if (!StringUtils.isBlank(page) && page.startsWith("/dashboard")) {
			opage = page;
		}

		try {
			List<Entity> all = MafDao.getRacks("all", false);
			List<Entity> healthy = MafDao.getRacks("healthy", false);
			List<Entity> unhealthy = MafDao.getRacks("unhealthy", false);
			List<Entity> inconclusive = MafDao.getRacks("inconclusive", false);
			
			List<Entity> tessHealthy = MafDao.getRacks("healthy", true);
			List<Entity> tessUnhealthy = MafDao.getRacks("unhealthy", true);
			List<Entity> tessInconclusive = MafDao.getRacks("inconclusive", true);
			
			int total = all.size();
			int schedulability = Math.round(((float)healthy.size() / (float)total) * 100);
			
			int nonTessHealthy = healthy.size() - tessHealthy.size();
			int nonTessUnhealthy = unhealthy.size() - tessUnhealthy.size();
			int nonTessInconclusive = inconclusive.size() - tessInconclusive.size();
			
			int tessTotal = tessHealthy.size() + tessUnhealthy.size() + tessInconclusive.size();
			int nonTessTotal = nonTessHealthy + nonTessUnhealthy + nonTessInconclusive;
			
			int tessSchedulability = Math.round(((float)tessHealthy.size() / (float)tessTotal) * 100);
			int nonTessSchedulability = Math.round(((float)nonTessHealthy / (float)nonTessTotal) * 100);
			
			Entity e = new Entity("metrics", null, null);
			e.set("healthy", String.valueOf(healthy.size()));
			e.set("unhealthy", String.valueOf(unhealthy.size()));
			e.set("inconclusive", String.valueOf(inconclusive.size()));
			e.set("schedulability", String.valueOf(schedulability) + "%");
			e.set("tessSchedulability", String.valueOf(tessSchedulability) + "%");
			e.set("nonTessSchedulability", String.valueOf(nonTessSchedulability) + "%");

			EntityResult result = new EntityResult();

			if (StringUtils.isNotBlank(filter)) {
				if (StringUtils.equals(filter, "healthy")) {
					total = healthy.size();
					if (limit > total) {
						limit = total;
					}
					List<Entity> hList = healthy.subList(skip, limit);
					result.setResult(hList);

				} else if (StringUtils.equals(filter, "unhealthy")) {
					total = unhealthy.size();
					if (limit > total) {
						limit = total;
					}
					List<Entity> uhList = unhealthy.subList(skip, limit);
					result.setResult(uhList);

				} else if (StringUtils.equals(filter, "inconclusive")) {
					total = inconclusive.size();
					if (limit > total) {
						limit = total;
					}
					List<Entity> iList = inconclusive.subList(skip, limit);
					result.setResult(iList);
				}
				e.set("total", Integer.toString(total));
				e.set("skip", Integer.toString(skip));
				e.set("limit", Integer.toString(limit));
				result.setMetadata(e);
				r.setResult(result);
			} else {
				if (limit > total) {
					limit = total;
				}
				List<Entity> aList = all.subList(skip, limit);
				result.setResult(aList);
				e.set("total", Integer.toString(total));
				e.set("skip", Integer.toString(skip));
				e.set("limit", Integer.toString(limit));
				result.setMetadata(e);
				r.setResult(result);
			}

			r.getStatus().setStatusCode(PaasStatus.OK);
		} catch (Exception e) {
			LOG.ERROR(this, e, "MAF proactive scan error: " + uriInfo.getPath());
			return r.finish(output, callback, opage, e);
		}

		return r.finish(output, callback, opage);
	}
	
	/**
	 * View the details of unhealthy pools on a proactively scanned rack
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param uriInfo
	 * @param rackid Path parameter: rackid
	 * @param request The HTTP servlet request
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@GET
	@Path("viewpools/{rackid}")
	@Produces("application/json")
	public Response viewRackPools(
			@PathParam("rackid") String rackid, 
			@QueryParam("output") String output,
			@QueryParam("callback") String callback, 
			@Context HttpServletRequest request, 
			@Context HttpHeaders headers,
			@Context UriInfo uriInfo) {
		
		EntityResponse r = new EntityResponse("viewPools", null, uriInfo, headers, request);
		List<Entity> epools = new ArrayList<Entity>();
		Validate.notEmpty(rackid, "rackid may not be empty");
		Validate.isTrue(Validator.isRack(rackid), "The rack is malformed (i.e. LVS:LVS01:01-400:16:05)");
		if (!r.hasPermission(request, true)) {
			return r.finish(output, callback, "/dashboard/maf/proactivescan.jsp");
		}
		try {
			Entity erack = MafDao.getRackData(rackid);
			String pools = null;
			if (erack != null) {
				pools = erack.get("last_fpools");
			}
			//for each in split, get the matching row from reparo_maf_unhealthy_pools
			String allpools = pools.substring(1, pools.length()-1);
			String[] plist = allpools.split(",");
			for (String poolkey : plist) {
				poolkey = poolkey.trim();
				try {
					Entity pool = MafDao.getPoolDetails(poolkey);
					String domain = pool.get("domain");
					String namespace = pool.get("namespace");
					String type = pool.get("type");
					String targeted = pool.get("targeted");
					String threshold = pool.get("threshold");
					String users = pool.get("users");
					String jira = pool.get("jira");
					Entity epool = new Entity(Entity.MAF_SERVICE, "pool", poolkey);
					if (StringUtils.equalsIgnoreCase(domain, "Cassini")) {
						epool.set("pool", poolkey);
						epool.set("domain", domain);
						epool.set("namespace", null);
						epool.set("type", type);
						epool.set("targeted", targeted);
						epool.set("threshold", threshold);
						epool.set("users", "DL-eBay-Ops-Search");
						epool.set("jira", null);
						epools.add(epool);
						
					} else if (StringUtils.equalsIgnoreCase(domain, "Tess")) {
						String[] nug = poolkey.split("\\|");
						String snamespace = nug[0];
						String cluster = nug[1];
						String asAttr = nug[2];
						String asValue = nug[3];
						
						//set default DL for tessmaster/saltmaster etc where below APIs fail
						String ulist = PaasContext.getProperty("ctx.mail.maf.tess.notify.to", "DL-eBay-tess-fleet");
						if (StringUtils.isNotBlank(users)) {
							ulist = users;
						} else {
							try {
								String account = TessAccountService.getAccountByNamespace(snamespace);
								String group = TessAccountService.getGroupByAccount(account);
								List<String> userList = getTessNotificationUsers(group);
								String userListStr = userList.toString();
								ulist = userListStr.substring(1, userListStr.length()-1);
							} catch (Exception e) {
								LOG.ERROR(this, e, "Exception fetching users for " + poolkey);
							}
						}
						
						if (asAttr.startsWith("applicationservice.cms.tess.io") || asAttr.startsWith("apps.tess.io") || 
								asAttr.startsWith("application.tess.io")) {
							epool.set("pool", asValue);
						} else {
							epool.set("pool", asAttr);
						}
						epool.set("domain", domain);
						epool.set("namespace", namespace);
						epool.set("type", type);
						epool.set("targeted", targeted);
						epool.set("threshold", threshold);
						epool.set("users", ulist);
						epool.set("jira", "TESS");
						epools.add(epool);
						
					} else if (StringUtils.equalsIgnoreCase(domain, "C3")) {
						if (StringUtils.startsWith(poolkey, "db_cluster")) {
							epool.set("pool", poolkey);
							epool.set("domain", domain);
							epool.set("namespace", null);
							epool.set("type", type);
							epool.set("targeted", targeted);
							epool.set("threshold", threshold);
							epool.set("users", "DL-ebay-nosqldba");
							epool.set("jira", "NOSQL");
							epools.add(epool);
						} else {
							//------C3 appsvc - get users and jira-key from CMS
							String spool = poolkey.trim();
							if (poolkey.contains("%")) {
								spool = poolkey.substring(0, poolkey.indexOf("(") - 1);
							}				
							String app = "ApplicationService[@resourceId=\"" + spool + "\"]";
							
							String dlinfo = null;
							if (StringUtils.isNotBlank(users)) {
								dlinfo = users;
							} else {
								// Get userData.authRoles from CMS
								Entity uData = StateServer.getInstance().getAppUserData(app);
								boolean hasAuthRoles = false;
								if (uData != null) {
									String managedBy = uData.get("managedBy");
									String authRoles = uData.get("authRoles");
									LOG.INFO(this,
											"App details: " + app + ", managedby: " + managedBy + ", authRoles: " + authRoles);
									if (StringUtils.isNotBlank(authRoles)) {
										dlinfo = authRoles;
										hasAuthRoles = true;
									}
								}
								// Get dedicated team from CMS
								if (!hasAuthRoles) {
									LOG.INFO(this, "Fetching dedicated team from CMS since no userData found for app: " + app);
									dlinfo = StateServer.getInstance().getAppDL(app);
								}
							}
							
							if (StringUtils.isBlank(jira)) {
								// Get Jira
								jira = StateServer.getInstance().getAppJira(app);
							}
							
							epool.set("pool", poolkey);
							epool.set("domain", domain);
							epool.set("namespace", null);
							epool.set("type", type);
							epool.set("targeted", targeted);
							epool.set("threshold", threshold);
							epool.set("users", dlinfo);
							epool.set("jira", jira);
							epools.add(epool);
						}
					}
				} catch (Exception e) {
					LOG.ERROR(this, e, "Exception fetching pool details for " + poolkey);
				}
			}
			
			EntityResult result = new EntityResult();
			result.setResult(epools);
			result.setMetadata("rack", rackid);
			r.setResult(result);
			r.getStatus().setStatusCode(PaasStatus.OK);
		} catch (Exception e) {
			LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
			return r.finish(output, callback, "/dashboard/maf/pooldetails.jsp", e);
		}

		return r.finish(output, callback, "/dashboard/maf/pooldetails.jsp");
	}
	
	/**
	 * View the details of failed health monitors on a proactively scanned rack
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param uriInfo
	 * @param rackid Path parameter: rackid
	 * @param request The HTTP servlet request
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@GET
	@Path("viewfailedhms/{rackid}")
	@Produces("application/json")
	public Response viewRackHealthMonitors(
			@PathParam("rackid") String rackid,
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpServletRequest request,
			@Context HttpHeaders headers,
			@Context UriInfo uriInfo) {

		EntityResponse r = new EntityResponse("viewFailedHms", null, uriInfo, headers, request);
		List<Entity> ehms = new ArrayList<Entity>();
		Validate.notEmpty(rackid, "rackid may not be empty");
		Validate.isTrue(Validator.isRack(rackid), "The rack is malformed (i.e. LVS:LVS01:01-400:16:05)");
		if (!r.hasPermission(request, true)) {
			return r.finish(output, callback, "/dashboard/maf/proactivescan.jsp");
		}
		try {
			Entity erack = MafDao.getRackData(rackid);
			String hms = null;
			if (erack != null) {
				hms = erack.get("failed_hms");
			}
			//for each in split, get the matching row from reparo_maf_unhealthy_pools
			String allhms = hms.substring(1, hms.length()-1);
			String[] hmlist = allhms.split(",");
			for (String hmkey : hmlist) {
				hmkey = hmkey.trim();
				try {
					Entity ehm = new Entity(Entity.MAF_SERVICE, "hm", hmkey);
					String[] nug = hmkey.split("\\|");
					String cluster = nug[0];
					String namespace = nug[1];
					String hmname = nug[2];

					ehm.set("cluster", cluster);
					ehm.set("namespace", namespace);
					ehm.set("hmname", hmname);
					ehms.add(ehm);

				} catch (Exception e) {
					LOG.ERROR(this, e, "Exception fetching health monitor details for " + hmkey);
				}
			}

			EntityResult result = new EntityResult();
			result.setResult(ehms);
			result.setMetadata("rack", rackid);
			r.setResult(result);
			r.getStatus().setStatusCode(PaasStatus.OK);
		} catch (Exception e) {
			LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
			return r.finish(output, callback, "/dashboard/maf/hmdetails.jsp", e);
		}

		return r.finish(output, callback, "/dashboard/maf/hmdetails.jsp");
	}
	
	/**
	 * Return a list of all unhealthy pools identified by MAF proactive scan
	 *
	 * @param filter pools by domain (optional).
	 * @param page Optional page to display output: /dashboard/maf/proactivescan.jsp (default)
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request
	 * @param response
	 * @param uriInfo
	 * @param type Optional query parameter: type
	 * @param skip Optional query parameter: 0
	 * @param limit Optional query parameter: 1000
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@GET
	@Path("unhealthypools")
	@Produces("application/json")
	public Response viewAllPools(
			@QueryParam("filter") String filter,
			@QueryParam("type") String type,
			@DefaultValue("0") @QueryParam("skip") int skip, 
			@DefaultValue("1000") @QueryParam("limit") int limit,
			@QueryParam("page") String page,
			@QueryParam("output") String output, 
			@QueryParam("callback") String callback, 
			@Context HttpHeaders headers,
			@Context HttpServletRequest request, 
			@Context HttpServletResponse response, 
			@Context UriInfo uriInfo) {

		EntityResponse r = new EntityResponse("pools", "pools", uriInfo, headers, request);
		r.setFilter(filter);

		String opage = "/dashboard/maf/unhealthypools.jsp";
		if (!StringUtils.isBlank(page) && page.startsWith("/dashboard")) {
			opage = page;
		}

		try {
			List<Entity> all = MafDao.getUnhealthyPools("all", null);
			List<Entity> c3 = MafDao.getUnhealthyPools("C3", null);
			List<Entity> cassini = MafDao.getUnhealthyPools("Cassini", null);
			List<Entity> tess = MafDao.getUnhealthyPools("Tess", type);
			
			int total = all.size();

			Entity e = new Entity("metrics", null, null);
			e.set("c3", String.valueOf(c3.size()));
			e.set("cassini", String.valueOf(cassini.size()));
			e.set("tess", String.valueOf(tess.size()));

			EntityResult result = new EntityResult();

			if (StringUtils.isNotBlank(filter)) {
				if (StringUtils.equals(filter, "C3")) {
					total = c3.size();
					if (limit > total) {
						limit = total;
					}
					List<Entity> c3List = c3.subList(skip, limit);
					result.setResult(c3List);
					
				} else if (StringUtils.equals(filter, "Cassini")) {
					total = cassini.size();
					if (limit > total) {
						limit = total;
					}
					List<Entity> cList = cassini.subList(skip, limit);
					result.setResult(cList);

				} else if (StringUtils.equals(filter, "Tess")) {
					total = tess.size();
					if (limit > total) {
						limit = total;
					}
					List<Entity> tList = tess.subList(skip, limit);
					result.setResult(tList);

				}
				e.set("total", Integer.toString(total));
				e.set("skip", Integer.toString(skip));
				e.set("limit", Integer.toString(limit));
				result.setMetadata(e);
				r.setResult(result);
			} else {
				if (limit > total) {
					limit = total;
				}
				List<Entity> aList = all.subList(skip, limit);
				result.setResult(aList);
				e.set("total", Integer.toString(total));
				e.set("skip", Integer.toString(skip));
				e.set("limit", Integer.toString(limit));
				result.setMetadata(e);
				r.setResult(result);
			}

			r.getStatus().setStatusCode(PaasStatus.OK);
		} catch (Exception e) {
			LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
			return r.finish(output, callback, opage, e);
		}

		return r.finish(output, callback, opage);
	}
	
	/**
	 * Return a list of all Hadoop assets decommed by MAF
	 *
	 * @param page Optional page to display output: /dashboard/maf/proactivescan.jsp (default)
	 * @param output Optional output type: json | html (default)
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
	@Path("delosaudit")
	@Produces("application/json")
	public Response viewDelosAudit(
			@QueryParam("page") String page,
			@QueryParam("output") String output, 
			@QueryParam("callback") String callback, 
			@Context HttpHeaders headers,
			@Context HttpServletRequest request, 
			@Context HttpServletResponse response, 
			@Context UriInfo uriInfo) {

		EntityResponse r = new EntityResponse("delosaudit", "delosaudit", uriInfo, headers, request);
		
		String opage = "/dashboard/maf/delosaudit.jsp";
		if (!StringUtils.isBlank(page) && page.startsWith("/dashboard")) {
			opage = page;
		}

		try {
			DelosManager delos = DelosManager.getInstance();
			List<Entity> assets = delos.mafAudit();
			List<Entity> fassets = new ArrayList<Entity>();
			List<String> skipped = new ArrayList<String>();
			
			for (Entity easset : assets) {
				String assetid = easset.get("asset");
				String dstatus = easset.get("status");
				String dt = easset.get("timestamp");
				
				//show only disabled assets that are not recommed yet
				Entity ev = MafDao.getDecommedAssetDetails(assetid);
				if (ev != null) {
					String mafstatus = ev.get("status");
					String mafjobid = ev.get("jobid");
					
					Entity efasset = new Entity(Entity.DELOS_SERVICE, "disabledhadoopssets", "mafaudit");
					efasset.set("assetid", assetid);
					efasset.set("delosstatus", dstatus);
					efasset.set("decommedon", dt);
					efasset.set("mafstatus", mafstatus);
					efasset.set("mafjobid", mafjobid);				
					fassets.add(efasset);
				} else {
					skipped.add(assetid);
				}
			}
			LOG.INFO(this, "Valid decommed Hadoop assets: " + skipped.size() + ", " + skipped);

			Entity e = new Entity("metrics", null, null);
			e.set("all", String.valueOf(fassets.size()));
			EntityResult result = new EntityResult();

			result.setResult(fassets);
			result.setMetadata(e);
			r.setResult(result);

			r.getStatus().setStatusCode(PaasStatus.OK);
		} catch (Exception e) {
			LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
			return r.finish(output, callback, opage, e);
		}

		return r.finish(output, callback, opage);
	}
	
	/**
	 * Return a list of all Nudata assets marked down currently
	 *
	 * @param page Optional page to display output
	 * @param output Optional output type: json | html (default)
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
	@Path("nudataaudit")
	@Produces("application/json")
	public Response viewNudataAudit(
			@QueryParam("page") String page,
			@QueryParam("output") String output, 
			@QueryParam("callback") String callback, 
			@Context HttpHeaders headers,
			@Context HttpServletRequest request, 
			@Context HttpServletResponse response, 
			@Context UriInfo uriInfo) {

		EntityResponse r = new EntityResponse("nudataaudit", "nudataaudit", uriInfo, headers, request);
		
		String opage = "/dashboard/maf/nudataaudit.jsp";
		if (!StringUtils.isBlank(page) && page.startsWith("/dashboard")) {
			opage = page;
		}

		try {
			List<String> nlist = ProctorManager.getInstance().getNudataMarkedDownList();
			List<Entity> fassets = new ArrayList<Entity>();
			
			for (String fqdn : nlist) {
				Entity easset = MafDao.getMarkedDownAssetDetails(fqdn);
				if (easset != null) {
					fassets.add(easset);
				}
			}
			LOG.INFO(this, "Total marked down assets found: " + fassets.size() + ", " + fassets);

			Entity e = new Entity("metrics", null, null);
			e.set("all", String.valueOf(fassets.size()));
			EntityResult result = new EntityResult();

			result.setResult(fassets);
			result.setMetadata(e);
			r.setResult(result);
			r.getStatus().setStatusCode(PaasStatus.OK);
			
		} catch (Exception e) {
			LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
			return r.finish(output, callback, opage, e);
		}

		return r.finish(output, callback, opage);
	}
	
	/**
	 * Recom MAF job.
	 *
	 * @param jobid The jobid of the scheduled maintenance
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
	@Path("recom/{jobid}")
	@Produces("application/json")
	public Response recomOrphaned(
			@PathParam("jobid") String jobid,
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers,
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		EntityResponse r = new EntityResponse("recom", jobid, uriInfo, headers, request);
		String user = r.getUser();

		try {
			List<String> recomList = MafDao.getUnrecommedAssets(jobid);
			String message = "";
			if (recomList.size() > 0) {
				DelosManager delos = DelosManager.getInstance();
				String[] assetArr =  recomList.toArray(new String[recomList.size()]);
				Entity dres = delos.execute("recom", jobid, user, "found by audit", assetArr);
				if (dres.contains("success") && StringUtils.equalsIgnoreCase(dres.get("success"), "true")) {
					for (String assetid : recomList) {
						MafDao.updateRecomStatusOfOrphaned(assetid);
					}
					message = "Triggered hadoop recom request for MAF job " + jobid + ": " + recomList;
				} else {
					message = "Hadoop recom request failed for MAF job " + jobid + ": " + recomList + ": " + (dres.contains("message") ? dres.get("message") : "");
					//notify hadoop team
					String to = PaasContext.getProperty("ctx.mail.maf.hadoop.notify.to", "DL-eBay-Hadoop-Services-Alerts@ebay.com");
					String cc = getMafNotifyRecipientsForJob(jobid);
					String subject = "Hadoop Recom Failure Notification";
					String description = "MAF planned maintenance was canceled, but recom request failed for MAF job " + jobid + ": " + recomList + ". Reason: " + (dres.contains("message") ? dres.get("message") : "");
					EmailNotify.notifyHadoopRecomFailure(subject, description, to, cc);
				}
				MafDao.clearJobRollbackDueDate(jobid);

			} else {
				message = "There are no Hadoop nodes to be recommed in MAF job: " + jobid;
			}

			EntityResult result = new EntityResult();
			r.getStatus().setStatusCode(PaasStatus.OK);
			Entity pdetails = new Entity(Entity.MAF_SERVICE, "recom", jobid);
			result.setResult(pdetails);
			r.setResult(result);
			r.getStatus().setMessage(message);

		} catch (Exception e) {
			LOG.ERROR(this, e, "Failed to recom MAF job: "+ jobid + ". " + uriInfo.getPath());
			return r.finish(output, callback, "/dashboard/maf/recomresult.jsp", e);
		}
		return r.finish(output, callback, "/dashboard/maf/recomresult.jsp");
	}

//	public List<Entity> getAllTessAssetsInMaintenance(String az, String name, String filter) {
//
//		List<Entity> assets = new ArrayList<Entity>();
//		SimpleDateFormat localFormat = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
//		localFormat.setTimeZone(TimeZone.getTimeZone("GMT-7"));
//		Calendar nowDate = Calendar.getInstance();
//		Date d = nowDate.getTime();
//		Date todate = null;
//		try {
//			todate = localFormat.parse(localFormat.format(d));
//		} catch (ParseException e1) {
//			LOG.ERROR(this, e1, "Failed to parse current time to date");
//		}
//
//		TessGetMaintenanceObjectRequest req = new TessGetMaintenanceObjectRequest(az, name);
//		PerformResponse resp = req.perform();
//		JSONObject res = resp.getResult();
//		JSONArray mlist = res.getJSONArray("response");
//		if (mlist.size() > 0) {
//			for (int i = 0; i < mlist.size(); i++) {
//				try {
//					JSONObject mobj = mlist.getJSONObject(i);
//					JSONObject mstatusObj = mobj.getJSONObject("status");
//					JSONObject mspecObj = mobj.getJSONObject("spec");
//					if (StringUtils.equalsIgnoreCase(mstatusObj.getString("state"), "scheduled")) {
//						String contact = mspecObj.getJSONObject("contact").getString("owner");
//
//						@SuppressWarnings("unchecked")
//						List<String> crList = (List<String>) mspecObj.get("crId");
//						StringBuilder crs = new StringBuilder();
//						for (String scr : crList) {
//							crs.append(scr).append(", ");
//						}
//						String tempCr = crs.toString();
//						String cr = tempCr.substring(0, tempCr.length() - 2);
//
//						String description = mspecObj.getString("description");
//						String startUtc = mspecObj.getString("planStartTime"); // 2021-09-30T05:48:58Z
//						String endUtc = mspecObj.getString("planEndTime");
//
//						SimpleDateFormat utcFormat = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'");
//						utcFormat.setTimeZone(TimeZone.getTimeZone("UTC"));
//						Date sdate = utcFormat.parse(startUtc);
//						Date edate = utcFormat.parse(endUtc);
//
//						String start = localFormat.format(sdate);
//						String end = localFormat.format(edate);
//
//						JSONArray scopeArr = mspecObj.getJSONArray("scope");
//						for (int j = 0; j < scopeArr.size(); j++) {
//							JSONObject scope = scopeArr.getJSONObject(j);
//							String saz = scope.getString("az");
//							String cluster = scope.getString("cluster");
//							JSONObject selector = scope.getJSONObject("selector");
//							JSONArray matchExpressions = selector.getJSONArray("matchExpressions");
//							for (int k = 0; k < matchExpressions.size(); k++) {
//								JSONObject matchExpression = matchExpressions.getJSONObject(k);
//								if (StringUtils.equalsIgnoreCase(matchExpression.getString("key"), "infra.tess.io/asset-name")) {
//									@SuppressWarnings("unchecked")
//									List<String> assetList = (List<String>) matchExpression.get("values");
//									for (String asset : assetList) {
//										Entity easset = new Entity(Entity.MAF_SERVICE, "maintenanceObject", asset);
//										easset.set("assetid", asset);
//										easset.set("az", saz);
//										easset.set("cluster", cluster);
//										easset.set("cr", cr);
//										easset.set("description", description);
//										easset.set("contact", contact);
//										easset.set("start", start);
//										easset.set("end", end);
//
//										if (StringUtils.equalsIgnoreCase(filter, "active")) {
//											Date lend = localFormat.parse(end);
//											if (todate.before(lend)) {
//												assets.add(easset);
//											}
//										} else {
//											assets.add(easset);
//										}
//									}
//								}
//							}
//						}
//					}
//
//				} catch (Exception e) {
//					LOG.ERROR(this, e, "Failed to parse a maintenance object");
//				}
//			}
//		}
//		return assets;
//	}
//
//	/**
//	 * Return a list of Tess assets under maintenance
//	 *
//	 * @param page Optional page to display output: /dashboard/maf/tessmaintenance.jsp (default)
//	 * @param output Optional output type: json | html (default)
//	 * @param callback The JSON callback method to be returned with the response object (optional)
//	 * @param headers
//	 * @param request
//	 * @param response
//	 * @param uriInfo
//	 * @response.representation.200.mediaType application/json
//	 * @return the json status object
//	 */
//	@GET
//	@Path("tessmaintenance")
//	@Produces("application/json")
//	public Response viewTessMaintenance(
//			@QueryParam("filter") String filter,
//			@QueryParam("page") String page,
//			@QueryParam("output") String output,
//			@QueryParam("callback") String callback,
//			@Context HttpHeaders headers,
//			@Context HttpServletRequest request,
//			@Context HttpServletResponse response,
//			@Context UriInfo uriInfo) {
//
//		EntityResponse r = new EntityResponse("tessmaintenance", "tessmaintenance", uriInfo, headers, request);
//
//		if (StringUtils.isBlank(filter)) {
//			filter = null;
//		}
//		String opage = "/dashboard/maf/tessmaintenance.jsp";
//		if (!StringUtils.isBlank(page) && page.startsWith("/dashboard")) {
//			opage = page;
//		}
//		try {
//			List<Entity> assets = getAllTessAssetsInMaintenance(null, null, filter);
//
//			LOG.INFO(this, "Tess assets under maintenance: " + assets.size());
//
//			Entity e = new Entity("metrics", null, null);
//			e.set("all", String.valueOf(assets.size()));
//			EntityResult result = new EntityResult();
//
//			result.setResult(assets);
//			result.setMetadata(e);
//			r.setResult(result);
//
//			r.getStatus().setStatusCode(PaasStatus.OK);
//		} catch (Exception e) {
//			LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
//			return r.finish(output, callback, opage, e);
//		}
//
//		return r.finish(output, callback, opage);
//	}
	
	public boolean setTessAssetsInMaintenance(String jobid, String mname, String az, String cluster, 
			String contact, String owner, String start, String end, List<String> assets) {
		
		String[] assetArr =  assets.toArray(new String[assets.size()]);
		String payload = "{" +
			"\"apiVersion\": \"fleet.crd.tess.io/v1alpha1\"," +
			"\"kind\": \"Maintenance\"," +
			"\"metadata\": {" +
				"\"creationTimestamp\": \"2022-01-18T21:44:27Z\"," +
				"\"labels\": {" +
					"\"fleet.tess.io/maintenance-source\": \"maf\"," +
					//"\"fleet.tess.io/maintenance-time\": \"20211122230000\"," +
					"\"infra.tess.io/availability_zone\": \""+az+"\"" +
				"}," +
				"\"name\": \""+jobid+"\"," +
				//"\"namespace\": \"default\"" +
			"}," +
			"\"spec\": {" +
				"\"contact\": {" +
					"\"email\": \""+contact+"\"," +
					"\"owner\": \""+owner+"\"," +
					"\"slack\": \"#tess-issues\"" +
				"}," +
				"\"crId\": [\""+jobid+"\"]," +
				"\"description\": \""+mname+"\"," +
				"\"planEndTime\": \""+end+"\"," + // \"2022-05-18T23:00:00Z\"
				"\"planStartTime\": \""+start+"\"," +
				"\"reason\": \""+mname+"\"," +
				"\"scope\": [{" +
					"\"az\": \""+az+"\"," +
					"\"cluster\": \""+cluster+"\"," +
					"\"selector\": {" +
						"\"matchExpressions\": [{" +
							"\"key\": \"infra.tess.io/asset-name\"," +
							"\"operator\": \"In\"," +
							"\"values\": " + Arrays.toString(assetArr) +
						"}]"+
					"}," +
					"\"type\": \"computenode\"" +
				"}]," +
				"\"source\": \"maf\"," +
				"\"strategy\": \"exclusive\"" +
			"}" +
		"}";
		try {
			org.codehaus.jettison.json.JSONObject o = new org.codehaus.jettison.json.JSONObject(payload);
			TessCreateMaintenanceObjectRequest req = new TessCreateMaintenanceObjectRequest(az, o.toString());
			PerformResponse resp = req.perform();
			LOG.INFO(this, "------POST status: " + resp.getStatus() + ", result: " + resp.getResult().toString());
			return resp.getStatus();
		} catch (JSONException e) {
			LOG.ERROR(this, e, "Failed to convert payload to JSON");
		}
		return false;
	}
	
	/**
	 * Trigger breakfix ticket creation
	 *
	 * @param page Optional page to display output: /dashboard/maf/createbreakfix.jsp (default)
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request
	 * @param response
	 * @param uriInfo
	 * @param assets Optional query parameter: assets
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@GET
	@Path("triggercreatebreakfix")
	@Produces("application/json")
	public Response triggerCreateBreakfixTicket(
			@QueryParam("assets") String assets,
			@QueryParam("page") String page,
			@QueryParam("output") String output, 
			@QueryParam("callback") String callback, 
			@Context HttpHeaders headers,
			@Context HttpServletRequest request, 
			@Context HttpServletResponse response, 
			@Context UriInfo uriInfo) {

		EntityResponse r = new EntityResponse("createbreakfix", "createbreakfix", uriInfo, headers, request);
		
		String opage = "/dashboard/maf/createbreakfix.jsp";
		if (!StringUtils.isBlank(page) && page.startsWith("/dashboard")) {
			opage = page;
		}
		try {
			Entity pdetails = new Entity(Entity.MAF_SERVICE, "createBreakfix", assets);
			Entity e = new Entity("metadata", null, null);
			e.set("assets", assets);
			EntityResult result = new EntityResult();

			result.setResult(pdetails);
			result.setMetadata(e);
			r.setResult(result);
			r.setStatusMessage(PaasStatus.OK, "");
			//r.getStatus().setStatusCode(PaasStatus.OK);
		} catch (Exception e) {
			LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
			return r.finish(output, callback, opage, e);
		}
		return r.finish(output, callback, opage);
	}
	
	/**
	 * Create a breakfix ticket to fix assets with lom issues
	 *
	 * @param assets The assets to be fixed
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
	@POST
	@Path("createbreakfix")
	@Produces("application/json")
	public Response createBreakfix(
			@FormParam("assets") String assets,
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers,
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		EntityResponse r = new EntityResponse("createbreakfix", assets, uriInfo, headers, request);
		String user = r.getUser();
		try {
			String msg = "";
			HashMap<String, String> alreadyTicketed = new HashMap<String, String>();
			HashMap<String, String> newTicketed = new HashMap<String, String>();
			List<String> toBeTicketed = new ArrayList<String>();
			String[] alist = assets.split("[\\s,]+");
			for (String assetid : alist) {
				String ticket = MafDao.getOpenTicket(assetid);
				if (StringUtils.isNotBlank(ticket)) {
					String status = TraceAndSnowService.getService().getTicketStatusForWorkflow(ticket, "FIND_SASRV");
					if("closed".equalsIgnoreCase(status) || "resolved".equalsIgnoreCase(status)) {
						MafDao.updateBreakfixStatus(assetid);
						toBeTicketed.add(assetid);
					} else {
						alreadyTicketed.put(assetid, ticket);
					}
				} else {
					toBeTicketed.add(assetid);
				}
			}

			for (String assetid : toBeTicketed) {
				String rackid = StateServer.getInstance().getRack(assetid, SOURCE.DEFAULT);
				EntityResult result = StateServer.getInstance().asset(rackid, assetid, StateServer.SOURCE.DEFAULT);
				Entity asset = result.getSingle();

				String title = "LOM is not reachable, please fix it";
				StringBuilder desc = new StringBuilder();
				desc.append("Maintenance on asset: " + assetid + " is blocked as the LOM is not reachable.").append("\n");
				desc.append("Please fix the LOM issue, so the maintenance can be scheduled using MAF.");
				String description = desc.toString();
				String ticket = "";
				try {
					ticket = TraceAndSnowService.getService().createSASRV(rackid, assetid,
							asset.get(StateConstants.ASSETID), asset.get(StateConstants.IP),
							asset.get(StateConstants.CLASS_OF_SERVICE),
							asset.get(StateConstants.RESERVED_RESOURCE), title, description,
							BuildTickets.TYPE_BREAKFIX, "ILOM", "Other", "LOMIP", user, null, null,
							TicketPriority.STANDARD);
					if (!StringUtils.isBlank(ticket) && !StringUtils.startsWithIgnoreCase(ticket, "Failure creating ticket")) {
						newTicketed.put(assetid, ticket);
					}
				} catch (Exception e) {
					LOG.ERROR(MAF.class, e.getMessage());
				}
			}
			Thread.sleep(20000);
			SnowClient sClient = SnowClient.getService();
			for (Map.Entry<String, String> entry : newTicketed.entrySet()) {
				String assetid = entry.getKey();
				String transid = entry.getValue();
				String ticketid = null;
				org.codehaus.jettison.json.JSONObject st = sClient.checkCRTicketStatus(transid);
				if (st!=null) {
					ticketid = st.getString("number");
				}
				if (StringUtils.isBlank(ticketid)) {
					MafDao.recordBreakfix(assetid, transid);
				} else {
					entry.setValue(ticketid);
					MafDao.recordBreakfix(assetid, ticketid);
				}
			}

			if (alreadyTicketed.size() > 0) {
				msg = "Assets already ticketed: " + alreadyTicketed.toString() + ". ";
			}
			if (newTicketed.size() > 0) {
				msg += "Assets ticketed now: " + newTicketed.toString();
 			}

			Entity details = new Entity(Entity.MAF_SERVICE, "createbreakfix", assets);
			EntityResult result = new EntityResult();
			result.setResult(details);
			Entity e = new Entity("metadata", null, null);
			e.set("assets", assets);
			result.setMetadata(e);
			r.setResult(result);
			r.setStatusMessage(PaasStatus.OK, msg);
		} catch (Exception e) {
			LOG.ERROR(this, e, "Failed to create breakfix ticket for: "+ assets + ". " + uriInfo.getPath());
			r.setStatusMessage(PaasStatus.ERROR, "Failed to create breakfix ticket");
			return r.finish(output, callback, "/dashboard/maf/createbreakfix.jsp", e);
		}
		return r.finish(output, callback, "/dashboard/maf/createbreakfix.jsp");
	}

	private String runParallelPeripheralHealthChecks(
			Entity mdata,
			Entity pdetails,
			StringBuilder msb,
			String message,
			String user,
			String source,
			String target,
			String mainttype,
			HashMap<String, Entity> eList,
			List<String> zoomLive,
			List<String> zoomWarmcache,
			List<String> zoomFqdns,
			List<String> storageLive,
			List<String> storageWarmcache,
			List<String> hadoopLive,
			List<String> hadoopWarmcache,
			List<String> hadoopFqdns,
			List<String> cassiniLive,
			List<String> cassiniWarmcache,
			String[] chassislist,
			Map<String, String> fqdnEnvMap) {

		final Map<String, String> healthMessageMap = new ConcurrentHashMap<String, String>();
		final Map<String, List<Entity>> healthResultMap = new ConcurrentHashMap<String, List<Entity>>();
		final Map<String, String> healthMetadataMap = new ConcurrentHashMap<String, String>();
		final String[] messageRef = new String[] { message };

		ExecutorService executorService = PaasContext.newFixedThreadPool(4, 3000);
		List<Future<Void>> futures = new ArrayList<Future<Void>>();
		HashMap<Future<Void>, String> futureTypes = new HashMap<Future<Void>, String>();
		try {
			if (zoomLive.size() > 0 || zoomWarmcache.size() > 0) {
				Future<Void> future = executorService.submit(new Callable<Void>() {
					@Override
					public Void call() throws Exception {
						populateZoomHealthBlock(healthMessageMap, healthResultMap, eList, zoomLive, zoomWarmcache, zoomFqdns,
								user, source, target);
						return null;
					}
				});
				futures.add(future);
				futureTypes.put(future, "zoomLive");
			}
			if (storageLive.size() > 0 || storageWarmcache.size() > 0) {
				Future<Void> future = executorService.submit(new Callable<Void>() {
					@Override
					public Void call() throws Exception {
						populateStorageHealthBlock(healthMessageMap, healthResultMap, eList, storageLive, storageWarmcache,
								fqdnEnvMap, user, source, target);
						return null;
					}
				});
				futures.add(future);
				futureTypes.put(future, "storageLive");
			}
			if (hadoopLive.size() > 0 || hadoopWarmcache.size() > 0) {
				Future<Void> future = executorService.submit(new Callable<Void>() {
					@Override
					public Void call() throws Exception {
						populateHadoopHealthBlock(healthMessageMap, healthResultMap, healthMetadataMap, eList, hadoopLive,
								hadoopWarmcache, hadoopFqdns, user, source, target, mainttype);
						return null;
					}
				});
				futures.add(future);
				futureTypes.put(future, "hadoopLive");
			}
			if (cassiniLive.size() > 0 || cassiniWarmcache.size() > 0) {
				Future<Void> future = executorService.submit(new Callable<Void>() {
					@Override
					public Void call() throws Exception {
						populateCassiniHealthBlock(healthMessageMap, healthResultMap, healthMetadataMap, messageRef, eList,
								cassiniLive, cassiniWarmcache, chassislist, user, source, target);
						return null;
					}
				});
				futures.add(future);
				futureTypes.put(future, "cassiniLive");
			}
			awaitFutures(futures, futureTypes, "parallel peripheral health checks", 10);
		} catch(Exception e){
			return e.getMessage();
		} finally {
			try {
				executorService.shutdownNow();
			} catch (Exception ignore) {
				// ignore
			}			
		}

		message = messageRef[0];
		if (StringUtils.isNotBlank(healthMetadataMap.get("estimate"))) {
			mdata.set("estimate", healthMetadataMap.get("estimate"));
		}
		if (StringUtils.isNotBlank(healthMetadataMap.get("failedPools"))) {
			mdata.set("failedPools", healthMetadataMap.get("failedPools"));
		}
		if (healthMessageMap.containsKey("zoomHealthMessage")) {
			pdetails.set("zoomHealthMessage", healthMessageMap.get("zoomHealthMessage"));
			msb.append(healthMessageMap.get("zoomHealthMessage"));
			pdetails.addChildren("zoomHealthResult", healthResultMap.get("zoomHealthResult"));
		}
		if (healthMessageMap.containsKey("storageHealthMessage")) {
			pdetails.set("storageHealthMessage", healthMessageMap.get("storageHealthMessage"));
			msb.append(healthMessageMap.get("storageHealthMessage"));
			pdetails.addChildren("storageHealthResult", healthResultMap.get("storageHealthResult"));
		}
		if (healthMessageMap.containsKey("hadoopHealthMessage")) {
			pdetails.set("hadoopHealthMessage", healthMessageMap.get("hadoopHealthMessage"));
			msb.append(healthMessageMap.get("hadoopHealthMessage"));
			pdetails.addChildren("hadoopHealthResult", healthResultMap.get("hadoopHealthResult"));
		}
		if (healthMessageMap.containsKey("cassiniHealthMessage")) {
			pdetails.set("cassiniHealthMessage", healthMessageMap.get("cassiniHealthMessage"));
			msb.append(healthMessageMap.get("cassiniHealthMessage"));
			pdetails.addChildren("cassiniHealthResult", healthResultMap.get("cassiniHealthResult"));
		}
		return message;
	}

	private void populateZoomHealthBlock(
			Map<String, String> healthMessageMap,
			Map<String, List<Entity>> healthResultMap,
			HashMap<String, Entity> eList,
			List<String> zoomLive,
			List<String> zoomWarmcache,
			List<String> zoomFqdns,
			String user,
			String source,
			String target) {
		LOG.INFO(this, "MAF user: " + user + ", source: " + source + ", target: " + target + ", Zoom health check started");
		String zoomMessage = "Zoom health is UNKNOWN. Please contact DL-eBay-zstore-oncall-alerts.";
		if (zoomLive.size() > 0) {
			String[] fqdnArr = zoomFqdns.toArray(new String[zoomFqdns.size()]);
			String zres = ProctorManager.getInstance().checkZstoreHealth(fqdnArr);
			if (StringUtils.isNotBlank(zres)) {
				JsonObject zresult = parseJsonObject(zres);
				if (zresult.has("check-result")) {
					String zstatus = zresult.get("check-result").getAsString();
					if (StringUtils.equalsIgnoreCase(zstatus, "pass")) {
						zoomMessage = "Zoom health check SUCCEEDED";
					} else if (StringUtils.equalsIgnoreCase(zstatus, "failure")) {
						String errorMsg = zresult.has("error-msg") ? zresult.get("error-msg").getAsString() : "";
						zoomMessage = "Zoom health check FAILED: " + errorMsg + ". Please contact DL-eBay-zstore-oncall-alerts.";
					}
				}
			}
		}
		List<Entity> zoomHealthResult = checkServerHealth(eList, zoomFqdns, zoomWarmcache, "RR-Zoom",
				MAF_VALIDATION_SALT_RETRIES, MAF_VALIDATION_SALT_TIMEOUT_MILLISECONDS);
		healthMessageMap.put("zoomHealthMessage", zoomMessage);
		healthResultMap.put("zoomHealthResult", zoomHealthResult);
		LOG.INFO(this, "MAF user: " + user + ", source: " + source + ", target: " + target + ", Zoom health check completed");
	}

	private void populateStorageHealthBlock(
			Map<String, String> healthMessageMap,
			Map<String, List<Entity>> healthResultMap,
			Map<String, Entity> eList,
			List<String> storageLive,
			List<String> storageWarmcache,
			Map<String, String> fqdnEnvMap,
			String user,
			String source,
			String target) {
		LOG.INFO(this, "MAF user: " + user + ", source: " + source + ", target: " + target + ", Storage health check started");
		String storageMessage = "Storage health is UNKNOWN. ";
		List<Entity> storageHealthResult = new ArrayList<Entity>();

		if (storageLive.size() > 0) {
			final Map<String, Entity> storageEntityMap = new ConcurrentHashMap<String, Entity>();
			ExecutorService storageExecutorService = PaasContext.newFixedThreadPool(100, 3000);
			List<Future<Void>> storageFutures = new ArrayList<Future<Void>>();
			try {
				for (final String assetid : storageLive) {
					storageFutures.add(storageExecutorService.submit(new Callable<Void>() {
						@Override
						public Void call() throws Exception {
							String fqdn = eList.get(assetid).get("fqdn");
							String sping = NetworkUtil.ping(fqdn, 1) ? "up" : "down";
							String arch = StateServer.getInstance().getHostArchitecture(fqdn);
							String env = fqdnEnvMap.get(fqdn);
							String ctype = eList.get(assetid).get("ctype");
							String dedicated = null;

							if (StringUtils.equalsIgnoreCase(ctype, "TessNode")) {
								if (StringUtils.equalsIgnoreCase(arch, "ceph")) {
									dedicated = "Ceph";
								} else {
									try {
										TessComputeNode tci = TessClusterInfoDBAccess.getClusterByAsset(assetid);
										dedicated = tci.getDedicated();
										if (StringUtils.equalsIgnoreCase(dedicated, "sds")) {
											dedicated = "NuBlox";
										}
									} catch (Exception e) {
										LOG.ERROR(this, e, "Dedicated is null from DB for: " + assetid);
										try {
											TessGetMetadataRequest req = new TessGetMetadataRequest(assetid);
											PerformResponse resp = req.perform();
											if (resp.getStatus()) {
												JsonObject res = resp.getGsonResult();
												JsonObject metadata = res.getAsJsonObject("response").getAsJsonObject("labels");
												if (metadata.has("dedicated") && !metadata.get("dedicated").isJsonNull()) {
													dedicated = metadata.get("dedicated").getAsString();
												}
												if (StringUtils.equalsIgnoreCase(dedicated, "sds")) {
													dedicated = "NuBlox";
												}
											} else {
												LOG.ERROR(this, "GetMetadata request failed for " + assetid + ", response: " + resp.getResult());
												dedicated = env;
											}
										} catch (Exception ex) {
											LOG.ERROR(this, ex, "Exception occurred while fetching Tess metadata for " + assetid);
											dedicated = env;
										}
									}
								}
							} else if (StringUtils.equalsIgnoreCase(ctype, "Baremetal")) {
								if (StringUtils.equalsIgnoreCase(arch, "ceph")) {
									dedicated = "Ceph";
								} else {
									dedicated = env;
								}
							}

							Entity ehealth = new Entity(Entity.HEALTH_SERVICE, "status", assetid);
							ehealth.set("assetid", assetid);
							ehealth.set("hostname", fqdn);
							ehealth.set("rr", eList.get(assetid).get("rr"));
							ehealth.set("ping_status", sping);
							ehealth.set("lom_status", eList.get(assetid).get("lom_status"));
							ehealth.set("storage_type", dedicated);
							storageEntityMap.put(assetid, ehealth);
							return null;
						}
					}));
				}
			} finally {
				shutdownExecutor(storageExecutorService, 3, "Storage health check executor timed out");
			}
			//awaitFutures(storageFutures, "storage health checks");

			boolean hasNuBlox = false;
			boolean hasNuShare = false;
			boolean hasNuObject = false;
			boolean hasNuKV = false;
			boolean hasNuDocument = false;
			boolean hasNuData = false;
			boolean hasNuColumnar = false;
			boolean hasCeph = false;

			for (String assetid : storageLive) {
				Entity ehealth = storageEntityMap.get(assetid);
				if (ehealth == null) {
					continue;
				}
				storageHealthResult.add(ehealth);
				String dedicated = ehealth.get("storage_type");
				if (StringUtils.equalsIgnoreCase(dedicated, "NuBlox")) {
					hasNuBlox = true;
				} else if (StringUtils.equalsIgnoreCase(dedicated, "NuShare")) {
					hasNuShare = true;
				} else if (StringUtils.equalsIgnoreCase(dedicated, "NuObject")) {
					hasNuObject = true;
				} else if (StringUtils.equalsIgnoreCase(dedicated, "NuKV")) {
					hasNuKV = true;
				} else if (StringUtils.equalsIgnoreCase(dedicated, "NuDocument")) {
					hasNuDocument = true;
				} else if (StringUtils.equalsIgnoreCase(dedicated, "Nudata")) {
					hasNuData = true;
				} else if (StringUtils.equalsIgnoreCase(dedicated, "NuColumnar")) {
					hasNuColumnar = true;
				} else if (StringUtils.equalsIgnoreCase(dedicated, "Ceph")) {
					hasCeph = true;
				}
			}

			if (hasNuBlox || hasNuShare || hasNuObject || hasCeph) {
				StringBuilder sb = new StringBuilder();
				sb.append("Please contact ");
				if (hasNuBlox || hasNuShare) {
					sb.append(PaasContext.getProperty("maf.sds.notify.to", "DL-eBay-SDS-Oncall@ebay.com") + " for NuBlox/NuShare hosts, ");
				}
				if (hasNuObject) {
					sb.append(PaasContext.getProperty("maf.nuobject.notify.to", "DL-eBay-NuObject@ebay.com") + " for NuObject hosts, ");
				}
				if (hasCeph) {
					sb.append(PaasContext.getProperty("maf.ceph.notify.to", "DL-eBay-CloudStorage@ebay.com") + " for Ceph hosts, ");
				}
				String temp = sb.toString();
				String suffix = temp.substring(0, temp.length() - 2);
				storageMessage += "<font color=\"red\">" + suffix + "</font>";
				storageMessage += ". NOTE: Storage hosts should be scheduled atleast 24h in advance.";
			}
		}

		if (storageWarmcache.size() > 0) {
			for (String assetid : storageWarmcache) {
				Entity ehealth = new Entity(Entity.HEALTH_SERVICE, "status", assetid);
				ehealth.set("assetid", assetid);
				ehealth.set("hostname", "warmcache");
				ehealth.set("rr", eList.get(assetid).get("rr"));
				ehealth.set("ping_status", null);
				ehealth.set("lom_status", eList.get(assetid).get("lom_status"));
				ehealth.set("storage_type", null);
				storageHealthResult.add(ehealth);
			}
		}

		healthMessageMap.put("storageHealthMessage", storageMessage);
		healthResultMap.put("storageHealthResult", storageHealthResult);
		LOG.INFO(this, "MAF user: " + user + ", source: " + source + ", target: " + target + ", Storage health check completed");
	}

	private void populateHadoopHealthBlock(
			Map<String, String> healthMessageMap,
			Map<String, List<Entity>> healthResultMap,
			Map<String, String> healthMetadataMap,
			HashMap<String, Entity> eList,
			List<String> hadoopLive,
			List<String> hadoopWarmcache,
			List<String> hadoopFqdns,
			String user,
			String source,
			String target,
			String mainttype) {
		LOG.INFO(this, "MAF user: " + user + ", source: " + source + ", target: " + target + ", Hadoop health check started");
		String hadoopMessage = "Hadoop health check SUCCEEDED";
		DelosManager delos = DelosManager.getInstance();
		if (hadoopLive.size() > 0) {
			String[] assetArr = hadoopLive.toArray(new String[hadoopLive.size()]);
			Entity dres = delos.execute("precheck", null, user, mainttype + " maintenance validation", assetArr);
			if (dres.contains("success") && StringUtils.equalsIgnoreCase(dres.get("success"), "true")) {
				String time = "";
				if (dres.contains("estimate")) {
					String ts = dres.get("estimate");
					if (StringUtils.equals(ts, "0")) {
						time = "There are no assets to be decommed.";
					} else {
						healthMetadataMap.put("estimate", ts);
						time = "<font color=\"red\">WARNING!</font> Decom is estimated to complete by " + ts + ". Please select the start time accordingly.";
					}
				}
				hadoopMessage = "Hadoop health check SUCCEEDED. " + time;
			} else {
				hadoopMessage = "Hadoop health check FAILED: " + (dres.contains("message") ? dres.get("message") : "") + ". Please notify DL-eBay-Hadoop-Services-Alerts.";
			}
		}
		List<Entity> hadoopHealthResult = checkServerHealth(eList, hadoopFqdns, hadoopWarmcache, "RR-Hadoop",
				MAF_VALIDATION_SALT_RETRIES, MAF_VALIDATION_SALT_TIMEOUT_MILLISECONDS);
		healthMessageMap.put("hadoopHealthMessage", hadoopMessage);
		healthResultMap.put("hadoopHealthResult", hadoopHealthResult);
		LOG.INFO(this, "MAF user: " + user + ", source: " + source + ", target: " + target + ", Hadoop health check completed");
	}

	private void populateCassiniHealthBlock(
			Map<String, String> healthMessageMap,
			Map<String, List<Entity>> healthResultMap,
			Map<String, String> healthMetadataMap,
			String[] messageRef,
			Map<String, Entity> eList,
			List<String> cassiniLive,
			List<String> cassiniWarmcache,
			String[] chassislist,
			String user,
			String source,
			String target) {
		LOG.INFO(this, "MAF user: " + user + ", source: " + source + ", target: " + target + ", Cassini health check started");
		String cassiniMessage = null;
		List<Entity> cassiniHealthResult = new ArrayList<Entity>();
		if (StringUtils.equalsIgnoreCase(source, "parenttag") && chassislist.length > 1) {
			messageRef[0] = "More than one chassis cannot be scheduled for RR-Cassini";
		} else {
			StringBuilder sb = new StringBuilder();
			boolean unhealthypool = false;
			boolean noncache = false;
			if (cassiniLive.size() > 0) {
				List<String> columns = new ArrayList<String>();
				List<String> dupcolAssets = new ArrayList<String>();
				List<String> failedPools = new ArrayList<String>();

				HashMap<String, List<String>> poolfqdns = new HashMap<String, List<String>>();
				final HashMap<String, String> poolhealth = new HashMap<String, String>();
				List<Entity> assets = new ArrayList<Entity>();
				boolean dupcol = false;
				for (String assetid : cassiniLive) {
					Entity instance = null;
					EntityResult instanceRes = null;
					if (StringUtils.equalsIgnoreCase(eList.get(assetid).get("owner"), StateConstants.MANAGEDBY_Tess)) {
						instanceRes = StateServer.getInstance().getCompute(assetid, true);
					} else {
						instanceRes = StateServer.getInstance().getCompute(assetid, false);
					}
					if (instanceRes != null && instanceRes.getTotalNum() == 1) {
						instance = instanceRes.getFirst();
					}

					String fqdn = eList.get(assetid).get("fqdn");
					String sping = NetworkUtil.ping(fqdn, 1) ? "up" : "down";
					String app = null;
					String col = null;
					String vcluster = null;
					if (instance != null) {
						EntityResult res = null;
						if (StringUtils.equalsIgnoreCase(eList.get(assetid).get("owner"), StateConstants.MANAGEDBY_Tess)) {
							res = StateServer.getInstance().getServiceInstance(assetid, true);
						} else {
							res = StateServer.getInstance().getServiceInstance(assetid, false);
						}
						if (res != null && res.getTotalNum() == 1) {
							Entity si = res.getFirst();
							String sinst = si.get("odbMoName");
							app = si.get("appServiceId");

							if (poolfqdns.containsKey(app)) {
								List<String> pfqdns = poolfqdns.get(app);
								pfqdns.add(instance.get("label"));
								poolfqdns.put(app, pfqdns);
							} else {
								List<String> pfqdns = new ArrayList<String>();
								pfqdns.add(instance.get("label"));
								poolfqdns.put(app, pfqdns);
							}

							col = StateServer.getInstance().getColumn(sinst);
							if (StringUtils.isNotBlank(col)) {
								if (columns.contains(col)) {
									dupcolAssets.add(assetid);
									dupcol = true;
								} else {
									columns.add(col);
								}
							}
						} else {
							String computeip = instance.get("resourceId");
							vcluster = StateServer.getInstance().getVcluster(computeip);
						}
					}

					Entity easset = new Entity(Entity.MAF_SERVICE, "dbrecord", assetid);
					easset.set("assetid", assetid);
					easset.set("hostname", fqdn);
					easset.set("rr", eList.get(assetid).get("rr"));
					easset.set("ping_status", sping);
					easset.set("lom_status", eList.get(assetid).get("lom_status"));
					easset.set("column", col);
					easset.set("pool", app);
					easset.set("vcluster", vcluster);
					assets.add(easset);
				}

				if (dupcol) {
					sb.append("Assets with duplicate column found: " + dupcolAssets + ". ");
				}

				for (Map.Entry<String, List<String>> entry : poolfqdns.entrySet()) {
					String pool = entry.getKey();
					List<String> vms = entry.getValue();
					if (ProctorManager.getInstance().checkPaasAppHealth(pool, vms)) {
						poolhealth.put(pool, "healthy");
					} else {
						poolhealth.put(pool, "unhealthy");
						failedPools.add(pool);
					}
				}

				if (failedPools.size() > 0) {
					String str = failedPools.toString();
					String fpools = str.substring(1, str.length() - 1);
					healthMetadataMap.put("failedPools", fpools);
				}

				final boolean[] unhealthypoolRef = new boolean[] { false };
				final boolean[] noncacheRef = new boolean[] { false };
				final Map<String, Entity> cassiniEntityMap = new ConcurrentHashMap<String, Entity>();
				ExecutorService cassiniExecutorService = PaasContext.newFixedThreadPool(100, 3000);
				List<Future<Void>> cassiniFutures = new ArrayList<Future<Void>>();
				try {
					for (final Entity easset : assets) {
						cassiniFutures.add(cassiniExecutorService.submit(new Callable<Void>() {
							@Override
							public Void call() throws Exception {
								String status = null;
								if (StringUtils.equals(easset.get("ping_status"), "down")) {
									status = "Node is down, ok to proceed";
								} else {
									String assetid = easset.get("assetid");
									String owner = eList.get(assetid).get("owner");
									boolean tess = false;
									boolean nopods = false;
									boolean missingPods = false;
									boolean podup = false;
									if (StringUtils.equalsIgnoreCase(owner, StateConstants.MANAGEDBY_Tess)) {
										tess = true;
										List<String> epods = new ArrayList<String>();
										TessGetPodRequest req = new TessGetPodRequest(assetid);
										GetPodPerfromResponse resp1 = (GetPodPerfromResponse) req.perform();
										if (resp1.getStatus()) {
											JsonObject res = resp1.getGsonResult();
											JsonArray pods = res.getAsJsonArray("response");
											int podCount = pods.size();
											for (int i = 0; i < podCount; i++) {
												try {
													JsonObject pod = pods.get(i).getAsJsonObject();
													JsonObject podMetadata = pod.getAsJsonObject("metadata");
													String namespace = podMetadata.get("namespace").getAsString();
													if (!StringUtils.equalsIgnoreCase(namespace, "cassini-system")) {
														continue;
													}
													JsonObject stat = pod.getAsJsonObject("status");
													String phase = stat.get("phase").getAsString();
													if (StringUtils.equalsIgnoreCase(phase, "Running")) {
														epods.add(stat.get("podIP").getAsString());
													}
												} catch (Exception e) {
													LOG.ERROR(this, e, "Exception occurred while fetching one of the pods details for " + assetid);
												}
											}
											if (epods.size() > 0) {
												for (String pip : epods) {
													if (NetworkUtil.ping(pip, 1)) {
														podup = true;
														break;
													}
												}
											} else {
												nopods = true;
											}
										} else {
											LOG.INFO(this, "TessGetPods api for Cassini node failed, response: " + resp1.getGsonResult());
											missingPods = true;
										}
									}
									if (tess) {
										if (nopods) {
											status = "No Cassini pods found, ok to proceed";
										} else if (!missingPods && !podup) {
											status = "Cassini pod is down, ok to proceed";
										}
									}
									if (!tess || missingPods || podup) {
										String pool = easset.get("pool");
										String vcluster = easset.get("vcluster");
										if (pool != null) {
											status = poolhealth.get(pool);
											if (StringUtils.equals(status, "unhealthy")) {
												synchronized (unhealthypoolRef) {
													unhealthypoolRef[0] = true;
												}
											}
										} else if (vcluster != null) {
											if (vcluster.startsWith("cassini") && vcluster.contains("cache")) {
												status = "cache vcluster";
											} else if (vcluster.startsWith("cassini") && vcluster.contains("decommed")) {
												status = "decommed vcluster";
											} else if (vcluster.startsWith("cassini-testing")) {
												status = "test vcluster";
											} else {
												status = "not a cache/decommed/test vcluster";
												synchronized (noncacheRef) {
													noncacheRef[0] = true;
												}
											}
										}
									}
								}
								easset.set("health_status", status);
								cassiniEntityMap.put(easset.get("assetid"), easset);
								return null;
							}
						}));
					}
				} finally {
					shutdownExecutor(cassiniExecutorService, 3, "Cassini health check executor timed out");
				}
				//awaitFutures(cassiniFutures, "cassini health checks");

				for (Entity easset : assets) {
					Entity processedAsset = cassiniEntityMap.get(easset.get("assetid"));
					if (processedAsset != null) {
						cassiniHealthResult.add(processedAsset);
					}
				}
				unhealthypool = unhealthypoolRef[0];
				noncache = noncacheRef[0];
			}

			if (cassiniWarmcache.size() > 0) {
				for (String assetid : cassiniWarmcache) {
					Entity easset = new Entity(Entity.MAF_SERVICE, "dbrecord", assetid);
					easset.set("assetid", assetid);
					easset.set("hostname", "warmcache");
					easset.set("rr", eList.get(assetid).get("rr"));
					easset.set("ping_status", null);
					easset.set("lom_status", eList.get(assetid).get("lom_status"));
					easset.set("column", null);
					easset.set("pool", null);
					easset.set("vcluster", null);
					easset.set("health_status", null);
					cassiniHealthResult.add(easset);
				}
			}
			if (unhealthypool) {
				sb.append("One or more pools are unhealthy. ");
			}
			if (noncache) {
				sb.append("One or more assets don't belong to cache/decommed vcluster. ");
			}

			String msg = sb.toString();
			if (StringUtils.isBlank(msg)) {
				sb.append("Cassini health check SUCCEEDED");
			} else if (msg.contains("unhealthy") || msg.contains("column")) {
				sb.append("Cassini health check FAILED. Please notify DL-eBay-Ops-Search.");
			} else if (msg.contains("vcluster")) {
				sb.append("Cassini health is UNKNOWN. Assets cannot be scheduled until Cassini team confirms. Please notify DL-eBay-Ops-Search.");
			}
			cassiniMessage = sb.toString();
		}

		if (cassiniMessage != null) {
			healthMessageMap.put("cassiniHealthMessage", cassiniMessage);
			healthResultMap.put("cassiniHealthResult", cassiniHealthResult);
		}
		LOG.INFO(this, "MAF user: " + user + ", source: " + source + ", target: " + target + ", Cassini health check completed");
	}

	private JsonObject parseJsonObject(String json) {
		return new JsonParser().parse(json).getAsJsonObject();
	}

	private void awaitFutures(List<Future<Void>> futures, HashMap<Future<Void>, String> futureTypes, String context, int timeoutMinutes) {
		long deadline = System.currentTimeMillis() + TimeUnit.MINUTES.toMillis(timeoutMinutes);
		for (Future<Void> future : futures) {
			String futureType = futureTypes.get(future);
			if (StringUtils.isBlank(futureType)) {
				futureType = "unknown";
			}
			try {
				long remaining = deadline - System.currentTimeMillis();
				if (remaining <= 0) {
					throw new RuntimeException("Timeout during " + context + " from " + futureType);
				}
				future.get(remaining, TimeUnit.MILLISECONDS);
			} catch (java.util.concurrent.TimeoutException e) {
				throw new RuntimeException("Timeout during " + context + " from " + futureType, e);
			} catch (Exception e) {
				throw new RuntimeException("Failure during " + context + " from " + futureType, e);
			}
		}
	}

	private void shutdownExecutor(ExecutorService executorService, int timeoutMinutes, String errorMessage) {
		boolean terminated = false;
		try {
			executorService.shutdown();
			terminated = executorService.awaitTermination(timeoutMinutes, TimeUnit.MINUTES);
		} catch (Exception ignore) {
			// ignore
		}
		if (!terminated) {
			try {
				executorService.shutdownNow();
			} catch (Exception ignore) {
				// ignore
			}
			LOG.ERROR(this, errorMessage);
		}
	}
	
}

