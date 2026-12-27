package com.ebay.cloud.reparo.jobs.cronjobs;

import java.util.Date;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

import net.sf.json.JSONObject;
import org.apache.commons.lang3.StringUtils;
import com.ebay.cloud.reparo.api.Assets;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobUtil;
import com.ebay.cloud.reparo.jobs.JobsCronManager;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobException;
import com.ebay.cloud.reparo.scheduler.SchedulerJob;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.util.LOG;


/**
 * UnbootstrapShark: Automatically unbootstrap the techrefresh racks when there is no workload on them
 *
 */
public class TechrefreshUnbootstrapSharkJob extends CronJob implements SchedulerJob {
	private static SchedulerManager s_scheduler = SchedulerManager.getInstance();
	public static final String OWNER = "TechrefreshUnbootstrapSharkJob";

	//Used with unit tests only!
	public static void setScheduler(SchedulerManager scheduler) {
		s_scheduler = scheduler;
	}

	public Entity describe() {
		return DescribeUtils.describeJob(this.getClass().getSimpleName(),
				DescribeUtils.JOB_TYPE_SHARK, null, PaasContext.getProperty("job.TechrefreshUnbootstrapShark.describe"));
	}

	@Override
	public void execute(ExecutionContext ctx) throws JobException {
		//acquired lock for this shark job
		PaasResponse r = new EntityResponse(JobsCronManager.JOB_TECHREFRESHUNBOOTSTRAPSHARK, JobsCronManager.JOB_TECHREFRESHUNBOOTSTRAPSHARK, null, null, null);
		r.setUser(OWNER);
		CronContext cronContext=null;
		try {
			if (!JobUtil.acquireLockForCronJob(r, JobsCronManager.JOB_TECHREFRESHUNBOOTSTRAPSHARK)){
				return;
			}
			cronContext = new CronContext(ctx, s_scheduler);
			if (!isValid(ctx, cronContext, JobsCronManager.JOB_TECHREFRESHUNBOOTSTRAPSHARK)) {
				LOG.WARN(this, "Unbootstrap Shark NOT PERFORMING tasks, " +
						"Reparo is not healthy or a site outage is in effect.");
				return;
			}
		} catch (final Exception e) {
			throw new JobException("Failure initializing CronContext", e);
		}

		final JSONObject jsonResult = cronContext.getJsonResult();

		int maxJobs = PaasContext.getIntProperty("job.TechrefreshUnbootstrapShark.maxJobs", 2);
		final long curTime = (new Date()).getTime() / 1000;
		jsonResult.put(JobConstants.START_TIME, curTime);
		
		String TFVMSharkRacks = deriveTechrefreshRacks();
		
		try {
			if (StringUtils.isBlank(TFVMSharkRacks)) {
				LOG.INFO(this, "No techrefresh racks derived from typeahead index");
			}
			String[] racks = StringUtils.split(TFVMSharkRacks, ',');
			int count = 0;
			for (String rack : racks == null ? new String[0] : racks) {
				if (count < maxJobs) {
					LOG.INFO(this, "count: " + count);
					if (StateServer.getInstance().isHealthy(r)) {
						EntityResult assets = StateServer.getInstance().assets(rack.trim(), true, StateServer.SOURCE.DEFAULT);
						String lifeCycleStatus = StateServer.getInstance().getRackLifeCycleState(rack, StateServer.SOURCE.DEFAULT);
						if (assets != null && assets.getResult() != null && assets.getResult().size()>0 && StringUtils.isNotBlank(lifeCycleStatus)) {
							LOG.INFO(this, "lifecycle status of rack :" + rack + " is: " + lifeCycleStatus);
							Assets.assetExtensions(r.getSource(), assets);
							// checking the rack state not to be decom, to avoid resubmitting the unbootstrap job
							if (isFree(assets) && !StringUtils.equals(lifeCycleStatus, "decom")) {
								LOG.INFO(this, "Unbootstrap validation succeeded for the rack: " + rack);
								JobsManager.getInstance().unbootstrap(r, rack, null, true, "Dispose", false, "techrefresh");
								count++;
							} else {
								LOG.INFO(this, "Unbootstrap validation failed for the rack: " + rack);
							}
						} else {
							LOG.INFO(this, "Rack is already decommed: " + rack);
						}
					}
				}
			}
		} catch (Exception ex) {
			LOG.ERROR(this, ex, "TechrefreshUnbootstrapSharkJob failed with the exception: " + ex.getMessage());
		}
		LOG.INFO(this, "TechrefreshUnbootstrapShark completed");
		
	}

	private String deriveTechrefreshRacks() {
		Map<String, Integer> totalAssetsByRack = new LinkedHashMap<String, Integer>();
		Map<String, Integer> readyAssetsByRack = new LinkedHashMap<String, Integer>();
		Map<String, String> warmCacheAssetRackMap = new LinkedHashMap<String, String>();
		Map<String, String> warmCacheAssetSubStateMap = new LinkedHashMap<String, String>();
		try {
			EntityResult result = IndexManager.getInstance().find(
					PaasContext.getProperty("indexer.master", "eBay"), "asset*", 999999, true);
			if (result == null || result.getResult() == null || result.getResult().isEmpty()) {
				LOG.INFO(this, "No assets returned from typeahead index for techrefresh rack derivation");
				return "";
			}

			for (Entity asset : result.getResult()) {
				String assetId = asset.get(StateConstants.ASSETID);
				String rackId = asset.get(StateConstants.RACKID);
				if (StringUtils.isBlank(assetId) || StringUtils.isBlank(rackId)) {
					continue;
				}

				incrementCount(totalAssetsByRack, rackId);
				if (StringUtils.equalsIgnoreCase(asset.get("computetype"), "Warm Cache")) {
					if (StringUtils.equalsIgnoreCase(asset.get(StateConstants.HEALTHSTATUS), "seedetail")) {
						incrementCount(readyAssetsByRack, rackId);
					} else {
						warmCacheAssetRackMap.put(assetId, rackId);
						warmCacheAssetSubStateMap.put(assetId, asset.get(StateConstants.CAPACITY_SUBSTATE));
					}
				}else {
					continue;
				}
				
			}

			Map<String, String> indexTechrefreshMap = loadWarmCacheIndexTechrefreshMap(warmCacheAssetSubStateMap);
			for (Map.Entry<String, String> entry : warmCacheAssetRackMap.entrySet()) {
				if (StringUtils.equalsIgnoreCase(indexTechrefreshMap.get(entry.getKey()), "TechRefresh")) {
					incrementCount(readyAssetsByRack, entry.getValue());
				}
			}

			Set<String> techrefreshRacks = new LinkedHashSet<String>();
			for (Map.Entry<String, Integer> entry : totalAssetsByRack.entrySet()) {
				Integer readyCount = readyAssetsByRack.get(entry.getKey());
				if (entry.getValue() != null && entry.getValue().intValue() > 0
						&& readyCount != null && entry.getValue().intValue() == readyCount.intValue()) {
					techrefreshRacks.add(entry.getKey());
				}
			}

			String racks = StringUtils.join(techrefreshRacks, ',');
			LOG.INFO(this, "Derived techrefresh racks from typeahead index>>>" + racks);
			return racks;
		} catch (Exception ex) {
			LOG.ERROR(this, ex, "Failed to derive techrefresh racks: " + ex.getMessage());
		}
		return "";
	}

	private Map<String, String> loadWarmCacheIndexTechrefreshMap(Map<String, String> warmCacheAssetSubStateMap) {
		Map<String, String> indexSubstates = new LinkedHashMap<String, String>();
		if (warmCacheAssetSubStateMap == null || warmCacheAssetSubStateMap.isEmpty()) {
			return indexSubstates;
		}

		for (Map.Entry<String, String> entry : warmCacheAssetSubStateMap.entrySet()) {
			if (StringUtils.isNotBlank(entry.getKey())) {
				indexSubstates.put(entry.getKey(), entry.getValue());
			}
		}
		return indexSubstates;
	}

	private void incrementCount(Map<String, Integer> rackCounts, String rackId) {
		Integer count = rackCounts.get(rackId);
		rackCounts.put(rackId, count == null ? Integer.valueOf(1) : Integer.valueOf(count.intValue() + 1));
	}
	
	private boolean isFree(EntityResult assets) {
		for (Entity asset : assets.getResult()) {
        	if (StringUtils.equals(asset.get(StateConstants.STATE), "used")) {
        		return false;
        	}
        }
        return true;
	}
	
}