package com.ebay.cloud.reparo.jobs.hwvalidation;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.sf.json.JSONObject;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStateData;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.google.gson.Gson;

public class HWValidationInitialTask {

	private static final RollingTimer Task = RollingTimer.getTimer(
	        "JobsManager.HWValidationInitialTask", "HWValidation InitialTask");
	    public static Entity describe() {
	        return DescribeUtils.describeStage("HWValidationInitialTask",
	            Entity.JOB_SERVICE,
	            "Prepare test case list for ExecuteTestTask");
	    }
	    
	    public final boolean execute(JobContext ctx) throws Exception {
	        RollingTimer rt = Task.copy();
	        try {
	            LOG.DEBUG(this, "HWValidationInitialTask: HWValidationInitialTask::execute() begin");
	            rt.start();

	            final JobStateData jobStateData = ctx.getJobStateData();
	            final JSONObject jsonInput = ctx.getJsonInput();
	            final JSONObject jsonResult = ctx.getJsonResult();
	            jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_HW_INIT);
	            jsonResult.put(JobConstants.ID, jsonInput.getString(JobConstants.ID));
	            jsonResult.put(JobConstants.NAME, jsonInput.getString(JobConstants.NAME));
	           
	            final String targets = jsonInput.getString(JobConstants.TARGETS);
	            final String type = jsonInput.getString(JobConstants.TYPE);
	            ctx.changeJobData(JobStatusEnum.EXECUTING, "Getting HW validation config file for "+type+" of "+targets);
	            final String[] scriptLinkNType = getScriptLink(targets, type);
	            if(scriptLinkNType==null || scriptLinkNType.length<2){
	            	ctx.changeJobData(JobStatusEnum.COMPLETED, "HW validation case "+type+" of "+targets+" not configured for its sku. Skipped.");
	            	return true;
	            }
	            final String scriptLink = scriptLinkNType[0];
	            final String scriptType = scriptLinkNType[1];
	            
	            ctx.changeJobData(JobStatusEnum.EXECUTING, "Parsing config "+scriptLink+" to execute.");
	            List<HWValidationTest> testList = parseConfig(scriptLink, scriptType);
	            if(testList==null || testList.size()==0){
	            	ctx.changeJobData(JobStatusEnum.ERROR, "Error Parsing config "+scriptLink);
	            	return false;
	            }
	            jsonResult.put(JobConstants.TEST_LIST, testList);
	            jsonResult.put(JobConstants.EXECUTE_INDEX, 0);

	            ctx.setResult(jsonResult);
	            ctx.changeJobData(JobStatusEnum.EXECUTING, "Going to execute "+testList.size()+" steps/cases.");

	            LOG.DEBUG(this, "MigrateAssetInitialTask: MigrateAssetInitialTask::execute() leave");
	            return true;
	        } finally {
	            LOG.DEBUG(this, "MigrateAssetInitialTask: MigrateAssetInitialTask::execute() finally");
	            rt.stop();
	        }
	    }
	    
	    private static List<HWValidationTest> parseConfig(final String scriptLink, String scriptType) {
	    	List<HWValidationTest> resultList = new ArrayList<HWValidationTest>();
	    	try{
		    	if(scriptLink==null){
		    		return null;
		    	}
		    	ScriptType type = ScriptType.parse(scriptType);
		    	if(ScriptType.BASH==type){
		    		HWValidationTest t = new HWValidationTest();
		    		t.setRuns(1);		    		
		    		t.setReparo_command(scriptLink);		    		
		    		resultList.add(t);
		    		
		    	}else if(ScriptType.CONF==type){
		    		Map<String, String> headers = new HashMap<String, String>();    		
		    		headers.put("PRIVATE-TOKEN", "ENRyGm2rWJR9Qxt-UY73");	    		
		    		String response = NetworkUtil.getRestAPI(scriptLink, headers);    		
		            Gson gson = new Gson();
		            Response json = gson.fromJson(response, Response.class);
		            List<HWValidationTest> testList = json.getTests();	 
		            if (testList==null || testList.size()==0){
		            	return null;
		            }
		            Collections.sort(testList, new Comparator<HWValidationTest>(){
		                public int compare(HWValidationTest o1, HWValidationTest o2) {
		                	return o1.run_order-o2.run_order;	                    
		                }
		             });
		            
		            for (HWValidationTest test: testList){	        	            	
		            	int active = test.getActive();	
		            	int runs = test.getRuns();
		            	if (active>0){
		            		for (int i=0;i<runs;i++){
		            			resultList.add(test);
		            		}
		            	}
		            	
		            }
		    	}else{
		    		return null;
		    	}
	    	}catch(Exception e){
	    		String message = "Error parseing test config "+ scriptLink;
	    		LOG.ERROR(e, message);
	    	}
	    	return resultList;
	        
	    }
	    
	    private static class Response {
		    List<HWValidationTest> tests;

			public List<HWValidationTest> getTests() {
				return tests;
			}

			public void setTests(List<HWValidationTest> tests) {
				this.tests = tests;
			}	
		    
		    
		}
	    public static enum ScriptType{
			CONF("conf"), BASH("sh"), UNKNOWN("Unknown");
			private String name;        
	        private ScriptType(String name) {
	            this.name = name;            
	        }
	        public String getName() {
	            return name;
	        }
	        public void setName(String name) {
	            this.name = name;
	        }
	        static public ScriptType parse(String value){
	    		try{
	    			return ScriptType.valueOf(value);
	    		}catch(Exception e){
	    			return UNKNOWN;
	    		}
	    	}
		}
	    
	    public static enum HWValidationType{
			INTEGRATION("INTEGRATION"), DRAM("DRAM"),BIOS("BIOS"),RAID("RAID"),NIC("NIC"),UNKNOWN("UNKNOWN");
			private String name;        
	        private HWValidationType(String name) {
	            this.name = name;            
	        }
	        public String getName() {
	            return name;
	        }
	        public void setName(String name) {
	            this.name = name;
	        }
	        static public HWValidationType parse(String value){
	    		try{
	    			return HWValidationType.valueOf(value);
	    		}catch(Exception e){
	    			return UNKNOWN;
	    		}
	    	}
		}
		
	    public static String[] getScriptLink(String assetId, String type) {	  
	    	try{
		    	if (type!=null){
		    		type = type.toUpperCase();
		    	}
		    	HWValidationType testType = HWValidationType.parse(type);	    	
		    	switch(testType){
		    	case DRAM:
		    	case INTEGRATION:	
		    		Entity config = StateServer.getInstance().hwValidationConf(assetId, testType).getSingle();
		    		if (config!=null){
		    			JSONObject obj = JSONObject.fromObject(config.get("operations"));
		    			String resource = obj.getJSONObject("integrationtest").getString("resource");
		    			String tp = obj.getJSONObject("integrationtest").getString("type");
		    			if (tp!=null && tp.toLowerCase().indexOf("shell")>-1){
		    				return new String[]{resource, ScriptType.BASH.name()};
		    			}else{
		    				return new String[]{resource, ScriptType.CONF.name()};
		    			}	    		
		    		}
		    	    	
		    	default:
		    		return null;
		    	}
	    	}catch(Exception e){
	    		return null;
	    	}
	    }
	   
}
