package com.ebay.cloud.reparo.api.v2;

import java.io.ByteArrayInputStream;
import java.io.ObjectInputStream;
import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.sql.SQLException;
import java.text.DateFormat;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.ws.rs.Consumes;
import javax.ws.rs.DELETE;
import javax.ws.rs.DefaultValue;
import javax.ws.rs.GET;
import javax.ws.rs.POST;
import javax.ws.rs.PUT;
import javax.ws.rs.Path;
import javax.ws.rs.PathParam;
import javax.ws.rs.Produces;
import javax.ws.rs.QueryParam;
import javax.ws.rs.core.Context;
import javax.ws.rs.core.HttpHeaders;
import javax.ws.rs.core.MediaType;
import javax.ws.rs.core.Response;
import javax.ws.rs.core.UriInfo;

import net.sf.json.JSONSerializer;
import org.apache.commons.lang.StringUtils;
import org.apache.http.entity.StringEntity;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.bm.management.DefaultPerfromRequest;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.auth.AuthManager;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.mongo.BaseJobDo;
import com.ebay.cloud.reparo.db.mongo.MongoBaseJobDAO;
import com.ebay.cloud.reparo.db.mongo.MongoDaoManager;
import com.ebay.cloud.reparo.db.mongo.MongoReparoClusterDao;
import com.ebay.cloud.reparo.db.mongo.MongoReparoInstanceDao;
import com.ebay.cloud.reparo.db.mongo.MongoReparoJobDAO;
import com.ebay.cloud.reparo.db.mongo.ReparoCluster;
import com.ebay.cloud.reparo.db.mongo.ReparoInstance;
import com.ebay.cloud.reparo.db.mongo.ReparoJobDo;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.peers.PeersManager;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.scheduler.SchedulerType;
import com.ebay.cloud.reparo.scheduler.JobId;
import com.ebay.cloud.reparo.scheduler.JobMessageManager;
import com.ebay.cloud.reparo.scheduler.JobStatusDetails;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.LocalSchedulerMonitoring;
import com.ebay.cloud.reparo.scheduler.LocalSchedulerMonitoring.ReparoQrtzAbstractTrigger;
import com.ebay.cloud.reparo.scheduler.LocalSchedulerMonitoring.ReparoQrtzJobDetail;
import com.ebay.cloud.reparo.scheduler.LocalSchedulerMonitoring.ReparoQrtzLock;
import com.ebay.cloud.reparo.scheduler.LocalSchedulerMonitoring.ReparoQrtzSchedulerState;
import com.ebay.cloud.reparo.scheduler.LocalSchedulerMonitoring.ReparoQrtzTrigger;
import com.ebay.cloud.reparo.util.DateUtil;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.workflow.WorkFlowJob;
import com.ebay.cloud.reparo.workflow.util.JacksonUtil;
import com.ebay.cloud.v1.common.types.JobStatus;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import edu.emory.mathcs.backport.java.util.Collections;
import net.sf.json.JSONArray;
import net.sf.json.JSONObject;

@Path("/v2/cluster")
public class Cluster {
	@GET
	@Path("")
	@Produces("application/json")
	public Response cluster(@QueryParam("page") String page, @QueryParam("output") String output,
			@QueryParam("callback") String callback, @Context HttpHeaders headers, @Context HttpServletRequest request,
			@Context UriInfo uriInfo) {
		EntityResponse r = new EntityResponse("Cluster", "Cluster", uriInfo, headers, request);
		if (!r.hasPermission(request, true)) {
			return r.finish("json", callback, null);
		}
		try {
			List<ReparoCluster> reparoClusters = MongoReparoClusterDao.getInstance().getReparoClusters();
			List<Entity> entities = new ArrayList<>();
			for (ReparoCluster reparoCluster : reparoClusters) {
				Entity entity = new Entity("ReparoCluster", "ReparoClusterInstance", reparoCluster.getClusterName());
				entity.set("clusterName", reparoCluster.getClusterName());
				entity.set("enabled", Boolean.toString(reparoCluster.isEnabled()));
				entity.set("defaultCluster", Boolean.toString(
						StringUtils.equals(SchedulerManager.getDefaultClusterName(), reparoCluster.getClusterName())));
				entity.set("dedicated", Boolean.toString(reparoCluster.isDedicated()));
				entity.set("created", DateUtil.formatLocal(reparoCluster.getCreated()));
				entity.set("lastUpdated", DateUtil.formatLocal(reparoCluster.getLastUpdated()));
				entities.add(entity);
			}

			EntityResult result = new EntityResult();
			result.setResult(entities);
			r.setResult(result);
			r.getStatus().setStatusCode(PaasStatus.OK);
		} catch (Exception e) {
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.setStatusMessage(PaasStatus.ERROR, e.getMessage());
		}

		r.setLabel("Cluster");
		return r.finish("json", callback, null);
	}

	@GET
	@Path("getServiceId")
	@Produces("application/json")
	public Response getServiceId(@QueryParam("output") String output, @QueryParam("callback") String callback,
	                             @Context HttpHeaders headers, @Context HttpServletRequest request, @Context UriInfo uriInfo) {
		EntityResponse r = new EntityResponse("GetServiceId", "GetServiceId", uriInfo, headers, request);
		if (!r.hasPermission(request, true)) {
			return r.finish("json", callback, null);
		}
		try {
			String id = StringUtils.defaultIfBlank(PaasContext.getServiceId(), "N/A");
			Entity entity = new Entity("ServiceId", "ServiceId", id);
			entity.set("serviceId", id);

			List<Entity> entities = new ArrayList<>();
			entities.add(entity);

			EntityResult result = new EntityResult();
			result.setResult(entities);
			r.setResult(result);
			r.getStatus().setStatusCode(PaasStatus.OK);
		} catch (Exception e) {
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.setStatusMessage(PaasStatus.ERROR, e.getMessage());
		}

		r.setLabel("ServiceId");
		return r.finish("json", callback, null);
	}

	@GET
	@Path("peers")
	@Produces("application/json")
	public Response getPeers(@QueryParam("output") String output, @QueryParam("callback") String callback,
	                         @Context HttpHeaders headers, @Context HttpServletRequest request, @Context UriInfo uriInfo) {
		EntityResponse r = new EntityResponse("GetPeers", "GetPeers", uriInfo, headers, request);
		if (!r.hasPermission(request, true)) {
			return r.finish("json", callback, null);
		}
		try {
			List<String> peers = PeersManager.getInstance().getDeployedPeers();
			List<String> activePeers = PeersManager.getInstance().getActivePeers();
			try {
				for (String peer : activePeers) {
					if (!peers.contains(peer)){
						peers.add(peer);
					}
				}
			}catch(Exception ignore){}

			Entity entity = new Entity("Peers", "Peers", "PeersInfo");
			entity.set("peers", JacksonUtil.toJSon(peers));
			entity.set("activePeers", JacksonUtil.toJSon(activePeers));

			List<Entity> entities = new ArrayList<>();
			entities.add(entity);

			EntityResult result = new EntityResult();
			result.setResult(entities);
			r.setResult(result);
			r.getStatus().setStatusCode(PaasStatus.OK);
		} catch (Exception e) {
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.setStatusMessage(PaasStatus.ERROR, e.getMessage());
		}

		r.setLabel("Peers");
		return r.finish("json", callback, null);
	}

    @GET
    @Path("peersDetail")
    @Produces("application/json")
    public Response getPeersDetail(@QueryParam("output") String output, @QueryParam("callback") String callback,
                                   @Context HttpHeaders headers, @Context HttpServletRequest request, @Context UriInfo uriInfo) {
        EntityResponse r = new EntityResponse("GetPeersDetail", "GetPeersDetail", uriInfo, headers, request);
		if (!r.hasPermission(request, true)) {
			return r.finish("json", callback, null);
		}
        try {
            List<String> peers = PeersManager.getInstance().getDeployedPeers();
            List<String> activePeers = PeersManager.getInstance().getActivePeers();
            try {
                for (String peer : activePeers) {
                    if (!peers.contains(peer)){
                        peers.add(peer);
                    }
                }
            }catch(Exception ignore){}

            List<Entity> entities = new ArrayList<>();

            for (String peer : peers) {
                Entity entity = new Entity("PeerDetail", "PeerDetail", peer);
                entity.set("peer", peer);

                try {
                    if (!activePeers.contains(peer)){
                        entity.set("result", "Instance Down");
                    } else {
                        String response = NetworkUtil.perform("http://" + peer + ":8080/reparo/admin/ValidateInternals",
                                null, NetworkUtil.OpType.GET, null, null, null, null, null,
                                NetworkUtil.CHECK_TIMEOUT, true);

                        JSONObject json = (JSONObject) JSONSerializer.toJSON(response);
                        JSONObject resultJson = json.getJSONObject("result");
                        entity.set("result", resultJson.toString());
                    }
                } catch (Exception e) {
                    entity.set("result", "Failure retrieving status: " + e.getMessage());
                }
                entities.add(entity);
            }

            EntityResult result = new EntityResult();
            result.setResult(entities);
            r.setResult(result);
            r.getStatus().setStatusCode(PaasStatus.OK);
        } catch (Exception e) {
            r.getStatus().setStatusCode(PaasStatus.ERROR);
            r.setStatusMessage(PaasStatus.ERROR, e.getMessage());
        }

        r.setLabel("PeersDetail");
        return r.finish("json", callback, null);
    }

	@POST
	@Path("{clusterName}")
	@Produces("application/json")
	public Response createCluster(@PathParam("clusterName") final String clusterName, @QueryParam("page") String page,
			@QueryParam("output") String output, @QueryParam("callback") String callback, @Context HttpHeaders headers,
			@Context HttpServletRequest request, @Context UriInfo uriInfo) {
		EntityResponse r = new EntityResponse("Cluster", "Cluster", uriInfo, headers, request);
		if (!r.hasPermission(request, true)) {
			return r.finish("json", callback, null);
		}

		try {
			String resp = MongoReparoClusterDao.getInstance().updateOrCreateReparoCluster(clusterName);
			if (StringUtils.isBlank(resp)) {
				throw new Exception("Failed to create cluster :" + clusterName);
			}
			Entity entity = new Entity("ReparoCluster", "ReparoCluster", clusterName);
			entity.set("clusterName", resp);
			List<Entity> entities = new ArrayList<>();
			entities.add(entity);

			EntityResult result = new EntityResult();
			result.setResult(entities);
			r.setResult(result);
			r.getStatus().setStatusCode(PaasStatus.OK);
		} catch (Exception e) {
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.setStatusMessage(PaasStatus.ERROR, e.getMessage());
		}

		r.setLabel("Cluster");
		return r.finish("json", callback, null);
	}

	@POST
	@Path("{clusterName}/delete")
	@Produces("application/json")
	public Response deleteCluster(@PathParam("clusterName") final String clusterName, @QueryParam("page") String page,
			@QueryParam("output") String output, @QueryParam("callback") String callback, @Context HttpHeaders headers,
			@Context HttpServletRequest request, @Context UriInfo uriInfo) {
		EntityResponse r = new EntityResponse("Cluster", "Cluster", uriInfo, headers, request);
		if (!r.hasPermission(request, true)) {
			return r.finish("json", callback, null);
		}

		try {
			String resp = Integer.toString(MongoReparoClusterDao.getInstance().deleteReparoCluster(clusterName));
			if (StringUtils.isBlank(resp)) {
				throw new Exception("Failed to delete cluster :" + clusterName);
			}
			Entity entity = new Entity("ReparoCluster", "ReparoCluster", clusterName);
			entity.set("affected", resp);
			List<Entity> entities = new ArrayList<>();
			entities.add(entity);

			EntityResult result = new EntityResult();
			result.setResult(entities);
			r.setResult(result);
			r.getStatus().setStatusCode(PaasStatus.OK);
		} catch (Exception e) {
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.setStatusMessage(PaasStatus.ERROR, e.getMessage());
		}

		r.setLabel("Cluster");
		return r.finish("json", callback, null);
	}

	@POST
	@Path("{clusterName}/enable")
	@Produces("application/json")
	public Response enableCluster(@PathParam("clusterName") final String clusterName,
			@QueryParam("enabled") Boolean enabled, @QueryParam("page") String page,
			@QueryParam("output") String output, @QueryParam("callback") String callback, @Context HttpHeaders headers,
			@Context HttpServletRequest request, @Context UriInfo uriInfo) {
		EntityResponse r = new EntityResponse("Cluster", "Cluster", uriInfo, headers, request);
		if (!r.hasPermission(request, true)) {
			return r.finish("json", callback, null);
		}

		try {
			if (enabled == null) {
				throw new Exception("No enable/disable action is specified: " + clusterName);
			}

			String resp = MongoReparoClusterDao.getInstance().enableReparoCluster(clusterName, enabled);
			if (StringUtils.isBlank(resp)) {
				throw new Exception("Failed to enable/disable cluster :" + clusterName);
			}
			Entity entity = new Entity("ReparoCluster", "ReparoCluster", clusterName);
			entity.set("clusterName", resp);
			List<Entity> entities = new ArrayList<>();
			entities.add(entity);

			EntityResult result = new EntityResult();
			result.setResult(entities);
			r.setResult(result);
			r.getStatus().setStatusCode(PaasStatus.OK);
		} catch (Exception e) {
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.setStatusMessage(PaasStatus.ERROR, e.getMessage());
		}

		r.setLabel("Cluster");
		return r.finish("json", callback, null);
	}

	@POST
	@Path("{clusterName}/dedicated")
	@Produces("application/json")
	public Response markDedicatedCluster(@PathParam("clusterName") final String clusterName,
			@QueryParam("dedicated") Boolean dedicated, @QueryParam("page") String page,
			@QueryParam("output") String output, @QueryParam("callback") String callback, @Context HttpHeaders headers,
			@Context HttpServletRequest request, @Context UriInfo uriInfo) {
		EntityResponse r = new EntityResponse("Cluster", "Cluster", uriInfo, headers, request);
		if (!r.hasPermission(request, true)) {
			return r.finish("json", callback, null);
		}

		try {
			if (dedicated == null) {
				throw new Exception("No mark dedicated/un-dedicated action is specified: " + clusterName);
			}

			String resp = MongoReparoClusterDao.getInstance().markDedicatedReparoCluster(clusterName, dedicated);
			if (StringUtils.isBlank(resp)) {
				throw new Exception("Failed to mark dedicated/un-dedicated cluster :" + clusterName);
			}
			Entity entity = new Entity("ReparoCluster", "ReparoCluster", clusterName);
			entity.set("clusterName", resp);
			List<Entity> entities = new ArrayList<>();
			entities.add(entity);

			EntityResult result = new EntityResult();
			result.setResult(entities);
			r.setResult(result);
			r.getStatus().setStatusCode(PaasStatus.OK);
		} catch (Exception e) {
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.setStatusMessage(PaasStatus.ERROR, e.getMessage());
		}

		r.setLabel("Cluster");
		return r.finish("json", callback, null);
	}

	@GET
	@Path("{clusterName}/instance")
	@Produces("application/json")
	public Response clusterInstance(@PathParam("clusterName") final String clusterName, @QueryParam("page") String page,
			@QueryParam("output") String output, @QueryParam("callback") String callback, @Context HttpHeaders headers,
			@Context HttpServletRequest request, @Context UriInfo uriInfo) {
		EntityResponse r = new EntityResponse("Cluster", "ClusterInstances", uriInfo, headers, request);
		if (!r.hasPermission(request, true)) {
			return r.finish("json", callback, null);
		}

		try {
			EntityResult result = new EntityResult();
			result.setResult(LocalSchedulerMonitoring.getClusterInstance(clusterName));
			r.setResult(result);
			r.getStatus().setStatusCode(PaasStatus.OK);
		} catch (Exception e) {
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.setStatusMessage(PaasStatus.ERROR, e.getMessage());
		}

		r.setLabel("ClusterInstances");
		return r.finish("json", callback, null);
	}

	@GET
	@Path("instance")
	@Produces("application/json")
	public Response instances(@QueryParam("page") String page, @QueryParam("output") String output,
			@QueryParam("callback") String callback, @Context HttpHeaders headers, @Context HttpServletRequest request,
			@Context UriInfo uriInfo) {
		EntityResponse r = new EntityResponse("Cluster", "ClusterInstances", uriInfo, headers, request);
		if (!r.hasPermission(request, true)) {
			return r.finish("json", callback, null);
		}

		try {
			EntityResult result = new EntityResult();
			result.setResult(LocalSchedulerMonitoring.getClusterInstance(null));
			r.setResult(result);
			r.getStatus().setStatusCode(PaasStatus.OK);
		} catch (Exception e) {
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.setStatusMessage(PaasStatus.ERROR, e.getMessage());
		}

		r.setLabel("ClusterInstances");
		return r.finish("json", callback, null);
	}

	@POST
	@Path("instance/{instanceId}/{clusterName}")
	@Produces("application/json")
	public Response changeInstanceCluster(@PathParam("instanceId") final String instanceId,
			@PathParam("clusterName") final String clusterName, @QueryParam("page") String page,
			@QueryParam("output") String output, @QueryParam("callback") String callback, @Context HttpHeaders headers,
			@Context HttpServletRequest request, @Context UriInfo uriInfo) {
		EntityResponse r = new EntityResponse("Cluster", "Cluster", uriInfo, headers, request);
		if (!r.hasPermission(request, true)) {
			return r.finish("json", callback, null);
		}

		try {
			Boolean updateResult = MongoReparoInstanceDao.getInstance().updateInstanceCluster(instanceId, clusterName);

			List<Entity> entities = new ArrayList<>();
			Entity entity = new Entity("ReparoCluster", "ReparoClusterInstance", instanceId);
			entity.set("updateResult", Boolean.toString(updateResult));
			entities.add(entity);

			EntityResult result = new EntityResult();
			result.setResult(entities);
			r.setResult(result);
			r.getStatus().setStatusCode(PaasStatus.OK);
		} catch (Exception e) {
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.setStatusMessage(PaasStatus.ERROR, e.getMessage());
		}

		r.setLabel("ClusterInstances");
		return r.finish("json", callback, null);
	}

	// Monitoring

	@GET
	@Path("jobs/metrics")
	@Produces("application/json")
	public Response jobClusterMetrics(@QueryParam("page") String page, @QueryParam("output") String output,
			@QueryParam("callback") String callback, @Context HttpHeaders headers, @Context HttpServletRequest request,
			@Context UriInfo uriInfo) {
		EntityResponse r = new EntityResponse("JobClusterMetrics", "JobClusterMetrics", uriInfo, headers, request);
		try {
			List<Entity> entities = new ArrayList<>();

			Entity summary = new Entity("Cluster", "Metrics", "Summary");
			JSONObject jobSummary = new JSONObject();
			jobSummary.put("scheduledJobs", MongoReparoJobDAO.getInstance().countScheduledJobs());
			jobSummary.put("runningJobs", MongoReparoJobDAO.getInstance().countRunningJobs());
			// jobSummary.put("pauseJobs",
			// MongoReparoJobDAO.getInstance().countPausedJobs());
			summary.set("persistentJobs", jobSummary.toString());

			JSONObject hostSummary = new JSONObject();
			long notUpdated = PaasContext.getLongProperty("sched.v2.failover.NoUpdateThreshold", 10 * 60 * 1000L);
			List<MongoReparoJobDAO.LostedServer> hosts = MongoReparoJobDAO.getInstance()
					.findHostsHaveRunningJobPending(new Date(System.currentTimeMillis() - notUpdated));
			hostSummary.put("pendingHosts", JacksonUtil.toJSon(hosts));
			hostSummary.put("activeHosts", JacksonUtil.toJSon(PeersManager.getInstance().getActivePeers()));
			hostSummary.put("depoloyedHosts", JacksonUtil.toJSon(PeersManager.getInstance().getDeployedPeers()));
			summary.set("hosts", hostSummary.toString());
			entities.add(summary);

			List<Entity> instances = LocalSchedulerMonitoring.getClusterInstance(null);
			JSONObject jobScheduleSummary = LocalSchedulerMonitoring.getAllInstanceJobMetrics(instances, false);
			if (jobScheduleSummary.containsKey("instanceJobSummary") && !r.hasPermission(request, true)) {
				jobScheduleSummary.remove("instanceJobSummary");
			}
			summary.set("scheduler", jobScheduleSummary.toString());
			entities.addAll(instances);

			EntityResult result = new EntityResult();
			result.setResult(entities);
			r.setResult(result);
			r.getStatus().setStatusCode(PaasStatus.OK);
		} catch (Exception e) {
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.setStatusMessage(PaasStatus.ERROR, e.getMessage());
		}

		r.setLabel("JobsMetrics");
		return r.finish("json", callback, null);
	}

	@GET
	@Path("jobs/metrics/{host}")
	@Produces("application/json")
	public Response jobClusterInstanceMetrics(@PathParam("host") String host,
			@DefaultValue("false") @QueryParam("skipTriggerDetails") Boolean skipTriggerDetails,
			@DefaultValue("false") @QueryParam("skipScheduledJobIds") Boolean skipScheduledJobIds,
			@DefaultValue("false") @QueryParam("skipLongRunningJobIds") Boolean skipLongRunningJobIds,
			@QueryParam("page") String page, @QueryParam("output") String output,
			@QueryParam("callback") String callback, @Context HttpHeaders headers, @Context HttpServletRequest request,
			@Context UriInfo uriInfo) throws Exception {
		if (!PaasContext.isDev() && StringUtils.equalsIgnoreCase(MongoDaoManager.instance().getHostName(), host)) {
			return localJobClusterInstanceMetrics(skipTriggerDetails, skipScheduledJobIds, skipLongRunningJobIds, page,
					output, callback, headers, request, uriInfo);
		}
		String url = "http://" + host + ":8080/reparo/v2/cluster/jobs/metrics/local";
		if (skipTriggerDetails != null) {
			url += "?skipTriggerDetails=" + skipTriggerDetails;
		}
		return LocalSchedulerMonitoring.retrieveRemoteEntity(host, url, "Metrics", callback, headers, request, uriInfo);
	}

	@GET
	@Path("jobs/metrics/local")
	@Produces("application/json")
	public Response localJobClusterInstanceMetrics(
			@DefaultValue("false") @QueryParam("skipTriggerDetails") Boolean skipTriggerDetails,
			@DefaultValue("false") @QueryParam("skipScheduledJobIds") Boolean skipScheduledJobIds,
			@DefaultValue("false") @QueryParam("skipLongRunningJobIds") Boolean skipLongRunningJobIds,
			@QueryParam("page") String page, @QueryParam("output") String output,
			@QueryParam("callback") String callback, @Context HttpHeaders headers, @Context HttpServletRequest request,
			@Context UriInfo uriInfo) throws SQLException {
		List<ReparoQrtzTrigger> reparoQrtzTriggers = SchedulerManager.getInstance().getLocalSchedulerMonitoring()
				.getTriggers(null, null, null);
		return localJobSchedulerAbstractTriggers("Metrics",
				SchedulerManager.getInstance().getLocalSchedulerMonitoring().retrieveLocalJobMetrics(reparoQrtzTriggers,
						skipScheduledJobIds, skipLongRunningJobIds),
				(skipTriggerDetails != null && skipTriggerDetails == true) ? null : reparoQrtzTriggers, page, output,
				callback, headers, request, uriInfo);
	}

	@GET
	@Path("jobs/threads")
	@Produces("application/json")
	public Response jobExecutionThreadMonitoring(@QueryParam("page") String page, @QueryParam("output") String output,
			@QueryParam("callback") String callback, @Context HttpHeaders headers, @Context HttpServletRequest request,
			@Context UriInfo uriInfo) throws Exception {
		EntityResponse r = new EntityResponse("Cluster", "JobThreads", uriInfo, headers, request);
		if (!r.hasPermission(request, true)) {
			return r.finish("json", callback, null);
		}
		if (!isNseTeamUser(r.getUser())) {
			return Response.status(Response.Status.FORBIDDEN).entity("NSE team membership is required").build();
		}
		ObjectNode resp = SchedulerManager.getInstance().getLocalSchedulerMonitoring()
				.getJobExecutionThreadMonitoring();
		return Response.status(javax.ws.rs.core.Response.Status.OK).entity(JacksonUtil.toJSon(resp)).build();
	}

	@GET
	@Path("jobs/threads/{host}")
	@Produces("application/json")
	public Response jobExecutionThreadMonitoring(@DefaultValue("ALL") @QueryParam("filter") String filter,
			@PathParam("host") String host, @QueryParam("page") String page, @QueryParam("output") String output,
			@QueryParam("callback") String callback, @Context HttpHeaders headers, @Context HttpServletRequest request,
			@Context UriInfo uriInfo) throws Exception {
		EntityResponse r = new EntityResponse("Cluster", "JobThreads", uriInfo, headers, request);
		if (!r.hasPermission(request, true)) {
			return r.finish("json", callback, null);
		}
		if (!isNseTeamUser(r.getUser())) {
			return Response.status(Response.Status.FORBIDDEN).entity("NSE team membership is required").build();
		}
		if (!PaasContext.isDev() && StringUtils.equalsIgnoreCase(MongoDaoManager.instance().getHostName(), host)) {
			return localJobExecutionThreadMonitoring(filter, page, output, callback, headers, request, uriInfo);
		} else if (PaasContext.isDev()) {
			host = "localhost";
		}
		String url = "http://" + host + ":8080/reparo/v2/cluster/jobs/threads/local?filter=" + filter;
		String tfToken = "Bearer " + DefaultPerfromRequest.getTrustFabricToken();
		String resp = NetworkUtil.perform(url, null, NetworkUtil.OpType.GET, null, null, null, null,
				tfToken, null, NetworkUtil.CHECK_TIMEOUT, true);
		return Response.status(javax.ws.rs.core.Response.Status.OK).entity(resp).build();
	}

	@GET
	@Path("jobs/threads/local")
	@Produces("application/json")
	public Response localJobExecutionThreadMonitoring(@DefaultValue("ALL") @QueryParam("filter") String filter,
			@QueryParam("page") String page, @QueryParam("output") String output,
			@QueryParam("callback") String callback, @Context HttpHeaders headers, @Context HttpServletRequest request,
			@Context UriInfo uriInfo) throws SQLException {
		Map<String, Object> jobStackTraceElementMap = StringUtils.equalsIgnoreCase(filter, "JOBS")
				? SchedulerManager.getInstance().getLocalSchedulerMonitoring().getJobStageRunningInfo()
				: SchedulerManager.getInstance().getLocalSchedulerMonitoring().getLocalJobExecutionThreadMonitoring();
		return Response.status(javax.ws.rs.core.Response.Status.OK).entity(JacksonUtil.toJSon(jobStackTraceElementMap))
				.build();
	}

	private boolean isNseTeamUser(String user) {
		AuthManager authManager = AuthManager.getInstance();
		return authManager != null && authManager.isNseTeamUser(user);
	}

	@GET
	@Path("jobs/thread/{jobId}")
	@Produces("application/json")
	public Response jobExecutionThread(@PathParam("jobId") String jobId, @QueryParam("page") String page,
			@QueryParam("output") String output, @QueryParam("callback") String callback, @Context HttpHeaders headers,
			@Context HttpServletRequest request, @Context UriInfo uriInfo) throws Exception {

		final JobStatusDetails jobDetails = JobsManager.getInstance().getJobDetails(JobId.createFromString(jobId),
				SchedulerManager.StatusDetailLevel.JOB_DETAIL);

		if (jobDetails == null) {
			return Response.status(javax.ws.rs.core.Response.Status.NOT_FOUND).entity("Job not found: " + jobId)
					.build();
		}

		String host = jobDetails.getJobStateData().getRunsOnHost();
		JobStatusEnum jobStatus = jobDetails.getStatus();

		Boolean stageTimeoutMonitoringEnabled = false;
		List<String> jobNames = PaasContext.getListProperty("Jobsched.v2.stage.monitoring.timeout.jobnames");
		if (jobNames != null && !jobNames.isEmpty()) {
			for (String jobName : jobNames) {
				if (StringUtils.containsIgnoreCase(jobId, jobName)) {
					stageTimeoutMonitoringEnabled = true;
				}
			}
		}

		String resp = null;
		if (!PaasContext.isDev() && StringUtils.equalsIgnoreCase(MongoDaoManager.instance().getHostName(), host)) {
			resp = JacksonUtil.toJSon(SchedulerManager.getInstance().getLocalSchedulerMonitoring()
					.getLocalJobExecutionThreadMonitoringByJobId(jobId));
		}

		if (StringUtils.isBlank(resp)) {
			String url = "http://" + host + ":8080/reparo/v2/cluster/jobs/thread/local/"
					+ URLEncoder.encode(jobId, "UTF-8") + "?output=" + output;
			String tfToken = "Bearer " + DefaultPerfromRequest.getTrustFabricToken();
			resp = NetworkUtil.perform(url, null, NetworkUtil.OpType.GET, null, null, null, null,
					tfToken, null, NetworkUtil.CHECK_TIMEOUT, true);
		}
		if (StringUtils.isBlank(resp)) {
			ObjectNode respJson = new ObjectNode(JsonNodeFactory.instance);
			respJson.put("jobId", jobId);
			respJson.put("runsOnHost", host);
			respJson.put("jobStatus", jobStatus.name());
			respJson.put("stageTimeoutMonitoringEnabled", Boolean.toString(stageTimeoutMonitoringEnabled));
			respJson.put("message",
					"No running thread info found. The job maybe not scheduled right now for stage interval, or in final status.");
			resp = respJson.toString();
		} else {
			ObjectNode respJson = JacksonUtil.readValue(resp, ObjectNode.class);
			if (respJson != null) {
				if (!respJson.has("jobId")) {
					respJson.put("jobId", jobId);
				}
				if (!respJson.has("runsOnHost")) {
					respJson.put("runsOnHost", host);
				}
				if (!respJson.has("jobStatus")) {
					respJson.put("jobStatus", jobStatus.name());
				}
				if (!respJson.has("stageTimeoutMonitoringEnabled")) {
					respJson.put("stageTimeoutMonitoringEnabled", Boolean.toString(stageTimeoutMonitoringEnabled));
				}
				resp = respJson.toString();
			}
		}
		return Response.status(javax.ws.rs.core.Response.Status.OK).entity(resp).build();
	}

	@GET
	@Path("jobs/thread/local/{jobId}")
	@Produces("application/json")
	public Response localJobExecutionThread(@PathParam("jobId") String jobId, @QueryParam("page") String page,
			@QueryParam("output") String output, @QueryParam("callback") String callback, @Context HttpHeaders headers,
			@Context HttpServletRequest request, @Context UriInfo uriInfo) throws SQLException {
		// ObjectNode jobTrigger = new ObjectNode(JsonNodeFactory.instance);
		Map<String, Object> res = SchedulerManager.getInstance().getLocalSchedulerMonitoring()
				.getLocalJobExecutionThreadMonitoringByJobId(jobId);
		return Response.status(javax.ws.rs.core.Response.Status.OK).entity(JacksonUtil.toJSon(res)).build();
	}

	@GET
	@Path("jobs/metrics/triggers")
	@Produces("application/json")
	public Response jobSchedulerTriggers(@PathParam("triggerState") String triggerState,
			@QueryParam("triggerName") String triggerName, @QueryParam("page") String page,
			@QueryParam("output") String output, @QueryParam("callback") String callback, @Context HttpHeaders headers,
			@Context HttpServletRequest request, @Context UriInfo uriInfo) throws Exception {
		EntityResponse r = new EntityResponse("JobClusterMetrics", "Triggers", uriInfo, headers, request);

		try {
			List<Entity> jobTriggers = LocalSchedulerMonitoring.getSchedulerJobTriggers(triggerState,
					LocalSchedulerMonitoring.getClusterInstance(null));

			EntityResult result = new EntityResult();
			List<Entity> entities = new ArrayList<>();
			entities.addAll(jobTriggers);
			result.setResult(entities);
			r.setResult(result);
			r.getStatus().setStatusCode(PaasStatus.OK);
		} catch (Exception e) {
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.setStatusMessage(PaasStatus.ERROR, e.getMessage());
		}

		r.setLabel("JobTriggers");
		return r.finish("json", callback, null);
	}

	@GET
	@Path("jobs/metrics/triggers/{host}")
	@Produces("application/json")
	public Response jobSchedulerTriggersByHost(@PathParam("host") String host,
			@QueryParam("triggerName") String triggerName, @QueryParam("triggerState") String triggerState,
			@QueryParam("prevFireTime") Long prevFireTime, @QueryParam("page") String page,
			@QueryParam("output") String output, @QueryParam("callback") String callback, @Context HttpHeaders headers,
			@Context HttpServletRequest request, @Context UriInfo uriInfo) throws Exception {
		if (!PaasContext.isDev() && StringUtils.equalsIgnoreCase(MongoDaoManager.instance().getHostName(), host)) {
			return localJobSchedulerTriggers(triggerName, triggerState, prevFireTime, page, output, callback, headers,
					request, uriInfo);
		}

		String url = "http://" + host + ":8080/reparo/v2/cluster/jobs/metrics/triggers/local";
		if (StringUtils.isNotBlank(triggerName)) {
			url += "?triggerName=" + triggerName;
		} else if (StringUtils.isNotBlank(triggerState)) {
			url += "?triggerState=" + triggerState;
		}

		if (prevFireTime != null) {
			if (StringUtils.contains(url, "?")) {
				url += "&prevFireTime=" + prevFireTime;
			} else {
				url += "?prevFireTime=" + prevFireTime;
			}
		}
		return LocalSchedulerMonitoring.retrieveRemoteEntity(host, url, "Triggers", callback, headers, request,
				uriInfo);
	}

	@GET
	@Path("jobs/metrics/triggers/local")
	@Produces("application/json")
	public Response localJobSchedulerTriggers(@QueryParam("triggerName") String triggerName,
			@QueryParam("triggerState") String triggerState, @QueryParam("prevFireTime") Long prevFireTime,
			@QueryParam("page") String page, @QueryParam("output") String output,
			@QueryParam("callback") String callback, @Context HttpHeaders headers, @Context HttpServletRequest request,
			@Context UriInfo uriInfo) throws SQLException {
		return localJobSchedulerAbstractTriggers("Triggers", SchedulerManager.getInstance()
				.getLocalSchedulerMonitoring().getTriggers(triggerName, triggerState, prevFireTime), page, output,
				callback, headers, request, uriInfo);
	}

	@GET
	@Path("jobs/metrics/simpletriggers")
	@Produces("application/json")
	public Response jobSchedulerSimpleTriggers(@QueryParam("triggerName") String triggerName,
			@QueryParam("page") String page, @QueryParam("output") String output,
			@QueryParam("callback") String callback, @Context HttpHeaders headers, @Context HttpServletRequest request,
			@Context UriInfo uriInfo) throws Exception {
		EntityResponse r = new EntityResponse("JobClusterMetrics", "SimpleTriggers", uriInfo, headers, request);

		try {
			List<Entity> jobTriggers = LocalSchedulerMonitoring
					.getSchedulerJobSimpleTriggers(LocalSchedulerMonitoring.getClusterInstance(null));

			EntityResult result = new EntityResult();
			List<Entity> entities = new ArrayList<>();
			entities.addAll(jobTriggers);
			result.setResult(entities);
			r.setResult(result);
			r.getStatus().setStatusCode(PaasStatus.OK);
		} catch (Exception e) {
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.setStatusMessage(PaasStatus.ERROR, e.getMessage());
		}

		r.setLabel("JobSimpleTriggers");
		return r.finish("json", callback, null);
	}

	@GET
	@Path("jobs/metrics/simpletriggers/{host}")
	@Produces("application/json")
	public Response jobSchedulerSimpleTriggersByHost(@PathParam("host") String host,
			@QueryParam("triggerName") String triggerName, @QueryParam("page") String page,
			@QueryParam("output") String output, @QueryParam("callback") String callback, @Context HttpHeaders headers,
			@Context HttpServletRequest request, @Context UriInfo uriInfo) throws Exception {

		if (!PaasContext.isDev() && StringUtils.equalsIgnoreCase(MongoDaoManager.instance().getHostName(), host)) {
			return localJobSchedulerSimpleTriggers(triggerName, page, output, callback, headers, request, uriInfo);
		}
		String url = "http://" + host + ":8080/reparo/v2/cluster/jobs/metrics/simpletriggers/local";
		if (StringUtils.isNotBlank(triggerName)) {
			url += "?triggerName=" + triggerName;
		}
		return LocalSchedulerMonitoring.retrieveRemoteEntity(host, url, "SimpleTriggers", callback, headers, request,
				uriInfo);
	}

	@GET
	@Path("jobs/metrics/simpletriggers/local")
	@Produces("application/json")
	public Response localJobSchedulerSimpleTriggers(@QueryParam("triggerName") String triggerName,
			@QueryParam("page") String page, @QueryParam("output") String output,
			@QueryParam("callback") String callback, @Context HttpHeaders headers, @Context HttpServletRequest request,
			@Context UriInfo uriInfo) throws SQLException {
		return localJobSchedulerAbstractTriggers("SimpleTriggers",
				SchedulerManager.getInstance().getLocalSchedulerMonitoring().getSimpleTriggers(triggerName), page,
				output, callback, headers, request, uriInfo);
	}

	@GET
	@Path("jobs/metrics/firedtriggers")
	@Produces("application/json")
	public Response jobSchedulerFiredTriggers(@QueryParam("triggerName") String triggerName,
			@QueryParam("triggerState") String triggerState, @QueryParam("page") String page,
			@QueryParam("output") String output, @QueryParam("callback") String callback, @Context HttpHeaders headers,
			@Context HttpServletRequest request, @Context UriInfo uriInfo) throws Exception {
		EntityResponse r = new EntityResponse("JobClusterMetrics", "SimpleTriggers", uriInfo, headers, request);

		try {
			List<Entity> jobTriggers = LocalSchedulerMonitoring.getSchedulerJobFiredTriggers(triggerState,
					LocalSchedulerMonitoring.getClusterInstance(null));

			EntityResult result = new EntityResult();
			List<Entity> entities = new ArrayList<>();
			entities.addAll(jobTriggers);
			result.setResult(entities);
			r.setResult(result);
			r.getStatus().setStatusCode(PaasStatus.OK);
		} catch (Exception e) {
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.setStatusMessage(PaasStatus.ERROR, e.getMessage());
		}

		r.setLabel("JobFiredTriggers");
		return r.finish("json", callback, null);
	}

	@GET
	@Path("jobs/metrics/firedtriggers/{host}")
	@Produces("application/json")
	public Response jobSchedulerFiredTriggersByHost(@PathParam("host") String host,
			@QueryParam("triggerName") String triggerName, @QueryParam("page") String page,
			@QueryParam("output") String output, @QueryParam("callback") String callback, @Context HttpHeaders headers,
			@Context HttpServletRequest request, @Context UriInfo uriInfo) throws Exception {

		if (!PaasContext.isDev() && StringUtils.equalsIgnoreCase(MongoDaoManager.instance().getHostName(), host)) {
			return localJobSchedulerFiredTriggers(triggerName, page, output, callback, headers, request, uriInfo);
		}
		String url = "http://" + host + ":8080/reparo/v2/cluster/jobs/metrics/firedtriggers/local";
		if (StringUtils.isNotBlank(triggerName)) {
			url += "?triggerName=" + triggerName;
		}
		return LocalSchedulerMonitoring.retrieveRemoteEntity(host, url, "FiredTriggers", callback, headers, request,
				uriInfo);
	}

	@GET
	@Path("jobs/metrics/firedtriggers/local")
	@Produces("application/json")
	public Response localJobSchedulerFiredTriggers(@QueryParam("triggerName") String triggerName,
			@QueryParam("page") String page, @QueryParam("output") String output,
			@QueryParam("callback") String callback, @Context HttpHeaders headers, @Context HttpServletRequest request,
			@Context UriInfo uriInfo) throws SQLException {
		return localJobSchedulerAbstractTriggers("FiredTriggers",
				SchedulerManager.getInstance().getLocalSchedulerMonitoring().getFiredTriggers(triggerName), page,
				output, callback, headers, request, uriInfo);
	}

	public Response localJobSchedulerAbstractTriggers(String entityType,
			List<? extends ReparoQrtzAbstractTrigger> triggers, String page, String output, String callback,
			HttpHeaders headers, HttpServletRequest request, UriInfo uriInfo) {
		return localJobSchedulerAbstractTriggers(entityType, null, triggers, page, output, callback, headers, request,
				uriInfo);
	}

	public Response localJobSchedulerAbstractTriggers(String entityType, List<Entity> basicEntites,
			List<? extends ReparoQrtzAbstractTrigger> triggers, String page, String output, String callback,
			HttpHeaders headers, HttpServletRequest request, UriInfo uriInfo) {
		EntityResponse r = new EntityResponse(entityType, MongoDaoManager.instance().getHostName(), uriInfo, headers,
				request);
		try {
			EntityResult result = new EntityResult();
			List<Entity> entities = new ArrayList<>();
			if (basicEntites != null && !basicEntites.isEmpty()) {
				entities.addAll(basicEntites);
			}
			entities.addAll(triggers2Entities(triggers));
			result.setResult(entities);
			r.setResult(result);
			r.getStatus().setStatusCode(PaasStatus.OK);
		} catch (Exception e) {
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.setStatusMessage(PaasStatus.ERROR, e.getMessage());
		}

		r.setLabel("Local" + entityType);
		return r.finish("json", callback, null);
	}

	private List<Entity> triggers2Entities(List<? extends ReparoQrtzAbstractTrigger> triggers) {
		List<Entity> entities = new ArrayList<>();
		if (triggers == null || triggers.isEmpty()) {
			return entities;
		}

		if (triggers != null && !triggers.isEmpty()) {
			for (ReparoQrtzAbstractTrigger trigger : triggers) {
				Entity entity = new Entity("Jobs", trigger.getClass().getSimpleName(), trigger.getTRIGGER_NAME());
				entity.set(trigger.getTRIGGER_NAME(), JacksonUtil.toJSon(trigger));
				entities.add(entity);
			}
		}
		return entities;
	}

	@GET
	@Path("jobs/metrics/jobdetails/{host}")
	@Produces("application/json")
	public Response jobSchedulerJobDetails(@PathParam("host") String host, @QueryParam("jobName") String jobName,
			@QueryParam("page") String page, @QueryParam("output") String output,
			@QueryParam("callback") String callback, @Context HttpHeaders headers, @Context HttpServletRequest request,
			@Context UriInfo uriInfo) throws Exception {
		EntityResponse r = new EntityResponse("Cluster", MongoDaoManager.instance().getHostName(), uriInfo, headers,
				request);

		if (!PaasContext.isDev() && StringUtils.equalsIgnoreCase(MongoDaoManager.instance().getHostName(), host)) {
			return localJobSchedulerJobDetails(jobName, AuthManager.getInstance().isSU(r.getUser()), page, output,
					callback, headers, request, uriInfo);
		}
		String url = "http://" + host + ":8080/reparo/v2/cluster/jobs/metrics/jobdetails/local";
		if (StringUtils.isNotBlank(jobName)) {
			url += "?jobName=" + jobName;

			if (AuthManager.getInstance().isSU(r.getUser())) {
				url += "&detailAllowed=true";
			}
		}
		return LocalSchedulerMonitoring.retrieveRemoteEntity(host, url, "JobDetails", callback, headers, request,
				uriInfo);
	}

	@GET
	@Path("jobs/metrics/jobdetails/local")
	@Produces("application/json")
	public Response localJobSchedulerJobDetails(@QueryParam("jobName") String jobName,
			@DefaultValue("false") @QueryParam("detailAllowed") Boolean detailAllowed, @QueryParam("page") String page,
			@QueryParam("output") String output, @QueryParam("callback") String callback, @Context HttpHeaders headers,
			@Context HttpServletRequest request, @Context UriInfo uriInfo) {
		EntityResponse r = new EntityResponse("Cluster", MongoDaoManager.instance().getHostName(), uriInfo, headers,
				request);

		try {
			List<ReparoQrtzJobDetail> jobDetails = SchedulerManager.getInstance().getLocalSchedulerMonitoring()
					.getReparoQrtzJobDetails(jobName, AuthManager.getInstance().isSU(r.getUser())
							|| (StringUtils.equalsIgnoreCase("_REPARO_ADMIN", r.getUser()) && detailAllowed));

			List<Entity> entities = new ArrayList<>();
			if (jobDetails != null && !jobDetails.isEmpty()) {
				for (ReparoQrtzJobDetail jobDetail : jobDetails) {
					Entity entity = new Entity("JobDetail", ReparoQrtzJobDetail.class.getSimpleName(),
							jobDetail.getJOB_NAME());
					if (AuthManager.getInstance().isSU(r.getUser()) && jobDetail.getJOB_DATA() != null) {
						byte[] jobData = jobDetail.getJOB_DATA();
						Object obj = null;
						ByteArrayInputStream byteArrayInputStream = null;
						try {
							byteArrayInputStream = new ByteArrayInputStream(jobData);
							if (byteArrayInputStream != null && byteArrayInputStream.available() != 0) {
								ObjectInputStream in = new ObjectInputStream(byteArrayInputStream);
								try {
									obj = in.readObject();
								} finally {
									in.close();
								}
							}
						} finally {
							if (byteArrayInputStream != null) {
								byteArrayInputStream.close();
							}
						}
						if (obj != null) {
							entity.set("details", JacksonUtil.toJSon(obj));
						}
						jobDetail.setJOB_DATA(null);
					}
					entity.set(jobDetail.getJOB_NAME(), JacksonUtil.toJSon(jobDetail));
					entities.add(entity);
				}
			}

			EntityResult result = new EntityResult();
			result.setResult(entities);
			r.setResult(result);
			r.getStatus().setStatusCode(PaasStatus.OK);
		} catch (Exception e) {
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.setStatusMessage(PaasStatus.ERROR, e.getMessage());
		}

		r.setLabel("LocalJobDetails");
		// localJobSchedulerAbstractEntity(entityType, triggers, page, output,
		// callback, headers, request, uriInfo);
		return r.finish("json", callback, null);
	}

	@GET
	@Path("jobs/metrics/jobthreadmapping/{host}")
	@Produces("application/json")
	public Response jobSchedulerJobThreadMappingInfo(@PathParam("host") String host,
			@QueryParam("jobName") String jobName, @QueryParam("page") String page, @QueryParam("output") String output,
			@QueryParam("callback") String callback, @Context HttpHeaders headers, @Context HttpServletRequest request,
			@Context UriInfo uriInfo) throws Exception {
		if (!PaasContext.isDev() && StringUtils.equalsIgnoreCase(MongoDaoManager.instance().getHostName(), host)) {
			return localJobSchedulerJobThreadMappingInfo(jobName, page, output, callback, headers, request, uriInfo);
		}
		String url = "http://" + host + ":8080/reparo/v2/cluster/jobs/metrics/jobthreadmapping/local";
		if (StringUtils.isNotBlank(jobName)) {
			url += "?jobName=" + jobName;
		}
		return LocalSchedulerMonitoring.retrieveRemoteEntity(host, url, "JobThreadMappingInfo", callback, headers,
				request, uriInfo);
	}

	@GET
	@Path("jobs/metrics/jobthreadmapping/local")
	@Produces("application/json")
	public Response localJobSchedulerJobThreadMappingInfo(@QueryParam("jobName") String jobName,
			@QueryParam("page") String page, @QueryParam("output") String output,
			@QueryParam("callback") String callback, @Context HttpHeaders headers, @Context HttpServletRequest request,
			@Context UriInfo uriInfo) {
		EntityResponse r = new EntityResponse("Cluster", MongoDaoManager.instance().getHostName(), uriInfo, headers,
				request);

		try {
			List<Entity> entities = new ArrayList<>();

			Map<String, Long> jobRunningThreadMap = SchedulerManager.getInstance().getJobRunningThreadInfo();
			for (String jobId : jobRunningThreadMap.keySet()) {
				Long threadId = jobRunningThreadMap.get(jobId);
				if (threadId != null) {
					Entity entity = new Entity("jobs", "JobThreadMappingInfo", jobId);
					entity.set(jobId, threadId.toString());
					entities.add(entity);
				}
			}

			EntityResult result = new EntityResult();
			result.setResult(entities);
			r.setResult(result);
			r.getStatus().setStatusCode(PaasStatus.OK);
		} catch (Exception e) {
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.setStatusMessage(PaasStatus.ERROR, e.getMessage());
		}

		r.setLabel("JobThreadMappingInfo");
		return r.finish("json", callback, null);
	}

	@GET
	@Path("jobs/metrics/locks/local")
	@Produces("application/json")
	public Response localJobSchedulerLocks(@QueryParam("page") String page, @QueryParam("output") String output,
			@QueryParam("callback") String callback, @Context HttpHeaders headers, @Context HttpServletRequest request,
			@Context UriInfo uriInfo) {
		EntityResponse r = new EntityResponse("Cluster", "Instance", uriInfo, headers, request);
		try {
			List<ReparoQrtzLock> locks = SchedulerManager.getInstance().getLocalSchedulerMonitoring().getLocks();
			List<Entity> entities = new ArrayList<>();
			if (locks != null && !locks.isEmpty()) {
				for (ReparoQrtzLock lock : locks) {
					Entity entity = new Entity("Jobs", ReparoQrtzLock.class.getSimpleName(), lock.getLOCK_NAME());
					entity.set(lock.getLOCK_NAME(), JacksonUtil.toJSon(lock));
					entities.add(entity);
				}
			}

			EntityResult result = new EntityResult();
			result.setResult(entities);
			r.setResult(result);
			r.getStatus().setStatusCode(PaasStatus.OK);
		} catch (Exception e) {
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.setStatusMessage(PaasStatus.ERROR, e.getMessage());
		}

		r.setLabel("LocalLocks");
		return r.finish("json", callback, null);
	}

	@GET
	@Path("jobs/metrics/states/local")
	@Produces("application/json")
	public Response localJobSchedulerStates(@QueryParam("page") String page, @QueryParam("output") String output,
			@QueryParam("callback") String callback, @Context HttpHeaders headers, @Context HttpServletRequest request,
			@Context UriInfo uriInfo) {
		EntityResponse r = new EntityResponse("Cluster", "Instance", uriInfo, headers, request);
		try {
			List<ReparoQrtzSchedulerState> states = SchedulerManager.getInstance().getLocalSchedulerMonitoring()
					.getSchedulerStates();
			List<Entity> entities = new ArrayList<>();
			if (states != null && !states.isEmpty()) {
				for (ReparoQrtzSchedulerState state : states) {
					Entity entity = new Entity("Jobs", ReparoQrtzSchedulerState.class.getSimpleName(),
							state.getINSTANCE_NAME());
					entity.set(state.getINSTANCE_NAME(), JacksonUtil.toJSon(state));
					entities.add(entity);
				}
			}

			EntityResult result = new EntityResult();
			result.setResult(entities);
			r.setResult(result);
			r.getStatus().setStatusCode(PaasStatus.OK);
		} catch (Exception e) {
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.setStatusMessage(PaasStatus.ERROR, e.getMessage());
		}
		r.setLabel("LocalLocks");
		return r.finish("json", callback, null);
	}

	@GET
	@Path("jobs/pendinghosts")
	@Produces("application/json")
	public Response findHostsHaveRunningJobPending(@QueryParam("page") String page, @QueryParam("output") String output,
			@QueryParam("callback") String callback, @Context HttpHeaders headers, @Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		final EntityResponse r = new EntityResponse("PendingHosts", "Jobs", uriInfo, headers, request);

		long notUpdated = PaasContext.getLongProperty("sched.v2.failover.NoUpdateThreshold", 10 * 60 * 1000L);

		List<MongoReparoJobDAO.LostedServer> hosts = MongoReparoJobDAO.getInstance()
				.findHostsHaveRunningJobPending(new Date(System.currentTimeMillis() - notUpdated));

		List<Entity> entities = new ArrayList<>();
		Entity entity = new Entity("PendingHosts", "PendingHosts", "PendingHosts");
		entity.set("pendingHosts", JacksonUtil.toJSon(hosts));
		entity.set("activeHosts", JacksonUtil.toJSon(PeersManager.getInstance().getActivePeers()));
		entity.set("depoloyedHosts", JacksonUtil.toJSon(PeersManager.getInstance().getDeployedPeers()));
		entities.add(entity);

		EntityResult result = new EntityResult();
		result.setResult(entities);
		r.setResult(result);
		r.getStatus().setStatusCode(PaasStatus.OK);

		return r.finish("json", callback, null);
	}

	@POST
	@Path("jobs/pressuretest")
	@Produces("application/json")
	public Response jobPressureTest(@QueryParam("count") Integer count,
			@QueryParam("clusterName") final String clusterName,
			@QueryParam("targetInstance") final String targetInstance, @QueryParam("page") String page,
			@QueryParam("output") String output, @QueryParam("callback") String callback, @Context HttpHeaders headers,
			@Context HttpServletRequest request, @Context UriInfo uriInfo) throws UnsupportedEncodingException {
		if (count == null || count <= 0 || count > 10000) {
			count = 10;
		}

		final EntityResponse r = new EntityResponse("PressureTest", count.toString(), uriInfo, headers, request);

		final JSONObject requestEntity = new JSONObject();
		final StringEntity stEntity = new StringEntity(requestEntity.toString(), "UTF-8");
		stEntity.setContentType("application/json");

		final String reparoUrl = PaasContext.getProperty("reparo.uri") + "/reparo/v2/cluster/jobs/pressuretest/local";

		final List<String> srcActivePeers = PeersManager.getInstance().getActivePeers();
		final List<String> activePeers = new ArrayList<>();

		if (StringUtils.isNotBlank(clusterName)) {
			List<ReparoInstance> reparoInstances = MongoReparoInstanceDao.getInstance()
					.getClusterInstances(clusterName);
			if (reparoInstances != null && !reparoInstances.isEmpty()) {
				for (ReparoInstance reparoInstance : reparoInstances) {
					if (!reparoInstance.isEnabled()) {
						continue;
					}

					if (StringUtils.equalsIgnoreCase(reparoInstance.getClusterName(),
							reparoInstance.getCurrentActiveClusterName())
							&& srcActivePeers.contains(reparoInstance.getInstanceId())) {
						activePeers.add(reparoInstance.getInstanceId());
					}
				}
			}
		} else if (StringUtils.isNotBlank(targetInstance)) {
			if (srcActivePeers.contains(targetInstance)) {
				activePeers.add(targetInstance);
			}
		}

		if (activePeers.isEmpty()) {
			activePeers.addAll(srcActivePeers);
		}

		return jobPressureTest(count, page, output, callback, headers, request, uriInfo, r, new Callable<String>() {
			@Override
			public String call() throws Exception {
				String url = reparoUrl;
				if (activePeers != null && !activePeers.isEmpty() && !PaasContext.isDev()) {
					List<String> peers = new ArrayList<>();
					peers.addAll(activePeers);
					Collections.shuffle(peers);
					url = "http://" + peers.get(0) + ":8080/reparo/v2/cluster/jobs/pressuretest/local";
				}
				String tfToken = "Bearer " + DefaultPerfromRequest.getTrustFabricToken();
				String resp = NetworkUtil.perform(url, stEntity, NetworkUtil.OpType.POST, null, null, null, null,
						tfToken, null, NetworkUtil.POST_TIMEOUT, true);
				return resp;
			}
		});
	}

	@POST
	@Path("jobs/pressuretest/local")
	@Consumes(MediaType.APPLICATION_JSON)
	@Produces(MediaType.APPLICATION_JSON)
	public Response localJobPressureTest(@QueryParam("count") Integer count, String jobInputs,
			@QueryParam("page") String page, @QueryParam("output") String output,
			@QueryParam("callback") String callback, @Context HttpHeaders headers, @Context HttpServletRequest request,
			@Context UriInfo uriInfo) {
		if (count == null || count <= 0 || count > 10000) {
			count = 1;
		}

		final String inputs = StringUtils.isBlank(jobInputs) ? "{}" : jobInputs;
		final EntityResponse r = new EntityResponse("PressureTest", count.toString(), uriInfo, headers, request);
		return jobPressureTest(count, page, output, callback, headers, request, uriInfo, r, new Callable<String>() {
			@Override
			public String call() throws Exception {
				String jobId = JobsManager.getInstance().scheduleReparoJob("PressureTestJob", inputs, null,
						r.getUser());
				return jobId;
			}
		});
	}

	@DELETE
	@Path("jobs/pressuretest")
	@Produces("application/json")
	public Response jobPressureClean(@QueryParam("page") String page, @QueryParam("output") String output,
			@QueryParam("callback") String callback, @Context HttpHeaders headers, @Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		final EntityResponse r = new EntityResponse("PressureTest", "Clean", uriInfo, headers, request);
		Integer res = SchedulerManager.getInstance().deleteJobByJobName("PressureTestJob");

		List<Entity> entities = new ArrayList<>();

		Entity entity = new Entity("PressureTestClean", "PressureTest", "PressureTest");
		entity.set("count", JacksonUtil.toJSon(res));
		entities.add(entity);

		EntityResult result = new EntityResult();
		result.setResult(entities);
		r.setResult(result);
		r.getStatus().setStatusCode(PaasStatus.OK);

		return r.finish("json", callback, null);
	}

	private Response jobPressureTest(Integer count, String page, String output, String callback, HttpHeaders headers,
			HttpServletRequest request, UriInfo uriInfo, final EntityResponse r, Callable<String> callable) {
		if (count <= 0 || count > 10000) {
			count = 1;
		}

		try {
			int threadCount = 50;
			if (count > 1000 && count <= 2000) {
				threadCount = 100;
			} else if (count > 2000 && count <= 4000) {
				threadCount = 200;
			} else if (count > 4000/* && count <= 5000 */) {
				threadCount = 250;
			}
			ExecutorService executor = PaasContext.newFixedThreadPool(threadCount, 30 * 1000); // TimeUnit.MILLISECONDS

			Entity entity = new Entity("JobSystem", "PressureTest", count.toString());
			List<String> resps = new ArrayList<>();

			List<Future<String>> futures = new ArrayList<>();
			for (int i = 0; i < count; i++) {
				futures.add(executor.submit(callable));
			}

			for (Future<String> future : futures) {
				String resp = null;
				try {
					resp = future.get(3600, TimeUnit.SECONDS);
					if (StringUtils.isNotBlank(resp)) {
						if (count > 100 && resp.length() > 100) {
							resp = StringUtils.substring(resp, 0, 100) + "...";
						}
						resps.add(resp);
					}
				} catch (Exception e) {
					LOG.ERROR(this, e.getMessage());
				}
			}

			try {
				executor.shutdown();
				// Wait until all threads are finish
				executor.awaitTermination(3600, TimeUnit.SECONDS);
			} catch (Exception ex) {
				executor.shutdownNow();
			}

			entity.set("resps", JacksonUtil.toJSon(resps));
			entity.set("respsCount", Integer.toString(resps.size()));
			EntityResult result = new EntityResult();
			List<Entity> entities = new ArrayList<>();
			entities.add(entity);
			result.setResult(entities);
			r.setResult(result);
			r.getStatus().setStatusCode(PaasStatus.OK);
		} catch (Exception e) {
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.setStatusMessage(PaasStatus.ERROR, e.getMessage());
		}
		return r.finish("json", callback, null);
	}

	@POST
	@Path("jobs/backup")
	@Consumes(MediaType.APPLICATION_JSON)
	@Produces("application/json")
	public Response backupJobs(String jobIdArr, @QueryParam("page") String page, @QueryParam("output") String output,
			@QueryParam("callback") String callback, @Context HttpHeaders headers, @Context HttpServletRequest request,
			@Context UriInfo uriInfo) {
		final EntityResponse r = new EntityResponse("Backup", "Jobs", uriInfo, headers, request);
		try {
			List<String> jobIds = JacksonUtil.toList(jobIdArr, String.class);

			Integer count = 0;
			List<String> succJobIds = new ArrayList<>();
			List<String> failedJobIds = new ArrayList<>();
			for (String jobId : jobIds) {
				Integer res = SchedulerManager.getInstance().getLocalSchedulerMonitoring().backupJob(jobId);
				if (res <= 0) {
					failedJobIds.add(jobId);
				} else {
					succJobIds.add(jobId);
					count++;
				}
			}

			Entity entity = new Entity("JobSystem", "Backup", "Backup");
			entity.set("result", count.toString());
			entity.set("failedJobIds", JacksonUtil.toJSon(failedJobIds));
			entity.set("succJobIds", JacksonUtil.toJSon(succJobIds));

			EntityResult result = new EntityResult();
			List<Entity> entities = new ArrayList<>();
			entities.add(entity);
			result.setResult(entities);
			r.setResult(result);
			r.getStatus().setStatusCode(PaasStatus.OK);
		} catch (Exception e) {
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.setStatusMessage(PaasStatus.ERROR, e.getMessage());
		}
		return r.finish("json", callback, null);
	}

	@GET
	@Path("jobs/pendingprune")
	@Produces("application/json")
	public Response pendingPruneJobs(@DefaultValue("50") @QueryParam("daysToKeep") Integer daysToKeep,
			@QueryParam("page") String page, @QueryParam("output") String output,
			@QueryParam("callback") String callback, @Context HttpHeaders headers, @Context HttpServletRequest request,
			@Context UriInfo uriInfo) {
		final EntityResponse r = new EntityResponse("PendingPruneJobs", "Jobs", uriInfo, headers, request);
		try {
			Entity entity = new Entity("Jobs", "Jobs", "Jobs");
			entity.set("jobs", JacksonUtil.toJSon(JobsManager.getInstance().jobsToPrune(daysToKeep)));
			EntityResult result = new EntityResult();
			List<Entity> entities = new ArrayList<>();
			entities.add(entity);
			result.setResult(entities);
			r.setResult(result);
			r.getStatus().setStatusCode(PaasStatus.OK);
		} catch (Exception e) {
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.setStatusMessage(PaasStatus.ERROR, e.getMessage());
		}
		return r.finish("json", callback, null);
	}

	@GET
	@Path("jobs/status")
	@Produces("application/json")
	public Response status(@QueryParam("page") String page, @QueryParam("output") String output,
			@QueryParam("callback") String callback, @Context HttpHeaders headers, @Context HttpServletRequest request,
			@Context UriInfo uriInfo) {
		final EntityResponse r = new EntityResponse("Cluster", "Jobs", uriInfo, headers, request);
		try {
			Entity entity = new Entity("JobSystem", "Status", "Status");
			entity.set("status", Boolean.toString(JobsManager.getInstance().isHealthy(r)));
			EntityResult result = new EntityResult();
			List<Entity> entities = new ArrayList<>();
			entities.add(entity);
			result.setResult(entities);
			r.setResult(result);
			r.getStatus().setStatusCode(PaasStatus.OK);
		} catch (Exception e) {
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.setStatusMessage(PaasStatus.ERROR, e.getMessage());
		}
		return r.finish("json", callback, null);
	}

	@GET
	@Path("jobs/database")
	@Produces("application/json")
	public Response databaseStatus(@QueryParam("page") String page, @QueryParam("output") String output,
			@QueryParam("callback") String callback, @Context HttpHeaders headers, @Context HttpServletRequest request,
			@Context UriInfo uriInfo) {
		final EntityResponse r = new EntityResponse("Cluster", "Jobs", uriInfo, headers, request);
		try {
			Entity entity = new Entity("JobSystem", "Database", "Status");
			if (SchedulerManager.getSchedulerType() == SchedulerType.LOCAL_SCHEDULER) {
				entity.set("status", MongoDaoManager.instance().getClusterDescription());
			} else {
				entity.set("status", "Not in LOCAL_SCHEDULER mode");
			}
			EntityResult result = new EntityResult();
			List<Entity> entities = new ArrayList<>();
			entities.add(entity);
			result.setResult(entities);
			r.setResult(result);
			r.getStatus().setStatusCode(PaasStatus.OK);
		} catch (Exception e) {
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.setStatusMessage(PaasStatus.ERROR, e.getMessage());
		}
		return r.finish("json", callback, null);
	}

	@PUT
	@Path("jobs/status/{jobId}")
	@Produces("application/json")
	public Response syncJobStatus(@PathParam("jobId") final String jobId, @QueryParam("output") String output,
			@QueryParam("callback") String callback, @Context HttpHeaders headers, @Context HttpServletRequest request,
			@Context HttpServletResponse response, @Context UriInfo uriInfo) {
		EntityResponse r = new EntityResponse("syncJobStatus", "syncJobStatus", uriInfo, headers, request);
		try {
			if (!AuthManager.getInstance().isSU(r.getUser())) {
				throw new Exception("Operation declined, not super user: " + r.getUser());
			}
			ReparoJobDo reparoJobDetail = MongoReparoJobDAO.getInstance().findByJobId(jobId.toString());
			BaseJobDo BaseJobDo = MongoBaseJobDAO.getInstance().findJobAndModify(jobId, "jobStatus",
					reparoJobDetail.getJobStatus());

			List<Entity> entities = new ArrayList<>();
			Entity entity = new Entity("Jobs", "Status", jobId);
			entity.set("sync", Boolean.toString(BaseJobDo != null));
			entity.set("jobStatus", reparoJobDetail.getJobStatus());
			entities.add(entity);

			EntityResult result = new EntityResult();
			result.setResult(entities);
			r.setResult(result);
			r.getStatus().setStatusCode(PaasStatus.OK);
		} catch (Exception e) {
			LOG.ERROR(this, e, "Job failure: " + uriInfo.getPath());
			return r.finish(output, callback, "/dashboard/jobs.jsp", e);
		}
		return r.finish(output, callback, "/dashboard/jobs.jsp");
	}

	@DELETE
	@Path("jobs/{jobId}")
	@Produces("application/json")
	public Response deleteWorkflowJobById(@PathParam("jobId") final String jobId, @QueryParam("output") String output,
			@QueryParam("callback") String callback, @Context HttpHeaders headers, @Context HttpServletRequest request,
			@Context HttpServletResponse response, @Context UriInfo uriInfo) {
		EntityResponse r = new EntityResponse("deleteWorkflowJobById", "deleteWorkflowJobById", uriInfo, headers,
				request);
		try {
			if (!AuthManager.getInstance().isSU(r.getUser())) {
				throw new Exception("Operation declined, not super user: " + r.getUser());
			}

			List<String> jobIds = new ArrayList<>();
			if (StringUtils.containsIgnoreCase(jobId, WorkFlowJob.class.getSimpleName())) {
				jobIds.add(jobId);
			}
			Integer res = SchedulerManager.getInstance().deleteJobPermanently(jobIds);

			List<Entity> entities = new ArrayList<>();
			Entity entity = new Entity("Jobs", "Status", jobId);
			entity.set("deleted", Integer.toString(res));
			entity.set("jobs", JacksonUtil.toJSon(jobIds));
			entities.add(entity);

			EntityResult result = new EntityResult();
			result.setResult(entities);
			r.setResult(result);
			r.getStatus().setStatusCode(PaasStatus.OK);
		} catch (Exception e) {
			LOG.ERROR(this, e, "Job failure: " + uriInfo.getPath());
			return r.finish("json", callback, "/dashboard/jobs.jsp", e);
		}
		return r.finish("json", callback, "/dashboard/jobs.jsp");
	}

	@GET
	@Path("error/ratelimit")
	@Produces("application/json")
	public Response ratelimitError(@QueryParam("page") String page, @QueryParam("output") String output,
			@QueryParam("callback") String callback, @Context HttpHeaders headers, @Context HttpServletRequest request,
			@Context UriInfo uriInfo) {
		EntityResponse r = new EntityResponse("Cluster", "Rate Limiter", uriInfo, headers, request);
		r.setStatusMessage(PaasStatus.ERROR, "Your request is blocked by Rate Limiter, please retry later.");
		r.setLabel("Rate Limiter");
		return r.finish("json", callback, null);
	}
}
