package com.ebay.cloud.reparo.jobs.tasks;

import net.sf.json.JSONObject;

import java.util.Date;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.JobUtil;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;

public class ValidateServerPingTask {
	private static final RollingTimer Task = RollingTimer.getTimer("JobsManager.ValidateServerPing", "VALIDATE_SERVER_PING");
	private static final long TIME_OUT = PaasContext.getLongProperty("server.pingcheck.timeout", 450); 
	public static Entity describe() {
		return DescribeUtils.describeStage("ValidateServerPingTask", Entity.JOB_SERVICE, "Verify the server job by determining that the node server can be pinged.");
	}

	public boolean execute(JobContext ctx, FaultReport.FAULT fault) throws Exception {
		RollingTimer rt = Task.copy();
		try {            
			rt.start();

			final JSONObject jsonResult = ctx.getJsonResult();
			final JSONObject jsonInput = ctx.getJsonInput();

			jsonResult.put(JobConstants.REMEDIATE_C3_HYPERVISOR_EXCEPTION_NOTIFY, false);
			final String target = jsonInput.getString(JobConstants.TARGETS);
			if (StringUtils.isBlank(target)) {
				jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
				ctx.setResult(jsonResult);
				ctx.changeJobData(JobStatusEnum.ERROR, "Server not found");
				return false;
			}

			String action = "";
			if (jsonInput.containsKey(JobConstants.INSTANCE_ACTION)) {
				action = jsonInput.getString(JobConstants.INSTANCE_ACTION);
			}

			String nodeServer = jsonInput.containsKey(JobConstants.NODE_SERVER) ? jsonInput.getString(JobConstants.NODE_SERVER) : 
				(jsonResult.containsKey(JobConstants.NODE_SERVER) ? jsonResult.getString(JobConstants.NODE_SERVER) : target);

			if (StringUtils.isBlank(nodeServer)) {
				ctx.changeJobData(JobStatusEnum.ERROR, "There is no target available.");
				return false; 
			}
			if(jsonInput.containsKey(JobConstants.VALIDATE_SERVER_PING_CHECK_RETRY) && jsonInput.getBoolean(JobConstants.VALIDATE_SERVER_PING_CHECK_RETRY)){
				if(!jsonResult.containsKey(JobConstants.VALIDATE_SERVER_PING_CHECK_ACTIVE_TIME)){
					LOG.INFO(ValidateServerPingTask.class, "no active time");
					jsonResult.put(JobConstants.VALIDATE_SERVER_PING_CHECK_ACTIVE_TIME, new Date().getTime()/1000);
				}
				
			    if(!jsonResult.containsKey(JobConstants.VALIDATE_SERVER_PING_CHECK_TIME_OUT)){
			    	LOG.INFO(ValidateServerPingTask.class, "no time out");
			    	jsonResult.put(JobConstants.VALIDATE_SERVER_PING_CHECK_TIME_OUT, TIME_OUT);
			    }

			    int checkCount = 1;
			    if(jsonResult.containsKey(JobConstants.VALIDATE_SERVER_PING_CHECK_COUNT)){
			    	checkCount = jsonResult.getInt(JobConstants.VALIDATE_SERVER_PING_CHECK_COUNT) + 1;
			    }
			    jsonResult.put(JobConstants.VALIDATE_SERVER_PING_CHECK_COUNT, checkCount);
			}
	
			try {
				if (!"stop".equalsIgnoreCase(action) && !NetworkUtil.ping(nodeServer)) {
					jsonResult.put(JobConstants.REASON, fault);
					if(jsonInput.containsKey(JobConstants.VALIDATE_SERVER_PING_CHECK_RETRY) && jsonInput.getBoolean(JobConstants.VALIDATE_SERVER_PING_CHECK_RETRY)){
						LOG.INFO(ValidateServerPingTask.class, "the "+jsonResult.getInt(JobConstants.VALIDATE_SERVER_PING_CHECK_COUNT) +" time to do server ping check,update");
					}else {
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Failed to ping server: "
						+ nodeServer);
					}
					ctx.setResult(jsonResult);
					return false;
				} else if ("stop".equalsIgnoreCase(action) && NetworkUtil.ping(nodeServer)) {
					jsonResult.put(JobConstants.REASON, fault);
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Still can ping server: "
							+ nodeServer);
					ctx.setResult(jsonResult);
					return false;
				}else{
					ctx.changeJobData(JobStatusEnum.EXECUTING, action+" succeeded for: " + nodeServer);
					return true;
				}     
			} catch (Exception xe) {
				LOG.ERROR(this, xe, "Validate server ping check failure on " + nodeServer);
				jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR);
				ctx.setResult(jsonResult);
				ctx.changeJobData(JobStatusEnum.EXECUTING, xe,
						"Fault performing validate server ping");
				return false;
			}  
		} finally {
			rt.stop();
		}
	}
}
