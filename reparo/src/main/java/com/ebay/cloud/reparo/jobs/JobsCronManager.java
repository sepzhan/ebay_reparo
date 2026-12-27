package com.ebay.cloud.reparo.jobs;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

import com.ebay.cloud.reparo.jobs.cronjobs.*;
import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;
import org.quartz.JobDetail;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.jobs.JobsCronManager.Flip;
import com.ebay.cloud.reparo.jobs.JobsCronManager.NotifyType;
import com.ebay.cloud.reparo.peers.PeersManager;
import com.ebay.cloud.reparo.scheduler.JobId;
import com.ebay.cloud.reparo.scheduler.JobMessageManager;
import com.ebay.cloud.reparo.scheduler.JobStatusDetails;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.util.EmailClient;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.PropertyExpander;
import com.ebay.cloud.reparo.workflow.WorkflowConstants;

/*
** Manage all Cron Jobs
*/
public class JobsCronManager {

    private final List<String> m_jobs;
    private Map<String, JobId> m_scheduledJobs;

    public static final String OWNER = "ReparoCron";
    public static final String JOB_SERVICE_ID = "JobsCronManager";
    private static final String JOB_CRON = "CronPeriod";
    public static final String JOB_CLEANUP = "JobCleanup";
    public static final String JOB_MONITOR = "JobMonitor";
    public static final String JOB_INDEXSHARK = "IndexShark";
    public static final String JOB_FAULTYASSETSSHARK = "FaultyAssetsShark";
    public static final String JOB_TICKETSSHARK = "TicketsShark";
    public static final String JOB_MESSAGINGSHARK = "MessagingShark";
    public static final String JOB_BREAKFIXSHARK = "BreakfixShark";
    public static final String JOB_PRUNE_QRTZ_DATA = "PruneQrtzData";
    public static final String JOB_DISCOVERYSHARK = "DiscoveryShark";
    public static final String JOB_REPORT = "JobReportShark";
    public static final String JOB_APPMONSHARK = "AppmonShark";
    public static final String JOB_VMRESETSHARK = "VMResetShark";
    public static final String JOB_NOVARESETSHARK = "NovaResetShark";
    public static final String JOB_TESTCOMPUTECLEANUP = "TestComputeCleanup";
    public static final String JOB_FIXNODELOMSHARK = "FixNodeLomShark";
    public static final String JOB_DUALNODESERVER = "DualNodeServerCheckShark";
    public static final String JOB_LOMSHARK = "LOMShark";
    public static final String JOB_APPDECOMSHARK = "AppDecomShark";
    public static final String JOB_DELETETECHREFRESHHVSHARK = "DeleteTechrefreshHVShark";
    public static final String JOB_RECLAIMVMSHARK = "ReclaimVMShark";
    public static final String JOB_RECLAIMC3VMSHARK = "ReclaimC3VMShark";
    public static final String JOB_ALTUSSHARK = "AltusShark";
    public static final String JOB_ALTUSCOMPLIANCESHARK = "AltusComplianceShark";
    public static final String JOB_WORKFLOWSHARK = "WorkflowShark";
    private static final int CRON_UNSCHEDULED_YEAR = 2030;
	public static final String JOB_HYPERVISORREBALANCINGSHARK = "HypervisorRebalancingShark";
	public static final String JOB_FIXC3HYPERVISORSHARK = "FixC3HypervisorShark";
	public static final String JOB_VENDORDONESHARK = "VendorDoneShark";
    public static final String JOB_GPUASSETSAUDITSHARK = "GpuAssetsAuditShark";
	public static final String JOB_NEWBREAKFIXSCANSHARK = "NewBreakfixScanShark";
	public static final String JOB_TESSINFODBREFRESHSHARK = "TessInfoDBRefreshShark";
	public static final String JOB_ALERTMETRICSREFRESHSHARK = "AlertMetricsRefreshShark";
	public static final String JOB_REMEDIATIONKPISHARK = "RemediationKPIShark";
	public static final String JOB_ASSETMETRICSHARK="AssetMetricShark";
	public static final String JOB_RACKBOOTSTRAPMETRICSHARK="RackBootstrapMetricShark";
	public static final String JOB_UNPINGABLE_C3VM_SHARK = "UnpingableC3VMShark";
	public static final String JOB_MARKASSETTECHREFRESHSHARK = "MarkAssetTechrefreshShark";
	public static final String JOB_TECHREFRESHVMNOVAMIGRATESHARK = "TechrefreshVMNovaMigrateShark";
	public static final String JOB_TECHREFRESHVMGENERICPOOLSHARK = "TechrefreshVMGenericPoolShark";
	public static final String JOB_TECHREFRESHV3VMMIGRATIONSHARK = "TechrefreshV3VMMigrationShark";
	public static final String JOB_PATCHINGSHARK = "PatchingShark";
	public static final String JOB_MAFSHARK = "MAFShark";
	public static final String JOB_MAFPROACTIVEHEALTHSCANSHARK = "MAFProactiveHealthScanShark";
	public static final String JOB_MAFUNHEALTHYPOOLALERTINGSHARK = "MAFUnhealthyPoolAlertingShark";
	public static final String JOB_LOWINVENTORYALERTINGSHARK = "LowInventoryAlertingShark";
	public static final String JOB_GENERICPATCHINGSHARK = "GenericPatchingShark";
	public static final String JOB_POWERMANAGEMENTSHARK = "PowerManagementShark";
	public static final String JOB_RESTRICTEDDATAASSETSHARK = "RestrictedDataAssetShark";
	public static final String JOB_POWERUSAGESHARK = "PowerUsageShark";
	public static final String JOB_FCICOLLECTIONSHARK = "FCICollectionShark";
	public static final String JOB_POWERREADINGSHARK = "PowerReadingShark";
	public static final String JOB_INVENTORYPARTINDEXSHARK = "InventoryPartIndexShark";
	public static final String JOB_TECHREFRESHVMSASTANDALONESHARK = "TechrefreshVMSAStandAloneShark";
	public static final String JOB_TECHREFRESHVMC3OVERLAYSTANDALONESHARK = "TechrefreshVMC3OverlayStandAloneShark";
	public static final String JOB_TECHREFRESHVMC3OVERLAYDELETESHARK = "TechrefreshVMC3OverlayDeleteShark";
	public static final String JOB_TECHREFRESHUNBOOTSTRAPSHARK = "TechrefreshUnbootstrapShark";
	public static final String JOB_PICKPAUSEDWORKFLOWSHARK = "PickPausedWorkflowShark";
	public static final String JOB_LOMHEALTHCHECKSHARK = "LomHealthCheckShark";
	public static final String JOB_HEATMAPSENSORMETRICSSHARK = "HeatMapSensorMetricsCheckShark";
	public static final String JOB_HEATMAPSELMETRICSSHARK = "HeatMapSelMetricsCheckShark";
	public static final String JOB_HEATMAPLOMMETRICSSHARK = "HeatMapLomMetricsCheckShark";
	public static final String JOB_HEATMAPDISKMETRICSSHARK = "HeatMapDiskMetricsCheckShark";
	public static final String JOB_HEATMAPALERTHANDLESHARK = "HeatMapAlertsHandleShark";
	public static final String JOB_TESTSHARK = "TestShark";
    public static final String JOB_REMEDIATIONSHARK = "RemediationShark";
    public static final String JOB_CIRCUITBREAKER = "CircuitBreakerShark";
    public static final String JOB_WARMCACHEAUDIT = "WarmCacheAuditShark";
    public static final String JOB_HWMETRICSCOLLECTOR = "HWMetricsCollectorShark";
    public static final String JOB_LOOPRAJSTOP = "LoopingRAJStopShark";
    public static final String JOB_WARMCACHEASSETSTATSSHARK = "WarmCacheAssetStatsShark";
	public static final String JOB_MAFADBSWITCHOVERSHARK = "MAFAdbSwitchoverShark";
	public static final String JOB_MAFHEALTHMONITORSHARK = "MAFHealthMonitorShark";
	

    /**
     * Construct a Jobs Cron Manager.
     */
    public JobsCronManager(JobsManager jobsManager) throws Exception {
        m_scheduledJobs = new ConcurrentHashMap<String, JobId>();
        m_jobs = new ArrayList<String>();

        m_jobs.add(JOB_CLEANUP);
        m_jobs.add(JOB_INDEXSHARK);
        m_jobs.add(JOB_FAULTYASSETSSHARK);
        m_jobs.add(JOB_TICKETSSHARK);
        m_jobs.add(JOB_MESSAGINGSHARK);
        m_jobs.add(JOB_BREAKFIXSHARK);
        m_jobs.add(JOB_MONITOR);
        m_jobs.add(JOB_PRUNE_QRTZ_DATA);
        m_jobs.add(JOB_DISCOVERYSHARK);
        m_jobs.add(JOB_ALTUSSHARK);
        m_jobs.add(JOB_APPMONSHARK);
        m_jobs.add(JOB_VMRESETSHARK);
        m_jobs.add(JOB_NOVARESETSHARK);
        m_jobs.add(JOB_TESTCOMPUTECLEANUP);
        m_jobs.add(JOB_LOMSHARK);
        m_jobs.add(JOB_FIXNODELOMSHARK);
        m_jobs.add(JOB_DUALNODESERVER);
        m_jobs.add(JOB_APPDECOMSHARK);
        m_jobs.add(JOB_RECLAIMVMSHARK);
        m_jobs.add(JOB_DELETETECHREFRESHHVSHARK);
        m_jobs.add(JOB_RECLAIMC3VMSHARK);
        m_jobs.add(JOB_FIXC3HYPERVISORSHARK);
        m_jobs.add(JOB_VENDORDONESHARK);
		m_jobs.add(JOB_GPUASSETSAUDITSHARK);
        m_jobs.add(JOB_NEWBREAKFIXSCANSHARK);
        m_jobs.add(JOB_TESSINFODBREFRESHSHARK); 
        m_jobs.add(JOB_ALERTMETRICSREFRESHSHARK);        
        m_jobs.add(JOB_REMEDIATIONKPISHARK);
        m_jobs.add(JOB_UNPINGABLE_C3VM_SHARK);
        m_jobs.add(JOB_REPORT);
        m_jobs.add(JOB_ASSETMETRICSHARK);
        m_jobs.add(JOB_RACKBOOTSTRAPMETRICSHARK);
        m_jobs.add(JOB_MARKASSETTECHREFRESHSHARK);
        m_jobs.add(JOB_TECHREFRESHVMNOVAMIGRATESHARK);
        m_jobs.add(JOB_TECHREFRESHVMGENERICPOOLSHARK);
        m_jobs.add(JOB_TECHREFRESHV3VMMIGRATIONSHARK);
        m_jobs.add(JOB_PATCHINGSHARK);
        m_jobs.add(JOB_MAFSHARK);
        m_jobs.add(JOB_MAFPROACTIVEHEALTHSCANSHARK);
        m_jobs.add(JOB_MAFUNHEALTHYPOOLALERTINGSHARK);
        m_jobs.add(JOB_LOWINVENTORYALERTINGSHARK);
        m_jobs.add(JOB_GENERICPATCHINGSHARK);
        m_jobs.add(JOB_POWERMANAGEMENTSHARK);
        m_jobs.add(JOB_RESTRICTEDDATAASSETSHARK);
        m_jobs.add(JOB_POWERUSAGESHARK);
        m_jobs.add(JOB_FCICOLLECTIONSHARK);
        m_jobs.add(JOB_INVENTORYPARTINDEXSHARK);
        m_jobs.add(JOB_TECHREFRESHVMSASTANDALONESHARK);
        m_jobs.add(JOB_TECHREFRESHVMC3OVERLAYSTANDALONESHARK);
        m_jobs.add(JOB_TECHREFRESHVMC3OVERLAYDELETESHARK);
        m_jobs.add(JOB_TECHREFRESHUNBOOTSTRAPSHARK);
        m_jobs.add(JOB_PICKPAUSEDWORKFLOWSHARK);
        m_jobs.add(JOB_LOMHEALTHCHECKSHARK);
        m_jobs.add(JOB_HEATMAPSENSORMETRICSSHARK);
        m_jobs.add(JOB_HEATMAPSELMETRICSSHARK);
        m_jobs.add(JOB_HEATMAPLOMMETRICSSHARK);
        m_jobs.add(JOB_HEATMAPDISKMETRICSSHARK);
        m_jobs.add(JOB_HEATMAPALERTHANDLESHARK);
        m_jobs.add(JOB_ALTUSCOMPLIANCESHARK);
        m_jobs.add(JOB_WORKFLOWSHARK);
        m_jobs.add(JOB_TESTSHARK);
        m_jobs.add(JOB_REMEDIATIONSHARK);
        m_jobs.add(JOB_CIRCUITBREAKER);
        m_jobs.add(JOB_WARMCACHEAUDIT);
        m_jobs.add(JOB_HWMETRICSCOLLECTOR);
        m_jobs.add(JOB_POWERREADINGSHARK);
        m_jobs.add(JOB_LOOPRAJSTOP);
        m_jobs.add(JOB_WARMCACHEASSETSTATSSHARK);
        m_jobs.add(JOB_MAFADBSWITCHOVERSHARK);
        m_jobs.add(JOB_MAFHEALTHMONITORSHARK);
        LOG.INFO(this, "JobsCronManager initialized.");
    }

    public List<String> getJobs() {
        return m_jobs;
    }

    public boolean isValidJob(String jobName) {
        return m_jobs.contains(jobName);
    }

    public boolean isScheduled(String jobName) {
        return (m_scheduledJobs.containsKey(jobName));
    }
    public boolean isScheduled(JobId jobId) {
        return (m_scheduledJobs.containsValue(jobId));
    }

    public void resetJobs() {
        m_scheduledJobs.clear();
    }

    public void setJob(String jobName, JobId jobId, String cron) {
        LOG.DEBUG(this, jobName + " CRON job scheduled [" + cron + "]: " + jobId);
        m_scheduledJobs.put(jobName, jobId);
    }

	public synchronized JobId schedule(String jobName, String user) {
		final String cron = PaasContext.getProperty("job." + jobName + ".cron");
		if (StringUtils.isBlank(cron)) {
			LOG.ERROR(this, "Failure scheduling CRON " + jobName + " no cron period configured.");
			return null;
		}

		checkScheduledJobsLocally();

		if (isScheduled(jobName)) {
			LOG.WARN(this, "Job already scheduled [" + user + "]: " + jobName);
			return null;
		}

		LOG.INFO(this, "Scheduling job [" + user + "]: " + jobName);
		try {
			Calendar c = Calendar.getInstance();
			final JSONObject input = new JSONObject();
			input.put(JOB_SERVICE_ID, jobName);
			input.put(JOB_CRON, cron);
			input.put(JobConstants.ID, jobName);
			JobId jobId = SchedulerManager.getInstance().scheduleCronJob(getJobClazz(jobName), input, OWNER, jobName,
					c.getTime(), cron, null);	
			setJob(jobName, jobId, cron);
			this.cronPostFlipping(jobName, Flip.TRUNON);
			JobMessageManager.instance().notifiyScheduledCronJobsUpdate(jobId);
			return jobId;
		} catch (Exception e) {
			LOG.ERROR(this, e, "Failure scheduling CRON " + jobName);
		}
		return null;
	}

	public JobId scheduleWorkflowCron(String workflowDefinitionKey, JSONObject input, String cron, String owner)
			throws Exception {
		final SchedulerManager.JobsListFilter filter = new SchedulerManager.JobsListFilter();
		filter.level = SchedulerManager.StatusDetailLevel.JOB_SUMMARY;
		filter.jobName = WorkflowSharkJob.class.getSimpleName();
		filter.searchCronJobsOnly = true;
		List<JobStatusDetails> jobDetails = SchedulerManager.getInstance().listJobs(filter);
		if (jobDetails != null && jobDetails.size() > 0) {
			for (JobStatusDetails jobDetail : jobDetails) {
				if ((jobDetail.getStatus() == JobStatusEnum.SUBMITTED)
						|| (jobDetail.getStatus() == JobStatusEnum.EXECUTING)
						|| (jobDetail.getStatus() == JobStatusEnum.PAUSED)
						|| (jobDetail.getStatus() == JobStatusEnum.COMPLETED)) {
					JobId jobId = jobDetail.getId();
					boolean unscheduled = false;
					try {
						Calendar c = Calendar.getInstance();
						if (jobDetail.getStartTime() != null) {
							c.setTime(jobDetail.getStartTime());
							if (c.get(Calendar.YEAR) >= CRON_UNSCHEDULED_YEAR) {
								unscheduled = true;
								LOG.DEBUG(JobsCronManager.class, "Cron job unscheduled: " + jobDetail.getId());
							} else {
								LOG.DEBUG(JobsCronManager.class, "Cron job scheduled [" + c.get(Calendar.YEAR) + "]: "
										+ jobDetail.getId() + " : starting " + jobDetail.getStartTime());
							}
						} else {
							LOG.INFO(JobsCronManager.class, "Cron job has no start time: " + jobDetail.getId());
						}
					} catch (Exception ce) {
						LOG.DEBUG(JobsCronManager.class, ce, "Failure checking cron job year: " + jobDetail.getId());
					}
					if (!unscheduled) {
						JSONObject jsonInput = (JSONObject) jobDetail.getJobStateData().getJsonInput();
						String workflowName = null;
						if(jsonInput.containsKey(WorkflowConstants.WORKFLOW_SHRAK_NAME)) {
							workflowName = jsonInput.getString(WorkflowConstants.WORKFLOW_SHRAK_NAME);
						} else {
							workflowName = jsonInput.getString(JobConstants.ID);
						}
						if (StringUtils.equalsIgnoreCase(workflowName, workflowDefinitionKey)) {
							// return jobDetail.getId();
							throw new Exception(String.format("Cron job for workflow %s is already in scheduled: %s",
									workflowDefinitionKey, jobDetail.getId().toString()));
						}
					}
				}
			}
		}

		Calendar c = Calendar.getInstance();
		input.put(JOB_SERVICE_ID, JOB_WORKFLOWSHARK);
		input.put(JOB_CRON, cron);
		input.put(JobConstants.ID, workflowDefinitionKey);
		JobId jobId = SchedulerManager.getInstance().scheduleCronJob(getJobClazz(JOB_WORKFLOWSHARK), input, owner,
				workflowDefinitionKey, c.getTime(), cron, null);
		return jobId;
	}

    public enum NotifyType {
    	EMAIL;
    }

	public static void notify(String jobName, String receivers, NotifyType notifyType, String topic, Map<String, String> values) {
		switch (notifyType) {
			case EMAIL:
				Map<String, String> properties = new HashMap<String, String>();
				properties.putAll(values);
				properties.put("jobName", jobName);
				String subject = PaasContext.getProperty(jobName + ".listen.topic", "Cron Job Listen");
				String htmlmsg = null;
				try {
					htmlmsg = PropertyExpander.expandFile(PaasContext.getHome() + PaasContext.getProperty("ctx.mail.notify." + jobName + ".template"),properties);
				} catch (Exception e) {
					LOG.ERROR(JobsCronManager.class, e, "Notify for " + jobName + " is failed to template.");
				}
				String cc = null;
				String bcc = null;
				boolean result = EmailClient.getInstance().sendHTML(subject, htmlmsg, receivers, cc, bcc);
				LOG.INFO(JobsCronManager.class, "Notification for " + jobName + " to " + receivers + " is " + (result?"successful":"failed") + ".");
				break;
			default:
				break;
		}
	}

    private Class getJobClazz(String jobName) throws Exception{
    	 Class clazz=null;
    	 if (JOB_INDEXSHARK.equals(jobName)) {
             clazz = IndexSharkJob.class;
         } else if (JOB_WARMCACHEASSETSTATSSHARK.equals(jobName)) {
             clazz = WarmCacheAssetStatsSharkJob.class;
         } else if (JOB_FAULTYASSETSSHARK.equals(jobName)) { 
         	clazz = FaultyAssetsSharkJob.class;
         } else if (JOB_TICKETSSHARK.equals(jobName)) {
             clazz = TicketsSharkJob.class;
         } else if (JOB_MESSAGINGSHARK.equals(jobName)) {
             clazz = MessagingSharkJob.class;
         } else if (JOB_BREAKFIXSHARK.equals(jobName)) {
             clazz = BreakfixSharkJob.class;
         } else if (JOB_CLEANUP.equals(jobName)) {
             clazz = JobCleanupJob.class;
         } else if (JOB_MONITOR.equals(jobName)) {
             clazz = JobMonitorJob.class;
         }  else if (JOB_PRUNE_QRTZ_DATA.equals(jobName)) {
             clazz = PruneQrtzDataJob.class;
         } else if (JOB_DISCOVERYSHARK.equals(jobName)) {
             clazz = DiscoverySharkJob.class;
         } else if (JOB_ALTUSSHARK.equals(jobName)) {
         	 //clazz = AltusSharkJob.class;
         } else if (JOB_APPMONSHARK.equals(jobName)) {
             //clazz = AppmonSharkJob.class;
         } else if (JOB_VMRESETSHARK.equals(jobName)) {
             //clazz = VMResetSharkJob.class;
         } else if (JOB_NOVARESETSHARK.equals(jobName)) {
             //clazz = NovaResetSharkJob.class;
         } else if (JOB_TESTCOMPUTECLEANUP.equals(jobName)) {
             clazz = TestComputeCleanupSharkJob.class;
         } else if (JOB_LOMSHARK.equals(jobName)) {
             //clazz = LOMSharkJob.class;
         } else if (JOB_FIXNODELOMSHARK.equals(jobName)) {
         	clazz = FixNodeLomSharkJob.class;
         } else if (JOB_APPDECOMSHARK.equals(jobName)) {
             //clazz = AppDecomSharkJob.class;
         } else if (JOB_RECLAIMVMSHARK.equals(jobName)) {
             //clazz = ReclaimVMSharkJob.class;
         } else if (JOB_DELETETECHREFRESHHVSHARK.equals(jobName)) {
             //clazz = DeleteTechrefreshHVSharkJob.class;
         } else if (JOB_RECLAIMC3VMSHARK.equals(jobName)) {
             //clazz = ReclaimC3VMSharkJob.class;
         } else if (JOB_VENDORDONESHARK.equals(jobName)) {
             clazz = VendorDoneSharkJob.class;
		 } else if (JOB_GPUASSETSAUDITSHARK.equals(jobName)) {
			 clazz = GpuAssetsAuditSharkJob.class;
         } else if (JOB_NEWBREAKFIXSCANSHARK.equals(jobName)) {
             clazz = NewBreakfixScanSharkJob.class;
         } else if (JOB_TESSINFODBREFRESHSHARK.equals(jobName)) {
             clazz = TessInfoDBRefreshSharkJob.class;
         } else if (JOB_ALERTMETRICSREFRESHSHARK.equals(jobName)) {
             clazz = AlertMetricsRefreshSharkJob.class;
         } else if (JOB_FIXC3HYPERVISORSHARK.equals(jobName)) {
             //clazz = FixC3HypervisorSharkJob.class;
         } else if (JOB_REMEDIATIONKPISHARK.equals(jobName)) {
             //clazz = RemediationKPISharkJob.class;
         } else if (JOB_UNPINGABLE_C3VM_SHARK.equals(jobName)) {
             //clazz = UnpingableC3VMSharkJob.class;
         } else if (JOB_REPORT.equals(jobName)) {
             clazz = JobReportSharkJob.class;
         } else if (JOB_ASSETMETRICSHARK.equals(jobName)) {
             clazz = AssetMetricSharkJob.class;
         }else if (JOB_RACKBOOTSTRAPMETRICSHARK.equals(jobName)){
         	clazz=RackBootstrapMetricSharkJob.class;
         }else if (JOB_MARKASSETTECHREFRESHSHARK.equals(jobName)){
         	//clazz=MarkAssetTechrefreshSharkJob.class;
         }else if (JOB_TECHREFRESHVMNOVAMIGRATESHARK.equals(jobName)){
         	//clazz=TechrefreshVMNovaMigrateSharkJob.class;
         }else if (JOB_TECHREFRESHVMGENERICPOOLSHARK.equals(jobName)){
         	clazz=TechrefreshVMGenericPoolSharkJob.class;
         }else if (JOB_TECHREFRESHV3VMMIGRATIONSHARK.equals(jobName)){
         	//clazz=TechrefreshV3VMMigrationSharkJob.class;
         }else if (JOB_PATCHINGSHARK.equals(jobName)){
         	clazz=PatchingSharkJob.class;
         }else if (JOB_MAFSHARK.equals(jobName)){
          	clazz=MAFSharkJob.class;
         }else if (JOB_MAFPROACTIVEHEALTHSCANSHARK.equals(jobName)){
           	clazz=MAFProactiveHealthScanSharkJob.class;
         }else if (JOB_MAFUNHEALTHYPOOLALERTINGSHARK.equals(jobName)){
            	clazz=MAFUnhealthyPoolAlertingSharkJob.class;
         }else if (JOB_LOWINVENTORYALERTINGSHARK.equals(jobName)){
           	clazz=LowInventoryAlertingSharkJob.class;
         }else if (JOB_GENERICPATCHINGSHARK.equals(jobName)){
          	clazz=GenericPatchingSharkJob.class;
         }else if (JOB_POWERMANAGEMENTSHARK.equals(jobName)){
           	clazz=PowerManagementSharkJob.class;
         }else if (JOB_RESTRICTEDDATAASSETSHARK.equals(jobName)){
            	clazz=RestrictedDataAssetSharkJob.class;
         }else if (JOB_POWERUSAGESHARK.equals(jobName)){
            	clazz=PowerUsageSharkJob.class;
         } else if (JOB_FCICOLLECTIONSHARK.equals(jobName)) {
        	 clazz = FCICollectionSharkJob.class;
         } else if (JOB_INVENTORYPARTINDEXSHARK.equals(jobName)) {
        	 clazz = InventoryPartIndexSharkJob.class;
         } else if (JOB_TECHREFRESHVMSASTANDALONESHARK.equals(jobName)) {
        	 //clazz=TechrefreshVMSAStandAloneSharkJob.class;
         }else if (JOB_TECHREFRESHVMC3OVERLAYSTANDALONESHARK.equals(jobName)){
          	//clazz=TechrefreshVMC3OverlayStandAloneSharkJob.class;
         }else if (JOB_TECHREFRESHVMC3OVERLAYDELETESHARK.equals(jobName)){
            //clazz=TechrefreshVMC3OverlayDeleteSharkJob.class;
         }else if (JOB_TECHREFRESHUNBOOTSTRAPSHARK.equals(jobName)){
         	clazz=TechrefreshUnbootstrapSharkJob.class;
         }else if(JOB_PICKPAUSEDWORKFLOWSHARK.equals(jobName)){
        	 clazz = PickPausedWorkflowSharkJob.class;
         }else if(JOB_LOMHEALTHCHECKSHARK.equals(jobName)){
        	 clazz = LomHealthCheckSharkJob.class;
         }else if(JOB_HEATMAPSENSORMETRICSSHARK.equals(jobName)){
        	 clazz = HeatMapSensorMetricsCheckSharkJob.class;
         }else if(JOB_HEATMAPSELMETRICSSHARK.equals(jobName)){
        	 clazz = HeatMapSelMetricsCheckSharkJob.class;
         }else if(JOB_HEATMAPLOMMETRICSSHARK.equals(jobName)){
        	 clazz=HeatMapLomMetricsCheckSharkJob.class;
         }else if(JOB_HEATMAPDISKMETRICSSHARK.equals(jobName)){
        	 clazz = HeatMapDiskMetricsCheckSharkJob.class;
         }else if(JOB_HEATMAPALERTHANDLESHARK.equals(jobName)){
        	 clazz = HeatMapAlertsHandleSharkJob.class;
         }else if(JOB_ALTUSCOMPLIANCESHARK.equals(jobName)){
        	 //clazz = AltusComplianceSharkJob.class;
         }else if(JOB_WORKFLOWSHARK.equals(jobName)){
        	 clazz = WorkflowSharkJob.class;
         }else if(JOB_TESTSHARK.equals(jobName)){
        	 //clazz = TestSharkJob.class;
         }else if(JOB_DUALNODESERVER.equals(jobName)){
        	 clazz = DualNodeServerCheckSharkJob.class;
         }else if(JOB_REMEDIATIONSHARK.equals(jobName)) {
        	 clazz = RemediationSharkJob.class;
         }else if(JOB_CIRCUITBREAKER.equals(jobName)) {
        	 //clazz = CircuitBreakerSharkJob.class;
         }else if(JOB_WARMCACHEAUDIT.equals(jobName)) {
        	 //clazz = WarmCacheAuditSharkJob.class;
         }else if(JOB_HWMETRICSCOLLECTOR.equals(jobName)) {
             clazz = HWMetricsCollectorSharkJob.class;
         }else if(JOB_POWERREADINGSHARK.equals(jobName)){
    	     clazz=PowerReadingShark.class;
         }else if(JOB_LOOPRAJSTOP.equals(jobName)){
        	 clazz = LoopingRAJStopSharkJob.class;
         }else if(JOB_MAFADBSWITCHOVERSHARK.equals(jobName)){
        	 clazz = MAFAdbSwitchoverSharkJob.class;
         }else if(JOB_MAFHEALTHMONITORSHARK.equals(jobName)){
        	 clazz = MAFHealthMonitorSharkJob.class;
         }
         else {
             throw new Exception("Unknown/unsupported cron job: " + jobName);
         }
    	 return clazz;
	}

	public synchronized JobId runNow(String jobName, String user) {
		checkScheduledJobsLocally();
        if (isScheduled(jobName)) {
            LOG.WARN(this, "Job already scheduled [" + user + "]: " + jobName);
            return null;
        }

        LOG.INFO(this, "Scheduling job [" + user + "]: " + jobName);
        try {
            SchedulerManager scheduler = SchedulerManager.getInstance();
            final String cron = PaasContext.getProperty("job." + jobName + ".cron");
            if (StringUtils.isBlank(cron)) {
                LOG.ERROR(this, "Failure scheduling CRON " + jobName + 
                    " no cron period configured.");
                return null;
            }
            Class clazz = getJobClazz(jobName);
            Calendar c = Calendar.getInstance();
            final JSONObject input = new JSONObject();
            input.put(JOB_SERVICE_ID, jobName);
            input.put(JOB_CRON, cron);
            JobId jobId = scheduler.scheduleCronJobRunNow(clazz, input, OWNER, jobName, c.getTime(), cron, null);
            //scheduler.unscheduleJob(jobId);
            //setJob(jobName, jobId, cron);
            return jobId;
        } catch (Exception e) {
            LOG.ERROR(this, e, "Failure running now " + jobName);
        }
        return null;
    }

    public synchronized void unschedule(String jobName, String user) throws Exception {
    	checkScheduledJobsLocally();
        JobId jobId = m_scheduledJobs.get(jobName);
        if (jobId == null) {
            LOG.WARN(this, "Job does not appear scheduled [" + user + "]: " + jobName);
            return;
        }
        LOG.INFO(this, "Unscheduling job [" + user + "]: " + jobName);
        unschedule(jobId, user);
    }

	public void unschedule(JobId jobId, String user) throws Exception {
		try {
			JobStatusDetails jobStatusDetails = SchedulerManager.getInstance().getJobStatus(jobId);
			if (jobStatusDetails == null) {
				LOG.WARN(this, "Job does not appear: " + jobId.toString());
				return;
			}
			String runsOnHost = jobStatusDetails.getJobStateData().getRunsOnHost();
			if (StringUtils.equalsIgnoreCase(runsOnHost, PaasContext.getFQDN())) {
				unscheduleCronJobLocally(jobId, user);
			} else {
				JobMessageManager.instance().cancelCronJob(jobId, runsOnHost, user);
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "Failed to get job detail: " + jobId.toString());
		}
	}

    public synchronized void unscheduleCronJobLocally(JobId jobId, String user) throws Exception {
        LOG.INFO(this, "Unscheduling job [" + user + "]: " + jobId.toString());
        try {
            SchedulerManager scheduler = SchedulerManager.getInstance();
            try {
                Calendar c = Calendar.getInstance();
                c.set(Calendar.YEAR, CRON_UNSCHEDULED_YEAR);
                scheduler.rescheduleCronJobLocally(jobId, c.getTime(), 
                    "0 0 0 1 1 ? ");
            } catch (Exception ce) {
                LOG.ERROR(this, ce, "Failure rescheduling cron job.");
                //perhaps running, try cancel job
            } finally {
                try {
                    scheduler.cancelJobLocally(jobId, true);
                } catch (Exception je) {
                    //ignore: job is probably COMPLETED
                }
            }

            String removalKey = null;
            for (Map.Entry<String, JobId> entry : m_scheduledJobs.entrySet()) {
                if (jobId.equals(entry.getValue())) {
                    removalKey = entry.getKey();
                    break;
                }
            }

            if (removalKey != null) {
                m_scheduledJobs.remove(removalKey);
                String jobName = jobId.getName().substring(0, jobId.getName().indexOf("."));
                jobName = jobName.endsWith("Job")||jobName.endsWith("job") ? jobName.substring(0, jobName.length()-3) : jobName;
                LOG.DEBUG(this, "JobName is " + jobName + ".");
                this.cronPostFlipping(jobName, Flip.TRUNOFF);
            }

            JobMessageManager.instance().notifiyScheduledCronJobsUpdate(jobId);
        } catch (Exception e) {
            LOG.ERROR(this, e, "Failure unscheduling CRON " + jobId.toString());
        }
    }
    
	public enum Flip {
		TRUNOFF, TRUNON;
	}

	private void cronPostFlipping(String jobName, Flip flip) {
		if (!StringUtils.isBlank(jobName)) {
			String defaultScheduled = jobName + ".scheduled.default";
			boolean enabled = PaasContext.getBooleanProperty(defaultScheduled, false);
			LOG.DEBUG(this, "Value of " + defaultScheduled + " for " + jobName + " is " + enabled);
			boolean alert = (flip.equals(Flip.TRUNOFF) && enabled) ? true : false;
			alert = ((flip.equals(Flip.TRUNON) && !enabled) || alert) ? true : false;
			if (PaasContext.contains(defaultScheduled) && alert) {
				String listenerString = PaasContext.getProperty(jobName + ".listener", "DL-eBay-Cloud-Remediation");
				Map<String, String> properties = new HashMap<String, String>();
				properties.put("defaultStatus", enabled ? "enabled" : "disabled");
				properties.put("status", enabled ? "disabled" : "enabled");
				String topic = PaasContext.getProperty(jobName + ".listen.topic", "Cron Job Status");
				notify(jobName, listenerString, NotifyType.EMAIL, topic, properties);
			}
		} else {
			LOG.ERROR(this, "Job name is missing.");
		}
	}

    public static void checkScheduledJobsLocally() {
		try {
			Map<String, JobId> scheduledJobs = new HashMap<>();
			JobsCronManager jobsCronManager = JobsManager.getInstance().getCronManager();
			final SchedulerManager.JobsListFilter filter = new SchedulerManager.JobsListFilter();
			filter.level = SchedulerManager.StatusDetailLevel.JOB_SUMMARY;
			filter.limit = 500;
			filter.userName = OWNER;
			filter.searchCronJobsOnly = true;
			List<JobStatusDetails> jobDetails = SchedulerManager.getInstance().listJobs(filter);
			if (jobDetails != null && jobDetails.size() > 0) {
				for (JobStatusDetails jobDetail : jobDetails) {
					if ((jobDetail.getStatus() == JobStatusEnum.SUBMITTED)
							|| (jobDetail.getStatus() == JobStatusEnum.EXECUTING)
							|| (jobDetail.getStatus() == JobStatusEnum.PAUSED)
							|| (jobDetail.getStatus() == JobStatusEnum.COMPLETED)) {
						JobId jobId = jobDetail.getId();
						boolean unscheduled = false;
						try {
							Calendar c = Calendar.getInstance();
							if (jobDetail.getStartTime() != null) {
								c.setTime(jobDetail.getStartTime());
								if (c.get(Calendar.YEAR) >= CRON_UNSCHEDULED_YEAR) {
									unscheduled = true;
									LOG.DEBUG(JobsCronManager.class, "Cron job unscheduled: " + jobDetail.getId());
								} else {
									LOG.DEBUG(JobsCronManager.class, "Cron job scheduled [" + c.get(Calendar.YEAR)
											+ "]: " + jobDetail.getId() + " : starting " + jobDetail.getStartTime());
								}
							} else {
								LOG.INFO(JobsCronManager.class, "Cron job has no start time: " + jobDetail.getId());
							}
						} catch (Exception ce) {
							LOG.DEBUG(JobsCronManager.class, ce,
									"Failure checking cron job year: " + jobDetail.getId());
						}
						for (String job : jobsCronManager.getJobs()) {
							if (!unscheduled && jobId.getName().startsWith(job)) {
								// jobsCronManager.setJob(job,
								// jobDetail.getId(), "unknown");
								scheduledJobs.put(job, jobDetail.getId());
							}
						}
					}
				}

				synchronized (jobsCronManager) {
					jobsCronManager.resetJobs();
					for (String jobName : scheduledJobs.keySet()) {
						jobsCronManager.setJob(jobName, scheduledJobs.get(jobName), "unknown");
					}
				}
			}
		} catch (Exception e) {
			LOG.ERROR(JobsCronManager.class, e, "Failure checking CRON jobs.");
		}
    }
}