package com.ebay.cloud.reparo.jobs.tasks;

import java.util.Date;

import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.irc.IRCManager;
import com.ebay.cloud.reparo.irc.IRCUtil;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.paas.PaasManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStateData;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateSearch;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServerApp;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.EmailNotifyUtil;
import com.ebay.cloud.reparo.util.LOG;


public class FlexDownServerTask {

    private static PaasManager s_paasManager = PaasManager.getInstance();
    public static final int TIMEOUT = PaasContext.getIntProperty("flexdown.timeout", 60) * 60;
    private static final RollingTimer Task = RollingTimer.getTimer(
        "JobsManager.flexdownserver", "PAAS FLEXDOWN_SERVER");

    public static Entity describe() {
        return DescribeUtils.describeStage("FlexDownServerTask",
            Entity.PAAS_SERVICE,
            "Call PAAS to flex down the faulty Servers/VMs from their respective services.");
    }

    public boolean execute(JobContext ctx) throws Exception {
        RollingTimer rt = Task.copy();
        try {
            rt.start();
            final JSONObject jsonResult = ctx.getJsonResult();
            final JSONObject jsonInput = ctx.getJsonInput();
            final JobStateData jobStateData = ctx.getJobStateData();
            boolean ircEnabled = PaasContext.getBooleanProperty("irc.enable", false);
            
            jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_FLEXDOWN);
            jsonResult.put(JobConstants.ACTIVATE_TIME, (new Date()).getTime() / 1000);
            jsonResult.put(JobConstants.VALIDATE_PAAS_JOB_TIME, TIMEOUT);
            jsonResult.put(JobConstants.JOB_TYPE, "Flexdown");
            
            boolean ircSent = false;
            if (ircEnabled && ctx.isApplicableCOS()) {
                ircSent = IRCManager.getInstance().sendMessage("Start Flexdown "
                        + IRCUtil.formatFlexServerMessage(ctx, jsonResult,"Flex down"));
            }
            
            String envi = "";
            String appServiceLbl = "";
            String fqdn = "";
            String appServiceId="";
            if (jsonInput.containsKey(JobConstants.ENVIRONMENT_LABEL)) {
                envi = jsonInput.getString(JobConstants.ENVIRONMENT_LABEL);
            }
            
            if (jsonInput.containsKey(JobConstants.APP_SERVICE_LABEL)) {
                appServiceLbl = jsonInput.getString(JobConstants.APP_SERVICE_LABEL);
            }
            
            
            if (jsonInput.containsKey(JobConstants.APP_SERVICE_ID)) {
                appServiceId = jsonInput.getString(JobConstants.APP_SERVICE_ID);
            }
            
            if (jsonInput.containsKey(JobConstants.FQDN)) {
                fqdn = jsonInput.getString(JobConstants.FQDN);
            }
            
            
            
            
            String target = jsonInput.getString(JobConstants.TARGETS);
            if (StringUtils.isBlank(target)) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR, 
                    "There are no server(s) available to be flexed down");
                return false;
            }
            
            if (jsonInput.containsKey(JobConstants.OTHERS_MANAGED) && jsonInput.getBoolean(JobConstants.OTHERS_MANAGED)) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.CMS.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR, 
                    "The server you are trying to delete has application service that is not managed by PAAS. " +
                    "Please contact the appropriate owner to delete compute.");
                return false;
            }
            if (jsonInput.containsKey(JobConstants.REASON) && StringUtils.isNotBlank(jsonInput.getString(JobConstants.REASON))) {
                ctx.changeJobData(JobStatusEnum.EXECUTING,
                        String.format("Reason for Delete Compute: %s", jsonInput.getString(JobConstants.REASON)));
            }
            
            
            if(jsonInput.containsKey(JobConstants.RAPTOR_MIGRATION) && jsonInput.getBoolean(JobConstants.RAPTOR_MIGRATION) 
                    && (jsonResult.containsKey(JobConstants.FLEXDOWN_TARGETS) || jsonInput.containsKey(JobConstants.FLEXDOWN_TARGETS))) {
                target = jsonResult.containsKey(JobConstants.FLEXDOWN_TARGETS) ? jsonResult.getString(JobConstants.FLEXDOWN_TARGETS) :
                    jsonInput.getString(JobConstants.FLEXDOWN_TARGETS);
            }
            
            PaasResponse r = new PaasResponse("flexdownServer", null, null, null, null);
            try
            {
                if (!s_paasManager.flexdown(r, envi, appServiceLbl, appServiceId, fqdn)) {
                    String flexdownMsg = "Failure flexing down server ";
                    LOG.ERROR(this, flexdownMsg);
                    jsonResult.put(JobConstants.REASON, FaultReport.FAULT.PAAS.toString());
                    ctx.setResult(jsonResult);
                    ctx.changeJobData(JobStatusEnum.ERROR, 
                            flexdownMsg+ " : " +r.getStatus().getMessage());
                    
                } else {
                       ctx.changeJobData(JobStatusEnum.EXECUTING, 
                            "Flexdown initiated. PAAS Job id:"+s_paasManager.getPaasJobUrl(r.getId()));
                       jsonResult.put(JobConstants.JOBID, r.getId());
                       ctx.setResult(jsonResult);
                       
                       //Notify tenants
                       if (jsonInput.containsKey(JobConstants.EMAIL_NOTIFY_TENANTS) && jsonInput.getBoolean(JobConstants.EMAIL_NOTIFY_TENANTS)){
                           StateServerApp stateApp = StateServer.getInstance().getStateServerApp();
                           EntityResult instanceresult = stateApp.serviceInstance(target);
                           Entity instanceEntity = instanceresult.getSingle();
                           String appService = instanceEntity.get(StateConstants.APPSERVICE_ID);
                           Entity appsvc = StateSearch.getAppServiceDetails(appService);
                           String appLbl = appsvc.get(StateConstants.LABEL);
                           EntityResult result = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(), "inst:"+fqdn, 1, true);
                           if (result != null && result.getTotalNum() == 1) {
                               Entity instance = result.getSingle();
                               String email = EmailNotifyUtil.getEmail(instance, appsvc.get(StateConstants.ODB_ID), false);
                               if (StringUtils.isNotBlank(email)) {
                                   ctx.changeJobData(JobStatusEnum.EXECUTING, "Email notification about compute deletion sent to: " + email);
                                   EmailNotifyUtil.sendEmail(email, null, null, instance, r.getId(), 
                                           appLbl, null, "Delete Compute in Progress", PaasContext.getProperty("ctx.mail.notify.nukevm.template"));
                                   ctx.changeJobData(JobStatusEnum.EXECUTING, 
                                           "Email notification sent to "+ email);
                               } else {
                                   ctx.changeJobData(JobStatusEnum.EXECUTING, 
                                           "No escalation object found. Skipping the email notification");
                               }
                           }
                       }
                }
            } catch (Exception xe) {
                LOG.ERROR(this, "Failure flexing down server: " + target);
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR, xe, "Flexdown Failed");
          }
            return true;
        } finally {
            rt.stop();
        }
    }
}
