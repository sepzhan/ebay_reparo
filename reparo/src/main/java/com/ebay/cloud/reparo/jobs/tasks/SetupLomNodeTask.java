package com.ebay.cloud.reparo.jobs.tasks;

import java.util.Date;
import java.util.List;
import java.util.Stack;

import org.apache.commons.lang.StringUtils;

import net.sf.json.JSON;
import net.sf.json.JSONObject;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.diagnostics.MiniOS;
import com.ebay.cloud.reparo.dns.ARecord;
import com.ebay.cloud.reparo.dns.DnsClient;
import com.ebay.cloud.reparo.fqdn.DNSException;
import com.ebay.cloud.reparo.fqdn.FQDNManager;
import com.ebay.cloud.reparo.ipmi.BMC;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.multisku.SKUReport;
import com.ebay.cloud.reparo.odb.OdbManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStateData;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.TaskStatusData;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateDelete;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;
import com.ebay.cloud.reparo.test.CMSUtil;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

public class SetupLomNodeTask {

	private static final RollingTimer Task = RollingTimer.getTimer(
			"JobsManager.FixFaultyLomRecursive", "Set up the chain of assets which conflict for the ips");

	public static Entity describe() {
		return DescribeUtils.describeStage("SetupLomNodeTask",
            Entity.CMS_SERVICE,
            "Identify assets which are recusively conflicting in fix node lom");
	}

	public boolean execute(JobContext ctx) throws Exception{

		RollingTimer rt = Task.copy();
		final JobStateData jobStateData = ctx.getJobStateData();
		final JSONObject jsonResult = ctx.getJsonResult();
		final JSONObject jsonInput = ctx.getJsonInput();
		try {
			Stack<String> faultyAssets = new Stack<String>();
			rt.start();
			final String rack = jsonInput.containsKey(JobConstants.PARENT) ?
					jsonInput.getString(JobConstants.PARENT) : null;
					final String user = jsonInput.containsKey(JobConstants.SECURITY_USER_ID) ? 
							jsonInput.getString(JobConstants.SECURITY_USER_ID):null;
			//single asset expected
			TaskStatusData[] tasks = jobStateData.getAllTaskStatuses();
            if (tasks == null || tasks.length == 0) {
                jsonResult.put(JobConstants.REASON, 
                    FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR, "No assets for creating node lom's");
                return false;
            } 
       
			boolean success = true;		
            for (TaskStatusData task : tasks) {
                if (task.getExecutionStatus() == JobStatusEnum.SUBMITTED ||
                    task.getExecutionStatus() ==  JobStatusEnum.EXECUTING) {
                	JSONObject result = (JSONObject) task.getResult();
                    try {
							final String dhcpLomIp = getAttribute(JobConstants.DHCP_LOM_IP, 
									jsonInput, result);
							final String mac = getAttribute(JobConstants.MAC, 
									jsonInput, result);
							final String ethMac = getAttribute(JobConstants.ETHMAC, 
									jsonInput, result);
							final String mfg = getAttribute(JobConstants.MANUFACTURER, 
									jsonInput, result);
							if (StringUtils.isBlank(ethMac) || 
									StringUtils.isBlank(rack) || 
									StringUtils.isBlank(dhcpLomIp) ||
									StringUtils.isBlank(mac)){
								jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSMODEL.toString());
								String errorMsg = "Fix Node Lom:Create node lom Stage, DHCP Lom IP, mfg, ethmac or rack not available";
								LOG.ERROR(null, errorMsg);
								task.setEndTime(new Date());
								task.setAction(FaultReport.FAULT.STRATUSMODEL.toString());
								task.setResult(jsonResult);
								//faultMsg = errorMsg;
								task.updateStatus(JobStatusEnum.ERROR, errorMsg);
								//faultyAssets.add(assetid);
								//faults.add(FaultReport.FAULT.STRATUSMODEL.toString());
								continue;
							}
							
							
							
							
							boolean step = true;
							String currAsset = task.getId();
							String currIp = dhcpLomIp;
							String nextAsset = null;
						
							boolean testing = true;
							while (step) {
								
								EntityResult entResult = StateServer.getInstance().asset(StateServer.getInstance().rackOnAsset(currAsset), currAsset, SOURCE.DEFAULT);
								 Entity dupAsset = null;
									if (entResult != null && entResult.getTotalNum() == 1) {
										dupAsset = entResult.getSingle();
									}
								
								//Fetch its dhcp ip
								 BMC dupBMC = new BMC(StateServer.getInstance().rackOnAsset(currAsset), currAsset,
			                                dupAsset.get(StateConstants.MANUFACTURER),
			                                dupAsset.get(StateConstants.MAC),
			                                dupAsset.get(StateConstants.ETHMAC),
			                                null, null, null);
								 currIp = dupBMC.ospLookupIP(dupAsset.get(StateConstants.MAC));
								 
								EntityResult asset = StateServer.getInstance().assetOnLom(currIp, StateServer.SOURCE.DEFAULT);
								 nextAsset = (asset == null || asset.getTotalNum() == 0) ? null : asset.getSingle().getName();
								 
								 if (nextAsset == null || nextAsset.equalsIgnoreCase(currAsset)) {
									 step = false;
								 }
								//Check if curr asset has a payload
								 String payload = null;
			                    SKUReport report = new SKUReport(StateServer.getInstance().rackOnAsset(currAsset), dupAsset);
			                    payload = report.loadYamlPayload(report, ctx, null);
							                
							    if (StringUtils.isBlank(payload)) {
							    	ctx.changeJobData(JobStatusEnum.EXECUTING, currAsset + " does not have a payload to rebuild the model. This might break the chain and fail the job if model needs to be reconstructed.");
							    }
							    faultyAssets.push(currAsset);
						        currAsset = nextAsset;
							}
							if(!faultyAssets.isEmpty()){
								jsonResult.put("listOfAssets", faultyAssets);
								ctx.changeJobData(JobStatusEnum.EXECUTING, "Chain of assets found with node lom issue: " + faultyAssets.toString());
								ctx.setResult(jsonResult);
							} else {
								success = false;
								ctx.setResult(jsonResult);
							}	
            		} catch (Exception e) {
                        String errorMsg = "Exception occured while doing validation for jobs object";
                        LOG.ERROR(null, errorMsg);
                        jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                        task.setEndTime(new Date());
                        task.setAction(FaultReport.FAULT.STRATUSERROR.toString());
                        task.setResult(result);
                        task.updateStatus(JobStatusEnum.ERROR, 
                                errorMsg+e.getMessage());
                        success = false;
                        continue;
                    }
                }
            }
                
            
			if (!success) {
				//If we have not identified the problem already mark it as stratus error
				if (!jsonResult.containsKey(JobConstants.REASON)) {
					jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
					ctx.changeJobData(JobStatusEnum.ERROR, "Failed in building asset list for fixing lom.");
				}
			} else  {
				ctx.changeJobData(JobStatusEnum.EXECUTING, "SetupLomNodeTask succesfully completed");
			}
			ctx.setResult(jsonResult);
			return success;
		} catch (Exception e) {
			jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
			ctx.setResult(jsonResult);
			LOG.ERROR(this, e, "Downgrade node lom failure: " + ctx.getJobId().toString());
			ctx.changeJobData(JobStatusEnum.ERROR, e, "Downgrade node lom failure");
			return false;
		} finally {

			rt.stop();
		}

	}
	
	private String getAttribute(final String key, final JSONObject jsonInput, 
			final JSONObject taskResult) {
		if (jsonInput.containsKey(key)) {
			return jsonInput.getString(key);
		}
		if (taskResult.containsKey(key)) {
			return taskResult.getString(key);
		}
		return null;
	}
}
