package com.ebay.cloud.reparo.jobs.migrateasset;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;

import com.ebay.cloud.reparo.jobs.tasks.*;

import net.sf.json.JSONObject;

import org.apache.commons.lang3.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.JobConstants.TASKSTATUS;
import com.ebay.cloud.reparo.jobs.JobUtil;
import com.ebay.cloud.reparo.jobs.powercycle.PoweroffContext;
import com.ebay.cloud.reparo.jobs.powercycle.PoweroffContext.Stage;
import com.ebay.cloud.reparo.lcm.LifeCycleManager;
import com.ebay.cloud.reparo.messaging.MessagingManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobStage;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.util.LOG;


/**
 * Off Board Context and State Machine
 */
public class OffBoardContext extends JobContext
{
    public OffBoardContext(final ExecutionContext ctx, final SchedulerManager scheduler)
        throws Exception {
        super(ctx, scheduler, "OffBoardContext");
    }

    public void setCurrentStage(Stage offBoardStage) {
        LOG.DEBUG(this, String.format("Job {%s} status is: {%s} nextStage is {%s}",
            getJobId(), getJobStatus(), offBoardStage));
        m_context.getJobStateData().setJobStage(offBoardStage.code());
    }

    public Stage getCurrentStage() {
        Stage offBoardStage = Stage.lookup(m_context.getJobStateData().getJobStage());
        if (offBoardStage == null)
        	offBoardStage = Stage.FAULTY_INITIAL;
        LOG.DEBUG(this, String.format("Job {%s} execution status {%s} stage {%s}",
            getJobId(), getJobStatus(), offBoardStage));
        return offBoardStage;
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
    ** Off Board State Machine
    */
    public interface OffBoardAPI extends JobStage {
        // Process the task
        void process(OffBoardContext fctx) throws Exception;
    }

    public enum Stage implements OffBoardAPI { //NOSONAR
        FAULTY_INITIAL(10) {
            public void process(OffBoardContext fctx) throws Exception {
                MigrateAssetInitialTask task = new MigrateAssetInitialTask();
                if (task.execute(fctx)) {
                    if (!fctx.isDone()) {                        
                        if(fctx.skipOffBoard()){
	                        if (fctx.isLiveMigrate()) {
	                            fctx.setCurrentStage(Stage.POWEROFF); 
	                        } else {
	                        	if (JobUtil.isNoTaskNeedExecute(fctx.getJobStateData())){
	                        		fctx.setCurrentStage(Stage.VERIFY_MIGRATE_JOB);
	                        	}else if (fctx.isC3()) {
	                                fctx.setCurrentStage(Stage.DISABLE_HYPERVISOR);
	                            }else {
	                                fctx.setCurrentStage(Stage.VM_ADMIN_ASSET_STATUS);
	                            }
	
	                        }
                        }else{
                        	fctx.setCurrentStage(Stage.ESX_ADMINSTATUS);
                        }
                    }
                } else {
                    fctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                return MigrateAssetInitialTask.describe();
            }
        },
        DISABLE_HYPERVISOR(15) {
            public void process(OffBoardContext fctx) throws Exception {
              //Preparing for disabling hypervisor task - setting offboard allowed to true.
                String offboardCode = PaasContext.getProperty("phantom.offboard.true");
                JSONObject jsonResult = fctx.getJsonResult();
                String reason = jsonResult.containsKey(JobConstants.REASON)?(String)jsonResult.get(JobConstants.REASON):"offboard job run";
                
                jsonResult.put(JobConstants.REASON, reason);
                jsonResult.put(JobConstants.ERROR_CODE, offboardCode);
                jsonResult.put(JobConstants.NOVA_DISABLE, true);
                fctx.setResult(jsonResult);
                
                DisableC3HypervisorTask task = new DisableC3HypervisorTask();
                if (task.execute(fctx)) {
                    if (!fctx.isDone()) {                       
                        fctx.setCurrentStage(Stage.VALIDATE_DISABLE_C3_HYPERVISOR);                     
                    }
                } else {
                    fctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                return DisableC3HypervisorTask.describe();
            }
        },
        VALIDATE_DISABLE_C3_HYPERVISOR(17) {
            public void process(OffBoardContext fctx) throws Exception {
                ValidatePhantomJobTask task = new ValidatePhantomJobTask();
                JobConstants.TASKSTATUS status = task.execute(fctx);
                switch (status) {
                    case COMPLETED:
                        if (!fctx.isDone()) {
                            fctx.setCurrentStage(Stage.VM_EVACUATE);
                        }
                        break;
                    case ERROR: case TIMEOUT:
                        if (!fctx.isDone()) {
                            fctx.setCurrentStage(Stage.ERROR);
                        }
                        break;
                    case CANCELLED:
                        if (!fctx.isDone()) {
                            fctx.setCurrentStage(Stage.CANCELLED);
                        }
                        break;
                    default: {
                        if (!fctx.isDone()) {
                            fctx.setCurrentStage(Stage.VALIDATE_DISABLE_C3_HYPERVISOR);
                        }
                        break;
                    }
                }
            }
            public Entity describe() {
                return ValidatePhantomJobTask.describe();
            }
        },
        ESX_ADMINSTATUS(20) {
            public void process(OffBoardContext fctx) throws Exception {
                ChangestatusTask task = new ChangestatusTask();
                if (task.execute(fctx)) {
                    if (!fctx.isDone()) {
                        if (fctx.isLiveMigrate()) {
                            fctx.setCurrentStage(Stage.POWEROFF); 
                        } else {
                        	if (JobUtil.isNoTaskNeedExecute(fctx.getJobStateData())){
                        		fctx.setCurrentStage(Stage.VERIFY_MIGRATE_JOB);
                        	}else if (fctx.isC3()) {
                                fctx.setCurrentStage(Stage.DISABLE_HYPERVISOR);
                            }else {
                                fctx.setCurrentStage(Stage.VM_ADMIN_ASSET_STATUS);
                            }

                        }   
                    }
                } else {
                    fctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                return ChangestatusTask.describe();
            }
        },
        VM_EVACUATE(21) {
            public void process(OffBoardContext fctx) throws Exception {
                EvacuateVMTask task = new EvacuateVMTask();
                task.execute(fctx);
                fctx.setCurrentStage(Stage.VM_EVACUATE_POST_CHECK);
            }

            public Entity describe() {
                return EvacuateVMTask.describe();
            }
        },
        VM_EVACUATE_POST_CHECK(22) {
            public void process(OffBoardContext fctx) throws Exception {
                EvacuateVMPostcheckTask task = new EvacuateVMPostcheckTask();
                task.execute(fctx);
                fctx.setCurrentStage(Stage.VM_ADMIN_ASSET_STATUS);
            }

            public Entity describe() { return EvacuateVMPostcheckTask.describe(); }
        },
        POWEROFF(25) {
            public void process(OffBoardContext fctx) throws Exception {
                PoweroffTask task = new PoweroffTask();
                if (task.execute(fctx)) {
                 // Attempt to power on regardless of power off status
                    if (!fctx.isDone()) {
                        fctx.delayJob(PaasContext.getIntProperty("job.poweroff.delay", 300));
                        if (JobUtil.isNoTaskNeedExecute(fctx.getJobStateData())){
                    		fctx.setCurrentStage(Stage.VERIFY_MIGRATE_JOB);
                    	}else if (fctx.isC3()) {
                            fctx.setCurrentStage(Stage.DISABLE_HYPERVISOR);
                        } else {
                            fctx.setCurrentStage(Stage.VM_ADMIN_ASSET_STATUS);
                        }
                    }
                } else {
                    fctx.setCurrentStage(Stage.ERROR);
                }               
            }
            public Entity describe() {
                return PoweroffTask.describe();
            }
        },
        VM_ADMIN_ASSET_STATUS(30) {
            public void process(OffBoardContext fctx) throws Exception {
                MigrateVMAdminStatusTask task = new MigrateVMAdminStatusTask();
                if (task.execute(fctx)) {
                    if (!fctx.isDone()) {
                        final JSONObject jsonResult = fctx.getJsonResult();
                        if (StringUtils.isBlank(jsonResult.getString(JobConstants.RAPTOR_TARGETS)) &&
                                StringUtils.isBlank(jsonResult.getString(JobConstants.V3_TARGETS)) &&
                                StringUtils.isBlank(jsonResult.getString(JobConstants.VPOOL_TARGETS))) {

                            fctx.setCurrentStage(Stage.FLEX_DOWN);
                        } else {
                            fctx.setCurrentStage(Stage.FLEXUP);
                        }  
                    }
                } else {
                    fctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                return MigrateVMAdminStatusTask.describe();
            }
        },
        FLEXUP(40) {
            public void process(OffBoardContext fctx) throws Exception {
                FaultyAssetMigrateFlexupTask task = new FaultyAssetMigrateFlexupTask();
                if (task.execute(fctx)) {
                    if (!fctx.isDone()) {
                        final JSONObject jsonResult = fctx.getJsonResult();
                        //raptor shouldn't appear here but still add the check to put it to PREP
                        if (!StringUtils.isBlank(jsonResult.getString(JobConstants.VPOOL_TARGETS)) || !StringUtils.isBlank(jsonResult.getString(JobConstants.RAPTOR_TARGETS))) {
                            fctx.setCurrentStage(Stage.PREP);
                        } else {
                            fctx.delayJob(PaasContext.getIntProperty("job.migrateflexup.delay", 480));
                            fctx.setCurrentStage(Stage.FLEX_DOWN);
                        }
                    } else {
                    		fctx.setCurrentStage(Stage.ERROR);
                    }
                }
            }
            public Entity describe() {
                Entity e = FaultyAssetMigrateFlexupTask.describe();
                DescribeUtils.noteDelay(e, PaasContext.getIntProperty("job.migrateflexup.delay", 280));
                return e;
            }
        },
        /*VALIDATE_RAPTOR_FLEXUP(45) {
            public void process(OffBoardContext fctx) throws Exception {
            	ValidateFaultyRaptroFlexupTask task = new ValidateFaultyRaptroFlexupTask();
                JobConstants.TASKSTATUS status = task.execute(fctx);
                switch (status) {
                    case COMPLETED: case TIMEOUT:
                        if (!fctx.isDone()) {
                            final JSONObject jsonResult = fctx.getJsonResult();
                            //raptor shouldn't appear here but still add the check to put it to PREP
                            if (!StringUtils.isBlank(jsonResult.getString(JobConstants.VPOOL_TARGETS)) || !StringUtils.isBlank(jsonResult.getString(JobConstants.RAPTOR_TARGETS))) {
                                fctx.setCurrentStage(Stage.PREP);
                            } else {
                                fctx.delayJob(PaasContext.getIntProperty("job.migrateflexup.delay", 480));
                                fctx.setCurrentStage(Stage.FLEX_DOWN);
                            }
                        }
                        break;
                    case ERROR: 
                        if (!fctx.isDone()) {
                            fctx.setCurrentStage(Stage.ERROR);
                        }
                        break;
                    case CANCELLED:
                        if (!fctx.isDone()) {
                            fctx.setCurrentStage(Stage.CANCELLED);
                        }
                        break;
                    default: {
                        if (!fctx.isDone()) {
                        	fctx.delayJob(PaasContext.getIntProperty("job.validation.delay", 60));
                            fctx.setCurrentStage(Stage.VALIDATE_RAPTOR_FLEXUP);
                        }
                        break;
                    }
                }
            }
            public Entity describe() {
                return ValidateFaultyRaptroFlexupTask.describe();
            }
        },*/
        VALIDATE_FLEXUP(50) {
            public void process(OffBoardContext fctx) throws Exception {
                ValidateFaultyAssetFlexupTask task = new ValidateFaultyAssetFlexupTask();
                JobConstants.TASKSTATUS status = task.execute(fctx);
                switch (status) {
                    case COMPLETED: 
                        if (!fctx.isDone()) {
                            final JSONObject jsonResult = fctx.getJsonResult();
                            //raptor shouldn't appear here but still add the check to put it to PREP
                            if (!StringUtils.isBlank(jsonResult.getString(JobConstants.VPOOL_TARGETS)) || !StringUtils.isBlank(jsonResult.getString(JobConstants.RAPTOR_TARGETS))) {
                                fctx.setCurrentStage(Stage.PREP);
                            } else {
                                fctx.delayJob(PaasContext.getIntProperty("job.migrateflexup.delay", 480));
                                fctx.setCurrentStage(Stage.FLEX_DOWN);
                            }                          
                        }
                        break;
                    case ERROR: case TIMEOUT:
                        if (!fctx.isDone()) {
                            fctx.setCurrentStage(Stage.ERROR);
                        }
                        break;
                    case CANCELLED:
                        if (!fctx.isDone()) {
                            fctx.setCurrentStage(Stage.CANCELLED);
                        }
                        break;
                    default: {
                        if (!fctx.isDone()) {
                        	fctx.delayJob(PaasContext.getIntProperty("job.validation.delay", 60));
                            fctx.setCurrentStage(Stage.VALIDATE_FLEXUP);
                        }
                        break;
                    }
                }
            }
            public Entity describe() {
                return ValidateFaultyAssetMigrateTask.describe();
            }
        },
        PREP(60) {
            public void process(OffBoardContext fctx) throws Exception {
                PrepFaultyAssetMigrateTask task = new PrepFaultyAssetMigrateTask();
                if (task.execute(fctx)) {
                    if (!fctx.isDone()) {
                        fctx.setCurrentStage(Stage.VALIDATE_PREP);
                    }
                } else {
                    fctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                return PrepFaultyAssetMigrateTask.describe();
            }
        },
        VALIDATE_PREP(70) {
            public void process(OffBoardContext fctx) throws Exception {
                ValidatePrepMigrateTask task = new ValidatePrepMigrateTask();
                JobConstants.TASKSTATUS status = task.execute(fctx);
                switch (status) {
                    case COMPLETED: 
                        if (!fctx.isDone()) {
                            fctx.delayJob(PaasContext.getIntProperty("job.migrateflexup.delay", 480));
                            fctx.setCurrentStage(Stage.FLEX_DOWN);
                        }
                        break;
                    case ERROR: case TIMEOUT:
                        if (!fctx.isDone()) {
                            fctx.setCurrentStage(Stage.ERROR);
                        }
                        break;
                    case CANCELLED:
                        if (!fctx.isDone()) {
                            fctx.setCurrentStage(Stage.CANCELLED);
                        }
                        break;
                    default: {
                        if (!fctx.isDone()) {
                        	fctx.delayJob(PaasContext.getIntProperty("job.validation.delay", 60));
                            fctx.setCurrentStage(Stage.VALIDATE_PREP);
                        }
                        break;
                    }
                }
            }
            public Entity describe() {
                return ValidatePrepMigrateTask.describe();
            }
        },
        FLEX_DOWN(80) {
            public void process(OffBoardContext fctx) throws Exception {                
                FaultyAssetMigrateFlexdownTask task = new FaultyAssetMigrateFlexdownTask();
                if (task.execute(fctx)) {
                    if (!fctx.isDone()) {
                        fctx.setCurrentStage(Stage.VALIDATE_FLEX_DOWN);
                    }
                } else {
                    fctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                return FaultyAssetMigrateFlexdownTask.describe();
            }
        },
        VALIDATE_FLEX_DOWN(90) {
            public void process(OffBoardContext fctx) throws Exception {
                ValidateFaultyAssetMigrateTask task = new ValidateFaultyAssetMigrateTask();
                JobConstants.TASKSTATUS status = task.execute(fctx);
                switch (status) {
                    case COMPLETED: 
                        if (!fctx.isDone()) {
                            fctx.delayJob(PaasContext.getIntProperty("job.verifymigration.delay", 240));
                            fctx.setCurrentStage(Stage.VERIFY_MIGRATE_JOB);
                        }
                        break;
                    case ERROR: case TIMEOUT:
                        if (!fctx.isDone()) {
                            fctx.setCurrentStage(Stage.ERROR);
                        }
                        break;
                    case CANCELLED:
                        if (!fctx.isDone()) {
                            fctx.setCurrentStage(Stage.CANCELLED);
                        }
                        break;
                    default: {
                        if (!fctx.isDone()) {
                        	fctx.delayJob(PaasContext.getIntProperty("job.validation.delay", 60));
                            fctx.setCurrentStage(Stage.VALIDATE_FLEX_DOWN);
                        }
                        break;
                    }
                }
            }
            public Entity describe() {
                return ValidateFaultyAssetMigrateTask.describe();
            }
        }, 
        VERIFY_MIGRATE_JOB(100) {
            public void process(OffBoardContext fctx) throws Exception {
                VerifyMigrateJobTask task = new VerifyMigrateJobTask();
                if (task.execute(fctx)) {
                    if (!fctx.isDone()) {
                    	if(fctx.skipOffBoard()){
                    		fctx.changeJobData(JobStatusEnum.EXECUTING, "called by fix asset job and need skip offboarding step");
                    		fctx.setCurrentStage(Stage.DONE);
                    	}else{
	                        if (fctx.isC3()) {	                        	
	                        	fctx.setCurrentStage(Stage.OFFBOARD_C3_HYPERVISOR);
	                        	
	                        } else if(fctx.isCassini()){
	                        	fctx.setCurrentStage(Stage.SHRINK_VPOOL);
	                        } else{
	                            fctx.setCurrentStage(Stage.DELETE_ESX);
	                        }     
                    	}
                    }
                } else {
                    fctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                return VerifyMigrateJobTask.describe();
            } 
        },
        DELETE_ESX(110) {
            public void process(OffBoardContext fctx) throws Exception {
                DeleteComputeTask task = new DeleteComputeTask();
                if (task.execute(fctx)) {
                    if (!fctx.isDone()) {
                        fctx.delayJob(PaasContext.getIntProperty("job.deletecompute.delay", 120));
                        fctx.setCurrentStage(Stage.VALIDATE_DELETE_ESX);
                    }
                } else {
                    fctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                Entity e = DeleteComputeTask.describe();
                DescribeUtils.noteDelay(e, PaasContext.getIntProperty("job.deletecompute.delay", 120));
                return e;
            }
        },
        SHRINK_VPOOL(111) {
            public void process(OffBoardContext fctx) throws Exception {
            	ShrinkVpoolTask task = new ShrinkVpoolTask();
                if (task.execute(fctx)) {
                    if (!fctx.isDone()) {
                        fctx.delayJob(PaasContext.getIntProperty("job.deletecompute.delay", 120));
                        fctx.setCurrentStage(Stage.VALIDATE_DELETE_ESX);
                    }
                } else {
                    fctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                Entity e = DeleteComputeTask.describe();
                DescribeUtils.noteDelay(e, PaasContext.getIntProperty("job.deletecompute.delay", 120));
                return e;
            }
        },
        VALIDATE_DELETE_ESX(120) {
            public void process(OffBoardContext fctx) throws Exception {
                ValidateIAASJobTask task = new ValidateIAASJobTask();
                JobConstants.TASKSTATUS status = task.execute(fctx);
                switch (status) {
                    case COMPLETED:
                        if (!fctx.isDone()) {
                            fctx.setCurrentStage(Stage.DONE);
                        }
                        break;
                    case ERROR: case TIMEOUT:
                        if (!fctx.isDone()) {
                            fctx.setCurrentStage(Stage.ERROR);
                        }
                        break;
                    case CANCELLED:
                        if (!fctx.isDone()) {
                            fctx.setCurrentStage(Stage.CANCELLED);
                        }
                        break;
                    default: {
                        if (!fctx.isDone()) {
                        	fctx.delayJob(PaasContext.getIntProperty("job.validation.delay", 60));
                            fctx.setCurrentStage(Stage.VALIDATE_DELETE_ESX);
                        }
                        break;
                    }
                }
            }
            public Entity describe() {
                return ValidateIAASJobTask.describe();
            }
        },

        OFFBOARD_C3_HYPERVISOR(127) {
            public void process(OffBoardContext fctx) throws Exception {
                OffboardC3HypervisorTask task = new OffboardC3HypervisorTask();
                if (task.execute(fctx)) {
                    if (!fctx.isDone()) {
                        fctx.setCurrentStage(VALIDATE_OFFBOARD_C3_HYPERVISOR);
                    }
                } else {
                    fctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                return OffboardC3HypervisorTask.describe();
               
            }
        },
        VALIDATE_OFFBOARD_C3_HYPERVISOR(129) {
            public void process(OffBoardContext fctx) throws Exception {
                ValidatePhantomJobTask task = new ValidatePhantomJobTask();
                JobConstants.TASKSTATUS status = task.execute(fctx);
                switch (status) {
                    case COMPLETED:
                        if (!fctx.isDone()) {
                            fctx.setCurrentStage(Stage.DONE);
                        }
                        break;
                    case ERROR: case TIMEOUT:
                        if (!fctx.isDone()) {
                            fctx.setCurrentStage(Stage.ERROR);
                        }
                        break;
                    case CANCELLED:
                        if (!fctx.isDone()) {
                            fctx.setCurrentStage(Stage.CANCELLED);
                        }
                        break;
                    default: {
                        if (!fctx.isDone()) {
                        	fctx.delayJob(PaasContext.getIntProperty("job.validation.delay", 60));
                            fctx.setCurrentStage(Stage.VALIDATE_OFFBOARD_C3_HYPERVISOR);
                        }
                        break;
                    }
                }
            }
            public Entity describe() {
                return ValidatePhantomJobTask.describe();
            }
        },
        CANCEL_PENDING(130) {
            public void process(OffBoardContext fctx) throws Exception {
                CancelPendingTask task = new CancelPendingTask();
                JobConstants.TASKSTATUS status = task.execute(fctx);
                switch (status) {
                    case CANCELLED: 
                        fctx.setCurrentStage(Stage.CANCELLED);
                        break;
                    case ERROR: 
                    case TIMEOUT: 
                        fctx.setCurrentStage(Stage.ERROR);
                        break;
                    case COMPLETED: 
                        // Cancel came too late, job completed
                        fctx.setCurrentStage(Stage.DONE);
                    default:
                        if (!fctx.isDone()) {
                            fctx.setCurrentStage(Stage.CANCEL_PENDING);
                        }
                        break;
                }
            }
            public Entity describe() {
                return null;
            }
        },
        DONE(140) {
            public void process(OffBoardContext fctx) throws Exception {
            	try{
                	final JSONObject jsonInput = fctx.getJsonInput();
                	final String assetid = jsonInput.getString(JobConstants.TARGETS);
                	LifeCycleManager.getInstance().setJobHistoryState(assetid, "OffBoard", JobStatusEnum.COMPLETED.toString(), fctx.getJobStateData().getOwner());
                }catch(Exception ingore){}
                DoneTask task = new DoneTask();
                task.execute(fctx);
                CleanupTask cleanuptask = new CleanupTask();
                cleanuptask.execute(fctx);
                if (fctx.hasNodeServer()) {
                    MessagingManager.getInstance().send(MessagingManager.CATEGORY.remediate,
                        MessagingManager.TYPE.SERVER, fctx.getNodeServer(),
                        fctx.describe(true, null),
                        fctx.getJobStateData().getOwner());
                }
            }
            public Entity describe() {
                return DoneTask.describe();
            }
        },
        ERROR(150) {
            public void process(OffBoardContext fctx) throws Exception {
                ErrorTask task = new ErrorTask();
                task.execute(fctx);
                CleanupTask cleanuptask = new CleanupTask();
                cleanuptask.execute(fctx);
                if (fctx.hasNodeServer()) {
                    MessagingManager.getInstance().send(MessagingManager.CATEGORY.remediate,
                        MessagingManager.TYPE.SERVER, fctx.getNodeServer(),
                        fctx.describe(false, null),
                        fctx.getJobStateData().getOwner());
                }
            }
            public Entity describe() {
                return null;
            }
        },
        CANCELLED(160) {
            public void process(OffBoardContext fctx) throws Exception {
                CancelTask task = new CancelTask();
                task.execute(fctx);
                CleanupTask cleanuptask = new CleanupTask();
                cleanuptask.execute(fctx);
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
