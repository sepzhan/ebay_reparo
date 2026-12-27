package com.ebay.cloud.reparo.jobs.pxe;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;

import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.healthstatus.HealthyAssetContext;
import com.ebay.cloud.reparo.jobs.reset.ResetAssetContext;
import com.ebay.cloud.reparo.jobs.reset.ResetAssetContext.Stage;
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
import com.ebay.cloud.reparo.jobs.tasks.PXEResetTask;
import com.ebay.cloud.reparo.jobs.tasks.RestartServerTask;
import com.ebay.cloud.reparo.jobs.tasks.UnregisterAssetsTask;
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


/**
 * PXE Reset Context and State Machine
 */
public class PXEResetContext extends JobContext
{
    public PXEResetContext(final ExecutionContext ctx, final SchedulerManager scheduler)
        throws Exception {
        super(ctx, scheduler, "PXEResetJob");
    }

    public void setCurrentStage(Stage pxeResetStage) {
        LOG.DEBUG(this, String.format("Job {%s} status is: {%s} nextStage is {%s}",
            getJobId(), getJobStatus(), pxeResetStage));
        m_context.getJobStateData().setJobStage(pxeResetStage.code());
    }

    public Stage getCurrentStage() {
        Stage pxeResetStage = Stage.lookup(m_context.getJobStateData().getJobStage());
        if (pxeResetStage == null)
            pxeResetStage = Stage.INITIAL;
        LOG.DEBUG(this, String.format("Job {%s} execution status {%s} stage {%s}",
            getJobId(), getJobStatus(), pxeResetStage));
        return pxeResetStage;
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
    ** PXE Reset State Machine
    */
    public interface PXEResetAPI extends JobStage {
        // Process the task
        void process(PXEResetContext pctx) throws Exception;
    }

    public enum Stage implements PXEResetAPI { //NOSONAR
        INITIAL(10) {
            public void process(PXEResetContext pctx) throws Exception {
                InitialTask task = new InitialTask();
                if (task.execute(pctx)) {
                    if (!pctx.isDone()) {
                        pctx.setCurrentStage(Stage.PXE_BOOT);
                    }
                } else {
                    pctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                return InitialTask.describe();
            }
        },
        PXE_BOOT(40) {
            public void process(PXEResetContext pctx) throws Exception {
                PXEResetTask task = new PXEResetTask();
                if (task.execute(pctx)) {
                    if (!pctx.isDone()) {
                        // PXE boot takes some time, pause for the minios to boot
                        pctx.delayJob(PaasContext.getIntProperty("job.minios.delay", 600));
                        pctx.setCurrentStage(Stage.VALIDATE_PXE_BOOT);
                    }
                } else {
                    pctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                Entity e = PXEResetTask.describe();
                DescribeUtils.noteDelay(e, PaasContext.getIntProperty("job.minios.delay", 600));
                return e;
            }
        },
        VALIDATE_PXE_BOOT(50) {
            public void process(PXEResetContext pctx) throws Exception {
                ValidatePXEBootTask task = new ValidatePXEBootTask();
                JobConstants.TASKSTATUS status = task.execute(pctx);
                switch (status) {
                    case COMPLETED: 
                        if (!pctx.isDone()) {
                            final JSONObject jsonResult = pctx.getJsonResult();
                            if (jsonResult.containsKey(JobConstants.JOBID) && 
                                !StringUtils.isEmpty(jsonResult.getString(JobConstants.JOBID))) {
                                pctx.setCurrentStage(Stage.VALIDATE_IAAS_REGISTER_JOB);                            
                            } else {
                                pctx.setCurrentStage(Stage.CREATE_ENVIRONMENT);
                            }                            
                        }
                        break;
                    case ERROR: case TIMEOUT:
                        if (!pctx.isDone()) {
                            pctx.setCurrentStage(Stage.ERROR);
                        }
                        break;
                    case RETRY:
                        if (!pctx.isDone()) {
                            pctx.setCurrentStage(Stage.PXE_BOOT);
                        }
                        break;
                    case CANCELLED:
                        if (!pctx.isDone()) {
                            pctx.setCurrentStage(Stage.CANCELLED);
                        }
                        break;
                    default: {
                        if (!pctx.isDone()) {
                            pctx.setCurrentStage(Stage.VALIDATE_PXE_BOOT);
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
            public void process(PXEResetContext pctx) throws Exception {
                ValidateIAASJobTask task = new ValidateIAASJobTask();
                JobConstants.TASKSTATUS status = task.execute(pctx);
                switch (status) {
                    case COMPLETED: 
                        if (!pctx.isDone()) {
                            if (!pctx.hasFaultDomain()) {
                                pctx.setCurrentStage(Stage.DONE);
                            } else {
                                // Pause job for pxe boot magic 
                                pctx.delayJob(PaasContext.getIntProperty("job.pxe.delay", 500));
                                if (pctx.hasNodeServer()) {
                                    pctx.setCurrentStage(Stage.REBOOT_SERVER);
                                } else {
                                    if (pctx.hasReservedResource()) {
                                        pctx.setCurrentStage(Stage.CREATE_ENVIRONMENT);
                                    } else {
                                        pctx.setCurrentStage(Stage.REBOOT_SERVER); 
                                    }                                    
                                }
                            }
                        }
                        break;
                    case ERROR: case TIMEOUT:
                        if (!pctx.isDone()) {
                            pctx.setCurrentStage(Stage.ERROR);
                        }
                        break;
                    case CANCELLED:
                        if (!pctx.isDone()) {
                            pctx.setCurrentStage(Stage.CANCELLED);
                        }
                        break;
                    default: {
                        if (!pctx.isDone()) {
                            pctx.setCurrentStage(Stage.VALIDATE_IAAS_REGISTER_JOB);
                        }
                        break;
                    }
                }
            }
            public Entity describe() {
                Entity e = ValidateIAASJobTask.describe();
                DescribeUtils.noteDelay(e, PaasContext.getIntProperty("job.pxe.delay", 500));
                return e;
            }
        },
        CREATE_ENVIRONMENT(65) {
            public void process(PXEResetContext pctx) throws Exception {
                CreateEnvironmentTask task = new CreateEnvironmentTask();
                if (task.execute(pctx)) {
                    if (!pctx.isDone()) {
                        pctx.setCurrentStage(MOVE_TO_ONPROBATION);
                    }
                } else {
                    pctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                return CreateEnvironmentTask.describe();
            }
        },
        MOVE_TO_ONPROBATION(69) {
            public void process(PXEResetContext pctx) throws Exception {
                HealthstatusTask task = new HealthstatusTask();
                if (task.execute(pctx, true)) {
                    if (!pctx.isDone()) {
                        pctx.delayJob(PaasContext.getIntProperty("job.health.delay", 300));
                        pctx.setCurrentStage(CREATE_COMPUTE);
                    }
                } else {
                    pctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                Entity e = HealthstatusTask.describe();
                DescribeUtils.noteDelay(e, PaasContext.getIntProperty("job.health.delay", 300));
                return e;
            }
        },
        CREATE_COMPUTE(75) {
            public void process(PXEResetContext pctx) throws Exception {
                CreateComputeTask task = new CreateComputeTask();
                if (task.execute(pctx)) {
                    if (!pctx.isDone()) {
                        pctx.setCurrentStage(Stage.VALIDATE_CREATE_COMPUTE);
                    }
                } else {
                    pctx.setCurrentStage(Stage.ERROR_DELETE_ENVIRONMENT);
                }
            }
            public Entity describe() {
                return CreateComputeTask.describe();
            }
        },
        VALIDATE_CREATE_COMPUTE(80) {
            public void process(PXEResetContext pctx) throws Exception {
                ValidateIAASJobTask task = new ValidateIAASJobTask();
                JobConstants.TASKSTATUS status = task.execute(pctx);
                switch (status) {
                    case COMPLETED:
                        if (!pctx.isDone()) {
                            // Pause job before deleting (allow sync time)
                            pctx.delayJob(PaasContext.getIntProperty("job.compute.delay", 300));
                            pctx.setCurrentStage(Stage.DELETE_COMPUTE);
                        }
                        break;
                    case ERROR: case TIMEOUT:
                        if (!pctx.isDone()) {
                            pctx.setCurrentStage(Stage.ERROR_DELETE_ENVIRONMENT);
                        }
                        break;
                    case CANCELLED:
                        if (!pctx.isDone()) {
                            pctx.setCurrentStage(Stage.CANCELLED);
                        }
                        break;
                    default: {
                        if (!pctx.isDone()) {
                            pctx.setCurrentStage(Stage.VALIDATE_CREATE_COMPUTE);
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
        DELETE_COMPUTE(90) {
            public void process(PXEResetContext pctx) throws Exception {
                DeleteComputeTask task = new DeleteComputeTask();
                if (task.execute(pctx)) {
                    if (!pctx.isDone()) {
                        pctx.setCurrentStage(Stage.VALIDATE_DELETE_COMPUTE);
                    }
                } else {
                    pctx.setCurrentStage(Stage.ERROR_DELETE_ENVIRONMENT);
                }
            }
            public Entity describe() {
                return DeleteComputeTask.describe();
            }
        },
        VALIDATE_DELETE_COMPUTE(100) {
            public void process(PXEResetContext pctx) throws Exception {
                ValidateIAASJobTask task = new ValidateIAASJobTask();
                JobConstants.TASKSTATUS status = task.execute(pctx);
                switch (status) {
                    case COMPLETED:
                        if (!pctx.isDone()) {
                            // Pause job after deleting (allow sync time)
                            pctx.delayJob(PaasContext.getIntProperty("job.compute.delay", 300));
                            pctx.setCurrentStage(Stage.DELETE_ENVIRONMENT);
                        }
                        break;
                    case ERROR: case TIMEOUT:
                        if (!pctx.isDone()) {
                            pctx.setCurrentStage(Stage.ERROR_DELETE_ENVIRONMENT);
                        }
                        break;
                    case CANCELLED:
                        if (!pctx.isDone()) {
                            pctx.setCurrentStage(Stage.CANCELLED);
                        }
                        break;
                    default: {
                        if (!pctx.isDone()) {
                            pctx.setCurrentStage(Stage.VALIDATE_DELETE_COMPUTE);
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
        DELETE_ENVIRONMENT(105) {
            public void process(PXEResetContext pctx) throws Exception {
                DeleteEnvironmentTask task = new DeleteEnvironmentTask();
                if (task.execute(pctx, false)) {
                    if (!pctx.isDone()) {
                        pctx.setCurrentStage(HEALTH_STATUS);
                    }
                } else {
                    pctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                return DeleteEnvironmentTask.describe();
            }
        },   
        HEALTH_STATUS(108) {
            public void process(PXEResetContext pctx) throws Exception {
                HealthstatusTask task = new HealthstatusTask();
                if (task.execute(pctx, false)) {
                    if (!pctx.isDone()) {
                        pctx.setCurrentStage(Stage.VALIDATE_DIAGNOSTIC);
                    }
                } else {
                    pctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                Entity e = HealthstatusTask.describe();
                return e;
            }
        },
        REBOOT_SERVER(109) {
            public void process(PXEResetContext pctx) throws Exception {
                RestartServerTask task = new RestartServerTask();
                if (task.execute(pctx)) {
                    if (!pctx.isDone()) {
                        pctx.setCurrentStage(Stage.VALIDATE_REBOOT_SERVER);
                    }
                } else {
                    pctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                Entity e = RestartServerTask.describe();
                DescribeUtils.noteDelay(e, PaasContext.getIntProperty("job.reboot.delay", 420));
                return e;
            }
        },
        VALIDATE_REBOOT_SERVER(110) {
            public void process(PXEResetContext pctx) throws Exception {
                ValidateIAASJobTask task = new ValidateIAASJobTask();
                JobConstants.TASKSTATUS status = task.execute(pctx);
                if (!pctx.isDone()) {
                    switch (status) {
                        case COMPLETED:
                        	pctx.delayJob(PaasContext.getIntProperty("job.reboot.delay", 420));
                        	pctx.setCurrentStage(Stage.VALIDATE_DIAGNOSTIC);
                            break;
                        case ERROR: case TIMEOUT:
                        	pctx.setCurrentStage(Stage.ERROR);
                            break;
                        case CANCELLED:
                        	pctx.setCurrentStage(Stage.CANCELLED);
                            break;
                        default:
                        	pctx.setCurrentStage(Stage.VALIDATE_REBOOT_SERVER);
                            break;
                    }
                }
            }
            public Entity describe() {
                return ValidateIAASJobTask.describe();
            }
        },
        VALIDATE_DIAGNOSTIC(111) {
            public void process(PXEResetContext pctx) throws Exception {
                ValidateDiagnosticsTask task = new ValidateDiagnosticsTask();
                if (task.execute(pctx, false)) {
                    if (!pctx.isDone()) {
                        pctx.setCurrentStage(Stage.DONE);
                    }
                } else {
                    pctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                return ValidateDiagnosticsTask.describe();
            }
        },
        ERROR_DELETE_ENVIRONMENT(115) {
            public void process(PXEResetContext pctx) throws Exception {
                DeleteEnvironmentTask task = new DeleteEnvironmentTask();
                task.execute(pctx, true);
                pctx.setCurrentStage(Stage.ERROR);
            }
            public Entity describe() {
                return null;
            }
        },
        CANCEL_PENDING(120) {
            public void process(PXEResetContext pctx) throws Exception {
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
        DONE(130) {
            public void process(PXEResetContext pctx) throws Exception {
                DoneTask task = new DoneTask();
                task.execute(pctx);
                CleanupTask cleanuptask = new CleanupTask();
                cleanuptask.execute(pctx);
                MessagingManager.getInstance().send(MessagingManager.CATEGORY.remediate,
                    MessagingManager.TYPE.ASSET, pctx.getTarget(),
                    pctx.describe(true, new String[]{JobConstants.BMC_IP}),
                    pctx.getJobStateData().getOwner());
            }
            public Entity describe() {
                return DoneTask.describe();
            }
        },
        ERROR(140) {
            public void process(PXEResetContext pctx) throws Exception {
                ErrorTask task = new ErrorTask();
                task.execute(pctx);
                CleanupTask cleanuptask = new CleanupTask();
                cleanuptask.execute(pctx);
                MessagingManager.getInstance().send(MessagingManager.CATEGORY.remediate,
                    MessagingManager.TYPE.ASSET, pctx.getTarget(),
                    pctx.describe(false, new String[]{JobConstants.BMC_IP}),
                    pctx.getJobStateData().getOwner());
            }
            public Entity describe() {
                return null;
            }
        },
        CANCELLED(150) {
            public void process(PXEResetContext pctx) throws Exception {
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
