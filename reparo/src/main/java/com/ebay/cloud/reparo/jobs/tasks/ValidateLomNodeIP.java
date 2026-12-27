package com.ebay.cloud.reparo.jobs.tasks;

import java.util.List;

import org.apache.commons.lang.StringUtils;

import net.sf.json.JSONObject;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.odb.OdbManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStateData;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

public class ValidateLomNodeIP {

	private static final RollingTimer Task = RollingTimer.getTimer(
			"JobsManager.FixNodeLom", "Fix Node Lom");


	public static Entity describe() {
		return DescribeUtils.describeStage("ValiateNodeLomIP",
            Entity.CMS_SERVICE,
		    "Checks if the new dhcp ip exists in CMS.");
	}

	public boolean execute(JobContext ctx) throws Exception {
		RollingTimer rt = Task.copy();
		try {
			rt.start();

			final JobStateData jobStateData = ctx.getJobStateData();
			final JSONObject jsonResult = ctx.getJsonResult();
			final JSONObject jsonInput = ctx.getJsonInput();
			final String dhcpLomIp = jsonInput.containsKey(JobConstants.DHCP_LOM_IP)? jsonInput.getString(JobConstants.DHCP_LOM_IP):null;
			if(dhcpLomIp == null){
				jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
				LOG.ERROR(null, "Fix Node Lom: Validate DHCP IP Stage, Improper Initialization, DHCP Lom IP not available");
				ctx.setResult(jsonResult);
				ctx.changeJobData(JobStatusEnum.ERROR, 
				"Fix Node Lom: Validate DHCP IP Stage, Unable to Instantiate CMS Manager");
				return false;

			}
			final String assetId = jsonInput.getString(JobConstants.TARGETS);
			if (StringUtils.isBlank(assetId)) {
				jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
				ctx.setResult(jsonResult);
				ctx.changeJobData(JobStatusEnum.ERROR, 
				"There are no server(s) available to be modified");
				return false;
			}

			List<Entity> entitiesList = StateServer.getInstance().searchLomip(dhcpLomIp, StateServer.SOURCE.DEFAULT);
			if(entitiesList == null || entitiesList.size() ==0){
				// Ip is not found in CMS as node or nodelom; go create it
				jsonResult.put(JobConstants.CREATE_NODE_FOR_LOM, Boolean.TRUE);
				ctx.setResult(jsonResult);
				ctx.changeJobData(JobStatusEnum.EXECUTING, 
						"Validate DHCP IP complete for " + assetId);
			}else if (entitiesList.size() > 1){
				//More than one node found for the ip. This should never happen, 
				jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSMODEL.toString());
				ctx.setResult(jsonResult);
				ctx.changeJobData(JobStatusEnum.ERROR, 
				"More than 1 node lom found on the asset. Aborting job");
				return false;
			}
			//this is safe since we have already confirmed that there are more than on entities in the list;
			Entity entity = entitiesList.get(0);
			

			return true;
		}finally{
			rt.stop();
		}

	}
}
