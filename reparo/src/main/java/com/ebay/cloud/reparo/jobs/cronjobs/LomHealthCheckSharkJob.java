package com.ebay.cloud.reparo.jobs.cronjobs;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.apache.commons.lang.StringUtils;

import net.sf.json.JSONObject;

import com.ebay.cloud.reparo.api.data.Entity;

import com.ebay.cloud.reparo.cache.CacheManager;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.index.Index;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.index.SearchIndex;
import com.ebay.cloud.reparo.ipmi.BMC;
import com.ebay.cloud.reparo.ipmi.BMC.BMCFade;
import com.ebay.cloud.reparo.jobs.JobsCronManager;
import com.ebay.cloud.reparo.jobs.JobConstants;

import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobException;

import com.ebay.cloud.reparo.scheduler.SchedulerJob;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.hazelcast.map.IMap;

import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.util.NodeLomHealthUtil;
import com.ebay.cloud.reparo.util.NetworkUtil.OpType;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

public class LomHealthCheckSharkJob extends CronJob implements SchedulerJob {

	private static SchedulerManager s_scheduler = SchedulerManager.getInstance();

	private static Integer CMS_BATCHQUERY_TIMEOUT = 30000;

	// Used with unit tests only!
	public static void setScheduler(SchedulerManager scheduler) {
		s_scheduler = scheduler;
	}

	public Entity describe() {
		return DescribeUtils.describeJob(this.getClass().getSimpleName(), DescribeUtils.JOB_TYPE_SHARK, null,
				PaasContext.getProperty("job.LomHealthCheckShark.describe"));
	}

	@Override
	public void execute(final ExecutionContext ctx) throws JobException {
		CronContext cronContext;

		try {
			cronContext = new CronContext(ctx, s_scheduler);
		} catch (final Exception e) {
			throw new JobException("Failure initializing CronContext", e);
		}

		if (!isValid(ctx, cronContext, JobsCronManager.JOB_LOMHEALTHCHECKSHARK)) {
			return;
		}

		if (!PaasContext.isHealthy() || PaasContext.isSiteOutage()) {
			LOG.WARN(this,
					"Lom health check Shark NOT PERFORMING tasks.  Reparo is not healthy or a site outage is in effect.");
			return;
		}

		long lastrunTime = 0;
		final JSONObject jsonResult = cronContext.getJsonResult();
		if (jsonResult.containsKey(JobConstants.START_TIME)) {
			lastrunTime = Long.parseLong(jsonResult.getString(JobConstants.START_TIME));
		}
		LOG.DEBUG(this, "last time run lom health job :" + lastrunTime);

		SearchIndex sindex = (SearchIndex) IndexManager.getInstance().getIndex(IndexManager.getInstance().getMaster(),
				IndexManager.TYPEAHEAD_INDEX);

		List<Entity> entities = sindex.getList();
		int size = entities.size();

		int assetIndex = 0;

		String parallelGroup = "parallel_group_";
		int parallelCount = 400;
		Map<String, List<BMCFade>> parallelMap = new HashMap<>();
		for (int i = 0; i < size; i++) {
			Entity entity = entities.get(i);
			if (entity.getType().equals(IndexManager.ASSET)) {
				BMCFade bmc = new BMCFade(entity.get(StateConstants.RACKID), entity.getName(),
						entity.get(StateConstants.MANUFACTURER), entity.get(StateConstants.MAC),
						entity.get(StateConstants.ETHMAC), entity.get(StateConstants.HEALTHSTATUS),entity.get(StateConstants.SKU));
				String parallelGroupKey = parallelGroup + i % parallelCount;
				List<BMCFade> tempList = null;
				if (parallelMap.containsKey(parallelGroupKey)) {
					tempList = parallelMap.get(parallelGroupKey);
				} else {
					tempList = new ArrayList<>();
				}
				tempList.add(bmc);
				parallelMap.put(parallelGroupKey, tempList);
				assetIndex++;
			}
		}
		LOG.INFO(this, "total asset :" + assetIndex + ",total group:" + parallelMap.keySet().size());

		LOG.INFO(this, "parallel load lom/spc of asset start");
		long startTime = System.currentTimeMillis();
		List<Future<Boolean>> futures = new ArrayList<>();
		ExecutorService eService = PaasContext.newFixedThreadPool(250, 3000);
		for (Map.Entry<String, List<BMCFade>> entry : parallelMap.entrySet()) {
			final List<BMCFade> temList = entry.getValue();
			Future<Boolean> future = eService.submit(new Callable<Boolean>() {
				@Override
				public Boolean call() throws Exception {
					StringBuffer queryStr = new StringBuffer();
					queryStr.append("Asset[@resourceId in (");
					int tmpSize = temList.size();
					if (tmpSize == 0)
						return true;

					Map<String, BMCFade> mapGroup = new HashMap<>();
					for (int i = 0; i < tmpSize; i++) {
						BMCFade bmc = temList.get(i);
						mapGroup.put(bmc.getAssetId(), bmc);
						if (i < tmpSize - 1) {
							queryStr.append("\"").append(bmc.getAssetId()).append("\",");
						} else {
							queryStr.append("\"").append(bmc.getAssetId()).append("\"");
						}
					}
					queryStr.append(")]{@resourceId}");
					String lomQuery = ".asset!AssetServer.lom{@resourceId}+.hostName{@resourceId}";
					String response = NetworkUtil.performCMS(queryStr.toString() + lomQuery, null, OpType.GET, null,
							null, null, null, CMS_BATCHQUERY_TIMEOUT, true, null, null);
					if (StringUtils.isBlank(response)) {
						return false;
					}
					JsonParser jsonParser = new JsonParser();
					JsonObject assetsBmcJsonObject = jsonParser.parse(response).getAsJsonObject();
					JsonArray loms = assetsBmcJsonObject.get("result").getAsJsonArray();

					for (int i = 0; i < loms.size(); i++) {
						try {
							JsonObject tp = loms.get(i).getAsJsonObject();
							String assetid = tp.get("resourceId").getAsString();

							JsonObject lomObject = tp.get("asset!AssetServer").getAsJsonArray().get(0).getAsJsonObject()
									.get("lom").getAsJsonObject();
							if (null != lomObject) {
								mapGroup.get(assetid).setLomip(lomObject.get("resourceId").getAsString());
								JsonObject fqdnObject = lomObject.get("hostName").getAsJsonObject();
								if (null != fqdnObject) {
									mapGroup.get(assetid).setLomFqdn(fqdnObject.get("resourceId").getAsString());
								}
							}
						} catch (Exception e) {

						}

					}

					String spcQuery = ".asset!AssetServer.networkControllers{@resourceId}.port.networkPorts!Vlan.subnets.members!PolicyGroup{@resourceId}";
					response = NetworkUtil.performCMS(queryStr.toString() + spcQuery, null, OpType.GET, null, null,
							null, null, CMS_BATCHQUERY_TIMEOUT, true, null, null);
					if (StringUtils.isBlank(response)) {
						return false;
					}
					JsonObject assetsSpcObject = jsonParser.parse(response).getAsJsonObject();

					JsonArray spcs = assetsSpcObject.get("result").getAsJsonArray();
					for (int i = 0; i < spcs.size(); i++) {
						try {
							JsonObject tp = spcs.get(i).getAsJsonObject();
							String assetid = tp.get("resourceId").getAsString();

							BMCFade bmc = mapGroup.get(assetid);
							JsonArray networkCtrls = tp.get("asset!AssetServer").getAsJsonArray().get(0)
									.getAsJsonObject().get("networkControllers").getAsJsonArray();
							if (null != networkCtrls) {
								for (int j = 0; j < networkCtrls.size(); j++) {
									try {
										JsonObject netctrl = networkCtrls.get(j).getAsJsonObject();
										String spc = netctrl.get("port").getAsJsonObject().get("networkPorts!Vlan")
												.getAsJsonArray().get(0).getAsJsonObject().get("subnets")
												.getAsJsonArray().get(0).getAsJsonObject()
												.get("members!PolicyGroup").getAsJsonArray().get(0)
												.getAsJsonObject().get("resourceId").getAsString();
										if (StringUtils.isNotBlank(spc) && netctrl.get("resourceId").getAsString().equalsIgnoreCase(bmc.getMac())) {
											break;
										}
										bmc.setSpcEndPoint(spc);
									} catch (Exception e) {
										
									}

								}
							}
						} catch (Exception e) {

						}
					}

					return true;
				}
			});
			futures.add(future);
		}
		int failureBatchCount = 0;
		try {
			for (Future<Boolean> f : futures) {
				if (!f.get(30, TimeUnit.MINUTES)) {
					failureBatchCount++;
				}
			}
			LOG.INFO(this, "failure batch count is " + failureBatchCount);
		} catch (Exception e) {
			LOG.ERROR(this, "failure shut down executor");
		} finally {
			LOG.INFO(this, "shut down eservice");
			eService.shutdownNow();
		}

		LOG.INFO(this, "parallel load lom/spc of asset end,take " + (System.currentTimeMillis() - startTime) / 1000
				+ " seconds.");
		List<BMCFade> allBMCs = null;
		for (Map.Entry<String, List<BMCFade>> entry : parallelMap.entrySet()) {
			if (null == allBMCs) {
				allBMCs = entry.getValue();
			} else {
				allBMCs.addAll(entry.getValue());
			}

		}
		LOG.INFO(this, "start health check");
		NodeLomHealthUtil.healthCheckResult(allBMCs);
		final long curTime = (new Date()).getTime() / 1000;
		jsonResult.put(JobConstants.START_TIME, curTime);
		cronContext.setResult(jsonResult);
		LOG.DEBUG(this, "LomHealthCheckSharkJob fired");
	}

}
