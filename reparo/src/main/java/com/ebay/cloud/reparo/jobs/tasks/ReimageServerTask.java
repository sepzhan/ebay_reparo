package com.ebay.cloud.reparo.jobs.tasks;

import java.util.Date;

import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;
import org.apache.commons.lang.Validate;
import org.jsoup.helper.StringUtil;

import com.ebay.cloud.cms.typsafe.entity.ICMSEntity;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.bm.management.DefaultPerfromRequest;
import com.ebay.cloud.reparo.bm.management.DefaultPerfromResponse;
import com.ebay.cloud.reparo.bm.management.PerformResponse;
import com.ebay.cloud.reparo.bm.management.ProvisionType;
import com.ebay.cloud.reparo.bm.management.tess.TessProvisonService;
import com.ebay.cloud.reparo.bm.management.tess.TessReimageServerRequest;
import com.ebay.cloud.reparo.cms.CMSUpdate;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.iaas.FaultMap;
import com.ebay.cloud.reparo.iaas.IaasFaults;
import com.ebay.cloud.reparo.iaas.IaasManager;
import com.ebay.cloud.reparo.ironic.IronMan;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.JobUtil;
import com.ebay.cloud.reparo.multisku.SKUReport;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStateData;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.workflow.WorkflowConstants;
import com.ebay.cloud.reparo.workflow.WorkflowManager;

public class ReimageServerTask {

    public static final int TIMEOUT = PaasContext.getIntProperty("iaas.reimageServer.timeout", 240) * 60;
    private static final RollingTimer Task = RollingTimer.getTimer(
            "JobsManager.ReimageServer", "IAAS REIMAGE_SERVER");

    public static Entity describe() {
        return DescribeUtils.describeStage("ReimageServerTask",
            Entity.IAAS_SERVICE,
            "Call IAAS to reimage the bare metal server.");
    }
    
    public boolean execute(JobContext ctx) throws Exception {
        RollingTimer rt = Task.copy();
        try {
            rt.start();
            final JobStateData jobStateData = ctx.getJobStateData();
            final JSONObject jsonResult = ctx.getJsonResult();
            final JSONObject jsonInput = ctx.getJsonInput();
            
            jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_REIMAGE_SERVER);
            jsonResult.put(JobConstants.ACTIVATE_TIME, (new Date()).getTime() / 1000);
            jsonResult.put(JobConstants.VALIDATE_IAAS_JOB_TIME, TIMEOUT+3600);
            jsonResult.put(JobConstants.JOB_TYPE, JobConstants.REIMAGESERVER);

            // Only a single target is expected for delete compute
            final String target = jsonInput.getString(JobConstants.TARGETS);
            if (StringUtils.isBlank(target)) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR, "Asset tag not found");
                return false;
            }
            
            String trigger = null;
			try {
				if (ctx!=null && ctx.getJobId()!=null){
	        		String jobName = JobUtil.getJobName(ctx.getJobId().toString());
	        		String jobOwner = ctx.getJobStateData().getOwner();        		
	        		trigger = jobName+"_"+jobOwner;        		
	        	}
			}catch(Exception ignore) {}
                       
            String fqdn = "";
            String osprofile = "";
            String version = "";
            String raidConfig = "";
            
            if(jsonInput.containsKey(JobConstants.FQDN) && jsonInput.containsKey(JobConstants.VERSION) 
                    && jsonInput.containsKey(JobConstants.OSPROFILE)) {
                fqdn = jsonInput.getString(JobConstants.FQDN);
                osprofile = jsonInput.getString(JobConstants.OSPROFILE);
                version = jsonInput.getString(JobConstants.VERSION);
                if (jsonInput.containsKey(JobConstants.RAID_CONFIG)) {
                    raidConfig = jsonInput.getString(JobConstants.RAID_CONFIG);
                }               
			} else if (jsonResult.containsKey(JobConstants.FQDN) && jsonResult.containsKey(JobConstants.OSPROFILE)) {
				fqdn = jsonResult.getString(JobConstants.FQDN);
				osprofile = jsonResult.getString(JobConstants.OSPROFILE);				
				if (jsonResult.containsKey(JobConstants.RAID_CONFIG)) {
					raidConfig = jsonResult.getString(JobConstants.RAID_CONFIG);
				}

			} else {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                return false;
            }
            
            if(jsonInput.containsKey(JobConstants.IMAGE_OSPROFILE) && jsonInput.containsKey(JobConstants.IMAGE_VERSION)){
            	if(!StringUtil.isBlank(jsonInput.getString(JobConstants.IMAGE_OSPROFILE)) && !StringUtil.isBlank(jsonInput.getString(JobConstants.IMAGE_VERSION))){
	            	osprofile = jsonInput.getString(JobConstants.IMAGE_OSPROFILE);            	                	
	                version = jsonInput.getString(JobConstants.IMAGE_VERSION);
	                ctx.changeJobData(JobStatusEnum.EXECUTING, 
	        				String.format("reset reimage osprofile and version with customer defined profile: %s version %s", 
	        						osprofile,
	        						version));
            	}
            }
     
            try {
            	String owner = null;
            	String assetId = jsonInput.getString(JobConstants.ID);
            	if (!Validator.isAsset(assetId)) {
					throw new Exception("Not valid asset: " + assetId);
				}
            	
            	try{
	            	EntityResult result = StateServer.getInstance().asset(null, assetId, 
	                        StateServer.SOURCE.DEFAULT);
	                Entity asset = result.getSingle();
	                owner = asset.get(StateConstants.OWNER);
            	}catch(Exception ignore){}
            	
            	if(StateConstants.MANAGEDBY_Tess.equalsIgnoreCase(owner)){
            		if(fqdn == null){
	            		try{
		                	EntityResult noderesult = StateServer.getInstance().nodeServerLogicalOnAsset(assetId, StateServer.SOURCE.DEFAULT);
		                    Entity nodeServer = noderesult.getFirst();
		                    if (nodeServer != null) {
		                    	fqdn = nodeServer.get(StateConstants.FQDN);
		                    }   
	            		}catch(Exception ignore){}
            		}
            		String sfqdn = fqdn;
                	if(sfqdn!=null && sfqdn.indexOf(".")>0){
                		sfqdn = TessProvisonService.getShortFQDN(assetId);
                	}else{
                		sfqdn="tess-reparo-"+assetId;
                	}
            		
            		DefaultPerfromRequest reimageRequest = new DefaultPerfromRequest(assetId, sfqdn, "reimage server");
        			DefaultPerfromResponse reimageResponse = new DefaultPerfromResponse(sfqdn,
        					ProvisionType.REIMAGE_SERVER);
        			TessReimageServerRequest reimageServerRequest = new TessReimageServerRequest(reimageRequest);
        			PerformResponse resp = reimageServerRequest.perform(reimageResponse);
        			if(!resp.getStatus()){
        				String rebootMsg = "Failure reimageing server " + target + " : " + 
    	                        resp.getResult().getString("response");    	                    
    	                    jsonResult.put(JobConstants.REASON, rebootMsg);
    	                    ctx.setResult(jsonResult);
    	                    LOG.ERROR(this, rebootMsg);
    	                    ctx.changeJobData(JobStatusEnum.EXECUTING, 
    	                            rebootMsg);
    	                    return false;
        			}else{
        				ctx.changeJobData(JobStatusEnum.EXECUTING, "Tess Reimage server initiated. Server id:" + resp.getId());
	                    jsonResult.put(JobConstants.JOBID, ProvisionType.REIMAGE_SERVER+"@"+resp.getId());
	                    ctx.setResult(jsonResult);
	                    return true;
        			}
            	}else{
	                PaasResponse r = new PaasResponse("reimageServer", target, null, null, null);
	                ICMSEntity nodeServerEntity = StateServer.getInstance().getNodeServerByFqdn(fqdn);
					String nodeType = (String)nodeServerEntity.getFieldValue("nodeType");
					
					if(StringUtils.equalsIgnoreCase(nodeType, JobConstants.VIRTUAL_NODE)){
						LOG.INFO(this, String.format("reimage a vm %s ", fqdn));
						 IaasManager.getInstance().reimageServer(r, fqdn, osprofile, version, raidConfig);
					}else{
						LOG.INFO(this, String.format("reimage a phy server %s ", fqdn));
						EntityResult assetresult = StateServer.getInstance().asset(null, assetId, SOURCE.DEFAULT);
						String rackid  = StateServer.getInstance().getRack(assetId, SOURCE.DEFAULT);
			        	SKUReport report = new SKUReport(rackid, assetresult.getSingle());
			        	boolean skustatus = report.run(trigger);
			        	if(!skustatus){
			        		LOG.INFO(this, "sku validation failed with "+report.getFault()+" and details "+report.getStatus("details")+"--target asset ["+assetId+"]");
			        		String hwString = report.getHWFaultsDetails();
			        		if(StringUtils.isNotBlank(hwString)){
			        			ctx.changeJobData(JobStatusEnum.EXECUTING, "Hardware issue found ["+hwString+ " ] when proceed sku validation,skip reimage");
		        				return false;
			        		}
			        	}
			        	String payload = report.getPayload();
			        	LOG.INFO(this, "no hardware issue found after sku validation and detail result :"+report.getStatus().expand()+"--target asset ["+assetId+"]");
			        	LOG.DEBUG(this, "proceed payload for asset ["+assetId+"] \n :"+payload);
		
						Boolean ironic;
						try {
							ironic = PaasContext.getBooleanProperty("ironic.remediation.reimage.enable", true)
									&& IronMan.getInstance().isIronicNode(assetId);
						} catch (Exception exception) {
							if (!PaasContext.getBooleanProperty("auth.keystone.disabled", false)) {
								throw exception;
							}
							String message = "Unable to determine Ironic ownership for " + assetId + ": "
									+ exception.getMessage();
							LOG.ERROR(this, exception, message);
							jsonResult.put(JobConstants.REASON, FaultReport.FAULT.C3ERROR.toString());
							ctx.setResult(jsonResult);
							ctx.changeJobData(JobStatusEnum.ERROR, exception, message);
							return false;
						}
		
		                if (StringUtils.isBlank(osprofile)){
		                	osprofile="";
		                }
		                if (StringUtils.isBlank(version)){
		                	version="";
		                }
		                if (StringUtils.isBlank(raidConfig)){
		                	raidConfig="";
		                }
		                try{
			    			String workflowInputs = "{\"assetid\":\""+assetId+"\",\"fqdn\":\""+fqdn+"\",\"ironic\":\""+ironic+"\",\"osprofile\":\""+osprofile+"\",\"version\":\""+version+"\",\"formatType\":\"\",\"raidConfig\":\""+raidConfig+"\",\"_target\":\""+assetId+"\",\"target\":\""+fqdn+"\",\"fixnodelom\":false}";
			    			String workflowDefinitionKey = PaasContext.getProperty("reparo.reimage.workflow.hadoop.name.", "ReimageWorkflowHadoop");
			    			r.setUser(WorkflowConstants.WORKFLOW_EXECUTION_ENGINE_ADMIN_USER);
			    			WorkflowManager.instance().scheduleWorkflow(r, null, PaasContext.getProperty("reparo.workflow.projectid.hadoop", "862e462fd3734f40bd8b02fc90278474"), workflowDefinitionKey, workflowInputs);
		                }catch(Exception ignore){}
					}
	                
	    			String jobid = r.getId();
	    			
	    			if(StringUtils.isBlank(jobid)){
	                    String message = "Failure reimaging " + fqdn + " : " + r.getStatus().getMessage();
	                    LOG.ERROR(this, message);
	                    FaultMap fmap = IaasFaults.find(r.getStatus().getMessageCode());
	                    FaultReport.FAULT fault = FaultReport.FAULT.IAAS;
	                    if (fmap != null) {
	                        fault = fmap.getFault();
	                    }
	                    jsonResult.put(JobConstants.REASON, fault.toString());
	                    jsonResult.put(JobConstants.REIMAGESERVER_DONE, true);
	                    ctx.setResult(jsonResult);
	                    ctx.changeJobData(JobStatusEnum.EXECUTING,
	                            message);
	                    return false;
	                } else {
	                    ctx.changeJobData(JobStatusEnum.EXECUTING,
	                            "ReimageServer initiated with Image profile:"+osprofile+" "+version+".IAAS Job id:" + r.getId());
	                    jsonResult.put(JobConstants.JOBID, r.getId());
	                    jsonResult.put(JobConstants.REIMAGESERVER_DONE, true);
	                    ctx.setResult(jsonResult);
	                    return true;
	                }
            	}
            } catch (Exception xe) {
                String message = "Failure reimaging server on " + fqdn;
                LOG.ERROR(this, xe, message);
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.EXECUTING, xe, message);
                return false;
            }

        } finally {
            rt.stop();
        }
    }
}
