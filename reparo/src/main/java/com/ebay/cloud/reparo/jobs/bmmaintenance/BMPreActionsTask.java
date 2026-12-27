package com.ebay.cloud.reparo.jobs.bmmaintenance;

import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.bm.management.GetPodPerfromResponse;
import com.ebay.cloud.reparo.bm.management.PerformResponse;
import com.ebay.cloud.reparo.bm.management.tess.TessGetPodRequest;
import com.ebay.cloud.reparo.bm.management.tess.TessSetMaintenanceWindowRequest;
import com.ebay.cloud.reparo.cms.CMSUpdate;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.patchc3hypervisor.PatchingDao;
import com.ebay.cloud.reparo.lbms.LbmsManager;
import com.ebay.cloud.reparo.proctor.ProctorManager;
import com.ebay.cloud.reparo.salt.SaltManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServerApp;
import com.ebay.cloud.reparo.stateserver.StateUpdate;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.DiscoveryUtil;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.reflect.TypeToken;

import net.sf.json.JSONObject;

public class BMPreActionsTask {

	private static final RollingTimer Task = RollingTimer.getTimer("JobsManager.BMPreActions", "Move host to SACHECK and disable in LB.");

	public static Entity describe() {
		return DescribeUtils.describeStage("BMPreActionsTask", Entity.CMS_SERVICE, "Move host to SACHECK and disable in LB.");
	}

	public boolean execute(JobContext ctx) throws Exception {

		RollingTimer rt = Task.copy();
		final JSONObject jsonInput = ctx.getJsonInput();
		final JSONObject jsonResult = ctx.getJsonResult();
		
		try {
			rt.start();
			String target = jsonInput.getString(JobConstants.NODE_SERVER);
			String assetid = jsonInput.getString(JobConstants.ASSET);
			String rackid = jsonInput.getString(JobConstants.RACKID);
			String rr = jsonInput.getString(JobConstants.RESERVED_RESOURCE);
			String maintId = jsonInput.getString(JobConstants.MAINTENANCE_ID);
			
			jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_BM_PRE_ACTIONS);
			ctx.setResult(jsonResult);

			// get host info
			String ip = null;
			String adminStatus = null;
			String type = null;
			Entity host = StateServer.getInstance().getHostInfo(target);
			if (host != null) {				
				ip = host.get("ipaddress");
				adminStatus = host.get("adminstatus");
				type = host.get("type");
			} else {
				ctx.changeJobData(JobStatusEnum.EXECUTING, "Host not found in CMS.");
				return false;
			}
			
			//ping check
			boolean pingable = NetworkUtil.ping(ip, 2);
			if (!pingable) {
				ctx.changeJobData(JobStatusEnum.EXECUTING, "Host is not pingable.");
				if (StringUtils.equals(maintId, "4") || StringUtils.equals(maintId, "5") || StringUtils.equals(maintId, "10")) {
					jsonResult.put(JobConstants.JOB_COMPLETE, true);
					ctx.setResult(jsonResult);
					return true;
				}
				return false;
			}
			
			//record host details in DB
			String nodeid = MafDao.getNodeId(target);
			String cr = MafDao.maintCr(assetid);
			Entity job = MafDao.getJobByAsset(assetid);
			String jobowner = job.get("owner");
			String jobname = job.get("name");
			if (!jobowner.endsWith("@ebay.com")) {
				jobowner = jobowner + "@ebay.com";
			}
			PatchingDao.addHostDetails(nodeid, target, ip, type, adminStatus, String.valueOf(pingable), null, "inprogress");
			
			//set tess proactive maintenance annotation
			String owner = null;
			if (jsonResult.containsKey(JobConstants.OVERWRITE_OWNER)) {
				owner = jsonResult.getString(JobConstants.OVERWRITE_OWNER);
			}
			if (StringUtils.equalsIgnoreCase(owner, StateConstants.MANAGEDBY_Tess) && !StringUtils.equalsIgnoreCase(rr, "RR-Zoom")) {
				String duration = MafDao.maintDuration(assetid);
				TessSetMaintenanceWindowRequest setMWRequest = new TessSetMaintenanceWindowRequest(assetid, Integer.parseInt(duration) + 600);
				PerformResponse resp = setMWRequest.perform(3, 10);
				if (resp.getStatus()) {
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Set tess-proactive-maintenance annotation successfully");
				} else {
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Failed to set tess-proactive-maintenance annotation");
					LOG.ERROR(this, "Failed to set tess-proactive-maintenance annotation for " + assetid + ", response: " + resp.getResult());
				}
				
				//get Cassini pods if any
				if (StringUtils.equalsIgnoreCase(rr, "RR-Cassini")) {
					//----Record pods admin status from CMS before maintenance
					HashMap<String, String> podAdminStatusMap = new HashMap<String, String>();
					HashMap<String, String> podFqdnMap = new HashMap<String, String>();
					List<Entity> virtualMachines = StateServer.getInstance().virtualMachinesOnServer(target, StateServer.SOURCE.DEFAULT).getResult();
					for (Entity vm : virtualMachines) {
						String podip = DiscoveryUtil.getIP(vm);
						String podfqdn = vm.contains(StateConstants.FQDN) ? vm.get(StateConstants.FQDN) : vm.get(StateConstants.HOSTNAME);
						podFqdnMap.put(podip, podfqdn);
						String status = vm.get(StateConstants.ADMINSTATUS);
						podAdminStatusMap.put(podip, status);
					}
					//get pods from Tess api
					List<String> epods = new ArrayList<String>();
					TessGetPodRequest request = new TessGetPodRequest(assetid);
					GetPodPerfromResponse resp1 = (GetPodPerfromResponse)request.perform();
					if (resp1.getStatus()) {
						JsonObject res = resp1.getGsonResult();
						JsonArray pods = res.getAsJsonArray("response");
						if (pods.size() > 0) {
							for (int i=0; i < pods.size(); i++) {
								try {
									JsonObject pod = pods.get(i).getAsJsonObject();
									JsonObject podMetadata = pod.getAsJsonObject("metadata");
									String namespace = podMetadata.get("namespace").getAsString();
									if (StringUtils.equalsIgnoreCase(namespace, "cassini-system")) {
										JsonObject status = pod.getAsJsonObject("status");
										String phase = status.get("phase").getAsString();
										if (StringUtils.equalsIgnoreCase(phase, "Running")) {
											String podip = status.get("podIP").getAsString();
											epods.add(podip);
										}
									} else {
										continue;
									}
								} catch (Exception e) {
									LOG.ERROR(this, e, "Exception occurred while fetching one of the pods details for " + assetid);
									continue;
								}
							}
						}
					} else {
						LOG.INFO(this, "TessGetPods api failed, response: " + resp1.getResult());
					}
					if (epods.size() > 0) {
						List<String> modified = new ArrayList<String>();
						for (String pip : epods) {
							if (podAdminStatusMap.containsKey(pip) && StringUtils.equals("NORMAL", podAdminStatusMap.get(pip))) {
								StateUpdate.setAdminstatus(pip, "SACHECK", ctx.getJobStateData().getOwner(), "BM maintenance in progress");
								ctx.changeJobData(JobStatusEnum.EXECUTING, "Changed admin status in CMS to SACHECK for: " + pip);
								modified.add(pip);
								String notes = "Chassis maintenance in progress - " + cr + ", __NO_ACTION__";
								CMSUpdate.setAdminNotes(pip, notes, ctx.getJobStateData().getOwner(), "BM maintenance in progress");
								//------stop cassini application-------
								Thread.sleep(PaasContext.getIntProperty("salt.cassini.stop.delay", 60) * 1000);
								cassiniStop(podFqdnMap.get(pip), ctx);
							}
						}
						if (modified.size() > 0) {
							//add to jsonresult to reuse in BM_POST_ACTIONS
							jsonResult.put(JobConstants.CASSINI_PODS, modified);
							Gson gson = new Gson();
							Type hmType = new TypeToken<HashMap<String, String>>(){}.getType();
							String fqdnJson = gson.toJson(podFqdnMap, hmType);
				        		jsonResult.put(JobConstants.PODFQDN_MAP, fqdnJson);
							ctx.setResult(jsonResult);
						}
					} else {
						ctx.changeJobData(JobStatusEnum.EXECUTING, "No Cassini pods found to change admin status");
					}
					
				}
				
			} else {
				if (StringUtils.equalsIgnoreCase(rr, "RR-Zoom")) {
					
					String endpoint = StateServer.getInstance().getZstoreEndpoint(target);
					if (StringUtils.isBlank(endpoint)) {
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Endpoint not specified in CMS for: " + target + ". Failed to trigger Zoom take_server_out_of_traffic "
								+ "api. Please contact DL-eBay-zstore-oncall-alerts@ebay.com to arrange downtime.");
						jsonResult.put(JobConstants.REASON, FaultReport.FAULT.ZSTORE.toString());
						ctx.setResult(jsonResult);
						return false;
					} else {
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Endpoint found from CMS: " + endpoint);
					}
					jsonResult.put(JobConstants.ENDPOINT, endpoint);
					ctx.setResult(jsonResult);
					
					//take server out of traffic
					ProctorManager pm = ProctorManager.getInstance();
					int counter = 0;
					boolean failed = false;
					String jobid = null;
					do {
						if (counter > 0) {
							Thread.sleep(5000);
						}
						counter++;
						Entity ze = pm.callZoomOutOfTraffic(endpoint, target, cr + " - " + jobname + " started", jobowner);
						if (ze.contains("zjobid")) {
							jobid = ze.get("zjobid");
						}
						if (jobid != null) {
							ctx.changeJobData(JobStatusEnum.EXECUTING, "Zoom take_server_out_of_traffic api returned jobid: " + jobid);
							break;
						} else {
							if (ze.contains("errormsg")) {
								String error = ze.get("errormsg");
								ctx.changeJobData(JobStatusEnum.EXECUTING, "Zoom take_server_out_of_traffic api returned unexpected response: " + error);
								break;
							} else {
								failed = true;
							}
						}
						if(failed) {
							ctx.changeJobData(JobStatusEnum.EXECUTING, "Attempt: " + counter + ". No response received from Zoom take_server_out_of_traffic api");
						}
					} while (counter<ProctorManager.ZRETRIES && failed);
					
					if (jobid == null) {
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Failed to take the server out of traffic, please contact DL-eBay-zstore-oncall-alerts@ebay.com to arrange downtime.");
						jsonResult.put(JobConstants.REASON, FaultReport.FAULT.ZSTORE.toString());
						ctx.setResult(jsonResult);
						return false;
					}
					
					//poll jobid status until value is pending_out -> out_of_traffic for 30 mins
					long wait = System.currentTimeMillis();
					long maxwait = wait + (PaasContext.getIntProperty("zoom.job.delay", 1800) * 1000);
					boolean success = false;
					String status = null;
					while (wait <= maxwait) {
						status = pm.getZoomJobStatus(endpoint, jobid);
						if(StringUtils.equalsIgnoreCase(status, "OUT_OF_TRAFFIC")) {
							ctx.changeJobData(JobStatusEnum.EXECUTING, "Verified that the server is out of traffic.");
							success = true;
							break;
						} else {
							LOG.INFO(this, "Server status: " + status);
							Thread.sleep(60000);
							wait = System.currentTimeMillis();
						}
					}
					if (!success) {
						//PENDING_OUT - add email to zoom team later
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Timeout waiting for server status change. Status: " + status + 
								". Please contact DL-eBay-zstore-oncall-alerts@ebay.com.");
						jsonResult.put(JobConstants.REASON, FaultReport.FAULT.ZSTORE.toString());
						ctx.setResult(jsonResult);
						return false;
					}
				}
				
				// --------CMS write SACHECK for all RRs--------
				if (StringUtils.equals("NORMAL", adminStatus)) {
					StateUpdate.setAdminstatus(ip, "SACHECK", ctx.getJobStateData().getOwner(), "BM maintenance in progress");
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Changed admin status in CMS to SACHECK for: " + ip);
					jsonResult.put(JobConstants.ADMINSTATUS, true);
					ctx.setResult(jsonResult);
					if (StringUtils.equalsIgnoreCase(rr, "RR-Cassini")) {
						String notes = "Chassis maintenance in progress - " + cr + ", __NO_ACTION__";
						CMSUpdate.setAdminNotes(ip, notes, ctx.getJobStateData().getOwner(), "BM maintenance in progress");
						//------stop cassini application-------
						Thread.sleep(PaasContext.getIntProperty("salt.cassini.stop.delay", 60) * 1000);
						cassiniStop(target, ctx);
					}
				}
			}
			
			// disable in LB
			if (StateServer.getInstance().hasLbMembers(ip)) {
				try {
					HashMap<String, HashMap<String, String>> lbMemMap = new HashMap<String, HashMap<String, String>>();
					StateServerApp stateApp = StateServer.getInstance().getStateServerApp();
					
					Entity emem = stateApp.lbMemberInfo(ip);
					HashMap<String, String> ps;
					List<Entity> members = emem.getChildren("members");
					for (Entity member : members) {
						String service = member.get("label");
						Entity pools = stateApp.lbPool(service);
						List<Entity> epools = pools.getChildren("pools");
						for (Entity epool : epools) {
							String pool = epool.get("poolname");
							Entity lbs = stateApp.lbService(service,pool);
							String lb = lbs.get("fqdn");
							if (StateServer.getInstance().isLbaasLb(lb)) {
								LOG.INFO(this, "Encountered an LBaaS LB for host: " + ip + ", LBMemberOf: " + service + ", LBPool: " + pool + ", LB: " + lb);
								continue;
							}
							if (lbMemMap.containsKey(lb)) {
								ps = lbMemMap.get(lb);
							} else {
								ps = new HashMap<String, String>();
							}
							ps.put(pool, service);
							lbMemMap.put(lb, ps);
						}
					}
					
					HashMap<String, String> dbLbRecord = new HashMap<String, String>();
					for (Map.Entry<String, HashMap<String,String>> lbEntry : lbMemMap.entrySet()) {
						String elb = lbEntry.getKey();
						HashMap<String, String> eps = lbEntry.getValue();
						HashMap<String, HashMap<String, String>> poolServices = LbmsManager.getInstance().getLBStatusV2(elb);
						StringBuffer pslist = new StringBuffer();
						for (Map.Entry<String, String> entry : eps.entrySet()) {
							String poolName = entry.getKey();
							String serviceName = entry.getValue();
							String enabled = poolServices.get(poolName).get(serviceName);
							pslist.append(poolName).append("/").append(serviceName).append("/").append(enabled).append("&");
						}
						String psliststr = pslist.toString().substring(0, pslist.toString().length() - 1);
						dbLbRecord.put(elb, psliststr);
					}
					LOG.INFO(this, "dbLbRecord map: " + dbLbRecord.toString());
					if (dbLbRecord.size() > 0) {
						PatchingDao.updateLbStatusForHosts(nodeid, dbLbRecord.toString());
					}
					
					//disable in LB
					Entity lbms = PatchingDao.getHostLbStatus(nodeid);
					String pslist = lbms.get("pslist");
					if(StringUtils.isNotBlank(pslist)) {
						String epslist = pslist.substring(1, pslist.length() - 1);
						for (String elb : epslist.split("[\\s,]+")) {
							String[] lbmem = elb.split("=");
							String lb = lbmem[0];
							String[] mem = lbmem[1].split("&");
							HashMap<String, String> poolServiceMap = new HashMap<String, String>();
							for (String s1 : mem) {
								String[] arr = s1.split("/");
								String pool = arr[0];
								String service = arr[1];
								String enabled = arr[2];
								if (StringUtils.equals(enabled, "true")) {
									poolServiceMap.put(pool, service);
								}
							}
							if (poolServiceMap.size() > 0) {
								boolean set = LbmsManager.getInstance().setLBStatusV2(lb, poolServiceMap, false);
								if (!set) {
									ctx.changeJobData(JobStatusEnum.EXECUTING, "Failed to disable host: " + ip + " in LB: " + lb);
								} else {
									ctx.changeJobData(JobStatusEnum.EXECUTING, "Disabled host: " + ip + "  in LB: " + lb);
									jsonResult.put(JobConstants.LBSTATUS, true);
									ctx.setResult(jsonResult);
								}
							}
							
						}
					}
				} catch (Exception e) {
					LOG.ERROR(this, e, "Failed retrieving LB info for host: " + ip);
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Failed retrieving LB info for host: " + ip);
				}
			}
			return true;
			
		} catch (Exception ex) {
			String status = "Failed to execute pre-maintenance actions";
			LOG.ERROR(this, ex, "Failed to execute pre-maintenance actions: " + ex.getMessage());
			jsonResult.put(JobConstants.REASON, FaultReport.FAULT.CMS.toString());
			jsonResult.put(JobConstants.RESCHEDULE_REASON, "Exception while executing pre-maintenance actions");
			ctx.setResult(jsonResult);
			ctx.changeJobData(JobStatusEnum.EXECUTING, status);
			return false;
		} finally {
			rt.stop();
		}
	}
	
	private void cassiniStop(String target, JobContext ctx) throws Exception {
		int count = 0;
		boolean fail = false;
		SaltManager salt = SaltManager.getInstance();
		do {
			if (count > 0) {
				Thread.sleep(SaltManager.RETRY_SEC * 1000);
			}
			count++;
			String jid = salt.getJobId(target, PaasContext.getProperty("salt.cmd.cassini.stop"));
			if (jid != null) {
				ctx.changeJobData(JobStatusEnum.EXECUTING, "Cassini application stop returned jobid: " + jid);
				Thread.sleep(PaasContext.getIntProperty("salt.cassini.stop.delay", 60) * 1000);
				break;
			} else {
				fail = true;
			}
			if (fail) {
				ctx.changeJobData(JobStatusEnum.EXECUTING, "Cassini application stop attempt: " + count + ". No jobid returned from salt.");
			}
		} while (count < SaltManager.BM_SHUTDOWN_RETRIES && fail);
	}

}
