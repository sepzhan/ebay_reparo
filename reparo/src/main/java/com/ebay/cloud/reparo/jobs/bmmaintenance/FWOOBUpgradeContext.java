package com.ebay.cloud.reparo.jobs.bmmaintenance;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.bm.management.PerformResponse;
import com.ebay.cloud.reparo.bm.management.tess.TessSetMaintenanceWindowRequest;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.ipmi.BMC;
import com.ebay.cloud.reparo.ipmi.BMCSPCIntegrationService;
import com.ebay.cloud.reparo.ipmi.BMCSPCIntegrationService.BMCOperation;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.JobUtil;
import com.ebay.cloud.reparo.jobs.tasks.CleanupTask;
import com.ebay.cloud.reparo.jobs.tasks.DoneTask;
import com.ebay.cloud.reparo.jobs.tasks.ErrorTask;
import com.ebay.cloud.reparo.jobs.tasks.InitialTask;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobException;
import com.ebay.cloud.reparo.scheduler.JobStage;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.scheduler.StatusUpdateData;
import com.ebay.cloud.reparo.snow.SnowClient;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.util.LOG;

import net.sf.json.JSONObject;

/**
 * OOB Firmware Upgrade Context and State Machine.
 */
public class FWOOBUpgradeContext extends JobContext {

	private static final String FWUPGRADE_ASSET_INDEX = "FirmWare upgrade.asset.index";
	private static final String FWUPGRADE_ASSET_STATUS_START = "FirmWare upgrade.asset.status.start";
	private static final String FWUPGRADE_DONE_ASSETS = "FirmWare upgrade.done.assets";
	private static final String FWUPGRADE_FAILED_ASSETS = "FirmWare upgrade.failed.assets";
	private static final String FWUPGRADE_SUCCESS_COUNT = "FirmWare upgrade.success.count";
	private static final String FWUPGRADE_FAILURE_COUNT = "FirmWare upgrade.failure.count";
	private static final String FWUPGRADE_FAILURE_PREFIX = "FirmWare upgrade.failure.";
	private static final String FWUPGRADE_CR_TRANSACTION_PREFIX = "FirmWare upgrade.cr.transaction.";
	private static final String FWUPGRADE_CR_TICKET_PREFIX = "FirmWare upgrade.cr.ticket.";
	private static final String FWUPGRADE_CR_CATEGORY = "System Administration";
	private static final String FWUPGRADE_CR_TYPE = "Bios/FW Maintenance";
	private static final String FWUPGRADE_CR_SUBTYPE = "Update";
	private static final long FWUPGRADE_CR_DURATION = 4 * 3600;
	private static final String REDACTED_PASSWORD = "********";
	private static final String BMC_NOT_PINGABLE_MESSAGE = "BMC IP is NOT pingable";
	private static final String BMC_CREDENTIALS_NOT_CORRECT_MESSAGE = "BMC credentials not correct";
	private static final int BMC_VERSION_VERIFY_ATTEMPTS = PaasContext.getIntProperty(
			"fwoobupgrade.bmc.verify.attempts", 10);
	private static final long BMC_VERSION_VERIFY_INTERVAL_MILLIS = PaasContext.getIntProperty(
			"fwoobupgrade.bmc.verify.interval.seconds", 60) * 1000L;

	public FWOOBUpgradeContext(final ExecutionContext ctx, final SchedulerManager scheduler) throws Exception {
		super(ctx, scheduler, "FirmWare upgrade");
	}

	private static String shellQuote(final String value) {
		return "'" + value.replace("'", "'\"'\"'") + "'";
	}

	@Override
	public JSONObject getJsonInput() {
		JSONObject jsonInput = super.getJsonInput();
		String[] assetIds = getAssetIds(jsonInput);
		if (assetIds.length == 0) {
			return jsonInput;
		}

		String assetId = assetIds[getCurrentAssetIndex(assetIds)];
		jsonInput.put(JobConstants.TARGETS, assetId);
		jsonInput.put(JobConstants.ASSET, assetId);
		jsonInput.put(JobConstants.ID, assetId);
		jsonInput.put(JobConstants.NAME, assetId);
		if (!jsonInput.containsKey(JobConstants.COMMAND)) {
			jsonInput.put(JobConstants.COMMAND, "BMC");
		}
		
		try {
			String rackid = StateServer.getInstance().getRack(assetId, StateServer.SOURCE.DEFAULT);
			if (StringUtils.isNotBlank(rackid)) {
				jsonInput.put(JobConstants.RACKID, rackid);
				jsonInput.put(JobConstants.PARENT, rackid);
				EntityResult result = StateServer.getInstance().asset(rackid, assetId, StateServer.SOURCE.DEFAULT);
				if (result != null && result.getTotalNum() == 1) {
					Entity asset = result.getSingle();
					if (!jsonInput.containsKey(JobConstants.TYPE) || StringUtils.isBlank(jsonInput.getString(JobConstants.TYPE))) {
						jsonInput.put(JobConstants.TYPE, StringUtils.defaultIfBlank(asset.get(StateConstants.COMPUTETYPE), "Baremetal"));
					}
					if (!jsonInput.containsKey(JobConstants.RESERVED_RESOURCE) || StringUtils.isBlank(jsonInput.getString(JobConstants.RESERVED_RESOURCE))) {
						jsonInput.put(JobConstants.RESERVED_RESOURCE, asset.get(StateConstants.RESERVED_RESOURCE));
					}
					if (!jsonInput.containsKey(JobConstants.CLASS_OF_SERVICE) || StringUtils.isBlank(jsonInput.getString(JobConstants.CLASS_OF_SERVICE))) {
						jsonInput.put(JobConstants.CLASS_OF_SERVICE, asset.get(StateConstants.CLASS_OF_SERVICE));
					}
				}
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "Failed to initialize FWUpgrade asset input for " + assetId);
		}
		return jsonInput;
	}

	public boolean isMultiAssetJob() {
		return getAssetIds(super.getJsonInput()).length > 1;
	}

	@Override
	public boolean isLongRunningPaf() {
		StatusUpdateData[] status = m_context.getJobStateData().getStatusUpdates();
		if (status == null) {
			return false;
		}
		int statusStart = 0;
		if (isMultiAssetJob()) {
			try {
				JSONObject jsonResult = super.getJsonResult();
				if (jsonResult != null && jsonResult.containsKey(FWUPGRADE_ASSET_STATUS_START)) {
					statusStart = jsonResult.getInt(FWUPGRADE_ASSET_STATUS_START);
				}
			} catch (Exception ignore) {
			}
		}
		return status.length - statusStart >= PaasContext.getIntProperty("paf.job.maxStages", 75);
	}

	public void setCurrentStage(Stage fwUpgradeStage) {
		if (fwUpgradeStage == Stage.ERROR && isMultiAssetJob()) {
			pauseCurrentAssetAndMoveNext();
			return;
		}
		if (fwUpgradeStage == Stage.DONE && isMultiAssetJob()) {
			completeCurrentAssetAndMoveNext();
			return;
		}
		setCurrentStageDirectly(fwUpgradeStage);
	}

	private void setCurrentStageDirectly(Stage fwUpgradeStage) {
		LOG.DEBUG(this, String.format("Job {%s} status is: {%s} nextStage is {%s}", getJobId(), getJobStatus(), fwUpgradeStage));
		m_context.getJobStateData().setJobStage(fwUpgradeStage.code());
	}

	private String[] getAssetIds(JSONObject jsonInput) {
		if (jsonInput == null || !jsonInput.containsKey(JobConstants.TARGETS)) {
			return new String[] {};
		}
		String targets = jsonInput.getString(JobConstants.TARGETS);
		if (StringUtils.isBlank(targets)) {
			return new String[] {};
		}
		return StringUtils.split(targets, " ,\r\n\t");
	}

	private int getCurrentAssetIndex(String[] assetIds) {
		int index = 0;
		try {
			JSONObject jsonResult = super.getJsonResult();
			if (jsonResult != null && jsonResult.containsKey(FWUPGRADE_ASSET_INDEX)) {
				index = jsonResult.getInt(FWUPGRADE_ASSET_INDEX);
			}
		} catch (Exception ignore) {
		}
		if (index < 0) {
			return 0;
		}
		if (index >= assetIds.length) {
			return assetIds.length - 1;
		}
		return index;
	}

	private void completeCurrentAssetAndMoveNext() {
		String[] assetIds = getAssetIds(super.getJsonInput());
		int index = getCurrentAssetIndex(assetIds);
		String currentAsset = assetIds[index];
		try {
			JSONObject jsonResult = getJsonResult();
			appendCsv(jsonResult, FWUPGRADE_DONE_ASSETS, currentAsset);
			updateAssetCounts(jsonResult);
			changeJobData(JobStatusEnum.EXECUTING, "FirmWare upgrade progress after asset " + currentAsset + ": " + getAssetSummary(jsonResult, assetIds.length));
			clearCurrentAssetResult(jsonResult);
			if (index + 1 < assetIds.length) {
				jsonResult.put(FWUPGRADE_ASSET_INDEX, index + 1);
				setResult(jsonResult);
				setCurrentStageDirectly(Stage.INITIAL);
				changeJobData(JobStatusEnum.EXECUTING, "FirmWare upgrade completed for asset " + currentAsset + ". " + getAssetSummary(jsonResult, assetIds.length) + ". Continue with next asset " + assetIds[index + 1]);
				markAssetStatusStart(jsonResult);
			} else {
				jsonResult.put(FWUPGRADE_ASSET_INDEX, index);
				if (hasFailedAssets(jsonResult)) {
					jsonResult.put(JobConstants.REASON, "FirmWare upgrade finished with failed assets. " + getAssetSummary(jsonResult, assetIds.length));
					setResult(jsonResult);
					setCurrentStageDirectly(Stage.ERROR);
					changeJobData(JobStatusEnum.EXECUTING, "FirmWare upgrade finished with failed assets. " + getAssetSummary(jsonResult, assetIds.length));
				} else {
					setResult(jsonResult);
					setCurrentStageDirectly(Stage.DONE);
					changeJobData(JobStatusEnum.EXECUTING, "FirmWare upgrade completed for all assets. " + getAssetSummary(jsonResult, assetIds.length));
				}
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "Failed to move FWUpgrade job to the next asset");
			setCurrentStageDirectly(Stage.ERROR);
		}
	}

	private void pauseCurrentAssetAndMoveNext() {
		String[] assetIds = getAssetIds(super.getJsonInput());
		int index = getCurrentAssetIndex(assetIds);
		String currentAsset = assetIds[index];
		try {
			JSONObject jsonResult = getJsonResult();
			appendCsv(jsonResult, FWUPGRADE_FAILED_ASSETS, currentAsset);
			updateAssetCounts(jsonResult);
			changeJobData(JobStatusEnum.EXECUTING, "FirmWare upgrade progress after asset " + currentAsset + ": " + getAssetSummary(jsonResult, assetIds.length));
			String reason = jsonResult.containsKey(JobConstants.REASON) ? jsonResult.getString(JobConstants.REASON) : "FirmWare upgrade failed";
			jsonResult.put(FWUPGRADE_FAILURE_PREFIX + currentAsset, reason);
			clearCurrentAssetResult(jsonResult);
			if (index + 1 < assetIds.length) {
				jsonResult.put(FWUPGRADE_ASSET_INDEX, index + 1);
				setResult(jsonResult);
				setCurrentStageDirectly(Stage.INITIAL);
				pauseJob("FirmWare upgrade failed for asset " + currentAsset + ". " + getAssetSummary(jsonResult, assetIds.length) + ". Job paused. Resume to continue with next asset " + assetIds[index + 1]);
				markAssetStatusStart(jsonResult);
			} else {
				jsonResult.put(FWUPGRADE_ASSET_INDEX, index);
				jsonResult.put(JobConstants.REASON, "FirmWare upgrade finished with failed assets. " + getAssetSummary(jsonResult, assetIds.length));
				setResult(jsonResult);
				setCurrentStageDirectly(Stage.ERROR);
				changeJobData(JobStatusEnum.EXECUTING, "FirmWare upgrade failed for final asset " + currentAsset + ". " + getAssetSummary(jsonResult, assetIds.length) + ". Fail the multi-asset job.");
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "Failed to pause FWUpgrade multi-asset job");
			setCurrentStageDirectly(Stage.ERROR);
		}
	}

	private void pauseJob(String message) throws Exception {
		JobUtil.pauseJob(this, message);
	}

	private void appendCsv(JSONObject json, String key, String value) {
		String existing = json.containsKey(key) ? json.getString(key) : "";
		if (StringUtils.isBlank(existing)) {
			json.put(key, value);
		} else if (!StringUtils.contains(existing, value)) {
			json.put(key, existing + "," + value);
		}
	}

	private void updateAssetCounts(JSONObject jsonResult) {
		jsonResult.put(FWUPGRADE_SUCCESS_COUNT, countCsv(jsonResult, FWUPGRADE_DONE_ASSETS));
		jsonResult.put(FWUPGRADE_FAILURE_COUNT, countCsv(jsonResult, FWUPGRADE_FAILED_ASSETS));
	}

	private void markAssetStatusStart(JSONObject jsonResult) throws JobException {
		StatusUpdateData[] status = m_context.getJobStateData().getStatusUpdates();
		jsonResult.put(FWUPGRADE_ASSET_STATUS_START, status == null ? 0 : status.length);
		setResult(jsonResult);
	}

	private boolean hasFailedAssets(JSONObject jsonResult) {
		return countCsv(jsonResult, FWUPGRADE_FAILED_ASSETS) > 0;
	}

	private int countCsv(JSONObject jsonResult, String key) {
		if (jsonResult == null || !jsonResult.containsKey(key)) {
			return 0;
		}
		String value = jsonResult.getString(key);
		String[] values = StringUtils.split(value, " ,\r\n\t");
		return values == null ? 0 : values.length;
	}

	private String getAssetSummary(JSONObject jsonResult, int total) {
		return "success=" + countCsv(jsonResult, FWUPGRADE_DONE_ASSETS)
				+ ", failure=" + countCsv(jsonResult, FWUPGRADE_FAILED_ASSETS)
				+ ", total=" + total;
	}

	private static String normalizeFirmwareVersion(String version) {
		return StringUtils.trimToEmpty(version);
	}

	private boolean createFirmwareUpgradeCR(String asset) throws Exception {
		JSONObject jsonResult = getJsonResult();
		String transactionKey = FWUPGRADE_CR_TRANSACTION_PREFIX + asset;
		if (jsonResult.containsKey(transactionKey) && StringUtils.isNotBlank(jsonResult.getString(transactionKey))) {
			changeJobData(JobStatusEnum.EXECUTING, "CR ticket already created for FW OOB upgrade on " + asset + ": " + jsonResult.getString(transactionKey));
			return true;
		}

		List<String> cis = new ArrayList<String>();
		String fqdn = null;
		try {
			EntityResult nodeResult = StateServer.getInstance().nodeServerLogicalOnAsset(asset, StateServer.SOURCE.DEFAULT);
			if (nodeResult != null && nodeResult.getTotalNum() > 0) {
				Entity node = nodeResult.getFirst();
				fqdn = node == null ? null : node.get(StateConstants.FQDN);
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "Failed to get node server for CR CI list on " + asset);
		}
		cis.add(StringUtils.isNotBlank(fqdn) ? fqdn : asset);

		String requester = null;
		try {
			requester = getJobStateData().getOwner();
		} catch (Exception ignore) {
		}
		JSONObject jsonInput = getJsonInput();
		if (StringUtils.isBlank(requester) && jsonInput.containsKey(JobConstants.SECURITY_USER_ID)) {
			requester = jsonInput.getString(JobConstants.SECURITY_USER_ID);
		}

		String actionPlan = "Each server from the list in CIs will go through the Reparo OOB Firmware Upgrade Workflow which will: " +
				"\n1.Verify current BMC firmware version" +
				"\n2.Create CR ticket" +
				"\n3.Set Tess proactive maintenance annotation if required" +
				"\n4.Execute the OOB BMC firmware upgrade script" +
				"\n5.Verify BMC firmware version after upgrade" +
				"\n6.Update CMS firmware data";
		String verificationPlan = "Verification is included in the Firmware Upgrade Workflow. Additionally, the operators will monitor the workflow and correct any issues.";
		String rollbackPlan = "In case of issues, the Firmware Upgrade Workflow will be paused/cancelled. The server will be fixed manually by DCTS team.";
		String businessJustification = "Security updates/proactive maintenance";
		String title = "FWOOBUpgrade job " + getJobId().toString() + " - Firmware Maintenance for " + asset + ". Job owner: " + requester;

		String transid = null;
		String ticketid = null;
		try {
			SnowClient sClient = SnowClient.getService();
			transid = sClient.createCRTicket(title, FWUPGRADE_CR_CATEGORY, FWUPGRADE_CR_TYPE, FWUPGRADE_CR_SUBTYPE,
					FWUPGRADE_CR_DURATION, cis.toArray(new String[cis.size()]), actionPlan, verificationPlan, rollbackPlan,
					businessJustification, SnowClient.Environment.Production, "Reparo", null, requester, false, null);
			if (StringUtils.isBlank(transid)) {
				changeJobData(JobStatusEnum.EXECUTING, "Failed to create CR ticket for FW OOB upgrade on " + asset);
				return false;
			}
			sClient.updateCRStatus(transid, SnowClient.Status.Implement.name, null);
			Thread.sleep(20000);
			org.codehaus.jettison.json.JSONObject status = sClient.checkCRTicketStatus(transid);
			if (status != null) {
				ticketid = status.getString("number");
			}
			jsonResult.put(transactionKey, transid);
			if (StringUtils.isNotBlank(ticketid)) {
				jsonResult.put(FWUPGRADE_CR_TICKET_PREFIX + asset, ticketid);
			}
			setResult(jsonResult);
			changeJobData(JobStatusEnum.EXECUTING, "Created CR ticket for FW OOB upgrade on " + asset + ": " + (StringUtils.isNotBlank(ticketid) ? ticketid : transid));
			return true;
		} catch (Exception e) {
			LOG.ERROR(this, e, "Exception creating CR ticket for FW OOB upgrade on " + asset);
			changeJobData(JobStatusEnum.EXECUTING, e, "Exception creating CR ticket for FW OOB upgrade on " + asset);
			return false;
		}
	}

	private void clearCurrentAssetResult(JSONObject jsonResult) {
		jsonResult.remove(JobConstants.BMC_VERSION);
		jsonResult.remove(JobConstants.BMC_VERSION_WISB);
		jsonResult.remove(JobConstants.JOB_FAILURE);
		jsonResult.remove(JobConstants.JOB_COMPLETE);
		jsonResult.remove(JobConstants.REASON);
	}

	public Stage getCurrentStage() {
		Stage fwUpgradeStage = Stage.lookup(m_context.getJobStateData().getJobStage());
		if (fwUpgradeStage == null)
			fwUpgradeStage = Stage.INITIAL;
		LOG.DEBUG(this, String.format("Job {%s} execution status {%s} stage {%s}", getJobId(), getJobStatus(), fwUpgradeStage));
		return fwUpgradeStage;
	}

	public boolean isDone() {
		if (JobStatusEnum.CANCEL_IN_PROGRESS.equals(getJobStatus())
				|| JobStatusEnum.ERROR.equals(getJobStatus())
				|| JobStatusEnum.CANCELLED.equals(getJobStatus())) {
			setCurrentStage(Stage.ERROR);
			return true;
		} else if (JobStatusEnum.COMPLETED.equals(getJobStatus())) {
			setCurrentStage(Stage.DONE);
			return true;
		}
		return false;
	}

	/*
	 ** FWOOBUpgrade State Machine
	 */
	public interface FWOOBUpgradeAPI extends JobStage {
		void process(FWOOBUpgradeContext pctx) throws Exception;
	}

	public enum Stage implements FWOOBUpgradeAPI {
		INITIAL(10) {
			public void process(FWOOBUpgradeContext pctx) throws Exception {
                InitialTask task = new InitialTask();
                if (task.execute(pctx)) {
                    if (!pctx.isDone()) {
                    	pctx.setCurrentStage(Stage.CHECK_LOM_HEALTH);
                    }
                } else {
                	pctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                return InitialTask.describe();
            }
		},
		CHECK_LOM_HEALTH(20) {
			public void process(FWOOBUpgradeContext pctx) throws Exception {
            	final JSONObject jsonInput = pctx.getJsonInput();
            	final String assetid = jsonInput.getString(JobConstants.TARGETS);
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
    				pctx.changeJobData(JobStatusEnum.EXECUTING, "Lom not working or fru #serial mismatch detected. ipmi: "+ serial+", cms: "+serial_num+". Please run fixlom first. Fail the job.");
    				pctx.setCurrentStage(Stage.ERROR);
					return;
    			}else{
    				pctx.changeJobData(JobStatusEnum.EXECUTING, "fru serial# check passed. "+serial);
    				String bmcWiri = bmc.exeCommonIPMICommand("bmc info | grep 'Firmware Revision' | awk -F':' '{print $2}'", 15, 2);
					bmcWiri = normalizeFirmwareVersion(bmcWiri);
    				if(StringUtils.isBlank(bmcWiri) || StringUtils.containsIgnoreCase(bmcWiri, "Error")){
    					pctx.changeJobData(JobStatusEnum.EXECUTING, "bmc version check failed by ipmi command 'bmc info': " + bmcWiri);
        				pctx.setCurrentStage(Stage.ERROR);
    					return;    					
        			}else {
        				pctx.changeJobData(JobStatusEnum.EXECUTING, "current bmc version is "+bmcWiri);
        				JSONObject jsonResult = pctx.getJsonResult();
        				jsonResult.put(JobConstants.BMC_VERSION, bmcWiri);						
						pctx.setResult(jsonResult);        				
        			}
    			}
    			
    			pctx.setCurrentStage(Stage.VERIFY_VERSIONS_PRE_UPGRADE);
			}

			public Entity describe() {
				return null;
			}
		},
		VERIFY_VERSIONS_PRE_UPGRADE(21) {
			public void process(FWOOBUpgradeContext pctx) throws Exception {
            	final JSONObject jsonInput = pctx.getJsonInput();
            	final String assetid = jsonInput.getString(JobConstants.TARGETS);
            	final String rackid = jsonInput.getString(JobConstants.PARENT);
				Entity firmwareWisb = StateServer.getInstance().getAssetFirmwareWisb(assetid);
				String bmc = firmwareWisb.get("bmcVersion");
				JSONObject bwisb = JSONObject.fromObject(bmc);
				String bmcWisb = normalizeFirmwareVersion(bwisb.getString("latestversion"));
				JSONObject jsonResult = pctx.getJsonResult();
				jsonResult.put(JobConstants.BMC_VERSION_WISB, bmcWisb);						
				pctx.setResult(jsonResult);        								
				String bmcWiri = normalizeFirmwareVersion(jsonResult.containsKey(JobConstants.BMC_VERSION)
						? jsonResult.getString(JobConstants.BMC_VERSION)
						: "");
				
				boolean bmcMismatch = false;
				if (!StringUtils.equals(bmcWiri, bmcWisb)) {
					pctx.changeJobData(JobStatusEnum.EXECUTING,
							"Bmc version mismatch, sku wisb: " + bmcWisb + ", asset wiri: " + bmcWiri);
					bmcMismatch = true;
				}
				if (bmcMismatch) {
					if (!pctx.isDone()) {
						pctx.changeJobData(JobStatusEnum.EXECUTING, "Start to upgrade mismatched versions.");
						pctx.setCurrentStage(Stage.OOBCOMMAND_EXEC_LOCAL);
					}
				} else {
					JSONObject res = pctx.getJsonResult();
					if (res.containsKey(JobConstants.JOB_FAILURE) && res.getBoolean(JobConstants.JOB_FAILURE)) {
						pctx.setCurrentStage(Stage.ERROR);
					} else {
						pctx.changeJobData(JobStatusEnum.EXECUTING, "No mismatched versions detected to upgrade.");
						pctx.setCurrentStage(Stage.DONE);
					}
				}
			}

			public Entity describe() {
				return null;
			}
		},
		OOBCOMMAND_EXEC_LOCAL(22) {
			public void process(FWOOBUpgradeContext pctx) throws Exception {
				String asset = pctx.getJsonInput().getString(JobConstants.TARGETS);
				String command = null;
				String redactedCommand = null;
				String bmcPassword = null;
				String configdetail = null;
				try{
        			Entity skuEntity = StateServer.getInstance().skuConfigDetailOnAsset(asset, "BMC");
                    if (skuEntity!=null){
        	    		configdetail = skuEntity.getAll().toString();
        	    		if (configdetail!=null){
        	    			JSONObject config = JSONObject.fromObject(skuEntity.get("configurationDetails").toString());        		    		
        		    		String upgradeUrl = config.getJSONObject("firmwareVersion").getString("oob_upgrade_script");
        		    		if(StringUtils.isNotBlank(upgradeUrl)){
				    			String upgradeFile = upgradeUrl;
        		    			if(upgradeUrl.lastIndexOf("/")>-1 && upgradeUrl.lastIndexOf("/")<(upgradeUrl.length()-1)){
        		    				upgradeFile = upgradeUrl.substring(upgradeUrl.lastIndexOf("/")+1); 
        		    			}
        		    			if(StringUtils.isNotBlank(upgradeFile)){
									String rackid = StateServer.getInstance().getRack(asset, StateServer.SOURCE.DEFAULT);
									EntityResult assetResult = StateServer.getInstance().asset(rackid, asset, StateServer.SOURCE.DEFAULT);
									Entity assetEntity = assetResult.getSingle();
									BMC bmc = new BMC(rackid, asset, assetEntity.get(StateConstants.MANUFACTURER),
											assetEntity.get(StateConstants.MAC), assetEntity.get(StateConstants.ETHMAC), null,
											assetEntity.get(StateConstants.BMC_IPADDRESS), null);
									String lomIp = bmc.getLOMIP();									
									bmcPassword = PaasContext.getIPMIPassword("cloudmgr", lomIp);
    	                        	pctx.changeJobData(JobStatusEnum.EXECUTING, "start to execute "+upgradeUrl);    	                        	
									String commandPrefix = "workDir=$(mktemp -d /tmp/reparo-fwoob-XXXXXX)"
											+ " && scriptPath=\"$workDir\"/" + shellQuote(upgradeFile)
											+ " && trap 'rm -rf -- \"$workDir\"' EXIT"
											+ " && cd /tmp && wget -O \"$scriptPath\" "
											+ shellQuote(upgradeUrl) + " && echo " + shellQuote("OOB_UPGRADE_SCRIPT_BEGIN " + upgradeFile)
											+ " && cat \"$scriptPath\""
											+ " && printf '\n%s\n' " + shellQuote("OOB_UPGRADE_SCRIPT_END " + upgradeFile)
											+ " && chmod +x \"$scriptPath\""
											+ " && \"$scriptPath\" " + shellQuote("cloudmgr") + " ";
									command = commandPrefix + shellQuote(bmcPassword) + " " + shellQuote(lomIp);
									redactedCommand = commandPrefix + shellQuote(REDACTED_PASSWORD) + " " + shellQuote(lomIp);
        		    			}
        		    		}
        	    		}
					} 
				}catch(Exception e){
					LOG.ERROR(this, "generate command failed>>>"+e.getMessage());
				}          		
        	
				if(StringUtils.isNotBlank(command)) {
					if (!pctx.createFirmwareUpgradeCR(asset)) {
						pctx.setCurrentStage(Stage.ERROR);
						return;
					}
					LocalCommandExecutionTask task = new LocalCommandExecutionTask(command, redactedCommand, bmcPassword);
					boolean tessManaged = false;
					try {
						String rack = StateServer.getInstance().getRack(asset, StateServer.SOURCE.DEFAULT);
						EntityResult result = StateServer.getInstance().asset(rack, asset, StateServer.SOURCE.DEFAULT);
						Entity assetEntity = result.getSingle();
						String owner = assetEntity.get(StateConstants.OWNER);
						EntityResult noderesult = StateServer.getInstance().nodeServerLogicalOnAsset(asset, StateServer.SOURCE.DEFAULT);
						Entity nodeServer = noderesult.getFirst();
						if (nodeServer != null && StringUtils.equalsIgnoreCase(owner, StateConstants.MANAGEDBY_Tess)) {
							tessManaged = true;
						}
					} catch(Exception ignore) {}
					if (tessManaged) {
						TessSetMaintenanceWindowRequest setMWRequest = new TessSetMaintenanceWindowRequest(asset, 600);
						PerformResponse resp = setMWRequest.perform(3, 10);
						if (resp.getStatus()) {
							pctx.changeJobData(JobStatusEnum.EXECUTING, "Set tess-proactive-maintenance annotation successfully");
						} else {
							String failureMessage = "Failed to set tess-proactive-maintenance annotation: " + resp.getResult();
							LOG.ERROR(this, "Set maintenance annotation failed for " + asset + ", response: " + resp.getResult());
							pctx.setInResult(JobConstants.REASON, failureMessage);
							pctx.changeJobData(JobStatusEnum.EXECUTING, failureMessage);
							pctx.setCurrentStage(Stage.ERROR);
							return;
						}
					}
					try {
						if (task.execute(pctx)) {
							if (!pctx.isDone()) {
								pctx.setCurrentStage(Stage.VERIFY_VERSIONS_POST_UPGRADE);
							}
						} else if (task.responseContains(BMC_NOT_PINGABLE_MESSAGE)
								|| task.responseContains(BMC_CREDENTIALS_NOT_CORRECT_MESSAGE)) {
							JSONObject jsonResult = pctx.getJsonResult();
							jsonResult.remove(JobConstants.REASON);
							pctx.setResult(jsonResult);
							pctx.changeJobData(JobStatusEnum.EXECUTING,
									"BMC became temporarily unavailable or rejected credentials after the firmware command; waiting for it to recover before verifying the version");
							pctx.setCurrentStage(Stage.VERIFY_VERSIONS_POST_UPGRADE);
						} else {
							pctx.setCurrentStage(Stage.ERROR);
						}
					} finally {
						if (tessManaged) {
							TessSetMaintenanceWindowRequest removeMWRequest = new TessSetMaintenanceWindowRequest(asset, 0);
							PerformResponse removeResp = removeMWRequest.perform(3, 10);
							if (removeResp.getStatus()) {
								pctx.changeJobData(JobStatusEnum.EXECUTING, "Removed tess-proactive-maintenance annotation");
							} else {
								LOG.ERROR(this, "Remove maintenance annotation failed for " + asset + ", response: " + removeResp.getResult());
								pctx.changeJobData(JobStatusEnum.EXECUTING, "Failed to remove tess-proactive-maintenance annotation");
							}
						}
					}
				}else {
					pctx.changeJobData(JobStatusEnum.EXECUTING, "failed to get the oob_upgrade_script script from sku definition: "+configdetail);
					pctx.setCurrentStage(Stage.ERROR);
				}
			}

			public Entity describe() {
				return LocalCommandExecutionTask.describe();
			}
		},
		VERIFY_VERSIONS_POST_UPGRADE(23) {
			public void process(FWOOBUpgradeContext pctx) throws Exception {
				final JSONObject jsonInput = pctx.getJsonInput();
            	final String assetid = jsonInput.getString(JobConstants.TARGETS);
            	final String rackid = jsonInput.getString(JobConstants.PARENT);
            	EntityResult result = StateServer.getInstance().asset(rackid, assetid, StateServer.SOURCE.DEFAULT);
                Entity asset = result.getSingle();            
            	BMC bmc = new BMC(rackid, assetid, asset.get(StateConstants.MANUFACTURER),asset.get(StateConstants.MAC), 
						asset.get(StateConstants.ETHMAC), null, asset.get(StateConstants.BMC_IPADDRESS), null);
				JSONObject jsonResult = pctx.getJsonResult();
				String bmcWisb = normalizeFirmwareVersion(jsonResult.containsKey(JobConstants.BMC_VERSION_WISB)
						? jsonResult.getString(JobConstants.BMC_VERSION_WISB)
						: "");
				String bmcWiri = "";
				for (int attempt = 1; attempt <= BMC_VERSION_VERIFY_ATTEMPTS; attempt++) {
					pctx.changeJobData(JobStatusEnum.EXECUTING, "Waiting one minute before BMC version verification attempt "
							+ attempt + " of " + BMC_VERSION_VERIFY_ATTEMPTS);
					Thread.sleep(BMC_VERSION_VERIFY_INTERVAL_MILLIS);
					bmcWiri = normalizeFirmwareVersion(bmc.exeCommonIPMICommand(
							"bmc info | grep 'Firmware Revision' | awk -F':' '{print $2}'", 15, 2));
					if (StringUtils.isNotBlank(bmcWiri) && !StringUtils.containsIgnoreCase(bmcWiri, "Error")
							&& StringUtils.equals(bmcWiri, bmcWisb)) {
						jsonResult.put(JobConstants.BMC_VERSION, bmcWiri);
						pctx.setResult(jsonResult);
						pctx.changeJobData(JobStatusEnum.EXECUTING,
								"Bmc version matched after upgrade on attempt " + attempt + " of "
										+ BMC_VERSION_VERIFY_ATTEMPTS + ", sku wisb: " + bmcWisb
										+ ", asset wiri: " + bmcWiri);
						pctx.setCurrentStage(Stage.CMS_UPDATE_LIVE);
						return;
					}
					pctx.changeJobData(JobStatusEnum.EXECUTING,
							"Bmc version verification attempt " + attempt + " of " + BMC_VERSION_VERIFY_ATTEMPTS
									+ " did not match, sku wisb: " + bmcWisb + ", asset wiri: " + bmcWiri);
				}
				pctx.changeJobData(JobStatusEnum.EXECUTING,
						"Bmc version still mismatch after upgrade after " + BMC_VERSION_VERIFY_ATTEMPTS
								+ " attempts, sku wisb: " + bmcWisb + ", asset wiri: " + bmcWiri);
				pctx.setCurrentStage(Stage.ERROR);
			}

			public Entity describe() {
				return null;
			}
		},
		CMS_UPDATE_LIVE(25) {
			public void process(FWOOBUpgradeContext pctx) throws Exception {
				CmsUpdateLiveTask task = new CmsUpdateLiveTask();
				if (task.execute(pctx)) {
					if (!pctx.isDone()) {
						pctx.setCurrentStage(Stage.DONE);
					}
				} else {
					pctx.setCurrentStage(Stage.ERROR);
				}
			}

			public Entity describe() {
				return CmsUpdateLiveTask.describe();
			}
		},
		DONE(130) {
			public void process(FWOOBUpgradeContext pctx) throws Exception {
				DoneTask task = new DoneTask();
				task.execute(pctx);
				CleanupTask cleanuptask = new CleanupTask();
				cleanuptask.execute(pctx);				
			}

			public Entity describe() {
				return DoneTask.describe();
			}
		},
		ERROR(140) {
			public void process(FWOOBUpgradeContext pctx) throws Exception {
				ErrorTask task = new ErrorTask();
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
