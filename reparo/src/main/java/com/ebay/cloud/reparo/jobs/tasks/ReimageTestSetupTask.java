package com.ebay.cloud.reparo.jobs.tasks;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.domainconfig.DomainConfigConstants.DOMAIN;
import com.ebay.cloud.reparo.domainconfig.DomainConfigConstants;
import com.ebay.cloud.reparo.domainconfig.DomainConfigManager;
import com.ebay.cloud.reparo.ironic.IronMan;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

import net.sf.json.JSONObject;

public class ReimageTestSetupTask {
	public final static String TASK_NAME = ReimageTestSetupTask.class.getName(); 
	
	public static String defaultProfile = PaasContext.getProperty("reparo.reimage.default_test_profile", "ubuntu18.04");
	public static String defaultTessProfile = PaasContext.getProperty("reparo.reimage.default_test_profile", "centos-atomic");
	public static String defaultIronicProfile = PaasContext.getProperty("reparo.reimage.ironic.default_test_profile", "bm-hardened-centos7-x86_64");
	public static String defaultVersion = PaasContext.getProperty("reparo.reimage.default_test_version", "1.0.7");
	public static String defaultESXProfile = PaasContext.getProperty("reparo.reimage.esx_default_test_profile", "raptor-esx");
	public static String defaultESXVersion = PaasContext.getProperty("reparo.reimage.esx_default_test_version", "1.3.3");
    private static final RollingTimer Task = RollingTimer.getTimer(
        "JobsManager." + TASK_NAME, "Setup parameters for Generic Reimage Test");

    public static Entity describe() {
        return DescribeUtils.describeStage(TASK_NAME,
            Entity.DIAGNOSTICS_SERVICE,
            "Setup parameters for Generic Reimage Test");
    }

    public boolean execute(JobContext ctx) throws Exception {

        RollingTimer rt = Task.copy();

        final JSONObject jsonResult = ctx.getJsonResult();
        final JSONObject jsonInput = ctx.getJsonInput();
        PaasResponse r = new PaasResponse(TASK_NAME, null, null, null, null);
        try {
        	
        	final String target = jsonInput.getString(JobConstants.TARGETS);
        	String osProfile = (String)DomainConfigManager.getInstance().findDomainConfigValue(target, DomainConfigConstants.REIMAGE_OSPROFILE);

        	final String fqdn = jsonInput.getString(JobConstants.NODE_SERVER);
            if (StringUtils.isBlank(target)) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR, "Asset tag not found");
                return false;
            }

			if (!jsonResult.containsKey(JobConstants.OSPROFILE)) {
				if(StringUtils.isNotBlank(osProfile)){
					jsonResult.put(JobConstants.OSPROFILE, osProfile);
				} /*else if (IronMan.getInstance().isIronicNode(jsonInput.getString(JobConstants.TARGETS))) {
					jsonResult.put(JobConstants.OSPROFILE, defaultIronicProfile);
				}*/ else if(DomainConfigManager.getInstance().isDomain(DOMAIN.STRATUSESX, target)){
					jsonResult.put(JobConstants.OSPROFILE, defaultESXProfile);
					jsonResult.put(JobConstants.VERSION, defaultESXVersion);
				} else {
					jsonResult.put(JobConstants.OSPROFILE, defaultProfile);
				}
			}

            if (!jsonResult.containsKey(JobConstants.VERSION))
            	jsonResult.put(JobConstants.VERSION, defaultVersion);
            
            //version is default. 
            if (!jsonResult.containsKey(JobConstants.FQDN)){
            	jsonResult.put(JobConstants.FQDN, fqdn);
            }
           
            ctx.setResult(jsonResult);
    		ctx.changeJobData(JobStatusEnum.EXECUTING, 
    				String.format("Setup reimage test succeeded. profile: %s version %s", 
    						jsonResult.get(JobConstants.OSPROFILE),
    						jsonResult.get(JobConstants.VERSION)));
    						
    		return true;
    		
        }catch(Exception e){
        	jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSMODEL.toString());
            ctx.setResult(jsonResult);
            ctx.changeJobData(JobStatusEnum.ERROR, 
            		"Setup Reimage Test: " + e.getMessage());                  
            LOG.ERROR(this, e, "Failed in setup reimage test");    
            return false;
        	
        } finally {
            rt.stop();
        }
    }
    
   
 
}
