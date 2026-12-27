package com.ebay.cloud.reparo.net;

import java.net.URL;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.sf.json.JSONArray;
import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jobs.bootstrap.ValidateRackProfile;
import com.ebay.cloud.reparo.multisku.InterfaceTags;
import com.ebay.cloud.reparo.multisku.SKUReport;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;
import com.ebay.cloud.reparo.test.CMSUtil;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.util.NetworkUtil.NetworkResponse;
import com.ebay.cloud.reparo.util.NetworkUtil.OpType;
import com.ebay.cloud.reparo.util.ProcessPayload;

public class RackNetValidator {

	static {
		System.setProperty("javax.xml.bind.JAXBContext", "com.sun.xml.internal.bind.v2.ContextFactory");
	}
	
	public final String switchValidationURL = "http://phx4-nms-1.net.ebay.com/cgi-bin/validate.cgi?switch=";
	
	public enum NW_CONFIG_ERROR {
		MISSING_NODE_DEVICE, MISSING_PORTS, MISSING_VLAN, MISSING_DHCP_IP, MISSING_SUBNET, 
		UNKNOWN, RESERVED_PORTS, MISSING_DHCP_SCOPE, ASSET_LEVEL, MISSING_RACK_PROFILE_PROPS, 
		NOT_COMPLIANT_WITH_PROFILE_PROPS, BAD_PARAMETERS, SWITCHVALIDATION, PORTVALIDATION
	}

	public static class RackNetResult {
		private boolean isValid;
		private Map<NW_CONFIG_ERROR, Map<String, String>> verboseResult;

		@Override
		public String toString() {
			return "RackNetResult [isValid=" + isValid + ", verboseResult=" + verboseResult + "]";
		}
		
		public String expand(){
			Iterator iter = (Iterator) verboseResult.keySet().iterator();
			StringBuilder sb = new StringBuilder();
			boolean hasMsg = false;
			while(iter.hasNext()){
				NW_CONFIG_ERROR key = ((NW_CONFIG_ERROR) iter.next());
				Map<String,String> localMap =  verboseResult.get(key);
				if(localMap==null) {
					LOG.DEBUG(this, "Empty local map in errorStatus");
					continue;
				}
				sb.append(key.name()+":\n\n");
				Iterator iterl = localMap.keySet().iterator();
				while(iterl.hasNext()){
					String keyl = (String)iterl.next();
					sb.append(keyl+": "+localMap.get(keyl)+"\n");
					hasMsg = true;
				}
			}
			if(hasMsg) {
				return sb.toString();
			} else {
				return null;
			}
		}

		protected RackNetResult(boolean valid, Map<NW_CONFIG_ERROR, Map<String, String>> result) {
			this.isValid = valid;
			this.verboseResult = result;
		}

		public boolean isValid() {
			return isValid;
		}

		public Map<NW_CONFIG_ERROR, Map<String, String>> getVerboseResult() {
			return verboseResult;
		}
	}

	private static void upsertStatusMap(Map<NW_CONFIG_ERROR, Map<String, String>> errorStatus, NW_CONFIG_ERROR err, String key,
			String val) {
		if (errorStatus.containsKey(err)) {
			errorStatus.get(err).put(key, val);
		} else {
			Map<String, String> errors = new HashMap<String, String>();
			errors.put(key, val);
			errorStatus.put(err, errors);
		} 
	}

	public  RackNetResult validateRackNetConfig(Entity rack, List<Entity> assets, List<Entity> switchEntities) throws Exception {
		
		Map<NW_CONFIG_ERROR, Map<String, String>> errorStatus = new HashMap<RackNetValidator.NW_CONFIG_ERROR, Map<String, String>>();
		
		boolean valid = true;
		int interfacesCount = -1;
		int switchCount = -1;
		String rackProfile = rack.get(StateConstants.RACKPROFILE);
		String rackOwner = rack.get(StateConstants.OWNER)!=null?rack.get(StateConstants.OWNER):rack.get(StateConstants.MANAGEDBY);
		
		if (StringUtils.isNotBlank(rackProfile)) {
			Map<String, Integer> properties = ValidateRackProfile.getRackProfileProperties(rackProfile);
			if(properties == null || properties.size() ==0){
				//LOG.ERROR(this, "Could not fetch properties for the rack profile: "+rackProfile);
				//upsertStatusMap(errorStatus, NW_CONFIG_ERROR.MISSING_RACK_PROFILE_PROPS, rackProfile, 
				//		"Missing rack profile properties.\n");
				//return new RackNetResult(false, errorStatus);
			}else{
				interfacesCount = properties.get("interfaces");
				switchCount = properties.get("switches");
			}
		}
		try{
			if	(switchValidation(switchEntities, errorStatus, switchCount, rackProfile) == false){
					LOG.INFO(this, "Switch validation failed");	
					valid = false;
				}
			} catch(Exception e){
					LOG.ERROR(this, "Failure validating switches: "+e.getMessage());
					valid = false;
					upsertStatusMap(errorStatus, NW_CONFIG_ERROR.SWITCHVALIDATION, "switches", 
							"Failure validating switches: "+e.getMessage()+" \n");
			}

		return new RackNetResult(valid, errorStatus);
	}

	public static boolean portVlanValidtion(String rackid, Entity asset, String rackOwner) throws Exception {

		boolean valid = true;
		if(StringUtils.isBlank(rackid)){
			LOG.ERROR(rackid, "Rack id passed null");
			return false;
		}
		NoSManager netdb = NoSManager.getInstance();
		Set<String> vlans = new HashSet<String>();
		try{
			JSONArray monitoredInterfaces = new JSONArray();
			String faultMsg = "";
			JSONObject assetLOMinterface = new JSONObject(); //interfaces.getJSONObject(i);
			String lommac = asset.get(StateConstants.MAC);
			assetLOMinterface.put(StateConstants.MAC, lommac);
			if(StringUtils.isBlank(lommac)){
				LOG.DEBUG(asset.getName(), "Interface name is null - ***************");
			} else {
				String lomport = netdb.getPort(lommac);
				if (StringUtils.isBlank(lomport)){
					assetLOMinterface.put("port", "N/A");
					faultMsg = faultMsg + "Missing port for lomMac: " +lommac+"\n";
				} else{
					assetLOMinterface.put("port", lomport);
				}
				String lomvlan = netdb.getVlan(lommac);
				if (StringUtils.isBlank(lomvlan)){
					assetLOMinterface.put("vlan", "N/A");
					faultMsg = faultMsg + "Missing vlan for lomMac: " +lommac+"\n";
				} else {
					assetLOMinterface.put("vlan", lomvlan);
					vlans.add(lomvlan);
				}

				String lomIp = asset.get(StateConstants.BMC_IPADDRESS);
				if (StringUtils.isBlank(lomIp)){
					assetLOMinterface.put("ip", "N/A");
					faultMsg = faultMsg + "Missing DHCP IP for lomMac: " +lommac+"\n";
				} else {
					assetLOMinterface.put("ip", lomIp);
				}
			}
			monitoredInterfaces.add(assetLOMinterface);
			String ethMac = asset.get(StateConstants.ETHMAC);
			JSONObject assetETHinterface = new JSONObject();
			assetETHinterface.put(StateConstants.ETHMAC, ethMac);
			if(StringUtils.isBlank(ethMac)){
				LOG.DEBUG(asset.getName(), "Interface name is null - ***************");
			} else {
				String ethport = netdb.getPort(ethMac);
				if (StringUtils.isBlank(ethport)){
					faultMsg = faultMsg + "Missing port for ethMac: " +ethMac+"\n";
					assetETHinterface.put("port", "N/A");
				} else {
					assetETHinterface.put("port", ethport);
				}
				String ethvlan = netdb.getVlan(ethMac);
				if (StringUtils.isBlank(ethvlan)){
					faultMsg = faultMsg + "Missing vlan for ethMac: " +ethMac+"\n";
					assetETHinterface.put("vlan", "N/A");
				} else {
					assetETHinterface.put("vlan", ethvlan);
				}
				//String ethIp = bmc.ospLookupIP(ethMac);
				String ethIp = asset.get("bmc_ethmacip");
				if (StringUtils.isBlank(ethIp)){
					faultMsg = faultMsg + "Missing DHCP IP for ethMac: " +ethMac+"\n";
					assetETHinterface.put("ip", "N/A");
				} else {
					assetETHinterface.put("ip", ethIp);
				}
			}
			monitoredInterfaces.add(assetETHinterface);

			if (monitoredInterfaces.size()==0){
				asset.set(StateConstants.FAULTCODE, FaultReport.FAULT.NETWORKCONFIG.name());
				asset.set(StateConstants.FAULT, faultMsg + " No monitored interfaces built");
			}
			asset.set("monitored_interfaces", monitoredInterfaces.toString());
			if (StringUtils.isNotBlank(faultMsg)){
				asset.set(StateConstants.FAULT, faultMsg);
				asset.set(StateConstants.FAULTCODE, FaultReport.FAULT.NETWORKCONFIG.name());
			}
		}catch(Exception e){
			LOG.INFO(e, "Error validating port, vlans for asset: "+asset.getName()+" : " +e.getMessage());
		}

		return valid;
	}

	private static JSONArray buildInterfacesFromPayload(String rackid, Entity asset, boolean bootstrapped) {
	
		 String payload = null;
		 try{
	         SKUReport report = new SKUReport(rackid, asset);
	         payload = report.loadYamlPayload(report, null, "BootStrapJob_REPARO_ADMIN");
	         
	         if (StringUtils.isBlank(payload)) {
	        	 LOG.INFO(asset.getName(), "Payload empty or null: "+asset.getName());
	        	 throw new Exception("Payload empty or null: "+asset.getName());
	        	 //return null;
	         }
	         ProcessPayload converter = new ProcessPayload(payload);
	         JSONArray interfaces = converter.getAssetNetworkInfo();
	         if (interfaces == null || interfaces.size()==0) {
	        	 throw new Exception("Bad or no payload");
	         }
	         LOG.INFO(asset.getName(), "Interfaces built from payload");
	         return interfaces;
		 }catch(Exception e){
			 LOG.INFO(asset.getName(), "Failed fetching payload and building interfaces. "+e.getMessage());
			 if (bootstrapped) {
				 return buildInterfacesFromDatabase(asset);
			 } else {
				 LOG.INFO(rackid, "Rack did not bootstrap yet - interfaces will not be fetched from ODB/CMS.");
				 return null;
			 }
		 }
	}

	private static JSONArray buildInterfacesFromDatabase(Entity asset) {
		try{
			 EntityResult intfEntities = StateServer.getInstance().interfacesOnAsset(asset.getName(), SOURCE.DEFAULT);
			 if	(intfEntities==null || intfEntities.getTotalNum() == 0)
				 return null;
			 else {
				 JSONArray interfaceArray = new JSONArray();
				 for(Entity intf:  intfEntities.getResult()) {
					 JSONObject interfaceObject = new JSONObject();
					 String mac = CMSUtil.correctMac(intf.getName().toUpperCase());
					 interfaceObject.put(StateConstants.MAC, mac);
					 String index;
					if	(intf.contains("ifIndex")) {
						 index = intf.get("ifIndex");
					 } else if (intf.contains("ifindex")) {
						 index = intf.get("ifindex");
					 } else {
						 index = "sp";
					 }
					 interfaceObject.put(StateConstants.INTERFACE_INDEX, index);
					 interfaceArray.add(interfaceObject);
				 }
				 LOG.INFO(asset.getName(), "Interfaces built from ODB/CMS");
				 return interfaceArray;
			 }
		 } catch(Exception ex){
			 LOG.ERROR(asset.getName(), "Failed fetching interfaces from ODB too. "+ex.getMessage());
			 return null;
		 } 
	}

	private boolean switchValidation(List<Entity> switchEntities, Map<NW_CONFIG_ERROR, Map<String, String>> errorStatus, 
			int nodeDevicesNeeded, String rackProfile) throws Exception {
		NetworkResponse response = null;
		String url;
		boolean valid = true;
		int currNodeDevices = 0;
		for(Entity switchEntity: switchEntities){
			try{
				url="";
				
				currNodeDevices++;
				String label = switchEntity.get("name"); 
				String bubble = switchEntity.get("bubble");
				if(label == null || bubble ==null || label.contains("N/A") || bubble.contains("N/A")){
					throw new Exception("No label or bubble for switch: "+switchEntity.get("asset"));
				}
				url = switchValidationURL +label+":"+bubble;
				LOG.INFO(this, "Switch validation url: "+url);
				response = NetworkUtil.call(new URL(url), null, OpType.GET, null, 
						null, null, null, null, 120000);
				if(response!= null && response.getStatusCode() == 200){
						String respBody = response.getBody();
						if (StringUtils.isBlank(respBody)){
							throw new Exception("Bad switch validatoin url - "+url+" or empty respone "+switchEntity.get("asset"));
						}
						JSONObject obj = JSONObject.fromObject(respBody);
						if(obj.containsKey("validationResult")){
							String result = obj.getString("validationResult");
							
							if	(result != null && result.contains("True")){
								if	(obj.containsKey("validationMessage")){
									String valmsg = obj.getString("validationMessage");
									if	(StringUtils.isBlank(valmsg)){
										switchEntity.set("validationMessage", "Good");
									} else if (valmsg.length() < 32) {
										switchEntity.set("validationMessage", valmsg);
									} else {
										switchEntity.set("validationMessage", "Validation true has more details:  <a href=\""+url+"\">Switch validation</a>");
									}
								} else {
									switchEntity.set("validationMessage", "Good");
								}
								switchEntity.set("valid", "true");
							} else {
									switchEntity.set("valid", "false");
									switchEntity.set("validationMessage", "Click this link for more details:  <a href=\""+url+"\">Switch error</a>");
									switchEntity.set(StateConstants.FAULTCODE, FaultReport.FAULT.NETWORKCONFIG.name());
									valid = false;
							} 
						}
					} else{
						switchEntity.set("valid", "false");
						switchEntity.set("validationMessage", "Validation failed - Try this link for more details:  <a href=\""+url+"\">Switch error</a>");
						switchEntity.set(StateConstants.FAULTCODE, FaultReport.FAULT.NETWORKCONFIG.name());
						valid = false;
					}
				} catch(Exception e){
					LOG.ERROR(this, "Switch validation failed for switch: " + 
							switchEntity.getName()+" "+e.getMessage());
					RackNetValidator.upsertStatusMap(errorStatus, NW_CONFIG_ERROR.SWITCHVALIDATION , 
							switchEntity.getName(), "Switch validation failed");
					switchEntity.set("valid", "false");
					switchEntity.set("validationMessage", "Switch validation failed");
					switchEntity.set(StateConstants.FAULTCODE, FaultReport.FAULT.NETWORKCONFIG.name());
					valid = false;
				}
		}
		
		if (nodeDevicesNeeded != -1 && currNodeDevices < nodeDevicesNeeded) {
			RackNetValidator.upsertStatusMap(errorStatus, NW_CONFIG_ERROR.NOT_COMPLIANT_WITH_PROFILE_PROPS , "Node devices", 
					"Number of node devices on the rack do not match with profile properties.");
			valid = false;
		}
		return valid;
	}
	
	public static void fetchModelfromPayload(Entity asset, String rackid, boolean bootstrapped) {
		
		JSONArray interfaces = buildInterfacesFromPayload(rackid, asset, bootstrapped);
		if(interfaces == null || interfaces.size()==0){
			LOG.DEBUG(asset.getName(), "PortVlan Validation failed - no interfaces built from payload");
			asset.set(StateConstants.FAULTCODE, FaultReport.FAULT.NETWORKCONFIG.name());
			asset.set(StateConstants.FAULT, "Failed building interfaces or Asset never uploaded its payload");
			//continue;
			return ;
		}

		for (int i=0; i< interfaces.size(); i++) {
			JSONObject assetinterface = interfaces.getJSONObject(i);
			String ifName = assetinterface.getString(StateConstants.MAC);
			if(StringUtils.isBlank(ifName)){
				LOG.DEBUG(asset.getName(), "Interface name is null - ***************");
				continue;
			}
			if (InterfaceTags.sp.name().equalsIgnoreCase(
					assetinterface.getString(StateConstants.INTERFACE_INDEX))){
				asset.set(StateConstants.MAC, ifName);
			} else {
					int ifIndex = Integer.parseInt(assetinterface.getString(StateConstants.INTERFACE_INDEX));
					//Fix this in future
					if(ifIndex != 1){
						continue;
					} else{
						asset.set(StateConstants.ETHMAC, ifName);
					}
				}
		}	

	}
}

