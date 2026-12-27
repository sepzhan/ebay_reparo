package com.ebay.cloud.reparo.jobs.tasks;

import java.util.ArrayList;
import java.util.List;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.db.DBAccess;
import com.ebay.cloud.reparo.heatmap.pipeline.EventAlert.FaultyAlert;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.ipmi.IPMIOperationAudit;
import com.ebay.cloud.reparo.jobs.EmailNotify;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.jobs.JobUtil;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.lcm.LifeCycleManager;
import com.ebay.cloud.reparo.multisku.SKUHelper;
import com.ebay.cloud.reparo.multisku.SKUSensorConfig;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

import net.sf.json.JSONObject;

public class DoneTask {

    private static final RollingTimer Task = RollingTimer.getTimer(
        "JobsManager.DoneTask", "Software deploy DONE");

    public static Entity describe() {
        return DescribeUtils.describeStage("DoneTask",
            Entity.JOB_SERVICE,
            "Mark the task as completed and send email notification if appropriate. Both ERROR and CANCELLED stages will be run for non happy-path conditions.");
    }

    public void execute(JobContext ctx) throws Exception {
        RollingTimer rt = Task.copy();
        try {
            rt.start();

            final JSONObject jsonResult = ctx.getJsonResult();
            
            jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_DONE);
            // Any tasks not completed are marked COMPLETE
            JobUtil.cleanupTasks(ctx, jsonResult, JobStatusEnum.COMPLETED, 
                JobStatusEnum.COMPLETED);
            // Incorrectly came to DONE task rather than ERROR?
            if (ctx.getJobStatus() == JobStatusEnum.ERROR) {
                ctx.changeJobData(JobStatusEnum.ERROR, jsonResult.containsKey(JobConstants.REASON)?jsonResult.getString(JobConstants.REASON):"job completed with error.");
                EmailNotify.notify(ctx, JobStatusEnum.ERROR);
                ctx.getContext().setError();
                return;
            } 
            
            /*           
			try {		
				String assetSku = null;				
				String assetId = ctx.getJsonInput().getString(JobConstants.TARGETS);
				EntityResult indexedResult = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(), "asset:"+assetId.toLowerCase(), 1, false);
				if(null != indexedResult && indexedResult.getTotalNum()>0){
					assetSku = indexedResult.getSingle().get(StateConstants.SKU);					
				}
				if(StringUtils.isBlank(assetSku) || StringUtils.equalsIgnoreCase(assetSku, "n/a")) {
					Entity sku = StateServer.getInstance().skuOnAsset(assetId, SOURCE.CMS);
					assetSku = sku.getName();
				}
				if(StringUtils.isNotBlank(assetSku)) {
					assetSku = assetSku.trim();
					boolean found = false;
					try {
						Entity r = StateServer.getInstance().getSkuCompotent(assetSku,assetSku+"-PSU");
						if(r!=null && r.get("configurationDetails")!=null && r.get("configurationDetails").length()>5) {
							found = true;
						}
					}catch(Exception ignore) {}
					if(!found) {
						List<SKUSensorConfig> skuList = DBAccess.query(SKUSensorConfig.class,"select * from reparo_sku_sensor_config where type='PSU' and not config like '%[]%' and sku=?", assetSku);
						if(skuList==null || skuList.size()==0) {
							skuList = DBAccess.query(SKUSensorConfig.class,"select * from reparo_sku_sensor_config where type='PSU'");
							if(skuList!=null && skuList.size()>0) {
								SKUHelper.getSkuSensorConfiguration(assetSku);								
								ctx.changeJobData(JobStatusEnum.ERROR, "Asset doesn't have sku PSU sensor definition configured "+assetSku+". Please use Sku Sensor Editor to add the sensor names and retry the bootstrap job.");
				                EmailNotify.notify(ctx, JobStatusEnum.ERROR);
				                ctx.getContext().setError();
				                return;
							}
						}
					}
				}
				
			} catch (Exception ignore) {}	
			*/
			
			

            if (ctx.getJobStatus() != JobStatusEnum.COMPLETED) {
                ctx.changeJobData(JobStatusEnum.COMPLETED, "Job completed");
            }
            ctx.setResult(jsonResult);
            EmailNotify.notify(ctx, JobStatusEnum.COMPLETED);
            ctx.getContext().setComplete();
        } finally {
            rt.stop();
        }
    }
}
