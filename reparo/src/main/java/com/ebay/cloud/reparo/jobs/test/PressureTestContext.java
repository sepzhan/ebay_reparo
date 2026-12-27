package com.ebay.cloud.reparo.jobs.test;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.tasks.CancelPendingTask;
import com.ebay.cloud.reparo.jobs.tasks.CancelTask;
import com.ebay.cloud.reparo.jobs.tasks.CleanupTask;
import com.ebay.cloud.reparo.jobs.tasks.DoneTask;
import com.ebay.cloud.reparo.jobs.tasks.ErrorTask;
import com.ebay.cloud.reparo.jobs.tasks.InitialTask;
import com.ebay.cloud.reparo.jobs.tasks.TicketTask;

import com.ebay.cloud.reparo.messaging.MessagingManager;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobStage;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.util.LOG;

import net.sf.json.JSONObject;

public class PressureTestContext extends JobContext {
	public PressureTestContext(final ExecutionContext ctx, final SchedulerManager scheduler) throws Exception {
		super(ctx, scheduler, "PressureTest");
	}

	public void setCurrentStage(Stage ticketsStage) {
		LOG.DEBUG(this,
				String.format("Job {%s} status is: {%s} nextStage is {%s}", getJobId(), getJobStatus(), ticketsStage));
		m_context.getJobStateData().setJobStage(ticketsStage.code());
	}

	public Stage getCurrentStage() {
		Stage ticketsStage = Stage.lookup(m_context.getJobStateData().getJobStage());
		if (ticketsStage == null)
			ticketsStage = Stage.INITIAL;
		LOG.DEBUG(this,
				String.format("Job {%s} execution status {%s} stage {%s}", getJobId(), getJobStatus(), ticketsStage));
		return ticketsStage;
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
	 ** PressureTest State Machine
	 */
	public interface PressureTestAPI extends JobStage {
		// Process the task
		void process(PressureTestContext tctx) throws Exception;
	}

	public enum Stage implements PressureTestAPI { // NOSONAR
		INITIAL(10) {
			public void process(PressureTestContext pctx) throws Exception {
				InitialTask task = new InitialTask();
				if (task.execute(pctx)) {
					if (!pctx.isDone()) {
						pctx.setCurrentStage(Stage.TEST_STAGE_1);
					}
				} else {
					pctx.setCurrentStage(Stage.ERROR);
				}
			}

			public Entity describe() {
				return InitialTask.describe();
			}
		},
		TEST_STAGE_1(20) {
			public void process(PressureTestContext pctx) throws Exception {
				pctx.changeJobData(JobStatusEnum.EXECUTING, "Test Stage 1/5");

				JSONObject jsonInput = pctx.getJsonInput();
				if (jsonInput.containsKey("PauseTesting")) {
					Boolean pauseTesting = jsonInput.getBoolean("PauseTesting");
					if (pauseTesting != null && pauseTesting) {
						JSONObject jsonResult = pctx.getJsonResult();
						if (jsonResult.containsKey("PausedTesting") && jsonResult.getBoolean("PausedTesting")) {
							pctx.setInResult("PausedTesting", false);
							pctx.changeJobData(JobStatusEnum.EXECUTING, "Resume Test Stage 1/5");
							if (!pctx.isDone()) {
								pctx.setCurrentStage(Stage.TEST_STAGE_2);
							}
						} else {
							pctx.setInResult("PausedTesting", true);
							pctx.changeJobData(JobStatusEnum.EXECUTING, "Pause Test Stage 1/5");
							pctx.getScheduler().pauseJob(pctx.getJobId());
						}
					}
				} else {
					if (!pctx.isDone()) {
						pctx.setCurrentStage(Stage.TEST_STAGE_2);
					}
				}
			}

			public Entity describe() {
				return TicketTask.describe();
			}
		},
		TEST_STAGE_2(21) {
			public void process(PressureTestContext pctx) throws Exception {
				pctx.changeJobData(JobStatusEnum.EXECUTING, "Test Stage 2/5");
				Thread.sleep(15000);

				if (!pctx.isDone()) {
					pctx.setCurrentStage(Stage.TEST_STAGE_3);
				}
			}

			public Entity describe() {
				return TicketTask.describe();
			}
		},
		TEST_STAGE_3(22) {
			public void process(PressureTestContext pctx) throws Exception {
				pctx.changeJobData(JobStatusEnum.EXECUTING, "Test Stage 3/5");
				Thread.sleep(5000);

				if (!pctx.isDone()) {
					pctx.setCurrentStage(Stage.TEST_STAGE_4);
				}
			}

			public Entity describe() {
				return TicketTask.describe();
			}
		},
		TEST_STAGE_4(23) {
			public void process(PressureTestContext pctx) throws Exception {
				pctx.changeJobData(JobStatusEnum.EXECUTING, "Test Stage 4/5");
				Thread.sleep(20000);

				if (!pctx.isDone()) {
					pctx.setCurrentStage(Stage.TEST_STAGE_5);
				}
			}

			public Entity describe() {
				return TicketTask.describe();
			}
		},
		TEST_STAGE_5(24) {
			public void process(PressureTestContext pctx) throws Exception {
				pctx.changeJobData(JobStatusEnum.EXECUTING, "Test Stage 5/5");
				Thread.sleep(10000);

				if (!pctx.isDone()) {
					pctx.setCurrentStage(Stage.DONE);
				}
			}

			public Entity describe() {
				return TicketTask.describe();
			}
		},
		CANCEL_PENDING(30) {
			public void process(PressureTestContext pctx) throws Exception {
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
		DONE(40) {
			public void process(PressureTestContext pctx) throws Exception {
				DoneTask task = new DoneTask();
				task.execute(pctx);
				CleanupTask cleanuptask = new CleanupTask();
				cleanuptask.execute(pctx);
				MessagingManager.getInstance().send(MessagingManager.CATEGORY.remediate, MessagingManager.TYPE.ASSET,
						pctx.getTarget(), pctx.describe(true, null), pctx.getJobStateData().getOwner());
			}

			public Entity describe() {
				return DoneTask.describe();
			}
		},
		ERROR(50) {
			public void process(PressureTestContext pctx) throws Exception {
				ErrorTask task = new ErrorTask();
				task.execute(pctx);
				CleanupTask cleanuptask = new CleanupTask();
				cleanuptask.execute(pctx);
				MessagingManager.getInstance().send(MessagingManager.CATEGORY.remediate, MessagingManager.TYPE.ASSET,
						pctx.getTarget(), pctx.describe(false, null), pctx.getJobStateData().getOwner());
			}

			public Entity describe() {
				return null;
			}
		},
		CANCELLED(60) {
			public void process(PressureTestContext pctx) throws Exception {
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
}