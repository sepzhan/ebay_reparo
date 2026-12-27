package com.ebay.cloud.reparo.jobs.reset;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;

import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.healthstatus.HealthStatusContext;
import com.ebay.cloud.reparo.jobs.healthstatus.HealthStatusContext.Stage;
import com.ebay.cloud.reparo.jobs.tasks.CancelPendingTask;
import com.ebay.cloud.reparo.jobs.tasks.CancelTask;
import com.ebay.cloud.reparo.jobs.tasks.CleanupTask;
import com.ebay.cloud.reparo.jobs.tasks.CreateComputeTask;
import com.ebay.cloud.reparo.jobs.tasks.CreateEnvironmentTask;
import com.ebay.cloud.reparo.jobs.tasks.DeleteComputeTask;
import com.ebay.cloud.reparo.jobs.tasks.DeleteEnvironmentTask;
import com.ebay.cloud.reparo.jobs.tasks.DoneTask;
import com.ebay.cloud.reparo.jobs.tasks.ErrorTask;
import com.ebay.cloud.reparo.jobs.tasks.HealthstatusTask;
import com.ebay.cloud.reparo.jobs.tasks.InitialTask;
import com.ebay.cloud.reparo.jobs.tasks.MarkMaintenanceTask;
import com.ebay.cloud.reparo.jobs.tasks.PXEResetTask;
import com.ebay.cloud.reparo.jobs.tasks.RollbackComputeTask;
import com.ebay.cloud.reparo.jobs.tasks.ValidateDiagnosticsTask;
import com.ebay.cloud.reparo.jobs.tasks.ValidateIAASJobTask;
import com.ebay.cloud.reparo.jobs.tasks.ValidatePXEBootTask;
import com.ebay.cloud.reparo.messaging.MessagingManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobStage;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.util.LOG;

public class ResetAssetContext extends JobContext {

    public ResetAssetContext(ExecutionContext ctx, SchedulerManager scheduler) throws Exception {
        super(ctx, scheduler, "ResetAsset");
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
     * Reset Managed Asset State Machine
     */
    public interface ResetAssetAPI extends JobStage {
        // Process the task
        void process(ResetAssetContext xctx) throws Exception;
    }

    public enum Stage implements ResetAssetAPI { //NOSONAR
        INITIAL(10) {
            public void process(ResetAssetContext xctx) throws Exception {
                InitialTask task = new InitialTask();
                if (task.execute(xctx)) {
                    if (!xctx.isDone()) {
                        final JSONObject jsonInput = xctx.getJsonInput();
                        if (jsonInput.containsKey(JobConstants.COMPUTE_IP) && !StringUtils.isEmpty(jsonInput.getString(JobConstants.COMPUTE_IP))) {
                            xctx.setCurrentStage(Stage.DELETE_COMPUTE);                            
                        } else {
                            xctx.setCurrentStage(Stage.PXE_RESET);
                        }                      
                    }
                } else {
                    xctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                Entity e = InitialTask.describe();
                DescribeUtils.addCondition(e, Stage.DELETE_COMPUTE.toString(),
                    "If the asset has a node server, delete it first.");
                DescribeUtils.addCondition(e, Stage.PXE_RESET.toString(),
                    "Perform PXE reset if there is no node server associated with the asset.");
                return e;
            }
        },
        DELETE_COMPUTE(20) {
            public void process(ResetAssetContext xctx) throws Exception {
                DeleteComputeTask task = new DeleteComputeTask();
                if (task.execute(xctx)) {
                    if (!xctx.isDone()) {
                        xctx.setCurrentStage(VALIDATE_DELETE_COMPUTE);
                    }
                } else {
                    xctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                return DeleteComputeTask.describe();
            }
        },
        VALIDATE_DELETE_COMPUTE(30) {
            public void process(ResetAssetContext xctx) throws Exception {
                ValidateIAASJobTask task = new ValidateIAASJobTask();
                JobConstants.TASKSTATUS status = task.execute(xctx);
                switch (status) {
                    case COMPLETED:
                        if (!xctx.isDone()) {
                            // Pause job before deleting (allow sync time)
                            xctx.delayJob(PaasContext.getIntProperty("job.compute.delay", 300));
                            xctx.setCurrentStage(Stage.PXE_RESET);
                        }
                        break;
                    case ERROR: case TIMEOUT:
                        if (!xctx.isDone()) {
                            xctx.setCurrentStage(Stage.ERROR);
                        }
                        break;
                    case CANCELLED:
                        if (!xctx.isDone()) {
                            xctx.setCurrentStage(Stage.CANCELLED);
                        }
                        break;
                    default: {
                        if (!xctx.isDone()) {
                            xctx.setCurrentStage(Stage.VALIDATE_DELETE_COMPUTE);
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
        PXE_RESET(40) {
            public void process(ResetAssetContext xctx) throws Exception {
                PXEResetTask task = new PXEResetTask();
                if (task.execute(xctx)) {
                    if (!xctx.isDone()) {
                        // PXE boot takes some time, pause for the minios to boot
                        xctx.delayJob(PaasContext.getIntProperty("job.minios.delay", 300));
                        xctx.setCurrentStage(Stage.VALIDATE_PXE_RESET);
                    }
                } else {
                    xctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                Entity e = PXEResetTask.describe();
                DescribeUtils.noteDelay(e, PaasContext.getIntProperty("job.minios.delay", 300));
                return e;
            }
        },  
        VALIDATE_PXE_RESET(50) {
            public void process(ResetAssetContext xctx) throws Exception {
                ValidatePXEBootTask task = new ValidatePXEBootTask();
                JobConstants.TASKSTATUS status = task.execute(xctx);
                switch (status) {
                    case COMPLETED: 
                        if (!xctx.isDone()) {
                            final JSONObject jsonResult = xctx.getJsonResult();
                            if (jsonResult.containsKey(JobConstants.JOBID) && !StringUtils.isEmpty(jsonResult.getString(JobConstants.JOBID))) {
                                xctx.setCurrentStage(VALIDATE_IAAS_REGISTER_JOB);                            
                            } else {
                                xctx.setCurrentStage(Stage.ROLLBACK_COMPUTE);
                            }    
                        }
                        break;
                    case ERROR: case TIMEOUT:
                        if (!xctx.isDone()) {
                            xctx.setCurrentStage(Stage.ERROR);
                        }
                        break;
                    case RETRY:
                        if (!xctx.isDone()) {
                        	xctx.setCurrentStage(Stage.PXE_RESET);
                        }
                        break;
                    case CANCELLED:
                        if (!xctx.isDone()) {
                            xctx.setCurrentStage(Stage.CANCELLED);
                        }
                        break;
                    default: {
                        if (!xctx.isDone()) {
                            xctx.setCurrentStage(Stage.VALIDATE_PXE_RESET);
                        }
                        break;
                    }
                }
            }
            public Entity describe() {
                return ValidatePXEBootTask.describe();
            }
        },
        VALIDATE_IAAS_REGISTER_JOB(60) {
            public void process(ResetAssetContext xctx) throws Exception {
                ValidateIAASJobTask task = new ValidateIAASJobTask();
                JobConstants.TASKSTATUS status = task.execute(xctx);
                switch (status) {
                    case COMPLETED: 
                        if (!xctx.isDone()) {
                            xctx.setCurrentStage(Stage.ROLLBACK_COMPUTE);
                        }
                        break;
                    case ERROR: case TIMEOUT:
                        if (!xctx.isDone()) {
                            xctx.setCurrentStage(Stage.ERROR);
                        }
                        break;
                    case CANCELLED:
                        if (!xctx.isDone()) {
                            xctx.setCurrentStage(Stage.CANCELLED);
                        }
                        break;
                    default: {
                        if (!xctx.isDone()) {
                            xctx.setCurrentStage(Stage.VALIDATE_IAAS_REGISTER_JOB);
                        }
                        break;
                    }
                }
            }
            public Entity describe() {
                return ValidateIAASJobTask.describe();
            }
        }, 
        ROLLBACK_COMPUTE(70) {
            public void process(ResetAssetContext xctx) throws Exception {
                RollbackComputeTask task = new RollbackComputeTask();
                if (task.execute(xctx)) {
                    if (!xctx.isDone()) {
                        // Pause job for pxe boot magic
                        xctx.delayJob(PaasContext.getIntProperty("job.pxe.delay", 500));
                        xctx.setCurrentStage(VALIDATE_ROLLBACK_COMPUTE);
                    }
                } else {
                    xctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                Entity e = RollbackComputeTask.describe();
                DescribeUtils.noteDelay(e, PaasContext.getIntProperty("job.pxe.delay", 500));
                return e;
            }
        },
        VALIDATE_ROLLBACK_COMPUTE(80) {
            public void process(ResetAssetContext xctx) throws Exception {
                ValidateIAASJobTask task = new ValidateIAASJobTask();
                JobConstants.TASKSTATUS status = task.execute(xctx);
                switch (status) {
                    case COMPLETED:
                        if (!xctx.isDone()) {
                            xctx.delayJob(PaasContext.getIntProperty("job.compute.delay", 300));
                            xctx.setCurrentStage(Stage.CREATE_ENVIRONMENT);
                        }
                        break;
                    case ERROR: case TIMEOUT:
                        if (!xctx.isDone()) {
                            xctx.setCurrentStage(Stage.ERROR_MARK_MAINTENANCE);
                        }
                        break;
                    case CANCELLED:
                        if (!xctx.isDone()) {
                            xctx.setCurrentStage(Stage.CANCELLED);
                        }
                        break;
                    default: {
                        if (!xctx.isDone()) {
                            xctx.setCurrentStage(Stage.VALIDATE_ROLLBACK_COMPUTE);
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
        ERROR_MARK_MAINTENANCE(82) {
            public void process(ResetAssetContext xctx) throws Exception {
                MarkMaintenanceTask task = new MarkMaintenanceTask();
                task.execute(xctx, true);
                xctx.setCurrentStage(Stage.ERROR);
            }
            public Entity describe() {
                return null;
            }
        },
        CREATE_ENVIRONMENT(85) {
            public void process(ResetAssetContext xctx) throws Exception {
                CreateEnvironmentTask task = new CreateEnvironmentTask();
                if (task.execute(xctx)) {
                    if (!xctx.isDone()) {
                        xctx.setCurrentStage(MOVE_TO_ONPROBATION);
                    }
                } else {
                    xctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                return CreateEnvironmentTask.describe();
            }
        },
        MOVE_TO_ONPROBATION(89) {
            public void process(ResetAssetContext xctx) throws Exception {
                HealthstatusTask task = new HealthstatusTask();
                if (task.execute(xctx, true)) {
                    if (!xctx.isDone()) {
                        xctx.delayJob(PaasContext.getIntProperty("job.health.delay", 300));
                        xctx.setCurrentStage(CREATE_COMPUTE);
                    }
                } else {
                    xctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                Entity e = HealthstatusTask.describe();
                DescribeUtils.noteDelay(e, PaasContext.getIntProperty("job.health.delay", 300));
                return e;
            }
        },
        CREATE_COMPUTE(95) {
            public void process(ResetAssetContext xctx) throws Exception {
                CreateComputeTask task = new CreateComputeTask();
                if (task.execute(xctx)) {
                    if (!xctx.isDone()) {
                        xctx.setCurrentStage(VALIDATE_CREATE_COMPUTE);
                    }
                } else {
                    xctx.setCurrentStage(Stage.ERROR_DELETE_ENVIRONMENT);
                }
            }
            public Entity describe() {
                return CreateComputeTask.describe();
            }
        },
        VALIDATE_CREATE_COMPUTE(100) {
            public void process(ResetAssetContext xctx) throws Exception {
                ValidateIAASJobTask task = new ValidateIAASJobTask();
                JobConstants.TASKSTATUS status = task.execute(xctx);
                switch (status) {
                    case COMPLETED:
                        if (!xctx.isDone()) {
                            xctx.delayJob(PaasContext.getIntProperty("job.compute.delay", 300));
                            xctx.setCurrentStage(Stage.DELETE_TEST_COMPUTE);
                        }
                        break;
                    case ERROR: case TIMEOUT:
                        if (!xctx.isDone()) {
                            xctx.setCurrentStage(Stage.ERROR_DELETE_ENVIRONMENT);
                        }
                        break;
                    case CANCELLED:
                        if (!xctx.isDone()) {
                            xctx.setCurrentStage(Stage.CANCELLED);
                        }
                        break;
                    default: {
                        if (!xctx.isDone()) {
                            xctx.setCurrentStage(Stage.VALIDATE_CREATE_COMPUTE);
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
        DELETE_TEST_COMPUTE(110) {
            public void process(ResetAssetContext xctx) throws Exception {
                DeleteComputeTask task = new DeleteComputeTask();
                if (task.execute(xctx)) {
                    if (!xctx.isDone()) {
                        xctx.setCurrentStage(VALIDATE_DELETE_TEST_COMPUTE);
                    }
                } else {
                    xctx.setCurrentStage(Stage.ERROR_DELETE_ENVIRONMENT);
                }
            }
            public Entity describe() {
                return DeleteComputeTask.describe();
            }
        },
        VALIDATE_DELETE_TEST_COMPUTE(120) {
            public void process(ResetAssetContext xctx) throws Exception {
                ValidateIAASJobTask task = new ValidateIAASJobTask();
                JobConstants.TASKSTATUS status = task.execute(xctx);
                switch (status) {
                    case COMPLETED:
                        if (!xctx.isDone()) {
                            xctx.delayJob(PaasContext.getIntProperty("job.compute.delay", 300));
                            xctx.setCurrentStage(Stage.DELETE_ENVIRONMENT);
                        }
                        break;
                    case ERROR: case TIMEOUT:
                        if (!xctx.isDone()) {
                            xctx.setCurrentStage(Stage.ERROR_DELETE_ENVIRONMENT);
                        }
                        break;
                    case CANCELLED:
                        if (!xctx.isDone()) {
                            xctx.setCurrentStage(Stage.CANCELLED);
                        }
                        break;
                    default: {
                        if (!xctx.isDone()) {
                            xctx.setCurrentStage(Stage.VALIDATE_DELETE_TEST_COMPUTE);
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
        DELETE_ENVIRONMENT(125) {
            public void process(ResetAssetContext xctx) throws Exception {
                DeleteEnvironmentTask task = new DeleteEnvironmentTask();
                if (task.execute(xctx, false)) {
                    if (!xctx.isDone()) {
                        xctx.setCurrentStage(VALIDATE_DIAGNOSTIC);
                    }
                } else {
                    xctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                return DeleteEnvironmentTask.describe();
            }
        },  
        VALIDATE_DIAGNOSTIC(130) {
            public void process(ResetAssetContext xctx) throws Exception {
                ValidateDiagnosticsTask task = new ValidateDiagnosticsTask();
                if (task.execute(xctx, false)) {
                    if (!xctx.isDone()) {
                        xctx.setCurrentStage(Stage.HEALTH_STATUS);
                    }
                } else {
                    xctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                return ValidateDiagnosticsTask.describe();
            }
        },
        HEALTH_STATUS(133) {
            public void process(ResetAssetContext xctx) throws Exception {
                HealthstatusTask task = new HealthstatusTask();
                if (task.execute(xctx, false)) {
                    if (!xctx.isDone()) {
                        xctx.setCurrentStage(Stage.DONE);
                    }
                } else {
                    xctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                Entity e = HealthstatusTask.describe();
                return e;
            }
        },
        ERROR_DELETE_ENVIRONMENT(135) {
            public void process(ResetAssetContext xctx) throws Exception {
                DeleteEnvironmentTask task = new DeleteEnvironmentTask();
                task.execute(xctx, true);
                xctx.setCurrentStage(Stage.ERROR);
            }
            public Entity describe() {
                return null;
            }
        },
        CANCEL_PENDING(140) {
            public void process(ResetAssetContext xctx) throws Exception {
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
        DONE(160) {
            public void process(ResetAssetContext xctx) throws Exception {
                DoneTask task = new DoneTask();
                task.execute(xctx);
                CleanupTask cleanuptask = new CleanupTask();
                cleanuptask.execute(xctx);
                MessagingManager.getInstance().send(MessagingManager.CATEGORY.remediate,
                    MessagingManager.TYPE.ASSET, xctx.getTarget(),
                    xctx.describe(true, null),
                    xctx.getJobStateData().getOwner());

            }
            public Entity describe() {
                return DoneTask.describe();
            }
        },
        ERROR(180) {
            public void process(ResetAssetContext xctx) throws Exception {
                ErrorTask task = new ErrorTask();
                task.execute(xctx);
                CleanupTask cleanuptask = new CleanupTask();
                cleanuptask.execute(xctx);
                MessagingManager.getInstance().send(MessagingManager.CATEGORY.remediate,
                    MessagingManager.TYPE.ASSET, xctx.getTarget(),
                    xctx.describe(false, null),
                    xctx.getJobStateData().getOwner());
            }
            public Entity describe() {
                return null;
            }
        },
        CANCELLED(200) {
            public void process(ResetAssetContext xctx) throws Exception {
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
