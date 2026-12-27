package com.ebay.cloud.reparo.jobs.instanceoperation;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.bootstrap.BootstrapContext;
import com.ebay.cloud.reparo.jobs.bootstrap.BootstrapContext.Stage;
import com.ebay.cloud.reparo.jobs.tasks.CancelPendingTask;
import com.ebay.cloud.reparo.jobs.tasks.CancelTask;
import com.ebay.cloud.reparo.jobs.tasks.CleanupTask;
import com.ebay.cloud.reparo.jobs.tasks.DoneTask;
import com.ebay.cloud.reparo.jobs.tasks.ErrorTask;
import com.ebay.cloud.reparo.jobs.tasks.InitialTask;
import com.ebay.cloud.reparo.jobs.tasks.InstanceOperationTask;
import com.ebay.cloud.reparo.jobs.tasks.ValidateIAASJobTask;
import com.ebay.cloud.reparo.jobs.tasks.ValidateServerPingTask;
import com.ebay.cloud.reparo.messaging.MessagingManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobStage;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.util.LOG;

/**
 * ResetInstance Context and State Machine
 */
public class InstanceOperationContext extends JobContext
{
    public InstanceOperationContext(final ExecutionContext ctx, final SchedulerManager scheduler)
        throws Exception {
        super(ctx, scheduler, "ResetInstance");
    }

    public void setCurrentStage(Stage instanceOpeartionStage) {
        LOG.DEBUG(this, String.format("Job {%s} status is: {%s} nextStage is {%s}",
            getJobId(), getJobStatus(), instanceOpeartionStage));
        m_context.getJobStateData().setJobStage(instanceOpeartionStage.code());
    }

    public Stage getCurrentStage() {
        Stage instanceOpeartionStage = Stage.lookup(m_context.getJobStateData().getJobStage());
        if (instanceOpeartionStage == null)
            instanceOpeartionStage = Stage.INITIAL;
        LOG.DEBUG(this, String.format("Job {%s} execution status {%s} stage {%s}",
            getJobId(), getJobStatus(), instanceOpeartionStage));
        return instanceOpeartionStage;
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
    ** InstanceOperation State Machine
    */
    public interface InstanceOperationAPI extends JobStage {
        // Process the task
        void process(InstanceOperationContext rctx) throws Exception;
    }

    public enum Stage implements InstanceOperationAPI { //NOSONAR
        INITIAL(10) {
            public void process(InstanceOperationContext rctx) throws Exception {
                InitialTask task = new InitialTask();
                if (task.execute(rctx)) {
                    if (!rctx.isDone()) {
                        rctx.setCurrentStage(Stage.INSTANCE_OPERATION);
                    }
                } else {
                    rctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                return InitialTask.describe();
            }
        },
        INSTANCE_OPERATION(20) {
            public void process(InstanceOperationContext rctx) throws Exception {
                InstanceOperationTask task = new InstanceOperationTask();
                if (task.execute(rctx)) {
                    if (!rctx.isDone()) {
                        rctx.setCurrentStage(Stage.VALIDATE_INSTANCE_OPERATION);
                    }
                } else {
                    rctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                Entity e = InstanceOperationTask.describe();
                DescribeUtils.noteDelay(e, PaasContext.getIntProperty("job.healthy.delay", 300));
                return e;
            }
        },
        VALIDATE_INSTANCE_OPERATION(25) {
            public void process(InstanceOperationContext rctx) throws Exception {
                ValidateIAASJobTask task = new ValidateIAASJobTask();
                JobConstants.TASKSTATUS status = task.execute(rctx);
                if (!rctx.isDone()) {
                    switch (status) {
                        case COMPLETED:
                        	rctx.delayJob(PaasContext.getIntProperty("job.instanceoperation.delay", 300));
                        	rctx.setCurrentStage(Stage.VALIDATE_SERVER_PING);
                            break;
                        case ERROR: case TIMEOUT:
                        	rctx.setCurrentStage(Stage.ERROR);
                            break;
                        case CANCELLED:
                        	rctx.setCurrentStage(Stage.CANCELLED);
                            break;
                        default:
                        	rctx.setCurrentStage(Stage.VALIDATE_INSTANCE_OPERATION);
                            break;
                    }
                }
            }
            public Entity describe() {
                return ValidateIAASJobTask.describe();
            }
        },
       VALIDATE_SERVER_PING(30) {
            public void process(InstanceOperationContext rctx) throws Exception {
                ValidateServerPingTask task = new ValidateServerPingTask();
                if (task.execute(rctx, FaultReport.FAULT.IAAS)) {
                    if (!rctx.isDone()) {
                        rctx.setCurrentStage(Stage.DONE);
                    }
                } else {
                    rctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                return ValidateServerPingTask.describe();
            }
        },
        CANCEL_PENDING(40) {
            public void process(InstanceOperationContext rctx) throws Exception {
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
        DONE(50) {
            public void process(InstanceOperationContext rctx) throws Exception {
                DoneTask task = new DoneTask();
                task.execute(rctx);
                CleanupTask cleanuptask = new CleanupTask();
                cleanuptask.execute(rctx);
                if (JobConstants.TYPE_ASSET.equals(rctx.getType())) {
                    MessagingManager.getInstance().send(MessagingManager.CATEGORY.remediate,
                        MessagingManager.TYPE.SERVER, rctx.getTarget(),
                        rctx.describe(true, new String[]{JobConstants.INSTANCE_ACTION}),
                        rctx.getJobStateData().getOwner());
                }
            }
            public Entity describe() {
                return DoneTask.describe();
            }
        },
        ERROR(60) {
            public void process(InstanceOperationContext rctx) throws Exception {
                ErrorTask task = new ErrorTask();
                task.execute(rctx);
                CleanupTask cleanuptask = new CleanupTask();
                cleanuptask.execute(rctx);
                if (JobConstants.TYPE_ASSET.equals(rctx.getType())) {
                    MessagingManager.getInstance().send(MessagingManager.CATEGORY.remediate,
                        MessagingManager.TYPE.SERVER, rctx.getTarget(),
                        rctx.describe(false, new String[]{JobConstants.INSTANCE_ACTION}),
                        rctx.getJobStateData().getOwner());
                }
            }
            public Entity describe() {
                return null;
            }
        },
        CANCELLED(70) {
            public void process(InstanceOperationContext rctx) throws Exception {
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
