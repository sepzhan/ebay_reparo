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
import com.ebay.cloud.reparo.jobs.tasks.MarkTechRefreshTask;
import com.ebay.cloud.reparo.messaging.MessagingManager;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobStage;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.util.LOG;

/**
 * HealthStatus Context and State Machine
 */
public class MarkTechRefreshContext extends JobContext
{
    public MarkTechRefreshContext(final ExecutionContext ctx, final SchedulerManager scheduler)
        throws Exception {
        super(ctx, scheduler, "MarkTechRefresh");
    }

    public void setCurrentStage(Stage markTechRefreshStage) {
        LOG.DEBUG(this, String.format("Job {%s} status is: {%s} nextStage is {%s}",
            getJobId(), getJobStatus(), markTechRefreshStage));
        m_context.getJobStateData().setJobStage(markTechRefreshStage.code());
    }

    public Stage getCurrentStage() {
        Stage markTechRefreshStage = Stage.lookup(m_context.getJobStateData().getJobStage());
        if (markTechRefreshStage == null)
        	markTechRefreshStage = Stage.INITIAL;
        LOG.DEBUG(this, String.format("Job {%s} execution status {%s} stage {%s}",
            getJobId(), getJobStatus(), markTechRefreshStage));
        return markTechRefreshStage;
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
    ** MarkTechRefresh State Machine
    */
    public interface MarkTechRefreshAPI extends JobStage {
        // Process the task
        void process(MarkTechRefreshContext hctx) throws Exception;
    }

    public enum Stage implements MarkTechRefreshAPI { 
        INITIAL(10) {
            public void process(MarkTechRefreshContext mctx) throws Exception {
                InitialTask task = new InitialTask();
                if (task.execute(mctx)) {
                    if (!mctx.isDone()) {
                    	mctx.setCurrentStage(Stage.MARK_TECH_REFRESH);
                    }
                } else {
                	mctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                return InitialTask.describe();
            }
        },
        MARK_TECH_REFRESH(20) {
            public void process(MarkTechRefreshContext mctx) throws Exception {
                MarkTechRefreshTask task = new MarkTechRefreshTask();
                if (task.execute(mctx)) {
                    if (!mctx.isDone()) {
                    	mctx.setCurrentStage(DONE);   
                    }
                } else {
                	mctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                return MarkTechRefreshTask.describe();
            }
        },
        CANCEL_PENDING(170) {
            public void process(MarkTechRefreshContext mctx) throws Exception {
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
            public void process(MarkTechRefreshContext mctx) throws Exception {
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
            public void process(MarkTechRefreshContext mctx) throws Exception {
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
            public void process(MarkTechRefreshContext mctx) throws Exception {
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
