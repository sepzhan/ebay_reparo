package com.ebay.cloud.reparo.net;

import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeSet;

import net.sf.json.JSONArray;
import net.sf.json.JSONObject;

import org.apache.commons.dbutils.ResultSetHandler;
import org.apache.commons.lang.StringUtils;
import org.apache.commons.net.util.SubnetUtils;
import org.apache.commons.net.util.SubnetUtils.SubnetInfo;

import com.ebay.cloud.cms.typsafe.entity.ICMSEntity;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.cache.CacheManager;
import com.ebay.cloud.reparo.cms.CMSUpdate;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.DBAccess;
import com.ebay.cloud.reparo.ipmi.IPMITool;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.network.PortAutomationManager;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.TaskStatusData;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;
import com.ebay.cloud.reparo.stateserver.StateUpdate;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.log.TrackLOG;
import com.ebay.cloud.reparo.util.log.TrackLogger;
import com.ebay.kernel.initialization.BaseInitializable;
import com.ebay.kernel.initialization.Initializable;
import com.ebay.kernel.initialization.InitializationContext;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
public class NoSManager {

	static {
		System.setProperty("javax.xml.bind.JAXBContext", "com.sun.xml.internal.bind.v2.ContextFactory");
	}

	private static NoSManager s_instance = null;
	private static Initializable s_initializable = null;
	private TrackLogger trackLogger = TrackLOG.TrackLogger();
	private static final String vlanQuery = "SELECT distinct v.i vlanid,CONCAT(bg.bg_name,':',CAST(vlan_number AS CHAR)) as vlanmoname,m.mac,m.i macid, m.last_update from vlans v inner join bridge_groups bg ON bg.i = v.bg_id inner join map_vlans_interfaces mi ON mi.vlans_id = v.i inner join macs m ON mi.interfaces_id = m.interfaces_id and v.vlan_number=m.vlan inner join macs m1 ON m.mac = m1.mac where m.last_update >=  DATE_SUB(CURDATE(), INTERVAL 7 DAY) and m.mac = 'CHANGEME' order by last_update desc limit 1";
	private static final String allVlansQuery = "SELECT distinct v.i vlanid,CONCAT(bg.bg_name,':',CAST(vlan_number AS CHAR)) as vlanmoname,m.mac,m.i macid, m.last_update from vlans v inner join bridge_groups bg ON bg.i = v.bg_id inner join map_vlans_interfaces mi ON mi.vlans_id = v.i inner join macs m ON mi.interfaces_id = m.interfaces_id and v.vlan_number=m.vlan inner join macs m1 ON m.mac = m1.mac where m.last_update >=  DATE_SUB(CURDATE(), INTERVAL 7 DAY) and m.mac = 'CHANGEME' group by vlanmoname order by last_update desc";
	private static final String portQuery = "select distinct m1.last_update,it.i,CONCAT(dev.mgmt_ip,':',hw_name) as portmoname from (Select diffdate as diffdate, trunkTbl.max_last_update as max_last_update, portintcount from (select Max(threholdtbl.last_update) as max_last_update,TIME_TO_SEC(TIMEDIFF(Max(threholdtbl.last_update) ,Min(threholdtbl.last_update))) as diffdate, count(*) as  portintcount  from (select m.mac as mac,m.i as imacs,m.last_update as last_update from macs m where m.mac = 'CHANGEME' order by last_update DESC limit 2 )as threholdtbl) as trunkTbl) as portinterface,devices dev inner join interfaces it on it.devices_id = dev.i inner join macs m1 on m1.interfaces_id = it.i inner join macs m2 on m1.mac = m2.mac where it.ifindex != -1 and m2.mac = 'CHANGEME' and if((portinterface.diffdate<=1800 && portinterface.portintcount>1),m1.last_update >= DATE_SUB(CURRENT_TIMESTAMP(), INTERVAL 2 HOUR),m1.last_update=portinterface.max_last_update)";
	private static final String CHANGE = "CHANGEME";
	private static final String DEVCHANGE = "CHANGEDEVICELIST";
	private static final String devicesQuery = "select dev.dev_name from devices dev where i in (select devices_id from interfaces interf where i in (select interfaces_id from macs m where mac = 'CHANGEME' order by last_update desc)) limit 2";
	private static final String nativeVlanQuery = "select CONCAT(bg.bg_name,':',CAST(vlan_number AS CHAR)) as vlanmoname from vlans v inner join bridge_groups bg ON bg.i = v.bg_id inner join interfaces intf on intf.native_vlan = v.vlan_number inner join devices d on d.i = intf.devices_id  inner join map_dev_bg mdg on mdg.bg_id = bg.i and mdg.devices_id = d.i inner join macs m on m.interfaces_id = intf.i where m.mac = 'CHANGEME' order by m.last_update desc limit 1";
	private static final String allNativeVlanQuery = "select CONCAT(bg.bg_name,':',CAST(vlan_number AS CHAR)) as vlanmoname from vlans v inner join bridge_groups bg ON bg.i = v.bg_id inner join interfaces intf on intf.native_vlan = v.vlan_number inner join devices d on d.i = intf.devices_id  inner join map_dev_bg mdg on mdg.bg_id = bg.i and mdg.devices_id = d.i inner join macs m on m.interfaces_id = intf.i where m.mac = 'CHANGEME' group by vlanmoname order by m.last_update desc";

    private String toParameterizedSql(String sql) {
        return sql.replace("'" + CHANGE + "'", "?");
    }

	public NoSManager() {
		LOG.INFO(this, "Initing " + this.getClass().getSimpleName());
	}

	public static NoSManager getInstance() {
		if (s_instance == null) {
			getInitializable();
		}
		if (s_instance == null) {
			LOG.FATAL(NoSManager.class, Thread.currentThread().getStackTrace(), "NoSManager is not initialized!");
		}
		return s_instance;
	}
	
	public static void setInstance(NoSManager ins){
		s_instance = ins;
	}

	public static synchronized Initializable getInitializable() {
		if (s_initializable == null) {
			s_initializable = new BaseInitializable() {
				protected void initialize(final InitializationContext context) {
					s_instance = new NoSManager();
				}

				protected void shutdown(final InitializationContext context) {
					s_initializable = null;
				}
			};
			return s_initializable;
		}
		return s_initializable;
	}
	
	public void relateIfacePortVlan(JSONObject result, JSONArray interfaces, TaskStatusData task, String user, boolean verifyBMCOnly)
			throws NetDBLookupException, Exception {
		if (interfaces != null) {
			for (int i = 0; i < interfaces.size(); i++) {
				JSONObject assetinterface = interfaces.getJSONObject(i);
				LOG.INFO(this, "----Asset Interface: " + assetinterface.toString());
				String ifMac = assetinterface.getString(StateConstants.MAC);
				/**
				 * check whether the interface is linked
				 */
				if (assetinterface.containsKey(StateConstants.INTERFACE_LINK)) {
					String payloadiflink = assetinterface.getString(StateConstants.INTERFACE_LINK).toLowerCase();
					boolean iflink = false;
					if (payloadiflink.equalsIgnoreCase("yes")) {
						iflink = true;
					}
					if (!iflink) {
						LOG.INFO(this, "Interface " + ifMac + " is not linked to RA switch.");
						continue;
					}
				}
				EntityResult nsEntityResult = StateServer.getInstance().nodeServerLogicalOnAsset(task.getId(),
						SOURCE.DEFAULT);
				String ns = nsEntityResult.getTotalNum() == 1 ? nsEntityResult.getFirst().getName() : null;
				String ifIndex = assetinterface.containsKey(StateConstants.INTERFACE_INDEX)
						? assetinterface.getString(StateConstants.INTERFACE_INDEX) : null;

				String port = getPort(ifMac);
				List<String> vlans = getAllVlanByPort(port);
				String vlan = null;
//				if(vlans == null || vlans.isEmpty()) {
//					vlans = getVlansFromPBC(ifMac);
//				}
//				
				if (vlans != null && vlans.size() == 1) {
					vlan = vlans.get(0);
				} else if (vlans != null && vlans.size() > 1) {
					if (ifIndex != null && "1".equalsIgnoreCase(ifIndex) && ns != null) {
						boolean isMatch = false;
						mainLoop: 
							for (int j = 0; j < vlans.size(); j++) {
							vlan = vlans.get(j);
							List<Entity> subnets = StateServer.getInstance().getProvisionableSubnetsfromVlan(vlan,
									SOURCE.DEFAULT);
							if (subnets != null && !subnets.isEmpty()) {
								for (Entity subnet : subnets) {
									if (ns != null && subnet != null && subnet.getName() != null) {
										SubnetUtils su = new SubnetUtils(subnet.getName());
										SubnetInfo suInfo = su.getInfo();
										if (suInfo != null && !suInfo.isInRange(ns)) {
											continue;
										} else {
											isMatch = true;
											break mainLoop;
										}
									}
								}
							}
						}
						if (!isMatch) {
							vlan = null;
						}
					} else {
						vlan = vlans.get(0);
					}
				} else {
					vlan = null;
				}

				
//				try{
//					SortedSet<String> vlanList = new TreeSet<>();
//					if(vlan==null){
//						vlanList = getAllVlans(ifMac);
//						vlanList = getVlansFromPBC(ifMac);
//						if (vlanList != null && vlanList.size()==1) {
//							vlan = vlanList.first();
//						}else if (vlanList != null && vlanList.size()>1){
//							if (ifIndex != null && "1".equalsIgnoreCase(ifIndex) && ns != null) {
//								Iterator<String> it = vlanList.iterator();
//								mainLoop:
//								while (it.hasNext()) {
//									vlan = it.next();
//									
//									List<Entity> subnets = StateServer.getInstance().getProvisionableSubnetsfromVlan(vlan,
//											SOURCE.DEFAULT);
//									if (subnets != null && !subnets.isEmpty()) {
//										for (Entity subnet : subnets) {
//											if (ns != null && subnet != null && subnet.getName() != null) {
//												SubnetUtils su = new SubnetUtils(subnet.getName());
//												SubnetInfo suInfo = su.getInfo();
//												if (suInfo != null && !suInfo.isInRange(ns)) {
//													continue;
//												} else {												
//													break mainLoop;
//												}
//											}
//										}
//									}							
//								}								
//									
//							}else{
//								vlan = vlanList.first();							
//							}						
//						}
//					}
//				}catch(Exception e){
////					vlan = (vlan == null)? getVlan(ifMac):vlan;
//					vlan = (vlan == null)? getVlanFromPBC(ifMac):vlan;
//				}

//				if (ifIndex != null && "1".equalsIgnoreCase(ifIndex) && ns != null) {
//
//					List<Entity> subnets = StateServer.getInstance().getProvisionableSubnetsfromVlan(vlan,
//							SOURCE.DEFAULT);
//					if (subnets != null && !subnets.isEmpty()) {
//						boolean isMatch = false;
//						StringBuilder sb = new StringBuilder();
//						for (Entity subnet : subnets) {
//							if (ns != null && subnet != null && subnet.getName() != null) {
//								SubnetUtils su = new SubnetUtils(subnet.getName());
//								SubnetInfo suInfo = su.getInfo();
//								if (suInfo != null && !suInfo.isInRange(ns)) {
//									sb.append(subnet.getName() + " | ");
//									continue;
//								} else {
//									isMatch = true;
//									break;
//								}
//							}
//						}
//						if (!isMatch) {
//							String previousDevice = getPreviousSwitch(ifMac);
//							throw new NetDBLookupException(
//									ifMac + " subnets: " + sb.toString() + " and node server " + ns + " do not match. "
//											+ "Ethmac is possibly plugged into a different switch than it was originally connected. "
//											+ "Original switch: " + previousDevice
//											+ ". File a build services ticket to investigate.");
//						}
//					}
//
//				}
				if (!StringUtils.isEmpty(port) && !StringUtils.isEmpty(vlan)) {
					result.put(JobConstants.VLAN, vlan);
					result.put(JobConstants.PORT, port);
					String bubble = StateServer.getInstance().deriveBubble(port, StateServer.SOURCE.DEFAULT);
					result.put(JobConstants.BUBBLE, bubble);

					StateUpdate.addRelationship("ODB::Link::ConnectedTo", port, ifMac.replaceAll(":", ""),
							"relateIfacePortVlan");
					StateUpdate.addRelationship("ODB::Link::BindsTo", vlan, ifMac.replaceAll(":", ""),
							"relateIfacePortVlan");
					boolean connected = CMSUpdate.connectPortToNetworkController(port, ifMac, task.getId(), user);
					List<Entity> vlanFromPort = StateServer.getInstance().getAllVlans(port, SOURCE.DEFAULT);
					if (vlanFromPort == null || vlanFromPort.size() == 0) {
						StateUpdate.createPortToVlanRelationship(port, vlan, user);
						task.updateStatus(JobStatusEnum.EXECUTING, "Created port: " + port + " to vlan: " + vlan);
						task.setResult(result);
					}

					task.updateStatus(JobStatusEnum.EXECUTING,
							this.getClass().getSimpleName() + ": " + (connected ? "" : "(ifLink is false)")
									+ ". Created Interface: " + ifMac + " to Vlan-" + vlan + " & Interface to Port-"
									+ port + "; Bubble Computed: " + bubble);
					task.setResult(result);
					
					
					//dual write for sddz cms - port link 
		            try {		    
		            	String assetid = task.getId();
		            	boolean needDualWrite = result.containsKey(JobConstants.SDDZ_DUALWRITE) && result.getBoolean(JobConstants.SDDZ_DUALWRITE);
		            	if(needDualWrite) {            		        			   
		            		CMSUpdate.sddzConnectPortToNetworkController(port, ifMac, task.getId(), user);
		            		LOG.INFO(this, "sddz create networkcontroller to port link success for "+assetid+" on " + ifMac + " to Vlan-" + vlan + " & Interface to Port-"
									+ port + "; Bubble Computed: " + bubble);
		            		//no need to update vlan to port link, it should be managed by nos team
		                    task.updateStatus(JobStatusEnum.EXECUTING, 
		                    		this.getClass().getSimpleName() + ": " + (connected ? "" : "(ifLink is false)")
									+ ". sddz Created Interface: " + ifMac + " to Vlan-" + vlan + " & Interface to Port-"
									+ port + "; Bubble Computed: " + bubble);
		            	}
		            }catch(Exception e) {
		            	String errMsg = "Exception occured while creating SDDZ port links:" + ifMac;
		            	task.updateStatus(JobStatusEnum.EXECUTING, 
		            			errMsg + " "+ e.getMessage());                                	
		                LOG.ERROR(this, errMsg+ " "+ e.getMessage());
		            }
					
					
				} else {
					if ((assetinterface.containsKey(JobConstants.INTERFACELINK)
							&& "yes".equalsIgnoreCase(assetinterface.getString(JobConstants.INTERFACELINK)))
							|| (assetinterface.containsKey(StateConstants.INTERFACE_INDEX)) && "sp"
									.equalsIgnoreCase(assetinterface.getString(StateConstants.INTERFACE_INDEX))) {
						if ( !verifyBMCOnly || StringUtils.isBlank(ifIndex)) {							
							try {								
								String Url = PaasContext.getProperty("nos.sync.url",
										"https://api.nla.vip.ebay.com/v1/nos/syncDevice?device=");	
								boolean anySuccess = false;
								try {			  
									String rackid = StateServer.getInstance().getRack(task.getId(),SOURCE.CMS);
				                	Set<String> switches = StateServer.getInstance().getSwitchesByRackid(rackid.trim(), StateServer.SOURCE.DEFAULT);
				        			for (String swt: switches) {	
				        				
				        				
				        				Boolean locked = (Boolean)(CacheManager.getInstance().get("nos.lock_"+swt));
				        	    		if(locked==null || !locked) {    			
				        	    			CacheManager.getInstance().set("nos.lock_"+swt, Boolean.TRUE, 3600);
				        	    		}else {
				        	    			task.updateStatus(JobStatusEnum.EXECUTING, swt+" has a recent sync already. skipped.");
				        	    			continue;
				        	    		}
				        				
										try {
											task.updateStatus(JobStatusEnum.EXECUTING, "start to auto sync nos switch "+swt);
											String cmd = "curl "+(PaasContext.isDev()?"--proxy 127.0.0.1:8118":"")+" -k -X POST \""+Url+swt+"\"";					
											String resp = IPMITool.execIgnoreDir(cmd, 120);														
											org.codehaus.jettison.json.JSONObject o = new org.codehaus.jettison.json.JSONObject(resp);
											boolean r = Boolean.parseBoolean(o.getString("success"));
											if(!r) {
												String msg = o.getString("message");
												task.updateStatus(JobStatusEnum.EXECUTING, swt+" sync failed. "+msg);
											}else {
												anySuccess = true;
												task.updateStatus(JobStatusEnum.EXECUTING, swt+" sync succeed.");
											}										
										}catch(Exception e) {
											task.updateStatus(JobStatusEnum.EXECUTING, swt+" sync failed. "+e.getMessage());
										}										
				        			}
				                }catch(Exception ignore) {}
								
								if(anySuccess) {
									relateIfacePortVlanWithoutNosSync(result, interfaces, task, user, verifyBMCOnly);
									return;
								}	
							}catch(Exception ignore) {}
							if(StringUtils.isBlank(port) || vlans==null || vlans.size()==0) {
								throw new NOSLookupException("Unable to find port or vlan for a linked up interface: "
									+ ifMac + " from CMS. There could be a delay in cms data synchronization, you may wait for a while and try again.");
							}else {
								throw new NOSLookupException("Unable to get matched subnet for ns: "+ns+" from vlans: "+vlans+"for a linked up interface: "
										+ ifMac + " from CMS ; Please check if "+ns+" need to be cleaned up as a dirty data in cms.");
							}
						}
					}
				}
			}
		}
	}
	
	
	public void relateIfacePortVlanWithoutNosSync(JSONObject result, JSONArray interfaces, TaskStatusData task, String user, boolean verifyBMCOnly)
			throws NetDBLookupException, Exception {
		if (interfaces != null) {
			for (int i = 0; i < interfaces.size(); i++) {
				JSONObject assetinterface = interfaces.getJSONObject(i);
				LOG.INFO(this, "----Asset Interface: " + assetinterface.toString());
				String ifMac = assetinterface.getString(StateConstants.MAC);
				/**
				 * check whether the interface is linked
				 */
				if (assetinterface.containsKey(StateConstants.INTERFACE_LINK)) {
					String payloadiflink = assetinterface.getString(StateConstants.INTERFACE_LINK).toLowerCase();
					boolean iflink = false;
					if (payloadiflink.equalsIgnoreCase("yes")) {
						iflink = true;
					}
					if (!iflink) {
						LOG.INFO(this, "Interface " + ifMac + " is not linked to RA switch.");
						continue;
					}
				}
				EntityResult nsEntityResult = StateServer.getInstance().nodeServerLogicalOnAsset(task.getId(),
						SOURCE.DEFAULT);
				String ns = nsEntityResult.getTotalNum() == 1 ? nsEntityResult.getFirst().getName() : null;
				String ifIndex = assetinterface.containsKey(StateConstants.INTERFACE_INDEX)
						? assetinterface.getString(StateConstants.INTERFACE_INDEX) : null;

				String port = getPort(ifMac);
				List<String> vlans = getAllVlanByPort(port);
				String vlan = null;
				if (vlans != null && vlans.size() == 1) {
					vlan = vlans.get(0);
				} else if (vlans != null && vlans.size() > 1) {
					if (ifIndex != null && "1".equalsIgnoreCase(ifIndex) && ns != null) {
						boolean isMatch = false;
						mainLoop: 
							for (int j = 0; j < vlans.size(); j++) {
							vlan = vlans.get(j);
							List<Entity> subnets = StateServer.getInstance().getProvisionableSubnetsfromVlan(vlan,
									SOURCE.DEFAULT);
							if (subnets != null && !subnets.isEmpty()) {
								for (Entity subnet : subnets) {
									if (ns != null && subnet != null && subnet.getName() != null) {
										SubnetUtils su = new SubnetUtils(subnet.getName());
										SubnetInfo suInfo = su.getInfo();
										if (suInfo != null && !suInfo.isInRange(ns)) {
											continue;
										} else {
											isMatch = true;
											break mainLoop;
										}
									}
								}
							}
						}
						if (!isMatch) {
							vlan = null;
						}
					} else {
						vlan = vlans.get(0);
					}
				} else {
					vlan = null;
				}

				
				if (!StringUtils.isEmpty(port) && !StringUtils.isEmpty(vlan)) {
					result.put(JobConstants.VLAN, vlan);
					result.put(JobConstants.PORT, port);
					String bubble = StateServer.getInstance().deriveBubble(port, StateServer.SOURCE.DEFAULT);
					result.put(JobConstants.BUBBLE, bubble);

					StateUpdate.addRelationship("ODB::Link::ConnectedTo", port, ifMac.replaceAll(":", ""),
							"relateIfacePortVlan");
					StateUpdate.addRelationship("ODB::Link::BindsTo", vlan, ifMac.replaceAll(":", ""),
							"relateIfacePortVlan");
					boolean connected = CMSUpdate.connectPortToNetworkController(port, ifMac, task.getId(), user);
					List<Entity> vlanFromPort = StateServer.getInstance().getAllVlans(port, SOURCE.DEFAULT);
					if (vlanFromPort == null || vlanFromPort.size() == 0) {
						StateUpdate.createPortToVlanRelationship(port, vlan, user);
						task.updateStatus(JobStatusEnum.EXECUTING, "Created port: " + port + " to vlan: " + vlan);
						task.setResult(result);
					}

					task.updateStatus(JobStatusEnum.EXECUTING,
							this.getClass().getSimpleName() + ": " + (connected ? "" : "(ifLink is false)")
									+ ". Created Interface: " + ifMac + " to Vlan-" + vlan + " & Interface to Port-"
									+ port + "; Bubble Computed: " + bubble);
					task.setResult(result);
				} else {
					if ((assetinterface.containsKey(JobConstants.INTERFACELINK)
							&& "yes".equalsIgnoreCase(assetinterface.getString(JobConstants.INTERFACELINK)))
							|| (assetinterface.containsKey(StateConstants.INTERFACE_INDEX)) && "sp"
									.equalsIgnoreCase(assetinterface.getString(StateConstants.INTERFACE_INDEX))) {
						if ( !verifyBMCOnly || StringUtils.isBlank(ifIndex)) {
							if(StringUtils.isBlank(port) || vlans==null || vlans.size()==0) {
								throw new NOSLookupException("Unable to find port or vlan for a linked up interface: "
									+ ifMac + " from CMS. There could be a delay in cms data synchronization, you may wait for a while and try again.");
							}else {
								throw new NOSLookupException("Unable to get matched subnet for ns: "+ns+" from vlans: "+vlans+"for a linked up interface: "
										+ ifMac + " from CMS ; Please check if "+ns+" need to be cleaned up as a dirty data in cms.");
							}
						}
					}
				}
			}
		}
	}
	
	@Deprecated
	public void relateIfaceValidPortVlan(JSONObject result, String slist, JSONArray interfaces, 
	        TaskStatusData task, String user) throws NetDBLookupException, Exception {
			if (interfaces != null) {
				for (int i = 0; i < interfaces.size(); i++) {
					JSONObject assetinterface = interfaces.getJSONObject(i);
					String ifMac = assetinterface.getString(StateConstants.MAC);
					String port = getValidPort(ifMac, slist);
					String vlan = getVlanfromDBbyPort(port);
					vlan = vlan == null ? getVlan(ifMac) : vlan;
					String ifIndex = assetinterface.containsKey(StateConstants.INTERFACE_INDEX) ? assetinterface.getString(StateConstants.INTERFACE_INDEX) :null ;
					EntityResult nsEntityResult = StateServer.getInstance().nodeServerLogicalOnAsset(task.getId(), SOURCE.DEFAULT);
					String ns = nsEntityResult.getTotalNum() == 1 ? nsEntityResult.getFirst().getName() :  null;
					if (ifIndex != null && "1".equalsIgnoreCase(ifIndex) && ns != null) {
						Entity subnet = StateServer.getInstance().getProvisionableSubnetfromVlan(vlan, SOURCE.DEFAULT);
						if (ns != null && subnet !=null && subnet.getName() != null) {
							SubnetUtils su = new SubnetUtils(subnet.getName());
							SubnetInfo suInfo = su.getInfo();
							if (suInfo != null && !suInfo.isInRange(ns)) {
								String previousDevice = getPreviousSwitch(ifMac);
								throw new NetDBLookupException(ifMac+" subnet: "+subnet.getName()+" and node server "+ns+" do not match. "
										+ "Ethmac is possibly plugged into a different switch than it was originally connected. "
										+ "Original switch: "+previousDevice
										+ ". File a build services ticket to investigate.");
							}
						}
					}
					if (!StringUtils.isEmpty(port) && !StringUtils.isEmpty(vlan)) {
						result.put(JobConstants.VLAN, vlan);
						result.put(JobConstants.PORT, port);
						String bubble = StateServer.getInstance().deriveBubble(port, 
	                        StateServer.SOURCE.DEFAULT);
						result.put(JobConstants.BUBBLE, bubble);

						StateUpdate.addRelationship("ODB::Link::ConnectedTo", port, ifMac.replaceAll(":", ""),
								"relateIfacePortVlan");
						StateUpdate.addRelationship("ODB::Link::BindsTo", vlan, ifMac.replaceAll(":", ""),
								"relateIfacePortVlan");
						CMSUpdate.connectPortToNetworkController(port, ifMac, task.getId(), user);
						List<Entity> vlanFromPort = StateServer.getInstance().getAllVlans(port, SOURCE.DEFAULT);
						if (vlanFromPort == null || vlanFromPort.size() == 0) {
							 StateUpdate.createPortToVlanRelationship(port, vlan, user);
							 task.updateStatus(JobStatusEnum.EXECUTING, "Created port: "+port+" to vlan: "+vlan);
							 task.setResult(result);
						}
						
						task.updateStatus(JobStatusEnum.EXECUTING, this.getClass().getSimpleName() + 
								": Created Interface: " + ifMac + " to Vlan-" + vlan + 
								" & Interface to Port-" + port + "; Bubble Computed: " + bubble);
						task.setResult(result);
					} else {
						if((assetinterface.containsKey(JobConstants.INTERFACELINK)  && "yes".equalsIgnoreCase(assetinterface.getString(JobConstants.INTERFACELINK)))
								||(assetinterface.containsKey(StateConstants.INTERFACE_INDEX)) && "sp".equalsIgnoreCase(assetinterface.getString(StateConstants.INTERFACE_INDEX))){
							throw new NetDBLookupException("FATAL: Unable to find port or vlan for a linked up interface: "+ifMac+"; Pxe reboot recommended to rebuild network");
						}
					}
				}
			}
		}
	
	public Set<String> getSwitches(JSONArray interfaces) throws Exception {
        Set<String> switches = new HashSet<String>();
        if (interfaces != null) {
            for (int i = 0; i < interfaces.size(); i++) {
                JSONObject assetinterface = interfaces.getJSONObject(i);
                String ifMac = assetinterface.getString(StateConstants.MAC);
                String port = getPort(ifMac);
                String switchName = getSwitch(port);
                LOG.DEBUG(this, "NetworkController:" + ifMac + " | NetworkPort:" + port + " | switchName:" + switchName);
                if (!StringUtils.isEmpty(switchName)) {
                    switches.add(switchName);
                }
            }
        }
        return switches;
	}
	
	@Deprecated
	public Set<String> getLinkedSwitches(JSONArray interfaces) throws Exception {
        Set<String> switches = new HashSet<String>();
        if (interfaces != null) {
            for (int i = 0; i < interfaces.size(); i++) {
                JSONObject assetinterface = interfaces.getJSONObject(i);
                if (assetinterface.containsKey(StateConstants.INTERFACE_LINK)) {
					String payloadiflink = assetinterface.getString(StateConstants.INTERFACE_LINK).toLowerCase();
					boolean iflink = false;
					if (payloadiflink.equalsIgnoreCase("yes")) {
						iflink = true;
					}
					if (!iflink) {
						LOG.DEBUG(this, "Interface " + assetinterface + " is not linked to RA switch.");
						continue;
					}
				}
                LOG.INFO(this, "============================================================");
                LOG.INFO(this, "Interface is " + assetinterface + " And it has linked switch or it doesn't have interface link field.");
                String ifMac = assetinterface.getString(StateConstants.MAC);
                String port = getPort(ifMac);
                String switchName = getSwitch(port);
                LOG.INFO(this, "NetworkController:" + ifMac + " | NetworkPort:" + port + " | switchName:" + switchName);
                if (!StringUtils.isEmpty(switchName)) {
                    switches.add(switchName);
                }
            }
        }
        return switches;
	}
	
	/**
	 * for faultdomain calculation
	 * @param interfaces
	 * @return
	 * @throws Exception
	 */
	public Set<String> getEth0LinkedSwitches(JSONArray interfaces) throws Exception{
		 Set<String> switches = new HashSet<String>();
         if (interfaces != null) {
        	 boolean eth0 = false;
        	 JSONObject linkedInterface = null;
             for (int i = 0; i < interfaces.size(); i++) {
                JSONObject assetinterface = interfaces.getJSONObject(i);
                if (assetinterface.containsKey(StateConstants.INTERFACE_LINK)) {
					String payloadiflink = assetinterface.getString(StateConstants.INTERFACE_LINK).toLowerCase();
					boolean iflink = false;
					
					if (payloadiflink.equalsIgnoreCase("yes")) {
						iflink = true;
					}
					if (!iflink) {
						LOG.DEBUG(this, "Interface " + assetinterface + " is not linked to switch.");
						continue;
					}
					if(assetinterface.containsKey(StateConstants.INTERFACE_INDEX)){
						if(1 == assetinterface.getInt(StateConstants.INTERFACE_INDEX)){
							eth0 = true;
						}
					}
					linkedInterface = assetinterface;
					if(eth0){
						LOG.INFO(this, "eth0 interface found :"+linkedInterface);
						break;
					}
				}
               
             }
             if(null != linkedInterface){
            	 LOG.INFO(this, "Interface is " + linkedInterface + " And it has linked switch.");
                 String ifMac = linkedInterface.getString(StateConstants.MAC);
                 String port = getPort(ifMac);
                 String switchName = getSwitch(port);
                 LOG.INFO(this, "NetworkController:" + ifMac + " | NetworkPort:" + port + " | switchName:" + switchName);
                 if (!StringUtils.isEmpty(switchName)) {
                     switches.add(switchName);
                 }
             }
       }
	   return switches;
	}
	
	@Deprecated
	public Set<String> getValidSwitches(JSONArray interfaces, String slist) throws Exception {
        Set<String> switches = new HashSet<String>();
        if (interfaces != null) {
            for (int i = 0; i < interfaces.size(); i++) {
                JSONObject assetinterface = interfaces.getJSONObject(i);
                String ifMac = assetinterface.getString(StateConstants.MAC);
                String port = getValidPort(ifMac, slist);
                String switchName = getSwitch(port);
                if (!StringUtils.isEmpty(switchName)) {
                    switches.add(switchName);
                }
            }
        }
        return switches;
	}

	public String getSwitch(String port) {
		try {
			if (!StringUtils.isEmpty(port)) {
				return StateServer.getInstance().getSwitchForPort(port, 
                    StateServer.SOURCE.DEFAULT);
			} else {
				return null;
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "Error Occured While Retreiving Switch For Port: " + port);
			return null;
		}
	}

	public String getVlan(String ifMac) {
		String vlan = null;
		try {
			vlan = queryNetDb(new ResultSetHandler<String>() {
				@Override
				public String handle(ResultSet rs) throws java.sql.SQLException {
					String result = null;
					while (rs.next()) {
						result = rs.getString(1);
					}
					return result;
				}
			}, toParameterizedSql(nativeVlanQuery), ifMac);
			if (vlan == null) {
				vlan = queryNetDb(new ResultSetHandler<String>() {
					@Override
					public String handle(ResultSet rs) throws java.sql.SQLException {
						String result = null;
						while (rs.next()) {
							result = rs.getString(2);
						}
						return result;
					}
				}, toParameterizedSql(vlanQuery), ifMac);
			}
		} catch (Throwable t) {
			LOG.ERROR(this, t, "Error Occured While Retrieving Vlan");
		}
		try {
			if(StringUtils.isBlank(vlan)) {
				Entity vlanEntity = StateServer.getInstance().getvLanFromInterface(ifMac, 
	                    SOURCE.DEFAULT);
	        	if(vlanEntity!=null && StringUtils.isNotBlank(vlanEntity.getName())){
	        		vlan = vlanEntity.getName();
	        		if(vlan!=null && vlan.contains(":")){
						vlan = vlan.substring(0, vlan.indexOf(":"));
					}
	        	}
			}
		}catch(Exception ignore) {}
		return vlan;
	}
	
	public List<String> getVlansFromPBC(String ifMac) {
		ObjectNode vlans;
		List<String> allVlans = new ArrayList<>();
		try {
			vlans = PortAutomationManager.instance().getVlans(ifMac);
			if(null != vlans) {
				JsonNode vlanNodes = vlans.get("data");
				for(int i = 0 ; i < vlanNodes.size() ; i++) {
					String switchLabel = vlanNodes.get(i).get("switch").asText();
					String vlanId = vlanNodes.get(i).get("vlans").get(0).get("vlan_id").asText();
					String vlan = String.format("%s:%s", switchLabel,vlanId);
					LOG.INFO(this, String.format("format vlan %s from pbc  into %s", switchLabel, vlan));
					allVlans.add(vlan);
				}
				trackLogger.track(this, "pbc", String.format("pbc vlan %s for mac %s", StringUtils.join(allVlans, ","), ifMac));
			}
		} catch (Exception e) {
			
		}
		if (allVlans.isEmpty()) {
			String vlan = getVlan(ifMac);
			if (StringUtils.isNotBlank(vlan)) {
				allVlans.add(vlan);
			}
		}
		return allVlans;
	}

	public SortedSet<String> getAllVlans(String ifMac) {
		List<String> vlansFromPBC = getVlansFromPBC(ifMac);
		if(!vlansFromPBC.isEmpty()) {
			return new TreeSet<>(vlansFromPBC);
		}
		SortedSet<String> vlans = new TreeSet<>();
		try {
			SortedSet<String> nativeVlans = queryNetDb(new ResultSetHandler<SortedSet<String>>() {
				@Override
				public SortedSet<String> handle(ResultSet rs) throws java.sql.SQLException {
					SortedSet<String> result = new TreeSet<>();
					while (rs.next()) {
						result.add(rs.getString(1));
					}
					return result;
				}
			}, toParameterizedSql(allNativeVlanQuery), ifMac);
            vlans = nativeVlans;
            if (vlans.isEmpty()) {
				SortedSet<String> taggedVlans = queryNetDb(new ResultSetHandler<SortedSet<String>>() {
					@Override
					public SortedSet<String> handle(ResultSet rs) throws java.sql.SQLException {
						SortedSet<String> result = new TreeSet<>();
						while (rs.next()) {
							result.add(rs.getString(2));
						}
						return result;
					}
				}, toParameterizedSql(allVlansQuery), ifMac);
                vlans = taggedVlans;
            }
		} catch (Throwable t) {
			LOG.ERROR(this, t, "Error Occured While Retrieving Vlan");
		}
		if (!vlans.isEmpty()) {
			trackLogger.track(this, "netdb", String.format("netdb vlan %s for mac %s", StringUtils.join(vlans, ","), ifMac));
		}
		return vlans;
	}

	@Deprecated
	public String getVlanfromDBbyPort (String port) {

		if (port == null) {
			return null;
		}
		try {
			return StateServer.getInstance().getVlan(port, 
                StateServer.SOURCE.DEFAULT);
		} catch (Exception e) {
			LOG.ERROR(e, "Error occured while looking up vlan in DB for port: "+port);
		}
		return null;
	}
	
	public List<String> getAllVlanByPort (String port) {
		List<String> result = new ArrayList<>();
		if (port == null) {
			return null;
		}
		try {
			List<Entity> vlans = StateServer.getInstance().getAllVlan(port, 
                StateServer.SOURCE.DEFAULT);
			if(null != vlans && !vlans.isEmpty()) {
				for(Entity entity: vlans) {
					result.add(entity.getName());
				}
			}
		} catch (Exception e) {
			LOG.ERROR(e, "Error occured while looking up vlan in DB for port: "+port);
		}
		return result;
	}
	
	public String getPort(String ifMac) {
		
		String port = getPortFromCMS(ifMac);
		if (StringUtils.isNotBlank(port)) {
			LOG.INFO(this, "----ifMac: " + ifMac + ", port from CMS: " + port);
			trackLogger.track(this,"cms", String.format("cms port %s for mac %s", port, ifMac));
			return port;
		}
//		port = getPortFromPBC(ifMac);
//		if(StringUtils.isNotBlank(port)) {
//			LOG.INFO(this, "----ifMac: " + ifMac + ", port from PBC: " + port);
//			trackLogger.track(this,"pbc", String.format("pbc port %s for mac %s", port, ifMac));
//			return port;
//		}
//		PreparedStatement ps = null;
//		ResultSet rs = null;
//		port = null;
//		Connection conn = null;
//
//		try {
//			conn = NetDbConnPool.getInstance().getConnection();
//			if (conn == null) {
//				return null;
//			}
//			ps = conn.prepareStatement(portQuery.replaceAll(CHANGE, ifMac));
//			rs = ps.executeQuery();
//			while (rs.next()) {
//				port = rs.getString(3);
//				if (port != null && (port.contains("Ethernet") ||  port.contains("xe-") || port.contains("et-"))) {
//					port =  getPortMoName(port);
//					if (StringUtils.isNotBlank(port)) {
//						LOG.INFO(this, "----ifMac: " + ifMac + ", port from Netdb: " + port);
//						trackLogger.track(this, "netdb",String.format("netdb port %s for mac %s", port, ifMac));
//					}
//					return port;
//				}
//			}
//		} catch (Throwable t) {
//			LOG.ERROR(this, t, "Error Occured While Retrieving Port");
//		} finally {
//			try {
//                if (rs != null) {
//				    rs.close();
//                }
//                if (conn != null) {
//				    conn.close();
//                }
//			} catch (Exception e) {
//				LOG.ERROR(this, e, "Error While Closing Connection!");
//			}
//		}
		return null;
	}
	
	/**
	 * load port info from PBC to deprecate netdb
	 * @param ifMac
	 * @return
	 */
	public String getPortFromPBC(String ifMac) {
		String port = null;
		try {
			ObjectNode portNode = PortAutomationManager.instance().getPortStatus(ifMac);
			if(null != portNode) {
				String formatedPort = "";
				String switchLabel = portNode.get("data").get(0).get("switch").asText();
				String portLabel = portNode.get("data").get(0).get("status").get(0).get("Port").asText();
				Entity swithchEntity = StateServer.getInstance().getNodeDevicebyLabel(switchLabel, SOURCE.CMS);
				String switchAddress = swithchEntity.getName();
				String portResourceIdFromPBCRaw = String.format("%s:%s", switchAddress, portLabel);
				List<Entity> portEntities = StateServer.getInstance().getPort(portResourceIdFromPBCRaw, SOURCE.CMS);
				if (null != portEntities && !portEntities.isEmpty()) {
					LOG.INFO(this, "get port " + portResourceIdFromPBCRaw + " for mac " + ifMac + " from pbc with out format ");
					return portResourceIdFromPBCRaw;
				}
				if(portLabel.startsWith("xe")) {
					formatedPort="xe-";
					String subPortLabel = portLabel.substring(portLabel.indexOf("-")+1);
					String[] portsplits = subPortLabel.split("/|:");
					
					for(int i = 0 ; i < portsplits.length ; i ++) {
						if(portsplits[i].length() ==1) {
							formatedPort+= "0"+portsplits[i];
						} else {
							formatedPort+= portsplits[i];
						}
						if(i < portsplits.length - 2) {
							formatedPort +="/";
						} else if(i == portsplits.length -2) {
							formatedPort +=":";
						}
					}
					if (!formatedPort.endsWith("/00")) {
						formatedPort += "/00";
					}
				} else if(portLabel.contains("Ethernet")){
					String[] portsplits = portLabel.split("/");
					if(portsplits.length == 1) {
						formatedPort = portLabel.substring(0, portLabel.indexOf("Ethernet"));
						String portPrefix = portLabel.substring(portLabel.indexOf("Ethernet"), portLabel.length());
						if(portPrefix.length() == ("Ethernet".length() + 1)) {
							formatedPort += "Ethernet0"+portPrefix.substring("Ethernet".length());
						} else {
							formatedPort += portPrefix;
						}
						
					} else {
						String portPrefix = portsplits[0];
						String portSuffix =  portsplits[1];
						formatedPort = portPrefix.substring(0, portPrefix.indexOf("Ethernet"));
						portPrefix = portPrefix.substring(portPrefix.indexOf("Ethernet"), portPrefix.length());
						
						if(portPrefix.length() == ("Ethernet".length() + 1)) {
							formatedPort += "Ethernet0"+portPrefix.substring("Ethernet".length());
						} else {
							formatedPort += portPrefix;
						}
						formatedPort+="/";
						if(portSuffix.length() == 1) {
							formatedPort+="0"+portSuffix;
						}else {
							formatedPort+=portSuffix;
						}
					}
				} else {
					throw new Exception("not valid port format from pbc "+ portLabel);
				}
				port = String.format("%s:%s", switchAddress, formatedPort);
				LOG.INFO(this, String.format("port from pbc %s is formatted into %s", portLabel, port));
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "Error while calling PBC to retrieve port info by mac address :" + ifMac);
		}
		
		return port;
	}
	
	/**
	 * directly get port from cms after NOS cutover
	 * @param ifMac
	 * @return
	 */
	public String getPortFromCMS(String ifMac) {
		ICMSEntity portEntity = StateServer.getInstance().getNetworkPortByMacAddress(ifMac);
		if(null != portEntity) {
			return portEntity.getFieldValue("resourceId").toString();
		}
		return null;
	}
	
	
	@Deprecated
	public String getValidPort(String ifMac, String slist) {
		try {
			String sql = toParameterizedSql(portQuery).replace(DEVCHANGE, slist);
			return queryNetDb(new ResultSetHandler<String>() {
				@Override
				public String handle(ResultSet rs) throws java.sql.SQLException {
					String port = null;
					while (rs.next()) {
						port = rs.getString(3);
						if (port != null && (port.contains("Ethernet") ||  port.contains("xe-") || port.contains("et-"))) {
							return getPortMoName(port);
						}
					}
					return null;
				}
			}, sql, ifMac, ifMac);
		} catch (Throwable t) {
			LOG.ERROR(this, t, "Error Occured While Retrieving Port");
		}
		return null;
	}

	private static String getPortMoName(String port) {
		if (!StringUtils.isEmpty(port) && !port.contains("Vlan") && !port.contains("Management")) {
			port = port.replaceAll("[a-zA-Z]", "");
			LOG.DEBUG(NoSManager.class, "Returning port: "+port);
			return port;
		} else {
			return null;
		}
	}
	
	public String getPreviousSwitch(String ifMac) {
		String previousDevice = null;
		try {
			previousDevice = queryNetDb(new ResultSetHandler<String>() {
				@Override
				public String handle(ResultSet rs) throws java.sql.SQLException {
					String result = null;
					while (rs.next()) {
						result = rs.getString("dev_name");
					}
					return result;
				}
			}, toParameterizedSql(devicesQuery), ifMac);
			LOG.INFO(previousDevice, "Previous device for mac: "+ifMac);
		} catch (Throwable t) {
			LOG.ERROR(this, t, "Error Occured While Retrieving device");
		}
		return previousDevice;
	}

	private <T> T queryNetDb(ResultSetHandler<T> handler, String sql, Object... params) {
		return DBAccess.queryNetDB(handler, sql, params);
	}
}
