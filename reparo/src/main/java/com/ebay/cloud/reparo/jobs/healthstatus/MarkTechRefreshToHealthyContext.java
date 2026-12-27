package com.ebay.cloud.reparo.jobs.healthstatus;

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
import com.ebay.cloud.reparo.jobs.tasks.MarkTechRefreshToHealthyTask;
import com.ebay.cloud.reparo.messaging.MessagingManager;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobStage;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.util.LOG;

public class MarkTechRefreshToHealthyContext extends JobContext
{
    public MarkTechRefreshToHealthyContext(final ExecutionContext ctx, final SchedulerManager scheduler)
        throws Exception {
        super(ctx, scheduler, "MarkTechRefreshToHealthy");
    }

    public void setCurrentStage(Stage markTechRefreshToHealthyStage) {
        LOG.DEBUG(this, String.format("Job {%s} status is: {%s} nextStage is {%s}",
            getJobId(), getJobStatus(), markTechRefreshToHealthyStage));
        m_context.getJobStateData().setJobStage(markTechRefreshToHealthyStage.code());
    }

    public Stage getCurrentStage() {
        Stage markTechRefreshToHealthyStage = Stage.lookup(m_context.getJobStateData().getJobStage());
        if (markTechRefreshToHealthyStage == null)
        	markTechRefreshToHealthyStage = Stage.INITIAL;
        LOG.DEBUG(this, String.format("Job {%s} execution status {%s} stage {%s}",
            getJobId(), getJobStatus(), markTechRefreshToHealthyStage));
        return markTechRefreshToHealthyStage;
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

    /*
    ** MarkTechRefreshToHealthy State Machine
    */
    public interface MarkTechRefreshToHealthyAPI extends JobStage {
        // Process the task
        void process(MarkTechRefreshToHealthyContext hctx) throws Exception;
    }

    public enum Stage implements MarkTechRefreshToHealthyAPI { 
        INITIAL(10) {
            public void process(MarkTechRefreshToHealthyContext mctx) throws Exception {
                InitialTask task = new InitialTask();
                if (task.execute(mctx)) {
                    if (!mctx.isDone()) {
                    	mctx.setCurrentStage(Stage.MARK_TECH_REFRESH_TO_HEALTHY);
                    }
                } else {
                	mctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                return InitialTask.describe();
            }
        },
        MARK_TECH_REFRESH_TO_HEALTHY(20) {
            public void process(MarkTechRefreshToHealthyContext mctx) throws Exception {
                MarkTechRefreshToHealthyTask task = new MarkTechRefreshToHealthyTask();
                if (task.execute(mctx)) {
                    if (!mctx.isDone()) {
                    	mctx.setCurrentStage(DONE);   
                    }
                } else {
                	mctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                return MarkTechRefreshToHealthyTask.describe();
            }
        },
        CANCEL_PENDING(170) {
            public void process(MarkTechRefreshToHealthyContext mctx) throws Exception {
                CancelPendingTask task = new CancelPendingTask();
                JobConstants.TASKSTATUS status = task.execute(mctx);
                switch (status) {
                    case CANCELLED:
                    	mctx.setCurrentStage(Stage.CANCELLED);
                        break;
                    case ERROR:
                    case TIMEOUT: 
                    	mctx.setCurrentStage(Stage.ERROR);
                        break;
                    case COMPLETED:
                        // Cancel came too late, job completed
                    	mctx.setCurrentStage(Stage.DONE);
                    default:
                        if (!mctx.isDone()) {
                        	mctx.setCurrentStage(Stage.CANCEL_PENDING);
                        }
                        break;
                }
            }
            public Entity describe() {
                return null;
            }
        },
        DONE(180) {
            public void process(MarkTechRefreshToHealthyContext mctx) throws Exception {
                DoneTask task = new DoneTask();
                task.execute(mctx);
                CleanupTask cleanuptask = new CleanupTask();
                cleanuptask.execute(mctx);
                MessagingManager.getInstance().send(MessagingManager.CATEGORY.remediate,
                    MessagingManager.TYPE.RACK, mctx.getRack(), mctx.describe(true, null),
                    mctx.getJobStateData().getOwner());
            }
            public Entity describe() {
                return DoneTask.describe();
            }
        },
        ERROR(190) {
            public void process(MarkTechRefreshToHealthyContext mctx) throws Exception {
                ErrorTask task = new ErrorTask();
                task.execute(mctx);
                CleanupTask cleanuptask = new CleanupTask();
                cleanuptask.execute(mctx);
                MessagingManager.getInstance().send(MessagingManager.CATEGORY.remediate,
                    MessagingManager.TYPE.RACK, mctx.getRack(), mctx.describe(false, null),
                    mctx.getJobStateData().getOwner());
            }
            public Entity describe() {
                return null;
            }
        },
        CANCELLED(200) {
            public void process(MarkTechRefreshToHealthyContext mctx) throws Exception {
                CancelTask task = new CancelTask();
                task.execute(mctx);
                CleanupTask cleanuptask = new CleanupTask();
                cleanuptask.execute(mctx);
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
