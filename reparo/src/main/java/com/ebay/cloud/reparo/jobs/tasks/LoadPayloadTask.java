package com.ebay.cloud.reparo.jobs.tasks;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import net.sf.json.JSONArray;
import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;
import org.apache.commons.lang.Validate;
import org.eclipse.core.internal.jobs.JobStatus;

import com.ebay.cloud.cms.typsafe.entity.ICMSEntity;
import com.ebay.cloud.cms.typsafe.service.CMSClientContext;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.cms.CMSClient;
import com.ebay.cloud.reparo.cms.CMSUpdate;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.multisku.SKUReport;
import com.ebay.cloud.reparo.payload.DBStorageManager;
import com.ebay.cloud.reparo.payload.DefaultPayloadPersist;
import com.ebay.cloud.reparo.payload.ESStorageManager;
import com.ebay.cloud.reparo.payload.PayloadPersistService;
import com.ebay.cloud.reparo.payload.PayloadRecord;
import com.ebay.cloud.reparo.payload.StorageFactory;
import com.ebay.cloud.reparo.payload.StorageManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStateData;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.TaskStatusData;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.ConverterUtils;
import com.ebay.cloud.reparo.util.DateUtil;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.ProcessPayload;
import com.ebay.odb.tapi.ODBLookupException;


public class LoadPayloadTask {

    private static final RollingTimer Task = RollingTimer.getTimer(
        "JobsManager.loadPayloadAndUpdateWiri", "MINIOS LoadPayload");
    
    public static Entity describe() {
        return DescribeUtils.describeStage("LoadPayloadTask",
            Entity.CMS_SERVICE,
            "Reads the payload from minios and updates the CMS fields such as bmc, bios, disk, productname etc from the payload.");
    }

    public boolean execute(JobContext ctx) throws Exception {
        RollingTimer rt = Task.copy();
        try {
            rt.start();
            final JobStateData jobStateData = ctx.getJobStateData();
            final JSONObject jsonResult = ctx.getJsonResult();
            final JSONObject jsonInput = ctx.getJsonInput();
            
            jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_LOAD_PAYLOAD);
            jsonResult.put(JobConstants.ACTIVATE_TIME, (new Date()).getTime() / 1000);
            String rackid = jsonInput.getString(JobConstants.PARENT);
            String faultMsg = "Bootstrap failed";
            String payload = null;
            try
            {   
                TaskStatusData[] tasks = jobStateData.getAllTaskStatuses();
                if (tasks == null || tasks.length == 0) {
                    jsonResult.put(JobConstants.REASON, 
                        FaultReport.FAULT.STRATUSERROR.toString());
                    ctx.setResult(jsonResult);
                    ctx.changeJobData(JobStatusEnum.ERROR, "No assets for loading payload");
                    return false;
                }
                
                ArrayList<String> faultyAssets = new ArrayList<String>();
                Set<String> faults = new HashSet<String>();
                for (TaskStatusData task : tasks) {
                    if (task.getExecutionStatus() == JobStatusEnum.SUBMITTED ||
                        task.getExecutionStatus() ==  JobStatusEnum.EXECUTING) {
                        String assetid = task.getId();
                        JSONObject result = (JSONObject)task.getResult();
                       
                        try{
	                        //Creating asset server if first time onboarding
                        	CMSUpdate.addAssetServer(assetid, jobStateData.getOwner());
	                        
                        	//dual write for sddz cms - create assetserver 
                            try {
                            	String rrName  = null;
                            	try {
	                            	if (jsonInput.containsKey(JobConstants.RESERVED_RESOURCE)) {
	                            		rrName = jsonInput.getString(StateConstants.RESERVED_RESOURCE);
	                            	}
	                            	if(StringUtils.isBlank(rrName)) {
	                            		Entity reservedResource = StateServer.getInstance().reservedResourceOnAsset(assetid, 
	                                			StateServer.SOURCE.DEFAULT);
	                            		rrName = reservedResource.getName();
	                            	}
                            	}catch(Exception ignore) {}
                            	if(PaasContext.getBooleanProperty("cms.sddz.dualwrite", false) && StringUtils.endsWithIgnoreCase(rrName, "-ISO")) {
                            		LOG.INFO(this, "need do cms dualwrite for this asset>>>"+assetid+">>>"+rrName);
                            		jsonResult.put(JobConstants.SDDZ_DUALWRITE, true);
                                    ctx.setResult(jsonResult); 
                                    boolean res = CMSUpdate.sddzAddAssetServer(assetid, jobStateData.getOwner());
                                    if(res) {
                                    	task.updateStatus(JobStatusEnum.EXECUTING, "sddz create AssetServer successfully.");
                                    }else {
                                    	task.updateStatus(JobStatusEnum.EXECUTING, "sddz create AssetServer failed.");
                                    }
                            	}else {
                            		LOG.INFO(this, "skip cms dualwrite for this asset>>>"+assetid+">>>"+rrName);
                            	}
                            }catch(Exception e) {
                            	String errMsg = "sddz Exception occured while creating assetserver:" + assetid;
                            	task.updateStatus(JobStatusEnum.EXECUTING, 
                            			errMsg + " "+ e.getMessage());                                	
                                LOG.ERROR(this, errMsg+ " "+ e.getMessage());
                            }
                            
	                        //load asset
	                        EntityResult assetResult = StateServer.getInstance().asset(rackid, assetid, 
	                                StateServer.SOURCE.DEFAULT);
	                        Validate.isTrue((assetResult.getTotalNum() == 1),
	                                String.format("Asset '%s' doesn't exist", assetid));
	                        Entity asset = assetResult.getSingle();
	                        
	                        if (asset.contains(StateConstants.LOCATIONCODE)) {
	                            result.put(StateConstants.LOCATIONCODE, asset.get(StateConstants.LOCATIONCODE));
	                        }
	                        //check if asset has node server or not. If yes, check for node lom too
	                        EntityResult noderesult = StateServer.getInstance().nodeServerLogicalOnAsset(assetid, 
	                                StateServer.SOURCE.DEFAULT);
	                        if (noderesult.getTotalNum() == 1) {                           
	                            result.put(JobConstants.NODE_SERVER, noderesult.getSingle().get(JobConstants.FQDN));
	                            Map<String, String> ipAddressMap = StateServer.getInstance().ipAddressesOnAsset(assetid, StateServer.SOURCE.DEFAULT);
	                            result.put(JobConstants.IPADDRESS_MAP, ipAddressMap);
	                            
	                            EntityResult nodeLom = StateServer.getInstance().lomOnAsset(assetid, StateServer.SOURCE.DEFAULT);
	                            if (nodeLom.getTotalNum() == 1) {
	                                result.put(JobConstants.ODB_LOM_FQDN, nodeLom.getSingle().get(JobConstants.FQDN));
	                            }
	                        }
	                        
	                        //load payload
	                        
	                        SKUReport report = new SKUReport(rackid, asset);
	                        if (jsonInput.containsKey(JobConstants.PAYLOAD)) {
	                            payload = jsonInput.getString(JobConstants.PAYLOAD);
	                            if (StringUtils.isNotBlank(payload)){
	                            	//If paylaod is provided by the  minios use it for skuvalidation and persist into reparo internal db
	                            	persistPayload(rackid,assetid,payload,task);
	                            }
	                        } else {
	                            payload = report.loadYamlPayload(report, ctx, null);
	                        }
	                        if(StringUtils.isNotBlank(payload)){
	                        	report.setPayload(payload);
		                        result.put(JobConstants.PAYLOAD, payload);
		                        LOG.DEBUG(this, "Checking for SKU report on the payload");
//		                        if (!report.run()) {
//		                            task.setEndTime(new Date());
//		                            task.setAction(FaultReport.FAULT.PAYLOAD.toString());
//		                            task.setResult(jsonResult);
//		                            task.updateStatus(JobStatusEnum.ERROR, 
//		                                "MultiSKU validation failed for register asset (see Validate SKU): " + report.getFaults());
//		                            faultMsg = "MultiSKU validation failed for register asset (see Validate SKU): " + report.getFaults();
//		                            faultyAssets.add(assetid);
//		                            faults.add(FaultReport.FAULT.PAYLOAD.toString());
//		                            //StateServerUtil.changeHealthAndHealthStatus(assetid, 
//		                            //   ctx, jsonInput, faultMsg);
//		                            continue;
//		                        }
		                        
		                        //convert the payload
		                        StringBuilder registerMessage = new StringBuilder();
		                        ProcessPayload converter = new ProcessPayload(payload);
		                        try {
			                        //retrieve board serial number
			                        result.put(JobConstants.ASSET_BOARD_SERIAL_NUMBER, converter.getBoardSerialNumber());
			                        //retrieve dimms
			                        result.put(JobConstants.ASSET_DIMMS, converter.getDimms());
		                        }catch(Exception ignore) {}
		                        //retrieve spc_ep
		                        result.put(JobConstants.ASSET_SPC_URL, converter.getSpcEpUrl());
		                        //retrieve asset main nic subnet
		                        result.put(JobConstants.ASSET_MAINNIC_SUBNET, converter.getMainNicSubnet());
		                        result.put(JobConstants.ASSET_LINKED_SUBNETS, StringUtils.join(converter.getLinkedSubnets(), ","));
//		                        if (!converter.validatePayload(registerMessage)) {
//		                            LOG.ERROR(this, registerMessage.toString()+": "+assetid);
//		                            result.put(JobConstants.REASON, 
//	                                    FaultReport.FAULT.MINIOS.toString());
//		                            task.setEndTime(new Date());
//		                            task.setAction(FaultReport.FAULT.MINIOS.toString());
//		                            task.updateStatus(JobStatusEnum.ERROR, 
//		                                registerMessage.toString());
//		                            faultMsg = "Failed validating minios payload.";
//		                            faultyAssets.add(assetid);
//		                        	faults.add(FaultReport.FAULT.MINIOS.toString());
////		                            StateServerUtil.changeHealthAndHealthStatus(assetid, 
////		                                ctx, jsonInput, registerMessage.toString());
//		                            continue;
//		                        } else {
		                            //check if payload asset serial is same as asset serial
		                            if (!(converter.getAssetSerial().equalsIgnoreCase(result.getString(StateConstants.SERIAL)))) {
		                                String msg = "Asset serial mismatch. CMS has "+ result.getString(StateConstants.SERIAL) + 
		                                        " and payload has " + converter.getAssetSerial();
		                                LOG.ERROR(this, msg);
		                                result.put(JobConstants.REASON, FaultReport.FAULT.MINIOS.toString());
		                                task.setResult(result);
		                                task.setEndTime(new Date());
		                                task.setAction(FaultReport.FAULT.MINIOS.toString());
		                                task.updateStatus(JobStatusEnum.ERROR, msg);
		                                faultMsg = msg;
		                                faultyAssets.add(assetid);
			                        	faults.add(FaultReport.FAULT.MINIOS.toString());
//		                                StateServerUtil.changeHealthAndHealthStatus(assetid, ctx, 
//		                                    jsonInput, msg);
		                                continue;
		                            }
		                            
		                            if (converter.getAssetTag() == null) {		                            	
		                            	ctx.changeJobData(JobStatusEnum.EXECUTING, "Warning: Asset tag miss in payload: "+assetid);		                                
		                            }
		                            
		                            if (StringUtils.isNotBlank(converter.getEfi())) {		                            	
		                            	result.put(JobConstants.UEFI_MODE, converter.getEfi());                              
		                            }
		                            
		                            String domain = converter.getDomain();
		                            
		                            if (StringUtils.isBlank(domain)) {
	                                    String loc = StateServerUtil.getRackTLA(rackid);
		                                domain = StateServerUtil.getTLADomain(rackid, loc);
		                                result.put(StateConstants.MAIN_LOC, loc);
		                            } else {
		                            	String[] dStrings = domain.split("\\.");
		                            	if (dStrings.length > 1){
		                            		result.put(StateConstants.MAIN_LOC, dStrings[1]);
		                            	}
		                            	String loc = StateServerUtil.getRackTLA(rackid);
		                                domain = StateServerUtil.getTLADomain(rackid, loc);
		                                result.put(StateConstants.MAIN_LOC, loc);
		                                
		                            }
		                            result.put(StateConstants.DOMAIN, domain);

		                            JSONArray interfaces = converter.getAssetNetworkInfo();
		                            if (interfaces != null) {
		                                result.put(JobConstants.NETWORK_INTERFACES, interfaces);
		                            }
		                            Map<String, String> amap = converter.getAttributes();
	                            	if (amap.containsKey(StateConstants.DHCP_LOM_IP)) {
	                            		result.put(StateConstants.DHCP_LOM_IP, 
	                            				amap.get(StateConstants.DHCP_LOM_IP));
	                            	}
		                            if (amap.containsKey(StateConstants.MAC)) {
		                                result.put(StateConstants.MAC, 
		                                    amap.get(StateConstants.MAC));
		                            }
		                            if (amap.containsKey(StateConstants.ETHMAC)) {
		                                result.put(StateConstants.ETHMAC, 
		                                    amap.get(StateConstants.ETHMAC));
		                            }
		                            if (amap.containsKey(StateConstants.MANUFACTURER)) {
		                                result.put(StateConstants.MANUFACTURER, 
		                                    amap.get(StateConstants.MANUFACTURER));
		                            }
		                           
		                            task.setResult(result);
		                            task.updateStatus(JobStatusEnum.EXECUTING, 
		                                "Completed updating wiri");
		                        //}
		                        
	                        }else{
	                        	result.put(JobConstants.REASON, 
	                                    FaultReport.FAULT.MINIOS.toString());
		                        task.setResult(result);
		                        task.setEndTime(new Date());
		                        task.setAction(FaultReport.FAULT.MINIOS.toString());
		                        task.updateStatus(JobStatusEnum.ERROR, 
		                                "Unable to get latest payload from foreman for this asset, please double check the serial#.");
		                        faultMsg = "Payload is empty";
		                        faultyAssets.add(assetid);
		                        faults.add(FaultReport.FAULT.MINIOS.toString());
		                        continue;
	                        	
	                        }
	                        
	                       
                        } catch(ODBLookupException xe) {
                        	LOG.ERROR(this, xe, "Failed in LoadPayload task for asset: " + assetid + xe.getMessage());
                        	task.updateStatus(JobStatusEnum.ERROR, "Error occured while parsing payload. Please verify with the inputs.");
                        	faultMsg = "Error occured while loading payload and updating the wiri";
                        	faults.add(FaultReport.FAULT.ODB.toString());
                        	faultyAssets.add(assetid);
                        } catch(Exception e) {
                        	LOG.ERROR(this, e, "Failed in LoadPayload task for asset: " + assetid + " Error payload: "+payload + ", " + e.getMessage());
                        	task.updateStatus(JobStatusEnum.ERROR, "Error occured while parsing payload. Please verify with the inputs.");
                        	faultMsg = "Error occured while loading payload and updating the wiri";
                        	faultyAssets.add(assetid);
                        	faults.add(FaultReport.FAULT.STRATUSERROR.toString());
                        }
                    } else if (task.getExecutionStatus() == JobStatusEnum.ERROR) {
	                	faultyAssets.add(task.getId());
	                } else {
	                	continue;
	                }
                }
                
                if (tasks.length == 1 && tasks[0].getExecutionStatus() == JobStatusEnum.ERROR) {
                	//StateServerUtil.changeHealthAndHealthStatus(tasks[0].getId(), ctx, jsonInput, faultMsg);
                	ctx.setResult(jsonResult);
                    ctx.changeJobData(JobStatusEnum.ERROR, "Job Failed in loading payload task: "+faults.toString());
                    return false;
                } else {
                	 if (faultyAssets.size() > 0) {
                		 if ( StrategyCheckUtil.bootStrapProceed(ctx, JobStatusEnum.ERROR, "LoadPayloadTask-Bootstrap") ) {
                			 ctx.setResult(jsonResult);
                             ctx.changeJobData(JobStatusEnum.EXECUTING, "Completed loading payload and updating wiri . Failed for the following assets "+ faultyAssets.toString());
                			 return true;
                		 } else {
                     		 ctx.setResult(jsonResult);
                             ctx.changeJobData(JobStatusEnum.ERROR, "Failed loading payload and updating wiri. List of assets that failed: " + faultyAssets.toString());
                     		 return false;
                		 }
                     } else {
                     	 ctx.setResult(jsonResult);
                     	 ctx.changeJobData(JobStatusEnum.EXECUTING,"Completed loading payload and updating wiri");
                         return true;
                     }
                }
            } catch (Exception xe) {
                String updateWiriMsg = "Exception occured while loading payload and updating the " +
                		"wiri: " + xe.getMessage();
                LOG.ERROR(this, updateWiriMsg);
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR, xe,
                    "Exception occured while loading payload and updating the wiri.");
                return false;
          }
        } finally {
            rt.stop();
        }
    }
    private boolean persistPayload(String rack,String assetid,String payload,TaskStatusData task){
        try {
                if(PaasContext.getBooleanProperty("payload.persist.enable", false)){
	                	StorageManager storageManager = StorageFactory.createStorageManager();
	                	
                        PayloadPersistService persistService = new DefaultPayloadPersist(storageManager);
                        payload = ConverterUtils.convertToYamlString(payload);
                        String lastReport = DateUtil.formatLocal(new Date(System.currentTimeMillis()));
                        boolean result =  persistService.persistPayload(new PayloadRecord(rack, assetid, payload, lastReport));
                        task.updateStatus(JobStatusEnum.EXECUTING, 
                                "persist payload :"+result +". last report time " + lastReport);
                        return result;
                    }else{
                        LOG.INFO(LoadPayloadTask.class, "skip persist payload");
                    }
                return true;

            } catch (Exception e) {
                LOG.INFO(LoadPayloadTask.class, "exception happened when persist payload,"+e);
                return false;
            }
    }
}
