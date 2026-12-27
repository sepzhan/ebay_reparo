package com.ebay.cloud.reparo.jobs.restartservice;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;

import net.sf.json.JSONObject;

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
import com.ebay.cloud.reparo.jobs.tasks.RestartServiceTask;
import com.ebay.cloud.reparo.jobs.tasks.TrafficDisableTask;
import com.ebay.cloud.reparo.jobs.tasks.ValidateAgentStatusTask;
import com.ebay.cloud.reparo.messaging.MessagingManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobStage;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.util.LOG;

/**
 * RestartService Context and State Machine
 */
public class RestartServiceContext extends JobContext
{
    public RestartServiceContext(final ExecutionContext ctx, final SchedulerManager scheduler)
        throws Exception {
        super(ctx, scheduler, "RestartService");
    }

    public void setCurrentStage(Stage restartServiceStage) {
        LOG.DEBUG(this, String.format("Job {%s} status is: {%s} nextStage is {%s}",
            getJobId(), getJobStatus(), restartServiceStage));
        m_context.getJobStateData().setJobStage(restartServiceStage.code());
    }

    public Stage getCurrentStage() {
        Stage restartServiceStage = Stage.lookup(m_context.getJobStateData().getJobStage());
        if (restartServiceStage == null)
            restartServiceStage = Stage.INITIAL;
        LOG.DEBUG(this, String.format("Job {%s} execution status {%s} stage {%s}",
            getJobId(), getJobStatus(), restartServiceStage));
        return restartServiceStage;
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
    ** RestartService State Machine
    */
    public interface RestartServiceAPI extends JobStage {
        // Process the task
        void process(RestartServiceContext xctx) throws Exception;
    }

    public enum Stage implements RestartServiceAPI { //NOSONAR
        INITIAL(10) {
            public void process(RestartServiceContext xctx) throws Exception {
                InitialTask task = new InitialTask();
                if (task.execute(xctx)) {
                    if (!xctx.isDone()) {
                        xctx.setCurrentStage(Stage.TRAFFICDISABLE);
                    }
                } else {
                    xctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                return InitialTask.describe();
            }
        },
        TRAFFICDISABLE(20) {
            public void process(RestartServiceContext xctx) throws Exception {
                TrafficDisableTask task = new TrafficDisableTask();
                if (task.execute(xctx)) {
                    if (!xctx.isDone()) {
                        xctx.setCurrentStage(Stage.RESTARTSERVICE);
                    }
                } else {
                    xctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                return TrafficDisableTask.describe();
            }
        },
        RESTARTSERVICE(30) {
            public void process(RestartServiceContext xctx) throws Exception {
                RestartServiceTask task = new RestartServiceTask();
                if (task.execute(xctx)) {
                    if (!xctx.isDone()) {
                    	xctx.delayJob(PaasContext.getIntProperty("job.restartservice.delay", 120));
                        xctx.setCurrentStage(Stage.VALIDATE_ACTIVATE);
                    }
                } else {
                    xctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                Entity e = RestartServiceTask.describe();
                DescribeUtils.noteDelay(e, PaasContext.getIntProperty("job.restartservice.delay", 120));
                return e;
            }
        },
        VALIDATE_ACTIVATE(40) {
            public void process(RestartServiceContext xctx) throws Exception {
                ValidateAgentStatusTask task = new ValidateAgentStatusTask();
                JobConstants.TASKSTATUS status = task.execute(xctx);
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
                            xctx.setCurrentStage(Stage.VALIDATE_ACTIVATE);
                        }
                        break;
                    }
                }
            }
            public Entity describe() {
                return ValidateAgentStatusTask.describe();
            }
        },
        CANCEL_PENDING(60) {
            public void process(RestartServiceContext xctx) throws Exception {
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
        DONE(70) {
            public void process(RestartServiceContext xctx) throws Exception {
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
        ERROR(80) {
            public void process(RestartServiceContext xctx) throws Exception {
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
        CANCELLED(90) {
            public void process(RestartServiceContext xctx) throws Exception {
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
