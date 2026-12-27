package com.ebay.cloud.reparo.jobs.flask;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.ipmi.BMC;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.bootstrap.BootstrapContext.Stage;
import com.ebay.cloud.reparo.jobs.tasks.CancelPendingTask;
import com.ebay.cloud.reparo.jobs.tasks.CancelTask;
import com.ebay.cloud.reparo.jobs.tasks.CleanupTask;
import com.ebay.cloud.reparo.jobs.tasks.DoneTask;
import com.ebay.cloud.reparo.jobs.tasks.ErrorTask;
import com.ebay.cloud.reparo.jobs.tasks.FlaskScriptTask;
import com.ebay.cloud.reparo.jobs.tasks.InitialTask;
import com.ebay.cloud.reparo.jobs.tasks.PXEResetTask;
import com.ebay.cloud.reparo.jobs.tasks.ValidatePXEBootTask;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobStage;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;
import com.ebay.cloud.reparo.util.LOG;

import net.sf.json.JSONObject;


/**
 * FlaskScript Context and State Machine
 */
public class FlaskScriptContext extends JobContext
{
    public FlaskScriptContext(final ExecutionContext ctx, final SchedulerManager scheduler)
        throws Exception {
        super(ctx, scheduler, "FlaskScript");
    }

    public void setCurrentStage(Stage flaskStage) {
        LOG.DEBUG(this, String.format("Job {%s} status is: {%s} nextStage is {%s}",
            getJobId(), getJobStatus(), flaskStage));
        m_context.getJobStateData().setJobStage(flaskStage.code());
    }

    public Stage getCurrentStage() {
        Stage flaskStage = Stage.lookup(m_context.getJobStateData().getJobStage());
        if (flaskStage == null)
            flaskStage = Stage.INITIAL;
        LOG.DEBUG(this, String.format("Job {%s} execution status {%s} stage {%s}",
            getJobId(), getJobStatus(), flaskStage));
        return flaskStage;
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
    ** FlaskScript State Machine
    */
    public interface FlaskScriptAPI extends JobStage {
        // Process the task
        void process(FlaskScriptContext fctx) throws Exception;
    }

    public enum Stage implements FlaskScriptAPI { //NOSONAR
        INITIAL(10) {
            public void process(FlaskScriptContext fctx) throws Exception {
                InitialTask task = new InitialTask();
                if (task.execute(fctx)) {
                    if (!fctx.isDone()) {
                        fctx.setCurrentStage(Stage.PXE_RESET);
                    }
                } else {
                    fctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                return InitialTask.describe();
            }
        },
        PXE_RESET(17) {
            public void process(FlaskScriptContext ctx) throws Exception {
                JSONObject jsonInput = ctx.getJsonInput();
                JSONObject jsonResult = ctx.getJsonResult();
                boolean forcePxe = jsonInput.containsKey(JobConstants.NEED_PXE) ? jsonInput.getBoolean(JobConstants.NEED_PXE) : false;
                if(forcePxe) {
                    String assetid = jsonInput.containsKey(JobConstants.TARGETS) ? jsonInput.getString(JobConstants.TARGETS) : "";
                    String rackid = StateServer.getInstance().getRack(assetid,SOURCE.CMS);
                    EntityResult sresult = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(), "asset:" + assetid.toLowerCase(), 1, false);
                    if(null == sresult  || (null != sresult && sresult.getTotalNum() != 1)){
                        sresult = StateServer.getInstance().asset(rackid, assetid, SOURCE.CMS);
                    }
                    if(null != sresult && sresult.getTotalNum() == 1){
                        Entity asset = sresult.getSingle();
                        BMC bmc = new BMC(asset.get(StateConstants.RACKID), asset.getName(), asset.get(StateConstants.MANUFACTURER), 
                                asset.get(StateConstants.MAC), asset.get(StateConstants.ETHMAC), null, null, null);
                        boolean isInMiniOS = bmc.inMinios(false, true);
                        if(isInMiniOS) {
                            ctx.changeJobData(JobStatusEnum.EXECUTING, "Asset is already in miniOS. skip PXE boot"); 
                            ctx.setCurrentStage(Stage.FLASK_SCRIPT);
                            return;
                        }
                    }
                    jsonResult.put(JobConstants.PARENT, rackid);
                    ctx.setResult(jsonResult);
                    
                    PXEResetTask task = new PXEResetTask();
                    boolean success = task.execute(ctx);
                    if (!success){
                        ctx.setCurrentStage(Stage.ERROR);
                    }else if (!ctx.isDone()) {
                        // PXE boot takes some time, pause for the minios to boot
                        ctx.delayJob(60);
                        ctx.setCurrentStage(Stage.VALIDATE_PXE_RESET);
                    }
                } else {
                    ctx.changeJobData(JobStatusEnum.EXECUTING, "Skip PXE boot for safety"); 
                    ctx.setCurrentStage(Stage.FLASK_SCRIPT);
                    return;
                }
            }
            public Entity describe() {
                Entity e = PXEResetTask.describe();
                DescribeUtils.noteDelay(e, 60);
                return e;
            }
        },
        VALIDATE_PXE_RESET(18) {
            public void process(FlaskScriptContext ctx) throws Exception {
                ValidatePXEBootTask task = new ValidatePXEBootTask();
                JobConstants.TASKSTATUS status = task.execute(ctx);
                switch (status) {
                    case COMPLETED:                         
                        ctx.setCurrentStage(Stage.FLASK_SCRIPT);
                        break;
                    case ERROR: case TIMEOUT:   
                            ctx.changeJobData(JobStatusEnum.EXECUTING, "PXE boot failed."); 
                            ctx.setCurrentStage(Stage.ERROR);
                        break;
                    case RETRY:
                        if (!ctx.isDone()) {
                            ctx.setCurrentStage(Stage.PXE_RESET);
                        }
                        break;
                    case CANCELLED:
                        if (!ctx.isDone()) {
                            ctx.setCurrentStage(Stage.CANCELLED);
                        }
                        break;
                    default: {
                        if (!ctx.isDone()) {
                            ctx.delayJob(PaasContext.getIntProperty("job.validation.delay", 60));
                            ctx.setCurrentStage(Stage.VALIDATE_PXE_RESET);
                        }
                        break;
                    }
                }
            }
            public Entity describe() {
                Entity e = InitialTask.describe();                
                DescribeUtils.addCondition(e, Stage.VALIDATE_PXE_RESET.toString(),
                    "Validate PXE boot");
                return e;
            }
        },
        FLASK_SCRIPT(20) {
            public void process(FlaskScriptContext fctx) throws Exception {
                FlaskScriptTask task = new FlaskScriptTask();
                if (task.execute(fctx)) {
                    if (!fctx.isDone()) {
                        fctx.setCurrentStage(Stage.DONE);
                    }
                } else {
                	fctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                return FlaskScriptTask.describe();
            }
        }, 
        CANCEL_PENDING(40) {
            public void process(FlaskScriptContext fctx) throws Exception {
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
        DONE(50) {
            public void process(FlaskScriptContext fctx) throws Exception {
                DoneTask task = new DoneTask();
                task.execute(fctx);
                CleanupTask cleanuptask = new CleanupTask();
                cleanuptask.execute(fctx);
            }
            public Entity describe() {
                return DoneTask.describe();
            }
        },
        ERROR(60) {
            public void process(FlaskScriptContext fctx) throws Exception {
                ErrorTask task = new ErrorTask();
                task.execute(fctx);
                CleanupTask cleanuptask = new CleanupTask();
                cleanuptask.execute(fctx);
            }
            public Entity describe() {
                return null;
            }
        },
        CANCELLED(70) {
            public void process(FlaskScriptContext fctx) throws Exception {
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
