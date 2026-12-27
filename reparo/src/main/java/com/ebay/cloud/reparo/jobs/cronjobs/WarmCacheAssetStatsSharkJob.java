package com.ebay.cloud.reparo.jobs.cronjobs;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.jobs.JobsCronManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobException;
import com.ebay.cloud.reparo.scheduler.SchedulerJob;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.RackAZMapUtil;
import com.ebay.cloud.reparo.db.DailyAzWcAssetRecordsDao;

import net.sf.json.JSONObject;
import org.apache.commons.lang.StringUtils;

import java.text.SimpleDateFormat;
import java.util.*;

public class WarmCacheAssetStatsSharkJob extends CronJob implements SchedulerJob {
    private static SchedulerManager s_scheduler = SchedulerManager.getInstance();
    public static final String OWNER = "WarmCacheAssetStatsShark";

    public Entity describe() {
        return DescribeUtils.describeJob(this.getClass().getSimpleName(),
                DescribeUtils.JOB_TYPE_SHARK,
                null,
                PaasContext.getProperty("job.WarmCacheAssetStatsShark.describe"));
    }
    public static void setScheduler(SchedulerManager scheduler) {
        s_scheduler = scheduler;
    }

    @Override
    public void execute(final ExecutionContext ctx) throws JobException {
        CronContext cronContext;
        try {
            cronContext = new CronContext(ctx, s_scheduler);
        } catch (final Exception e) {
            throw new JobException("Failure initializing CronContext", e);
        }

        if (!isValid(ctx, cronContext, JobsCronManager.JOB_WARMCACHEASSETSTATSSHARK)) {
            return;
        }

        final JSONObject jsonResult = cronContext.getJsonResult();

        try {
            EntityResult result = IndexManager.getInstance().find(PaasContext.getProperty("indexer.master", "eBay"),
                    "asset*", 999999, true);

            Map<String, String> rackAZMap = RackAZMapUtil.getOrLoadRackAZMap();
            Map<String, Integer> azCountMap = new HashMap<>();
            for (Entity en : result.getResult()) {
                String capacityState = en.get("capacitystate");
                String computetype = en.get("computetype");

                if (("WarmCache".equalsIgnoreCase(capacityState) || "ColdCache".equalsIgnoreCase(capacityState))
                        && !"Warm Cache".equalsIgnoreCase(computetype)) {
                    LOG.INFO(this, "--The computetype and capacityState of asset is inconsistent--" +
                            "assetid:" + en.get("assetid") + ",capacityState:" + capacityState + ",computetype:" + computetype);
                }

                String prefix;
                if ("WarmCache".equalsIgnoreCase(capacityState)) {
                    prefix = "WC_";
                } else if ("ColdCache".equalsIgnoreCase(capacityState)) {
                    prefix = "CC_";
                } else {
                    continue;
                }

                String rackId = en.get(StateConstants.RACKID);
                String az = rackAZMap.getOrDefault(rackId, "");
                String azKey = prefix + (StringUtils.isBlank(az) ? "N/A" : az);
                azCountMap.put(azKey, azCountMap.getOrDefault(azKey, 0) + 1);
            }
            String statDate = new SimpleDateFormat("yyyy-MM-dd").format(new Date());
            LOG.INFO(this, "reparing to store daily AZ WC asset records: statDate=" + statDate + ", azCountMap=" + azCountMap);


            DailyAzWcAssetRecordsDao dao = DailyAzWcAssetRecordsDao.getInstance();
            LOG.INFO(this, "reparing to store daily AZ WC asset records: DailyAzWcAssetRecordsDao");
            for (Map.Entry<String, Integer> entry : azCountMap.entrySet()) {
                dao.insertRecord(statDate, entry.getKey(), entry.getValue());
            }
            jsonResult.put("status", "success");
            jsonResult.put("statDate", statDate);
            jsonResult.put("azCountMap", azCountMap);
            LOG.INFO(this, "reparing to store daily AZ WC asset records:WarmCacheAssetStatsSharkJob completed successfully");
        } catch (Exception e) {
            jsonResult.put("status", "failed");
            jsonResult.put("error", e.getMessage());
            LOG.INFO(this, "WarmCacheAssetStatsSharkJob failed" +  e.getMessage());
            throw new JobException("WarmCacheAssetStatsSharkJob failed", e);
        }

        cronContext.setResult(jsonResult);
    }
}