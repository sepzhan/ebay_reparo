package com.ebay.cloud.reparo.jobs.network;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobConstants.TASKSTATUS;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.pxe.PXEResetContext.Stage;
import com.ebay.cloud.reparo.jobs.tasks.CancelPendingTask;
import com.ebay.cloud.reparo.jobs.tasks.CancelTask;
import com.ebay.cloud.reparo.jobs.tasks.CleanupTask;
import com.ebay.cloud.reparo.jobs.tasks.ConfigureCycladeTask;
import com.ebay.cloud.reparo.jobs.tasks.DoneTask;
import com.ebay.cloud.reparo.jobs.tasks.ErrorTask;
import com.ebay.cloud.reparo.jobs.tasks.InitialTask;
import com.ebay.cloud.reparo.jobs.tasks.NotifyCustomerTask;
import com.ebay.cloud.reparo.jobs.tasks.ProcessTraceTicketTask;
import com.ebay.cloud.reparo.jobs.tasks.RestartPollerTask;
import com.ebay.cloud.reparo.jobs.tasks.UpdateInventoryTask;
import com.ebay.cloud.reparo.jobs.tasks.ValidateSwitchTask;
import com.ebay.cloud.reparo.messaging.MessagingManager;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobStage;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.util.LOG;

public class ConfigureTORsContext extends JobContext {

	public ConfigureTORsContext(ExecutionContext ctx,
			SchedulerManager scheduler) throws Exception {
		super(ctx, scheduler, "ConfigureTORs");
	}

	public void setCurrentStage(Stage configureTORsStage) {
		LOG.DEBUG(this, String.format("Job {%s} status is: {%s} nextStage is {%s}",
				getJobId(), getJobStatus(), configureTORsStage));
		m_context.getJobStateData().setJobStage(configureTORsStage.code());
	}

	public Stage getCurrentStage() {
		Stage configureTORsStage = Stage.lookup(m_context.getJobStateData().getJobStage());
		if (configureTORsStage == null)
			configureTORsStage = Stage.INITIAL;
		LOG.DEBUG(this, String.format("Job {%s} execution status {%s} stage {%s}",
				getJobId(), getJobStatus(), configureTORsStage));
		return configureTORsStage;
	}

	public boolean isDone() {
		if (JobStatusEnum.CANCEL_IN_PROGRESS.equals(getJobStatus()) &&
				(m_context.getJobStateData().getJobStage() != Stage.DONE.code()) &&
				(m_context.getJobStateData().getJobStage() != Stage.ERROR.code()) &&
				(m_context.getJobStateData().getJobStage() != Stage.CANCELLED.code())) {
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
	public interface ConfigureTORsAPI extends JobStage {
		// Process the task
		void process(ConfigureTORsContext xctx) throws Exception;
	}

	public enum Stage implements ConfigureTORsAPI {

		INITIAL(10) {
			public void process(ConfigureTORsContext cctx) throws Exception {
				InitialTask task = new InitialTask();
				if (task.execute(cctx)) {
					if (!cctx.isDone()) {
						cctx.setCurrentStage(Stage.VALIDATE_SWITCH);
					}
				} else {
					cctx.setCurrentStage(Stage.ERROR);
				}
			}
			public Entity describe() {
				return InitialTask.describe();
			}
		},
		VALIDATE_SWITCH(35) {
			public void process(ConfigureTORsContext cctx) throws Exception {
				ValidateSwitchTask task = new ValidateSwitchTask();
				JobConstants.TASKSTATUS status = task.execute(cctx);
				switch (status) {
				case COMPLETED:
					if (!cctx.isDone()) {
						cctx.setCurrentStage(Stage.PROCESS_TRACE_TICKET);
					}
					break;
				case ERROR:
				case TIMEOUT:
					if (!cctx.isDone()) {
						cctx.setCurrentStage(Stage.ERROR);
					}
					break;
				case CANCELLED:
					if (!cctx.isDone()) {
						cctx.setCurrentStage(Stage.CANCELLED);
					}
					break;
				case IN_FLIGHT:
					if (!cctx.isDone()) {
						cctx.delayJob(PaasContext.getIntProperty("job.cyclade.delay", 180));
						cctx.setCurrentStage(Stage.VALIDATE_SWITCH);
					}
					break;
				default:
					if (!cctx.isDone()) {
						cctx.setCurrentStage(Stage.VALIDATE_SWITCH);
					}
					break;
				}
			}
			public Entity describe() {
				return ValidateSwitchTask.describe();

			}
		},
		CONFIGURE_CYCLADES_INPUT_PROCESS(45) {
			public void process(ConfigureTORsContext hctx) throws Exception {
				ConfigureCycladeTask task = new ConfigureCycladeTask();
				if (task.execute(hctx)) {
					if (!hctx.isDone()) {
						hctx.setCurrentStage(Stage.PROCESS_TRACE_TICKET);
					}
				} else {
					hctx.setCurrentStage(Stage.ERROR);
				}
			}
			public Entity describe() {
				return ConfigureCycladeTask.describe();
			}
		},
		PROCESS_TRACE_TICKET(50) {
			public void process(ConfigureTORsContext cctx) throws Exception {
				ProcessTraceTicketTask task = new ProcessTraceTicketTask();
				if (task.execute(cctx)) {
					if (!cctx.isDone()) {
						cctx.setCurrentStage(Stage.DONE);
					}
				} else {
					cctx.setCurrentStage(Stage.ERROR);
				}
			}
			public Entity describe() {
				return ProcessTraceTicketTask.describe();

			}
		},
		CANCEL_PENDING(60) {
			public void process(ConfigureTORsContext cctx) throws Exception {
				CancelPendingTask task = new CancelPendingTask();
				JobConstants.TASKSTATUS status = task.execute(cctx);
				switch (status) {
				case CANCELLED:
					cctx.setCurrentStage(Stage.CANCELLED);
					break;
				case ERROR:
				case TIMEOUT: 
					cctx.setCurrentStage(Stage.ERROR);
					break;
				case COMPLETED:
					// Cancel came too late, job completed
					cctx.setCurrentStage(Stage.DONE);
				default:
					if (!cctx.isDone()) {
						cctx.setCurrentStage(Stage.CANCEL_PENDING);
					}
					break;
				}
			}
			public Entity describe() {
				return null;
			}
		},
		DONE(65) {
			public void process(ConfigureTORsContext cctx) throws Exception {

				DoneTask task = new DoneTask();
				task.execute(cctx);
				CleanupTask cleanuptask = new CleanupTask();
				cleanuptask.execute(cctx);
                MessagingManager.getInstance().send(MessagingManager.CATEGORY.networkconfig,
                        MessagingManager.TYPE.SWITCH, cctx.getTarget(),
                        cctx.describe(true, null),
                        cctx.getJobStateData().getOwner());
			}
			public Entity describe() {
				return DoneTask.describe();
			}
		},
		ERROR(70) {
			public void process(ConfigureTORsContext cctx) throws Exception {
				
				ProcessTraceTicketTask ptask = new ProcessTraceTicketTask();
				ptask.execute(cctx);
				ErrorTask task = new ErrorTask();
				task.execute(cctx);
				CleanupTask cleanuptask = new CleanupTask();
				cleanuptask.execute(cctx);
				MessagingManager.getInstance().send(MessagingManager.CATEGORY.networkconfig,
	                    MessagingManager.TYPE.SWITCH, cctx.getTarget(),
	                    cctx.describe(false, null),
	                    cctx.getJobStateData().getOwner());
			}
			public Entity describe() {
				return null;
			}
		},
		CANCELLED(75) {
			public void process(ConfigureTORsContext cctx) throws Exception {
				CancelTask task = new CancelTask();
				task.execute(cctx);
				CleanupTask cleanuptask = new CleanupTask();
				cleanuptask.execute(cctx);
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
