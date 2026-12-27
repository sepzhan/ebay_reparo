package com.ebay.cloud.reparo.jobs.deletecompute;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.tasks.CancelPendingTask;
import com.ebay.cloud.reparo.jobs.tasks.CancelTask;
import com.ebay.cloud.reparo.jobs.tasks.CleanupTask;
import com.ebay.cloud.reparo.jobs.tasks.DeleteComputeGroupTask;
import com.ebay.cloud.reparo.jobs.tasks.DoneTask;
import com.ebay.cloud.reparo.jobs.tasks.ErrorTask;
import com.ebay.cloud.reparo.jobs.tasks.InitialTask;
import com.ebay.cloud.reparo.jobs.tasks.ValidateGroupIAASTask;
import com.ebay.cloud.reparo.jobs.tasks.ValidateNodeServerTask;
import com.ebay.cloud.reparo.messaging.MessagingManager;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobStage;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.util.LOG;


/**
 * DeletecomputesRack Context and State Machine
 */
public class DeleteComputesRackContext extends JobContext
{
    public DeleteComputesRackContext(final ExecutionContext ctx, final SchedulerManager scheduler)
        throws Exception {
        super(ctx, scheduler, "Deletecompute");
    }

    public void setCurrentStage(Stage deletecomputesRackStage) {
        LOG.DEBUG(this, String.format("Job {%s} status is: {%s} nextStage is {%s}",
            getJobId(), getJobStatus(), deletecomputesRackStage));
        m_context.getJobStateData().setJobStage(deletecomputesRackStage.code());
    }

    public Stage getCurrentStage() {
        Stage deletecomputesRackStage = Stage.lookup(m_context.getJobStateData().getJobStage());
        if (deletecomputesRackStage == null)
            deletecomputesRackStage = Stage.INITIAL;
        LOG.DEBUG(this, String.format("Job {%s} execution status {%s} stage {%s}",
            getJobId(), getJobStatus(), deletecomputesRackStage));
        return deletecomputesRackStage;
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
    ** DeletecomputesRack State Machine
    */
    public interface DeleteComputesRackAPI extends JobStage {
        // Process the task
        void process(DeleteComputesRackContext xctx) throws Exception;
    }

    public enum Stage implements DeleteComputesRackAPI { //NOSONAR
        INITIAL(10) {
            public void process(DeleteComputesRackContext dctx) throws Exception {
                InitialTask task = new InitialTask();
                if (task.execute(dctx)) {
                    if (!dctx.isDone()) {
                        dctx.setCurrentStage(Stage.VALIDATE_NODE_SERVER);
                    }
                } else {
                    dctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                return InitialTask.describe();
            }
        },
        VALIDATE_NODE_SERVER(20) {
            public void process(DeleteComputesRackContext uctx) throws Exception {
                ValidateNodeServerTask task = new ValidateNodeServerTask();
                if (task.execute(uctx, false)) {
                    if (!uctx.isDone()) {
                        uctx.setCurrentStage(Stage.DELETE_COMPUTE);
                    } else {
                        uctx.setCurrentStage(Stage.ERROR);
                    }
                }
            }
            public Entity describe() {
                return ValidateNodeServerTask.describe();
            }
        },
        DELETE_COMPUTE(30) {
            public void process(DeleteComputesRackContext dctx) throws Exception {
                DeleteComputeGroupTask task = new DeleteComputeGroupTask();
                if (task.execute(dctx)) {
                    if (!dctx.isDone()) {
                        dctx.setCurrentStage(VALIDATE_DELETE_COMPUTE);
                    }
                } else {
                    dctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                return DeleteComputeGroupTask.describe();
            }
        },
        VALIDATE_DELETE_COMPUTE(40) {
            public void process(DeleteComputesRackContext dctx) throws Exception {
                ValidateGroupIAASTask task = new ValidateGroupIAASTask();
                JobConstants.TASKSTATUS status = task.execute(dctx);
                switch (status) {
                    case COMPLETED:
                        if (!dctx.isDone()) {
                            dctx.setCurrentStage(Stage.DONE);
                        }
                        break;
                    case ERROR: case TIMEOUT:
                        if (!dctx.isDone()) {
                            dctx.setCurrentStage(Stage.ERROR);
                        }
                        break;
                    case CANCELLED:
                        if (!dctx.isDone()) {
                            dctx.setCurrentStage(Stage.CANCELLED);
                        }
                        break;
                    default: {
                        if (!dctx.isDone()) {
                            dctx.setCurrentStage(Stage.VALIDATE_DELETE_COMPUTE);
                        }
                        break;
                    }
                }
            }
            public Entity describe() {
                return ValidateGroupIAASTask.describe();
            }
        },
        CANCEL_PENDING(50) {
            public void process(DeleteComputesRackContext dctx) throws Exception {
                CancelPendingTask task = new CancelPendingTask();
                JobConstants.TASKSTATUS status = task.execute(dctx);
                switch (status) {
                    case CANCELLED:
                        dctx.setCurrentStage(Stage.CANCELLED);
                        break;
                    case ERROR:
                    case TIMEOUT: 
                        dctx.setCurrentStage(Stage.ERROR);
                        break;
                    case COMPLETED:
                        // Cancel came too late, job completed
                        dctx.setCurrentStage(Stage.DONE);
                    default:
                        if (!dctx.isDone()) {
                            dctx.setCurrentStage(Stage.CANCEL_PENDING);
                        }
                        break;
                }
            }
            public Entity describe() {
                return null;
            }
        },
        DONE(60) {
            public void process(DeleteComputesRackContext dctx) throws Exception {
                DoneTask task = new DoneTask();
                task.execute(dctx);
                CleanupTask cleanuptask = new CleanupTask();
                cleanuptask.execute(dctx);
                MessagingManager.getInstance().send(MessagingManager.CATEGORY.remediate,
                    MessagingManager.TYPE.RACK, dctx.getTarget(),
                    dctx.describe(true, null),
                    dctx.getJobStateData().getOwner());
            }
            public Entity describe() {
                return DoneTask.describe();
            }
        },
        ERROR(70) {
            public void process(DeleteComputesRackContext dctx) throws Exception {
                ErrorTask task = new ErrorTask();
                task.execute(dctx);
                CleanupTask cleanuptask = new CleanupTask();
                cleanuptask.execute(dctx);
                MessagingManager.getInstance().send(MessagingManager.CATEGORY.remediate,
                    MessagingManager.TYPE.RACK, dctx.getTarget(),
                    dctx.describe(false, null),
                    dctx.getJobStateData().getOwner());
            }
            public Entity describe() {
                return null;
            }
        },
        CANCELLED(80) {
            public void process(DeleteComputesRackContext dctx) throws Exception {
                CancelTask task = new CancelTask();
                task.execute(dctx);
                CleanupTask cleanuptask = new CleanupTask();
                cleanuptask.execute(dctx);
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
