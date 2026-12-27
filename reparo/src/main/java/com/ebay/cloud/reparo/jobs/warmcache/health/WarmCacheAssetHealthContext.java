package com.ebay.cloud.reparo.jobs.warmcache.health;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;

import org.apache.commons.lang.StringUtils;

import net.sf.json.JSONObject;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.index.BuildTickets;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.ipmi.BMC;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.jobs.hardwarediagnostics.HardwareDiagnosticsContext.Stage;
import com.ebay.cloud.reparo.jobs.patchc3hypervisor.PatchingDao;
import com.ebay.cloud.reparo.jobs.tasks.CancelPendingTask;
import com.ebay.cloud.reparo.jobs.tasks.CancelTask;
import com.ebay.cloud.reparo.jobs.tasks.CleanupTask;
import com.ebay.cloud.reparo.jobs.tasks.DoneTask;
import com.ebay.cloud.reparo.jobs.tasks.ErrorTask;
import com.ebay.cloud.reparo.jobs.tasks.InitialTask;
import com.ebay.cloud.reparo.jobs.tasks.PXEResetTask;
import com.ebay.cloud.reparo.jobs.tasks.PowercycleHVTask;
import com.ebay.cloud.reparo.jobs.tasks.ValidatePXEBootTask;
import com.ebay.cloud.reparo.jobs.tasks.ValidateReparoJobTask;
import com.ebay.cloud.reparo.messaging.MessagingManager;
import com.ebay.cloud.reparo.powermanagement.PowerManagementDao;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobStage;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.snow.service.TraceAndSnowService;
import com.ebay.cloud.reparo.snow.validation.TicketPriority;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;
import com.ebay.cloud.reparo.stateserver.StateUpdate;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.v1.common.types.ExecutionStatus;
import com.ebay.cloud.v1.common.types.JobStatus;

public class WarmCacheAssetHealthContext extends JobContext {
	public WarmCacheAssetHealthContext(final ExecutionContext ctx, final SchedulerManager scheduler) throws Exception {
		super(ctx, scheduler, "WarmCacheAssetHealth");
	}

	public void setCurrentStage(Stage stage) {
		LOG.DEBUG(this, String.format("Job {%s} status is: {%s} nextStage is {%s}", getJobId(), getJobStatus(), stage));
		m_context.getJobStateData().setJobStage(stage.code());
	}

	public Stage getCurrentStage() {
		Stage stage = Stage.lookup(m_context.getJobStateData().getJobStage());
		if (stage == null)
			stage = Stage.INITIAL;
		LOG.DEBUG(this, String.format("Job {%s} execution status {%s} stage {%s}", getJobId(), getJobStatus(), stage));
		return stage;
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
		} else if (JobStatusEnum.COMPLETED.equals(getJobStatus())) {
			setCurrentStage(Stage.DONE);
			return true;
		}
		return false;
	}

	/*
	 ** State Machine
	 */
	public interface WarmCacheAssetHealthAPI extends JobStage {
		// Process the task
		void process(WarmCacheAssetHealthContext ctx) throws Exception;
	}

	public enum Stage implements WarmCacheAssetHealthAPI {
		INITIAL(10) {
			public void process(WarmCacheAssetHealthContext ctx) throws Exception {
				InitialTask task = new InitialTask();
				if (task.execute(ctx)) {
					if (!ctx.isDone()) {
						ctx.setCurrentStage(Stage.POWERON);
					}
				} else {
					ctx.setCurrentStage(Stage.ERROR);
				}
			}

			public Entity describe() {
				return InitialTask.describe();
			}
		},
		POWERON(20) {
			public void process(WarmCacheAssetHealthContext ctx) throws Exception {
				// submit bmc command "set bootdev pxe" after bmctest and before poweron
				VerifyPowerOnTask task = new VerifyPowerOnTask();
				if (task.execute(ctx)) {
					if (!ctx.isDone()) {
						ctx.delayJob(PaasContext.getIntProperty("job.pxevalidation.delay", 120));
						ctx.setCurrentStage(Stage.HW_TEST);
					}
				} else {
					ctx.setCurrentStage(Stage.ERROR);
				}
			}

			public Entity describe() {
				return VerifyPowerOnTask.describe();
			}
		},
		HW_TEST(30) {
			public void process(WarmCacheAssetHealthContext ctx) throws Exception {
				HardwareTestTask task = new HardwareTestTask();
				if (task.execute(ctx)) {
					if (!ctx.isDone()) {
						PowerManagementDao pmdao = new PowerManagementDao();
						String target = ctx.getJsonInput().getString(JobConstants.TARGETS);
						pmdao.updateHwdiagJobid(target, ctx.getJsonResult().getString(JobConstants.CHILD_JOB_ID));
						ctx.delayJob(PaasContext.getIntProperty("job.hwvalidation.delay", 300));
						ctx.setCurrentStage(Stage.VALIDATE_HW_TEST);
					}
				} else {
					ctx.setCurrentStage(Stage.ERROR);
				}
			}

			public Entity describe() {
				return HardwareTestTask.describe();
			}
		},
		VALIDATE_HW_TEST(40) {
			public void process(WarmCacheAssetHealthContext ctx) throws Exception {
				ValidateReparoJobTask task = new ValidateReparoJobTask();
				ExecutionStatus jobStatus = task.execute(ctx);
				PowerManagementDao pmdao = new PowerManagementDao();
				String target = ctx.getJsonInput().getString(JobConstants.TARGETS);
				String rack = ctx.getJsonInput().getString(JobConstants.RACKID);
				switch (jobStatus) {
				case COMPLETED:
					if (!ctx.isDone()) {
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Hardware diagnostics job succeeded.");
						ctx.setCurrentStage(Stage.POWEROFF);
					}
					break;
				case FAILED:
				case UNKNOWN:
				case WARNING:
					if (!ctx.isDone()) {											
						String jid = ctx.getJsonResult().getString(JobConstants.CHILD_JOB_ID);
						String jobResult = ctx.getJsonResult().getString(JobConstants.CHILD_JOB_JSON_RESULT);	
						JSONObject json = JSONObject.fromObject(jobResult);
						String ticket = null;
						if(json.containsKey(JobConstants.HWVALIDATION_SUMMARY) || json.containsKey(JobConstants.SKUVALIDATION_SUMMARY)) {
							// create sasrv and update db
							try {
								EntityResult result = StateServer.getInstance().asset(rack, target,
										StateServer.SOURCE.DEFAULT);
								Entity asset = result.getSingle();
								StringBuilder desc = new StringBuilder();
								desc.append("Hardware diagnostics job failed on warmcache asset: " + target).append("<br/>");
								desc.append("Job id: " + PaasContext.getProperty("reparo.uri") + "/reparo/jobs/details/" + jid).append("<br/><br/>");
								if (json.containsKey(JobConstants.HWVALIDATION_SUMMARY)) {
									desc.append("HWValidation_Summary: " + json.getString(JobConstants.HWVALIDATION_SUMMARY)).append("<br/><br/>");
								}
								if (json.containsKey(JobConstants.SKUVALIDATION_SUMMARY)) {
									desc.append("Sku_Validation_Summary: " + json.getString(JobConstants.SKUVALIDATION_SUMMARY)).append("<br/><br/>");
								}
								desc.append("Please fix the hardware issue, so the asset can be used for provisioning. Once fixed, please flip the asset to healthy status.");
								String description = desc.toString();
								ticket = TraceAndSnowService.getService().createSASRV(rack, target,
										asset.get(StateConstants.ASSETID), asset.get(StateConstants.IP),
										asset.get(StateConstants.CLASS_OF_SERVICE),
										asset.get(StateConstants.RESERVED_RESOURCE),
										"Hardware Validation failed on a warmcache asset", description,
										BuildTickets.TYPE_BREAKFIX, "Provision", "Other", "HARDWARE",
										ctx.getJobStateData().getOwner(), null, null, TicketPriority.STANDARD);
								if (!StringUtils.isBlank(ticket) && !StringUtils.startsWithIgnoreCase(ticket, "Failure creating ticket")) {
									StateUpdate.setHealthstatus(target, StateServerUtil.HEALTHSTATUS.Maintenance.toString(), ctx.getJobStateData().getOwner(), "Created a breakfix ticket and updated by PowerManagementShark.");
									pmdao.updateBreakfix(target, ticket);
								}
								ctx.changeJobData(JobStatusEnum.EXECUTING, "Hardware diagnostics test failed, created breakfix ticket: " + ticket + ". Flipped asset to maintenance status.");
							} catch (Exception e) {
								LOG.ERROR(this, e.getMessage());
							}
						} else {
							ctx.changeJobData(JobStatusEnum.EXECUTING, "Hardware diagnostics test failed");
						}
						JSONObject jsonResult = ctx.getJsonResult();
						jsonResult.put(JobConstants.REASON, "Hardware diagnostics test failed");
						ctx.setResult(jsonResult);
						pmdao.updateAssetNotes(target, "HW diagnostics job failed");
						if (!StringUtils.isBlank(ticket)) {
							ctx.setCurrentStage(Stage.ERROR);
						} else {
							ctx.changeJobData(JobStatusEnum.EXECUTING, "Submitting rollback action (power off).");
							jsonResult = ctx.getJsonResult();
							jsonResult.put(JobConstants.JOB_FAILURE, true);
							ctx.setResult(jsonResult);
							ctx.setCurrentStage(Stage.POWEROFF);
						}
					}
					break;
				case CANCELLED:
					if (!ctx.isDone()) {
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Hardware diagnostics job was canceled.");
						pmdao.updateAssetNotes(target, "Hardware diagnostics job was canceled");
						ctx.setCurrentStage(Stage.ERROR);
					}
					break;
				default: {
					if (!ctx.isDone()) {
						ctx.delayJob(PaasContext.getIntProperty("job.validation.delay", 60));
						ctx.setCurrentStage(Stage.VALIDATE_HW_TEST);
					}
					break;
				}
				}
			}

			public Entity describe() {
				return ValidateReparoJobTask.describe();
			}
		},

		POWEROFF(50) {
			public void process(WarmCacheAssetHealthContext ctx) throws Exception {
				VerifyPowerOffTask task = new VerifyPowerOffTask();
				if (task.execute(ctx)) {
					if (!ctx.isDone()) {
						JSONObject res = ctx.getJsonResult();
						if (res.containsKey(JobConstants.JOB_FAILURE) && res.getBoolean(JobConstants.JOB_FAILURE)) {
							ctx.setCurrentStage(Stage.ERROR);
						} else {
							ctx.setCurrentStage(Stage.DONE);
						}
					}
				} else {
					ctx.setCurrentStage(Stage.ERROR);
				}
			}

			public Entity describe() {
				return VerifyPowerOffTask.describe();
			}
		},
		CANCEL_PENDING(60) {
			public void process(WarmCacheAssetHealthContext ctx) throws Exception {
				CancelPendingTask task = new CancelPendingTask();
				JobConstants.TASKSTATUS status = task.execute(ctx);
				switch (status) {
				case CANCELLED:
					ctx.setCurrentStage(Stage.CANCELLED);
					break;
				case ERROR:
				case TIMEOUT:
					ctx.setCurrentStage(Stage.ERROR);
					break;
				case COMPLETED:
					// Cancel came too late, job completed
					ctx.setCurrentStage(Stage.DONE);
				default:
					if (!ctx.isDone()) {
						ctx.setCurrentStage(Stage.CANCEL_PENDING);
					}
					break;
				}
			}

			public Entity describe() {
				return null;
			}
		},
		DONE(70) {
			public void process(WarmCacheAssetHealthContext ctx) throws Exception {
				DoneTask task = new DoneTask();
				task.execute(ctx);
				CleanupTask cleanuptask = new CleanupTask();
				cleanuptask.execute(ctx);
				PowerManagementDao pmdao = new PowerManagementDao();
				String target = ctx.getJsonInput().getString(JobConstants.TARGETS);
				pmdao.updateAssetNotes(target, null); //clear old notes as latest job is successful
				pmdao.updateBreakfix(target, null);//clear breakfix as latest job is successful
				MessagingManager.getInstance().send(MessagingManager.CATEGORY.remediate, MessagingManager.TYPE.ASSET,
						ctx.getTarget(), ctx.describe(true, null), ctx.getJobStateData().getOwner());
			}

			public Entity describe() {
				return DoneTask.describe();
			}
		},
		ERROR(80) {
			public void process(WarmCacheAssetHealthContext ctx) throws Exception {
				ErrorTask task = new ErrorTask();
				task.execute(ctx);
				CleanupTask cleanuptask = new CleanupTask();
				cleanuptask.execute(ctx);
				MessagingManager.getInstance().send(MessagingManager.CATEGORY.remediate, MessagingManager.TYPE.ASSET,
						ctx.getTarget(), ctx.describe(false, null), ctx.getJobStateData().getOwner());
			}

			public Entity describe() {
				return null;
			}
		},
		CANCELLED(90) {
			public void process(WarmCacheAssetHealthContext ctx) throws Exception {
				CancelTask task = new CancelTask();
				task.execute(ctx);
				CleanupTask cleanuptask = new CleanupTask();
				cleanuptask.execute(ctx);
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
}
