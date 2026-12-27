package com.ebay.cloud.reparo.jobs.healthstatus;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.tasks.AdminStatusTask;
import com.ebay.cloud.reparo.jobs.tasks.CancelPendingTask;
import com.ebay.cloud.reparo.jobs.tasks.CancelTask;
import com.ebay.cloud.reparo.jobs.tasks.CleanupTask;
import com.ebay.cloud.reparo.jobs.tasks.CreateComputeTask;
import com.ebay.cloud.reparo.jobs.tasks.CreateEnvironmentTask;
import com.ebay.cloud.reparo.jobs.tasks.CreateVMTask;
import com.ebay.cloud.reparo.jobs.tasks.DeleteComputeTask;
import com.ebay.cloud.reparo.jobs.tasks.DeleteEnvironmentTask;
import com.ebay.cloud.reparo.jobs.tasks.DoneTask;
import com.ebay.cloud.reparo.jobs.tasks.ErrorTask;
import com.ebay.cloud.reparo.jobs.tasks.HealthstatusTask;
import com.ebay.cloud.reparo.jobs.tasks.InitialTask;
import com.ebay.cloud.reparo.jobs.tasks.MarkMaintenanceTask;
import com.ebay.cloud.reparo.jobs.tasks.ValidateDiagnosticsTask;
import com.ebay.cloud.reparo.jobs.tasks.ValidateIAASJobTask;
import com.ebay.cloud.reparo.messaging.MessagingManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobStage;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.util.LOG;

/**
 * HealthStatus Context and State Machine
 */
public class HealthStatusContext extends JobContext
{
    public HealthStatusContext(final ExecutionContext ctx, final SchedulerManager scheduler)
        throws Exception {
        super(ctx, scheduler, "HealthStatus");
    }

    public void setCurrentStage(Stage healthStatusStage) {
        LOG.DEBUG(this, String.format("Job {%s} status is: {%s} nextStage is {%s}",
            getJobId(), getJobStatus(), healthStatusStage));
        m_context.getJobStateData().setJobStage(healthStatusStage.code());
    }

    public Stage getCurrentStage() {
        Stage healthStatusStage = Stage.lookup(m_context.getJobStateData().getJobStage());
        if (healthStatusStage == null)
            healthStatusStage = Stage.INITIAL;
        LOG.DEBUG(this, String.format("Job {%s} execution status {%s} stage {%s}",
            getJobId(), getJobStatus(), healthStatusStage));
        return healthStatusStage;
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
    ** HealthStatus State Machine
    */
    public interface HealthStatusAPI extends JobStage {
        // Process the task
        void process(HealthStatusContext hctx) throws Exception;
    }

    public enum Stage implements HealthStatusAPI { //NOSONAR
        INITIAL(10) {
            public void process(HealthStatusContext hctx) throws Exception {
                InitialTask task = new InitialTask();
                if (task.execute(hctx)) {
                    if (!hctx.isDone()) {
                        if (hctx.isMarkHealthy() && hctx.isBypassDiagnostics()) {
                            hctx.setCurrentStage(Stage.HEALTH_STATUS);
                        } else if (hctx.isMarkHealthy()) {
                            hctx.setCurrentStage(Stage.VALIDATE_DIAGNOSTIC);
                        } else if (hctx.hasNodeServer() && hctx.hasAdminStatus()) {
                            hctx.setCurrentStage(Stage.ADMINSTATUS);
                        } else {
                            hctx.setCurrentStage(Stage.MOVE_TO_ONPROBATION);
                        }                     
                    }
                } else {
                    hctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                Entity e = InitialTask.describe();
                DescribeUtils.addCondition(e, Stage.HEALTH_STATUS.toString(),
                    "Mark the asset healthy and bypass diagnostics (manual override).");
                DescribeUtils.addCondition(e, Stage.VALIDATE_DIAGNOSTIC.toString(),
                    "If marking the asset healthy, perform diagnostics (default).");
                DescribeUtils.addCondition(e, Stage.ADMINSTATUS.toString(),
                    "If marking down, change the adminstatus of the node server.");
                return e;
            }
        },
        VALIDATE_DIAGNOSTIC(20) {
            public void process(HealthStatusContext hctx) throws Exception {
                ValidateDiagnosticsTask task = new ValidateDiagnosticsTask();
                if (task.execute(hctx, true)) {
                    if (!hctx.isDone()) {
                        if ((hctx.isHadoop() || hctx.isCassini()) && hctx.hasNodeServer()) {
                            hctx.setCurrentStage(Stage.HEALTH_STATUS); 
                        } else if (hctx.isESXNodeServerWithCapcity()) {
                            hctx.delayJob(PaasContext.getIntProperty("job.health.delay", 300));
                            hctx.setCurrentStage(Stage.CREATE_VM);
                        } else if (hctx.hasNodeServer()) {
                            hctx.setCurrentStage(Stage.HEALTH_STATUS);  
                        } else {
                            hctx.setCurrentStage(Stage.MOVE_TO_ONPROBATION); 
                        }   
                    }
                } else {
                    hctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                return ValidateDiagnosticsTask.describe();
            }
        },
        ADMINSTATUS(30) {
            public void process(HealthStatusContext hctx) throws Exception {
                AdminStatusTask task = new AdminStatusTask();
                if (task.execute(hctx)) {
                    if (!hctx.isDone()) {
                        hctx.setCurrentStage(Stage.MOVE_TO_ONPROBATION);
                    }
                } else {
                    hctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                return AdminStatusTask.describe();
            }
        },
        MOVE_TO_ONPROBATION(40) {
            public void process(HealthStatusContext hctx) throws Exception {
                HealthstatusTask task = new HealthstatusTask();
                if (task.execute(hctx, true)) {
                    if (!hctx.isDone()) {
                       if (hctx.isBypassDiagnostics() || 
                            !hctx.isMarkHealthy()) {
                            hctx.setCurrentStage(Stage.HEALTH_STATUS);                            
                        } else if (hctx.isESXNodeServerWithCapcity()) {
                            hctx.delayJob(PaasContext.getIntProperty("job.health.delay", 300));
                            hctx.setCurrentStage(Stage.CREATE_VM);
                        } else if (hctx.hasNodeServer()) {
                            hctx.setCurrentStage(Stage.HEALTH_STATUS);  
                        } else {
                            hctx.delayJob(PaasContext.getIntProperty("job.health.delay", 300));
                            hctx.setCurrentStage(Stage.CREATE_ENVIRONMENT);
                        } 
                    }
                } else {
                    hctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                Entity e = HealthstatusTask.describe();
                DescribeUtils.noteDelay(e, PaasContext.getIntProperty("job.health.delay", 300));
                DescribeUtils.addCondition(e, Stage.CREATE_VM.toString(),
                    "If this is an ESX node server with capacity, test create/delete VM.");
                DescribeUtils.addCondition(e, Stage.CREATE_ENVIRONMENT.toString(),
                    "No node server on server, create/delete a test compute.");
                return e;
            }
        },
        CREATE_ENVIRONMENT(50) {
            public void process(HealthStatusContext hctx) throws Exception {
                CreateEnvironmentTask task = new CreateEnvironmentTask();
                if (task.execute(hctx)) {
                    if (!hctx.isDone()) {
                        hctx.setCurrentStage(CREATE_TEST_COMPUTE);
                    }
                } else {
                    hctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                return CreateEnvironmentTask.describe();
            }
        },
        CREATE_TEST_COMPUTE(70) {
            public void process(HealthStatusContext hctx) throws Exception {
                CreateComputeTask task = new CreateComputeTask();
                if (task.execute(hctx)) {
                    if (!hctx.isDone()) {
                        hctx.delayJob(PaasContext.getIntProperty("job.compute.delay", 300));
                        hctx.setCurrentStage(VALIDATE_CREATE_TEST_COMPUTE);
                    }
                } else {
                    hctx.setCurrentStage(Stage.ERROR_DELETE_ENVIRONMENT);
                }
            }
            public Entity describe() {
                Entity e = CreateComputeTask.describe();
                DescribeUtils.noteDelay(e, PaasContext.getIntProperty("job.compute.delay", 300));
                return e;
            }
        },
        VALIDATE_CREATE_TEST_COMPUTE(80) {
            public void process(HealthStatusContext hctx) throws Exception {
                ValidateIAASJobTask task = new ValidateIAASJobTask();
                JobConstants.TASKSTATUS status = task.execute(hctx);
                switch (status) {
                    case COMPLETED:
                        if (!hctx.isDone()) {
                            hctx.delayJob(PaasContext.getIntProperty("job.compute.delay", 300));
                            hctx.setCurrentStage(Stage.DELETE_TEST_COMPUTE);
                        }
                        break;
                    case ERROR: case TIMEOUT:
                        if (!hctx.isDone()) {
                            hctx.setCurrentStage(Stage.ERROR_DELETE_ENVIRONMENT);
                        }
                        break;
                    case CANCELLED:
                        if (!hctx.isDone()) {
                            hctx.setCurrentStage(Stage.CANCELLED);
                        }
                        break;
                    default: {
                        if (!hctx.isDone()) {
                            hctx.setCurrentStage(Stage.VALIDATE_CREATE_TEST_COMPUTE);
                        }
                        break;
                    }
                }
            }
            public Entity describe() {
                Entity e = ValidateIAASJobTask.describe();
                DescribeUtils.noteDelay(e, PaasContext.getIntProperty("job.compute.delay", 300));
                return e;
            }
        },
        DELETE_TEST_COMPUTE(90) {
            public void process(HealthStatusContext hctx) throws Exception {
                DeleteComputeTask task = new DeleteComputeTask();
                if (task.execute(hctx)) {
                    if (!hctx.isDone()) {
                        hctx.delayJob(PaasContext.getIntProperty("job.deletecompute.delay", 120));
                        hctx.setCurrentStage(VALIDATE_DELETE_TEST_COMPUTE);
                    }
                } else {
                    hctx.setCurrentStage(Stage.ERROR_DELETE_ENVIRONMENT);
                }
            }
            public Entity describe() {
                Entity e = DeleteComputeTask.describe();
                DescribeUtils.noteDelay(e, PaasContext.getIntProperty("job.deletecompute.delay", 120));
                return e;
            }
        },
        VALIDATE_DELETE_TEST_COMPUTE(100) {
            public void process(HealthStatusContext hctx) throws Exception {
                ValidateIAASJobTask task = new ValidateIAASJobTask();
                JobConstants.TASKSTATUS status = task.execute(hctx);
                switch (status) {
                    case COMPLETED:
                        if (!hctx.isDone()) {
                            hctx.setCurrentStage(Stage.DELETE_ENVIRONMENT);
                        }
                        break;
                    case ERROR: case TIMEOUT:
                        if (!hctx.isDone()) {
                            hctx.setCurrentStage(Stage.ERROR_DELETE_ENVIRONMENT);
                        }
                        break;
                    case CANCELLED:
                        if (!hctx.isDone()) {
                            hctx.setCurrentStage(Stage.CANCELLED);
                        }
                        break;
                    default: {
                        if (!hctx.isDone()) {
                            hctx.setCurrentStage(Stage.VALIDATE_DELETE_TEST_COMPUTE);
                        }
                        break;
                    }
                }
            }
            public Entity describe() {
                return ValidateIAASJobTask.describe();
            }
        },
        DELETE_ENVIRONMENT(110) {
            public void process(HealthStatusContext hctx) throws Exception {
                DeleteEnvironmentTask task = new DeleteEnvironmentTask();
                if (task.execute(hctx, false)) {
                    if (!hctx.isDone()) {
                        if (!hctx.isDone()) {
                            hctx.setCurrentStage(Stage.HEALTH_STATUS);
                        }
                    }
                } else {
                    hctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                return DeleteEnvironmentTask.describe();
            }
        },
        ERROR_DELETE_ENVIRONMENT(120) {
            public void process(HealthStatusContext hctx) throws Exception {
                DeleteEnvironmentTask task = new DeleteEnvironmentTask();
                task.execute(hctx, true);
                hctx.setCurrentStage(Stage.ERROR);
            }
            public Entity describe() {
                return null;
            }
        },
        CREATE_VM(130) {
            public void process(HealthStatusContext hctx) throws Exception {
                CreateVMTask task = new CreateVMTask();
                if (task.execute(hctx)) {
                    if (!hctx.isDone()) {
                        hctx.delayJob(PaasContext.getIntProperty("job.compute.delay", 300));
                        hctx.setCurrentStage(Stage.VALIDATE_CREATE_VM);
                    }
                } else {
                    hctx.setCurrentStage(Stage.ERROR_MOVE_TO_MAINTENANCE);
                }
            }
            public Entity describe() {
                Entity e = CreateVMTask.describe();
                DescribeUtils.noteDelay(e, PaasContext.getIntProperty("job.compute.delay", 300));
                return e;
            }
        },
        VALIDATE_CREATE_VM(140) {
            public void process(HealthStatusContext hctx) throws Exception {
                ValidateIAASJobTask task = new ValidateIAASJobTask();
                JobConstants.TASKSTATUS status = task.execute(hctx);
                switch (status) {
                    case COMPLETED:
                        if (!hctx.isDone()) {
                            hctx.delayJob(PaasContext.getIntProperty("job.compute.delay", 300));
                            hctx.setCurrentStage(Stage.DELETE_VM);
                        }
                        break;
                    case TIMEOUT:
                        if (!hctx.isDone()) {
                            hctx.setCurrentStage(Stage.HEALTH_STATUS);
                        }
                        break;
                    case ERROR:
                        if (!hctx.isDone()) {
                            hctx.setCurrentStage(Stage.ERROR_MOVE_TO_MAINTENANCE);
                        }
                        break;
                    case CANCELLED:
                        if (!hctx.isDone()) {
                            hctx.setCurrentStage(Stage.CANCELLED);
                        }
                        break;
                    default: {
                        if (!hctx.isDone()) {
                            hctx.setCurrentStage(Stage.VALIDATE_CREATE_VM);
                        }
                        break;
                    }
                }
            }
            public Entity describe() {
                Entity e = ValidateIAASJobTask.describe();
                DescribeUtils.noteDelay(e, PaasContext.getIntProperty("job.compute.delay", 300));
                return e;
            }
        },
        DELETE_VM(150) {
            public void process(HealthStatusContext hctx) throws Exception {
                DeleteComputeTask task = new DeleteComputeTask();
                if (task.execute(hctx)) {
                    if (!hctx.isDone()) {
                        hctx.delayJob(PaasContext.getIntProperty("job.deletecompute.delay", 120));
                        hctx.setCurrentStage(Stage.VALIDATE_DELETE_VM);
                    }
                } else {
                    hctx.setCurrentStage(Stage.ERROR_MOVE_TO_MAINTENANCE);
                }
            }
            public Entity describe() {
                Entity e = DeleteComputeTask.describe();
                DescribeUtils.noteDelay(e, PaasContext.getIntProperty("job.compute.delay", 300));
                return e;
            }
        },  
        VALIDATE_DELETE_VM(160) {
            public void process(HealthStatusContext hctx) throws Exception {
                ValidateIAASJobTask task = new ValidateIAASJobTask();
                JobConstants.TASKSTATUS status = task.execute(hctx);
                switch (status) {
                    case COMPLETED:
                        if (!hctx.isDone()) {
                            hctx.setCurrentStage(Stage.HEALTH_STATUS);
                        }
                        break;
                    case TIMEOUT:
                        if (!hctx.isDone()) {
                            hctx.setCurrentStage(Stage.HEALTH_STATUS);
                        }
                        break;
                    case ERROR:
                        if (!hctx.isDone()) {
                            hctx.setCurrentStage(Stage.ERROR_MOVE_TO_MAINTENANCE);
                        }
                        break;
                    case CANCELLED:
                        if (!hctx.isDone()) {
                            hctx.setCurrentStage(Stage.CANCELLED);
                        }
                        break;
                    default: {
                        if (!hctx.isDone()) {
                            hctx.setCurrentStage(Stage.VALIDATE_DELETE_VM);
                        }
                        break;
                    }
                }
            }
            public Entity describe() {
                return ValidateIAASJobTask.describe();
            }
        },
        HEALTH_STATUS(163) {
            public void process(HealthStatusContext hctx) throws Exception {
                HealthstatusTask task = new HealthstatusTask();
                if (task.execute(hctx, false)) {
                    if (!hctx.isDone()) {
                        hctx.setCurrentStage(Stage.DONE);
                    }
                } else {
                    hctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                Entity e = HealthstatusTask.describe();
                return e;
            }
        },
        ERROR_MOVE_TO_MAINTENANCE(165) {
            public void process(HealthStatusContext hctx) throws Exception {
                MarkMaintenanceTask task = new MarkMaintenanceTask();
                task.execute(hctx, true);
                hctx.setCurrentStage(Stage.ERROR);
            }
            public Entity describe() {
                return null;
            }
        },
        CANCEL_PENDING(170) {
            public void process(HealthStatusContext hctx) throws Exception {
                CancelPendingTask task = new CancelPendingTask();
                JobConstants.TASKSTATUS status = task.execute(hctx);
                switch (status) {
                    case CANCELLED:
                        hctx.setCurrentStage(Stage.CANCELLED);
                        break;
                    case ERROR:
                    case TIMEOUT: 
                        hctx.setCurrentStage(Stage.ERROR);
                        break;
                    case COMPLETED:
                        // Cancel came too late, job completed
                        hctx.setCurrentStage(Stage.DONE);
                    default:
                        if (!hctx.isDone()) {
                            hctx.setCurrentStage(Stage.CANCEL_PENDING);
                        }
                        break;
                }
            }
            public Entity describe() {
                return null;
            }
        },
        DONE(180) {
            public void process(HealthStatusContext hctx) throws Exception {
                DoneTask task = new DoneTask();
                task.execute(hctx);
                CleanupTask cleanuptask = new CleanupTask();
                cleanuptask.execute(hctx);
                MessagingManager.getInstance().send(MessagingManager.CATEGORY.remediate,
                    MessagingManager.TYPE.ASSET, hctx.getTarget(),
                    hctx.describe(true, null),
                    hctx.getJobStateData().getOwner());
            }
            public Entity describe() {
                return DoneTask.describe();
            }
        },
        ERROR(190) {
            public void process(HealthStatusContext hctx) throws Exception {
                ErrorTask task = new ErrorTask();
                task.execute(hctx);
                CleanupTask cleanuptask = new CleanupTask();
                cleanuptask.execute(hctx);
                MessagingManager.getInstance().send(MessagingManager.CATEGORY.remediate,
                    MessagingManager.TYPE.ASSET, hctx.getTarget(),
                    hctx.describe(false, null),
                    hctx.getJobStateData().getOwner());
            }
            public Entity describe() {
                return null;
            }
        },
        CANCELLED(200) {
            public void process(HealthStatusContext hctx) throws Exception {
                CancelTask task = new CancelTask();
                task.execute(hctx);
                CleanupTask cleanuptask = new CleanupTask();
                cleanuptask.execute(hctx);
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
