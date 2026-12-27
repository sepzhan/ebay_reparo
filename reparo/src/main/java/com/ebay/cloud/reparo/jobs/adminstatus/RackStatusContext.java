package com.ebay.cloud.reparo.jobs.adminstatus;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;

import org.apache.commons.lang.StringUtils;

import net.sf.json.JSONObject;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.JobUtil;
import com.ebay.cloud.reparo.jobs.tasks.RackStatusTask;
import com.ebay.cloud.reparo.jobs.tasks.CancelPendingTask;
import com.ebay.cloud.reparo.jobs.tasks.CancelTask;
import com.ebay.cloud.reparo.jobs.tasks.CleanupTask;
import com.ebay.cloud.reparo.jobs.tasks.DoneTask;
import com.ebay.cloud.reparo.jobs.tasks.ErrorTask;
import com.ebay.cloud.reparo.jobs.tasks.InitialTask;
import com.ebay.cloud.reparo.messaging.MessagingManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobStage;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.util.LOG;

/**
 * RackStatus Context and State Machine
 */
public class RackStatusContext extends JobContext
{
    public RackStatusContext(final ExecutionContext ctx, final SchedulerManager scheduler)
        throws Exception {
        super(ctx, scheduler, "RackStatus");
    }

    public void setCurrentStage(Stage rackStatusStage) {
        LOG.DEBUG(this, String.format("Job {%s} status is: {%s} nextStage is {%s}",
            getJobId(), getJobStatus(), rackStatusStage));
        m_context.getJobStateData().setJobStage(rackStatusStage.code());
    }

    public Stage getCurrentStage() {
        Stage rackStatusStage = Stage.lookup(m_context.getJobStateData().getJobStage());
        if (rackStatusStage == null)
            rackStatusStage = Stage.INITIAL;
        LOG.DEBUG(this, String.format("Job {%s} execution status {%s} stage {%s}",
            getJobId(), getJobStatus(), rackStatusStage));
        return rackStatusStage;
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
    ** RackStatus State Machine
    */
    public interface RackStatusAPI extends JobStage {
        // Process the task
        void process(RackStatusContext rctx) throws Exception;
    }

    public enum Stage implements RackStatusAPI { //NOSONAR
        INITIAL(10) {
            public void process(RackStatusContext rctx) throws Exception {
                InitialTask task = new InitialTask();
                if (task.execute(rctx)) {
                    if (!rctx.isDone()) {
                        rctx.setCurrentStage(RACKSTATUS);
                    }
                } else {
                    rctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                return InitialTask.describe();
            }
        },
        RACKSTATUS(20) {
            public void process(RackStatusContext rctx) throws Exception {
                RackStatusTask task = new RackStatusTask();
                if (task.execute(rctx)) {
                    if (!rctx.isDone()) {
                        rctx.setCurrentStage(Stage.DONE);
                    }
                } else {
                    rctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                return RackStatusTask.describe();
            }
        },
        CANCEL_PENDING(30) {
            public void process(RackStatusContext rctx) throws Exception {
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
        DONE(40) {
            public void process(RackStatusContext rctx) throws Exception {
                DoneTask task = new DoneTask();
                task.execute(rctx);
                CleanupTask cleanuptask = new CleanupTask();
                cleanuptask.execute(rctx);
                MessagingManager.getInstance().send(MessagingManager.CATEGORY.remediate,
                    MessagingManager.TYPE.RACK, rctx.getTarget(),
                    rctx.describe(true, new String[]{JobConstants.RACKSTATUS}),
                    rctx.getJobStateData().getOwner());
            }
            public Entity describe() {
                return DoneTask.describe();
            }
        },
        ERROR(50) {
            public void process(RackStatusContext rctx) throws Exception {
                ErrorTask task = new ErrorTask();
                task.execute(rctx);
                CleanupTask cleanuptask = new CleanupTask();
                cleanuptask.execute(rctx);
                MessagingManager.getInstance().send(MessagingManager.CATEGORY.remediate,
                    MessagingManager.TYPE.RACK, rctx.getTarget(),
                    rctx.describe(false, new String[]{JobConstants.RACKSTATUS}),
                    rctx.getJobStateData().getOwner());
            }
            public Entity describe() {
                return null;
            }
        },
        CANCELLED(60) {
            public void process(RackStatusContext rctx) throws Exception {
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
