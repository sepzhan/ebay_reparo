package com.ebay.cloud.reparo.jobs.cronjobs;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import org.apache.commons.lang.StringUtils;
import org.apache.http.entity.StringEntity;
import net.sf.json.JSONArray;
import net.sf.json.JSONObject;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.bm.management.DefaultPerfromRequest;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobUtil;
import com.ebay.cloud.reparo.jobs.JobsCronManager;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.jobs.bmmaintenance.MafDao;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobException;
import com.ebay.cloud.reparo.scheduler.SchedulerJob;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;


/**
 * MAFProactiveHealthScanShark: Submit MAF health validation jobs on all racks
 * 
 */
public class MAFProactiveHealthScanSharkJob extends CronJob implements SchedulerJob {
	private static SchedulerManager s_scheduler = SchedulerManager.getInstance();
	public static final String OWNER = "MAFProactiveHealthScanSharkJob";
	
	public static void setScheduler(SchedulerManager scheduler) {
		s_scheduler = scheduler;
	}

	public Entity describe() {
		return DescribeUtils.describeJob(this.getClass().getSimpleName(),
				DescribeUtils.JOB_TYPE_SHARK, null, PaasContext.getProperty("job.MAFProactiveHealthScanShark.describe"));
	}

	@Override
	public void execute(ExecutionContext ctx) throws JobException {
		try {
			LOG.INFO(this, String.format("MAFProactiveHealthScanSharkJob started: %s", ctx.getJobId().toString()));
		} catch (Exception e) {
			// ignore
		}

		PaasResponse r = new EntityResponse(JobsCronManager.JOB_MAFPROACTIVEHEALTHSCANSHARK, JobsCronManager.JOB_MAFPROACTIVEHEALTHSCANSHARK, null, null, null);
		r.setUser(OWNER);
		CronContext cronContext=null;
		try {
			if (!JobUtil.acquireLockForCronJob(r, JobsCronManager.JOB_MAFPROACTIVEHEALTHSCANSHARK)){
				LOG.ERROR(this, "Acquire Lock for MAFProactiveHealthScanSharkJob failed");
				return;
			}
			cronContext = new CronContext(ctx, s_scheduler);
			if (!isValid(ctx, cronContext, JobsCronManager.JOB_MAFPROACTIVEHEALTHSCANSHARK)) {
				LOG.ERROR(this, "MAFProactiveHealthScan Shark NOT PERFORMING tasks, Reparo DB/quartz scheduler is not healthy.");
				return;
			}
		} catch (final Exception e) {
			LOG.ERROR(this, e, "MAFProactiveHealthScan CronContext initialization failed");
			throw new JobException("Failure initializing CronContext", e);
		}

		final JSONObject jsonResult = cronContext.getJsonResult();

		final long curTime = (new Date()).getTime() / 1000;
		jsonResult.put(JobConstants.START_TIME, curTime);

		LOG.INFO(this, "MAFProactiveHealthScanSharkJob started.");
		try {
			//get list of all indexed racks by calling self-API
			String url = PaasContext.getProperty("reparo.uri") + "/reparo/racks?output=json";
			final JSONObject request = new JSONObject();
			StringEntity stEntity = new StringEntity(request.toString(), "UTF-8");
			stEntity.setContentType("application/json");

			String tfToken = "Bearer " + DefaultPerfromRequest.getTrustFabricToken();
			String response = NetworkUtil.perform(url, stEntity, NetworkUtil.OpType.GET, null, null, null, null,
					tfToken, null, NetworkUtil.POST_TIMEOUT, true);
			int count = 0;
			int max = PaasContext.getIntProperty("job.MAFProactiveHealthScanShark.jobs.threshold", 5);
			if (!StringUtils.isBlank(response)) {
				JSONObject resp = JSONObject.fromObject(response);
				if (resp.containsKey("status")) {
					JSONObject statusObj = resp.getJSONObject("status");
					if (statusObj.containsKey("statusCode")) {
						if (PaasStatus.OK != statusObj.getInt("statusCode")) {
							LOG.ERROR(this, "Rack index API failed");
						} else {
							JSONObject resultObj = resp.getJSONObject("result");
							JSONArray racks = resultObj.getJSONArray("result");
							LOG.INFO(this, "racks size: " + racks.size());
							if (racks.size() > 0) {
								for(int i = 0; i < racks.size() ; i++){
									if (count >= max) {
										LOG.INFO(this, "Reached threshold: " + max);
										break;
									}
									// for each rack, skip if RR's has an unsupported RR or it has all free assets
									boolean unsupportedRR = false;
									JSONObject rack = racks.getJSONObject(i);
									String rstatus = rack.getString("rackstatus");
									if (rack.containsKey("servers") && !StringUtils.equalsIgnoreCase(rstatus, "seedetail")) {
										int used = Integer.parseInt(rack.getString("used"));
										if (used > 0) {
											String RRs = rack.getString("reservedResource");
											String[] rrlist = RRs.trim().split("[\\s,]+");
											for (String rr: rrlist) {
												rr = rr.trim();
												if (!(StringUtils.equalsIgnoreCase(rr, "RR-OpenStratus") || StringUtils.equalsIgnoreCase(rr, "RR-Hadoop") 
														|| StringUtils.equalsIgnoreCase(rr, "RR-Cassini") || StringUtils.equalsIgnoreCase(rr, "RR-TessIO")
														|| StringUtils.equalsIgnoreCase(rr, "RR-NuData") || StringUtils.equalsIgnoreCase(rr, "RR-Pronto") || StringUtils.equalsIgnoreCase(rr, "RR-VectorDB") || StringUtils.equalsIgnoreCase(rr, "RR-NuSQL")
														|| StringUtils.equalsIgnoreCase(rr, "RR-Media") || StringUtils.equalsIgnoreCase(rr, "RR-SDS")
														|| StringUtils.equalsIgnoreCase(rr, "RR-AI-eBay")
														|| StringUtils.equalsIgnoreCase(rr, "RR-AI-superpod") || StringUtils.equalsIgnoreCase(rr, "RR-CDTRW") 
														|| StringUtils.equalsIgnoreCase(rr, "RR-Media-on-Edge")
														|| StringUtils.equalsIgnoreCase(rr, "RR-Zoom") || StringUtils.equalsIgnoreCase(rr, "RR-Storage")
														|| StringUtils.equalsIgnoreCase(rr, "RR-TBZCloud") || StringUtils.equalsIgnoreCase(rr, "RR-SLB"))) {
													unsupportedRR = true;
													break;
												}
											}
											if (!unsupportedRR) {
												String rackid = rack.getString("_name");
												// proceed if rack is not already in DB or latest_start_time < now-10d
												Entity erack = MafDao.getRackData(rackid);
												String lastrun = null;
												if (erack != null) {
													lastrun = erack.get("last_run_start");										
												}
												SimpleDateFormat formatter = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
												Date dlastrun = null;
												Date todate = null;
												if (!StringUtils.isBlank(lastrun)) {
													dlastrun = formatter.parse(lastrun);
												}
												Calendar nowDate = Calendar.getInstance();
												nowDate.add(Calendar.DATE, -10);
												Date d = nowDate.getTime();
												todate = formatter.parse(formatter.format(d)); //convert Calendar date to required date format
												
												if (StringUtils.isBlank(lastrun) || dlastrun.before(todate)) {
													EntityResponse p = new EntityResponse("MAFProactiveHealthScan", rackid, null, null, null);
													p.setUser(OWNER);
													// trigger MAFRackValidationJob,
													JobsManager.getInstance().mafValidateRack(p, rackid);
													count++;
													String jobid = p.getId();
													if (erack != null) {
														MafDao.updateRackJob(rackid, RRs, jobid, OWNER);
													} else {
														MafDao.insertRack(rackid, RRs, jobid, OWNER);
													}
													Thread.sleep(5000);
												}
											}
										}
									}
								}
							}
						}
					}
				}
			}
			
			// -----CANCEL LONG RUNNING JOBS AND UPDATE DB WITH STATUS TIMEOUT?-----
			
		} catch (Exception ex) {
			LOG.ERROR(this, ex, "MAFProactiveHealthScanSharkJob failed with an exception: " + ex.getMessage());
		}
		LOG.INFO(this, "MAFProactiveHealthScanSharkJob completed.");
	}
	
}