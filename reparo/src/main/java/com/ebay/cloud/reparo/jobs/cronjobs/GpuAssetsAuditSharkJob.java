package com.ebay.cloud.reparo.jobs.cronjobs;

import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.apache.commons.dbutils.ResultSetHandler;
import org.apache.http.HttpResponse;
import org.apache.http.client.methods.HttpGet;
import org.apache.http.util.EntityUtils;

import org.apache.commons.lang3.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.GpuAssetStats;
import com.ebay.cloud.reparo.bm.management.DefaultPerfromRequest;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.DBAccess;
import com.ebay.cloud.reparo.index.BuildTickets;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.ipmi.BMC;
import com.ebay.cloud.reparo.ipmi.MiniOSIPMITool;
import com.ebay.cloud.reparo.jira.JiraClient;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobsCronManager;
import com.ebay.cloud.reparo.lcm.LifeCycleManager;
import com.ebay.cloud.reparo.lifemanagement.AssetBreakfixTicketAudit;
import com.ebay.cloud.reparo.lifemanagement.GpuAssetsAuditAccess;
import com.ebay.cloud.reparo.salt.SaltManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobException;
import com.ebay.cloud.reparo.scheduler.SchedulerJob;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.snow.SnowClient;
import com.ebay.cloud.reparo.snow.service.TraceAndSnowService;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.ecam.EcamClient;
import com.ebay.cloud.reparo.util.CustomHttpClient;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import net.sf.json.JSONObject;

/**
 * GpuAssetsAuditSharkJob: to collect all data for GPU assets report
 */
public class GpuAssetsAuditSharkJob extends CronJob implements SchedulerJob {
	private static SchedulerManager s_scheduler = SchedulerManager.getInstance();
	public static final String OWNER = "GpuAssetsAuditSharkJob";

	public static void setScheduler(SchedulerManager scheduler) {
		s_scheduler = scheduler;
	}

	@Override
	public Entity describe() {
		return DescribeUtils.describeJob(this.getClass().getSimpleName(),
			DescribeUtils.JOB_TYPE_SHARK,
			null,
			PaasContext.getProperty("job.GpuAssetsAuditShark.describe"));
	}

	@Override
	public void execute(ExecutionContext ctx) throws JobException {
		CronContext cronContext;
		try {
			cronContext = new CronContext(ctx, s_scheduler);
		} catch (final Exception e) {
			throw new JobException("Failure initializing CronContext", e);
		}

		if (!isValid(ctx, cronContext, JobsCronManager.JOB_GPUASSETSAUDITSHARK)) {
			LOG.WARN(this,
				"GpuAssetsAuditShark NOT PERFORMING tasks, Reparo is not healthy or a site outage is in effect."
			);
			return;
		}

		final JSONObject jsonResult = cronContext.getJsonResult();
		final long start = (new Date()).getTime() / 1000;
		jsonResult.put(JobConstants.START_TIME, start);

		LOG.INFO(this, "GpuAssetsAuditSharkJob Start.");

		jsonResult.put(JobConstants.START_TIME, start);
		Map<String,String> gpuTypeMap = new HashMap<String,String>();
		Collections.synchronizedMap(gpuTypeMap);
		Map<String, Integer> sherlockLostByNode = new HashMap<String, Integer>();
		try {
			sherlockLostByNode = insertGpuServerAuditFromSherlock(gpuTypeMap);
		} catch (Exception e) {
			LOG.ERROR(this, e, "GpuAssetsAuditSharkJob sherlock sync failed: " + e.getMessage());
		}
		final long sherlockdone = (new Date()).getTime() / 1000;
		LOG.INFO(this, "GpuAssetsAuditSharkJob sherlock done take "+(sherlockdone-start)/60+" minutes");
		try {
			insertGpuServerAuditFromTessMetricsFallback(gpuTypeMap, sherlockLostByNode);
		} catch (Exception e) {
			LOG.ERROR(this, e, "GpuAssetsAuditSharkJob tess metrics fallback failed: " + e.getMessage());
		}
		final long tessdone = (new Date()).getTime() / 1000;
		LOG.INFO(this, "GpuAssetsAuditSharkJob tess(sherlock) done take "+(tessdone-start)/60+" minutes");

		ExecutorService executor = PaasContext.newFixedThreadPool(150, 90000);
		List<Future<Void>> futures = new ArrayList<Future<Void>>();
		EntityResult assetList = IndexManager.getInstance().find(IndexManager.getMaster(), "asset*",
				999999, true);
		String healthyFilter = "computetype:=Warm Cache";
		final EntityResult warmCacheList = assetList.applyFilter(healthyFilter, false);
		for (int i = 0; i < warmCacheList.getResult().size(); i++) {
			final String asset = warmCacheList.getResult().get(i).getName();
			final String lomIP = warmCacheList.getResult().get(i).get(StateConstants.LOMIP);
			final String ethmac = warmCacheList.getResult().get(i).get(StateConstants.ETHMAC);
			if (StringUtils.isBlank(ethmac) || StringUtils.equalsIgnoreCase(ethmac, "n/a")
					|| StringUtils.equalsIgnoreCase(ethmac, "null")) {
				LOG.INFO(this, "ethmac is null, continue with >>> " + i + "(" + asset + ")");
				continue;
			}
			final String manufacturer = warmCacheList.getResult().get(i).get(StateConstants.MANUFACTURER);
			final String mac = warmCacheList.getResult().get(i).get(StateConstants.MAC);
			final String rackId = warmCacheList.getResult().get(i).get(StateConstants.RACKID);
			final String sku = warmCacheList.getResult().get(i).get(StateConstants.SKU);
			if(!(StringUtils.startsWithIgnoreCase(sku, "GPU")||StringUtils.containsIgnoreCase(sku, "-GPU")||StringUtils.containsIgnoreCase(sku, "_GPU"))) {
				LOG.INFO(this, "skip to scan non-gpu asset>>> " + asset);
				continue;
			}
			String gpuTypeTmp = null;
			gpuTypeTmp = overrideGpuTypeBySku(sku);
			if (StringUtils.isBlank(gpuTypeTmp)) {
				if (gpuTypeMap.containsKey(sku)) {
					gpuTypeTmp = gpuTypeMap.get(sku);
				} else {
					gpuTypeTmp = StateServer.getInstance().getGPUTypeBySKU(sku);
				}
			}
			if (StringUtils.isNoneBlank(gpuTypeTmp)) {
				gpuTypeMap.put(sku, gpuTypeTmp);
			}
			final String gpuType = gpuTypeTmp;
			LOG.INFO(this, "start to scan gpu asset>>> " + i + "(" + asset + ")");
			final int index = i;
			futures.add(executor.submit(new Callable<Void>() {
				public Void call() throws Exception {
					try {

						BMC bmc = new BMC(rackId, asset, manufacturer, mac, ethmac, null, null, null);
						if (StringUtils.isNotBlank(lomIP)) {
							bmc.setLomIp(lomIP);
						}
						String ethip = bmc.getETHMACIP();
						if (StringUtils.isBlank(ethip) || StringUtils.equalsIgnoreCase(ethip, "n/a")
								|| StringUtils.equalsIgnoreCase(ethip, "null")) {
							LOG.INFO(this, "gpumetrics "+index+">>>ethip is null on asset>>" + asset);
							return null;
						}
						MiniOSIPMITool miniostool = new MiniOSIPMITool(lomIP, ethip);
						Boolean saltIsOnline = SaltManager.getInstance().miniosIsOnline(asset);

						boolean sshMinios = false;
						boolean success = false;
						if (saltIsOnline) {
							LOG.INFO(this, "gpumetrics "+index+">>>salt is online @" + ethip + " on " + asset);
							int retry = 1;
							while (retry > 0) {
								String response = null;
								try {
									response = SaltManager.getInstance().runLocalShortJob(asset, "git_clone.sh",
											"gitclone https://git.vip.ebay.com/dca master hw-diag", 30);
								} catch (Exception ignore) {
								}
								if (!StringUtils.isBlank(response) && response.contains("done.")) {									
									success = true;
									break;
								} else {
									try {
										response = miniostool.sshMiniosExec("./git_clone.sh",
												"gitclone https://git.vip.ebay.com/dca master hw-diag", 30, false);
										if (!StringUtils.isBlank(response) && response.contains("done.")) {											
											success = true;
											break;
										}
									} catch (Exception ignore) {
									}
								}

								String command = "ls";
								String args = "./hw-diag/hw-diagnose.sh";
								response = null;
								try {
									response = SaltManager.getInstance().runNormalCommandShortJob(asset, command, args,
											10);
								} catch (Exception ignore) {
								}

								if (!StringUtils.isBlank(response) && response.contains("hw-diagnose.sh")
										&& !response.toLowerCase().contains("no such file or directory")) {
									LOG.INFO(this, "gpumetrics "+index+">>>git clone completed successfully.");
									success = true;
									break;
								}

								retry--;
								try {
									if (retry > 0) {
										Thread.sleep(60 * 1000);
									}
								} catch (InterruptedException e) {
									e.printStackTrace();
								}
							}

							if (!success) {								
								LOG.INFO(this, "gpumetrics "+index+">>>git clone failed due to salt job failed");
							}else {
								LOG.INFO(this, "gpumetrics "+index+">>>git clone success");
							}
						} else {
							LOG.INFO(this, "gpumetrics "+index+">>>salt is not available, fail over to ssh @" + ethip + " on " + asset);

							String resp = miniostool.sshMiniosExec("ls", "", 5, false);							
							if (StringUtils.isBlank(resp) || resp.startsWith("CONNERROR") || resp.startsWith("ERROR")) {
								
							} else {
								sshMinios = true;
								int retry = 1;
								while (retry > 0) {

									String response = miniostool.sshMiniosExec("./git_clone.sh",
											"gitclone https://git.vip.ebay.com/dca master hw-diag", 30, false);
									if (!StringUtils.isBlank(response) && response.contains("done.")) {										
										success = true;
										break;
									}

									String command = "ls";
									String args = "./hw-diag/hw-diagnose.sh";

									response = miniostool.sshMiniosExec(command, args, 10, false);
									if (!StringUtils.isBlank(response)
											&& !StringUtils.containsIgnoreCase(response, "ERROR")
											&& response.contains("hw-diagnose.sh")
											&& !response.toLowerCase().contains("no such file or directory")) {										
										success = true;
										break;
									}

									retry--;
									try {
										if (retry > 0) {
											Thread.sleep(60 * 1000);
										}
									} catch (InterruptedException e) {
										e.printStackTrace();
									}
								}

								

							}
							if (success) {								
								LOG.INFO(this, "gpumetrics "+index+">>>git clone success");
							}else {
								LOG.INFO(this, "gpumetrics "+index+">>>git clone failed due to salt not online and ssh minios failover failed."+resp);
							}

						}

						if (success) {
							String command = "./hw-diag/gpu/gpuHealthCheck.sh";
							String args = "";
							String resp = null;

							if (sshMinios) {
								resp = miniostool.sshMiniosExec(command, args, 660, false);								
							} else {
								try {
									resp = SaltManager.getInstance().runNormalCommandShortJob(asset, command, args,
											660);
								} catch (Exception ignore) {
								}
								if (StringUtils.isBlank(resp)) {
									resp = miniostool.sshMiniosExec(command, args, 660, false);									
								}
							}
							if (StringUtils.isBlank(resp) || resp.trim().startsWith("[Failure]")) {
								LOG.INFO(this, "gpumetrics "+index+">>>gpu check failed with response: " + resp);
							} else {
								LOG.INFO(this, "gpumetrics "+index+">>>check succeed>>>"+resp);
								int eccErrCount = StringUtils.countMatches(resp, "Uncorr ECC");
								int lowPowCount = StringUtils.countMatches(resp, "Insufficiently powered");
								int lostCount = 0;
								String errMsg = "";
								int errMsgIdx = resp == null ? -1 : resp.indexOf("nvidia',");
								if (errMsgIdx >= 0) {
									errMsg = resp.substring(errMsgIdx + "nvidia',".length()).trim();
								}
								if (errMsg != null && errMsg.length() > 5000) {
									errMsg = errMsg.substring(0, 5000);
								}
							    Pattern p = Pattern.compile("returns\\s+(\\d+).*?only\\s+list\\s+(\\d+)");
							    Matcher m = p.matcher(resp);

							    if (m.find()) {
								    int wisbcount = Integer.parseInt(m.group(1));
								    int wiricount = Integer.parseInt(m.group(2));
							    	lostCount = wisbcount - wiricount;
							    	if(lostCount<0) {
							    		lostCount = 0;
							    	}
							    }
							    LOG.INFO(this, "gpumetrics "+index+">>>db insert on status : " + asset);
								try {
								final String sku = warmCacheList.getResult().get(index).get(StateConstants.SKU);
								final String rr = warmCacheList.getResult().get(index).get(StateConstants.RESERVED_RESOURCE);
								final String healthstatus = warmCacheList.getResult().get(index).get(StateConstants.HEALTHSTATUS);
								final int totalGpuNumber = PaasContext.getIntProperty(
									"job.GpuAssetsAuditShark.expectedGpuCount",
									8
								);
								String safeAsset = asset == null ? "" : asset.replace("'", "''");
								String safeRackId = rackId == null ? "" : rackId.replace("'", "''");
								String safeSku = sku == null ? "" : sku.replace("'", "''");
								String safeRr = rr == null ? "" : rr.replace("'", "''");
								String safeHealthstatus = healthstatus == null ? "" : healthstatus.replace("'", "''");
								String safeComputeType = "Warm Cache";
								String safeGpuType = gpuType == null ? "" : gpuType.replace("'", "''");
								String sql = "INSERT INTO reparo_gpu_assets_audit (asset_id, rack_id, gpu_type, compute_type, sku, reserved_resource, health_status, gpu_eccerror_count, gpu_lowpower_count, gpu_lost_count, gpu_total_number) "
									+ "VALUES ('" + safeAsset + "','" + safeRackId + "','" + safeGpuType + "','" + safeComputeType + "','" + safeSku + "','" + safeRr + "','" + safeHealthstatus + "'," + eccErrCount + "," + lowPowCount + "," + lostCount + "," + totalGpuNumber + "," + "') "
									+ "ON DUPLICATE KEY UPDATE "
									+ "rack_id=VALUES(rack_id), "
									+ "gpu_type=VALUES(gpu_type), "
									+ "compute_type=VALUES(compute_type), "
									+ "sku=VALUES(sku), "
									+ "reserved_resource=VALUES(reserved_resource), "
									+ "health_status=VALUES(health_status), "
									+ "gpu_eccerror_count=VALUES(gpu_eccerror_count), "
									+ "gpu_lowpower_count=VALUES(gpu_lowpower_count), "
									+ "gpu_lost_count=VALUES(gpu_lost_count), "
									+ "gpu_total_number=VALUES(gpu_total_number), ";
								int rowsUpdated = DBAccess.update(sql);
								if (rowsUpdated > 0) {
									LOG.INFO(this, "gpu metrics added wc sql to batch>>> " + sql);
								} else {
									throw new Exception("gpu tess metrics no rows updated on assetid>>>" + asset);
								}
								} catch (Exception e) {
									LOG.ERROR(this, e,
											"error db insert on status :" + asset + e.getMessage());
								}

							}
						}

					} catch (Exception e) {
						LOG.ERROR(this, e, "gpumetrics "+index+">>>Failure querying metrics on assetid>>>" + asset + e.getMessage());
					}
					return null;
				}
			}));
		}

		try {
			executor.shutdown();
			executor.awaitTermination(5, TimeUnit.HOURS);
		} catch (Exception e) {
			LOG.ERROR(this, "GpuAssetsAuditSharkJob warmcache sync timeout");
		} finally {
			executor.shutdownNow();
		}

        // delete old power usage data for gpu racks
        String deleteSql = "DELETE FROM reparo_gpu_rack_power WHERE update_time < DATE_SUB(CURRENT_TIMESTAMP, INTERVAL 1 WEEK)";
        int status = DBAccess.update(deleteSql);
        if (status <= 0) {
            LOG.ERROR(this, "Failed delete old power usage data from TABLE reparo_gpu_rack_power");
        }

        String gpuRackListSql = "SELECT DISTINCT rack_id FROM reparo_gpu_assets_audit";
        List<GpuAssetStats> gpuRackList = DBAccess.query(GpuAssetStats.class, gpuRackListSql);

        if (gpuRackList == null || gpuRackList.isEmpty()) {
            LOG.ERROR(this, "No GPU rack found in reparo_gpu_assets_audit table");
        } else {
            for (GpuAssetStats rack : gpuRackList) {
                String rackId = rack.getRack_id();
                String locationId = Validator.getRackLocation(rackId);

                try {
                    LOG.INFO(this, "Querying ECAM PI system for power usage of rack: " + rackId + ", location: " + locationId);
                    // Query power usage of GPU rack from ECAM PI system
                    Map<EcamClient.POWER_VALUE, String> values = EcamClient.getRackValues(locationId);

                    String avg24hr = values.get(EcamClient.POWER_VALUE.AVG_24HR);
                    String max24hr = values.get(EcamClient.POWER_VALUE.MAX_24HR);
                    String avgWeekly = values.get(EcamClient.POWER_VALUE.AVG_WEEKLY);
                    String maxWeekly = values.get(EcamClient.POWER_VALUE.MAX_WEEKLY);

                    String safeRackId = rackId == null ? "" : rackId.replace("'", "''");
                    String sql = "INSERT INTO reparo_gpu_rack_power (rack_id, avg_24hr_watts, max_24hr_watts, avg_weekly_watts, max_weekly_watts, update_time) "
                            + "VALUES ('" + safeRackId + "','" + avg24hr + "','" + max24hr + "','" + avgWeekly + "','" + maxWeekly + "', CURRENT_TIMESTAMP) "
                            + "ON DUPLICATE KEY UPDATE "
                            + "rack_id=VALUES(rack_id), "
                            + "avg_24hr_watts=VALUES(avg_24hr_watts), "
                            + "max_24hr_watts=VALUES(max_24hr_watts), "
                            + "avg_weekly_watts=VALUES(avg_weekly_watts), "
                            + "max_weekly_watts=VALUES(max_weekly_watts), "
                            + "update_time=CURRENT_TIMESTAMP";
                    status = DBAccess.update(sql);
                    if (status <= 0) {
                        LOG.ERROR(this, "Failed insert in DB " + sql);
                    }
                } catch (Exception ex) {
                    LOG.ERROR(this, ex, "Failed to get power usage for rack " + rackId);
                }
            }
        }

		try {
			// Query idle racks from ECAM PI system
			ArrayList<Map<EcamClient.POWER_VALUE, String>> values = EcamClient.getIdleRackValues();

			LOG.INFO(this, "Number of Idle racks queried from ECAM PI system: " + values.size());

			if (!values.isEmpty()) {
				// delete old power usage data for idle racks
				deleteSql = "DELETE FROM reparo_idle_rack_power";
				status = DBAccess.update(deleteSql);
				if (status <= 0) {
					LOG.ERROR(this, "Failed delete old power usage data from TABLE reparo_idle_rack_power");
				}
			}

			for (Map<EcamClient.POWER_VALUE, String> rackValues : values) {
				String locationId = rackValues.get(EcamClient.POWER_VALUE.LOCATION_ID);
				String rackId = Validator.getRack(locationId);
				if (rackId == null) {
					LOG.ERROR(this, "Failed to convert locationId to rackId: " + locationId);
					continue;
				}
				String platform = rackValues.get(EcamClient.POWER_VALUE.PLATFORM);
				String sku = rackValues.get(EcamClient.POWER_VALUE.SKU);
				String rackOnboarded = rackValues.get(EcamClient.POWER_VALUE.RACK_ONBOARDED);
				String avg24hr = rackValues.get(EcamClient.POWER_VALUE.AVG_24HR);
				String max24hr = rackValues.get(EcamClient.POWER_VALUE.MAX_24HR);
				String avgWeekly = rackValues.get(EcamClient.POWER_VALUE.AVG_WEEKLY);
				String maxWeekly = rackValues.get(EcamClient.POWER_VALUE.MAX_WEEKLY);
				String assetsTotal = rackValues.get(EcamClient.POWER_VALUE.ASSETS_TOTAL);
				String assetsUsed = rackValues.get(EcamClient.POWER_VALUE.ASSETS_USED);
				String assetsFree = rackValues.get(EcamClient.POWER_VALUE.ASSETS_FREE);

				int assetsWarmCache = 0;
				int assetsColdCache = 0;
				int assetsProvisioned = 0;
				int assetsAllocated = 0;
				try {
					EntityResult assets = StateServer.getInstance().assets(rackId, true, StateServer.SOURCE.DEFAULT);
					List<Entity> rackAssetList = assets != null ? assets.getResult() : null;
					if (rackAssetList != null) {
						for (Entity asset : rackAssetList) {
							String capacityState = asset.get(StateConstants.CAPACITY_STATE);
							if (capacityState == null) {
								continue;
							}
							switch (capacityState) {
								case "WarmCache":
									assetsWarmCache++;
									break;
								case "ColdCache":
									assetsColdCache++;
									break;
								case "Provisioned":
									assetsProvisioned++;
									break;
								case "Allocated":
									assetsAllocated++;
									break;
								default:
									break;
							}
						}
					}
				} catch (Exception ex) {
					LOG.WARN(this, "Skipping capacity state extraction for rack " + rackId + ": " + ex.getMessage());
				}

				String safeRackId = rackId.replace("'", "''");
				String sql = "INSERT INTO reparo_idle_rack_power (rack_id, platform, sku, rack_onboarded_days, avg_24hr_watts, max_24hr_watts, avg_weekly_watts, max_weekly_watts, assets_total, assets_used, assets_free, assets_provisioned, assets_allocated, assets_warmcache, assets_coldcache, update_time) "
						+ "VALUES ('" + safeRackId + "','" + platform + "','" + sku + "','" + rackOnboarded + "','" + avg24hr + "','" + max24hr + "','" + avgWeekly + "','" + maxWeekly + "','" + assetsTotal + "','" + assetsUsed + "','" + assetsFree + "','" + assetsProvisioned + "','" + assetsAllocated + "','" + assetsWarmCache + "','" + assetsColdCache + "', CURRENT_TIMESTAMP) "
						+ "ON DUPLICATE KEY UPDATE "
						+ "rack_id=VALUES(rack_id), "
						+ "platform=VALUES(platform), "
						+ "sku=VALUES(sku), "
						+ "rack_onboarded_days=VALUES(rack_onboarded_days), "
						+ "avg_24hr_watts=VALUES(avg_24hr_watts), "
						+ "max_24hr_watts=VALUES(max_24hr_watts), "
						+ "avg_weekly_watts=VALUES(avg_weekly_watts), "
						+ "max_weekly_watts=VALUES(max_weekly_watts), "
						+ "assets_total=VALUES(assets_total), "
						+ "assets_used=VALUES(assets_used), "
						+ "assets_free=VALUES(assets_free), "
						+ "assets_provisioned=VALUES(assets_provisioned), "
						+ "assets_allocated=VALUES(assets_allocated), "
						+ "assets_warmcache=VALUES(assets_warmcache), "
						+ "assets_coldcache=VALUES(assets_coldcache), "
						+ "update_time=CURRENT_TIMESTAMP";
				status = DBAccess.update(sql);
				if (status <= 0) {
					LOG.ERROR(this, "Failed insert in DB " + sql);
				}
			}
		} catch (Exception ex) {
			LOG.ERROR(this, ex, "Failed to get idle power racks");
		}

		final long end = (new Date()).getTime() / 1000;
        LOG.INFO(this, "GpuAssetsAuditSharkJob all done take "+(end-start)/60+" minutes");



		boolean enabled = PaasContext.getBooleanProperty(
			"job.GpuAssetsAuditShark.breakfixlog.enable",
			PaasContext.getBooleanProperty("remediation.breakfixlog.enable", true)
		);
		if (enabled) {
			updateBreakfixHistoryLog();
		} else {
			LOG.INFO(this, "GpuAssetsAuditSharkJob disabled by config.");
		}

		final long end2 = (new Date()).getTime() / 1000;
		LOG.INFO(this, "GpuAssetsAuditSharkJob take " + (end2 - start) / 60 + " minutes");

		cronContext.setResult(jsonResult);
		LOG.INFO(this, "GpuAssetsAuditSharkJob Done.");
	}

	private Map<String, Integer> insertGpuServerAuditFromSherlock(Map<String, String> gpuTypeMap) throws Exception {
		Map<String, Integer> lostByNode = new HashMap<String, Integer>();
		final String endpoint = PaasContext.getProperty(
			"job.GpuAssetsAuditShark.sherlock.endpoint",
			"https://query.metrics.sherlock.vip.ebay.com/api/v1/query"
		);
		
		
		final int expectedGpuCount = PaasContext.getIntProperty(
			"job.GpuAssetsAuditShark.expectedGpuCount",
			8
		);
		final String promql = PaasContext.getProperty(
			"job.GpuAssetsAuditShark.sherlock.capacityPromql",
			"(kube_node_status_capacity{_namespace_=\"kubestate\", resource=~\"nvidia.+\"} * on(node) group_left(label_dedicated) kube_node_labels{_namespace_=\"kubestate\", label_dedicated=\"gpu\"}) "
				+ "or on(node) "
				+ "label_replace((kube_node_labels{_namespace_=\"kubestate\", label_dedicated=\"gpu\"} unless on(node) kube_node_status_capacity{_namespace_=\"kubestate\", resource=~\"nvidia.+\"}) * 0, \"resource\", \"nvidia_missing\", \"node\", \".*\")"
		);

		LOG.INFO(this, "GpuAssetsAuditSharkJob sherlock query start");
		String body = sherlockInstantQuery(endpoint, promql, NetworkUtil.DATA_TIMEOUT);
		JsonObject root = new JsonParser().parse(body).getAsJsonObject();
		if (root == null || !root.has("data")) {
			throw new IOException("Unexpected Sherlock response (no data)");
		}
		JsonObject data = root.getAsJsonObject("data");
		JsonArray results = data == null ? null : data.getAsJsonArray("result");
		if (results == null) {
			throw new IOException("Unexpected Sherlock response (no data.result)");
		}

		Map<String, Double> adjustedByNode = new HashMap<String, Double>();
		for (JsonElement el : results) {
			if (el == null || !el.isJsonObject()) {
				continue;
			}
			JsonObject resultObj = el.getAsJsonObject();
			JsonObject metric = resultObj.getAsJsonObject("metric");
			if (metric == null) {
				continue;
			}
			String node = metric.has("node") ? metric.get("node").getAsString() : null;
			String resource = metric.has("resource") ? metric.get("resource").getAsString() : null;
			if (StringUtils.isBlank(node) || StringUtils.isBlank(resource)) {
				continue;
			}
			double value = parsePrometheusSampleValue(resultObj);
			if (Double.isNaN(value)) {
				continue;
			}
			double divisor = getNvidiaAdjustmentDivisor(resource);
			double adjusted = value / divisor;
			Double existing = adjustedByNode.get(node);
			double newTotal = (existing == null ? 0.0 : existing.doubleValue()) + adjusted;
			adjustedByNode.put(node, newTotal);
			LOG.INFO(this, "GpuAssetsAuditSharkJob sherlock parsed node>>>" + node + ">>>" + adjusted + ">>>" + newTotal);
		}

		LOG.INFO(this, "GpuAssetsAuditSharkJob sherlock parsed nodes=" + adjustedByNode.size());

		if (adjustedByNode.isEmpty()) {
			return lostByNode;
		}

		List<String> sqlBatch = new ArrayList<String>(adjustedByNode.size());
		try {
			for (Entry<String, Double> entry : adjustedByNode.entrySet()) {
				String fqdn = entry.getKey();
				double adjusted = entry.getValue() == null ? Double.NaN : entry.getValue();
				double adjustedCapped = Double.isNaN(adjusted) ? Double.NaN : Math.min((double) expectedGpuCount, adjusted);
				int adjustedRounded = Double.isNaN(adjustedCapped) ? 0 : (int) Math.floor(adjustedCapped);
				if (adjustedRounded < 0) {
					adjustedRounded = 0;
				} else if (adjustedRounded > expectedGpuCount) {
					adjustedRounded = expectedGpuCount;
				}
				int lost = expectedGpuCount - adjustedRounded;
				if (lost < 0) {
					lost = 0;
				} else if (lost > expectedGpuCount) {
					lost = expectedGpuCount;
				}

				Entity server = findServerByFqdn(fqdn);
				Entity assetIndex = null;
				Entity cmsAsset = null;
				String asset = null;
				String rackid = null;
				String computeType = null;
				String sku = null;
				String rr = null;
				String adminstatus = null;
				String healthstatus = null;

				if (server != null) {
					asset = server.get(StateConstants.ASSETID);
					rackid = server.get(StateConstants.RACKID);
					computeType = server.get(StateConstants.COMPUTETYPE);
					sku = server.get(StateConstants.SKU);
					rr = server.get(StateConstants.RESERVED_RESOURCE);
					adminstatus = server.get(StateConstants.ADMINSTATUS);
					healthstatus = server.get(StateConstants.HEALTHSTATUS);
				} else {
					LOG.WARN(this, "Sherlock node not found in server index, fallback to CMS: " + fqdn);
					cmsAsset = findAssetFromCmsByFqdn(fqdn);
					asset = cmsAsset == null ? null : cmsAsset.get("resourceId");
					if (StringUtils.isBlank(asset)) {
						LOG.WARN(this, "Sherlock node missing asset id from CMS, skip insert: " + fqdn);
						continue;
					}
					assetIndex = findAssetByAssetId(asset);
					Entity meta = assetIndex != null ? assetIndex : cmsAsset;
					if (meta != null) {
						rackid = meta.get(StateConstants.RACKID);
						computeType = meta.get(StateConstants.COMPUTETYPE);
						sku = meta.get(StateConstants.SKU);
						rr = meta.get(StateConstants.RESERVED_RESOURCE);
						adminstatus = meta.get(StateConstants.ADMINSTATUS);
						healthstatus = meta.get(StateConstants.HEALTHSTATUS);
					}
				}

				if (StringUtils.isBlank(asset)) {
					continue;
				}

				String gpuType = null;
				if (StringUtils.isNotBlank(sku)) {
					gpuType = overrideGpuTypeBySku(sku);
					if (StringUtils.isBlank(gpuType) && gpuTypeMap.containsKey(sku)) {
						gpuType = gpuTypeMap.get(sku);
					}
					if (StringUtils.isBlank(gpuType)) {
						gpuType = StateServer.getInstance().getGPUTypeBySKU(sku);
					}
					if (StringUtils.isNoneBlank(gpuType)) {
						gpuTypeMap.put(sku, gpuType);
					}
				}

				String safeAsset = asset.replace("'", "''");
				String safeRackid = rackid == null ? "" : rackid.replace("'", "''");
				String safeComputeType = computeType == null ? "" : computeType.replace("'", "''");
				String safeSku = sku == null ? "" : sku.replace("'", "''");
				String safeRr = rr == null ? "" : rr.replace("'", "''");
				String safeAdminstatus = adminstatus == null ? "" : adminstatus.replace("'", "''");
				String safeHealthstatus = healthstatus == null ? "" : healthstatus.replace("'", "''");
				String safeGpuType = gpuType == null ? "" : gpuType.replace("'", "''");
				String safeFqdn = normalizeFqdn(fqdn).replace("'", "''");
				int eccerror = 0;
				int lowpowercount = 0;

				String sql = "INSERT INTO reparo_gpu_assets_audit (asset_id, rack_id, gpu_type, compute_type, sku, reserved_resource, admin_status, health_status, fqdn, gpu_eccerror_count, gpu_lowpower_count, gpu_lost_count, gpu_total_number) "
					+ "VALUES ('" + safeAsset + "','" + safeRackid + "','" + safeGpuType + "','" + safeComputeType + "','" + safeSku + "','" + safeRr + "','" + safeAdminstatus + "','" + safeHealthstatus + "','" + safeFqdn + "'," + eccerror + "," + lowpowercount + "," + lost + "," + expectedGpuCount + ") "
					+ "ON DUPLICATE KEY UPDATE "
					+ "rack_id=VALUES(rack_id), "
					+ "gpu_type=VALUES(gpu_type), "
					+ "compute_type=VALUES(compute_type), "
					+ "sku=VALUES(sku), "
					+ "reserved_resource=VALUES(reserved_resource), "
					+ "admin_status=VALUES(admin_status), "
					+ "health_status=VALUES(health_status), "
					+ "fqdn=VALUES(fqdn), "
					+ "gpu_eccerror_count=VALUES(gpu_eccerror_count), "
					+ "gpu_lowpower_count=VALUES(gpu_lowpower_count), "
					+ "gpu_lost_count=VALUES(gpu_lost_count), "
					+ "gpu_total_number=VALUES(gpu_total_number)";
				sqlBatch.add(sql);
				LOG.INFO(this, "gpu metrics generated sherlock sql>>> " + sql);
				lostByNode.put(normalizeFqdn(fqdn), lost);
			}

			if (!sqlBatch.isEmpty()) {
				long existingRows = 0;
				try {
					Long c = DBAccess.query(new ResultSetHandler<Long>() {
						@Override
						public Long handle(java.sql.ResultSet rs) throws java.sql.SQLException {
							if (rs.next()) {
								return rs.getLong(1);
							}
							return 0L;
						}
					}, "SELECT COUNT(*) FROM reparo_gpu_assets_audit");
					existingRows = c == null ? 0L : c.longValue();
				} catch (Exception e) {
					LOG.WARN(this, "GpuAssetsAuditSharkJob unable to get existing reparo_gpu_assets_audit count: " + e.getMessage());
				}

				int newRows = sqlBatch.size();
				double minRatio = 0.50;
				int minNewRows = 100;				
				double ratio = existingRows <= 0 ? 1.0 : ((double) newRows) / ((double) existingRows);
				boolean shouldClean = existingRows > 0 && newRows >= minNewRows && ratio >= minRatio;
				if (shouldClean) {
					LOG.INFO(this, "GpuAssetsAuditSharkJob cleaning reparo_gpu_assets_audit before insert. existingRows=" + existingRows + ", newRows=" + newRows + ", ratio=" + ratio);
					int rowsUpdated = DBAccess.update("DELETE FROM reparo_gpu_assets_audit");
					if (rowsUpdated <= 0) {
						throw new Exception("GpuAssetsAuditSharkJob clean step no rows affected before insert.");
					}
				}

				int successCount = 0;
				List<String> updateList = new ArrayList<String>();
				int batchCount = 0;
				for (String batchSql : sqlBatch) {
					updateList.add(batchSql);
					batchCount++;
					if (batchCount % 200 == 0) {
						for (String sql : updateList) {
							int rowsUpdated = DBAccess.update(sql);
							if (rowsUpdated > 0) {
								successCount++;
							} else {
								throw new Exception("GpuAssetsAuditSharkJob sherlock sql no rows updated.");
							}
						}
						updateList.clear();
					}
				}
				if (!updateList.isEmpty()) {
					for (String sql : updateList) {
						int rowsUpdated = DBAccess.update(sql);
						if (rowsUpdated > 0) {
							successCount++;
						} else {
							throw new Exception("GpuAssetsAuditSharkJob sherlock sql no rows updated.");
						}
					}
					updateList.clear();
				}
				if (successCount != sqlBatch.size()) {
					LOG.INFO(this, "GpuAssetsAuditSharkJob sherlock sql partial success: " + successCount + "/" + sqlBatch.size());
				}
			}
		} finally {
		}
		return lostByNode;
	}

	private Entity findAssetFromCmsByFqdn(String fqdn) {
		if (StringUtils.isBlank(fqdn)) {
			return null;
		}
		try {
			Entity asset = StateServer.getInstance().getAssetFromFQDN(fqdn);
			if (asset != null) {
				return asset;
			}
		} catch (Exception ignore) {
		}
		try {
			Entity asset = StateServer.getInstance().getAssetFromFQDN(fqdn.toLowerCase());
			if (asset != null) {
				return asset;
			}
		} catch (Exception ignore) {
		}
		return null;
	}

	private Entity findAssetByAssetId(String assetId) {
		if (StringUtils.isBlank(assetId)) {
			return null;
		}
		try {
			EntityResult res = IndexManager.getInstance().find(IndexManager.getMaster(), "asset:" + assetId.toLowerCase(), 1, false);
			return res == null ? null : res.getFirst();
		} catch (Exception ignore) {
			return null;
		}
	}

	private void insertGpuServerAuditFromTessMetricsFallback(Map<String, String> gpuTypeMap, Map<String, Integer> sherlockLostByNode) {
		ExecutorService executor = PaasContext.newFixedThreadPool(100, 90000);
		List<Future<Void>> futures = new ArrayList<Future<Void>>();
		EntityResult sresult = IndexManager.getInstance().find(IndexManager.getMaster(),"server*", 999999, true);
		if (sresult != null && sresult.getTotalNum() > 0) {
			for (final Entity e : sresult.getResult()) {
				if(!(StringUtils.startsWithIgnoreCase(e.get(StateConstants.SKU), "GPU")||StringUtils.containsIgnoreCase(e.get(StateConstants.SKU), "-GPU")||StringUtils.containsIgnoreCase(e.get(StateConstants.SKU), "_GPU"))) {
					continue;
				}
				futures.add(executor.submit(new Callable<Void>() {
					public Void call() throws Exception {
						String asset = null;
						String localFqdn = null;
						try {
							asset = e.get(StateConstants.ASSETID);
							String rackid = e.get(StateConstants.RACKID);
							localFqdn = e.getName();
							String computeType = e.get(StateConstants.COMPUTETYPE);
							String sku = e.get(StateConstants.SKU);
							String gpuType = null;
							if (StringUtils.isNotBlank(sku)) {
								gpuType = overrideGpuTypeBySku(sku);
								if (StringUtils.isBlank(gpuType) && gpuTypeMap.containsKey(sku)) {
									gpuType = gpuTypeMap.get(sku);
								}
								if (StringUtils.isBlank(gpuType)) {
									gpuType = StateServer.getInstance().getGPUTypeBySKU(sku);
								}
								if (StringUtils.isNoneBlank(gpuType)) {
									gpuTypeMap.put(sku, gpuType);
								}
							}
							String rr = e.get(StateConstants.RESERVED_RESOURCE);
							String adminstatus = e.get(StateConstants.ADMINSTATUS);
							String healthstatus = e.get(StateConstants.HEALTHSTATUS);

							if (StringUtils.containsIgnoreCase(localFqdn, "tess")) {
								String url = "http://" + localFqdn + ":10556/metrics";
								String resp = null;
								try {
									resp = NetworkUtil.performTessMetric(url, null, NetworkUtil.OpType.GET, null, null, 1000, false);
								} catch (Exception ignore) {
									resp = null;
								}
								if (StringUtils.isNotBlank(resp)) {
									String[] res = resp.split("\n");
									int lowpowercount = 0;
									int eccerror = 0;
									int lost = 0;
									for (String r : res) {
										if (StringUtils.startsWithIgnoreCase(r, "node_problem_detector_gpu_insufficiently_powered_errors_count")) {
											String value = r.substring(r.indexOf("}")+1).trim();
											if (StringUtils.equalsIgnoreCase("1", value)) {
												lowpowercount++;
											}
										} else if (StringUtils.startsWithIgnoreCase(r, "node_problem_detector_gpu_lost_count")) {
											String value = r.substring(r.indexOf("}")+1).trim();
											if (StringUtils.equalsIgnoreCase("1", value)) {
												lost++;
											}
										} else if (StringUtils.startsWithIgnoreCase(r, "node_problem_detector_gpu_unacceptable_ecc_errors_count")) {
											String value = r.substring(r.indexOf("}")+1).trim();
											if (StringUtils.equalsIgnoreCase("1", value)) {
												eccerror++;
											}
										}
									}

									String normalized = normalizeFqdn(localFqdn);
									if (sherlockLostByNode != null && sherlockLostByNode.containsKey(normalized)) {
										Integer sherlockLost = sherlockLostByNode.get(normalized);
										if (sherlockLost != null) {
											lost = sherlockLost.intValue();
										}
									}

									if (StringUtils.isNotBlank(asset)) {
										String safeAsset = asset.replace("'", "''");
										String safeRackid = rackid == null ? "" : rackid.replace("'", "''");
										String safeComputeType = computeType == null ? "" : computeType.replace("'", "''");
										String safeSku = sku == null ? "" : sku.replace("'", "''");
										String safeRr = rr == null ? "" : rr.replace("'", "''");
										String safeAdminstatus = adminstatus == null ? "" : adminstatus.replace("'", "''");
										String safeHealthstatus = healthstatus == null ? "" : healthstatus.replace("'", "''");
										String safeGpuType = gpuType == null ? "" : gpuType.replace("'", "''");
										String safeFqdn = normalizeFqdn(localFqdn).replace("'", "''");
										final int totalGpuNumber = PaasContext.getIntProperty(
											"job.GpuAssetsAuditShark.expectedGpuCount",
											8
										);
										String sql = "INSERT INTO reparo_gpu_assets_audit (asset_id, rack_id, gpu_type, compute_type, sku, reserved_resource, admin_status, health_status, fqdn, gpu_eccerror_count, gpu_lowpower_count, gpu_lost_count, gpu_total_number) "
											+ "VALUES ('" + safeAsset + "','" + safeRackid + "','" + safeGpuType + "','" + safeComputeType + "','" + safeSku + "','" + safeRr + "','" + safeAdminstatus + "','" + safeHealthstatus + "','" + safeFqdn + "'," + eccerror + "," + lowpowercount + "," + lost + "," + totalGpuNumber + ") "
											+ "ON DUPLICATE KEY UPDATE "
											+ "rack_id=VALUES(rack_id), "
											+ "gpu_type=VALUES(gpu_type), "
											+ "compute_type=VALUES(compute_type), "
											+ "sku=VALUES(sku), "
											+ "reserved_resource=VALUES(reserved_resource), "
											+ "admin_status=VALUES(admin_status), "
											+ "health_status=VALUES(health_status), "
											+ "fqdn=VALUES(fqdn), "
											+ "gpu_eccerror_count=VALUES(gpu_eccerror_count), "
											+ "gpu_lowpower_count=VALUES(gpu_lowpower_count), "
											+ "gpu_lost_count=VALUES(gpu_lost_count), "
											+ "gpu_total_number=VALUES(gpu_total_number)";
										int rowsUpdated = DBAccess.update(sql);
										if (rowsUpdated > 0) {
											LOG.INFO(this, "gpu metrics added tess sql to batch>>> " + sql);
										} else {
                                            throw new Exception("gpu tess metrics no rows updated on assetid>>>" + asset);
										}
									}
								}
							}
						} catch (Exception ex) {
							LOG.ERROR(this, ex, "Failure querying gpu tess metrics on assetid>>>" + asset +" with fqdn>>>"+localFqdn+">>>"+ ex.getMessage());
						}
						return null;
					}
				}));
			}

			try {
				executor.shutdown();
				executor.awaitTermination(3, TimeUnit.HOURS);
			} catch (Exception ignore) {
			} finally {
				executor.shutdownNow();
			}
		}
	}

	private static String normalizeFqdn(String fqdn) {
		return fqdn == null ? "" : fqdn.trim().toLowerCase();
	}

	private static String overrideGpuTypeBySku(String sku) {
		if (StringUtils.isBlank(sku)) {
			return null;
		}
		String upper = sku.trim().toUpperCase();
		if (upper.contains("GPU4G10") || upper.contains("GPU6G10")) {
			return "H200";
		}
		if (upper.contains("GPU3G10")) {
			return "H100";
		}
		if (upper.contains("GPU3G8") || upper.contains("GPU3G7") || upper.contains("GPU3G6")) {
			return "V100";
		}
		if (upper.contains("ECP-GPU3-G9") || upper.contains("ECP-GPU3N-G9")) {
			return "A100";
		}
		return null;
	}

	private Entity findServerByFqdn(String fqdn) {
		if (StringUtils.isBlank(fqdn)) {
			return null;
		}
		try {
			EntityResult res = IndexManager.getInstance().find(IndexManager.getMaster(), "server:" + fqdn, 1, false);
			Entity first = res == null ? null : res.getFirst();
			if (first != null) {
				return first;
			}
		} catch (Exception ignore) {
		}
		try {
			EntityResult res = IndexManager.getInstance().find(IndexManager.getMaster(), "server:" + fqdn.toLowerCase(), 1, false);
			Entity first = res == null ? null : res.getFirst();
			if (first != null) {
				return first;
			}
		} catch (Exception ignore) {
		}
		return null;
	}

	private static String sherlockInstantQuery(String endpoint, String promql, int timeoutMs) throws Exception {
		String url = endpoint + "?query=" + java.net.URLEncoder.encode(promql, "UTF-8");
		CustomHttpClient client = NetworkUtil.getHttpClient(timeoutMs, true);
		HttpGet get = new HttpGet(url);
		get.setHeader("Accept", "application/json");
		String tfToken = DefaultPerfromRequest.getTrustFabricToken();
		get.setHeader("X-EBAY-TF-AUTHORIZATION", "Bearer "+tfToken);		
		HttpResponse resp = client.execute(get);
		int status = resp.getStatusLine() == null ? -1 : resp.getStatusLine().getStatusCode();
		String body = resp.getEntity() == null ? "" : EntityUtils.toString(resp.getEntity(), "UTF-8");
		if (status != 200) {
			throw new IOException("Sherlock query failed. HTTP " + status + ". URL=" + endpoint + ". Body=" + body);
		}
		return body;
	}

	private static double getNvidiaAdjustmentDivisor(String resource) {
		if (StringUtils.isBlank(resource)) {
			return 1.0;
		}
		if (resource.startsWith("nvidia_com_mig_1g")) {
			return 7.0;
		}
		if (resource.startsWith("nvidia_com_mig_2g")) {
			return 3.0;
		}
		if (resource.startsWith("nvidia_com_mig_3g")) {
			return 2.0;
		}
		return 1.0;
	}

	private static double parsePrometheusSampleValue(JsonObject resultObj) {
		if (resultObj == null || !resultObj.has("value")) {
			return Double.NaN;
		}
		JsonArray value = resultObj.getAsJsonArray("value");
		if (value == null || value.size() < 2) {
			return Double.NaN;
		}
		try {
			return Double.parseDouble(value.get(1).getAsString());
		} catch (Exception e) {
			return Double.NaN;
		}
	}
	
	private void updateBreakfixHistoryLog() {
		try {
			EntityResult er = IndexManager.getInstance().find(
				IndexManager.getMaster(),
				"asset*Maintenance",
				200000,
				true
			);

			final List<Entity> results = Collections.synchronizedList(new ArrayList<Entity>());
			ExecutorService executor = PaasContext.newFixedThreadPool(100, 90000);
			List<Future<Void>> futures = new ArrayList<Future<Void>>();

			if (er != null && er.getTotalNum() > 0) {
				for (Entity s : er.getResult()) {
					final String assetId = s.get(StateConstants.ASSETID);
					final String computeType = s.get(StateConstants.COMPUTETYPE);
					final String manufacturer = s.get(StateConstants.MANUFACTURER);
					final String sku = s.get(StateConstants.SKU);
					if(!StringUtils.containsIgnoreCase(sku, "GPU")) {
						LOG.INFO(this, "skip to scan ticket for non-gpu asset>>> " + assetId);
						continue;
					}
					List<Entity> tickets = LifeCycleManager.getInstance().getTicketsFromTraceOrSnow(assetId);
					if (tickets != null && tickets.size() > 0) {
						for (final Entity ticket : tickets) { // already sorted by date desc
							try {
								if (ticket == null) {
									continue;
								}
								boolean resolved = "TRUE".equalsIgnoreCase(ticket.get("resolved"));
								if (resolved) {
									continue;
								}
								if (!BuildTickets.TYPE_BREAKFIX.equalsIgnoreCase(ticket.get("tickettype"))) {
									continue;
								}

								futures.add(executor.submit(new Callable<Void>() {
									public Void call() throws Exception {
										String ticketId = ticket.get(StateConstants.TICKET_ID);
										String resolution = ticket.get("resolution");
										String pending_status = ticket.get("pending_on");
										if ("vendor".equalsIgnoreCase(pending_status)) {
											if (StringUtils.isNotBlank(manufacturer)) {
												pending_status = pending_status + "(" + manufacturer + ")";
											}
										}
										SnowClient sClient = SnowClient.getService();
										int days = -2;
										String category = null;
										if (pending_status != null && (pending_status.startsWith("NETWK") || pending_status.startsWith("RESTR")
											|| pending_status.startsWith("SASRV") || pending_status.startsWith("CHNGE")
											|| pending_status.startsWith("SITES"))) {
											days = TraceAndSnowService.getService().openDays(pending_status);
										} else if (pending_status != null
											&& (pending_status.startsWith("NSE-") || pending_status.startsWith("INFRAOPS-")
												|| pending_status.startsWith("HWSUPP-") || pending_status.startsWith("CCC-")
												|| pending_status.startsWith("TESS-") || pending_status.startsWith("SHWE-")
												|| pending_status.startsWith("ILCM-") || pending_status.startsWith("CLCM-")
												|| pending_status.startsWith("COMP-") || pending_status.startsWith("CLDINFRA-")
												|| pending_status.startsWith("HADP-")
												|| pending_status.startsWith("APDSUPPORT-"))) {
											days = JiraClient.getJiraClient().openDays(pending_status);
										} else if (SnowClient.isSnowSCTicket(pending_status)) {
											days = sClient.openDays(pending_status);
											category = sClient.getCategoryById(pending_status);
										}
										if (StringUtils.isNotBlank(category)) {
											pending_status += "(" + category + ")";
										}
										if (days == -1) {
											pending_status += "(closed)";
											try {
												// TraceAndSnowService.getService().updateTicket(ticketId, "For VALIDATION", "Pending verify " + pending_status);
											} catch (Exception ignore) {
											}
										}

										String ticket_status = ticket.get("sysadminservice_status");
										String requester_login = ticket.get("requester_login");
										String create_timestamp = ticket.get("create_timestamp");
										String ticket_number = ticket.get("sctask_number");
										if (create_timestamp != null && create_timestamp.length() > 18) {
											create_timestamp = create_timestamp.substring(0, 19);
										}
										String message = null;
										try {
											message = TraceAndSnowService.getService().getLastReparoMessageForBreakfixTraceTicket(ticketId);
											Pattern p = Pattern.compile(".*HARDWARE\\{(.*\\*\\*Disk error detected.*?)\\}.*", Pattern.DOTALL);
											Matcher m = p.matcher(message);
											if (m.matches()) {
												String value = m.group(1);
												if (value.length() > 1024) {
													value = value.substring(0, 1024) + "...";
												}
												message = message.replaceFirst("HARDWARE\\{.*\\*\\*Disk error detected.*?\\}",
													"HARDWARE{BurninFailed-" + value + "}");
											}
										} catch (Exception ignore) {
										}

										Entity e = new Entity("RemediationAuditLog", null, null);
										String rackid = "";
										try {
											EntityResult assetResult = IndexManager.getInstance().find(
												IndexManager.getMaster(),
												"asset:" + assetId.toLowerCase(),
												1,
												false
											);
											Entity asset = assetResult.getFirst();
											rackid = asset.get(StateConstants.RACKID);
										} catch (Exception ignore) {
										}
										e.set("sku", sku);
										e.set("asset_id", assetId);
										e.set("compute_type", computeType);
										e.set("ticket_id", ticketId);
										e.set("ticket_owner", requester_login);
										e.set("ticket_status", ticket_status);
										e.set("pending_status", pending_status);
										e.set("pending_days", days + "");
										e.set("message", message);
										e.set("resolution", resolution);
										e.set("rack_id", rackid);
										e.set("create_timestamp", create_timestamp);
										e.set("ticket_number", ticket_number);

										results.add(e);
										return null;
									}
								}));
							} catch (Exception ignore) {
							}
						}
					}
				}
				executor.shutdown();
				try {
					executor.awaitTermination(360, TimeUnit.SECONDS);
				} catch (Exception ex) {
					LOG.ERROR(this, "Executor timed out");
					executor.shutdownNow();
				}
			}
			for (Entity e : results) {
				try {
					String assetId = e.get("asset_id");
					String ticketId = e.get("ticket_id");
					String ticketStatus = e.get("ticket_status");
					String pendingStatus = e.get("pending_status");
					int pendingDays = Integer.parseInt(e.get("pending_days"));
					String errorMessage = e.get("message");
					String resolution = e.get("resolution");
					String rackId = e.get("rack_id");
					String createTime = e.get("create_timestamp");
					String ticketNumber = e.get("ticket_number");
					Date utilDate = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").parse(createTime);

					AssetBreakfixTicketAudit breakfixTicketAudit = new AssetBreakfixTicketAudit(
						assetId,
						rackId,
						ticketId,
						ticketNumber,
						new java.sql.Date(utilDate.getTime()),
						new java.sql.Date(System.currentTimeMillis()),
						pendingStatus,
						ticketStatus,
						resolution,
						errorMessage,
						pendingDays
					);
					GpuAssetsAuditAccess.updateBreakfixTicketAudit(breakfixTicketAudit);
				} catch (Exception e1) {
					LOG.ERROR(this, "error: " + e1.getMessage());
				}
			}
		} catch (Exception e) {
			LOG.ERROR(this, "error: " + e.getMessage());
		}
	}
}
