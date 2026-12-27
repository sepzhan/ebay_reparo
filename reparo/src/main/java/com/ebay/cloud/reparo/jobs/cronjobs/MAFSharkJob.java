package com.ebay.cloud.reparo.jobs.cronjobs;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.ListIterator;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.JobsResult;
import com.ebay.cloud.reparo.api.data.PaasResponse;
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
import com.ebay.cloud.reparo.snow.service.TraceAndSnowService;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.v1.common.types.ExecutionStatus;

import net.sf.json.JSONObject;


/**
 * MAFShark: Submit MAF workflow jobs on all the hosts scheduled in DB, also handles pre and post maintenance actions
 * 
 */
public class MAFSharkJob extends CronJob implements SchedulerJob {
	private static SchedulerManager s_scheduler = SchedulerManager.getInstance();
	public static final String OWNER = "MAFSharkJob";
	
	public static void setScheduler(SchedulerManager scheduler) {
		s_scheduler = scheduler;
	}

	public Entity describe() {
		return DescribeUtils.describeJob(this.getClass().getSimpleName(),
				DescribeUtils.JOB_TYPE_SHARK, null, PaasContext.getProperty("job.MAFShark.describe"));
	}

	@Override
	public void execute(ExecutionContext ctx) throws JobException {
		try {
			LOG.INFO(this, String.format("MAFSharkJob started: %s", ctx.getJobId().toString()));
		} catch (Exception e) {
			// ignore
		}

		PaasResponse r = new EntityResponse(JobsCronManager.JOB_MAFSHARK, JobsCronManager.JOB_MAFSHARK, null, null, null);
		r.setUser(OWNER);
		CronContext cronContext=null;
		try {
			if (!JobUtil.acquireLockForCronJob(r, JobsCronManager.JOB_MAFSHARK)){
				LOG.ERROR(this, "Acquire Lock for MAFCronJob failed");
				return;
			}
			cronContext = new CronContext(ctx, s_scheduler);
			if (!isValid(ctx, cronContext, JobsCronManager.JOB_MAFSHARK)) {
				LOG.ERROR(this, "MAF Shark NOT PERFORMING tasks, Reparo DB/quartz scheduler is not healthy.");
				return;
			}
		} catch (final Exception e) {
			LOG.ERROR(this, e, "MAF CronContext initialization failed");
			throw new JobException("Failure initializing CronContext", e);
		}

		final JSONObject jsonResult = cronContext.getJsonResult();

		final long curTime = (new Date()).getTime() / 1000;
		jsonResult.put(JobConstants.START_TIME, curTime);
		//String reason = "Reparo job scheduler outage";
		String reason = "Unknown reason";
		LOG.INFO(this, "MAFSharkJob started.");
		try {
			MafDao.recordSharkTiming(OWNER);
			boolean canCreate = TraceAndSnowService.getService().isCreateTicketAllowed();
			List<String> maintenanceGroupsIdList = new ArrayList<String>();
			if (canCreate) {
				//trigger MAFMaintenanceJob
				List<Entity> MaintenanceGroups = MafDao.getMaintenanceGroups();
				List<Entity> cassiniAssets = MafDao.getScheduledCassiniAssets();
				if (MaintenanceGroups.size() > 0) {
					for(Entity e: MaintenanceGroups) {
						if(e!=null && e.contains("groupid")) {
							maintenanceGroupsIdList.add(e.get("groupid"));
						}
					}
					PaasResponse p = new PaasResponse("MAF", "Maintenance", null, null, null);
					p.setUser(OWNER);
					JobsManager.getInstance().mafMaintenanceJob(p, MaintenanceGroups, cassiniAssets);
				} else {
					LOG.INFO(MAFSharkJob.class, "Skip MAFMaintenanceJob");
				}
			} else {
				reason = "Site outage";
				LOG.INFO(MAFSharkJob.class, "Site outage in effect, MAF shark will not trigger maintenance jobs in this run.");
			}
			
			//trigger MAFPreMaintenanceJob
			List<Entity> preMaintenanceGroups = MafDao.getPreMaintenanceGroups(); //24h ahead
			List<Entity> hadoopJobs = MafDao.getHadoopScheduled();
			List<String> cassiniJobs = MafDao.getRRScheduled("RR-Cassini"); //-add j.jealthcheck_option is null to skip check
			List<String> zoomJobs = MafDao.getRRScheduled("RR-Zoom");//-
			List<String> tessJobs = MafDao.getDrainedTessScheduled();
			List<String> tessndJobs = MafDao.getNoDrainTessScheduled("0", "10", false); //check disabled in config
			List<String> allJobs = MafDao.getAllScheduled("115", "120"); //-check if any WC is provisioned now
			List<String> allTMJobs = MafDao.getAllScheduled("15", "20"); //-check if >2 TMs from same cluster/az/ns are scheduled at same time
			List<String> jobsWithNudataNodes = MafDao.getNoDrainTessScheduled("25", "30", false); //markdown regardless of shutdown option
			HashMap<String, String> nudataJobs = MafDao.getNudataMarkdownJobs();
			List<String> jobsWithMysqlPods = MafDao.getNoDrainTessScheduled("0", "240", false); //DB switchover 4h ahead with one retry after 1h
			
			//if (preMaintenanceGroups.size() > 0 || MafDao.hasAssetsForPartReplacement()) {
			if (preMaintenanceGroups.size() > 0 || allJobs.size() > 0 || allTMJobs.size() > 0 || hadoopJobs.size() > 0 || cassiniJobs.size() > 0 || 
					zoomJobs.size()>0 || tessJobs.size()>0 || tessndJobs.size()>0 || jobsWithNudataNodes.size()>0 || nudataJobs.size()>0 || jobsWithMysqlPods.size()>0) {
				PaasResponse p = new PaasResponse("MAF", "PreMaintenance", null, null, null);
				p.setUser(OWNER);
				JobsManager.getInstance().mafPreMaintenanceJob(p, preMaintenanceGroups);
			} else {
				LOG.INFO(MAFSharkJob.class, "Skip MAFPreMaintenanceJob");
			}
			
			//trigger MAFPostMaintenanceJob
			JobsResult jobsResult = JobsManager.getInstance().jobs(null, SchedulerManager.StatusDetailLevel.JOB_SUMMARY, null, null, 0, 1, OWNER, null, "MAFPostMaintenanceJob", null, null);
			if (jobsResult.getResult().size()==1) {
				ExecutionStatus status = jobsResult.getResult().get(0).getExecutionStatus();
				if (status.equals(ExecutionStatus.COMPLETED) || status.equals(ExecutionStatus.FAILED) || status.equals(ExecutionStatus.CANCELLED)) {
					PaasResponse p = new PaasResponse("MAF", "PostMaintenance", null, null, null);
					p.setUser(OWNER);
					List<String> groupsToReschedule = MafDao.getMissedGroups();
					
					//make sure groupsToReschedule don't contains any id in MaintenanceGroups
					try {
						if(groupsToReschedule!=null && groupsToReschedule.size()>0) {
							ListIterator<String> iter = groupsToReschedule.listIterator();
					        while(iter.hasNext()){
					        	String id = iter.next();
					            if(maintenanceGroupsIdList.contains(id)){
					                iter.remove();
					                LOG.INFO(MAFSharkJob.class, "groupsToReschedule skip detected>>>"+id+">>>"+groupsToReschedule.toString()+">>>"+maintenanceGroupsIdList.toString());
					            }
					        }
						}
					}catch(Exception ignore) {}
					
					String groups = null;
					if (groupsToReschedule.size() > 0) {
						groups = groupsToReschedule.toString();
					}
					JobsManager.getInstance().mafPostMaintenanceJob(p, groups, "Unknown reason executing PostMaintecanceJob");
				} else if (status.equals(ExecutionStatus.SCHEDULED) || status.equals(ExecutionStatus.RUNNING)) {
					LOG.INFO(this, "Skip MAFPostMaintenanceJob as the previous job is still running.");
				}			
			} else if (jobsResult.getResult().size()==0) {
				PaasResponse p = new PaasResponse("MAF", "PostMaintenance", null, null, null);
				p.setUser(OWNER);
				List<String> groupsToReschedule = MafDao.getMissedGroups();
				String groups = null;
				if (groupsToReschedule.size() > 0) {
					groups = groupsToReschedule.toString();
				}
				JobsManager.getInstance().mafPostMaintenanceJob(p, groups, "Unknown reason executing PostMaintecanceJob");
			}
			
			//trigger MAFValidateWorkloadHealthJob
			HashMap<String, String> failedVms = MafDao.getFailedVms();
			JobsResult jobResult = JobsManager.getInstance().jobs(null, SchedulerManager.StatusDetailLevel.JOB_SUMMARY, null, null, 0, 1, OWNER, null, "MAFValidateWorkloadHealthJob", null, null);
			if (jobResult.getResult().size()==1) {
				ExecutionStatus status = jobResult.getResult().get(0).getExecutionStatus();
				if (status.equals(ExecutionStatus.COMPLETED) || status.equals(ExecutionStatus.FAILED) || status.equals(ExecutionStatus.CANCELLED)) {
					PaasResponse p = new PaasResponse("MAF", "PostMaintenanceWorkloadHealth", null, null, null);
					p.setUser(OWNER);
					if (failedVms.size() > 0) {
						JobsManager.getInstance().mafPostMaintenanceWorkloadHealthJob(p, failedVms);
					} else {
						LOG.INFO(this, "Skip MAFValidateWorkloadHealthJob as no failed VMs");
					}
				} else if (status.equals(ExecutionStatus.SCHEDULED) || status.equals(ExecutionStatus.RUNNING)) {
					LOG.INFO(this, "Skip MAFValidateWorkloadHealthJob as the previous job is still running.");
				}			
			} else if (jobResult.getResult().size()==0) {
				PaasResponse p = new PaasResponse("MAF", "PostMaintenanceWorkloadHealth", null, null, null);
				p.setUser(OWNER);
				if (failedVms.size() > 0) {
					JobsManager.getInstance().mafPostMaintenanceWorkloadHealthJob(p, failedVms);
				} else {
					LOG.INFO(this, "Skip MAFValidateWorkloadHealthJob as no failed VMs");
				}
			}
			
		} catch (Exception ex) {
			LOG.ERROR(this, ex, "MAFSharkJob failed with the exception: " + ex.getMessage());
		}
		LOG.INFO(this, "MAFSharkJob completed.");
	}
	
}