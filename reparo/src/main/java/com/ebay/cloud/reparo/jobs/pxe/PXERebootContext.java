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
import com.ebay.cloud.reparo.jobs.pxe.PXEBootContext.Stage;
import com.ebay.cloud.reparo.jobs.tasks.CancelPendingTask;
import com.ebay.cloud.reparo.jobs.tasks.CancelTask;
import com.ebay.cloud.reparo.jobs.tasks.CleanupTask;
import com.ebay.cloud.reparo.jobs.tasks.CreateComputeTask;
import com.ebay.cloud.reparo.jobs.tasks.DeleteComputeTask;
import com.ebay.cloud.reparo.jobs.tasks.DoneTask;
import com.ebay.cloud.reparo.jobs.tasks.ErrorTask;
import com.ebay.cloud.reparo.jobs.tasks.InitialTask;
import com.ebay.cloud.reparo.jobs.tasks.PXEResetTask;
import com.ebay.cloud.reparo.jobs.tasks.RestartServerTask;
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
 * PXE Reboot Context and State Machine
 */
public class PXERebootContext extends JobContext
{
    public PXERebootContext(final ExecutionContext ctx, final SchedulerManager scheduler)
        throws Exception {
        super(ctx, scheduler, "PXERebootJob");
    }

    public void setCurrentStage(Stage pxeRebootStage) {
        LOG.DEBUG(this, String.format("Job {%s} status is: {%s} nextStage is {%s}",
            getJobId(), getJobStatus(), pxeRebootStage));
        m_context.getJobStateData().setJobStage(pxeRebootStage.code());
    }

    public Stage getCurrentStage() {
        Stage pxeRebootStage = Stage.lookup(m_context.getJobStateData().getJobStage());
        if (pxeRebootStage == null)
            pxeRebootStage = Stage.INITIAL;
        LOG.DEBUG(this, String.format("Job {%s} execution status {%s} stage {%s}",
            getJobId(), getJobStatus(), pxeRebootStage));
        return pxeRebootStage;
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
    ** PXE Reboot State Machine
    */
    public interface PXERebootAPI extends JobStage {
        // Process the task
        void process(PXERebootContext pctx) throws Exception;
    }

    public enum Stage implements PXERebootAPI { //NOSONAR
        INITIAL(10) {
            public void process(PXERebootContext pctx) throws Exception {
                InitialTask task = new InitialTask();
                if (task.execute(pctx)) {
                    if (!pctx.isDone()) {
                        pctx.setCurrentStage(Stage.PXE_RESET);
                    }
                } else {
                    pctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                return InitialTask.describe();
            }
        },
        PXE_RESET(20) {
            public void process(PXERebootContext pctx) throws Exception {
                PXEResetTask task = new PXEResetTask();
                if (task.execute(pctx)) {
                    if (!pctx.isDone()) {
                        // PXE boot takes some time, pause for the minios to boot
                        pctx.delayJob(PaasContext.getIntProperty("job.minios.delay", 600));
                        pctx.setCurrentStage(Stage.VALIDATE_PXE_RESET);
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
        VALIDATE_PXE_RESET(30) {
            public void process(PXERebootContext pctx) throws Exception {
                ValidatePXEBootTask task = new ValidatePXEBootTask();
                JobConstants.TASKSTATUS status = task.execute(pctx);
                switch (status) {
                    case COMPLETED: 
                        if (!pctx.isDone()) {
                            final JSONObject jsonResult = pctx.getJsonResult();
                            if (jsonResult.containsKey(JobConstants.JOBID) && !StringUtils.isEmpty(jsonResult.getString(JobConstants.JOBID))) {
                                pctx.setCurrentStage(Stage.VALIDATE_IAAS_REGISTER_JOB);                            
                            } else {
                                pctx.setCurrentStage(Stage.REBOOT_SERVER);
                            } 
                        }
                        break;
                    case RETRY:
                        if (!pctx.isDone()) {
                        	pctx.setCurrentStage(Stage.PXE_RESET);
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
                            pctx.setCurrentStage(Stage.VALIDATE_PXE_RESET);
                        }
                        break;
                    }
                }
            }
            public Entity describe() {
                return ValidatePXEBootTask.describe();
            }
        },
        VALIDATE_IAAS_REGISTER_JOB(40) {
            public void process(PXERebootContext pctx) throws Exception {
                ValidateIAASJobTask task = new ValidateIAASJobTask();
                JobConstants.TASKSTATUS status = task.execute(pctx);
                switch (status) {
                    case COMPLETED: 
                        if (!pctx.isDone()) {
                            pctx.setCurrentStage(Stage.REBOOT_SERVER);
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
                return ValidateIAASJobTask.describe();
            }
        }, 
        REBOOT_SERVER(50) {
            public void process(PXERebootContext pctx) throws Exception {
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
                return RestartServerTask.describe();
            }
        },
        VALIDATE_REBOOT_SERVER(55) {
            public void process(PXERebootContext pctx) throws Exception {
                ValidateIAASJobTask task = new ValidateIAASJobTask();
                JobConstants.TASKSTATUS status = task.execute(pctx);
                if (!pctx.isDone()) {
                    switch (status) {
                        case COMPLETED:
                        	pctx.setCurrentStage(Stage.DONE);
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
        CANCEL_PENDING(60) {
            public void process(PXERebootContext pctx) throws Exception {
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
        DONE(70) {
            public void process(PXERebootContext pctx) throws Exception {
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
        ERROR(80) {
            public void process(PXERebootContext pctx) throws Exception {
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
        CANCELLED(90) {
            public void process(PXERebootContext pctx) throws Exception {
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
