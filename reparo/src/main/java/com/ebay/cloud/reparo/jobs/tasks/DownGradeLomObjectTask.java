package com.ebay.cloud.reparo.jobs.tasks;

import java.util.Date;
import java.util.List;

import org.apache.commons.lang.StringUtils;

import net.sf.json.JSON;
import net.sf.json.JSONObject;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.dns.ARecord;
import com.ebay.cloud.reparo.dns.DnsClient;
import com.ebay.cloud.reparo.fqdn.DNSException;
import com.ebay.cloud.reparo.fqdn.FQDNManager;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.odb.OdbManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStateData;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.TaskStatusData;
import com.ebay.cloud.reparo.stateserver.StateDelete;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;
import com.ebay.cloud.reparo.test.CMSUtil;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

public class DownGradeLomObjectTask {

	private static final RollingTimer Task = RollingTimer.getTimer(
			"JobsManager.FixFaultyLom", "Downgrade the node lom of an asset before associating it with the rightone");

	public static Entity describe() {
		return DescribeUtils.describeStage("DowngradeLomTask",
            Entity.CMS_SERVICE,
            "Unlink the current node lom from the asset, remove all the relationships associated with it and down grade it to a node");
	}

	public boolean execute(JobContext ctx) throws Exception{

		RollingTimer rt = Task.copy();
		final JobStateData jobStateData = ctx.getJobStateData();
		final JSONObject jsonResult = ctx.getJsonResult();
		final JSONObject jsonInput = ctx.getJsonInput();
		try {

			rt.start();
			//single asset expected
			TaskStatusData[] tasks = jobStateData.getAllTaskStatuses();
            if (tasks == null || tasks.length == 0) {
                jsonResult.put(JobConstants.REASON, 
                    FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR, "No assets for creating node lom's");
                return false;
            } 
            String rackid = jsonInput.containsKey(JobConstants.PARENT) ?
					jsonInput.getString(JobConstants.PARENT) : null;
			boolean success = true;		
            for (TaskStatusData task : tasks) {
                if (task.getExecutionStatus() == JobStatusEnum.SUBMITTED ||
                    task.getExecutionStatus() ==  JobStatusEnum.EXECUTING) {
                	JSON result = task.getResult();
                    String assetid = task.getId();
                    try {
                    	
                    	if (!validateDataModel(rackid, assetid)) {
                    		 String errorMsg = "Asset model is incomplete. Please re-bootstrap this asset";
                             LOG.ERROR(null, errorMsg);
                             task.setEndTime(new Date());
                             task.setAction(FaultReport.FAULT.STRATUSMODEL.toString());
                             task.setResult(result);
                             task.updateStatus(JobStatusEnum.ERROR, 
                                     errorMsg);
                             success = false;
                             jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSMODEL.toString());
                             continue;
                    	}
                    	
                      //Delete FQDN and downgrade node lom to node
                        if (!deleteLomFQDN(assetid, ctx.getJobStateData().getOwner())){
                            String errorMsg = "Fix Node Lom:Create node lom Stage, Improper Initialization, DHCP Lom IP or rack not available";
                            LOG.ERROR(null, errorMsg);
                            task.setEndTime(new Date());
                            task.setAction(FaultReport.FAULT.STRATUSERROR.toString());
                            task.setResult(result);
                            task.updateStatus(JobStatusEnum.ERROR, 
                                    errorMsg);
                            success = false;
                            jsonResult.put(JobConstants.REASON, FaultReport.FAULT.DNS.toString());
                            continue;
                        }
                        
                        //Remove relationships and downgrade node
                        deleteLomConfiguredonInterface(assetid);
                        StateDelete.removeNodeLomRelationshipbyAssetMOName(assetid, ctx.getJobStateData().getOwner());
                		task.setEndTime(new Date());
                        task.updateStatus(JobStatusEnum.EXECUTING, "Downgrade complete");
                        task.setResult(result);
                    } catch (DNSException e) {
            			jsonResult.put(JobConstants.REASON, FaultReport.FAULT.DNS.toString());
            			ctx.setResult(jsonResult);
            			LOG.ERROR(this, e, "Downgrade node lom failure: " + ctx.getJobId().toString());
            			ctx.changeJobData(JobStatusEnum.ERROR, 
            					"Downgrade node lom failure: " + e.getMessage());
            			success = false;
            			continue;
            		} catch (Exception e) {
                        String errorMsg = "Exception occured while downgrading lom object";
                        LOG.ERROR(null, errorMsg);
                        jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                        task.setEndTime(new Date());
                        task.setAction(FaultReport.FAULT.STRATUSERROR.toString());
                        task.setResult(result);
                        task.updateStatus(JobStatusEnum.ERROR, 
                                errorMsg+e.getMessage());
                        success = false;
                        continue;
                    }
                }
            }
            
			if (!success) {
				//If we have not identified the problem already mark it as stratus error
				if (!jsonResult.containsKey(JobConstants.REASON)) {
					jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
				}
			} else  {
				ctx.changeJobData(JobStatusEnum.EXECUTING, "DownGradeLomObjectTask succesfully completed");
			}
			ctx.setResult(jsonResult);
			return success;
		} catch (Exception e) {
			jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
			ctx.setResult(jsonResult);
			LOG.ERROR(this, e, "Downgrade node lom failure: " + ctx.getJobId().toString());
			ctx.changeJobData(JobStatusEnum.ERROR, e, "Downgrade node lom failure");
			return false;
		} finally {

			rt.stop();
		}

	}
	/*
	 * Added this method to use it externally from other jobs/APIs
	 */
	public boolean downgradeNodeLomSimple(String rackid, String assetid, String user){

        try {
        	
        	if (!validateDataModel(rackid, assetid)) {
        		 String errorMsg = "Asset model is incomplete. Please re-bootstrap this asset";
                 LOG.ERROR(null, errorMsg);
                 return false;
        	}
        	
          //Delete FQDN and downgrade node lom to node
            if (!deleteLomFQDN(assetid, user)){
                String errorMsg = "Fix Node Lom:Create node lom Stage, Improper Initialization, DHCP Lom IP or rack not available";
                LOG.ERROR(null, errorMsg);
                return false;
            }
            
            //Remove relationships and downgrade node
            deleteLomConfiguredonInterface(assetid);
            StateDelete.removeNodeLomRelationshipbyAssetMOName(assetid, user);
            return true;
        } catch (DNSException e) {
			LOG.ERROR(this, e, "Downgrade node lom failure.");
		} catch (Exception e) {
            String errorMsg = "Exception occured while downgrading lom object";
            LOG.ERROR(null, errorMsg);
        }
		return false;
    
	}


	private boolean deleteLomFQDN(String asset, String user) throws DNSException, Exception{

		boolean cmsDelete = true;
		boolean dnsDelete = true;
		EntityResult lom = StateServer.getInstance().lomOnAsset(asset, StateServer.SOURCE.DEFAULT);
		
		//No node lom but still see if we have to delete fqdn from DNS
		if(lom == null || lom.getTotalNum() == 0){
			EntityResult ns = StateServer.getInstance().nodeServerLogicalOnAsset(asset, SOURCE.DEFAULT);
			if(ns != null && ns.getTotalNum() == 1){
				String nsFqdn = ns.getSingle().get("fqdn");
				if(nsFqdn != null && StringUtils.containsIgnoreCase(nsFqdn, ".")){
					String hostname = nsFqdn.substring(0, nsFqdn.indexOf('.'));
					String domain = nsFqdn.substring(nsFqdn.indexOf('.')+1, nsFqdn.length());	
					String nlHostName = hostname+"-sp";
					ARecord nlARec = DnsClient.getInstance().getForwardDnsRecord(nlHostName+"."+domain);

					if(nlARec != null && nlARec.getIpAddresses() !=null && nlARec.getIpAddresses().length >0){
						if(!DnsClient.getInstance().removeDns(nlHostName+"."+domain, nlARec.getIpAddresses()[0])){
							LOG.ERROR(nlHostName+"."+domain, "Failed to delete FQDN from UDNS");
							throw new DNSException(nlHostName+"."+domain+": Failed to delete FQDN from UDNS");
						}
					}
				}

			}
		}

		
		if(lom != null && lom.getTotalNum() == 1){

			String ip = lom.getSingle().getName();
			List<Entity> lomFqdns = StateServer.getInstance().fqdnOnLom(ip, 
                StateServer.SOURCE.DEFAULT); 
			if(lomFqdns!= null && lomFqdns.size() > 0 && ip != null ){
				for(Entity fqdn: lomFqdns){
					LOG.INFO(fqdn, "Attempting to delete lom fqdn from odb and dns");
					//it will delete from dns as well as cms
					dnsDelete = DnsClient.getInstance().getForwardDnsRecord(fqdn.getName())== null ? true: DnsClient.getInstance().removeDns(fqdn.getName(), ip);
					//the first step should remove it in cms already, put this one here for safety
					cmsDelete = FQDNManager.getInstance().deleteFqdn(fqdn.getName(), ip, user);
				}
			}
		}

		return cmsDelete && dnsDelete;
	}

	private void deleteLomConfiguredonInterface(String asset) throws Exception{
		if (!PaasContext.getBooleanProperty("odb.enable", true)) {
			return;
		}
		EntityResult lom = StateServer.getInstance().lomOnAsset(asset, StateServer.SOURCE.DEFAULT);
		if(lom != null && lom.getTotalNum() == 1){
			String ip = lom.getSingle().getName();
			StateDelete.removeLomConfiguredOnInterfaceRelationship(ip);
		}
	}

	private boolean validateDataModel (String rackid, String assetid) {
		
		EntityResult assetEntity = StateServer.getInstance().asset(rackid, assetid, SOURCE.DEFAULT);
		
		if (assetEntity == null || assetEntity.getTotalNum() != 1) {
			LOG.ERROR(assetEntity, "Failed to get an unique asset for id: "+assetid);
			return false;
		}
		
		Entity asset = assetEntity.getSingle();
		
		String mac = asset.get("mac");
		
		if (StringUtils.isBlank(mac)) {
			LOG.ERROR(asset, "Failed to validate required attributes mac on asset: "+assetid);
			return false;
		}
		
		EntityResult interfacesEntity = StateServer.getInstance().interfacesOnAsset(assetid, SOURCE.DEFAULT);
		
		if (interfacesEntity == null || interfacesEntity.getTotalNum() == 0) {
			LOG.ERROR(interfacesEntity, "Failed to a get interfaces on asset: "+assetid);
			return false;
		}
		boolean foundLomInterface = false;
		for (Entity interf : interfacesEntity.getResult()) {
			
			if (interf != null && StringUtils.containsIgnoreCase(CMSUtil.correctMac(mac), CMSUtil.correctMac(interf.getName()))) {
				foundLomInterface = true;
				break;
			}
		}
		
		if (!foundLomInterface) {
			LOG.ERROR(interfacesEntity, "Failed to a find lom interface on: "+assetid+" with mac address");
			return false;
		}
		
		return true;
	}
}
