package com.ebay.cloud.reparo.jobs.maf.sharkactions;

import net.sf.json.JSONObject;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import org.apache.commons.lang3.StringUtils;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.bmmaintenance.MafDao;
import com.ebay.cloud.reparo.nova.PhantomManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

public class RescheduleHostsTask {

	private static final RollingTimer Task = RollingTimer.getTimer("JobsManager.RescheduleHostsTask",
			"Execute MAF RescheduleHostsTask Task");

	public static Entity describe() {
		return DescribeUtils.describeStage("RescheduleHostsTask", Entity.JOB_SERVICE,
				"Execute MAF RescheduleHostsTask Task.");
	}

	public boolean execute(JobContext ctx) throws Exception {
		RollingTimer rt = Task.copy();
		JSONObject jsonResult = ctx.getJsonResult();
		JSONObject jsonInput = ctx.getJsonInput();
		
		try {
			rt.start();
			jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_RESCHEDULE_HOSTS);
			ctx.setResult(jsonResult);
			String postgroups = null;
			String reason = null;
            if (jsonInput.containsKey(JobConstants.RESCHEDULE_GROUPS)) {
                String groups = jsonInput.getString(JobConstants.RESCHEDULE_GROUPS);
                postgroups = groups.substring(1, groups.length()-1);
            }
            if (jsonInput.containsKey(JobConstants.RESCHEDULE_REASON)) {
                reason = jsonInput.getString(JobConstants.RESCHEDULE_REASON);
            }
            
            if (StringUtils.isBlank(postgroups)) {
				ctx.changeJobData(JobStatusEnum.EXECUTING, "There are no hosts to be rescheduled.");
			} else {
				for (String group : postgroups.split("[\\s,]+")) {
					List<Entity> fqdns = MafDao.getHostsToBeRescheduled(group);
					for (Entity efqdn : fqdns) {
						String asset = null;
						String fqdn = null;
						String status = null;
						String novaStatus = null;
						try {
							if (efqdn.contains("asset")) {
								asset = efqdn.get("asset");
							}
							if (efqdn.contains("fqdn")) {
								fqdn = efqdn.get("fqdn");
							}
							if (efqdn.contains("status")) {
								status = efqdn.get("status");
							}
							if (efqdn.contains("novaStatus")) {
								novaStatus = efqdn.get("novaStatus");
							}
							/*if (StringUtils.isNotBlank(fqdn) && StringUtils.isNotBlank(novaStatus)) {
								PaasResponse r = new PaasResponse("enablec3hypervisor", fqdn, null, null, null);
								r.setUser(ctx.getJobStateData().getOwner());
								boolean result = false;
								String tstamp = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date());
								// get nova_disable status from DB, and dont enable in nova if it is 'disabled'
								if (StringUtils.equals(novaStatus, "disabled")) {
									LOG.INFO(this, "Skipping enabling in Nova, as the hypervisor was in disabled state prior to maintenance. "
													+ "Removing maintenance window in Zabbix for: " + fqdn);
									result = PhantomManager.getInstance().enableHypervisor(r, "Rescheduled MAF maintenance " + tstamp,
											fqdn, false, false, false, false, false, false);
								} else if (StringUtils.equals(novaStatus, "enabled")) {
									result = PhantomManager.getInstance().enableHypervisor(r, "Rescheduled MAF maintenance " + tstamp,
											fqdn, false, false, false, false, false, true);
								}
								if (result) {
									LOG.INFO(this, "EnableC3Hypervisor job initiated on fqdn: " + fqdn + ". Phantom Job id: " + r.getId());
								}
							}*/

							if (!StringUtils.equals(status, "canceled")) {
								MafDao.rescheduleNode(asset, "rescheduled", null, reason);
							}
							Thread.sleep(5000);
						} catch (Exception e) {
							LOG.ERROR(this, e, "Exception rescheduling asset: " + asset);
						}
					}
					MafDao.updateGroupStatus(group, null, null, "rescheduled");
				}
				ctx.changeJobData(JobStatusEnum.EXECUTING, "Rescheduled hosts that missed maintenance window.");
			}
            
			/*// auto-reschedule hosts that had a running job
			List<Entity> rescheduleList = MafDao.toBeAutoRescheduled();
			if (rescheduleList.size() > 0) {
				Calendar c = Calendar.getInstance();
				c.set(Calendar.SECOND, 0);
				c.set(Calendar.MILLISECOND, 0);
				int mod = c.get(Calendar.MINUTE) % 10;
				c.add(Calendar.MINUTE, 10-mod);			
				long startMsec = c.getTimeInMillis();
				for (Entity item : rescheduleList) {	
					String asset = item.get("assetid");
					//create entry in schedule table
					if (!MafDao.isHostInprogress(asset)) {					
						MafDao.createSchedule(item.get("job_id"), new java.sql.Timestamp(startMsec), Integer.parseInt(item.get("schedule_duration_min")), "validated");
						String scheduleId = MafDao.getMaxScheduleId();
						//create entry in nodes table
						MafDao.addAsset(scheduleId, asset, item.get("fqdn"), item.get("az"), item.get("type"), item.get("reserved_resource"), 
								item.get("breakfix"), item.get("breakfix_status"), item.get("maintenance_type_id"), item.get("tess_jira"));
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Auto-rescheduled " + asset + ", as it had a running job.");
					}
				}
			}*/
			return true;
            
        } catch (Exception xe) {
            String msg = "Exception rescheduling hosts that missed maintenance window due to Reparo outage.";
            LOG.ERROR(this, xe, msg);
            jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
            ctx.setResult(jsonResult);
            ctx.changeJobData(JobStatusEnum.EXECUTING, xe, msg);
            return false;
        } finally {
            rt.stop();
        }
    }
	
}
