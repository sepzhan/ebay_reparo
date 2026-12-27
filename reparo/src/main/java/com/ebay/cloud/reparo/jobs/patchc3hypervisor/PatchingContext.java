package com.ebay.cloud.reparo.jobs.patchc3hypervisor;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import org.apache.commons.dbutils.ResultSetHandler;
import org.apache.commons.lang.StringUtils;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.DBAccess;
import com.ebay.cloud.reparo.jobs.EmailNotify;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.cronjobs.PatchingSharkJob;
import com.ebay.cloud.reparo.jobs.tasks.CancelPendingTask;
import com.ebay.cloud.reparo.jobs.tasks.CancelTask;
import com.ebay.cloud.reparo.jobs.tasks.CleanupTask;
import com.ebay.cloud.reparo.jobs.tasks.DoneTask;
import com.ebay.cloud.reparo.jobs.tasks.ErrorTask;
import com.ebay.cloud.reparo.jobs.tasks.InitialTask;
import com.ebay.cloud.reparo.jobs.tasks.ManageCephServiceTask;
import com.ebay.cloud.reparo.jobs.tasks.PatchHostTask;
import com.ebay.cloud.reparo.jobs.tasks.PauseTask;
import com.ebay.cloud.reparo.jobs.tasks.PrePatchingActionsTask;
import com.ebay.cloud.reparo.jobs.tasks.PrePatchingChecksTask;
import com.ebay.cloud.reparo.jobs.tasks.RebootHostTask;
import com.ebay.cloud.reparo.jobs.tasks.RollbackActionsTask;
import com.ebay.cloud.reparo.jobs.tasks.ValidateCephJobTask;
import com.ebay.cloud.reparo.jobs.tasks.ValidateHostRebootTask;
import com.ebay.cloud.reparo.jobs.tasks.ValidateProctorPatchTask;
import com.ebay.cloud.reparo.messaging.MessagingManager;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobStage;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.util.LOG;

import net.sf.json.JSONObject;

/**
 * Patch Context and State Machine
 */
public class PatchingContext extends JobContext {
	public PatchingContext(final ExecutionContext ctx, final SchedulerManager scheduler) throws Exception {
		super(ctx, scheduler, "Patching");
	}

	public void setCurrentStage(Stage patchStage) {
		LOG.DEBUG(this,
				String.format("Job {%s} status is: {%s} nextStage is {%s}", getJobId(), getJobStatus(), patchStage));
		m_context.getJobStateData().setJobStage(patchStage.code());
	}

	public Stage getCurrentStage() {
		Stage patchStage = Stage.lookup(m_context.getJobStateData().getJobStage());
		if (patchStage == null)
			patchStage = Stage.INITIAL;
		LOG.DEBUG(this,
				String.format("Job {%s} execution status {%s} stage {%s}", getJobId(), getJobStatus(), patchStage));
		return patchStage;
	}

	public boolean isDone() {
		if (JobStatusEnum.CANCEL_IN_PROGRESS.equals(getJobStatus())
				&& (m_context.getJobStateData().getJobStage() != Stage.DONE.code())
				&& (m_context.getJobStateData().getJobStage() != Stage.ERROR.code())
				&& (m_context.getJobStateData().getJobStage() != Stage.CANCELLED.code())) {
			setCurrentStage(Stage.CANCEL_PENDING);
			return true;
		} else if (JobStatusEnum.ERROR.equals(getJobStatus())) {
			setCurrentStage(Stage.ERROR);
			return true;
		} else if (JobStatusEnum.CANCELLED.equals(getJobStatus())) {
			setCurrentStage(Stage.CANCELLED);
			return true;
		}
		return false;
	}

	/*
	 ** Patching State Machine
	 */
	public interface PatchingAPI extends JobStage {
		void process(PatchingContext pctx) throws Exception;
	}

	public enum Stage implements PatchingAPI {
		INITIAL(10) {
			public void process(PatchingContext pctx) throws Exception {
				InitialTask task = new InitialTask();
				if (task.execute(pctx)) {
					String owner = null;
					try {
						owner = PatchingContext.getOwner(pctx.getJobId().toString());
					}catch(Exception ignore) {}
					pctx.changeJobData(JobStatusEnum.EXECUTING, "Patching profile owner: " + owner);
					if (!pctx.isDone()) {
						pctx.setCurrentStage(Stage.PRE_PATCHING_CHECKS);
					}
				} else {
					pctx.setCurrentStage(Stage.ERROR);
				}
			}

			public Entity describe() {
				return InitialTask.describe();
			}
		},
		PRE_PATCHING_CHECKS(20) {
			public void process(PatchingContext pctx) throws Exception {
				String type = null;
				if (pctx.isRebootRequired()) {
					type = "all";
				} else {
					type = "host";
				}
				PrePatchingChecksTask ctask = new PrePatchingChecksTask(type);
				if (ctask.execute(pctx)) {
					if (!pctx.isDone()) {
						if (pctx.isRebootRequired()) {
							pctx.setCurrentStage(Stage.PRE_PATCHING_ACTIONS);
						} else {
							pctx.setCurrentStage(Stage.PATCH_HOST);
						}
					}
				} else {
					pctx.setCurrentStage(Stage.RESCHEDULE);
				}
			}

			public Entity describe() {
				return PrePatchingChecksTask.describe();
			}
		},
		PRE_PATCHING_ACTIONS(30) {
			public void process(PatchingContext pctx) throws Exception {
				PrePatchingActionsTask task = new PrePatchingActionsTask();
				if (task.execute(pctx)) {
					if (!pctx.isDone()) {
						String host = pctx.getJsonInput().getString(JobConstants.TARGETS);
						String arch = StateServer.getInstance().getHostArchitecture(host);
						if (StringUtils.equalsIgnoreCase(arch, "ceph")) {
							JSONObject jsonResult = pctx.getJsonResult();
							jsonResult.put(JobConstants.IS_CEPH, true);
							pctx.setResult(jsonResult);
							pctx.setCurrentStage(Stage.CEPH_SHUTDOWN);
						} else {
							pctx.setCurrentStage(Stage.PATCH_HOST);
						}
					}
				} else {
					pctx.setCurrentStage(Stage.RESCHEDULE);
				}
			}

			public Entity describe() {
				return PrePatchingActionsTask.describe();
			}
		},
		CEPH_SHUTDOWN(32) {
			public void process(PatchingContext pctx) throws Exception {
				ManageCephServiceTask task = new ManageCephServiceTask("paf", "pre");
				if (task.execute(pctx)) {
					if (!pctx.isDone()) {
						pctx.setCurrentStage(Stage.VALIDATE_CEPH_SHUTDOWN);
					}
				} else {
					pctx.setCurrentStage(Stage.ROLLBACK_ACTIONS);
				}
			}

			public Entity describe() {
				return ManageCephServiceTask.describe();
			}			
		},
		VALIDATE_CEPH_SHUTDOWN(36) {
			public void process(PatchingContext pctx) throws Exception {
				ValidateCephJobTask task = new ValidateCephJobTask();				
				if (task.execute(pctx)) {
					if (!pctx.isDone()) {
						pctx.setCurrentStage(Stage.PATCH_HOST);
					}
				} else {
					String host = pctx.getJsonInput().getString(JobConstants.TARGETS);
					notifyCRE(host, "Patching job paused", "Paused the job as Ceph shutdown request failed for " + host + " at stage: " + 
							JobConstants.STAGE_VALIDATE_CEPH_JOB, "Job Pause Notification");
					pctx.setCurrentStage(Stage.VALIDATE_CEPH_SHUTDOWN);
					PauseTask ptask = new PauseTask(JobConstants.STAGE_VALIDATE_CEPH_JOB);
					ptask.execute(pctx);
				}
			}

			public Entity describe() {
				return ValidateCephJobTask.describe();
			}
		},
		PATCH_HOST(40) {
			public void process(PatchingContext pctx) throws Exception {
				PatchHostTask task = new PatchHostTask();
				if (task.execute(pctx)) {
					if (!pctx.isDone()) {
						pctx.delayJob(PaasContext.getIntProperty("proctor.host.patch.delay", 90));
						pctx.setCurrentStage(VALIDATE_PATCH_HOST);
					}
				} else {
					String host = pctx.getJsonInput().getString(JobConstants.TARGETS);
					JSONObject jsonResult = pctx.getJsonResult();
					String reason = jsonResult.containsKey(JobConstants.SALT_FAIL_REASON) ? jsonResult.getString(JobConstants.SALT_FAIL_REASON) : "";
					notifyCRE(host, "Host patching failed", "Patching failed for " + host + " at stage: " + JobConstants.STAGE_HOST_PATCH + ". " + reason, "Patching Failure Notification");
					//regardless if reboot is required - rollback and fail
					jsonResult.put(JobConstants.PATCH_FAILURE, true);
					pctx.setResult(jsonResult);
					pctx.setCurrentStage(Stage.ROLLBACK_ACTIONS);
				}
			}

			public Entity describe() {
				return PatchHostTask.describe();

			}
		},
		VALIDATE_PATCH_HOST(50) {
			public void process(PatchingContext pctx) throws Exception {
				ValidateProctorPatchTask task = new ValidateProctorPatchTask("GenericHost");
				JobConstants.TASKSTATUS status = task.execute(pctx);
				switch (status) {
				case COMPLETED:
					if (!pctx.isDone()) {
						if (pctx.isRebootRequired()) {
							pctx.setCurrentStage(Stage.REBOOT_HOST);
						} else {
							pctx.setCurrentStage(Stage.DONE);
						}
					}
					break;
				case ERROR:
				case TIMEOUT:
					if (!pctx.isDone()) {
						String host = pctx.getJsonInput().getString(JobConstants.TARGETS);
						JSONObject jsonResult = pctx.getJsonResult();
						String reason = jsonResult.containsKey(JobConstants.SALT_FAIL_REASON) ? jsonResult.getString(JobConstants.SALT_FAIL_REASON) : "";
						notifyCRE(host, "Host patching failed", "Patching failed for " + host + " at stage: " + JobConstants.STAGE_HOST_PATCH_STATUS + ". " + reason, "Patching Failure Notification");
						//Mark it as failure and perform rollback actions – skip reboot.
						/* if (pctx.isRebootRequired()) {
							pctx.setCurrentStage(Stage.REBOOT_HOST);
						} else {
							pctx.setCurrentStage(Stage.ERROR);
						}
						*/
						LOG.INFO(this,"Rolling back as VALIDATE_PATCH_HOST stage failed or timed out");
						jsonResult.put(JobConstants.PATCH_FAILURE, true);
						pctx.setResult(jsonResult);
						pctx.setCurrentStage(Stage.ROLLBACK_ACTIONS);
					}
					break;
				case CANCELLED:
					if (!pctx.isDone()) {
						pctx.setCurrentStage(Stage.CANCELLED);
					}
					break;
				default: {
					if (!pctx.isDone()) {
						pctx.delayJob(PaasContext.getIntProperty("proctor.hv.patch.delay", 20));
						pctx.setCurrentStage(Stage.VALIDATE_PATCH_HOST);
					}
					break;
				}
				}
			}

			public Entity describe() {
				return ValidateProctorPatchTask.describe();
			}
		},
		REBOOT_HOST(60) {
			public void process(PatchingContext pctx) throws Exception {
				RebootHostTask task = new RebootHostTask();
				if (task.execute(pctx)) {
					if (!pctx.isDone()) {
						pctx.setCurrentStage(VALIDATE_REBOOT_HOST);
					}
				} else {
					String host = pctx.getJsonInput().getString(JobConstants.TARGETS);
					notifyCRE(host, "Patching job paused", "Paused the job as reboot failed post patching for " + host + " at stage: " + JobConstants.STAGE_HOST_REBOOT, "Job Pause Notification");
					JSONObject jsonResult = pctx.getJsonResult();
					if (jsonResult.containsKey(JobConstants.IS_CEPH) && jsonResult.getBoolean(JobConstants.IS_CEPH)) {
						pctx.setCurrentStage(Stage.CEPH_UP);
						PauseTask ptask = new PauseTask(JobConstants.STAGE_MANAGE_CEPH);
						ptask.execute(pctx);
					} else {
						pctx.setCurrentStage(Stage.ROLLBACK_ACTIONS);
						PauseTask ptask = new PauseTask(JobConstants.STAGE_ROLLBACK_ACTIONS);
						ptask.execute(pctx);
					}
				}
			}

			public Entity describe() {
				return RebootHostTask.describe();

			}
		},
		VALIDATE_REBOOT_HOST(70) {
			public void process(PatchingContext pctx) throws Exception {
				ValidateHostRebootTask task = new ValidateHostRebootTask();
				JSONObject jsonResult = pctx.getJsonResult();
				if (task.execute(pctx)) {
					if (!pctx.isDone()) {
						if (jsonResult.containsKey(JobConstants.IS_CEPH) && jsonResult.getBoolean(JobConstants.IS_CEPH)) {
							pctx.setCurrentStage(Stage.CEPH_UP);
						} else {
							pctx.setCurrentStage(Stage.ROLLBACK_ACTIONS);
						}
					}
				} else {
					String host = pctx.getJsonInput().getString(JobConstants.TARGETS);
					notifyCRE(host, "Patching job paused", "Paused the job as reboot failed post patching for " + host + " at stage: " + JobConstants.STAGE_HOST_REBOOT_STATUS, "Job Pause Notification");
					if (jsonResult.containsKey(JobConstants.IS_CEPH) && jsonResult.getBoolean(JobConstants.IS_CEPH)) {
						pctx.setCurrentStage(Stage.CEPH_UP);
						PauseTask ptask = new PauseTask(JobConstants.STAGE_MANAGE_CEPH);
						ptask.execute(pctx);
					} else {
						pctx.setCurrentStage(Stage.ROLLBACK_ACTIONS);
						PauseTask ptask = new PauseTask(JobConstants.STAGE_ROLLBACK_ACTIONS);
						ptask.execute(pctx);
					}
				}
			}

			public Entity describe() {
				return ValidateHostRebootTask.describe();
			}
		},
		CEPH_UP(75) {
			public void process(PatchingContext pctx) throws Exception {
				ManageCephServiceTask task = new ManageCephServiceTask("paf", "post");
				if (task.execute(pctx)) {
					if (!pctx.isDone()) {
						pctx.setCurrentStage(Stage.VALIDATE_CEPH_UP);
					}
				} else {
					pctx.setCurrentStage(Stage.ROLLBACK_ACTIONS);
				}
			}

			public Entity describe() {
				return ManageCephServiceTask.describe();
			}
		},
		VALIDATE_CEPH_UP(85) {
			public void process(PatchingContext pctx) throws Exception {
				ValidateCephJobTask task = new ValidateCephJobTask();			
				if (task.execute(pctx)) {
					if (!pctx.isDone()) {
						pctx.setCurrentStage(Stage.ROLLBACK_ACTIONS);
					}
				} else {
					String host = pctx.getJsonInput().getString(JobConstants.TARGETS);
					notifyCRE(host, "Patching job paused", "Paused the job as Ceph bring up request failed for " + host + " at stage: " + 
							JobConstants.STAGE_VALIDATE_CEPH_JOB, "Job Pause Notification");
					pctx.setCurrentStage(Stage.VALIDATE_CEPH_UP);
					PauseTask ptask = new PauseTask(JobConstants.STAGE_VALIDATE_CEPH_JOB);
					ptask.execute(pctx);
				}
			}

			public Entity describe() {
				return ValidateCephJobTask.describe();
			}
		},
		ROLLBACK_ACTIONS(90) {
			public void process(PatchingContext pctx) throws Exception {
				RollbackActionsTask task = new RollbackActionsTask();
				if (task.execute(pctx)) {
					if (!pctx.isDone()) {
						if (pctx.isPatchFailure()) {
							pctx.setCurrentStage(Stage.ERROR);
						} else {
							pctx.setCurrentStage(Stage.DONE);
						}
					}
				} else {
					if (pctx.isPatchFailure()) {
						pctx.setCurrentStage(Stage.ERROR);
					} else {
						pctx.setCurrentStage(Stage.DONE);
					}
				}
			}

			public Entity describe() {
				return RollbackActionsTask.describe();
			}
		},
		CANCEL_PENDING(100) {
			public void process(PatchingContext pctx) throws Exception {
				CancelPendingTask task = new CancelPendingTask();
				JobConstants.TASKSTATUS status = task.execute(pctx);
				switch (status) {
				case CANCELLED:
					pctx.setCurrentStage(Stage.CANCELLED);
					break;
				case ERROR:
				case TIMEOUT:
					pctx.setCurrentStage(Stage.ERROR);
					break;
				case COMPLETED:
					// Cancel came too late, job completed
					pctx.setCurrentStage(Stage.DONE);
				default:
					if (!pctx.isDone()) {
						pctx.setCurrentStage(Stage.CANCEL_PENDING);
					}
					break;
				}
			}

			public Entity describe() {
				return null;
			}
		},
		DONE(110) {
			public void process(PatchingContext pctx) throws Exception {
				DoneTask task = new DoneTask();
				task.execute(pctx);
				CleanupTask cleanuptask = new CleanupTask();
				cleanuptask.execute(pctx);
				String target = pctx.getJsonInput().getString(JobConstants.TARGETS);
				if (existsInDB(target)) {
					String status = PatchingDao.getStatus(target);
					String nodeid = PatchingDao.getNodeId(target);
					if (StringUtils.equals(status, "paused")) {
						notifyCRE(target, "Patching job resumed", "Resumed the patching job for " + target, "Job Resume Notification");
					}
					if (StringUtils.equals(status, "inprogress") || StringUtils.equals(status, "paused")) {
						PatchingSharkJob.updateNodeStatus(target, "completed", pctx.getJobId().toString());
						PatchingDao.disableNode(target, "completed");
					}
					PatchingDao.updateHostStatus(nodeid, "done");
				}
				MessagingManager.getInstance().send(MessagingManager.CATEGORY.remediate,
						MessagingManager.TYPE.SERVER, target,
						pctx.describe(true, null),
						pctx.getJobStateData().getOwner());
			}

			public Entity describe() {
				return DoneTask.describe();
			}
		},
		RESCHEDULE(120) {
			public void process(PatchingContext pctx) throws Exception {
				String target = pctx.getJsonInput().getString(JobConstants.TARGETS);
				JSONObject jsonResult = pctx.getJsonResult();
				String reason = jsonResult.containsKey(JobConstants.RESCHEDULE_REASON)
						? jsonResult.getString(JobConstants.RESCHEDULE_REASON) : "";
				if (existsInDB(target)) {
					PatchingDao.updateHostStatus(PatchingDao.getNodeId(target), "done");
					PatchingDao.rescheduleNode(target, "canceled", pctx.getJobId().toString(), reason);
					pctx.changeJobData(JobStatusEnum.EXECUTING, "Rescheduled the host maintenance");
				}
				DoneTask task = new DoneTask();
				task.execute(pctx);
				CleanupTask cleanuptask = new CleanupTask();
				cleanuptask.execute(pctx);
				MessagingManager.getInstance().send(MessagingManager.CATEGORY.remediate,
						MessagingManager.TYPE.SERVER, target,
						pctx.describe(true, null),
						pctx.getJobStateData().getOwner());
			}

			public Entity describe() {
				return DoneTask.describe();
			}
		},
		ERROR(130) {
			public void process(PatchingContext pctx) throws Exception {
				ErrorTask task = new ErrorTask();
				task.execute(pctx);
				CleanupTask cleanuptask = new CleanupTask();
				cleanuptask.execute(pctx);
				String target = pctx.getJsonInput().getString(JobConstants.TARGETS);
				JSONObject jsonResult = pctx.getJsonResult();
				String reason = jsonResult.containsKey(JobConstants.SALT_FAIL_REASON)
						? jsonResult.getString(JobConstants.SALT_FAIL_REASON) : "Patching failed";
				if (reason.startsWith("Reason:")) {
					reason = reason.substring(reason.indexOf("Reason:")+8, reason.length());
				}
				if (existsInDB(target)) {
					String nodeid = PatchingDao.getNodeId(target);
					if (pctx.isPatchFailure()) {
						PatchingDao.rescheduleNode(target, "failed", pctx.getJobId().toString(), reason);
					} else {
						PatchingSharkJob.updateNodeStatus(target, "failed", pctx.getJobId().toString());
						PatchingDao.disableNode(target, "failed");
					}					
					PatchingDao.updateHostStatus(nodeid, "done");
				}
				MessagingManager.getInstance().send(MessagingManager.CATEGORY.remediate,
						MessagingManager.TYPE.SERVER, target,
						pctx.describe(false, null),
						pctx.getJobStateData().getOwner());
			}

			public Entity describe() {
				return null;
			}
		},
		CANCELLED(140) {
			public void process(PatchingContext pctx) throws Exception {
				CancelTask task = new CancelTask();
				task.execute(pctx);
				CleanupTask cleanuptask = new CleanupTask();
				cleanuptask.execute(pctx);
			}

			public Entity describe() {
				return null;
			}
		};

		private final int m_code;

		public int code() {
			return m_code;
		}

		private Stage(final int code) {
			this.m_code = code;
		}

		static Map<Integer, Stage> m_slookup = new HashMap<Integer, Stage>();
		static {
			for (Stage state : EnumSet.allOf(Stage.class)) {
				m_slookup.put(state.code(), state);
			}
		}

		public static Stage lookup(final int code) {
			return m_slookup.get(code);
		}

		public static int lookup(final Stage stage) {
			for (Stage state : EnumSet.allOf(Stage.class)) {
				if (state == stage) {
					return state.code();
				}
			}
			return 0;
		}
	}

	public static boolean existsInDB(String fqdn) throws Exception {
		String findSql = "select * from reparo_maintenance_nodes where fqdn=? and enabled=?";
		try {
			Boolean exists = DBAccess.query(rs -> rs.next(), findSql, fqdn, "1");
			return Boolean.TRUE.equals(exists);
		} catch (Exception e) {
			LOG.ERROR(PatchingContext.class, e, "Failure querying host from DB: " + e.getMessage());
			throw e;
		}
	}

	public static String getJobId(String fqdn) throws Exception {
		String findSql = "select job_id from reparo_maintenance_nodes where fqdn=? and enabled=?";
		try {
			return DBAccess.query(lastString("job_id"), findSql, fqdn, "1");

		} catch (Exception e) {
			LOG.ERROR(PatchingContext.class, e, "Failure querying job id from DB: " + e.getMessage());
			throw e;
		}
	}
	
	
	public static String getOwner(String jobId) throws Exception {
		String findSql = "SELECT p.created_by FROM reparo_maintenance_profiles p, reparo_maintenance_schedule s, reparo_maintenance_runs r, reparo_maintenance_nodes n where p.id=r.profile_id and n.schedule_id=s.id and r.id=s.run_id and n.job_id=?";
		try {
			return DBAccess.query(lastString("created_by"), findSql, jobId);

		} catch (Exception e) {
			LOG.ERROR(PatchingContext.class, e, "Failure querying owner from DB: " + e.getMessage());
			throw e;
		}
	}

	private static ResultSetHandler<String> lastString(String columnName) {
		return rs -> {
			String value = null;
			while (rs.next()) {
				value = rs.getString(columnName);
			}
			return value;
		};
	}

	public static void notifyCRE(String host, String subject, String description, String title) throws Exception {
		EntityResult ipResult = StateServer.getInstance().getIPFromFQDN(host);
		String ip = ipResult.getFirst().getName();
		String emailTo = PatchingDao.getJobOwner(host);
		if (!emailTo.endsWith("@ebay.com")) {
			emailTo = emailTo + "@ebay.com";
		}
		String cc = PaasContext.getProperty("ctx.mail.patch.notify.to");
		EmailNotify.notifyUnpingableVM(ip, emailTo, cc, subject, description, title);
	}
}
