package com.ebay.cloud.reparo.jobs.healthstatus;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import net.sf.json.JSONObject;
import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.tasks.CancelPendingTask;
import com.ebay.cloud.reparo.jobs.tasks.CancelTask;
import com.ebay.cloud.reparo.jobs.tasks.ChangestatusTask;
import com.ebay.cloud.reparo.jobs.tasks.ChangestatusVMTask;
import com.ebay.cloud.reparo.jobs.tasks.CleanupTask;
import com.ebay.cloud.reparo.jobs.tasks.DoneTask;
import com.ebay.cloud.reparo.jobs.tasks.ErrorTask;
import com.ebay.cloud.reparo.jobs.tasks.InitialTask;
import com.ebay.cloud.reparo.messaging.MessagingManager;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobStage;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.util.LOG;

/**
 * ChangeStatus Context and State Machine
 */
public class ChangeStatusContext extends JobContext
{
    public ChangeStatusContext(final ExecutionContext ctx, final SchedulerManager scheduler)
        throws Exception {
        super(ctx, scheduler, "ChangeStatus");
    }

    public void setCurrentStage(Stage changeStatusStage) {
        LOG.DEBUG(this, String.format("Job {%s} status is: {%s} nextStage is {%s}",
            getJobId(), getJobStatus(), changeStatusStage));
        m_context.getJobStateData().setJobStage(changeStatusStage.code());
    }

    public Stage getCurrentStage() {
        Stage changeStatusStage = Stage.lookup(m_context.getJobStateData().getJobStage());
        if (changeStatusStage == null)
            changeStatusStage = Stage.INITIAL;
        LOG.DEBUG(this, String.format("Job {%s} execution status {%s} stage {%s}",
            getJobId(), getJobStatus(), changeStatusStage));
        return changeStatusStage;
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
    ** ChangeStatus State Machine
    */
    public interface ChangeStatusAPI extends JobStage {
        // Process the task
        void process(ChangeStatusContext cctx) throws Exception;
    }

    public enum Stage implements ChangeStatusAPI { //NOSONAR
        INITIAL(10) {
            public void process(ChangeStatusContext cctx) throws Exception {
                InitialTask task = new InitialTask();
                if (task.execute(cctx)) {
                    if (!cctx.isDone()) {
                        cctx.setCurrentStage(Stage.CHANGESTATUS);
                    }
                } else {
                    cctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                return InitialTask.describe();
            }
        },
        CHANGESTATUS(20) {
            public void process(ChangeStatusContext cctx) throws Exception {
                ChangestatusTask task = new ChangestatusTask();
                if (task.execute(cctx)) {
                    if (!cctx.isDone()) {
                        if (cctx.isVMSacheck()) {
                            cctx.setCurrentStage(Stage.VMSACHECK);
                        } else {
                            cctx.setCurrentStage(Stage.DONE);
                        }
                    }
                } else {
                    cctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                return ChangestatusTask.describe();
            }
        },
        VMSACHECK(25) {
            public void process(ChangeStatusContext cctx) throws Exception {
                ChangestatusVMTask task = new ChangestatusVMTask();
                if (task.execute(cctx)) {
                    if (!cctx.isDone()) {
                        cctx.setCurrentStage(Stage.DONE);
                    }
                } else {
                    cctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                return ChangestatusVMTask.describe();
            }
        },
        CANCEL_PENDING(30) {
            public void process(ChangeStatusContext cctx) throws Exception {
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
            public void process(ChangeStatusContext cctx) throws Exception {
                DoneTask task = new DoneTask();
                task.execute(cctx);
                CleanupTask cleanuptask = new CleanupTask();
                cleanuptask.execute(cctx);
                MessagingManager.getInstance().send(MessagingManager.CATEGORY.remediate,
                    MessagingManager.TYPE.ASSET, cctx.getTarget(),
                    cctx.describe(true, new String[] {JobConstants.HEALTHSTATUS,JobConstants.ADMINSTATUS,JobConstants.ASSETSTATUS}),
                    cctx.getJobStateData().getOwner());
            }
            public Entity describe() {
                return DoneTask.describe();
            }
        },
        ERROR(50) {
            public void process(ChangeStatusContext cctx) throws Exception {
                ErrorTask task = new ErrorTask();
                task.execute(cctx);
                CleanupTask cleanuptask = new CleanupTask();
                cleanuptask.execute(cctx);
                MessagingManager.getInstance().send(MessagingManager.CATEGORY.remediate,
                    MessagingManager.TYPE.ASSET, cctx.getTarget(),
                    cctx.describe(false, new String[] {JobConstants.HEALTHSTATUS,JobConstants.ADMINSTATUS,JobConstants.ASSETSTATUS}),
                    cctx.getJobStateData().getOwner());
            }
            public Entity describe() {
                return null;
            }
        },
        CANCELLED(60) {
            public void process(ChangeStatusContext cctx) throws Exception {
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
