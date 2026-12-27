package com.ebay.cloud.reparo.jobs.nodelom;


import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.tasks.AssetNetworkingTask;
import com.ebay.cloud.reparo.jobs.tasks.CancelPendingTask;
import com.ebay.cloud.reparo.jobs.tasks.CancelTask;
import com.ebay.cloud.reparo.jobs.tasks.CleanupTask;
import com.ebay.cloud.reparo.jobs.tasks.CreateLomNodeTask;
import com.ebay.cloud.reparo.jobs.tasks.DoneTask;
import com.ebay.cloud.reparo.jobs.tasks.DownGradeLomObjectTask;
import com.ebay.cloud.reparo.jobs.tasks.ErrorTask;
import com.ebay.cloud.reparo.jobs.tasks.FixAssetNetworkModelTask;
import com.ebay.cloud.reparo.jobs.tasks.InitialTask;
import com.ebay.cloud.reparo.jobs.tasks.PoweroffTask;
import com.ebay.cloud.reparo.jobs.tasks.UpdateAssetAttrsTask;
import com.ebay.cloud.reparo.jobs.tasks.UpdateDNSTask;
import com.ebay.cloud.reparo.jobs.tasks.ValidateNodeLomTask;
import com.ebay.cloud.reparo.messaging.MessagingManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobStage;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.util.LOG;

public class FixNodeLomContext extends JobContext{

	public FixNodeLomContext(final ExecutionContext ctx, final SchedulerManager scheduler)
	throws Exception {
		super(ctx, scheduler, "FixNodeLomContext");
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
    
    public interface FixNodeLomAPI extends JobStage {
        // Process the task
        void process(FixNodeLomContext nlctx) throws Exception;
    }

    public enum Stage implements FixNodeLomAPI { //NOSONAR
        INITIAL(10) {
            public void process(FixNodeLomContext nlctx) throws Exception {
                InitialTask task = new InitialTask();
                if (task.execute(nlctx)) {
                    if (!nlctx.isDone()) {
                        nlctx.setCurrentStage(Stage.FIX_NETWORK_MODEL);
                    }
                } else {
                    nlctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                return InitialTask.describe();
            }
        },
        FIX_NETWORK_MODEL(42) {
            public void process(FixNodeLomContext nlctx) throws Exception {
            	AssetNetworkingTask task = new AssetNetworkingTask();
            	if (task.execute(nlctx)) {
                    if (!nlctx.isDone()) {
                    	nlctx.setCurrentStage(Stage.DOWNGRADE_NODE_LOM);
                    }
                } else {
                    nlctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                return AssetNetworkingTask.describe();
            }
        },
        DOWNGRADE_NODE_LOM(20) {
            public void process(FixNodeLomContext nlctx) throws Exception {
            	DownGradeLomObjectTask task = new DownGradeLomObjectTask();
            	//Check for return value
                if (task.execute(nlctx)) {
                	if (!nlctx.isDone()) {
                        nlctx.setCurrentStage(Stage.CREATE_NODE_LOM);
                    }
                } else {
                	nlctx.setCurrentStage(Stage.ERROR);
                }
                
            }
            public Entity describe() {
                return DownGradeLomObjectTask.describe();
            }
        },
        
        CREATE_NODE_LOM(30) {
            public void process(FixNodeLomContext nlctx) throws Exception {
            	CreateLomNodeTask task = new CreateLomNodeTask();
                if (task.execute(nlctx)) {
                    if (!nlctx.isDone()) {
                         nlctx.setCurrentStage(Stage.VALIDATE_NODE_LOM);
                    }
                } else {
                    nlctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                return CreateLomNodeTask.describe();

            }
        },
       /* UPDATE_DNS(35) {
            public void process(FixNodeLomContext nlctx) throws Exception {
            	UpdateDNSTask task = new UpdateDNSTask();
                if (task.execute(nlctx)) {
                    if (!nlctx.isDone()) {
                         nlctx.setCurrentStage(Stage.VALIDATE_NODE_LOM);
                    }
                } else {
                    nlctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {	
                return UpdateDNSTask.describe();

            }
        },*/
        VALIDATE_NODE_LOM(40) {
            public void process(FixNodeLomContext nlctx) throws Exception {
            	ValidateNodeLomTask task = new ValidateNodeLomTask();
            	if (task.execute(nlctx)) {
                    if (!nlctx.isDone()) {
                    	if (nlctx.hasPayload()) {
                            nlctx.setCurrentStage(Stage.UPDATE_ASSET_ATTRIBUTES);
                        }else{
                        	nlctx.setCurrentStage(Stage.DONE);
                        }
                        
                    }
                } else {
                    nlctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                return ValidateNodeLomTask.describe();
            }
        },
        UPDATE_ASSET_ATTRIBUTES(43) {
        	public void process(FixNodeLomContext nlctx) throws Exception {
        		UpdateAssetAttrsTask task = new UpdateAssetAttrsTask();
        		if (task.execute(nlctx)) {
        			if (!nlctx.isDone()) {
        				nlctx.setCurrentStage(Stage.DONE);
        			}
        		} else {
        			nlctx.setCurrentStage(Stage.ERROR);
        		}
        	}
        	public Entity describe() {
        		return UpdateAssetAttrsTask.describe();
        	}
        },
        CANCEL_PENDING(50) {
            public void process(FixNodeLomContext nlctx) throws Exception {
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
            public void process(FixNodeLomContext nlctx) throws Exception {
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
            public void process(FixNodeLomContext nlctx) throws Exception {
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
            public void process(FixNodeLomContext nlctx) throws Exception {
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
