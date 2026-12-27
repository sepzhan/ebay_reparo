package com.ebay.cloud.reparo.jobs.cronjobs;

import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.graphite.GraphiteClient;
import com.ebay.cloud.reparo.graphite.GraphiteTools;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.index.ReportsIndex;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobsCronManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobException;
import com.ebay.cloud.reparo.scheduler.SchedulerJob;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.util.DateUtil;
import com.ebay.cloud.reparo.util.LOG;

import net.sf.json.JSONObject;

/**
 * AssetMetricSharkJob: Pushes assets metrics into graphite, total, faulty and
 * faulty rate
 * 
 */
public class AssetMetricSharkJob extends CronJob implements SchedulerJob{

	private static final String assetMetric = "global.asset.total.daily";
	private static final String faultyMetric = "global.asset.faulty.daily";
	private static final String faultyRateMetric = "global.asset.faultyrate.daily";
	private static final String source = "eBay";

	private static SchedulerManager s_scheduler = SchedulerManager
			.getInstance();
	public static final String OWNER = "AssetMetricSharkJob";

	// Used with unit tests only!
	public static void setScheduler(SchedulerManager scheduler) {
		s_scheduler = scheduler;
	}

	
	  @Override 
	  public Entity describe() { return
			  DescribeUtils.describeJob(this.getClass().getSimpleName(),
					  DescribeUtils.JOB_TYPE_SHARK, null,
					  PaasContext.getProperty("job.AssetMetricShark.describe"));
	  }
	 

	public void execute(ExecutionContext ctx) throws JobException {
		long start = System.currentTimeMillis();
		CronContext cronContext;
		try {
			cronContext = new CronContext(ctx, s_scheduler);
		} catch (final Exception e) {
			throw new JobException("Failure initializing CronContext", e);
		}
		
		if (!isValid(ctx, cronContext, JobsCronManager.JOB_RACKBOOTSTRAPMETRICSHARK)) {
			LOG.WARN(this,
	                "Asset metric shark NOT PERFORMING tasks, Reparo is not healthy or a site outage is in effect."
	            );
			return;
		}
		
		 final JSONObject jsonResult =cronContext.getJsonResult();
		
		 final long curTime = (new Date()).getTime() / 1000L;
		 jsonResult.put(JobConstants.START_TIME, curTime);
		 

		GraphiteClient gClient = new GraphiteClient();
		int batch = 1;
		int j = 0;
		IndexManager indexManager = IndexManager.getInstance();
		if (!indexManager.hasIndex(source, IndexManager.REPORTS_INDEX)) {
			return;
		}
		ReportsIndex reports = (ReportsIndex) indexManager.getIndex(source,
				IndexManager.REPORTS_INDEX);
		if (reports == null && reports.getList() == null) {
			return;
		}

		String metrics[] = new String[] { assetMetric, faultyMetric,
				faultyRateMetric };
		Map metricData = new HashMap();
		long ts;
		Object[] md = null;
		Integer totalAsset = null;
		Integer faultyAsset = null;
		Float mpercent = new Float(0);
		//get last one month data only
		Calendar c = Calendar.getInstance();
		c.add(Calendar.MONTH, -1);
		long tts=c.getTimeInMillis();
		try {
			for (Entity report : reports.getList()) {
				md = new Object[3];
				try {
					Date dutc = DateUtil.parseDate(report.getName());
					long rts=dutc.getTime();
					if (rts<tts){
						//ignore old data
						continue;
					}
					LOG.DEBUG(this, report.getName());
					ts = rts / 1000L;
				} catch (Exception dpe) {
					continue;
				}
				try {
					totalAsset = Integer.parseInt(report.get("assets"));
					md[0] = totalAsset;
				} catch (Exception nfe) {
					md[0] = null;
				}
				try {
					faultyAsset = Integer.parseInt(report
							.get("maintenance_managed"));
					md[1] = faultyAsset;
				} catch (Exception nfe1) {
					md[1] = null;
				}
				try {
					mpercent = 0f;
					mpercent = (float)((faultyAsset / (float)totalAsset) * 100);
					md[2] = mpercent;
				} catch (Exception nfe) {
					md[2] = null;
				}
				metricData.put(ts, md);
				if (j % batch == 0) {
					gClient.pushToGraphite(metrics, metricData);
					metricData.clear();
				}
				j++;
			}
			if (metricData.size() > 0) {
				gClient.pushToGraphite(metrics, metricData);
				metricData.clear();
			}
		} catch (Exception ep) {
			throw new JobException(
					"Failure to push asset metrics into graphite", ep);
		}
		long end = System.currentTimeMillis();
		LOG.DEBUG(this, "done push grafite job takes (min):" + (end - start)
				/ 1000);
	}

}
