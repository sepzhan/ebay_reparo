package com.ebay.cloud.reparo.jobs.powercycle;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.ipmi.BMC;
import com.ebay.cloud.reparo.ipmi.BMCSPCIntegrationService;
import com.ebay.cloud.reparo.ipmi.BMCSPCIntegrationService.BMCOperation;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.healthstatus.FixAssetContext.Stage;
import com.ebay.cloud.reparo.jobs.tasks.CancelPendingTask;
import com.ebay.cloud.reparo.jobs.tasks.CancelTask;
import com.ebay.cloud.reparo.jobs.tasks.CleanupTask;
import com.ebay.cloud.reparo.jobs.tasks.DoneTask;
import com.ebay.cloud.reparo.jobs.tasks.ErrorTask;
import com.ebay.cloud.reparo.jobs.tasks.InitialTask;
import com.ebay.cloud.reparo.jobs.tasks.PoweroffTask;
import com.ebay.cloud.reparo.jobs.tasks.PoweronTask;
import com.ebay.cloud.reparo.jobs.tasks.ValidateServerPingTask;
import com.ebay.cloud.reparo.messaging.MessagingManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobStage;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.util.LOG;

import net.sf.json.JSONObject;


/**
 * PowerCyle Context and State Machine
 */
public class PowercycleContext extends JobContext
{
    public PowercycleContext(final ExecutionContext ctx, final SchedulerManager scheduler)
        throws Exception {
        super(ctx, scheduler, "Powercycle");
    }

    public void setCurrentStage(Stage powercycleStage) {
        LOG.DEBUG(this, String.format("Job {%s} status is: {%s} nextStage is {%s}",
            getJobId(), getJobStatus(), powercycleStage));
        m_context.getJobStateData().setJobStage(powercycleStage.code());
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

    /*
    ** Powercycle State Machine
    */
    public interface PowercycleAPI extends JobStage {
        // Process the task
        void process(PowercycleContext pctx) throws Exception;
    }

    public enum Stage implements PowercycleAPI { //NOSONAR
        INITIAL(10) {
            public void process(PowercycleContext pctx) throws Exception {
                InitialTask task = new InitialTask();
                if (task.execute(pctx)) {
                    if (!pctx.isDone()) {
                        pctx.setCurrentStage(Stage.POWEROFF);
                    }
                } else {
                    pctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                return InitialTask.describe();
            }
        },
        POWEROFF(20) {
            public void process(PowercycleContext pctx) throws Exception {
            	
            	
            	//clcm5865 add asset serial number check before power on/off/cycle            	
            	final JSONObject jsonInput = pctx.getJsonInput();
            	final String assetid = jsonInput.getString(JobConstants.TARGETS);
            	final String rackid = jsonInput.getString(JobConstants.PARENT);
            	EntityResult result = StateServer.getInstance().asset(rackid, assetid, StateServer.SOURCE.DEFAULT);
                    Entity asset = result.getSingle();
                    String reservedResource = asset.get(StateConstants.RESERVED_RESOURCE);
                    if (StringUtils.endsWithIgnoreCase(reservedResource, "-ISO")) {
                        pctx.changeJobData(JobStatusEnum.EXECUTING,
                            "Powercycle is not allowed for ISO reserved resource asset: " + reservedResource + ". Fail the job.");
                        pctx.setCurrentStage(Stage.ERROR);
                        return;
                    }
            	BMC bmc = new BMC(rackid, assetid, asset.get(StateConstants.MANUFACTURER),asset.get(StateConstants.MAC), 
    					asset.get(StateConstants.ETHMAC), null, asset.get(StateConstants.BMC_IPADDRESS), null);
            	String serial = null;
            	boolean serialMissMatch = false;
            	String serial_num =  asset.get(StateConstants.SERIAL);            	
            	String response = bmc.exeCommonIPMICommand("fru print 0 |grep -m 1 \"Product Serial\"", 15, 2);
    			if(StringUtils.isNotBlank(response) && response.indexOf(":")>0 && response.indexOf(":")<response.length()-1){
    				serial = response.substring(response.indexOf(":")+1, response.length()).trim();
    				if(StringUtils.isNotBlank(serial) && !serial.equalsIgnoreCase(serial_num)){
    					serialMissMatch = true;
    				}
    			}
    			if(serialMissMatch){
    				serial = BMCSPCIntegrationService.getInstance().bmcApi(bmc, BMCOperation.BMCFRUSERIAL);
    				if(StringUtils.isNotBlank(serial) && serial.equalsIgnoreCase(serial_num)){
    					serialMissMatch = false;
    				}
    			}
    			
    			if(serialMissMatch){    				
    				pctx.changeJobData(JobStatusEnum.EXECUTING, "Lom not working or fru #serial mismatch detected. ipmi: "+ serial+", cms: "+serial_num+". Please run fixlom first. Fail the job.");
    				pctx.setCurrentStage(Stage.ERROR);
					return;
    			}else{
    				pctx.changeJobData(JobStatusEnum.EXECUTING, "fru serial# check passed. "+serial);
    			}
            	
    			
    			
    			
    			
                PoweroffTask task = new PoweroffTask();
                task.execute(pctx);
                // Attempt to power on regardless of power off status
                if (!pctx.isDone()) {
                    pctx.setCurrentStage(Stage.POWERON);
                }
            }
            public Entity describe() {
                return PoweroffTask.describe();
            }
        },
        POWERON(30) {
            public void process(PowercycleContext pctx) throws Exception {
                PoweronTask task = new PoweronTask();
                if (task.execute(pctx)) {
                    if (!pctx.isDone()) {                    	
                        pctx.setCurrentStage(Stage.DONE);                                              
                    }
                } else {
                    pctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                Entity e = PoweronTask.describe();
                DescribeUtils.noteDelay(e, PaasContext.getIntProperty("job.healthy.delay", 300));

                return e;
            }
        },
        VALIDATE_SERVER_PING(40) {
            public void process(PowercycleContext pctx) throws Exception {
                ValidateServerPingTask task = new ValidateServerPingTask();
                if (task.execute(pctx, FaultReport.FAULT.IPMI)) {
                    if (!pctx.isDone()) {
                        pctx.setCurrentStage(Stage.DONE);
                    }
                } else {
                    pctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                return ValidateServerPingTask.describe();
            }
        },
        CANCEL_PENDING(50) {
            public void process(PowercycleContext pctx) throws Exception {
                CancelPendingTask task = new CancelPendingTask();
                JobConstants.TASKSTATUS status = task.execute(pctx);
                switch (status) {
                    case CANCELLED:
                        pctx.setCurrentStage(Stage.CANCELLED);
                        break;
                    case ERROR:
                    case TIMEOUT: 
                        pctx.setCurrentStage(Stage.ERROR);
                        break;
                    case COMPLETED:
                        // Cancel came too late, job completed
                        pctx.setCurrentStage(Stage.DONE);
                    default:
                        if (!pctx.isDone()) {
                            pctx.setCurrentStage(Stage.CANCEL_PENDING);
                        }
                        break;
                }
            }
            public Entity describe() {
                return null;
            }
        },
        DONE(60) {
            public void process(PowercycleContext pctx) throws Exception {
                DoneTask task = new DoneTask();
                task.execute(pctx);
                CleanupTask cleanuptask = new CleanupTask();
                cleanuptask.execute(pctx);
                MessagingManager.getInstance().send(MessagingManager.CATEGORY.remediate,
                    MessagingManager.TYPE.ASSET, pctx.getTarget(),
                    pctx.describe(true, null),
                    pctx.getJobStateData().getOwner());
            }
            public Entity describe() {
                return DoneTask.describe();
            }
        },
        ERROR(70) {
            public void process(PowercycleContext pctx) throws Exception {
                ErrorTask task = new ErrorTask();
                task.execute(pctx);
                CleanupTask cleanuptask = new CleanupTask();
                cleanuptask.execute(pctx);
                MessagingManager.getInstance().send(MessagingManager.CATEGORY.remediate,
                    MessagingManager.TYPE.ASSET, pctx.getTarget(),
                    pctx.describe(false, null),
                    pctx.getJobStateData().getOwner());
            }
            public Entity describe() {
                return null;
            }
        },
        CANCELLED(80) {
            public void process(PowercycleContext pctx) throws Exception {
                CancelTask task = new CancelTask();
                task.execute(pctx);
                CleanupTask cleanuptask = new CleanupTask();
                cleanuptask.execute(pctx);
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
