package com.ebay.cloud.reparo.jobs;

import net.sf.json.JSON;
import net.sf.json.JSONNull;
import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;
import org.apache.commons.lang.Validate;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.domainconfig.DomainConfigConstants.DOMAIN;
import com.ebay.cloud.reparo.domainconfig.DomainConfigManager;
import com.ebay.cloud.reparo.lcm.LCMState;
import com.ebay.cloud.reparo.lcm.LifeCycleManager;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobException;
import com.ebay.cloud.reparo.scheduler.JobId;
import com.ebay.cloud.reparo.scheduler.JobStateData;
import com.ebay.cloud.reparo.scheduler.JobStatusDetails;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.scheduler.StatusUpdateData;

/**
 * Job Context for input/output scheduler interfaces
 */
public abstract class JobContext
{
    private JobStatusEnum m_status;
    private final JobId m_jobId;
    protected final SchedulerManager m_scheduler;
    protected final ExecutionContext m_context;

    public JobContext(final ExecutionContext ctx, final SchedulerManager scheduler,
        final String eventPath) throws Exception
    {
        this.m_context = ctx;
        this.m_scheduler = scheduler;
        this.m_jobId = ctx.getJobId();
        Validate.notNull(m_jobId, "jobId is null in ExecutionContext");

        final JobStatusDetails details = m_scheduler.getJobStatus(m_jobId);
        Validate.notNull(details, String.format("Details is null for job-id %s",
            m_jobId.toString()));
        this.m_status = details.getStatus();

        // JSONObject jsonInput = (JSONObject)m_context.getJobStateData().getJsonInput();
        final JSON jsonResult = m_context.getJobStateData().getJsonResult();
        if ((jsonResult == null) ||
            (jsonResult == JSONNull.getInstance()) ||
            jsonResult.isArray())
        {
            m_context.getJobStateData().setJsonResult(new JSONObject());
        }
    }

    public JobId getJobId() {
        return m_jobId;
    }
    public JobStatusEnum getJobStatus() {
        return m_status;
    }
    public ExecutionContext getContext() {
        return m_context;
    }
    public SchedulerManager getScheduler() {
        return m_scheduler;
    }

    /**
     * Determine if the job has been running for too long.  We prevent too many
     * job stage updates to prevent looping that might fill the database and indicate
     * the job is not completing as desired.
     */
    public boolean isLongRunning() {
        StatusUpdateData[] status = m_context.getJobStateData().getStatusUpdates();
        return (status != null && status.length >= PaasContext.getIntProperty("job.maxStages", 30));
    }
    
    public boolean isFAJLongRunning() {
        StatusUpdateData[] status = m_context.getJobStateData().getStatusUpdates();
        return (status != null && status.length >= 200);
    }
    
    public boolean isLongRunningPaf() {
        StatusUpdateData[] status = m_context.getJobStateData().getStatusUpdates();
        return (status != null && status.length >= PaasContext.getIntProperty("paf.job.maxStages", 75));
    }
    
    public boolean isLongRunningCleanup() {
        StatusUpdateData[] status = m_context.getJobStateData().getStatusUpdates();
        return (status != null && status.length >= PaasContext.getIntProperty("job.maxStages", 50));
    }

    /**
     * Get the context data from Context
     *
     * @return job status data
     */
    public JobStateData getJobStateData() {
        return m_context.getJobStateData();
    }

    public String describe(boolean success, String[] keys) {
        StringBuilder msg = new StringBuilder();
        msg.append(JobUtil.getJobName(m_jobId.toString())).append(' ');
        msg.append((success ? "succeeded" : "failed")).append(' ');

        if (!success) {
            final JSONObject jsonResult = getJsonResult();
            if (jsonResult != null && jsonResult.containsKey(JobConstants.REASON)) {
                String reason = jsonResult.getString(JobConstants.REASON);
                if (!StringUtils.isBlank(reason)) {
                    msg.append("REASON:").append(reason).append(' ');
                }
            }
        }

        if (keys == null) {
            return msg.toString();
        }

        final JSONObject jsonInput = getJsonInput();
        if (jsonInput != null) {
            for (String key : keys) {
                if (jsonInput.containsKey(key)) {
                    msg.append(key).append(':');
                    msg.append(jsonInput.getString(key)).append(' ');
                }
            }
        }
        return msg.toString();
    }

    /**
     * Change status and status message in the job data
     *
     * @param status        job status
     * @param statusMessage status message
     * @return job status data
     */
    public StatusUpdateData changeJobData(JobStatusEnum status, final String statusMessage) {
        return changeJobData(status, null, statusMessage);
    }
    
    public StatusUpdateData changeJobData(JobStatusEnum status, final String statusMessage, int maxLength) {
        return changeJobData(status, null, statusMessage, maxLength);
    }
    
    
    public StatusUpdateData changeJobData(JobStatusEnum status, final Throwable ex,
        final String statusMessage, int maxLength) {
        final JobStateData data = m_context.getJobStateData();

        // If cancel in progress, don't override unless final state
        if (m_status == JobStatusEnum.CANCEL_IN_PROGRESS) {
            if ((status != JobStatusEnum.CANCELLED) &&
                (status != JobStatusEnum.COMPLETED) &&
                (status != JobStatusEnum.ERROR)) {
                return null;
            }
        }

        this.m_status = status;
        return data.changeJobData(status, ex, statusMessage, maxLength);
    }


    public StatusUpdateData changeJobData(JobStatusEnum status, final Throwable ex,
        final String statusMessage) {
        final JobStateData data = m_context.getJobStateData();

        // If cancel in progress, don't override unless final state
        if (m_status == JobStatusEnum.CANCEL_IN_PROGRESS) {
            if ((status != JobStatusEnum.CANCELLED) &&
                (status != JobStatusEnum.COMPLETED) &&
                (status != JobStatusEnum.ERROR)) {
                return null;
            }
        }

        this.m_status = status;
        return data.changeJobData(status, ex, statusMessage);
    }

    // Delay the job from running again for some number of seconds
    public void delayJob(int delaySeconds) {
        m_context.delayJob(delaySeconds);
    }

    /**
     * Change status and status message in the job data
     *
     * @param status        job status
     * @param statusMessage status message
     * @return job status data
     */
    public JSONObject getJsonInput() {
        return (JSONObject)m_context.getJobStateData().getJsonInput();
    }

    public JSONObject getJsonResult() {
        return (JSONObject)m_context.getJobStateData().getJsonResult();
    }

    public void setResult(JSONObject result) throws JobException {
        m_context.getJobStateData().setJsonResult(result);
    }
    
    public void setInResult(Object key, Object value) throws JobException{
        JSONObject result = this.getJsonResult();
        result.put(key, value);
        this.setResult(result);
    }

    public String getID() {
        return (getJsonInput().containsKey(JobConstants.ID) ?
            getJsonInput().getString(JobConstants.ID) : null);
    }
    public String getType() {
        return (getJsonInput().containsKey(JobConstants.TYPE) ?
            getJsonInput().getString(JobConstants.TYPE) : null);
    }
    public String getTarget() {
        return (getJsonInput().containsKey(JobConstants.TARGETS) ?
            getJsonInput().getString(JobConstants.TARGETS) : null);
    }
    public boolean isAutoPause() {
        return (getJsonInput().containsKey(JobConstants.AUTO_PAUSE) &&
            "true".equalsIgnoreCase(getJsonInput().getString(JobConstants.AUTO_PAUSE)));
    }
    public boolean isApplicableCOS() {
        // Check both places for COS in case Result not setup yet.
        if (getJsonInput().containsKey(JobConstants.CLASS_OF_SERVICE)) {
            return JobUtil.isApplicableCOS(getJsonInput().getString(JobConstants.CLASS_OF_SERVICE));
        } else {
            return (getJsonResult().containsKey(JobConstants.CLASS_OF_SERVICE) &&
                JobUtil.isApplicableCOS(getJsonResult().getString(JobConstants.CLASS_OF_SERVICE)));
        }
    }
    public String getInstanceAction() {
        return (getJsonInput().containsKey(JobConstants.INSTANCE_ACTION) ?
            getJsonInput().getString(JobConstants.INSTANCE_ACTION) : null);
    }
    public boolean hasAdminStatus() {
        return getJsonInput().containsKey(JobConstants.ADMINSTATUS);
    }
    public boolean hasJobId() {
        return getJsonResult().containsKey(JobConstants.JOBID);
    }
    public boolean hasFaultDomain() {
        return getJsonInput().containsKey(JobConstants.FAULTDOMAIN);
    }
    public boolean hasVIP() {   
        return (getJsonInput().containsKey(JobConstants.VIP) &&
                getJsonInput().getBoolean(JobConstants.VIP));
    }
    public boolean hasNodeServer() {
        return (getJsonInput().containsKey(JobConstants.NODE_SERVER) &&
            !StringUtils.isEmpty(getJsonInput().getString(JobConstants.NODE_SERVER)));
    }

	public boolean isCassiniReimage() {
		return (getJsonResult().containsKey(JobConstants.REIMAGESERVER) && 
				getJsonResult().getBoolean(JobConstants.REIMAGESERVER));
	}
	public boolean isCalDelete() {
		return (getJsonResult().containsKey(JobConstants.DELETECOMPUTE) && 
				getJsonResult().getBoolean(JobConstants.DELETECOMPUTE));
	}
    public boolean isLiveMigrate() {   
        return (getJsonInput().containsKey(JobConstants.LIVE_MIGRATION) &&
                getJsonInput().getBoolean(JobConstants.LIVE_MIGRATION));
    }
    public boolean isHadoop() {
        String assetId = this.getTarget();
        return DomainConfigManager.getInstance().isDomain(DOMAIN.HADOOP,assetId);
    }
    
    public boolean isRebootRequired() {
		return (getJsonInput().containsKey(JobConstants.REBOOT_REQUIRED) && 
				getJsonInput().getBoolean(JobConstants.REBOOT_REQUIRED));
	}
    public boolean isPatchFailure() {
		return (getJsonResult().containsKey(JobConstants.PATCH_FAILURE) && 
				getJsonResult().getBoolean(JobConstants.PATCH_FAILURE));
	}
    
    /***
     * Whether this job is operating on an asset managed by LifeCycleManager
     * @return
     */
    public boolean isBuringEnabled(String assetId){
    	return LifeCycleManager.getInstance().isManaged(assetId);
    }
    /***
     * Get the current LCM status of the target. 
     * @see LCMState
     * @return
     */
    public LCMState getLCMStatus(){
    	if (getJsonResult().containsKey(JobConstants.LCM_STATUS)){
    		return LCMState.parse(getJsonResult().getString(JobConstants.LCM_STATUS));
    	}else{
    		return LCMState.Unknown;
    	}
    }
    /***
     * Check whether the target ran burn-in or not
     * @return
     */
	protected boolean isBurnInDone() {
		return getJsonResult().containsKey(JobConstants.BURNIN_PASS);
	}
	
    public boolean isCal() {
        String assetId = this.getTarget();
        return DomainConfigManager.getInstance().isDomain(DOMAIN.CAL,assetId);
    }
    public boolean isIronic() {
        return (getJsonInput().containsKey(JobConstants.MOVE_TO_IRONIC) &&
                getJsonInput().getBoolean(JobConstants.MOVE_TO_IRONIC));
    }
    public boolean isCassini() {
    	String assetId = this.getTarget();
        return DomainConfigManager.getInstance().isDomain(DOMAIN.CASSINI,assetId);
        
    }
    public boolean isZoom() {
    	String assetId = this.getTarget();
        return DomainConfigManager.getInstance().isDomain(DOMAIN.ZOOM,assetId);
        
    }
    public boolean isC3() {
    	String assetId = this.getTarget();
        return DomainConfigManager.getInstance().isDomain(DOMAIN.C3HV,assetId);
    } 

	public boolean isTess() {
		String assetId = this.getTarget();
		return DomainConfigManager.getInstance().isDomain(DOMAIN.TESS, assetId);

	}
    public boolean hasTopology() {
        return (getJsonInput().containsKey(JobConstants.TOPOLOGY) &&
            !StringUtils.isBlank(getJsonInput().getString(JobConstants.TOPOLOGY)));
    }
    public String getNodeServer() {
        return (getJsonInput().containsKey(JobConstants.NODE_SERVER) ?
            getJsonInput().getString(JobConstants.NODE_SERVER) : null);
    }
    public String getRack() {
        return (getJsonInput().containsKey(JobConstants.RACKID) ?
            getJsonInput().getString(JobConstants.RACKID) : null);
    }
    public boolean hasVMs() {
        return (getJsonInput().containsKey(JobConstants.VMS) &&
            !StringUtils.isEmpty(getJsonInput().getString(JobConstants.VMS)));
    }
    
    public boolean hasScrub() {
        return (getJsonInput().containsKey(JobConstants.SCRUB) &&
                getJsonInput().getBoolean(JobConstants.SCRUB));
    }
    
    public boolean doFlexup() {
        return (getJsonInput().containsKey(JobConstants.FLEXUP) &&
                getJsonInput().getBoolean(JobConstants.FLEXUP));
    }
    
    public boolean hasPayload() {
    	return (getJsonResult().containsKey(JobConstants.PAYLOAD) &&
    			getJsonResult().getBoolean(JobConstants.PAYLOAD));
    }
    
    public boolean isESX() {
        return (getJsonInput().containsKey(JobConstants.ESX_NODE_SERVER)&&
                getJsonInput().getBoolean(JobConstants.ESX_NODE_SERVER));
    }
    
    public boolean isESXNodeServerWithCapcity() {
        return (getJsonInput().containsKey(JobConstants.ESX_NODE_SERVER) &&
                getJsonInput().containsKey(JobConstants.HAS_CAPACITY) &&
                getJsonInput().getBoolean(JobConstants.HAS_CAPACITY));
    }
    
    public boolean hasVMOnHV() {
        return (getJsonResult().containsKey(JobConstants.HAS_VMS) &&
        		getJsonResult().getBoolean(JobConstants.HAS_VMS));
    }
    public boolean hasReservedResource() {
        return (getJsonInput().containsKey(JobConstants.RESERVED_RESOURCE) &&
            !StringUtils.isEmpty(getJsonInput().getString(JobConstants.RESERVED_RESOURCE)));
    }
    public boolean isMarkHealthy() {
        return (getJsonInput().containsKey(JobConstants.ENABLE) &&
            getJsonInput().getBoolean(JobConstants.ENABLE));
    }
    public boolean isVMSacheck() {
        return (getJsonInput().containsKey(JobConstants.VMSACHECK) &&
            "true".equalsIgnoreCase(getJsonInput().getString(JobConstants.VMSACHECK)));
    }
    public boolean isRestartVMs() {
        return (getJsonInput().containsKey(JobConstants.RESTART_VMS) &&
            "true".equalsIgnoreCase(getJsonInput().getString(JobConstants.RESTART_VMS)));
    }
    public boolean isDryRun() {
        return (getJsonInput().containsKey(JobConstants.DRYRUN) &&
            "true".equalsIgnoreCase(getJsonInput().getString(JobConstants.DRYRUN)));
    }
    public boolean isDisable() {
        return ((getJsonResult().containsKey(JobConstants.DISABLE_C3_HYPERVISOR) &&
            "true".equalsIgnoreCase(getJsonResult().getString(JobConstants.DISABLE_C3_HYPERVISOR)))) ||
            ((getJsonInput().containsKey(JobConstants.DISABLE_C3_HYPERVISOR) &&
                    "true".equalsIgnoreCase(getJsonInput().getString(JobConstants.DISABLE_C3_HYPERVISOR))));
    }

	public boolean isDisableBeforePowerOn() {
		return ((getJsonResult().containsKey(JobConstants.DISABLE_C3_HYPERVISOR_BEFORE_POWERON) && "true"
				.equalsIgnoreCase(getJsonResult().getString(JobConstants.DISABLE_C3_HYPERVISOR_BEFORE_POWERON))))
				|| ((getJsonInput().containsKey(JobConstants.DISABLE_C3_HYPERVISOR_BEFORE_POWERON)
						&& "true".equalsIgnoreCase(
								getJsonInput().getString(JobConstants.DISABLE_C3_HYPERVISOR_BEFORE_POWERON))));
	}

	public boolean skipOffBoard(){
		return getJsonInput().containsKey(JobConstants.FAULTYMIGRATE_SKIP_OFFBOARD) && getJsonInput().getBoolean(JobConstants.FAULTYMIGRATE_SKIP_OFFBOARD);
	}
    public boolean isBypassLB() {
        return (getJsonInput().containsKey(JobConstants.BYPASS_LB) &&
            "true".equalsIgnoreCase(getJsonInput().getString(JobConstants.BYPASS_LB)));
    }
    public boolean isBypassDiagnostics() {
        return (getJsonInput().containsKey(JobConstants.BYPASS_DIAGNOSTICS) &&
            getJsonInput().getBoolean(JobConstants.BYPASS_DIAGNOSTICS));
    }
    
    public boolean isBypassTrace() {
    	return (getJsonInput().containsKey(JobConstants.BYPASS_TRACE) && "true".equalsIgnoreCase
    			(getJsonInput().getString(JobConstants.BYPASS_TRACE)));
    }
    public boolean isBypassCreateCompute() {
    	return true;
        //return (getJsonInput().containsKey(JobConstants.SKIP_CREATE_COMPUTE) &&
        //        getJsonInput().getBoolean(JobConstants.SKIP_CREATE_COMPUTE));
    }
    public String getInputKey(String key) {
        return (getJsonInput().containsKey(key) ?  getJsonInput().getString(key) : null);
    }
    public boolean isManagedByPaas() {
        return (getJsonInput().containsKey(JobConstants.PAAS_MANAGED) &&
                getJsonInput().getBoolean(JobConstants.PAAS_MANAGED));
    }
    public boolean isManagedByOthers() {
        return (getJsonInput().containsKey(JobConstants.OTHERS_MANAGED) &&
                getJsonInput().getBoolean(JobConstants.OTHERS_MANAGED));
    }
    
    public boolean containesReservedresource() {
    	return (getJsonInput().containsKey(JobConstants.RESERVED_RESOURCE)); 
    }
}
