package com.ebay.cloud.reparo.jobs.cronjobs;

import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.DBAccess;
import com.ebay.cloud.reparo.heatmap.sensor.PSUBlackList;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.jira.JiraClient;
import com.ebay.cloud.reparo.jobs.EmailNotify;
import com.ebay.cloud.reparo.jobs.JobUtil;
import com.ebay.cloud.reparo.jobs.JobsCronManager;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.messaging.MessagingManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobException;
import com.ebay.cloud.reparo.scheduler.SchedulerJob;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.stackstash.StackStashManager;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServerApp;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.techrefresh.TechrefreshStatus;
import com.ebay.cloud.reparo.techrefresh.TechrefreshStatus.BatchStatus;
import com.ebay.cloud.reparo.techrefresh.TechrefreshStatus.Status;
import com.ebay.cloud.reparo.techrefresh.TechrefreshStatus.SubStatus;
import com.ebay.cloud.reparo.techrefresh.TechrefreshStatus.TechrefreshVMPath;
import com.ebay.cloud.reparo.techrefresh.TechrefreshVMDao;
import com.ebay.cloud.reparo.util.DateUtil;
import com.ebay.cloud.reparo.util.EmailClient;
import com.ebay.cloud.reparo.util.EmailNotifyUtil;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.v1.common.types.ExecutionStatus;

/**
 * TechrefreshVMGenericPoolSharkJob: 1. Index new generic pool vms that need to
 * be techrefreshed 2. Refresh current indexed vms techrefresh status 3. Flex
 * down marked as tobeflexdown vms 4. Flex up marked as to beflexup vms 5. check
 * current flex up/down/delete job status 6. update Tech refresh batch status 7.
 * Schedule next batch 8. Send out user notification
 * 
 */
public class TechrefreshVMGenericPoolSharkJob extends CronJob implements
SchedulerJob {
	private static SchedulerManager s_scheduler = SchedulerManager
			.getInstance();
	public static final String OWNER = "TechrefreshVMGenericPoolSharkJob";
	public static final String REASON = "Tech Refresh";
	public static final String VM = "VM";
	public static final String BM = "BM";

	private TechrefreshVMDao MVMDAO = new TechrefreshVMDao();
	private StackStashManager MSTASHMGR = null; //StackStashManager.getInstance();
	private String EMAILNOTIFY = PaasContext
			.getProperty("job.TechrefreshVMShark.emailNotify");
	private Boolean DRYRUN = PaasContext.getBooleanProperty(
			"job.TechrefreshVMGenericPoolShark.dryrun", true);
	private int FLEXDOWNBATCHSIZE = PaasContext.getIntProperty(
			"job.TechrefreshVMGenericPoolShark.flexdown.batchsize", 10);
	private int FLEXUPBATCHSIZE = PaasContext.getIntProperty(
			"job.TechrefreshVMGenericPoolShark.flexup.batchsize", 10);
	private int DECOMPOOLBATCHSIZE = PaasContext.getIntProperty(
			"job.TechrefreshVMGenericPoolShark.decompool.batchsize", 1);
	private Boolean EMAILONSUCCEED = PaasContext.getBooleanProperty(
			"job.TechrefreshVMShark.emailNotify.onSucceed", true);
	private int CUTOVERINDAYS = PaasContext.getIntProperty(
			"job.TechrefreshVMGenericPoolShark.cutover.indays", -1);
	private int SCHEDULEBATCHSIZE = PaasContext.getIntProperty(
			"job.TechrefreshVMGenericPoolShark.schedule.batchsize", 5);
	private int NOTIFICATIONINTERVALINDAYS = PaasContext
			.getIntProperty(
					"job.TechrefreshVMGenericPoolShark.notification.interval.indays",
					5);
	private String TESTPOOL = PaasContext.getProperty(
			"job.TechrefreshVMGenericPoolShark.test.pool",
			null);
	private String RACKList = "";//PaasContext.getProperty("job.TechrefreshVMShark.racks");
	private Boolean MIGRATEALLTECHREFRESHRACKS=PaasContext.getBooleanProperty("job.TechrefreshVMGenericPoolShark.migratealltechrefreshracks",false);
	private Boolean REIDENTIFY = PaasContext.getBooleanProperty(
			"job.TechrefreshVMGenericPoolShark.reidentifyvm", true);

	private String EMAILBCC=PaasContext.getProperty("job.TechrefreshVMGenericPoolShark.notify.bcc");

	private JobsManager JOBMGR = JobsManager.getInstance();

	// Used with unit tests only!
	public static void setScheduler(SchedulerManager scheduler) {
		s_scheduler = scheduler;
	}

	public Entity describe() {
		return DescribeUtils
				.describeJob(
						this.getClass().getSimpleName(),
						DescribeUtils.JOB_TYPE_SHARK,
						null,
						PaasContext
						.getProperty("job.TechrefreshVMGenericPoolShark.describe"));
	}

	@Override
	public void execute(ExecutionContext ctx) throws JobException {

		CronContext cronContext = null;
		try {
			cronContext = new CronContext(ctx, s_scheduler);
		} catch (final Exception e) {
			throw new JobException("Failure initializing CronContext", e);
		}

		StringBuffer emailContent = new StringBuffer();

		PaasResponse res = new EntityResponse(
				JobsCronManager.JOB_TECHREFRESHVMGENERICPOOLSHARK,
				JobsCronManager.JOB_TECHREFRESHVMGENERICPOOLSHARK, null, null, null);
		res.setUser(OWNER);

		try {
			// acquired lock for this shark job
			if (!JobUtil.acquireLockForCronJob(res,
					JobsCronManager.JOB_TECHREFRESHVMGENERICPOOLSHARK)) {
				return;
			}

			if (!isValid(ctx, cronContext,
					JobsCronManager.JOB_TECHREFRESHVMGENERICPOOLSHARK)) {
				LOG.WARN(
						this,
						"Techrefresh vm generic pool Shark NOT PERFORMING tasks, Reparo is not healthy or a site outage is in effect.");
				return;
			}

			Calendar c = Calendar.getInstance();
			c.set(Calendar.MILLISECOND, 0);
			// remove microsecond for mysql date comparation
			Date checkDate = c.getTime(); // timestamp to mark the vm is
			// refreshed or not
			emailContent.append("Run Date: " + DateUtil.format(checkDate))
			.append("\n");

			if (REIDENTIFY){
				//1. identified new vms that need to be techrefreshed int
				int totalGenericVm=identifyGenericPoolMigrateTechRefreshVM(checkDate);
				emailContent.
				append("Total identified generic pool vms: "+totalGenericVm
						).append("\n");

				//2. refresh the one not need to be techrefreshe anymore int
				int cleanedVm=refreshIdentifiedVM(checkDate); 
				emailContent.append(
						"Total techrefreshed genric pool vms since last run: "+
								cleanedVm).append("\n");
			}

			// 3. check current running job
			int jobdone = checkingCurrentRunningJobStatus(checkDate);
			emailContent.append(
					"Total techrefreshed job done since last run: " + jobdone)
					.append("\n");

			// 4. trigger individual flex down vm job
			// check individual vm that is marked as flex down
			int flexdownVm = triggerFlexdownJob();
			emailContent.append("Total flexdown vm: " + flexdownVm)
			.append("\n");

			// 5. trigger flex up vm job
			// check individual vm that is marked as to be replaced
			int flexupVm = triggerFlexupJob();
			emailContent.append("Total flexup vm: " + flexupVm).append("\n");

			// 5.5 trigger decom pool job
			// check individual vm that is marked as to be replaced
			int decomPool = triggerDecomPoolJob();
			emailContent.append("Total decom pool: " + decomPool).append("\n");

			// 6. update batch status
			int updatedBatch = updateBatches(checkDate);
			emailContent.append("Total updated batch count: " + updatedBatch)
			.append("\n");

			// 7. schedule next batch
			int scheduledBatch = scheduleNextBatch(checkDate);
			emailContent.append(
					"Total scheduled next batch count: " + scheduledBatch)
					.append("\n");
			
			//7.5 force move vm to TobeFlexdown
			int forceFlexdown=moveVMToToBeFlexdown(checkDate);
			emailContent.append(
					"Total system mark vm to ToBeFlexdown: " + forceFlexdown)
					.append("\n");

			// 8. send notification email based on batch status
			int notifiedBatch = notifyBatches(checkDate);
			emailContent.append("Total notified batch: " + notifiedBatch)
			.append("\n");

			if (EMAILONSUCCEED) {
				sendEmailNotify(emailContent, EMAILNOTIFY, true);
			}
		} catch (final Exception e) {
			emailContent.append("Exception: " + e.getMessage());
			sendEmailNotify(emailContent, EMAILNOTIFY, false);
			LOG.ERROR(this, "Failure to run TechrefreshVMGenericPoolShark: "
					+ e.getMessage());
		} finally {
			JobUtil.releaseLock(JobsCronManager.JOB_TECHREFRESHVMGENERICPOOLSHARK);
		}
	}

	private int moveVMToToBeFlexdown(Date checkDate) throws Exception{
		int total=0;
		String batchId=null;
		Integer id=null;
		String fqdn=null;
		// find out all scheduled batch and passed the scheduled cutover date
		EntityResult result = MVMDAO.searchBatch(
				"cur_step=? and migration_path=? and next_step=? and next_step_date_scheduled is not null and next_step_date_scheduled<=? ", null, new Object[] {
						BatchStatus.Scheduled.toString(),
						TechrefreshVMPath.GenericPool.toString(),BatchStatus.ConfirmCutOver.toString(),checkDate });
		if (result !=null && result.getTotalNum()>0){
			for (Entity aBatch: result.getResult()){
				batchId = aBatch.get("batch_id");
				EntityResult vms = MVMDAO.searchVM("batch_id=? and status=? and (sub_status is null or sub_status =?) and current_job is null", null,
						null, new Object[] { batchId,TechrefreshStatus.Status.Scheduled.toString(),TechrefreshStatus.SubStatus.Replaced.toString()});
				if (vms.getResult() != null) {
					for (Entity aVM : vms.getResult()) {
						id = new Integer(aVM.get("id"));
						fqdn=aVM.get("fqdn");
						MVMDAO.updateVMTechrefreshStatus(id, TechrefreshStatus.Status.Scheduled, TechrefreshStatus.SubStatus.TobeFlexdown, null, null, OWNER);
						MessagingManager.getInstance().send(MessagingManager.CATEGORY.techrefresh,
								MessagingManager.TYPE.SERVER, fqdn,
								"is marked "+TechrefreshStatus.SubStatus.TobeFlexdown.toString(),
								OWNER);
						total+=1;
					}
				}
			}
		}
		return total;
	}

	private int checkingCurrentRunningJobStatus(Date checkDate)
			throws Exception {
		int total = 0;
		total += checkingFlexingupJobStatus(checkDate);
		total += checkingFlexingDownJobStatus(checkDate);
		total += checkingDecommissionPoolJobStatus(checkDate);
		return total;
	}

	private int checkingFlexingupJobStatus(Date checkDate) throws Exception {
		int total = 0;
		Map<String, ExecutionStatus> flexupResult=new HashMap<String, ExecutionStatus>();
		String currentJob = null;
		int currentJobCount = 0;
		Integer id = null;
		Object[] params = new Object[3];
		// check all flexup job
		params[0] = SubStatus.Replacing.toString();
		params[1] = TechrefreshStatus.TechrefreshVMPath.GenericPool.toString();
		params[2] = Status.Scheduled.toString();
		EntityResult result = MVMDAO
				.searchVM(
						"sub_status=? and migration_path=? and status=? and current_job is not null",
						null, null, params);
		if (result != null && result.getTotalNum() > 0) {
			for (Entity vm : result.getResult()) {
				currentJob = vm.get("current_job");
				currentJobCount = new Integer(vm.get("current_job_count"));
				id = new Integer(vm.get("id"));
				currentJob=currentJob.trim();
				if (currentJob.length() <= 0) {
					continue;
				}
				ExecutionStatus status=flexupResult.get(currentJob);
				if (status ==null){
					status = JobsManager.getInstance()
						.getJobExecStatus(currentJob);
					flexupResult.put(currentJob, status);
				}
				if (ExecutionStatus.COMPLETED.equals(status)) {
					MVMDAO.updateVMTechrefreshStatus(id, Status.Scheduled,
							SubStatus.Replaced, null, null, null);
					MVMDAO.clearVMTechrefreshJob(id);

					total += 1;
				} else if (status==null || ExecutionStatus.CANCELLED.equals(status)
						|| ExecutionStatus.FAILED.equals(status)) {
					if (currentJobCount < 3) {
						// give one more try
						MVMDAO.updateVMTechrefreshStatus(id, Status.Scheduled,
								SubStatus.TobeReplaced, null, null, null);
					} else {
						// mark as failed for techrefresh
						MVMDAO.updateVMTechrefreshStatus(id, Status.Failed,
								null, null, "flex up failed", null);
						MVMDAO.clearVMTechrefreshJob(id);
						openTechRefreshTicket(vm.get("ip"), vm.get("fqdn"), vm.get("src_hypervisor_fqdn"), vm.get("src_asset_id"), 
								vm.get("src_rack_id"), vm.get("function"), vm.get("tenants"), "Flexup (to provide a replacement VM)", OWNER);
					}
					total += 1;
				} else {
					// not finish yet
					continue;
				}
			}
		}
		return total;
	}

	private int checkingFlexingDownJobStatus(Date checkDate) throws Exception {
		int total = 0;
		String currentJob = null;
		int currentJobCount = 0;
		Integer id = null;
		Object[] params = new Object[3];
		// check all flexup job
		params[0] = SubStatus.Flexingdown.toString();
		params[1] = TechrefreshStatus.TechrefreshVMPath.GenericPool.toString();
		params[2] = Status.Scheduled.toString();
		EntityResult result = MVMDAO
				.searchVM(
						"sub_status=? and migration_path=? and status=? and current_job is not null",
						null, null, params);
		if (result != null && result.getTotalNum() > 0) {
			for (Entity vm : result.getResult()) {
				currentJob = vm.get("current_job");
				currentJobCount = new Integer(vm.get("current_job_count"));
				id = new Integer(vm.get("id"));

				ExecutionStatus status = JobsManager.getInstance()
						.getJobExecStatus(currentJob);
				if (ExecutionStatus.COMPLETED.equals(status)) {
					MVMDAO.updateVMTechrefreshStatus(id, Status.Scheduled,
							SubStatus.Flexeddown, null, null, null);
					MVMDAO.clearVMTechrefreshJob(id);
					total += 1;
				}
				if (status==null || ExecutionStatus.CANCELLED.equals(status)
						|| ExecutionStatus.FAILED.equals(status)) {
					if (currentJobCount < 3) {
						// give one more try
						MVMDAO.updateVMTechrefreshStatus(id, Status.Scheduled,
								SubStatus.TobeFlexdown, null, null, null);
					} else {
						// mark as failed for techrefresh
						MVMDAO.updateVMTechrefreshStatus(id, Status.Failed,
								null, null, "flex down failed", null);
						MVMDAO.clearVMTechrefreshJob(id);
						openTechRefreshTicket(vm.get("ip"), vm.get("fqdn"), vm.get("src_hypervisor_fqdn"), vm.get("src_asset_id"), 
								vm.get("src_rack_id"), vm.get("function"), vm.get("tenants"), "Flex down", OWNER);
					}
				} else {
					// not finish yet
					continue;
				}
			}
		}
		return total;
	}

	private int checkingDecommissionPoolJobStatus(Date checkDate) throws Exception {
		int total = 0;
		String currentJob = null;
		int currentJobCount = 0;
		Integer id = null;
		Object[] params = new Object[3];
		Map<String, ExecutionStatus> decommissionResult=new HashMap<String, ExecutionStatus>();
		HashMap<String, String> poolmap = new HashMap<String, String>();
		// check all decomm app job
		params[0] = SubStatus.PoolDecommissioning.toString();
		params[1] = TechrefreshStatus.TechrefreshVMPath.GenericPool.toString();
		params[2] = Status.Scheduled.toString();
		EntityResult result = MVMDAO
				.searchVM(
						"sub_status=? and migration_path=? and status=? and current_job is not null",
						null, null, params);
		if (result != null && result.getTotalNum() > 0) {
			for (Entity vm : result.getResult()) {
				currentJob = vm.get("current_job");
				currentJobCount = new Integer(vm.get("current_job_count"));
				id = new Integer(vm.get("id"));

				ExecutionStatus status = decommissionResult.get(currentJob);
				if (status==null){
					status=JobsManager.getInstance().getJobExecStatus(currentJob);
					decommissionResult.put(currentJob, status);
				}
				if (ExecutionStatus.COMPLETED.equals(status)) {
					MVMDAO.updateVMTechrefreshStatus(id, Status.Scheduled,
							SubStatus.PoolDecommissioned, null, null, null);
					MVMDAO.clearVMTechrefreshJob(id);
					total += 1;
				}
				if (status==null || ExecutionStatus.CANCELLED.equals(status)
						|| ExecutionStatus.FAILED.equals(status)) {
					if (currentJobCount < 3) {
						// give one more try
						MVMDAO.updateVMTechrefreshStatus(id, Status.Scheduled,
								SubStatus.TobePoolDecommission, null, null, null);
					} else {
						// mark as failed for techrefresh
						MVMDAO.updateVMTechrefreshStatus(id, Status.Failed,
								null, null, "pool decommission failed", null);
						MVMDAO.clearVMTechrefreshJob(id);
						String pool = vm.get("function");
						if(!poolmap.containsKey(pool)) {
							openTechRefreshPoolTicket(vm.get("function"), vm.get("tenants"), poolmap, "DecommissionApp", OWNER);
						} else {
							String ticketStatus = poolmap.get(pool);
							if(StringUtils.equalsIgnoreCase("filed", ticketStatus)) {
								continue;
							}
						}
					}
				} else {
					// not finish yet
					continue;
				}
			}
		}
		return total;
	}

	private int notifyBatches(Date checkDate) throws Exception {
		int total = 0;
		String batchId;
		// to
		String tenants = null;
		// cc
		String projectMembers = null;
		String subject = null;
		String template = null;

		String nextStep =null;
		String nextStepScheduled =null;
		String nextStepFormat =null;

		if (DRYRUN) {
			tenants = EMAILNOTIFY;
			projectMembers = null;
		}

		EntityResult result = MVMDAO
				.searchBatch(
						"cur_step<>? and migration_path=? and (date_notified is null or DATE_ADD(date_notified, INTERVAL ? DAY)<=now())",
						null,
						new Object[] {
								BatchStatus.Completed.toString(),
								TechrefreshVMPath.GenericPool.toString(),
								NOTIFICATIONINTERVALINDAYS });
		subject = PaasContext
				.getProperty("ctx.mail.notify.techrefresh.genericpoolvms.scheduled.subject");
		template = PaasContext
				.getProperty("ctx.mail.notify.techrefresh.genericpoolvms.scheduled.template");
		if (result.getResult() != null) {
			for (Entity aBatch : result.getResult()) {
				batchId = aBatch.get("batch_id");
				EntityResult vmsEntityResult = vmsOfTechRefresh(batchId);
				nextStep = aBatch.get("next_step");
				nextStepScheduled = aBatch.get("next_step_date_scheduled");
				if (TechrefreshStatus.BatchStatus.ConfirmCutOver.toString().equals(nextStep)){
					nextStepFormat="Flexdown";
				}
				if (!DRYRUN) {
					tenants = aBatch.get("tenants");
					// get all projectMembers
					projectMembers = getProjectMembers(batchId);
				}
				EmailNotify.notifyBatchVMTechrefresh(batchId, nextStepFormat,
						nextStepScheduled, tenants, projectMembers, EMAILBCC, REASON, subject, template, vmsEntityResult.getResult());
				MVMDAO.updateBatchNotificationCount(batchId);
				total += 1;
			}
		}

		// find complete one and send complete email once
		result = MVMDAO
				.searchBatch(
						"cur_step=? and cur_step_num_of_notification=0 and migration_path=?",
						null,
						new Object[] {
								BatchStatus.Completed.toString(),
								TechrefreshVMPath.GenericPool.toString() });
		subject = PaasContext
				.getProperty("ctx.mail.notify.techrefresh.genericpoolvms.completed.subject");
		template = PaasContext
				.getProperty("ctx.mail.notify.techrefresh.genericpoolvms.completed.template");
		if (result.getResult() != null) {
			for (Entity aBatch : result.getResult()) {
				batchId = aBatch.get("batch_id");
				if (!DRYRUN) {
					tenants = aBatch.get("tenants");
					// get all projectMembers
					projectMembers = getProjectMembers(batchId);

				}
				EmailNotify.notifyBatchVMTechrefresh(batchId, null,
						null, tenants, projectMembers, null, REASON, subject, template, null);
				MVMDAO.updateBatchNotificationCount(batchId);
				total += 1;
			}
		}
		return total;
	}
	
	private EntityResult vmsOfTechRefresh(String batchId) throws Exception{
		EntityResult vms=MVMDAO.searchVM("batch_id=? and status<>?", "function,fqdn", null, new Object[]{batchId,TechrefreshStatus.Status.Techrefreshed.toString()});
		return vms;
	}
	
	private String getProjectMembers(String batchId) throws Exception {
		Set<String> projectMembers = new HashSet<String>();
		EntityResult result = MVMDAO.searchVM(
				"batch_id=? and migration_path=?", null, null, new Object[] {
						batchId, TechrefreshVMPath.GenericPool.toString() });
		if (result.getResult() != null) {
			for (Entity aVM : result.getResult()) {
				String temp = aVM.get("project_members");
				if (temp != null) {
					String[] tempArr = temp.split(",");
					for (String aAdd : tempArr) {
						projectMembers.add(aAdd);
					}
				}
			}
		}
		if (projectMembers.size() > 0) {
			return StringUtils.join(projectMembers, ",");
		}
		return null;
	}

	private int updateBatches(Date checkDate) throws Exception {
		int total = 0;
		// find out all not completed batch
		EntityResult result = MVMDAO.searchBatch(
				"cur_step<>? and migration_path=?", null, new Object[] {
						BatchStatus.Completed.toString(),
						TechrefreshVMPath.GenericPool.toString() });
		if (result.getResult() != null) {
			for (Entity aBatch : result.getResult()) {
				boolean isCompleted = true;
				String batchId = aBatch.get("batch_id");
				EntityResult vms = MVMDAO.searchVM("batch_id=?", null,
						null, new Object[] { batchId });
				if (vms.getResult() != null) {
					for (Entity aVM : vms.getResult()) {
						if (!TechrefreshStatus.Status.Techrefreshed.toString()
								.equals(aVM.get("status"))) {
							isCompleted = false;
							break;
						}
					}
					if (isCompleted) {
						// update batch status
						MVMDAO.updateBatchStatus(batchId,
								BatchStatus.Completed.toString(),
								null, null);
						MessagingManager.getInstance().send(MessagingManager.CATEGORY.techrefresh,
								MessagingManager.TYPE.GENERICPOOLTECHREFRESHBATCH, batchId,
								"generic pool batch is "+BatchStatus.Completed.toString(),
								OWNER);
						total += 1;
					}
				}
			}
		}
		return total;
	}

	private int scheduleNextBatch(Date checkDate) throws Exception {
		Date cutOverDate=null;
		if (CUTOVERINDAYS > 0) {
			Calendar c = Calendar.getInstance();
			c.setTime(checkDate);
			c.add(Calendar.DAY_OF_MONTH, CUTOVERINDAYS);
			cutOverDate = c.getTime();
		}

		int total = 0, i = 2;
		Object[] params = null;
		String[] racks = null;
		StringBuffer where = new StringBuffer(
				"status=? and migration_path=? and batch_id is null and tenants is not null");
		/*
		try {
			String sql = "select value as targets from reparo_properties where name = 'job.TechrefreshVMShark.racks'";
			List<PSUBlackList> list = DBAccess.queryNewDB(PSUBlackList.class, sql);
			if(list!=null && list.size()>0){
				for(PSUBlackList ls: list){
					String v = ls.getTargets();
					if(StringUtils.isNotBlank(v)) {
						RACKList = v;
						LOG.INFO(this, "reparo_properties value get for job.TechrefreshVMShark.racks>>>"+v);
						break;
					}
				}
			}
		} catch (Exception ignore) {}*/
		
		if (DRYRUN && TESTPOOL != null && TESTPOOL.trim().length()>0) {
			params = new Object[3];
		} else if (RACKList != null && RACKList.length() > 0 && (!MIGRATEALLTECHREFRESHRACKS)) {
			racks = RACKList.split(",");
			params = new Object[2 + racks.length];

		} else {
			params = new Object[2];
		}

		params[0] = TechrefreshStatus.Status.Pending.toString();
		params[1] = TechrefreshStatus.TechrefreshVMPath.GenericPool.toString();
		if (DRYRUN && TESTPOOL != null && TESTPOOL.trim().length()>0) {
			params[2] = TESTPOOL;
			where.append(" and function=? ");
		} else if (params.length > 2) {
			where.append(" and src_rack_id in (");
			int j = 0;
			for (String aRack : racks) {
				where.append("?");
				if (++j < racks.length) {
					where.append(",");
				}
				params[i++] = aRack;
			}
			where.append(")");
		}

		while (total < SCHEDULEBATCHSIZE) {
			EntityResult result = MVMDAO.searchVM(where.toString(), null,
					"0,1", params);
			if (result.getResult() == null) {
				return total;
			} else {
				Entity e = result.getFirst();
				String tenants = e.get("tenants");
				String batchNum = MVMDAO.createTechrefreshBatch(tenants,
						TechrefreshVMPath.GenericPool.toString(),
						BatchStatus.Scheduled.toString(),
						BatchStatus.ConfirmCutOver.toString(), cutOverDate);
				MVMDAO.assignVMBatchNum(batchNum, tenants,
						Status.Scheduled.toString(),
						TechrefreshVMPath.GenericPool.toString());
				MessagingManager.getInstance().send(MessagingManager.CATEGORY.techrefresh,
						MessagingManager.TYPE.GENERICPOOLTECHREFRESHBATCH, batchNum,
						"generic pool batch is "+BatchStatus.Scheduled.toString(),
						OWNER);
				total += 1;
			}
		}
		return total;
	}

	private int triggerFlexupJob() throws Exception {
		int total = 0;
		Object[] params = new Object[3];
		params[0] = TechrefreshStatus.Status.Scheduled.toString();
		params[1] = TechrefreshStatus.SubStatus.TobeReplaced.toString();
		params[2] = TechrefreshStatus.TechrefreshVMPath.GenericPool.toString();

		EntityResult result = MVMDAO.searchVM(
				"status=? and sub_status=? and migration_path=?", null, "0,"
						+ FLEXUPBATCHSIZE, params);
		if (result.getResult() == null) {
			return total;
		}
		List<Entity> vms = result.getResult();
		return doFlexup(vms);
	}

	private int doFlexup(List<Entity> vms) throws Exception {
		int total = 0;
		String functionId = null;
		String dc = null;
		String fqdn = null;
		String[] DATACENTERS = { "LVS", "SLC", "PHX" };
		String datacenter = StringUtils.join(DATACENTERS, ",");
		// group pool together
		Map<String, Map> flexupPools = new HashMap<String, Map>();
		Map<String, String> flexUpJobs = new HashMap<String, String>();

		for (Entity vm : vms) {
			functionId = vm.get("function_id");
			dc = vm.get("dc").toUpperCase();
			fqdn = vm.get("fqdn");

			Map<String, Object> details = flexupPools.get(functionId);
			if (details == null) {
				details = getFunctionPoolDetailForFlexup(functionId);
				if (details == null) {
					// not find, will happen or not
					continue;
				}
				// only set one sample fqdn
				details.put("sampleFqdn", fqdn);
				flexupPools.put(functionId, details);
			}
			// add up the dc count
			if (details.get(dc) == null) {
				details.put(dc, 1);
			} else {
				int newVal = (Integer) details.get(dc) + 1;
				details.put(dc, newVal);
			}
		}

		if (flexupPools.size() > 0) {
			String serviceLabel = null;
			String serviceId = null;
			String envLabel = null;
			String envName = null;
			String cos = null;
			String sampleFqdn = null;
			String[] dcCount = new String[3];
			String flexupcount = null;
			Map flexupPool = null;
			String jobId = null;
			Iterator itr = flexupPools.keySet().iterator();
			while (itr.hasNext()) {
				serviceId = (String) itr.next();
				flexupPool = flexupPools.get(serviceId);

				serviceLabel = (String) flexupPool.get("serviceLabel");
				envLabel = (String) flexupPool.get("envLabel");
				envName = (String) flexupPool.get("envName");
				cos = (String) flexupPool.get("cos");
				for (int i = 0; i < DATACENTERS.length; i++) {
					Integer count = (Integer) (flexupPool.get(DATACENTERS[i]));
					dcCount[i] = count == null ? "0" : count.toString();
				}
				flexupcount = StringUtils.join(dcCount, ",");
				sampleFqdn = (String) flexupPool.get("sampleFqdn");

				EntityResponse r = new EntityResponse(
						JobsCronManager.JOB_TECHREFRESHVMGENERICPOOLSHARK,
						null, null, null, null);
				r.setUser(OWNER);
				/*
				JOBMGR.flexup(r, serviceId, serviceLabel, envLabel,
						serviceLabel, envName, datacenter, flexupcount, cos,
						sampleFqdn, true, EMAILNOTIFY);*/
				jobId = r.getId();
				if (jobId != null) {
					// save the job id in db
					flexUpJobs.put(serviceId, jobId);
					total += 1;
				}
			}
			saveFlexupJob(flexUpJobs, vms);
		}
		return total;

	}

	private void saveFlexupJob(Map<String, String> jobs, List<Entity> vms)
			throws Exception {
		for (Entity vm : vms) {
			String functionId = vm.get("function_id");
			String id = vm.get("id");
			String jobId = jobs.get(functionId);
			if (jobId !=null){
			MVMDAO.updateVMTechrefreshJob(id, jobId,
					SubStatus.Replacing.toString());
			}
		}
	}

	private Map<String, Object> getFunctionPoolDetailForFlexup(String resourceId)
			throws Exception {
		Map<String, Object> details = new HashMap<String, Object>();
		final StateServerApp stateApp = StateServer.getInstance()
				.getStateServerApp();
		EntityResult result = stateApp.applicationService(resourceId);
		if (result == null || result.getTotalNum() <= 0) {
			LOG.INFO(this, String.format(
					"Service instance '%s' doesn't exist in CMS", resourceId));
			return null;
		}

		Entity app = result.getFirst();
		details.put("serviceId", resourceId);
		details.put("serviceLabel", app.get(StateConstants.LABEL));
		details.put("envLabel", app.get(StateConstants.ENVIRONMENT));
		details.put("envName", app.get(StateConstants.ENVIRONMENT_ID));
		details.put("cos", app.get(StateConstants.CLASS_OF_SERVICE));

		// get all the instances of this app
		result = stateApp.serviceInstancesIgnoreFlexCheck(resourceId);
		if (result == null || result.getResult() == null) {
			LOG.INFO(this, String.format(
					"Service instance '%s' doesn't exist in CMS", resourceId));
		} else {
			Map<String, Integer> dataCenterHashMap = StateServerUtil
					.getDataCenterInfo(result);
			if (dataCenterHashMap != null) {
				details.putAll(dataCenterHashMap);
			}
		}

		return details;
	}

	/*
	 * if vm is marked as to be flex down, call flex down api?
	 */
	private int triggerFlexdownJob() throws Exception {
		int total = 0;
		Object[] params = new Object[3];
		params[0] = TechrefreshStatus.Status.Scheduled.toString();
		params[1] = TechrefreshStatus.SubStatus.TobeFlexdown.toString();
		params[2] = TechrefreshStatus.TechrefreshVMPath.GenericPool.toString();


		EntityResult result = MVMDAO.searchVM(
				"status=? and sub_status=? and migration_path=?", null, null, params);
		if (result.getResult() == null) {
			return total;
		}

		//due to restraint of PAAS,can not flex down multiple vms on the same pool at the same time
		Map<String,Boolean> flexdownInPool = new HashMap<String,Boolean>();

		for (Entity e : result.getResult()) {
			if (total>=FLEXDOWNBATCHSIZE){
				break;
			}
			String function=e.get("function");
			if (function==null || flexdownInPool.get(function) !=null){
				//one job already trigger, do not trigger another flexdown job in the same pool
				continue;
			}
			if (!DRYRUN) {
				if (flexdown(e)) {
					total += 1;
					flexdownInPool.put(function, true);
				}
			} else {
				if (TESTPOOL != null && TESTPOOL.equals(function)) {
					if (flexdown(e)) {
						total += 1;
						flexdownInPool.put(function, true);
					}
				}
			}
		}
		return total;
	}

	private int triggerDecomPoolJob() throws Exception {
		int total = 0;
		Object[] params = new Object[3];
		params[0] = TechrefreshStatus.Status.Scheduled.toString();
		params[1] = TechrefreshStatus.SubStatus.TobePoolDecommission.toString();
		params[2] = TechrefreshStatus.TechrefreshVMPath.GenericPool.toString();
		//do not decom same pool twice
		Map<String,String> decomPoolJobMap=new HashMap<String,String>();

		EntityResult result = MVMDAO.searchVM(
				"status=? and sub_status=? and migration_path=?", null, null, params);
		if (result.getResult() == null) {
			return total;
		}
		for (Entity e : result.getResult()) {
			String function=e.get("function");
			String jobId=decomPoolJobMap.get(function);
			if (jobId==null) {
				if (!DRYRUN && total<DECOMPOOLBATCHSIZE){
					decomPoolJobMap.put(function,decomPool(e,null));
				} else if (TESTPOOL != null && TESTPOOL.equals(function)) {
					decomPoolJobMap.put(function,decomPool(e,null));
				}
				total += 1;
			}
			else if (jobId!=null){
				decomPool(e,jobId);
			}
		}
		return total;
	}

	private String decomPool(Entity e, String jobId) throws Exception{
		String id = e.get("id");
		String functionId = e.get("function_id");
		if (jobId==null){

			final StateServerApp stateApp = StateServer.getInstance().getStateServerApp();
			EntityResult result = stateApp.applicationService(functionId);
			if (result == null || result.getTotalNum() > 1) {
				return null;
			}
			Entity entity = result.getSingle();
			EntityResponse r = new EntityResponse(
					JobsCronManager.JOB_TECHREFRESHVMGENERICPOOLSHARK, null, null,
					null, null);
			r.setUser(OWNER);
			JOBMGR.decommissionApp(r, 
					functionId,entity.get(StateConstants.LABEL),
					entity.get(StateConstants.NUGGET),entity.get(StateConstants.TOPOLOGY),
					entity.get(StateConstants.CLASS_OF_SERVICE),
					entity.get(StateConstants.ENVIRONMENT_ID),
					entity.get(StateConstants.ENVIRONMENT),
					entity.get(StateConstants.ENVIRONMENT),
					entity.get(StateConstants.SIZE), 
					functionId, 
					entity.get(StateConstants.CREATED), 
					EMAILNOTIFY, REASON);

			jobId= r.getId();
		}

		//if job id already exists, do not trigger job anymore
		if (jobId !=null){
			MVMDAO.updateVMTechrefreshJob(id, jobId,
					SubStatus.PoolDecommissioning.toString());

		}
		return jobId;
	}

	private boolean flexdown(Entity e) throws Exception {
		String id = e.get("id");
		String fqdn = e.get("fqdn");
		boolean flexup=false;
		String cos="Production";
		String assetid=e.get("src_asset_id");
		String rackid=e.get("src_rack_id");
		boolean emailnotification=true;

		EntityResponse r = new EntityResponse(
				JobsCronManager.JOB_TECHREFRESHVMGENERICPOOLSHARK, null, null,
				null, null);
		r.setUser(OWNER);
		if (StateServer.getInstance().isHealthy(r)
				&& JobsManager.getInstance().isHealthy(r)) {
			//JOBMGR.nukeVMJob(r, fqdn, (assetid==null?"":assetid), fqdn, "VM", cos, flexup, emailnotification);
			String jobId = r.getId();
			if (jobId != null) {
				MVMDAO.updateVMTechrefreshJob(id, jobId,
						SubStatus.Flexingdown.toString());
				return true;
			}else{
				return false;
			}
		}else{
			return false;
		}
	}

	private int refreshIdentifiedVM(Date checkDate) throws Exception {
		// find vm which date_modified is before the check date
		// they are not the candidate for techrefresh anymore
		Integer id = null;
		String fqdn = null;
		String srcAssetId = null;
		String destAssetId = null;
		Entity migratedVM = null;
		int total = 0;
		EntityResult vms = MVMDAO.getNotUpdatedTechrefreshVMAfter(checkDate,
				TechrefreshVMPath.GenericPool.toString());
		if (vms.getTotalNum() > 0) {
			for (Entity vm : vms.getResult()) {
				id = new Integer(vm.get("id"));
				fqdn = vm.get("fqdn");
				srcAssetId = vm.get("src_asset_id");
				migratedVM = null; //MSTASHMGR.getVDANodeServerByFqdn(fqdn);
				if (migratedVM == null) {
					// it is deleted
					//double check in cms again to make sure
					if (StateServer.getInstance().getNodeServerByFqdn(fqdn)==null){
						MVMDAO.updateVMTechrefreshStatus(id,
								TechrefreshStatus.Status.Techrefreshed,
								TechrefreshStatus.SubStatus.Flexeddown, null, null, null);
						total += 1;
					}
				} else {
					destAssetId = migratedVM.get("asset_id");
					if (srcAssetId.equals(destAssetId)) {
						// do nothing
					} else {
						// it is deleted, just reused the fqdn name
						MVMDAO.updateVMTechrefreshStatus(id,
								TechrefreshStatus.Status.Techrefreshed,
								TechrefreshStatus.SubStatus.Flexeddown, null,
								null, null);
						total += 1;
					}
				}

			}
		}
		return total;
	}

	private void sendEmailNotify(StringBuffer emailContent, String emailNotify,
			boolean succeed) {
		StringBuffer subject = new StringBuffer(this.getClass()
				.getCanonicalName()).append(" ").append(
						(succeed) ? "succeed" : "failed");
		EmailClient.getInstance().sentInternalText(subject.toString(),
				emailContent.toString(), emailNotify);

	}

	private int identifyGenericPoolMigrateTechRefreshVM(Date modifiedDate)
			throws Exception {
		int totalFound = 0;

		if (DRYRUN && TESTPOOL != null && TESTPOOL.trim().length()>0) {
			// load test pool
			EntityResult vresult = new EntityResult(); // MSTASHMGR.getVDAGenericPoolVMByFunctionName(TESTPOOL); 			
			if (vresult.getResult() != null) {
				for (Entity ve : vresult.getResult()) {
					totalFound += persistGenericPoolVM(VM,modifiedDate, null,
							null, null, null, ve);
				}
			}
		}
		// get all marked as techrefresh C3 hypervisors
		EntityResult sresult = IndexManager.getInstance()
				.find(IndexManager.getInstance().getMaster(), "server*",
						999999, true);
		if (sresult.getResult() == null) {
			return totalFound;
		}
		
		/*
		try {
			String sql = "select value as targets from reparo_properties where name = 'job.TechrefreshVMShark.racks'";
			List<PSUBlackList> list = DBAccess.queryNewDB(PSUBlackList.class, sql);
			if(list!=null && list.size()>0){
				for(PSUBlackList ls: list){
					String v = ls.getTargets();
					if(StringUtils.isNotBlank(v)) {
						RACKList = v;
						LOG.INFO(this, "reparo_properties value get for job.TechrefreshVMShark.racks>>>"+v);
						break;
					}
				}
			}
		} catch (Exception ignore) {}*/
		
		for (Entity e : sresult.getResult()) {
			String assetid = e.get(StateConstants.ASSETID);
			String rackid = e.get(StateConstants.RACKID);
			String hvFqdn = e.getName();
			String hvIP = e.get(StateConstants.IP);
			String computeType = e.get(StateConstants.COMPUTETYPE);
			boolean techrefresh=("seedetail".equalsIgnoreCase(e.get(StateConstants.HEALTHSTATUS))||"techrefresh".equalsIgnoreCase(e.get(StateConstants.CAPACITY_SUBSTATE))) 
					&& (MIGRATEALLTECHREFRESHRACKS || RACKList==null || RACKList.indexOf(rackid)>-1);
			int vmcount = Integer.parseInt(e.get(StateConstants.VMCOUNT));
			//include bm as well
			/*boolean isC3KVM = StateConstants.COMPUTETYPE_OPENSTRATUS
					.equals(computeType);
			boolean isStratusESX = StateConstants.COMPUTETYPE_ESX
					.equals(computeType);*/
			if (techrefresh) {
				// get all instance from virtual_data_analysis_alias index from
				// stackstash
				//generic pool vm
				EntityResult vresult = new EntityResult(); //MSTASHMGR.getVDAGenericPoolVMByAssetId(assetid);
				if (vresult.getResult() != null) {
					for (Entity ve : vresult.getResult()) {
						totalFound += persistGenericPoolVM(VM,modifiedDate,
								assetid, rackid, hvFqdn, hvIP, ve);
					}
				} else {
					LOG.INFO(this, "no genric pool vm found for hypervisor:"
							+ hvFqdn);
				}

				//generic pool bm
				vresult = new EntityResult(); //MSTASHMGR.getVDAGenericPoolBMByAssetId(assetid);
				if (vresult.getResult() != null) {
					for (Entity ve : vresult.getResult()) {
						totalFound += persistGenericPoolVM(BM,modifiedDate,
								assetid, rackid, hvFqdn, hvIP, ve);
					}
				} else {
					LOG.INFO(this, "no genric pool bm found for:"
							+ hvFqdn);
				}

			}
		}
		LOG.INFO(this, "identified generic pool vm and bm: " + totalFound);
		return totalFound;
	}

	private int persistGenericPoolVM(String nodeType,Date modifiedDate, String assetid,
			String rackid, String hvFqdn, String hvIP, Entity ve)
					throws Exception {
		int count = 0;

		String fqdn = ve.get("ns_fqdn");
		String projectVPC = ve.get("project_vpc");
		String ip = ve.get("ns_ip");
		String uuid = ve.get("ns_uuid");
		String az = ve.get("ns_az");
		String tenants = ve.get("function_contact_id");
		String projectMembers = ve.get("function_team_dl");
		String function = formatFunction(ve.get("function_name"));
		String functionNug = ve.get("function_nugget");
		String rrLabel = ve.get("rr_label");
		String envName = ve.get("env_name");
		String functionId = function + ":" + envName;
		String managedBy = ve.get("env_managedby");
		String dc = ve.get("dc");
		String arch=ve.get("function_architecture");
		// dc conversion
		if ("CHD".equalsIgnoreCase(dc)) {
			dc = "PHX";
		}

		if (assetid == null) {
			assetid = ve.get("asset_id");
		}
		if (rackid == null) {
			rackid = ve.get("rack_id");
		}
		if (hvFqdn == null) {
			hvFqdn = ve.get("hv_fqdn");
		}
		if (hvIP == null) {
			hvIP = ve.get("hv_ip");
		}

		String computeRequesterEmail =EmailNotifyUtil.getCommaSeparateEmails(ve.get("ns_computerequester_email"));
		String accountDL=EmailNotifyUtil.getCommaSeparateEmails(ve.get("account_dl"));
		String accountDedicatedTeamDL=EmailNotifyUtil.getCommaSeparateEmails(ve.get("account_dedicatedteam_dl"));

		// only global-prod and open stratus 
		if (!("Global-Prod").equalsIgnoreCase(rrLabel)
				&& !("OpenStratus").equalsIgnoreCase(rrLabel)) {
			return 0;
		}
		//only MPT-PROD c3
		if (!"MPT-PROD".equalsIgnoreCase(projectVPC) && az!=null && az.trim().length()>0){
			return 0;
		}

		//only pass managed
		/*if (!StateConstants.MANAGEDBY_PaaS.equalsIgnoreCase(managedBy)){
			return 0;
		}*/

		//include all even non paas managed

		tenants = EmailNotifyUtil.getCommaSeparateEmails(tenants);
		projectMembers = EmailNotifyUtil.getCommaSeparateEmails(projectMembers);

		if (tenants==null){
			tenants=computeRequesterEmail;
		}

		if (tenants==null){
			tenants=accountDL;
		}

		if (tenants==null){
			tenants=accountDedicatedTeamDL;
		}

		//always cc accountDL
		if (accountDL !=null && ! accountDL.equals(tenants)){
			if (projectMembers !=null){
				projectMembers+=","+accountDL;
			}else{
				projectMembers=accountDL;
			}
		}

		count += MVMDAO.addTechrefreshVMToDB(modifiedDate, assetid, rackid,
				hvFqdn, hvIP, nodeType, fqdn, ip, projectVPC, uuid, az,
				tenants, projectMembers, dc, function, arch,
				functionNug, managedBy, functionId, TechrefreshVMPath.GenericPool.toString());
		return count;
	}

	private String formatFunction(String function) {
		if (function==null){
			return null;
		}
		String[] fArr=function.split(",");
		return fArr[0];
	}
	
	private void openTechRefreshTicket(String vmip, String vmfqdn, String hvfqdn, String asset, 
			String rack, String pool, String tenants, String jobType, String user) {

		String title = jobType + " job failed thrice for Generic VM fqdn: " + vmfqdn;
		StringBuilder desc = new StringBuilder();
		desc.append("As part of TechRefresh, " + jobType + " job failed 3 times for " + vmfqdn).append("\n");
		desc.append("Generic VM IP: " + vmip).append("\n");
		desc.append("VM Fqdn: " + vmfqdn).append("\n");
		desc.append("Hypervisor Fqdn: " + hvfqdn).append("\n");
		desc.append("Asset: " + asset).append("\n");
		desc.append("Rack: " + rack).append("\n");
		desc.append("Pool: " + pool).append("\n");
		desc.append("Pool owner: " + tenants).append("\n");
		String description = desc.toString();
		String ticketId = "";
		try {
			JiraClient jclient = JiraClient.getJiraClient();
			ticketId = jclient.createTechRefreshTicket(JiraClient.TYPES.MOPS, title, description, user);
		} catch (Exception e) {
			LOG.ERROR(TechrefreshVMGenericPoolSharkJob.class, e, "Exception occured while creating ticket for " +
					"techrefresh failure.");
		}
		if (!StringUtils.isBlank(ticketId)) {
			MessagingManager.getInstance().send(MessagingManager.CATEGORY.techrefresh, MessagingManager.TYPE.VM, 
					vmfqdn, "Created " + ticketId + " for " + jobType + " job failure", user);
		}
	}

	private void openTechRefreshPoolTicket(String pool, String tenants, HashMap<String, String> poolmap, 
			String jobType, String user) {

		String title = jobType + " job failed thrice for Generic Pool: " + pool;
		StringBuilder desc = new StringBuilder();
		desc.append("As part of TechRefresh, " + jobType + " job failed 3 times for Generic pool: " + pool).append("\n");
		desc.append("Pool owner: " + tenants).append("\n");
		String description = desc.toString();
		String ticketId = "";
		try {
			JiraClient jclient = JiraClient.getJiraClient();
			ticketId = jclient.createTechRefreshTicket(JiraClient.TYPES.MOPS, title, description, user);
		} catch (Exception e) {
			LOG.ERROR(TechrefreshVMGenericPoolSharkJob.class, e, "Exception occured while creating ticket for " +
					"techrefresh failure.");
		}
		if (!StringUtils.isBlank(ticketId)) {
			MessagingManager.getInstance().send(MessagingManager.CATEGORY.techrefresh, MessagingManager.TYPE.APP, 
					pool, "Created " + ticketId + " for " + jobType + " job failure", user);
			poolmap.put(pool, "filed");
		}
	}
}
