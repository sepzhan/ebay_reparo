package com.ebay.cloud.reparo.jobs.pxe;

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
import com.ebay.cloud.reparo.jobs.tasks.RackPXEBootTask;
import com.ebay.cloud.reparo.jobs.tasks.ValidateNodeServerTask;
import com.ebay.cloud.reparo.messaging.MessagingManager;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobStage;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.util.LOG;


/**
 * PXE Boot Context and State Machine
 */
public class PXEBootRackContext extends JobContext
{
    public PXEBootRackContext(final ExecutionContext ctx, final SchedulerManager scheduler)
        throws Exception {
        super(ctx, scheduler, "PXEBootRackJob");
    }

    public void setCurrentStage(Stage pxeBootRackStage) {
        LOG.DEBUG(this, String.format("Job {%s} status is: {%s} nextStage is {%s}",
            getJobId(), getJobStatus(), pxeBootRackStage));
        m_context.getJobStateData().setJobStage(pxeBootRackStage.code());
    }

    public Stage getCurrentStage() {
        Stage pxeBootRackStage = Stage.lookup(m_context.getJobStateData().getJobStage());
        if (pxeBootRackStage == null)
            pxeBootRackStage = Stage.INITIAL;
        LOG.DEBUG(this, String.format("Job {%s} execution status {%s} stage {%s}",
            getJobId(), getJobStatus(), pxeBootRackStage));
        return pxeBootRackStage;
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
    ** PXE Boot State Machine
    */
    public interface PXEBootRackAPI extends JobStage {
        // Process the task
        void process(PXEBootRackContext pctx) throws Exception;
    }

    public enum Stage implements PXEBootRackAPI { //NOSONAR
        INITIAL(10) {
            public void process(PXEBootRackContext pctx) throws Exception {
                InitialTask task = new InitialTask();
                if (task.execute(pctx)) {
                    if (!pctx.isDone()) {
                        pctx.setCurrentStage(Stage.VALIDATE_NODE_SERVER);
                    }
                } else {
                    pctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                return InitialTask.describe();
            }
        },
        VALIDATE_NODE_SERVER(20) {
            public void process(PXEBootRackContext uctx) throws Exception {
                ValidateNodeServerTask task = new ValidateNodeServerTask();
                if (task.execute(uctx, true)) {
                    if (!uctx.isDone()) {
                        uctx.setCurrentStage(Stage.PXEBOOT);
                    } else {
                        uctx.setCurrentStage(Stage.ERROR);
                    }
                }
            }
            public Entity describe() {
                return ValidateNodeServerTask.describe();
            }
        },
        PXEBOOT(40) {
            public void process(PXEBootRackContext uctx) throws Exception {
                RackPXEBootTask task = new RackPXEBootTask();
                if (task.execute(uctx)) {
                    if (!uctx.isDone()) {
                        uctx.setCurrentStage(Stage.DONE);
                    } else {
                        uctx.setCurrentStage(Stage.ERROR);
                    }
                }
            }
            public Entity describe() {
                return RackPXEBootTask.describe();
            }
        },
        CANCEL_PENDING(50) {
            public void process(PXEBootRackContext pctx) throws Exception {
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
        DONE(60) {
            public void process(PXEBootRackContext pctx) throws Exception {
                DoneTask task = new DoneTask();
                task.execute(pctx);
                CleanupTask cleanuptask = new CleanupTask();
                cleanuptask.execute(pctx);
                MessagingManager.getInstance().send(MessagingManager.CATEGORY.remediate,
                    MessagingManager.TYPE.RACK, pctx.getTarget(),
                    pctx.describe(true, null),
                    pctx.getJobStateData().getOwner());
            }
            public Entity describe() {
                return DoneTask.describe();
            }
        },
        ERROR(70) {
            public void process(PXEBootRackContext pctx) throws Exception {
                ErrorTask task = new ErrorTask();
                task.execute(pctx);
                CleanupTask cleanuptask = new CleanupTask();
                cleanuptask.execute(pctx);
                MessagingManager.getInstance().send(MessagingManager.CATEGORY.remediate,
                    MessagingManager.TYPE.RACK, pctx.getTarget(),
                    pctx.describe(false, null),
                    pctx.getJobStateData().getOwner());
            }
            public Entity describe() {
                return null;
            }
        },
        CANCELLED(80) {
            public void process(PXEBootRackContext pctx) throws Exception {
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
