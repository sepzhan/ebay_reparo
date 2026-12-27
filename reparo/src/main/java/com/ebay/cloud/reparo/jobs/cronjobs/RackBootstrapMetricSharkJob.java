package com.ebay.cloud.reparo.jobs.cronjobs;

import java.util.ArrayList;
import java.util.List;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.graphite.GraphiteClient;
import com.ebay.cloud.reparo.graphite.GraphiteTools;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.index.ReportsIndex;
import com.ebay.cloud.reparo.index.TicketIndex;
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
public class RackBootstrapMetricSharkJob extends CronJob implements SchedulerJob{

	private static final String avgMetric = "global.rack.bootstrap.avg.daily";
	private static final String source = "eBay";

	private static SchedulerManager s_scheduler = SchedulerManager
			.getInstance();
	public static final String OWNER = "RackBootstrapMetricSharkJob";

	// Used with unit tests only!
	public static void setScheduler(SchedulerManager scheduler) {
		s_scheduler = scheduler;
	}

	
	 @Override 
	 public Entity describe() { return
			 DescribeUtils.describeJob(this.getClass().getSimpleName(),
			DescribeUtils.JOB_TYPE_SHARK, null,
			PaasContext.getProperty("job.RackBootstrapMetricShark.describe")); 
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
	                "Rack bootstrap metric shark NOT PERFORMING tasks, Reparo is not healthy or a site outage is in effect."
	            );
			return;
		}
		 final JSONObject jsonResult =cronContext.getJsonResult();
			
		 final long curTime = (new Date()).getTime() / 1000L;
		 jsonResult.put(JobConstants.START_TIME, curTime);

		GraphiteClient gClient = new GraphiteClient();
		int batch = 1;
		int j = 0;
		
		EntityResult tickets=IndexManager.getInstance().tickets(source, "Bootstrap Request", false);
		
		if (tickets == null || tickets.getResult()== null) {
			return;
		}

		String metrics[] = new String[] { avgMetric };
		Map metricRawData = new HashMap();
		Map metricData = new HashMap();
		long ts;
		Object[] md = null;
		Integer duration = null;
		// get last one month data only
		Calendar c = Calendar.getInstance();
		c.add(Calendar.MONTH, -1);
		long tts = c.getTimeInMillis();
		try {
			for (Entity ticket : tickets.getResult()) {
				if (ticket.get("created")==null){
					continue;
				}
				try{
					Date dutc = DateUtil.parseDate(ticket.get("created"));
					long rts = dutc.getTime();
					if (rts < tts) {
						// ignore old data
						continue;
					}
					LOG.DEBUG(this, ticket.get("created"));
					ts = rts / 1000L;
				}catch (Exception fe){
					LOG.ERROR(this,"invalid date: "+ticket.get("created"));
					continue;
				}

				try {
					if (ticket.get("duration") != null) {
						duration = Integer.parseInt(ticket.get("duration"));
						if (metricRawData.get(ts) == null) {
							metricRawData.put(ts, new ArrayList<Integer>());
						}
						((List) metricRawData.get(ts)).add(duration);
					}
				} catch (Exception nfe) {
					LOG.ERROR(this, "invalid duration: " + ticket.get("duration"));
					continue;
				}
			}
			// calculate the average and push metrics
			for (Long ats : (Set<Long>) metricRawData.keySet()) {
				md = new Object[1];
				List<Integer> durations = (List<Integer>) metricRawData
						.get(ats);
				Integer sum = 0;
				for (int i = 0; i < durations.size(); i++) {
					sum += durations.get(i);
				}
				md[0] = Math.ceil((sum*1.0) / (durations.size()*1.0));
				metricData.put(ats, md);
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
					"Failure to push rack bootstrap metrics into graphite", ep);
		}
		long end = System.currentTimeMillis();
		LOG.DEBUG(this, "done push rack bootstrap metrics grafite job takes (min):" + (end - start)
				/ 1000);
	}

}
