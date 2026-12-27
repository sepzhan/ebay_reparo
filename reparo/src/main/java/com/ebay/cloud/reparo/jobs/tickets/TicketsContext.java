package com.ebay.cloud.reparo.jobs.tickets;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.tasks.CancelPendingTask;
import com.ebay.cloud.reparo.jobs.tasks.CancelTask;
import com.ebay.cloud.reparo.jobs.tasks.CleanupTask;
import com.ebay.cloud.reparo.jobs.tasks.TicketTask;
import com.ebay.cloud.reparo.jobs.tasks.DoneTask;
import com.ebay.cloud.reparo.jobs.tasks.ErrorTask;
import com.ebay.cloud.reparo.jobs.tasks.InitialTask;
import com.ebay.cloud.reparo.messaging.MessagingManager;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobStage;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.util.LOG;


/**
 * TicketsContext and State Machine
 */
public class TicketsContext extends JobContext
{
    public TicketsContext(final ExecutionContext ctx, final SchedulerManager scheduler)
        throws Exception {
        super(ctx, scheduler, "Tickets");
    }

    public void setCurrentStage(Stage ticketsStage) {
        LOG.DEBUG(this, String.format("Job {%s} status is: {%s} nextStage is {%s}",
            getJobId(), getJobStatus(), ticketsStage));
        m_context.getJobStateData().setJobStage(ticketsStage.code());
    }

    public Stage getCurrentStage() {
        Stage ticketsStage = Stage.lookup(m_context.getJobStateData().getJobStage());
        if (ticketsStage == null)
            ticketsStage = Stage.INITIAL;
        LOG.DEBUG(this, String.format("Job {%s} execution status {%s} stage {%s}",
            getJobId(), getJobStatus(), ticketsStage));
        return ticketsStage;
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
    ** Tickets State Machine
    */
    public interface TicketsAPI extends JobStage {
        // Process the task
        void process(TicketsContext tctx) throws Exception;
    }

    public enum Stage implements TicketsAPI { //NOSONAR
        INITIAL(10) {
            public void process(TicketsContext tctx) throws Exception {
                InitialTask task = new InitialTask();
                if (task.execute(tctx)) {
                    if (!tctx.isDone()) {
                        tctx.setCurrentStage(Stage.CREATE_TICKET);
                    }
                } else {
                    tctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                return InitialTask.describe();
            }
        },
        CREATE_TICKET(20) {
            public void process(TicketsContext tctx) throws Exception {
                TicketTask task = new TicketTask();
                if (task.execute(tctx)) {
                    if (!tctx.isDone()) {
                        tctx.setCurrentStage(Stage.DONE);
                    }
                } else {
                    tctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                return TicketTask.describe();
            }
        },
        CANCEL_PENDING(30) {
            public void process(TicketsContext tctx) throws Exception {
                CancelPendingTask task = new CancelPendingTask();
                JobConstants.TASKSTATUS status = task.execute(tctx);
                switch (status) {
                    case CANCELLED:
                        tctx.setCurrentStage(Stage.CANCELLED);
                        break;
                    case ERROR:
                    case TIMEOUT: 
                        tctx.setCurrentStage(Stage.ERROR);
                        break;
                    case COMPLETED:
                        // Cancel came too late, job completed
                        tctx.setCurrentStage(Stage.DONE);
                    default:
                        if (!tctx.isDone()) {
                            tctx.setCurrentStage(Stage.CANCEL_PENDING);
                        }
                        break;
                }
            }
            public Entity describe() {
                return null;
            }
        },
        DONE(40) {
            public void process(TicketsContext tctx) throws Exception {
                DoneTask task = new DoneTask();
                task.execute(tctx);
                CleanupTask cleanuptask = new CleanupTask();
                cleanuptask.execute(tctx);
                MessagingManager.getInstance().send(MessagingManager.CATEGORY.remediate,
                    MessagingManager.TYPE.ASSET, tctx.getTarget(),
                    tctx.describe(true, null),
                    tctx.getJobStateData().getOwner());
            }
            public Entity describe() {
                return DoneTask.describe();
            }
        },
        ERROR(50) {
            public void process(TicketsContext tctx) throws Exception {
                ErrorTask task = new ErrorTask();
                task.execute(tctx);
                CleanupTask cleanuptask = new CleanupTask();
                cleanuptask.execute(tctx);
                MessagingManager.getInstance().send(MessagingManager.CATEGORY.remediate,
                    MessagingManager.TYPE.ASSET, tctx.getTarget(),
                    tctx.describe(false, null),
                    tctx.getJobStateData().getOwner());
            }
            public Entity describe() {
                return null;
            }
        },
        CANCELLED(60) {
            public void process(TicketsContext tctx) throws Exception {
                CancelTask task = new CancelTask();
                task.execute(tctx);
                CleanupTask cleanuptask = new CleanupTask();
                cleanuptask.execute(tctx);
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
