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
import com.ebay.cloud.reparo.jobs.tasks.CancelPendingTask;
import com.ebay.cloud.reparo.jobs.tasks.CancelTask;
import com.ebay.cloud.reparo.jobs.tasks.CleanupTask;
import com.ebay.cloud.reparo.jobs.tasks.DoneTask;
import com.ebay.cloud.reparo.jobs.tasks.ErrorTask;
import com.ebay.cloud.reparo.jobs.tasks.InitialTask;
import com.ebay.cloud.reparo.jobs.tasks.BiosBootTask;
import com.ebay.cloud.reparo.messaging.MessagingManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobStage;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.util.LOG;


/**
 * Boot to Bios Context and State Machine
 */
public class BiosBootContext extends JobContext
{
    public BiosBootContext(final ExecutionContext ctx, final SchedulerManager scheduler)
        throws Exception {
        super(ctx, scheduler, "BiosBootJob");
    }

    public void setCurrentStage(Stage biosBootStage) {
        LOG.DEBUG(this, String.format("Job {%s} status is: {%s} nextStage is {%s}",
            getJobId(), getJobStatus(), biosBootStage));
        m_context.getJobStateData().setJobStage(biosBootStage.code());
    }

    public Stage getCurrentStage() {
        Stage biosBootStage = Stage.lookup(m_context.getJobStateData().getJobStage());
        if (biosBootStage == null)
            biosBootStage = Stage.INITIAL;
        LOG.DEBUG(this, String.format("Job {%s} execution status {%s} stage {%s}",
            getJobId(), getJobStatus(), biosBootStage));
        return biosBootStage;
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
    ** Bios Boot State Machine
    */
    public interface BiosBootAPI extends JobStage {
        // Process the task
        void process(BiosBootContext bctx) throws Exception;
    }

    public enum Stage implements BiosBootAPI { //NOSONAR
        INITIAL(10) {
            public void process(BiosBootContext bctx) throws Exception {
                InitialTask task = new InitialTask();
                if (task.execute(bctx)) {
                    if (!bctx.isDone()) {
                        bctx.setCurrentStage(Stage.BIOS_BOOT);
                    }
                } else {
                    bctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                return InitialTask.describe();
            }
        },
        BIOS_BOOT(20) {
            public void process(BiosBootContext bctx) throws Exception {
                BiosBootTask task = new BiosBootTask();
                if (task.execute(bctx)) {
                    if (!bctx.isDone()) {
                        bctx.setCurrentStage(Stage.DONE);
                    }
                } else {
                    bctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                return BiosBootTask.describe();
            }
        },  
        CANCEL_PENDING(30) {
            public void process(BiosBootContext bctx) throws Exception {
                CancelPendingTask task = new CancelPendingTask();
                JobConstants.TASKSTATUS status = task.execute(bctx);
                switch (status) {
                    case CANCELLED:
                        bctx.setCurrentStage(Stage.CANCELLED);
                        break;
                    case ERROR:
                    case TIMEOUT: 
                        bctx.setCurrentStage(Stage.ERROR);
                        break;
                    case COMPLETED:
                        // Cancel came too late, job completed
                        bctx.setCurrentStage(Stage.DONE);
                    default:
                        if (!bctx.isDone()) {
                            bctx.setCurrentStage(Stage.CANCEL_PENDING);
                        }
                        break;
                }
            }
            public Entity describe() {
                return null;
            }
        },
        DONE(40) {
            public void process(BiosBootContext bctx) throws Exception {
                DoneTask task = new DoneTask();
                task.execute(bctx);
                CleanupTask cleanuptask = new CleanupTask();
                cleanuptask.execute(bctx);
                MessagingManager.getInstance().send(MessagingManager.CATEGORY.remediate,
                    MessagingManager.TYPE.ASSET, bctx.getTarget(),
                    bctx.describe(true, new String[]{JobConstants.BMC_IP}),
                    bctx.getJobStateData().getOwner());
            }
            public Entity describe() {
                return DoneTask.describe();
            }
        },
        ERROR(50) {
            public void process(BiosBootContext bctx) throws Exception {
                ErrorTask task = new ErrorTask();
                task.execute(bctx);
                CleanupTask cleanuptask = new CleanupTask();
                cleanuptask.execute(bctx);
                MessagingManager.getInstance().send(MessagingManager.CATEGORY.remediate,
                    MessagingManager.TYPE.ASSET, bctx.getTarget(),
                    bctx.describe(false, new String[]{JobConstants.BMC_IP}),
                    bctx.getJobStateData().getOwner());
            }
            public Entity describe() {
                return null;
            }
        },
        CANCELLED(60) {
            public void process(BiosBootContext bctx) throws Exception {
                CancelTask task = new CancelTask();
                task.execute(bctx);
                CleanupTask cleanuptask = new CleanupTask();
                cleanuptask.execute(bctx);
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
