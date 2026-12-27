package com.ebay.cloud.reparo.jobs.cronjobs;

import java.util.Date;
import java.util.List;

import net.sf.json.JSONObject;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.inventorymanagement.InventoryManagementDao;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobUtil;
import com.ebay.cloud.reparo.jobs.JobsCronManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobException;
import com.ebay.cloud.reparo.scheduler.SchedulerJob;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.util.ElasticSearchClient;
import com.ebay.cloud.reparo.util.LOG;

/**
 * InventoryPartIndexShark: Push inventory parts data to pronto indices.
 */
public class InventoryPartIndexSharkJob extends CronJob implements SchedulerJob {

    private static SchedulerManager s_scheduler = SchedulerManager.getInstance();
    public static final String OWNER = "InventoryPartIndexSharkJob";
    private static final String PARTS_INDEX = "reparo_part_inventory";
    private static final String INSTALLED_INDEX = "reparo_part_inventory_installed";

    public static void setScheduler(SchedulerManager scheduler) {
        s_scheduler = scheduler;
    }

    public Entity describe() {
        return DescribeUtils.describeJob(this.getClass().getSimpleName(),
                DescribeUtils.JOB_TYPE_SHARK,
                null,
                PaasContext.getProperty("job.InventoryPartIndexShark.describe"));
    }

    @Override
    public void execute(ExecutionContext ctx) throws JobException {
        PaasResponse r = new EntityResponse(JobsCronManager.JOB_INVENTORYPARTINDEXSHARK,
                JobsCronManager.JOB_INVENTORYPARTINDEXSHARK, null, null, null);
        r.setUser(OWNER);

        CronContext cronContext;
        try {
            if (!JobUtil.acquireLockForCronJob(r, JobsCronManager.JOB_INVENTORYPARTINDEXSHARK)) {
                LOG.ERROR(this, "Acquire lock for InventoryPartIndexSharkJob failed");
                return;
            }
            cronContext = new CronContext(ctx, s_scheduler);
            if (!isValid(ctx, cronContext, JobsCronManager.JOB_INVENTORYPARTINDEXSHARK)) {
                LOG.ERROR(this, "InventoryPartIndexSharkJob skipped because scheduler/DB health is invalid.");
                return;
            }
        } catch (Exception e) {
            throw new JobException("Failure initializing InventoryPartIndexSharkJob context", e);
        }

        JSONObject jsonResult = cronContext.getJsonResult();
        long curTime = (new Date()).getTime() / 1000;
        jsonResult.put(JobConstants.START_TIME, curTime);

        try {
            int batchSize = PaasContext.getIntProperty("job.InventoryPartIndexShark.batchSize", 1000);

            List<String> partDocs = InventoryManagementDao.getPartsDocsForProntoIndex();
            List<String> installedDocs = InventoryManagementDao.getInstalledDocsForProntoIndex();

            bulkIndexInBatches(PARTS_INDEX, partDocs, batchSize);
            bulkIndexInBatches(INSTALLED_INDEX, installedDocs, batchSize);

            jsonResult.put("partsIndex", PARTS_INDEX);
            jsonResult.put("partsIndexedCount", partDocs.size());
            jsonResult.put("installedIndex", INSTALLED_INDEX);
            jsonResult.put("installedIndexedCount", installedDocs.size());
            jsonResult.put("batchSize", batchSize);
            cronContext.setResult(jsonResult);

            LOG.INFO(this, "InventoryPartIndexSharkJob completed. parts=" + partDocs.size()
                    + ", installed=" + installedDocs.size());
        } catch (Exception e) {
            LOG.ERROR(this, e, "InventoryPartIndexSharkJob failed: " + e.getMessage());
            throw new JobException("InventoryPartIndexSharkJob execution failure", e);
        }
    }

    private void bulkIndexInBatches(String indexName, List<String> docs, int batchSize) throws Exception {
        if (docs == null || docs.isEmpty()) {
            LOG.INFO(this, "No docs to index for " + indexName);
            return;
        }

        int start = 0;
        while (start < docs.size()) {
            int end = Math.min(start + batchSize, docs.size());
            List<String> batch = docs.subList(start, end);
            ElasticSearchClient.getService().bulkIndex(indexName, "_doc", batch);
            start = end;
        }
    }
}
