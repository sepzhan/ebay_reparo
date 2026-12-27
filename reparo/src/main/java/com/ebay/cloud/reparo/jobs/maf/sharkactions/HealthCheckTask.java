package com.ebay.cloud.reparo.jobs.maf.sharkactions;

import java.lang.reflect.Type;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;

import org.apache.commons.codec.binary.Base64;
import org.apache.commons.lang.StringUtils;
import com.ebay.cloud.reparo.api.MAF;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.bm.management.GetPodPerfromResponse;
import com.ebay.cloud.reparo.bm.management.PerformResponse;
import com.ebay.cloud.reparo.bm.management.tess.ExpiringTMEndpointCache;
import com.ebay.cloud.reparo.bm.management.tess.TessClusterInfoDBAccess;
import com.ebay.cloud.reparo.bm.management.tess.TessComputeNode;
import com.ebay.cloud.reparo.bm.management.tess.TessGetAdbListRequest;
import com.ebay.cloud.reparo.bm.management.tess.TessGetAdbStatusRequest;
import com.ebay.cloud.reparo.bm.management.tess.TessGetMetadataRequest;
import com.ebay.cloud.reparo.bm.management.tess.TessGetPodRequest;
import com.ebay.cloud.reparo.bm.management.tess.TessGetSecretRequest;
import com.ebay.cloud.reparo.bm.management.tess.TessGetAdbListRequest.ADB_ENV;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.delos.DelosManager;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.heatmap.util.HeatMapUtil;
import com.ebay.cloud.reparo.jobs.EmailNotify;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.bmmaintenance.MafDao;
import com.ebay.cloud.reparo.jobs.cronjobs.VendorDoneSharkJob;
import com.ebay.cloud.reparo.proctor.ProctorManager;
import com.ebay.cloud.reparo.salt.SaltManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.snow.SnowClient;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.reflect.TypeToken;

import net.sf.json.JSONObject;
import net.sf.json.JSONArray;

public class HealthCheckTask {

	private static final RollingTimer Task = RollingTimer.getTimer("JobsManager.HealthCheckTask",
			"Execute MAF Pre-Maintenance HealthCheckTask");
	private static final String IRT_EMAIL = "DL-eBay-IRT@ebay.com";

	private static String getAutoCancelBcc() {
		String configuredBcc = PaasContext.getProperty("ctx.mail.maf.notify.to");
		for (String recipient : StringUtils.defaultString(configuredBcc).split(",")) {
			if (StringUtils.equalsIgnoreCase(StringUtils.trim(recipient), IRT_EMAIL)) {
				return configuredBcc;
			}
		}
		return StringUtils.isBlank(configuredBcc) ? IRT_EMAIL : configuredBcc + "," + IRT_EMAIL;
	}

	public static Entity describe() {
		return DescribeUtils.describeStage("HealthCheckTask", Entity.SALT_SERVICE, "Execute MAF Pre-Maintenance HealthCheckTask.");
	}

	public boolean execute(JobContext ctx) throws Exception {
		RollingTimer rt = Task.copy();
		JSONObject jsonResult = ctx.getJsonResult();
		final JSONObject jsonInput = ctx.getJsonInput();
		final String autoCancelBcc = getAutoCancelBcc();
		
		try {
			rt.start();
			jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_CHECK_BM_HEALTH);
			jsonResult.put(JobConstants.ID, jsonInput.getString(JobConstants.ID));
			ctx.setResult(jsonResult);
			List<Entity> pregroups = null;
			
			List<String> cassiniJobs = MafDao.getRRScheduled("RR-Cassini");
			List<String> zoomJobs = MafDao.getRRScheduled("RR-Zoom");
			List<Entity> hadoopJobs = MafDao.getHadoopScheduled();
			List<String> tessJobs = MafDao.getDrainedTessScheduled();
			List<String> allTMJobs = MafDao.getAllScheduled("15", "20");
			List<String> tessndJobs = MafDao.getNoDrainTessScheduled("0", "10", false);
			List<String> jobsWithNudataNodes = MafDao.getNoDrainTessScheduled("25", "30", false); //markdown regardless of shutdown option
			List<String> jobsWithMysqlPods = MafDao.getNoDrainTessScheduled("0", "240", false); //DB switchover 4h ahead with one retry after 1h
			HashMap<String, String> nudataJobs = MafDao.getNudataMarkdownJobs();
			List<String> allJobs = MafDao.getAllScheduled("115", "120");
			
			//check cassini health 10m ahead
			if (cassiniJobs.size() > 0) {
				HashMap<String, List<String>> poolfqdns = new HashMap<String, List<String>>();
				HashMap<String, String> poolhealth = new HashMap<String, String>();
				List<Entity> assetPool = new ArrayList<Entity>();
				List<String> skipPools = new ArrayList<String>();
				for (String jobid : cassiniJobs) {
					List<String> assets = MafDao.getLiveAssetsOfRR(jobid, "Baremetal", "RR-Cassini");
					String pools = MafDao.getPoolsToSkipByJob(jobid);
					if (StringUtils.isNotBlank(pools)) {
						for (String pool : pools.split("[\\s,]+")) {
							skipPools.add(pool);
						}
					}
					for (String assetid : assets) {
						String rack = StateServer.getInstance().getRack(assetid, SOURCE.DEFAULT);
						EntityResult result = StateServer.getInstance().asset(rack, assetid, StateServer.SOURCE.DEFAULT);
						Entity asset = result.getSingle();
						String owner = asset.get(StateConstants.OWNER);
						Entity instance = null;
						Entity si = null;
						String sinst = null;
						String app = null;
						EntityResult instanceRes = null;
						if (StringUtils.equalsIgnoreCase(owner, StateConstants.MANAGEDBY_Tess)) {
							instanceRes = StateServer.getInstance().getCompute(assetid, true);
						} else {
							instanceRes = StateServer.getInstance().getCompute(assetid, false);
						}
						if (instanceRes != null && instanceRes.getTotalNum() == 1) {
							instance = instanceRes.getFirst();
						}
						if (instance != null) {
							EntityResult res = null;
							if (StringUtils.equalsIgnoreCase(owner, StateConstants.MANAGEDBY_Tess)) {
								res = StateServer.getInstance().getServiceInstance(assetid, true);
							} else {
								res = StateServer.getInstance().getServiceInstance(assetid, false);
							}
							if (res != null && res.getTotalNum() == 1) {
								si = res.getFirst();
								sinst = si.get("odbMoName");
								app = si.get("appServiceId");
								
								Entity easset = new Entity(Entity.MAF_SERVICE, "dbrecord", assetid);
								easset.set("assetid", assetid);
								easset.set("jobid", jobid);
								easset.set("app", app);
								assetPool.add(easset);
								
								if (poolfqdns.containsKey(app)) {
									List<String> pfqdns = poolfqdns.get(app);
									pfqdns.add(instance.get("label"));
									poolfqdns.put(app, pfqdns);
								} else {
									List<String> pfqdns = new ArrayList<String>();
									pfqdns.add(instance.get("label"));
									poolfqdns.put(app, pfqdns);
								}
							}
						}
					}
				}
				
				for (Map.Entry<String, List<String>> entry : poolfqdns.entrySet()) {
					String pool = entry.getKey();
					if (skipPools.contains(pool)) {
						LOG.INFO(this, "Skipped health check for pool: " + pool);
						continue;
					} else {
						List<String> vms = entry.getValue();
						if (ProctorManager.getInstance().checkPaasAppHealth(pool, vms)) {
							poolhealth.put(pool, "healthy");
						} else {
							poolhealth.put(pool, "unhealthy");
						}
					}
				}
				
				List<String> canceledJobs = new ArrayList<String>();
				for (Entity e : assetPool) {
					String app = e.get("app");
					String jobid = e.get("jobid");
					if (StringUtils.equalsIgnoreCase(poolhealth.get(app), "unhealthy")) {
						if (!canceledJobs.contains(jobid)) {
							MafDao.cancelSchedule(jobid);
							MafDao.disableHosts(jobid, "Cassini health check failed");
							MafDao.cancelJob(jobid, "autocanceled", "Cassini health check failed", null);
							ctx.changeJobData(JobStatusEnum.EXECUTING, "Canceled MAF job: " + jobid + ", Cassini health check failed");
							canceledJobs.add(jobid);
							
							//notify job owner
							Entity job = MafDao.getJobDetails(jobid);
							String to = job.get("user");
							if (to.indexOf("@") < 0) {
								to = to + PaasContext.getProperty("ctx.mail.signature");
							}
							String cc = PaasContext.getProperty("ctx.mail.maf.notify.to");
							String subject = "MAF Job Canceled Notification";
							StringBuilder desc = new StringBuilder();
							desc.append("This email is to notify that the MAF Job: " + jobid + " has been canceled by the Pre-Maintenance shark. ");
							desc.append("Reason: Cassini pool health check failed.");
							String description = desc.toString();
							EmailNotify.notifyCanceledMafJob(subject, description, to, cc, autoCancelBcc);
						}
					}
				}
			}
			
			//check zoom/zstore/nuobject health 10 min ahead
			if (zoomJobs.size() > 0) {
				for (String jobid : zoomJobs) {
					boolean cancel = false;
					String msg = null;
					String dbreason = null;
					List<String> fqdns = MafDao.getLiveFqdnsOfRR(jobid, "Baremetal", "RR-Zoom");
					if (fqdns.size() > 0 ) {
						String[] fqdnArr =  fqdns.toArray(new String[fqdns.size()]);
						String zres = ProctorManager.getInstance().checkZstoreHealth(fqdnArr);
						JSONObject zresult = null;
						if (!StringUtils.isBlank(zres)) {
							zresult = JSONObject.fromObject(zres);
							if (zresult != null && zresult.containsKey("check-result")) {
								String zstatus = zresult.getString("check-result");
								if (StringUtils.equalsIgnoreCase(zstatus, "pass")) {
									ctx.changeJobData(JobStatusEnum.EXECUTING, "Verified that zstore health check succeeded for MAF job: " + jobid);
								} else if (StringUtils.equalsIgnoreCase(zstatus, "failure")) {
									String err = (zresult.containsKey("error-msg") ? zresult.getString("error-msg") : "");
									msg = "Zstore health check failed with error-msg: " + err;
									dbreason = "Zstore health check failed";
									cancel = true;
								}
							}
						} else {
							msg = "Zstore health check api failed";
							dbreason = "Zstore health check api failed";
							cancel = true;
						}
					}
					if (cancel) {
						MafDao.cancelSchedule(jobid);
						MafDao.disableHosts(jobid, dbreason);
						MafDao.cancelJob(jobid, "autocanceled", dbreason, null);
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Canceled MAF job: " + jobid + ", " + msg);
						
						//notify job owner
						Entity job = MafDao.getJobDetails(jobid);
						String to = job.get("user");
						
						if (PaasContext.getSetProperty("maf.irt.accesslist").contains(to)) {
							String emailNotify = "";
							HashSet<String> irtUsers = PaasContext.getSetProperty("maf.irt.accesslist");
							for(String iuser : irtUsers) {
								if (StringUtils.isNotBlank(emailNotify)) {
									emailNotify += ",";
					            }
								emailNotify += iuser + PaasContext.getProperty("ctx.mail.signature");
							}
							to = emailNotify;
						} else {
							to += PaasContext.getProperty("ctx.mail.signature");
						}
						
						String cc = PaasContext.getProperty("ctx.mail.maf.zstore.notify.to", "DL-eBay-zstore-oncall-alerts@ebay.com");
						String subject = "MAF Job Canceled Notification";
						StringBuilder desc = new StringBuilder();
						desc.append("This email is to notify that the MAF Job: " + jobid + " has been canceled by the Pre-Maintenance shark. ");
						desc.append("Reason: " + msg);
						String description = desc.toString();
						EmailNotify.notifyCanceledMafJob(subject, description, to, cc, autoCancelBcc);
					}
				}
			}
			
			//check hadoop decomstatus or call instantdecom 10 min ahead
			if (hadoopJobs.size() > 0) {
				for (Entity ejob : hadoopJobs) {
					boolean cancel = false;
					String msg = null;
					String dbreason = null;
					String jobid = ejob.get("jobid");
					String decomType = ejob.get("decomType");
					Entity ej = MafDao.getJobDetails(jobid);
					String jname = ej.get("name");
					List<String> assets = MafDao.getLiveAssetsOfRR(jobid, "Baremetal", "RR-Hadoop");
					if (assets.size() > 0 ) {
						DelosManager delos = DelosManager.getInstance();
						String[] assetArr =  assets.toArray(new String[assets.size()]);
						if (StringUtils.equalsIgnoreCase(decomType, "fulldecom")) {
							Entity dres = delos.decomStatus(assetArr);
							String decomStatus = null;
							String message = null;
							String inService = "";
							if (dres.contains("decomStatus")) {
								decomStatus = dres.get("decomStatus");
							}
							if (dres.contains("message")) {
								message = dres.get("message");
							}
							if (dres.contains("inServiceList")) {
								inService = dres.get("inServiceList");
							}
							if (!StringUtils.equalsIgnoreCase(decomStatus, "completed")) {
								msg = "Hadoop decom status is: " + (StringUtils.isNotBlank(decomStatus) ? decomStatus + " - " : "") + message + inService;
								dbreason = "Hadoop decom status is: " + (StringUtils.isNotBlank(decomStatus) ? decomStatus : "incomplete");
								cancel = true;
							} else {
								ctx.changeJobData(JobStatusEnum.EXECUTING, "Verified that decom status is completed for MAF job: " + jobid);
							}
						} else if (StringUtils.equalsIgnoreCase(decomType, "instantdecom")) {
							Entity dres = delos.execute("precheck", jobid, ctx.getJobStateData().getOwner(), jname, assetArr);
							if (dres.contains("success") && StringUtils.equalsIgnoreCase(dres.get("success"), "true")) {
								ctx.changeJobData(JobStatusEnum.EXECUTING, "Hadoop health check succeeded for MAF job: " + jobid);
								Entity dres2 = delos.execute("instantdecom", jobid, ctx.getJobStateData().getOwner(), jname, assetArr);
								if (dres2.contains("success") && StringUtils.equalsIgnoreCase(dres2.get("success"), "false")) {
									msg = "hadoop instantdecom request failed: " + (dres2.contains("message") ? dres2.get("message") : "");
									dbreason = "Hadoop instantdecom failed";
									cancel = true;
								} else {
									ctx.changeJobData(JobStatusEnum.EXECUTING, "Triggered instant-decom request for MAF job: " + jobid);
								}
							} else {
								msg = "hadoop health check failed: " + (dres.contains("message") ? dres.get("message") : "");
								dbreason = "Hadoop health check failed";
								cancel = true;
							}
						}
					}
					if (cancel) {
						MafDao.cancelSchedule(jobid);
						MafDao.disableHosts(jobid, dbreason);
						
						Calendar c = Calendar.getInstance();
						c.add(Calendar.HOUR_OF_DAY, 24);
						Date modifiedDate = c.getTime();
						
						MafDao.cancelJob(jobid, "autocanceled", dbreason, new java.sql.Timestamp(modifiedDate.getTime()));
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Canceled MAF job: " + jobid + ", " + msg);
						
						//notify job owner
						Entity job = MafDao.getJobDetails(jobid);
						String to = job.get("user");
						
						if (PaasContext.getSetProperty("maf.irt.accesslist").contains(to)) {
							String emailNotify = "";
							HashSet<String> irtUsers = PaasContext.getSetProperty("maf.irt.accesslist");
							for(String iuser : irtUsers) {
								if (StringUtils.isNotBlank(emailNotify)) {
									emailNotify += ",";
					            }
								emailNotify += iuser + PaasContext.getProperty("ctx.mail.signature");
							}
							to = emailNotify;
						} else {
							to += PaasContext.getProperty("ctx.mail.signature");
						}
						
						String cc = PaasContext.getProperty("ctx.mail.maf.hadoop.notify.to", "DL-eBay-Hadoop-Services-Alerts@ebay.com");
						String subject = "MAF Job Canceled Notification";
						StringBuilder desc = new StringBuilder();
						desc.append("This email is to notify that the MAF Job: " + jobid + " has been canceled by the Pre-Maintenance shark. ");
						desc.append("Reason: " + msg);
						desc.append(". Hadoop nodes will be held in decommed state for the next 24h. Please check with Hadoop team before rescheduling. They will be auto-recommed after 24h if not rescheduled.");
						String description = desc.toString();
						EmailNotify.notifyCanceledMafJob(subject, description, to, cc, autoCancelBcc);
					}
				}
			}
			
			//check tess drain status 10m ahead
			if (tessJobs.size() > 0) {
				for (String jobid : tessJobs) {
					boolean cancel = false;
					String msg = null;
					List<String> assets = MafDao.getAssetsOfType(jobid, "TessNode", "1");
					for (String asset : assets) {
						TessGetPodRequest request = new TessGetPodRequest(asset);
						GetPodPerfromResponse resp = (GetPodPerfromResponse)request.perform();
						if (resp.getStatus()) {
							JsonObject res = resp.getGsonResult();
							JsonArray pods = res.getAsJsonArray("response");
							if (pods.size() > 0) { //0 after ignoring 3 namespaces [hub,kube-system,monitoring]?
								msg = asset + " is still not drained";
								cancel = true;
								break;
							}
						}
					}
					if (cancel) {
						// Uncordon nodes and close tickets
						HashMap<String,String> toBeUncordoned = MafDao.getAssetsToBeUncordoned(jobid);
						if (toBeUncordoned.size() > 0) {
							MAF.uncordon(toBeUncordoned, ctx.getJobStateData().getOwner());
						}
						MafDao.cancelSchedule(jobid);
						MafDao.disableHosts(jobid, msg);
						MafDao.cancelJob(jobid, "autocanceled", msg, null);
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Canceled MAF job: " + jobid + ", " + msg);
						
						//notify job owner
						Entity job = MafDao.getJobDetails(jobid);
						String to = job.get("user");
						if (to.indexOf("@") < 0) {
							to = to + PaasContext.getProperty("ctx.mail.signature");
						}
						String cc = PaasContext.getProperty("ctx.mail.maf.notify.to");
						String subject = "MAF Job Canceled Notification";
						StringBuilder desc = new StringBuilder();
						desc.append("This email is to notify that the MAF Job: " + jobid + " has been canceled by the Pre-Maintenance shark. ");
						desc.append("Reason: Tessnode draining is incomplete.");
						String description = desc.toString();
						EmailNotify.notifyCanceledMafJob(subject, description, to, cc, autoCancelBcc);
					} else {
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Verified that drain status is completed for MAF job: " + jobid);
					}
				}
			}
			
			//check tess master health/threshold 20m ahead
			if (allTMJobs.size() > 0) {
				HashMap<String,List<String>> clusterJobs = new HashMap<String,List<String>>();
				Map<String,Integer> azNsMasters = Collections.synchronizedMap(new HashMap<String,Integer>());
				Map<String,List<String>> azNsMastersFqdns = Collections.synchronizedMap(new HashMap<String,List<String>>());
				
				for (String jobid : allTMJobs) {
					List<String> assets = MafDao.getAssetsOfType(jobid, "TessNode", "1");
					ExecutorService executorService = PaasContext.newFixedThreadPool(40, 3000);
					for (String asset : assets) {
						
						executorService.submit(new Callable<Void>() {
							@Override
							public Void call() throws Exception {								
								try {									
									// get asset's cluster
									String cluster = null;
									String az = null;
									String role = null;
									String namespace = null;
									try {
										TessComputeNode tci = TessClusterInfoDBAccess.getClusterByAsset(asset);
										cluster = tci.getCluster();
										az = tci.getAz();
									} catch (Exception e) {
										LOG.ERROR(MAF.class, e, "Cluster/AZ is null for: " + asset);
									}
									try {
										TessGetMetadataRequest req = new TessGetMetadataRequest(asset);
										PerformResponse resp = req.perform();
										if (resp.getStatus()) {
											JSONObject res = resp.getResult();
											JSONObject metadata = res.getJSONObject("response").getJSONObject("labels");
											if (metadata.containsKey("k8s.tess.io/role")) {
											        role = metadata.getString("k8s.tess.io/role");
											}
											if (StringUtils.equalsIgnoreCase(role, "master") || StringUtils.equalsIgnoreCase(role, "salt-master")) {
												namespace = res.getJSONObject("response").getString("namespace");
												String fqdn = metadata.getString("node.tess.io/node_fqdn");
												if (StringUtils.isNotBlank(cluster)) {
													//namespace = "tess" + cluster;
													if (clusterJobs.containsKey(namespace)) {
														List<String> jobs = clusterJobs.get(namespace);
														if (!jobs.contains(jobid)) {
															jobs.add(jobid);
															clusterJobs.put(namespace, jobs);
														}
													} else {
														List<String> jobs = new ArrayList<String>();
														jobs.add(jobid);
														clusterJobs.put(namespace, jobs);
													}
													if (StringUtils.isNotBlank(az)) {
														String key = az + "|" + namespace;
														if (azNsMasters.containsKey(key)) {
															int count = azNsMasters.get(key);
															azNsMasters.put(key, count+1);
														} else {
															azNsMasters.put(key, 1);
														}
														if (azNsMastersFqdns.containsKey(key)) {
															List<String> flist = azNsMastersFqdns.get(key);
															flist.add(fqdn);
															azNsMastersFqdns.put(key, flist);
														} else {
															List<String> flist = new ArrayList<String>();
															flist.add(fqdn);
															azNsMastersFqdns.put(key, flist);
														}
													}
												}
											} else {
												return null;
											}
										} else {
											LOG.ERROR(this, "GetMetadata request failed for " + asset + ", response: " + resp.getResult());
										}
									} catch (Exception e) {
										LOG.ERROR(this, e, "Exception occurred while fetching Tess metadata for " + asset);
									}
									
								} catch (Exception e) {
									LOG.ERROR(this, e, "error load tess info for " + asset);
								}
								return null;
							}
						});					
					}
					executorService.shutdown();
		            try {
		            	executorService.awaitTermination(5, TimeUnit.MINUTES);
		            } catch (Exception ex) {
		            	LOG.ERROR(VendorDoneSharkJob.class, "fetch tess info executor timed out>>>"+jobid);
		            }
				}
				for (Map.Entry<String, Integer> entry : azNsMasters.entrySet()) {
					String key = entry.getKey();
					String[] nug = key.split("\\|");
					String az = nug[0];
					String namespace = nug[1];
					int targetedCount = entry.getValue();
					List<String> targetedMasterFqdns = azNsMastersFqdns.get(key);
					List<String> curUnhealthyMasters = new ArrayList<String>();
					
					if (targetedCount <= 2) {
						JsonArray masters = ExpiringTMEndpointCache.getComputeNodes(az,namespace,"role=master");
						if (masters.size() > 0) {
							for (int i = 0; i < masters.size(); i++) {
								JsonObject master = masters.get(i).getAsJsonObject();
								JsonObject mstatus = master.getAsJsonObject("status");
								String fqdn = mstatus.get("fqdn").getAsString();
								String status = mstatus.get("instanceState").getAsString();
								//get health status of each master
								if (!StringUtils.equalsIgnoreCase(status, "Running")) {
									curUnhealthyMasters.add(fqdn);
								}
							}
						}
						JsonArray smasters = ExpiringTMEndpointCache.getComputeNodes(az,namespace,"role=salt-master");
						if (smasters.size() > 0) {
							for (int i = 0; i < smasters.size(); i++) {
								JsonObject smaster = smasters.get(i).getAsJsonObject();
								JsonObject sstatus = smaster.getAsJsonObject("status");
								String fqdn = sstatus.get("fqdn").getAsString();
								String status = sstatus.get("instanceState").getAsString();
								//get health status of each master
								if (!StringUtils.equalsIgnoreCase(status, "Running")) {
									curUnhealthyMasters.add(fqdn);
								}
							}
						}
					} else {
						LOG.INFO(this, "Jobs aggregated result: More than 2 master nodes are targeted for the next 20th min.");
					}
					
					for (String tm: targetedMasterFqdns) {
						if (!curUnhealthyMasters.contains(tm)) {
							curUnhealthyMasters.add(tm);
						}
					}
					int totalMasters = curUnhealthyMasters.size();
					
					List<String> jobs = clusterJobs.get(namespace);
					if (totalMasters > 2) {
						//2 is the limit per az|namespace (confirmed its 1 cluster in 1 AZ only)
						for (String jobid : jobs) {
							//cancel job
							//Uncordon nodes and close tickets
							HashMap<String,String> toBeUncordoned = MafDao.getAssetsToBeUncordoned(jobid);
							if (toBeUncordoned.size() > 0) {
								MAF.uncordon(toBeUncordoned, ctx.getJobStateData().getOwner());
							}
							MafDao.cancelSchedule(jobid);
							MafDao.disableHosts(jobid, "Found more than 2 Tess Masters from " + namespace);
							MafDao.cancelJob(jobid, "autocanceled", "Found more than 2 Tess Masters from " + namespace, null);
							ctx.changeJobData(JobStatusEnum.EXECUTING, "Canceled MAF job: " + jobid + ", as more than 2 tess master nodes from " + namespace + " were scheduled for the same time.");
							LOG.INFO(this, "Canceled MAF job: " + jobid + ", as more than 2 tess master nodes from " + namespace + " were scheduled for the same time.");
							
							//notify job owner
							Entity job = MafDao.getJobDetails(jobid);
							String to = job.get("user");
						
							if (PaasContext.getSetProperty("maf.irt.accesslist").contains(to)) {
								String emailNotify = "";
								HashSet<String> irtUsers = PaasContext.getSetProperty("maf.irt.accesslist");
								for(String iuser : irtUsers) {
									if (StringUtils.isNotBlank(emailNotify)) {
										emailNotify += ",";
						            }
									emailNotify += iuser + PaasContext.getProperty("ctx.mail.signature");
								}
								to = emailNotify;
							} else {
								to += PaasContext.getProperty("ctx.mail.signature");
							}
								
								
							String cc = PaasContext.getProperty("ctx.mail.maf.notify.to");
							String subject = "MAF Job Canceled Notification";
							StringBuilder desc = new StringBuilder();
							desc.append("This email is to notify that the MAF Job: " + jobid + " has been canceled by the Pre-Maintenance shark. ");
							desc.append("Reason: Found more than 2 master nodes from " + namespace + " scheduled for the same time.");
							String description = desc.toString();
							EmailNotify.notifyCanceledMafJob(subject, description, to, cc, autoCancelBcc);
						}
					} else {
						LOG.INFO(this, "Verified that <=2 tess masters are targeted in jobs: " + jobs.toString());
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Verified that <=2 tess masters are targeted in jobs: " + jobs.toString());
					}
				}
			}
			
			/*//check tess (RR-Storage:Nudata) no-drain health monitors 1h ahead
			if (PaasContext.getBooleanProperty("maf.storage.health.monitors.enable", false)) {
				if (tessndJobs.size() > 0) {				
					for (String jobid : tessndJobs) {
						boolean cancel = false;
						String msg = null;
						List<String> assets = MafDao.getAssetsOfType(jobid, "TessNode", "1");
						List<String> nudataAssets = new ArrayList<String>();					
						for (String assetid : assets) {
							String dedicated = null;
							try {
								TessComputeNode tci = TessClusterInfoDBAccess.getClusterByAsset(assetid);
								dedicated = tci.getDedicated();
								if (StringUtils.equalsIgnoreCase(dedicated, "Nudata")) {
									nudataAssets.add(assetid);
								}
							} catch (Exception e) {
								LOG.ERROR(MAF.class, e, "Dedicated is null from DB for: " + assetid);
							}
						}						
						if (nudataAssets.size() > 0) {
							LOG.INFO(this, "Nudata assets identified in MAF job " + jobid + ": " + nudataAssets.toString());
							LOG.INFO(this, "Starting Storage health monitors check for MAF job: " + jobid);
							List<String> flist = new ArrayList<String>();
							if (!MAF.storageHealthMonitorsCheckPassed(nudataAssets, flist)) {
								msg = "Storage health monitor checks failed for: " + flist;
								cancel = true;
							}
							LOG.INFO(this, "Completed storage health monitors check for MAF job: " + jobid);
							if (cancel) {
								// Uncordon nodes and close tickets
								HashMap<String,String> toBeUncordoned = MafDao.getAssetsToBeUncordoned(jobid);
								if (toBeUncordoned.size() > 0) {
									MAF.uncordon(toBeUncordoned, ctx.getJobStateData().getOwner());
								}
								MafDao.cancelSchedule(jobid);
								MafDao.disableHosts(jobid, "Storage health monitor checks failed");
								MafDao.cancelJob(jobid, "autocanceled");
								ctx.changeJobData(JobStatusEnum.EXECUTING, "Canceled MAF job: " + jobid + ", " + msg);
								
								//notify job owner
								Entity job = MafDao.getJobDetails(jobid);
								String to = job.get("user");
								if (to.indexOf("@") < 0) {
									to = to + PaasContext.getProperty("ctx.mail.signature");
								}
								String cc = PaasContext.getProperty("ctx.mail.maf.notify.to");
								String subject = "MAF Job Canceled Notification";
								StringBuilder desc = new StringBuilder();
								desc.append("This email is to notify that the MAF Job: " + jobid + " has been canceled by the Pre-Maintenance shark. ");
								desc.append("Reason: Storage health monitor checks failed for components: " + flist.toString());
								String description = desc.toString();
								EmailNotify.notifyCanceledMafJob(subject, description, to, cc, autoCancelBcc);
							} else {
								ctx.changeJobData(JobStatusEnum.EXECUTING, "Storage health monitor checks succeeded for MAF job: " + jobid);
							}
						}
					}
				}
			}*/
			
			/*//check tess (non RR-Storage) no-drain health monitors 1h ahead
			if (PaasContext.getBooleanProperty("maf.tess.health.monitors.enable", false)) {
				if (tessndJobs.size() > 0) {				
					for (String jobid : tessndJobs) {
						LOG.INFO(this, "Starting Tess health monitors check for MAF job: " + jobid);
						boolean cancel = false;
						String msg = null;
						List<String> assets = MafDao.getAssetsOfTypeRR(jobid, "TessNode", false);
						
						List<String> flist = new ArrayList<String>();
						if (!MAF.tessHealthMonitorsCheckPassed(assets, flist)) {
							msg = "Tess health monitor checks failed for: " + flist;
							cancel = true;
						}
						LOG.INFO(this, "Completed Tess health monitors check for MAF job: " + jobid);
						if (cancel) {
							// Uncordon nodes and close tickets
							HashMap<String,String> toBeUncordoned = MafDao.getAssetsToBeUncordoned(jobid);
							if (toBeUncordoned.size() > 0) {
								MAF.uncordon(toBeUncordoned, ctx.getJobStateData().getOwner());
							}
							MafDao.cancelSchedule(jobid);
							MafDao.disableHosts(jobid, "Tess health monitor checks failed");
							MafDao.cancelJob(jobid, "autocanceled", "Tess health monitor checks failed", null);
							ctx.changeJobData(JobStatusEnum.EXECUTING, "Canceled MAF job: " + jobid + ", " + msg);
							
							//notify job owner
							Entity job = MafDao.getJobDetails(jobid);
							String to = job.get("user");
							if (to.indexOf("@") < 0) {
								to = to + PaasContext.getProperty("ctx.mail.signature");
							}
							String cc = PaasContext.getProperty("ctx.mail.maf.notify.to");
							String subject = "MAF Job Canceled Notification";
							StringBuilder desc = new StringBuilder();
							desc.append("This email is to notify that the MAF Job: " + jobid + " has been canceled by the Pre-Maintenance shark. ");
							desc.append("Reason: Tess health monitor checks failed for components: " + flist.toString());
							String description = desc.toString();
							EmailNotify.notifyCanceledMafJob(subject, description, to, cc, autoCancelBcc);
						} else {
							ctx.changeJobData(JobStatusEnum.EXECUTING, "Tess health monitor checks succeeded for MAF job: " + jobid);
						}
					}
				}
			}*/
			
			//submit Nudata markdown 30m ahead
			if (jobsWithNudataNodes.size() > 0) {				
				for (String jobid : jobsWithNudataNodes) {
					boolean cancel = false;
					String msg = null;
					HashMap<String, String> assets = MafDao.getAssetFqdnsOfType(jobid, "TessNode", "1");
					Map<String, List<String>> azClusterAssets = Collections.synchronizedMap(new HashMap<String, List<String>>());
					List<String> racks = new ArrayList<String>();
					List<String> ndJobs = new ArrayList<String>();
					
					ExecutorService executorService = PaasContext.newFixedThreadPool(40, 3000);
					
					for (Map.Entry<String, String> entry : assets.entrySet()) {
						final String assetid = entry.getKey();
						executorService.submit(new Callable<Void>() {
							@Override
							public Void call() throws Exception {								
								try {									
									String fqdn = entry.getValue();
									String dedicated = null;
									String az = null;
									String cluster = null;
									try {
										TessComputeNode tci = TessClusterInfoDBAccess.getClusterByAsset(assetid);
										dedicated = tci.getDedicated();
										az = tci.getAz();
										cluster = tci.getCluster();
										
									} catch (Exception e) {
										LOG.ERROR(MAF.class, e, "Dedicated is null from DB for: " + assetid);
										//fetch dedicated from metadata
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
										//fetch AZ from CMS
										az = StateServer.getInstance().getAZ(assetid);
										//fetch cluster from env label from CMS
										String env = StateServer.getInstance().getEnvLabel(fqdn);
										cluster = env.substring(4, env.length());					
									}
									
									if (StringUtils.equalsIgnoreCase(dedicated, "Nudata")) {
										String rack = StateServer.getInstance().getRack(assetid, SOURCE.DEFAULT);
										if (!racks.contains(rack)) {
											racks.add(rack);
										}
										
										if (az.startsWith("slc")) {
											az = "SLC";
										} else if (az.startsWith("lvs")) {
											az = "LVS";
										} else if (az.startsWith("rno")) {
											az = "RNO";
										} else {
											LOG.INFO(this, "Nudata asset from az: " + az + " is ignored");
											return null;
										}
										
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
									LOG.ERROR(this, e, "error load tess info for " + assetid);
								}
								return null;
							}
						});
						
					}
					executorService.shutdown();
		            try {
		            	executorService.awaitTermination(5, TimeUnit.MINUTES);
		            } catch (Exception ex) {
		            	LOG.ERROR(VendorDoneSharkJob.class, "fetch tess info executor timed out>>>"+jobid);
		            }
					
					if (racks.size() > 0) {
						LOG.INFO(this, jobid + " has nudata nodes");
						if (racks.size() > 1) {
							msg = "Nudata nodes are not in the same rack";
							cancel = true;
						} else {					
							//cannot submit nudata call by rackid (as it will process all the nudata nodes in the rack where as 
							//chassis maintenance only targets 4 nodes part replacement can only be one node from the rack)
							//ProctorManager pm = ProctorManager.getInstance();
							//String rackid = racks.get(0);
							//String az = StateServerUtil.getDataCenter(rackid);
							//String ndjobid = pm.submitNudataActionByRack("markdown", az, rackid);
							//if (ndjobid != null) {
							//	ndJobs.add(ndjobid);
							//} else {
							//	msg = "Nudata markdown call failed";
							//	cancel = true;
							//}
							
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
									
									Entity ne = pm.submitNudataActionByCluster("markdown", az, cluster, fqdns);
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
										msg = "Nudata markdown call failed with error: " + emsg;
										cancel = true;
										break;
									}
								}					
							}
						}
					}
					if (ndJobs.size() > 0) {
						String jobStr = ndJobs.toString();
						String ndjid = jobStr.substring(1, jobStr.length() - 1);
						MafDao.recordNudataMarkdownJob(jobid, ndjid);
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Submitted markdown for MAF-Nudata job: " + jobid);
					}
					if (cancel) {
						MafDao.updateNudataJobStatus(jobid, "markdown_failed");
						// Uncordon nodes and close tickets
						HashMap<String,String> toBeUncordoned = MafDao.getAssetsToBeUncordoned(jobid);
						if (toBeUncordoned.size() > 0) {
							MAF.uncordon(toBeUncordoned, ctx.getJobStateData().getOwner());
						}
						MafDao.cancelSchedule(jobid);
						MafDao.disableHosts(jobid, msg);
						
						Calendar c = Calendar.getInstance();
						c.add(Calendar.HOUR_OF_DAY, 2);
						Date modifiedDate = c.getTime();
						
						MafDao.cancelJob(jobid, "autocanceled", msg, new java.sql.Timestamp(modifiedDate.getTime()));
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Canceled MAF job: " + jobid + ", " + msg);
						
						//notify job owner
						Entity job = MafDao.getJobDetails(jobid);
						String to = job.get("user");
						
						if (PaasContext.getSetProperty("maf.irt.accesslist").contains(to)) {
							String emailNotify = "";
							HashSet<String> irtUsers = PaasContext.getSetProperty("maf.irt.accesslist");
							for(String iuser : irtUsers) {
								if (StringUtils.isNotBlank(emailNotify)) {
									emailNotify += ",";
					            }
								emailNotify += iuser + PaasContext.getProperty("ctx.mail.signature");
							}
							to = emailNotify;
						} else {
							to += PaasContext.getProperty("ctx.mail.signature");
						}
						
						String cc = PaasContext.getProperty("ctx.mail.maf.nudata.notify.to", "yonlu@ebay.com,yqin3@ebaychina.com");
						String subject = "MAF Job Canceled Notification";
						StringBuilder desc = new StringBuilder();
						desc.append("This email is to notify that the MAF Job: " + jobid + " has been canceled by the Pre-Maintenance shark. ");
						desc.append("Reason: " + msg);
						desc.append(" Check <a href=\"https://reparo.stratus.ebay.com/reparo/maf/nudataaudit\">audit</a> page to see the list of already marked down nodes. ");
						desc.append("Please check with Nudata team before rescheduling.");
						
						String description = desc.toString();
						EmailNotify.notifyCanceledMafJob(subject, description, to, cc, autoCancelBcc);
					}
				}
			}
			
			//-----check nudata job status 10m ahead
			if (nudataJobs.size() > 0) {
				ProctorManager pm = ProctorManager.getInstance();
				for (Map.Entry<String, String> entry : nudataJobs.entrySet()) {
					boolean cancel = false;
					String msg = null;
					String jobid = entry.getKey();
					String ndjList = entry.getValue();
					String ndstatus = null;
					for (String ndjid : ndjList.split("[\\s,]+")) {
						String status = pm.getNudataJobStatus(ndjid);
						if (!StringUtils.equalsIgnoreCase(status, "Finished")) {
							msg = "Nudata markdown job " + ndjid + " status: " + status;
							cancel = true;
							if (StringUtils.equalsIgnoreCase(status, "Failed")) {
								ndstatus = "markdown_failed";
							} else if (StringUtils.equalsIgnoreCase(status, "Processing")) {
								ndstatus = "markdown_timeout";
							}
							break;
						}
					}
					if (cancel) {
						MafDao.updateNudataJobStatus(jobid, ndstatus);
						// Uncordon nodes and close tickets
						HashMap<String,String> toBeUncordoned = MafDao.getAssetsToBeUncordoned(jobid);
						if (toBeUncordoned.size() > 0) {
							MAF.uncordon(toBeUncordoned, ctx.getJobStateData().getOwner());
						}
						MafDao.cancelSchedule(jobid);
						MafDao.disableHosts(jobid, msg);
						
						Calendar c = Calendar.getInstance();
						c.add(Calendar.HOUR_OF_DAY, 2);
						Date modifiedDate = c.getTime();
						
						MafDao.cancelJob(jobid, "autocanceled", msg, new java.sql.Timestamp(modifiedDate.getTime()));
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Canceled MAF job: " + jobid + ", " + msg);
						
						//notify job owner
						Entity job = MafDao.getJobDetails(jobid);
						String to = job.get("user");

						if (PaasContext.getSetProperty("maf.irt.accesslist").contains(to)) {
							String emailNotify = "";
							HashSet<String> irtUsers = PaasContext.getSetProperty("maf.irt.accesslist");
							for(String iuser : irtUsers) {
								if (StringUtils.isNotBlank(emailNotify)) {
									emailNotify += ",";
					            }
								emailNotify += iuser + PaasContext.getProperty("ctx.mail.signature");
							}
							to = emailNotify;
						} else {
							to += PaasContext.getProperty("ctx.mail.signature");
						}
						
						String cc = PaasContext.getProperty("ctx.mail.maf.nudata.notify.to", "yonlu@ebay.com,yqin3@ebaychina.com");
						String subject = "MAF Job Canceled Notification";
						StringBuilder desc = new StringBuilder();
						desc.append("This email is to notify that the MAF Job: " + jobid + " has been canceled by the Pre-Maintenance shark. ");
						desc.append("Reason: " + msg);
						desc.append(". Nudata nodes already marked down will be held in markdown state for the next 2h. Please check with Nudata team before rescheduling. They will be auto-markedup after 2h if not rescheduled.");
						
						String description = desc.toString();
						EmailNotify.notifyCanceledMafJob(subject, description, to, cc, autoCancelBcc);
					} else {
						MafDao.updateNudataJobStatus(jobid, "markdown_completed");
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Verified that nudata job status is Finished for MAF job: " + jobid);
					}
				}
			}
			
			//Check high priority health monitors 10m ahead
			if (PaasContext.getBooleanProperty("maf.tess.health.monitors.enable", false)) {
				if (tessndJobs.size() > 0) {				
					for (String jobid : tessndJobs) {
						LOG.INFO(this, "Starting Tess health monitors check for MAF job: " + jobid);
						boolean cancel = false;
						String msg = null;
						List<Entity> hmList = MafDao.getHealthMonitorsByJob(jobid);
						LOG.INFO(this, "HM list size for MAF job: " + jobid + " is " + hmList.size());
						List<Entity> flist = new ArrayList<Entity>();
						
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
							
							String avalue = ProctorManager.getInstance().tessHealthMonitor(scheme, host, path, ekey);
							if (StringUtils.isBlank(avalue)) {
								LOG.INFO(this, "No response from tess health monitor " + scheme + "://" + host+ path + ", host might be down, ignoring.");
								continue;
							}
							if (!StringUtils.equals(evalue, avalue)) {
								flist.add(hm);
							}
						}
						LOG.INFO(this, "Completed Tess health monitors check for MAF job: " + jobid);
						if (flist.size() > 0) {
							cancel = true;
						}
						if (cancel) {
							// Uncordon nodes and close tickets
							HashMap<String,String> toBeUncordoned = MafDao.getAssetsToBeUncordoned(jobid);
							if (toBeUncordoned.size() > 0) {
								MAF.uncordon(toBeUncordoned, ctx.getJobStateData().getOwner());
							}
							MafDao.cancelSchedule(jobid);
							MafDao.disableHosts(jobid, "Tess health monitor checks failed");
							MafDao.cancelJob(jobid, "autocanceled", "Tess health monitor checks failed", null);
							ctx.changeJobData(JobStatusEnum.EXECUTING, "Canceled MAF job: " + jobid + ", Tess health monitor checks failed for " + flist.size() + " components");
							
							//notify job owner
							Entity job = MafDao.getJobDetails(jobid);
							String to = job.get("user");
							if (PaasContext.getSetProperty("maf.irt.accesslist").contains(to)) {
								String emailNotify = "";
								HashSet<String> irtUsers = PaasContext.getSetProperty("maf.irt.accesslist");
								for(String iuser : irtUsers) {
									if (StringUtils.isNotBlank(emailNotify)) {
										emailNotify += ",";
						            }
									emailNotify += iuser + PaasContext.getProperty("ctx.mail.signature");
								}
								to = emailNotify;
							} else {
								to += PaasContext.getProperty("ctx.mail.signature");
							}
							
							String cc = PaasContext.getProperty("ctx.mail.maf.notify.to");
							String subject = "MAF Job Canceled Notification";
							StringBuilder desc = new StringBuilder();
							desc.append("This email is to notify that the MAF Job: " + jobid + " has been canceled by the Pre-Maintenance shark. ");
							desc.append("Reason: Tess health monitor checks failed for the components listed below. ");
							desc.append("Nudata nodes already marked down, if any, will be held in markdown state for the next 2h. They will be auto-markedup after 2h if not rescheduled.");							
							String description = desc.toString();
							EmailNotify.notifyFailedHmsCanceledMafJob(subject, description, flist, to, cc, autoCancelBcc);
						} else {
							ctx.changeJobData(JobStatusEnum.EXECUTING, "Tess health monitor checks succeeded for MAF job: " + jobid);
						}
					}
				}
			}
			
			//Submit DB switchover 4h ahead with one retry after 1hr
			if (PaasContext.getBooleanProperty("maf.tess.mysql.switchover.enable", false)) {
				if (jobsWithMysqlPods.size() > 0) {
					for (String jobid : jobsWithMysqlPods) {
						boolean cancel = false;
						List<Entity> failedList = new ArrayList<Entity>();
						List<Entity> mysqlList = MafDao.getMysqlPodsByJob(jobid);
						LOG.INFO(this, "Mysql pods size for MAF job: " + jobid + " is " + mysqlList.size());
						for (Entity mpod : mysqlList) {
							String podname = mpod.get("podname");
							String namespace = mpod.get("namespace");
							String adbname = mpod.get("adbname");
							String budgetname = mpod.get("budgetname");
							String scount = mpod.get("scount");
							String lastSwitched = mpod.get("lastSwitched");
							
							ADB_ENV adbEnv = TessGetAdbListRequest.ADB_ENV.FCP_PROD;
							TessGetAdbStatusRequest getListRequest = new TessGetAdbStatusRequest(adbEnv, namespace, adbname); 
							PerformResponse adbresp = null;
							adbresp = getListRequest.perform();
							if (adbresp.getStatus()) {
								JSONObject adbres = adbresp.getResult();
								JSONObject adb = adbres.getJSONObject("response");
								JSONObject spec = adb.getJSONObject("spec");
								JSONArray dbs = spec.getJSONArray("disruptionBudgets");
								for (int i=0; i < dbs.size(); i++) {
									JSONObject db = dbs.getJSONObject(i);
									String dbname = db.getString("name");
									if (StringUtils.equalsIgnoreCase(dbname, budgetname)) {
										JSONObject notConfig = db.getJSONObject("notificationConfig");				
										String role = notConfig.getString("role");
										
										if (StringUtils.equalsIgnoreCase(role, "active")) {
											String maintStartTime = MafDao.getJobStartTime(jobid);
											SimpleDateFormat formatter = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
											Date dStartTime = formatter.parse(maintStartTime);
											
											//now+1h
											Date todate1 = null;
											Calendar nowDate1 = Calendar.getInstance();
											nowDate1.add(Calendar.HOUR, 1);
											Date d1 = nowDate1.getTime();
											todate1 = formatter.parse(formatter.format(d1));
											
											//now-1h
											Date todate = null;
											Calendar nowDate = Calendar.getInstance();
											nowDate.add(Calendar.HOUR, -1);
											Date d = nowDate.getTime();
											todate = formatter.parse(formatter.format(d));
											
											if (StringUtils.isBlank(scount) || Integer.parseInt(scount) < 2) {
												//if time diff between now and maintStartTime is <= 1h - log/ctx and cancel (start-time is before now+1h)
												if (dStartTime.before(todate1)) {
													ctx.changeJobData(JobStatusEnum.EXECUTING, "Mysql DB role (attempts < 2) is active for pod: " + podname + " within 1h of maintenance start time.");
													cancel = true;
													failedList.add(mpod);
												} else {
													boolean proceed = false;
													int count = 0;
													//check if lastSwitched is older than 1hr
													Date dlastSwitched = null;
													if (StringUtils.isBlank(lastSwitched)) {
														proceed = true;
													} else {
														count = Integer.parseInt(scount);
														dlastSwitched = formatter.parse(lastSwitched);									
														if (dlastSwitched.before(todate)) {
															proceed = true;
														} else {
															continue;
														}
													}
													if (proceed) {
														//--------submit DB switchover api--------
														JSONObject cert = notConfig.getJSONObject("certification");
														String secretName = cert.getString("secretName");
														String secretNamespace = cert.getString("secretNamespace");
														//get bearer token
														TessGetSecretRequest getSecret = new TessGetSecretRequest(secretNamespace, secretName); 
														PerformResponse secretresp = getSecret.perform();
														String token = null;
														if (secretresp.getStatus()) {
															JSONObject tokenres = secretresp.getResult();
															JSONObject secret = tokenres.getJSONObject("response");
															JSONObject data = secret.getJSONObject("data");
															String encryptedToken = data.getString("token");
															token = new String(Base64.decodeBase64(encryptedToken.getBytes()));
														}
														String endpoint = notConfig.getString("endpoint");
														JSONArray clusters = db.getJSONArray("scopeIDs");
														ProctorManager pm = ProctorManager.getInstance();
														boolean soSuccess = pm.startDbSwitchover(endpoint, token, adbname, clusters);
														count++;
														//update switchover attempted count and lastSwitch attempted timestamp in DB table for the pod
														MafDao.updateSwitchCount(jobid, podname, count);
														if (soSuccess) {
															ctx.changeJobData(JobStatusEnum.EXECUTING, "DB switchover attempt: " + count + " for MAF job " + jobid + ", mysql primary podname: " + podname + " succeeded. Received 200 response.");
														} else {
															ctx.changeJobData(JobStatusEnum.EXECUTING, "DB switchover attempt: " + count + " for MAF job " + jobid + ", mysql primary podname: " + podname + " failed.");
														}
													}
												}
												
											} else if (Integer.parseInt(scount) >= 2) {
												// if time diff between now and maintStartTime is <= 1h - log/ctx and cancel (start-time is before now+1h)
												if (dStartTime.before(todate1)) {
													ctx.changeJobData(JobStatusEnum.EXECUTING, "Mysql DB role (attempts >= 2) is still active for pod: " + podname + " within 1h of maintenance start time.");
													cancel = true;
													failedList.add(mpod);
												} else {
													//if lastSwitched is older than 1hr - cancel
													Date dlastSwitched = formatter.parse(lastSwitched);									
													if (dlastSwitched.before(todate)) {
														ctx.changeJobData(JobStatusEnum.EXECUTING, "Mysql DB role (attempts >= 2) is still active for pod: " + podname + ", after waiting 1h since second attempt.");
														cancel = true;
														failedList.add(mpod);
													} else {
														continue;
													}
												}
											}
										} else {
											continue;
										}
									} else {
										continue;
									}								
								}
							}
						}
						if (cancel) {
							// Uncordon nodes and close tickets
							HashMap<String,String> toBeUncordoned = MafDao.getAssetsToBeUncordoned(jobid);
							if (toBeUncordoned.size() > 0) {
								MAF.uncordon(toBeUncordoned, ctx.getJobStateData().getOwner());
							}
							MafDao.cancelSchedule(jobid);
							MafDao.disableHosts(jobid, "DB switchover failed");
							MafDao.cancelJob(jobid, "autocanceled", "DB switchover failed", null);
							ctx.changeJobData(JobStatusEnum.EXECUTING, "Canceled MAF job: " + jobid + ",DB switchover failed for " + failedList.size() + " mysql primary pods.");
							
							//notify job owner
							Entity job = MafDao.getJobDetails(jobid);
							String to = job.get("user");
							
							if (PaasContext.getSetProperty("maf.irt.accesslist").contains(to)) {
								String emailNotify = "";
								HashSet<String> irtUsers = PaasContext.getSetProperty("maf.irt.accesslist");
								for(String iuser : irtUsers) {
									if (StringUtils.isNotBlank(emailNotify)) {
										emailNotify += ",";
						            }
									emailNotify += iuser + PaasContext.getProperty("ctx.mail.signature");
								}
								to = emailNotify;
							} else {
								to += PaasContext.getProperty("ctx.mail.signature");
							}
							
							
							
							String cc = PaasContext.getProperty("ctx.mail.maf.mysqltess.notify.to", "shuiyu@ebay.com,wenbwu@ebay.com");
							String subject = "MAF Job Canceled Notification";
							StringBuilder desc = new StringBuilder();
							desc.append("This email is to notify that the MAF Job: " + jobid + " has been canceled by the Pre-Maintenance shark. ");
							desc.append("Reason: DB switchover failed for the MySql primary pods listed below. Please contact DBA on-call for manual switchover before rescheduling. ");
							desc.append("Nudata nodes already marked down, if any, will be held in markdown state for the next 2h. They will be auto-markedup after 2h if not rescheduled.");							
							String description = desc.toString();
							EmailNotify.notifyFailedDbSwitchover(subject, description, failedList, to, cc, autoCancelBcc);
						}
					}
				}
			}
			
			//verify if any warmcache assets are provisioned after scheduling (2h ahead)
			if (allJobs.size() > 0) {
				for (String jobid : allJobs) {
					try {
						List<Entity> eassets = MafDao.getAssetEntitiesOfType(jobid, "Warmcache", "1");
						List<Entity> provList = new ArrayList<Entity>();
						for (Entity easset : eassets) {
							String assetid = easset.get("assetid");
							String rack = StateServer.getInstance().getRack(assetid, SOURCE.DEFAULT);
							EntityResult result = StateServer.getInstance().asset(rack, assetid, StateServer.SOURCE.DEFAULT);
							Entity asset = result.getSingle();
							if (!StringUtils.equals(asset.get(StateConstants.STATE), "free")) {
								provList.add(easset);
							}					
						}
						
						//check if they are from unsupported RRs, hadoop/nudata that requires decom/markdown ahead of maintenance			
						//or spcl case like tess/salt master nodes/ETL/Hadoop-master that needs approval before scheduling					
						boolean cancel = false;
						String reason = null;
						for (Entity easset : provList) {
							String assetid = easset.get("assetid");
							String rack = StateServer.getInstance().getRack(assetid, SOURCE.DEFAULT);
							EntityResult result = StateServer.getInstance().asset(rack, assetid, StateServer.SOURCE.DEFAULT);
							Entity asset = result.getSingle();
							String rr = asset.get(StateConstants.RESERVED_RESOURCE);
							//String owner = asset.get(StateConstants.OWNER);
							String newFqdn = null;
							String computeType = null;
							if (!(StringUtils.equalsIgnoreCase(rr, "RR-OpenStratus") || StringUtils.equalsIgnoreCase(rr, "RR-Hadoop") 
									|| StringUtils.equalsIgnoreCase(rr, "RR-Cassini") || StringUtils.equalsIgnoreCase(rr, "RR-TessIO") 
									|| StringUtils.equalsIgnoreCase(rr, "RR-NuData") || StringUtils.equalsIgnoreCase(rr, "RR-Pronto") || StringUtils.equalsIgnoreCase(rr, "RR-VectorDB") || StringUtils.equalsIgnoreCase(rr, "RR-NuSQL")
									|| StringUtils.equalsIgnoreCase(rr, "RR-Media") || StringUtils.equalsIgnoreCase(rr, "RR-SDS")
									|| StringUtils.equalsIgnoreCase(rr, "RR-AI-superpod") || StringUtils.equalsIgnoreCase(rr, "RR-CDTRW") 
									|| StringUtils.equalsIgnoreCase(rr, "RR-Media-on-Edge")
									|| StringUtils.equalsIgnoreCase(rr, "RR-Eval") || StringUtils.equalsIgnoreCase(rr, "RR-Zoom")
									|| StringUtils.equalsIgnoreCase(rr, "RR-Storage") || StringUtils.equalsIgnoreCase(rr, "RR-TBZCloud")
									|| StringUtils.equalsIgnoreCase(rr, "RR-AI-eBay") || StringUtils.equalsIgnoreCase(rr, "RR-SLB"))) {
								cancel = true;
								reason = "Found an asset from unsupported RR.";
								break;
							}
							EntityResult noderesult = StateServer.getInstance().nodeServerLogicalOnAsset(assetid, StateServer.SOURCE.DEFAULT);
							if (noderesult != null && noderesult.getTotalNum() == 1) {
								Entity nodeServer = noderesult.getFirst();
								newFqdn = nodeServer.get("fqdn");
								String env = StateServer.getInstance().getEnvLabel(newFqdn);
								if ((StringUtils.equalsIgnoreCase(rr, "RR-TessIO") || StringUtils.equalsIgnoreCase(rr, "RR-OpenStratus")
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
										//az = StateServer.getInstance().getHypervisorAZ(fqdn);
									} else {
										computeType = "Baremetal";
									}
								}
							}
							
							if (StringUtils.equalsIgnoreCase(computeType, "TessNode")) {
								String dedicated = null;
								String mdedicated = null;
								String pool = null;
								String role = null;
								try {
									TessGetMetadataRequest req = new TessGetMetadataRequest(assetid);
									PerformResponse resp = req.perform();
									if (resp.getStatus()) {
										JSONObject res = resp.getResult();
										JSONObject metadata = res.getJSONObject("response").getJSONObject("labels");
										mdedicated = metadata.getString("dedicated");
										if (metadata.containsKey("nodepool")) {
									        pool = metadata.getString("nodepool");
										}
										if (metadata.containsKey("k8s.tess.io/role")) {
									        role = metadata.getString("k8s.tess.io/role");
										}
									} else {
										LOG.ERROR(this, "GetMetadata request failed for " + assetid + ", response: " + resp.getResult());
									}
								} catch (Exception ex) {
									LOG.ERROR(this, ex, "Exception occurred while fetching Tess metadata for " + assetid);
								}
								try {
									TessComputeNode tci = TessClusterInfoDBAccess.getClusterByAsset(assetid);
									dedicated = tci.getDedicated();
								} catch (Exception e) {
									LOG.ERROR(MAF.class, e, "Dedicated is null from DB for: " + assetid);
									//fetch from metadata
									if (StringUtils.isNotBlank(mdedicated)) {
										dedicated = mdedicated;
									}
								}						
								if (StringUtils.equalsIgnoreCase(dedicated, "hadoop") || StringUtils.equalsIgnoreCase(dedicated, "tokenization")) {
									cancel = true;
									reason = "Found a Hadoop asset. Needs rescheduling to trigger decom.";
									break;
								} else if (StringUtils.equalsIgnoreCase(dedicated, "hadoop-master")) {
									cancel = true;
									reason = "Found a Hadoop-master asset. Needs rescheduling after receiving an approval from Hadoop-Services team.";
									break;
								} else if (StringUtils.equalsIgnoreCase(dedicated, "nudata")) {
									cancel = true;
									reason = "Found a Nudata asset. Needs rescheduling to trigger markdown.";
									break;
								} else if (StringUtils.equalsIgnoreCase(pool, "node-pool-adi-etl-25-p2g8") ||  StringUtils.equalsIgnoreCase(pool, "node-pool-adi-etl-57-p2g7")) {
									cancel = true;
									reason = "Found a DINT asset. Needs rescheduling after receiving an approval from DINT team.";
									break;
								} else if (StringUtils.equalsIgnoreCase(role, "master") ||  StringUtils.equalsIgnoreCase(role, "salt-master")) {
									cancel = true;
									reason = "Found a master node. Needs rescheduling after receiving an approval from Tess-Fleet team.";
									break;
								}
							}
							easset.set("newfqdn", newFqdn);
							easset.set("newcomputetype", computeType);
						}
						
						if (cancel) {
							MafDao.cancelSchedule(jobid);
							MafDao.disableHosts(jobid, "Warmcache asset is provisioned");
							MafDao.cancelJob(jobid, "autocanceled", "Warmcache asset is provisioned", null);
							ctx.changeJobData(JobStatusEnum.EXECUTING, "Canceled MAF job: " + jobid + ", found warmcache asset in provisioned state. Reason for not auto-updating assets: " + reason);
							
							//notify job owner
							Entity job = MafDao.getJobDetails(jobid);
							String to = job.get("user");
							if (to.indexOf("@") < 0) {
								to = to + PaasContext.getProperty("ctx.mail.signature");
							}
							String cc = PaasContext.getProperty("ctx.mail.maf.notify.to");
							String subject = "MAF Job Canceled Notification";
							StringBuilder desc = new StringBuilder();
							desc.append("This email is to notify that the MAF Job: " + jobid + " has been canceled by the Pre-Maintenance shark. ");
							desc.append("Reason: Found a warmcache asset in provisioned state. Details: " + reason + ". Please schedule a new MAF job.");
							String description = desc.toString();
							EmailNotify.notifyCanceledMafJob(subject, description, to, cc, autoCancelBcc);
							
						} else {
							if (provList.size() > 0) {
								ctx.changeJobData(JobStatusEnum.EXECUTING, "Found " + provList.size() + " warmcache asset(s) in provisioned state in MAF job: " + jobid);							
								//get shutdownoption from jobs table
								String soption = MafDao.getJobShutdownOption(jobid);
								for (Entity easset : provList) {
									String assetid = easset.get("assetid");
									String fqdn = easset.get("newfqdn");
									String cType = easset.get("newcomputetype");
									String oldmid = easset.get("maintid");
									String maintId = null;
									if (StringUtils.equals(oldmid, "7")) { //peripheral
										if (StringUtils.equalsIgnoreCase(soption, "skipshutdownall")) {
											maintId = "10";
										} else {
											maintId = "4";
										}
									} else if (StringUtils.equals(oldmid, "6")) { //firmware
										maintId = "3";
									} else if (StringUtils.equals(oldmid, "8")) { //hardware
										maintId = "5";
									}
									//if they are just generic tessnodes - update asset record and proceed with maintenance
									MafDao.updateAsset(assetid, fqdn, cType, maintId);
									ctx.changeJobData(JobStatusEnum.EXECUTING, "Updated asset record from warmcache to provisioned for " + assetid);
								}
							} else {
								LOG.INFO(this, "No warmcache >> provisioned list found for MAF job " + jobid);
							}
						}
					} catch (Exception exp) {
						LOG.ERROR(MAF.class, exp, "Exception occurred while checking if any warmcache assets are provisioned after scheduling for MAF job: " + jobid);
					}
				}
			}
			
			// Verify if any of the scheduled live nodes are re-provisioned (2h ahead)
			if (allJobs.size() > 0) {
				for (String jobid : allJobs) {
					try {
						List<Entity> eassets = MafDao.getLiveAssetEntities(jobid, "1");
						List<Entity> reprovList = new ArrayList<Entity>();
						for (Entity easset : eassets) {
							String assetid = easset.get("assetid");
							String fqdn = easset.get("fqdn");						
							
							Entity host = StateServer.getInstance().getHostInfo(fqdn);
							if (host != null) {				
								continue;
							} else {
								String rack = StateServer.getInstance().getRack(assetid, SOURCE.DEFAULT);
								EntityResult result = StateServer.getInstance().asset(rack, assetid, StateServer.SOURCE.DEFAULT);
								Entity asset = result.getSingle();							
								if (!StringUtils.equals(asset.get(StateConstants.STATE), "free")) {						
									reprovList.add(easset);
								}
							}					
						}
						
						//check if they are from unsupported RRs, hadoop/nudata that requires decom/markdown ahead of maintenance			
						//or spcl case like tess/salt master nodes/ETL/Hadoop-master that needs approval before scheduling					
						boolean cancel = false;
						String reason = null;
						for (Entity easset : reprovList) {
							String assetid = easset.get("assetid");
							String rack = StateServer.getInstance().getRack(assetid, SOURCE.DEFAULT);
							EntityResult result = StateServer.getInstance().asset(rack, assetid, StateServer.SOURCE.DEFAULT);
							Entity asset = result.getSingle();
							String rr = asset.get(StateConstants.RESERVED_RESOURCE);
							//String owner = asset.get(StateConstants.OWNER);
							String newFqdn = null;
							String computeType = null;
							if (!(StringUtils.equalsIgnoreCase(rr, "RR-OpenStratus") || StringUtils.equalsIgnoreCase(rr, "RR-Hadoop") 
									|| StringUtils.equalsIgnoreCase(rr, "RR-Cassini") || StringUtils.equalsIgnoreCase(rr, "RR-TessIO") 
									|| StringUtils.equalsIgnoreCase(rr, "RR-NuData") || StringUtils.equalsIgnoreCase(rr, "RR-Pronto") || StringUtils.equalsIgnoreCase(rr, "RR-VectorDB") || StringUtils.equalsIgnoreCase(rr, "RR-NuSQL")
									|| StringUtils.equalsIgnoreCase(rr, "RR-Media") || StringUtils.equalsIgnoreCase(rr, "RR-SDS")
									|| StringUtils.equalsIgnoreCase(rr, "RR-AI-superpod") || StringUtils.equalsIgnoreCase(rr, "RR-CDTRW") 
									|| StringUtils.equalsIgnoreCase(rr, "RR-Media-on-Edge")
									|| StringUtils.equalsIgnoreCase(rr, "RR-Eval") || StringUtils.equalsIgnoreCase(rr, "RR-Zoom")
									|| StringUtils.equalsIgnoreCase(rr, "RR-Storage") || StringUtils.equalsIgnoreCase(rr, "RR-TBZCloud")
									|| StringUtils.equalsIgnoreCase(rr, "RR-AI-eBay") || StringUtils.equalsIgnoreCase(rr, "RR-SLB"))) {
								cancel = true;
								reason = "Found an asset from unsupported RR.";
								break;
							}
							EntityResult noderesult = StateServer.getInstance().nodeServerLogicalOnAsset(assetid, StateServer.SOURCE.DEFAULT);
							if (noderesult != null && noderesult.getTotalNum() == 1) {
								Entity nodeServer = noderesult.getFirst();
								newFqdn = nodeServer.get("fqdn");
								String env = StateServer.getInstance().getEnvLabel(newFqdn);
								if ((StringUtils.equalsIgnoreCase(rr, "RR-TessIO") || StringUtils.equalsIgnoreCase(rr, "RR-OpenStratus") 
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
										//az = StateServer.getInstance().getHypervisorAZ(fqdn);
									} else {
										computeType = "Baremetal";
									}
								}
							}
							
							if (StringUtils.equalsIgnoreCase(computeType, "TessNode")) {
								String dedicated = null;
								String mdedicated = null;
								String pool = null;
								String role = null;
								try {
									TessGetMetadataRequest req = new TessGetMetadataRequest(assetid);
									PerformResponse resp = req.perform();
									if (resp.getStatus()) {
										JSONObject res = resp.getResult();
										JSONObject metadata = res.getJSONObject("response").getJSONObject("labels");
										mdedicated = metadata.getString("dedicated");
										if (metadata.containsKey("nodepool")) {
									        pool = metadata.getString("nodepool");
										}
										if (metadata.containsKey("k8s.tess.io/role")) {
									        role = metadata.getString("k8s.tess.io/role");
										}
									} else {
										LOG.ERROR(this, "GetMetadata request failed for " + assetid + ", response: " + resp.getResult());
									}
								} catch (Exception ex) {
									LOG.ERROR(this, ex, "Exception occurred while fetching Tess metadata for " + assetid);
								}
								try {
									TessComputeNode tci = TessClusterInfoDBAccess.getClusterByAsset(assetid);
									dedicated = tci.getDedicated();
								} catch (Exception e) {
									LOG.ERROR(MAF.class, e, "Dedicated is null from DB for: " + assetid);
									//fetch from metadata
									if (StringUtils.isNotBlank(mdedicated)) {
										dedicated = mdedicated;
									}
								}						
								if (StringUtils.equalsIgnoreCase(dedicated, "hadoop") || StringUtils.equalsIgnoreCase(dedicated, "tokenization")) {
									cancel = true;
									reason = "Found a Hadoop asset. Needs rescheduling to trigger decom.";
									break;
								} else if (StringUtils.equalsIgnoreCase(dedicated, "hadoop-master")) {
									cancel = true;
									reason = "Found a Hadoop-master asset. Needs rescheduling after receiving an approval from Hadoop-Services team.";
									break;
								} else if (StringUtils.equalsIgnoreCase(dedicated, "nudata")) {
									cancel = true;
									reason = "Found a Nudata asset. Needs rescheduling to trigger markdown.";
									break;
								} else if (StringUtils.equalsIgnoreCase(pool, "node-pool-adi-etl-25-p2g8") ||  StringUtils.equalsIgnoreCase(pool, "node-pool-adi-etl-57-p2g7")) {
									cancel = true;
									reason = "Found a DINT asset. Needs rescheduling after receiving an approval from DINT team.";
									break;
								} else if (StringUtils.equalsIgnoreCase(role, "master") ||  StringUtils.equalsIgnoreCase(role, "salt-master")) {
									cancel = true;
									reason = "Found a master node. Needs rescheduling after receiving an approval from Tess-Fleet team.";
									break;
								}
							}
							easset.set("newfqdn", newFqdn);
							easset.set("newcomputetype", computeType);
						}
						
						if (cancel) {
							MafDao.cancelSchedule(jobid);
							MafDao.disableHosts(jobid, "Asset is re-provisioned, fqdn changed");
							MafDao.cancelJob(jobid, "autocanceled", "Asset is re-provisioned, fqdn changed", null);
							ctx.changeJobData(JobStatusEnum.EXECUTING, "Canceled MAF job: " + jobid + ", found asset in re-provisioned state. Reason for not auto-updating assets: " + reason);
							
							//notify job owner
							Entity job = MafDao.getJobDetails(jobid);
							String to = job.get("user");
							if (to.indexOf("@") < 0) {
								to = to + PaasContext.getProperty("ctx.mail.signature");
							}
							String cc = PaasContext.getProperty("ctx.mail.maf.notify.to");
							String subject = "MAF Job Canceled Notification";
							StringBuilder desc = new StringBuilder();
							desc.append("This email is to notify that the MAF Job: " + jobid + " has been canceled by the Pre-Maintenance shark. ");
							desc.append("Reason: Found asset(s) in re-provisioned state. Details: " + reason + ". Please schedule a new MAF job.");
							String description = desc.toString();
							EmailNotify.notifyCanceledMafJob(subject, description, to, cc, autoCancelBcc);
							
						} else {
							if (reprovList.size() > 0) {
								ctx.changeJobData(JobStatusEnum.EXECUTING, "Found " + reprovList.size() + " asset(s) in re-provisioned state in MAF job: " + jobid);
								for (Entity easset : reprovList) {
									String assetid = easset.get("assetid");
									String fqdn = easset.get("newfqdn");
									String cType = easset.get("newcomputetype");
									String oldmid = easset.get("maintid");
									//if they are just generic tessnodes - update asset record and proceed with maintenance
									MafDao.updateAsset(assetid, fqdn, cType, oldmid);
									ctx.changeJobData(JobStatusEnum.EXECUTING, "Updated asset record with re-provisioned fqdn for " + assetid);
								}
							} else {
								LOG.INFO(this, "No re-provisioned list found for MAF job " + jobid);
							}
						}
					} catch (Exception exp) {
						LOG.ERROR(MAF.class, exp, "Exception occurred while checking if any of the scheduled live nodes are re-provisioned for MAF job: " + jobid);
					}
				}
			}
			
			// Verify if any of the provisioned nodes are moved to warmcache state after scheduling (2h ahead)
			if (allJobs.size() > 0) {
				for (String jobid : allJobs) {
					try {
						List<Entity> eassets = MafDao.getLiveAssetEntities(jobid, "1");
						List<Entity> wcList = new ArrayList<Entity>();
						for (Entity easset : eassets) {
							String assetid = easset.get("assetid");
							String rack = StateServer.getInstance().getRack(assetid, SOURCE.DEFAULT);
							EntityResult result = StateServer.getInstance().asset(rack, assetid, StateServer.SOURCE.DEFAULT);
							Entity asset = result.getSingle();
							if (StringUtils.equals(asset.get(StateConstants.STATE), "free")) {
								wcList.add(easset);
							}					
						}
						if (wcList.size() > 0) {
							ctx.changeJobData(JobStatusEnum.EXECUTING, "Found " + wcList.size() + " provisioned asset(s) in warmcache state in MAF job: " + jobid);
							//get shutdownoption from jobs table
							String soption = MafDao.getJobShutdownOption(jobid);
							for (Entity easset : wcList) {
								String assetid = easset.get("assetid");
								String cType = "Warmcache";
								if (!StringUtils.equalsIgnoreCase(soption, "skipshutdownall")) {
									String oldmid = easset.get("maintid");
									String maintId = null;
									if (StringUtils.equals(oldmid, "10") || StringUtils.equals(oldmid, "4")) {
										maintId = "7";
									} else if (StringUtils.equals(oldmid, "3")) {
										maintId = "6";
									} else if (StringUtils.equals(oldmid, "5")) {
										maintId = "8";
									}				
									//update asset record and proceed with maintenance
									MafDao.updateAsset(assetid, null, cType, maintId);
									ctx.changeJobData(JobStatusEnum.EXECUTING, "Updated asset record from warmcache to provisioned for " + assetid);
								} else {
									MafDao.updateAsset(assetid, null, cType, "0");
									MafDao.rescheduleNode(assetid, "canceled", null, "Asset found in warmcache state, canceled as its a no-shutdown case");
									ctx.changeJobData(JobStatusEnum.EXECUTING, "Updated asset record from provisioned to warmcache for " + assetid + " and disabled the record as its a no-shutdown case");
								}
							}
						} else {
							LOG.INFO(this, "No provisioned >> warmcache list found for MAF job " + jobid);
						}
					} catch (Exception exp) {
						LOG.ERROR(MAF.class, exp, "Exception occurred while checking if any of the provisioned nodes are moved to warmcache state after scheduling for MAF job: " + jobid);
					}
				}
			}
			
			
			//validate health 24h ahead
			if (jsonInput.containsKey(JobConstants.PRE_MAINT_GROUPS)) {
				Gson gson = new Gson();
				Type entityType = new TypeToken<List<Entity>>() {}.getType();
				pregroups = gson.fromJson(jsonInput.getString(JobConstants.PRE_MAINT_GROUPS), entityType);
			}			
			if (pregroups.size() > 0) {
				StringBuffer hostlist = new StringBuffer();
				List<String> ccList = new ArrayList<String>();
				for (Entity egroup : pregroups) {
					String group = egroup.get("groupid");
					String jobid = egroup.get("jobid");
					Entity job = MafDao.getJobDetails(jobid);
					String jobOwner = job.get("user");
					if (!ccList.contains(jobOwner)) {
						ccList.add(jobOwner);
					}
					
					List<Entity> fqdnList = MafDao.getPreMaintHostsPerGroup(group);
					for (Entity efqdn : fqdnList) {
						String assetid = efqdn.get("asset");
						String fqdn = efqdn.get("fqdn");
						String type = efqdn.get("type");
						try {
							if (StringUtils.isNotBlank(fqdn)) {
								if (NetworkUtil.ping(fqdn, 1) && StringUtils.equalsIgnoreCase(type, "C3Hypervisor")) {
									PaasResponse r = null;
									boolean healthy = false;
									// perform health check only if salt is online
									PaasResponse p = new PaasResponse("saltStatus", fqdn, null, null, null);
									HashMap<String, String> smap = SaltManager.getInstance().checkSaltStatus(p, fqdn);
									if (StringUtils.equalsIgnoreCase("online", smap.get(fqdn))) {
										LOG.INFO(this, "Checking host health through salt api.");
										SaltManager salt = SaltManager.getInstance();
										int counter = 0;
										boolean failed = false;
										do {
											if (counter > 0) {
												Thread.sleep(SaltManager.RETRY_SEC * 1000);
											}
											counter++;
											String sjid = salt.getJobId(fqdn, PaasContext.getProperty("salt.cmd.maf.health.check"));
											if (sjid != null) {
												Thread.sleep(PaasContext.getIntProperty("salt.health.check.delay", 5) * 1000);
												r = new PaasResponse("bmHealth", fqdn, null, null, null);
												Entity ent = salt.checkHealthStatus(r, fqdn, sjid);
												if(ent == null && r.getStatus().getStatusCode() == SaltManager.NORESPONSE) {
													failed = true;
												} else if (ent.contains("status")) {
													healthy = StringUtils.equals(ent.get("status"), "ok");
													break;
												}
											} else {
												failed = true;
											}
											if(failed) {
												LOG.INFO(this, "Health check attempt: " + counter + ". No response received from salt job: " + sjid + " for: " + fqdn);
											}
										} while (counter<SaltManager.RETRIES && failed);
									} else {
										LOG.INFO(this, "salt status is offline for: " + fqdn + "");
									}
									
									if (!healthy) {
										hostlist.append(fqdn).append("<br/>");
										LOG.INFO(this, "BM health check through salt api failed for: "
												+ fqdn + " : " + r.getStatus().getMessage());
									} /*else {
										if (StringUtils.equalsIgnoreCase(type, "C3Hypervisor")) {
											EntityResponse er = new EntityResponse("disablec3hypervisor", fqdn, null, null, null);
											er.setUser(ctx.getJobStateData().getOwner());
											String rackid = StateServer.getInstance().getRack(assetid, SOURCE.DEFAULT);
											// get HV nova_disable status and write to DB
											String disableStatus = null;
											boolean disable = false;
											if (PhantomManager.getInstance().isHypervisorDisabled(fqdn)) {
												disableStatus = "disabled";
											} else {
												disableStatus = "enabled";
											}
											if (StringUtils.isNotBlank(disableStatus)) {
												MafDao.updateDisableStatus(fqdn, disableStatus);
												if (StringUtils.equals(disableStatus, "enabled")) {
													disable = true;
												}
											}
											if (disable) {
												String tstamp = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date());
												JobsManager.getInstance().disableC3Hypervisor(er, assetid, rackid,
														null, assetid, fqdn, null, null, "MAF maintenance " + tstamp, null,
														PaasContext.getProperty("phantom.offboard.false"), disable);
												LOG.INFO(this, "Disabled HV: " + fqdn);
												Thread.sleep(5000);
											}
										}
									}*/
								} else {
									continue;
								}
							}
						} catch (Exception e) {
							LOG.INFO(this, "Exception validating BM: " + assetid);
						}
					}
					if (fqdnList.size() > 0) {
						MafDao.updateGroupStatus(group, null, null, "validated");
					}
				}
				if (StringUtils.isNotBlank(hostlist.toString())) {
					ctx.changeJobData(JobStatusEnum.EXECUTING, "C3HV Health check failed for: " + hostlist.toString());
					notifyDCA(hostlist.toString(), ccList);
				} else {
					ctx.changeJobData(JobStatusEnum.EXECUTING, "C3HV Health check succeeded");
				}
			} else {
				ctx.changeJobData(JobStatusEnum.EXECUTING, "There are no hosts scheduled 24hrs ahead from now");
			}
			return true;
            
        } catch (Exception xe) {
            String msg = "Exception performing health check on hosts 24 hrs ahead";
            LOG.ERROR(this, xe, msg);
            jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
            ctx.setResult(jsonResult);
            ctx.changeJobData(JobStatusEnum.EXECUTING, xe, msg);
            return false;
        } finally {
            rt.stop();
        }
    }
	
	public void notifyDCA(String hvlist, List<String> ccList) throws Exception {
		StringBuffer ccMem = new StringBuffer();
		String cc = null;
		for (String user : ccList) {
			if (user.indexOf("@") < 0) {
				ccMem.append(user).append(PaasContext.getProperty("ctx.mail.signature")).append(",");
			} else {
				ccMem.append(user).append(",");
			}
		}
		if (StringUtils.isNotBlank(ccMem.toString())) {
			cc = ccMem.toString();
		}
		String emailTo = PaasContext.getProperty("ctx.mail.maf.notify.to");
		String bcc = PaasContext.getProperty("ctx.mail.patch.notify.cc");
		String subject = "Unhealthy BMs identified by MAFShark";
		String description = "The following BMs are found unhealthy according to the salt health_check api. They should be fixed to proceed with MAF maintenance.";
		EmailNotify.notifyUnhealthyC3HV(hvlist, emailTo, cc, bcc, subject, description);
	}
}
