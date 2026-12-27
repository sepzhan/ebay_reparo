package com.ebay.cloud.reparo.util;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;




import com.ebay.cloud.cms.typsafe.entity.GenericCMSEntity;
import com.ebay.cloud.cms.typsafe.entity.ICMSEntity;
import com.ebay.cloud.cms.typsafe.service.CMSClientContext;
import com.ebay.cloud.reparo.cms.CMSClient;
import com.ebay.cloud.reparo.stateserver.StateServer;

import edu.emory.mathcs.backport.java.util.Arrays;
import net.sf.json.JSONObject;

public class SpcDataMigration {
	
	
	private static CMSClient cmsClient;
	private static CMSClientContext cmsClientContext;

	private static StringBuilder successfullBF = new StringBuilder();
	private static StringBuilder noSubnetsBF = new StringBuilder();
	private static StringBuilder alreadyExistBF = new StringBuilder();
	private static StringBuilder exceptionBF = new StringBuilder();
	private static StringBuilder noPolicyGroupBF = new StringBuilder();
	
	
	public static String linkSubnetToSPC(String subnet, String spc){
		
		StringBuilder query = new StringBuilder();
		ICMSEntity spcPG = null;
		StringBuilder result = new StringBuilder();
		
		result.append("subnet:").append(subnet);
		try {
			if(null == cmsClient){
				cmsClient = StateServer.getInstance().getCMSManager().getOnboardPrimarySliceAuth();
			}
			if(null == cmsClientContext){
				cmsClientContext = new CMSClientContext();
				cmsClientContext.setComment("_onboardmgr@ebay.com:reparo - " + "link subnet to spc");
				cmsClientContext.setUser("_onboardmgr");
			}
			
			// if SPC PG exists, remove that link first
			query.append("Subnet[@resourceId=\"").append(subnet).append("\"].members!PolicyGroup{@resourceId}");
			ICMSEntity originalSpcPG = cmsClient.getSingleEntity(query.toString(), cmsClientContext);
			if(null != originalSpcPG){
				query = new StringBuilder();
				String originspc = originalSpcPG.getFieldValue("resourceId").toString();
				if(!originspc.equals(spc)){
					query.append("PolicyGroup[@resourceId = \"").append(originspc).append("\"].<Subnet>members{@resourceId}");
					List<GenericCMSEntity> subnetMemebersOfOriginalPolicyGroup = cmsClient.getEntities(query.toString(), cmsClientContext);
					List<GenericCMSEntity> updatedSubnetMembers = new ArrayList<>();
					if(null != subnetMemebersOfOriginalPolicyGroup && !subnetMemebersOfOriginalPolicyGroup.isEmpty()){
						for(GenericCMSEntity subnetEntity : subnetMemebersOfOriginalPolicyGroup){
							if(subnetEntity.getFieldValue("resourceId").toString().equals(subnet)){
								continue;
							}else{
								updatedSubnetMembers.add(subnetEntity);
							}
						}
					}
					originalSpcPG.setFieldValue("members", updatedSubnetMembers);
					cmsClient.updateEntity(originalSpcPG, cmsClientContext);
					result.append("original spc exist :").append(originspc).append(",and different from the new ").append(spc).append(", remove the old link successfully;");
				}else{
					result.append("FAILED as original spc exist :").append(originspc).append(",but same with the new ").append(spc).append(",done here.");
					alreadyExistBF.append(subnet).append(",");
					return result.toString();
				}
				
			}else{
				result.append("no old policy group exists, go on with adding to new one ");
			}
			query = new StringBuilder();
			query.append("PolicyGroup[@resourceId=\"").append(spc).append("\" and @policyType = \"iaas\"]");
			spcPG = cmsClient.getSingleEntity(query.toString(), cmsClientContext);
			if(null != spcPG){
				result.append("add to the new policy group: ").append(spcPG.getFieldValue("resourceId")).append(";");
				query = new StringBuilder();
				query.append("PolicyGroup[@resourceId=\"").append(spc).append("\"]").append(".<Subnet>members{@resourceId}");
				List<GenericCMSEntity> subnetMemebersOfPolicyGroup = cmsClient.getEntities(query.toString(), cmsClientContext);
				boolean needlink = true;
				if(null != subnetMemebersOfPolicyGroup && !subnetMemebersOfPolicyGroup.isEmpty()){
					for(GenericCMSEntity subnetEntity : subnetMemebersOfPolicyGroup){
						if(subnetEntity.getFieldValue("resourceId").toString().equals(subnet)){
							needlink = false;
							break;
						}
					}
				}else{
					subnetMemebersOfPolicyGroup = new ArrayList<>();
				}
				if(!needlink){
					result.append(subnet).append("FAILED as already in the new policygroup :").append(spc);
					alreadyExistBF.append(subnet).append(",");
					
				}else{
					query = new StringBuilder();
					query.append("Subnet[@resourceId=\"").append(subnet).append("\"]{@resourceId}");
					GenericCMSEntity subnetCMSEntity = (GenericCMSEntity)cmsClient.getSingleEntity(query.toString(), cmsClientContext);
					if(null != subnetCMSEntity){
						subnetMemebersOfPolicyGroup.add(subnetCMSEntity);
						spcPG.setFieldValue("members", subnetMemebersOfPolicyGroup);
						cmsClient.updateEntity(spcPG, cmsClientContext);
						successfullBF.append(subnet).append(",");
						
					}else{
						result.append("FAILED to add link as no subnet exist in CMS");
						noSubnetsBF.append(subnet).append(",");
						
					}
					
					
				}
			}else{
				result.append("FAILED as no new policy group to add");
				noPolicyGroupBF.append(subnet).append(",");
			}
			
		} catch (Exception e) {
		
			result.append(" FAILED to add link :").append(e.toString());
			exceptionBF.append(subnet).append(",");
		}
		return result.toString();
	}
	
	public static String batchLinkSubnetToSPC(String subnets,String spc,String action){
		try {
			
			
			String[] subnetsArray = subnets.split("\\s+");
			if(null != subnetsArray && subnetsArray.length == 1 && (subnetsArray[0].contains(","))){
				subnetsArray = subnets.split(",");
			}
			Set<String> subnetsSet = new HashSet<String>(Arrays.asList(subnetsArray));
			
			JSONObject result = new JSONObject();
			int succsscount = 0;
			int failcount = 0;
			StringBuilder successBuffer = new StringBuilder();
			StringBuilder failedBuffer = new StringBuilder();
			
			
			for(String subnet : subnetsSet){
				subnet = subnet.replace(",", "");
				String ip_netmask[] = subnet.split("/");
				if(ip_netmask.length != 2){
					failedBuffer.append(subnet).append("not correct format subnet");
				}else{
					String realSubnet = retrieveSubnet(ip_netmask[0], ip_netmask[1]);
					String linkresult = "";
					if("add".equals(action)){
						linkresult = linkSubnetToSPC(realSubnet, spc);
					}else if("delete".equals(action)){
						linkresult = rollback(realSubnet, spc);
					}
					if(linkresult.indexOf("FAILED") > -1){
						failedBuffer.append(linkresult).append("\n");
						failcount += 1;
					}else{
						successBuffer.append(linkresult).append("\n");
						succsscount += 1;
					}
				}
			}
				
				
			result.put("successcount", succsscount);
			result.put("successinfo", successfullBF.toString());
			result.put("failcount", failcount);
			result.put("nosubnet", noSubnetsBF.toString());
			result.put("alreadyexist", alreadyExistBF.toString());
			result.put("nopolicygroup", noPolicyGroupBF.toString());
			result.put("exception", exceptionBF.toString());
			result.put("failedsubnet", failedBuffer.toString());
			
			successfullBF = new StringBuilder();
			noSubnetsBF = new StringBuilder();
			alreadyExistBF = new StringBuilder();
			exceptionBF = new StringBuilder();
			noPolicyGroupBF = new StringBuilder();
			
			return result.toString();
			

		} catch (Exception e) {
			return "fail to batch update subnet link to sp pg,"+e;
		}
		
	}
	
	
	private static String retrieveSubnet(String network,String netmask){
		String[] mask_fragList = netmask.split("\\.");
		int count = 0;
		String SLASH = "/";
		String subnetResourceId = "";
		if(mask_fragList.length == 4){
			for(String mask_frag : mask_fragList){
				int value = Integer.parseInt(mask_frag);
				for(;value != 0;++count){
					value &= value - 1;
				}
			}
			subnetResourceId = network+SLASH+String.valueOf(count);
			
		}else if(mask_fragList.length == 1){
			subnetResourceId = network+SLASH+netmask;
		}
		
		
		return subnetResourceId;
		
	}
	
	
	public static String rollback(String subnet,String spc){
		StringBuilder result = new StringBuilder();
		result.append("subnet:").append(subnet);
		StringBuilder query = new StringBuilder();
		try {
			
			if(null == cmsClient){
				cmsClient = StateServer.getInstance().getCMSManager().getOnboardPrimarySliceAuth();
			}
			if(null == cmsClientContext){
				cmsClientContext = new CMSClientContext();
				cmsClientContext.setComment("_onboardmgr@ebay.com:reparo - " + "remove subnet link to spc");
				cmsClientContext.setUser("_onboardmgr");
			}
			
			// if SPC PG exists, remove that link first
			query.append("Subnet[@resourceId=\"").append(subnet).append("\"].members!PolicyGroup{@resourceId}");
			
			ICMSEntity originalSpcPG = cmsClient.getSingleEntity(query.toString(), cmsClientContext);
			if(null != originalSpcPG){
				query = new StringBuilder();
				String originspc = originalSpcPG.getFieldValue("resourceId").toString();
				if(!originspc.equals(spc)){
					result.append("FAILED,subnet not link to this spc :").append(spc);
					
					return result.toString();
				}else{
				    query = new StringBuilder();
					query.append("PolicyGroup[@resourceId = \"").append(spc).append("\"].<Subnet>members{@resourceId}");
					List<GenericCMSEntity> subnetMemebersOfOriginalPolicyGroup = cmsClient.getEntities(query.toString(), cmsClientContext);
					List<GenericCMSEntity> updatedSubnetMembers = new ArrayList<>();
					if(null != subnetMemebersOfOriginalPolicyGroup && !subnetMemebersOfOriginalPolicyGroup.isEmpty()){
						for(GenericCMSEntity subnetEntity : subnetMemebersOfOriginalPolicyGroup){
							if(subnetEntity.getFieldValue("resourceId").toString().equals(subnet)){
								continue;
							}else{
								updatedSubnetMembers.add(subnetEntity);
							}
						}
					}
					originalSpcPG.setFieldValue("members", updatedSubnetMembers);
					cmsClient.updateEntity(originalSpcPG, cmsClientContext);
					result.append(" linked to this spc ").append(spc).append(",removed");
					return result.toString();
				}
				
			}else{
				result.append(" FAILED,no old policy group exists");
			}
			
		} catch (Exception e) {
			result.append(" FAILED,exception happens,").append(e.toString());
		}
		LOG.DEBUG(SpcDataMigration.class, result.toString());
		return result.toString();
	}
}
