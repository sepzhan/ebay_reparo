package com.ebay.cloud.reparo.jobs.healthstatus;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Date;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.ebay.cloud.reparo.util.*;
import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;
import org.apache.commons.lang.exception.ExceptionUtils;
import org.apache.commons.net.util.SubnetUtils;
import org.jsoup.helper.Validate;

import com.ebay.cloud.cms.typsafe.entity.ICMSEntity;
import com.ebay.cloud.reparo.api.Assets;
import com.ebay.cloud.reparo.api.Chassis;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.cache.CacheManager;
import com.ebay.cloud.reparo.cms.CMSUpdate;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.DBAccess;
import com.ebay.cloud.reparo.db.mongo.data.AssetHWFaultsDAO;
import com.ebay.cloud.reparo.db.mongo.data.AssetHWFaultsDAO.FaultComponent;
import com.ebay.cloud.reparo.db.mongo.data.SelMetric;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.dns.DnsClient;
import com.ebay.cloud.reparo.domainconfig.DomainConfigConstants;
import com.ebay.cloud.reparo.domainconfig.DomainConfigManager;
import com.ebay.cloud.reparo.domainconfig.DomainConfigConstants.DOMAIN;
import com.ebay.cloud.reparo.heatmap.sel.SELCollector;
import com.ebay.cloud.reparo.heatmap.sensor.PSUBlackList;
import com.ebay.cloud.reparo.index.BuildTickets;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.ipmi.BMC;
import com.ebay.cloud.reparo.ipmi.BMCDHCPClient;
import com.ebay.cloud.reparo.ipmi.BMCSPCIntegrationService;
import com.ebay.cloud.reparo.ipmi.MiniOSIPMITool;
import com.ebay.cloud.reparo.ipmi.SPCCommonService;
import com.ebay.cloud.reparo.ipmi.BMCSPCIntegrationService.BMCOperation;
import com.ebay.cloud.reparo.ipmi.DHCPSPCIntegrationService;
import com.ebay.cloud.reparo.ipmi.LOMStatus;
import com.ebay.cloud.reparo.jira.JiraClient;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.JobUtil;
import com.ebay.cloud.reparo.jobs.hwvalidation.HWValidationCheckResponseTask;
import com.ebay.cloud.reparo.jobs.hwvalidation.HWValidationExecuteTestTask;
import com.ebay.cloud.reparo.jobs.tasks.CancelPendingTask;
import com.ebay.cloud.reparo.jobs.tasks.CancelTask;
import com.ebay.cloud.reparo.jobs.tasks.CassiniReimageTask;
import com.ebay.cloud.reparo.jobs.tasks.CleanupTask;
import com.ebay.cloud.reparo.jobs.tasks.CreateLomNodeTask;
import com.ebay.cloud.reparo.jobs.tasks.DiagnosticsTask;
import com.ebay.cloud.reparo.jobs.tasks.DoneTask;
import com.ebay.cloud.reparo.jobs.tasks.ErrorTask;
import com.ebay.cloud.reparo.jobs.tasks.FixNodeLomTask;
import com.ebay.cloud.reparo.jobs.tasks.HealthstatusTask;
import com.ebay.cloud.reparo.jobs.tasks.InitialTask;
import com.ebay.cloud.reparo.jobs.tasks.MarkLCMStatusTask;
import com.ebay.cloud.reparo.jobs.tasks.PXEResetTask;
import com.ebay.cloud.reparo.jobs.tasks.PowerCycleTask;
import com.ebay.cloud.reparo.jobs.tasks.PowerStatusTask;
import com.ebay.cloud.reparo.jobs.tasks.PowerStatusTask.POWERSTATUS;
import com.ebay.cloud.reparo.jobs.tasks.PoweroffTask;
import com.ebay.cloud.reparo.jobs.tasks.PoweronTask;
import com.ebay.cloud.reparo.jobs.tasks.RecordLCMStateTask;
import com.ebay.cloud.reparo.jobs.tasks.ReimageServerTask;
import com.ebay.cloud.reparo.jobs.tasks.ReimageTestSetupTask;
import com.ebay.cloud.reparo.jobs.tasks.RunBurnInJobTask;
import com.ebay.cloud.reparo.jobs.tasks.RunFWUpgradeJobTask;
import com.ebay.cloud.reparo.jobs.tasks.RunHWValidationJobTask;
import com.ebay.cloud.reparo.jobs.tasks.TestCreateComputeTask;
import com.ebay.cloud.reparo.jobs.tasks.TriggerMigrateTask;
import com.ebay.cloud.reparo.jobs.tasks.ValidateIAASJobTask;
import com.ebay.cloud.reparo.jobs.tasks.ValidatePXEBootTask;
import com.ebay.cloud.reparo.jobs.tasks.ValidateReparoJobTask;
import com.ebay.cloud.reparo.lcm.LCMState;
import com.ebay.cloud.reparo.lcm.LifeCycleManager;
import com.ebay.cloud.reparo.lcm.LifeCycleManager.AdminStatus;
import com.ebay.cloud.reparo.lifemanagement.AssetLifeManager;
import com.ebay.cloud.reparo.messaging.MessagingManager;
import com.ebay.cloud.reparo.multisku.FactsEnum;
import com.ebay.cloud.reparo.multisku.SKUReport;
import com.ebay.cloud.reparo.payload.MongoStorageManager;
import com.ebay.cloud.reparo.salt.SaltManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobStage;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.scheduler.StatusUpdateData;
import com.ebay.cloud.reparo.scheduler.TaskStatusData;
import com.ebay.cloud.reparo.snow.SnowClient;
import com.ebay.cloud.reparo.snow.service.TraceAndSnowService;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.stateserver.StateUpdate;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.util.ConverterUtils;
import com.ebay.cloud.reparo.util.EmailClient;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.workflow.util.JacksonUtil;
import com.ebay.cloud.v1.common.types.ExecutionStatus;
import com.ebay.eskernel.util.StringUtil;
import com.google.gson.JsonArray;
import com.google.gson.JsonParser;


/**
 * HealthyAsset Context and State Machine.  
 * Reintroduce a healthy asset after maintenance work.
 */
public class FixAssetContext extends JobContext
{
	private static final String BOOT_MODE_SETTING_UNAVAILABLE = "BOOT_MODE_SETTING_UNAVAILABLE";
	private static final String BOOT_MODE_NO_RESPONSE = "No response from command";
	static String reparoAdminUserID = PaasContext.getProperty("iaas.auth.username", "_REPARO_ADMIN");
	static String reparoSharkUserID = "_REPARO_SHARK";

	private boolean needSddzDualWrite() {
		try {
			final JSONObject jsonResult = getJsonResult();
			return jsonResult != null && jsonResult.containsKey(JobConstants.SDDZ_DUALWRITE) && jsonResult.getBoolean(JobConstants.SDDZ_DUALWRITE);
		} catch (Exception ignore) {
			return false;
		}
	}

	private void ensureSddzDualWriteFlag(final String assetid) {
		try {
			final JSONObject jsonResult = getJsonResult();
			if (jsonResult != null && jsonResult.containsKey(JobConstants.SDDZ_DUALWRITE)) {
				return;
			}

			final JSONObject jsonInput = getJsonInput();
			String rrName = null;
			try {
				if (jsonInput != null && jsonInput.containsKey(JobConstants.RESERVED_RESOURCE)) {
					rrName = jsonInput.getString(JobConstants.RESERVED_RESOURCE);
				}
			} catch (Exception ignore) {
			}
			if (StringUtils.isBlank(rrName)) {
				try {
					Entity reservedResource = StateServer.getInstance().reservedResourceOnAsset(assetid, SOURCE.DEFAULT);
					if (reservedResource != null) {
						rrName = reservedResource.getName();
					}
				} catch (Exception ignore) {
				}
			}

			if (PaasContext.getBooleanProperty("cms.sddz.dualwrite", false) && StringUtils.endsWithIgnoreCase(rrName, "-ISO")) {
				LOG.INFO(this, "need do cms dualwrite for this asset>>>" + assetid + ">>>" + rrName);
				final JSONObject updated = (jsonResult == null) ? new JSONObject() : jsonResult;
				updated.put(JobConstants.SDDZ_DUALWRITE, true);
				setResult(updated);
			} else {
				LOG.INFO(this, "skip cms dualwrite for this asset>>>" + assetid + ">>>" + rrName);
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "Error determining SDDZ dualwrite flag");
		}
	}

	private void propagateSddzDualWriteFlagToTaskResults() {
		if (!needSddzDualWrite()) {
			return;
		}
		try {
			TaskStatusData[] tasks = getJobStateData().getAllTaskStatuses();
			if (tasks == null || tasks.length == 0) {
				return;
			}
			for (TaskStatusData task : tasks) {
				if (task == null) {
					continue;
				}
				JSONObject result = null;
				try {
					result = (JSONObject) task.getResult();
				} catch (Exception ignore) {
				}
				if (result == null) {
					result = new JSONObject();
				}
				result.put(JobConstants.SDDZ_DUALWRITE, true);
				task.setResult(result);
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "Error propagating SDDZ dualwrite flag to task results");
		}
	}

    public FixAssetContext(final ExecutionContext ctx, final SchedulerManager scheduler)
        throws Exception {
        super(ctx, scheduler, "HealthyAsset");
    }

    // Candidate to source from config/DB instead of a hardcoded set.
    private static final Set<String> BMC_RESET_SKUS = new HashSet<>(Arrays.asList(
            "P5G9-SMC-120C-CFG"
    ));

    private static final Set<String> RAID_FACTORY_DEFAULT_SKUS = new HashSet<>(Arrays.asList(
	    "ECP-HDD1-G9-SMC-PIO-520P-CFG",
	    "ECP-HDD3-G9-SMC-PIO-520P-CFG",
	    "HDD1G11-MITAC-B5652T88V24E2HR-CFG",
	    "HDD1G11-SMC-SSG-521E-E1CR24H-CFG"
    ));

    private static final String RAID_FACTORY_DEFAULT_COMMAND = "storcli";
    private static final String RAID_FACTORY_DEFAULT_ARGS = "/c0 set factory defaults";

    private static final long BMC_RESET_SETTLE_SLEEP_MS = TimeUnit.MINUTES.toMillis(10);

    private void setRaidFactoryDefaultsBeforePxeBoot() {
		JSONObject jsonInput = getJsonInput();
		String sku = jsonInput.containsKey(JobConstants.SKU) ? jsonInput.getString(JobConstants.SKU) : "";
		String computeType = jsonInput.containsKey(JobConstants.COMPUTETYPE)
			? jsonInput.getString(JobConstants.COMPUTETYPE) : "";
		if (!RAID_FACTORY_DEFAULT_SKUS.contains(StringUtils.upperCase(sku)) || hasNodeServer()
			|| !"WarmCache".equalsIgnoreCase(StringUtils.deleteWhitespace(computeType))) {
		    return;
		}

		String assetId = jsonInput.getString(JobConstants.TARGETS);
		try {
		    String rackId = StateServer.getInstance().getRack(assetId, SOURCE.CMS);
		    String manufacturer = jsonInput.containsKey(JobConstants.MANUFACTURER)
			    ? jsonInput.getString(JobConstants.MANUFACTURER) : null;
		    String mac = jsonInput.containsKey(JobConstants.MAC) ? jsonInput.getString(JobConstants.MAC) : null;
		    String ethMac = jsonInput.containsKey(JobConstants.ETHMAC)
			    ? jsonInput.getString(JobConstants.ETHMAC) : null;
		    String bmcIp = jsonInput.containsKey(JobConstants.BMC_IP)
			    ? jsonInput.getString(JobConstants.BMC_IP) : null;
		    BMC bmc = new BMC(rackId, assetId, manufacturer, mac, ethMac, null, bmcIp, null);
		    JSONObject jsonResult = getJsonResult();
		    String lomIp = jsonResult.containsKey(StateConstants.NEW_LOM_IP)
			    ? jsonResult.getString(StateConstants.NEW_LOM_IP) : null;
		    if (StringUtils.isNotBlank(lomIp)) {
		    	bmc.setLomIp(lomIp);
		    }

		    if (!bmc.inMinios(true, true)) {
				changeJobData(JobStatusEnum.EXECUTING,
					"Asset is not in MiniOS; skipping RAID factory defaults before PXE boot.");
				return;
		    }

		    String response = null;
		    if (SaltManager.getInstance().miniosIsOnline(assetId)) {
				response = SaltManager.getInstance().runNormalCommandShortJob(assetId,
					RAID_FACTORY_DEFAULT_COMMAND, RAID_FACTORY_DEFAULT_ARGS, 120);
		    }
		    if (isRemoteCommandFailure(response)) {
				changeJobData(JobStatusEnum.EXECUTING,
					"Salt command unavailable or failed; falling back to MiniOS SSH.");
				MiniOSIPMITool miniOsTool = new MiniOSIPMITool(bmc.getLOMIP(), bmc.getETHMACIP());
				response = miniOsTool.sshMiniosExec(RAID_FACTORY_DEFAULT_COMMAND,
					RAID_FACTORY_DEFAULT_ARGS, 120, false);
		    }
		    changeJobData(JobStatusEnum.EXECUTING,
			    "Output from 'storcli /c0 set factory defaults': " + StringUtils.defaultString(response));
		} catch (Exception e) {
		    changeJobData(JobStatusEnum.EXECUTING,
			    "Failed to set RAID factory defaults before PXE boot: " + ExceptionUtils.getRootCauseMessage(e));
		    LOG.ERROR(this, e, "Failed to set RAID factory defaults for asset " + assetId);
		}
    }

    private static boolean isRemoteCommandFailure(String response) {
		return StringUtils.isBlank(response) || StringUtils.startsWithIgnoreCase(response, "CONNERROR")
			|| StringUtils.startsWithIgnoreCase(response, "ERROR");
    }

	public static void resetBmcIfSkuMatch(FixAssetContext hctx, BMC lomdetails, String sku) {
        if (BMC_RESET_SKUS.contains(StringUtils.upperCase(sku))) {
			hctx.changeJobData(JobStatusEnum.EXECUTING,
					"SKU " + sku + " detected to perform BMC reset.");
			hctx.changeJobData(JobStatusEnum.EXECUTING,
					"BMC reset triggered for SKU " + sku + ".");
            boolean isReset;
            try {
                isReset = Boolean.parseBoolean(BMCSPCIntegrationService.getInstance().bmcApi(lomdetails, BMCOperation.BMCRESET));
            } catch (Exception e) {
                isReset = false;
                LOG.INFO(FixAssetContext.class, "set lomip>>>BMC reset call failed: " + ExceptionUtils.getRootCauseMessage(e));
            }
            if (!isReset) {
				hctx.changeJobData(JobStatusEnum.EXECUTING,
						"BMC reset failed for SKU " + sku + ".");
                LOG.INFO(FixAssetContext.class, "set lomip>>>Failure doing bmc reset.");
            } else {
				hctx.changeJobData(JobStatusEnum.EXECUTING,
						"BMC reset succeeded for SKU " + sku + ". Wait 10 minutes to continue.");
                LOG.INFO(FixAssetContext.class, "set lomip>>>BMC reset performed.");
                try {
                    Thread.sleep(BMC_RESET_SETTLE_SLEEP_MS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    LOG.INFO(FixAssetContext.class, "set lomip>>>BMC reset settle sleep was interrupted.");
                }
            }
        }
    }

    public void setCurrentStage(Stage healthyAssetStage) {
        LOG.DEBUG(this, String.format("Job {%s} status is: {%s} nextStage is {%s}",
            getJobId(), getJobStatus(), healthyAssetStage));
        m_context.getJobStateData().setJobStage(healthyAssetStage.code());
    }

    public Stage getCurrentStage() {
        Stage healthyAssetStage = Stage.lookup(m_context.getJobStateData().getJobStage());
        if (healthyAssetStage == null)
            healthyAssetStage = Stage.INITIAL;
        LOG.DEBUG(this, String.format("Job {%s} execution status {%s} stage {%s}",
            getJobId(), getJobStatus(), healthyAssetStage));
        return healthyAssetStage;
    }
    
    @lombok.Generated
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
    
    
    public enum DoneAction {
		Healthy, BreakFix, Error, Unknown, OnProbation
	}
    
	public void setDoneAction(DoneAction action) {
		try{
			final JSONObject jsonResult = this.getJsonResult();
			jsonResult.put(JobConstants.FIXASSET, action.toString());
			this.setResult(jsonResult);
		}catch(Exception e){
			LOG.DEBUG(this, e, "Cannot save " + JobConstants.FIXASSET);
		}
	}
	@lombok.Generated
	private static boolean isTriggerByReparo(String owner) {
	    return (reparoAdminUserID.equalsIgnoreCase(owner) || reparoSharkUserID.equalsIgnoreCase(owner));
	}
	@lombok.Generated
	private boolean isBurninDiskEnabled() {
		JSONObject jsonResult = this.getJsonResult();
		boolean preserveData = jsonResult.containsKey(JobConstants.PRESERVE_DATA) && jsonResult.getBoolean(JobConstants.PRESERVE_DATA);
    	if (preserveData) {         	        
        	return false;
        }
    	JSONObject input = this.getJsonInput();
    	String assetId = input.getString(JobConstants.TARGETS);
    	Boolean enabled = (Boolean) DomainConfigManager.getInstance()
    			.findDomainConfigValue(assetId, DomainConfigConstants.BURNIN_DISK_ENABLED_HEALTHYASSET);
		if(enabled != null) {
			return enabled;
		}
		return false;
    }
	
	
	private boolean isProvisionSimulationEnabled() {
		JSONObject jsonResult = this.getJsonResult();
		boolean preserveData = jsonResult.containsKey(JobConstants.PRESERVE_DATA) && jsonResult.getBoolean(JobConstants.PRESERVE_DATA);
    	if (preserveData) {         	        
        	return false;
        }
    	JSONObject input = this.getJsonInput();
    	String assetId = input.getString(JobConstants.TARGETS);
    	Boolean enabled = (Boolean) DomainConfigManager.getInstance()
    			.findDomainConfigValue(assetId, DomainConfigConstants.PROVISION_SIMULATION_ENABLED);
		if(enabled != null) {
			return enabled;
		}
		return false;
    }
	@lombok.Generated
	private int getBurninDiskDuration() {
    	JSONObject input = this.getJsonInput();
    	String assetId = input.getString(JobConstants.TARGETS);
    	Integer duration = (Integer)DomainConfigManager.getInstance().findDomainConfigValue(assetId, DomainConfigConstants.BURNIN_DISK_HEALTHYASSET_DURATION);
		if(duration != null) {
			return duration;
		}
		//fallback to previous config if not found
    	return PaasContext.getIntProperty("job.burnin.delay", 86400);
    }
	@lombok.Generated
    private int getBurninDiskCoverage() {
        JSONObject input = this.getJsonInput();
        String assetId = input.getString(JobConstants.TARGETS);
        Integer duration = (Integer)DomainConfigManager.getInstance().findDomainConfigValue(assetId, DomainConfigConstants.BURNIN_DISK_HEALTHYASSET_COVERAGE);
        if(duration != null) {
            return duration;
        }
      //fallback to previous config if not found
        return PaasContext.getIntProperty("job.burnin.coverage.default", 60);
    }
    
    private boolean isHWValidationEnabled() {
    	try {
	    	JSONObject input = this.getJsonInput();
	
	    	String assetId = input.getString(JobConstants.TARGETS);
	    	Boolean enabled = (Boolean) DomainConfigManager.getInstance()
	    			.findDomainConfigValue(assetId, DomainConfigConstants.HWVALIDATION_ENABLED_HEALTHYASSET);
			if(enabled != null) {
				return enabled;
			}
    	}catch(Exception ignore) {}
		return true;
    }
    @lombok.Generated
    private int getHWValidationPercentage() {
        JSONObject input = this.getJsonInput();
        String assetId = input.getString(JobConstants.TARGETS);
        Integer percenage = (Integer)DomainConfigManager.getInstance().findDomainConfigValue(assetId, DomainConfigConstants.HWVALIDATION_PERCENTAGE);
        if(percenage != null) {
            return percenage;
        }
      //fallback to previous config if not found
        return PaasContext.getIntProperty("job.hwvalidation.percentage", 0);
    }
    @lombok.Generated
    private int getFWUpgradePercentage() {
    	JSONObject input = this.getJsonInput();
        String assetId = input.getString(JobConstants.TARGETS);
        Integer percenage = (Integer)DomainConfigManager.getInstance().findDomainConfigValue(assetId, DomainConfigConstants.FWUPGRADE_PERCENTAGE);
        if(percenage != null) {
            return percenage;
        }
        return PaasContext.getIntProperty("job.fwupgrade.percentage", 0);     
    }
    @lombok.Generated
    private boolean isFWUpgradeEnabled() {
    	JSONObject input = this.getJsonInput();
    	String assetId = input.getString(JobConstants.TARGETS);
    	Boolean enabled = (Boolean) DomainConfigManager.getInstance()
    			.findDomainConfigValue(assetId, DomainConfigConstants.FWUPGRADE_ENABLED_HEALTHYASSET);
    	if(enabled) {    								
			final String type = PaasContext.getProperty("reparo.fwupgrade.type", "BIOS");    		
    		Entity skuEntity = StateServer.getInstance().skuConfigDetailOnAsset(assetId, type);
            if (skuEntity!=null){
	    		String configdetail = skuEntity.getAll().toString();
	    		if (configdetail!=null && (configdetail.indexOf("\"auto_upgrade\":\"true\"")>-1||configdetail.indexOf("\"auto_upgrade\":true")>-1)){
	    			return true;
	    		}
            }            
    	}
		return false;
    }

	@lombok.Generated
	public BMC createBMC(JSONObject jsonInput, JSONObject jsonResult) {
		String mfg = jsonInput.containsKey(JobConstants.MANUFACTURER) ? jsonInput.getString(JobConstants.MANUFACTURER) : null;
		String mac = jsonInput.containsKey(JobConstants.MAC) ? jsonInput.getString(JobConstants.MAC) : null;
		if (jsonResult.containsKey(StateConstants.NEW_LOM_MAC) && StringUtils.isNotBlank(jsonResult.getString(StateConstants.NEW_LOM_MAC))) {
			mac = jsonResult.getString(StateConstants.NEW_LOM_MAC);
		}
		String ethmac = jsonInput.containsKey(JobConstants.ETHMAC) ? jsonInput.getString(JobConstants.ETHMAC) : null;
		String bmcip = jsonInput.containsKey(JobConstants.BMC_IP) ? jsonInput.getString(JobConstants.BMC_IP) : null;
		String assetid = jsonInput.getString(JobConstants.TARGETS);
		String rackid = StateServer.getInstance().getRack(assetid, SOURCE.CMS);
		return new BMC(rackid, assetid, mfg, mac, ethmac, null, bmcip, null);
	}

    @lombok.Generated
    private void biosAutoFix() {
    	try{
    		final JSONObject jsonInput = getJsonInput();
    		String sku = jsonInput.containsKey(JobConstants.SKU)?jsonInput.getString(JobConstants.SKU):null;
        	if("P1G6-Dell-C6420-CFG".equalsIgnoreCase(sku) || "P1EG6-Dell-C6420-CFG".equalsIgnoreCase(sku) || "P2G6-Dell-C6420-CFG".equalsIgnoreCase(sku) || "P3G6-Dell-C6420-CFG".equalsIgnoreCase(sku)) {
				String mfg = jsonInput.containsKey(JobConstants.MANUFACTURER)?jsonInput.getString(JobConstants.MANUFACTURER):null;
	            String mac = jsonInput.containsKey(JobConstants.MAC)?jsonInput.getString(JobConstants.MAC):null;
	            JSONObject jsonResult = getJsonResult();
	            if(jsonResult.containsKey(StateConstants.NEW_LOM_MAC) && StringUtils.isNotBlank(jsonResult.getString(StateConstants.NEW_LOM_MAC))){
                	mac = jsonResult.getString(StateConstants.NEW_LOM_MAC);
                }
	            String ethmac = jsonInput.containsKey(JobConstants.ETHMAC)?jsonInput.getString(JobConstants.ETHMAC):null;
	            String bmcip = jsonInput.containsKey(JobConstants.BMC_IP)?jsonInput.getString(JobConstants.BMC_IP):null;
	            String assetid = jsonInput.getString(JobConstants.TARGETS);
    			String rackid = StateServer.getInstance().getRack(assetid,SOURCE.CMS);
	            BMC bmc = new BMC(rackid, assetid, mfg, mac, ethmac, null, bmcip, null);
	            String lomIP = jsonResult.containsKey(StateConstants.NEW_LOM_IP)?jsonResult.getString(StateConstants.NEW_LOM_IP):null;
                if(StringUtils.isNotBlank(lomIP)){
                	bmc.setLomIp(lomIP);
                }
                boolean success = true;
                String resp = "";
                resp += bmc.exeRacadmBiosCommand("--nocertwarn set bios.SysProfileSettings.SysProfile PerfPerWattOptimizedOs", 10, 1, null)+" ";
                resp += bmc.exeRacadmBiosCommand("--nocertwarn set bios.BiosBootSettings.BootMode Bios", 10, 1, null)+" ";
                if("P1G6-Dell-C6420-CFG".equalsIgnoreCase(sku) || "P1EG6-Dell-C6420-CFG".equalsIgnoreCase(sku)) {
	                resp += bmc.exeRacadmBiosCommand("--nocertwarn set bios.ProcSettings.SubNumaCluster Disabled", 10, 1, null)+" ";
	                resp += bmc.exeRacadmBiosCommand("--nocertwarn set bios.ProcSettings.ProcX2Apic Enabled", 10, 1, null)+" ";
	                resp += bmc.exeRacadmBiosCommand("--nocertwarn set bios.IntegratedDevices.IoatEngine Enabled", 10, 1, null)+" ";
	                resp += bmc.exeRacadmBiosCommand("--nocertwarn set bios.IntegratedDevices.SriovGlobalEnable Enabled", 10, 1, null)+" ";               
	                resp += bmc.exeRacadmBiosCommand("--nocertwarn set bios.IntegratedDevices.EmbNic1 DisabledOs", 10, 1, null)+" ";
	                resp += bmc.exeRacadmBiosCommand("--nocertwarn set bios.BiosBootSettings.SetBootOrderFqdd1 HardDisk.List.1-1", 10, 1, null)+" ";
	                resp += bmc.exeRacadmBiosCommand("--nocertwarn set bios.BiosBootSettings.SetBootOrderFqdd2 NIC.Mezzanine.3-1-1", 10, 1, null)+" ";
	                resp += bmc.exeRacadmBiosCommand("--nocertwarn set bios.BiosBootSettings.SetBootOrderFqdd3 NIC.Mezzanine.3-2-1", 10, 1, null)+" ";
	                resp += bmc.exeRacadmBiosCommand("--nocertwarn set bios.OneTimeBoot.OneTimeBootMode OneTimeBootSeq", 10, 1, null)+" ";
	                resp += bmc.exeRacadmBiosCommand("--nocertwarn set bios.OneTimeBoot.OneTimeBootSeqDev NIC.Mezzanine.3-1-1", 10, 1, null)+" ";
                }
                resp += bmc.exeRacadmBiosCommand("--nocertwarn jobqueue create BIOS.Setup.1-1 -r none", 10, 1, null);
            	changeJobData(JobStatusEnum.EXECUTING,
                            "bios setting commands execution result: "+resp);
        	}
    	}catch(Exception e) {
    		changeJobData(JobStatusEnum.EXECUTING,
                    "bios setting commands execution error: "+e.getMessage());
    	}
    }

    @lombok.Generated
    private static String getBootMode(BMC bmc, String vendor) {
        if (vendor != null && vendor.equalsIgnoreCase("Dell")) {
            String result = bmc.exeRacadmBiosCommand("--nocertwarn get BIOS.BiosBootSettings.BootMode |sed -n -e '/^BootMode=/s/^BootMode=//p' -e '/login failed/p'", 90, 3, null);
            LOG.INFO("getBootMode", "[NSE-7482] Dell boot mode result: " + result);
            return result;
        }
        if (vendor != null && vendor.equalsIgnoreCase("SMC")) {
            String bootmodeCMD = "-c GetCurrentBiosCfg |grep -i -e 'Setting name=\"Boot mode select\"' -e 'Boot Mode Select=' -e 'IPMI execution failed' -e 'login failed' |sed -n -e 's/.*selectedOption=\"\\([^\"]*\\)\".*/\\1/p' -e 's/^Boot Mode Select=\\([0-9][0-9]\\).*/\\1/p' -e '/IPMI execution failed/p' -e '/login failed/p'";
			String resp = getSmcBootModeResponse(bmc, bootmodeCMD);
            if (resp != null && StringUtils.containsIgnoreCase(resp, "IPMI execution failed")) {
                String httpCheckResp = bmc.execIpmiCommand("raw 0x30 0x70 0x67 0 6");
                String httpsCheckResp = bmc.execIpmiCommand("raw 0x30 0x70 0x67 0 7");
                if (StringUtils.isNotBlank(httpCheckResp) && StringUtils.isNotBlank(httpsCheckResp)
                            && httpCheckResp.contains("00 00") && httpsCheckResp.contains("00 00")) {
                    // http/https is disabled, continue with the following logic
                    bmc.execIpmiCommand("raw 0x30 0x70 0x67 1 6 1 0");
                    bmc.execIpmiCommand("raw 0x30 0x70 0x67 1 7 1 0");
					resp = getSmcBootModeResponse(bmc, bootmodeCMD);
                    bmc.execIpmiCommand("raw 0x30 0x70 0x67 1 6 0 0");
                    bmc.execIpmiCommand("raw 0x30 0x70 0x67 1 7 0 0");
                } else {
                    LOG.ERROR("getBootMode", "HTTP/HTTPS is enabled, but still got ERROR: IPMI execution failed");
                    return null;
                }
            }
            LOG.INFO("getBootMode", "[NSE-7482] SMC boot mode raw response: " + resp);
            if (resp == null) {
                return null;
            }
            resp = resp.trim();
            Map<String, String> bootModeMap = new HashMap<>();
            bootModeMap.put("00", "LEGACY");
            bootModeMap.put("01", "UEFI");
            bootModeMap.put("02", "DUAL");
            bootModeMap.put("LEGACY", "LEGACY");
            bootModeMap.put("UEFI", "UEFI");
            bootModeMap.put("DUAL", "DUAL");
            
            String result = bootModeMap.get(resp);
            if (result != null) {
                return result;
            } else {
                LOG.WARN("getBootMode", "[NSE-7482] Unexpected SMC boot mode response: " + resp);
                return resp;
            }
        }
        LOG.WARN("getBootMode", "Vendor not recognized or null: " + vendor);
        return null;
    }

    private static String getSmcBootModeResponse(BMC bmc, String bootmodeCMD) {
        String resp = bmc.exeSumCommand(bootmodeCMD, 90, 3, null);
		if (StringUtils.isNotBlank(resp)
					&& !StringUtils.containsIgnoreCase(resp, BOOT_MODE_NO_RESPONSE)) {
            return resp;
        }

        String biosConfig = bmc.exeSumCommand("-c GetCurrentBiosCfg", 90, 3, null);
        if (StringUtils.containsIgnoreCase(biosConfig, "Setting name=\"")
                    && !StringUtils.containsIgnoreCase(biosConfig, "Setting name=\"Boot mode select\"")) {
            LOG.INFO("getBootMode", "BIOS settings returned without Boot mode select; skipping boot mode check");
            return BOOT_MODE_SETTING_UNAVAILABLE;
        }
		if (StringUtils.containsIgnoreCase(biosConfig, BOOT_MODE_NO_RESPONSE)) {
			return null;
		}
		return biosConfig;
    }

    @lombok.Generated
    private boolean isBootModeValidated() {

        try {
            final JSONObject jsonInput = getJsonInput();
            JSONObject jsonResult = getJsonResult();
            BMC bmc = createBMC(jsonInput, jsonResult);
            String sku = jsonInput.containsKey(JobConstants.SKU) ? jsonInput.getString(JobConstants.SKU) : null;
            String model = jsonInput.containsKey(JobConstants.MODEL) ? jsonInput.getString(JobConstants.MODEL) : null;
            String gen = SkuUtils.getGenFromSku(sku);
            
            if (sku!= null && (sku.equalsIgnoreCase("EF1G6-SMC-5039MS-CFG") || sku.equalsIgnoreCase("ECP_IGPU1G12-SMC-CFG") || Integer.parseInt(gen) >= 11)){
                changeJobData(JobStatusEnum.EXECUTING,
                        "skipping SKU " + sku +" detected, skipping bootmode check");
                return true;
            }
            if (model!= null && (model.contains("SYS-5039MS-H12NR") || model.contains("EF1G6"))){
                changeJobData(JobStatusEnum.EXECUTING,
                        "skipping model " + model +" detected, skipping bootmode check");
                return true;
            }

            changeJobData(JobStatusEnum.EXECUTING,
                    "checking bootmode on sku: " + sku);

            String vendor = SkuUtils.getVendorFromSku(sku);
            if (vendor == null || !(vendor.equalsIgnoreCase("Dell") || vendor.equalsIgnoreCase("SMC"))) {
                LOG.INFO(this, "Vendor: " + vendor + " is not Dell or SMC, skipping bootmode check");
                return true;
            }
            
            if (gen == null) {
                LOG.INFO(this, "Generation is not found in SKU: " + sku + ", skipping bootmode check");
                return true;
            }
            Boolean isHA = SkuUtils.isHAFromSku(sku);
            if (isHA == null) {
                LOG.INFO(this, "HA status is not found in SKU: " + sku + ", skipping bootmode check");
                return true;
            }
            
            if(StringUtils.containsIgnoreCase(sku, "DELL")){
            	LOG.INFO(this, "Dell SKU: " + sku + ", skipping bootmode check");
                return true;
            }

            boolean ret = false;
            if ("BD2NG7-SMC-SSG-6029P-E1CR24H".equalsIgnoreCase(sku) || "BD2RG7-SMC-SSG-6029P-E1CR24H".equalsIgnoreCase(sku) || Integer.parseInt(gen) >= 9) {
                String bootMode = getBootMode(bmc, vendor);
                if (bootMode == null) {
                    changeJobData(JobStatusEnum.EXECUTING,
                            "bootmode can not be retrieve on sku: " + sku);
                    jsonResult.put(JobConstants.BOOTMODE_CHECK_DETAILS,
                            "bootmode can not be retrieve on sku: " + sku);
                    return true;
                }
				if (BOOT_MODE_SETTING_UNAVAILABLE.equals(bootMode)) {
					String details = "Boot mode select is unavailable in BIOS, skipping bootmode check";
					changeJobData(JobStatusEnum.EXECUTING, details);
					jsonResult.put(JobConstants.BOOTMODE_CHECK_DETAILS, details);
					this.setResult(jsonResult);
					return true;
				}

                String jobInfo;
                String resultDetail;
                if (StringUtils.containsIgnoreCase(bootMode, "UEFI")) {
                    ret = true;
                    jobInfo = "bootmode is " + bootMode;
                    resultDetail = "bootmode is " + bootMode + ", bootmode check passed";
                }
                else if (StringUtils.containsIgnoreCase(bootMode, "BMC login failed")) {
                    ret = true;
                    jobInfo = "bootmode is unknow as bmc login failed. skip verification. details: " + bootMode;
                    resultDetail = "bootmode is unknow as bmc login failed. skip verification. details: " + bootMode;
                }
                else {
                    ret = false;
                    jobInfo = "asset which bootmode should be UEFI, but " + bootMode + " detected , bootmode check failed";
                    resultDetail = "asset which bootmode should be UEFI, but " + bootMode + " detected , bootmode check failed";
                }

                changeJobData(JobStatusEnum.EXECUTING, jobInfo);
                jsonResult.put(JobConstants.BOOTMODE_CHECK_DETAILS, resultDetail);
                this.setResult(jsonResult);
                return ret;
            }

            if (!isHA) {
                String bootMode = getBootMode(bmc, vendor);
                if (bootMode == null) {
                    changeJobData(JobStatusEnum.EXECUTING,
                            "bootmode can not be retrieve on sku: " + sku);
                    jsonResult.put(JobConstants.BOOTMODE_CHECK_DETAILS,
                            "bootmode can not be retrieve on sku: " + sku);
                    return true;
                }
				if (BOOT_MODE_SETTING_UNAVAILABLE.equals(bootMode)) {
					String details = "Boot mode select is unavailable in BIOS, skipping bootmode check";
					changeJobData(JobStatusEnum.EXECUTING, details);
					jsonResult.put(JobConstants.BOOTMODE_CHECK_DETAILS, details);
					this.setResult(jsonResult);
					return true;
				}

                String jobInfo;
                String resultDetail;
                if (StringUtils.containsIgnoreCase(bootMode, "Legacy") || StringUtils.containsIgnoreCase(bootMode, "DUAL")
                            || StringUtils.containsIgnoreCase(bootMode, "Bios")) {
                    jobInfo = "bootmode is " + bootMode;
                    resultDetail = "bootmode is " + bootMode + ", bootmode check passed";
                    ret = true;
                }
                else if (StringUtils.containsIgnoreCase(bootMode, "BMC login failed")) {
                    ret = true;
                    jobInfo = "bootmode is unknow as bmc login failed. skip verification. details: " + bootMode;
                    resultDetail = "bootmode is unknow as bmc login failed. skip verification. details: " + bootMode;
                }
                else {
                    ret = false;
                    jobInfo = "asset which bootmode should be Legacy or DUAL, but " + bootMode + " detected , bootmode check failed";
                    resultDetail = "asset which bootmode should Legacy or DUAL, but " + bootMode + " detected , bootmode check failed";
                }
                changeJobData(JobStatusEnum.EXECUTING, jobInfo);
                jsonResult.put(JobConstants.BOOTMODE_CHECK_DETAILS, resultDetail);

                this.setResult(jsonResult);
                return ret;
            } else {
                changeJobData(JobStatusEnum.EXECUTING,
                        "sku: " + sku + " is HA, will be skipped bootmode check");
                jsonResult.put(JobConstants.BOOTMODE_CHECK_DETAILS,
                        "sku: " + sku + " is HA, will be skipped bootmode check");
                this.setResult(jsonResult);
                return true;
            }
        } catch (Exception e) {
            changeJobData(JobStatusEnum.EXECUTING,
                    "bootmode check execution error: " + e.getMessage());
            return true;
        }
    }


	@lombok.Generated
    private String biosCheck() {
    	boolean success = true;
    	String errorMessage = "";
    	try{
    		final JSONObject jsonInput = getJsonInput();
    		
    		String sku = jsonInput.containsKey(JobConstants.SKU)?jsonInput.getString(JobConstants.SKU):null;
        	if("P1G6-Dell-C6420-CFG".equalsIgnoreCase(sku) || "P1EG6-Dell-C6420-CFG".equalsIgnoreCase(sku) || "P2G6-Dell-C6420-CFG".equalsIgnoreCase(sku) || "P3G6-Dell-C6420-CFG".equalsIgnoreCase(sku)) {
				String mfg = jsonInput.containsKey(JobConstants.MANUFACTURER)?jsonInput.getString(JobConstants.MANUFACTURER):null;
	            String mac = jsonInput.containsKey(JobConstants.MAC)?jsonInput.getString(JobConstants.MAC):null;
	            JSONObject jsonResult = getJsonResult();
	            if(jsonResult.containsKey(StateConstants.NEW_LOM_MAC) && StringUtils.isNotBlank(jsonResult.getString(StateConstants.NEW_LOM_MAC))){
                	mac = jsonResult.getString(StateConstants.NEW_LOM_MAC);
                }
	            String ethmac = jsonInput.containsKey(JobConstants.ETHMAC)?jsonInput.getString(JobConstants.ETHMAC):null;
	            String bmcip = jsonInput.containsKey(JobConstants.BMC_IP)?jsonInput.getString(JobConstants.BMC_IP):null;
	            String assetid = jsonInput.getString(JobConstants.TARGETS);
    			String rackid = StateServer.getInstance().getRack(assetid,SOURCE.CMS);
	            BMC bmc = new BMC(rackid, assetid, mfg, mac, ethmac, null, bmcip, null);
	            String lomIP = jsonResult.containsKey(StateConstants.NEW_LOM_IP)?jsonResult.getString(StateConstants.NEW_LOM_IP):null;
                if(StringUtils.isNotBlank(lomIP)){
                	bmc.setLomIp(lomIP);
                }
                
                
                String resp = null;
                resp =  bmc.exeRacadmBiosCommand("--nocertwarn get BIOS.SysProfileSettings.SysProfile", 10, 1, "reparo_admin1")+" ";
                if((StringUtils.containsIgnoreCase(resp, "SysProfile=") && !StringUtils.containsIgnoreCase(resp, "PerfPerWattOptimizedOs")) || StringUtils.containsIgnoreCase(resp, "not supported") || StringUtils.containsIgnoreCase(resp, "Login failed")) {
                	errorMessage += resp+"  not as expectation 'PerfPerWattOptimizedOs' detected for this SKU "+sku+";";
                	success = false;
                			
                }
                changeJobData(JobStatusEnum.EXECUTING,
                        "bios setting check result: get BIOS.SysProfileSettings.SysProfile>>>"+resp);
                
                //////
                
                resp =  bmc.exeRacadmBiosCommand("--nocertwarn get BIOS.BiosBootSettings.BootMode", 10, 1, "reparo_admin1")+" ";
                if((StringUtils.containsIgnoreCase(resp, "BootMode=") && !StringUtils.containsIgnoreCase(resp, "Bios")) || StringUtils.containsIgnoreCase(resp, "not supported") || StringUtils.containsIgnoreCase(resp, "Login failed")) {
                	errorMessage += resp+"  not as expectation 'Bios' detected for this SKU "+sku+";";
                	success = false;
                			
                }
                changeJobData(JobStatusEnum.EXECUTING,
                        "bios setting check result: get BIOS.BiosBootSettings.BootMode>>>"+resp);
                
                
                
                resp =  bmc.exeRacadmBiosCommand("--nocertwarn getsysinfo | grep 'Firmware Version' | cut -d '=' -f 2| sed -e 's/^[[:space:]]*//'", 10, 1, "reparo_admin1")+" ";
                if(StringUtils.containsIgnoreCase(resp, "5.10.10.00")) {
                	resp =  bmc.exeRacadmBiosCommand("--nocertwarn hwinventory NIC.Mezzanine.3-1-1 | grep 'Family Version:'|awk '{print $NF}'", 10, 1, "reparo_admin1")+" ";
                    if(!StringUtils.containsIgnoreCase(resp, "20.5.13")) {
	                	errorMessage += resp+"  Failed per outdated NIC firmware, please update NIC FW to 20.5.13 or server may fail to pxeboot for this SKU "+sku+";";
	                	success = false;
                    }
                			
                }else if(StringUtils.containsIgnoreCase(resp, "timed out") && success) {
                	resp =  bmc.exeRacadmBiosCommand("--nocertwarn getsysinfo | grep 'Firmware Version' | cut -d '=' -f 2| sed -e 's/^[[:space:]]*//'", 20, 1, "reparo_admin1")+" ";
                    if(StringUtils.containsIgnoreCase(resp, "5.10.10.00")) {
                    	resp =  bmc.exeRacadmBiosCommand("--nocertwarn hwinventory NIC.Mezzanine.3-1-1 | grep 'Family Version:'|awk '{print $NF}'", 20, 1, "reparo_admin1")+" ";
                        if(!StringUtils.containsIgnoreCase(resp, "20.5.13")) {
    	                	errorMessage += resp+"  Failed per outdated NIC firmware, please update NIC FW to 20.5.13 or server may fail to pxeboot for this SKU "+sku+";";
    	                	success = false;
                        }else if(StringUtils.containsIgnoreCase(resp, "timed out") && success) {
                        	errorMessage += resp+". Failed to check firmware version for this asset.";
    	                	success = false;
                        }
                    }
                }
                changeJobData(JobStatusEnum.EXECUTING,
                        "bios setting check result: get hwinventory NIC.Mezzanine.3-1-1 | grep 'Family Version:'|awk '{print $NF}'>>>"+resp);
                
                
                
                //////
                
//                resp =  bmc.exeRacadmBiosCommand("--nocertwarn get BIOS.ProcSettings.SubNumaCluster", 10, 1, "reparo_admin1")+" ";
//                if((StringUtils.containsIgnoreCase(resp, "SubNumaCluster=") && !StringUtils.containsIgnoreCase(resp, "Disabled")) || StringUtils.containsIgnoreCase(resp, "not supported") || StringUtils.containsIgnoreCase(resp, "Login failed")) {
//                	errorMessage += resp+"  not as expectation 'Disabled' detected for this SKU "+sku+";";
//                	success = false;
//                }
//                changeJobData(JobStatusEnum.EXECUTING,
//                        "bios setting check result: get BIOS.ProcSettings.SubNumaCluster>>>"+resp);
                
//                resp =  bmc.exeRacadmBiosCommand("--nocertwarn get BIOS.ProcSettings.ImcInterleave", 10, 1, "reparo_admin1")+" ";
//                if(StringUtils.containsIgnoreCase(resp, "ImcInterleave=") && !StringUtils.containsIgnoreCase(resp, "not supported")) {
//                	errorMessage += resp+"  not as expectation, ImcInterleave setting detected for this SKU "+sku+";";
//                	success = false;
//                }else if(StringUtils.containsIgnoreCase(resp, "timed out") && success) {
//                	resp =  bmc.exeRacadmBiosCommand("--nocertwarn get BIOS.ProcSettings.ImcInterleave", 20, 1, "reparo_admin1")+" ";
//                    if(StringUtils.containsIgnoreCase(resp, "ImcInterleave=") && !StringUtils.containsIgnoreCase(resp, "not supported")) {
//                    	errorMessage += resp+"  not as expectation, ImcInterleave setting detected for this SKU "+sku+";";
//                    	success = false;
//                    }else if(StringUtils.containsIgnoreCase(resp, "timed out") && success) {
//                    	errorMessage += resp+". Failed to ImcInterleave setting for this asset.";
//	                	success = false;
//                    }
//                }
//                changeJobData(JobStatusEnum.EXECUTING,
//                        "bios setting check result: get BIOS.ProcSettings.ImcInterleave>>>"+resp);
                
            	changeJobData(JobStatusEnum.EXECUTING,
                            "bios setting check result: "+(success==true?"passed":("failed with error>>"+errorMessage)));
        	}
    	}catch(Exception e) {
    		changeJobData(JobStatusEnum.EXECUTING,
                    "bios setting check execution error: "+e.getMessage());
    	}
    	return errorMessage;
    }
    
    
    @lombok.Generated
    private String ensureOnlyOneOpenReimageTicket(){
    	String ticketId = null;
    	try{
	    	JSONObject jsonResult = this.getJsonResult();
	    	JSONObject jsonInput = this.getJsonInput();
	    	JiraClient jclient = JiraClient.getJiraClient();    	
	    	final String assetid = jsonInput.getString(JobConstants.TARGETS);
	    	final String rackid = jsonInput.getString(JobConstants.PARENT);
	    	final String cos = jsonInput.getString(JobConstants.CLASS_OF_SERVICE);
	    	final String fqdn = jsonInput.getString(JobConstants.NODE_SERVER);
	    	final String ip = jsonInput.getString(JobConstants.NODE_SERVER_IP);
	        String title = "Reimage server job failed for " + fqdn;
	        String jobId = jsonResult.containsKey(JobConstants.JOBID)?jsonResult.getString(JobConstants.JOBID):"";
	        String description = "Reimage failed for " + fqdn + ". ReimageServer IAAS Job ID: " + jobId;
	        EntityResult openTickets = jclient.findOpenTicketsWithKeyword(JiraClient.TYPES.COMP, "Reimage server job failed for " + fqdn);
	        
	        if(openTickets!=null && openTickets.getTotalNum()>0){
	        	List<Entity>  ticketList = openTickets.getResult();
	        	ticketId = ticketList.get(0).get("jira_id");
			
				this.changeJobData(JobStatusEnum.EXECUTING, "Existing reimage failure ticket  " + JiraClient.TYPES.COMP + " found on " + fqdn + " : " + ticketId+". Skip create new.");
				for (int i = 1; i<ticketList.size(); i++){
					String jid = ticketList.get(i).get("jira_id");
					jclient.closeJiraTicket(jid, "duplicate with jira ticket "+ticketId, reparoAdminUserID);
					this.changeJobData(JobStatusEnum.EXECUTING, "Existing reimage failure ticket  " + JiraClient.TYPES.COMP + jid + " duplicated with " +ticketId+". Closed.");
				}
					
			}else{
				ticketId = jclient.createTicket(JiraClient.TYPES.COMP, rackid, assetid, 
			            ip, cos, title, description, this.getJobStateData().getOwner());
				if (!StringUtils.isBlank(ticketId)) {
		            this.changeJobData(JobStatusEnum.EXECUTING, "Created ticket: " + ticketId);                  	           
		        } else {
		            this.changeJobData(JobStatusEnum.EXECUTING,
		                "COMP Jira ticket creation failed.");
		        }
			}
	         
    	}catch(Exception e){
    		this.changeJobData(JobStatusEnum.EXECUTING,
	                "Exception occured when creating new jira ticket: "+e.getMessage());
    	}
    	return ticketId;
    	
    }
    
    @lombok.Generated
    private void closeAllReimageTickets(){
    	try{
	    	JSONObject jsonInput = this.getJsonInput();
	    	JiraClient jclient = JiraClient.getJiraClient();    	
	    	final String fqdn = jsonInput.getString(JobConstants.NODE_SERVER);
	        EntityResult openTickets = jclient.findOpenTicketsWithKeyword(JiraClient.TYPES.COMP, "Reimage server job failed for " + fqdn);
	        if(openTickets!=null && openTickets.getTotalNum()>0){
	        	List<Entity>  ticketList = openTickets.getResult();
	        	for (int i = 0; i<ticketList.size(); i++){
					String jid = ticketList.get(i).get("jira_id");
					jclient.closeJiraTicket(jid, "reimage run passed. close ticket "+jid, reparoAdminUserID);
					this.changeJobData(JobStatusEnum.EXECUTING, "Closed existing reimage failure ticket  " + JiraClient.TYPES.COMP + jid);
				}
			}	         
    	}catch(Exception e){
    		this.changeJobData(JobStatusEnum.EXECUTING,
	                "Exception occured when creating new jira ticket: "+e.getMessage());
    	}    	
    }
    
    @lombok.Generated
    private boolean fixDhcpIP(FixAssetContext hctx, String lomIP, String assetid, String mac, String ethmac, BMC lomdetails){
    	try{
    		String[] newMacList = StateServer.getInstance().getLomPortMacByAsset(assetid);
    		if(newMacList != null && newMacList.length>0){
    			for(String newMac : newMacList){
    				if(StringUtils.isNotBlank(newMac) && !StringUtils.equalsIgnoreCase(newMac, mac) && !StringUtils.equalsIgnoreCase(newMac, ethmac) && Validator.isMacAddress(newMac)){
    					try{
	    					String msg = DHCPSPCIntegrationService.getInstance().search(lomdetails, newMac.toLowerCase());
	    		            if(StringUtils.isNotBlank(msg)){
	    		            	JSONObject json = JSONObject.fromObject(msg);
	    		                String ip = json.getString("ip");
	    		                if(Validator.isIPAddress(ip) && NetworkUtil.ping(ip, 3)){
	    		                	String macSubnet = DHCPSPCIntegrationService.findLomFullSubnet(lomdetails);
	    		                	boolean subnetMatch = false;
	    		                	try{
	    		                		subnetMatch = new SubnetUtils(macSubnet).getInfo().isInRange(ip);
	    		                	}catch(Exception ignore){}
	    		        			 
	    		        			if(subnetMatch){

	    		            			if(StateUpdate.updateLomInterfaceMac(assetid, mac, newMac, hctx.getJobStateData().getOwner())){
		    								try {
		    									if (hctx.needSddzDualWrite()) {
		    										boolean sddzRes = CMSUpdate.sddzUpdateLomInterfaceMac(assetid, mac, newMac, hctx.getJobStateData().getOwner());
		    										hctx.changeJobData(JobStatusEnum.EXECUTING, "sddz update lom mac " + (sddzRes ? "succeed" : "failed") + " for asset " + assetid);
		    									}
		    								} catch (Exception e) {
		    									String errMsg = "sddz Exception occured while updating lom interface mac for asset:" + assetid;
		    									hctx.changeJobData(JobStatusEnum.EXECUTING, errMsg);
		    									LOG.ERROR(this, errMsg + " " + e.getMessage());
		    								}
	    		            				try{
	    		            		            TraceAndSnowService trace = TraceAndSnowService.getService();
		    		            				String asset_tag = StateServer.getInstance().getAssetTag(assetid, SOURCE.DEFAULT);
		    		            	            String status = trace.createCloudTMAUpdate(assetid, newMac, null, null, asset_tag);
		    		            	            if (StringUtils.isBlank(status)) {
		    		            	            	hctx.changeJobData(JobStatusEnum.EXECUTING, 
		    		            	    	                "Updating TMA with asset tag, ethmac and lom mac empty return status.");
		    		            	                LOG.ERROR(StateUpdate.class, "Failed performing TMA Update for lom/ethmac of asset: " + assetid);
		    		            	            } else if ("success".equalsIgnoreCase(status)){
		    		            	            	hctx.changeJobData(JobStatusEnum.EXECUTING, 
		    		            	                "Succesfully updated TMA with asset tag, ethmac and lom mac from the payload");
		    		            	                LOG.DEBUG(StateUpdate.class, "Succesfully performed TMA Update for lom/ethmac of asset: " + assetid);
		    		            	            } else {
		    		            	            	hctx.changeJobData(JobStatusEnum.EXECUTING, 
		    		            	                "Updating TMA with asset tag, ethmac and lom mac return status: "+status);
		    		            	                LOG.DEBUG(StateUpdate.class, "TMA Update for lom/ethmac of asset: " + assetid + " returns: " + status);
		    		            	            }
	    		            				}catch(Exception ignore){}
	    		            				FixNodeLomTask task = new FixNodeLomTask();
	    		            				JSONObject result = hctx.getJsonResult();
	    		            				result.put(StateConstants.NEW_LOM_MAC, newMac);
	    		            				hctx.setResult(result);
	    		        					if(task.execute(hctx)){				
	    		        						hctx.setCurrentStage(Stage.VALID_FIX_LOM);
	    		        						hctx.changeJobData(JobStatusEnum.EXECUTING, "new lom mac detected from cms "+newMac+". repalce old mac "+mac+" succeed. kick off fixlom job succeed.");
	    		        						return true;
	    		        					}else{
	    		        						hctx.changeJobData(JobStatusEnum.EXECUTING, "new lom mac detected from cms "+newMac+". repalce old mac "+mac+" succeed but kick off fixlom job failed.");
	    		        						return false;
	    		        					}	
	    		            			}else{
	    									hctx.changeJobData(JobStatusEnum.EXECUTING, "new lom mac detected from cms "+newMac+" but replace old mac "+mac+" failed.");
	    									return false;
	    								}
	    		        			}
	    		                }
	    		            }
    					}catch(Exception ignore){}
    					
    				}
    			}
    		}
    			        			
    	}catch(Exception ignore){}
    	
    	try{
    		if(StringUtils.isNotBlank(lomIP)){
    			
    			String macSubnet = DHCPSPCIntegrationService.findLomFullSubnet(lomdetails);
            	boolean subnetMatch = true;
            	try{
            		subnetMatch = new SubnetUtils(macSubnet).getInfo().isInRange(lomIP);
            	}catch(Exception ignore){}
            	
            	
            	
    			//String macSubnet = DHCPSPCIntegrationService.findSubnet(lomdetails);
    			String lomSubnet = lomIP.substring(0,lomIP.lastIndexOf("."))+".0";    		
				if(StringUtils.isNotBlank(macSubnet) && !subnetMatch){
    				if(DHCPSPCIntegrationService.getInstance().deleteReservation(lomSubnet, lomdetails, lomdetails.getMAC())){	                					
    					FixNodeLomTask task = new FixNodeLomTask();
    					if(task.execute(hctx)){				
    						hctx.setCurrentStage(Stage.VALID_FIX_LOM);
    						hctx.changeJobData(JobStatusEnum.EXECUTING, "new lomip subnet detected from cms "+macSubnet+". delete old dhcp reservation "+lomIP+" succeed. kick off fixlom job succeed.");
    						return true;
    					}else{
    						hctx.changeJobData(JobStatusEnum.EXECUTING, "new lomip subnet detected from cms "+macSubnet+". delete old dhcp reservation "+lomIP+" succeed but kick off fixlom job failed.");
    						return false;
    					}	                						                	    												
					}else{
						hctx.changeJobData(JobStatusEnum.EXECUTING, "new lomip subnet detected from cms "+macSubnet+" but delete old dhcp reservation "+lomIP+" failed.");
						return false;
					}
				}        		          
    		}
    	}catch(Exception ignore){}
    	
    	return false;
    }
    
    @lombok.Generated
    private void closeAllPendingTickets(){
    	try{
    		final JSONObject jsonInput = this.getJsonInput();
    		final String assetId = jsonInput.getString(JobConstants.ID);
            final String rackId = jsonInput.getString(JobConstants.PARENT);
    		EntityResult result = StateServer.getInstance().asset(null, assetId, 
                  StateServer.SOURCE.DEFAULT);
    		Entity asset = result.getSingle();
    		String mac = asset.get(StateConstants.MAC);
    		String stype = asset.get(StateConstants.SUBTYPE);
    		String traceUser = PaasContext.getProperty("trace.user", "api_cloud_paas");	
    		String vlan = null;
        	Entity vlanEntity = StateServer.getInstance().getvLanFromInterface(mac, 
                    SOURCE.DEFAULT);
        	if(vlanEntity!=null && StringUtils.isNotBlank(vlanEntity.getName())){
        		vlan = vlanEntity.getName();
        		if(vlan!=null && vlan.contains(":")){
					vlan = vlan.substring(0, vlan.indexOf(":"));
				}
        	}            
    		EntityResult openNetwk = TraceAndSnowService.getService().findOpenTicketByTitle("FIND_NETWK_PPM", (StringUtils.isBlank(vlan)?rackId:vlan) + " - all servers on switch unreachable");
    		if(openNetwk!=null && openNetwk.getResult()!=null && openNetwk.getResult().size()>0){
    			for(Entity ticket : openNetwk.getResult()){
    				String id = ticket.get(StateConstants.TICKET_ID);
    				if(StringUtils.isNotBlank(id)){
    					TraceAndSnowService.getService().closeNetworkTicket(id, "closed as "+assetId+" marked healthy", false);
    		    		this.changeJobData(JobStatusEnum.EXECUTING,
    		    				id+ " closed as "+assetId+" marked healthy");

    				}
    			}
        	}
    		String title = ("blade".equalsIgnoreCase(stype)?"Reseat":"Hard power cycle")+" server and gather some additional observations | "+rackId+" "+assetId;
    		EntityResult openSites = TraceAndSnowService.getService().findOpenTicketByTitle("FIND_SITES", title);
    		if(openSites!=null && openSites.getResult()!=null && openSites.getResult().size()>0){
    			for(Entity ticket : openSites.getResult()){
    				String id = ticket.get(StateConstants.TICKET_ID);
    				if(StringUtils.isNotBlank(id)){
    					TraceAndSnowService.getService().closeSitesTicket(id, "closed as "+assetId+" marked healthy");
    					this.changeJobData(JobStatusEnum.EXECUTING,
    		    				id+ " closed as "+assetId+" marked healthy");
    				}
    			}
        	}
    		
    		
    	}catch(Exception e){
    		this.changeJobData(JobStatusEnum.EXECUTING,
	                "Exception occured when closeAllPendingTickets: "+e.getMessage());
    	}    	
    }

    private void updateVendorValidationPendingOn(String pendingOn) {
		JSONObject input = getJsonInput();
		String initialPendingOn = input.containsKey(JobConstants.VENDOR_VALIDATION_INITIAL_PENDING_ON)
				? StringUtils.trim(input.getString(JobConstants.VENDOR_VALIDATION_INITIAL_PENDING_ON)) : null;
		String ticketId = input.containsKey(JobConstants.VENDOR_VALIDATION_TICKET_ID)
				? input.getString(JobConstants.VENDOR_VALIDATION_TICKET_ID) : null;
		if (!StringUtils.startsWithIgnoreCase(initialPendingOn, "L1") || StringUtils.isBlank(ticketId)) {
			return;
		}
		try {
			String updateId = TraceAndSnowService.getService().updateTicket(ticketId, pendingOn,
					"Vendor Validation changed pending on from " + initialPendingOn + " to " + pendingOn);
			if (StringUtils.isBlank(updateId)) {
				LOG.ERROR(this, "Failed to set Vendor Validation ticket " + ticketId + " pending on to " + pendingOn
						+ ": update returned no transaction ID");
				changeJobData(JobStatusEnum.EXECUTING,
						"Failed to change Vendor Validation ticket " + ticketId + " pending on to " + pendingOn);
				return;
			}
			changeJobData(JobStatusEnum.EXECUTING,
					"Changed Vendor Validation ticket " + ticketId + " pending on to " + pendingOn
							+ " with transaction ID " + updateId);
		} catch (Exception e) {
			LOG.ERROR(this, e, "Failed to set Vendor Validation ticket " + ticketId + " pending on to " + pendingOn);
			changeJobData(JobStatusEnum.EXECUTING,
					"Failed to change Vendor Validation ticket " + ticketId + " pending on to " + pendingOn);
		}
	}
    
        /*
    ** FixAsset State Machine
    */
    public interface FixAssetAPI extends JobStage {
        // Process the task
        void process(FixAssetContext hctx) throws Exception;
    }

    public enum Stage implements FixAssetAPI { //NOSONAR
        INITIAL(10) {
            public void process(FixAssetContext hctx) throws Exception {
            	JSONObject input = hctx.getJsonInput();
            	String assetid = input.getString(JobConstants.TARGETS);            	
				hctx.updateVendorValidationPendingOn("L1-Validation");
				hctx.ensureSddzDualWriteFlag(assetid);
				hctx.propagateSddzDualWriteFlagToTaskResults();
            	try {
            		String sql = String.format("insert into reparo_asset_job_latest (asset_id, job_name, job_id, job_status) values ('%s','%s','%s','%s') ON DUPLICATE KEY UPDATE job_id='%s', job_status='%s', create_time=now(),ticket_id=null", assetid, "FixAssetJob",hctx.getJobId().toString(),"EXECUTING",hctx.getJobId().toString(),"EXECUTING");
            		int c = DBAccess.updateNewDB2(sql);            		
            		LOG.INFO(this, "faj logging "+assetid+">>>success "+c+" "+sql);
            	}catch(Exception e) {
            		LOG.ERROR(this, e, "faj logging "+assetid+">>>fail");
            	}
            	Entity asset = null;
        	    try {
        	        String rackid = StateServer.getInstance().getRack(assetid,SOURCE.CMS);
        	        EntityResult result = StateServer.getInstance().asset(rackid, 
        	            assetid, StateServer.SOURCE.DEFAULT);
        	        asset = result.getSingle();
        	        if(asset!=null && StringUtils.isBlank(rackid) && StringUtils.equalsIgnoreCase("DISPOSED",asset.get(StateConstants.ASSETSTATUS))){
        	        	JSONObject jsonResult = hctx.getJsonResult();
        	        	jsonResult.put(JobConstants.REASON, "asset has no rackid and assetStatus is 'DISPOSED'");
                        hctx.setResult(jsonResult);	
        	        	hctx.changeJobData(JobStatusEnum.EXECUTING, "Asset "+assetid+" has no rackid and assetStatus is 'DISPOSED'. Fail the job.");
            			hctx.setCurrentStage(Stage.ERROR);
            			return;
        	        }
        	        String blackList = PaasContext.getProperty("job.PowerManagementShark.racks.blacklist"); 
	        		try {
	    				String sql = "select value as targets from reparo_properties where name = 'job.PowerManagementShark.racks.blacklist'";
	    				List<PSUBlackList> list = DBAccess.queryNewDB(PSUBlackList.class, sql);
	    				if(list!=null && list.size()>0){
	    					for(PSUBlackList ls: list){
	    						String v = ls.getTargets();
	    						if(StringUtils.isNotBlank(v)) {
	    							blackList = v;
	    							LOG.INFO(this, "reparo_properties value get for job.PowerManagementShark.racks.blacklist>>>"+v);
	    							break;
	    						}
	    					}
	    				}
	    			} catch (Exception ignore) {}
        	        
        	        if (asset!=null && StringUtils.isNotBlank(rackid) && blackList.contains(rackid)) {
        	        	hctx.changeJobData(JobStatusEnum.EXECUTING, "Asset rack "+rackid+" is in job.PowerManagementShark.racks.blacklist. Skip diagnose steps.");
        	        	hctx.setDoneAction(DoneAction.Healthy);
         				hctx.setCurrentStage(Stage.DONE);
            			return;
					}
        	        
        	        Assets.assetExtensions(IndexManager.getInstance().getMaster(), asset);
        	        if(StateServerUtil.hasVMs(asset)){
        	        	JSONObject jsonResult = hctx.getJsonResult();
                		jsonResult.put(JobConstants.HAS_VMS, true);
                		hctx.setResult(jsonResult);        	        	
            	    }
        	    }catch(Exception e) {
        	        LOG.ERROR(this, e, "Error happens during fetch asset entity");
        	    }
        	    
        	    
            	LCMState marked = null;
                if(input.containsKey(JobConstants.MARK_STATUS) && LCMState.parse(input.getString(JobConstants.MARK_STATUS))!=LCMState.Unknown) {
                	LCMState targetStatus = LCMState.parse(input.getString(JobConstants.MARK_STATUS));
                	LCMState stateOld = LifeCycleManager.loadState(assetid);
                	if (LCMState.Error == targetStatus){                		
                		if(hctx.hasVMOnHV()){
                			hctx.changeJobData(JobStatusEnum.EXECUTING, "Input Error: Can't mark status to Error on an asset "+assetid+" that has VM on it");
                			hctx.setCurrentStage(Stage.ERROR);
                			return;
                		}
                	}
                	
                	if(LCMState.Repaired == targetStatus && LCMState.InRepair != stateOld && LCMState.Repaired != stateOld){
                		marked = LCMState.Repaired;
                	}else{
                		MarkLCMStatusTask task = new MarkLCMStatusTask();
	                    if(task.execute(hctx, targetStatus)) {
	                        if(hctx.isDone()) {
	                            hctx.setCurrentStage(Stage.ERROR);
	                            return;
	                        }else{
	                        	marked = LCMState.parse(input.getString(JobConstants.MARK_STATUS));
	                        	if(LCMState.Error.equals(marked)){
	                            	try {
	                            		StateUpdate.setHealthstatus(assetid,StateServerUtil.HEALTHSTATUS.Maintenance.toString(), hctx.getJobStateData().getOwner(), "sync with lcm status, which is marked error from api parameter");
	                            		try {
	                            			if (hctx.needSddzDualWrite()) {
	                            				StateUpdate.sddzSetHealthstatus(assetid, StateServerUtil.HEALTHSTATUS.Maintenance.toString(), hctx.getJobStateData().getOwner(), "sync with lcm status, which is marked error from api parameter");
	                            				hctx.changeJobData(JobStatusEnum.EXECUTING, "sddz set health status to Maintenance as lcm status marked as Error on this asset");
	                            			}
	                            		} catch (Exception e) {
	                            			String errMsg = "sddz Exception occured while setting health status to Maintenance";
	                            			hctx.changeJobData(JobStatusEnum.EXECUTING, errMsg);
	                            			LOG.ERROR(this, errMsg + " " + e.getMessage());
	                            		}
	                            		hctx.changeJobData(JobStatusEnum.EXECUTING, "set health status to Maintenance as lcm status marked as Error on this asset");
	                            		Entity nodeServer = StateServer.getInstance().nodeServerLogicalOnAsset(assetid,
	                                            StateServer.SOURCE.DEFAULT).getFirst();	                            		
	                            		if(null != nodeServer){
	                            			StateUpdate.setAdminstatus(nodeServer.getName(), AdminStatus.SACHECK.toString(), hctx.getJobStateData().getOwner(), "sync with lcm status which is marked error from api parameter");
	                            			try {
	                            				if (hctx.needSddzDualWrite()) {
	                            					StateUpdate.sddzSetAdminstatus(nodeServer.getName(), AdminStatus.SACHECK.toString(), hctx.getJobStateData().getOwner(), "sync with lcm status which is marked error from api parameter");
	                            					hctx.changeJobData(JobStatusEnum.EXECUTING, "sddz set admin status to SACHECK as lcm status marked as Error on this asset");
	                            				}
	                            			} catch (Exception e) {
	                            				String errMsg = "sddz Exception occured while setting admin status to SACHECK";
	                            				hctx.changeJobData(JobStatusEnum.EXECUTING, errMsg);
	                            				LOG.ERROR(this, errMsg + " " + e.getMessage());
	                            			}
	                            			hctx.changeJobData(JobStatusEnum.EXECUTING, "set admin status to SACHECK as lcm status marked as Error on this asset");
	                            		}
	                    			} catch (Exception e) {
	                    				LOG.ERROR(this, String.format("healthstatus %s or admin status %s written failed",StateServerUtil.HEALTHSTATUS.Maintenance.toString(), AdminStatus.SACHECK.toString()));
	                    			}
	                            }
	                        }
	                    }
                	}
            	
                }
                String health = StateUpdate.getHealth(assetid);
            	if(StringUtils.isNotBlank(health)){
            		JSONObject jsonResult = hctx.getJsonResult();
            		jsonResult.put(JobConstants.FAULT_STRING, health);
            		hctx.setResult(jsonResult);
            	}
                InitialTask task = new InitialTask();
                if (task.execute(hctx)) {
                    
                    long lastTicketIndex = IndexManager.getInstance().getIndex(IndexManager.getInstance().getMaster(), IndexManager.TICKETS_INDEX).getIndexTime();
                    Date now = new Date();
                    long different = now.getTime() - lastTicketIndex;
                    long timeout = PaasContext.getLongProperty("trace.validate.timeout", 7200);
                    if(different > timeout * 1000 && !PaasContext.isDev()) {
                        hctx.changeJobData(JobStatusEnum.EXECUTING,
                                "Last ticket index time is " + lastTicketIndex + ". SNOW service may have issue or TicketsSharkJob blocked. Fail the job");
                        hctx.setCurrentStage(Stage.ERROR);
                        JSONObject jsonResult = hctx.getJsonResult();
        	        	jsonResult.put(JobConstants.REASON, "SNOW service may have issue");
                        hctx.setResult(jsonResult);	
                        return;
                    }
                    
                    if (!hctx.isDone()) {
                    	//NoAsset, NoManaged, New, Registered, DownGraded, Down, Error,
                    	//InRepair, Repaired, Unknown;
                    	
                    	LifeCycleManager.getInstance().setJobContext(hctx, marked, reparoAdminUserID.equalsIgnoreCase(hctx.getJobStateData().getOwner()));                        
                    	LCMState state = hctx.getLCMStatus();
                    	
                    	JSONObject jsonInput = hctx.getJsonInput();
                    	String rr = jsonInput.containsKey(JobConstants.RESERVED_RESOURCE)?jsonInput.getString(JobConstants.RESERVED_RESOURCE):null;
                        if(StringUtils.equalsIgnoreCase(rr, "RR-EVAL")) {
                        	if(LCMState.Repaired == state || LCMState.InRepair == state) {
                        		hctx.changeJobData(JobStatusEnum.EXECUTING,
                                        "open breakfix ticket detected, not blocking job on RR-EVAL server");                        		
                        	}else {
                        		hctx.changeJobData(JobStatusEnum.EXECUTING,
	                                    "Job blocked as asset is RR-EVAL and no open breakfix ticket found. Per HWE RR-EVAL servers should not be rebooted or breakfix tickets opened by automation. Please manually open a breakfix ticket to run this job.");
	                            hctx.setCurrentStage(Stage.ERROR);
	                            return;
                        	}
                        }
                    	
    	                try{
    	                	String updateStatus = "true";
    	                	updateStatus = input.getString(JobConstants.UPDATE_STATUS);
    	                	if("false".equalsIgnoreCase(updateStatus) && LCMState.InRepair == state){
        	                	state = LCMState.Repaired;
        	                }
    	                }catch(Exception ignore){}
    	                
    	                
                    	boolean upgradefwonly = jsonInput.containsKey(JobConstants.UPGRADE_FW_ONLY)
        			            && jsonInput.getBoolean(JobConstants.UPGRADE_FW_ONLY);
                    	if(upgradefwonly){
                    		 hctx.changeJobData(JobStatusEnum.EXECUTING,
                                     "Running in only upgrade firmware mode.");
                    	}
    	                
                    	if (LCMState.Repaired == state) {

                    	    List<Entity> tickets = LifeCycleManager.getInstance().getTicketsFromTraceOrSnow(assetid);
                    	    boolean liveBreakfixOpen = false;
                    	    if (tickets != null && tickets.size() > 0) {

                             LOG.INFO(this, String.format("%d trace tickets found for %s",tickets.size(), assetid));
                    	        for (Entity ticket : tickets) {// already sorted by date desc
                    	            if (ticket == null) {
                    	                continue;
                    	            }
                    	            boolean resolved = "TRUE".equalsIgnoreCase(ticket.get("resolved"));
                    	            if (resolved) {
                    	                continue;
                    	            }
                    	            if (!(BuildTickets.TYPE_LIVEBREAKFIX.equalsIgnoreCase(ticket.get("type")) || BuildTickets.TYPE_LIVEBREAKFIX.equalsIgnoreCase(ticket.get("tickettype")))) {
                    	                continue;
                    	            }
                    	            LOG.INFO(this, String.format("find live break fix ticket for %s", assetid));
                    	            liveBreakfixOpen = true;
                    	        }
                    	    }

//                    	    int vmcount = 0;
//                    	    try {
//                    	        if (hctx.hasNodeServer()) {
//                    	            List<Entity> virtualMachines = StateServer.getInstance()
//                    	                    .virtualMachinesOnServer(input.getString(JobConstants.NODE_SERVER),
//                    	                            StateServer.SOURCE.DEFAULT)
//                    	                    .getResult();
//                    	            if (virtualMachines != null) {
//                    	                vmcount = virtualMachines.size();
//                    	                LOG.INFO(this, String.format("there are %d vm on %s", vmcount, assetid));
//                    	            }
//                    	        }
//                    	    } catch (Exception ignore) {
//                    	    }

                    	    if (liveBreakfixOpen) {
                    	            hctx.changeJobData(JobStatusEnum.EXECUTING,
                    	                    "LCM status not in 'InRepair' or liveBreakfix detected. Run this job in preserve data mode when mark 'Repaired'.");
                    	            JSONObject jsonResult = hctx.getJsonResult();
                    	            jsonResult.put(JobConstants.PRESERVE_DATA, true);
                    	            hctx.setResult(jsonResult);
                    	    }
                    	    
                    	    boolean runHW = hctx.isHWValidationEnabled();
                    	    JSONObject jsonResult = hctx.getJsonResult();
                            jsonResult.put(JobConstants.RUN_HWVALIDATION, runHW);
                            hctx.setResult(jsonResult);
                    	}else if(LCMState.Down == state || LCMState.DownGraded == state){
                    		hctx.changeJobData(JobStatusEnum.EXECUTING,
            	                    "LCM status in 'Down' or 'DownGraded' detected. Run this job in preserve data mode.");
            	            JSONObject jsonResult = hctx.getJsonResult();
            	            jsonResult.put(JobConstants.PRESERVE_DATA, true);
            	            hctx.setResult(jsonResult);
                    	}
                    	
                        
                        //record mapping state
                        
                        JSONObject jsonResult = hctx.getJsonResult();
                        JSONObject details = new JSONObject();
                        details.put(JobConstants.STAGE_INITIAL, "initial fix asset job");                        
                        jsonResult.put(JobConstants.FIXASSET_OPERATION, JobConstants.FIXASSETJOB);
                        jsonResult.put(JobConstants.FIXASSET_OPERATION_DETAILS,details);
                        hctx.setResult(jsonResult);
                        
                        String tfUsers = "rmcelroy,rchatterjee";
                        if("Warm Cache".equalsIgnoreCase(asset.get(StateConstants.COMPUTETYPE)) && ("seedetail".equalsIgnoreCase(asset.get(StateConstants.HEALTHSTATUS)) || "techrefresh".equalsIgnoreCase(asset.get(StateConstants.CAPACITY_SUBSTATE))) 
                        		&& LCMState.NoManaged == state && StringUtils.containsIgnoreCase(tfUsers, hctx.getJobStateData().getOwner())) {
                        	state = LCMState.Registered;
                        	jsonResult.put(JobConstants.LCM_STATUS, state.toString());
                    		hctx.setResult(jsonResult);
                    		hctx.changeJobData(JobStatusEnum.EXECUTING,
                    				"LCM state flip for this user to:'" + state.toString() + "'");
                        }

                 		switch(state){
                 			case DownGraded: 
                 			case Down: 
                 			case Error: 
                 			case Repaired:  
                 			case Registered:
                 				
                 				if(LCMState.Repaired==state && reparoAdminUserID.equalsIgnoreCase(hctx.getJobStateData().getOwner())){
                 					Entity ticket = LifeCycleManager.getInstance().checkBreakfixTicket(assetid, false);
	                    		    if(ticket != null) {
	                    		    	String pending_status = ticket.get("pending_on");
	                    		    	if((StringUtils.containsIgnoreCase(pending_status, "VENDOR") && !StringUtils.containsIgnoreCase(pending_status, "Failed Healthy") && !StringUtils.containsIgnoreCase(pending_status, "Done")) || (StringUtils.containsIgnoreCase(pending_status, "L1") && !StringUtils.containsIgnoreCase(pending_status, "Failed Healthy") && !StringUtils.containsIgnoreCase(pending_status, "Done"))){ 
		                    		    	String msg = "asset has a ticket still pending on VENDOR/L1, only MRVH allowd to run.";
			                 				hctx.changeJobData(JobStatusEnum.EXECUTING, msg);
			                 				hctx.setCurrentStage(Stage.ERROR);
			                 				break;
	                    		    	}
	                    		    	
	                    		    	String wfinc_category = ticket.get("wfinc_category");
	                    		    	if(StringUtils.isNotBlank(wfinc_category)) {
	                    		    		jsonResult.put(JobConstants.WFINC_CATEGORY, wfinc_category);
	                                        hctx.setResult(jsonResult);
	                    		    	}
	                    		    	String disable_automation = ticket.get("disable_automation");
	                    		    	if("Performance Validation".equalsIgnoreCase(pending_status) || "EXTENDED BURN-IN".equalsIgnoreCase(pending_status) || "Test Ticket".equalsIgnoreCase(wfinc_category)){
	                    		    		String msg = "asset has a ticket pending on "+pending_status+" or cateory is "+wfinc_category+", only MRVH allowed to run.";
	                         				hctx.changeJobData(JobStatusEnum.EXECUTING, msg);
	                         				hctx.setCurrentStage(Stage.ERROR);
	                         				break;
	                    		    	}else if(StringUtils.equalsIgnoreCase(disable_automation, "true")){
	                    		    		String msg = "asset has a ticket marked disable_automation=true, only MRVH allowed to run.";
	                         				hctx.changeJobData(JobStatusEnum.EXECUTING, msg);
	                         				hctx.setCurrentStage(Stage.ERROR);	                         				
	                         				jsonResult.put(JobConstants.UPDATE_STATUS,"false");
	                         				jsonResult.put(JobConstants.REASON, "asset has a ticket marked disable_automation=true");
	                                        hctx.setResult(jsonResult);	                         				
	                         				break;
	                    		    	}
	                    		    }
                 					
                 				}
                 				
                 				if(LCMState.Repaired==state && !reparoAdminUserID.equalsIgnoreCase(hctx.getJobStateData().getOwner())){
	                 				Entity ticket = LifeCycleManager.getInstance().checkBreakfixTicket(assetid, false);
	                    		    if(ticket != null) {
	                    		    	String ticketId = ticket.get(StateConstants.TICKET_ID);
	                    		    	//String resolution = ticket.get("resolution");
	                    		    	String pending_status = ticket.get("pending_on");
	                    		    	String updateTicket = "true";
	                	                try{
	                	                	updateTicket = input.getString(JobConstants.UPDATE_STATUS);
	                	                }catch(Exception ignore){}
	                    		    	if(!(StringUtils.containsIgnoreCase(pending_status, "VENDOR") && !StringUtils.containsIgnoreCase(pending_status, "Failed Healthy") && !StringUtils.containsIgnoreCase(pending_status, "Done")) && 
	                    		    			!(StringUtils.containsIgnoreCase(pending_status, "L1") && !StringUtils.containsIgnoreCase(pending_status, "Failed Healthy") && !StringUtils.containsIgnoreCase(pending_status, "Done")) 
	                    		    					&& (!StringUtils.containsIgnoreCase(pending_status, "DISPATCH") || (hctx instanceof HealthyAssetContext)) && "true".equals(updateTicket)){
		                    		    	TraceAndSnowService.getService().updateTicket(ticketId, "In Validation", "Start to validate asset");
			                                hctx.changeJobData(JobStatusEnum.EXECUTING,
			                                                "Change pending on state for ticket " + ticketId + " to In Validation");
	                    		    	}
	                    		    	hctx.changeJobData(JobStatusEnum.EXECUTING,
	                                            "Find related open ticket "+ticketId+" for asset "+ assetid+".");
	
	                    		    
	                    		    }else {	                    		    	
	                    		        hctx.changeJobData(JobStatusEnum.EXECUTING,
	                                            "Could not find related open ticket for asset "+ assetid+".");
	                                    
	                    		    }
                 				}
                    		    
                 				if(LCMState.Repaired==state){
                 					boolean pendingVendorDone = false;
                 					Entity ticket = LifeCycleManager.getInstance().checkBreakfixTicket(assetid, false);
	                    		    if(ticket != null && ( StringUtils.equalsIgnoreCase("VENDOR DONE", ticket.get("pending_on")) || StringUtils.equalsIgnoreCase("L1 DONE", ticket.get("pending_on")) ) ) {
	                    		    	pendingVendorDone = true;
	                    		    }
	                    		    String needClearSel = "true";
	                                try{
	                                	needClearSel = input.getString(JobConstants.UPDATE_STATUS);
	                                }catch(Exception ignore){}
	                                
	                                if(input.containsKey(JobConstants.MARK_STATUS) && LCMState.parse(input.getString(JobConstants.MARK_STATUS))==LCMState.Repaired) {
	                                	needClearSel = "true";
	                                }
	                    		    if(!"false".equalsIgnoreCase(needClearSel) && (!reparoAdminUserID.equalsIgnoreCase(hctx.getJobStateData().getOwner()) || (reparoAdminUserID.equalsIgnoreCase(hctx.getJobStateData().getOwner()) && pendingVendorDone))){	
	                    		    	
	                 					try{
	                 						try{
	                 							try{
		                 							SELCollector selCollector = new SELCollector();
		                 		            		String selTime = selCollector.collector(assetid, null, null);
		                 		            		if(StringUtils.isNotBlank(selTime)) {
		                 		            			jsonResult.put(JobConstants.SELTIME, selTime);
		                		                    	hctx.setResult(jsonResult);	
			                 		            		hctx.changeJobData(JobStatusEnum.EXECUTING,
	    	    	                                            "SEL time get is "+ selTime+".");
	                 								}
		                 		    				MongoStorageManager mongoStorageManager = new MongoStorageManager();
		                 		    				Entity assetSelEntity = mongoStorageManager.getFromCache(assetid, null);
		                 		    				List<Entity> selEntities = new ArrayList<>(0);
		                 		    				if(null != assetSelEntity){
		                 		    					selEntities = Arrays.asList(assetSelEntity);
		                 		    				}
		                 							if(selEntities!=null && selEntities.size()>0){
		                 								SelMetric e = (SelMetric)selEntities.get(0);
		                 								String items = e.getSelItems();
		                 								if(StringUtils.isNotBlank(items)){
		                 									JsonParser jParser = new JsonParser();
		                 									JsonArray selList = jParser.parse(items).getAsJsonArray();
		                 									if(selList!=null && selList.size()>0){
		                 										Date lastRepairTime = AssetLifeManager.getInstance().getLatestRepairedDate(assetid);
		                 										Calendar cal = Calendar.getInstance();
		                 										cal.add(Calendar.MONTH, -3);								
		                 										if(lastRepairTime==null || lastRepairTime.before(cal.getTime())){
		                 											lastRepairTime = cal.getTime();
		                 										}
		                 										hctx.changeJobData(JobStatusEnum.EXECUTING,
		        	    	                                            "Last repaired time of this asset is "+ lastRepairTime+".");
		                 										String timebarBegin = AssetHWFaultsDAO.instance().getAssetSelTimeBar(assetid);
		                 										AssetHWFaultsDAO.instance().updateAssetSelFaults(assetid, selList, lastRepairTime, false, null, false);  
		                 										String timebarEnd = AssetHWFaultsDAO.instance().getAssetSelTimeBar(assetid);
		                 										hctx.changeJobData(JobStatusEnum.EXECUTING,
		        	    	                                            "Sel log time bar begin with"+ timebarBegin+". And end with "+timebarEnd+"(last entry).");

		                 									}					 
		                 								}
		                 							}
	                 							}catch(Exception ignore){}
	                 							AssetHWFaultsDAO.instance().closeFault(assetid, null, hctx.getJobStateData().getOwner(), false);
	                 							hctx.changeJobData(JobStatusEnum.EXECUTING,
	    	                                            "Closed existing open errors in ahwdb for asset "+ assetid+".");
	                 							try {
		                 							String mfg = jsonInput.containsKey(JobConstants.MANUFACTURER)?jsonInput.getString(JobConstants.MANUFACTURER):null;
		                 				            String mac = jsonInput.containsKey(JobConstants.MAC)?jsonInput.getString(JobConstants.MAC):null;
		                 				            String ethmac = jsonInput.containsKey(JobConstants.ETHMAC)?jsonInput.getString(JobConstants.ETHMAC):null;
		                 				            String bmcip = jsonInput.containsKey(JobConstants.BMC_IP)?jsonInput.getString(JobConstants.BMC_IP):null;
		                 			    			String rackid = StateServer.getInstance().getRack(assetid,SOURCE.CMS);
		                 				            BMC bmc = new BMC(rackid, assetid, mfg, mac, ethmac, null, bmcip, null);
		                 							bmc.bmcSelCleanup();
		                 							hctx.changeJobData(JobStatusEnum.EXECUTING,
		    	                                            "Cleared existing sel logs in lom for asset "+ assetid+".");
	                 							}catch(Exception e) {
	                 								hctx.changeJobData(JobStatusEnum.EXECUTING,
		    	                                            "Failed to clean up existing sel logs in lom for asset "+ assetid+">>>"+e.getMessage());
	                 							}
	                 							
	                 						}catch(Exception ignore){}
	                 						
	                 						JSONObject userData = StateServer.getInstance().getReparoUserData(assetid);
	                                        if (userData != null) {                                        	                                        
	                                            userData.put("latest_burnin", null);
	                                            StateUpdate.setReparoUserData(assetid, userData, hctx.getJobStateData().getOwner(), "clear latest burnin data after breakfix");
	                                            try {
	                                            	if (hctx.needSddzDualWrite()) {
	                                            		StateUpdate.sddzSetReparoUserData(assetid, userData, hctx.getJobStateData().getOwner(), "clear latest burnin data after breakfix");
	                                            		hctx.changeJobData(JobStatusEnum.EXECUTING, "sddz Cleared last burnin test result for asset " + assetid + ".");
	                                            	}
	                                            } catch (Exception e) {
	                                            	String errMsg = "sddz Exception occured while clearing latest burnin data";
	                                            	hctx.changeJobData(JobStatusEnum.EXECUTING, errMsg);
	                                            	LOG.ERROR(this, errMsg + " " + e.getMessage());
	                                            }
	                                            hctx.changeJobData(JobStatusEnum.EXECUTING,
	    	                                            "Cleared last burnin test result for asset "+ assetid+".");
	                                        }                                        
	                 					}catch(Exception ignore){}
	                    		    }                 					
                 				}
                 				
                 				hctx.setCurrentStage(Stage.FIX_LOM);
                 				break;


                 			
                 			case Good:
                 				//give message asset already in healthy status and done
                 				String msg = "asset already in healthy status and done";
                 				hctx.changeJobData(JobStatusEnum.EXECUTING, msg);
                 				hctx.setDoneAction(DoneAction.Healthy);
                 				hctx.setCurrentStage(Stage.DONE);
                 				break;
                 			case NoAsset:
                 			case NoManaged:
                 			case New:    
                 			case InRepair:
                 			case Unknown:                 				
                 			default:
                 				//give message asset not in a correct state for transition and error
                 				jsonResult.put(JobConstants.REASON, "asset not in a correct lcm status");
		                    	hctx.setResult(jsonResult);	 
                 				msg = "asset not in a correct lcm status("+state+") to trigger this job. if it's in repair, please mark status repaired and trigger this job when breakfix done(usually breakfix engineer will do this).";
                 				hctx.changeJobData(JobStatusEnum.EXECUTING, msg);
                 				hctx.setCurrentStage(Stage.ERROR);
                 				break;
                 				
                 		}
                    }
                } else {
                    hctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                Entity e = InitialTask.describe();
                return e;
            }
        },
        POWERON(12) {
            public void process(FixAssetContext hctx) throws Exception {
                POWERSTATUS powerstatus = POWERSTATUS.UNKNOWN;
                try {
                    PowerStatusTask status = new PowerStatusTask();
                    powerstatus = status.execute(hctx);
                    final JSONObject jsonResult = hctx.getJsonResult();
                    jsonResult.put(JobConstants.INIT_POWER_STATUS, powerstatus.toString());
                    hctx.setResult(jsonResult);
                } catch (Exception e) {
                    LOG.ERROR(this, e, "Error happens during get asset power status");
                }
                
                if (!POWERSTATUS.ON.equals(powerstatus)) {
                    PoweronTask task = new PoweronTask();
                    if (task.execute(hctx)) {
                        if (!hctx.isDone()) {
                        	hctx.changeJobData(JobStatusEnum.EXECUTING, "asset power on verified.");
							hctx.setRaidFactoryDefaultsBeforePxeBoot();
                        	hctx.changeJobData(JobStatusEnum.EXECUTING, "start pxeboot.");
                            hctx.delayJob(PaasContext.getIntProperty("job.restart.delay", 5));
                            hctx.setCurrentStage(Stage.PXE_RESET);
                        }
                    } else {
                       
                		JSONObject jsonResult = hctx.getJsonResult();
                		jsonResult.put(JobConstants.POWER_ON_RESULT, false);
                		jsonResult.put(JobConstants.FAIL_STAGE,"4. Powered ON");
                		hctx.setResult(jsonResult);
                		hctx.changeJobData(JobStatusEnum.EXECUTING, "Asset power on failed. Skip following tests.");
                		
                		LCMState initialLCMState = hctx.getLCMStatus();
                		
                		           		
                    	if(LCMState.Error.equals(initialLCMState) && hctx.hasVMOnHV()){
                    		jsonResult.put(JobConstants.FAULTYMIGRATE_SKIP_OFFBOARD, true);
                			jsonResult.put(JobConstants.FAULTYMIGRATE_CHECK, true);
                			hctx.setResult(jsonResult);
                			hctx.setCurrentStage(Stage.TRIGGER_MIGRATE);
                    		return;
                    	}else{
                    		hctx.setCurrentStage(Stage.VALIDATE_DIAGNOSTIC);
                    		return;
                    	}
                		
                    }
                } else {
					hctx.setRaidFactoryDefaultsBeforePxeBoot();
                	hctx.changeJobData(JobStatusEnum.EXECUTING, "start pxeboot.");
                    hctx.setCurrentStage(Stage.PXE_RESET);
                }
            }
            public Entity describe() {
                Entity e = PoweronTask.describe();
                DescribeUtils.noteDelay(e, PaasContext.getIntProperty("job.restart.delay", 300));
                return e;
            }
        },
         FIX_LOM(15){
			@Override
			public void process(FixAssetContext hctx) throws Exception {
				
				final JSONObject jsonInput = hctx.getJsonInput();
				JSONObject jsonResult = hctx.getJsonResult();
				String mfg = jsonInput.containsKey(JobConstants.MANUFACTURER)?jsonInput.getString(JobConstants.MANUFACTURER):null;
	            String mac = jsonInput.containsKey(JobConstants.MAC)?jsonInput.getString(JobConstants.MAC):null;
	            String ethmac = jsonInput.containsKey(JobConstants.ETHMAC)?jsonInput.getString(JobConstants.ETHMAC):null;
	            String bmcip = jsonInput.containsKey(JobConstants.BMC_IP)?jsonInput.getString(JobConstants.BMC_IP):null;
	            String assetid = jsonInput.getString(JobConstants.TARGETS);
	            String serial_num = jsonInput.getString(JobConstants.SERIAL_NUM);
    			String rackid = StateServer.getInstance().getRack(assetid,SOURCE.CMS);
	            BMC lomdetails = new BMC(rackid, assetid, mfg, mac, ethmac, null, bmcip, null);
	            String sku = jsonInput.containsKey(JobConstants.SKU) ? jsonInput.getString(JobConstants.SKU) : "";
	            FixAssetContext.resetBmcIfSkuMatch(hctx, lomdetails, sku);
				String ospIP = lomdetails.getOSPIP();
				String lomIP = lomdetails.getLOMIP();
	            if ((ospIP!=null && ospIP.equals("")) || StringUtils.isBlank(lomIP)) {
	            	if(hctx.fixDhcpIP(hctx, lomIP, assetid, mac, ethmac, lomdetails)){
	            		return;
	            	}else if(CreateLomNodeTask.LomNodeCreation.bmcResetToRegainLomIp(lomdetails, true)){
	            		FixNodeLomTask task = new FixNodeLomTask();
        				if(task.execute(hctx)){				
    						hctx.setCurrentStage(Stage.VALID_FIX_LOM);
    						hctx.changeJobData(JobStatusEnum.EXECUTING, "bmc reset through node os succeed. kick off fixlom job succeed.");
    						return;
    					}else{
    						hctx.changeJobData(JobStatusEnum.EXECUTING, "bmc reset through node os succeed. kick off fixlom job failed.");    						
    					}
	            	}
	            	
	            	hctx.changeJobData(JobStatusEnum.EXECUTING, "Can't get valide lom IP from DHCP to run fixlom.");
	            	jsonResult.put(JobConstants.NO_LOM_IP, true);	
	            	jsonResult.put(JobConstants.FAIL_STAGE,"1. Lom Pingable/Reachable");
	            	
	            	String dhcpIssue = lomdetails.detectDHCPIssue();
	            	jsonResult.put(JobConstants.LOM_DHCP_ISSUE, dhcpIssue);
	            	
	    			hctx.setResult(jsonResult);
	    			
	    			
	    			
	    			LCMState initialLCMState = hctx.getLCMStatus();
            		
                	if(LCMState.Error.equals(initialLCMState) && hctx.hasVMOnHV()){
                		jsonResult.put(JobConstants.FAULTYMIGRATE_SKIP_OFFBOARD, true);
            			jsonResult.put(JobConstants.FAULTYMIGRATE_CHECK, true);
            			hctx.setResult(jsonResult);
            			hctx.setCurrentStage(Stage.TRIGGER_MIGRATE);
                		return;
                	}else{
                		hctx.setCurrentStage(Stage.VALIDATE_DIAGNOSTIC);
                		return;
                	}
                	
	            }else if(!NetworkUtil.ping(lomIP, 3)){
	            	boolean lomIPFound = false;
	            	if(NetworkUtil.ping(lomdetails.getAltLOMIP(), 1)){
	            		lomdetails.setLomIp(lomdetails.getAltLOMIP());
        				hctx.changeJobData(JobStatusEnum.EXECUTING, "dhcp ip "+lomIP+" is not pingable but lom ip "+lomdetails.getAltLOMIP()+" is pingable. try with it.");
        				
        				String command = "fru print 0 |grep -m 1 \"Product Serial\"";
	                	if(StringUtils.equalsIgnoreCase(mfg, "QCT") || StringUtils.equalsIgnoreCase(mfg, "SUN")) {
	                		command = "fru print |grep -m 1 \"Product Serial\"";
	                	}
        				String response = lomdetails.exeCommonIPMICommand(command, 15, 2);
        				int end = response.indexOf("\n")>-1?response.indexOf("\n"):response.length();        				
            			if(StringUtils.isNotBlank(response) && response.indexOf(":")>0 && response.indexOf(":")<end-1){
            				String serial = response.substring(response.indexOf(":")+1, end).trim();
            				if(StringUtils.isNotBlank(serial) && serial.equalsIgnoreCase(serial_num)){
            					jsonResult.put(StateConstants.NEW_LOM_IP, lomdetails.getAltLOMIP());
                				hctx.setResult(jsonResult);
                				lomIPFound = true;
            				}else{
                				hctx.changeJobData(JobStatusEnum.EXECUTING, "serial mismatch with lom ip "+lomdetails.getAltLOMIP()+"detected.");
            					lomdetails.setLomIp(lomIP);
            				}
            			}else{
            				hctx.changeJobData(JobStatusEnum.EXECUTING, "lom operation failed with ip "+lomdetails.getAltLOMIP()+".");
            				lomdetails.setLomIp(lomIP);
            			}
	            	}
	            	if(!lomIPFound){
		            	if(hctx.fixDhcpIP(hctx, lomIP, assetid, mac, ethmac, lomdetails)){
		            		return;
		            	}else if(CreateLomNodeTask.LomNodeCreation.bmcResetToRegainLomIp(lomdetails, true)){
		            		FixNodeLomTask task = new FixNodeLomTask();
	        				if(task.execute(hctx)){				
	    						hctx.setCurrentStage(Stage.VALID_FIX_LOM);
	    						hctx.changeJobData(JobStatusEnum.EXECUTING, "bmc reset through node os succeed. kick off fixlom job succeed.");
	    						return;
	    					}else{
	    						hctx.changeJobData(JobStatusEnum.EXECUTING, "bmc reset through node os succeed. kick off fixlom job failed.");    						
	    					}
		            	} 
		            	hctx.changeJobData(JobStatusEnum.EXECUTING, "Can't get pingable lom IP from DHCP to run fixlom.");
		            	jsonResult.put(JobConstants.NO_PINGABLE_LOM_IP, true);
		            	jsonResult.put(JobConstants.FAIL_STAGE,"1. Lom Pingable/Reachable");
		    			hctx.setResult(jsonResult);
	
	
		    			LCMState initialLCMState = hctx.getLCMStatus();
	            		
	                	if(LCMState.Error.equals(initialLCMState) && hctx.hasVMOnHV()){
	                		jsonResult.put(JobConstants.FAULTYMIGRATE_SKIP_OFFBOARD, true);
	            			jsonResult.put(JobConstants.FAULTYMIGRATE_CHECK, true);
	            			hctx.setResult(jsonResult);
	            			hctx.setCurrentStage(Stage.TRIGGER_MIGRATE);
	                		return;
	                	}else{
	                		hctx.setCurrentStage(Stage.VALIDATE_DIAGNOSTIC);
	                		return;
	                	}
	            	}
	            	
		    	}
	            
	            
	            String response = lomdetails.exeCommonIPMICommand("power status", 15, 2);
//	            hctx.changeJobData(JobStatusEnum.EXECUTING, "ipmi check respose is "+response);
	            if(StringUtils.isBlank(response) || (!response.toLowerCase().contains("power is o") && !StringUtils.containsIgnoreCase(response, "insufficient resources for session"))){
	            	hctx.changeJobData(JobStatusEnum.EXECUTING, "ipmi call with default user failed. try with other accounts.");
	            	String credential = BMC.tryOtherIPMIUsers(lomdetails.getLOMIP());
	            	if(StringUtils.isNotBlank(credential)){
	            		hctx.changeJobData(JobStatusEnum.EXECUTING, "ipmi user "+(credential.contains("___")?credential.substring(0,credential.indexOf("___")):credential)+" is enabled. try restore defualt accout with this.");
	            		String consoleLatest = BMC.getLatestIPMIPassword(PaasContext.getProperty("ipmi.console.username"), 2);
	            		String cloudmgrLatest = BMC.getLatestIPMIPassword(PaasContext.getProperty("ipmi.username"), 2);
	            		BMC.enableIPMIUsers(credential, lomdetails.getLOMIP(), PaasContext.getProperty("ipmi.console.username"), consoleLatest==null?PaasContext.getProperty("ipmi.console.password"):consoleLatest);
	            		BMC.enableIPMIUsers(credential, lomdetails.getLOMIP(), PaasContext.getProperty("ipmi.username"), cloudmgrLatest==null?PaasContext.getProperty("ipmi.password"):cloudmgrLatest);
	            	}
	            }else if(StringUtils.containsIgnoreCase(response, "insufficient resources for session")){
	            	hctx.changeJobData(JobStatusEnum.EXECUTING, "insufficient resources for session detected. try bmc reset through os.");
	            	try{
		            	if(CreateLomNodeTask.LomNodeCreation.bmcResetToRegainLomIp(lomdetails, true)){
		            		hctx.changeJobData(JobStatusEnum.EXECUTING, "bmc reset through os succeed. wait to verify.");
			            	long currentTime = System.currentTimeMillis()/1000;
			        		String status = null;
			        		while(System.currentTimeMillis()/1000 - currentTime < BMC.BMC_WAKEUP_TIMEOUT ){
			        			status = BMCSPCIntegrationService.getInstance().bmcApi(lomdetails, BMCOperation.BMCSTATUS);
			        			if(lomdetails.isPass(status) || lomdetails.isIlomStatusPass(status)){
			        				break;
			        			}
			        			try {
									Thread.sleep(10000);
								} catch (InterruptedException e) {}
			        		}
			        		LOG.DEBUG(this, "bmc status check result:"+status);
							String newLomIp = lomdetails.ospLookupIP(lomdetails.getMAC());
							if(StringUtils.isNotBlank(newLomIp) && !newLomIp.equalsIgnoreCase(lomIP)){
			            		hctx.changeJobData(JobStatusEnum.EXECUTING, "new lomip returned after bmc reset: "+newLomIp);
			            		lomdetails.setLomIp(newLomIp);
							}
		            	}else{
		            		hctx.changeJobData(JobStatusEnum.EXECUTING, "bmc reset through os failed.");
		            	}
	            	
	            	}catch(Exception e){
	            		LOG.ERROR(this, "bmc reset failed: "+e.getMessage());
	            	}
	            	
	            	
	            }
	            
	            response = lomdetails.exeCommonIPMICommand("power status", 15, 2);
	            
	            
	            if(StringUtils.isNotBlank(response) && response.toLowerCase().contains("power is o")){
	            	
	            	boolean needFixLom = false;
	            	EntityResult r = StateServer.getInstance().nodelomMac(assetid);
	    			if(r!=null && r.getTotalNum()>0) {
	    				String ip = r.getResult().get(0).getName();
	    				if(!StringUtils.equalsIgnoreCase(lomdetails.getLOMIP(),ip)) {
	    					needFixLom = true;
	    				}
	    			}else{
	    				needFixLom = true;
	    			}
	            	
	            	if(!needFixLom) {
		            	hctx.changeJobData(JobStatusEnum.EXECUTING, "lom check passed. skip fixlom step");
	                	jsonResult.put(JobConstants.FIX_LOM_RESULT, true);
	                	
	                	String serial = null;
	                	boolean serialMissMatch = false;
	                	String command = "fru print 0 |grep -m 1 \"Product Serial\"";
	                	if(StringUtils.equalsIgnoreCase(mfg, "QCT") || StringUtils.equalsIgnoreCase(mfg, "SUN")) {
	                		command = "fru print |grep -m 1 \"Product Serial\"";
	                	}
	                	response = lomdetails.exeCommonIPMICommand(command, 15, 2);
	                	int end = response.indexOf("\n")>-1?response.indexOf("\n"):response.length();
	                	LOG.INFO(this, "fru print resp>>>" + response + " with command:" +command +", end>>>"+end);
	        			if(StringUtils.isNotBlank(response) && response.indexOf(":")>0 && response.indexOf(":")<end-1){
	        				serial = response.substring(response.indexOf(":")+1, end).trim();
	        				if(StringUtils.isNotBlank(serial) && !serial.equalsIgnoreCase(serial_num)){
	        					serialMissMatch = true;
	        				}
	        			}
	        			if(serialMissMatch){
	        				serial = BMCSPCIntegrationService.getInstance().bmcApi(lomdetails, BMCOperation.BMCFRUSERIAL);
	        				if(StringUtils.isNotBlank(serial) && serial.equalsIgnoreCase(serial_num)){
	        					serialMissMatch = false;
	        				}
	        			}
	        			
	        			if(serialMissMatch){
	        				EntityResult result = null;
	        				try {
	        	        		result = StateServer.getInstance().getAssetFromSerial(serial, StateServer.SOURCE.DEFAULT);
	        	        	} catch (Exception ignore) {}
	        	        	if(result!=null) {
	        	        		jsonResult.put(JobConstants.FRU_SERIAL_MISMATCH_TROUBLE_SHOOT,true);
	        	        	}
	        				
	        				
	        				hctx.changeJobData(JobStatusEnum.EXECUTING, "IPMI fru #serial mismatch detected. ipmi: "+ serial+", cms: "+serial_num+". Skip following tests.");
							jsonResult.put(JobConstants.FRU_SERIAL_MISMATCH,true);
							jsonResult.put(JobConstants.FAIL_STAGE,"3. FRU S/N CHECK");
		                    hctx.setResult(jsonResult);
		                    hctx.setCurrentStage(Stage.VALIDATE_DIAGNOSTIC); 
		                    return;
	        			}else{
	        				hctx.changeJobData(JobStatusEnum.EXECUTING, "fru serial# check passed. "+serial);
	        			}
	        			
	                	
	                	LCMState initialLCMState = hctx.getLCMStatus();
	                	if(LCMState.DownGraded.equals(initialLCMState)){
	            			hctx.setCurrentStage(Stage.VALIDATE_DIAGNOSTIC);                		
	                	}else{
	                		hctx.setCurrentStage(Stage.POWERON);
	                	}
	                	hctx.setResult(jsonResult);
		            	return;
	            	}else {
	            		hctx.changeJobData(JobStatusEnum.EXECUTING, "lom check passed. but cms lom entity not in-sync. need re-generate cms lom entity.");
	            		
	            		try{
		            		String dhcpLomIp = lomdetails.getLOMIP();
		            		EntityResult assets = StateServer.getInstance().assetOnLom(dhcpLomIp, StateServer.SOURCE.DEFAULT);
		    				if(assets.getTotalNum() > 0) {
		    					for(Entity asset : assets.getResult()) {
		    						String assetName = asset.getName();	    						
		    						if (StringUtils.isNotBlank(assetName) && !(assetid.equalsIgnoreCase(assetName))) {
		    							CMSUpdate.removeNodeLomRelationship(assetName, hctx.getJobStateData().getOwner());
		            					try {
		            						if (hctx.needSddzDualWrite()) {
		            							CMSUpdate.sddzRemoveNodeLomRelationship(assetName, hctx.getJobStateData().getOwner());
		            							hctx.changeJobData(JobStatusEnum.EXECUTING, "sddz successfully removed relationship for " + assetName);
		            						}
		            					} catch (Exception e) {
		            						String errMsg = "sddz failed removed NodeLomRelationship for " + assetName;
		            						hctx.changeJobData(JobStatusEnum.EXECUTING, errMsg);
		            						LOG.ERROR(this, errMsg + " " + e.getMessage());
		            					}
		    							hctx.changeJobData(JobStatusEnum.EXECUTING, assetName+" detected using lom "+dhcpLomIp+". removed relationship.");
		    						}
		    					}
		    				}
		    				List<Entity> entitiesList = StateServer.getInstance().searchLomip(dhcpLomIp, StateServer.SOURCE.DEFAULT);
		    				if (entitiesList != null && entitiesList.size() ==1) {
		    					hctx.changeJobData(JobStatusEnum.EXECUTING, "node lom found in CMS for ip:"+dhcpLomIp);
		    					Entity node = entitiesList.get(0);
		    					String type = node.getType();
		    					if (StringUtils.isNotBlank(type) && (StringUtils.containsIgnoreCase(type, "ODB::Node::LOM") 
		    							|| StringUtils.containsIgnoreCase(type, "NodeLom"))) {
		    						String oldLomIp = StateUpdate.createNodeLomtoAssetRelationship(dhcpLomIp, assetid, mac, hctx.getJobStateData().getOwner());
		    		    					try {
		    		    						if (hctx.needSddzDualWrite()) {
		    		    							CMSUpdate.sddzCreateNodeLomtoAssetServerRelationship(dhcpLomIp, assetid, mac, hctx.getJobStateData().getOwner());
		    		    							hctx.changeJobData(JobStatusEnum.EXECUTING, "sddz successfully created NodeLomRelationship for " + assetid + " - " + dhcpLomIp);
		    		    						}
		    		    					} catch (Exception e) {
		    		    						String errMsg = "sddz failed created NodeLomRelationship for " + assetid + " - " + dhcpLomIp;
		    		    						hctx.changeJobData(JobStatusEnum.EXECUTING, errMsg);
		    		    						LOG.ERROR(this, errMsg + " " + e.getMessage());
		    		    					}
		    						if(oldLomIp!=null){
		    							hctx.changeJobData(JobStatusEnum.EXECUTING, "old lom "+oldLomIp+" removed relationship from "+assetid);
		    						}
		    					} 
		    				} else if (entitiesList!=null && entitiesList.size() == 0){	    					
		    					hctx.changeJobData(JobStatusEnum.EXECUTING, "no Nodelom found in CMS, need create a new NodeLom with ip :"+dhcpLomIp);
		    					//generate fqdn if doesnt exist
		    					String fqdn = CreateLomNodeTask.generateFQDN(null, hctx.getJobStateData().getOwner(), rackid, assetid, lomdetails.getETHMAC(), null, serial_num);
		    					lomdetails.setLomfqdn(fqdn);
		    					try {
		    						DnsClient.UpdateARecStatus status = DnsClient.getInstance().updateForwardDnsRecord(fqdn, dhcpLomIp);
		    					} catch (Exception ignore) {}
		    					StateUpdate.createNode(dhcpLomIp, fqdn, assetid, hctx.getJobStateData().getOwner());
		    		    			try {
		    		    				if (hctx.needSddzDualWrite()) {
		    		    					CMSUpdate.sddzCreateNode(dhcpLomIp, fqdn, assetid, hctx.getJobStateData().getOwner());
		    		    					hctx.changeJobData(JobStatusEnum.EXECUTING, "sddz Created Nodelom Model in CMS");
		    		    				}
		    		    			} catch (Exception e) {
		    		    				String errMsg = "sddz Exception occured while creating lom: " + dhcpLomIp;
		    		    				hctx.changeJobData(JobStatusEnum.EXECUTING, errMsg);
		    		    				LOG.ERROR(this, errMsg + " " + e.getMessage());
		    		    			}
	    						StateUpdate.createNodeLomtoAssetRelationship(dhcpLomIp, assetid, mac, hctx.getJobStateData().getOwner());	    						
	    		    			try {
	    		    				if (hctx.needSddzDualWrite()) {
	    		    					CMSUpdate.sddzCreateNodeLomtoAssetServerRelationship(dhcpLomIp, assetid, mac, hctx.getJobStateData().getOwner());
	    		    					hctx.changeJobData(JobStatusEnum.EXECUTING, "sddz successfully created NodeLomRelationship for " + assetid + " - " + dhcpLomIp);
	    		    				}
	    		    			} catch (Exception e) {
	    		    				String errMsg = "sddz failed created NodeLomRelationship for " + assetid + " - " + dhcpLomIp;
	    		    				hctx.changeJobData(JobStatusEnum.EXECUTING, errMsg);
	    		    				LOG.ERROR(this, errMsg + " " + e.getMessage());
	    		    			}
	    						CreateLomNodeTask.LomNodeCreation.updateBMCAttribute(hctx.getJobStateData().getOwner(), rackid, assetid, dhcpLomIp);	    						
	    						hctx.changeJobData(JobStatusEnum.EXECUTING, "Created Nodelom Model in CMS and Completed DNS creation");
	    						
	    						hctx.changeJobData(JobStatusEnum.EXECUTING, "lom check passed. skip fixlom step");
	    	                	jsonResult.put(JobConstants.FIX_LOM_RESULT, true);
	    	                	
	    	                	String serial = null;
	    	                	boolean serialMissMatch = false;
	    	                	String command = "fru print 0 |grep -m 1 \"Product Serial\"";
	    	                	if(StringUtils.equalsIgnoreCase(mfg, "QCT") || StringUtils.equalsIgnoreCase(mfg, "SUN")) {
	    	                		command = "fru print |grep -m 1 \"Product Serial\"";
	    	                	}
	    	                	response = lomdetails.exeCommonIPMICommand(command, 15, 2);
	    	                	int end = response.indexOf("\n")>-1?response.indexOf("\n"):response.length();
	    	        			if(StringUtils.isNotBlank(response) && response.indexOf(":")>0 && response.indexOf(":")<end-1){
	    	        				serial = response.substring(response.indexOf(":")+1, end).trim();
	    	        				if(StringUtils.isNotBlank(serial) && !serial.equalsIgnoreCase(serial_num)){
	    	        					serialMissMatch = true;
	    	        				}
	    	        			}
	    	        			if(serialMissMatch){
	    	        				serial = BMCSPCIntegrationService.getInstance().bmcApi(lomdetails, BMCOperation.BMCFRUSERIAL);
	    	        				if(StringUtils.isNotBlank(serial) && serial.equalsIgnoreCase(serial_num)){
	    	        					serialMissMatch = false;
	    	        				}
	    	        			}
	    	        			
	    	        			if(serialMissMatch){
	    	        				EntityResult result = null;
	    	        				try {
	    	        	        		result = StateServer.getInstance().getAssetFromSerial(serial, StateServer.SOURCE.DEFAULT);
	    	        	        	} catch (Exception ignore) {}
	    	        	        	if(result!=null) {
	    	        	        		jsonResult.put(JobConstants.FRU_SERIAL_MISMATCH_TROUBLE_SHOOT,true);
	    	        	        	}
	    	        				
	    	        				
	    	        				hctx.changeJobData(JobStatusEnum.EXECUTING, "IPMI fru #serial mismatch detected. ipmi: "+ serial+", cms: "+serial_num+". Skip following tests.");
	    							jsonResult.put(JobConstants.FRU_SERIAL_MISMATCH,true);
	    							jsonResult.put(JobConstants.FAIL_STAGE,"3. FRU S/N CHECK");
	    		                    hctx.setResult(jsonResult);
	    		                    hctx.setCurrentStage(Stage.VALIDATE_DIAGNOSTIC); 
	    		                    return;
	    	        			}else{
	    	        				hctx.changeJobData(JobStatusEnum.EXECUTING, "fru serial# check passed. "+serial);
	    	        			}
	    	        			
	    	                	
	    	                	LCMState initialLCMState = hctx.getLCMStatus();
	    	                	if(LCMState.DownGraded.equals(initialLCMState)){
	    	            			hctx.setCurrentStage(Stage.VALIDATE_DIAGNOSTIC);                		
	    	                	}else{
	    	                		hctx.setCurrentStage(Stage.POWERON);
	    	                	}
	    	                	hctx.setResult(jsonResult);
	    		            	return;	    						
		    				}
	            		}catch(Exception ignore){}
	            		//return;
	            		hctx.changeJobData(JobStatusEnum.EXECUTING, "Created Nodelom Model in CMS failed. Need run fixlom.");
	            	}
	            }
								
				FixNodeLomTask task = new FixNodeLomTask();
				if(task.execute(hctx)){				
					hctx.setCurrentStage(Stage.VALID_FIX_LOM);					
				}else{
					hctx.changeJobData(JobStatusEnum.EXECUTING, "lom check failed and fix lom fail to kick off.");
					jsonResult.put(JobConstants.FIX_LOM_RESULT, false);	            		            
					jsonResult.put(JobConstants.FAIL_STAGE,"2. IPMI Reachable");
					hctx.setResult(jsonResult);
					LCMState initialLCMState = hctx.getLCMStatus(); 
            		
                	if(LCMState.Error.equals(initialLCMState) && hctx.hasVMOnHV()){
                		jsonResult.put(JobConstants.FAULTYMIGRATE_SKIP_OFFBOARD, true);
            			jsonResult.put(JobConstants.FAULTYMIGRATE_CHECK, true);
            			hctx.setResult(jsonResult);
            			hctx.setCurrentStage(Stage.TRIGGER_MIGRATE);
                		return;
                	}else{
                		hctx.setCurrentStage(Stage.VALIDATE_DIAGNOSTIC);
                		return;
                	}
				}
			}
			@Override
			public Entity describe() {
				
				return FixNodeLomTask.describe();
			}
        	
        },
       VALID_FIX_LOM(17) {
		@Override
		public void process(FixAssetContext hctx) throws Exception {
			ValidateReparoJobTask task = new ValidateReparoJobTask();
			ExecutionStatus status = task.execute(hctx);            
            JSONObject jsonResult = hctx.getJsonResult();
            int retry = jsonResult.getInt(JobConstants.FIX_LOM_RETRY);
            
            if (!hctx.isDone()) {
                switch (status) {
                    case COMPLETED:case FAILED:case UNKNOWN:case WARNING:			        	
			        	hctx.changeJobData(JobStatusEnum.EXECUTING, "fixlom job completed. start to verify result.");			        							
						if(retry < 1){
			        		hctx.setCurrentStage(Stage.FIX_LOM);
			        	}else{
			        		final JSONObject jsonInput = hctx.getJsonInput();
			        		LCMState initialLCMState = hctx.getLCMStatus();
			        		String mfg = jsonInput.containsKey(JobConstants.MANUFACTURER)?jsonInput.getString(JobConstants.MANUFACTURER):null;
			                String mac = jsonInput.containsKey(JobConstants.MAC)?jsonInput.getString(JobConstants.MAC):null;
			                if(jsonResult.containsKey(StateConstants.NEW_LOM_MAC) && StringUtils.isNotBlank(jsonResult.getString(StateConstants.NEW_LOM_MAC))){
			                	mac = jsonResult.getString(StateConstants.NEW_LOM_MAC);
			                }
			                String ethmac = jsonInput.containsKey(JobConstants.ETHMAC)?jsonInput.getString(JobConstants.ETHMAC):null;
			                String bmcip = jsonInput.containsKey(JobConstants.BMC_IP)?jsonInput.getString(JobConstants.BMC_IP):null;
			                String assetid = jsonInput.getString(JobConstants.TARGETS);
			                String serial_num = jsonInput.getString(JobConstants.SERIAL_NUM);
			        		String rackid = StateServer.getInstance().getRack(assetid,SOURCE.CMS);
			                BMC lomdetails = new BMC(rackid, assetid, mfg, mac, ethmac, null, bmcip, null);
			                String response = lomdetails.exeCommonIPMICommand("power status", 15, 2);
			        	    if(StringUtils.isNotBlank(response) && response.toLowerCase().contains("power is o")){
			        	    	hctx.changeJobData(JobStatusEnum.EXECUTING, "lom check success.");
			                	jsonResult.put(JobConstants.FIX_LOM_RESULT, true);
			                	hctx.setResult(jsonResult);
			                	
			                	String serial = null;
			                	boolean serialMissMatch = false;
			                	String command = "fru print 0 |grep -m 1 \"Product Serial\"";
			                	if(StringUtils.equalsIgnoreCase(mfg, "QCT") || StringUtils.equalsIgnoreCase(mfg, "SUN")) {
			                		command = "fru print |grep -m 1 \"Product Serial\"";
			                	}
			                	response = lomdetails.exeCommonIPMICommand(command, 15, 2);
			                	int end = response.indexOf("\n")>-1?response.indexOf("\n"):response.length();
			        			if(StringUtils.isNotBlank(response) && response.indexOf(":")>0 && response.indexOf(":")<end-1){
			        				serial = response.substring(response.indexOf(":")+1, end).trim();
			        				if(StringUtils.isNotBlank(serial) && !serial.equalsIgnoreCase(serial_num)){
			        					serialMissMatch = true;
			        				}
			        			}
			        			if(serialMissMatch){
			        				serial = BMCSPCIntegrationService.getInstance().bmcApi(lomdetails, BMCOperation.BMCFRUSERIAL);
			        				if(StringUtils.isNotBlank(serial) && serial.equalsIgnoreCase(serial_num)){
			        					serialMissMatch = false;
			        				}
			        			}
			        			
			        			if(serialMissMatch){
			        				EntityResult result = null;
			        				try {
			        	        		result = StateServer.getInstance().getAssetFromSerial(serial, StateServer.SOURCE.DEFAULT);
			        	        	} catch (Exception ignore) {}
			        	        	if(result!=null) {
			        	        		jsonResult.put(JobConstants.FRU_SERIAL_MISMATCH_TROUBLE_SHOOT,true);
			        	        	}
			        				hctx.changeJobData(JobStatusEnum.EXECUTING, "IPMI fru #serial mismatch detected. ipmi: "+ serial+", cms: "+serial_num+". Skip following tests.");
			        				jsonResult.put(JobConstants.FRU_SERIAL_MISMATCH,true);
			        				jsonResult.put(JobConstants.FAIL_STAGE,"3. FRU S/N CHECK");
			        				hctx.setResult(jsonResult);
			        				hctx.setCurrentStage(Stage.VALIDATE_DIAGNOSTIC); 
			                        return;
			        			}else{
			        				hctx.changeJobData(JobStatusEnum.EXECUTING, "fru serial# check passed. "+serial);
			        			}
			        			
			                	
			                	if(LCMState.DownGraded.equals(initialLCMState)){
			                		hctx.setCurrentStage(Stage.VALIDATE_DIAGNOSTIC);                		
			                	}else{
			                		hctx.setCurrentStage(Stage.POWERON);
			                	}
			                	hctx.setResult(jsonResult);
			                }else{
			                	hctx.changeJobData(JobStatusEnum.EXECUTING, "lom check failed.");
			        			jsonResult.put(JobConstants.FIX_LOM_RESULT, false);	     
			        			jsonResult.put(JobConstants.FAIL_STAGE,"2. IPMI Reachable");
			        			hctx.setResult(jsonResult);
			        			
			        			if(LCMState.Error.equals(initialLCMState) && hctx.hasVMOnHV()){
			                		jsonResult.put(JobConstants.FAULTYMIGRATE_SKIP_OFFBOARD, true);
			            			jsonResult.put(JobConstants.FAULTYMIGRATE_CHECK, true);
			            			hctx.setResult(jsonResult);
			            			hctx.setCurrentStage(Stage.TRIGGER_MIGRATE);
			                		return;
			                	}else{
			                		hctx.setCurrentStage(Stage.VALIDATE_DIAGNOSTIC);
			                		return;
			                	}
			                }
			        	}
			            
			            
			            break;
                    case CANCELLED:  
                        if (!hctx.isDone()) {
                            hctx.setCurrentStage(Stage.CANCELLED);
                        }
                        break;
                    default: 
                        if (!hctx.isDone()) {
                        	hctx.delayJob(PaasContext.getIntProperty("job.validation.delay", 60));
                        	hctx.setCurrentStage(Stage.VALID_FIX_LOM);
                        }
                        break;
                    
                }
            }
			
		}

		@Override
		public Entity describe() {
			return ValidateReparoJobTask.describe();
		   }
		},
       
        PXE_RESET(20) {
            public void process(FixAssetContext hctx) throws Exception {
                hctx.biosAutoFix();
	            boolean bootModeCheckPassed = true;
				try{
	                //double security
                    final JSONObject jsonInput = hctx.getJsonInput();

                    String assetid = jsonInput.getString(JobConstants.TARGETS);
                    String lomIP = jsonInput.containsKey(JobConstants.BMC_IP) ? jsonInput.getString(JobConstants.BMC_IP) : null;
                    LOG.INFO(this, "[NSE-7482] assetid: " + assetid + ", LOM ip: " + lomIP +" is going to check boot mode.");

	                bootModeCheckPassed = hctx.isBootModeValidated();
                    if(!bootModeCheckPassed){
                        JSONObject jResult = hctx.getJsonResult();
                        LOG.INFO(this, "[NSE-7482] assetid: " + assetid + ", LOM ip: " + lomIP + " boot mode check failed. details: " + jResult.get(JobConstants.BOOTMODE_CHECK_DETAILS));
                    } else {
                        hctx.changeJobData(JobStatusEnum.EXECUTING,
                                "bootmode checking passed.");
                        }
                    }
				catch (Exception ignore) {}

                if (!bootModeCheckPassed){
                    JSONObject jResult = hctx.getJsonResult();
                    jResult.put(JobConstants.VALID_BOOTMODE_CHECK,false);
                    hctx.setResult(jResult);
                    if (!hctx.isDone()) {
                        LCMState state = hctx.getLCMStatus();
                        if(LCMState.Error.equals(state) && hctx.hasNodeServer()){
                            hctx.changeJobData(JobStatusEnum.EXECUTING, "bootmode check failed. Skip following tests.");
                            JSONObject jsonResult = hctx.getJsonResult();
                            jsonResult.put(JobConstants.FAULTYMIGRATE_SKIP_OFFBOARD, true);
                            jsonResult.put(JobConstants.FAULTYMIGRATE_CHECK, true);
                            hctx.setResult(jsonResult);
                            hctx.setCurrentStage(Stage.TRIGGER_MIGRATE);
                            return;
                        }else{
                            hctx.changeJobData(JobStatusEnum.EXECUTING, "bootmode check failed. Skip following tests.");
                            hctx.setCurrentStage(Stage.VALIDATE_DIAGNOSTIC);
                            return;
                        }
                    }
                }
                PXEResetTask task = new PXEResetTask();
                JSONObject jResult = hctx.getJsonResult();
                jResult.put(JobConstants.VALID_BOOTMODE_CHECK,true);
                jResult.put(StateConstants.SKIP_MAC_CHECK, true);
                hctx.setResult(jResult);
                boolean success = task.execute(hctx);
                if (!success){ 
                	
                    final JSONObject jsonInput = hctx.getJsonInput();
                    try{
						String mfg = jsonInput.containsKey(JobConstants.MANUFACTURER)?jsonInput.getString(JobConstants.MANUFACTURER):null;
			            String mac = jsonInput.containsKey(JobConstants.MAC)?jsonInput.getString(JobConstants.MAC):null;
			            JSONObject jsonResult = hctx.getJsonResult();
			            if(jsonResult.containsKey(StateConstants.NEW_LOM_MAC) && StringUtils.isNotBlank(jsonResult.getString(StateConstants.NEW_LOM_MAC))){
		                	mac = jsonResult.getString(StateConstants.NEW_LOM_MAC);
		                }
			            String ethmac = jsonInput.containsKey(JobConstants.ETHMAC)?jsonInput.getString(JobConstants.ETHMAC):null;
			            String bmcip = jsonInput.containsKey(JobConstants.BMC_IP)?jsonInput.getString(JobConstants.BMC_IP):null;
			            String assetid = jsonInput.getString(JobConstants.TARGETS);
		    			String rackid = StateServer.getInstance().getRack(assetid,SOURCE.CMS);
			            BMC bmc = new BMC(rackid, assetid, mfg, mac, ethmac, null, bmcip, null);
			            String lomIP = jsonResult.containsKey(StateConstants.NEW_LOM_IP)?jsonResult.getString(StateConstants.NEW_LOM_IP):null;
		                if(StringUtils.isNotBlank(lomIP)){
		                	bmc.setLomIp(lomIP);
		                }
			            boolean isInMiniOS = bmc.inMinios(true, true);
			            if(isInMiniOS) {	                        
	                        hctx.changeJobData(JobStatusEnum.EXECUTING,
	                                "PXE boot fail to kick off, but asset is already in minios. Continue with following test.");
//	                        LCMState state = hctx.getLCMStatus();
//	                        boolean upgradefwonly = jsonInput.containsKey(JobConstants.UPGRADE_FW_ONLY)
//	        			            && jsonInput.getBoolean(JobConstants.UPGRADE_FW_ONLY);
	                    	//if(LCMState.Repaired.equals(state) || upgradefwonly){	                    		
	                    	hctx.setCurrentStage(Stage.FW_UPGRADE);
	                    	//}else{	                    	    
	                        	//hctx.setCurrentStage(Stage.HWVALIDATION_TEST);                        
	                        //} 
	                    	return;
	                    }
					}catch(Exception ignore){}
                    
                    JSONObject jsonResult = hctx.getJsonResult();
                    jsonResult.put(JobConstants.FIXASSET_PXE_RESULT,false);
                    jsonResult.put(JobConstants.FAIL_STAGE,"5. PXEBOOT");
                    hctx.setResult(jsonResult);
                	
                    LCMState state = hctx.getLCMStatus();                    	
                	if(LCMState.Error.equals(state) && hctx.hasNodeServer()){	                		
                		hctx.changeJobData(JobStatusEnum.EXECUTING, "PXE boot failed. Skip following tests.");                        		
                		jsonResult.put(JobConstants.FAULTYMIGRATE_SKIP_OFFBOARD, true);
            			jsonResult.put(JobConstants.FAULTYMIGRATE_CHECK, true);
            			hctx.setResult(jsonResult);
                		hctx.setCurrentStage(Stage.TRIGGER_MIGRATE);
                		return;
                	}else{
                		hctx.changeJobData(JobStatusEnum.EXECUTING, "PXE boot failed. Skip following tests.");
                		hctx.setCurrentStage(Stage.VALIDATE_DIAGNOSTIC);
                		return;
                	}                	                
                	
                }else if (!hctx.isDone()) {
                    // PXE boot takes some time, pause for the minios to boot
                    //hctx.delayJob(60);  
                	try {
	                	if(hctx.isHWValidationEnabled()) {
	                		JSONObject jsonInput = hctx.getJsonInput();
	                		JSONObject jsonResult = hctx.getJsonResult();
	                		String assetid = jsonInput.getString(JobConstants.TARGETS);
	    	            	String mfg = jsonInput.containsKey(JobConstants.MANUFACTURER)?jsonInput.getString(JobConstants.MANUFACTURER):null;
	    		            String mac = jsonInput.containsKey(JobConstants.MAC)?jsonInput.getString(JobConstants.MAC):null;
	    		            if(jsonResult.containsKey(StateConstants.NEW_LOM_MAC) && StringUtils.isNotBlank(jsonResult.getString(StateConstants.NEW_LOM_MAC))){
	    	                	mac = jsonResult.getString(StateConstants.NEW_LOM_MAC);
	    	                }
	    		            String ethmac = jsonInput.containsKey(JobConstants.ETHMAC)?jsonInput.getString(JobConstants.ETHMAC):null;	    		            
	    	    			String rackid = StateServer.getInstance().getRack(assetid,SOURCE.CMS);
	            			BMC bmc = new BMC(rackid, assetid, mfg, mac, ethmac, null, null, null);
	                        String lomIP = jsonResult.containsKey(StateConstants.NEW_LOM_IP)?jsonResult.getString(StateConstants.NEW_LOM_IP):null;
	                        if(StringUtils.isNotBlank(lomIP)){
	                        	bmc.setLomIp(lomIP);
	                        }
	                		bmc.changeAllPasswords();
	                        hctx.changeJobData(JobStatusEnum.EXECUTING, "set lom credentials to temporary ones succeeded");

	                	}
                	}catch(Throwable ignore) {}
                    hctx.setCurrentStage(Stage.VALIDATE_PXE_RESET);
                }
            }
            public Entity describe() {
                Entity e = PXEResetTask.describe();
                DescribeUtils.noteDelay(e, 60);
                return e;
            }
        },
        VALIDATE_PXE_RESET(30) {
            public void process(FixAssetContext hctx) throws Exception {
                ValidatePXEBootTask task = new ValidatePXEBootTask();
                JobConstants.TASKSTATUS status = task.execute(hctx);
                JSONObject jsonResult = hctx.getJsonResult();
                
                switch (status) {
                    case COMPLETED:      
                    	hctx.changeJobData(JobStatusEnum.EXECUTING, "asset pxeboot succeed.");
                		jsonResult.put(JobConstants.FIXASSET_PXE_RESULT,true);
                		hctx.setResult(jsonResult);
                		if (!hctx.isDone()) {
//                			boolean payloadError = false;
//                			try{
//	                			JSONObject jsonInput = hctx.getJsonInput();
//	                			String assetid = jsonInput.getString(JobConstants.TARGETS);
//	                			EntityResult assetresult = StateServer.getInstance().asset(null, assetid, SOURCE.DEFAULT);
//		            			String rackid = StateServer.getInstance().getRack(assetid,SOURCE.CMS);
//	                			SKUReport skureport = new SKUReport(rackid, assetresult.getSingle());                			
//	                            skureport.run();
//	                            String payload = skureport.getPayload();  
//	                            
//	                            if(StringUtils.isBlank(payload)){
//	                            	//payloadError = true;
//	                            }else if (skureport.hasHardwareFaultSkipRaid()){
//	                            	jsonResult.put(JobConstants.FAIL_STAGE,"6. SKU Validation");
//	                            	hctx.setResult(jsonResult);
//	                            	payloadError = true;
//	                            	//AssetHWFaultsDAO.instance().addFault(assetid, FaultComponent.SKU, "payload validation failed. mismatch with wisb detected: "+skureport.getHWFaultsDetails(), "payload_validation", "1");
//	                            }else{	                            	
//	                    			AssetHWFaultsDAO.instance().closeFault(assetid, FaultComponent.SKU, "payload_validation", true);	                    				                    			
//	                    			//jsonResult.put(JobConstants.FIXASSET_PAYLOAD, payload);
//	                    			EntityResult yamlEntityResult = ConverterUtils.convertYaml(payload, assetid);	                                
//	                                Entity yamlEntity = yamlEntityResult.getSingle();	                                
//	                                String bmcVersion = yamlEntity.contains(FactsEnum.BMC_VERSION.getKey()) ? 
//	                                        yamlEntity.get(FactsEnum.BMC_VERSION.getKey()) : "";
//	                                String biosVersion = yamlEntity.contains(FactsEnum.BIOS_VERSION.getKey()) ? 
//	                                        yamlEntity.get(FactsEnum.BIOS_VERSION.getKey()) : "";
//                                    jsonResult.put(JobConstants.BMC_VERSION,bmcVersion);
//                                    jsonResult.put(JobConstants.BIOS_VERSION,biosVersion);
//	                            	hctx.setResult(jsonResult);
//
//	                                
//	                            }
//                			}catch(Exception ignore){}
                            
                            
                			//if(payloadError){
//                				restoreIPMIPassword(hctx);
//                				LCMState state = hctx.getLCMStatus();  
//                				if(LCMState.Error.equals(state) && hctx.hasNodeServer()){	                		
//                            		hctx.changeJobData(JobStatusEnum.EXECUTING, "payload validation failed. Skip following tests.");                        		
//                            		jsonResult.put(JobConstants.FAULTYMIGRATE_SKIP_OFFBOARD, true);
//                        			jsonResult.put(JobConstants.FAULTYMIGRATE_CHECK, true);
//                        			hctx.setResult(jsonResult);
//                            		hctx.setCurrentStage(Stage.TRIGGER_MIGRATE);
//                            		return;
//                            	}else{
//                            		if(hctx.hasNodeServer()) {
//                            			try {
//	                            			PowerCycleTask task2 = new PowerCycleTask();		                    		                    
//	            		                	hctx.changeJobData(JobStatusEnum.EXECUTING, "payload validation failed. Skip following tests and try reboot...");
//	            		                    if (task2.execute(hctx)) {		                       	                        	
//	            	                            hctx.setCurrentStage(Stage.VALID_POWER_CYCLE2);	      
//	            	                            return;
//	            		                    }else {
//	            		                    	hctx.changeJobData(JobStatusEnum.EXECUTING, "reboot kick off failed.");
//	            		                    }
//                            			}catch(Exception ignore) {}
//                            		}
//                            		
//	                            	hctx.changeJobData(JobStatusEnum.EXECUTING, "payload validation failed. Skip following tests.");
//	                            	hctx.setCurrentStage(Stage.VALIDATE_DIAGNOSTIC);	                            		                            		
//                            		return;
//                            	}
                			//}else{
                				//hctx.changeJobData(JobStatusEnum.EXECUTING, "payload validation passed.");
		                    	//LCMState state = hctx.getLCMStatus();
		        			    //JSONObject jsonInput = hctx.getJsonInput();
		                    	//boolean upgradefwonly = jsonInput.containsKey(JobConstants.UPGRADE_FW_ONLY)
		        			    //      && jsonInput.getBoolean(JobConstants.UPGRADE_FW_ONLY);
		                    	//if(LCMState.Repaired.equals(state) || upgradefwonly){	                    		
		                    		hctx.setCurrentStage(Stage.FW_UPGRADE);
		                    	//}else{	                    	    
		                        	//hctx.setCurrentStage(Stage.HWVALIDATION_TEST);                        
		                        //}  
                			//}
                		}
                        break;
                    case ERROR: case TIMEOUT:  
                    	restoreIPMIPassword(hctx);
                    	jsonResult.put(JobConstants.FIXASSET_PXE_RESULT,false);
                    	jsonResult.put(JobConstants.FAIL_STAGE,"5. PXEBOOT");
                    	hctx.setResult(jsonResult);                        
                        if (!hctx.isDone()) {
                        	LCMState state = hctx.getLCMStatus();                    	
                        	if(LCMState.Error.equals(state) && hctx.hasNodeServer()){	                		
                        		hctx.changeJobData(JobStatusEnum.EXECUTING, "PXE boot failed. Skip following tests.");                        		
                        		jsonResult.put(JobConstants.FAULTYMIGRATE_SKIP_OFFBOARD, true);
                    			jsonResult.put(JobConstants.FAULTYMIGRATE_CHECK, true);
                    			hctx.setResult(jsonResult);
                        		hctx.setCurrentStage(Stage.TRIGGER_MIGRATE);
                        		return;
                        	}else{
                        		hctx.changeJobData(JobStatusEnum.EXECUTING, "PXE boot failed. Skip following tests.");
                        		hctx.setCurrentStage(Stage.VALIDATE_DIAGNOSTIC);
                        		return;
                        	}
                        }
                        break;
                    case RETRY:
                    	restoreIPMIPassword(hctx);
                        if (!hctx.isDone()) {
                            hctx.setCurrentStage(Stage.PXE_RESET);
                        }
                        break;
                    case CANCELLED:
                    	restoreIPMIPassword(hctx);
                        if (!hctx.isDone()) {                        	
                            hctx.setCurrentStage(Stage.CANCELLED);
                        }
                        break;
                    default: {
                        if (!hctx.isDone()) {
                        	hctx.delayJob(PaasContext.getIntProperty("job.validation.delay", 120));
                            hctx.setCurrentStage(Stage.VALIDATE_PXE_RESET);
                        }
                        break;
                    }
                }
            }
            public Entity describe() {
                Entity e = InitialTask.describe();                
                DescribeUtils.addCondition(e, Stage.VALIDATE_PXE_RESET.toString(),
                    "Reboot the server if there is a node server associated with this asset.");
                DescribeUtils.addCondition(e, Stage.VALIDATE_DIAGNOSTIC.toString(),
                    "Rerun diagnostics if there is no node server.");
                return e;
            }
        },
        
        POWER_CYCLE(31){
    		@Override
    		public void process(FixAssetContext hctx) throws Exception {
    			
    			if (!hctx.hasNodeServer()){            		      		           		
        			hctx.changeJobData(JobStatusEnum.EXECUTING, "No nodeserver detected, reboot skipped. Continue to run diagnostic...");
                	hctx.setCurrentStage(Stage.VALIDATE_DIAGNOSTIC);            			            		
            	            		
            	}else{
            		PowerCycleTask task = new PowerCycleTask();
                    if (task.execute(hctx)) {
                        if (!hctx.isDone()) {
                            hctx.setCurrentStage(Stage.VALID_POWER_CYCLE);
                        }
                    } else {   
                    	LCMState initialLCMState = hctx.getLCMStatus();
                    	if (LCMState.Error.equals(initialLCMState) && hctx.hasVMOnHV()){
                    		JSONObject jsonResult = hctx.getJsonResult();
                			jsonResult.put(JobConstants.FAULTYMIGRATE_SKIP_OFFBOARD, true);
                			jsonResult.put(JobConstants.FAULTYMIGRATE_CHECK, true);
                			hctx.setResult(jsonResult);
                			hctx.setCurrentStage(Stage.TRIGGER_MIGRATE);
                		
                    	}else {                    		
                    		hctx.setCurrentStage(Stage.VALIDATE_DIAGNOSTIC);
						}
                    }
            	}			
    		
    		}

    		@Override
    		public Entity describe() {
    			return PowerCycleTask.describe();
    		}
    			
    	},
    	
        VALID_POWER_CYCLE(32){
    		@Override
    		public void process(FixAssetContext hctx) throws Exception {
    			ValidateReparoJobTask task = new ValidateReparoJobTask();
    			ExecutionStatus status = task.execute(hctx);
                JSONObject jsonResult = hctx.getJsonResult();
                JSONObject jobdetails = jsonResult.getJSONObject(JobConstants.FIXASSET_OPERATION_DETAILS);
                
                LCMState initialLCMState = hctx.getLCMStatus();

                if (!hctx.isDone()) {
                    switch (status) {
                        case COMPLETED:                        	
                        	if (LCMState.Error.equals(initialLCMState) && hctx.hasVMOnHV()){                    		
                    			jsonResult.put(JobConstants.FAULTYMIGRATE_SKIP_OFFBOARD, true);
                    			jsonResult.put(JobConstants.FAULTYMIGRATE_CHECK, true);
                    			hctx.setResult(jsonResult);
                    			hctx.setCurrentStage(Stage.TRIGGER_MIGRATE);
                    		
                        	}else {
                        		
                        		hctx.delayJob(PaasContext.getIntProperty("job.validation.delay", 600));
                            	try{
                            		boolean pingable = false;
                            		JSONObject input = hctx.getJsonInput();
                	                String ip = input.containsKey(JobConstants.NODE_SERVER_IP)?input.getString(JobConstants.NODE_SERVER_IP):null;
                	                if(ip!=null){
            			    			pingable = NetworkUtil.ping(ip, 3);
            			    			if (pingable){
            			    				jsonResult.put(JobConstants.FIXASSET_REBOOT_RESULT,true);
            			    			}
            			    		}
                        		}catch(Exception ignore){}
                        		hctx.setResult(jsonResult);
                            	
                            	hctx.changeJobData(JobStatusEnum.EXECUTING, "Reboot suceeded"); 
                        		hctx.setCurrentStage(Stage.VALIDATE_DIAGNOSTIC);
    						}
                            break;
                        case FAILED:case UNKNOWN:case WARNING:     
                        	if (LCMState.Error.equals(initialLCMState) && hctx.hasVMOnHV()){                          		                        	
                    			jsonResult.put(JobConstants.FAULTYMIGRATE_SKIP_OFFBOARD, true);
                    			jsonResult.put(JobConstants.FAULTYMIGRATE_CHECK, true);
                    			hctx.setResult(jsonResult);
                    			hctx.setCurrentStage(Stage.TRIGGER_MIGRATE);
                    		
                        	}else {                        		
                        		hctx.setResult(jsonResult);
                        		hctx.setCurrentStage(Stage.VALIDATE_DIAGNOSTIC);
    						}                        	
                            break;
                        case CANCELLED:
                        	hctx.setCurrentStage(Stage.CANCELLED);
                            break;
                        default:
                        	hctx.delayJob(PaasContext.getIntProperty("validate.reboot.delay", 60));
                        	hctx.setCurrentStage(Stage.VALID_POWER_CYCLE);
                            break;
                    }
                }			
    		}

    		@Override
    		public Entity describe() {
    			return ValidateReparoJobTask.describe();
    		}
    			
    	},
    			        
        TRIGGER_MIGRATE(58){
			@Override
			public void process(FixAssetContext hctx) throws Exception {

			    JSONObject jsonInput = hctx.getJsonInput();
			    JSONObject jsonResult = hctx.getJsonResult();
			    boolean upgradefwonly = jsonInput.containsKey(JobConstants.UPGRADE_FW_ONLY)
			            && jsonInput.getBoolean(JobConstants.UPGRADE_FW_ONLY);
			    if(upgradefwonly){
			    	 hctx.setCurrentStage(Stage.ERROR);
			    	 return;
			    }
			    boolean preserveData = jsonResult.containsKey(JobConstants.PRESERVE_DATA)
			            && jsonResult.getBoolean(JobConstants.PRESERVE_DATA);
			    if (!preserveData) {
			        TriggerMigrateTask task = new TriggerMigrateTask();
			        if (task.execute(hctx)) {
			            boolean check = false;
			            try {
			                check = jsonResult.getBoolean(JobConstants.FAULTYMIGRATE_CHECK);
			            } catch (Exception ignore) {
			            }

			            if (!hctx.isDone()) {
			                if (check) {
			                    hctx.setCurrentStage(Stage.VALID_MIGRATE);
			                } else {
			                    hctx.setDoneAction(DoneAction.Healthy);
			                    hctx.setCurrentStage(Stage.DONE);
			                }

			            }
			        } else {
			            hctx.setCurrentStage(Stage.ERROR);
			        }
			    } else {
			        
			        hctx.setDoneAction(DoneAction.Healthy);
			        hctx.setCurrentStage(Stage.DONE);
			    }
				
			}

			@Override
			public Entity describe() {
				return TriggerMigrateTask.describe();
			}
        	
        },
        
        VALID_MIGRATE(59){
			@Override
			public void process(FixAssetContext hctx) throws Exception {
				ValidateIAASJobTask task = new ValidateIAASJobTask();
	            JobConstants.TASKSTATUS status = task.execute(hctx);
        		JSONObject jsonInput = hctx.getJsonInput();

	            if (!hctx.isDone()) {
	                switch (status) {
	                    case COMPLETED:	 
	                    case ERROR: 
                    		if(hctx.isCassini()){
                    			hctx.setCurrentStage(Stage.CASSINI_REIMAGE);
                    		}else{
                    			hctx.setCurrentStage(Stage.REIMAGE_SETUP_TEST);
                    		}
	                        break;
	                    case TIMEOUT:
	                    	if (jsonInput.containsKey(JobConstants.SKIP_MIGRATE_CHECK) && "TRUE".equalsIgnoreCase(jsonInput.getString(JobConstants.SKIP_MIGRATE_CHECK))) {
	                    		if(hctx.isCassini()){
	                    			hctx.setCurrentStage(Stage.CASSINI_REIMAGE);
	                    		}else{
	                    			hctx.setCurrentStage(Stage.REIMAGE_SETUP_TEST);
	                    		}
		                        break;
	                    	}else {
		                    	JSONObject jsonResult = hctx.getJsonResult();
		                    	jsonResult.put(JobConstants.TRIGGER_BREAKFIX, false);	                    	
		                    	jsonResult.put(JobConstants.REASON, "VM migrate job failed timed out.");
		                    	hctx.setResult(jsonResult);	                    	
		                    	hctx.changeJobData(JobStatusEnum.EXECUTING, "VM migrate job failed timed out. Fail this job.");
		                    	hctx.setCurrentStage(Stage.ERROR);
		                        break;
	                    	}
	                    case CANCELLED:
	                    	hctx.setCurrentStage(Stage.CANCELLED);
	                        break;
	                    default:
	                    	hctx.delayJob(PaasContext.getIntProperty("validate.migrate.delay", 60));
	                    	hctx.setCurrentStage(Stage.VALID_MIGRATE);
	                        break;
	                }
	            }
			}

			@Override
			public Entity describe() {
				
				return ValidateIAASJobTask.describe();
			}
        	
        },
        VALIDATE_DIAGNOSTIC(60) {// validate is always done within a normal OS
            public void process(FixAssetContext hctx) throws Exception {
            	
            	JSONObject jsonInput = hctx.getJsonInput();
            	boolean upgradefwonly = jsonInput.containsKey(JobConstants.UPGRADE_FW_ONLY)
			            && jsonInput.getBoolean(JobConstants.UPGRADE_FW_ONLY);
			    if(upgradefwonly){
			    	 hctx.setCurrentStage(Stage.ERROR);
			    	 return;
			    }
            	DiagnosticsTask task = new DiagnosticsTask();
                LCMState initialLCMState = hctx.getLCMStatus();
                if (task.execute(hctx, false)) {
                	String assetId = hctx.getJsonInput().getString(JobConstants.TARGETS);
                	JSONObject jsonResult = hctx.getJsonResult();
                	try {                		
            			LOG.INFO(this, "Asset health check execution " + assetId + " success");
            			String sql = String.format("insert into reparo_asset_job_latest (asset_id, job_name, job_id, job_status) values ('%s','%s','%s','%s') ON DUPLICATE KEY UPDATE job_id='%s', job_status='%s', ticket_id=null", assetId, "FixAssetJob",hctx.getJobId().toString(),"PASSED",hctx.getJobId().toString(),"PASSED");
                		int c = DBAccess.updateNewDB2(sql);                	
                		LOG.INFO(this, "faj logging "+assetId+">>>success "+c+" "+sql);
                		LOG.INFO(this, "Asset health check execution " + assetId + " set success "+c);
                		jsonResult.put(JobConstants.FAJ_RESULT_LOG, true);
                		hctx.setResult(jsonResult);
                	}catch(Exception e) {
                		LOG.ERROR(this, e, "faj logging "+assetId+">>>fail");
                	}
                    if (!hctx.isDone()) {                    	
                    	if(LCMState.Error.equals(initialLCMState)||LCMState.Repaired.equals(initialLCMState)){
                    		jsonResult.put(JobConstants.FAULTYMIGRATE_CHECK, false);
                    		JSONObject input = hctx.getJsonInput();
                    		boolean deleteComputeEnabled = DomainConfigManager.getInstance()
                        			.findDomainConfigValue(assetId, DomainConfigConstants.REMEDIATION_DELETE)==null?false:(Boolean)DomainConfigManager.getInstance()
                			.findDomainConfigValue(assetId, DomainConfigConstants.REMEDIATION_DELETE);

                    		if (hctx.hasNodeServer() && deleteComputeEnabled){
                    			jsonResult.put(JobConstants.FAULTYMIGRATE_SKIP_OFFBOARD, false);
                    			hctx.setResult(jsonResult);
                        		hctx.setCurrentStage(Stage.TRIGGER_MIGRATE);
                    		}else{
                    			hctx.setResult(jsonResult);
                    			hctx.setDoneAction(DoneAction.Healthy);
                        		hctx.setCurrentStage(Stage.DONE);
                    		}                    		
                    	}else{
                    		hctx.setDoneAction(DoneAction.Healthy);
                    		hctx.setCurrentStage(Stage.DONE);
                    	}
                    }
                } else {
                	String assetId = hctx.getJsonInput().getString(JobConstants.TARGETS);
                	try {    
                		JSONObject jsonResult = hctx.getJsonResult();
            			String ticketid = "";            			
            			LOG.INFO(this, "Asset health check execution " + assetId + " fail");
            			if(jsonResult.containsKey(JobConstants.BF_TICKET_ID)) {
            				ticketid = jsonResult.getString(JobConstants.BF_TICKET_ID);
            				if(StringUtils.isNotBlank(ticketid)) {            					
	        					String ticketNumber = TraceAndSnowService.getService().getScTaskTicketNumber(ticketid);
	        					if(StringUtils.isNotBlank(ticketNumber)) {
	        						ticketid = ticketNumber;
	        					}
	        					String rr = jsonInput.containsKey(JobConstants.RESERVED_RESOURCE)?jsonInput.getString(JobConstants.RESERVED_RESOURCE):null;
	        					try {	        						
		        					if(hctx.hasNodeServer() && !StringUtils.containsIgnoreCase(rr, "-ISO")) {
		        						String asset = jsonInput.getString(JobConstants.TARGETS);
		        						String sku = jsonInput.containsKey(JobConstants.SKU)?jsonInput.getString(JobConstants.SKU):null;
		        		            	String mfg = jsonInput.containsKey(JobConstants.MANUFACTURER)?jsonInput.getString(JobConstants.MANUFACTURER):null;
		        			            String mac = jsonInput.containsKey(JobConstants.MAC)?jsonInput.getString(JobConstants.MAC):null;
		        			            if(jsonResult.containsKey(StateConstants.NEW_LOM_MAC) && StringUtils.isNotBlank(jsonResult.getString(StateConstants.NEW_LOM_MAC))){
		        		                	mac = jsonResult.getString(StateConstants.NEW_LOM_MAC);
		        		                }
		        			            String ethmac = jsonInput.containsKey(JobConstants.ETHMAC)?jsonInput.getString(JobConstants.ETHMAC):null;
		        			            String assetid = jsonInput.getString(JobConstants.TARGETS);
		        		    			String rackid = StateServer.getInstance().getRack(assetid,SOURCE.CMS);
		        	        			BMC bmc = new BMC(rackid, asset, mfg, mac, ethmac, null, null, null);
		        						String triPxeBoot = "fail";		        			            
		        			            try {
		        			            	if(StringUtils.containsIgnoreCase(sku, "Dell-DCS7200I")){		        			            		            		            	
		        			    	            bmc.exeCommonIPMICommand("raw 0x00 0x08 0x03 0x08", 15, 2);
		        			                	Boolean.valueOf(BMCSPCIntegrationService.getInstance().bmcApi(bmc,BMCOperation.BMCRAWCOMMAND));		        			                	
		        			            	}		        			            	
		        						} catch (Exception ignore) {}
		        			            
		        			            boolean efi = false;
		        			    		try{
		        			    			Boolean cachedEFI = (Boolean)(CacheManager.getInstance().get("efi_"+assetId));
		        			    			if(cachedEFI==null) {  
		        			    				String res = StateServer.getInstance().getEFIOfAsset(assetId);
		        			    				if(StringUtils.isNotBlank(res)) {
		        			    					efi = Boolean.parseBoolean(res);
		        			    					CacheManager.getInstance().set("efi_"+assetId, efi, 24*3600);
		        			    				}
		        			        		}else {
		        			        			efi = cachedEFI;
		        			        		}		        			    			
		        			    		}catch(Exception ignore) {}
		        			    		try {
			        			            String localIpmiResp = bmc.exeCommonIPMICommand("chassis bootdev pxe"+(efi?" options=efiboot":""), 15, 2);		        			            
			        			            if(localIpmiResp!=null && localIpmiResp.toLowerCase().contains("device to pxe")){
			        			            	localIpmiResp = bmc.exeCommonIPMICommand("chassis power reset", 15, 1);
			        			            	if(localIpmiResp!=null && localIpmiResp.toLowerCase().contains("control: reset")){
			        			            		triPxeBoot = "success";
			        			            	}
			        			            }
		        			    		}catch(Exception ignore) {}
		        			            hctx.changeJobData(JobStatusEnum.EXECUTING, "Asset health check failed and there's opening ticket "+ticketid+". Trigger PXEboot to minios "+triPxeBoot);
		        			            
		        					}
	        					}catch(Exception ignore) {}
	        				}
            			}
            			String sql = String.format("insert into reparo_asset_job_latest (asset_id, job_name, job_id, job_status) values ('%s','%s','%s','%s') ON DUPLICATE KEY UPDATE job_id='%s', job_status='%s', ticket_id='%s'", assetId, "FixAssetJob",hctx.getJobId().toString(),"FAILED",hctx.getJobId().toString(),"FAILED",ticketid);
                		int c = DBAccess.updateNewDB2(sql);                		
                		LOG.INFO(this, "faj logging "+assetId+">>>success "+c+" "+sql);
                		LOG.INFO(this, "Asset health check execution " + assetId + " set fail "+c);
                		jsonResult.put(JobConstants.FAJ_RESULT_LOG, true);
                		hctx.setResult(jsonResult);
                	}catch(Exception e) {
                		LOG.ERROR(this, e, "faj logging "+assetId+">>>fail");
                	}
                    hctx.setCurrentStage(Stage.ERROR);
                }
	            JSONObject jsonResult = hctx.getJsonResult();
	            jsonResult.put(JobConstants.DIAGNOSTIC_DONE, true);
	            hctx.setResult(jsonResult);
            }
            public Entity describe() {
                Entity e = DiagnosticsTask.describe();
                return e;
            }
        },
        
        
        
        FW_UPGRADE(61) {
            public void process(FixAssetContext hctx) throws Exception {
            	JSONObject jsonResult = hctx.getJsonResult();
            	JSONObject jsonInput = hctx.getJsonInput();   
            	boolean noError = true;
            	boolean upgradefwonly = jsonInput.containsKey(JobConstants.UPGRADE_FW_ONLY)
			            && jsonInput.getBoolean(JobConstants.UPGRADE_FW_ONLY);
            	
            	String trigger = null;
    			try {
    				if (hctx!=null && hctx.getJobId()!=null){
    	        		String jobName = JobUtil.getJobName(hctx.getJobId().toString());
    	        		String jobOwner = hctx.getJobStateData().getOwner();        		
    	        		trigger = jobName+"_"+jobOwner;        		
    	        	}
    			}catch(Exception ignore) {}
    			
            	try{
            		String asset = jsonInput.getString(JobConstants.TARGETS);
	            	String mfg = jsonInput.containsKey(JobConstants.MANUFACTURER)?jsonInput.getString(JobConstants.MANUFACTURER):null;
		            String mac = jsonInput.containsKey(JobConstants.MAC)?jsonInput.getString(JobConstants.MAC):null;
		            if(jsonResult.containsKey(StateConstants.NEW_LOM_MAC) && StringUtils.isNotBlank(jsonResult.getString(StateConstants.NEW_LOM_MAC))){
	                	mac = jsonResult.getString(StateConstants.NEW_LOM_MAC);
	                }
		            String ethmac = jsonInput.containsKey(JobConstants.ETHMAC)?jsonInput.getString(JobConstants.ETHMAC):null;
		            String assetid = jsonInput.getString(JobConstants.TARGETS);
	    			String rackid = StateServer.getInstance().getRack(assetid,SOURCE.CMS);
        			BMC bmc = new BMC(rackid, asset, mfg, mac, ethmac, null, null, null);
                    String lomIP = jsonResult.containsKey(StateConstants.NEW_LOM_IP)?jsonResult.getString(StateConstants.NEW_LOM_IP):null;
                    if(StringUtils.isNotBlank(lomIP)){
                    	bmc.setLomIp(lomIP);
                    }
                    String ethip = bmc.getETHMACIP();
                    if (StringUtils.isBlank(ethip) && jsonResult.containsKey(JobConstants.ETHIP)) {
                        ethip = jsonResult.getString(JobConstants.ETHIP);
                    }

                    MiniOSIPMITool miniostool = new MiniOSIPMITool(lomIP, ethip);
        			Boolean saltIsOnline = SaltManager.getInstance().miniosIsOnline(asset);
        			
        			
        			try{
	        			boolean preserveData = jsonResult.containsKey(JobConstants.PRESERVE_DATA) && jsonResult.getBoolean(JobConstants.PRESERVE_DATA);
		            	if(!preserveData){			            		
		            		String sku = jsonInput.containsKey(JobConstants.SKU)?jsonInput.getString(JobConstants.SKU):null;	            				            		
		            		if(StringUtils.containsIgnoreCase(sku, "BD1G6-Hyve") || StringUtils.containsIgnoreCase(sku, "BD3G6-Hyve")){
		            			boolean success = false;
		            			boolean sshMinios = false;
		                        if (saltIsOnline) {                                
		                            int retry = 5;
		                            while (retry > 0) {
		                                String response = SaltManager.getInstance().runLocalShortJob(asset, "git_clone.sh",
		                                        "gitclone https://git.vip.ebay.com/dcts master flask-scripts", 30);
		                                if (!StringUtils.isBlank(response) && response.contains("done.")) {
		                                    success = true;
		                                    break;
		                                }else {
		                                	try {
		    	                            	 response = miniostool.sshMiniosExec("./git_clone.sh",
		    	                                         "gitclone https://git.vip.ebay.com/dcts master flask-scripts", 30, false);
		    	                                 if (!StringUtils.isBlank(response) && response.contains("done.")) {        	                                     
		    	                                     success = true;
		    	                                     break;
		    	                                 }
		                                	}catch(Exception ignore) {}
		                                }
		                                
		                                
		                                String command = "ls";
		                                String args = "./flask-scripts/Micron-drive-firmware-to-051.sh";
		                       		 	response = SaltManager.getInstance().runNormalCommandShortJob(asset,command,args,10);                             
		                                if (!StringUtils.isBlank(response) && response.contains("Micron-drive-firmware-to-051.sh") && !response.toLowerCase().contains("no such file or directory")) {                                    	
		    	                            success = true;
		    	                            break;
		                                }
		                                                                                        
		                                retry--;
		                                try {
		                                    Thread.sleep(60 * 1000);
		                                } catch (InterruptedException e) {
		                                    e.printStackTrace();
		                                }
		                            }
		
		                        }else {
		                    		String resp = miniostool.sshMiniosExec("ls", "", 5, false);                        		
		                    		if(StringUtils.isBlank(resp) || resp.startsWith("CONNERROR") || resp.startsWith("ERROR")) {
		                    			String errorMsg = "salt not available and not able to ssh to minios@"+bmc.getETHMACIP();
		                                hctx.changeJobData(JobStatusEnum.EXECUTING, errorMsg);                                    
		                    		}else {
		                    			hctx.changeJobData(JobStatusEnum.EXECUTING, "able to ssh to minios@"+bmc.getETHMACIP()+": "+resp+". start to do git clone.");
		                    			sshMinios = true;
		                                int retry = 5;
		                                while (retry > 0) {
		                                    String response = miniostool.sshMiniosExec("./git_clone.sh",
		                                            "gitclone https://git.vip.ebay.com/dcts master flask-scripts", 30, false);
		                                    if (!StringUtils.isBlank(response) && response.contains("done.")) {                                            
		                                        success = true;
		                                        break;
		                                    }                                        
		                                    String command = "ls";
		                                    String args = "./flask-scripts/Micron-drive-firmware-to-051.sh";
		                           		 	response = miniostool.sshMiniosExec(command,args,10, false);                             
		                                    if (!StringUtils.isBlank(response) && !StringUtils.containsIgnoreCase(response, "ERROR") && response.contains("Micron-drive-firmware-to-051.sh") && !response.toLowerCase().contains("no such file or directory")) {                                        	
		        	                            success = true;
		        	                            break;
		                                    }                                                                                                
		                                    retry--;
		                                    try {
		                                        Thread.sleep(60 * 1000);
		                                    } catch (InterruptedException e) {
		                                        e.printStackTrace();
		                                    }
		                                }
		                                                                   
		                    		}                        	  
		                        }
		                        if (!success) {
		                            String errorMsg = "git clone https://git.vip.ebay.com/dcts/flask-scripts failed due to salt job failed. skip fw upgrades in it.";
		                            hctx.changeJobData(JobStatusEnum.EXECUTING, errorMsg);
		                            noError = false;
		                        }else{
		                        	hctx.changeJobData(JobStatusEnum.EXECUTING, "git clone https://git.vip.ebay.com/dcts/flask-scripts completed successfully.");
		                        	int retryLimit = PaasContext.getIntProperty("burnin.flask.retry.limit", 5);
		                            String resp = null;
		                            int retry = 0;
		                            String command = "./flask-scripts/Micron-drive-firmware-to-051.sh";
		                            String args = "";
		                            while (retry < retryLimit) {
		                                if(sshMinios){
		                                	resp = miniostool.sshMiniosExec(command, args, 120, false);
		                                } else {
		                                	resp = SaltManager.getInstance().runNormalCommandShortJob(asset,command,args,120);
		                                }
		
		                                if (!StringUtils.isBlank(resp)) {
		                                    break;
		                                } else {
		                                    retry++;
		                                    Thread.sleep(5000);
		                                }
		                            }
		                            if (StringUtils.isBlank(resp) || StringUtils.containsIgnoreCase(resp, "Firmware Update failed")) {                                    
		                                hctx.changeJobData(JobStatusEnum.EXECUTING, "Failed to execute fw upgrade [" + resp + "]");    
		                                noError = false;
		                            } else{
		                            	hctx.changeJobData(JobStatusEnum.EXECUTING, "Fw upgrade succeed [" +resp + "]");
		                            }                                
		                        }
		            		}
		            	}
        			}catch(Exception ignore){}
        			
        			
        			
        			///////////////////////////
        			try{
	        			boolean preserveData = jsonResult.containsKey(JobConstants.PRESERVE_DATA) && jsonResult.getBoolean(JobConstants.PRESERVE_DATA);
		            	if(!preserveData){			            		
		            		String sku = jsonInput.containsKey(JobConstants.SKU)?jsonInput.getString(JobConstants.SKU):null;	            				            		
		            		
	            			boolean success = false;
	            			boolean sshMinios = false;
	                        if (saltIsOnline) {                                
	                            int retry = 5;
	                            while (retry > 0) {
	                                String response = SaltManager.getInstance().runNormalCommandShortJob(asset, "rm -rf fwupgrade; ./git_clone.sh",
	                                        "gitclone https://git.vip.ebay.com/dca master fwupgrade", 30);
	                                if (!StringUtils.isBlank(response) && response.contains("done.")) {
	                                    success = true;
	                                    break;
	                                }else {
	                                	try {
	    	                            	 response = miniostool.sshMiniosExec("rm -rf fwupgrade; ./git_clone.sh",
	    	                                         "gitclone https://git.vip.ebay.com/dca master fwupgrade", 30, false);
	    	                                 if (!StringUtils.isBlank(response) && response.contains("done.")) {        	                                     
	    	                                     success = true;
	    	                                     break;
	    	                                 }
	                                	}catch(Exception ignore) {}
	                                }
	                                
	                                
	                                String command = "ls ./fwupgrade/";
	                                String args = "";
	                       		 	response = SaltManager.getInstance().runNormalCommandShortJob(asset,command,args,10);                             
	                                if (!StringUtils.containsIgnoreCase(response, "No such file or directory")) {                                    	
	    	                            success = true;
	    	                            break;
	                                }else {
	                                	response = miniostool.sshMiniosExec(command, args, 10, false);
	                                	if (!StringUtils.containsIgnoreCase(response, "No such file or directory")) {                                    	
		    	                            success = true;
		    	                            break;
		                                }
	                                }
	                                                                                        
	                                retry--;
	                                try {
	                                    Thread.sleep(60 * 1000);
	                                } catch (InterruptedException e) {
	                                    e.printStackTrace();
	                                }
	                            }
	
	                        }else {
	                    		String resp = miniostool.sshMiniosExec("ls", "", 5, false);                        		
	                    		if(StringUtils.isBlank(resp) || resp.startsWith("CONNERROR") || resp.startsWith("ERROR")) {
	                    			String errorMsg = "salt not available and not able to ssh to minios@"+bmc.getETHMACIP();
	                                hctx.changeJobData(JobStatusEnum.EXECUTING, errorMsg);                                    
	                    		}else {
	                    			hctx.changeJobData(JobStatusEnum.EXECUTING, "able to ssh to minios@"+bmc.getETHMACIP()+": "+resp+". start to do git clone.");
	                    			sshMinios = true;
	                                int retry = 5;
	                                while (retry > 0) {
	                                    String response = miniostool.sshMiniosExec("rm -rf fwupgrade; ./git_clone.sh",
	                                            "gitclone https://git.vip.ebay.com/dca master fwupgrade", 30, false);
	                                    if (!StringUtils.isBlank(response) && response.contains("done.")) {                                            
	                                        success = true;
	                                        break;
	                                    }                                        
	                                    String command = "ls ./fwupgrade/";		                                    
	                           		 	response = miniostool.sshMiniosExec(command,"",10, false);                             
	                                    if (!StringUtils.containsIgnoreCase(response, "No such file or directory")) {                                        	
	        	                            success = true;
	        	                            break;
	                                    }                                                                                                
	                                    retry--;
	                                    try {
	                                        Thread.sleep(60 * 1000);
	                                    } catch (InterruptedException e) {
	                                        e.printStackTrace();
	                                    }
	                                }
	                                                                   
	                    		}                        	  
	                        }
	                        if (!success) {
	                            String errorMsg = "git clone https://git.vip.ebay.com/dca/fwupgrade failed due to salt job failed. skip fw upgrades in it.";
	                            hctx.changeJobData(JobStatusEnum.EXECUTING, errorMsg);		                            
	                        }else if (StringUtils.isBlank(sku)) {		                        	
	                            hctx.changeJobData(JobStatusEnum.EXECUTING, "no valid sku detected for this asset. skip fw scan.");		                            
	                        }else{
	                        	hctx.changeJobData(JobStatusEnum.EXECUTING, "git clone https://git.vip.ebay.com/dca/fwupgrade completed successfully.");
	                        	
	                        	String command = "ls ./fwupgrade/"+sku.toUpperCase()+"/auto.sh";
                                String args = "";
                       		 	String response = null;
	                        	if(sshMinios) {
	                        		response = miniostool.sshMiniosExec(command,args,10, false);
	                        		if(StringUtils.isBlank(response)) {
	                        			response = SaltManager.getInstance().runNormalCommandShortJob(asset,command,args,10);
	                        		}
	                        	}else {
	                        		response = SaltManager.getInstance().runNormalCommandShortJob(asset,command,args,10);
	                        		if(StringUtils.isBlank(response)) {
	                        			response = miniostool.sshMiniosExec(command,args,10, false);
	                        		}
	                        	}
	                        	
	                        	
	                        	if(StringUtils.isNotBlank(response) && !StringUtils.containsIgnoreCase(response, "No such file or directory")) {
		                            String resp = null;
		                            command = "chmod +x ./fwupgrade/"+sku.toUpperCase()+"/auto.sh; ./fwupgrade/"+sku.toUpperCase()+"/auto.sh";
		                            args = "";
	                                if(sshMinios){
	                                	resp = miniostool.sshMiniosExec(command, args, 1800, false);
	                                } else {
	                                	resp = SaltManager.getInstance().runNormalCommandShortJob(asset,command,args,1800);
	                                }
	                                if(StringUtils.length(resp)>100000) {
	                                	resp = StringUtils.substring(resp, 0, 10000) + "..." + StringUtils.substring(resp, StringUtils.length(resp) - 35000);
	                                }
	                                if(StringUtils.containsIgnoreCase(resp, "upgrade skipped or failed") || StringUtils.startsWithIgnoreCase(resp, "ERROR:") || StringUtils.startsWithIgnoreCase(resp, "CONNERROR") || StringUtils.containsIgnoreCase(resp, "auto.sh: not found")) {
	                                	hctx.changeJobData(JobStatusEnum.EXECUTING, "auto upgrade script executed but failed [" + resp + "]", 50000);		                                	
	                                }else {
		                                hctx.changeJobData(JobStatusEnum.EXECUTING, "auto upgrade script executed with response [" + resp + "]", 50000);
		                                hctx.changeJobData(JobStatusEnum.EXECUTING, "checking if system finished rebooting...");
		                                for(int i = 0; i<15; i++) {
		                                	Thread.sleep(60000);
		                                	
		                                	boolean isInMiniOS = bmc.inMinios(false, true);
		                                	if(!isInMiniOS && i == 14) {
		                                		isInMiniOS = bmc.inMinios(true, true);
		                                	}
		                                	
		            			            if(isInMiniOS) {
		            			            	hctx.changeJobData(JobStatusEnum.EXECUTING, "system is back into minios. continue to next step.");
		            			            	break;
		            			            }else {
		            			            	hctx.changeJobData(JobStatusEnum.EXECUTING, "system is not in minios yet. waiting for next check...");
		            			            }
		                                }
	                                }
	                                		                                
	                        	}else {
	                        		hctx.changeJobData(JobStatusEnum.EXECUTING, "no auto script detected for this sku. skip fw upgrade. response is " + response);			                            
	                        	}		                        	
	                        	                            
	                        }
		            		
		            	}
        			}catch(Exception ignore){}
        			
        			///////////////////////////
        			String bmcVersion = jsonResult.containsKey(JobConstants.BMC_VERSION)?jsonResult.getString(JobConstants.BMC_VERSION):"";
		    		String biosVersion = jsonResult.containsKey(JobConstants.BIOS_VERSION)?jsonResult.getString(JobConstants.BIOS_VERSION):"";
		    		try {
			    		if(StringUtils.isBlank(bmcVersion) || StringUtils.isBlank(biosVersion)) {
	    		    		ICMSEntity assetEntity = CMSUpdate.getAssetServer(assetid);
							String bmcInfo = assetEntity.getFieldValue("bmc").toString();
							JSONObject bmcJson = JSONObject.fromObject(bmcInfo);
							bmcVersion = bmcJson.getString("bmc_version");
							String biosInfo = assetEntity.getFieldValue("bios").toString();
							JSONObject biosJson = JSONObject.fromObject(biosInfo);
							biosVersion = biosJson.getString("bios_version");
			    		}
		    		
						if(StringUtils.isBlank(bmcVersion) || StringUtils.isBlank(biosVersion)) {
							EntityResult assetresult = StateServer.getInstance().asset(null, assetid, SOURCE.DEFAULT);
	            			SKUReport skureport = new SKUReport(rackid, assetresult.getSingle());                			
	                        skureport.run(trigger);
	                        String payload = skureport.getPayload();  
	    		    		EntityResult yamlEntityResult = ConverterUtils.convertYaml(payload, assetid);	                                
	                        Entity yamlEntity = yamlEntityResult.getSingle();	                                
	                        bmcVersion = yamlEntity.contains(FactsEnum.BMC_VERSION.getKey()) ? 
	                                yamlEntity.get(FactsEnum.BMC_VERSION.getKey()) : "";
	                        biosVersion = yamlEntity.contains(FactsEnum.BIOS_VERSION.getKey()) ? 
	                                yamlEntity.get(FactsEnum.BIOS_VERSION.getKey()) : "";
						}
		    		}catch(Exception ignore) {}
		    		if(StringUtils.isNotBlank(bmcVersion) && StringUtils.isNotBlank(biosVersion)) {
						jsonResult.put(JobConstants.BMC_VERSION,bmcVersion);
	                    jsonResult.put(JobConstants.BIOS_VERSION,biosVersion);
	                	hctx.setResult(jsonResult); 
		    		}
		    		
            		String[] types = new String[]{"BMC","BIOS"};
            		for (String type:types){
            			try{
	            			Entity skuEntity = StateServer.getInstance().skuConfigDetailOnAsset(asset, type);
	                        if (skuEntity!=null){
	            	    		String configdetail = skuEntity.getAll().toString();
	            	    		if (upgradefwonly || (configdetail!=null && (configdetail.indexOf("\"auto_upgrade\":\"true\"")>-1 || configdetail.indexOf("\"auto_upgrade\":true")>-1))){
	            	    			JSONObject config = JSONObject.fromObject(skuEntity.get("configurationDetails").toString());
	            		    		String defaultVersion = config.getJSONObject("firmwareVersion").getString("default");
	            		    		if(StringUtils.isBlank(defaultVersion)){
	            		    			hctx.changeJobData(JobStatusEnum.EXECUTING, "default version to upgrade is blank. skip.");
	            		    			continue;
	            		    		}
	                            	
	            		    		if(type.equals("BMC") && StringUtils.isNotBlank(bmcVersion) && StringUtils.containsIgnoreCase(defaultVersion, bmcVersion) ){	            		    			
	            		    			hctx.changeJobData(JobStatusEnum.EXECUTING, "current BMC version is already same with target "+bmcVersion+". skip.");
	            		    			continue;
	            		    		}else if(type.equals("BIOS") && StringUtils.isNotBlank(biosVersion) && StringUtils.containsIgnoreCase(defaultVersion, biosVersion)){
	            		    			hctx.changeJobData(JobStatusEnum.EXECUTING, "current BIOS version is already same with target "+biosVersion+". skip.");
	            		    			continue;
	            		    		}
	            		    		
	            		    		String upgradeUrl = config.getJSONObject("firmwareVersion").getString("upgrade_script");
	            		    		if(StringUtils.isNotBlank(upgradeUrl)){
	            		    			String upgradeFile = upgradeUrl;
	            		    			if(upgradeUrl.lastIndexOf("/")>-1 && upgradeUrl.lastIndexOf("/")<(upgradeUrl.length()-1)){
	            		    				upgradeFile = upgradeUrl.substring(upgradeUrl.lastIndexOf("/")+1); 
	            		    			}
	            		    			if(StringUtils.isNotBlank(upgradeFile)){
		    	                        	hctx.changeJobData(JobStatusEnum.EXECUTING, "start to execute "+upgradeUrl);
		    	                        	String resp = null;		
		    	                        	String command = "wget "+upgradeUrl+" && chmod +x "+upgradeFile+" && ./"+upgradeFile;
		    	                        	if(saltIsOnline){
			                                	resp = SaltManager.getInstance().runNormalCommandShortJob(asset,command,"",600);
		    	                        	}else{
		    	                        		resp = miniostool.sshMiniosExec(command, "", 600, false);
		    	                        	}
			                                if (StringUtils.isBlank(resp) || StringUtils.containsIgnoreCase(resp, "failed")) {                                    
		    	                                hctx.changeJobData(JobStatusEnum.EXECUTING, "Failed to execute fw upgrade [" + resp + "]", 100000);
		    	                                noError = false;
		    	                            } else{
		    	                            	hctx.changeJobData(JobStatusEnum.EXECUTING, "Fw upgrade succeed [" +resp + "]", 100000);
		    	                            }                                
	            		    			}
	            		    		}
	            	    		}
	                        } 
            			}catch(Exception ignore){}
            		}            		
            	}catch(Exception ignore){}
            	
			    if(upgradefwonly){
			    	restoreIPMIPassword(hctx);
			    	if(noError){
			    		hctx.setCurrentStage(Stage.DONE);
			    	}else{
			    		hctx.setCurrentStage(Stage.ERROR);
			    	}
            	}else{
            		/////////////////
            		boolean payloadError = false;
            		boolean biosError = false;
            		String biosErrorMsg = "";
        			try{
            			String assetid = jsonInput.getString(JobConstants.TARGETS);
            			EntityResult assetresult = StateServer.getInstance().asset(null, assetid, SOURCE.DEFAULT);
            			String rackid = StateServer.getInstance().getRack(assetid,SOURCE.CMS);
            			SKUReport skureport = new SKUReport(rackid, assetresult.getSingle());                			
                        skureport.run(trigger);
                        String payload = skureport.getPayload();  
                        
                        if (skureport.hasHardwareFaultSkipRaid()){
                    		payloadError = true;
                    	}else if (!skureport.hasHardwareFaultSkipRaid() && StringUtils.isNotBlank(payload)){
                    		AssetHWFaultsDAO.instance().closeFault(assetid, FaultComponent.SKU, "payload_validation", true);
                    	}else if(skureport.hasHardwareFaultSkipRaid() && StringUtils.isNotBlank(payload)) {
                    		AssetHWFaultsDAO.instance().addFault(assetid, FaultComponent.SKU, "payload validation failed. mismatch with wisb detected: "+skureport.getHWFaultsDetails(), "payload_validation", "1");
                    	}
                        
                        if (StringUtils.isNotBlank( (biosErrorMsg = hctx.biosCheck()))){
                        	jsonResult.put(JobConstants.FAIL_STAGE,"6.1 BIOS Validation");
                        	hctx.setResult(jsonResult);
                        	biosError = true;
                        	//AssetHWFaultsDAO.instance().addFault(assetid, FaultComponent.SKU, "payload validation failed. mismatch with wisb detected: "+skureport.getHWFaultsDetails(), "payload_validation", "1");
                        }else{	 
                        	if(LCMState.Repaired.equals(hctx.getLCMStatus()) && StringUtils.isBlank(payload)) {
                        		restoreIPMIPassword(hctx);                        					                	
		                		jsonResult.put(JobConstants.FAIL_STAGE,"6. SKU Validation");
                            	hctx.setResult(jsonResult);
            					hctx.changeJobData(JobStatusEnum.EXECUTING, "payload validation failed as payload is empty");
            					hctx.setCurrentStage(Stage.ERROR);            					
                                return;
            				}
                            //jsonResult.put(JobConstants.FIXASSET_PAYLOAD, payload);
                			EntityResult yamlEntityResult = ConverterUtils.convertYaml(payload, assetid);	                                
                            Entity yamlEntity = yamlEntityResult.getSingle();	                                
                            String bmcVersion = yamlEntity.contains(FactsEnum.BMC_VERSION.getKey()) ? 
                                    yamlEntity.get(FactsEnum.BMC_VERSION.getKey()) : "";
                            String biosVersion = yamlEntity.contains(FactsEnum.BIOS_VERSION.getKey()) ? 
                                    yamlEntity.get(FactsEnum.BIOS_VERSION.getKey()) : "";
                            jsonResult.put(JobConstants.BMC_VERSION,bmcVersion);
                            jsonResult.put(JobConstants.BIOS_VERSION,biosVersion);
                        	hctx.setResult(jsonResult);                            
                        }
                        
                        
                        
        			}catch(Exception ignore){}
                    
                    
        			if(biosError){
        				restoreIPMIPassword(hctx);
        				LCMState state = hctx.getLCMStatus();  
        				if(LCMState.Error.equals(state) && hctx.hasNodeServer()){
        					if(payloadError) {
        						hctx.changeJobData(JobStatusEnum.EXECUTING, "payload validation failed. Skip following tests.");        						
        					}else {
        						hctx.changeJobData(JobStatusEnum.EXECUTING, "bios validation failed. Skip following tests.");        						
                    			jsonResult.put(JobConstants.BIOS_CHECK, biosErrorMsg);
        					}
        					jsonResult.put(JobConstants.FAULTYMIGRATE_SKIP_OFFBOARD, true);
                			jsonResult.put(JobConstants.FAULTYMIGRATE_CHECK, true);
                			hctx.setResult(jsonResult);
                    		hctx.setCurrentStage(Stage.TRIGGER_MIGRATE);
                    		return;
                    	}else{
                    		if(hctx.hasNodeServer()) {
                    			try {
                        			PowerCycleTask task2 = new PowerCycleTask();
                        			if(payloadError) {
                        				hctx.changeJobData(JobStatusEnum.EXECUTING, "payload validation failed. Skip following tests and try reboot...");                												
                					}else {
                						hctx.changeJobData(JobStatusEnum.EXECUTING, "bios validation failed. Skip following tests and try reboot...");        						
                            			jsonResult.put(JobConstants.BIOS_CHECK, biosErrorMsg);
                            			hctx.setResult(jsonResult);
                					}        		                	
        		                    if (task2.execute(hctx)) {		                       	                        	
        	                            hctx.setCurrentStage(Stage.VALID_POWER_CYCLE2);	      
        	                            return;
        		                    }else {
        		                    	hctx.changeJobData(JobStatusEnum.EXECUTING, "reboot kick off failed.");
        		                    }
                    			}catch(Exception ignore) {}
                    		}
                    		if(payloadError) {
                    			hctx.changeJobData(JobStatusEnum.EXECUTING, "payload validation failed. Skip following tests.");        						        					
        					}else {
        						hctx.changeJobData(JobStatusEnum.EXECUTING, "bios validation failed. Skip following tests.");        						
                    			jsonResult.put(JobConstants.BIOS_CHECK, biosErrorMsg);
                    			hctx.setResult(jsonResult);
        					}                        	
                        	hctx.setCurrentStage(Stage.VALIDATE_DIAGNOSTIC);	                            		                            		
                    		return;
                    	}
        			}else{
        				if(payloadError) {
        					hctx.changeJobData(JobStatusEnum.EXECUTING, "payload validation failed but continue with following tests"); 
        				}else {
        					hctx.changeJobData(JobStatusEnum.EXECUTING, "payload validation passed."); 
        				}
                        hctx.setCurrentStage(Stage.HWVALIDATION_TEST);                        
                        return;
                          
        			}            		
            	}
            	
//            	int perc = hctx.getFWUpgradePercentage();
//            	Random randomGenerator = new Random();
//                int randomInt = randomGenerator.nextInt(100);
//                if (perc>randomInt && hctx.isFWUpgradeEnabled()) {                	
//                	hctx.changeJobData(JobStatusEnum.EXECUTING, 
//                            String.format("The asset is arranged to take firmware auto upgrade."));  
//	        		RunFWUpgradeJobTask task = new RunFWUpgradeJobTask();
//	                if (task.execute(hctx)) {
//	                    if (!hctx.isDone()) {
//	                    	hctx.delayJob(PaasContext.getIntProperty("job.fwupgrade.delay", 60));
//	                        hctx.setCurrentStage(Stage.VALIDATE_FW_UPGRADE);
//	                    }
//	                } else {
//	                	hctx.changeJobData(JobStatusEnum.EXECUTING, "FW upgrade kicked off failed. Skipped.");	                	
//	                    hctx.setCurrentStage(Stage.HWVALIDATION_TEST);
//	                }   
//                	hctx.setCurrentStage(Stage.HWVALIDATION_TEST);
//                }else{
//                	hctx.changeJobData(JobStatusEnum.EXECUTING, "The asset is arranged to skip fw upgrade");
                    // fix me
                    // This is the workaround for salt delayed-status update issue. See ticket
                    // https://jirap.corp.ebay.com/browse/INFRAOPS-3975
                    // After that ticket is resolved, we can safely remove the workaround.                	
//                    hctx.setCurrentStage(Stage.HWVALIDATION_TEST);
//                }
            }
            public Entity describe() {
                Entity e = RunFWUpgradeJobTask.describe();
                DescribeUtils.noteDelay(e, PaasContext.getIntProperty("job.fwupgrade.delay", 60));
                return e;
            }
	    },
	    
	    
	    VALIDATE_FW_UPGRADE(62) {
	        public void process(FixAssetContext hctx) throws Exception {
	        	ValidateReparoJobTask task = new ValidateReparoJobTask();
	        	ExecutionStatus jobStatus = task.execute(hctx);
	        	JSONObject jsonResult = hctx.getJsonResult();
	            switch(jobStatus) {
	            case COMPLETED: 
	                if (!hctx.isDone()) {	                	
                		String jobid = jsonResult.getString(JobConstants.CHILD_JOB_ID);
                		hctx.changeJobData(JobStatusEnum.EXECUTING, "FW upgrade succeeded: " + jobid);
                		hctx.setResult(jsonResult);
                    	hctx.changeJobData(JobStatusEnum.EXECUTING, "Contitnue with HW validation test...");
                    	hctx.setCurrentStage(Stage.HWVALIDATION_TEST);
                			                
	                }
	                
	                break;
	            case FAILED:
	            case UNKNOWN:
	            case WARNING:
	            	if (!hctx.isDone()) {	            		
	            		hctx.changeJobData(JobStatusEnum.EXECUTING, "FW upgrade job failed. Contitnue with HW validation test...");
                    	hctx.setCurrentStage(Stage.HWVALIDATION_TEST);
	            	}
	                break;
	            case CANCELLED:  
	                if (!hctx.isDone()) {	                	
	                    hctx.setCurrentStage(Stage.CANCELLED);
	                }
	                break;
	            default: 
	                if (!hctx.isDone()) {
	                	int inteval = PaasContext.getIntProperty("job.fwupgrade.delay", 300);
	                	hctx.changeJobData(JobStatusEnum.EXECUTING, 
	                			"FW upgrade in progress. wait to check: " + Integer.toString(inteval) + " secs.");
	                	hctx.delayJob(inteval);
	                	hctx.setCurrentStage(Stage.VALIDATE_FW_UPGRADE);
	                }
	                break;
	            }
	            
	        }
	        public Entity describe() {
	            Entity e = ValidateReparoJobTask.describe();
	            return e;
	        }
	    },
	    
	    
	    
	    
	    SIMULATE_PROVISION_TEST(70) {
            public void process(FixAssetContext ctx) throws Exception {
            	JSONObject jsonResult = ctx.getJsonResult();
            	boolean preserveData = jsonResult.containsKey(JobConstants.PRESERVE_DATA) && jsonResult.getBoolean(JobConstants.PRESERVE_DATA);
            	JSONObject jsonInput = ctx.getJsonInput();
            	String sku = jsonInput.containsKey(JobConstants.SKU)?jsonInput.getString(JobConstants.SKU):null;
            	String assetid = jsonInput.getString(JobConstants.TARGETS);
            	if (preserveData || "P1G5-Dell-DCS6430G-CFG".equalsIgnoreCase(sku) || "P2G5-Dell-DCS6430G-CFG".equalsIgnoreCase(sku) || !ctx.isProvisionSimulationEnabled()) { 
                	ctx.changeJobData(JobStatusEnum.EXECUTING, "provision simulate test disabled on this asset.");
                	LCMState state = ctx.getLCMStatus();    
                    
                    if(preserveData){                                     
                        ctx.setCurrentStage(Stage.POWER_CYCLE);    
                    } else {
                    	LCMState initialLCMState = ctx.getLCMStatus();
                    	if(LCMState.Error.equals(initialLCMState) && ctx.hasVMOnHV()){
                    		jsonResult.put(JobConstants.FAULTYMIGRATE_SKIP_OFFBOARD, true);
                			jsonResult.put(JobConstants.FAULTYMIGRATE_CHECK, true);
                			ctx.setResult(jsonResult);
                			ctx.setCurrentStage(Stage.TRIGGER_MIGRATE);
                    		return;
                    	}else {
	                    	if(ctx.hasNodeServer()){		                			
	                			if(ctx.isCassini()){
	                    			ctx.setCurrentStage(Stage.CASSINI_REIMAGE);
	                    		}else{
	                    			ctx.setCurrentStage(Stage.REIMAGE_SETUP_TEST);
	                    		}
	                		}else{
	                			ctx.changeJobData(JobStatusEnum.EXECUTING, "No nodeserver detected, continue validating diagnostic...");
	                        	ctx.setCurrentStage(Stage.VALIDATE_DIAGNOSTIC);		                			
	                		}
                    	}
                    }
                	return;
                }else{
	                HWValidationExecuteTestTask task = new HWValidationExecuteTestTask();
	                if (task.execute(ctx, "./hw-diag/provision/provision_simulate_test.sh", "run", false)) {
	                    if (!ctx.isDone()) {
	                    	ctx.changeJobData(JobStatusEnum.EXECUTING, "Provision simulate test kicked off successfully. Wait to validate result...");
	                        ctx.setCurrentStage(Stage.SIMULATE_PROVISION_TEST_VALIDATION);
	                    }
	                } else {
	                	ctx.changeJobData(JobStatusEnum.EXECUTING, "Provision simulate test kicked off failed.");
	                	LCMState state = ctx.getLCMStatus();    
	                    if(preserveData){                                     
	                        ctx.setCurrentStage(Stage.POWER_CYCLE);    
	                    } else {
	                    	if(LCMState.Error.equals(state) && ctx.hasVMOnHV()){
	                    		jsonResult.put(JobConstants.FAULTYMIGRATE_SKIP_OFFBOARD, true);
	                			jsonResult.put(JobConstants.FAULTYMIGRATE_CHECK, true);
	                			ctx.setResult(jsonResult);
	                			ctx.setCurrentStage(Stage.TRIGGER_MIGRATE);
	                    		return;
	                    	}else {
		                    	if(ctx.hasNodeServer()){		                			
		                			if(ctx.isCassini()){
		                    			ctx.setCurrentStage(Stage.CASSINI_REIMAGE);
		                    		}else{
		                    			ctx.setCurrentStage(Stage.REIMAGE_SETUP_TEST);
		                    		}
		                		}
		                		else{
		                			ctx.changeJobData(JobStatusEnum.EXECUTING, "No nodeserver detected, continue validating diagnostic...");
		                        	ctx.setCurrentStage(Stage.VALIDATE_DIAGNOSTIC);		                			
		                		}	
	                    	}   
                    	}
	                	
	                }
                }
            }
            public Entity describe() {
                return HWValidationExecuteTestTask.describe();
            }
        },
        
        SIMULATE_PROVISION_TEST_VALIDATION(71) {
            public void process(FixAssetContext ctx) throws Exception {
                HWValidationCheckResponseTask task = new HWValidationCheckResponseTask();
                JobConstants.TASKSTATUS status = task.execute(ctx, "./hw-diag/provision/provision_simulate_test.sh", "check", false);
                switch (status) {
                case COMPLETED: 
                    if (!ctx.isDone()) {
                        final JSONObject jsonResult = ctx.getJsonResult();
                        if (jsonResult.containsKey(JobConstants.HWValidation_RESULT)){
                        	String result = jsonResult.getString(JobConstants.HWValidation_RESULT);
                        	if(StringUtils.isNotBlank(result)){
                        		if(result.toLowerCase().contains("{\"bootorder_set\":\"true\"}")){                        			
                        			try{
                        				JSONObject jsonInput = ctx.getJsonInput();
            							String mfg = jsonInput.containsKey(JobConstants.MANUFACTURER)?jsonInput.getString(JobConstants.MANUFACTURER):null;
            				            String mac = jsonInput.containsKey(JobConstants.MAC)?jsonInput.getString(JobConstants.MAC):null;
            				            if(jsonResult.containsKey(StateConstants.NEW_LOM_MAC) && StringUtils.isNotBlank(jsonResult.getString(StateConstants.NEW_LOM_MAC))){
            			                	mac = jsonResult.getString(StateConstants.NEW_LOM_MAC);
            			                }
            				            String ethmac = jsonInput.containsKey(JobConstants.ETHMAC)?jsonInput.getString(JobConstants.ETHMAC):null;
            				            String bmcip = jsonInput.containsKey(JobConstants.BMC_IP)?jsonInput.getString(JobConstants.BMC_IP):null;
            				            String assetid = jsonInput.getString(JobConstants.TARGETS);
            			    			String rackid = StateServer.getInstance().getRack(assetid,SOURCE.CMS);
            				            BMC lomdetails = new BMC(rackid, assetid, mfg, mac, ethmac, null, bmcip, null);
            				            String lomIP = jsonResult.containsKey(StateConstants.NEW_LOM_IP)?jsonResult.getString(StateConstants.NEW_LOM_IP):null;
            			                if(StringUtils.isNotBlank(lomIP)){
            			                	lomdetails.setLomIp(lomIP);
            			                }
            				            lomdetails.exeCommonIPMICommand("chassis bootdev disk", 15, 2);
            							lomdetails.exeCommonIPMICommand("chassis power reset", 15, 2);
            							String sol = lomdetails.solActivate(600, false, "grub", null);
            							if(sol!=null && sol.length()>300){
            								sol = "..."+sol.substring(sol.length()-300);
            							}
            							ctx.changeJobData(JobStatusEnum.EXECUTING, "boot test sol is: "+sol);
            							if(StringUtils.isNotBlank(sol) && sol.toLowerCase().contains("grub")){
            								ctx.changeJobData(JobStatusEnum.EXECUTING, "Provision simulate test passed.");
            								jsonResult.put(JobConstants.BOOTORDER_CHECK,true);
            			                    ctx.setResult(jsonResult);
            							}else if(StringUtils.isNotBlank(sol) && !"[SOL Session operational. Use ~? for help]".equalsIgnoreCase(sol.trim())){
            								try{
            									Pattern pattern = Pattern.compile("(.*)minios-[a-zA-Z0-9]+ login(.*)", Pattern.DOTALL);
            			                        Matcher match = pattern.matcher(sol);
            			                        if(match.matches()){
            			                        	jsonResult.put(JobConstants.BOOTORDER_LOGICALFIX,true);
            			                        }
            								}catch(Exception ignore){}
            								
            								ctx.changeJobData(JobStatusEnum.EXECUTING, "Provision simulate test failed");
            								jsonResult.put(JobConstants.BOOTORDER_CHECK,false);
            								jsonResult.put(JobConstants.FAIL_STAGE,"8. Provision Simulation");            			            		
            			                    ctx.setResult(jsonResult);
            							}
            							AssetHWFaultsDAO.instance().closeFault(assetid, FaultComponent.DISK, "privision_simulate_test", true);
            						}catch(Exception ignore){}
                        			
                        			                        			
                        		}else if(result.contains("\"rootdisk_error\":\"")){
                        			result = result.substring(result.indexOf("\"rootdisk_error\":\"")+"\"rootdisk_error\":\"".length());
                        			if(result.indexOf("\"")>0){
	                        			result = result.substring(0, result.indexOf("\""));
	                        			if(result.toLowerCase().contains("dd failed")){
		//                        			JsonParser jParser = new JsonParser();
		//                        			JsonObject r = jParser.parse(result).getAsJsonObject();
		//                        			String error = r.get("rootdisk_error").getAsString();
		                        			JSONObject jsonInput = ctx.getJsonInput();
		                        			String assetid = jsonInput.getString(JobConstants.TARGETS);
				                    		AssetHWFaultsDAO.instance().addFault(assetid, FaultComponent.DISK, result.replace("{", "").replace("}", ""), "privision_simulate_test","1");
	                        			}
                        			}
                        		}
                        	}                            
                        } 
                        
                        if(!jsonResult.containsKey(JobConstants.BOOTORDER_CHECK)){
                        	ctx.changeJobData(JobStatusEnum.EXECUTING, "Provision simulate test execution failed. skip.");
                        	jsonResult.put(JobConstants.BOOTORDER_EXECUTION_FAIL,true);
                        	jsonResult.put(JobConstants.FAIL_STAGE,"8. Provision Simulation");
                        	ctx.setResult(jsonResult);
                        }
                        
                    	LCMState state = ctx.getLCMStatus();    
                    	if(LCMState.Error.equals(state) && ctx.hasVMOnHV()){
                    		jsonResult.put(JobConstants.FAULTYMIGRATE_SKIP_OFFBOARD, true);
                			jsonResult.put(JobConstants.FAULTYMIGRATE_CHECK, true);
                			ctx.setResult(jsonResult);
                			ctx.setCurrentStage(Stage.TRIGGER_MIGRATE);
                    		return;
                    	}else {
	                        if(ctx.hasNodeServer()){		                			
	                			if(ctx.isCassini()){
	                    			ctx.setCurrentStage(Stage.CASSINI_REIMAGE);
	                    		}else{
	                    			ctx.setCurrentStage(Stage.REIMAGE_SETUP_TEST);
	                    		}
	                		}else{
	                			ctx.changeJobData(JobStatusEnum.EXECUTING, "No nodeserver detected, continue validating diagnostic...");
	                        	ctx.setCurrentStage(Stage.VALIDATE_DIAGNOSTIC);		                			
	                		}
                    	}
                        
                                                  
                    }
                    break;
                case ERROR: case TIMEOUT:
                    if (!ctx.isDone()) {
                    	ctx.changeJobData(JobStatusEnum.EXECUTING, "Provision simulate test execution failed. skip.");
                    	
                    	LCMState state = ctx.getLCMStatus();    
                        
                        if(LCMState.Error.equals(state) || LCMState.Registered.equals(state)){                                     
                            ctx.setCurrentStage(Stage.POWER_CYCLE);    
                        } else {
                        	if(ctx.hasNodeServer()){		                			
                    			if(ctx.isCassini()){
                        			ctx.setCurrentStage(Stage.CASSINI_REIMAGE);
                        		}else{
                        			ctx.setCurrentStage(Stage.REIMAGE_SETUP_TEST);
                        		}
                    		}
                    		else{
                    			ctx.changeJobData(JobStatusEnum.EXECUTING, "No nodeserver detected, continue validating diagnostic...");
                            	ctx.setCurrentStage(Stage.VALIDATE_DIAGNOSTIC);		                			
                    		}
                        } 
                    }
                    break;
                case CANCELLED:
                    if (!ctx.isDone()) {
                        ctx.setCurrentStage(Stage.CANCELLED);
                    }
                    break;
                default: {
                    if (!ctx.isDone()) {
                        ctx.delayJob(PaasContext.getIntProperty("job.validation.delay", 60));
                        ctx.setCurrentStage(Stage.SIMULATE_PROVISION_TEST_VALIDATION);
                    }
                    break;
                }
            }
            }
            public Entity describe() {
                return HWValidationCheckResponseTask.describe();
            }
        }, 
	    
        
        HWVALIDATION_TEST(63) {
            public void process(FixAssetContext hctx) throws Exception {
                	
                hctx.changeJobData(JobStatusEnum.EXECUTING,
                        String.format("The asset is arranged to take hw-valiation test"));
                
                /* Run for hadoop domain temporarily */
                JSONObject jsonResult = hctx.getJsonResult();
                boolean runHW = hctx.isHWValidationEnabled();
                jsonResult.put(JobConstants.RUN_HWVALIDATION, runHW);
                hctx.setResult(jsonResult);
                LOG.INFO(this, "Asset should run HWVALIDATION TEST: " + runHW);
                
                LCMState state = hctx.getLCMStatus();
                if(!isTriggerByReparo(hctx.getJobStateData().getOwner()) && LCMState.Repaired.equals(state)){
                    jsonResult.put(JobConstants.IGNORE_HISTORY,true);
                    hctx.setResult(jsonResult);
                }
                RunHWValidationJobTask task = new RunHWValidationJobTask();
                JSONObject jsonInput = hctx.getJsonInput();
                String assetid = jsonInput.getString(JobConstants.TARGETS);
                String key = assetid+"hwvalidation-log"+new Date().getTime();;                
                jsonResult.put(JobConstants.LOG_KEY,key);
                hctx.setResult(jsonResult);
                boolean preserve = false;
                if (jsonResult.containsKey(JobConstants.PRESERVE_DATA) && jsonResult.getBoolean(JobConstants.PRESERVE_DATA)) {
                	preserve = true;
                }else if (jsonInput.containsKey(JobConstants.PRESERVE_DATA) && jsonInput.getBoolean(JobConstants.PRESERVE_DATA)) {
                	preserve = true;
                }
                boolean extended = false;
                if (jsonResult.containsKey(JobConstants.WFINC_CATEGORY) && StringUtils.containsIgnoreCase(jsonResult.getString(JobConstants.WFINC_CATEGORY),"Other: Unstable")) {
                	extended = true;
                	hctx.changeJobData(JobStatusEnum.EXECUTING,
                            "ticket category is 'Other: Unstable', need run HW validation test in extended mode.");
                }
                
                String clean = null;
                if (jsonInput.containsKey(JobConstants.CLEAN)) {
                	clean = jsonInput.getString(JobConstants.CLEAN);
                	if(hctx.hasNodeServer()) {
                		if(!StringUtils.equalsIgnoreCase("temp", clean)) {
                			clean = null;
                		}
                	}
                }                
                try {                	                    
                	if(LCMState.Repaired.equals(state) && hctx.getJobId()!=null && StringUtils.containsIgnoreCase(hctx.getJobId().getName(),"HealthyAssetJob")){
                		clean = "true";                		
                	}
                }catch(Exception ignore) {}
                if (task.execute(hctx, preserve, extended, clean)) {
                    if (!hctx.isDone()) {
                    	if(runHW){
                    		hctx.changeJobData(JobStatusEnum.EXECUTING,
                                "HW validation test kicked off with clean mode="+(clean==null?"false":clean)+". Wait to verify the result.");
                    	}
                    	jsonResult = hctx.getJsonResult();
                    	jsonResult.put(JobConstants.HWVALIDATION_KICKOFF, true);
                        hctx.setResult(jsonResult);
                        hctx.delayJob(PaasContext.getIntProperty("job.hwvalidation.delay", 60));
                        hctx.setCurrentStage(Stage.VALIDATE_HWVALIDATION_TEST);
                    }
                } else {
                	restoreIPMIPassword(hctx);
                    if (LCMState.Repaired.equals(state)) {    
                    	jsonResult.put(JobConstants.FAIL_STAGE,"7. HW Validation");
                    	hctx.setResult(jsonResult);
                        hctx.changeJobData(JobStatusEnum.EXECUTING,
                                "HW validation test kicked off failed. Skipped.");
                        hctx.setCurrentStage(Stage.VALIDATE_DIAGNOSTIC);
                    } else if(LCMState.Down.equals(state)) {
                        hctx.changeJobData(JobStatusEnum.EXECUTING, "HW validation test kicked off failed. Skipped.");
                        hctx.setCurrentStage(Stage.POWER_CYCLE);
                    } else if(LCMState.Error.equals(state) || LCMState.Registered.equals(state)) {
                        hctx.changeJobData(JobStatusEnum.EXECUTING, "HW validation test kicked off failed. Skipped.");
                        hctx.setCurrentStage(Stage.SIMULATE_PROVISION_TEST);
                    }
                }
                
            }
            public Entity describe() {
                Entity e = RunHWValidationJobTask.describe();
                DescribeUtils.noteDelay(e, PaasContext.getIntProperty("job.hwvalidation.delay", 60));
                return e;
            }
	    },
	    
	    
	    VALIDATE_HWVALIDATION_TEST(64) {
	        public void process(FixAssetContext hctx) throws Exception {
	            
	            ExecutionStatus jobStatus = null;
	            JSONObject jsonResult = hctx.getJsonResult();
	            if (Boolean.parseBoolean(PaasContext.getProperty("hw.diagnostic.dryrun", "true"))) {
	                hctx.changeJobData(JobStatusEnum.EXECUTING, "dryrun, skip validate hw diagnostic testing");
	                jobStatus = ExecutionStatus.COMPLETED;
	            } else if(!jsonResult.containsKey(JobConstants.RUN_HWVALIDATION) || !jsonResult.getBoolean(JobConstants.RUN_HWVALIDATION)) {
	                hctx.changeJobData(JobStatusEnum.EXECUTING, "domain not configured to run hw diagnostic check, skip");
	                jobStatus = ExecutionStatus.COMPLETED;
	            } else {
	                ValidateReparoJobTask task = new ValidateReparoJobTask();
	                jobStatus = task.execute(hctx);
	            }
	        	
	            switch(jobStatus) {
	            case COMPLETED: 
	                if (!hctx.isDone()) {
	                	jsonResult = hctx.getJsonResult();
	                    if(Boolean.parseBoolean(PaasContext.getProperty("hw.diagnostic.dryrun", "true"))) {
	                        hctx.changeJobData(JobStatusEnum.EXECUTING, "dryrun, skip validate hw diagnostic testing");
	                    } else if(!jsonResult.containsKey(JobConstants.RUN_HWVALIDATION) || !jsonResult.getBoolean(JobConstants.RUN_HWVALIDATION)) {
	                        hctx.changeJobData(JobStatusEnum.EXECUTING, "domain not configured to run hw diagnostic check, skip");
	                    } else {
	                        String jobid = jsonResult.getString(JobConstants.CHILD_JOB_ID);
	                        hctx.changeJobData(JobStatusEnum.EXECUTING, "HW validation test succeeded: " + jobid); 
	                    }
	                    
	                    LCMState state = hctx.getLCMStatus();    
                        
	                    if(LCMState.Down.equals(state)){                                     
	                        hctx.setCurrentStage(Stage.POWER_CYCLE);    
                        } else if(LCMState.Error.equals(state) || LCMState.Registered.equals(state)){                                     
	                        hctx.setCurrentStage(Stage.SIMULATE_PROVISION_TEST);    
                        } else {
                            hctx.setCurrentStage(Stage.BURNIN_TEST);
                        }
                			                
	                }
	                
	                break;
	            case FAILED:
	            case UNKNOWN:
	            case WARNING:
	            	if (!hctx.isDone()) {
	            		String reason = "";
	            		jsonResult = hctx.getJsonResult();
	            		if(jsonResult.containsKey(JobConstants.CHILD_JOB_JSON_RESULT)){
	            			String jobResult = jsonResult.getString(JobConstants.CHILD_JOB_JSON_RESULT);
	            			JSONObject json = JSONObject.fromObject(jobResult);
	            			if(json.containsKey(JobConstants.REASON)){
	            				reason = json.getString(JobConstants.REASON);
	            			}
	                	}
	            		if(reason!=null && reason.length()>0){
	            			hctx.changeJobData(JobStatusEnum.EXECUTING, "HW validation test job failed. " + reason);
	            		}else{
	            			hctx.changeJobData(JobStatusEnum.EXECUTING, "HW validation test job failed. May caused by minios not up");
	            		}
	            		
	            		jsonResult.put(JobConstants.HWVALIDATION_FAIL, true);
	                    hctx.setResult(jsonResult);
	            		
	            		LCMState state = hctx.getLCMStatus();                    	
	                	if(LCMState.Repaired.equals(state)){
	                		jsonResult.put(JobConstants.FAIL_STAGE,"7. HW Validation");
		            		hctx.setResult(jsonResult);
	                		hctx.setCurrentStage(Stage.VALIDATE_DIAGNOSTIC);
	                	}else if(LCMState.Error.equals(state) || LCMState.Registered.equals(state)){                                     
	                        hctx.setCurrentStage(Stage.SIMULATE_PROVISION_TEST);    
                        }else {	            		
	                	    hctx.setCurrentStage(Stage.POWER_CYCLE);
	                	}
	            	}
	                break;
	            case CANCELLED: //Cancel this job if hwvalidation job is cancelled. 
	                if (!hctx.isDone()) {	                	
	                    hctx.setCurrentStage(Stage.CANCELLED);
	                }
	                break;
	            default: 
	                if (!hctx.isDone()) {
	                	int inteval = PaasContext.getIntProperty("job.hwvalidation.delay", 300);	                	
	                    if (jsonResult.containsKey(JobConstants.WFINC_CATEGORY) && StringUtils.containsIgnoreCase(jsonResult.getString(JobConstants.WFINC_CATEGORY),"Other: Unstable")) {
	                    	inteval = 300*24;
	                    }
	                	hctx.changeJobData(JobStatusEnum.EXECUTING, 
	                			"HW validation test in progress. wait to check: " + Integer.toString(inteval) + " secs.");
	                	hctx.delayJob(inteval);
	                	hctx.setCurrentStage(Stage.VALIDATE_HWVALIDATION_TEST);
	                }
	                break;
	            }
	            
	        }
	        public Entity describe() {
	            Entity e = ValidateReparoJobTask.describe();
	            return e;
	        }
	    },
	    
        
        BURNIN_TEST(65) {
                public void process(FixAssetContext hctx) throws Exception {  
                	if(hctx.isBurninDiskEnabled()){                		
                		int duration = hctx.getBurninDiskDuration();
	                    int coverage = hctx.getBurninDiskCoverage();
	                    hctx.setInResult(JobConstants.DURATION, duration);
	                    hctx.setInResult(JobConstants.COVERAGE, coverage);
	                	RunBurnInJobTask task = new RunBurnInJobTask();
	                    if (task.execute(hctx)) {
	                        if (!hctx.isDone()) {
	                        	hctx.delayJob(600);
	                            hctx.setCurrentStage(Stage.VALIDATE_BURNIN_TEST);
	                        }
	                    } else {
	                    	
	                    	LCMState state = hctx.getLCMStatus();                    	
		                	if(LCMState.Repaired.equals(state) && !reparoAdminUserID.equalsIgnoreCase(hctx.getJobStateData().getOwner())){
		                		JSONObject jsonResult = hctx.getJsonResult();
			                	jsonResult.put(JobConstants.TRIGGER_BREAKFIX,false);
		                		hctx.setResult(jsonResult);
		                		hctx.setCurrentStage(Stage.ERROR);
		                		hctx.changeJobData(JobStatusEnum.EXECUTING, "Burn-in test kicked off failed. Fail this job.");
		                		return;
		                	}
		                	hctx.changeJobData(JobStatusEnum.EXECUTING, "Burn-in test kicked off failed. skip.");
	                    	if(hctx.hasNodeServer()){		                			                			
	                			if(hctx.isCassini()){
	                    			hctx.setCurrentStage(Stage.CASSINI_REIMAGE);
	                    		}else{
	                    			hctx.setCurrentStage(Stage.REIMAGE_SETUP_TEST);
	                    		}
	                		}
	                		else{
	                			hctx.changeJobData(JobStatusEnum.EXECUTING, "No nodeserver detected, continue validating diagnostic...");
	                        	hctx.setCurrentStage(Stage.VALIDATE_DIAGNOSTIC);		                			
	                		}
	                    }
                	}else{
                		hctx.changeJobData(JobStatusEnum.EXECUTING, "Burn-in test disabled. skip.");                		
//                		if(hctx.hasNodeServer()){		                			                			
//                			if(hctx.isCassini()){
//                    			hctx.setCurrentStage(Stage.CASSINI_REIMAGE);
//                    		}else{
//                    			hctx.setCurrentStage(Stage.REIMAGE_SETUP_TEST);
//                    		}
//                		}
//                		else{
//                			hctx.changeJobData(JobStatusEnum.EXECUTING, "No nodeserver detected, continue validating diagnostic...");
//                        	hctx.setCurrentStage(Stage.VALIDATE_DIAGNOSTIC);		                			
//                		}
                		hctx.setCurrentStage(Stage.SIMULATE_PROVISION_TEST);
                	}
                }
                public Entity describe() {
                	 Entity e = RunBurnInJobTask.describe();
                     return e;
                }
        },
        VALIDATE_BURNIN_TEST(67) {
            public void process(FixAssetContext hctx) throws Exception {
            	ValidateReparoJobTask task = new ValidateReparoJobTask();
            	ExecutionStatus jobStatus = task.execute(hctx);
            	JSONObject jsonResult = hctx.getJsonResult();
                switch(jobStatus) {
                case COMPLETED: 
                    if (!hctx.isDone()) {
                    	if(!jsonResult.containsKey(JobConstants.CHILD_JOB_JSON_RESULT)){
                    		hctx.changeJobData(JobStatusEnum.EXECUTING, "Burn-in test has no result. Check your config.");
//                    		if(hctx.hasNodeServer()){		                			
//	                			if(hctx.isCassini()){
//	                    			hctx.setCurrentStage(Stage.CASSINI_REIMAGE);
//	                    		}else{
//	                    			hctx.setCurrentStage(Stage.REIMAGE_SETUP_TEST);
//	                    		}
//	                		}
//	                		else{
//	                			hctx.changeJobData(JobStatusEnum.EXECUTING, "No nodeserver detected, continue validating diagnostic...");
//	                        	hctx.setCurrentStage(Stage.VALIDATE_DIAGNOSTIC);		                			
//	                		}
                    		hctx.setCurrentStage(Stage.SIMULATE_PROVISION_TEST);
                    		return;
                    	}
                    	
                    	String jobResult = jsonResult.getString(JobConstants.CHILD_JOB_JSON_RESULT);
                    	
                    	try{
		                	JSONObject json = JSONObject.fromObject(jobResult);
		                	if(json.containsKey(JobConstants.BURNIN_PASS) &&
		                			json.getBoolean(JobConstants.BURNIN_PASS)){
		                		String jobid = jsonResult.getString(JobConstants.CHILD_JOB_ID);
		                		hctx.changeJobData(JobStatusEnum.EXECUTING, "Burn-in test succeeded: " + jobid);
		                		hctx.setResult(jsonResult);
		                		
		                		
		                		
		                	}else{
		                		String jobid = jsonResult.getString(JobConstants.CHILD_JOB_ID);
		                		String result = null;
		                		if(json.containsKey(JobConstants.BURNIN_RESULT)){
		                		    result = json.getString(JobConstants.BURNIN_RESULT);
		                		    try{
										HashMap<String,String> burninResult = JacksonUtil.readValue(result,HashMap.class);
										if(burninResult.containsKey("exceptionDesc")){
											result = burninResult.get("exceptionDesc");
										}
									}catch(Exception ex){
										// ignore error and keep original message, if failed to retrieve exception desc
									}

		                			jsonResult.put(JobConstants.HEALTH, result);
		                			jsonResult.put(JobConstants.REASON, "Burn-in test failed: "+result);
		                			jsonResult.put(JobConstants.TRIGGER_BREAKFIX,true);    
		                			hctx.setResult(jsonResult);
		                		}
		                		hctx.changeJobData(JobStatusEnum.EXECUTING, "Burn-in test failed: " + jobid);
		                		LCMState state = hctx.getLCMStatus();  
		                		if(LCMState.Repaired.equals(state) && !reparoAdminUserID.equalsIgnoreCase(hctx.getJobStateData().getOwner())){	                		
				                	jsonResult.put(JobConstants.TRIGGER_BREAKFIX,false);
			                		hctx.setResult(jsonResult);
			                		hctx.changeJobData(JobStatusEnum.EXECUTING, "Fail this job.");	   
			                		hctx.setCurrentStage(Stage.ERROR);
			                		return;
			                	}
		                		
		                	}
                    	}catch (Exception e) {
                    		hctx.changeJobData(JobStatusEnum.EXECUTING, "Encountered error in parsing burnin job result.");
                    		LOG.DEBUG(this, e,"Encountered error in parsing burnin job result");
                    		
						}
                    	
//                    	if(hctx.hasNodeServer()){
//                    		hctx.changeJobData(JobStatusEnum.EXECUTING, "Continue with reimage step...");
//                			if(hctx.isCassini()){
//                    			hctx.setCurrentStage(Stage.CASSINI_REIMAGE);
//                    		}else{
//                    			hctx.setCurrentStage(Stage.REIMAGE_SETUP_TEST);
//                    		}
//                		}
//                		else{
//                			hctx.changeJobData(JobStatusEnum.EXECUTING, "No nodeserver detected, continue validating diagnostic...");
//                        	hctx.setCurrentStage(Stage.VALIDATE_DIAGNOSTIC);		                			
//                		}
                    	hctx.setCurrentStage(Stage.SIMULATE_PROVISION_TEST);
                    }
                    
                    break;
                case FAILED:
                case UNKNOWN:
                case WARNING:
                	if (!hctx.isDone()) {
	                	String jobid = jsonResult.getString(JobConstants.CHILD_JOB_ID);
	            		hctx.changeJobData(JobStatusEnum.EXECUTING, "Burn-in test job failed: " + jobid);
	            		LCMState state = hctx.getLCMStatus();                    	
	                	if(LCMState.Repaired.equals(state) && !reparoAdminUserID.equalsIgnoreCase(hctx.getJobStateData().getOwner())){	                		
		                	jsonResult.put(JobConstants.TRIGGER_BREAKFIX,false);
	                		hctx.setResult(jsonResult);
	                		hctx.changeJobData(JobStatusEnum.EXECUTING, "Fail this job.");	   
	                		hctx.setCurrentStage(Stage.ERROR);
	                	}else{
	                		hctx.setCurrentStage(Stage.SIMULATE_PROVISION_TEST);
	                	}
//	                	else if(hctx.hasNodeServer()){		                			
//                			if(hctx.isCassini()){
//                    			hctx.setCurrentStage(Stage.CASSINI_REIMAGE);
//                    		}else{
//                    			hctx.setCurrentStage(Stage.REIMAGE_SETUP_TEST);
//                    		}
//                		}
//                		else{
//                			hctx.changeJobData(JobStatusEnum.EXECUTING, "No nodeserver detected, continue validating diagnostic...");
//                        	hctx.setCurrentStage(Stage.VALIDATE_DIAGNOSTIC);		                			
//                		}
                	}
                    break;
                case CANCELLED: //Cancel this job if burnin job is cancelled. 
                    if (!hctx.isDone()) {
                        hctx.setCurrentStage(Stage.CANCELLED);
                    }
                    break;
                default: 
                    if (!hctx.isDone()) {       
                    	int duration = hctx.getBurninDiskDuration();
                    	if(duration<3600){
                    		duration=3600;
                    	}
                    	hctx.changeJobData(JobStatusEnum.EXECUTING, 
                    			"Burn-in test in progress. wait to check: "+(duration/5)+" secs.");
                    	hctx.delayJob(duration/5);
                    	hctx.setCurrentStage(Stage.VALIDATE_BURNIN_TEST);
                    }
                    break;
                }
                
            }
            public Entity describe() {
                Entity e = ValidateReparoJobTask.describe();
                return e;
            }
        },
        CASSINI_REIMAGE(90) {
			@Override
			public void process(FixAssetContext hctx) throws Exception {
				CassiniReimageTask task = new CassiniReimageTask();
                if (task.execute(hctx)) {
                    if (!hctx.isDone()) {
                        hctx.setCurrentStage(Stage.REIMAGE_SERVER);
                    }
                } else {
                	hctx.changeJobData(JobStatusEnum.EXECUTING, "Cassini reimage precheck failed.");
                	hctx.setCurrentStage(Stage.ERROR);                    
                }
				
			}

			@Override
			public Entity describe() {
				 Entity e = HealthstatusTask.describe();
	                DescribeUtils.addCondition(e, Stage.REIMAGE_SERVER.toString(),
	                    "Reimage server if the cassini health check api returns true.");
	                return e;
			}
           
        },
        REIMAGE_SETUP_TEST(93) {
            public void process(FixAssetContext hctx) throws Exception {
            	ReimageTestSetupTask task = new ReimageTestSetupTask();
        		if (task.execute(hctx)) {
        			if (!hctx.isDone()) {
        				hctx.setCurrentStage(Stage.REIMAGE_SERVER);
        			}
        		} else {
        			hctx.setCurrentStage(Stage.ERROR);
        		}
        	
            }
            public Entity describe() {
                Entity e = HealthstatusTask.describe();
                DescribeUtils.addCondition(e, Stage.REIMAGE_SERVER.toString(),
                    "Fill in parameters for a default reimage test.");
                return e;
            }
        },
        REIMAGE_SERVER(94) {
        	public void process(FixAssetContext hctx) throws Exception {
    			JSONObject jsonResult = hctx.getJsonResult();
    			
    			try{
    				boolean passPXE = jsonResult.containsKey(JobConstants.FIXASSET_PXE_RESULT) && jsonResult.getBoolean(JobConstants.FIXASSET_PXE_RESULT);
    				boolean passReboot = jsonResult.containsKey(JobConstants.FIXASSET_REBOOT_RESULT) && jsonResult.getBoolean(JobConstants.FIXASSET_REBOOT_RESULT);
    				boolean preserveData = jsonResult.containsKey(JobConstants.PRESERVE_DATA) && jsonResult.getBoolean(JobConstants.PRESERVE_DATA);
    				boolean bootCheckFail = jsonResult.containsKey(JobConstants.BOOTORDER_CHECK) && !jsonResult.getBoolean(JobConstants.BOOTORDER_CHECK);
	                if (!passPXE) { 	                	
	                	if (!passReboot) { 		                	
		                	PowerCycleTask task = new PowerCycleTask();		                    		                    
		                	hctx.changeJobData(JobStatusEnum.EXECUTING, "Pxeboot failed before. Skip reimage and try reboot instead...");
		                    if (task.execute(hctx)) {		                       	                        	
	                            hctx.setCurrentStage(Stage.VALID_POWER_CYCLE2);	                        
		                    } else {       		                    	
		                    	hctx.changeJobData(JobStatusEnum.EXECUTING, "Kick off reboot failed. Continue with diagnose...");
		                    	hctx.setCurrentStage(Stage.VALIDATE_DIAGNOSTIC);
		                    }
	                	}else{	 
	                		hctx.changeJobData(JobStatusEnum.EXECUTING, "Pxeboot failed before. Skip reimage and continue with diagnose...");
	                		hctx.setCurrentStage(Stage.VALIDATE_DIAGNOSTIC);
	                	}
	                	return;
	                }
	                if (passReboot) { 
	                	hctx.changeJobData(JobStatusEnum.EXECUTING, "Reboot success and ping check passed. Skip reimage and continue with diagnose...");
	                	hctx.setCurrentStage(Stage.VALIDATE_DIAGNOSTIC);
	                	return;
	                }
	                
	                if (bootCheckFail) { 
	                	hctx.changeJobData(JobStatusEnum.EXECUTING, "Boot order check failed. Skip reimage and continue with diagnose...");
	                	hctx.setCurrentStage(Stage.VALIDATE_DIAGNOSTIC);
	                	return;
	                }
                    
	                boolean isTess = false;
	                
	                if(!preserveData){	                
		                int vmcount = 0;
	        			try{
	            			if(hctx.hasNodeServer()){
	            				List<Entity> virtualMachines = StateServer.getInstance().virtualMachinesOnServer(hctx.getJsonInput().getString(JobConstants.NODE_SERVER), StateServer.SOURCE.DEFAULT).getResult();
	            				if(virtualMachines!=null){
	            					vmcount = virtualMachines.size();
	            				}
	            			}
	            			JSONObject input = hctx.getJsonInput();
	                    	String assetid = input.getString(JobConstants.TARGETS);
	            			String rackid = StateServer.getInstance().getRack(assetid,SOURCE.CMS);
                	        EntityResult result = StateServer.getInstance().asset(rackid, 
                	            assetid, StateServer.SOURCE.DEFAULT);
                	        Entity asset = result.getSingle();
                	        Assets.assetExtensions(IndexManager.getInstance().getMaster(), asset);
//	            			if(vmcount>0 && StateServerUtil.hasVMs(asset)){
//		        				hctx.changeJobData(JobStatusEnum.EXECUTING, "Vm detected on this node, change to preserve data mode.");
//		        				preserveData = true;
//		        			}
	            			if(asset!=null && StateConstants.MANAGEDBY_Tess.equalsIgnoreCase(asset.get(StateConstants.OWNER))){
	            				isTess = true;
	    	                }
	        			}catch(Exception ignore){}
	        			
	                }
	                	               
	                if (preserveData || hctx.isHadoop() || (isTess && !hctx.isZoom())) { 
	                	
	                	
	                	hctx.changeJobData(JobStatusEnum.EXECUTING, "Need preserve data for this run or this is tess node. Skip reimage...");
	                	
	                	if (hctx.hasNodeServer()) {
		                	PowerCycleTask task = new PowerCycleTask();		                    		                    
		                	hctx.changeJobData(JobStatusEnum.EXECUTING, "try reboot instead...");
		                    if (task.execute(hctx)) {		                       	                        	
	                            hctx.setCurrentStage(Stage.VALID_POWER_CYCLE2);	                        
		                    } else {       		                    	
		                    	hctx.changeJobData(JobStatusEnum.EXECUTING, "Kick off reboot failed. Continue with diagnose...");
		                    	hctx.setCurrentStage(Stage.VALIDATE_DIAGNOSTIC);
		                    }
	                	}else{	                	
	                    	hctx.changeJobData(JobStatusEnum.EXECUTING, "No node server detected, skip reboot. Checking if need open breakfix...");
	                    	hctx.setCurrentStage(Stage.VALIDATE_DIAGNOSTIC);
	                	}
	                	return;
	                }
                }catch(Exception ignore){}
    			
    			
    			
            	hctx.changeJobData(JobStatusEnum.EXECUTING, "Kick off reimage skipped. Checking if need open breakfix...");
            	hctx.setCurrentStage(Stage.VALIDATE_DIAGNOSTIC);
                
            	/*
                ReimageServerTask task = new ReimageServerTask();
                if (task.execute(hctx)) {
                    if (!hctx.isDone()) {
                    	
                    	if(true){
                    		hctx.setCurrentStage(VALIDATE_REIMAGE_SERVER);
                    		hctx.changeJobData(JobStatusEnum.EXECUTING, "Kick off reimage succeed. Checking reimage result...");
                    	}else{
                    		hctx.setCurrentStage(Stage.VALIDATE_DIAGNOSTIC);
                    		hctx.changeJobData(JobStatusEnum.EXECUTING, "Kick off reimage succeed. Checking if need open breakfix...");
                    	}
                    }
                } else {
                	hctx.changeJobData(JobStatusEnum.EXECUTING, "Kick off reimage failed. Checking if need open breakfix...");
                	hctx.setCurrentStage(Stage.VALIDATE_DIAGNOSTIC);
                }*/
            }
            public Entity describe() {
                return ReimageServerTask.describe();
            }
        },
        VALIDATE_REIMAGE_SERVER(95) {
            public void process(FixAssetContext hctx) throws Exception {
                ValidateIAASJobTask task = new ValidateIAASJobTask();
                JobConstants.TASKSTATUS status = task.execute(hctx);
                JSONObject jsonResult = hctx.getJsonResult();
                switch (status) {
                    case COMPLETED:
                        if (!hctx.isDone()) {
                        	try{
	                        	JSONObject input = hctx.getJsonInput();
	                        	final String fqdn = input.getString(JobConstants.NODE_SERVER);
	                        	String assetId = input.getString(JobConstants.TARGETS);
	                        	String email = (String) DomainConfigManager.getInstance()
	                        			.findDomainConfigValue(assetId, DomainConfigConstants.REIMAGE_NOTIFY_EMAIL);
	                    		if(StringUtils.isNotBlank(email)) {
	                    			EmailClient client = EmailClient.getInstance();
	            		            boolean result = client.sentInternalText("Reparo Remediation Reimage Success Notification", 
	            		            		"Attention: Node "+(fqdn!=null?fqdn:assetId)+" has been reimaged sucessfully by reparo auto remediation flow with a common image. Please have a check and reimage to your own image if need.", email);
	            		            if(result){
	            		            	hctx.changeJobData(JobStatusEnum.EXECUTING, "Reimage success notification email has been sent to '"+email+"'.");
	            		            }else{
	            		            	hctx.changeJobData(JobStatusEnum.EXECUTING, "Reimage success notification failed sent to '"+email+"'.");
	            		            }
	                    		}
                        	}catch(Exception ignore){}
                    		
                        	jsonResult.put(JobConstants.FIXASSET_REIMAGE_RESULT, true); 
                        	hctx.setResult(jsonResult);
                        	
                        	hctx.changeJobData(JobStatusEnum.EXECUTING, "Reimage suceeded");
                        	hctx.closeAllReimageTickets();     
                        	hctx.setCurrentStage(Stage.VALIDATE_DIAGNOSTIC);
                        }
                        break;
                    case ERROR: case TIMEOUT:
                        if (!hctx.isDone()) { 
//                        	boolean passPXE = jsonResult.containsKey(JobConstants.FIXASSET_PXE_RESULT) && jsonResult.getBoolean(JobConstants.FIXASSET_PXE_RESULT);
//                        	boolean passReboot = jsonResult.containsKey(JobConstants.FIXASSET_REBOOT_RESULT) && jsonResult.getBoolean(JobConstants.FIXASSET_REBOOT_RESULT);
//                        	LCMState state = hctx.getLCMStatus();                        	
//                        	if((passPXE || passReboot) && LCMState.Repaired.equals(state)){
//                        		hctx.ensureOnlyOneOpenReimageTicket();
//                        	}
                        	
                        	jsonResult.put(JobConstants.FIXASSET_REIMAGE_RESULT, false); 
                        	hctx.setResult(jsonResult);                                                
                        	hctx.changeJobData(JobStatusEnum.EXECUTING, "Reimage failed. Checking if need open breakfix...");
                        	hctx.setCurrentStage(Stage.VALIDATE_DIAGNOSTIC);
                        }
                        break;
                    case CANCELLED:
                        if (!hctx.isDone()) {
                        	hctx.setCurrentStage(Stage.CANCELLED);
                        }
                        break;
                    default: {
                        if (!hctx.isDone()) {
                        	hctx.delayJob(PaasContext.getIntProperty("job.validation.delay", 600));
                        	hctx.setCurrentStage(Stage.VALIDATE_REIMAGE_SERVER);
                        }
                        break;
                    }
                }
            }
            public Entity describe() {
                return ValidateIAASJobTask.describe();
            }
        }, 
        
        VALID_POWER_CYCLE2(96) {
            public void process(FixAssetContext hctx) throws Exception {
            	ValidateReparoJobTask task = new ValidateReparoJobTask();
    			ExecutionStatus status = task.execute(hctx);
                JSONObject jsonResult = hctx.getJsonResult();
                switch (status) {
                    case COMPLETED:
                        if (!hctx.isDone()) {
                        	hctx.delayJob(PaasContext.getIntProperty("job.validation.delay", 600));
                        	try{
                        		boolean pingable = false;
                        		JSONObject input = hctx.getJsonInput();
            	                String ip = input.containsKey(JobConstants.NODE_SERVER_IP)?input.getString(JobConstants.NODE_SERVER_IP):null;
            	                if(ip!=null){
        			    			pingable = NetworkUtil.ping(ip, 3);
        			    			if (pingable){
        			    				jsonResult.put(JobConstants.FIXASSET_REBOOT_RESULT,true);
        			    			}
        			    		}
                    		}catch(Exception ignore){}
                    		hctx.setResult(jsonResult);
                        	
                        	hctx.changeJobData(JobStatusEnum.EXECUTING, "Reboot suceeded");                        	
                        	hctx.setCurrentStage(Stage.VALIDATE_DIAGNOSTIC);
                        }
                        break;
                    case FAILED:case UNKNOWN:case WARNING:    
                        if (!hctx.isDone()) {                         	                        	
                        	hctx.setResult(jsonResult);                                                
                        	hctx.changeJobData(JobStatusEnum.EXECUTING, "Reboot failed. Checking if need open breakfix...");
                        	hctx.setCurrentStage(Stage.VALIDATE_DIAGNOSTIC);
                        }
                        break;
                    case CANCELLED:
                        if (!hctx.isDone()) {
                        	hctx.setCurrentStage(Stage.CANCELLED);
                        }
                        break;
                    default: {
                        if (!hctx.isDone()) {
                        	hctx.delayJob(PaasContext.getIntProperty("job.validation.delay", 60));
                        	hctx.setCurrentStage(Stage.VALID_POWER_CYCLE2);
                        }
                        break;
                    }
                }
            }
            public Entity describe() {
                return ValidateIAASJobTask.describe();
            }
        }, 
        
        TEST_CREATE_COMPUTE(100){
            public void process(FixAssetContext hctx) throws Exception {
                JSONObject jsonResult = hctx.getJsonResult();
                JSONObject input = hctx.getJsonInput();
                String assetid = input.getString(JobConstants.TARGETS);
                
                boolean preserveData = jsonResult.containsKey(JobConstants.PRESERVE_DATA)
                        && jsonResult.getBoolean(JobConstants.PRESERVE_DATA);
                if(preserveData) {
                    hctx.changeJobData(JobStatusEnum.EXECUTING, "Preserve data mode, skip test create compute");
                    hctx.setDoneAction(DoneAction.Healthy);
                    hctx.setCurrentStage(Stage.DONE);
                    return;
                }
                Entity nodeServer = StateServer.getInstance().nodeServerLogicalOnAsset(assetid,
                        StateServer.SOURCE.DEFAULT).getFirst();
                if(nodeServer != null) {
                    hctx.changeJobData(JobStatusEnum.EXECUTING, "Not warm cache, skip test create compute");
                    hctx.setDoneAction(DoneAction.Healthy);
                    hctx.setCurrentStage(Stage.DONE);
                    return;
                }
                
                hctx.changeJobData(JobStatusEnum.EXECUTING,
                        String.format("The asset is arranged to take create compute test"));
                
                //We don't need overwrite any more. Asset should be provision by its own provison service
//                try {
//                    EntityResult result = StateServer.getInstance().asset(null, assetid, 
//                            StateServer.SOURCE.DEFAULT);
//                    Entity asset = result.getSingle();
//                    if(!"ironic".equalsIgnoreCase(asset.get(StateConstants.OWNER))) {
//                        hctx.changeJobData(JobStatusEnum.EXECUTING, "Use IAAS to do test");
//                        jsonResult.put(JobConstants.OVERWRITE_OWNER, StateConstants.MANAGEDBY_IAAS);
//                        hctx.setResult(jsonResult); 
//                    }
//
//                    
//                } catch(Exception e) {
//                    
//                }   
                
                try {
                    StateUpdate.setHealthstatus(assetid, "Healthy", hctx.getJobStateData().getOwner(), "FixAssetJob: Healthy status change to healthy to do create compute test");
					try {
						if (hctx.needSddzDualWrite()) {
							StateUpdate.sddzSetHealthstatus(assetid, "Healthy", hctx.getJobStateData().getOwner(), "FixAssetJob: Healthy status change to healthy to do create compute test");
							hctx.changeJobData(JobStatusEnum.EXECUTING, "sddz updated healthstatus to Healthy");
						}
					} catch (Exception e) {
						String errMsg = "sddz Exception occured while setting health status to Healthy";
						hctx.changeJobData(JobStatusEnum.EXECUTING, errMsg);
						LOG.ERROR(this, errMsg + " " + e.getMessage());
					}
                } catch (Exception e) {
                    LOG.ERROR(this, e, "Failed to update healthy status");
                }
                TestCreateComputeTask task = new TestCreateComputeTask();
                if (task.execute(hctx)) {
                    if (!hctx.isDone()) {
                        hctx.delayJob(300);
                        hctx.setCurrentStage(Stage.VALIDATE_TEST_CREATE_COMPUTE);
                    }
                }else {
                    jsonResult.put(JobConstants.CREATE_COMPUTE_PASS, true);
                    hctx.setResult(jsonResult);
                    hctx.setDoneAction(DoneAction.Healthy);
                    hctx.setCurrentStage(Stage.DONE);
                }
                
            }

            public Entity describe() {
                return TestCreateComputeTask.describe();
            }
            
        },
        
        VALIDATE_TEST_CREATE_COMPUTE(101){
            public void process(FixAssetContext hctx) throws Exception {
                ValidateReparoJobTask task = new ValidateReparoJobTask();
                ExecutionStatus jobStatus = task.execute(hctx);
                JSONObject jsonResult = hctx.getJsonResult();
                switch(jobStatus) {
                case COMPLETED: 
                    if (!hctx.isDone()) {                       
                        String jobid = jsonResult.getString(JobConstants.CHILD_JOB_ID);
                        hctx.changeJobData(JobStatusEnum.EXECUTING, "create compute succeeded: " + jobid);
                        
                        jsonResult.put(JobConstants.CREATE_COMPUTE_PASS, true);
                        hctx.setResult(jsonResult);
                        hctx.setDoneAction(DoneAction.Healthy);
                        hctx.setCurrentStage(Stage.DONE);
                                            
                    }
                    
                    break;
                case FAILED:
                case UNKNOWN:
                case WARNING:
                    if (!hctx.isDone()) {                       
                        hctx.changeJobData(JobStatusEnum.EXECUTING, "create compute job failed.");
                        jsonResult.put(JobConstants.CREATE_COMPUTE_PASS, false);
                        hctx.setResult(jsonResult);
                        hctx.setDoneAction(DoneAction.OnProbation);
                        hctx.setCurrentStage(Stage.DONE);
                    }
                    break;
                case CANCELLED:  
                    if (!hctx.isDone()) {                       
                        hctx.setCurrentStage(Stage.CANCELLED);
                    }
                    break;
                default: 
                    if (!hctx.isDone()) {
                        hctx.changeJobData(JobStatusEnum.EXECUTING, 
                                "create compute progress. wait to check: 600 secs.");
                        hctx.delayJob(600);
                        hctx.setCurrentStage(Stage.VALIDATE_TEST_CREATE_COMPUTE);
                    }
                    break;
                }
                
            }

            public Entity describe() {
                return ValidateReparoJobTask.describe();
            }
            
        },
        
        CANCEL_PENDING(200) {
            public void process(FixAssetContext hctx) throws Exception {
                CancelPendingTask task = new CancelPendingTask();
                JobConstants.TASKSTATUS status = task.execute(hctx);
                switch (status) {
                    case CANCELLED:
                        hctx.setCurrentStage(Stage.CANCELLED);
                        break;
                    case ERROR:
                    case TIMEOUT: 
                        hctx.setCurrentStage(Stage.ERROR);
                        break;
                    case COMPLETED:
                        // Cancel came too late, job completed
                    	hctx.setDoneAction(DoneAction.Healthy);
                        hctx.setCurrentStage(Stage.DONE);
                    default:
                        if (!hctx.isDone()) {
                            hctx.setCurrentStage(Stage.CANCEL_PENDING);
                        }
                        break;
                }
            }
            public Entity describe() {
                return null;
            }
        },
        DONE(210) {
            public void process(FixAssetContext hctx) throws Exception {
				hctx.updateVendorValidationPendingOn("L1-Resolution");
            	JSONObject jsonResult = hctx.getJsonResult();
            	LCMState state = hctx.getLCMStatus();
            	boolean keepNoChange = false;
            	if(LCMState.Repaired.equals(state)){
	            	JSONObject input = hctx.getJsonInput();
	                String assetId = input.getString(JobConstants.TARGETS);
	                
	                String updateTicket = "true";
	                try{
	                	updateTicket = input.getString(JobConstants.UPDATE_STATUS);
	                }catch(Exception ignore){}
	                
	                
	                Entity ticket = LifeCycleManager.getInstance().checkBreakfixTicket(assetId, true);
	                if(ticket != null && !"false".equalsIgnoreCase(updateTicket)) {
	                	String ticketId = ticket.get(StateConstants.ID);
	                	String resolution = ticket.get("resolution");
	                	String pending_status = ticket.get("pending_on");
	                	if("techRefresh".equalsIgnoreCase(pending_status)){
	                		//TraceAndSnowService.getService().closeTicket(ticketId, "Asset is pending tech refresh", null);
	                		TraceAndSnowService.getService().updateTicket(ticketId, "RESOLUTION", "Asset is pending tech refresh");
	                		hctx.changeJobData(JobStatusEnum.EXECUTING,
		                            "Close tickets [" + ticketId + "]");	                		
	                		hctx.closeAllPendingTickets();	                		
	                		
	                	}else if((StringUtils.containsIgnoreCase(pending_status, "VENDOR") && (!StringUtils.containsIgnoreCase(pending_status, "Done") && !StringUtils.containsIgnoreCase(pending_status, "FAILED HEALTHY"))) || "vendor_healthy".equalsIgnoreCase(pending_status)){
	                		TraceAndSnowService.getService().updateTicket(ticketId, "vendor_healthy", "Asset is healthy but still pending on vendor");
	                		hctx.changeJobData(JobStatusEnum.EXECUTING,
		                            "Asset is healthy but it's ticket[" + ticketId + "] still pending on vendor. Set to pending on 'vendor_healthy' to check with vendor.");

							//ticket 3382, if health check failure, then empty the resolution
							String upadteResult = TraceAndSnowService.getService().clearResolution(ticketId);
							if (StringUtils.isNotBlank(upadteResult)) {
								hctx.changeJobData(JobStatusEnum.EXECUTING, "Ticket pending on vendor detected, reset ticket resolution to empty -- success");
							} else {
								hctx.changeJobData(JobStatusEnum.EXECUTING, "Ticket pending on vendor detected, reset ticket resolution to empty -- failed");

							}

						}else if(StringUtils.containsIgnoreCase(pending_status, "L1") && (!StringUtils.containsIgnoreCase(pending_status, "Done") && !StringUtils.containsIgnoreCase(pending_status, "FAILED HEALTHY"))){
	                		hctx.changeJobData(JobStatusEnum.EXECUTING,
		                            "Asset has a ticket[" + ticketId + "] still pending on "+pending_status+". Will keep the status not changed.");
	                		keepNoChange = true;
						}else {
							if (StringUtils.isNotBlank(resolution)) {
								hctx.changeJobData(JobStatusEnum.EXECUTING,
			                            "Resolution detected on this ticket[" + ticketId + "]: "+resolution);
								
								if (jsonResult.containsKey(JobConstants.WFINC_CATEGORY) && StringUtils.containsIgnoreCase(jsonResult.getString(JobConstants.WFINC_CATEGORY),"Underperforming")) {
									if(!StringUtil.equalIgnoreCase(resolution, "RESOLUTION_UNDERPERFORMING")) {
			                			TraceAndSnowService.getService().updateTicket(ticketId, "RESOLUTION_UNDERPERFORMING", "Asset is healthy");
			                			hctx.changeJobData(JobStatusEnum.EXECUTING,
					                            "Set to pending on 'RESOLUTION_UNDERPERFORMING' for 'Underperforming' category before close it.");
									}									
		                		}else if( "VENDOR DONE".equalsIgnoreCase(pending_status)){
									TraceAndSnowService.getService().clearResolution(ticketId);
									TraceAndSnowService.getService().updateTicket(ticketId, "RESOLUTION", "Asset is healthy");
			                		hctx.changeJobData(JobStatusEnum.EXECUTING,
				                            "It is vender done case, clear old resolution and set to pending on 'RESOLUTION' before close it.");			                		
								}else{
									//TraceAndSnowService.getService().closeTicket(ticketId, "Asset is healthy", null);
									TraceAndSnowService.getService().updateTicket(ticketId, "RESOLUTION", "Asset is healthy");
									hctx.changeJobData(JobStatusEnum.EXECUTING,
											"Close tickets [" + ticketId + "]");									
								}
		                		
							} else {
		                		//TraceService.getService().closeTicket(ticketId, "Asset is healthy","RESOLUTION");		                		
		                		if (jsonResult.containsKey(JobConstants.WFINC_CATEGORY) && StringUtils.containsIgnoreCase(jsonResult.getString(JobConstants.WFINC_CATEGORY),"Underperforming")) {
		                			TraceAndSnowService.getService().updateTicket(ticketId, "RESOLUTION_UNDERPERFORMING", "Asset is healthy");
		                			hctx.changeJobData(JobStatusEnum.EXECUTING,
				                            "No resolution on this ticket[" + ticketId + "]. Set to pending on 'RESOLUTION_UNDERPERFORMING' before close it.");
		                		}else {
		                			TraceAndSnowService.getService().updateTicket(ticketId, "RESOLUTION", "Asset is healthy");
		                			hctx.changeJobData(JobStatusEnum.EXECUTING,
				                            "No resolution on this ticket[" + ticketId + "]. Set to pending on 'RESOLUTION' before close it.");
		                		}
		                				                		
		                	}		                	
							hctx.closeAllPendingTickets();
	                	}
	                	if(ticketId == null) {
                			LOG.ERROR(this, String.format("Close ticket may fail as ticket id is null for asset %s",
                					assetId));
                		}
	                	try{
		                	StateUpdate.setHealth(assetId, "", hctx.getJobStateData().getOwner(), "health automation change");	                 	
							try {
								if (hctx.needSddzDualWrite()) {
									StateUpdate.sddzSetHealth(assetId, "", hctx.getJobStateData().getOwner(), "health automation change");
									hctx.changeJobData(JobStatusEnum.EXECUTING, "sddz cleared health field");
								}
							} catch (Exception e) {
								String errMsg = "sddz Exception occured while clearing health field";
								hctx.changeJobData(JobStatusEnum.EXECUTING, errMsg);
								LOG.ERROR(this, errMsg + " " + e.getMessage());
							}
		                	hctx.changeJobData(JobStatusEnum.EXECUTING, 
		                             "reset asset health value to null as verification passed.");
	                	}catch(Exception ignore){}
	                 	
	                }else if("false".equalsIgnoreCase(updateTicket)){
                        hctx.changeJobData(JobStatusEnum.EXECUTING, "Skip to update ticket status as required");
                    }else {
                        hctx.changeJobData(JobStatusEnum.EXECUTING, "Failed to find related breakfix ticket");                       
                    }
	                
	            /*
	             * CLCM-3689 Nobody is monitoring reimage failed ticket now. Don't open anymore    
                	boolean passPXE = jsonResult.containsKey(JobConstants.FIXASSET_PXE_RESULT) && jsonResult.getBoolean(JobConstants.FIXASSET_PXE_RESULT);
                	boolean passReboot = jsonResult.containsKey(JobConstants.FIXASSET_REBOOT_RESULT) && jsonResult.getBoolean(JobConstants.FIXASSET_REBOOT_RESULT);
                	boolean failReimage = jsonResult.containsKey(JobConstants.FIXASSET_REIMAGE_RESULT) && !jsonResult.getBoolean(JobConstants.FIXASSET_REIMAGE_RESULT);
                	    
                	
                	if((passPXE || passReboot) && failReimage){
                		hctx.ensureOnlyOneOpenReimageTicket();                		
                	}
                	*/
            	}
            	
                if (jsonResult.containsKey(JobConstants.INIT_POWER_STATUS)
                        && POWERSTATUS.OFF.toString().equals(jsonResult.get(JobConstants.INIT_POWER_STATUS))) {
                    hctx.changeJobData(JobStatusEnum.EXECUTING, "init power status is off");
                    if (!hctx.hasNodeServer()) {
                        hctx.changeJobData(JobStatusEnum.EXECUTING, "Power the asset off");
                        PoweroffTask offtask = new PoweroffTask();
                        offtask.execute(hctx);
                    }
                }
                JSONObject input = hctx.getJsonInput();                
                String updateStatus = "true";
                try{
                	updateStatus = input.getString(JobConstants.UPDATE_STATUS);
                }catch(Exception ignore){}
                
                if(!"false".equalsIgnoreCase(updateStatus) && !keepNoChange){
	            	RecordLCMStateTask recordtask = new RecordLCMStateTask();
	                recordtask.execute(hctx, true);
	                hctx.setResult(jsonResult);
                }
                
                String assetId = hctx.getJsonInput().getString(JobConstants.TARGETS);
                if(!jsonResult.containsKey(JobConstants.FAJ_RESULT_LOG)) {
	                try {
	                	String sql = String.format("insert into reparo_asset_job_latest (asset_id, job_name, job_id, job_status) values ('%s','%s','%s','%s') ON DUPLICATE KEY UPDATE job_id='%s', job_status='%s', ticket_id=null", assetId, "FixAssetJob",hctx.getJobId().toString(),"PASSED",hctx.getJobId().toString(),"PASSED");
	        			int c = DBAccess.updateNewDB2(sql);	        			
	            		LOG.INFO(this, "faj logging "+assetId+">>>success "+c+" "+sql);
	            	}catch(Exception e) {
	            		LOG.ERROR(this, e, "faj logging "+assetId+">>>fail");
	            	}
                }
                
                DoneTask task = new DoneTask();
                task.execute(hctx);
                CleanupTask cleanuptask = new CleanupTask();
                cleanuptask.execute(hctx);
                MessagingManager.getInstance().send(MessagingManager.CATEGORY.remediate,
                    MessagingManager.TYPE.ASSET, hctx.getTarget(),
                    hctx.describe(true, null),
                    hctx.getJobStateData().getOwner());
                
                
           
            }
            public Entity describe() {
                return DoneTask.describe();
            }
        },
        
        ERROR(220) {
            public void process(FixAssetContext hctx) throws Exception {
            	JSONObject jsonResult = hctx.getJsonResult();
            	if(jsonResult.containsKey(JobConstants.TRIGGER_BREAKFIX) && jsonResult.getBoolean(JobConstants.TRIGGER_BREAKFIX)){
                	hctx.changeJobData(JobStatusEnum.EXECUTING, "Checking if need open breakfix...");
                	jsonResult.put(JobConstants.TRIGGER_BREAKFIX,false);
                	hctx.setResult(jsonResult);
                	hctx.setCurrentStage(Stage.VALIDATE_DIAGNOSTIC);
                }
                else{
					hctx.updateVendorValidationPendingOn("L1-Validation-Failed");
                	LCMState state = hctx.getLCMStatus();
            		if(LCMState.Repaired.equals(state)){
	                	JSONObject input = hctx.getJsonInput();
	            		String assetId = input.getString(JobConstants.TARGETS);
	            		String updateTicket = "true";
	            		try{
	            			if(jsonResult.containsKey(JobConstants.UPDATE_STATUS)) {
		                		updateTicket = jsonResult.getString(JobConstants.UPDATE_STATUS);
		            		}else {
		            			updateTicket = input.getString(JobConstants.UPDATE_STATUS);
		            		}
		                	
		                }catch(Exception ignore){}
	            		
	            		hctx.changeJobData(JobStatusEnum.EXECUTING, "Checking if need close dup tickets...");
	            		
	            		try {
		                    Entity ticket =  LifeCycleManager.getInstance().checkBreakfixTicket(assetId, false);
		                    
		                    String pending_on = null;
		                    try {
			                    List<Entity> list = SnowClient.getService().queryOpenBreakfixTicketByAssetId(assetId);
								if(list!=null && list.size()>0) {
									pending_on = list.get(0).get("pending_on");
								}
		                    }catch(Exception ignore) {}
							
		                    //LOG.INFO(this, String.format("open snow ticket found for %s with pendingon='%s'",assetId,pending_on));
							
							
		                    if(ticket != null && !"false".equalsIgnoreCase(updateTicket)) {
		                    	String ticketId = ticket.get(StateConstants.ID);
		                    	String pending_status = ticket.get("pending_on");
		                    	if(StringUtils.isNotBlank(pending_on) && !StringUtils.equalsIgnoreCase(pending_status, pending_on)) {
		                    		LOG.INFO(this, String.format("open snow ticket overwrite pending on for %s from '%s' to '%s'",assetId, pending_status, pending_on));
		                    		pending_status = pending_on;		                    		
		                    	}
			                    String reason = jsonResult.containsKey(JobConstants.REASON)?jsonResult.getString(JobConstants.REASON):"";
			                    String result = "Set asset health validation failed. " + (reason == null ? "" : reason);
		                        
		                        try {
			                        if("techRefresh".equalsIgnoreCase(pending_status)){
			                        	//TraceAndSnowService.getService().closeTicket(ticketId, "Asset is oow/pending tech refresh", null);
			                        	TraceAndSnowService.getService().updateTicket(ticketId, "RESOLUTION", "Asset is oow/pending tech refresh");
				                		hctx.changeJobData(JobStatusEnum.EXECUTING,
					                            "Close tickets [" + ticketId + "] as it's OOW and pending tech refresh.");		
				                		hctx.closeAllPendingTickets();
			                        }
		                        }catch(Exception ignore) {}
		                        
		                        int days = -2;
		                        try {
			                		if(pending_status!=null && (pending_status.startsWith("NETWK")||pending_status.startsWith("RESTR")||pending_status.startsWith("SASRV")||pending_status.startsWith("CHNGE")||pending_status.startsWith("SITES"))){ 
			                			days = TraceAndSnowService.getService().openDays(pending_status);			                			
			                		}else if(pending_status!=null && (pending_status.startsWith("NSE-")||pending_status.startsWith("TESS-")||pending_status.startsWith("SHWE-")||pending_status.startsWith("ILCM-")||pending_status.startsWith("HWSUPP-")||pending_status.startsWith("CCC-")||pending_status.startsWith("INFRAOPS-")||pending_status.startsWith("CLCM-")||pending_status.startsWith("COMP-")||pending_status.startsWith("CLDINFRA-")||pending_status.startsWith("HADP-")||pending_status.startsWith("APDSUPPORT-"))){
			                			days = JiraClient.getJiraClient().openDays(pending_status);			                			
			                     	}else if(pending_status!=null && SnowClient.isSnowSCTicket(pending_status)){
			                     		SnowClient sClient = SnowClient.getService();
			                			days = sClient.openDays(pending_status);			                			
			                     	}
			                		if(days == -1){	 	                			
			                			try{
			                				TraceAndSnowService.getService().updateTicket(ticketId, "CLEAR", "Pending verify "+pending_status+" which has been closed.");
			                			}catch(Exception ignore){}
			                			pending_status = "";
			                		}
		                        }catch(Exception ignore) {}
		                        
		                        
		                        if((!reparoAdminUserID.equalsIgnoreCase(hctx.getJobStateData().getOwner()) && hctx.getJobStateData().getOwner()!=null && 
		                        		!hctx.getJobStateData().getOwner().startsWith("_")) || "SITES".equalsIgnoreCase(pending_status) || "L1 DONE".equalsIgnoreCase(pending_status) || "VENDOR DONE".equalsIgnoreCase(pending_status) || StringUtils.containsIgnoreCase(pending_status, "TROUBLESHOOTING") || 
		                        		"For VALIDATION".equalsIgnoreCase(pending_status) || "ACKNOWLEDGE".equalsIgnoreCase(pending_status) || "FAILED HEALTHY".equalsIgnoreCase(pending_status) || StringUtils.containsIgnoreCase(pending_status, "LOGICAL FIX") || StringUtils.containsIgnoreCase(pending_status, "LOGICAL_FIX") || 
		                        		"RESOLUTION".equalsIgnoreCase(pending_status) || StringUtils.isBlank(pending_status)){
		                        	
		                        	
		                        	boolean needBootorderLogicalfix = jsonResult.containsKey(JobConstants.BOOTORDER_LOGICALFIX) && jsonResult.getBoolean(JobConstants.BOOTORDER_LOGICALFIX);
		                        	boolean linpackFailed = jsonResult.containsKey(JobConstants.LINPACK_FAILED) && jsonResult.getBoolean(JobConstants.LINPACK_FAILED);
		                        	boolean needRaidLogicalfix = jsonResult.containsKey(JobConstants.RAID_LOGICALFIX) && jsonResult.getBoolean(JobConstants.RAID_LOGICALFIX);
		                        	boolean needSerialNumberTroubleShoot = jsonResult.containsKey(JobConstants.FRU_SERIAL_MISMATCH_TROUBLE_SHOOT) && jsonResult.getBoolean(JobConstants.FRU_SERIAL_MISMATCH_TROUBLE_SHOOT);
		                        	boolean needSerialNumberFix = jsonResult.containsKey(JobConstants.FRU_SERIAL_MISMATCH) && jsonResult.getBoolean(JobConstants.FRU_SERIAL_MISMATCH);
	
		                        	String failStage = jsonResult.containsKey(JobConstants.FAIL_STAGE)?jsonResult.getString(JobConstants.FAIL_STAGE):null;
		                        	
		                        	if((StringUtils.containsIgnoreCase(pending_status, "VENDOR") || StringUtils.containsIgnoreCase(pending_status, "L1")) && !StringUtils.containsIgnoreCase(pending_status, "Failed Healthy") && !StringUtils.containsIgnoreCase(pending_status, "Done")){
		                        		hctx.changeJobData(JobStatusEnum.EXECUTING,
				                                "MRVH failed. But not change pending on status "+pending_status);
		                        	}else if((StringUtils.containsIgnoreCase(reason, "Need send to vendor.") || StringUtils.containsIgnoreCase(failStage, "IPMI Reachable") || StringUtils.containsIgnoreCase(failStage, "Lom Pingable/Reachable")) && (StringUtils.containsIgnoreCase(pending_status, "TROUBLESHOOTING")  || "RESOLUTION".equalsIgnoreCase(pending_status)
		                        			|| "chassis".equalsIgnoreCase(pending_status) || "SITES".equalsIgnoreCase(pending_status) || "In VALIDATION".equalsIgnoreCase(pending_status) || "For VALIDATION".equalsIgnoreCase(pending_status) || "ACKNOWLEDGE".equalsIgnoreCase(pending_status) || "FAILED HEALTHY".equalsIgnoreCase(pending_status) || StringUtils.containsIgnoreCase(pending_status, "LOGICAL FIX") || StringUtils.containsIgnoreCase(pending_status, "LOGICAL_FIX") || StringUtils.isBlank(pending_status))){
		                        		
		                        		String dispatch = "DISPATCH";
		                        		if(StringUtils.containsIgnoreCase(reason, "PortStatus is down/unknown")) {
		                        			dispatch = "DISPATCH (bmc link down)";
		                        		}else if(StringUtils.containsIgnoreCase(failStage, "Lom Pingable/Reachable") && StringUtils.containsIgnoreCase(reason, "PortStatus is up/connected")) {
		                        			dispatch = "DISPATCH (bmc unpingable)";
		                        		}else if(StringUtils.containsIgnoreCase(failStage, "IPMI Reachable") && StringUtils.containsIgnoreCase(reason, "PortStatus is up/connected")) {
		                        			
		                        			String rackid = StateServer.getInstance().getRack(assetId,SOURCE.CMS);
		                        			Chassis c = new Chassis();
		                        			EntityResult loms = c.getLomsForRack(rackid);		            			
	    			            			boolean isBulk = true;
	    			            			String vlan = null;
	    			            			if(loms!=null && loms.getResult()!=null){
	    			            				for(Entity e: loms.getResult()){
	    			            					if(e.getName().equalsIgnoreCase(assetId)){
	    			            						if(StringUtils.isNotBlank(e.get(StateConstants.LOMVLAN))){
	    			            							vlan = e.get(StateConstants.LOMVLAN);
	    			            						}
	    			            					}
	    			            				}
	    			            				if(StringUtils.isNotBlank(vlan)){
	    			            					for(Entity e: loms.getResult()){
	    			            						if(vlan.equalsIgnoreCase(e.get(StateConstants.LOMVLAN))){
	    			            							
	    			            							if("true".equalsIgnoreCase(e.get(StateConstants.IPMIABLE))){
	    			            								isBulk = false;
	    			            								break;
	    			            							}
	    			            						}
	    			            					}
	    			            				}
	    			            			}
		                        			if(!isBulk) {
		                        				dispatch = "DISPATCH (bmc unreachable via ipmi)";
		                        			}else {
		                        				dispatch = "SWITCH (all servers on "+vlan+" unreachable via ipmi)";
		                        			}
		                        		}
		                        		hctx.changeJobData(JobStatusEnum.EXECUTING,
				                                "Change pending on state for ticket " + ticketId + " from '"+pending_status+"' to '"+dispatch+"'. Reason: "+reason);
			                        	TraceAndSnowService.getService().updateTicket(ticketId, dispatch, "WorkInProgress", result);
			                        	
			                        	
		                        	}else if(needBootorderLogicalfix && (StringUtils.containsIgnoreCase(pending_status, "TROUBLESHOOTING") || "RESOLUTION".equalsIgnoreCase(pending_status)
		                        			|| "In VALIDATION".equalsIgnoreCase(pending_status) || "For VALIDATION".equalsIgnoreCase(pending_status) || "ACKNOWLEDGE".equalsIgnoreCase(pending_status) || "SITES".equalsIgnoreCase(pending_status) || "FAILED HEALTHY".equalsIgnoreCase(pending_status) || StringUtils.isBlank(pending_status))){
			                        	hctx.changeJobData(JobStatusEnum.EXECUTING,
				                                "Change pending on state for ticket " + ticketId + " to 'LOGICAL FIX (BOOTORDER)'. Reason: "+reason);
			                        	TraceAndSnowService.getService().updateTicket(ticketId, "LOGICAL FIX (BOOTORDER)", result);
		                        	}else if(needRaidLogicalfix && (StringUtils.containsIgnoreCase(pending_status, "TROUBLESHOOTING") || "RESOLUTION".equalsIgnoreCase(pending_status)
		                        			|| "In VALIDATION".equalsIgnoreCase(pending_status) || "For VALIDATION".equalsIgnoreCase(pending_status) || "ACKNOWLEDGE".equalsIgnoreCase(pending_status) || "SITES".equalsIgnoreCase(pending_status) || "FAILED HEALTHY".equalsIgnoreCase(pending_status) || StringUtils.isBlank(pending_status))){
			                        	hctx.changeJobData(JobStatusEnum.EXECUTING,
				                                "Change pending on state for ticket " + ticketId + " to 'LOGICAL FIX (RAID)'. Reason: "+reason);
			                        	TraceAndSnowService.getService().updateTicket(ticketId, "LOGICAL FIX (RAID)", result);
		                        	}else if(needSerialNumberFix && !needSerialNumberTroubleShoot && (StringUtils.containsIgnoreCase(pending_status, "TROUBLESHOOTING")  || "RESOLUTION".equalsIgnoreCase(pending_status)
		                        			|| "In VALIDATION".equalsIgnoreCase(pending_status) || "For VALIDATION".equalsIgnoreCase(pending_status) || "ACKNOWLEDGE".equalsIgnoreCase(pending_status) || "SITES".equalsIgnoreCase(pending_status) || "FAILED HEALTHY".equalsIgnoreCase(pending_status) || StringUtils.isBlank(pending_status))){
			                        	hctx.changeJobData(JobStatusEnum.EXECUTING,
				                                "Change pending on state for ticket " + ticketId + " to 'LOGICAL FIX (Program MB)'. Reason: "+reason);
			                        	TraceAndSnowService.getService().updateTicket(ticketId, "LOGICAL FIX (Program MB)", result);
		                        	}else if(needSerialNumberFix && needSerialNumberTroubleShoot && ("RESOLUTION".equalsIgnoreCase(pending_status)
		                        			|| "In VALIDATION".equalsIgnoreCase(pending_status) || "For VALIDATION".equalsIgnoreCase(pending_status) || "ACKNOWLEDGE".equalsIgnoreCase(pending_status) || "SITES".equalsIgnoreCase(pending_status) || "FAILED HEALTHY".equalsIgnoreCase(pending_status) || StringUtils.isBlank(pending_status))){
			                        	hctx.changeJobData(JobStatusEnum.EXECUTING,
				                                "Change pending on state for ticket " + ticketId + " to 'TROUBLESHOOTING (S/N Mismatch)'. Reason: "+reason);
			                        	TraceAndSnowService.getService().updateTicket(ticketId, "TROUBLESHOOTING (S/N Mismatch)", result);
		                        	}else if(linpackFailed && (StringUtils.containsIgnoreCase(pending_status, "TROUBLESHOOTING") || "RESOLUTION".equalsIgnoreCase(pending_status)
		                        			|| "In VALIDATION".equalsIgnoreCase(pending_status) || "For VALIDATION".equalsIgnoreCase(pending_status) || "ACKNOWLEDGE".equalsIgnoreCase(pending_status) || "SITES".equalsIgnoreCase(pending_status) || "FAILED HEALTHY".equalsIgnoreCase(pending_status) || StringUtils.isBlank(pending_status))){
			                        	hctx.changeJobData(JobStatusEnum.EXECUTING,
				                                "Change pending on state for ticket " + ticketId + " to 'LINPACK FAILED'. Reason: "+reason);
			                        	TraceAndSnowService.getService().updateTicket(ticketId, "LINPACK FAILED", result);
		                        	}else if(!"L1 FAILED HEALTHY".equalsIgnoreCase(pending_status) && !"VENDOR FAILED HEALTHY".equalsIgnoreCase(pending_status) && !"FAILED HEALTHY".equalsIgnoreCase(pending_status) && !"ACKNOWLEDGE".equalsIgnoreCase(pending_status) && !StringUtils.containsIgnoreCase(pending_status, "TROUBLESHOOTING")  && !StringUtils.containsIgnoreCase(pending_status, "LOGICAL_FIX") && !StringUtils.containsIgnoreCase(pending_status, "LOGICAL FIX")){
		                        		if( "L1 DONE".equalsIgnoreCase(pending_status)){
		                        			hctx.changeJobData(JobStatusEnum.EXECUTING,
					                                "Change pending on state for ticket " + ticketId + " to 'L1 FAILED HEALTHY'. Reason: "+reason);
				                        	TraceAndSnowService.getService().updateTicket(ticketId, "L1 FAILED HEALTHY", result);
		                        		}else if("VENDOR DONE".equalsIgnoreCase(pending_status)){
		                        			hctx.changeJobData(JobStatusEnum.EXECUTING,
					                                "Change pending on state for ticket " + ticketId + " to 'VENDOR FAILED HEALTHY'. Reason: "+reason);
				                        	TraceAndSnowService.getService().updateTicket(ticketId, "VENDOR FAILED HEALTHY", result);
		                        		}else{
			                        		hctx.changeJobData(JobStatusEnum.EXECUTING,
					                                "Change pending on state for ticket " + ticketId + " to 'FAILED HEALTHY'. Reason: "+reason);
				                        	TraceAndSnowService.getService().updateTicket(ticketId, "FAILED HEALTHY", result);
		                        		}
		                        	}
		                        }
	
								//ticket 3382, if health check failure, then empty the resolution
								if ("vendor".equalsIgnoreCase(pending_status)) {
									String upadteResult = TraceAndSnowService.getService().clearResolution(ticketId);
									if (StringUtils.isNotBlank(upadteResult)) {
										hctx.changeJobData(JobStatusEnum.EXECUTING, "Ticket pending on vendor detected, reset ticket resolution to empty -- success");
									} else {
										hctx.changeJobData(JobStatusEnum.EXECUTING, "Ticket pending on vendor detected, reset ticket resolution to empty -- failed");
	
									}
								}
		                    }else if("false".equalsIgnoreCase(updateTicket)){
		                        hctx.changeJobData(JobStatusEnum.EXECUTING, "Skip to update ticket status as required");
		                    }
		                    else {
		                        hctx.changeJobData(JobStatusEnum.EXECUTING, "Failed to find related breakfix ticket to update");
		                    }
	            		}catch(Throwable ignore) {}
            		}
            		
            		String assetId = hctx.getJsonInput().getString(JobConstants.TARGETS);
            		if(!jsonResult.containsKey(JobConstants.FAJ_RESULT_LOG)) {
	            		try {
	            			String ticketid = "";            		
	            			if(jsonResult.containsKey(JobConstants.BF_TICKET_ID)) {
	            				ticketid = jsonResult.getString(JobConstants.BF_TICKET_ID);
	            				if(StringUtils.isNotBlank(ticketid)) {
		        					String ticketNumber = TraceAndSnowService.getService().getScTaskTicketNumber(ticketid);
		        					if(StringUtils.isNotBlank(ticketNumber)) {
		        						ticketid = ticketNumber;
		        					}
		        				}
	            			}
	            			String sql = String.format("insert into reparo_asset_job_latest (asset_id, job_name, job_id, job_status) values ('%s','%s','%s','%s') ON DUPLICATE KEY UPDATE job_id='%s', job_status='%s', ticket_id='%s'", assetId, "FixAssetJob",hctx.getJobId().toString(),"FAILED",hctx.getJobId().toString(),"FAILED",ticketid);
	                		int c = DBAccess.updateNewDB2(sql);	                		
	                		LOG.INFO(this, "faj logging "+assetId+">>>success "+c+" "+sql);
	                	}catch(Exception e) {
	                		LOG.ERROR(this, e, "faj logging "+assetId+">>>fail");
	                	}
            		}

	                hctx.setResult(jsonResult);
	                
	                JSONObject input = hctx.getJsonInput();                
	                String updateStatus = "true";
	                try{
	                	updateStatus = input.getString(JobConstants.UPDATE_STATUS);
	                }catch(Exception ignore){}
	                
	                if(!"false".equalsIgnoreCase(updateStatus)){
		                RecordLCMStateTask recordtask = new RecordLCMStateTask();
		                recordtask.execute(hctx, false);
	                }
	                
	                boolean ticketOpen = jsonResult.containsKey(JobConstants.OPEN_TICKET)?jsonResult.getBoolean(JobConstants.OPEN_TICKET):false;
	                if(ticketOpen){	                		                	
	                	// hctx.changeJobData(JobStatusEnum.EXECUTING, "Flipping vlan for Ironic Vrf to provision mode as breakfix is open...");
	                	// try{
	                	// 	PXEResetTask.flippingVlanForIronicVrfNodeBeforePXE(hctx, assetId, null);
	                	// }catch(Exception ignore){}
	                	hctx.setDoneAction(DoneAction.BreakFix);
	                }else{
	                	hctx.setDoneAction(DoneAction.Error);
	                }
	                ErrorTask task = new ErrorTask();
	                task.execute(hctx);
	                CleanupTask cleanuptask = new CleanupTask();
	                cleanuptask.execute(hctx);
	                
	                MessagingManager.getInstance().send(MessagingManager.CATEGORY.remediate,
	                    MessagingManager.TYPE.ASSET, hctx.getTarget(),
	                    hctx.describe(false, null),
	                    hctx.getJobStateData().getOwner());
                }
            }
            public Entity describe() {
                return null;
            }
        },
        
        CANCELLED(230) {
            public void process(FixAssetContext hctx) throws Exception {
            	JSONObject jsonResult = hctx.getJsonResult();
            	String assetId = hctx.getJsonInput().getString(JobConstants.TARGETS);
            	if(!jsonResult.containsKey(JobConstants.FAJ_RESULT_LOG)) {
	            	try {
	        			String ticketid = "";        			
	        			if(hctx.getJsonResult().containsKey(JobConstants.BF_TICKET_ID)) {
	        				ticketid = hctx.getJsonResult().getString(JobConstants.BF_TICKET_ID);
	        				if(StringUtils.isNotBlank(ticketid)) {
	        					String ticketNumber = TraceAndSnowService.getService().getScTaskTicketNumber(ticketid);
	        					if(StringUtils.isNotBlank(ticketNumber)) {
	        						ticketid = ticketNumber;
	        					}
	        				}                			
	        			}
	        			String status = "CANCELLED";
	        			if(StringUtils.isBlank(ticketid)) {
	        				status = "FAILED";
	        			}
	        			String sql = String.format("insert into reparo_asset_job_latest (asset_id, job_name, job_id, job_status) values ('%s','%s','%s','%s') ON DUPLICATE KEY UPDATE job_id='%s', job_status='%s', ticket_id='%s'", assetId, "FixAssetJob",hctx.getJobId().toString(),status,hctx.getJobId().toString(),status,ticketid);
	            		int c = DBAccess.updateNewDB2(sql);	            		
	            		LOG.INFO(this, "faj logging "+assetId+">>>success "+c+" "+sql);
	            	}catch(Exception e) {
	            		LOG.ERROR(this, e, "faj logging "+assetId+">>>fail");
	            	}
            	}
                CancelTask task = new CancelTask();
                task.execute(hctx);
                CleanupTask cleanuptask = new CleanupTask();
                cleanuptask.execute(hctx);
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
        
        private static boolean restoreIPMIPassword(JobContext ctx) {
	        try {
	        	String credential = "console___reparo_admin1";                    
	    		String consoleLatest = BMC.getLatestIPMIPassword(PaasContext.getProperty("ipmi.console.username"), 2);
	    		String cloudmgrLatest = BMC.getLatestIPMIPassword(PaasContext.getProperty("ipmi.username"), 2);
	    		String rootLatest = BMC.getLatestIPMIPassword("root", 2);
	    		final JSONObject jsonResult = ctx.getJsonResult();
	    		String lomIp = jsonResult.getString(StateConstants.LOMIP);                
	    		BMC.enableIPMIUsers(credential, lomIp, PaasContext.getProperty("ipmi.username"), cloudmgrLatest==null?PaasContext.getProperty("ipmi.password"):cloudmgrLatest);    		
	    		BMC.enableIPMIUsers(credential, lomIp, "root", rootLatest==null?PaasContext.getProperty("ipmi.console.password"):rootLatest);
	    		BMC.enableIPMIUsers(credential, lomIp, PaasContext.getProperty("ipmi.console.username"), consoleLatest==null?PaasContext.getProperty("ipmi.console.password"):consoleLatest);
	    		ctx.changeJobData(JobStatusEnum.EXECUTING, "set lom credentials back to standard succeeded");
	    		return true;
	    	}catch(Exception ignore) {}
	        return false;
        }
    }

}