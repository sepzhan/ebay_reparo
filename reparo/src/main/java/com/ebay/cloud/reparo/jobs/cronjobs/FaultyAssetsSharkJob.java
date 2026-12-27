package com.ebay.cloud.reparo.jobs.cronjobs;

import java.text.DecimalFormat;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;

import org.apache.commons.lang3.StringUtils;

import net.sf.json.JSONObject;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.graphite.GraphiteTools;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobsCronManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobException;
import com.ebay.cloud.reparo.scheduler.SchedulerJob;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.util.LOG;

public class FaultyAssetsSharkJob extends CronJob implements SchedulerJob {
	private static SchedulerManager s_scheduler = SchedulerManager.getInstance();
	public static final String OWNER = "FaultyAssetsSharkJob";
	private static final String[] REGIONS = {"PHX", "SLC", "LVS", "LUX", "AMS", "SYD"};
	
	//Used with unit tests only!
    public static void setScheduler(SchedulerManager scheduler) {
        s_scheduler = scheduler;
    }

	@Override
	public Entity describe() {
		return DescribeUtils.describeJob(this.getClass().getSimpleName(),
	            DescribeUtils.JOB_TYPE_SHARK,
	            null,
	            PaasContext.getProperty("job.FaultyAssetsShark.describe"));
	}
	
	@Override
	public void execute(ExecutionContext ctx) throws JobException {
		int[] total;
		int[] faulty;
		CronContext cronContext;
		try {
			cronContext = new CronContext(ctx, s_scheduler);
		} catch (final Exception e) {
			throw new JobException("Failure initializing CronContext", e);
		}
		
		if (!isValid(ctx, cronContext, JobsCronManager.JOB_FAULTYASSETSSHARK)) {
			return;
		}
		
		long lastrunTime = 0;
		final JSONObject jsonResult = cronContext.getJsonResult();
		if (jsonResult.containsKey(JobConstants.START_TIME)) {
			lastrunTime = Long.parseLong(jsonResult.getString(JobConstants.START_TIME));
		}
		
		final long curTime = (new Date()).getTime() /1000;
		jsonResult.put(JobConstants.START_TIME, curTime);
		
		//Get total rr-openstratus assets
		EntityResult result = StateServer.getInstance().getAllOpenstratusAsset();
		if(result != null && result.getTotalNum() > 0) {
			total = new int[REGIONS.length];
			faulty = new int[REGIONS.length];
			//iterate thru cms list and add to respective 
			for (Entity entity : result.getResult()){
				int index = getRegionIndex(entity.get("locationCode").substring(0, 3));
				if (index == -1) {
					continue;
				}
				total[index] = total[index] + 1;
				if ("maintenance".equalsIgnoreCase(entity.get("healthState"))) {
					faulty[index] = faulty[index] + 1;
				}
			}
			LOG.DEBUG(this, "Finished reading data from CMS");
			//Cacluating percentages.
			GraphiteTools tools = new GraphiteTools();
			for (int reg=0; reg<REGIONS.length; reg++) {
				Map regionMap = new HashMap();
				int totalassetsbyregion = total[reg];
				int faultyassetsbyregion = faulty[reg];
				if (totalassetsbyregion > 0 && faultyassetsbyregion>0 ) {
					try {
						float percentage = (((float)faultyassetsbyregion * 100)/(float)totalassetsbyregion);
						DecimalFormat twoDForm = new DecimalFormat("#.##");
						String percent = twoDForm.format(percentage);
						if (StringUtils.isNotBlank(percent)) {
							regionMap.put("openstratus."+REGIONS[reg].toLowerCase()+".assets.faulty.ratio.daily", Float.valueOf(percent));
							regionMap.put("openstratus."+REGIONS[reg].toLowerCase()+".assets.faulty.count.daily", Float.valueOf(faultyassetsbyregion));
							regionMap.put("openstratus."+REGIONS[reg].toLowerCase()+".assets.total.count.daily", Float.valueOf(totalassetsbyregion));
							tools.pushOneDay(regionMap);
						}
					} catch (Exception e) {
						LOG.ERROR(this, "Error calculating percentage");
					}
				}
			}
		}
		
		//Graphite additonal graph:
		//FaultyESXMigrationStratusMetrics metrics = new FaultyESXMigrationStratusMetrics();
    	//metrics.getESXHypervisorDownCount();
    	//metrics.getDailycount();
	}
	
	private int getRegionIndex(String locationcode) {
		if (StringUtils.isBlank(locationcode)) {
			return  -1;
		}
		if (locationcode.equalsIgnoreCase("CHD")) {
			locationcode = "PHX";
		}
		for (int i=0; i<REGIONS.length; i++) {
			if (locationcode.equalsIgnoreCase(REGIONS[i])) {
				return i;
			}
		}
		return -1;
	}
}
