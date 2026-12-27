package com.ebay.cloud.reparo.jobs.hardwarediagnostics;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.tasks.CancelPendingTask;
import com.ebay.cloud.reparo.jobs.tasks.CancelTask;
import com.ebay.cloud.reparo.jobs.tasks.CleanupTask;
import com.ebay.cloud.reparo.jobs.tasks.DoneTask;
import com.ebay.cloud.reparo.jobs.tasks.ErrorTask;
import com.ebay.cloud.reparo.jobs.tasks.InitialTask;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobStage;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.util.LOG;

import net.sf.json.JSONObject;

public class HardwareDiagnosticsContext extends JobContext {
	public HardwareDiagnosticsContext(final ExecutionContext ctx, final SchedulerManager scheduler) throws Exception {
		super(ctx, scheduler, "HardwareValidation");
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
	public interface HardwareDiagnosticsAPI extends JobStage {
		// Process the task
		void process(HardwareDiagnosticsContext ctx) throws Exception;
	}

	public enum Stage implements HardwareDiagnosticsAPI { 
		INITIAL(10) {
			public void process(HardwareDiagnosticsContext ctx) throws Exception {
				InitialTask task = new InitialTask();
				if (task.execute(ctx)) {
					if (!ctx.isDone()) {
						//assuming asset is in minios (add new stage if inMinios from input is false, to pxebboot and bring it to minios)
						ctx.setCurrentStage(Stage.HARDWARE_DIAGNOSTICS);
					}
				} else {
					ctx.setCurrentStage(Stage.ERROR);
				}
			}

			public Entity describe() {
				return InitialTask.describe();
			}
		},
		HARDWARE_DIAGNOSTICS(20) {
			public void process(HardwareDiagnosticsContext ctx) throws Exception {
				HardwareDiagnosticsTask task = new HardwareDiagnosticsTask();
				if (task.execute(ctx)) {
					if (!ctx.isDone()) {
						ctx.delayJob(PaasContext.getIntProperty("job.prevalidation.delay", 180));
						ctx.setCurrentStage(Stage.VALIDATE_HARDWARE_DIAGNOSTICS);
					}
				} else {
					ctx.setCurrentStage(Stage.SKU_VALIDATION);
				}
			}

			public Entity describe() {
				return HardwareDiagnosticsTask.describe();
			}
		},
		VALIDATE_HARDWARE_DIAGNOSTICS(30) {
			public void process(HardwareDiagnosticsContext ctx) throws Exception {
				ValidateHardwareDiagnosticsTask task = new ValidateHardwareDiagnosticsTask();
				JobConstants.TASKSTATUS status = task.execute(ctx);
				switch (status) {
				case COMPLETED:
				case ERROR:
				case TIMEOUT:
					if (!ctx.isDone()) {
						ctx.setCurrentStage(Stage.SKU_VALIDATION);
					}
					break;
				case CANCELLED:
					if (!ctx.isDone()) {
						ctx.setCurrentStage(Stage.CANCELLED);
					}
					break;
				default: {
					if (!ctx.isDone()) {
						ctx.delayJob(PaasContext.getIntProperty("job.validation.delay", 60));
						ctx.setCurrentStage(Stage.VALIDATE_HARDWARE_DIAGNOSTICS);
					}
					break;
				}
				}
			}

			public Entity describe() {
				return ValidateHardwareDiagnosticsTask.describe();
			}
		},
		SKU_VALIDATION(40) {
			public void process(HardwareDiagnosticsContext ctx) throws Exception {

				SkuValidationTask task = new SkuValidationTask();
				task.execute(ctx);
				JSONObject res = ctx.getJsonResult();
				if (res.containsKey(JobConstants.HWVALIDATION_SUMMARY) || res.containsKey(JobConstants.SKUVALIDATION_SUMMARY) 
						|| (res.containsKey(JobConstants.JOB_FAILURE) && res.getBoolean(JobConstants.JOB_FAILURE))) {
					ctx.setCurrentStage(Stage.ERROR);
				} else {
					ctx.setCurrentStage(Stage.DONE);
				}
			}

			public Entity describe() {
				return SkuValidationTask.describe();
			}
		},
		CANCEL_PENDING(50) {
			public void process(HardwareDiagnosticsContext ctx) throws Exception {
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
		DONE(60) {
			public void process(HardwareDiagnosticsContext ctx) throws Exception {
				DoneTask task = new DoneTask();
				task.execute(ctx);
				CleanupTask cleanuptask = new CleanupTask();
				cleanuptask.execute(ctx);
			}

			public Entity describe() {
				return DoneTask.describe();
			}
		},
		ERROR(70) {
			public void process(HardwareDiagnosticsContext ctx) throws Exception {
				ErrorTask task = new ErrorTask();
				task.execute(ctx);
				CleanupTask cleanuptask = new CleanupTask();
				cleanuptask.execute(ctx);
			}

			public Entity describe() {
				return null;
			}
		},
		CANCELLED(80) {
			public void process(HardwareDiagnosticsContext ctx) throws Exception {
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
