package com.ebay.cloud.reparo.jobs.cronjobs;

import java.util.Date;
import java.util.HashMap;
import java.util.List;

import org.apache.commons.lang3.StringUtils;

import net.sf.json.JSONObject;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobUtil;
import com.ebay.cloud.reparo.jobs.JobsCronManager;
import com.ebay.cloud.reparo.osisoft.OsiSoftManager;
import com.ebay.cloud.reparo.powermanagement.PowerManagementDao;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobException;
import com.ebay.cloud.reparo.scheduler.SchedulerJob;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;
import com.ebay.cloud.reparo.util.LOG;


/**
 * PowerUsageShark: Collects the power usage by warm-cache assets and records in DB
 * 
 */
public class PowerUsageSharkJob extends CronJob implements SchedulerJob {
	private static SchedulerManager s_scheduler = SchedulerManager.getInstance();
	public static final String OWNER = "PowerUsageSharkJob";
	PowerManagementDao pmdao =  new PowerManagementDao();
	
	public static void setScheduler(SchedulerManager scheduler) {
		s_scheduler = scheduler;
	}

	public Entity describe() {
		return DescribeUtils.describeJob(this.getClass().getSimpleName(),
				DescribeUtils.JOB_TYPE_SHARK, null, PaasContext.getProperty("job.PowerUsageShark.describe"));
	}

	@Override
	public void execute(ExecutionContext ctx) throws JobException {
		PaasResponse r = new EntityResponse(JobsCronManager.JOB_POWERUSAGESHARK, JobsCronManager.JOB_POWERUSAGESHARK, null, null, null);
		r.setUser(OWNER);
		CronContext cronContext=null;
		try {
			if (!JobUtil.acquireLockForCronJob(r, JobsCronManager.JOB_POWERUSAGESHARK)){
				return;
			}
			cronContext = new CronContext(ctx, s_scheduler);
			if (!isValid(ctx, cronContext, JobsCronManager.JOB_POWERUSAGESHARK)) {
				LOG.WARN(this, "Power Usage Shark NOT PERFORMING tasks, Reparo is not healthy or a site outage is in effect.");
				return;
			}
		} catch (final Exception e) {
			throw new JobException("Failure initializing CronContext", e);
		}

		final JSONObject jsonResult = cronContext.getJsonResult();

		final long curTime = (new Date()).getTime() / 1000;
		jsonResult.put(JobConstants.START_TIME, curTime);
		
		try {
			if (!PaasContext.isSiteOutage()) {
				collectWarmCachePowerUsage();
			} else {
				LOG.INFO(PowerUsageSharkJob.class, "Site outage in effect, PowerUsageSharkJob will not trigger power off in this run.");
			}
			
		} catch (Exception ex) {
			LOG.ERROR(this, ex, "PowerUsageSharkJob failed with the exception: " + ex.getMessage());
		}
	}
	
	public void collectWarmCachePowerUsage() throws Exception {
		//get <racklocation : webid> mapping from osisoft API
		OsiSoftManager osi = OsiSoftManager.getInstance();
		HashMap<String, String> racks = osi.getRacks();
		LOG.INFO(this, "Osisoft racklist size: " + racks.size());
		HashMap<String, String> rackPowerMap = new HashMap<String, String>();
		//get warm-cache assets
		EntityResult result = StateServer.getInstance().getWarmCacheAssets();
		if (result != null) {
			for (Entity warmasset : result.getResult()) {
				String assetid = warmasset.get("resourceId");
				String rackid = Validator.getRack(warmasset.get("locationcode"));
				if (!rackPowerMap.containsKey(rackid)) {
					Entity skuCmsRecord = StateServer.getInstance().skuOnAsset(assetid, SOURCE.CMS);
					String sku = null;
					String rr = null;
					int assetcount = 0;
					int power = 0;
					String powerInWatts = null;
					if (skuCmsRecord!=null) {
						sku = skuCmsRecord.get("resourceId");
					}
					Entity reservedResource = StateServer.getInstance().reservedResourceOnAsset(assetid, StateServer.SOURCE.DEFAULT);
					if (reservedResource != null) {
						rr = reservedResource.getName();
					}
					EntityResult assets = StateServer.getInstance().assets(rackid, true, StateServer.SOURCE.DEFAULT);
					if (assets != null && assets.getResult() != null) {
						assetcount = assets.getResult().size();
					}
					//get rack level power usage via osisoft API
					PaasResponse r = new PaasResponse("rackPower", rackid, null, null, null);
					Entity rack = osi.getRackPowerReading(r, racks.get(rackid));
					if (StringUtils.equalsIgnoreCase(rack.get("status"), "Active")) {
						powerInWatts = rack.get("power");
					} else {
						LOG.INFO(this, "Reading avg power from config for SKU: " + sku);
						powerInWatts = PaasContext.getProperty("rack.sku." + sku + ".avg.power");
					}
					rackPowerMap.put(rackid, powerInWatts);

					if (StringUtils.isBlank(powerInWatts)) {
						power = 0;
					} else {
						power = (int) Double.parseDouble(powerInWatts);
					}
					// Add rack to DB or Override if rack record exists in DB
					Entity rackent = pmdao.getPreviousPower(rackid);
					int delta = 0;
					if (rackent != null && rackent.contains("power")) {
						delta = Integer.parseInt(rackent.get("power")) - power;
						pmdao.updateRackPower(rackid, power, delta);
					} else {
						pmdao.addRackPower(rackid, sku, rr, assetcount, power, delta);
					}
				} else {
					continue;
				}	
			}
		}
	}
	
}