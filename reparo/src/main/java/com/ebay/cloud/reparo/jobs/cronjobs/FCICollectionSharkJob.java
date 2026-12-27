package com.ebay.cloud.reparo.jobs.cronjobs;

import java.net.URL;
import java.text.DateFormat;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.apache.commons.lang3.StringUtils;
import net.sf.json.JSONObject;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.bm.management.DefaultPerfromRequest;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.fcicollection.FCICollectionDao;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobUtil;
import com.ebay.cloud.reparo.jobs.JobsCronManager;
import com.ebay.cloud.reparo.peers.PeersManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobException;
import com.ebay.cloud.reparo.scheduler.SchedulerJob;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.util.NetworkUtil.OpType;


/**
 * FCICollectionSharkJob: Collects all the errors and failed calls from logs on all production instances and records statistics in Reparo DB
 * 
 */
public class FCICollectionSharkJob extends CronJob implements SchedulerJob {
	private static SchedulerManager s_scheduler = SchedulerManager.getInstance();
	public static final String OWNER = "FCICollectionSharkJob";
	FCICollectionDao fcidao =  new FCICollectionDao();
	
	public static void setScheduler(SchedulerManager scheduler) {
		s_scheduler = scheduler;
	}

	public Entity describe() {
		return DescribeUtils.describeJob(this.getClass().getSimpleName(),
				DescribeUtils.JOB_TYPE_SHARK, null, PaasContext.getProperty("job.FCICollectionShark.describe"));
	}

	@Override
	public void execute(ExecutionContext ctx) throws JobException {
		PaasResponse r = new EntityResponse(JobsCronManager.JOB_FCICOLLECTIONSHARK, JobsCronManager.JOB_FCICOLLECTIONSHARK, null, null, null);
		r.setUser(OWNER);
		CronContext cronContext=null;
		try {
			if (!JobUtil.acquireLockForCronJob(r, JobsCronManager.JOB_FCICOLLECTIONSHARK)){
				return;
			}
			cronContext = new CronContext(ctx, s_scheduler);
			if (!isValid(ctx, cronContext, JobsCronManager.JOB_FCICOLLECTIONSHARK)) {
				LOG.WARN(this, "FCI Collection Shark NOT PERFORMING tasks, Reparo is not healthy or a site outage is in effect.");
				return;
			}
		} catch (final Exception e) {
			throw new JobException("Failure initializing CronContext", e);
		}

		final JSONObject jsonResult = cronContext.getJsonResult();

		final long curTime = (new Date()).getTime() / 1000;
		jsonResult.put(JobConstants.START_TIME, curTime);
		
		try {
			collectReparoFCI();			
		} catch (Exception ex) {
			LOG.ERROR(this, ex, "FCICollectionShark failed with the exception: " + ex.getMessage());
		}
	}
	
	public void collectReparoFCI() throws Exception {
		LOG.INFO(this, "Collecting FCI");
		PeersManager peers = PeersManager.getInstance();
		Map<String, Integer> errors = new HashMap<String, Integer>();
//		List<String> newErrors = new ArrayList<String>();
		
		for (String peer : peers.getActivePeers()) {
			LOG.INFO(this, "Collecting FCI from peer: " + peer);
			String tfToken = "Bearer " + DefaultPerfromRequest.getTrustFabricToken();
			String resp = NetworkUtil.web(new URL("http://" + peer + ":8080/reparo/search/grephourly/EROR"),
					null, OpType.GET, null, null, null, null,
					tfToken, null, 20000, false);
			String[] rlist = resp.split("\n");
			for (String entry : rlist) {
				try {
					//extract error msg
					String msg = entry.substring(entry.indexOf("[EROR]")+6, entry.length());
					String type = null;
					
					//check if it is the pre-identified fci list
					List<String> basecategories = PaasContext.getListByComma("reparo.fci.categories");
					for (String base: basecategories) {
						String kmsg = PaasContext.getProperty("reparo.fci."+base);
						if (msg.contains(kmsg)) {
							type = base;
							break;
						}
					}
											
					if (StringUtils.isNotBlank(type)) {
						if (errors.containsKey(type)) {
							int count = errors.get(type);
							errors.put(type, count+1);
						} else {
							errors.put(type, 1);
						}
					} else {
						//check if it is in the fcis to be ignored
						List<String> baseIgnore = PaasContext.getListByComma("reparo.fci.ignore.categories");
						for (String base: baseIgnore) {
							String kmsg = PaasContext.getProperty("reparo.fci."+base);
							if (msg.contains(kmsg)) {
								type = base;
								break;
							}
						}
//						if (StringUtils.isBlank(type)) {
//							newErrors.add(entry);
//						} else {
//							LOG.INFO(this, "Ignoring FCI: " + type);
//						}
					}
				} catch (Exception e) {
					LOG.ERROR(this, e, "Exception occured while parsing log to get fci data for: " + entry);
				}
			}
		}
		/*List<String> basecategories = PaasContext.getListByComma("reparo.fci.categories");
		for (String base: basecategories) {
			if (!errors.containsKey(base)) {
				errors.put(base, 0);
			}
		}*/
		for (Map.Entry<String, Integer> entry : errors.entrySet()) {
		    String key = entry.getKey();
		    int count = entry.getValue();
		    fcidao.insertData(key, count);
		}
	}
	
}