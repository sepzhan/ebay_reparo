package com.ebay.cloud.reparo.jobs.testvm;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.deletecompute.DeletecomputeContext;
import com.ebay.cloud.reparo.jobs.reset.ResetAssetContext;
import com.ebay.cloud.reparo.jobs.reset.ResetAssetContext.Stage;
import com.ebay.cloud.reparo.jobs.tasks.CancelPendingTask;
import com.ebay.cloud.reparo.jobs.tasks.CancelTask;
import com.ebay.cloud.reparo.jobs.tasks.CleanupTask;
import com.ebay.cloud.reparo.jobs.tasks.CreateVMTask;
import com.ebay.cloud.reparo.jobs.tasks.DeleteComputeTask;
import com.ebay.cloud.reparo.jobs.tasks.DoneTask;
import com.ebay.cloud.reparo.jobs.tasks.ErrorTask;
import com.ebay.cloud.reparo.jobs.tasks.InitialTask;
import com.ebay.cloud.reparo.jobs.tasks.PoweroffTask;
import com.ebay.cloud.reparo.jobs.tasks.PoweronTask;
import com.ebay.cloud.reparo.jobs.tasks.ValidateIAASJobTask;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobStage;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.util.LOG;


/**
 * TestVMContext and State Machine
 */
public class TestVMContext extends JobContext
{
    public TestVMContext(final ExecutionContext ctx, final SchedulerManager scheduler)
        throws Exception {
        super(ctx, scheduler, "TestVM");
    }

    public void setCurrentStage(Stage testVMStage) {
        LOG.DEBUG(this, String.format("Job {%s} status is: {%s} nextStage is {%s}",
            getJobId(), getJobStatus(), testVMStage));
        m_context.getJobStateData().setJobStage(testVMStage.code());
    }

    public Stage getCurrentStage() {
        Stage testVMStage = Stage.lookup(m_context.getJobStateData().getJobStage());
        if (testVMStage == null)
            testVMStage = Stage.INITIAL;
        LOG.DEBUG(this, String.format("Job {%s} execution status {%s} stage {%s}",
            getJobId(), getJobStatus(), testVMStage));
        return testVMStage;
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
    ** TestVM State Machine
    */
    public interface TestVMAPI extends JobStage {
        // Process the task
        void process(TestVMContext tctx) throws Exception;
    }

    public enum Stage implements TestVMAPI { //NOSONAR
        INITIAL(10) {
            public void process(TestVMContext tctx) throws Exception {
                InitialTask task = new InitialTask();
                if (task.execute(tctx)) {
                    if (!tctx.isDone()) {
                        tctx.setCurrentStage(Stage.CREATE_VM);
                    }
                } else {
                    tctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                return InitialTask.describe();
            }
        },
        CREATE_VM(20) {
            public void process(TestVMContext tctx) throws Exception {
                CreateVMTask task = new CreateVMTask();
                if (task.execute(tctx)) {
                    if (!tctx.isDone()) {
                        tctx.delayJob(PaasContext.getIntProperty("job.compute.delay", 300));
                        tctx.setCurrentStage(Stage.VALIDATE_CREATE_VM);
                    }
                } else {
                    tctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                Entity e = CreateVMTask.describe();
                DescribeUtils.noteDelay(e, PaasContext.getIntProperty("job.compute.delay", 300));
                return e;
            }
        },
        VALIDATE_CREATE_VM(30) {
            public void process(TestVMContext tctx) throws Exception {
                ValidateIAASJobTask task = new ValidateIAASJobTask();
                JobConstants.TASKSTATUS status = task.execute(tctx);
                switch (status) {
                    case COMPLETED:
                        if (!tctx.isDone()) {
                            tctx.setCurrentStage(Stage.DELETE_VM);
                        }
                        break;
                    case ERROR: case TIMEOUT:
                        if (!tctx.isDone()) {
                            tctx.setCurrentStage(Stage.ERROR);
                        }
                        break;
                    case CANCELLED:
                        if (!tctx.isDone()) {
                            tctx.setCurrentStage(Stage.CANCELLED);
                        }
                        break;
                    default: {
                        if (!tctx.isDone()) {
                            tctx.setCurrentStage(Stage.VALIDATE_CREATE_VM);
                        }
                        break;
                    }
                }
            }
            public Entity describe() {
                return ValidateIAASJobTask.describe();
            }
        },
        DELETE_VM(40) {
            public void process(TestVMContext tctx) throws Exception {
                DeleteComputeTask task = new DeleteComputeTask();
                if (task.execute(tctx)) {
                    if (!tctx.isDone()) {
                        tctx.delayJob(PaasContext.getIntProperty("job.deletecompute.delay", 300));
                        tctx.setCurrentStage(Stage.VALIDATE_DELETE_VM);
                    }
                } else {
                    tctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                Entity e = DeleteComputeTask.describe();
                DescribeUtils.noteDelay(e, PaasContext.getIntProperty("job.deletecompute.delay", 300));
                return e;
            }
        },  
        VALIDATE_DELETE_VM(50) {
            public void process(TestVMContext tctx) throws Exception {
                ValidateIAASJobTask task = new ValidateIAASJobTask();
                JobConstants.TASKSTATUS status = task.execute(tctx);
                switch (status) {
                    case COMPLETED:
                        if (!tctx.isDone()) {
                            tctx.setCurrentStage(Stage.DONE);
                        }
                        break;
                    case ERROR: case TIMEOUT:
                        if (!tctx.isDone()) {
                            tctx.setCurrentStage(Stage.ERROR);
                        }
                        break;
                    case CANCELLED:
                        if (!tctx.isDone()) {
                            tctx.setCurrentStage(Stage.CANCELLED);
                        }
                        break;
                    default: {
                        if (!tctx.isDone()) {
                            tctx.setCurrentStage(Stage.VALIDATE_DELETE_VM);
                        }
                        break;
                    }
                }
            }
            public Entity describe() {
                return ValidateIAASJobTask.describe();
            }
        },
        CANCEL_PENDING(60) {
            public void process(TestVMContext tctx) throws Exception {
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
        DONE(70) {
            public void process(TestVMContext tctx) throws Exception {
                DoneTask task = new DoneTask();
                task.execute(tctx);
                CleanupTask cleanuptask = new CleanupTask();
                cleanuptask.execute(tctx);
            }
            public Entity describe() {
                return DoneTask.describe();
            }
        },
        ERROR(80) {
            public void process(TestVMContext tctx) throws Exception {
                ErrorTask task = new ErrorTask();
                task.execute(tctx);
                CleanupTask cleanuptask = new CleanupTask();
                cleanuptask.execute(tctx);
            }
            public Entity describe() {
                return null;
            }
        },
        CANCELLED(90) {
            public void process(TestVMContext tctx) throws Exception {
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
