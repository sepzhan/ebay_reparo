package com.ebay.cloud.reparo.jobs.bootstrap;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.apache.commons.lang3.StringUtils;

import net.sf.json.JSONObject;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.scheduler.JobException;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.util.LOG;

public class ValidateRackProfile {
	
	public static String mapRackProfile(String rackProfile){
		 if (rackProfile == null) {
             return null;
        }
		List<String>  baseprofiles = PaasContext.getListProperty("base.profiles");
		rackProfile = rackProfile.toLowerCase();
		for (String base: baseprofiles) {
			List<String> keyWords = PaasContext.getListProperty(base+".profiles");
			for (String key: keyWords) {
				if (!StringUtils.isBlank(key) && StringUtils.containsIgnoreCase(rackProfile, key)) {
					return base;
				}
			}
		}
		return null;
	}
	
      public static boolean isValidStratusProfile(String rackProfile){
    	  if(StringUtils.isBlank(rackProfile))
    		  return false;
    	  rackProfile = mapRackProfile(rackProfile);
    	  rackProfile = rackProfile == null ? null:rackProfile.toLowerCase();
    	  if(PaasContext.getProperties().containsKey(rackProfile+".assets")){
    		  return true;
    	  }else{
    		  return false;
    	  }
      }
      
      public static Map<String,Integer> getRackProfileProperties(String rackProfile){
    	  rackProfile = mapRackProfile(rackProfile);
    	  rackProfile = rackProfile == null ? null:rackProfile.toLowerCase();
    	  if(!PaasContext.getProperties().containsKey(rackProfile+".assets")){
    		  return null;
    	  }
    		final String INTERFACES = rackProfile+".interfaces";
			final String ASSETS = rackProfile+".assets";
			final String SWITCHES = rackProfile+".switches";
    	  Map<String, Integer> properties =  new HashMap<String, Integer>();
    	  properties.put("interfaces", new Integer(Integer.parseInt(PaasContext.getProperty(INTERFACES))));
    	  properties.put("assets", new Integer(Integer.parseInt(PaasContext.getProperty(ASSETS))));
    	  properties.put("switches", new Integer(Integer.parseInt(PaasContext.getProperty(SWITCHES))));
    	  return properties;
      }
      
	 
	 public static boolean validateRackProfile(String rackProfile, 
        String rackid, JobContext ctx) throws JobException {

        boolean isValid = false;
	 	final JSONObject jsonResult = ctx.getJsonResult();
		if (rackProfile == null) {
			jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
            ctx.setResult(jsonResult);
            ctx.changeJobData(JobStatusEnum.ERROR,
                "Rack Validation failed: rack profile null");
            
            return false;
		}
	
		try{
			rackProfile = mapRackProfile(rackProfile);
		    rackProfile = rackProfile.toLowerCase();
		    
		    if(!(PaasContext.getBooleanProperty(rackProfile+".assets", false))) {
		    	jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
	            ctx.setResult(jsonResult);
	            ctx.changeJobData(JobStatusEnum.ERROR,
	                "Rack Validation failed: Not a valid rack profile");
	            return false;  
		    }
		    
			final String INTERFACES = rackProfile+".interfaces";
			final String ASSETS = rackProfile+".assets";
			final String SWITCHES = rackProfile+".switches";
			final String ASSETSPERFD = "assets.per.fd";
	
			if (PaasContext.getBooleanProperty(INTERFACES, false) 
					&& PaasContext.getBooleanProperty(SWITCHES, false)
					&& PaasContext.getBooleanProperty(ASSETS, false) && PaasContext.getBooleanProperty(ASSETSPERFD, false)) {
				
				EntityResult result = StateServer.getInstance().rack(rackid, true, StateServer.SOURCE.DEFAULT);
				Entity rack = result.getSingle();
				
				int numSwitches = Integer.parseInt(rack.get("switches"));
				int numServers = Integer.parseInt(rack.get("servers"));
				
			    if (numServers != Integer.parseInt(PaasContext.getProperty(ASSETS))) {
			        jsonResult.put(JobConstants.REASON, FaultReport.FAULT.ODB.toString());
					ctx.setResult(jsonResult);
					ctx.changeJobData(JobStatusEnum.ERROR, 
                        "Rack Validation failed number of assets not matching from properties");
					isValid = false; 
				} else if (numSwitches < Integer.parseInt(PaasContext.getProperty(SWITCHES))) {
					//Modified it to check if atleast enough switches
				    //Proper checking would be to check if enough node devices on these switches
			        jsonResult.put(JobConstants.REASON, FaultReport.FAULT.ODB.toString());
					ctx.setResult(jsonResult);
					ctx.changeJobData(JobStatusEnum.ERROR, 
						"Rack Validation failed number of switches not matching from properties. Expected: "+
						PaasContext.getProperty(SWITCHES)+" Available: "+numSwitches);
					isValid = false; 
				} else {
					isValid = true;
				}
			}
		} catch (Exception e) {
			LOG.DEBUG(ValidateRackProfile.class, e, 
                "Failure validating rack profile : " + rackProfile + 
                " msg : " + e.getMessage());
		}

		return isValid;	
	}
}
