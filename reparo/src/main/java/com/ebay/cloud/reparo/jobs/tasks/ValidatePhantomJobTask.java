package com.ebay.cloud.reparo.jobs.tasks;

import java.util.Date;

import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jira.JiraClient;
import com.ebay.cloud.reparo.jira.JiraClient.TYPES;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.nova.PhantomManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.snow.SnowClient;
import com.ebay.cloud.reparo.snow.SnowClient.Status;
import com.ebay.cloud.reparo.snow.service.TraceAndSnowService;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

public class ValidatePhantomJobTask {

    private static final RollingTimer Task = RollingTimer.getTimer(
        "JobsManager.ValidatePhantomJob", "VALIDATE_PHANTOM_JOB");

    public static Entity describe() {
        return DescribeUtils.describeStage("ValidatePhantomJobTask",
            Entity.PHANTOM_SERVICE,
            "Call Phantom to verify that the Phantom job completed successfully. If there any faults, they are reported.");
    }

    public JobConstants.TASKSTATUS execute(JobContext ctx) throws Exception {
        RollingTimer rt = Task.copy();

        try {
            
            rt.start();

            final JSONObject jsonResult = ctx.getJsonResult();
            final JSONObject jsonInput = ctx.getJsonInput();
            
            int TIMEOUT = 0;
            if (jsonResult.containsKey(JobConstants.VALIDATE_PHANTOM_JOB_TIME)) {
                TIMEOUT = jsonResult.getInt(JobConstants.VALIDATE_PHANTOM_JOB_TIME);
            }

            String jobType = "";
            if (jsonResult.containsKey(JobConstants.JOB_TYPE)) {
                jobType = jsonResult.getString(JobConstants.JOB_TYPE);
            }
            final long activateTime = Long.parseLong(jsonResult.getString(JobConstants.ACTIVATE_TIME));
            
            jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_VALIDATE_PHANTOM_JOB);
            jsonResult.put(JobConstants.REMEDIATE_C3_HYPERVISOR_OPERATION, "validate phantom");
            jsonResult.put(JobConstants.REMEDIATE_C3_HYPERVISOR_EXCEPTION_NOTIFY, true);

            if (((new Date()).getTime() / 1000) > activateTime + TIMEOUT) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.PHANTOM.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.EXECUTING, "Timeout Waiting for the job to complete");
                LOG.ERROR(this, jobType + " Job timed out: " + ctx.getJobId());
                return JobConstants.TASKSTATUS.TIMEOUT;
            }
            
            if (jsonInput.containsKey(JobConstants.DRYRUN) && jsonInput.getBoolean(JobConstants.DRYRUN)) {
                ctx.changeJobData(JobStatusEnum.EXECUTING, "Dry run for Add capacity completed.");
                return JobConstants.TASKSTATUS.COMPLETED; 
            }

            final String jobid = jsonResult.getString(JobConstants.JOBID);
            if (StringUtils.isBlank(jobid)) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR, "No Phantom job ID found");
                return JobConstants.TASKSTATUS.ERROR;
            }
            
            
            PaasResponse r = new PaasResponse("jobResponse", null, null, null, null);
            boolean jobcompleted = false;
            try {
                boolean jobStatus = false;
                if(Validator.isReparoJob(jobid)) {
                    jobStatus = JobsManager.getInstance().getReparoJobStatus(r, jobid);
                } else {
                    jobStatus = PhantomManager.getInstance().getJobStatus(r, jobid, true, jsonResult);
                }
                if (!jobStatus) {
                    String jobErrorMsg = jobType + " Job failed. " + r.getStatus().getMessage();
                    //update trace ticket with information.
                    postAddCapacityResultsToTrace(jsonResult, jobid);
                    LOG.ERROR(this, jobErrorMsg); 
                    FaultReport.FAULT fault = FaultReport.FAULT.PHANTOM;
                    jsonResult.put(JobConstants.REASON, fault.toString());
                    ctx.changeJobData(JobStatusEnum.EXECUTING, jobErrorMsg);
                    ctx.setResult(jsonResult);
                    return JobConstants.TASKSTATUS.ERROR;
                    
                } else {
                	if (r.getStatus().getStatusCode() == PaasStatus.ERROR) { 
                		String jobErrorMsg = jobType + " Job failed. " + r.getStatus().getMessage();
                        //update trace ticket with information.
                        postAddCapacityResultsToTrace(jsonResult, jobid);
                        LOG.ERROR(this, jobErrorMsg); 
                        FaultReport.FAULT fault = FaultReport.FAULT.PHANTOM;
                        jsonResult.put(JobConstants.REASON, fault.toString());
                        ctx.changeJobData(JobStatusEnum.EXECUTING, jobErrorMsg);
                        ctx.setResult(jsonResult);
                        return JobConstants.TASKSTATUS.ERROR;
                	}else if (r.getStatus().getStatusCode() == PaasStatus.OK) {                        
                        jsonResult.put(JobConstants.JOBID, r.getId());
                        ctx.changeJobData(JobStatusEnum.EXECUTING, 
                            jobType + " " +r.getStatus().getMessage());
                        jobcompleted = true;
                    }
                }
            } catch (Exception xe) {
                String validateJobMsg = jobType + " Job failed with Exception:"+ xe.getMessage();
                LOG.ERROR(this, validateJobMsg);
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.EXECUTING, xe, 
                    jobType + " job exception occured");
                return JobConstants.TASKSTATUS.ERROR;
            }
            
            if (jobcompleted) {
                ctx.setResult(jsonResult);
                //if job is completed post the capacity results to trace ticket
                postAddCapacityResultsToTrace(jsonResult, jobid);
                return JobConstants.TASKSTATUS.COMPLETED; 
            } else {
                ctx.setResult(jsonResult);
                return JobConstants.TASKSTATUS.IN_FLIGHT;
            }
        } finally {
            rt.stop();
        }
    }
    
    public void createJiraforFailedAddCapacityJobs(String jobErrorMsg, JobContext ctx, String jobid) {
    	if (jobid.contains("OnboardBatchCapacityJob") && PaasContext.getBooleanProperty("phantom.addcapacity.jira.enable", false)) {
    		String jiraId = null;
    		try {
	            JiraClient jiraclient = JiraClient.getJiraClient();
	            jiraId =jiraclient.createTicket(TYPES.ILCM, null, null, null, null, 
						"Phantom AddCapacity Failure",
						jobErrorMsg, "_REPARO_ADMIN");
	            LOG.INFO(this, "Add capacity failed jira id " + jiraId);
    		} catch (Exception e) {
    			LOG.ERROR(this, "Failure creating jira ticket");
    		}
			if (StringUtils.isNotBlank(jiraId)) {
				ctx.changeJobData(JobStatusEnum.EXECUTING, "Opened Jira ticket[id:" + jiraId + "] for AddCapacityJob failure!");
            } else {
                ctx.changeJobData(JobStatusEnum.EXECUTING, "Failed to open Jira ticket[id:" + jiraId + "] for AddCapacityJob failure");
            } 
        } 
    }
    
    /*public void postAddCapacityResultsToTrace(JSONObject jsonResult, String jobid) {
    	if (jobid.contains("OnboardBatchCapacityJob")) {
	    	String ticket =  null;
	    	String newlyAddedHostnames = null;
	    	String count = null;
	    	if (jsonResult.containsKey(JobConstants.TICKET_ID)) {
	    		ticket = jsonResult.getString(JobConstants.TICKET_ID);
	    	}
	    	if (jsonResult.containsKey(JobConstants.HYPERVISOR_FQDN) && jsonResult.containsKey(JobConstants.HOST_COUNT)) {
	    		newlyAddedHostnames = jsonResult.getString(JobConstants.HYPERVISOR_FQDN);
	    		count = jsonResult.getString(JobConstants.HOST_COUNT);
	    	}
	    	if (StringUtils.isNotBlank(ticket) && newlyAddedHostnames != null && StringUtils.isNotBlank(newlyAddedHostnames) && 
	    			StringUtils.isNotBlank(count)) {
	    		try {
		    		final TraceService trace = TraceService.getService();
		    		StringBuilder msg = new StringBuilder();
		    		msg.append("Phantom Job ID : " + jobid +"\r\n");
		    		msg.append("No of successfull host added : " + count +"\r\n");
		    		msg.append("New Hostnames " + newlyAddedHostnames);
		    		
		    		trace.updateAutoCRTicketMessage(ticket, msg.toString());
	    		} catch (Exception e) {
	    			LOG.ERROR(this, e, "Failed to update the addcapacity results to trace for tickek " + ticket + " : " +e.getMessage());
	    		}
	    	}
    	}
    }*/
    
    public void postAddCapacityResultsToTrace(JSONObject jsonResult, String jobid) {
    	if (jobid.contains("OnboardBatchCapacityJob")) {
	    	String ticket =  null;
	    	String transid =  null;
	    	String newlyAddedHostnames = null;
	    	String count = null;
	    	if (jsonResult.containsKey(JobConstants.TRANS_ID)) {
	    		transid = jsonResult.getString(JobConstants.TRANS_ID);
	    	}
	    	if (jsonResult.containsKey(JobConstants.TICKET_ID)) {
	    		ticket = jsonResult.getString(JobConstants.TICKET_ID);
	    	}
	    	if (jsonResult.containsKey(JobConstants.HYPERVISOR_FQDN) && jsonResult.containsKey(JobConstants.HOST_COUNT)) {
	    		newlyAddedHostnames = jsonResult.getString(JobConstants.HYPERVISOR_FQDN);
	    		count = jsonResult.getString(JobConstants.HOST_COUNT);
	    	}
	    	if (StringUtils.isNotBlank(ticket) && newlyAddedHostnames != null && StringUtils.isNotBlank(newlyAddedHostnames) && 
	    			StringUtils.isNotBlank(count)) {
	    		try {
		    		StringBuilder msg = new StringBuilder();
		    		msg.append("Phantom Job ID : " + jobid +"\r\n");
		    		msg.append("Number of hosts to be added : " + count +"\r\n");
		    		if (jsonResult.containsKey("successful_host_count")) {
		    			msg.append("Number of successfull host added : " + jsonResult.getInt("successful_host_count") +"\r\n");
		    		}
		    		msg.append("New Hostnames " + newlyAddedHostnames);
		    		
		    		SnowClient.getService().updateCRStatusAndComments(transid, Status.Closed.name, msg.toString(), null);
	    		} catch (Exception e) {
	    			LOG.ERROR(this, e, "Failed to update the addcapacity results to trace for ticket " + ticket + " : " +e.getMessage());
	    		}
	    	} else if (StringUtils.isNotBlank(ticket)) {
	    		try {
		    		StringBuilder msg = new StringBuilder();
		    		msg.append("Phantom Job ID : " + jobid +"\r\n");
		    		msg.append("Number of hosts to be added : " + count +"\r\n");
		    		msg.append("Phantom Job Failed, no hosts have been added \r\n");
		    		
		    		SnowClient.getService().updateCRStatusAndComments(transid, Status.Closed.name, msg.toString(), null);
	    		} catch (Exception e) {
	    			LOG.ERROR(this, e, "Failed to update the addcapacity results to trace for ticket " + ticket + " : " +e.getMessage());
	    		}
	    		
	    	}
    	}
    }
}
