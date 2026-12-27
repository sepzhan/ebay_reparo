package com.ebay.cloud.reparo.jobs.deletecompute;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.tasks.CancelPendingTask;
import com.ebay.cloud.reparo.jobs.tasks.CancelTask;
import com.ebay.cloud.reparo.jobs.tasks.CleanupTask;
import com.ebay.cloud.reparo.jobs.tasks.DeleteComputeTask;
import com.ebay.cloud.reparo.jobs.tasks.DoneTask;
import com.ebay.cloud.reparo.jobs.tasks.ErrorTask;
import com.ebay.cloud.reparo.jobs.tasks.FlexDownServerTask;
import com.ebay.cloud.reparo.jobs.tasks.InitialTask;
import com.ebay.cloud.reparo.jobs.tasks.NotifyCustomerTask;
import com.ebay.cloud.reparo.jobs.tasks.PoweroffTechRefreshAssetTask;
import com.ebay.cloud.reparo.jobs.tasks.ValidateIAASJobTask;
import com.ebay.cloud.reparo.jobs.tasks.ValidatePAASJobTask;
import com.ebay.cloud.reparo.messaging.MessagingManager;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobStage;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.util.LOG;

import net.sf.json.JSONObject;



/**
 * Deletecompute Context and State Machine
 */
public class DeletecomputeContext extends JobContext
{
    public DeletecomputeContext(final ExecutionContext ctx, final SchedulerManager scheduler)
        throws Exception {
        super(ctx, scheduler, "Deletecompute");
    }

    public void setCurrentStage(Stage deletecomputeStage) {
        LOG.DEBUG(this, String.format("Job {%s} status is: {%s} nextStage is {%s}",
            getJobId(), getJobStatus(), deletecomputeStage));
        m_context.getJobStateData().setJobStage(deletecomputeStage.code());
    }

    public Stage getCurrentStage() {
        Stage deletecomputeStage = Stage.lookup(m_context.getJobStateData().getJobStage());
        if (deletecomputeStage == null)
            deletecomputeStage = Stage.INITIAL;
        LOG.DEBUG(this, String.format("Job {%s} execution status {%s} stage {%s}",
            getJobId(), getJobStatus(), deletecomputeStage));
        return deletecomputeStage;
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
    ** Deletecompute State Machine
    */
    public interface DeletecomputeAPI extends JobStage {
        // Process the task
        void process(DeletecomputeContext xctx) throws Exception;
    }

    public enum Stage implements DeletecomputeAPI { //NOSONAR
        INITIAL(10) {
            public void process(DeletecomputeContext dctx) throws Exception {
                InitialTask task = new InitialTask();
                if (task.execute(dctx)) {
                    if (!dctx.isDone()) {
                        if (dctx.isManagedByPaas() || dctx.isManagedByOthers()) {
                            dctx.setCurrentStage(Stage.FLEXDOWN);
                        } else {
                            dctx.setCurrentStage(Stage.DELETE_COMPUTE);
                        }  
                    }
                } else {
                    dctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                Entity e = InitialTask.describe();
                DescribeUtils.addCondition(e, Stage.FLEXDOWN.toString(),
                    "If the server is managed by PaaS/CLAW flex down the instance gracefully.");
                DescribeUtils.addCondition(e, Stage.DELETE_COMPUTE.toString(),
                    "If the server is unmanaged by a PAAS layer, delete the compute and notify the customer.");
                return e;
            }
        },
        DELETE_COMPUTE(20) {
            public void process(DeletecomputeContext dctx) throws Exception {
                DeleteComputeTask task = new DeleteComputeTask();
                if (task.execute(dctx)) {
                    if (!dctx.isDone()) {
                    	dctx.delayJob(PaasContext.getIntProperty("job.deletecompute.delay", 120));
                        dctx.setCurrentStage(VALIDATE_DELETE_COMPUTE);
                    }
                } else {
                    dctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                Entity e = DeleteComputeTask.describe();
                DescribeUtils.noteDelay(e, PaasContext.getIntProperty("job.deletecompute.delay", 120));
                return e;
            }
        },
        VALIDATE_DELETE_COMPUTE(30) {
            public void process(DeletecomputeContext dctx) throws Exception {
            	JSONObject jsonResult = dctx.getJsonResult();
                String owner = "stratus";
                try {
                    JSONObject input = dctx.getJsonInput();
                    String assetId = input.getString(JobConstants.TARGETS);

                    EntityResult result = StateServer.getInstance().asset(null, assetId, StateServer.SOURCE.DEFAULT);
                    Entity asset = result.getSingle();
                    owner = jsonResult.containsKey(JobConstants.OVERWRITE_OWNER)
                            ? jsonResult.getString(JobConstants.OVERWRITE_OWNER)
                            : asset.get(StateConstants.OWNER);
                } catch (Exception ignore) {
                }
                // skip ironic delete compute validation as it's using iass to do the compute delete operation
                if(StringUtils.endsWithIgnoreCase(owner, "ironic")) {
                	owner = "stratus";
                }
                ValidateIAASJobTask task = new ValidateIAASJobTask();
                JobConstants.TASKSTATUS status = task.execute(dctx);
                switch (status) {
                    case COMPLETED:
                        if (!dctx.isDone()) {
                            dctx.setCurrentStage(Stage.NOTIFY_CUSTOMER);
                        }
                        break;
                    case ERROR: case TIMEOUT:
                        if (!dctx.isDone()) {
                            dctx.setCurrentStage(Stage.ERROR);
                        }
                        break;
                    case CANCELLED:
                        if (!dctx.isDone()) {
                            dctx.setCurrentStage(Stage.CANCELLED);
                        }
                        break;
                    default: {
                        if (!dctx.isDone()) {
                        	dctx.delayJob(PaasContext.getIntProperty("job.validation.delay", 60));
                            dctx.setCurrentStage(Stage.VALIDATE_DELETE_COMPUTE);
                        }
                        break;
                    }
                }
//                ValidateIAASJobTask task = new ValidateIAASJobTask();
//                JobConstants.TASKSTATUS status = task.execute(dctx);
//                switch (status) {
//                    case COMPLETED:
//                        if (!dctx.isDone()) {
//                            dctx.setCurrentStage(Stage.NOTIFY_CUSTOMER);
//                        }
//                        break;
//                    case ERROR: case TIMEOUT:
//                        if (!dctx.isDone()) {
//                            dctx.setCurrentStage(Stage.ERROR);
//                        }
//                        break;
//                    case CANCELLED:
//                        if (!dctx.isDone()) {
//                            dctx.setCurrentStage(Stage.CANCELLED);
//                        }
//                        break;
//                    default: {
//                        if (!dctx.isDone()) {
//                            dctx.setCurrentStage(Stage.VALIDATE_DELETE_COMPUTE);
//                        }
//                        break;
//                    }
//                }
            }
            public Entity describe() {
                return ValidateIAASJobTask.describe();
            }
        },
        FLEXDOWN(32) {
            public void process(DeletecomputeContext dctx) throws Exception {
                FlexDownServerTask task = new FlexDownServerTask();
                if (task.execute(dctx)) {
                    if (!dctx.isDone()) {
                        dctx.delayJob(PaasContext.getIntProperty("job.flexdown.delay", 180));

                        dctx.setCurrentStage(Stage.VALIDATE_FLEXDOWN);
                    }
                } else {
                    dctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                Entity e = FlexDownServerTask.describe();
                DescribeUtils.noteDelay(e, PaasContext.getIntProperty("job.flexdown.delay", 180));
                return e;
            }
        },
        VALIDATE_FLEXDOWN(34) {
            public void process(DeletecomputeContext dctx) throws Exception {
                ValidatePAASJobTask task = new ValidatePAASJobTask();
                JobConstants.TASKSTATUS status = task.execute(dctx);
                switch (status) {
                    case COMPLETED: 
                        if (!dctx.isDone()) {
                            dctx.setCurrentStage(Stage.NOTIFY_CUSTOMER);
                        }
                        break;
                    case ERROR: case TIMEOUT:
                        if (!dctx.isDone()) {
                            dctx.setCurrentStage(Stage.ERROR);
                        }
                        break;
                    case CANCELLED:
                        if (!dctx.isDone()) {
                            dctx.setCurrentStage(Stage.CANCELLED);
                        }
                        break;
                    default: {
                        if (!dctx.isDone()) {
                            dctx.setCurrentStage(Stage.VALIDATE_FLEXDOWN);
                        }
                        break;
                    }
                }
            }
            public Entity describe() {
                return ValidatePAASJobTask.describe();
            }
        },
        NOTIFY_CUSTOMER(35) {
        	public void process(DeletecomputeContext hctx) throws Exception {
                NotifyCustomerTask task = new NotifyCustomerTask();
                if (task.execute(hctx)) {
                    if (!hctx.isDone()) {
                        hctx.setCurrentStage(Stage.DONE);
                    }
                } else {
                    hctx.setCurrentStage(Stage.ERROR);
                }
        	}
            public Entity describe() {
                return NotifyCustomerTask.describe();
            }
        },
        CANCEL_PENDING(40) {
            public void process(DeletecomputeContext dctx) throws Exception {
                CancelPendingTask task = new CancelPendingTask();
                JobConstants.TASKSTATUS status = task.execute(dctx);
                switch (status) {
                    case CANCELLED:
                        dctx.setCurrentStage(Stage.CANCELLED);
                        break;
                    case ERROR:
                    case TIMEOUT: 
                        dctx.setCurrentStage(Stage.ERROR);
                        break;
                    case COMPLETED:
                        // Cancel came too late, job completed
                        dctx.setCurrentStage(Stage.DONE);
                    default:
                        if (!dctx.isDone()) {
                            dctx.setCurrentStage(Stage.CANCEL_PENDING);
                        }
                        break;
                }
            }
            public Entity describe() {
                return null;
            }
        },
        DONE(50) {
            public void process(DeletecomputeContext dctx) throws Exception {
            		//power off the TR asset as it is deleted successfully
            		PoweroffTechRefreshAssetTask ptask = new PoweroffTechRefreshAssetTask();
            		ptask.execute(dctx);

                DoneTask task = new DoneTask();
                task.execute(dctx);
                CleanupTask cleanuptask = new CleanupTask();
                cleanuptask.execute(dctx);
                if (dctx.hasNodeServer()) {
                    MessagingManager.getInstance().send(MessagingManager.CATEGORY.remediate,
                        MessagingManager.TYPE.SERVER, dctx.getNodeServer(),
                        dctx.describe(true, new String[]{JobConstants.COMPUTETYPE,
                            JobConstants.FORCE}),
                        dctx.getJobStateData().getOwner());
                }
            }
            public Entity describe() {
                return DoneTask.describe();
            }
        },
        ERROR(60) {
            public void process(DeletecomputeContext dctx) throws Exception {
                ErrorTask task = new ErrorTask();
                task.execute(dctx);
                CleanupTask cleanuptask = new CleanupTask();
                cleanuptask.execute(dctx);
                if (dctx.hasNodeServer()) {
                    MessagingManager.getInstance().send(MessagingManager.CATEGORY.remediate,
                        MessagingManager.TYPE.SERVER, dctx.getNodeServer(),
                        dctx.describe(false, new String[]{JobConstants.COMPUTETYPE, 
                            JobConstants.FORCE}),
                        dctx.getJobStateData().getOwner());
                }
            }
            public Entity describe() {
                return null;
            }
        },
        CANCELLED(70) {
            public void process(DeletecomputeContext dctx) throws Exception {
                CancelTask task = new CancelTask();
                task.execute(dctx);
                CleanupTask cleanuptask = new CleanupTask();
                cleanuptask.execute(dctx);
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
