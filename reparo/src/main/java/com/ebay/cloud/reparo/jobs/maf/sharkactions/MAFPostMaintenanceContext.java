package com.ebay.cloud.reparo.jobs.maf.sharkactions;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.heatmap.PowerReadingContext;
import com.ebay.cloud.reparo.jobs.tasks.CancelPendingTask;
import com.ebay.cloud.reparo.jobs.tasks.CancelTask;
import com.ebay.cloud.reparo.jobs.tasks.CleanupTask;
import com.ebay.cloud.reparo.jobs.tasks.DoneTask;
import com.ebay.cloud.reparo.jobs.tasks.ErrorTask;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobStage;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.util.LOG;

public class MAFPostMaintenanceContext extends JobContext {
	public MAFPostMaintenanceContext(final ExecutionContext ctx, final SchedulerManager scheduler) throws Exception {
		super(ctx, scheduler, "MAFPostMaintenance");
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
	public interface MAFPostMaintenanceAPI extends JobStage {
		// Process the task
		void process(MAFPostMaintenanceContext ctx) throws Exception;
	}

	public enum Stage implements MAFPostMaintenanceAPI { 
		INITIAL(10){
            @Override
            public void process(MAFPostMaintenanceContext hctx) throws Exception {
                hctx.changeJobData(JobStatusEnum.EXECUTING,"Starting Post-Maintenance actions");
                hctx.setCurrentStage(RESUME_PAUSED_JOBS);
            }
            
            @Override
            public Entity describe() {
                return null;
            }
        },
		RESUME_PAUSED_JOBS(20) {
			public void process(MAFPostMaintenanceContext ctx) throws Exception {
				ResumePausedJobsTask task = new ResumePausedJobsTask();
				task.execute(ctx);
				ctx.setCurrentStage(Stage.RESCHEDULE_HOSTS);
			}

			public Entity describe() {
				return ResumePausedJobsTask.describe();
			}
		},
		RESCHEDULE_HOSTS(30) {
			public void process(MAFPostMaintenanceContext ctx) throws Exception {
				RescheduleHostsTask task = new RescheduleHostsTask();
				task.execute(ctx);
				ctx.setCurrentStage(Stage.RECOM_HADOOP);
			}

			public Entity describe() {
				return RescheduleHostsTask.describe();
			}
		},
		RECOM_HADOOP(35) {
			public void process(MAFPostMaintenanceContext ctx) throws Exception {
				RecomHadoopTask task = new RecomHadoopTask();
				task.execute(ctx);
				ctx.setCurrentStage(Stage.MARKUP_NUDATA);
			}

			public Entity describe() {
				return RecomHadoopTask.describe();
			}
		},
		MARKUP_NUDATA(38) {
			public void process(MAFPostMaintenanceContext ctx) throws Exception {
				MarkupNudataTask task = new MarkupNudataTask();
				task.execute(ctx);
				ctx.setCurrentStage(Stage.CLOSE_CRS);
			}

			public Entity describe() {
				return RecomHadoopTask.describe();
			}
		},
		CLOSE_CRS(40) {
			public void process(MAFPostMaintenanceContext ctx) throws Exception {
				CloseCRsTask task = new CloseCRsTask();
				task.execute(ctx);
				ctx.setCurrentStage(Stage.NOTIFY_ZOOM);
			}

			public Entity describe() {
				return CloseCRsTask.describe();
			}
		},
		NOTIFY_ZOOM(45) {
			public void process(MAFPostMaintenanceContext ctx) throws Exception {
				NotifyZoomTask task = new NotifyZoomTask();
				task.execute(ctx);
				ctx.setCurrentStage(Stage.DONE);
			}

			public Entity describe() {
				return NotifyZoomTask.describe();
			}
		},
		CANCEL_PENDING(50) {
			public void process(MAFPostMaintenanceContext ctx) throws Exception {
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
			public void process(MAFPostMaintenanceContext ctx) throws Exception {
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
			public void process(MAFPostMaintenanceContext ctx) throws Exception {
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
			public void process(MAFPostMaintenanceContext ctx) throws Exception {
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
