package com.ebay.cloud.reparo.jobs.decommission;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.tasks.CancelPendingTask;
import com.ebay.cloud.reparo.jobs.tasks.CancelTask;
import com.ebay.cloud.reparo.jobs.tasks.CleanupTask;
import com.ebay.cloud.reparo.jobs.tasks.CreateTopologyTask;
import com.ebay.cloud.reparo.jobs.tasks.DecommissionAppTask;
import com.ebay.cloud.reparo.jobs.tasks.DecommissionEnvironmentTask;
import com.ebay.cloud.reparo.jobs.tasks.DoneTask;
import com.ebay.cloud.reparo.jobs.tasks.ErrorTask;
import com.ebay.cloud.reparo.jobs.tasks.InitialTask;
import com.ebay.cloud.reparo.jobs.tasks.ValidatePAASJobTask;
import com.ebay.cloud.reparo.messaging.MessagingManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobStage;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.util.LOG;


/**
 * Decommission Context and State Machine
 */
public class DecommissionAppContext extends JobContext
{
    public DecommissionAppContext(final ExecutionContext ctx, final SchedulerManager scheduler)
        throws Exception {
        super(ctx, scheduler, "Decommission");
    }

    public void setCurrentStage(Stage decommissionAppStage) {
        LOG.DEBUG(this, String.format("Job {%s} status is: {%s} nextStage is {%s}",
            getJobId(), getJobStatus(), decommissionAppStage));
        m_context.getJobStateData().setJobStage(decommissionAppStage.code());
    }

    public Stage getCurrentStage() {
        Stage decommissionAppStage = Stage.lookup(m_context.getJobStateData().getJobStage());
        if (decommissionAppStage == null)
            decommissionAppStage = Stage.INITIAL;
        LOG.DEBUG(this, String.format("Job {%s} execution status {%s} stage {%s}",
            getJobId(), getJobStatus(), decommissionAppStage));
        return decommissionAppStage;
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
    ** DecommissionApp State Machine
    */
    public interface DecommissionAppAPI extends JobStage {
        // Process the task
        void process(DecommissionAppContext xctx) throws Exception;
    }

    public enum Stage implements DecommissionAppAPI { //NOSONAR
        INITIAL(10) {
            public void process(DecommissionAppContext dctx) throws Exception {
                InitialTask task = new InitialTask();
                if (task.execute(dctx)) {
                    if (!dctx.isDone()) {
                        if (dctx.hasTopology()) {
                            dctx.setCurrentStage(Stage.DECOMMISSION_APP);
                        } else {
                            dctx.setCurrentStage(Stage.CREATE_TOPOLOGY);
                        }       
                    }
                } else {
                    dctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                return InitialTask.describe();
            }
        },
        DECOMMISSION_APP(20) {
            public void process(DecommissionAppContext dctx) throws Exception {
                DecommissionAppTask task = new DecommissionAppTask();
                if (task.execute(dctx)) {
                    if (!dctx.isDone()) {
                        dctx.setCurrentStage(Stage.VALIDATE_DECOMMISSION_APP);
                    }
                }
            }
            public Entity describe() {
                Entity e = DecommissionAppTask.describe();
                DescribeUtils.addCondition(e, Stage.CREATE_TOPOLOGY.toString(),
                    "If the application does not have a topology, call PAAS to create the toplogy and then retry decommission app.");
                return e;
            }
        },        
        VALIDATE_DECOMMISSION_APP(30) {
            public void process(DecommissionAppContext dctx) throws Exception {
                ValidatePAASJobTask task = new ValidatePAASJobTask();
                JobConstants.TASKSTATUS status = task.execute(dctx);
                switch (status) {
                    case COMPLETED: 
                        if (!dctx.isDone()) {
                            dctx.setCurrentStage(Stage.DECOMMISSION_ENVIRONMENT);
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
                            dctx.setCurrentStage(Stage.VALIDATE_DECOMMISSION_APP);
                        }
                        break;
                    }
                }
            }
            public Entity describe() {
                return ValidatePAASJobTask.describe();
            }
        },   
        DECOMMISSION_ENVIRONMENT(40) {
            public void process(DecommissionAppContext dctx) throws Exception {
                
                DecommissionEnvironmentTask task = new DecommissionEnvironmentTask();
                if (task.execute(dctx)) {
                    if (!dctx.isDone()) {
                        dctx.setCurrentStage(Stage.DONE);
                    }
                } else {
                    dctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                return DecommissionEnvironmentTask.describe();
            }
        },
        CREATE_TOPOLOGY(50) {
            public void process(DecommissionAppContext dctx) throws Exception {
                CreateTopologyTask task = new CreateTopologyTask();
                if (task.execute(dctx)) {
                    if (!dctx.isDone()) {
                        dctx.setCurrentStage(Stage.VALIDATE_CREATE_TOPOLOGY);
                    }
                } else {
                    dctx.setCurrentStage(Stage.ERROR);
                }
            } 
            public Entity describe() {
                return CreateTopologyTask.describe();
            }
        },
        VALIDATE_CREATE_TOPOLOGY(55) {
            public void process(DecommissionAppContext dctx) throws Exception {
                ValidatePAASJobTask task = new ValidatePAASJobTask();
                JobConstants.TASKSTATUS status = task.execute(dctx);
                switch (status) {
                    case COMPLETED: 
                        if (!dctx.isDone()) {
                            dctx.setCurrentStage(Stage.DECOMMISSION_APP);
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
                            dctx.setCurrentStage(Stage.VALIDATE_CREATE_TOPOLOGY);
                        }
                        break;
                    }
                }
            }
            public Entity describe() {
                return ValidatePAASJobTask.describe();
            }
        }, 
        CANCEL_PENDING(60) {
            public void process(DecommissionAppContext dctx) throws Exception {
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
        DONE(70) {
            public void process(DecommissionAppContext dctx) throws Exception {
                DoneTask task = new DoneTask();
                task.execute(dctx);
                CleanupTask cleanuptask = new CleanupTask();
                cleanuptask.execute(dctx);
                String applabel = dctx.getInputKey(JobConstants.APP_SERVICE_LABEL);
                if (!StringUtils.isBlank(applabel)) {
                    MessagingManager.getInstance().send(MessagingManager.CATEGORY.decom,
                        MessagingManager.TYPE.APP, applabel,
                        dctx.describe(true, new String[]{JobConstants.VM_TARGETS}),
                        dctx.getJobStateData().getOwner());
                }
            }
            public Entity describe() {
                return DoneTask.describe();
            }
        },
        ERROR(80) {
            public void process(DecommissionAppContext dctx) throws Exception {
                ErrorTask task = new ErrorTask();
                task.execute(dctx);
                CleanupTask cleanuptask = new CleanupTask();
                cleanuptask.execute(dctx);
                String applabel = dctx.getInputKey(JobConstants.APP_SERVICE_LABEL);
                if (!StringUtils.isBlank(applabel)) {
                    MessagingManager.getInstance().send(MessagingManager.CATEGORY.decom,
                        MessagingManager.TYPE.APP, applabel,
                        dctx.describe(false, new String[]{JobConstants.VM_TARGETS}),
                        dctx.getJobStateData().getOwner());
                }
            }
            public Entity describe() {
                return null;
            }
        },
        CANCELLED(90) {
            public void process(DecommissionAppContext dctx) throws Exception {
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
