package com.ebay.cloud.reparo.jobs.maf.sharkactions;

import net.sf.json.JSONArray;
import net.sf.json.JSONObject;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.MAF;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.bm.management.PerformResponse;
import com.ebay.cloud.reparo.bm.management.tess.TessGetPodRequest;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.jobs.EmailNotify;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.JobUtil;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.jobs.bmmaintenance.MafDao;
import com.ebay.cloud.reparo.jobs.cronjobs.MAFSharkJob;
import com.ebay.cloud.reparo.jobs.patchc3hypervisor.PatchingDao;
import com.ebay.cloud.reparo.proctor.ProctorManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusDetails;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.snow.SnowClient;
import com.ebay.cloud.reparo.snow.SnowClient.Status;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

public class CreateCRAndTriggerWorkflowTask {

	private static final RollingTimer Task = RollingTimer.getTimer("JobsManager.CreateCRAndTriggerWorkflowTask",
			"Execute MAF CreateCRAndTriggerWorkflowTask");

	public static Entity describe() {
		return DescribeUtils.describeStage("CreateCRAndTriggerWorkflowTask", Entity.SALT_SERVICE, "Execute MAF CreateCRAndTriggerWorkflowTask.");
	}

	public boolean execute(JobContext ctx) throws Exception {
		RollingTimer rt = Task.copy();
		JSONObject jsonResult = ctx.getJsonResult();
		final JSONObject jsonInput = ctx.getJsonInput();
		
		try {
			rt.start();
			jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_TRIGGER_MAF_WORKFLOW);
			jsonResult.put(JobConstants.ID, jsonInput.getString(JobConstants.ID));
			ctx.setResult(jsonResult);
			List<Entity> maintGroups = null;
			List<Entity> cassiniAssets = null;
			
			Gson gson = new Gson();
			Type entityType = new TypeToken<List<Entity>>() {}.getType();
            if (jsonInput.containsKey(JobConstants.MAINT_GROUPS)) {
				maintGroups = gson.fromJson(jsonInput.getString(JobConstants.MAINT_GROUPS), entityType);
            }
            
            if (jsonInput.containsKey(JobConstants.CASSINI_LIST)) {
				cassiniAssets = gson.fromJson(jsonInput.getString(JobConstants.CASSINI_LIST), entityType);
            }
			
            HashMap<String, Entity> maintTypes = MafDao.getMaintTypes();
			for (Entity group : maintGroups) {
				String groupid = group.get("groupid");
				String jobid = group.get("jobid");
				
				Entity job = MafDao.getJobDetails(jobid);
				String cmnd = job.get("cmnd");
				String crmaintId = null;		
				
				List<Entity> assetList = MafDao.getMaintHostsPerGroup(groupid);
				if (assetList.size() == 0) {
					LOG.INFO(this, "Canceling the scheduled batch with all disabled nodes: " + groupid);
					MafDao.updateGroupStatus(groupid, null, null, "canceled");
					continue;
				}
				List<String> fqdnList = new ArrayList<String>();
				List<String> vmList = new ArrayList<String>();
				List<String> shortdbvmList = new ArrayList<String>();
				List<String> dbvmList = new ArrayList<String>();
				List<String> appList = new ArrayList<String>();
				List<String> dbClusterList = new ArrayList<String>();
				/*
				//-----GET the following dbontess mappings only if scheduled tessnodes > 0 to save time?
				ProctorManager pm = ProctorManager.getInstance();
				HashMap<String, String> mongoMap = pm.getNosqlTessPodClusterMapping("mongo");
				HashMap<String, String> mysqlMap = pm.getNosqlTessPodClusterMapping("mysql");
				HashMap<String, String> cassandraMap = pm.getNosqlTessPodClusterMapping("cassandra");
				HashMap<String, String> couchbaseMap = pm.getNosqlTessPodClusterMapping("couchbase");
				*/
				
				for (Entity asset : assetList) {
					if (asset.contains("fqdn") && StringUtils.isNotBlank(asset.get("fqdn"))) {
						if (StringUtils.isBlank(crmaintId)) {
							crmaintId = asset.get("maintid");
						}
						String fqdn = asset.get("fqdn");
						String atype = asset.get("type");
						fqdnList.add(fqdn);
						try {
							List<Entity> virtualMachines = StateServer.getInstance().virtualMachinesOnServer(fqdn, StateServer.SOURCE.DEFAULT).getResult();
							if (virtualMachines.size() > 0) {
								for (Entity vm : virtualMachines) {
									String vfqdn = vm.contains(StateConstants.FQDN) ? vm.get(StateConstants.FQDN) : vm.get(StateConstants.HOSTNAME);
									vmList.add(vfqdn);
								}
								String az = PatchingDao.getAz(fqdn);
								if (StringUtils.isNotBlank(az)) {
									String host = fqdn.substring(0, fqdn.indexOf("."));
									List<String> appListFromDb = PatchingDao.getAppServices(az, host);
									if (appListFromDb.size() > 0) {
										for (String app : appListFromDb) {
											try {
												String[] arr = app.split("/");
												String type = arr[0];
												String value = arr[1];
												String shortvmfqdn = arr[2];
												if (StringUtils.equals(type, "cms")) {
													if (!appList.contains(value)) {
														appList.add(value);
													}
												} else if (StringUtils.equals(type, "db")) {
													if (!dbClusterList.contains(value)) {
														dbClusterList.add(value);
													}
													shortdbvmList.add(shortvmfqdn);
												}
											} catch (Exception e) {
												LOG.ERROR(this, e, "Exception while collecting pool info for pool : " + app
														+ ", for host: " + fqdn + ", to include in the CR.");
												continue;
											}
										}
									}
								}
							}
							/*
							if (StringUtils.equalsIgnoreCase(atype, "TessNode")) {
								//----get vmList(podlist), appList, dbvmList(dbpodslist), dbClusterList
								String assetid = asset.get("asset");
								TessGetPodRequest req = new TessGetPodRequest(assetid);
								PerformResponse resp = req.perform();
								if (resp.getStatus()) {
									JSONObject res = resp.getResult();
									JSONArray pods = res.getJSONArray("response");
									if (pods.size() > 0) {
										for (int i=0; i < pods.size(); i++) {
											try {
												JSONObject pod = pods.getJSONObject(i);
												JSONObject podMetadata = pod.getJSONObject("metadata");
												String namespace = podMetadata.getString("namespace");
												if (StringUtils.equalsIgnoreCase(namespace, "hub") || StringUtils.equalsIgnoreCase(namespace, "kube-system") || 
														StringUtils.equalsIgnoreCase(namespace, "monitoring")) {
													continue;
												}
												JSONObject annotations = podMetadata.getJSONObject("annotations");
												JSONObject status = pod.getJSONObject("status");
												String phase = status.getString("phase");
												if (StringUtils.equalsIgnoreCase(phase, "Running")) {
													String ip = status.getString("podIP");
													//considering pod name as pod fqdn to list in CR
													String podname = podMetadata.getString("name");
													if (StringUtils.isNotBlank(podname)) {
														vmList.add(podname);
													}
													if (StringUtils.equalsIgnoreCase(namespace, "nosqltess")) {
														String pfqdn = null;
														JSONArray containers = pod.getJSONObject("spec").getJSONArray("containers");
														if (containers.size() > 0) {
															JSONObject container = containers.getJSONObject(0);
															JSONObject epod = container.getJSONArray("env").getJSONObject(0);
															if (epod.containsKey("name") && StringUtils.equals(epod.getString("name"), "HOSTNAME")) {
																pfqdn = epod.getString("value");
															}
														}
														if (StringUtils.isNotBlank(pfqdn)) {
															dbvmList.add(pfqdn);
															//get cluster
															String cluster = null;
															if (pfqdn.startsWith("mg")) {
																if (mongoMap.containsKey(pfqdn)) {
																	cluster = mongoMap.get(pfqdn);
																}
															} else if (pfqdn.startsWith("my")) {
																if (mysqlMap.containsKey(pfqdn)) {
																	cluster = mysqlMap.get(pfqdn);
																}
															} else if (pfqdn.startsWith("ca")) {
																if (cassandraMap.containsKey(pfqdn)) {
																	cluster = cassandraMap.get(pfqdn);
																}
															} else if (pfqdn.startsWith("cb")) {
																if (couchbaseMap.containsKey(pfqdn)) {
																	cluster = couchbaseMap.get(pfqdn);
																}
															}
															if (StringUtils.isNotBlank(cluster)) {
																if (!dbClusterList.contains(cluster)) {
																	dbClusterList.add(cluster);
																}
															}
														}													
													} else {
														String app = null;
														if (annotations.containsKey("applicationservice.cms.tess.io/resource-id")) {
															app = annotations.getString("applicationservice.cms.tess.io/resource-id");
														} else if (annotations.containsKey("apps.tess.io/application-service-name")) {
															app = annotations.getString("apps.tess.io/application-service-name");
														} else if (annotations.containsKey("application.tess.io/name")) {
															app = annotations.getString("application.tess.io/name");
														}
														if (StringUtils.isNotBlank(app)) {
															if (!appList.contains(app)) {
																appList.add(app);
															}
														}
													}
												}
											} catch (Exception e) {
												LOG.ERROR(MAF.class, e, "Exception occurred while fetching one of the pods details for " + assetid);
												continue;
											}
										}
									}
								}
							} else {
								List<Entity> virtualMachines = StateServer.getInstance().virtualMachinesOnServer(fqdn, StateServer.SOURCE.DEFAULT).getResult();
								if (virtualMachines.size() > 0) {
									for (Entity vm : virtualMachines) {
										String vfqdn = vm.contains(StateConstants.FQDN) ? vm.get(StateConstants.FQDN) : vm.get(StateConstants.HOSTNAME);
										vmList.add(vfqdn);
									}
									String az = PatchingDao.getAz(fqdn);
									if (StringUtils.isNotBlank(az)) {
										String host = fqdn.substring(0, fqdn.indexOf("."));
										List<String> appListFromDb = PatchingDao.getAppServices(az, host);
										if (appListFromDb.size() > 0) {
											for (String app : appListFromDb) {
												try {
													String[] arr = app.split("/");
													String type = arr[0];
													String value = arr[1];
													String shortvmfqdn = arr[2];
													if (StringUtils.equals(type, "cms")) {
														if (!appList.contains(value)) {
															appList.add(value);
														}
													} else if (StringUtils.equals(type, "db")) {
														if (!dbClusterList.contains(value)) {
															dbClusterList.add(value);
														}
														shortdbvmList.add(shortvmfqdn);
													}
												} catch (Exception e) {
													LOG.ERROR(this, e, "Exception while collecting pool info for pool : " + app
															+ ", for host: " + fqdn + ", to include in the CR.");
													continue;
												}
											}
										}
									}
								}
							} */
						} catch (Exception e) {
							LOG.ERROR(this, e,
									"Exception while collecting pool info for host: " + fqdn + ", to include in the CR.");
							continue;
						}
					}
				}
				
				//creating CR only for provisioned servers
				String transid = null;
				String ticketid = null;
				
				if (fqdnList.size() > 0) {
					Entity tc = MafDao.getTasks(crmaintId);
					//String tasks = tc.get("tasks");
					//String cmnd = tc.get("command");
					String crCategory = tc.get("crcategory");
					String crType = tc.get("crtype");
					String crSubtype = tc.get("crsubtype");
					
					try {
						transid = createAutoCRSnowTicket(jobid + " - " + job.get("name"), job.get("ref_cr"), crCategory, crType, crSubtype, 
								fqdnList, vmList, appList, dbClusterList, job.get("user"));
					} catch (Exception e) {
						LOG.INFO(this, e, "Exception creating CR ticket: " + e.getMessage());
						ctx.changeJobData(JobStatusEnum.EXECUTING, e, "Exception creating CR ticket ");
						return false;
					}
					if (StringUtils.isNotBlank(transid)) {
						SnowClient sClient = SnowClient.getService();
						sClient.updateCRStatus(transid, Status.Implement.name, null);
						Thread.sleep(20000);
						org.codehaus.jettison.json.JSONObject st = sClient.checkCRTicketStatus(transid);
						if (st!=null) {
							ticketid = st.getString("number");
						}
					} else {
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Failed to create CR ticket");
						return false;
					}
					
					try {
						// post alerta msg for dbvmlist
						for (String vfqdn : vmList) {
							if (vfqdn.contains(".")) {
								String shortvm = vfqdn.substring(0, vfqdn.indexOf("."));
								if (shortdbvmList.contains(shortvm)) {
									dbvmList.add(vfqdn);
								}
							}
						}
						if (!dbvmList.isEmpty() && dbvmList.size() > 0) {
							LOG.INFO(this, "DB VMs involved: " + dbvmList);
							String str = dbvmList.toString().substring(1, dbvmList.toString().length() - 1);
							if (ProctorManager.getInstance().postAlertaMsg(str,
									PaasContext.getProperty("paf.dbhosts.alerta.msg"))) {
								LOG.INFO(this, "Notified SEC through Alerta for DB VM(s): " + str);
							}
						}
					} catch (Exception e) {
						LOG.INFO(this, e, "Exception posting alerta msg for DB hosts: " + e.getMessage());
						ctx.changeJobData(JobStatusEnum.EXECUTING, e, "Exception posting alerta msg for DB hosts ");
						//return false; - proceed with maintenance even if this step fails
					}
				}
				
				MafDao.updateGroupStatus(groupid, transid, ticketid, "triggered");
				for (Entity easset : assetList) {
					String assetid = easset.get("asset");
					try {
						String fqdn =  easset.get("fqdn");
						String type =  easset.get("type");
						String az =  easset.get("az");
						String rr =  easset.get("rr");
						String breakfix =  easset.get("breakfix");
						String maintId =  easset.get("maintid");
						String tasks = maintTypes.get(maintId).get("tasks");
						
						String rackid = StateServer.getInstance().rackOnAsset(assetid);
						//----skip/cancel asset if rackid is null
						if (StringUtils.isBlank(rackid)) {
							MafDao.rescheduleNode(assetid, "canceled", null, "Rackid not found in CMS");
							//add uncordon node here?
							continue;
						}
						
						String computeip = null;
						String cos = null;
						if (StringUtils.isNotBlank(fqdn)) {
							EntityResult result = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(),
									"server:" + fqdn, 1, false);
							if (result.getTotalNum() == 1) {
								Entity server = result.getSingle();
								computeip = server.get(StateConstants.IP);
								cos = server.get(StateConstants.CLASS_OF_SERVICE);
							}
						}
						
						PaasResponse p = new PaasResponse("MAF-Maintennace", assetid, null, null, null);
						p.setUser(ctx.getJobStateData().getOwner());
						
						// Skip maintenance if the host is on non-stratus rack
						if (!StateServer.getInstance().isStratusRack(rackid)) {
							LOG.INFO(this, "Found non-stratus host: " + assetid);
							/*
							 * LOG.INFO(this, "Skipping patching on non-stratus host: " + fqdn);
							 * PatchingDao.rescheduleNode(fqdn, "failed", null, "Non-Stratus host");
							 * continue;
							 */
						}
						String jobId = JobsManager.getInstance().BMMaintenanceJob(p, assetid, rackid, computeip, fqdn, type, maintId, tasks, cmnd, az, rr, breakfix, cos);
						LOG.INFO(this, "trigger MAF maintennace workflow on asset: " + assetid + " - jobId is "+jobId);
						LOG.INFO(this, "trigger MAF maintennace workflow on asset: " + assetid + " - p.id is "+p.getId());
						if (StringUtils.isBlank(jobId)) {
							JobStatusDetails runningJob = JobUtil.getRunningJob(assetid);
							if (runningJob != null && runningJob.getId() != null) {
								String runningJobName = runningJob.getId().getName();
								if (StringUtils.equals(runningJobName, "BMMaintenanceJob")
										|| StringUtils.startsWith(runningJobName, "BMMaintenanceJob.")) {
									jobId = runningJob.getId().toString();
									LOG.INFO(this, "Found existing BMMaintenanceJob for asset: " + assetid + " - jobId is " + jobId);
								}
							}
						}
						if (StringUtils.isNotBlank(jobId)) {
							p.setId(jobId);
						}
						if (p.getId().equalsIgnoreCase(assetid)) {
							LOG.INFO(this, "Failed to trigger MAF maintennace workflow on asset: " + assetid + " - jobId is "+jobId);
							MafDao.rescheduleNode(assetid, "rescheduled", null, "Target has a running job");
						} else {
							MafDao.updateNodeStatus(assetid, "inprogress", p.getId());
						}
						Thread.sleep(2000);
					} catch (Exception e) {
						LOG.INFO(this, "Exception triggering MAF maintennace workflow on asset: " + assetid);
					}
				}
			}
			ctx.changeJobData(JobStatusEnum.EXECUTING, "Triggered maintenance workflow on currently scheduled hosts.");
			
			//send email notification for Cassini maintenance
			if (cassiniAssets.size() > 0) {
				notifyCassini(cassiniAssets);
				ctx.changeJobData(JobStatusEnum.EXECUTING, "Sent maintenance start notification to Cassini team.");
			}
			return true;
            
        } catch (Exception xe) {
            String msg = "Exception triggering MAF workflow";
            LOG.ERROR(this, xe, msg);
            jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
            ctx.setResult(jsonResult);
            ctx.changeJobData(JobStatusEnum.EXECUTING, xe, msg);
            return false;
        } finally {
            rt.stop();
        }
    }
	
	public static String createAutoCRSnowTicket(String jobname, String refcr, String category, String type, String subtype, List<String> hostList, List<String> vmList,
			List<String> appList, List<String> dbList, String requester) throws Exception {
		
		List<String> total = new ArrayList<String>();
		if (hostList.size()>0) {
			total.addAll(hostList);
		}
		if (vmList.size()>0) {
			total.addAll(vmList);
		}
		if (appList.size()>0) {
			total.addAll(appList);
		}
		if (dbList.size()>0) {
			total.addAll(dbList);
		}
		String[] cis =  null;
		if (total.size() > 0) {
			cis = total.toArray(new String[total.size()]);
		}
		String actionPlan = "Each server from the list in CIs will be go through the Reparo Maintennace Workflow which will: " +
				"\n1.Ensure all VMs running on the HV are in healthy pools/clusters" +
				"\n2.There are no locked PaaS pools" +
				"\n3.Set SACHECK on production VMs" +
				"\n4.Disable members in LB" +
				"\n5.Stop VMs" +
				"\n6.Perform the specified type of maintenance and Reboot the server" +
				"\n7.Ensure all VMs are running" +
				"\n8.Enable members in LB" +
				"\n9.Remove SACHECK on production VMs";
		String verPlan = "Verification is included in the Maintenance Workflow. Additionally, the operators will monitor the workflow and correct any issues.";
		String rollbackPlan = "In case of issues, the Maintenance Workflows will be paused/cancelled. The servers will be fixed manually by DCTS team.";
		String businessJustification = StringUtils.isBlank(refcr) ? "Security updates/proactive maintenance" : "Please refer to " + refcr;
		String title = StringUtils.isBlank(refcr) ? jobname : (jobname + ". Parent CR: " + refcr); 
		SnowClient sClient = SnowClient.getService();
		String tid = sClient.createCRTicket("MAF job " + title + ". Job owner: " + requester, category, type, subtype, 4*3600, cis, actionPlan, verPlan, rollbackPlan, businessJustification, SnowClient.Environment.Production, "Reparo", null, requester, false, null);
		LOG.INFO(MAFSharkJob.class, "[Result of create CR snow ticket] " + tid);
		return tid;
	}
	
	public static void notifyCassini(List<Entity> assets) throws Exception {
		String to = PaasContext.getProperty("ctx.mail.maf.cassini.notify.to", "DL-eBay-Ops-Search@ebay.com");
		String bcc = PaasContext.getProperty("ctx.mail.maf.notify.to");
		String subject = "Planned Maintenance Started";
		EmailNotify.notifyMaintenanceStart("Peripheral Maintenance", assets, to, bcc, subject);
	}
	
}
