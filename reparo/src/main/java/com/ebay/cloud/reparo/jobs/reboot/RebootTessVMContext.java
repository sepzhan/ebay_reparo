package com.ebay.cloud.reparo.jobs.reboot;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.tasks.CancelPendingTask;
import com.ebay.cloud.reparo.jobs.tasks.CancelTask;
import com.ebay.cloud.reparo.jobs.tasks.CleanupTask;
import com.ebay.cloud.reparo.jobs.tasks.DoneTask;
import com.ebay.cloud.reparo.jobs.tasks.ErrorTask;
import com.ebay.cloud.reparo.jobs.tasks.InitialTask;
import com.ebay.cloud.reparo.jobs.tasks.RebootTessVMTask;
import com.ebay.cloud.reparo.jobs.tasks.ValidateAltusProvisionApiJobTask;
import com.ebay.cloud.reparo.jobs.tasks.ValidatePAASJobTask;
import com.ebay.cloud.reparo.jobs.tasks.ValidateZebraJobTask;
import com.ebay.cloud.reparo.messaging.MessagingManager;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobStage;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.util.LOG;

import net.sf.json.JSONObject;


/**
 * RestartServer Context and State Machine
 */
public class RebootTessVMContext extends JobContext
{
    public RebootTessVMContext(final ExecutionContext ctx, final SchedulerManager scheduler)
        throws Exception {
        super(ctx, scheduler, "RebootTessVM");
    }

    public void setCurrentStage(Stage rebootTessVMStage) {
        LOG.DEBUG(this, String.format("Job {%s} status is: {%s} nextStage is {%s}",
            getJobId(), getJobStatus(), rebootTessVMStage));
        m_context.getJobStateData().setJobStage(rebootTessVMStage.code());
    }

    public Stage getCurrentStage() {
        Stage rebootTessVMStage = Stage.lookup(m_context.getJobStateData().getJobStage());
        if (rebootTessVMStage == null)
        	rebootTessVMStage = Stage.INITIAL;
        LOG.DEBUG(this, String.format("Job {%s} execution status {%s} stage {%s}",
            getJobId(), getJobStatus(), rebootTessVMStage));
        return rebootTessVMStage;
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
    ** Flexdown State Machine
    */
    public interface RebootTessVMAPI extends JobStage {
        // Process the task
        void process(RebootTessVMContext xctx) throws Exception;
    }

    public enum Stage implements RebootTessVMAPI { //NOSONAR
        INITIAL(10) {
            public void process(RebootTessVMContext xctx) throws Exception {
                InitialTask task = new InitialTask();
                if (task.execute(xctx)) {
                    if (!xctx.isDone()) {
                        xctx.setCurrentStage(Stage.REBOOTVM);
                    }
                } else {
                    xctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                return InitialTask.describe();
            }
        },
        REBOOTVM(20) {
            public void process(RebootTessVMContext xctx) throws Exception {
            	RebootTessVMTask task = new RebootTessVMTask();
                if (task.execute(xctx)) {
                    if (!xctx.isDone()) {
                        xctx.delayJob(PaasContext.getIntProperty("job.rebootvm.delay", 30));

                        xctx.setCurrentStage(Stage.VALIDATE_REBOOTVM);
                    }
                } else {
                    xctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                Entity e = RebootTessVMTask.describe();
                return e;
            }
        },
        VALIDATE_REBOOTVM(30) {
            public void process(RebootTessVMContext xctx) throws Exception {
            	JobConstants.TASKSTATUS status = null;
            	
            	final JSONObject jsonInput = xctx.getJsonInput();
            	if(jsonInput.containsKey(JobConstants.TESS_PODNAME)) {
            		ValidateAltusProvisionApiJobTask task = new ValidateAltusProvisionApiJobTask();
            		status = task.execute(xctx);
            	}else {
            		ValidateZebraJobTask task = new ValidateZebraJobTask();
            		status = task.execute(xctx);
            	}
            	
                switch (status) {
                    case COMPLETED: 
                        if (!xctx.isDone()) {
                            xctx.setCurrentStage(Stage.DONE);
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
                            xctx.setCurrentStage(Stage.VALIDATE_REBOOTVM);
                        }
                        break;
                    }
                }
            }
            public Entity describe() {
                return ValidatePAASJobTask.describe();
            }
        },
        CANCEL_PENDING(40) {
            public void process(RebootTessVMContext xctx) throws Exception {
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
            public void process(RebootTessVMContext xctx) throws Exception {
                DoneTask task = new DoneTask();
                task.execute(xctx);
                CleanupTask cleanuptask = new CleanupTask();
                cleanuptask.execute(xctx);
                String fqdn = xctx.getInputKey(JobConstants.FQDN);
                if (!StringUtils.isBlank(fqdn)) {
                    MessagingManager.getInstance().send(MessagingManager.CATEGORY.decom,
                        MessagingManager.TYPE.SERVER, fqdn,
                        xctx.describe(true, null),
                        xctx.getJobStateData().getOwner());
                }
            }
            public Entity describe() {
                return DoneTask.describe();
            }
        },
        ERROR(60) {
            public void process(RebootTessVMContext xctx) throws Exception {
                ErrorTask task = new ErrorTask();
                task.execute(xctx);
                CleanupTask cleanuptask = new CleanupTask();
                cleanuptask.execute(xctx);
                String applabel = xctx.getInputKey(JobConstants.APP_SERVICE_LABEL);
                if (!StringUtils.isBlank(applabel)) {
                    MessagingManager.getInstance().send(MessagingManager.CATEGORY.decom,
                        MessagingManager.TYPE.APP, applabel,
                        xctx.describe(false, null),
                        xctx.getJobStateData().getOwner());
                }
            }
            public Entity describe() {
                return null;
            }
        },
        CANCELLED(70) {
            public void process(RebootTessVMContext xctx) throws Exception {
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
