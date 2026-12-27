package com.ebay.cloud.reparo.jobs.hwvalidation;

import java.util.Date;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;

import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;
import org.apache.http.entity.StringEntity;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.bm.management.DefaultPerfromRequest;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.cache.CacheManager;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.mongo.data.MongoReparoLogfileDao;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.ipmi.BMC;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.tasks.CancelPendingTask;
import com.ebay.cloud.reparo.jobs.tasks.CancelTask;
import com.ebay.cloud.reparo.jobs.tasks.CleanupTask;
import com.ebay.cloud.reparo.jobs.tasks.DoneTask;
import com.ebay.cloud.reparo.jobs.tasks.ErrorTask;
import com.ebay.cloud.reparo.jobs.tasks.InitialTask;
import com.ebay.cloud.reparo.jobs.tasks.PXEResetTask;
import com.ebay.cloud.reparo.jobs.tasks.ValidatePXEBootTask;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobStage;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;
import com.ebay.cloud.reparo.stateserver.StateUpdate;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;


/**
 * Created by jingzhang1 on 5/4/17.
 */
public class HWValidationContext extends JobContext
{
    public HWValidationContext(final ExecutionContext ctx, final SchedulerManager scheduler)
        throws Exception {
        super(ctx, scheduler, "HWValidation");
    }

    public boolean needSddzDualWrite() {
        try {
            final JSONObject jsonInput = getJsonInput();
            if (jsonInput != null && jsonInput.containsKey(JobConstants.SDDZ_DUALWRITE)) {
                return jsonInput.getBoolean(JobConstants.SDDZ_DUALWRITE);
            }
        } catch (Exception ignore) {
        }

        try {
            final JSONObject jsonResult = getJsonResult();
            if (jsonResult != null && jsonResult.containsKey(JobConstants.SDDZ_DUALWRITE)) {
                return jsonResult.getBoolean(JobConstants.SDDZ_DUALWRITE);
            }
        } catch (Exception ignore) {
        }
        return false;
    }

    public void setCurrentStage(Stage stage) {
        LOG.DEBUG(this, String.format("Job {%s} status is: {%s} nextStage is {%s}",
            getJobId(), getJobStatus(), stage));
        m_context.getJobStateData().setJobStage(stage.code());
    }

    public Stage getCurrentStage() {
        Stage stage = Stage.lookup(m_context.getJobStateData().getJobStage());
        if (stage == null)
        	stage = Stage.INITIAL;
        LOG.DEBUG(this, String.format("Job {%s} execution status {%s} stage {%s}",
            getJobId(), getJobStatus(), stage));
        return stage;
    }

    public enum HWValidationResult {
		Passed, CaseFailed, Cancelled, Failed
	}

	public void setHWValidationResult(HWValidationResult result) {
		final JSONObject jsonResult = this.getJsonResult();
		jsonResult.put(JobConstants.HWValidation_RESULT, result.toString());
		try{
			this.setResult(jsonResult);
		}catch(Exception e){
			LOG.DEBUG(this, e, "Cannot save " + JobConstants.HWValidation_RESULT);
		}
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
        } else if (JobStatusEnum.COMPLETED.equals(getJobStatus())) {
            setCurrentStage(Stage.DONE);
            return true;
        }
        return false;
    }
    
    public void setbackIpmiUsers(){
    	try{
        	JSONObject jsonInput = this.getJsonInput();
        	String asset = jsonInput.getString(JobConstants.TARGETS);
            String lomIP = jsonInput.containsKey(StateConstants.NEW_LOM_IP)? jsonInput.getString(StateConstants.NEW_LOM_IP):null;
            EntityResult result = StateServer.getInstance().asset(null, asset, StateServer.SOURCE.DEFAULT);
            Entity entity = result.getSingle();
            String rackId = entity.contains(StateConstants.RACKID) ? entity.get(StateConstants.RACKID)
                    : StateServer.getInstance().getRack(asset,SOURCE.CMS);
            String manufacturer = entity.contains(StateConstants.MANUFACTURER) ? entity.get(StateConstants.MANUFACTURER)
                    : "";
            String mac = entity.contains(StateConstants.MAC) ? entity.get(StateConstants.MAC) : "";
            String ethmac = entity.contains(StateConstants.ETHMAC) ? entity.get(StateConstants.ETHMAC) : "";
        	
            BMC bmc = new BMC(rackId, asset, manufacturer, mac, ethmac, null, null, null);
            if(StringUtils.isNotBlank(lomIP)){
            	bmc.setLomIp(lomIP);
            }     
            String credential = "console___reparo_admin1";    
            
    		String consoleLatest = BMC.getLatestIPMIPassword(PaasContext.getProperty("ipmi.console.username"), 2);
    		String cloudmgrLatest = BMC.getLatestIPMIPassword(PaasContext.getProperty("ipmi.username"), 2);
    		String rootLatest = BMC.getLatestIPMIPassword("root", 2);
    		BMC.enableIPMIUsers(credential, bmc.getLOMIP(), PaasContext.getProperty("ipmi.username"), cloudmgrLatest==null?PaasContext.getProperty("ipmi.password"):cloudmgrLatest);    		
    		BMC.enableIPMIUsers(credential, bmc.getLOMIP(), "root", rootLatest==null?PaasContext.getProperty("ipmi.console.password"):rootLatest);
    		BMC.enableIPMIUsers(credential, bmc.getLOMIP(), PaasContext.getProperty("ipmi.console.username"), consoleLatest==null?PaasContext.getProperty("ipmi.console.password"):consoleLatest);
            this.changeJobData(JobStatusEnum.EXECUTING, "set lom credentials back to standard succeeded");
    	}catch(Exception ignore){
    		this.changeJobData(JobStatusEnum.EXECUTING, "set lom credentials back to standard failed");
    	}
    }
    
    public String getsolactivatelog(String rackid, String assetid, String logFile, boolean close) {
        try {
            // Post call to the host
            if (StringUtils.isBlank(logFile)) {
                LOG.INFO(this, "No logFile passed to sol deactivate");
                return null;
            }
            String targetHost = (String) CacheManager.getInstance().get(logFile);
            if (StringUtils.isBlank(targetHost)) {
                LOG.INFO(this, "Target host not found in cache for logFile: " + logFile);
                return null;
            }
            LOG.INFO(this, "Log file for: " + logFile + " at instance: " + targetHost);
            final JSONObject request = new JSONObject();
            StringEntity stEntity = new StringEntity(request.toString(), "UTF-8");
            stEntity.setContentType("application/json");
            String url = "http://" + targetHost + ":8080/reparo/utilities/getsolactivatelog/" + rackid + "/" + assetid + "/"
                    + logFile + "/" + (close?"close":"refresh");
                String tfToken = "Bearer " + DefaultPerfromRequest.getTrustFabricToken();
                String response = NetworkUtil.perform(url, stEntity, NetworkUtil.OpType.GET,
                    null, null, null, null, tfToken, null,
                    NetworkUtil.POST_TIMEOUT, true);

            if (!StringUtils.isBlank(response)) {
                LOG.DEBUG(this, "Resp:" + response);
                JSONObject resp = JSONObject.fromObject(response);
                if (resp.containsKey("status")) {
                    JSONObject statusObj = resp.getJSONObject("status");
                    if (statusObj.containsKey("statusCode")) {
                        if (PaasStatus.OK != statusObj.getInt("statusCode")) {
                            LOG.ERROR(this, statusObj.containsKey("message") ? statusObj.getString("message")
                                    : "None");
                        } else {
                            String result = statusObj.containsKey("message") ? statusObj.getString("message")
                                    : null;
                            LOG.DEBUG(this, "get sol activation log complete for asset: " + assetid+">>>"+result);
                            return result;
                        }
                    }
                }
            }

        } catch (Exception e) {
            LOG.ERROR(this, "Failed deactivating sol: " + e.getMessage());
        }
        return null;

    }

    /*
    ** State Machine
    */
    public interface HWValidationAPI extends JobStage {
        // Process the task
        void process(HWValidationContext ctx) throws Exception;
    }

    public enum Stage implements HWValidationAPI { //NOSONAR
        INITIAL(10) {
            public void process(HWValidationContext ctx) throws Exception {

				boolean block = false;
				try {
					final JSONObject jsonInput = ctx.getJsonInput();
					final String target = jsonInput.getString(JobConstants.TARGETS);
					EntityResult result = StateServer.getInstance().asset(null, target, StateServer.SOURCE.DEFAULT);
					Entity asset = result.getSingle();

					EntityResult noderesult = StateServer.getInstance().nodeServerLogicalOnAsset(asset.getName(),
							StateServer.SOURCE.DEFAULT);

					Entity nodeServer = noderesult.getFirst();
					if (nodeServer != null) {
						String ip = nodeServer.get(StateConstants.IPADDRESS);
						if ("NORMAL".equalsIgnoreCase(nodeServer.get(StateConstants.ADMINSTATUS))
								&& NetworkUtil.ping(ip, 3)) {
							ctx.changeJobData(JobStatusEnum.EXECUTING,
									target + " has a pingable nodeserver which adminstatus is in normal. blocked to run.");
							block = true;
						}
					}
				} catch (Exception ignore) {}
                  
                  
                  
                InitialTask task = new InitialTask();
                if (!block && task.execute(ctx)) {
                    if (!ctx.isDone()) {
                        ctx.setCurrentStage(Stage.PXE_RESET);
                    }
                } else {
                    ctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                return InitialTask.describe();
            }
        },
        PXE_RESET(17) {
            public void process(HWValidationContext ctx) throws Exception {
                JSONObject jsonInput = ctx.getJsonInput();
                JSONObject jsonResult = ctx.getJsonResult();
                boolean needPXE = jsonInput.containsKey(JobConstants.NEED_PXE) ? jsonInput.getBoolean(JobConstants.NEED_PXE) : false;
                String assetid = jsonInput.containsKey(JobConstants.TARGETS) ? jsonInput.getString(JobConstants.TARGETS) : "";
                if(!needPXE) {
                    ctx.setCurrentStage(Stage.TEST_EXECUTION);
                } else {
                    String rackid = StateServer.getInstance().getRack(assetid,SOURCE.CMS);
                    EntityResult sresult = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(), "asset:" + assetid.toLowerCase(), 1, false);
                    if(null == sresult  || (null != sresult && sresult.getTotalNum() != 1)){
                        sresult = StateServer.getInstance().asset(rackid, assetid, SOURCE.CMS);
                    }
                    if(null != sresult && sresult.getTotalNum() == 1){
                        Entity asset = sresult.getSingle();
                        String lomIP = jsonInput.containsKey(StateConstants.NEW_LOM_IP)? jsonInput.getString(StateConstants.NEW_LOM_IP):null;
                        BMC bmc = new BMC(asset.get(StateConstants.RACKID), asset.getName(), asset.get(StateConstants.MANUFACTURER), 
                                asset.get(StateConstants.MAC), asset.get(StateConstants.ETHMAC), null, null, null);
                        if(StringUtils.isNotBlank(lomIP)){
                        	bmc.setLomIp(lomIP);
                        }
                        boolean isInMiniOS = bmc.inMinios(false, true);
                        if(isInMiniOS) {
                            ctx.changeJobData(JobStatusEnum.EXECUTING, "Asset is already in miniOS. skip PXE boot"); 
                            ctx.setCurrentStage(Stage.TEST_EXECUTION);
                            return;
                        }
                    }
                    jsonResult.put(JobConstants.PARENT, rackid);
                    ctx.setResult(jsonResult);
                    
                    PXEResetTask task = new PXEResetTask();
                    boolean success = task.execute(ctx);
                    if (!success){
                        ctx.setCurrentStage(Stage.ERROR);
                    }else if (!ctx.isDone()) {
                        // PXE boot takes some time, pause for the minios to boot
                        ctx.delayJob(60);
                        ctx.setCurrentStage(Stage.VALIDATE_PXE_RESET);
                    }
                }
            }
            public Entity describe() {
                Entity e = PXEResetTask.describe();
                DescribeUtils.noteDelay(e, 60);
                return e;
            }
        },
        VALIDATE_PXE_RESET(18) {
            public void process(HWValidationContext ctx) throws Exception {
                ValidatePXEBootTask task = new ValidatePXEBootTask();
                JobConstants.TASKSTATUS status = task.execute(ctx);
                switch (status) {
                    case COMPLETED:                         
                        ctx.setCurrentStage(Stage.TEST_EXECUTION);
                        break;
                    case ERROR: case TIMEOUT:   
                            ctx.changeJobData(JobStatusEnum.EXECUTING, "PXE boot failed."); 
                            ctx.setCurrentStage(Stage.ERROR);
                        break;
                    case RETRY:
                        if (!ctx.isDone()) {
                            ctx.setCurrentStage(Stage.PXE_RESET);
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
                            ctx.setCurrentStage(Stage.VALIDATE_PXE_RESET);
                        }
                        break;
                    }
                }
            }
            public Entity describe() {
                Entity e = InitialTask.describe();                
                DescribeUtils.addCondition(e, Stage.VALIDATE_PXE_RESET.toString(),
                    "Validate PXE boot");
                return e;
            }
        },
        
        TEST_EXECUTION(20) {
            public void process(HWValidationContext ctx) throws Exception {
                
                HWValidationExecuteTestTask task = new HWValidationExecuteTestTask();
                if (task.execute(ctx, null, null, true)) {
                    if (!ctx.isDone()) {
                        ctx.setCurrentStage(Stage.TEST_VALIDATION);
                    }
                } else {
                    ctx.setCurrentStage(Stage.ERROR);
                }
            }
            public Entity describe() {
                return HWValidationExecuteTestTask.describe();
            }
        },
        TEST_VALIDATION(30) {
            public void process(HWValidationContext ctx) throws Exception {
            	HWValidationCheckResponseTask task = new HWValidationCheckResponseTask();
                JobConstants.TASKSTATUS status = task.execute(ctx, null, null, true);
                
                
            	final JSONObject jsonInput = ctx.getJsonInput();
                String asset = jsonInput.getString(JobConstants.TARGETS);
                String lomIP = jsonInput.containsKey(StateConstants.NEW_LOM_IP)? jsonInput.getString(StateConstants.NEW_LOM_IP):null;
                EntityResult result = StateServer.getInstance().asset(null, asset, StateServer.SOURCE.DEFAULT);
                Entity entity = result.getSingle();
                String rackId = entity.contains(StateConstants.RACKID) ? entity.get(StateConstants.RACKID)
                        : StateServer.getInstance().getRack(asset,SOURCE.CMS);
                String manufacturer = entity.contains(StateConstants.MANUFACTURER) ? entity.get(StateConstants.MANUFACTURER)
                        : "";
                String mac = entity.contains(StateConstants.MAC) ? entity.get(StateConstants.MAC) : "";
                String ethmac = entity.contains(StateConstants.ETHMAC) ? entity.get(StateConstants.ETHMAC) : "";
                BMC bmc = new BMC(rackId, asset, manufacturer, mac, ethmac, null, null, null);
                if(StringUtils.isNotBlank(lomIP)){
                	bmc.setLomIp(lomIP);
                }
                
                switch (status) {
                case COMPLETED: 
                    if (!ctx.isDone()) {
                        final JSONObject jsonResult = ctx.getJsonResult();
                        if (jsonResult.containsKey(JobConstants.HWVALIDATION_PASS) && jsonResult.getBoolean(JobConstants.HWVALIDATION_PASS)) {
                            ctx.setCurrentStage(Stage.DONE);
                        } else {
                            ctx.setCurrentStage(Stage.ERROR);
                        }         
                        try{
	                        String logfile = bmc.getOSPIP()+"_minios.log";
	                        String log = ctx.getsolactivatelog(rackId, asset, logfile, true);
	                        
	                        if(StringUtils.containsIgnoreCase(log, "======= start")){
	                        	int i = StringUtils.lastIndexOf(log, "======= start");
	                        	if(i>0) {
	                        		log = log.substring(i);
	                        	}
	                        	ctx.changeJobData(JobStatusEnum.EXECUTING, "hwvalidation console log is: "+log, 100000);
	                        	//LOG.INFO(this, "minios: " + bmc.getOSPIP() + ", first line log: " + log);
	                        }else {
	                        	ctx.changeJobData(JobStatusEnum.EXECUTING, "hwvalidation console log is: "+log, 100000);
	                        	//LOG.INFO(this, "minios: " + bmc.getOSPIP() + ", second line log: " + log);
	                        }
	                        
                    	}catch(Exception ignore){}
                    }
                    break;
                case ERROR: case TIMEOUT:
                    if (!ctx.isDone()) {
                    	ctx.setCurrentStage(Stage.ERROR);
                    	try{
                    		final JSONObject jsonResult = ctx.getJsonResult();
                    		String log = null;
                            if (jsonResult.containsKey(JobConstants.HWVALIDATION_CONSOLE_LOG) && StringUtils.isNotBlank(jsonResult.getString(JobConstants.HWVALIDATION_CONSOLE_LOG))) {
                            	log = jsonResult.getString(JobConstants.HWVALIDATION_CONSOLE_LOG);
                            }else{
                            	String logfile = bmc.getOSPIP()+"_minios.log";
                            	log = ctx.getsolactivatelog(rackId, asset, logfile, true);
                            	if(StringUtils.isNotBlank(log)){
	                            	jsonResult.put(JobConstants.HWVALIDATION_CONSOLE_LOG, log);
	                    			ctx.setResult(jsonResult);
                            	}
                            }
                            JSONObject input = ctx.getJsonInput();                            
	                        String key = input.containsKey(JobConstants.LOG_KEY)?input.getString(JobConstants.LOG_KEY):null;
	                        if(StringUtils.isBlank(key)){
	                        	key = asset+"hwvalidation-log"+new Date().getTime();
	                        }
	                        try{
	                        	if(StringUtils.isNotBlank(log)){
	                        		key = MongoReparoLogfileDao.getInstance().createEntry(asset, "", "hwvalidation-log", "hw issue/crash detected", log, false, key);
	                        	}
        					}catch(Exception ignore){}
	                        
	                        if(StringUtils.isNotBlank(log)&&(StringUtils.containsIgnoreCase(log, "[Hardware Error]") || StringUtils.containsIgnoreCase(log, "Kernel panic"))){
			                	int idx = StringUtils.lastIndexOfIgnoreCase(log, "[Hardware Error]");
			                	if (idx<0) {
			                		idx = StringUtils.lastIndexOfIgnoreCase(log, "Kernel panic");
			                	}
			                	if(idx>2000){
			                		log = "..."+log.substring(idx-2000, idx);
			                	}else{
			                		log = log.substring(0, idx);
			                	}
	                        }else if(StringUtils.containsIgnoreCase(log, "======= start")){
	                        	int i = StringUtils.lastIndexOf(log, "======= start");
	                        	if(i>0) {
	                        		log = log.substring(i);
	                        	}
	                   
	                        }
	                        ctx.changeJobData(JobStatusEnum.EXECUTING, "hwvalidation console log is: "+log, 100000);
	                        //LOG.INFO(this, "minios: " + bmc.getOSPIP() + ", third line log: " + log);
	                        if(key!=null){
		                        String consolelogUrl = PaasContext.getProperty("reparo.uri", "https://reparo.stratus.ebay.com") + "/reparo/utilities/consolelogbykey/" + key;
	                            ctx.changeJobData(JobStatusEnum.EXECUTING,
	                                    "HWValidation console log can be found at :" + consolelogUrl);
	                        }
                    	}catch(Exception ignore){}
                        
                    }
                    break;
                case CANCELLED:
                    if (!ctx.isDone()) {
                        ctx.setCurrentStage(Stage.CANCELLED);
                        try{
	                        String logfile = bmc.getOSPIP()+"_minios.log";
	                        String log = ctx.getsolactivatelog(rackId, asset, logfile, true);
	                        
	                        if(StringUtils.isNotBlank(log) && log.length()>600){
	                        	log = "..."+log.substring(log.length()-600);
	                        }
	                        ctx.changeJobData(JobStatusEnum.EXECUTING, "hwvalidation console log is: "+ log, 100000);
	                        //LOG.INFO(this, "minios: " + bmc.getOSPIP() + ", fourth line log: " + log);
	                        
                    	}catch(Exception ignore){}
                    }
                    break;
                default: {
                    if (!ctx.isDone()) {
                    	if (jsonInput.containsKey(JobConstants.EXTENDED) && jsonInput.getBoolean(JobConstants.EXTENDED)) {
                    		ctx.delayJob(PaasContext.getIntProperty("job.validation.delay", 1800));
                    	}else {
                    		ctx.delayJob(PaasContext.getIntProperty("job.validation.delay", 60));
                		}
                        ctx.setCurrentStage(Stage.TEST_VALIDATION);
                    }
                    break;
                }
            }
            }
            public Entity describe() {
                return HWValidationCheckResponseTask.describe();
            }
        },        
        CANCEL_PENDING(40) {
            public void process(HWValidationContext ctx) throws Exception {
                CancelPendingTask task = new CancelPendingTask();
                JobConstants.TASKSTATUS status = task.execute(ctx);
                switch (status) {
                    case CANCELLED:
                        ctx.setCurrentStage(Stage.CANCELLED);
                        break;
                    case ERROR:
                    case TIMEOUT: 
                        ctx.setCurrentStage(Stage.ERROR);
                        break;
                    case COMPLETED:
                        // Cancel came too late, job completed
                        ctx.setCurrentStage(Stage.DONE);
                    default:
                        if (!ctx.isDone()) {
                            ctx.setCurrentStage(Stage.CANCEL_PENDING);
                        }
                        break;
                }
            }
            public Entity describe() {
                return null;
            }
        },
        DONE(50) {
            public void process(HWValidationContext ctx) throws Exception {
            	JSONObject input = ctx.getJsonInput();            	
            	//if(input.containsKey(JobConstants.EXTENDED) && input.getBoolean(JobConstants.EXTENDED)) {            		
            		ctx.setbackIpmiUsers();
                //}
                String assetId = input.getString(JobConstants.TARGETS);
        		JSONObject userData = StateServer.getInstance().getReparoUserData(assetId);
                if (userData == null) {
                    userData = new JSONObject();
                }
                JSONObject hwValidationData = new JSONObject();
                hwValidationData.put("reason", "passed");
                hwValidationData.put("result", true);
                hwValidationData.put("time", System.currentTimeMillis());
                userData.put("latest_hwvalidation", hwValidationData);
				final boolean needDualWrite = ctx.needSddzDualWrite();
				boolean originWriteSucceed = false;
                try {
                	StateUpdate.setReparoUserData(assetId, userData, ctx.getJobStateData().getOwner(), "Set latest hwValidation test result in userdata to Passed");
					originWriteSucceed = true;
                }catch(Exception e) {
                	LOG.ERROR(this, "HVJ error set result user data to passed for asset: " + assetId);
                }
				if (originWriteSucceed && needDualWrite) {
					try {
						StateUpdate.sddzSetReparoUserData(assetId, userData, ctx.getJobStateData().getOwner(),
								"Set latest hwValidation test result in userdata to Passed");
					} catch (Exception e) {
						LOG.ERROR(this, e, "HVJ sddz error set result user data to passed for asset: " + assetId);
					}
				}
                ctx.setHWValidationResult(HWValidationResult.Passed);
                DoneTask task = new DoneTask();
                task.execute(ctx);
                CleanupTask cleanuptask = new CleanupTask();
                cleanuptask.execute(ctx);
            }
            public Entity describe() {
                return DoneTask.describe();
            }
        },
        ERROR(60) {
            public void process(HWValidationContext ctx) throws Exception {
            	JSONObject input = ctx.getJsonInput();
            	//if(input.containsKey(JobConstants.EXTENDED) && input.getBoolean(JobConstants.EXTENDED)) {            		
            		ctx.setbackIpmiUsers();
                //}
                String assetId = input.getString(JobConstants.TARGETS);
        		JSONObject userData = StateServer.getInstance().getReparoUserData(assetId);
                if (userData == null) {
                    userData = new JSONObject();
                }
                JSONObject hwValidationData = new JSONObject();
                JSONObject jsonResult = ctx.getJsonResult();
                String reason = null;
                try{
                	reason = jsonResult.getString(JobConstants.REASON);
                }catch(Exception ignore){}
                if(reason!=null&&reason.length()>0){
	                hwValidationData.put("reason", reason);
	                hwValidationData.put("result", false);
	                hwValidationData.put("time", System.currentTimeMillis());
	                if(jsonResult.has(JobConstants.HWVALIDATION_SUMMARY)) {
	                    hwValidationData.put("details", jsonResult.get(JobConstants.HWVALIDATION_SUMMARY));
	                } else {
	                    hwValidationData.put("details", reason);
	                }
	                userData.put("latest_hwvalidation", hwValidationData);
                    StateUpdate.setReparoUserData(assetId, userData, ctx.getJobStateData().getOwner(), "Set latest hwValidation test result in userdata to Failed");
                    if (ctx.needSddzDualWrite()) {
                    	try {
                    		StateUpdate.sddzSetReparoUserData(assetId, userData, ctx.getJobStateData().getOwner(),
                    				"Set latest hwValidation test result in userdata to Failed");
                    	} catch (Exception e) {
                    		LOG.ERROR(this, e, "HVJ sddz error set result user data to failed for asset: " + assetId);
                    	}
                    }
	                ctx.changeJobData(JobStatusEnum.EXECUTING, "latest_hwvalidation result updated to false. reason: "+reason);
	                ctx.setHWValidationResult(HWValidationResult.CaseFailed);
                }else{
                	ctx.setHWValidationResult(HWValidationResult.Failed);
                }
                ErrorTask task = new ErrorTask();
                task.execute(ctx);
                CleanupTask cleanuptask = new CleanupTask();
                cleanuptask.execute(ctx);
            }
            public Entity describe() {
                return null;
            }
        },
        CANCELLED(70) {
            public void process(HWValidationContext ctx) throws Exception {
            	JSONObject jsonInput = ctx.getJsonInput();
            	//if(jsonInput.containsKey(JobConstants.EXTENDED) && jsonInput.getBoolean(JobConstants.EXTENDED)) {            		
            		ctx.setbackIpmiUsers();
                //}
        	
            	ctx.setHWValidationResult(HWValidationResult.Cancelled);
                CancelTask task = new CancelTask();
                task.execute(ctx);
                CleanupTask cleanuptask = new CleanupTask();
                cleanuptask.execute(ctx);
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
