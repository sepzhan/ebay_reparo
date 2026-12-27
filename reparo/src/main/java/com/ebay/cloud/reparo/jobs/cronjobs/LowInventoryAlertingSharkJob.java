package com.ebay.cloud.reparo.jobs.cronjobs;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.apache.commons.lang.StringUtils;
import net.sf.json.JSONObject;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.inventorymanagement.InventoryManagementDao;
import com.ebay.cloud.reparo.jobs.EmailNotify;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobUtil;
import com.ebay.cloud.reparo.jobs.JobsCronManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobException;
import com.ebay.cloud.reparo.scheduler.SchedulerJob;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.util.LOG;


/**
 * LowInventoryAlertingShark: Send alerts to DCTS team if any of the parts are found to be low in stock
 * 
 */
public class LowInventoryAlertingSharkJob extends CronJob implements SchedulerJob {
	private static SchedulerManager s_scheduler = SchedulerManager.getInstance();
	public static final String OWNER = "LowInventoryAlertingSharkJob";
	
	public static void setScheduler(SchedulerManager scheduler) {
		s_scheduler = scheduler;
	}

	public Entity describe() {
		return DescribeUtils.describeJob(this.getClass().getSimpleName(),
				DescribeUtils.JOB_TYPE_SHARK, null, PaasContext.getProperty("job.LowInventoryAlertingShark.describe"));
	}

	@Override
	public void execute(ExecutionContext ctx) throws JobException {
		try {
			LOG.INFO(this, String.format("LowInventoryAlertingSharkJob started: %s", ctx.getJobId().toString()));
		} catch (Exception e) {
			// ignore
		}

		PaasResponse r = new EntityResponse(JobsCronManager.JOB_LOWINVENTORYALERTINGSHARK, JobsCronManager.JOB_LOWINVENTORYALERTINGSHARK, null, null, null);
		r.setUser(OWNER);
		CronContext cronContext=null;
		try {
			if (!JobUtil.acquireLockForCronJob(r, JobsCronManager.JOB_LOWINVENTORYALERTINGSHARK)){
				LOG.ERROR(this, "Acquire Lock for LowInventoryAlertingSharkJob failed");
				return;
			}
			cronContext = new CronContext(ctx, s_scheduler);
			if (!isValid(ctx, cronContext, JobsCronManager.JOB_LOWINVENTORYALERTINGSHARK)) {
				LOG.ERROR(this, "MAF Shark NOT PERFORMING tasks, Reparo DB/quartz scheduler is not healthy.");
				return;
			}
		} catch (final Exception e) {
			LOG.ERROR(this, e, "LowInventoryAlerting CronContext initialization failed");
			throw new JobException("Failure initializing CronContext", e);
		}

		final JSONObject jsonResult = cronContext.getJsonResult();

		final long curTime = (new Date()).getTime() / 1000;
		jsonResult.put(JobConstants.START_TIME, curTime);

		LOG.INFO(this, "LowInventoryAlertingSharkJob started.");
		try {
			if (!PaasContext.isSiteOutage()) {
				
				//--------update wiri
				List<Entity> partsList = InventoryManagementDao.getAllParts();
				HashMap<String, HashMap<String, Integer>> aggregate = new HashMap<String, HashMap<String, Integer>>();
				HashMap<String, String> partdes = new HashMap<String,String>();
				for (Entity part : partsList) {
					String serialNumber = part.get("serialNumber");
					String partNumber = part.get("partNumber");
					String description = part.get("description");
					if (!partdes.containsKey(partNumber)) {
						partdes.put(partNumber, description);
					}
					String location = part.get("location");
					String status = part.get("status");
					String region = null;
					if (StringUtils.startsWithIgnoreCase(location, "SLC")) {
						region = "SLC";
					} else if (StringUtils.startsWithIgnoreCase(location, "LVS")) {
						region = "LVS";
					} else if (StringUtils.startsWithIgnoreCase(location, "RNO") || StringUtils.startsWithIgnoreCase(location, "MCC")) {
						region = "RNO";
					}
					if (aggregate.containsKey(partNumber)) {
						HashMap<String, Integer> regionCount = aggregate.get(partNumber);
						if (regionCount.containsKey(region)) {
							int tempCount = regionCount.get(region);
							if (StringUtils.equalsIgnoreCase(status, "installed")) {
								regionCount.put(region, tempCount+0);
							} else {
								regionCount.put(region, tempCount+1);
							}
						} else {
							if (StringUtils.equalsIgnoreCase(status, "installed")) {
								regionCount.put(region, 0);
							} else {
								regionCount.put(region, 1);
							}
						}
						aggregate.put(partNumber, regionCount);
					} else {
						HashMap<String, Integer> regionCount = new HashMap<String, Integer>();
						if (StringUtils.equalsIgnoreCase(status, "installed")) {
							regionCount.put(region, 0);
						} else {
							regionCount.put(region, 1);
						}
						aggregate.put(partNumber, regionCount);
					}
				}
				for (Map.Entry<String, HashMap<String,Integer>> entry : aggregate.entrySet()) {
					String partNumber = entry.getKey();
					HashMap<String,Integer> regionCount = entry.getValue();
					for (Map.Entry<String, Integer> nentry : regionCount.entrySet()) {
						String region = nentry.getKey();
						int count = nentry.getValue();
						if (InventoryManagementDao.existsInStockAlertTable(partNumber, region)) {
							Entity epart = InventoryManagementDao.getPartAlertData(partNumber, region);
							InventoryManagementDao.updateStockAlertTable(partNumber, region, null, partdes.get(partNumber), String.valueOf(count), null, null, null, epart.get("reason"), null);
						} else {
							String manufacturer = null;
							if (InventoryManagementDao.vendorMappingExistsInDB(partNumber)) {
								manufacturer = InventoryManagementDao.getManufacturer(partNumber);
							}
							InventoryManagementDao.insertStockAlertTable(partNumber, region, manufacturer, partdes.get(partNumber), String.valueOf(count), null, null, null, null, OWNER);
						}
					}	
				}
				
				//partsList skips <<part:region> that has 0 available - so its not added to aggregate map and its old record in stock table will be 
				//left unmodified (it will be updated max until wiri is 1, but it should be updated to 0)
				//fix: get all records from stock table whose date_modified < now - 1h
				//int wiri = InventoryManagementDao.getPartCount(partNumber, region);
				//update wiri in stock table
				
				LOG.INFO(this, "Updated wiri counts for all existing parts.");
				Thread.sleep(10000);
				
				//----------compare wiri vs threshold for every enabled record
				List<Entity> notifyList = new ArrayList<Entity>();
				List<Entity> updatedStockList = InventoryManagementDao.getPartThresholds(null);
				for (Entity pstock : updatedStockList) {
					String partNumber = pstock.get("partNumber");
					String manufacturer = pstock.get("manufacturer");
					String description = pstock.get("description");
					String region = pstock.get("region");
					String wiri = pstock.get("wiri");
					String wisb = pstock.get("wisb");
					String threshold = pstock.get("threshold");
					String status = pstock.get("alertStatus");
					String sdateNotified = pstock.get("date_notified");
					
					if (StringUtils.equalsIgnoreCase(status, "enabled")) {
						SimpleDateFormat formatter = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
						Date dnotified = null;
						Date todate = null;
						if (!StringUtils.isBlank(sdateNotified)) {
							dnotified = formatter.parse(sdateNotified);
						}
						Calendar nowDate = Calendar.getInstance();
						nowDate.add(Calendar.DATE, -3);
						Date d = nowDate.getTime();
						todate = formatter.parse(formatter.format(d)); //convert Calendar date to required date format
						
						if (Integer.parseInt(wiri) < Integer.parseInt(threshold) && (StringUtils.isBlank(sdateNotified) || dnotified.before(todate))) {
							Entity pentry = new Entity(Entity.INVENTORY_SERVICE, "notify", partNumber);
							pentry.set("manufacturerPartNumber", partNumber);
							pentry.set("manufacturer", manufacturer);
							pentry.set("description", description);
							pentry.set("region", region);
							if (StringUtils.equals(wiri, "0") && !InventoryManagementDao.partNumberExists(partNumber)) { 
								wiri += " (NEW)";
							}
							pentry.set("curCount", wiri);
							pentry.set("neededCount", wisb);
							pentry.set("threshold", threshold);
							notifyList.add(pentry);
						}
					}
				}			
				
				if (notifyList.size() > 0) {
					//send one email per day with a table listing all low stock parts
					String to = PaasContext.getProperty("job.LowInventoryAlertingShark.emailNotify");
					String cc = PaasContext.getProperty("ctx.mail.maf.notify.to");
					String subject = "Low Inventory Alert";
					Calendar c = Calendar.getInstance();
					Date modifiedDate = c.getTime();
					try {
						EmailNotify.lowInventoryAlert(notifyList, to, cc, subject);
						for (Entity p : notifyList) {
							String partNumber = p.get("manufacturerPartNumber");
							String region = p.get("region");
							InventoryManagementDao.updateDateNotified(partNumber, region, modifiedDate);
						}
					} catch (Exception e) {
						LOG.ERROR(this, "Failed to notify DCTS on low inventory");
					}
				}
			} else {
				LOG.INFO(LowInventoryAlertingSharkJob.class, "Site outage in effect, skipped LowInventoryAlerting shark.");
			}
			
		} catch (Exception ex) {
			LOG.ERROR(this, ex, "LowInventoryAlertingSharkJob failed with the exception: " + ex.getMessage());
		}
		LOG.INFO(this, "LowInventoryAlertingSharkJob completed.");
	}
	
}