package com.ebay.cloud.reparo.api;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.text.SimpleDateFormat;
import java.util.Date;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.ws.rs.DELETE;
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

import org.apache.commons.lang.StringUtils;
import org.apache.commons.lang.Validate;
import org.codehaus.jettison.json.JSONObject;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.auth.EbayLdap;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.jobs.EmailNotify;
import com.ebay.cloud.reparo.jobs.patchc3hypervisor.PatchingDao;
import com.ebay.cloud.reparo.patch.PatchBatch;
import com.ebay.cloud.reparo.patch.PatchScheduler;
import com.ebay.cloud.reparo.proctor.ProctorManager;
import com.ebay.cloud.reparo.salt.SaltManager;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.util.LOG;

@Path ("/patch")
public class Patch {
	
	/**
     * Return a list of all C3 HVs with patching status: completed, inprogress, scheduled, failed, rescheduled
     *
     * @param filter   Patching status to filter on from ui (optional).
     * @param page   Optional page to display output: /dashboard/patch/dashboard.jsp (default)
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
    @Path("dashboard")
    @Produces("application/json")
	public Response hosts(@QueryParam("filter") String filter, @QueryParam("days") String days, @QueryParam("page") String page,
			@QueryParam("output") String output, @QueryParam("callback") String callback, @Context HttpHeaders headers,
			@Context HttpServletRequest request, @Context HttpServletResponse response, @Context UriInfo uriInfo) {
    	
		EntityResponse r = new EntityResponse("hosts", "hosts", uriInfo, headers, request);
		r.setFilter(filter);

		String opage = "/dashboard/patch/dashboard.jsp";
		if (!StringUtils.isBlank(page) && page.startsWith("/dashboard")) {
			opage = page;
		}

		try {
			String type = "C3Hypervisor";
			List<Entity> completed = PatchingDao.getHosts("completed", type, days);
			List<Entity> inprogress = PatchingDao.getHosts("inprogress", type, days);
			List<Entity> scheduled = PatchingDao.getScheduled();
			List<Entity> paused = PatchingDao.getHosts("paused", type, days);
			List<Entity> failedHvs = PatchingDao.getHosts("failed", type, days);
			List<Entity> rescheduled = PatchingDao.getHosts("rescheduled", type, days);
			List<Entity> failedVms = PatchingDao.getFailedVms("C3Vm");

			Entity e = new Entity("metrics", null, null);
			e.set("completed", String.valueOf(completed.size()));
			e.set("inprogress", String.valueOf(inprogress.size()));
			e.set("scheduled", String.valueOf(scheduled.size()));
			e.set("paused", String.valueOf(paused.size()));
			e.set("failedHvs", String.valueOf(failedHvs.size()));
			e.set("rescheduled", String.valueOf(rescheduled.size()));
			e.set("failedVms", String.valueOf(failedVms.size()));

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
				} else if (StringUtils.equals(filter, "failedHvs")) {
					result.setResult(failedHvs);
				} else if (StringUtils.equals(filter, "rescheduled")) {
					result.setResult(rescheduled);
				} else if (StringUtils.equals(filter, "failedVms")) {
					result.setResult(failedVms);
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
     * Return a list of all generic hosts with patching status: completed, inprogress, scheduled, failed, rescheduled
     *
     * @param filter   Patching status to filter on from ui (optional).
     * @param page   Optional page to display output: /dashboard/patch/genericdashboard.jsp (default)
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
    @Path("genericdashboard")
    @Produces("application/json")
	public Response genericHosts(@QueryParam("filter") String filter, @QueryParam("days") String days, @QueryParam("page") String page,
			@QueryParam("output") String output, @QueryParam("callback") String callback, @Context HttpHeaders headers,
			@Context HttpServletRequest request, @Context HttpServletResponse response, @Context UriInfo uriInfo) {
    	
		EntityResponse r = new EntityResponse("hosts", "hosts", uriInfo, headers, request);
		r.setFilter(filter);

		String opage = "/dashboard/patch/genericdashboard.jsp";
		if (!StringUtils.isBlank(page) && page.startsWith("/dashboard")) {
			opage = page;
		}

		try {
			String type = "Generic";
			List<Entity> completed = PatchingDao.getHosts("completed", type, days);
			List<Entity> inprogress = PatchingDao.getHosts("inprogress", type, days);
			List<Entity> scheduled = PatchingDao.getScheduledGenericHosts();
			List<Entity> paused = PatchingDao.getHosts("paused", type, days);
			List<Entity> failed = PatchingDao.getHosts("failed", type, days);
			List<Entity> rescheduled = PatchingDao.getHosts("rescheduled", type, days);
			List<Entity> canceled = PatchingDao.getHosts("canceled", type, days);
			List<Entity> deleted = PatchingDao.getHosts("deleted", type, days);

			Entity e = new Entity("metrics", null, null);
			e.set("completed", String.valueOf(completed.size()));
			e.set("inprogress", String.valueOf(inprogress.size()));
			e.set("scheduled", String.valueOf(scheduled.size()));
			e.set("paused", String.valueOf(paused.size()));
			e.set("failed", String.valueOf(failed.size()));
			e.set("rescheduled", String.valueOf(rescheduled.size()));
			e.set("canceled", String.valueOf(canceled.size()));
			e.set("deleted", String.valueOf(deleted.size()));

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
				} else if (StringUtils.equals(filter, "rescheduled")) {
					result.setResult(rescheduled);
				} else if (StringUtils.equals(filter, "canceled")) {
					result.setResult(canceled);
				} else if (StringUtils.equals(filter, "deleted")) {
					result.setResult(deleted);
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
	 * Query the maintenance schedule for a HV/VM/ApplicationService/Project from the db.
	 *
	 * @param type The input type provided by user (Accepted types: c3hypervisor/c3vm/appservice/project)
	 * @param nugget The hostname or nugget provided by user (Ex: test-fqdn.stratus.lvs.ebay.com/test-app:ENVtest123)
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
	@Path("schedule")
	@Produces("application/json")
	public Response getSchedule(
			@FormParam("type") String type,
			@FormParam("nugget") String nugget,
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers,
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		EntityResponse r = new EntityResponse("getSchedule", nugget, uriInfo, headers, request);
		try {
			Validate.notEmpty(type, "Type may not be empty");
			Validate.notEmpty(nugget, "Nugget may not be empty");

			List<Entity> schedules = new ArrayList<Entity>();
			if (!((StringUtils.equals(type, "c3hypervisor"))
					|| (StringUtils.equals(type, "c3vm"))
					|| (StringUtils.equals(type, "appservice"))
					|| (StringUtils.equals(type, "project")))) {
				r.getStatus().setMessage("The selected type is not provided by Reparo.");
				r.getStatus().setStatusCode(PaasStatus.ERROR);
			} else {
				if (StringUtils.equals(type, "c3hypervisor")) {
					Entity schedule = PatchingDao.getC3HypervisorSchedule(nugget);
					if (schedule != null) {
						schedules.add(schedule);
					}
				} else if (StringUtils.equals(type, "c3vm")) {
					String cmsUuid = StateServer.getInstance().getVmUuid(nugget);
					String uuid = cmsUuid.substring(cmsUuid.indexOf("-")+1, cmsUuid.length());
					Entity instance = getInstanceDetails(uuid);
					String hvHost = instance.get("host");
					String hvFqdn = frameFqdn(hvHost);
					Entity schedule = PatchingDao.getC3HypervisorSchedule(hvFqdn);
					if (schedule != null) {
						schedule.setType("c3vm");
						schedule.setName(nugget);
						schedule.set("vm_fqdn", nugget);
						schedule.set("uuid", uuid);
						schedule.set("vm_ip", instance.get("ip"));
						schedule.set("vm_vpc", instance.get("vpc"));
						schedule.set("vm_state", instance.get("vm_state"));
						schedule.set("project", instance.get("project"));
						schedule.set("resourceId", instance.get("resourceId"));
						schedules.add(schedule);
					}
				} else if (StringUtils.equals(type, "appservice") || StringUtils.equals(type, "project")) {
					getAppSchedule("scheduled", type, nugget, schedules);
				}

				EntityResult entityresult = new EntityResult();
				if (schedules.size() == 0) {
					Entity schedule = new Entity(Entity.PATCH_SERVICE, "no_schedule", "There is no upcoming maintenance schedule for: " + nugget);
					schedules.add(schedule);
				}
				entityresult.setResult(schedules);
				r.setResult(entityresult);
				r.getStatus().setStatusCode(PaasStatus.OK);
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "Could not query the maintenance schedule for " + nugget + " " + uriInfo.getPath());
			return r.finish(output, callback, "/dashboard/patch/schedule.jsp", e);
		}

		return r.finish(output, callback, "/dashboard/patch/schedule.jsp");
	}
	
	/**
	 * Group the hosts and create schedule in db.
	 *
	 * @param source The input source provided by user
	 * @param hosts The list of hosts provided by user
	 * @param az The availability zone provided by user
	 * @param vpc The vpc provided by user
	 * @param run The run name provided by user
	 * @param grouphostcount The number of hosts per group
	 * @param totalgroups The max number of groups
	 * @param start The schedule_start datetime provided by user
	 * @param updatedb Boolean to create schedules in DB
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request
	 * @param uriInfo
	 * @param hostCount Form parameter: grouphostcount
	 * @param groupCount Form parameter: totalgroups
	 * @param update Form parameter: updatedb
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@POST
	@Path("group")
	@Produces("application/json")
	public Response groupAndSchedule(
			@FormParam("source") String source,
			@FormParam("hosts") String hosts,
			@FormParam("az") String az,
			@FormParam("vpc") String vpc,
			@FormParam("run") String run,
			@FormParam("grouphostcount") String hostCount,
			@FormParam("totalgroups") String groupCount,
			@FormParam("start") String start,
			@FormParam("updatedb") String update,
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers,
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		EntityResponse r = new EntityResponse("groupAndSchedule", run, uriInfo, headers, request);
		try {
			if(StringUtils.isBlank(update)) {
				update = "false";
			}
			List<String> hostlist = new ArrayList<String>();
			if(StringUtils.equalsIgnoreCase(source, "cms")) {
				hostlist = StateServer.getInstance().getC3Hypervisors(az);
			} else if (StringUtils.equalsIgnoreCase(source, "hosts")) {
				Validate.notEmpty(hosts, "Hosts may not be empty");
				String[] inputlist = hosts.split("[\\s,]+");
				for(String input : inputlist) {
					String fqdn = input;
					String host = fqdn.substring(0, fqdn.indexOf("."));
					hostlist.add(host);
				}
			}

			//-----Data pre-processing------
			HashMap<String, HashMap<String, String>> vms = new HashMap<String, HashMap<String, String>>();
			HashMap<String, HashMap<String, HashMap<String, String>>> hvsVms = new HashMap<String, HashMap<String, HashMap<String, String>>>();
			PatchingDao.getAllInstances(az.toLowerCase(), vpc, vms, hvsVms);
			HashMap<String, HashMap<String, HashMap<String, HashMap<String, String>>>> rules = new HashMap<String, HashMap<String, HashMap<String, HashMap<String, String>>>>();
			PatchingDao.getAllRules(rules);
			List<String> scheduledHosts = PatchingDao.getScheduledHosts();
			String blacklistedProjects=PaasContext.getProperty("patching.blacklisted.projects");
			HashMap<String, HashMap<String, String>> hostKernelMap = StateServer.getInstance().getHostsKernel();
			List<String> blacklistedHosts = PatchingDao.getBlacklistedHosts();
			HashMap<String, HashMap<String, HashMap<String, HashMap<String, String>>>> maxDownVms = new HashMap<String, HashMap<String, HashMap<String, HashMap<String, String>>>>();
			getMaxDownVms(vms, rules, maxDownVms);

			Map<Integer, List<String>> groups = new TreeMap<Integer, List<String>>();
			int groupid = 1;
			//-------Filter hosts------
			for (String hv : hvsVms.keySet()) {
				if(!hostlist.contains(hv) || scheduledHosts.contains(hv) || blacklistedHosts.contains(hv)) {
					continue;
				}
				String os = null;
				int kernel = 0;
				try {
					os = hostKernelMap.get(hv).get("osversion");
					kernel = Integer.parseInt(hostKernelMap.get(hv).get("kernel"));
				} catch(Exception e) {
					LOG.INFO(this, "Exception retrieving osversion and kernel from CMS for HV: " + hv);
					if(!PatchingDao.blacklisted(frameFqdn(hv))) {
 						PatchingDao.blacklistHost(frameFqdn(hv), "CMS discrepancies");
 					}
					continue;
				}
				int minKernel = 0;
				if (StringUtils.equals(os, "14.04")) {
					minKernel = PaasContext.getIntProperty("ubuntu14.min.kernel", 3130100);
				} else if (StringUtils.equals(os, "12.04")) {
					minKernel = PaasContext.getIntProperty("ubuntu12.min.kernel", 320129);
				}
				if(kernel >= minKernel) {
					continue;
				}
				boolean skip = false;
				for(String vm : hvsVms.get(hv).keySet()) {
					String project = hvsVms.get(hv).get(vm).get("project_name");
					if(blacklistedProjects.indexOf(project)>-1) {
						skip = true;
						break;
					}
				}
				if(skip) {
					continue;
				}

				//-------Group HV--------
				if (groups.size() == 0) {
					List<String> ghvs = new ArrayList<String>();
					ghvs.add(hv);
					groups.put(groupid, ghvs);
					continue;
				}
				boolean isCorrectGroup = true;
				HashMap<String, String> vmsWithWaitTime = new HashMap<String, String>();
				int lastGroup = groups.size();
				for (int group : groups.keySet()) {
					if (groups.get(group).size() >= Integer.parseInt(hostCount)) {
						if (group == lastGroup) {
							// equivalent to breaking for loop of groups, no next group to continue as this is the last group
							isCorrectGroup = false;
						}
						continue;
					}
					List<String> groupVms = getGroupVms(groups, group, hvsVms);
					isCorrectGroup = true;

					for (String mvm : hvsVms.get(hv).keySet()) {
						if (!StringUtils.equalsIgnoreCase(vms.get(mvm).get("vm_state"), "active")) {
							continue;
						}
						int clusterVmCount = 0;
						try {
							String waitTime = maxDownVms.get(vms.get(mvm).get("rule_type")).get(vms.get(mvm).get("rule_attribute"))
									.get(vms.get(mvm).get("rule_value")).get("wait_time");
							if (Integer.parseInt(waitTime) > 0) {
								vmsWithWaitTime.put(mvm, waitTime);
							}

							for (String gvm : groupVms) {
								if (StringUtils.equals(vms.get(mvm).get("rule_type"), vms.get(gvm).get("rule_type"))
										&& StringUtils.equals(vms.get(mvm).get("rule_attribute"), vms.get(gvm).get("rule_attribute"))
										&& StringUtils.equals(vms.get(mvm).get("rule_value"), vms.get(gvm).get("rule_value"))) {
									clusterVmCount++;
								}
							}
							if (clusterVmCount >= Integer.parseInt(maxDownVms.get(vms.get(mvm).get("rule_type")).get(vms.get(mvm).get("rule_attribute"))
											.get(vms.get(mvm).get("rule_value")).get("max"))) {
								isCorrectGroup = false;
								break;
							}
						} catch(Exception e) {
							LOG.INFO(this, "Exception occurred for VM: " + mvm + " HV: " + hv);
							continue;
						}
					}

					if (vmsWithWaitTime.size() > 0 && isCorrectGroup) {
						isCorrectGroup = isWaitTimeOk(vmsWithWaitTime, groups, group, hvsVms, vms);
					}

					if (isCorrectGroup) {
						List<String> ghvs = groups.get(group);
						ghvs.add(hv);
						groups.put(group, ghvs);
						break;
					}
				} // End Loop through all groups

				// New group is required
				while (!isCorrectGroup) {
					int group = groups.size();
					group++;
					if(group > Integer.parseInt(groupCount)) {
						break;
					}
					if (vmsWithWaitTime.size() == 0) {
						List<String> ghvs = new ArrayList<String>();
						ghvs.add(hv);
						groups.put(group, ghvs);
						isCorrectGroup = true;
					} else {
						isCorrectGroup = isWaitTimeOk(vmsWithWaitTime, groups, group, hvsVms, vms);
						if (isCorrectGroup) {
							List<String> ghvs = new ArrayList<String>();
							ghvs.add(hv);
							groups.put(group, ghvs);
						} else {
							List<String> ghvs = new ArrayList<String>();
							groups.put(group, ghvs); // put empty list of HV in this new group
						}
					}
				}
			} // End Loop through all HVs

 			//proctor health check after grouping
 			for (Map.Entry<Integer, List<String>> entry : groups.entrySet()) {
 				int key = entry.getKey();
 				List<String> value = entry.getValue();
 				List<String> filteredHvs = new ArrayList<String>();
 				for (String hv : value) {
 					String hvFqdn = frameFqdn(hv);
 					filteredHvs.add(hvFqdn);
 					/*PaasResponse p = new PaasResponse("hvHealth", hvFqdn, null, null, null);
 					if (!ProctorManager.getInstance().checkHVHealth(p, hvFqdn)) {
 						continue;
 					} else {
 						filteredHvs.add(hvFqdn);
 					}*/
 				}
 				groups.put(key, filteredHvs);
 			}

			LOG.INFO(this, "Groups created: " + groups);
			LOG.INFO(this, "Total number of groups created in " + az + " - " + vpc + " : " + groups.size());

			List<Entity> schedules = new ArrayList<Entity>();
			EntityResult entityresult = new EntityResult();

			SimpleDateFormat formatter = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
 			long msec = formatter.parse(start).getTime();
 			long startMsec = msec;

 			//--------show the final groups on UI-------
 			for (Map.Entry<Integer, List<String>> entry : groups.entrySet()) {
 				int key = entry.getKey();
 			    List<String> value = entry.getValue();
 			    Entity schedule = new Entity(Entity.PATCH_SERVICE, "grouped_hosts", "grouped_hosts");
 			    schedule.set("timestamp", new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date(msec)));
 			    schedule.set("hosts", value.toString());
 			    schedules.add(schedule);
 			    msec += PaasContext.getIntProperty("patching.schedule.interval.min", 30) * 60 * 1000;
 			}
 			if (schedules.size() == 0) {
				Entity schedule = new Entity(Entity.PATCH_SERVICE, "no_hosts", "There are no hosts to group");
				schedules.add(schedule);
			}

 			// ------Create schedule in DB for the groups map created-------
 			if (Boolean.parseBoolean(update)) {
 				for (Map.Entry<Integer, List<String>> entry : groups.entrySet()) {
 					int key = entry.getKey();
 					List<String> value = entry.getValue();

 					if(key > Integer.parseInt(groupCount)) {
 						break;
 					}
 					String id = PatchingDao.getScheduleId(new java.sql.Timestamp(startMsec), run);
 					String scheduleId = null;
 					if (id != null) {
 						scheduleId = id;
 					} else {
 						scheduleId = PatchingDao.createSchedule(run, new java.sql.Timestamp(startMsec), PaasContext.getIntProperty("patching.schedule.interval.min", 30), "scheduled");
 					}

 					for (String host : value) {
 						List<String> hostIds = PatchingDao.getScheduledHostIds(host, run);
 						if (hostIds.size() > 0) {
 							for (String hid : hostIds) {
 								PatchingDao.disableHost(hid);
 							}
 						}
 						PatchingDao.addHost(scheduleId, host, az.toLowerCase(), vpc, "C3Hypervisor", null, null);
 					}
 					startMsec += PaasContext.getIntProperty("patching.schedule.interval.min", 30) * 60 * 1000;
 				}
 			}

			entityresult.setResult(schedules);
			r.setResult(entityresult);
			r.getStatus().setStatusCode(PaasStatus.OK);
		} catch (Exception e) {
			LOG.ERROR(this, e, "There are no hosts to group"+ uriInfo.getPath());
			return r.finish(output, callback, "/dashboard/patch/group.jsp", e);
		}

		return r.finish(output, callback, "/dashboard/patch/group.jsp");
	}
	
	/**
	 * Create schedule in DB.
	 *
	 * @param run The run name provided by user
	 * @param grouphostcount The number of hosts per group
	 * @param totalgroups The max number of groups
	 * @param start The schedule_start datetime provided by user
	 * @param interval The patching interval provided by user
	 * @param updatedb Boolean to create schedules in DB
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
	@Path("schedulehosts")
	@Produces("application/json")
	public Response scheduleGenericHosts(
			String body,
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers, 
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		EntityResponse r = new EntityResponse("scheduleHosts", "scheduleHosts", uriInfo, headers, request);
		try {
			String profile = "";
			String hosts = "";
			String patchoption = "";
			String reboot = "";
			String hostCount = "";
			String groupCount = "";
			String start = "";
			String interval = "";
			String forcepatch = "";
			String update = "";
			String maxfailcount = "";

			// read all input parameters from the request payload
			JSONObject input = new JSONObject(body);
			if (input.has("profile")) {
				profile = input.getString("profile");
			}
			if (input.has("hosts")) {
				hosts = input.getString("hosts");
			}
			if (input.has("patchoption")) {
				patchoption = input.getString("patchoption");
			}
			if (input.has("reboot")) {
				reboot = input.getString("reboot");
			}
			if (input.has("grouphostcount")) {
				hostCount = input.getString("grouphostcount");
			}
			if (input.has("totalgroups")) {
				groupCount = input.getString("totalgroups");
			}
			if (input.has("start")) {
				start = input.getString("start");
			}
			if (input.has("interval")) {
				interval = input.getString("interval");
			}
			if (StringUtils.equalsIgnoreCase("distro-upgrade", patchoption) || StringUtils.equalsIgnoreCase("nightly-upgrade", patchoption)) {
				forcepatch = "true";
			}
			if (StringUtils.isBlank(forcepatch)) {
				if (input.has("forcepatch")) {
					forcepatch = input.getString("forcepatch");
				} else {
					forcepatch = "false";
				}	
			}
			if (input.has("updatedb")) {
				update = input.getString("updatedb");
			}
			if (input.has("maxfailcount")) {
				maxfailcount = input.getString("maxfailcount");
			}

			if(StringUtils.isBlank(update)) {
				update = "false";
			}
			String user = r.getUser();
			String hostlist = null;
			String ename = "No hosts can be scheduled due to one of these reasons: 1. host is down, 2. salt is offline, 3. incompatible image, 4. host is a container.";
			
			//Verify if the user is authorized to access this profile
			if (isUserAuthorized(user, profile)) {
				if (PatchingDao.isProfileApproved(profile)) {
					if (Boolean.parseBoolean(forcepatch)) {
						if (StringUtils.isNotBlank(hosts)) {
							hostlist = hosts;
						} else {
							//Schedule all hosts
							HashMap<String, String> hmap = PatchingDao.getProfileHostsMapping();
							hostlist = hmap.get(profile);
						}
					} else {
						if (StringUtils.isNotBlank(hosts)) {
							//Schedule non-compliant hosts only
							List<String> nonCompliant = new ArrayList<String>();
							String[] hlist = hosts.split("[\\s,]+");
							for(String chost : hlist) {
								Entity e = StateServer.getInstance().getHostKernel(chost);
								if (e == null) {
									LOG.INFO(Patch.class, "Host not found in CMS");
									continue;
								}
								if(!PatchingDao.isCompliant(chost, e)) {
									nonCompliant.add(chost);
								}
							}
							if (nonCompliant.size() > 0) {
								String str = nonCompliant.toString();
								hostlist = str.substring(1, str.length() - 1);
							} 
						} else {
							//Schedule all non-compliant hosts
							hostlist = PatchingDao.getNonCompliantProfileHostsMapping(profile);
						}
					}
				} else {
					ename = "Cannot schedule a profile that is not approved yet";
				}
			} else {
				ename = "The user: " + user + " is not allowed to schedule profile_id: " + profile;
			}
			
			Map<Integer, List<String>> groups = new TreeMap<Integer, List<String>>();

			if (StringUtils.isNotBlank(hostlist)) {
				//get salt status for hostlist
				String fqdns = hostlist.replaceAll("\\s", "");
				PaasResponse p = new PaasResponse("saltStatus", fqdns, null, null, null);
				HashMap<String, String> smap = SaltManager.getInstance().checkSaltStatus(p, fqdns);

				String[] inputlist = hostlist.split("[\\s,]+");
				int groupid = 1;
				for(String host : inputlist) {
					//-----skip all containers
					Entity e = StateServer.getInstance().getHostKernel(host);
					if (e == null) {
						LOG.INFO(Patch.class, "Host not found in CMS");
						continue;
					}
					String type = e.contains("type") ? e.get("type") : null;
					if (StringUtils.equalsIgnoreCase(type, "container")) {
						continue;
					}
					//skip hosts whose salt status is not online
					if (!StringUtils.equalsIgnoreCase("online", smap.get(host))) {
						continue;
					}
					if (groups.size() == 0) {
						List<String> ghosts = new ArrayList<String>();
						ghosts.add(host);
						groups.put(groupid, ghosts);
						continue;
					}
					boolean isCorrectGroup = true;
					int lastGroup = groups.size();
					if (groups.get(lastGroup).size() >= Integer.parseInt(hostCount)) {
						isCorrectGroup = false;
					} else {
						List<String> ghosts = groups.get(lastGroup);
						ghosts.add(host);
						groups.put(lastGroup, ghosts);
						continue;
					}
					
					// New group is required
					if (!isCorrectGroup) {
						int group = groups.size();
						group++;
						List<String> ghosts = new ArrayList<String>();
						ghosts.add(host);
						groups.put(group, ghosts);
					}
				}
			}
			LOG.INFO(this, "Total number of groups created: " + groups.size());

			List<Entity> schedules = new ArrayList<Entity>();
			EntityResult entityresult = new EntityResult();
			
			SimpleDateFormat formatter = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
			long msec = 0;
			if(StringUtils.isNotBlank(start)) {
				if (StringUtils.equals(start, "now")) {
					Calendar c = Calendar.getInstance();
					c.set(Calendar.SECOND, 0);
					c.set(Calendar.MILLISECOND, 0);
					int mod = c.get(Calendar.MINUTE) % 5;
					c.add(Calendar.MINUTE, 5-mod);
					msec = c.getTimeInMillis();
				} else {
					msec = formatter.parse(start).getTime();
				}
			}
 			long startMsec = msec;
 			
 			//--------show the final groups on UI-------
 			for (Map.Entry<Integer, List<String>> entry : groups.entrySet()) {
 				int key = entry.getKey();
				if (StringUtils.isNotBlank(groupCount) && key > Integer.parseInt(groupCount)) {
					break;
				}
 				List<String> value = entry.getValue();
 				Entity schedule = new Entity(Entity.PATCH_SERVICE, "grouped_hosts", "Scheduled job successfully");
 				schedule.set("timestamp", new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date(msec)));
 				schedule.set("hosts", value.toString());
 				schedules.add(schedule);
 				msec += Integer.parseInt(interval) * 60 * 1000;
 			}
 			if (schedules.size() == 0) {
				Entity schedule = new Entity(Entity.PATCH_SERVICE, "no_hosts", ename);
				schedules.add(schedule);
			}
 			
 			Entity eprofile = PatchingDao.getProfileDetails(profile);
 			//Create a run and get the new run_id
			String run = null;
			if (groups.size() > 0) {
				run = PatchingDao.createRun(eprofile.get("name"), profile, user, maxfailcount);
			}
			
 			// ------Create schedule in DB for the groups map created-------
 			if (Boolean.parseBoolean(update)) {
 				for (Map.Entry<Integer, List<String>> entry : groups.entrySet()) {
 					int key = entry.getKey();
 					List<String> value = entry.getValue();
 
 					if(StringUtils.isNotBlank(groupCount) && key > Integer.parseInt(groupCount)) {
 						break;
 					}
 					String id = PatchingDao.getScheduleId(new java.sql.Timestamp(startMsec), run); //this check is not needed
 					String scheduleId = null;
 					if (id != null) {
 						scheduleId = id;
 					} else {
 						scheduleId = PatchingDao.createSchedule(run, new java.sql.Timestamp(startMsec), Integer.parseInt(interval), "generic_scheduled");
 					}
 
 					for (String host : value) {
 						List<String> hostIds = PatchingDao.getScheduledHostIds(host, run);
 						if (hostIds.size() > 0) {
 							for (String hid : hostIds) {
 								PatchingDao.disableHost(hid);
 							}
 						}
 						if (!PatchingDao.isHostScheduled(host) && !PatchingDao.isHostInprogress(host)) {
 							PatchingDao.addHost(scheduleId, host, null, null, "Generic", reboot, patchoption);
 						} else {
 							LOG.INFO(this, "Skip scheduling host: " + host + ", as it is already in scheduled/progress/paused state.");
 							continue;
 						}
 					}
 					startMsec += Integer.parseInt(interval) * 60 * 1000;
 				}
 			}
 			
 			if (StringUtils.isNotBlank(run)) {
 				entityresult.setMetadata("job_id", run);
 			}
			entityresult.setResult(schedules);
			r.setResult(entityresult);
			r.getStatus().setStatusCode(PaasStatus.OK);
		} catch (Exception e) {
			LOG.ERROR(this, e, "There are no non-compliant hosts to schedule"+ uriInfo.getPath());
			return r.finish(output, callback, "/dashboard/patch/schedulehosts.jsp", e);
		}

		return r.finish(output, callback, "/dashboard/patch/schedulehosts.jsp");
	}
	
	/**
	 * Create or update patching run in DB.
	 *
	 * @param action The operation selected by user
	 * @param source The input source selected by user 
	 * @param accesslist The allowed user list provided by user
	 * @param hosts The list of fqdns or CMS query provided by user
	 * @param createrun The run name provided by user
	 * @param updaterun The existing run selected by user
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
	@Path("createpatchprofile")
	@Produces("application/json")
	public Response createProfile(
			String body,
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers, 
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		EntityResponse r = new EntityResponse("createProfile", "createProfile", uriInfo, headers, request);
		try {
			String action = "";
			String source = "";
			String accesslist = "";
			String hosts = "";
			String create = "";
			String update = "";
			//read all input parameters from the request payload
			JSONObject input = new JSONObject(body);
			if (input.has("action")) {
				action = input.getString("action");
			}
			if (input.has("source")) {
				source = input.getString("source");
			}
			if (input.has("accesslist")) {
				accesslist = input.getString("accesslist");
			}
			if (input.has("hosts")) {
				hosts = input.getString("hosts");
			}
			if (input.has("pname")) {
				create = input.getString("pname");
			}
			if (input.has("pid")) {
				update = input.getString("pid");
			}

			String cms = null;
			String hostlist = null;
			String hostsToVerify = null;
			String user = r.getUser();
			
			if(StringUtils.equalsIgnoreCase(source, "cmsquery")) {
				cms = hosts.replace("__", ":");
			} else if(StringUtils.equalsIgnoreCase(source, "appservice")) {
				source = "cmsquery";
				// if app contains __, convert it into :
				String app = hosts.trim().replace("__", ":");
				cms = "ApplicationService[@resourceId=\"" + app + "\"].serviceInstances.runsOn{@label}.nodeServer[@adminStatus != \"FLEXCHECK\" AND @assetStatus != \"sunset\"]{@nodeType}";
				LOG.INFO(this, "Converting appservice to cmsquery during PAF profile creation");
			} else if(StringUtils.equalsIgnoreCase(source, "hostlist")) {
				if (hosts.contains("\n")) {
					String hlist = hosts.replaceAll("\n", ",");
					String[] alist = hlist.split(",");
					List<String> elements = new ArrayList<String>();
					for (String str : alist) {
						elements.add(str.trim());
					}
					String s = elements.toString();
					hostlist = s.substring(1, s.length()-1);
				} else {
					hostlist = hosts;
				}
			}
			
			if (StringUtils.equalsIgnoreCase(source, "hostlist")) {
				hostsToVerify = hostlist;
			} else {
				String tempQuery = cms;
				String addQuery = null;
				if (StringUtils.contains(tempQuery, ".nodeServer")) {
					addQuery = "+.osProfileInstance{@os,@osversion,@kernel,@ebossRelease}";
				} else {
					addQuery = ".nodeServer[@adminStatus != \"FLEXCHECK\" AND @assetStatus != \"sunset\"]{@nodeType}+.osProfileInstance{@os,@osversion,@kernel,@ebossRelease}";
				}
				String cmsQuery = tempQuery + addQuery;
				hostsToVerify = PatchingDao.getAllAppHosts(cmsQuery);
			}
			
			String[] verifylist = hostsToVerify.split("[\\s,]+");
			int total = verifylist.length;
			int containerCount = 0;
			for(String vhost : verifylist) {
				//-----skip all containers
				Entity e = StateServer.getInstance().getHostKernel(vhost);
				if (e != null) {
					String type = e.contains("type") ? e.get("type") : null;
					if (StringUtils.equalsIgnoreCase(type, "container")) {
						containerCount++;
					}
				}
			}
			if (total == containerCount) {
				r.getStatus().setStatusCode(PaasStatus.ERROR);
				r.getStatus().setMessage("Operation failed, the pool has all containers.");
			} else {
				String profileid = null;
				boolean autoApproved = false;
				if (PaasContext.getSetProperty("patching.profile.autoapproved.users").contains(user)) {
					autoApproved = true;
				}
				//Auto-approval logic based on appsvc teamDL in CMS
				if (!autoApproved) {
					if (StringUtils.isNotBlank(cms)) {
						String dlinfo = null;
						if (cms.contains("ApplicationService")) {
							String str = cms.substring(cms.indexOf("ApplicationService["),cms.indexOf("].") + 1);
							Entity uData = StateServer.getInstance().getAppUserData(str);
							boolean hasAuthRoles = false;
							if (uData != null) {
								String managedBy = uData.get("managedBy");
								String authRoles = uData.get("authRoles");
								LOG.INFO(this, "PAF profile app name: " + str + ", managedby: " + managedBy + ", authRoles: " + authRoles);
								if (StringUtils.isNotBlank(authRoles)) {
									dlinfo = authRoles;
									hasAuthRoles = true;
								}
							}
							//check if user is part of escalation object in CMS for non-PaaS pools
							if(!hasAuthRoles) {
								LOG.INFO(this, "Fetching escalation data from CMS since no userData found for app: " + str);
								dlinfo = StateServer.getInstance().getAppDL(str);
							}
						} else if (cms.contains("VCluster")) {
							String str = cms.substring(cms.indexOf("VCluster["),cms.indexOf("].") + 1);
							dlinfo = StateServer.getInstance().getVclusterDL(str);
						}
						HashMap<String, List<String>> coveredDls = new HashMap<String, List<String>>();
						if (PatchingDao.isAllowedUser(user, dlinfo, coveredDls)) {
							autoApproved = true;
						}
					} else if (StringUtils.isNotBlank(hostlist)) {
						String[] dblist = hosts.split("[\\s,]+");
						boolean success = true;
						HashMap<String, List<String>> coveredDls = new HashMap<String, List<String>>();
						for (String host : dblist) {
							if (StateServer.getInstance().hasApplication(host)) {
								String hostDl = StateServer.getInstance().getHostDL(host);
								if (!PatchingDao.isAllowedUser(user, hostDl, coveredDls)) {
									success = false;
									break;
								}
							} else {
								success = false;
								break;
							}
						}
						if (success) {
							autoApproved = true;
						}
					}
				}
				
				String allowedUsersList = getUserList(user,accesslist);
				if(StringUtils.equalsIgnoreCase(action, "create")) {
					profileid = PatchingDao.createProfile(create, create, source, cms, hostlist, accesslist, allowedUsersList, user, autoApproved);
				} else if(StringUtils.equalsIgnoreCase(action, "update")) {
					profileid = update;
					PatchingDao.updateProfile(update, source, cms, hostlist, accesslist, allowedUsersList, user, autoApproved);
				}
				
				//send request for profile approval
				Entity eprofile = PatchingDao.getProfileDetails(profileid);
				if (!autoApproved) {
					notifyCRE(profileid, eprofile.get("name"), user);
				}
				
				r.getStatus().setStatusCode(PaasStatus.OK);
				Entity pdetails = new Entity(Entity.PATCH_SERVICE, action, eprofile.get("name"));
				pdetails.set("profile_id", profileid);
				pdetails.set("profile_status", autoApproved ? "approved" : "pending_approval");
				r.setResult(new EntityResult(pdetails));
				r.getStatus().setMessage("Operation [" + action + "] successful. Profile_id: " + profileid);
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "Failed to create profile: "+ uriInfo.getPath());
			return r.finish(output, callback, "/dashboard/patch/createprofile.jsp", e);
		}

		return r.finish(output, callback, "/dashboard/patch/createprofile.jsp");
	}
	
	public String getUserList(String user, String allowedUsers) {
		StringBuilder desc = new StringBuilder();
		ArrayList<String> userlist = new ArrayList<String>();
		List<String> dls = new ArrayList<String>();
		userlist.add(user);
		if (StringUtils.isNotBlank(allowedUsers)) {
			String[] ulist = allowedUsers.split("[\\s,;]+");
			for (String str : ulist) {
				str = str.trim();
				if (str.endsWith("@ebay.com")) {
					str = str.substring(0, str.indexOf("@ebay.com"));
				}
				if (StringUtils.equalsIgnoreCase(str, user)) {
					continue;
				} else if (str.toUpperCase().startsWith("DL-")) {
					dls.add(str);
				} else {
					userlist.add(str);
				}
			}
		}
		if (dls.size() > 0) {
			for (String group : dls) {
				try {
					EbayLdap.getDlMembersRecursive(group, userlist);
				} catch (Exception e) {
					LOG.ERROR(this, e, "Exception occurred while finding the DL members recursively: " + group);
				}
			}
		}
		Set<String> set = new HashSet<>(userlist);
		userlist.clear();
		userlist.addAll(set);
		
		desc.append(":");
		for (String luser : userlist) {
			desc.append(luser).append(":");
		}
		return desc.toString();
	}
	
	private boolean isUserAuthorized(String user, String pid) throws Exception {
		Entity eprofile = PatchingDao.getProfileDetails(pid);
		String cms = eprofile.get("cms");
		String allowedUsers = eprofile.get("allowedUsers");
		String allowedUserList = eprofile.get("allowedUserList");
		if (allowedUserList.contains(":"+user+":")) {
			return true;
		}
		/*//check if user is part of ApplicationService.userData in CMS for PaaS managed pools
		if (StringUtils.isNotBlank(cms)  && cms.contains("ApplicationService")) {
			String str = cms.substring(cms.indexOf("ApplicationService["),cms.indexOf("].") + 1);
			Entity uData = StateServer.getInstance().getAppUserData(str);
			boolean hasAuthRoles = false;
			if (uData != null) {
				String managedBy = uData.get("managedBy");
				String authRoles = uData.get("authRoles");
				if (StringUtils.equalsIgnoreCase(managedBy, "PaaS") || StringUtils.equalsIgnoreCase(managedBy, "User")) {
					LOG.INFO(this, "PAF profile id: " + pid + ", managedby: " + managedBy + ", authRoles: " + authRoles);
					if (StringUtils.isNotBlank(authRoles)) {
						allowedUsers = allowedUsers + (StringUtils.isNotBlank(authRoles) ? "," + authRoles : "");
						hasAuthRoles = true;
					}
				}
			}
			//check if user is part of escalation object in CMS for non-PaaS pools
			if(!hasAuthRoles) {
				LOG.INFO(this, "Fetching escalation data from CMS since no userData found for PAF profile id: " + pid);
				String dlinfo = StateServer.getInstance().getAppDL(str);
				allowedUsers = allowedUsers + (StringUtils.isNotBlank(dlinfo) ? "," + dlinfo : "");
			}
		}
		HashMap<String, List<String>> coveredDls = new HashMap<String, List<String>>();
		if (StringUtils.equalsIgnoreCase(user, eprofile.get("user")) || PatchingDao.isAllowedUser(user, allowedUsers, coveredDls)) {
			return true;
		}*/
		return false;
	}
	
	private void notifyCRE(String profileid, String profileName, String user) throws Exception {
		String emailTo = PaasContext.getProperty("ctx.mail.patch.approval.notify.to");
		String cc = user+"@ebay.com";
		String subject = "Request For Approval";
		String description = "Please approve the following patching profile.";
		EmailNotify.requestRunApproval(profileid, profileName, emailTo, cc, subject, description);
	}
	
//	/**
//	 * Query the completed maintenance details for a HV/VM/ApplicationService/Project from the db.
//	 *
//	 * @param type The input type provided by user (Accepted types: c3hypervisor/c3vm/appservice/project)
//	 * @param nugget The hostname or nugget provided by user (Ex: test-fqdn.stratus.lvs.ebay.com/test-app:ENVtest123)
//	 * @param output Optional output type: json | html (default)
//	 * @param callback The JSON callback method to be returned with the response object (optional)
//	 * @param headers
//	 * @param request
//	 * @param uriInfo
//	 * @response.representation.200.mediaType application/json
//	 * @return the json status object
//	 */
//	@GET
//	@Path("completed/{type}/{nugget}")
//	@Produces("application/json")
//	public Response getPatched(
//			@PathParam("type") String type,
//			@PathParam("nugget") String nugget,
//			@QueryParam("output") String output,
//			@QueryParam("callback") String callback,
//			@Context HttpHeaders headers,
//			@Context HttpServletRequest request,
//			@Context UriInfo uriInfo) {
//
//		// Only json result supported
//		output = "json";
//
//		EntityResponse r = new EntityResponse("getPatched", nugget, uriInfo, headers, request);
//		try {
//			Validate.notEmpty(type, "Type may not be empty");
//			Validate.notEmpty(nugget, "Nugget may not be empty");
//
//			List<Entity> schedules = new ArrayList<Entity>();
//			if (!((StringUtils.equalsIgnoreCase(type, "c3hypervisor"))
//					|| (StringUtils.equalsIgnoreCase(type, "c3vm"))
//					|| (StringUtils.equalsIgnoreCase(type, "appservice"))
//					|| (StringUtils.equalsIgnoreCase(type, "project")))) {
//				r.getStatus().setMessage("The selected type is not provided by Reparo.");
//				r.getStatus().setStatusCode(PaasStatus.ERROR);
//			} else {
//				if (StringUtils.equalsIgnoreCase(type, "c3hypervisor")) {
//					Entity schedule = PatchingDao.getPatchedC3Hypervisor(nugget);
//					if (schedule != null) {
//						schedules.add(schedule);
//					}
//				} else if (StringUtils.equalsIgnoreCase(type, "c3vm")) {
//					String cmsUuid = StateServer.getInstance().getVmUuid(nugget);
//					String uuid = cmsUuid.substring(cmsUuid.indexOf("-")+1, cmsUuid.length());
//					Entity instance = getInstanceDetails(uuid);
//					String hvHost = instance.get("host");
//					String hvFqdn = frameFqdn(hvHost);
//					Entity schedule = PatchingDao.getPatchedC3Hypervisor(hvFqdn);
//					if (schedule != null) {
//						schedule.setType("c3vm");
//						schedule.setName(nugget);
//						schedule.set("vm_fqdn", nugget);
//						schedule.set("uuid", uuid);
//						schedule.set("vm_ip", instance.get("ip"));
//						schedule.set("vm_vpc", instance.get("vpc"));
//						schedule.set("vm_state", instance.get("vm_state"));
//						schedule.set("project", instance.get("project"));
//						schedule.set("resourceId", instance.get("resourceId"));
//						schedules.add(schedule);
//					}
//				} else if (StringUtils.equalsIgnoreCase(type, "appservice") || StringUtils.equalsIgnoreCase(type, "project")) {
//					getAppSchedule("completed", type, nugget, schedules);
//				}
//
//				EntityResult entityresult = new EntityResult();
//				if (schedules.size() == 0) {
//					Entity schedule = new Entity(Entity.PATCH_SERVICE, "no_schedule", "Maintenance not completed for: " + nugget);
//					schedules.add(schedule);
//				}
//				entityresult.setResult(schedules);
//				r.setResult(entityresult);
//				r.getStatus().setStatusCode(PaasStatus.OK);
//			}
//		} catch (Exception e) {
//			LOG.ERROR(this, e, "Could not query the maintenance schedule for " + nugget + " " + uriInfo.getPath());
//			return r.finish(output, callback, null, e);
//		}
//
//		return r.finish(output, callback, null);
//	}
	
	/**
	 * Query the completed maintenance details for a HV/VM/ApplicationService/Project from the db.
	 * 
	 * @param type The input type provided by user (Accepted types: c3hypervisor/c3vm/appservice/project)
	 * @param nugget The hostname or nugget provided by user (Ex: test-fqdn.stratus.lvs.ebay.com/test-app:ENVtest123)
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request
	 * @param uriInfo
	 * @param runid Path parameter: runid
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@GET
	@Path("getjobstatus/{runid}")
	@Produces("application/json")
	public Response getRunStatus(
			@PathParam("runid") String runid,
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers, 
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		// Only json result supported
		output = "json";
		
		EntityResponse r = new EntityResponse("getRunStatus", runid, uriInfo, headers, request);
		try {
			Validate.notEmpty(runid, "Run_id may not be empty");
			
			List<Entity> schedules = PatchingDao.getRunHostsStatus(runid);
			
			EntityResult entityresult = new EntityResult();
			if (schedules.size() == 0) {
				Entity schedule = new Entity(Entity.PATCH_SERVICE, "no_hosts", "There are no hosts scheduled with run_id: " + runid);
				schedules.add(schedule);
			}
			entityresult.setResult(schedules);
			r.setResult(entityresult);
			r.getStatus().setStatusCode(PaasStatus.OK);

		} catch (Exception e) {
			LOG.ERROR(this, e, "Could not query the maintenance schedule for run_id: " + runid + " " + uriInfo.getPath());
			return r.finish(output, callback, null, e);
		}

		return r.finish(output, callback, null);
	}
	
	/**
	 * Query all the profiles created by user
	 * 
	 * @param username
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request
	 * @param uriInfo
	 * @param user Path parameter: username
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@GET
	@Path("getallprofiles/{username}")
	@Produces("application/json")
	public Response getAllProfiles(
			@PathParam("username") String user,
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers, 
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		// Only json result supported
		output = "json";
		
		EntityResponse r = new EntityResponse("getAllProfiles", user, uriInfo, headers, request);
		try {
			Validate.notEmpty(user, "User may not be empty");
			
			List<Entity> profiles = PatchingDao.getAllUserProfiles(user);
			
			EntityResult entityresult = new EntityResult();
			if (profiles.size() == 0) {
				Entity profile = new Entity(Entity.PATCH_SERVICE, "no_profiles", "There are no profiles created by: " + user);
				profiles.add(profile);
			}
			entityresult.setResult(profiles);
			r.setResult(entityresult);
			r.getStatus().setStatusCode(PaasStatus.OK);

		} catch (Exception e) {
			LOG.ERROR(this, e, "Could not query the profiles created by: " + user + " " + uriInfo.getPath());
			return r.finish(output, callback, null, e);
		}

		return r.finish(output, callback, null);
	}
	
	/**
	 * Query all the jobs created by user
	 * 
	 * @param username
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request
	 * @param uriInfo
	 * @param user Path parameter: username
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@GET
	@Path("getalljobs/{username}")
	@Produces("application/json")
	public Response getAllJobs(
			@PathParam("username") String user,
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers, 
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		// Only json result supported
		output = "json";
		
		EntityResponse r = new EntityResponse("getAllJobs", user, uriInfo, headers, request);
		try {
			Validate.notEmpty(user, "User may not be empty");
			
			List<Entity> jobs = PatchingDao.getAllUserRuns(user);
			
			EntityResult entityresult = new EntityResult();
			if (jobs.size() == 0) {
				Entity job = new Entity(Entity.PATCH_SERVICE, "no_jobs", "There are no jobs submitted by: " + user);
				jobs.add(job);
			}
			entityresult.setResult(jobs);
			r.setResult(entityresult);
			r.getStatus().setStatusCode(PaasStatus.OK);

		} catch (Exception e) {
			LOG.ERROR(this, e, "Could not query the jobs submitted by: " + user + " " + uriInfo.getPath());
			return r.finish(output, callback, null, e);
		}

		return r.finish(output, callback, null);
	}
	
	/**
	 * Check the list of packages available for upgrade on a host
	 * 
	 * @param fqdn
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request
	 * @param uriInfo
	 * @param host Path parameter: fqdn
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@GET
	@Path("getupgradedetails/{fqdn}")
	@Produces("application/json")
	public Response getAllPackages(
			@PathParam("fqdn") String host,
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers, 
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		// Only json result supported
		output = "json";
		
		EntityResponse r = new EntityResponse("getAllPackages", host, uriInfo, headers, request);
		try {
			Validate.notEmpty(host, "Fqdn may not be empty");
			
			SaltManager salt = SaltManager.getInstance();
			PaasResponse p = new PaasResponse("packageList", host, null, null, null);
			int counter = 0;
			boolean failed = false;
			List<Entity> epkgs = new ArrayList<Entity>();
			do {
				if (counter > 0) {
					Thread.sleep(SaltManager.RETRY_SEC * 1000);
				}
				counter++;
				String sjid = salt.getJobId(host, PaasContext.getProperty("salt.cmd.upgrade.details"));
				if (sjid != null) {
					Thread.sleep(PaasContext.getIntProperty("salt.health.check.delay", 5) * 1000);
					epkgs = salt.checkUpgradeDetails(p, host, sjid);
					if((epkgs.size() == 0) && p.getStatus().getStatusCode() == SaltManager.NORESPONSE) {
						failed = true;
					} else if (epkgs.size() > 0) {
						break;
					}
				} else {
					failed = true;
				}
				if(failed) {
					LOG.INFO(this, "Upgrade details attempt: " + counter + ". No response received from salt job: " + sjid);
				}
			} while (counter<SaltManager.RETRIES && failed);
			
			EntityResult entityresult = new EntityResult();
			if (epkgs.size() == 0) {
				Entity pkg = new Entity(Entity.PATCH_SERVICE, "no_packages", "There are no packages available for upgrade.");
				epkgs.add(pkg);
			}
			entityresult.setResult(epkgs);
			r.setResult(entityresult);
			r.getStatus().setStatusCode(PaasStatus.OK);

		} catch (Exception e) {
			LOG.ERROR(this, e, "Could not query the package list for: " + host + " " + uriInfo.getPath());
			return r.finish(output, callback, null, e);
		}

		return r.finish(output, callback, null);
	}
	
	/**
	 * Query profile details
	 * 
	 * @param profileid
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request
	 * @param uriInfo
	 * @param pid Path parameter: profileid
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@GET
	@Path("getprofiledetails/{profileid}")
	@Produces("application/json")
	public Response getProfileDetails(
			@PathParam("profileid") String pid,
			
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers, 
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		// Only json result supported
		output = "json";
		
		EntityResponse r = new EntityResponse("getProfileInfo", pid, uriInfo, headers, request);
		try {
			Validate.notEmpty(pid, "Profile id may not be empty");
			EntityResult entityresult = new EntityResult();
			
			Entity profile = PatchingDao.getProfileInformation(pid);
			List<Entity> hosts = profile.getChildren("hosts");
			profile.removeChildren("hosts");
			
			entityresult.addMetadata(profile);
			entityresult.setResult(hosts);
			r.setResult(entityresult);
			r.getStatus().setStatusCode(PaasStatus.OK);

		} catch (Exception e) {
			LOG.ERROR(this, e, "Could not query the details with profile id: " + pid + " " + uriInfo.getPath());
			return r.finish(output, callback, null, e);
		}

		return r.finish(output, callback, null);
	}
	
	
//	/**
//	 * Query profile details
//	 *
//	 * @param profileName
//	 * @param output Optional output type: json | html (default)
//	 * @param callback The JSON callback method to be returned with the response object (optional)
//	 * @param headers
//	 * @param request
//	 * @param uriInfo
//	 * @response.representation.200.mediaType application/json
//	 * @return the json status object
//	 */
//	@GET
//	@Path("getProfileDetailsByName/{profileName}")
//	@Produces("application/json")
//	public Response getProfileDetailsByName(
//			@PathParam("profileName") String pname,
//			@QueryParam("output") String output,
//			@QueryParam("callback") String callback,
//			@Context HttpHeaders headers,
//			@Context HttpServletRequest request,
//			@Context UriInfo uriInfo) {
//
//		// Only json result supported
//		output = "json";
//
//		EntityResponse r = new EntityResponse("getProfileInfo", pname, uriInfo, headers, request);
//		try {
//			Validate.notEmpty(pname, "Profile Name may not be empty");
//			EntityResult entityresult = new EntityResult();
//
//			Entity profile = PatchingDao.getProfileInformationByName(pname);
//			List<Entity> hosts = profile.getChildren("hosts");
//			profile.removeChildren("hosts");
//
//			entityresult.addMetadata(profile);
//			entityresult.setResult(hosts);
//			r.setResult(entityresult);
//			r.getStatus().setStatusCode(PaasStatus.OK);
//
//		} catch (Exception e) {
//			LOG.ERROR(this, e, "Could not query the details with profile Name: " + pname + " " + uriInfo.getPath());
//			return r.finish(output, callback, null, e);
//		}
//
//		return r.finish(output, callback, null);
//	}
	
	
	/**
	 * Delete a profile
	 * 
	 * @param profileid
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request
	 * @param uriInfo
	 * @param pid Path parameter: profileid
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@DELETE
	@Path("deleteprofile/{profileid}")
	@Produces("application/json")
	public Response deleteProfile(
			@PathParam("profileid") String pid,
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers, 
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		// Only json result supported
		output = "json";
		
		EntityResponse r = new EntityResponse("deleteProfile", pid, uriInfo, headers, request);
		try {
			Validate.notEmpty(pid, "Profile id may not be empty");
			PatchingDao.deleteProfile(pid);
			r.getStatus().setStatusCode(PaasStatus.OK);

		} catch (Exception e) {
			LOG.ERROR(this, e, "Failed to delete the profile with id: " + pid + " " + uriInfo.getPath());
			return r.finish(output, callback, null, e);
		}

		return r.finish(output, callback, null);
	}
	
	/**
	 * Cancel a patching schedule.
	 *
	 * @param jobid The jobid of the scheduled patching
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
	@Path("canceljob")
	@Produces("application/json")
	public Response cancelJob(
			@FormParam("jobid") String jobid,
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers, 
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		EntityResponse r = new EntityResponse("canceljob", jobid, uriInfo, headers, request);
		try {
			PatchingDao.cancelSchedule(jobid);
			PatchingDao.disableGenericHosts(jobid);
			r.getStatus().setStatusCode(PaasStatus.OK);
			r.getStatus().setMessage("Canceled job_id: " + jobid);
		} catch (Exception e) {
			LOG.ERROR(this, e, "Failed to cancel job: "+ jobid + ". " + uriInfo.getPath());
			return r.finish(output, callback, "/dashboard/patch/createprofile.jsp", e);
		}

		return r.finish(output, callback, "/dashboard/patch/createprofile.jsp");
	}
	
	/**
	 * Query the C3 VM maintenance status from the db.
	 * 
	 * @param type The input type provided by user (Accepted types: uuid/fqdn)
	 * @param value The uuid or fqdn provided by user (Ex: 0daa80de-52g6-4135-abb3-9d346421a9cf/test-fqdn.stratus.lvs.ebay.com)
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
	@Path("C3vmstatus/{type}/{value}")
	@Produces("application/json")
	public Response getC3VmStatus(
			@PathParam("type") String type,
			@PathParam("value") String value, 
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers, 
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		// Only json result supported
		output = "json";
		
		EntityResponse r = new EntityResponse("getPatched", value, uriInfo, headers, request);
		try {
			Validate.notEmpty(type, "Type may not be empty");
			Validate.notEmpty(value, "Value may not be empty");
			String uuid = "";
			
			if (!((StringUtils.equalsIgnoreCase(type, "uuid"))
					|| (StringUtils.equalsIgnoreCase(type, "fqdn")))) {
				r.getStatus().setMessage("The selected type is not supported by Reparo.");
				r.getStatus().setStatusCode(PaasStatus.ERROR);
			} else {
				if (StringUtils.equalsIgnoreCase(type, "fqdn")) {
					String cmsUuid = StateServer.getInstance().getVmUuid(value);
					uuid = cmsUuid.substring(cmsUuid.indexOf("-")+1, cmsUuid.length());
				} else if (StringUtils.equalsIgnoreCase(type, "uuid")) {
					uuid = value;
				}
				Entity instance = getInstanceDetails(uuid);
				String hvHost = instance.get("host");
				String hvFqdn = frameFqdn(hvHost);
				
				Entity schedule = PatchingDao.getHypervisorDetails(hvFqdn);
				if (schedule != null) {
					schedule.setType("c3vm");
					schedule.setName(value);
					schedule.set("uuid", uuid);
					schedule.set("vm_host", instance.get("hostname"));
					schedule.set("vm_ip", instance.get("ip"));
					schedule.set("vm_vpc", instance.get("vpc"));
					schedule.set("project", instance.get("project"));
					schedule.set("resourceId", instance.get("resourceId"));

					if (StringUtils.equals(schedule.get("enabled"), "1") && StringUtils.isBlank(schedule.get("hv_status"))) {
						Entity upcomingSchedule = PatchingDao.getC3HypervisorSchedule(hvFqdn);
						if (upcomingSchedule != null) {
							schedule.set("maintenance_status", "scheduled");
							schedule.set("start_time", upcomingSchedule.get("schedule_start"));
						}
					}
					schedule.remove("enabled");
				} else {
					schedule = new Entity(Entity.PATCH_SERVICE, "c3vm", value);
					schedule.set("maintenance_status", "not_scheduled");
				}
							
				EntityResult entityresult = new EntityResult();
				entityresult.setResult(schedule);
				r.setResult(entityresult);
				r.getStatus().setStatusCode(PaasStatus.OK);
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "Could not query the maintenance schedule for " + value + " " + uriInfo.getPath());
			return r.finish(output, callback, null, e);
		}

		return r.finish(output, callback, null);
	}
	
	/**
	 * Get the current EBOSS versions.
	 * 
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
	@Path("eboss")
	@Produces("application/json")
	public Response getCurrentEboss(
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers, 
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		// Only json result supported
		output = "json";
		EntityResponse r = new EntityResponse("currentEboss", "eboss", uriInfo, headers, request);
		try {
			List<Entity> versions = new ArrayList<Entity>();
			List<String> oss = PaasContext.getListProperty("patching.eboss.available.os");
			for (String os : oss) {
				Entity version = new Entity(Entity.PATCH_SERVICE, "eboss", os);
				version.set("os", os);
				version.set("kernel", PaasContext.getProperty("patching.eboss." + os + ".kernel"));
				version.set("ebossRelease", PaasContext.getProperty("patching.eboss." + os + ".release"));
				versions.add(version);
			}
			
			EntityResult entityresult = new EntityResult();
			entityresult.setResult(versions);
			r.setResult(entityresult);
			r.getStatus().setStatusCode(PaasStatus.OK);
			
		} catch (Exception e) {
			LOG.ERROR(this, e, "Could not query the current eboss versions" + " " + uriInfo.getPath());
			return r.finish(output, callback, null, e);
		}

		return r.finish(output, callback, null);
	}
	
	public Entity getInstanceDetails(String uuid) throws Exception {
		List<String> azs = PaasContext.getListProperty("job.patch.instances.azs");
		Entity instance = null;
		for (String az : azs) {
			instance = PatchingDao.getInstance(az, uuid);
			if(instance != null) {
				return instance;
			}
		}
		return instance;
	}
	
	public static String frameFqdn(String host) {
		if(host.startsWith("lv")) {
			return host + ".stratus.lvs.ebay.com";
		} else if (host.startsWith("sl")) {
			return host + ".stratus.slc.ebay.com";
		} else if (host.startsWith("rn")) {
			return host + ".stratus.rno.ebay.com";
		} else if (host.startsWith("phx") || host.startsWith("chd") || host.startsWith("chx")) {
			return host + ".stratus.phx.ebay.com";
		}
		return null;
	}
	
	public static void getAppSchedule(String status, String type, String nugget, List<Entity> schedules) throws Exception {
		List<String> azs = PaasContext.getListProperty("job.patch.instances.azs");
		List<Entity> instances = new ArrayList<Entity>();
		for (String az : azs) {
			PatchingDao.getAppInstances(type, az, nugget, instances);
		}
		for (Entity instance : instances) {
			try {
				String hvHost = instance.get("hv_host");
				String hvFqdn = frameFqdn(hvHost);
				Entity schedule = null;
				if(StringUtils.equalsIgnoreCase(status, "scheduled")) {
					schedule = PatchingDao.getC3HypervisorSchedule(hvFqdn);
				}else if(StringUtils.equalsIgnoreCase(status, "completed")) {
					schedule = PatchingDao.getPatchedC3Hypervisor(hvFqdn);
				}
				if (schedule != null) {
					schedule.setType("appsvc");
					schedule.setName(instance.get("vm_host"));
					schedule.set("vm_host", instance.get("vm_host"));
					schedule.set("vm_ip", instance.get("vm_ip"));
					schedule.set("vm_vpc", instance.get("vm_vpc"));
					schedule.set("vm_state", instance.get("vm_state"));
					schedule.set("project", instance.get("project"));
					schedule.set("resourceId", instance.get("resourceId"));
					schedules.add(schedule);
				} else {
					continue;
				}
			} catch (Exception e) {
				LOG.ERROR(Patch.class, e, "Exception while retrieving schedule for HV: " + instance.get("hv_host"));
				continue;
			}
		}
	}
	
	public HashMap<String, HashMap<String, HashMap<String, HashMap<String, String>>>> getMaxDownVms(
			HashMap<String, HashMap<String, String>> vms,
			HashMap<String, HashMap<String, HashMap<String, HashMap<String, String>>>> rules,
			HashMap<String, HashMap<String, HashMap<String, HashMap<String, String>>>> maxDownVms) {

		HashMap<String, HashMap<String, HashMap<String, HashMap<String, String>>>> ruleValueCount = new HashMap<String, HashMap<String, HashMap<String, HashMap<String, String>>>>();
		for (Map.Entry<String, HashMap<String, String>> entry : vms.entrySet()) {
			String key = entry.getKey();
			HashMap<String, String> valueMap = entry.getValue();

			if (StringUtils.equalsIgnoreCase(valueMap.get("vm_state"), "active")) {
				String type = valueMap.get("rule_type");
				String attribute = valueMap.get("rule_attribute");
				String value = valueMap.get("rule_value");
				String project = valueMap.get("project_name");

				HashMap<String, HashMap<String, HashMap<String, String>>> attributes;
				HashMap<String, HashMap<String, String>> values;
				HashMap<String, String> details;

				if (ruleValueCount.containsKey(type)) {
					attributes = ruleValueCount.get(type);
				} else {
					attributes = new HashMap<String, HashMap<String, HashMap<String, String>>>();
				}
				if (attributes.containsKey(attribute)) {
					values = attributes.get(attribute);
				} else {
					values = new HashMap<String, HashMap<String, String>>();
				}
				if (values.containsKey(value)) {
					details = values.get(value);
					int count = Integer.parseInt(details.get("count"));
					details.put("count", String.valueOf(count++));
				} else {
					details = new HashMap<String, String>();
					details.put("count", "1");
					details.put("project", project);
				}

				values.put(value, details);
				attributes.put(attribute, values);
				ruleValueCount.put(type, attributes);
			}
		}

		for (String type : ruleValueCount.keySet()) {
			for (String attribute : ruleValueCount.get(type).keySet()) {
				String default_max_vms = String.valueOf(1);
				String default_wait_time = String.valueOf(0);
				String wait_time = String.valueOf(0);
				String max_vms = String.valueOf(1);
				String default_max_type = "number";
				if (rules.get(type).get(attribute).containsKey("default")) {
					default_wait_time = rules.get(type).get(attribute).get("default").get("wait_time");
					default_max_vms = rules.get(type).get(attribute).get("default").get("max_vms");
					if (default_max_vms.contains("%")) {
						default_max_vms = default_max_vms.replace("%", "");
						default_max_type = "percentage";
					}
				}
				for (String value : ruleValueCount.get(type).get(attribute).keySet()) {
					int total_vms = 0;
 					String project = null;
 					try {
 						total_vms = Integer.parseInt(ruleValueCount.get(type).get(attribute).get(value).get("count"));
 						project = ruleValueCount.get(type).get(attribute).get(value).get("project");
 					} catch(Exception e) {
 						LOG.INFO(this, "type: " + type + " attribute: " + attribute + " value: " + value);
 						continue;
 					}
					if (StringUtils.equals(default_max_type, "percentage")) {
						max_vms = String.valueOf((int) Integer.parseInt(default_max_vms) * total_vms / 100);
						if (StringUtils.equals(max_vms, "0")) {
							max_vms = "1";
						}
					} else {
						max_vms = default_max_vms;
					}
					wait_time = default_wait_time;

					if (rules.get(type).get(attribute).containsKey(value)) {
						max_vms = rules.get(type).get(attribute).get(value).get("max_vms");
						wait_time = rules.get(type).get(attribute).get(value).get("wait_time");
					}
					if (rules.get("Project/ApplicationService").get("project").containsKey(project)) {
						max_vms = rules.get("Project/ApplicationService").get("project").get(project).get("max_vms");
						wait_time = rules.get("Project/ApplicationService").get("project").get(project).get("wait_time");
						type = "cms";
						attribute = "resourceId";
					}

					HashMap<String, HashMap<String, HashMap<String, String>>> attributes;
					HashMap<String, HashMap<String, String>> values;
					HashMap<String, String> details = new HashMap<String, String>();

					if (maxDownVms.containsKey(type)) {
						attributes = maxDownVms.get(type);
					} else {
						attributes = new HashMap<String, HashMap<String, HashMap<String, String>>>();
					}
					if (attributes.containsKey(attribute)) {
						values = attributes.get(attribute);
					} else {
						values = new HashMap<String, HashMap<String, String>>();
					}
					details.put("max", max_vms);
					details.put("wait_time", wait_time);

					values.put(value, details);
					attributes.put(attribute, values);
					maxDownVms.put(type, attributes);
				}
			}
		}
		return maxDownVms;
	}
	
	public List<String> getGroupVms(Map<Integer, List<String>> groups, int group, HashMap<String, HashMap<String, HashMap<String, String>>> hvsVms) {
		List<String> groupVms = new ArrayList<String>();
		for (String hv : groups.get(group)) {
			if (StringUtils.isBlank(hv)) {
				continue;
			}
			for (String uuid : hvsVms.get(hv).keySet()) {
				groupVms.add(uuid);
			}
		}
		return groupVms;
	}

	public boolean isWaitTimeOk(HashMap<String, String> vmsWithWaitTime, Map<Integer, List<String>> groups, int group,
			HashMap<String, HashMap<String, HashMap<String, String>>> hvsVms, HashMap<String, HashMap<String, String>> vms) {
		
		boolean isCorrectGroup = true;
		for (String vm : vmsWithWaitTime.keySet()) {
			String waitTime = vmsWithWaitTime.get(vm);
			int minGroupDistance = (int) Integer.parseInt(waitTime) / PaasContext.getIntProperty("patching.schedule.interval.min", 30);
			int startGroup = group - minGroupDistance;
			int endGroup = group + minGroupDistance;
			if (startGroup < 1) {
				startGroup = 1;
			}
			for (int gcheck = startGroup; gcheck < endGroup; gcheck++) {
				List<String> hvs = groups.get(gcheck);
				if(hvs != null && hvs.size() > 0) {
					for (String hv : hvs) {
						if (StringUtils.isBlank(hv)) {
							continue;
						}
						for (String hvm : hvsVms.get(hv).keySet()) {
							if (StringUtils.equals(vms.get(vm).get("rule_type"), vms.get(hvm).get("rule_type"))
									&& StringUtils.equals(vms.get(vm).get("rule_attribute"), vms.get(hvm).get("rule_attribute"))
									&& StringUtils.equals(vms.get(vm).get("rule_value"), vms.get(hvm).get("rule_value"))) {
								isCorrectGroup = false;
								return isCorrectGroup;
							}
						}
					}
				}
			}
		}
		return isCorrectGroup;
	}
	
//	@GET
//	@Path("c3hypervisor")
//	@Produces("application/json")
//	public Response techrefreshVMs(
//			@QueryParam("output") String output,
//			@QueryParam("az") String az,
//			@QueryParam("batchSize") int batchSize,
//			@QueryParam("size") int size,
//			@QueryParam("poolThreshold") double threshold,
//			@Context HttpHeaders headers,
//			@Context HttpServletRequest request,
//			@Context UriInfo uriInfo)
//	{
//		if (batchSize==0){
//			batchSize=500;
//		}
//
//		if (threshold==0){
//			threshold=10;
//		}
//
//		if(size==0){
//			size=5000;
//		}
//
//		if (az==null){
//			az="lvs02";
//		}
//
//
//		PatchScheduler patchScheduler=new PatchScheduler(az,size,batchSize,threshold,true);
//		EntityResponse r = new EntityResponse("patches","patchs", uriInfo, headers, request);
//		String opage = "/dashboard/patch/c3hypervisors.jsp";
//		try{
//
//			EntityResult er = new EntityResult();
//			Entity e = new Entity("metrics", null, null);
//			//parameter information
//			e.set("az", az);
//			e.set("batchSize", Integer.toString(batchSize));
//			e.set("threshold", Double.toString(threshold));
//
//			er.setMetadata(e);
//
//			r.setResult(er);
//
//			List<PatchBatch> batches=patchScheduler.calC3HypervisorBatch();
//			request.setAttribute("batches", batches);
//
//
//
//			r.getStatus().setStatusCode(PaasStatus.OK);
//			return r.finish(output, null, opage);
//		} catch (Exception e) {
//			LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
//			return r.finish(output, null, opage, e);
//		}
//	}
}

