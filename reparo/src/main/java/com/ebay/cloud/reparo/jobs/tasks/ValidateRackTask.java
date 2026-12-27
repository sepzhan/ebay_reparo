package com.ebay.cloud.reparo.jobs.tasks;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.sf.json.JSONArray;
import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;
import org.apache.commons.lang.Validate;

import com.ebay.cloud.reparo.api.Assets;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.diagnostics.RackReport;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStateData;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.TaskStatusData;
import com.ebay.cloud.reparo.snow.service.TraceAndSnowService;
import com.ebay.cloud.reparo.snow.validation.ErrorAssetList;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;
public class ValidateRackTask {

	public static final int TIMEOUT = PaasContext.getIntProperty("iaas.unregisterAsset.timeout", 30) * 60;
	//TODO: Check what is this RollingTimer and parameters
	private static final RollingTimer Task = RollingTimer.getTimer(
			"JobsManager.ValidateRack", "VALIDATE RACK");

	public static Entity describe() {
		return DescribeUtils.describeStage("ValidateRackTask",
				Entity.ONBOARDING_SERVICE,
		"Validating rack for fault report prior to bootstrapping");
	}

	public boolean execute(JobContext ctx) throws Exception {
		RollingTimer rt = Task.copy();
		try {
			rt.start();
			final JobStateData jobStateData = ctx.getJobStateData();
			final JSONObject jsonResult = ctx.getJsonResult();
			final JSONObject jsonInput = ctx.getJsonInput();
			jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_VALIDATE_RACK);
			jsonResult.put(JobConstants.ACTIVATE_TIME, (new Date()).getTime() / 1000);
			jsonResult.put(JobConstants.JOB_TYPE, "ValidateRack");

			
			final String target = jsonInput.getString(JobConstants.PARENT);
			if (StringUtils.isBlank(target)) {
				jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString()+". Rack not found.");
				ctx.setResult(jsonResult);
				ctx.changeJobData(JobStatusEnum.ERROR, "Rack not found");
				return false;
			}


			if (!jsonInput.containsKey(JobConstants.PARENT) && !jsonInput.containsKey(JobConstants.TASK_ID)) {
				jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString()+". No Rack Id/Task Id found");
				ctx.setResult(jsonResult);
				ctx.changeJobData(JobStatusEnum.ERROR, "No Rack Id/Task Id found");
				return false;
			}

			final String rackId = jsonInput.getString(JobConstants.PARENT);

			try {
				EntityResult result = StateServer.getInstance().rack(rackId.trim(), true,
						StateServer.SOURCE.DEFAULT);
				Validate.isTrue((result.getTotalNum() == 1),
						String.format("Rack '%s' doesn't exist", rackId));
				Entity rack = result.getSingle();
				
				String rackProfile = jsonInput.containsKey(StateConstants.RACKPROFILE) ? jsonInput.getString(StateConstants.RACKPROFILE):null;
				if (StringUtils.isNotBlank(rackProfile)) {
					rack.set(StateConstants.RACKPROFILE, rackProfile);
				}
				
				EntityResult assets = StateServer.getInstance().assets(rackId.trim(), 
						true, StateServer.SOURCE.DEFAULT);
				Assets.assetExtensions(IndexManager.getInstance().getMaster(), assets);
				boolean ignoreNetworkValidation = jsonInput.containsKey(StateConstants.IGNORE_NETWORK_VALIDATION) ? jsonInput.getBoolean(StateConstants.IGNORE_NETWORK_VALIDATION):false;
				RackReport report = new RackReport(rack, assets.getResult(), 
                    false, ctx.getJobStateData().getOwner(), ignoreNetworkValidation);
				report.run();
				
				TaskStatusData[] tasks = jobStateData.getAllTaskStatuses();
				if (tasks == null || tasks.length == 0) {
					jsonResult.put(JobConstants.REASON, 
							FaultReport.FAULT.STRATUSERROR.toString()+". No assets for checking Flask and sku validation");
					ctx.setResult(jsonResult);
					ctx.changeJobData(JobStatusEnum.ERROR, "No assets for checking Flask and sku validation");
					return false;
				}
				
				Map<String,String> assetStatus = new HashMap<String, String>();
				int numFaultyAssets=0;
				boolean emulateFailure = jsonInput.containsKey(StateConstants.EMULATE_FAILURE) ? jsonInput.getBoolean(StateConstants.EMULATE_FAILURE):false;
				for (Entity asset: assets.getResult()) {
					String fault = asset.get(StateConstants.HW_FAULT_DETAIL);
					if (!StringUtils.isBlank(fault)&&!"None".equalsIgnoreCase(fault)) {
						String faultCode = asset.get(StateConstants.HW_FAULT);
						LOG.DEBUG(this, asset.getName()+ " HW Fault Code:"+faultCode);
						assetStatus.put(asset.getName(), faultCode+":"+fault);
						numFaultyAssets++;
					} else {
						if(emulateFailure){
							assetStatus.put(asset.getName(), "emulatedFault:emulatedFault");
							numFaultyAssets++;
						}else{
							assetStatus.put(asset.getName(), "OK");
						}
					}

                    if (asset.contains("monitored_interfaces")) {
						assetStatus.put(asset.getName() + "-monitored_interfaces", 
                            asset.get("monitored_interfaces"));
                    }
				}
				String reason = "\"assetfailures\":[";
				for (TaskStatusData task : tasks) {
					String assetId = task.getId();
					String monitored_interfaces = assetStatus.get(assetId + "-monitored_interfaces");
                    if (!StringUtils.isBlank(monitored_interfaces)) {
                        JSONObject taskResult = (JSONObject) task.getResult();
                        taskResult.put("monitored-interfaces", monitored_interfaces);
                        task.setResult(taskResult);
                    }
					String faultCode = assetStatus.get(assetId);
					if ("OK".equalsIgnoreCase(faultCode))
						continue;
					task.updateStatus(JobStatusEnum.ERROR, faultCode);
					
					reason += "{\"assetId\":\""+assetId+"\",\"errorMessage\":\""+faultCode+"\"},";
					
				}
				if(reason.endsWith(",")){
					reason=reason.substring(0, reason.length()-1);
					reason+="]";
				}else{
					reason+="]";
				}
				jsonResult.put(JobConstants.REASON, reason);
				ctx.setResult(jsonResult);
				
				
				List<Entity> switches = rack.getChildren("switches");
				JSONArray allSwitches = new JSONArray();
				JSONArray faultySwitches = new JSONArray();
				if (switches != null && switches.size() > 0) {
					for (Entity switchEntity: switches) {
	                    JSONObject s = new JSONObject();
	                    addAttribute(s, switchEntity, "asset");
	                    addAttribute(s, switchEntity, "ip");
	                    addAttribute(s, switchEntity, "name");
	                    addAttribute(s, switchEntity, "bubble");
	                    addAttribute(s, switchEntity, "bridgegroup");
	                    addAttribute(s, switchEntity, "vlan");
	                    addAttribute(s, switchEntity, "subnet");
	                    addAttribute(s, switchEntity, "dhcpscope");
	                    addAttribute(s, switchEntity, "reversezone");
	                    addAttribute(s, switchEntity, "validationMessage");
	                    addAttribute(s, switchEntity, StateConstants.FAULTCODE);
	                    addAttribute(s, switchEntity, StateConstants.FAULT);
	                    addAttribute(s, switchEntity, "ipswithnoreverseentry");
	                    allSwitches.add(s);
						String faultCode = switchEntity.get(StateConstants.FAULTCODE);
						if (!StringUtils.isBlank(faultCode)) {
							String fault = switchEntity.get(StateConstants.FAULT);
							LOG.DEBUG(this, switchEntity.getName()+ " Fault Code: "+faultCode+" Fault: "+fault);
							if(StringUtils.isBlank(fault) || StringUtils.isBlank(faultCode)){
								continue;
							}
							JSONObject obj = new JSONObject();
							obj.put("name", switchEntity.getName());
							obj.put("faultCode", faultCode);
							obj.put("fault", fault==null?"N/A":fault);
							faultySwitches.add(obj);
						}
					}
				}
				
				
				jsonResult.put("switches", allSwitches);
				jsonResult.put("switchValidation", faultySwitches);
				Entity rackDiagnostics = rack.getSingleChild("RackLevelDiagnostics");
				if (rackDiagnostics != null && 
                    rackDiagnostics.contains(FaultReport.FAULT.NETWORKCONFIG.name())) {
					JSONObject obj = new JSONObject();
					obj.put("name", rack.getName());
					obj.put("faultCode", FaultReport.FAULT.NETWORKCONFIG.name());
					obj.put("fault", rackDiagnostics.get(FaultReport.FAULT.NETWORKCONFIG.name())==null?"N/A":rackDiagnostics.get(FaultReport.FAULT.NETWORKCONFIG.name()));
					jsonResult.put("rackLevelDiagnostics", obj);
				}
				ctx.setResult(jsonResult);
				ctx.changeJobData(JobStatusEnum.EXECUTING, 
				    "Validated rack task done succefully; " + numFaultyAssets + " faulty assets");
				return true;
			} catch (Exception xe) {
				String message = "Failure in validating rack " + rackId;
				LOG.ERROR(this, xe, message);
				if(StringUtils.isBlank(jsonResult.getString(JobConstants.REASON))){
					jsonResult.put(JobConstants.REASON, xe.getMessage());
				}
				ctx.changeJobData(JobStatusEnum.ERROR, xe, message);
				return false;
			}

		} finally {
			rt.stop();
		}
	}

    private void addAttribute(final JSONObject obj, final Entity e, final String attr) {
        String val = e.get(attr);
        obj.put(attr, (StringUtils.isBlank(val) ? "" : val));
    }
}
