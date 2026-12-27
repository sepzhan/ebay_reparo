package com.ebay.cloud.reparo.jobs.lbms;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.tasks.CancelPendingTask;
import com.ebay.cloud.reparo.jobs.tasks.CancelTask;
import com.ebay.cloud.reparo.jobs.tasks.CleanupTask;
import com.ebay.cloud.reparo.jobs.tasks.DoneTask;
import com.ebay.cloud.reparo.jobs.tasks.ErrorTask;
import com.ebay.cloud.reparo.jobs.tasks.InitialTask;
import com.ebay.cloud.reparo.jobs.tasks.LoadBalancerTask;
import com.ebay.cloud.reparo.messaging.MessagingManager;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobStage;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.util.LOG;

public class LoadBalancerContext extends JobContext {
    public LoadBalancerContext(final ExecutionContext ctx, final SchedulerManager scheduler) throws Exception {
        super(ctx, scheduler, "LoadBalancer");
    }

    public void setCurrentStage(Stage loadBalancerStage) {
        LOG.DEBUG(this, String.format("Job {%s} status is: {%s} nextStage is {%s}", getJobId(), getJobStatus(), loadBalancerStage));
        m_context.getJobStateData().setJobStage(loadBalancerStage.code());
    }

    public Stage getCurrentStage() {
        Stage loadBalancerStage = Stage.lookup(m_context.getJobStateData().getJobStage());
        if (loadBalancerStage == null) {
            loadBalancerStage = Stage.INITIAL;
        }
        LOG.DEBUG(this, String.format("Job {%s} execution status {%s} stage {%s}", getJobId(), getJobStatus(), loadBalancerStage));
        return loadBalancerStage;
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
    ** LoadBalancer State Machine
    */
    public interface LoadBalancerAPI extends JobStage {
        // Process the task
        void process(LoadBalancerContext xctx) throws Exception;
    }

    public enum Stage implements LoadBalancerAPI { //NOSONAR
        INITIAL(10) {
            public void process(LoadBalancerContext xctx) throws Exception {
                InitialTask task = new InitialTask();
                if (task.execute(xctx)) {
                    if (!xctx.isDone()) {
                        xctx.setCurrentStage(Stage.LOAD_BALANCER);
                    }
                } else {
                    xctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                return InitialTask.describe();
            }
        },
        LOAD_BALANCER(20) {
            public void process(LoadBalancerContext xctx) throws Exception {
                LoadBalancerTask task = new LoadBalancerTask(true);
                if (task.execute(xctx)) {
                    if (!xctx.isDone()) {
                        xctx.setCurrentStage(Stage.DONE);
                    }
                } else {
                    xctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                return LoadBalancerTask.describe();
            }
        },
        CANCEL_PENDING(30) {
            public void process(LoadBalancerContext xctx) throws Exception {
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
        DONE(40) {
            public void process(LoadBalancerContext xctx) throws Exception {
                DoneTask task = new DoneTask();
                task.execute(xctx);
                CleanupTask cleanuptask = new CleanupTask();
                cleanuptask.execute(xctx);
                MessagingManager.getInstance().send(MessagingManager.CATEGORY.remediate,
                    MessagingManager.TYPE.SERVER, xctx.getNodeServer(),
                    xctx.describe(true, new String[]{JobConstants.LBENABLE}),
                    xctx.getJobStateData().getOwner());
            }
            public Entity describe() {
                return DoneTask.describe();
            }
        },
        ERROR(50) {
            public void process(LoadBalancerContext xctx) throws Exception {
                ErrorTask task = new ErrorTask();
                task.execute(xctx);
                CleanupTask cleanuptask = new CleanupTask();
                cleanuptask.execute(xctx);
                MessagingManager.getInstance().send(MessagingManager.CATEGORY.remediate,
                    MessagingManager.TYPE.SERVER, xctx.getNodeServer(),
                    xctx.describe(false, new String[]{JobConstants.LBENABLE}),
                    xctx.getJobStateData().getOwner());
            }
            public Entity describe() {
                return null;
            }
        },
        CANCELLED(60) {
            public void process(LoadBalancerContext xctx) throws Exception {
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
