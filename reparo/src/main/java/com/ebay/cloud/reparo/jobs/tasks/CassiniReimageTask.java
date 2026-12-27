package com.ebay.cloud.reparo.jobs.tasks;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;

import org.apache.commons.lang.StringUtils;

import net.sf.json.JSONObject;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.cms.CMSManager;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.index.BuildTickets;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStateData;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.snow.SnowTools;
import com.ebay.cloud.reparo.snow.service.TraceAndSnowService;
import com.ebay.cloud.reparo.snow.validation.TicketPriority;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NotifyCustomerUtil;

public class CassiniReimageTask {

    private static final RollingTimer Task = RollingTimer.getTimer(
        "JobsManager.CassiniReimageCheck", "Check with Cassini if the asset should be reimaged");

    public static Entity describe() {
        return DescribeUtils.describeStage("CassiniReimageTask",
            Entity.DIAGNOSTICS_SERVICE,
            "Check with Cassini if the asset should be reimaged.");
    }

    public boolean execute(JobContext ctx) throws Exception {

        RollingTimer rt = Task.copy();
        final JobStateData jobStateData = ctx.getJobStateData();
        final JSONObject jsonResult = ctx.getJsonResult();
        final JSONObject jsonInput = ctx.getJsonInput();
        try {
        	PaasResponse r = new PaasResponse("cassiniReimageCheck", null, null, null, null);
        	String ticketId = null;
        	final String target = jsonInput.getString(JobConstants.TARGETS);
        	final String rackid = jsonInput.getString(JobConstants.PARENT);
        	final String fqdn = jsonInput.getString(JobConstants.NODE_SERVER);
        	final String cos = jsonInput.getString(JobConstants.CLASS_OF_SERVICE);
        	final String ip = jsonInput.getString(JobConstants.NODE_SERVER_IP);
            if (StringUtils.isBlank(target)) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR, "Asset tag not found");
                return false;
            }
        	cassiniReimageCheck(r, ctx, fqdn, jsonResult);
        	
        	if (r.getStatus().getStatusCode() == PaasStatus.OK) {
        		ctx.setResult(jsonResult);
				ctx.changeJobData(JobStatusEnum.EXECUTING,
						r.getStatus().getMessage());
				return true;
        	} else {        		
                return false;
        	}
        } catch (Exception e) {
        	LOG.ERROR(CassiniReimageTask.class, e, "Exception occured while creating ticket.");
            ctx.changeJobData(JobStatusEnum.EXECUTING, e,
                "Exception occured while creating ticket.");
            return false;
        } finally {
            rt.stop();
        }
    }
    
    public static void cassiniReimageCheck(PaasResponse r, JobContext ctx, String fqdn, JSONObject jsonResult) {
		String url = PaasContext.getProperty("cassini.reimagecheck.rest.uri");
		CMSManager cmsManager = StateServer.getInstance().getCMSManager();
		String token = cmsManager.getAuth(CMSManager.AUTH_REPARO, 
                PaasContext.getProperty("cms.reparo.username"),
                PaasContext.getProperty("cms.reparo.password"));
		String urlInput = buildReimageCheckInput(url, fqdn, token);
		ctx.changeJobData(JobStatusEnum.EXECUTING,
				"Cassini reimage check URL: " + urlInput);
		JSONObject result;
		try {
			result = NotifyCustomerUtil.getJSON(urlInput, null, null);
			if (result == null) {
				jsonResult.put(JobConstants.FQDN, fqdn);
				jsonResult.put(JobConstants.OSPROFILE, "cassini");
				r.getStatus().setStatusCode(PaasStatus.OK);				
				r.getStatus().setMessage("No response from Cassini reimage check api, using cassini profile and blessed version");				
			}else{	
				boolean raidreturned = true;
				if (!result.containsKey("Raid") && result.containsKey("Profile")) {						
					raidreturned = false;						
				}
				if (!result.containsKey("Profile") || !result.containsKey("Version")) {
					jsonResult.put(JobConstants.FQDN, fqdn);
					jsonResult.put(JobConstants.OSPROFILE, "cassini");
					r.getStatus().setStatusCode(PaasStatus.OK);				
					r.getStatus().setMessage("No response from Cassini reimage check api, using cassini profile and blessed version");
				} else {
					String profile = result.getString("Profile");
					String version = result.getString("Version");
					if ("4.0.5".equals(version)){
						version = "4.0.6";
					}
					String raid = "";
					if (raidreturned) {
						String rd = result.getString("Raid");
						if (rd.contains("raid")) {
							raid = rd;
						} else {
							raid = "raid" + rd;
						}
						jsonResult.put(JobConstants.RAID_CONFIG, raid);
					}						
					jsonResult.put(JobConstants.FQDN, fqdn);
					jsonResult.put(JobConstants.OSPROFILE, profile);
					jsonResult.put(JobConstants.VERSION, version);
					r.getStatus().setStatusCode(PaasStatus.OK);
					r.getStatus().setMessage("Cassini reimage check returned true with Profile: " + profile + ", Version: " + version + " and Raid: " + raid);
				}
			} 
		} catch (Exception e) {
			LOG.ERROR(CassiniReimageTask.class,
					"Exception occured while performing Cassini reimage check for "
							+ fqdn + "" + e.getMessage());
			jsonResult.put(JobConstants.FQDN, fqdn);
			jsonResult.put(JobConstants.OSPROFILE, "cassini");
			r.getStatus().setStatusCode(PaasStatus.OK);				
			r.getStatus().setMessage("Error getting response from cassini reimage check api, using cassini profile and blessed version");		
		}
		
	}
    
    public static String buildReimageCheckInput(String url, String fqdn, String authkey) {
    	try {
    		url += "?node="+fqdn+"&token="+URLEncoder.encode(authkey, "UTF-8");
    		return url;
    	} catch (UnsupportedEncodingException e) {
    		LOG.ERROR(CassiniReimageTask.class,
					"Exception occured while encoding cms token "
							+ e.getMessage());
    		return null;
    	}		
	}
 
}
