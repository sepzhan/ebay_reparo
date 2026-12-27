package com.ebay.cloud.reparo.jobs.reimage;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.tasks.AdminStatusTask;
import com.ebay.cloud.reparo.jobs.tasks.CancelPendingTask;
import com.ebay.cloud.reparo.jobs.tasks.CancelTask;
import com.ebay.cloud.reparo.jobs.tasks.CleanupTask;
import com.ebay.cloud.reparo.jobs.tasks.DoneTask;
import com.ebay.cloud.reparo.jobs.tasks.ErrorTask;
import com.ebay.cloud.reparo.jobs.tasks.InitialTask;
import com.ebay.cloud.reparo.jobs.tasks.ReimageServerTask;
import com.ebay.cloud.reparo.jobs.tasks.ValidateIAASJobTask;
import com.ebay.cloud.reparo.messaging.MessagingManager;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobStage;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.util.LOG;

public class ReimageServerContext extends JobContext {

    public ReimageServerContext(ExecutionContext ctx, SchedulerManager scheduler) throws Exception {
        super(ctx, scheduler, "ReimageServer");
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

    /**
     * Reimage Server State Machine
     */
    public interface ReimageServerAPI extends JobStage {
        // Process the task
        void process(ReimageServerContext rctx) throws Exception;
    }

    public enum Stage implements ReimageServerAPI { //NOSONAR
        INITIAL(10) {
            public void process(ReimageServerContext rctx) throws Exception {
                InitialTask task = new InitialTask();
                if (task.execute(rctx)) {
                    if (!rctx.isDone()) {
                        rctx.setCurrentStage(Stage.REIMAGE_SERVER);                  
                    }
                } else {
                    rctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                return InitialTask.describe();
            }
        },
        REIMAGE_SERVER(20) {
            public void process(ReimageServerContext rctx) throws Exception {
                ReimageServerTask task = new ReimageServerTask();
                if (task.execute(rctx)) {
                    if (!rctx.isDone()) {
                        rctx.setCurrentStage(VALIDATE_REIMAGE_SERVER);
                    }
                } else {
                    rctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                return ReimageServerTask.describe();
            }
        },
        VALIDATE_REIMAGE_SERVER(30) {
            public void process(ReimageServerContext rctx) throws Exception {
                ValidateIAASJobTask task = new ValidateIAASJobTask();
                JobConstants.TASKSTATUS status = task.execute(rctx);
                switch (status) {
                    case COMPLETED:
                        if (!rctx.isDone()) {
                            rctx.setCurrentStage(Stage.ADMIN_STATUS);
                        }
                        break;
                    case ERROR: case TIMEOUT:
                        if (!rctx.isDone()) {
                            rctx.setCurrentStage(Stage.ERROR);
                        }
                        break;
                    case CANCELLED:
                        if (!rctx.isDone()) {
                            rctx.setCurrentStage(Stage.CANCELLED);
                        }
                        break;
                    default: {
                        if (!rctx.isDone()) {
                            rctx.setCurrentStage(Stage.VALIDATE_REIMAGE_SERVER);
                        }
                        break;
                    }
                }
            }
            public Entity describe() {
                return ValidateIAASJobTask.describe();
            }
        },  
        ADMIN_STATUS(40) {
            public void process(ReimageServerContext rctx) throws Exception {
                AdminStatusTask task = new AdminStatusTask();
                if (task.execute(rctx)) {
                    if (!rctx.isDone()) {
                        rctx.setCurrentStage(DONE);
                    }
                } else {
                    rctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                return AdminStatusTask.describe();
            }
        },
        CANCEL_PENDING(140) {
            public void process(ReimageServerContext rctx) throws Exception {
                CancelPendingTask task = new CancelPendingTask();
                JobConstants.TASKSTATUS status = task.execute(rctx);
                switch (status) {
                    case CANCELLED:
                        rctx.setCurrentStage(Stage.CANCELLED);
                        break;
                    case ERROR:
                    case TIMEOUT: 
                        rctx.setCurrentStage(Stage.ERROR);
                        break;
                    case COMPLETED:
                        // Cancel came too late, job completed
                        rctx.setCurrentStage(Stage.DONE);
                    default:
                        if (!rctx.isDone()) {
                            rctx.setCurrentStage(Stage.CANCEL_PENDING);
                        }
                        break;
                }
            }
            public Entity describe() {
                return null;
            }
        },
        DONE(160) {
            public void process(ReimageServerContext rctx) throws Exception {
                DoneTask task = new DoneTask();
                task.execute(rctx);
                CleanupTask cleanuptask = new CleanupTask();
                cleanuptask.execute(rctx);
                MessagingManager.getInstance().send(MessagingManager.CATEGORY.remediate,
                    MessagingManager.TYPE.SERVER, rctx.getNodeServer(),
                    rctx.describe(true, new String[]{JobConstants.OSPROFILE,JobConstants.VERSION}),
                    rctx.getJobStateData().getOwner());
            }
            public Entity describe() {
                return DoneTask.describe();
            }
        },
        ERROR(180) {
            public void process(ReimageServerContext rctx) throws Exception {
                ErrorTask task = new ErrorTask();
                task.execute(rctx);
                CleanupTask cleanuptask = new CleanupTask();
                cleanuptask.execute(rctx);
                MessagingManager.getInstance().send(MessagingManager.CATEGORY.remediate,
                    MessagingManager.TYPE.SERVER, rctx.getNodeServer(),
                    rctx.describe(false, new String[]{JobConstants.OSPROFILE,JobConstants.VERSION}),
                    rctx.getJobStateData().getOwner());
            }
            public Entity describe() {
                return null;
            }
        },
        CANCELLED(200) {
            public void process(ReimageServerContext rctx) throws Exception {
                CancelTask task = new CancelTask();
                task.execute(rctx);
                CleanupTask cleanuptask = new CleanupTask();
                cleanuptask.execute(rctx);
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
