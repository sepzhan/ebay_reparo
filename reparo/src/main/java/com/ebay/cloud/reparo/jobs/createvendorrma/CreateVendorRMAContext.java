package com.ebay.cloud.reparo.jobs.createvendorrma;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.sf.json.JSONObject;

import org.apache.commons.lang3.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.index.BuildTickets;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.tasks.BootstrapTestComputeInitTask;
import com.ebay.cloud.reparo.jobs.tasks.CancelPendingTask;
import com.ebay.cloud.reparo.jobs.tasks.CancelTask;
import com.ebay.cloud.reparo.jobs.tasks.CleanupTask;
import com.ebay.cloud.reparo.jobs.tasks.CreateEnvironmentTask;
import com.ebay.cloud.reparo.jobs.tasks.CreateVendorRMATask;
import com.ebay.cloud.reparo.jobs.tasks.DoneTask;
import com.ebay.cloud.reparo.jobs.tasks.ErrorTask;
import com.ebay.cloud.reparo.lcm.LifeCycleManager;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobStage;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.util.LOG;


/**
 * CreateCompute Context and State Machine
 */
public class CreateVendorRMAContext extends JobContext
{
    public CreateVendorRMAContext(final ExecutionContext ctx, final SchedulerManager scheduler)
        throws Exception {
        super(ctx, scheduler, "CreateVendorRMA");
    }

    public void setCurrentStage(Stage createVendorRMAStage) {
        LOG.DEBUG(this, String.format("Job {%s} status is: {%s} nextStage is {%s}",
            getJobId(), getJobStatus(), createVendorRMAStage));
        m_context.getJobStateData().setJobStage(createVendorRMAStage.code());
    }

    public Stage getCurrentStage() {
        Stage createVendorRMAStage = Stage.lookup(m_context.getJobStateData().getJobStage());
        if (createVendorRMAStage == null)
        	createVendorRMAStage = Stage.INITIAL;
        LOG.DEBUG(this, String.format("Job {%s} execution status {%s} stage {%s}",
            getJobId(), getJobStatus(), createVendorRMAStage));
        return createVendorRMAStage;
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
    ** createVendorRMA State Machine
    */
    public interface CreateVendorRMAAPI extends JobStage {
        // Process the task
        void process(CreateVendorRMAContext xctx) throws Exception;
    }
    

    public enum Stage implements CreateVendorRMAAPI { //NOSONAR
    	INITIAL(100) {
			public void process(CreateVendorRMAContext bctx) throws Exception {
				final JSONObject jsonInput = bctx.getJsonInput();
				final JSONObject jsonResult = bctx.getJsonResult();
				final String assetId = jsonInput.getString(JobConstants.TARGETS);
				String rackid =  jsonInput.getString(StateConstants.RACKID);
				String issue =  jsonInput.getString(JobConstants.ISSUE);
				String description =  jsonInput.getString(JobConstants.DESCRIPTION);
				Entity asset = null;
            	try{
            		EntityResult result = StateServer.getInstance().asset(null, assetId, 
	                        StateServer.SOURCE.DEFAULT);
	                asset = result.getSingle();
	                if(StringUtils.isBlank(issue)){
	            		bctx.changeJobData(JobStatusEnum.EXECUTING, 
	                            "Input: 'issue' can not be empty: "+issue);
	            		bctx.setCurrentStage(Stage.ERROR);
	            		return;
	            	}
	            	if(StringUtils.isBlank(description)){
	            		bctx.changeJobData(JobStatusEnum.EXECUTING, 
	                            "Input: 'description' can not be empty: "+description);
	            		bctx.setCurrentStage(Stage.ERROR);
	            		return;
	            	}
	            	
	                if(asset==null){
	                	bctx.changeJobData(JobStatusEnum.EXECUTING, 
                                "asset not found: " + assetId);
	                	bctx.setCurrentStage(Stage.ERROR);
	                	return;
	                }
	                String tag = asset.get(StateConstants.TAG);
	                String dc = "";
    				if(StringUtils.isNotBlank(rackid) && rackid.indexOf(":")>-1){
    					rackid = rackid.substring(rackid.indexOf(":")+1);
    					dc = rackid.substring(0, rackid.indexOf(":"));	                    					
    					rackid = rackid.replaceAll(":", "-");
    					rackid=rackid.substring(0,rackid.length()-3)+rackid.substring(rackid.length()-2);
    				}
            		List<Entity> tickets = LifeCycleManager.getInstance().getTicketsFromTraceOrSnow(assetId);
            		String sasrvTicket = null;
            		
                    if(null != tickets && !tickets.isEmpty()){
                    	for(Entity ticket : tickets){
                    		if(BuildTickets.TYPE_BREAKFIX.equalsIgnoreCase(ticket.get(StateConstants.TICKETTYPE))){
                    			boolean resolved = "TRUE".equalsIgnoreCase(ticket.get("resolved"));
                    			if(!resolved){                    			
                					sasrvTicket = ticket.get(StateConstants.TICKET_ID);
                    				String pendingOn = ticket.get("pending_on");	                    					                    				                				
                    				if(StringUtils.isNotBlank(pendingOn) && pendingOn.toLowerCase().indexOf("vendor")>-1){
                    					bctx.changeJobData(JobStatusEnum.EXECUTING, 
    	                                        "BreakFix ticket " + ticket.get(StateConstants.TICKET_ID) +" detected opened and pendingon vendor already for the asset " + assetId);
                    					bctx.setCurrentStage(Stage.ERROR);
                	                	return;
                    				}	                    			
                    			}
                    		}
                    	}
                    }
                    if(StringUtils.isNotBlank(sasrvTicket) && StringUtils.isNotBlank(rackid) && StringUtils.isNotBlank(tag) && StringUtils.isNotBlank(dc)){
                    	jsonResult.put(JobConstants.TICKET_ID, sasrvTicket);
                        jsonResult.put(JobConstants.RACKID, rackid);
                        jsonResult.put(JobConstants.DATACENTER, dc);
                        jsonResult.put(JobConstants.ASSET_TAG, tag);
                        bctx.setResult(jsonResult);
                        bctx.changeJobData(JobStatusEnum.EXECUTING, 
                                "Start to create vendor RMA on : "+assetId);
        				bctx.setCurrentStage(Stage.CREATE_VENDOR_RMA);
                    }else{
                    	bctx.changeJobData(JobStatusEnum.EXECUTING, 
                                "Input not all correct, Ticket: "+sasrvTicket+", Location: "+rackid+", DataCenter: "+dc+", AssetTag: "+tag);
                		bctx.setCurrentStage(Stage.ERROR);
                    }
	            	
            	}catch(Exception e){
            		bctx.changeJobData(JobStatusEnum.EXECUTING, 
                            "Error occured: "+e.getMessage());
            		bctx.setCurrentStage(Stage.ERROR);
            		
            	}            	
			}
			public Entity describe() {
				return BootstrapTestComputeInitTask.describe();
			}
		},	
		CREATE_VENDOR_RMA(110) {
            public void process(CreateVendorRMAContext bctx) throws Exception {
            	CreateVendorRMATask task = new CreateVendorRMATask();
                if (task.execute(bctx)) {
                    if (!bctx.isDone()) {
                        bctx.setCurrentStage(Stage.DONE);
                    }
                } else {
                    bctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                return CreateEnvironmentTask.describe();
            }
        },
		
		CANCEL_PENDING(180) {
			public void process(CreateVendorRMAContext bctx) throws Exception {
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
		DONE(190) {
			public void process(CreateVendorRMAContext bctx) throws Exception {
				DoneTask task = new DoneTask();
				task.execute(bctx);
                CleanupTask cleanuptask = new CleanupTask();
                cleanuptask.execute(bctx);                
			}
            public Entity describe() {
                return DoneTask.describe();
            }
		},
		ERROR(200) {
			public void process(CreateVendorRMAContext bctx) throws Exception {
				ErrorTask task = new ErrorTask();
				task.execute(bctx);
                CleanupTask cleanuptask = new CleanupTask();
                cleanuptask.execute(bctx);                
			}
            public Entity describe() {
                return null;
            }
		},
		CANCELLED(210) {
			public void process(CreateVendorRMAContext bctx) throws Exception {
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
