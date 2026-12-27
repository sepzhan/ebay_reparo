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
import com.ebay.cloud.reparo.jobs.tasks.MarkLCMStatusTask;
import com.ebay.cloud.reparo.lcm.LCMState;
import com.ebay.cloud.reparo.messaging.MessagingManager;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobStage;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.util.LOG;

/**
 * MarkRepaired Context and State Machine
 */
public class MarkRepairedContext extends JobContext
{
    public MarkRepairedContext(final ExecutionContext ctx, final SchedulerManager scheduler)
        throws Exception {
        super(ctx, scheduler, "MarkRepaired");
    }

    public void setCurrentStage(Stage stage) {
        LOG.DEBUG(this, String.format("Job {%s} status is: {%s} nextStage is {%s}",
            getJobId(), getJobStatus(), stage));
        m_context.getJobStateData().setJobStage(stage.code());
    }

    public Stage getCurrentStage() {
        Stage stage = Stage.lookup(m_context.getJobStateData().getJobStage());
        if (stage == null)
            stage = Stage.INITIAL;
        LOG.DEBUG(this, String.format("Job {%s} execution status {%s} stage {%s}",
            getJobId(), getJobStatus(), stage));
        return stage;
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
    ** MarkRepaired State Machine
    */
    public interface MarkRepairedAPI extends JobStage {
        // Process the task
        void process(MarkRepairedContext cctx) throws Exception;
    }

    public enum Stage implements MarkRepairedAPI { //NOSONAR
        INITIAL(10) {
            public void process(MarkRepairedContext cctx) throws Exception {
                InitialTask task = new InitialTask();
                if (task.execute(cctx)) {
                    if (!cctx.isDone()) {
                        cctx.setCurrentStage(Stage.MARK_REPAIRED);
                    }
                } else {
                    cctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                return InitialTask.describe();
            }
        },
        MARK_REPAIRED(20) {
            public void process(MarkRepairedContext cctx) throws Exception {
                MarkLCMStatusTask task = new MarkLCMStatusTask();
                if (task.execute(cctx, LCMState.Repaired)) {
                    if (!cctx.isDone()) {
                        cctx.setCurrentStage(Stage.DONE);
                    }
                } else {
                    cctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                return MarkLCMStatusTask.describe();
            }
        },
        CANCEL_PENDING(30) {
            public void process(MarkRepairedContext cctx) throws Exception {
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
        DONE(40) {
            public void process(MarkRepairedContext cctx) throws Exception {
                DoneTask task = new DoneTask();
                task.execute(cctx);
                CleanupTask cleanuptask = new CleanupTask();
                cleanuptask.execute(cctx);
                MessagingManager.getInstance().send(MessagingManager.CATEGORY.remediate,
                    MessagingManager.TYPE.ASSET, cctx.getTarget(),
                    "Asset LCM state set to Repaired",
                    cctx.getJobStateData().getOwner());
            }
            public Entity describe() {
                return DoneTask.describe();
            }
        },
        ERROR(50) {
            public void process(MarkRepairedContext cctx) throws Exception {
                ErrorTask task = new ErrorTask();
                task.execute(cctx);
                CleanupTask cleanuptask = new CleanupTask();
                cleanuptask.execute(cctx);
                MessagingManager.getInstance().send(MessagingManager.CATEGORY.remediate,
                    MessagingManager.TYPE.ASSET, cctx.getTarget(),
                    "Asset LCM state failed to be set to Repaired",
                    cctx.getJobStateData().getOwner());
            }
            public Entity describe() {
                return null;
            }
        },
        CANCELLED(60) {
            public void process(MarkRepairedContext cctx) throws Exception {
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
