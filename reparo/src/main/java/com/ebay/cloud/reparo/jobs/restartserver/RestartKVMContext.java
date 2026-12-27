package com.ebay.cloud.reparo.jobs.restartserver;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.restartserver.RestartServerContext.Stage;
import com.ebay.cloud.reparo.jobs.tasks.CancelPendingTask;
import com.ebay.cloud.reparo.jobs.tasks.CancelTask;
import com.ebay.cloud.reparo.jobs.tasks.CleanupTask;
import com.ebay.cloud.reparo.jobs.tasks.DoneTask;
import com.ebay.cloud.reparo.jobs.tasks.ErrorTask;
import com.ebay.cloud.reparo.jobs.tasks.InitialTask;
import com.ebay.cloud.reparo.jobs.tasks.RestartKVMTask;
import com.ebay.cloud.reparo.jobs.tasks.ValidateServerPingTask;
import com.ebay.cloud.reparo.messaging.MessagingManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobStage;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.util.LOG;

/**
 * RestartKVM Context and State Machine
 */
public class RestartKVMContext extends JobContext
{
    public RestartKVMContext(final ExecutionContext ctx, final SchedulerManager scheduler)
        throws Exception {
        super(ctx, scheduler, "RestartKVM");
    }

    public void setCurrentStage(Stage RestartKVMStage) {
        LOG.DEBUG(this, String.format("Job {%s} status is: {%s} nextStage is {%s}",
            getJobId(), getJobStatus(), RestartKVMStage));
        m_context.getJobStateData().setJobStage(RestartKVMStage.code());
    }

    public Stage getCurrentStage() {
        Stage RestartKVMStage = Stage.lookup(m_context.getJobStateData().getJobStage());
        if (RestartKVMStage == null) {
            RestartKVMStage = Stage.INITIAL;
        }
        LOG.DEBUG(this, String.format("Job {%s} execution status {%s} stage {%s}",
            getJobId(), getJobStatus(), RestartKVMStage));
        return RestartKVMStage;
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
    ** RestartKVM State Machine
    */
    public interface RestartKVMAPI extends JobStage {
        // Process the task
        void process(RestartKVMContext xctx) throws Exception;
    }

    public enum Stage implements RestartKVMAPI { //NOSONAR
        INITIAL(10) {
            public void process(RestartKVMContext xctx) throws Exception {
                InitialTask task = new InitialTask();
                if (task.execute(xctx)) {
                    if (!xctx.isDone()) {
                        xctx.setCurrentStage(Stage.RESTART_KVM);
                    }
                } else {
                    xctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                return InitialTask.describe();
            }
        },
        RESTART_KVM(20) {
            public void process(RestartKVMContext xctx) throws Exception {
                RestartKVMTask task = new RestartKVMTask();
                if (task.execute(xctx)) {
                    if (!xctx.isDone()) {
                    	xctx.delayJob(PaasContext.getIntProperty("job.restart.delay", 300));
                        xctx.setCurrentStage(Stage.VALIDATE_SERVER_PING);
                    }
                } else {
                    xctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                Entity e = RestartKVMTask.describe();
                DescribeUtils.noteDelay(e, PaasContext.getIntProperty("job.restart.delay", 300));
                return e;
            }
        },
        VALIDATE_SERVER_PING(30) {
            public void process(RestartKVMContext xctx) throws Exception {
                ValidateServerPingTask task = new ValidateServerPingTask();
                if (task.execute(xctx, FaultReport.FAULT.NOVA)) {
                    if (!xctx.isDone()) {
                        xctx.setCurrentStage(Stage.DONE);
                    }
                } else {
                    xctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
            	return ValidateServerPingTask.describe();
            }
        },
        CANCEL_PENDING(40) {
            public void process(RestartKVMContext xctx) throws Exception {
                CancelPendingTask task = new CancelPendingTask();
                JobConstants.TASKSTATUS status = task.execute(xctx);
                switch (status) {
                    case CANCELLED:
                        xctx.setCurrentStage(Stage.CANCELLED);
                        break;
                    case ERROR:
                    case TIMEOUT: 
                        xctx.setCurrentStage(Stage.ERROR);
                        break;
                    case COMPLETED:
                        // Cancel came too late, job completed
                        xctx.setCurrentStage(Stage.DONE);
                    default:
                        if (!xctx.isDone()) {
                            xctx.setCurrentStage(Stage.CANCEL_PENDING);
                        }
                        break;
                }
            }
            public Entity describe() {
                return null;
            }
        },
        DONE(50) {
            public void process(RestartKVMContext xctx) throws Exception {
                DoneTask task = new DoneTask();
                task.execute(xctx);
                CleanupTask cleanuptask = new CleanupTask();
                cleanuptask.execute(xctx);
                if (xctx.hasNodeServer()) {
                    MessagingManager.getInstance().send(MessagingManager.CATEGORY.remediate,
                        MessagingManager.TYPE.SERVER, xctx.getNodeServer(),
                        xctx.describe(true, null),
                        xctx.getJobStateData().getOwner());
                }
            }
            public Entity describe() {
                return DoneTask.describe();
            }
        },
        ERROR(60) {
            public void process(RestartKVMContext xctx) throws Exception {
                ErrorTask task = new ErrorTask();
                task.execute(xctx);
                CleanupTask cleanuptask = new CleanupTask();
                cleanuptask.execute(xctx);
                if (xctx.hasNodeServer()) {
                    MessagingManager.getInstance().send(MessagingManager.CATEGORY.remediate,
                        MessagingManager.TYPE.SERVER, xctx.getNodeServer(),
                        xctx.describe(false, null),
                        xctx.getJobStateData().getOwner());
                }
            }
            public Entity describe() {
                return null;
            }
        },
        CANCELLED(70) {
            public void process(RestartKVMContext xctx) throws Exception {
                CancelTask task = new CancelTask();
                task.execute(xctx);
                CleanupTask cleanuptask = new CleanupTask();
                cleanuptask.execute(xctx);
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
