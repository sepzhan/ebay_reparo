package com.ebay.cloud.reparo.jobs.nodelom;


import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.bootstrap.BootstrapContext;
import com.ebay.cloud.reparo.jobs.bootstrap.BootstrapContext.Stage;
import com.ebay.cloud.reparo.jobs.tasks.CancelPendingTask;
import com.ebay.cloud.reparo.jobs.tasks.CancelTask;
import com.ebay.cloud.reparo.jobs.tasks.CleanupTask;
import com.ebay.cloud.reparo.jobs.tasks.CreateLomNodeTask;
import com.ebay.cloud.reparo.jobs.tasks.CreateRelationshipsTask;
import com.ebay.cloud.reparo.jobs.tasks.DoneTask;
import com.ebay.cloud.reparo.jobs.tasks.DownGradeLomObjectTask;
import com.ebay.cloud.reparo.jobs.tasks.ErrorTask;
import com.ebay.cloud.reparo.jobs.tasks.FixAssetNetworkModelTask;
import com.ebay.cloud.reparo.jobs.tasks.InitialTask;
import com.ebay.cloud.reparo.jobs.tasks.PoweroffTask;
import com.ebay.cloud.reparo.jobs.tasks.RunFixNodeLomTask;
import com.ebay.cloud.reparo.jobs.tasks.SetupLomNodeTask;
import com.ebay.cloud.reparo.jobs.tasks.UpdateAssetAttrsTask;
import com.ebay.cloud.reparo.jobs.tasks.UpdateDNSTask;
import com.ebay.cloud.reparo.jobs.tasks.ValidateIAASJobTask;
import com.ebay.cloud.reparo.jobs.tasks.ValidateNodeLomTask;
import com.ebay.cloud.reparo.messaging.MessagingManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobStage;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.util.LOG;

public class FixNodeLomRecursiveContext extends JobContext{

	public FixNodeLomRecursiveContext(final ExecutionContext ctx, final SchedulerManager scheduler)
	throws Exception {
		super(ctx, scheduler, "FixNodeLomRecursiveContext");
	}

	public void setCurrentStage(Stage fixNodeLomStage) {
		LOG.DEBUG(this, String.format("Job {%s} status is: {%s} nextStage is {%s}",
				getJobId(), getJobStatus(), fixNodeLomStage));
		m_context.getJobStateData().setJobStage(fixNodeLomStage.code());
	}


    public Stage getCurrentStage() {
        Stage powercycleStage = Stage.lookup(m_context.getJobStateData().getJobStage());
        if (powercycleStage == null)
            powercycleStage = Stage.INITIAL;
        LOG.DEBUG(this, String.format("Job {%s} execution status {%s} stage {%s}",
            getJobId(), getJobStatus(), powercycleStage));
        return powercycleStage;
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
    
    public interface FixNodeLomRecursiveAPI extends JobStage {
        // Process the task
        void process(FixNodeLomRecursiveContext nlctx) throws Exception;
    }

    public enum Stage implements FixNodeLomRecursiveAPI { //NOSONAR
        INITIAL(10) {
            public void process(FixNodeLomRecursiveContext nlctx) throws Exception {
                InitialTask task = new InitialTask();
                if (task.execute(nlctx)) {
                    if (!nlctx.isDone()) {
                        nlctx.setCurrentStage(Stage.SETUP_NODELOM_TASK);
                    }
                } else {
                    nlctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                return InitialTask.describe();
            }
        },
        SETUP_NODELOM_TASK(15) {
            public void process(FixNodeLomRecursiveContext nlctx) throws Exception {
            	SetupLomNodeTask task = new SetupLomNodeTask();
                if (task.execute(nlctx)) {
                	if (!nlctx.isDone()) {
                        nlctx.setCurrentStage(Stage.RUN_FIX_NODE_LOM);
                    }
                } else {
                	nlctx.setCurrentStage(Stage.ERROR);
                }
                
            }
            public Entity describe() {
                return SetupLomNodeTask.describe();
            }
        },
        RUN_FIX_NODE_LOM(20) {
            public void process(FixNodeLomRecursiveContext nlctx) throws Exception {
            	RunFixNodeLomTask task = new RunFixNodeLomTask();
            	//Check for return value
                if (task.execute(nlctx)) {
                	if (!nlctx.isDone()) {
                		if (nlctx.hasJobId()) {
                			nlctx.setCurrentStage(Stage.CHECK_JOB_STATUS);
            			} else {
            				nlctx.setCurrentStage(Stage.DONE);
            			}
                    }
                } else {
                	nlctx.setCurrentStage(Stage.ERROR);
                }
                
            }
            public Entity describe() {
                return RunFixNodeLomTask.describe();
            }
        },
        
        CHECK_JOB_STATUS(30) {
            public void process(FixNodeLomRecursiveContext nlctx) throws Exception {
                ValidateIAASJobTask task = new ValidateIAASJobTask();
                JobConstants.TASKSTATUS status = task.execute(nlctx);
                if (!nlctx.isDone()) {
                    switch (status) {
                        case COMPLETED:
                        	nlctx.setCurrentStage(Stage.RUN_FIX_NODE_LOM);
                            break;
                        case ERROR: case TIMEOUT:
                        	nlctx.changeJobData(JobStatusEnum.ERROR, "Fix node lom job failed for an asset in the chain");
                        	nlctx.setCurrentStage(Stage.ERROR);
                            break;
                        case CANCELLED:
                        	nlctx.setCurrentStage(Stage.CANCELLED);
                            break;
                        default:
                        	nlctx.setCurrentStage(Stage.CHECK_JOB_STATUS);
                            break;
                    }
                }
            }
            public Entity describe() {
                return ValidateIAASJobTask.describe();
            }
        },
        
        CANCEL_PENDING(50) {
            public void process(FixNodeLomRecursiveContext nlctx) throws Exception {
                CancelPendingTask task = new CancelPendingTask();
                JobConstants.TASKSTATUS status = task.execute(nlctx);
                switch (status) {
                    case CANCELLED:
                        nlctx.setCurrentStage(Stage.CANCELLED);
                        break;
                    case ERROR:
                    case TIMEOUT: 
                        nlctx.setCurrentStage(Stage.ERROR);
                        break;
                    case COMPLETED:
                        // Cancel came too late, job completed
                        nlctx.setCurrentStage(Stage.DONE);
                    default:
                        if (!nlctx.isDone()) {
                            nlctx.setCurrentStage(Stage.CANCEL_PENDING);
                        }
                        break;
                }
            }
            public Entity describe() {
                return null;
            }
        },
        DONE(60) {
            public void process(FixNodeLomRecursiveContext nlctx) throws Exception {
                DoneTask task = new DoneTask();
                task.execute(nlctx);
                CleanupTask cleanuptask = new CleanupTask();
                cleanuptask.execute(nlctx);
                MessagingManager.getInstance().send(MessagingManager.CATEGORY.remediate,
                    MessagingManager.TYPE.ASSET, nlctx.getTarget(),
                    nlctx.describe(true, new String[]{JobConstants.DHCP_LOM_IP}),
                    nlctx.getJobStateData().getOwner());
            }
            public Entity describe() {
                return DoneTask.describe();
            }
        },
        ERROR(70) {
            public void process(FixNodeLomRecursiveContext nlctx) throws Exception {
                ErrorTask task = new ErrorTask();
                task.execute(nlctx);
                CleanupTask cleanuptask = new CleanupTask();
                cleanuptask.execute(nlctx);
                MessagingManager.getInstance().send(MessagingManager.CATEGORY.remediate,
                    MessagingManager.TYPE.ASSET, nlctx.getTarget(),
                    nlctx.describe(false, new String[]{JobConstants.DHCP_LOM_IP}),
                    nlctx.getJobStateData().getOwner());
            }
            public Entity describe() {
                return null;
            }
        },
        CANCELLED(80) {
            public void process(FixNodeLomRecursiveContext nlctx) throws Exception {
                CancelTask task = new CancelTask();
                task.execute(nlctx);
                CleanupTask cleanuptask = new CleanupTask();
                cleanuptask.execute(nlctx);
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
