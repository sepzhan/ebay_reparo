package com.ebay.cloud.reparo.jobs.tasks;

import java.util.Date;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.lcm.LCMState;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateUpdate;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.ConverterUtils;
import com.ebay.cloud.reparo.util.LOG;

import net.sf.json.JSONObject;

public class TriggerMigrateTask {
	
	public static final int TIMEOUT = PaasContext.getIntProperty("iaas.faultymigrate.timeout", 3600);
	private static final RollingTimer Task = RollingTimer.getTimer(
			"TriggerMigrateTask", "faultymigrate asset before reimage");

	public static Entity describe() {
		return DescribeUtils.describeStage("TriggerMigrateTask",
            Entity.CMS_SERVICE,
            "faultymigrate asset before reimage when asset in error lcm state");
	}
	
	
	public boolean execute(JobContext ctx) throws Exception{
		RollingTimer rt = Task.copy();
		try {
			rt.start();
			final JSONObject jsonResult = ctx.getJsonResult();
            final JSONObject jsonInput = ctx.getJsonInput();
            
            final String assetid = jsonInput.getString(JobConstants.TARGETS);
			final String rackid = jsonInput.getString(JobConstants.PARENT);
			jsonResult.put(JobConstants.ACTIVATE_TIME, (new Date()).getTime() / 1000);
            jsonResult.put(JobConstants.VALIDATE_IAAS_JOB_TIME, TIMEOUT);
            jsonResult.put(JobConstants.JOB_TYPE, JobConstants.OFF_BOARD);
            boolean skipoffboard = false;
            try{
            	skipoffboard = jsonResult.getBoolean(JobConstants.FAULTYMIGRATE_SKIP_OFFBOARD);
            }catch(Exception ignore){}
			String fqdn = null;
			if (jsonInput.containsKey(JobConstants.NODE_SERVER)) {
				fqdn = jsonInput.getString(JobConstants.NODE_SERVER);
			}
			try {
//				EntityResult noderesult = StateServer.getInstance().nodeServerLogicalOnAsset(assetid, 
//                    StateServer.SOURCE.DEFAULT);
//                
//                if(noderesult == null || noderesult.getTotalNum() != 1){
//                	LOG.ERROR(this, "Node server does not exist of failed retrieving by FQDN: "+fqdn+" For target: "+assetid);
//                	ctx.setResult(jsonResult);
//                	ctx.changeJobData(JobStatusEnum.EXECUTING, "Failed kicking of OffBoard Reparo JOB. Node server not found for FQDN: "+fqdn);
//                	return false;
//                }
//                
//                Entity nodeServer = noderesult.getFirst();
//        	        
//        	    EntityResponse r = new EntityResponse(JobConstants.FIXASSETJOBACTION,  assetid, null, null, null);
//        	    EntityResult result = StateServer.getInstance().asset(rackid, assetid, 
//                        StateServer.SOURCE.DEFAULT);
//                
//                r.setUser(ctx.getJobStateData().getOwner());
//                Entity asset = result.getSingle();
//                    
//                String ipaddress = nodeServer.get("ipaddress");
//                String serverType = nodeServer.get("type");
//                
//                JobsManager.getInstance().offboard(r, assetid, rackid, 
//                        asset.get(StateConstants.CLASS_OF_SERVICE), assetid, fqdn, ipaddress, 
//                        serverType, false, false,
//                        asset.get(StateConstants.RESERVED_RESOURCE), false,
//                        asset.get(StateConstants.SERIAL),
//                        asset.get(StateConstants.MAC), asset.get(StateConstants.MANUFACTURER),
//                        asset.get(StateConstants.BMC_IPADDRESS), nodeServer.get(StateConstants.COMPUTETYPE), false,skipoffboard);
//                
//                if(!StringUtils.isBlank(r.getId()) && r.getId().contains("OffBoardJob")){
//                	jsonResult.put(JobConstants.JOBID, r.getId());
//                	ctx.setResult(jsonResult);
//                	ctx.changeJobData(JobStatusEnum.EXECUTING, "Kicked of OffBoard Reparo JOB "+r.getId());
//                } else {
//                	ctx.setResult(jsonResult);
//                	ctx.changeJobData(JobStatusEnum.EXECUTING, "Failed kicking of OffBoard Reparo JOB "+r.getId()+" "+r.getStatus().getMessage());
//                }
				ctx.changeJobData(JobStatusEnum.EXECUTING, "Disabled kicking of OffBoard Reparo JOB");
                return true;
			} catch (Exception xe) {
				String message = "Failure calling faulty esx migration for " + assetid;
                LOG.ERROR(this, xe, message);
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.EXECUTING, xe, message);
                return false;
			}
		}finally {
			rt.stop();
		}
		
	}
}