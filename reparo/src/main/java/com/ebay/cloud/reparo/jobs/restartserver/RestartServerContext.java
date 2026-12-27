package com.ebay.cloud.reparo.jobs.restartserver;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;

import org.apache.commons.lang3.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.ipmi.BMC;
import com.ebay.cloud.reparo.ipmi.BMCSPCIntegrationService;
import com.ebay.cloud.reparo.ipmi.BMCSPCIntegrationService.BMCOperation;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.powercycle.PowercycleContext.Stage;
import com.ebay.cloud.reparo.jobs.tasks.CancelPendingTask;
import com.ebay.cloud.reparo.jobs.tasks.CancelTask;
import com.ebay.cloud.reparo.jobs.tasks.CleanupTask;
import com.ebay.cloud.reparo.jobs.tasks.DoneTask;
import com.ebay.cloud.reparo.jobs.tasks.ErrorTask;
import com.ebay.cloud.reparo.jobs.tasks.InitialTask;
import com.ebay.cloud.reparo.jobs.tasks.NotifyPostRestartTask;
import com.ebay.cloud.reparo.jobs.tasks.NotifyRebootFailureTask;
import com.ebay.cloud.reparo.jobs.tasks.PoweroffTask;
import com.ebay.cloud.reparo.jobs.tasks.PoweronTask;
import com.ebay.cloud.reparo.jobs.tasks.RestartServerTask;
import com.ebay.cloud.reparo.jobs.tasks.RestartVMsTask;
import com.ebay.cloud.reparo.jobs.tasks.ValidateIAASJobTask;
import com.ebay.cloud.reparo.jobs.tasks.ValidateServerPingTask;
import com.ebay.cloud.reparo.jobs.tasks.generic.NotifyVMUserByEmailTask;
import com.ebay.cloud.reparo.messaging.MessagingManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobStage;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.util.LOG;

import net.sf.json.JSONObject;

/**
 * RestartServer Context and State Machine
 */
public class RestartServerContext extends JobContext
{
    public RestartServerContext(final ExecutionContext ctx, final SchedulerManager scheduler)
        throws Exception {
        super(ctx, scheduler, "RestartServer");
    }

    public void setCurrentStage(Stage restartServerStage) {
        LOG.DEBUG(this, String.format("Job {%s} status is: {%s} nextStage is {%s}",
            getJobId(), getJobStatus(), restartServerStage));
        m_context.getJobStateData().setJobStage(restartServerStage.code());
    }

    public Stage getCurrentStage() {
        Stage restartServerStage = Stage.lookup(m_context.getJobStateData().getJobStage());
        if (restartServerStage == null)
            restartServerStage = Stage.INITIAL;
        LOG.DEBUG(this, String.format("Job {%s} execution status {%s} stage {%s}",
            getJobId(), getJobStatus(), restartServerStage));
        return restartServerStage;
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
    ** RestartServer State Machine
    */
    public interface RestartServerAPI extends JobStage {
        // Process the task
        void process(RestartServerContext xctx) throws Exception;
    }

    public enum Stage implements RestartServerAPI { //NOSONAR
        INITIAL(10) {
            public void process(RestartServerContext xctx) throws Exception {
                InitialTask task = new InitialTask();
                if (task.execute(xctx)) {
                    if (!xctx.isDone()) {
                        xctx.setCurrentStage(Stage.VALIDATE_NOTIFY);
                    }
                } else {
                    xctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                return InitialTask.describe();
            }
        },
        VALIDATE_NOTIFY(15) {
			public void process(RestartServerContext fctx) throws Exception {
				
				final JSONObject jsonInput = fctx.getJsonInput();
				
				
				//clcm5865 add asset serial number check before power on/off/cycle            	
            	final String assetid = jsonInput.getString(JobConstants.ID);
            	if(Validator.isAsset(assetid)){
	            	final String rackid = jsonInput.getString(JobConstants.PARENT);
	            	EntityResult result = StateServer.getInstance().asset(rackid, assetid, StateServer.SOURCE.DEFAULT);
	                Entity asset = result.getSingle();            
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
	    				fctx.changeJobData(JobStatusEnum.EXECUTING, "Lom not working or fru #serial mismatch detected. ipmi: "+ serial+", cms: "+serial_num+". Please run fixlom first. Fail the job.");
	    				fctx.setCurrentStage(Stage.ERROR);
						return;
	    			}else{
	    				fctx.changeJobData(JobStatusEnum.EXECUTING, "fru serial# check passed. "+serial);
	    			}
            	}
    			
				
				
				if (!jsonInput.containsKey(JobConstants.NOTIFY_END_USER)){
					fctx.changeJobData(JobStatusEnum.EXECUTING, "Skip notify end users about starting reboot");
					fctx.setCurrentStage(Stage.RESTARTSERVER);
					return;
				}
				
				NotifyVMUserByEmailTask task = new NotifyVMUserByEmailTask();
				final JSONObject jsonResult = fctx.getJsonResult();
				
				jsonResult.put(JobConstants.EMAIL_TEMPLATE, 
						PaasContext.getProperty("ctx.mail.notify.generic.template")
						);
				String templatePath = PaasContext.getProperty("ctx.mail.notify.generic.template");
				task.setTemplate(templatePath);
				if (task.execute(fctx)) {
					if (fctx.isDryRun() || StringUtils.equalsIgnoreCase(fctx.getJobStatus().toString(), JobConstants.TASKSTATUS.COMPLETED.toString())) {
               		 	fctx.setCurrentStage(Stage.DONE);
					}
					fctx.setCurrentStage(Stage.RESTARTSERVER);
				
				} else {
					fctx.setCurrentStage(Stage.ERROR);
				}
			}
			public Entity describe() {
				return NotifyVMUserByEmailTask.describe();
			}
		},
        RESTARTSERVER(20) {
            public void process(RestartServerContext xctx) throws Exception {
                RestartServerTask task = new RestartServerTask();
                if (task.execute(xctx)) {
                    if (!xctx.isDone()) {
                    	xctx.setCurrentStage(Stage.VALIDATE_REBOOT_SERVER);
                    }
                } else {
                    // Attempt to power cycle if restarting BM
                    final JSONObject jsonInput = xctx.getJsonInput();
                    if (jsonInput.containsKey(JobConstants.BMC_IP)) {
                        xctx.setCurrentStage(Stage.POWEROFF);
                    } else {
                        xctx.setCurrentStage(Stage.ERROR);
                    }
                }
            }
            public Entity describe() {
                Entity e = RestartServerTask.describe();
                DescribeUtils.noteDelay(e, PaasContext.getIntProperty("job.restart.delay", 300));
                DescribeUtils.addCondition(e, Stage.POWEROFF.toString(),
                    "Power cycle the compute if restart fails and we are restarting a baremetal.");
                return e;
            }
        },
        VALIDATE_REBOOT_SERVER(25) {
            public void process(RestartServerContext xctx) throws Exception {
                ValidateIAASJobTask task = new ValidateIAASJobTask();
                JobConstants.TASKSTATUS status = task.execute(xctx);
                if (!xctx.isDone()) {
                    switch (status) {
                        case COMPLETED:
                        	xctx.delayJob(PaasContext.getIntProperty("job.restart.delay", 300));
                        	xctx.setCurrentStage(Stage.VALIDATE_SERVER_PING);
                            break;
                        case ERROR: case TIMEOUT:
                        	// Allow using IPMI power cycle if restarting BM
                            final JSONObject jsonInput = xctx.getJsonInput();
                            if (jsonInput.containsKey(JobConstants.BMC_IP)) {
                                xctx.setCurrentStage(Stage.POWEROFF);
                            } else {
                                xctx.setCurrentStage(Stage.ERROR);
                            }
                            break;
                        case CANCELLED:
                        	xctx.setCurrentStage(Stage.CANCELLED);
                            break;
                        default:
                        	xctx.setCurrentStage(Stage.VALIDATE_REBOOT_SERVER);
                            break;
                    }
                }
            }
            public Entity describe() {
                return ValidateIAASJobTask.describe();
            }
        },
        VALIDATE_SERVER_PING(30) {
            public void process(RestartServerContext xctx) throws Exception {
                ValidateServerPingTask task = new ValidateServerPingTask();
                if (task.execute(xctx, FaultReport.FAULT.IAAS)) {
                    if (!xctx.isDone()) {
                        if (xctx.isRestartVMs()) {
                            xctx.setCurrentStage(Stage.RESTARTVMS);
                        } else {
                            xctx.setCurrentStage(Stage.DONE);
                        }
                    }
                } else {
                    final JSONObject jsonInput = xctx.getJsonInput();
                    if (jsonInput.containsKey(JobConstants.BMC_IP)) {
                        xctx.setCurrentStage(Stage.POWEROFF);
                    } else {
                        xctx.setCurrentStage(Stage.ERROR);
                    }
                }
            }
            public Entity describe() {
                return ValidateServerPingTask.describe();
            }
        },
        POWEROFF(40) {
            public void process(RestartServerContext xctx) throws Exception {
                PoweroffTask task = new PoweroffTask();
                task.execute(xctx);
                // Attempt to power on regardless of power off status
                if (!xctx.isDone()) {
                    xctx.setCurrentStage(Stage.POWERON);
                }
            }
            public Entity describe() {
                return PoweroffTask.describe();
            }
        },
        POWERON(50) {
            public void process(RestartServerContext xctx) throws Exception {
                PoweronTask task = new PoweronTask();
                if (task.execute(xctx)) {
                    if (!xctx.isDone()) {
                        xctx.delayJob(PaasContext.getIntProperty("job.restart.delay", 600));
                        xctx.setCurrentStage(Stage.VALIDATE_POWERCYCLE);
                    }
                } else {
                    xctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                Entity e = PoweronTask.describe();
                DescribeUtils.noteDelay(e, PaasContext.getIntProperty("job.restart.delay", 300));
                return e;
            }
        },
        
		VALIDATE_POWERCYCLE(60) {
			public void process(RestartServerContext xctx) throws Exception {
				ValidateServerPingTask task = new ValidateServerPingTask();
				boolean pingableAfterReboot = false;
				if (task.execute(xctx, FaultReport.FAULT.IPMI)) {
					pingableAfterReboot = true;
					if (!xctx.isDone()) {
						if (xctx.isRestartVMs()) {
							xctx.setCurrentStage(Stage.RESTARTVMS);
						} else {
							if (pingableAfterReboot) {
								xctx.setCurrentStage(Stage.DONE);
							} else {
								xctx.setCurrentStage(Stage.ERROR);
							}
						}
					}
				} else { // not pingable
					xctx.setCurrentStage(Stage.NOTIFY_REBOOT_FAILURE);
				}
				final JSONObject jsonResult = xctx.getJsonResult();
				jsonResult.put(JobConstants.PINGABLE_AFTER_REBOOT, pingableAfterReboot);
				xctx.setResult(jsonResult);
				LOG.DEBUG(this, "Set " + JobConstants.PINGABLE_AFTER_REBOOT + " to be " + pingableAfterReboot + ".");
			}

			public Entity describe() {
				return ValidateServerPingTask.describe();
			}
		},

        RESTARTVMS(70) {
            public void process(RestartServerContext xctx) throws Exception {
                RestartVMsTask task = new RestartVMsTask();
                if (task.execute(xctx)) {
                    if (!xctx.isDone()) {
                        xctx.setCurrentStage(Stage.NOTIFY_HYPERVISOR_UP);
                    }
                } else {
                    xctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                return RestartVMsTask.describe();
            }
        },
        NOTIFY_HYPERVISOR_UP(73) {
			public void process(RestartServerContext fctx) throws Exception {
				final JSONObject jsonInput = fctx.getJsonInput();
				JSONObject jsonResult = fctx.getJsonResult();
				Boolean pingableAfterReboot = true;
				if (jsonResult.containsKey(JobConstants.PINGABLE_AFTER_REBOOT)) {
					String pingableAfterRebootVal = jsonResult.getString(JobConstants.PINGABLE_AFTER_REBOOT);
					try {
						pingableAfterReboot = Boolean.valueOf(pingableAfterRebootVal);
					} catch (Exception e) {
						String msg = "The value of " + JobConstants.PINGABLE_AFTER_REBOOT + " is " + pingableAfterRebootVal;
						LOG.ERROR(this, e, msg);
					}
				}
				if (!jsonInput.containsKey(JobConstants.NOTIFY_END_USER)){
					fctx.changeJobData(JobStatusEnum.EXECUTING, "Skip notify end users about finishing reboot");
					fctx.setCurrentStage(Stage.DONE);
					return;
				}
				NotifyPostRestartTask task = new NotifyPostRestartTask();
				if (task.execute(fctx)) {
					if (pingableAfterReboot) {
						fctx.setCurrentStage(Stage.DONE);
					} else {
						fctx.setCurrentStage(Stage.ERROR);
					}
					return;
				} else {
					fctx.setCurrentStage(Stage.ERROR);
				}
			}
			public Entity describe() {
				return NotifyPostRestartTask.describe();
			}
		},
		
		NOTIFY_REBOOT_FAILURE(75) {
			public void process(RestartServerContext fctx) throws Exception {
				final JSONObject jsonInput = fctx.getJsonInput();
				JSONObject jsonResult = fctx.getJsonResult();
				Boolean pingableAfterReboot = true;
				if (jsonResult.containsKey(JobConstants.PINGABLE_AFTER_REBOOT)) {
					String pingableAfterRebootVal = jsonResult.getString(JobConstants.PINGABLE_AFTER_REBOOT);
					try {
						pingableAfterReboot = Boolean.valueOf(pingableAfterRebootVal);
					} catch (Exception e) {
						String msg = "The value of " + JobConstants.PINGABLE_AFTER_REBOOT + " is " + pingableAfterRebootVal;
						LOG.ERROR(this, e, msg);
					}
				}
				if (!jsonInput.containsKey(JobConstants.NOTIFY_END_USER)){
					fctx.changeJobData(JobStatusEnum.EXECUTING, "Skip notify end users about finishing reboot");
					if (pingableAfterReboot) {
						fctx.setCurrentStage(Stage.DONE);
					} else {
						fctx.setCurrentStage(Stage.ERROR);
					}
					return;
				}
				
				NotifyRebootFailureTask task = new NotifyRebootFailureTask();
				if (task.execute(fctx)) {
					if (pingableAfterReboot) {
						fctx.setCurrentStage(Stage.DONE);
					} else {
						fctx.setCurrentStage(Stage.ERROR);
					}
				} else {
					fctx.setCurrentStage(Stage.ERROR);
				}
			}
			public Entity describe() {
				return NotifyRebootFailureTask.describe();
			}
		},
        CANCEL_PENDING(80) {
            public void process(RestartServerContext xctx) throws Exception {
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
        DONE(90) {
            public void process(RestartServerContext xctx) throws Exception {
                DoneTask task = new DoneTask();
                task.execute(xctx);
                CleanupTask cleanuptask = new CleanupTask();
                cleanuptask.execute(xctx);
                MessagingManager.getInstance().send(MessagingManager.CATEGORY.remediate,
                    MessagingManager.TYPE.SERVER, xctx.getTarget(),
                    xctx.describe(true, null),
                    xctx.getJobStateData().getOwner());
            }
            public Entity describe() {
                return DoneTask.describe();
            }
        },
        ERROR(100) {
            public void process(RestartServerContext xctx) throws Exception {
                ErrorTask task = new ErrorTask();
                task.execute(xctx);
                CleanupTask cleanuptask = new CleanupTask();
                cleanuptask.execute(xctx);
                MessagingManager.getInstance().send(MessagingManager.CATEGORY.remediate,
                    MessagingManager.TYPE.SERVER, xctx.getTarget(),
                    xctx.describe(false, null),
                    xctx.getJobStateData().getOwner());
            }
            public Entity describe() {
                return null;
            }
        },
        CANCELLED(110) {
            public void process(RestartServerContext xctx) throws Exception {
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
