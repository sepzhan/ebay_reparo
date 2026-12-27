package com.ebay.cloud.reparo.api;

import java.text.SimpleDateFormat;
import io.swagger.annotations.Api;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.servlet.http.HttpServletRequest;
import javax.ws.rs.GET;
import javax.ws.rs.POST;
import javax.ws.rs.Path;
import javax.ws.rs.Produces;
import javax.ws.rs.QueryParam;
import javax.ws.rs.core.Context;
import javax.ws.rs.core.HttpHeaders;
import javax.ws.rs.core.Response;
import javax.ws.rs.core.UriInfo;

import net.sf.json.JSONArray;
import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;
import org.apache.commons.lang.Validate;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.JobsResult;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.stackstash.ESAPIClient;
import com.ebay.cloud.reparo.util.DateUtil;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.workflow.util.JacksonUtil;
import com.ebay.cloud.reparo.zabbix.APIClient;
import com.ebay.cloud.reparo.zabbix.model.Macro;
import com.ebay.cloud.v1.common.types.JobStatus;
import com.fasterxml.jackson.databind.JsonNode;

@Path("/capadd")
public class AutocapAdd {

//	@GET
//	@Path("capaddlimits")
//	@Produces("application/json")
//	public Response getcapaddlimits(@QueryParam("filter") String filter,
//			@QueryParam("output") String output,
//			@QueryParam("callback") String callback,
//			@Context HttpHeaders headers,
//			@Context HttpServletRequest request,
//			@Context UriInfo uriInfo) {
//		EntityResponse r = new EntityResponse("capaddlimits", null, uriInfo,
//				headers, request);
//		try {
//			EntityResult eresult = getAzCapacityThreshold();
//			r.setResult(eresult);
//			r.setLabel("capaddlimits");
//			r.getStatus().setStatusCode(PaasStatus.OK);
//		} catch (Exception e) {
//			LOG.ERROR(this, e, "Failure reading unpingablevms from db: "
//					+ uriInfo.getPath());
//			return r.finish(output, callback, "/dashboard/capacitylimits.jsp");
//		}
//		return r.finish(output, callback, "/dashboard/tools/capacitylimits.jsp");
//	}


	/**
	 * Update capadd limits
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
	/*
	@POST
	@Path("updatecapaddlimits")
	@Produces("application/json")
	public Response updatecapaddlimits(@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers, @Context HttpServletRequest request,
			@Context UriInfo uriInfo) {
		EntityResponse r = new EntityResponse("updatecapaddlimits", null,
				uriInfo, headers, request);
		try {
			String az = request.getParameter("hiddenaz");
			String vpc = request.getParameter("hiddenvpc");
			String flavor = request.getParameter("hiddenflavor");
			String lowerlimit = request.getParameter("modalminlimit");
			String upperlimit = request.getParameter("modalmaxlimit");
			Validate.isTrue(StringUtils.isNotBlank(upperlimit),
					"upperlimit maynot be empty");
			Validate.isTrue(StringUtils.isNotBlank(lowerlimit),
					"lowerlimit maynot be empty");
			Validate.isTrue(StringUtils.isNotBlank(flavor),
					"flavor maynot be empty");
			Validate.isTrue(StringUtils.isNotBlank(vpc), "vpc maynot be empty");
			Validate.isTrue(StringUtils.isNotBlank(az), "az maynot be empty");

			String lowerlimitmacro = "{$" + vpc + "_" + flavor
					+ "_LOWER_LIMIT}";
			String upperlimitmacro = "{$" + vpc + "_" + flavor
					+ "_UPPER_LIMIT}";
			boolean updatelowerlimit = false;
			boolean updateupperlimit = false;
			boolean updatedZabbixThresholds = false;
			StringBuilder message = new StringBuilder();

			APIClient client = new APIClient();
			String auth = client.zabbixAuth(az);
			String hostName = "StackMetrics";
			List<Macro> macrolist = client.getHostMacros(auth, az, hostName,
					true);
			if (!macrolist.isEmpty() && !updatelowerlimit && !updateupperlimit) {
				for (Macro macro : macrolist) {
					if (macro.getMacro().equalsIgnoreCase(lowerlimitmacro)) {
						macro.setValue(lowerlimit);
						Macro resultmacro = client.updateHostMacro(auth, az,
								macro);
						if (resultmacro != null && resultmacro.getMacroId() > 0) {
							updatedZabbixThresholds = true;
						} else {
							message.append("Failed to update lower limit for flavor "
									+ flavor + " to " + lowerlimit);
						}
					} else if (macro.getMacro().equalsIgnoreCase(
							upperlimitmacro)) {
						macro.setValue(upperlimit);
						Macro resultmacro = client.updateHostMacro(auth, az,
								macro);
						if (resultmacro != null && resultmacro.getMacroId() > 0) {
							updatedZabbixThresholds = true;
						} else {
							message.append("Failed to update upper limit for flavor "
									+ flavor + " to " + upperlimit);
						}
					}
				}
			}

			try {
				EntityResult eresult = getAzCapacityThreshold();
				if (updatedZabbixThresholds) {
					r.setResult(eresult);
					r.setLabel("capaddlimits");
					r.getStatus().setStatusCode(PaasStatus.OK);
					r.getStatus().setMessage(
							"Successfully updated Capacity limits for flavor "
									+ flavor + " in AZ " + az);
				} else {
					r.setResult(eresult);
					r.setLabel("capaddlimits");
					r.getStatus().setMessage(message.toString());
					r.getStatus().setStatusCode(PaasStatus.ERROR);
					r.getStatus().setMessage(
							"Failed to update Capacity limits for flavor "
									+ flavor + " in AZ " + az);
				}
			} catch (Exception e) {
				LOG.ERROR(this, e, "Failure reading unpingablevms from db: "
						+ uriInfo.getPath());
			}
			return r.finish(output, callback,
					"/dashboard/tools/capacitylimits.jsp");

		} catch (Exception e) {
			LOG.ERROR(this, e,
					"capaddlimits update failed: " + uriInfo.getPath());
			return r.finish(output, callback,
					"/dashboard/tools/capacitylimits.jsp", e);
		}
	}
*/

	/**
	 * GET capadd report
	 *
	 * @param az Optional query parameter: az
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response object (optional)
	 * @param request The HTTP servlet request
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param uriInfo URI information for the request
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	/*
	@GET
	@Path("capaddreport")
	@Produces("application/json")
	public Response getcapaddreport(@QueryParam("az") String az,
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpServletRequest request,
			@Context HttpHeaders headers, @Context UriInfo uriInfo) {
		EntityResponse r = new EntityResponse("capaddreport", null, uriInfo,
				headers, request);

		try {
			// index 0 is az information
			EntityResult er = new EntityResult();
			Entity azEntity = new Entity(Entity.DISCOVERY_SERVICE, "az", az);
			er.appendResult(azEntity);

			// index 2 is hypervisor from es
			Entity hypervisorEntity = new Entity(Entity.DISCOVERY_SERVICE,
					"hypervisor", "hypervisor");
			Map<String, String> skuCount = new HashMap<String, String>(); //this.getCapAddReportHypervisorData(az);
			hypervisorEntity.addChild("data", skuCount);
			er.appendResult(hypervisorEntity);

			//index 3 is the phatom job
			List<Entity> jobs=jobReportsData(az);
			Entity jobEntity=new Entity(Entity.DISCOVERY_SERVICE,
					"job", "job");
			jobEntity.addChildren("data", jobs);
			er.appendResult(jobEntity);

			r.setResult(er);
			r.setLabel("capaddreport");
			r.getStatus().setStatusCode(PaasStatus.OK);
		} catch (Exception e) {
			LOG.ERROR(this, e, "Failure reading : " + uriInfo.getPath());
			return r.finish(output, callback,
					"/dashboard/tools/capaddreport.jsp");
		}
		return r.finish(output, callback, "/dashboard/tools/capaddreport.jsp");
	}
*/

	/*
	private Map<String, String> getCapAddReportHypervisorData(String az)
			throws Exception {
		HypervisorESQuery esQuery = new HypervisorESQuery();
		Map<String, String> skuCount = new HashMap<String, String>();
		// get last 30 days data
		for (int dayback = -29; dayback <= 0; dayback++) {
			Calendar startDate = Calendar.getInstance();
			startDate.set(Calendar.HOUR_OF_DAY, 0);
			startDate.set(Calendar.MINUTE, 0);
			startDate.set(Calendar.SECOND, 0);
			startDate.set(Calendar.MILLISECOND, 0);

			Calendar endDate = Calendar.getInstance();
			endDate.set(Calendar.HOUR_OF_DAY, 0);
			endDate.set(Calendar.MINUTE, 0);
			endDate.set(Calendar.SECOND, 0);
			endDate.set(Calendar.MILLISECOND, 0);

			// startDate is one day before
			startDate.add(Calendar.DAY_OF_YEAR, dayback - 1);
			endDate.add(Calendar.DAY_OF_YEAR, dayback);
			// one day data
			List<Entity> oneDay = esQuery.queryData(startDate.getTime(),
					endDate.getTime(), az);
			if (oneDay != null && oneDay.size() > 0) {
				String v;
				for (Entity e : oneDay) {
					StringBuffer s = new StringBuffer();
					String sku = e.get("sku");
					v = skuCount.get(sku);
					if (v != null) {
						s.append(v);
						s.append(",");
					} else {
						s = new StringBuffer();
					}
					s.append("[");
					s.append(startDate.getTimeInMillis());
					s.append(",");
					s.append(e.get("count"));
					s.append("]");
					skuCount.put(sku, s.toString());
				}
			}
		}
		return skuCount;
	}
*/
	/*
	private String getvpcflavorfrommacro(String macro) {
		if (macro == null) {
			return null;
		} else {
			String[] macroarray = macro.split("\\$");
			String vpcflavor = macroarray[1];
			int index = StringUtils.ordinalIndexOf(vpcflavor, "_", 2);
			return vpcflavor.substring(0, index);
		}
	}
*/
	/*
	private EntityResult getAzCapacityThreshold() {
		EntityResult eresult = new EntityResult();
		Set<String> availabilityZone = new HashSet<String>(
				PaasContext.getListProperty("auto.capadd.az"));
		if (!availabilityZone.isEmpty()) {
			List<Entity> entityList = new ArrayList<Entity>();
			for (String az : availabilityZone) {
				Entity entity = new Entity(Entity.DISCOVERY_SERVICE,
						"availabilityzones", az);
				// get authorization code
				try {
					APIClient client = new APIClient();
					LOG.INFO(this, "get auth for "+az);
					String auth = client.zabbixAuth(az);
					String hostName = PaasContext.getProperty(
							"auto.capadd.hostname", "StackMetrics");
					// get current list
					List<Macro> macrolist = client.getHostMacros(auth, az,
							hostName, true);
					LOG.INFO(this, "az is "+ az+", macro size " + macrolist.size()+" and macro list is "+StringUtils.join(macrolist, "|"));

					// save the result in entity
					Map<String, Entity> macroentitymap = new HashMap<String, Entity>();
					List<String> vpc_flavors = PaasContext
							.getListProperty("zabbix.vpc.flavor");
					for (Macro macro : macrolist) {
						String macroname = getvpcflavorfrommacro(macro
								.getMacro());
						if (vpc_flavors.contains(macroname)) {
							Entity macroentity = null;
							if (macroentitymap.containsKey(macroname)) {
								macroentity = macroentitymap.get(macroname);
							} else {
								macroentity = new Entity(Entity.INDEX_SERVICE,
										"capadd", macroname);
							}
							macroentity.set("vpc", macroname.split("_")[0]);
							macroentity.set("flavor", macroname.split("_")[1]);
							if (macro.getMacro().contains("UPPER_LIMIT")) {
								macroentity.set("upperlimit", macro.getValue());
							} else if (macro.getMacro().contains("LOWER_LIMIT")) {
								macroentity.set("lowerlimit", macro.getValue());
							}
							macroentitymap.put(macroname, macroentity);
						}
					}
					// convert map to list to add as entity children
					List<Entity> list = new ArrayList<Entity>(
							macroentitymap.values());
					entity.addChildren("flavor", list);
				} catch (Exception e) {
					LOG.ERROR(
							this,
							"Failed to authenticate to Zabbix "
									+ e.getMessage());
				}
				entityList.add(entity);
			}
			eresult.setResult(entityList);
		}
		return eresult;
	}
*/
	public List<Entity> jobReportsData(String az) {
		LOG.INFO(this, "Autocap add AZ - " + az);

		try {

			List<JobStatus> jobs = processPhantomJob();
			List<Entity> jobsEntity = new ArrayList<Entity>();
			if (jobs != null) {
				for (JobStatus job : jobs) {
					try {
						LOG.INFO(this, "name - " + job.getName());
						// LOG.INFO(this, "result -" + job.getResult());
						LOG.INFO(this, "status - "
								+ job.getExecutionStatus().name());
						LOG.INFO(this, "endtime - " + job.getEndTime());
						LOG.INFO(this, "Starttime - " + job.getStartTime());
						LOG.INFO(this, "jobid - " + job.getJobId().getId());

						String label = null;
						if (!StringUtils.isBlank(job.getResult())) {
							try {
								JsonNode jr = JacksonUtil.readValue(job.getResult(), JsonNode.class);
								if (jr.has("name")) {
									label = jr.get("name").asText();
								} else if (jr.has("id")) {
									label = jr.get("id").asText();
								}
							} catch (Exception je) {
								LOG.ERROR(this, "Failed to get target from result");
							}
						}
						LOG.INFO(this, "target -" + label);

						if (job.getName() != null && label != null
								&& label.equalsIgnoreCase(az)) {
							Entity entity = new Entity(Entity.JOB_SERVICE,
									"phantomjob", job.getName());
							entity.set("target", label);
							entity.set("result", job.getResult());
							entity.set("owner", job.getOwner());
							entity.set("status", job.getExecutionStatus()
									.value());
							entity.set("endtime",
									job.getEndTime() != null ? job.getEndTime()
											.toString() : null);
							entity.set("starttime",
									DateUtil.formatLocal(job.getCreated()));
							entity.set("jobid", job.getJobId().getId());
							jobsEntity.add(entity);
						}
					} catch (Exception e) {
						LOG.ERROR(this, "Failed to get details for job : "
								+ job);
					}
				}
			}

			return jobsEntity;
		} catch (Exception e) {
			LOG.ERROR(this, e, "Failure to get phantom jobs report: " + e.getMessage());
		}
		return null;
	}

//	@GET
//	@Path("jobs")
//	@Produces("application/json")
//	public Response jobs(@QueryParam("az") String az,
//			@QueryParam("filter") String filter,
//			@QueryParam("output") String output,
//			@QueryParam("callback") String callback,
//			 @Context HttpServletRequest request,
//			@Context HttpHeaders headers, @Context UriInfo uriInfo) {
//		EntityResponse r = new EntityResponse("jobs", null, uriInfo, headers, request);
//		LOG.INFO(this, "Autocap add AZ - " + az);
//
//		try {
//
//			List<JobStatus> jobs = processPhantomJob();
//			List<Entity> jobsEntity = new ArrayList<Entity>();
//			if (jobs != null) {
//				for (JobStatus job : jobs) {
//					try {
//						LOG.INFO(this, "name - " + job.getName());
//						// LOG.INFO(this, "result -" + job.getResult());
//						LOG.INFO(this, "status - "
//								+ job.getExecutionStatus().name());
//						LOG.INFO(this, "endtime - " + job.getEndTime());
//						LOG.INFO(this, "Starttime - " + job.getStartTime());
//						LOG.INFO(this, "jobid - " + job.getJobId().getId());
//
//						String label = null;
//						if (!StringUtils.isBlank(job.getResult())) {
//							try {
//								JsonNode jr = JacksonUtil.readValue(job.getResult(), JsonNode.class);
//								if (jr.has("name")) {
//									label = jr.get("name").asText();
//								} else if (jr.has("id")) {
//									label = jr.get("id").asText();
//								}
//							} catch (Exception je) {
//								LOG.ERROR(this, "Failed to get target from result");
//							}
//						}
//						LOG.INFO(this, "target -" + label);
//
//						if (job.getName() != null && label != null
//								&& label.equalsIgnoreCase(az)) {
//							Entity entity = new Entity(Entity.JOB_SERVICE,
//									"phantomjob", job.getName());
//							entity.set("target", label);
//							entity.set("result", job.getResult());
//							entity.set("owner", job.getOwner());
//							entity.set("status", job.getExecutionStatus()
//									.value());
//							entity.set("endtime",
//									job.getEndTime() != null ? job.getEndTime()
//											.toString() : null);
//							entity.set("starttime",
//									DateUtil.formatLocal(job.getCreated()));
//							entity.set("jobid", job.getJobId().getId());
//							jobsEntity.add(entity);
//						}
//					} catch (Exception e) {
//						LOG.ERROR(this, "Failed to get details for job : "
//								+ job);
//					}
//				}
//			}
//
//			EntityResult eresult = new EntityResult();
//			eresult.setResult(jobsEntity);
//			r.setResult(eresult);
//			r.getStatus().setStatusCode(PaasStatus.OK);
//		} catch (Exception e) {
//			LOG.ERROR(this, e, "Failure reading unpingablevms from db: "
//					+ uriInfo.getPath());
//			return r.finish(output, callback, "/dashboard/alerted.jsp");
//		}
//		return r.finish(output, callback, "/dashboard/alerted.jsp");
//	}

	public List<JobStatus> processPhantomJob() {
		JobsResult jobresult;
		List<JobStatus> jobslist = new ArrayList<JobStatus>();
		try {
			// jobresult = JobsManager.getInstance().jobs("AddCapacityJob", 0, 500, null, null);
			jobresult = JobsManager.getInstance().jobs(null, SchedulerManager.StatusDetailLevel.JOB_DETAIL, null, null, 0, 500, null, null, "AddCapacityJob", null, null);
			if (jobresult == null) {
				LOG.INFO(this, "Phantom jobs not found");
			}
			jobslist.addAll(jobresult.getResult());
		} catch (Exception be) {
			LOG.ERROR(this, "Failed to get Phantom job information");
		}
		LOG.INFO(this, "Phantom Job Status Count - " + jobslist.size());
		return jobslist;
	}

	class HypervisorESQuery {
		private Map<String, String> indexMap = null;
		private ESAPIClient client;
		private static final String indexPrefix = "hypervisor";
		private SimpleDateFormat indexf;
		private SimpleDateFormat filterf;

		private static final String ESQUERY = "{" + "\"aggs\":{"
				+ "\"new_add\":{" + "\"filter\":{" + "\"range\":{"
				+ "\"service_created_at\":{" + "\"gte\":\"{start_date}\","
				+ "\"lt\":\"{end_date}\"" + "}" + "}" + "}," + "\"aggs\":{"
				+ "\"az_count\":{" + "\"terms\":{" + "\"field\":\"az\"" + "},"
				+ "\"aggs\":{\"sku_count\":{" + "\"terms\":{"
				+ "\"field\":\"sku\"" + "}" + "}" + "}" + "}" + "}" + "}" + "}"
				+ "}";

		public HypervisorESQuery() {
			this.client = new ESAPIClient();
			indexf = new SimpleDateFormat("MMddyyyy");
			filterf = new SimpleDateFormat("yyyy-MM-dd");
		}

		private void buildIndexMap() throws Exception {
			this.indexMap = new HashMap<String, String>();
			String indexesString = client.getIndexeNames(indexPrefix + "*");
			// build a index map
			if (indexesString != null && indexesString.length() > 0) {
				String[] indexesArr = StringUtils.split(indexesString, "\n");
				for (int i = 0; i < indexesArr.length; i++) {
					String key = getIndexKey(indexesArr[i]);
					if (key != null) {
						indexMap.put(getIndexKey(indexesArr[i]),
								indexesArr[i].trim());
					}
				}
			}
		}

		public String getIndex(Date ts) throws Exception {
			if (indexMap == null) {
				buildIndexMap();
			}
			return indexMap.get(indexPrefix + indexf.format(ts));
		}

		private String getIndexKey(String name) {
			// the index name is in the format of name_data_timestamp
			// trim the timestamp part
			String[] tokens = name.split("_");
			if (tokens.length >= 2) {
				return new StringBuffer().append(tokens[0]).append(tokens[1])
						.toString();
			}
			return null;
		}

		public List<Entity> queryData(Date startDate, Date endDate, String az)
				throws Exception {
			List<Entity> rs = new ArrayList<Entity>();
			// index is the end date index
			String index = getIndex(endDate);
			//String index = "hypervisor_11182015_030000";
			if (index == null) {
				return rs;
			}
			String strStart = this.filterf.format(startDate);
			String strEnd = this.filterf.format(endDate);
			String query = ESQUERY;
			query = query.replace("{start_date}", strStart);
			query = query.replace("{end_date}", strEnd);
			String json = this.client.getAggResult(index, query);
			if (json == null) {
				return rs;
			}
			// parse the result
			JSONObject o = JSONObject.fromObject(json);
			JSONArray azs = o.getJSONObject("aggregations")
					.getJSONObject("new_add").getJSONObject("az_count")
					.getJSONArray("buckets");
			for (int i = 0; i < azs.size(); i++) {
				JSONObject oneaz = azs.getJSONObject(i);
				String azName = oneaz.getString("key");
				if (azName.equalsIgnoreCase(az)) {
					int count = oneaz.getInt("doc_count");
					// this is the total
					String sku = "total";
					Entity e = new Entity(Entity.DISCOVERY_SERVICE, "skucount",
							sku);
					e.set("count", Integer.toString(count));
					e.set("sku", sku);
					rs.add(e);

					// check individual sku
					JSONObject skuCount = oneaz.getJSONObject("sku_count");
					JSONArray skus = skuCount.getJSONArray("buckets");
					for (int j = 0; j < skus.size(); j++) {
						JSONObject onesku = skus.getJSONObject(j);
						count = onesku.getInt("doc_count");
						sku = onesku.getString("key");
						e = new Entity(Entity.DISCOVERY_SERVICE, "skucount",
								sku);
						e.set("count", Integer.toString(count));
						e.set("sku", sku);
						rs.add(e);
					}
				} else {
					continue;
				}
			}
			return rs;
		}
	}
}

