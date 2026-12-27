package com.ebay.cloud.reparo.net;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.apache.commons.lang.StringUtils;
import org.apache.commons.net.util.SubnetUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;

import edu.emory.mathcs.backport.java.util.Collections;

public class NetDbServer {
	private static final String NOT_FOUND = "not found";
	private static final String DEVICE_ID = "select devices_id from chassis where serial = ? order by last_update Desc";
	private static final String NETWORK_DEVICE = "select d.i as i, nrserver, mgmt_ip, model, description, serial, dev_name,zone_name,level_name,d.production_levels_id, "+
													"(select distinct dc.datacenter_name from datacenters dc, pods ps, devices d where d.pods_id = ps.i and ps.dc_id = dc.i and d.i = ?) "+
													"as datacenter,snmp_profiles_id,bubble_name,class_name from ((devices d left join chassis e on d.i = e.devices_id) left join device_classes "+
													"dc on d.device_classes_id = dc.i) left join zones z on d.zones_id = z.i left join production_levels pl on pl.i = d.production_levels_id "+
													"left join bubbles b on b.i = bubbles_id where d.i = ? order by e.last_update desc limit 1";
	private static final String INTERFACE_IDS = "select i from interfaces where devices_id = ?";
	private static final String NETWORK_PORT = "select distinct it.i,CONCAT(dev.mgmt_ip,':',hw_name) as portmoname,CONCAT(dev.dev_name,':',hw_name) as label, pe.element_desc as port, "+
											"pe.element_desc as description, it.ifindex as ifindex, pe.rrd_maxval as maxval, it.admin as adminstatus, it.oper as operstatus, pe.type, "+
											"it.native_vlan as native_vlan,pl.level_name,pl.i as productionlevelid,(SELECT GROUP_CONCAT(CONVERT(pe.i,CHAR(10)) SEPARATOR '!') as "+
											"portindex from polled_elements pe,oids oi where oids_id = oi.i and oi.oid_unit = 'bps' and interfaces_id = ? GROUP BY interfaces_id) as "+
											"portindex from devices dev, interfaces it left join production_levels pl on it.production_levels_i = pl.i, polled_elements pe where "+
											"it.devices_id = dev.i and it.i = pe.interfaces_id and it.ifindex != -1 and pe.oids_id = 50 and it.i= ?"; //TODO: surekha - check why pe.oids_id set to 50
	private static final String VLAN = "SELECT v.i,CONCAT(bg.bg_name,':',CAST(vlan_number AS CHAR)) as vlanmoname,v.vlan_number,mcast.multicast_type, v.vlan_name as "+
											"label,v.vlan_name as description,v.IS_L3,production_levels_id,level_name,ad.owner,'allocated' as adminstatus,pl.level_name from vlans v "+
											"left join multicast_types mcast on mcast.i = v.mcast_type_id left join administrative_owners ad on  ad.i  = v.administrative_owners_id "+
											"left join production_levels pl on pl.i = v.production_levels_id,bridge_groups bg where bg.i = v.bg_id and v.i = ?";
	private static final String BRIDGE_GROUP = "select * from bridge_groups where i=?";
	private static final String SUBNET = "select s.i,gateway_ip, CONCAT(network_str,':',netmask_str) as subnetmoname,network_str,netmask_str,broadcast_str,'allocated' "+
											"as adminstatus,level_name,production_levels_id,(select count(*) from datacenters_private_subnets d1 where s.network_str = d1.network ) "+
											"as type from subnets s left join subnet_gateways sg on  s.i = sg.subnets_id left join production_levels pl on pl.i = s.production_levels_id "+
											"where s.i = ?";
	private static final String POD = "select i, pod_name, pod_desc from pods p where p.i=?";
	private static final String PHASE = "select ph.i,phase_name, phase_desc,visible,'allocated' as adminstatus,level_name,production_levels_id from phases ph left join "+
											"production_levels pl on pl.i = production_levels_id where ph.i = ?";
	private static final String MODULE = "select m.i, modnum, model, serial, present, production_levels_id, level_name from modules m left join production_levels pl on "+
												"pl.i = production_levels_id where m.i = ?";
	private static final String BUBBLE = "select i, bubble_name, bubble_desc, production_levels_id from bubbles b where b.i = ?";
	private static final String VRF = "select v.i, v.vrf_name from vrfs v join subnet_gateways sg on v.i=sg.vrfs_id where sg.subnets_id = ?";
	private static final String DEVICE_ID_FROM_LABEL = "select devices.i as devices_id, dev_name, serial from devices left join chassis on devices.i = chassis.devices_id where dev_name in (?)";
	
	public static Entity getVRFSbySubnet(String subnetid) throws Exception {
		Entity vrf = null;
		//Map<String, String> vrfs = new HashMap<String, String>();
	    Connection conn = null;
	    PreparedStatement ps = null;
	    ResultSet rs = null;
	    try {
	        conn = NetDbConnPool.getInstance().getConnection();
	        ps = conn.prepareStatement(VRF);
	        ps.setString(1, subnetid);
	        rs = ps.executeQuery();
	        while (rs.next()) {
	        	String sourceid = rs.getString(1);
	        	String vrfname = rs.getString(2);
	        	vrf = new Entity(Entity.NETDB_SERVICE,"vrf",vrfname);
	        	vrf.set(StateConstants.VRFID, sourceid);
	        	break;
	        }
	    } finally {
	        try {
	            if (rs != null) {
	                rs.close();
	            }
	            if (conn != null) {
	                conn.close();
	            }
	        } catch (Exception e) {
	            LOG.WARN(NetDbServer.class, e, "Failure While Closing DB Connection!");
	        }
	    }
	    return vrf;
	}
	
	public static List<String> getDeviceIdFromChassis(String serial) throws Exception {
		List<String> deviceIdList = new ArrayList<String>();
	    Connection conn = null;
	    PreparedStatement ps = null;
	    ResultSet rs = null;
	    try {
	        conn = NetDbConnPool.getInstance().getConnection();
	        ps = conn.prepareStatement(DEVICE_ID);
	        ps.setString(1, serial);
	        rs = ps.executeQuery();
	        while (rs.next()) {
	        	deviceIdList.add(rs.getString(1));
	        	break;
	        }
	    } finally {
	        try {
	            if (rs != null) {
	                rs.close();
	            }
	            if (conn != null) {
	                conn.close();
	            }
	        } catch (Exception e) {
	            LOG.WARN(NetDbServer.class, e, "Failure While Closing DB Connection!");
	        }
	    }
	    return deviceIdList;
	}
	
	public static Entity getDeviceIdFromChassisAndDevices(String label) throws Exception {
		Connection conn = null;
	    PreparedStatement ps = null;
	    ResultSet rs = null;
	    try {
	        conn = NetDbConnPool.getInstance().getConnection();
	        ps = conn.prepareStatement(DEVICE_ID_FROM_LABEL);
	        ps.setString(1, label);
	        rs = ps.executeQuery();
	        while (rs.next()) {
	        	Entity record = new Entity(Entity.NETDB_SERVICE, "deviceid", rs.getString(1));
	        	record.set("label", rs.getString(2));
	        	record.set("serial",rs.getString(3));
	        	return record;
	        }
	    } finally {
	        try {
	            if (rs != null) {
	                rs.close();
	            }
	            if (conn != null) {
	                conn.close();
	            }
	        } catch (Exception e) {
	            LOG.WARN(NetDbServer.class, e, "Failure While Closing DB Connection!");
	        }
	    }
	    return null;
	}
	
	public static EntityResult networkDevice(String deviceid) throws Exception {
	    EntityResult result = new EntityResult();
	    List<Entity> entityList = new ArrayList<Entity> ();
	    Connection conn = null;
	    PreparedStatement ps = null;
	    ResultSet rs = null;
	    try {
	        conn = NetDbConnPool.getInstance().getConnection();
	        ps = conn.prepareStatement(NETWORK_DEVICE);
	        ps.setInt(1, Integer.parseInt(deviceid));
	        ps.setInt(2, Integer.parseInt(deviceid));
	        result.setMetadata("NetDb-Query", ps.toString());
	        rs = ps.executeQuery();
	        while (rs.next()) {
	            Entity entity = new Entity(Entity.NETDB_SERVICE, "NetworkDevice", rs.getString("mgmt_ip"));
	            entity.set("sourceId", rs.getString("i"));
	            entity.set("chassisDesc", rs.getString("description"));
	            entity.set("model", rs.getString("model"));
	            entity.set("nrServer", rs.getString("nrserver"));
	            entity.set("productionLevel", rs.getString("level_name"));
	            entity.set("serial", rs.getString("serial"));
	            entity.set("snmpProfile", rs.getString("snmp_profiles_id"));
	            entity.set("switchLabel", rs.getString("dev_name"));
	            entity.set("type", rs.getString("class_name"));
	            entity.set("zone", rs.getString("zone_name"));
	            entity.set("productionLevelId", rs.getString("production_levels_id"));
	            entity.set("datacenter", rs.getString("datacenter"));
	            entity.set("bubblename", rs.getString("bubble_name"));

	            entityList.add(entity);
	        }
	        result.setResult(entityList);
	    } finally {
	        try {
	            if (rs != null) {
	                rs.close();
	            }
	            if (conn != null) {
	                conn.close();
	            }
	        } catch (Exception e) {
	            LOG.WARN(NetDbServer.class, e, "Failure While Closing DB Connection!");
	        }
	    }
	    return result;
	}
	
	public static List<String> getInterfaceIds(String deviceId) throws Exception {
	    Connection conn = null;
	    PreparedStatement ps = null;
	    ResultSet rs = null;
	    List<String> interfaceids = new ArrayList<String>();
	    try {
	        conn = NetDbConnPool.getInstance().getConnection();
	        ps = conn.prepareStatement(INTERFACE_IDS);
	        ps.setString(1, deviceId);
	        rs = ps.executeQuery();
	        while (rs.next()) {
	            interfaceids.add(rs.getString(1));
	        }
	    } finally {
	        try {
	            if (rs != null) {
	                rs.close();
	            }
	            if (conn != null) {
	                conn.close();
	            }
	        } catch (Exception e) {
	            LOG.WARN(NetDbServer.class, e, "Failure While Closing DB Connection!");
	        }
	    }
	    return interfaceids;
	}
	
	public static EntityResult networkPort(String interfaceId) throws Exception {
	    EntityResult result = new EntityResult();
	    List<Entity> entityList = new ArrayList<Entity> ();
	    Connection conn = null;
	    PreparedStatement ps = null;
	    ResultSet rs = null;
	    try {
	        conn = NetDbConnPool.getInstance().getConnection();
	        ps = conn.prepareStatement(NETWORK_PORT);
	        ps.setInt(1, Integer.parseInt(interfaceId));
	        ps.setInt(2, Integer.parseInt(interfaceId));
	        result.setMetadata("NetDb-Query", ps.toString());
	        rs = ps.executeQuery();
	        while (rs.next()) {
	            Entity entity = new Entity(Entity.NETDB_SERVICE, "NetworkPort", rs.getString("portmoname")); //TODO: formatting needs to be done - surekha
	            entity.set("sourceId", rs.getString("i"));
	            entity.set("label", rs.getString("label"));
	            entity.set("port", rs.getString("port"));
	            entity.set("description", rs.getString("description"));
	            entity.set("ifIndex", rs.getString("ifindex"));
	            entity.set("operStatus", rs.getString("operstatus"));
	            entity.set("type", rs.getString("type"));
	            entity.set("nativeVlan", rs.getString("native_vlan"));
	            entity.set("productionLevel", rs.getString("level_name"));
	            entity.set("index", rs.getString("portindex"));
	            entity.set("productionLevelId", rs.getString("productionlevelid"));
	            entity.set("adminStatus", rs.getString("adminstatus")); //TODO: netdb val 2 equals true in UI, conversion required - surekha

	            entityList.add(entity);
	        }
	        result.setResult(entityList);
	    } finally {
	        try {
	            if (rs != null) {
	                rs.close();
	            }
	            if (conn != null) {
	                conn.close();
	            }
	        } catch (Exception e) {
	            LOG.WARN(NetDbServer.class, e, "Failure While Closing DB Connection!");
	        }
	    }
	    return result;
	}
	
	public static EntityResult vlan(String vlanid) throws Exception {
		EntityResult result = new EntityResult();
	    List<Entity> entityList = new ArrayList<Entity> ();
	    Connection conn = null;
	    PreparedStatement ps = null;
	    ResultSet rs = null;
	    try {
	        conn = NetDbConnPool.getInstance().getConnection();
	        ps = conn.prepareStatement(VLAN);
	        ps.setInt(1, Integer.parseInt(vlanid));
	        result.setMetadata("NetDb-Query", ps.toString());
	        rs = ps.executeQuery();
	        while (rs.next()) {
	            Entity entity = new Entity(Entity.NETDB_SERVICE, "VLan", rs.getString("vlanmoname")); 
	            entity.set("adminStatus", rs.getString("adminstatus"));
	            entity.set("description", rs.getString("description"));
	            entity.set("multicastEnable", rs.getString("multicast_type"));
	            entity.set("owner", rs.getString("owner"));
	            entity.set("productionLevel", rs.getString("level_name"));
	            entity.set("sourceId", rs.getString("i"));
	            entity.set("vlanNumber", rs.getString("vlan_number"));
	            entity.set("vlanProfile", rs.getString("IS_L3")); //TODO: 1 in netdb == routed in CMS? - surekha
	            

	            entityList.add(entity);
	        }
	        result.setResult(entityList);
	    } finally {
	        try {
	            if (rs != null) {
	                rs.close();
	            }
	            if (conn != null) {
	                conn.close();
	            }
	        } catch (Exception e) {
	            LOG.WARN(NetDbServer.class, e, "Failure While Closing DB Connection!");
	        }
	    }
	    return result;
	}
	
	public static EntityResult bridgeGroup(String bridgegroupid) throws Exception {
		EntityResult result = new EntityResult();
	    List<Entity> entityList = new ArrayList<Entity> ();
	    Connection conn = null;
	    PreparedStatement ps = null;
	    ResultSet rs = null;
	    try {
	        conn = NetDbConnPool.getInstance().getConnection();
	        ps = conn.prepareStatement(BRIDGE_GROUP);
	        ps.setString(1, bridgegroupid);
	        result.setMetadata("NetDb-Query", ps.toString());
	        rs = ps.executeQuery();
	        while (rs.next()) {
	            Entity entity = new Entity(Entity.NETDB_SERVICE, "BridgeGroup", "BG:"+rs.getString("bg_name")); 
	            entity.set("description", rs.getString("bg_desc"));
	            entity.set("sourceId", rs.getString("i"));
	            
	            entityList.add(entity);
	        }
	        result.setResult(entityList);
	    } finally {
	        try {
	            if (rs != null) {
	                rs.close();
	            }
	            if (conn != null) {
	                conn.close();
	            }
	        } catch (Exception e) {
	            LOG.WARN(NetDbServer.class, e, "Failure While Closing DB Connection!");
	        }
	    }
	    return result;
	}
	
	public static EntityResult subnet(String subnetId) throws Exception {
		EntityResult result = new EntityResult();
	    List<Entity> entityList = new ArrayList<Entity> ();
	    Connection conn = null;
	    PreparedStatement ps = null;
	    ResultSet rs = null;
	    try {
	        conn = NetDbConnPool.getInstance().getConnection();
	        ps = conn.prepareStatement(SUBNET);
	        ps.setInt(1, Integer.parseInt(subnetId));
	        result.setMetadata("NetDb-Query", ps.toString());
	        rs = ps.executeQuery();
	        while (rs.next()) {
	            Entity entity = new Entity(Entity.NETDB_SERVICE, "Subnet", rs.getString("subnetmoname"));//TODO: modify moname to match cms 
	            entity.set("adminstatus", rs.getString("adminstatus"));
	            entity.set("netmask", rs.getString("netmask_str"));
	            entity.set("productionlevel", rs.getString("level_name"));
	            entity.set("sourceId", rs.getString("i"));
	            
	            entityList.add(entity);
	        }
	        result.setResult(entityList);
	    } finally {
	        try {
	            if (rs != null) {
	                rs.close();
	            }
	            if (conn != null) {
	                conn.close();
	            }
	        } catch (Exception e) {
	            LOG.WARN(NetDbServer.class, e, "Failure While Closing DB Connection!");
	        }
	    }
	    return result;
	}
	
	public static EntityResult Pod(String podid) throws Exception {
		EntityResult result = new EntityResult();
	    List<Entity> entityList = new ArrayList<Entity> ();
	    Connection conn = null;
	    PreparedStatement ps = null;
	    ResultSet rs = null;
	    try {
	        conn = NetDbConnPool.getInstance().getConnection();
	        ps = conn.prepareStatement(POD);
	        ps.setInt(1, Integer.parseInt(podid));
	        result.setMetadata("NetDb-Query", ps.toString());
	        rs = ps.executeQuery();
	        while (rs.next()) {
	            Entity entity = new Entity(Entity.NETDB_SERVICE, "Pod", rs.getString("pod_name"));
	            entity.set("description", rs.getString("pod_desc"));
	            entity.set("sourceId", rs.getString("i"));
	            
	            entityList.add(entity);
	        }
	        result.setResult(entityList);
	    } finally {
	        try {
	            if (rs != null) {
	                rs.close();
	            }
	            if (conn != null) {
	                conn.close();
	            }
	        } catch (Exception e) {
	            LOG.WARN(NetDbServer.class, e, "Failure While Closing DB Connection!");
	        }
	    }
	    return result;
	}
	
	public static EntityResult Phase(String phaseId) throws Exception {
		EntityResult result = new EntityResult();
	    List<Entity> entityList = new ArrayList<Entity> ();
	    Connection conn = null;
	    PreparedStatement ps = null;
	    ResultSet rs = null;
	    try {
	        conn = NetDbConnPool.getInstance().getConnection();
	        ps = conn.prepareStatement(PHASE);
	        ps.setInt(1, Integer.parseInt(phaseId));
	        result.setMetadata("NetDb-Query", ps.toString());
	        rs = ps.executeQuery();
	        while (rs.next()) {
	            Entity entity = new Entity(Entity.NETDB_SERVICE, "Phase", rs.getString("phase_name"));
	            entity.set("adminstatus", rs.getString("adminstatus"));
	            entity.set("description", rs.getString("phase_desc"));
	            entity.set("productionLevel", rs.getString("level_name"));
	            entity.set("sourceId", rs.getString("i"));
	            entity.set("visible", rs.getString("visible"));
	            
	            entityList.add(entity);
	        }
	        result.setResult(entityList);
	    } finally {
	        try {
	            if (rs != null) {
	                rs.close();
	            }
	            if (conn != null) {
	                conn.close();
	            }
	        } catch (Exception e) {
	            LOG.WARN(NetDbServer.class, e, "Failure While Closing DB Connection!");
	        }
	    }
	    return result;
	}
	
	public static EntityResult Module(String moduleId) throws Exception {
		EntityResult result = new EntityResult();
	    List<Entity> entityList = new ArrayList<Entity> ();
	    Connection conn = null;
	    PreparedStatement ps = null;
	    ResultSet rs = null;
	    try {
	        conn = NetDbConnPool.getInstance().getConnection();
	        ps = conn.prepareStatement(MODULE);
	        ps.setInt(1, Integer.parseInt(moduleId));
	        result.setMetadata("NetDb-Query", ps.toString());
	        rs = ps.executeQuery();
	        while (rs.next()) {
	            Entity entity = new Entity(Entity.NETDB_SERVICE, "Module", rs.getString("serial"));
	            entity.set("flag", rs.getString("present")); //TODO: 1 in DB == no in CMS? -- surekha
	            entity.set("model", rs.getString("model"));
	            entity.set("modnum", rs.getString("modnum"));
	            entity.set("productionLevel", rs.getString("level_name"));
	            entity.set("serial", rs.getString("serial"));
	            entity.set("sourceId", rs.getString("i"));
	            
	            entityList.add(entity);
	        }
	        result.setResult(entityList);
	    } finally {
	        try {
	            if (rs != null) {
	                rs.close();
	            }
	            if (conn != null) {
	                conn.close();
	            }
	        } catch (Exception e) {
	            LOG.WARN(NetDbServer.class, e, "Failure While Closing DB Connection!");
	        }
	    }
	    return result;
	}
	
	public static EntityResult Bubble(String bubbleId) throws Exception {
		EntityResult result = new EntityResult();
	    List<Entity> entityList = new ArrayList<Entity> ();
	    Connection conn = null;
	    PreparedStatement ps = null;
	    ResultSet rs = null;
	    try {
	        conn = NetDbConnPool.getInstance().getConnection();
	        ps = conn.prepareStatement(BUBBLE);
	        ps.setInt(1, Integer.parseInt(bubbleId));
	        result.setMetadata("NetDb-Query", ps.toString());
	        rs = ps.executeQuery();
	        while (rs.next()) {
	            Entity entity = new Entity(Entity.NETDB_SERVICE, "Bubble", rs.getString("bubble_name"));
	            entity.set("description", rs.getString("bubble_desc")); 
	            entity.set("sourceId", rs.getString("i"));
	            entity.set("productionLevel", rs.getString("production_levels_id"));//TODO: convert the int value to corresponding productionlevel
	            
	            entityList.add(entity);
	        }
	        result.setResult(entityList);
	    } finally {
	        try {
	            if (rs != null) {
	                rs.close();
	            }
	            if (conn != null) {
	                conn.close();
	            }
	        } catch (Exception e) {
	            LOG.WARN(NetDbServer.class, e, "Failure While Closing DB Connection!");
	        }
	    }
	    return result;
	}
	
	public static String getSwtichLabel(String deviceId) throws Exception {
		Connection conn = null;
		PreparedStatement ps = null;
		ResultSet rs = null;
		String switchLabel = null;
		try {
			conn = NetDbConnPool.getInstance().getConnection();
			ps = conn.prepareStatement("select dev_name from devices where i=?");
			ps.setString(1, deviceId);
			rs = ps.executeQuery();
			while (rs.next()) {
				switchLabel = rs.getString("dev_name");
			}
		} finally {
			try {
				if (rs != null) {
					rs.close();
				}
				if (conn != null) {
					conn.close();
				}
			} catch (Exception e) {
				LOG.WARN(NetDbServer.class, "Failure while closing DB Connections!");
			}
		}
		return switchLabel;
	}
	
	public static Set<String> getVlanId(String bridgegroupid) throws Exception {
		Connection conn = null;
		PreparedStatement ps = null;
		ResultSet rs = null;
		Set<String> vlanId = new HashSet<String>();
		try {
			conn = NetDbConnPool.getInstance().getConnection();
			ps = conn.prepareStatement("select i from vlans where bg_id = ?");
			ps.setString(1, bridgegroupid);
			rs = ps.executeQuery();
			while (rs.next()) {
				vlanId.add(rs.getString("i"));
			}
		} finally {
			try {
				if (rs != null) {
					rs.close();
				}
				if (conn != null) {
					conn.close();
				}
			} catch (Exception e) {
				LOG.WARN(NetDbServer.class, "Failure while closing DB connections!");
			}
		}
		return vlanId;
	}
	
	public static List<String> getSubnetId(String vlanId) throws Exception {
		Connection conn = null;
		PreparedStatement ps = null;
		ResultSet rs = null;
		List<String> subnetIds = new ArrayList<String>();
		try {
			conn = NetDbConnPool.getInstance().getConnection();
			ps = conn.prepareStatement("select i from subnets where vlans_id = ?");
			ps.setString(1, vlanId);
			rs = ps.executeQuery();
			while (rs.next()) {
				subnetIds.add(rs.getString("i"));
			}
		} finally {
			try {
				if (rs != null) {
					rs.close();
				}
				if (conn != null) {
					conn.close();
				}
			} catch (Exception e) {
				LOG.WARN(NetDbServer.class, "Failure while closing DB connection!");
			}
		}
		return subnetIds;
	}
	
	public static String getBubbleId(String deviceId) throws Exception {
		Connection conn = null;
		PreparedStatement ps = null;
		ResultSet rs = null;
		String bubbleId = null;
		try {
			conn = NetDbConnPool.getInstance().getConnection();
			ps = conn.prepareStatement("select bubbles_id from devices where i = ? ");
			ps.setString(1, deviceId);
			rs = ps.executeQuery();
			while (rs.next()) {
				bubbleId = rs.getString("bubbles_id");
			}
		} finally {
			try {
				if (rs != null) {
					rs.close();
				}
				if (conn != null) {
					conn.close();
				}
			} catch (Exception e) {
				LOG.WARN(NetDbServer.class, "Failure while closing DB connection!");
			}
		}
		return bubbleId;
	}
	
	public static String getPodId(String switchLabel) throws Exception {
		Connection conn = null;
		PreparedStatement ps = null;
		ResultSet rs = null;
		String podId = null;
		if (switchLabel.contains("-")) {
			String label = switchLabel.split("-")[0];
			try {
				conn = NetDbConnPool.getInstance().getConnection();
				ps = conn.prepareStatement("select i from pods where pod_name like ?");
				ps.setString(1, "%"+label+"%");
				rs = ps.executeQuery();
				while (rs.next()) {
					podId = rs.getString("i");
				}
			} finally {
				try {
					if (rs != null) {
						rs.close();
					}
					if (conn != null) {
						conn.close();
					}
				} catch (Exception e) {
					LOG.WARN(NetDbServer.class, "Failure while closing DB connection!");
				}
			}
		}
		return podId;
	}
	
	public static String getPhaseId(String switchLabel) throws Exception {
		Connection conn = null;
		PreparedStatement ps = null;
		ResultSet rs = null;
		String phaseId = null;
		if (switchLabel.contains("-")) {
			String label = switchLabel.split("-")[0];
			try {
				conn = NetDbConnPool.getInstance().getConnection();
				ps = conn.prepareStatement("select i from phases where phase_name like ?");
				ps.setString(1, "%"+label+"%");
				rs = ps.executeQuery();
				while (rs.next()) {
					phaseId = rs.getString("i");
				}
			} finally {
				try {
					if (rs != null) {
						rs.close();
					}
					if (conn != null) {
						conn.close();
					}
				} catch (Exception e) {
					LOG.WARN(NetDbServer.class, "Failure while closing DB connection!");
				}
			}
		}
		return phaseId;
	}
	
	public static Entity getSwitchDetails(Entity asset) throws Exception {
		StringBuilder query = new StringBuilder();
		Entity netdbentity = new Entity(Entity.NETDB_SERVICE, "Switches", asset.getName());
		String switchName = NOT_FOUND;
		String ip = NOT_FOUND;
		String bubble = NOT_FOUND;
		String bridgegroup = NOT_FOUND;
		List<String> vlan = new ArrayList<String>();
		List<String> subnet = new ArrayList<String>();
		String pod = NOT_FOUND;
		String module = NOT_FOUND;
		String portcount = NOT_FOUND;
		String phase = NOT_FOUND;
		String portnames = null;
		String serial = asset.get("serial");
		if (serial != null) {
			List<String> deviceIdList = NetDbServer.getDeviceIdFromChassis(serial);
			String deviceId = null;
			if (deviceIdList != null) {
				if (deviceIdList.size() > 1) {
					netdbentity.set("error", "Multiple deviceids found in NetDB: " + deviceIdList.toString());
					return netdbentity;
				} else {
					deviceId = deviceIdList.get(0);
					switchName = NetDbServer.getSwtichLabel(deviceId);
	
					EntityResult r = NetDbServer.networkDevice(deviceId);
					if (r != null && r.getTotalNum() > 0) {
						Entity rs = r.getFirst();
						ip = rs.getName();
					}
	
					String bridgegroupid = NetDbServer.getBridgeGroupIdFromDeviceID(deviceId);
					if (bridgegroupid != null) {
						EntityResult bgr = NetDbServer.bridgeGroup(bridgegroupid);
						if (bgr != null && bgr.getTotalNum() > 0) {
							bridgegroup = bgr.getFirst().getName();
						}
	
						Set<String> vlanidSet = NetDbServer.getVlanId(bridgegroupid);
						if (vlanidSet != null && vlanidSet.size() > 0) {
							for (String vlanid: vlanidSet) {
								EntityResult vlanr = NetDbServer.vlan(vlanid);
								if (vlanr != null && vlanr.getTotalNum() > 0) {
									vlan.add(vlanr.getFirst().getName());
								}
	
								List<String> subnetid = NetDbServer.getSubnetId(vlanid);
								for (String sid: subnetid) {
									EntityResult subnetr = NetDbServer.subnet(sid);
									if (subnetr != null && subnetr.getTotalNum() > 0) {
										subnet.add(getCIDR(subnetr.getFirst().getName()));
									}
								}
							}
						}
					}
	
					if (switchName != null) {
						String podid = getPodId(switchName);
						if (podid != null) {
							EntityResult podr = NetDbServer.Pod(podid);
							if (podr != null && podr.getTotalNum() > 0) {
								pod = podr.getFirst().getName();
							}
						}
	
						String phaseid = getPhaseId(switchName);
						if (phaseid != null) {
							EntityResult phaser = NetDbServer.Phase(phaseid);
							if (phaser != null && phaser.getTotalNum() > 0) {
								phase = phaser.getFirst().getName();
							}
						}
					}
	
					String bubbleid = NetDbServer.getBubbleId(deviceId);
					if (bubbleid != null) {
						EntityResult bubbler = NetDbServer.Bubble(bubbleid);
						if (bubbler != null && bubbler.getTotalNum() > 0) {
							bubble = bubbler.getFirst().getName();
						}
					}
	
					List<String> interfaceids = NetDbServer.getInterfaceIds(deviceId);
					if (interfaceids != null && interfaceids.size() > 0) {
						Set<String> portnamelist = new HashSet<String> ();
						for (String interfaceid: interfaceids) {
							EntityResult portr = NetDbServer.networkPort(interfaceid);
							if (portr != null && portr.getTotalNum() > 0) {
								portnamelist.add(portr.getFirst().getName().replaceAll("[^0-9/:.]", ""));
							}
						}
						portnames = portnamelist.toString();
						portcount = Integer.toString(portnamelist.size());
					}
				}
			}

			String moduleid = getModuleId(serial);
			if (moduleid != null) {
				EntityResult moduler = NetDbServer.Module(moduleid);
				if (moduler != null && moduler.getTotalNum() > 0) {
					module = moduler.getFirst().getName();
				}
			}
		}

		netdbentity.set(StateConstants.IP, ip);
		netdbentity.set(StateConstants.BUBBLE, bubble);
		netdbentity.set("bridgegroup", bridgegroup);
		if (vlan != null && vlan.size() > 0) {
			Collections.sort(vlan);
			netdbentity.set("vlan", vlan.toString());
		} else {
			netdbentity.set("vlan", NOT_FOUND);
		}
		netdbentity.set("query", query.toString());
		if (subnet != null && subnet.size() > 0) {
			Collections.sort(subnet);
			netdbentity.set("subnet", subnet.toString());
		} else {
			netdbentity.set("subnet", NOT_FOUND);
		}
		//netdbentity.set("pod", pod);
		//netdbentity.set("module", module);
		//netdbentity.set("phase", phase);
		netdbentity.set("portcount", portcount);
		//netdbentity.set("portnames", portnames);
		return netdbentity;
	}
    
    public static List<String> getInterfacesIds(String deviceId) throws Exception {
    	Connection conn = null;
    	PreparedStatement ps = null;
    	ResultSet rs = null;
    	List<String> interfaceIds = new ArrayList<String>();
    	try {
    		conn = NetDbConnPool.getInstance().getConnection();
    		ps = conn.prepareStatement("select i from interfaces where devices_id=?");
    		ps.setString(1, deviceId);
    		rs = ps.executeQuery();
    		while (rs.next()) {
    			interfaceIds.add(rs.getString("i"));
    		}
    	} finally {
    		try {
    			if (rs != null) {
    				rs.close();
    			}
    			if (conn != null) {
    				conn.close();
    			}
    		} catch (Exception e) {
    			LOG.WARN(NetDbServer.class, "Failure while closing DB connection!");
    		}
    	}
    	return interfaceIds;
    }
    
    public static String getModuleId(String serial) throws Exception {
    	Connection conn = null;
    	PreparedStatement ps = null;
    	ResultSet rs = null;
    	String moduleId = null;
    	try {
    		conn = NetDbConnPool.getInstance().getConnection();
    		ps = conn.prepareStatement("select i from modules where serial = ?");
    		ps.setString(1, serial);
    		rs = ps.executeQuery();
    		while (rs.next()) {
    			moduleId = rs.getString("i");
    		}
    	} finally {
    		try {
    			if (rs != null) {
    				rs.close();
    			}
    			if (conn != null) {
    				conn.close();
    			}
    		} catch (Exception e) {
    			LOG.WARN(NetDbServer.class, "Failure while closing DB connection!");
    		}
    	}
    	return moduleId;
    }
    
    public static String getCIDR(String subnet) {
    	try {
    		String[] ipmask = subnet.split("\\:");
    		String ipaddress = ipmask[0];
	    	String subnetmask = ipmask[1].replace(":", "");
    		SubnetUtils utils = new SubnetUtils(ipaddress, subnetmask);
    		return utils.getInfo().getCidrSignature();
    	} catch (Exception e) {
    		LOG.ERROR(NetDbServer.class, "Failure converting subnet to CIDR");
    	}
	    return subnet;
    }
    
    public static List<String> getVlanFromDeviceID(String deviceId) throws Exception {
    	Connection conn = null;
    	PreparedStatement ps = null;
    	ResultSet rs = null;
    	List<String> vlanIds = new ArrayList<String>();
    	try {
    		conn = NetDbConnPool.getInstance().getConnection();
    		ps = conn.prepareStatement("select i from vlans where bg_id in (select bg_id from map_dev_bg where devices_id in (?))");
    		ps.setString(1, deviceId);
    		rs = ps.executeQuery();
    		while (rs.next()) {
    			vlanIds.add(rs.getString("i"));
    		}
    	} finally {
    		try {
    			if (rs != null) {
    				rs.close();
    			} 
    			if (conn != null) {
    				conn.close();
    			}
    		} catch (Exception e) {
    			LOG.WARN(NetDbServer.class, "Failure closing DB Connection!");
    		}
    	}
    	return vlanIds;
    }
    
    public static String getBridgeGroupIdFromDeviceID(String deviceId) throws Exception {
    	Connection conn = null;
    	PreparedStatement ps = null;
    	ResultSet rs = null;
    	String bridgegroupid = null;
    	try {
    		conn = NetDbConnPool.getInstance().getConnection();
    		ps = conn.prepareStatement("select bg_id from map_dev_bg where devices_id in (?)");
    		ps.setString(1, deviceId);
    		rs = ps.executeQuery();
    		while (rs.next()) {
    			bridgegroupid = rs.getString("bg_id");
    		}
    	} finally {
    		try {
    			if (rs != null) {
    				rs.close();
    			}
    			if (conn != null) {
    				conn.close();
    			}
    		} catch (Exception e) {
    			LOG.WARN(NetDbServer.class, "Failure closing DB Connection!");
    		}
    	}
    	return bridgegroupid;
    }
    
    public static Map<String, List<String>> getPortVlanMapping(List<String> portlist) {
    	Connection conn = null;
    	PreparedStatement ps = null;
    	ResultSet rs = null;
		Map<String, List<String>> portVlanMapping = new HashMap<String, List<String>>();
		if (portlist == null) {
			return null;
		}
    	try {
    		conn = NetDbConnPool.getInstance().getConnection();
    		StringBuilder qry = new StringBuilder();
    		qry.append("select vlans_id, interfaces_id from map_vlans_interfaces where interfaces_id in (");
    		for (String port : portlist) {
    			qry.append("'").append(port).append("',");
    		}
    		String qryString = qry.substring(0, qry.length()-1) + ");";
    		ps = conn.prepareStatement(qryString);
    		rs = ps.executeQuery();
    		while (rs.next()) {
    			String port = rs.getString("interfaces_id");
    			String vlan = rs.getString("vlans_id");
    			List<String> vlanList = null;
    			if (portVlanMapping.containsKey(port)) {
    				vlanList = portVlanMapping.get(port);
    				vlanList.add(vlan);
    			} else {
    				vlanList = new ArrayList<String>();
    				vlanList.add(vlan);
    			}
				portVlanMapping.put(port,vlanList);

    		}
    	} catch (Exception e) {
    		LOG.ERROR(NetDbServer.class, "failed to get vlans for ports: "+portlist.toString());
    	}finally {
    		try {
    			if (rs != null) {
    				rs.close();
    			}
    			if (conn != null) {
    				conn.close();
    			}
    		} catch (Exception e) {
    			LOG.WARN(NetDbServer.class, "Failure closing DB Connection!");
    		}
    	}
    	return portVlanMapping;
    }
}
