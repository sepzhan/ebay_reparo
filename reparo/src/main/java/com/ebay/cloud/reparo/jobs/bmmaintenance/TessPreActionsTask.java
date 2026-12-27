package com.ebay.cloud.reparo.jobs.bmmaintenance;

import java.lang.reflect.Type;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import javax.jms.Connection;
import javax.jms.ConnectionFactory;
import javax.jms.DeliveryMode;
import javax.jms.JMSException;
import javax.jms.MessageProducer;
import javax.jms.Session;
import javax.jms.TextMessage;
import javax.jms.Topic;

import org.apache.activemq.ActiveMQConnectionFactory;
import org.apache.commons.lang.StringUtils;
import org.monstor.client.operations.query.QueryResponse;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.bm.management.GetPodPerfromResponse;
import com.ebay.cloud.reparo.bm.management.PerformResponse;
import com.ebay.cloud.reparo.bm.management.tess.TessClusterInfoDBAccess;
import com.ebay.cloud.reparo.bm.management.tess.TessComputeNode;
import com.ebay.cloud.reparo.bm.management.tess.TessGetMetadataRequest;
import com.ebay.cloud.reparo.bm.management.tess.TessGetPodRequest;
import com.ebay.cloud.reparo.bm.management.tess.TessGetSpecRequest;
import com.ebay.cloud.reparo.bm.management.tess.TessSetCordonRequest;
import com.ebay.cloud.reparo.bm.management.tess.TessSetDiskRemediationRequest;
import com.ebay.cloud.reparo.bm.management.tess.TessSetMaintenanceWindowRequest;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jira.JiraClient;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.patchc3hypervisor.PatchingDao;
import com.ebay.cloud.reparo.nuobject.NuobjectManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateUpdate;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.reflect.TypeToken;

import net.sf.json.JSONArray;
import net.sf.json.JSONObject;

public class TessPreActionsTask {

	private static final RollingTimer Task = RollingTimer.getTimer("JobsManager.TessPreActions", "Move host to SACHECK and set tess maintenance annotation.");

	public static Entity describe() {
		return DescribeUtils.describeStage("TessPreActionsTask", Entity.CMS_SERVICE, "Move host to SACHECK and set tess maintenance annotation.");
	}

	static TessComputeNode getTessComputeNode(String assetid) {
		return getTessComputeNode(assetid, null);
	}

	static TessComputeNode getTessComputeNode(String assetid, JSONObject existingLabels) {
		try {
			TessComputeNode computeNode = TessClusterInfoDBAccess.getClusterByAsset(assetid);
			if (computeNode != null) {
				return computeNode;
			}
		} catch (Exception ex) {
			LOG.ERROR(TessPreActionsTask.class, ex, "Failed to fetch Tess compute node from cache for " + assetid);
		}

		try {
			JSONObject labels = existingLabels;
			if (labels == null) {
				TessGetMetadataRequest request = new TessGetMetadataRequest(assetid);
				PerformResponse response = request.perform();
				if (!response.getStatus()) {
					LOG.ERROR(TessPreActionsTask.class, "GetMetadata request failed for " + assetid + ", response: " + response.getResult());
					return null;
				}
				labels = response.getResult().getJSONObject("response").getJSONObject("labels");
			}

			TessComputeNode computeNode = new TessComputeNode();
			computeNode.setAsset(assetid);
			if (labels.containsKey("dedicated")) {
				computeNode.setDedicated(labels.getString("dedicated"));
			}
			if (labels.containsKey("node.tess.io/node_fqdn")) {
				computeNode.setFqdn(labels.getString("node.tess.io/node_fqdn"));
			}
			return computeNode;
		} catch (Exception ex) {
			LOG.ERROR(TessPreActionsTask.class, ex, "Failed to fetch Tess compute node from API for " + assetid);
			return null;
		}
	}

	static TessComputeNode getCachedTessComputeNode(JSONObject jsonResult, String assetid) {
		if (!jsonResult.containsKey(JobConstants.TESS_ASSET)
				|| !StringUtils.equalsIgnoreCase(assetid, jsonResult.getString(JobConstants.TESS_ASSET))
				|| !jsonResult.containsKey(JobConstants.TESS_DEDICATED)) {
			return null;
		}

		TessComputeNode computeNode = new TessComputeNode();
		computeNode.setAsset(assetid);
		computeNode.setDedicated(jsonResult.getString(JobConstants.TESS_DEDICATED));
		if (jsonResult.containsKey(JobConstants.TESS_FQDN)) {
			computeNode.setFqdn(jsonResult.getString(JobConstants.TESS_FQDN));
		}
		return computeNode;
	}

	static void cacheTessComputeNode(JSONObject jsonResult, TessComputeNode computeNode) {
		if (StringUtils.isNotBlank(computeNode.getAsset())) {
			jsonResult.put(JobConstants.TESS_ASSET, computeNode.getAsset());
		}
		if (StringUtils.isNotBlank(computeNode.getDedicated())) {
			jsonResult.put(JobConstants.TESS_DEDICATED, computeNode.getDedicated());
		}
		if (StringUtils.isNotBlank(computeNode.getFqdn())) {
			jsonResult.put(JobConstants.TESS_FQDN, computeNode.getFqdn());
		}
	}

	public boolean execute(JobContext ctx) throws Exception {

		RollingTimer rt = Task.copy();
		final JSONObject jsonInput = ctx.getJsonInput();
		final JSONObject jsonResult = ctx.getJsonResult();
		String assetid = jsonInput.getString(JobConstants.ASSET);
		
		try {
			rt.start();
			String target = jsonInput.getString(JobConstants.NODE_SERVER);
			String rackid = jsonInput.getString(JobConstants.RACKID);
			String maintId = jsonInput.getString(JobConstants.MAINTENANCE_ID);
			
			jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_TESS_PRE_ACTIONS);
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
				uncordon(assetid, ctx);
				return false;
			}
			
			//ping check
			boolean pingable = NetworkUtil.ping(ip, 2);
			if (!pingable) {
				ctx.changeJobData(JobStatusEnum.EXECUTING, "Host is not pingable.");
				uncordon(assetid, ctx);
				if (StringUtils.equals(maintId, "4") || StringUtils.equals(maintId, "5") || StringUtils.equals(maintId, "10")) {
					jsonResult.put(JobConstants.JOB_COMPLETE, true);
					ctx.setResult(jsonResult);
					return true;
				}
				return false;
			}
			
			//record host details in DB
			String nodeid = MafDao.getNodeId(target);
			PatchingDao.addHostDetails(nodeid, target, ip, type, adminStatus, String.valueOf(pingable), null, "inprogress");
			
			String duration = MafDao.maintDuration(assetid);
			
			//cordon the node (if it was uncordoned during auto-cancellation by pre-maint shark)
			TessGetMetadataRequest req = new TessGetMetadataRequest(assetid);
			PerformResponse mresp = req.perform();
			JSONObject mres = mresp.getResult();
			JSONObject mannotations = mres.getJSONObject("response").getJSONObject("annotations");
			
			String dedicated = null;
			JSONObject metadataLabels = null;
			try {
				metadataLabels = mres.getJSONObject("response").getJSONObject("labels");
				dedicated = metadataLabels.getString("dedicated");
			}catch(Exception ignore) {}
			
			boolean skipCordon = false;
			try {
				if(StringUtils.isBlank(dedicated)) {
					TessComputeNode tci = TessClusterInfoDBAccess.getClusterByAsset(assetid);
					dedicated = tci.getDedicated();
				}					
				if (isSdsOrNuShare(dedicated)) {
					skipCordon = true;
					LOG.INFO(this, "Skipping MAF cordon for " + assetid + " based on dedicated classification: " + dedicated);
				}
			}catch(Exception ignore) {}
			if (!skipCordon) {
				String taintAnnotation = null;
				try {
					taintAnnotation = mannotations.optString("scheduler.alpha.kubernetes.io/taints");
					LOG.INFO(this, "Tess taint annotation for " + assetid + ": " + taintAnnotation);
					JSONArray taints = StringUtils.isBlank(taintAnnotation) ? null : JSONArray.fromObject(taintAnnotation);
					for (int i = 0; taints != null && i < taints.size(); i++) {
						JSONObject taint = taints.optJSONObject(i);
						if (taint != null
								&& StringUtils.equalsIgnoreCase(taint.optString("key"), "dedicated")
								&& isSdsOrNuShare(taint.optString("value"))
								&& StringUtils.equalsIgnoreCase(taint.optString("effect"), "NoSchedule")) {
							skipCordon = true;
							LOG.INFO(this, "Skipping MAF cordon for " + assetid + " based on matching taint: " + taint);
							break;
						}
					}
				}catch(Exception ex) {
					LOG.ERROR(this, ex, "Failed to parse Tess taint annotation for " + assetid + ": " + taintAnnotation);
				}
			}
			
			if(!skipCordon) {
				String reason = null;
				String cdate = null;
				if (mannotations.containsKey("cordon-reason")) {
					reason = mannotations.getString("cordon-reason");
				}
				if (mannotations.containsKey("cordon-date")) {
					cdate = mannotations.getString("cordon-date");
				}
				if (StringUtils.isBlank(reason) && StringUtils.isBlank(cdate)) {
					Entity job = MafDao.getJobByAsset(assetid);
					
					Calendar c = Calendar.getInstance();
					long startsec = c.getTimeInMillis();
					String cstart = new java.sql.Timestamp(startsec).toString();
					String start = cstart.substring(0, cstart.lastIndexOf("."));
					
					c.add(Calendar.MINUTE, Integer.parseInt(duration));
					long endsec = c.getTimeInMillis();
					String cend = new java.sql.Timestamp(endsec).toString();
					String end = cend.substring(0, cend.lastIndexOf("."));
					
					String ticket = openTessTicket(assetid, target, ctx.getJobStateData().getOwner(), job.get("id"), start, end);							
					TessSetCordonRequest setMWRequest = new TessSetCordonRequest(assetid, ticket+":MAF_cordon");
					PerformResponse resp = setMWRequest.perform();
					if (!resp.getStatus()) {
						JiraClient jclient = JiraClient.getJiraClient();
						boolean closed = jclient.closeJiraTicket(ticket, "Closing jira tciket as cordon request failed for "+assetid, ctx.getJobStateData().getOwner());
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Failed to cordon the Tess node (" + assetid + "). Tess api response: "
								+ resp.getResult() + ". " + (closed ? "Closed " + ticket : ""));
					} else {
						MafDao.updateAssetTessJira(assetid, ticket);
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Opened " + ticket + ". Cordoned the node successfully (as it was uncordoned during auto-cancellation by pre-maintenance shark).");
					}
				}
			}
						
			//set tess proactive maintenance annotation
			TessSetMaintenanceWindowRequest setMWRequest = new TessSetMaintenanceWindowRequest(assetid, Integer.parseInt(duration) + 600);
			PerformResponse resp = setMWRequest.perform(3, 10);
			if (resp.getStatus()) {
				ctx.changeJobData(JobStatusEnum.EXECUTING, "Set tess-proactive-maintenance annotation successfully");
			} else {
				LOG.ERROR(this, "Set maintenance annotation failed for " + assetid + ", response: " + resp.getResult());
				ctx.changeJobData(JobStatusEnum.EXECUTING, "Failed to set tess-proactive-maintenance annotation");
			}
			
			// CMS write SACHECK
			if (StringUtils.equals("NORMAL", adminStatus)) {
				StateUpdate.setAdminstatus(ip, "SACHECK", ctx.getJobStateData().getOwner(), "BM maintenance in progress");
				ctx.changeJobData(JobStatusEnum.EXECUTING, "Changed admin status in CMS to SACHECK for: " + ip);
				jsonResult.put(JobConstants.ADMINSTATUS, true);
				ctx.setResult(jsonResult);
			}
			
			//----Record pods ping status before maintenance (in case pods are not drained)
			HashMap<String, String> podStatusMap = new HashMap<String, String>();
			List<String> dbPods = new ArrayList<String>();
       	 	List<String> cassandraPods = new ArrayList<String>();
			//get all pods
			List<Entity> epods = new ArrayList<Entity>();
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
							if (StringUtils.equalsIgnoreCase(namespace, "hub") || StringUtils.equalsIgnoreCase(namespace, "kube-system") || 
									StringUtils.equalsIgnoreCase(namespace, "monitoring")) {
								continue;
							} else {
								JsonObject annotations = podMetadata.getAsJsonObject("annotations");
								JsonObject status = pod.getAsJsonObject("status");
								String phase = status.get("phase").getAsString();
								if (StringUtils.equalsIgnoreCase(phase, "Running")) {
									String podip = status.get("podIP").getAsString();
									String podname = podMetadata.get("name").getAsString();

									Entity epod = new Entity(Entity.MAF_SERVICE, "tessrecord", podip);
									epod.set("ip", podip);
									epod.set("fqdn", podname);
									epods.add(epod);
									
									if (StringUtils.equalsIgnoreCase(namespace, "nosqltess")) {
										String pfqdn = null;
										JsonArray containers = pod.getAsJsonObject("spec").getAsJsonArray("containers");
										if (containers.size() > 0) {
											JsonObject container = containers.get(0).getAsJsonObject();
											JsonObject spod = container.getAsJsonArray("env").get(0).getAsJsonObject();
											if (spod.has("name") && StringUtils.equals(spod.get("name").getAsString(), "HOSTNAME")) {
												pfqdn = spod.get("value").getAsString();
											}
										}
										if (StringUtils.isNotBlank(pfqdn)) {
											dbPods.add(podip + "/" + pfqdn);
											if (pfqdn.startsWith("ca")) {
												cassandraPods.add(podip + "/" + pfqdn);
											}
										}
									}
								}
							}
						} catch (Exception e) {
							LOG.ERROR(this, e, "Exception occurred while fetching one of the pods details for " + assetid);
							continue;
						}
					}
				}
			}
			if (epods.size() > 0) {
				for (Entity e : epods) {
					String pip = e.get("ip");
					//String pfqdn = e.get("fqdn");
					boolean ping = NetworkUtil.ping(pip, 1);
					podStatusMap.put(pip, String.valueOf(ping));
				}
				ctx.changeJobData(JobStatusEnum.EXECUTING, "Recorded ping status of all pods (total: " + epods.size() + ") " + podStatusMap.keySet());
				LOG.INFO(this, "-----pod ping map for " + target + " is " + podStatusMap.toString());
				Gson gson = new Gson();
				Type hmType = new TypeToken<HashMap<String, String>>(){}.getType();
				String podJson = gson.toJson(podStatusMap, hmType);
				jsonResult.put(JobConstants.POD_MAP, podJson);
				ctx.setResult(jsonResult);
			}
			
			if (!dbPods.isEmpty() && dbPods.size() > 0) {
				jsonResult.put(JobConstants.DB_PODS, dbPods);
				ctx.setResult(jsonResult);
				
				//Disable Montage alerts for DB pods
				List<String> amqSent = new ArrayList<String>();
				for (String dbpod : dbPods) {
					String[] evm = dbpod.split("/");
					if (postMsgOnAmq(evm[1], ctx, true)) {
						amqSent.add(evm[1]);
					}
				}
				if (!amqSent.isEmpty() && amqSent.size() > 0) {
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Published message on AMQ to disable alerts in Montage for DB pods: " + amqSent);
				}			
			}
			
			if (!cassandraPods.isEmpty() && cassandraPods.size() > 0) {
				jsonResult.put(JobConstants.CASSANDRA_PODS, cassandraPods);
				ctx.setResult(jsonResult);
			}
			
			//for sds asset, call out of traffic api
			try {
				TessComputeNode tci = getTessComputeNode(assetid, metadataLabels);
				if (tci == null) {
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Unable to identify Tess node " + assetid + " from cache or Tess API. SDS host-out was not performed.");
				} else {
					if(StringUtils.isBlank(dedicated)) {
						dedicated = tci.getDedicated();
					}
					if (StringUtils.isNotBlank(dedicated)) {
						tci.setDedicated(dedicated);
					}
					cacheTessComputeNode(jsonResult, tci);
					ctx.setResult(jsonResult);
					String fqdn = tci.getFqdn();
					if (StringUtils.equalsIgnoreCase(dedicated, "sds") && StringUtils.isBlank(fqdn)) {
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Identified as SDS asset, but Tess did not provide an FQDN. SDS host-out was not performed.");
					} else if (StringUtils.equalsIgnoreCase(dedicated, "sds")) {
						try {
							TessGetSpecRequest reqSpec = new TessGetSpecRequest(assetid);
							PerformResponse sresp = reqSpec.perform();
							JSONObject sres = sresp.getResult();
							String flavor  = sres.getJSONObject("response").getString("flavor");
							LOG.INFO(this, "maf sds asset>>>" + assetid+", flavor>>>"+flavor);
							if(StringUtils.equalsIgnoreCase(flavor, "hdd1g9-minion-nuobject-nvme-v2-tesshv")||StringUtils.equalsIgnoreCase(flavor, "hdd1g9-minion-nuobject-nvme-v2")) {
								TessSetDiskRemediationRequest setDRRequest = new TessSetDiskRemediationRequest(assetid);
								PerformResponse respDR = setDRRequest.perform(2, 10);
								if (respDR.getStatus()) {
									LOG.INFO(this, "maf sds asset " + assetid+" set remediation_breakfix_disk annotation successfully");
									ctx.changeJobData(JobStatusEnum.EXECUTING, "Set storage.tess.io/remediation_breakfix_disk annotation successfully");
								} else {
									LOG.ERROR(this, "Set storage.tess.io/remediation_breakfix_disk annotation failed for " + assetid + ", response: " + respDR.getResult());
									ctx.changeJobData(JobStatusEnum.EXECUTING, "Failed to set storage.tess.io/remediation_breakfix_disk annotation");
								}
								
							}
						}catch(Exception ignore) {}								
						String endpoint = PaasContext.getProperty("nap.sds.endpoint", "https://storage-nap-nuobject2.vip.ebay.com");
						String url = endpoint + "/api/v2/nuobject/hosts/" + NuobjectManager.encodePathSegment(fqdn) + "/out";
						Entity result = NuobjectManager.callOutOfTraffic(fqdn);
						String success = result.get("success");
						if(StringUtils.equalsIgnoreCase(success, "true")) {
							jsonResult.put(JobConstants.SDS_JOB_ID, result.get("jobid"));
							ctx.setResult(jsonResult);
							ctx.changeJobData(JobStatusEnum.EXECUTING, "Identified as SDS asset. Host-out call succeeded. " + url);
						}else {
							String errormsg = result.get("errormsg");
							ctx.changeJobData(JobStatusEnum.EXECUTING, "Identified as SDS asset. Host-out call failed. Url: "+url+" ,Response: " + errormsg + ". Please contact SDS support team at channel. "+PaasContext.getProperty("nuobject.support.dl", "#sds-support"));
							uncordon(assetid, ctx);
							return false;
						}
					}
				}
			}catch(Exception ex) {
				LOG.ERROR(this, ex, "Failed to perform SDS host-out for " + assetid);
				ctx.changeJobData(JobStatusEnum.EXECUTING, "Failed to determine or perform SDS host-out for " + assetid + ": " + ex.getMessage());
			}
			
			
			return true;
		} catch (Exception ex) {
			String status = "Failed to execute pre-maintenance actions";
			LOG.ERROR(this, ex, "Failed to execute pre-maintenance actions: " + ex.getMessage());
			jsonResult.put(JobConstants.REASON, FaultReport.FAULT.CMS.toString());
			jsonResult.put(JobConstants.RESCHEDULE_REASON, "Exception while executing pre-maintenance actions");
			ctx.setResult(jsonResult);
			ctx.changeJobData(JobStatusEnum.EXECUTING, status);
			uncordon(assetid, ctx);
			return false;
		} finally {
			rt.stop();
		}
	}

	private static boolean isSdsOrNuShare(String dedicated) {
		return StringUtils.equalsIgnoreCase(dedicated, "sds")
				|| StringUtils.equalsIgnoreCase(dedicated, "nushare");
	}
	
	public void uncordon(String assetid, JobContext ctx) {
		try {
			String ticket = MafDao.getTessJira(assetid);
			TessSetCordonRequest req = new TessSetCordonRequest(assetid, null);
			PerformResponse res = req.perform();

			String msg = "";
			if (!res.getStatus()) {
				if (StringUtils.isNotBlank(ticket)) {
					msg = " Leaving " + ticket + " open.";
				} else {
					msg = " No Tess ticket was found.";
				}
				ctx.changeJobData(JobStatusEnum.EXECUTING, "Failed to uncordon the tess node." + msg);
			} else {
				if (StringUtils.isNotBlank(ticket)) {
					JiraClient jclient = JiraClient.getJiraClient();
					boolean closed = jclient.closeJiraTicket(ticket, "Scheduled maintenance completed, uncordoned "+assetid, ctx.getJobStateData().getOwner());
					if (closed) {
						msg = "Closed " + ticket + ".";
					} else {
						msg = "Failed to close " + ticket + ".";
					}
				} else {
					msg = "No Tess ticket was found to close.";
				}
				ctx.changeJobData(JobStatusEnum.EXECUTING, "Uncordoned the tess node. " + msg);
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "Exception while uncordoning " + assetid);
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
	
	public static boolean postMsgOnAmq(String fqdn, JobContext ctx, boolean disable) {
		
		final String url = PaasContext.getProperty("montage.url", "tcp://localhost:61616");
		try {
			JSONObject request = new JSONObject();
			request.put("Comments", "zone:intl,expiresafter:" + PaasContext.getIntProperty("montage.alert.suppress.expiration", 1200));
			request.put("Status", "Success");
			request.put("User", ctx.getJobStateData().getOwner());
			request.put("MOClass", "ODB::Node::Server");
			request.put("BusType", "WORKFLOW");
			if (disable) {
				request.put("StepName", "disablealert");
			} else {
				request.put("StepName", "enablealert");
			}
			Date date = new Date();
			SimpleDateFormat dateFormat = new SimpleDateFormat("MM-dd-yyyy HH:mm:ss z");
			String formattedDate = dateFormat.format(date);
			request.put("CurrentTimestamp", formattedDate);
			request.put("RequestResponse", "RES");
			request.put("StepEvent", "Complete Step");
			request.put("MOName", fqdn);
			request.put("Message", "Tessnode hosting this DB pod is undergoing maintenance");
			request.put("EventType", "Maintenance");
			request.put("Client", "Reparo");
			request.put("sessionid", ctx.getJobId().toString());
			request.put("Description", "Tessnode hosting this DB pod is undergoing maintenance");

			final JSONObject msg = new JSONObject();
			msg.put("WorkflowMessage", request);
			
			
			
			ExecutorService executor = Executors.newCachedThreadPool();
			Callable<Boolean> task = new Callable<Boolean>() {
				public Boolean call() throws Exception {
					try {
						ConnectionFactory connectionFactory = new ActiveMQConnectionFactory(url);
						Connection connection = connectionFactory.createConnection(
								PaasContext.getProperty("montage.alert.suppress.username", "amquser"),
								PaasContext.getProperty("montage.alert.suppress.password", "toolsamq"));
						connection.start();

						Session session = connection.createSession(false, Session.AUTO_ACKNOWLEDGE);
						Topic topic = session.createTopic(PaasContext.getProperty("montage.alert.suppress.topic",
								"VirtualTopic.Tools.WorkFlowTopicResponse"));
						MessageProducer producer = session.createProducer(topic);
						producer.setDeliveryMode(DeliveryMode.PERSISTENT);

						TextMessage message = session.createTextMessage();
						message.setText(msg.toString());

						producer.send(message);
						session.close();
						connection.close();
						return true;
					} catch (Exception e) {
						LOG.ERROR(TessPreActionsTask.class, "Exception posting msg on Active MQ for DB pod: " + fqdn +">>>"+e.getMessage());
					}
					return false;
				}
			};
			Future<Boolean> future = executor.submit(task);
			Boolean result = future.get(300, TimeUnit.SECONDS);
			if(result) {
				LOG.INFO(TessPreActionsTask.class, "Published message on AMQ to "+ (disable? "disable" : "enable") + " alert in Montage for DB pod: " + fqdn);
			}
			return result;		

		} catch (Exception e) {
			LOG.ERROR(TessPreActionsTask.class, e, "Exception posting msg on Active MQ for DB pod: " + fqdn);
			return false;
		}
	}
}
