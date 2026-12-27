package com.ebay.cloud.reparo.jobs.sunset;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.tasks.CancelPendingTask;
import com.ebay.cloud.reparo.jobs.tasks.CancelTask;
import com.ebay.cloud.reparo.jobs.tasks.CleanupTask;
import com.ebay.cloud.reparo.jobs.tasks.DoneTask;
import com.ebay.cloud.reparo.jobs.tasks.ErrorTask;
import com.ebay.cloud.reparo.jobs.tasks.InitialTask;
import com.ebay.cloud.reparo.jobs.tasks.LoadBalancerTask;
import com.ebay.cloud.reparo.jobs.tasks.SunsetTask;
import com.ebay.cloud.reparo.messaging.MessagingManager;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobStage;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.util.LOG;

/**
 * Sunset Context and State Machine
 */
public class SunsetContext extends JobContext {
	public SunsetContext(final ExecutionContext ctx,
			final SchedulerManager scheduler) throws Exception {
		super(ctx, scheduler, "Sunset");
	}

	public void setCurrentStage(Stage sunsetStage) {
		LOG.DEBUG(this, String.format(
				"Job {%s} status is: {%s} nextStage is {%s}", getJobId(),
				getJobStatus(), sunsetStage));
		m_context.getJobStateData().setJobStage(sunsetStage.code());
	}

	public Stage getCurrentStage() {
		Stage SunsetStage = Stage.lookup(m_context.getJobStateData()
				.getJobStage());
		if (SunsetStage == null)
			SunsetStage = Stage.INITIAL;
		LOG.DEBUG(this, String.format(
				"Job {%s} execution status {%s} stage {%s}", getJobId(),
				getJobStatus(), SunsetStage));
		return SunsetStage;
	}

	public boolean isDone() {
		if (JobStatusEnum.CANCEL_IN_PROGRESS.equals(getJobStatus())
				&& (m_context.getJobStateData().getJobStage() != Stage.DONE
						.code())
				&& (m_context.getJobStateData().getJobStage() != Stage.ERROR
						.code())
				&& (m_context.getJobStateData().getJobStage() != Stage.CANCELLED
						.code())) {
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
	 * * Sunset State Machine
	 */
	public interface SunsetAPI extends JobStage {
		// Process the task
		void process(SunsetContext actx) throws Exception;
	}

	public enum Stage implements SunsetAPI { // NOSONAR
		INITIAL(10) {
			public void process(SunsetContext actx) throws Exception {
				InitialTask task = new InitialTask();
				if (task.execute(actx)) {
					if (!actx.isDone()) {
						actx.setCurrentStage(MARKSUNSET);
					}
				} else {
					actx.setCurrentStage(Stage.ERROR);
				}
			}

			public Entity describe() {
				return InitialTask.describe();
			}
		},
		MARKSUNSET(30) {
			public void process(SunsetContext actx) throws Exception {
				SunsetTask task = new SunsetTask();
				if (task.execute(actx)) {
					if (!actx.isDone()) {
						actx.setCurrentStage(Stage.DONE);
					}
				} else {
					actx.setCurrentStage(Stage.ERROR);
				}
			}

			public Entity describe() {
				return SunsetTask.describe();
			}
		},
		CANCEL_PENDING(50) {
			public void process(SunsetContext actx) throws Exception {
				CancelPendingTask task = new CancelPendingTask();
				JobConstants.TASKSTATUS status = task.execute(actx);
				switch (status) {
				case CANCELLED:
					actx.setCurrentStage(Stage.CANCELLED);
					break;
				case ERROR:
				case TIMEOUT:
					actx.setCurrentStage(Stage.ERROR);
					break;
				case COMPLETED:
					// Cancel came too late, job completed
					actx.setCurrentStage(Stage.DONE);
				default:
					if (!actx.isDone()) {
						actx.setCurrentStage(Stage.CANCEL_PENDING);
					}
					break;
				}
			}

			public Entity describe() {
				return null;
			}
		},
		DONE(70) {
			public void process(SunsetContext actx) throws Exception {
				DoneTask task = new DoneTask();
				task.execute(actx);
				CleanupTask cleanuptask = new CleanupTask();
				cleanuptask.execute(actx);
                String applabel = actx.getInputKey(JobConstants.APP_SERVICE_LABEL);
                if (!StringUtils.isBlank(applabel)) {
                    MessagingManager.getInstance().send(MessagingManager.CATEGORY.decom,
                        MessagingManager.TYPE.APP, applabel,
                        actx.describe(true, null),
                        actx.getJobStateData().getOwner());
                }
			}

			public Entity describe() {
				return DoneTask.describe();
			}
		},
		ERROR(90) {
			public void process(SunsetContext actx) throws Exception {
				ErrorTask task = new ErrorTask();
				task.execute(actx);
				CleanupTask cleanuptask = new CleanupTask();
				cleanuptask.execute(actx);
                String applabel = actx.getInputKey(JobConstants.APP_SERVICE_LABEL);
                if (!StringUtils.isBlank(applabel)) {
                    MessagingManager.getInstance().send(MessagingManager.CATEGORY.decom,
                        MessagingManager.TYPE.APP, applabel,
                        actx.describe(false, null),
                        actx.getJobStateData().getOwner());
                }
			}

			public Entity describe() {
				return null;
			}
		},
		CANCELLED(100) {
			public void process(SunsetContext actx) throws Exception {
				CancelTask task = new CancelTask();
				task.execute(actx);
				CleanupTask cleanuptask = new CleanupTask();
				cleanuptask.execute(actx);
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
