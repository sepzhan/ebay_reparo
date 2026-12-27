package com.ebay.cloud.reparo.jobs.bmmaintenance;

import java.sql.Timestamp;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;

import com.ebay.cloud.reparo.util.IdParserUtil;
import org.apache.commons.lang.StringUtils;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.DBAccess;
import com.ebay.cloud.reparo.util.LOG;

public class MafDao {
    private static Integer parseId(String id, String name) {
        return IdParserUtil.parsePositiveInt(id, name);
    }

	public static Entity getTasks(String mid) throws Exception {
		String findSql="select * from reparo_maf_maintenance_types where id=?";
		try {
			LOG.INFO(MafDao.class, "Fetching maintenance task details from DB");
			return DBAccess.query(rs -> {
				Entity tc = null;
				while (rs.next()) {
					tc = new Entity(Entity.MAF_SERVICE, "dbrecord", rs.getString("name"));
					tc.set("tasks", rs.getString("tasks"));
					tc.set("command", rs.getString("command"));
					tc.set("crcategory", rs.getString("cr_category"));
					tc.set("crtype", rs.getString("cr_type"));
					tc.set("crsubtype", rs.getString("cr_subtype"));
		        }
				return tc;
			}, findSql, parseId(mid, "mid"));
			
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying maintenance details from DB: "+e.getMessage());
			throw e;
		}
	}
	
	public static HashMap<String, Entity> getMaintTypes() throws Exception {
		String findSql="select id, name, description, tasks from reparo_maf_maintenance_types";
		try {
			LOG.INFO(MafDao.class, "Fetching maintenance types from DB");
			return DBAccess.query(rs -> {
				HashMap<String, Entity> hm = new HashMap<String, Entity>();
				while (rs.next()) {
					Entity tc = new Entity(Entity.MAF_SERVICE, "dbrecord", rs.getString("name"));
					tc.set("description", rs.getString("description"));
					tc.set("tasks", rs.getString("tasks"));
					hm.put(rs.getString("id"), tc);
		        }
				return hm;
			}, findSql);
			
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying maintenance types from DB: "+e.getMessage());
			throw e;
		}
	}
	
	public static Entity getNodeDetails(String target) throws Exception {
		String findSql = null;
		if (target.startsWith("ASSET")) {
			findSql = "select az,type,reserved_resource from reparo_maf_nodes where assetid=? and enabled=?";
		} else {
			findSql = "select az,type,reserved_resource from reparo_maf_nodes where fqdn=? and enabled=?";
		}
		try {
			LOG.INFO(MafDao.class, "Fetching node details from DB");
			return DBAccess.query(rs -> {
				Entity tc = null;
				while (rs.next()) {
					tc = new Entity(Entity.MAF_SERVICE, "dbrecord", target);
					tc.set("az", rs.getString("az"));
					tc.set("type", rs.getString("type"));
					tc.set("rr", rs.getString("reserved_resource"));
				}
				return tc;
			}, findSql, target, "1");
			
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying node details from DB: "+e.getMessage());
			throw e;
		}
	}
	
	public static List<Entity> getVmDetails(String az, String host) throws Exception {
		String findSql="select hostname, ip, vpc, vm_state, rule_type, rule_attribute, rule_value, project_name from reparo_maintenance_" + az + "_instances where host = ?";
		try {
			return DBAccess.query(rs -> {
				List<Entity> vms = new ArrayList<Entity>();
				while (rs.next()) {
					Entity vm = new Entity(Entity.MAF_SERVICE, "dbrecord", rs.getString("hostname"));
					vm.set("fqdn", rs.getString("hostname"));
					vm.set("ip", rs.getString("ip"));
					vm.set("vpc", rs.getString("vpc"));
					vm.set("status", rs.getString("vm_state"));
					vm.set("type", rs.getString("rule_type"));
					vm.set("attribute", rs.getString("rule_attribute"));
					vm.set("pool", rs.getString("rule_value"));
					vm.set("pname", rs.getString("project_name"));
					vm.set("az", az);
					vms.add(vm);
		        }
				return vms;
			}, findSql, host);
			
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying vm details from DB: "+e.getMessage());
			throw e;
		}
	}
	
	public static List<Entity> getUnhealthyPoolVmDetails(String az, String host, String pool) throws Exception {
		String findSql="select hostname, ip from reparo_maintenance_" + az + "_instances where host = ? and rule_value = ?";
		try {
			return DBAccess.query(rs -> {
				List<Entity> vms = new ArrayList<Entity>();
				while (rs.next()) {
					Entity vm = new Entity(Entity.MAF_SERVICE, "dbrecord", rs.getString("hostname"));
					vm.set("vmfqdn", rs.getString("hostname"));
					vm.set("ip", rs.getString("ip"));
					vm.set("hvfqdn", host);
					vms.add(vm);
		        }
				return vms;
			}, findSql, host, pool);
			
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying vm details from DB: "+e.getMessage());
			throw e;
		}
	}
	
	public static String getProjectMembers(String project) throws Exception {
		String findSql="select members from reparo_maf_project2users where project_name=?";
		try {
			return DBAccess.query(rs -> rs.next() ? rs.getString("members") : null, findSql, project);
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying project members: "+e.getMessage());
			//throw e;
		}
		return null;
	}
	
	public static Entity getMaintenanceType(String target) throws Exception {
		String str = null;
		if (target.startsWith("ASSET")) {
			str = "n.assetid";
		} else {
			str = "n.fqdn";
		}
		String findSql = "SELECT n.maintenance_type_id, p.command FROM reparo_maf_nodes n LEFT JOIN reparo_maf_schedule s on n.schedule_id=s.id "
				+ "LEFT JOIN reparo_maf_jobs j on s.job_id=j.id LEFT JOIN reparo_maf_profiles p on j.profile_id=p.id where " + str + "=? and n.enabled=?";
		try {
			LOG.INFO(MafDao.class, "Fetching maint type from DB");
			return DBAccess.query(rs -> {
				Entity tc = null;
				while (rs.next()) {
					tc = new Entity(Entity.MAF_SERVICE, "dbrecord", target);
					tc.set("maint_id", rs.getString("maintenance_type_id"));
					tc.set("cmnd", rs.getString("command"));
				}
				return tc;
			}, findSql, target, "1");

		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying maint type from DB: "+e.getMessage());
			throw e;
		}
	}
	
	public static void updateVmStatus(String hvfqdn, String status) throws Exception {
		String updateSql="update reparo_maf_vm_details set status=? where hv_fqdn=?";
		try {
			int rowsUpdated = DBAccess.update(updateSql, status, hvfqdn);
			if (rowsUpdated <= 0) {
				throw new Exception("Failure updating status in DB: no rows updated for hv_fqdn=" + hvfqdn);
			}
			
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure updating status in DB: "+e.getMessage());
			//throw e;
		}
	}
	
	public static boolean vmExists(String vmip) throws Exception {
		String findSql="select * from reparo_maf_vm_details where vm_ip=?";
		try {
			Boolean exists = DBAccess.query(rs -> rs.next(), findSql, vmip);
			return Boolean.TRUE.equals(exists);
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying vm: "+e.getMessage());
			//throw e;
		}
		return false;
	}
	
	public static void addVM(String vmfqdn, String vmip, String uuid, String az, String hvfqdn, String adminStatus, String novaStatus, 
			String pingStatus) throws Exception {
		String insertSql="insert into reparo_maf_vm_details(vm_fqdn,vm_ip,uuid,az,hv_fqdn,admin_status," +
				"nova_status,ping_status,app_service,lock_status,lock_id,lb,pool_member_status,nugget,status) "+
				"values(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)";
		
		try {
			int rowsUpdated = DBAccess.update(insertSql,
					vmfqdn,
					vmip,
					uuid,
					az,
					hvfqdn,
					adminStatus,
					novaStatus,
					pingStatus,
					null,
					null,
					null,
					null,
					null,
					null,
					null);
			if (rowsUpdated <= 0) {
				throw new Exception("Failure to insert vm. no rows inserted for vm_ip=" + vmip);
			}
			
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure to insert vm."+e.getMessage());
			//throw e;
		}
	}

	public static void deleteJob(String id) throws Exception {
		String insertSql="delete from reparo_maf_jobs where id=?";
		
		try {
			int rowsUpdated = DBAccess.update(insertSql, parseId(id, "id"));
			if (rowsUpdated <= 0) {
				throw new Exception("Failure deleting job. no rows deleted for id=" + id);
			}
			
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure deleting job."+e.getMessage());
			//throw e;
		}
	}
	
	public static void deleteProfile(String id) throws Exception {
		String insertSql="delete from reparo_maf_profiles where id=?";
		
		try {
			int rowsUpdated = DBAccess.update(insertSql, parseId(id, "id"));
			if (rowsUpdated <= 0) {
				throw new Exception("Failure deleting profile. no rows deleted for id=" + id);
			}
			
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure deleting profile."+e.getMessage());
			//throw e;
		}
	}
	
	public static void deleteVM(String vmip) throws Exception {
		String insertSql="delete from reparo_maf_vm_details where vm_ip=?";
		
		try {
			int rowsUpdated = DBAccess.update(insertSql, vmip);
			if (rowsUpdated <= 0) {
				throw new Exception("Failure to delete vm. no rows deleted for vm_ip=" + vmip);
			}
			
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure to delete vm."+e.getMessage());
			//throw e;
		}
	}
	
	public static void updateNugget(String vmip, String nugget) throws Exception {
		String updateSql="update reparo_maf_vm_details set nugget=? where vm_ip=?";
		try {
			int rowsUpdated = DBAccess.update(updateSql, nugget, vmip);
			if (rowsUpdated <= 0) {
				throw new Exception("Failure updating nugget info in DB: no rows updated for vm_ip=" + vmip);
			}
			
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure updating nugget info in DB: "+e.getMessage());
			//throw e;
		}
	}
	
	public static void updateAppLockStatus(String vmip, String appService, String status, String lockid) throws Exception {
		String updateSql="update reparo_maf_vm_details set app_service=?, lock_status=?, lock_id=? where vm_ip=?";
		try {
			int rowsUpdated = DBAccess.update(updateSql, appService, status, lockid, vmip);
			if (rowsUpdated <= 0) {
				throw new Exception("Failure updating status in DB: no rows updated for vm_ip=" + vmip);
			}
			
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure updating status in DB: "+e.getMessage());
			//throw e;
		}
	}
	
	public static List<String> getFqdnPerApp(String nugget, String status) throws Exception {
		LOG.INFO(MafDao.class, "Fetching all the fqdns per app");
		String findSql="select vm_fqdn from reparo_maf_vm_details where nugget = ? and status=?";
		try {
			return DBAccess.query(rs -> {
				List<String> fqdnList = new ArrayList<String>();
				while (rs.next()) {
					String fqdn = rs.getString("vm_fqdn");
					fqdnList.add(fqdn);
		        }
				return fqdnList;
			}, findSql, nugget, status);
			
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying fqdns per app from DB: "+e.getMessage());
			throw e;
		}
	}
	
	public static String getLockid(String appService, String status) throws Exception {
		String findSql="select lock_id from reparo_maf_vm_details where app_service=? and lock_status=?";
		try {
			return DBAccess.query(rs -> rs.next() ? rs.getString("lock_id") : null, findSql, appService, status);
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying vm: "+e.getMessage());
			//throw e;
		}
		return null;
	}
	
	public static int LockedCount(String appService, String lockid, String status) throws Exception {
		String findSql="select count(*) from reparo_maf_vm_details where app_service=? and lock_id=? and lock_status=?";
		int count = 0;
		try {
			Integer countResult = DBAccess.query(rs -> rs.next() ? rs.getInt(1) : 0, findSql, appService, lockid, status);
			if (countResult != null) {
				count = countResult.intValue();
			}
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying vm: "+e.getMessage());
			//throw e;
		}
		return count;
	}
	
	public static void updateLbStatus(String vmip, String poolServices) throws Exception {
		String updateSql="update reparo_maf_vm_details set pool_member_status=? where vm_ip=?";
		try {
			int rowsUpdated = DBAccess.update(updateSql, poolServices, vmip);
			if (rowsUpdated <= 0) {
				throw new Exception("Failure updating status in DB: no rows updated for vm_ip=" + vmip);
			}
			
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure updating status in DB: "+e.getMessage());
			//throw e;
		}
	}
	
	public static Entity getLbStatus(String vmip) throws Exception {
		String findSql="select pool_member_status from reparo_maf_vm_details where vm_ip = ?";
		try {
			return DBAccess.query(rs -> {
				Entity lbms = null;
				while (rs.next()) {
					lbms = new Entity(Entity.MAF_SERVICE, "dbrecord", vmip);
					lbms.set("pslist", rs.getString("pool_member_status"));
		        }
				return lbms;
			}, findSql, vmip);
			
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying lb details from DB: "+e.getMessage());
			throw e;
		}
	}
	
	public static void updateRecomStatus(String asset) throws Exception {
		String updateSql = "update reparo_maf_nodes set recom_status=?, date_modified=? where assetid=? and date_modified > now() - interval 20 minute";
		
		Calendar c = Calendar.getInstance();
		Date modifiedDate = c.getTime();
		try {
			int rowsUpdated = DBAccess.update(updateSql, "success", new java.sql.Timestamp(modifiedDate.getTime()), asset);
			if (rowsUpdated <= 0) {
				throw new Exception("Failure updating recom status in DB: no rows updated for asset=" + asset);
			}
			
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure updating recom status in DB: "+e.getMessage());
			//throw e;
		}
	}
	
	public static void updateRecomStatusOfOrphaned(String asset) throws Exception {
		String updateSql = "update reparo_maf_nodes set recom_status=?, date_modified=? where assetid=? and enabled=? and recom_status is null";
		
		Calendar c = Calendar.getInstance();
		Date modifiedDate = c.getTime();
		try {
			int rowsUpdated = DBAccess.update(updateSql, "success", new java.sql.Timestamp(modifiedDate.getTime()), asset, "0");
			if (rowsUpdated <= 0) {
				throw new Exception("Failure updating recom status in DB: no orphan rows updated for asset=" + asset);
			}
			
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure updating recom status in DB: "+e.getMessage());
			//throw e;
		}
	}
	
	public static void updateNodeStatus(String fqdn, String status, String jobid) throws Exception {
		String updateSql=null;
		String str = null;
		if (fqdn.startsWith("ASSET")) {
			str = "assetid";
		} else {
			str = "fqdn";
		}
		if(StringUtils.equals(status, "inprogress")) {
			updateSql = "update reparo_maf_nodes set status=?, start_time=?, date_modified=?, reparo_job_id=? where "+ str +"=? and enabled=?";
		} else if (StringUtils.equals(status, "completed") || StringUtils.equals(status, "failed") 
				|| StringUtils.equals(status, "paused")) {
			updateSql = "update reparo_maf_nodes set status=?, end_time=?, date_modified=?, reparo_job_id=? where "+ str +"=? and enabled=?";
		}
		
		Calendar c = Calendar.getInstance();
		Date modifiedDate = c.getTime();
		try {
			int rowsUpdated = DBAccess.update(updateSql,
					status,
					new java.sql.Timestamp(modifiedDate.getTime()),
					new java.sql.Timestamp(modifiedDate.getTime()),
					jobid,
					fqdn,
					"1");
			if (rowsUpdated <= 0) {
				throw new Exception("Failure updating status in DB: no rows updated for target=" + fqdn);
			}
			
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure updating status in DB: "+e.getMessage());
			//throw e;
		}
	}
	
	public static void resumeNodeStatus(String fqdn, String status) throws Exception {
		String str = null;
		if (fqdn.startsWith("ASSET")) {
			str = "assetid";
		} else {
			str = "fqdn";
		}
		String updateSql = "update reparo_maf_nodes set status=?, date_modified=? where "+ str +"=? and enabled=?";
		
		Calendar c = Calendar.getInstance();
		Date modifiedDate = c.getTime();
		try {
			int rowsUpdated = DBAccess.update(updateSql, status, new java.sql.Timestamp(modifiedDate.getTime()), fqdn, "1");
			if (rowsUpdated <= 0) {
				throw new Exception("Failure updating status in DB: no rows updated for target=" + fqdn);
			}
			
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure updating status in DB: "+e.getMessage());
			//throw e;
		}
	}
	
	public static void rescheduleNode(String fqdn, String status, String jobid, String reason) throws Exception {
		String str = null;
		if (fqdn.startsWith("ASSET")) {
			str = "assetid";
		} else {
			str = "fqdn";
		}
		String updateSql="update reparo_maf_nodes set status=?, end_time=?, date_modified=?, reparo_job_id=?, enabled=?, reschedule_reason=? where "+str+"=? and enabled=?";
		Calendar c = Calendar.getInstance();
		Date modifiedDate = c.getTime();
		try {
			int rowsUpdated = DBAccess.update(updateSql,
					status,
					new java.sql.Timestamp(modifiedDate.getTime()),
					new java.sql.Timestamp(modifiedDate.getTime()),
					jobid,
					"0",
					reason,
					fqdn,
					"1");
			if (rowsUpdated <= 0) {
				throw new Exception("Failure updating status in DB: no rows updated for target=" + fqdn);
			}
			
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure updating status in DB: "+e.getMessage());
			//throw e;
		}
	}
	
	public static String getStatus(String fqdn) throws Exception {
		String str = null;
		if (fqdn.startsWith("ASSET")) {
			str = "assetid";
		} else {
			str = "fqdn";
		}
		String findSql="select status from reparo_maf_nodes where "+str+"=? and enabled=?";
		try {
			return DBAccess.query(rs -> rs.next() ? rs.getString("status") : null, findSql, fqdn, "1");
			
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying status from DB: "+e.getMessage());
			throw e;
		}
	}
	
	public static void disableNode(String fqdn, String status) throws Exception {
		String str = null;
		if (fqdn.startsWith("ASSET")) {
			str = "assetid";
		} else {
			str = "fqdn";
		}
		String updateSql="update reparo_maf_nodes set enabled=? where "+str+"=? and status=? and enabled=?";
		try {
			int rowsUpdated = DBAccess.update(updateSql, "0", fqdn, status, "1");
			if (rowsUpdated <= 0) {
				throw new Exception("Failure disabling node in DB: no rows updated for target=" + fqdn);
			}
			
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure disabling node in DB: "+e.getMessage());
			//throw e;
		}
	}
	
	public static String getDisableStatus(String hvfqdn) throws Exception {
		String findSql="select nova_disable_status from reparo_maf_nodes where fqdn = ? and enabled=?";
		try {
			return DBAccess.query(rs -> rs.next() ? rs.getString("nova_disable_status") : null, findSql, hvfqdn, "1");
			
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying nova_disable_status from DB: "+e.getMessage());
			throw e;
		}
	}
	
	public static void recordHwdiagFailure(String asset, String jobid, String msg) throws Exception {
		String insertSql="insert into reparo_hwdiag_failures(asset_id, job_id, failure_msg, date_created) values(?,?,?,?)";
		
		Calendar c = Calendar.getInstance();
		Date modifiedDate = c.getTime();
		try {
			int rowsUpdated = DBAccess.update(insertSql, asset, jobid, msg, new java.sql.Timestamp(modifiedDate.getTime()));
			if (rowsUpdated <= 0) {
				throw new Exception("Failure adding hwdiag failure. no rows inserted for asset=" + asset);
			}
			
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure adding hwdiag failure."+e.getMessage());
			//throw e;
		}
	}
	
	public static String getAz(String hvfqdn) throws Exception {
		String findSql="select az from reparo_maf_nodes where fqdn = ? and enabled=?";
		try {
			return DBAccess.query(rs -> rs.next() ? rs.getString("az") : null, findSql, hvfqdn, "1");
			
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying az from DB: "+e.getMessage());
			throw e;
		}
	}
	
	public static void updateDisableStatus(String fqdn, String status) throws Exception {
		String updateSql="update reparo_maf_nodes set nova_disable_status=?, date_modified=? where fqdn=? and enabled=?";
		Calendar c = Calendar.getInstance();
		Date modifiedDate = c.getTime();
		try {
			int rowsUpdated = DBAccess.update(updateSql, status, new java.sql.Timestamp(modifiedDate.getTime()), fqdn, "1");
			if (rowsUpdated <= 0) {
				throw new Exception("Failure updating disable_status in DB: no rows updated for fqdn=" + fqdn);
			}
			
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure updating disable_status in DB: "+e.getMessage());
			//throw e;
		}
	}
	
	public static String getNodeId(String fqdn) throws Exception {
		String findSql="select id from reparo_maf_nodes where fqdn=? and enabled=?";
		try {
			return DBAccess.query(rs -> rs.next() ? rs.getString("id") : null, findSql, fqdn, "1");
			
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying node id from DB: "+e.getMessage());
			throw e;
		}
	}
	
	public static boolean existsInDB(String fqdn) throws Exception {
		String findSql = null;
		if (fqdn.startsWith("ASSET")) {
			findSql = "select * from reparo_maf_nodes where assetid=? and enabled=?";
		} else {
			findSql = "select * from reparo_maf_nodes where fqdn=? and enabled=?";
		}
		try {
			Boolean exists = DBAccess.query(rs -> rs.next(), findSql, fqdn, "1");
			return Boolean.TRUE.equals(exists);
		} catch (Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying host from DB: " + e.getMessage());
			throw e;
		}
	}
	
	public static void updateAssetBreakfix(String fqdn, String ticket) throws Exception {
		String str = null;
		if (fqdn.startsWith("ASSET")) {
			str = "assetid";
		} else {
			str = "fqdn";
		}
		String updateSql="update reparo_maf_nodes set breakfix=?, breakfix_status=?, date_modified=? where "+str+"=? and enabled=?";
		Calendar c = Calendar.getInstance();
		Date modifiedDate = c.getTime();
		try {
			int rowsUpdated = DBAccess.update(updateSql, ticket, "parts_ready", new java.sql.Timestamp(modifiedDate.getTime()), fqdn, "1");
			if (rowsUpdated <= 0) {
				throw new Exception("Failure updating breakfix details in DB: no rows updated for target=" + fqdn);
			}
			
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure updating breakfix details in DB: "+e.getMessage());
			//throw e;
		}
	}
	
	public static void updateAssetTessJira(String fqdn, String ticket) throws Exception {
		String str = null;
		if (fqdn.startsWith("ASSET")) {
			str = "assetid";
		} else {
			str = "fqdn";
		}
		String updateSql="update reparo_maf_nodes set tess_jira=?, date_modified=? where "+str+"=? and enabled=?";
		Calendar c = Calendar.getInstance();
		Date modifiedDate = c.getTime();
		try {
			int rowsUpdated = DBAccess.update(updateSql, ticket, new java.sql.Timestamp(modifiedDate.getTime()), fqdn, "1");
			if (rowsUpdated <= 0) {
				throw new Exception("Failure updating tess jira details in DB: no rows updated for target=" + fqdn);
			}
			
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure updating tess jira details in DB: "+e.getMessage());
			//throw e;
		}
	}
	
	public static void updateAsset(String assetid, String fqdn, String cType, String maintId) throws Exception {
		String updateSql="update reparo_maf_nodes set fqdn=?, type=?, maintenance_type_id=?, date_modified=? where assetid=? and enabled=?";
		Calendar c = Calendar.getInstance();
		Date modifiedDate = c.getTime();
		try {
			int rowsUpdated = DBAccess.update(updateSql, fqdn, cType, parseId(maintId, "maintenance type id"), new java.sql.Timestamp(modifiedDate.getTime()), assetid, "1");
			if (rowsUpdated <= 0) {
				throw new Exception("Failure updating asset details in DB: no rows updated for assetid=" + assetid);
			}
			
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure updating asset details in DB: "+e.getMessage());
			//throw e;
		}
	}
	
	public static void addAsset(String sid, String asset, String fqdn, String az, String type, String rr, String ticket, String ticketStatus, String maintid, String tessjira) throws Exception {
		String insertSql="insert into reparo_maf_nodes(schedule_id, assetid, fqdn, date_created, az, type, reserved_resource, enabled, breakfix, breakfix_status, maintenance_type_id, tess_jira) values(?,?,?,?,?,?,?,?,?,?,?,?)";
		
		Calendar c = Calendar.getInstance();
		Date modifiedDate = c.getTime();
		try {
			int rowsUpdated = DBAccess.update(insertSql,
					parseId(sid, "sid"),
					asset,
					fqdn,
					new java.sql.Timestamp(modifiedDate.getTime()),
					az,
					type,
					rr,
					"1",
					ticket,
					ticketStatus,
					parseId(maintid, "maintenance type id"),
					tessjira);
			if (rowsUpdated <= 0) {
				throw new Exception("Failure adding asset. no rows inserted for asset=" + asset);
			}
			
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure adding asset."+e.getMessage());
			//throw e;
		}
	}
	
	public static String hostsReadyWithParts(String ctype) throws Exception {
		List<String> hostlist = new ArrayList<String>();
		String findSql = "select assetid from reparo_maf_nodes where type=? and enabled=? and breakfix_status=? and schedule_id is null";
		try {
			hostlist = DBAccess.query(rs -> {
				List<String> results = new ArrayList<String>();
				while (rs.next()) {
					String fqdn = rs.getString("assetid");
					results.add(fqdn);
				}
				return results;
			}, findSql, ctype, "1", "parts_ready");
			if(hostlist.size() > 0) {
				String str = hostlist.toString();
				return str.substring(1, str.length()-1);
			}
			return null;

		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying all scheduled hosts from DB: "+e.getMessage());
			throw e;
		}
	}
	
	public static String createProfile(String maintid, String cmnd, String name, String source, String cms, String hosts, String ctype, String user) throws Exception {
		String insertSql="insert into reparo_maf_profiles(maintenance_type_id,command,name,input_source,cms_query,host_list,asset_type,date_created,created_by) values(?,?,?,?,?,?,?,?,?)";
		
		Calendar c = Calendar.getInstance();
		Date modifiedDate = c.getTime();
		try {
			Number key = DBAccess.insertAndReturnGeneratedKey(insertSql,
					parseId(maintid, "maintenance type id"),
					cmnd,
					name,
					source,
					cms,
					hosts,
					ctype,
					new java.sql.Timestamp(modifiedDate.getTime()),
					user);
			return key == null ? null : String.valueOf(key.longValue());
			
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failed to create a profile. "+e.getMessage());
			//throw e;
		}
		return null;
	}
	
	public static String createJob(String profileid, String name, String description, String user, String pools, String shutdownOption, 
			String decomType, String refcr, String drainType, String healthcheckOption) throws Exception {
		String insertSql="insert into reparo_maf_jobs(profile_id,name,description,date_created,created_by,skip_pools,shutdown_option,"
				+ "decom_type,ref_cr,drain_type,healthcheck_option) values(?,?,?,?,?,?,?,?,?,?,?)";
		
		Calendar c = Calendar.getInstance();
		Date modifiedDate = c.getTime();
		try {
			Number key = DBAccess.insertAndReturnGeneratedKey(insertSql,
					parseId(profileid, "profile id"),
					name,
					description,
					new java.sql.Timestamp(modifiedDate.getTime()),
					user,
					pools,
					shutdownOption,
					decomType,
					refcr,
					drainType,
					healthcheckOption);
			return key == null ? null : String.valueOf(key.longValue());
			
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure creating job."+e.getMessage());
			//throw e;
		}
		return null;
	}
	
	public static void logMafScheduleEmail(String jobid, String subject, String maintType, String target,
			String assets, String vms, String pools, String start, String end, String to, String contact) throws Exception {
		String insertSql="insert into reparo_maf_emails(job_id,subject,maint_type,date_created,target,assets,vms_pods,"
				+ "pools_namespaces,start,end,email_to,contact) values(?,?,?,?,?,?,?,?,?,?,?,?)";
		
		Calendar c = Calendar.getInstance();
		Date modifiedDate = c.getTime();
		try {
			int rowsUpdated = DBAccess.update(insertSql,
					parseId(jobid, "job id"),
					subject,
					maintType,
					new java.sql.Timestamp(modifiedDate.getTime()),
					target,
					assets,
					vms,
					pools,
					start,
					end,
					to,
					contact);
			if (rowsUpdated <= 0) {
				throw new Exception("Failure storing email log. no rows inserted for job_id=" + jobid);
			}
			
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure storing email log."+e.getMessage());
			//throw e;
		}
	}
	
	public static void createSchedule(String jobid, Timestamp start, int duration, String status) throws Exception {
		String insertSql="insert into reparo_maf_schedule(job_id,schedule_start,schedule_duration_min,status,date_modified) values(?,?,?,?,?)";
		
		Calendar c = Calendar.getInstance();
		Date modifiedDate = c.getTime();
		try {
			int rowsUpdated = DBAccess.update(insertSql,
					parseId(jobid, "job id"),
					start,
					duration,
					status,
					new java.sql.Timestamp(modifiedDate.getTime()));
			if (rowsUpdated <= 0) {
				throw new Exception("Failure to create schedule. no rows inserted for job_id=" + jobid);
			}
			
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure to create schedule."+e.getMessage());
			//throw e;
		}
	}
	
	public static String getMaxScheduleId() throws Exception {
		String findSql = "select max(id) as id from reparo_maf_schedule;";
		try {
			String id = DBAccess.query(rs -> rs.next() ? Integer.toString(rs.getInt("id")) : null, findSql);
			LOG.INFO(MafDao.class, "getMaxScheduleId: " + id);
			return id;

		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying max id from schedule table: "+e.getMessage());
			throw e;
		}
	}
	
	public static boolean isHostInprogress(String host) throws Exception {
		String str = null;
		if (host.startsWith("ASSET")) {
			str = "assetid";
		} else {
			str = "fqdn";
		}
		String findSql="select * from reparo_maf_nodes where " + str+ "=? and enabled=? and (status is null or status in (?,?))";
		try {
			Boolean inprogress = DBAccess.query(rs -> rs.next(), findSql, host, "1", "inprogress", "paused");
			if (Boolean.TRUE.equals(inprogress)) {
				LOG.INFO(MafDao.class, "Found inprogress/paused state for: " + host);
				return true;
			}
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying host inprogress: "+e.getMessage());
			//throw e;
		}
		return false;
	}
	
	public static List<Entity> getHosts(String status, HashMap<String, Entity> maintDetails, String user, String jobid, String days) throws Exception {
		LOG.INFO(MafDao.class, "Fetching all hosts with status: " + status);
		String where = "";
		if (StringUtils.isNotBlank(user)) {
			if (PaasContext.getSetProperty("maf.dcts.accesslist").contains(user)) {
				where += " and j.created_by in (";
				HashSet<String> dctsUsers = PaasContext.getSetProperty("maf.dcts.accesslist");
				for(String duser : dctsUsers) {
					where += "'"+duser+"', ";
				}
				where += "'test')";
			} else if (PaasContext.getSetProperty("maf.irt.accesslist").contains(user)) {
				where += " and j.created_by in (";
				HashSet<String> irtUsers = PaasContext.getSetProperty("maf.irt.accesslist");
				for(String iuser : irtUsers) {
					where += "'"+iuser+"', ";
				}
				where += "'test')";
			} else {
				where += " and j.created_by="+"'"+user+"'";
			}
		}
		if (StringUtils.isNotBlank(jobid)) {
			where += " and j.id="+jobid;
		}
		if (StringUtils.isNotBlank(days) && !StringUtils.equalsIgnoreCase(days, "all")) {
			where += " and n.date_created >= now() - interval "+days+" day";
		}
		
		String findSql="select n.id, n.assetid, n.fqdn, n.reserved_resource, n.type, n.az, n.vpc, n.start_time, n.end_time, TIMESTAMPDIFF(MINUTE, n.start_time, n.end_time) "
				+ "as duration, s.cr, n.maintenance_type_id, n.reparo_job_id, n.status, n.breakfix, n.breakfix_status, n.reschedule_reason, s.job_id, j.created_by from reparo_maf_nodes n LEFT JOIN reparo_maf_schedule s " 
				+ "on n.schedule_id = s.id LEFT JOIN reparo_maf_jobs j on s.job_id=j.id LEFT JOIN reparo_maf_profiles p on j.profile_id=p.id where n.status = ?" + where;
		List<Entity> fqdnList = new ArrayList<Entity>();
		try {
			List<Entity> fqdnResult = DBAccess.query(rs -> {
				List<Entity> result = new ArrayList<Entity>();
				while (rs.next()) {
					try {
						Entity fqdn = new Entity(Entity.MAF_SERVICE, "dbrecord", rs.getString("assetid"));
						String start = "-";
						String end = "-";
						String maintType = "-";
						if (rs.getTimestamp("start_time") != null) {
							start = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date(rs.getTimestamp("start_time").getTime()));
						}
						if (rs.getTimestamp("end_time") != null) {
							end = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date(rs.getTimestamp("end_time").getTime()));
						}
						if (rs.getString("maintenance_type_id") != null) {
							maintType = maintDetails.get(rs.getString("maintenance_type_id")).getName();
						}
						fqdn.set("jobid", rs.getString("job_id"));
						fqdn.set("user", rs.getString("created_by"));
						fqdn.set("asset", rs.getString("assetid"));
						fqdn.set("host", StringUtils.isNotBlank(rs.getString("fqdn")) ? rs.getString("fqdn") : "-");
						fqdn.set("rr", rs.getString("reserved_resource"));
						fqdn.set("type", rs.getString("type"));
						fqdn.set("maintType", maintType);
						fqdn.set("az", StringUtils.isNotBlank(rs.getString("az")) ? rs.getString("az") : "-");
						fqdn.set("vpc", StringUtils.isNotBlank(rs.getString("vpc")) ? rs.getString("vpc") : "-");
						fqdn.set("start_time", start);
						fqdn.set("end_time", end);
						fqdn.set("duration", rs.getString("duration"));
						fqdn.set("cr", StringUtils.isNotBlank(rs.getString("cr")) ? rs.getString("cr") : "-");
						fqdn.set("reparojobid", rs.getString("reparo_job_id"));
						fqdn.set("status", rs.getString("status"));
						fqdn.set("breakfix", StringUtils.isNotBlank(rs.getString("breakfix")) ? rs.getString("breakfix") : "-");
						fqdn.set("breakfix_status", StringUtils.isNotBlank(rs.getString("breakfix_status")) ? rs.getString("breakfix_status") : "-");
						fqdn.set("reason", rs.getString("reschedule_reason"));
						result.add(fqdn);
					} catch(Exception e) {
						LOG.ERROR(MafDao.class, e, "Failure querying details of: " + rs.getString("assetid") + " from DB: "+e.getMessage());
						continue;
					}
				}
				return result;
			}, findSql, status);
			if (fqdnResult != null) {
				fqdnList = fqdnResult;
			}
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying assets with status: " + status + " from DB: "+e.getMessage());
			//throw e;
		}
		return fqdnList;
	}
	
        public static List<Entity> getScheduled(HashMap<String, Entity> maintDetails, String user, String jobid, String days) throws Exception {
		LOG.INFO(MafDao.class, "Fetching all scheduled assets");
		String where = "";
		if (StringUtils.isNotBlank(user)) {
			if (PaasContext.getSetProperty("maf.dcts.accesslist").contains(user)) {
				where += " and j.created_by in (";
				HashSet<String> dctsUsers = PaasContext.getSetProperty("maf.dcts.accesslist");
				for(String duser : dctsUsers) {
					where += "'"+duser+"', ";
				}
				where += "'test')";
			} else if (PaasContext.getSetProperty("maf.irt.accesslist").contains(user)) {
				where += " and j.created_by in (";
				HashSet<String> irtUsers = PaasContext.getSetProperty("maf.irt.accesslist");
				for(String iuser : irtUsers) {
					where += "'"+iuser+"', ";
				}
				where += "'test')";
			} else {
				where += " and j.created_by="+"'"+user+"'";
			}
		}
		if (StringUtils.isNotBlank(jobid)) {
			where += " and j.id="+jobid;
		}
		if (StringUtils.isNotBlank(days) && !StringUtils.equalsIgnoreCase(days, "all")) {
			where += " and n.date_created >= now() - interval "+days+" day";
		}
		
		String findSql="select n.id, n.assetid, n.fqdn, n.type, n.reserved_resource, n.az, n.vpc, s.schedule_start, n.maintenance_type_id, n.breakfix, "
				+ "n.breakfix_status, s.status, s.job_id, j.created_by from reparo_maf_nodes n LEFT JOIN reparo_maf_schedule s on n.schedule_id = s.id "
				+ "LEFT JOIN reparo_maf_jobs j on s.job_id=j.id LEFT JOIN reparo_maf_profiles p on j.profile_id=p.id where s.status in (?,?) and n.enabled = ?" + where;
		List<Entity> fqdnList = new ArrayList<Entity>();
		try {
			List<Entity> fqdnResult = DBAccess.query(rs -> {
				List<Entity> result = new ArrayList<Entity>();
				while (rs.next()) {
					Entity fqdn = new Entity(Entity.MAF_SERVICE, "dbrecord", rs.getString("assetid"));
					String start = "-";
					String maintType = "-";
					if (rs.getString("maintenance_type_id") != null) {
						maintType = maintDetails.get(rs.getString("maintenance_type_id")).getName();
					}
					fqdn.set("jobid", rs.getString("job_id"));
					fqdn.set("user", rs.getString("created_by"));
					fqdn.set("asset", rs.getString("assetid"));
					fqdn.set("host", StringUtils.isNotBlank(rs.getString("fqdn")) ? rs.getString("fqdn") : "-");
					fqdn.set("type", rs.getString("type"));
					fqdn.set("rr", rs.getString("reserved_resource"));
					fqdn.set("maintType", maintType);
					fqdn.set("az", StringUtils.isNotBlank(rs.getString("az")) ? rs.getString("az") : "-");
					fqdn.set("vpc", StringUtils.isNotBlank(rs.getString("vpc")) ? rs.getString("vpc") : "-");
					if (rs.getTimestamp("schedule_start") != null) {
						start = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date(rs.getTimestamp("schedule_start").getTime()));
					}
					fqdn.set("schedule_start", start);
					fqdn.set("start_time", start);
					fqdn.set("breakfix", StringUtils.isNotBlank(rs.getString("breakfix")) ? rs.getString("breakfix") : "-");
					fqdn.set("breakfix_status", StringUtils.isNotBlank(rs.getString("breakfix_status")) ? rs.getString("breakfix_status") : "-");
					fqdn.set("status", rs.getString("status"));
					result.add(fqdn);
				}
				return result;
			}, findSql, "scheduled", "validated", "1");
			if (fqdnResult != null) {
				fqdnList = fqdnResult;
			}
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying scheduled assets from DB: "+e.getMessage());
			//throw e;
		}
		return fqdnList;
	}
	
	public static List<Entity> getFailedVmsForDashboard(String days) throws Exception {
		LOG.INFO(MafDao.class, "Fetching all failed VMs");
		String where = "";
		if (StringUtils.isNotBlank(days) && !StringUtils.equalsIgnoreCase(days, "all")) {
			where += " and n.date_modified >= now() - interval "+days+" day";
		}
		String findSql="select f.hostname,f.type,f.message,f.date_created,n.fqdn,n.reparo_job_id from reparo_maf_failures f " + 
				"LEFT JOIN reparo_maf_nodes n on f.node_id = n.id where f.status = ?" + where;
        List<Entity> fqdnList = new ArrayList<Entity>();
		try {
			List<Entity> fqdnResult = DBAccess.query(rs -> {
                List<Entity> result = new ArrayList<Entity>();
				while (rs.next()) {
					Entity fqdn = new Entity(Entity.MAF_SERVICE, "dbrecord", rs.getString("hostname"));
					String created = "-";
					fqdn.set("host", rs.getString("hostname"));
					fqdn.set("type", rs.getString("type"));
					fqdn.set("message", rs.getString("message"));
					if (rs.getTimestamp("date_created") != null) {
						created = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date(rs.getTimestamp("date_created").getTime()));
					}
					fqdn.set("date_created", created);
					fqdn.set("hv", rs.getString("fqdn"));
					fqdn.set("jobid", rs.getString("reparo_job_id"));
                    result.add(fqdn);
				}
				return result;
			}, findSql, "failed");
            if (fqdnResult != null) {
                fqdnList = fqdnResult;
            }
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying failed VMs from DB: "+e.getMessage());
			//throw e;
		}
		return fqdnList;
	}
	
	public static List<Entity> getPartReplacementList(String days) throws Exception {
		LOG.INFO(MafDao.class, "Fetching all scheduled assets");
		String where = "";
		if (StringUtils.isNotBlank(days) && !StringUtils.equalsIgnoreCase(days, "all")) {
			where += " and date_modified >= now() - interval "+days+" day";
		}
		String findSql="select assetid, fqdn, type, reserved_resource, az, vpc, breakfix, breakfix_status, date_created from reparo_maf_nodes where schedule_id is null and enabled = ?" + where;
		List<Entity> fqdnList = new ArrayList<Entity>();
		try {
			List<Entity> fqdnResult = DBAccess.query(rs -> {
				List<Entity> result = new ArrayList<Entity>();
				while (rs.next()) {
					Entity fqdn = new Entity(Entity.MAF_SERVICE, "dbrecord", rs.getString("assetid"));
					fqdn.set("asset", rs.getString("assetid"));
					fqdn.set("host", StringUtils.isNotBlank(rs.getString("fqdn")) ? rs.getString("fqdn") : "-");
					fqdn.set("type", rs.getString("type"));
					fqdn.set("rr", rs.getString("reserved_resource"));
					fqdn.set("az", StringUtils.isNotBlank(rs.getString("az")) ? rs.getString("az") : "-");
					fqdn.set("vpc", StringUtils.isNotBlank(rs.getString("vpc")) ? rs.getString("vpc") : "-");
					fqdn.set("breakfix", rs.getString("breakfix"));
					fqdn.set("breakfix_status", rs.getString("breakfix_status"));
					fqdn.set("date_created", new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date(rs.getTimestamp("date_created").getTime())));
					result.add(fqdn);
				}
				return result;
			}, findSql, "1");
			if (fqdnResult != null) {
				fqdnList = fqdnResult;
			}
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying part replacement assets from DB: "+e.getMessage());
			//throw e;
		}
		return fqdnList;
	}
	
	public static String getAdminStatus(String vmip) throws Exception {
		String findSql="select admin_status from reparo_maf_vm_details where vm_ip = ?";
		try {
			return DBAccess.query(rs -> rs.next() ? rs.getString("admin_status") : null, findSql, vmip);
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying admin status from DB: "+e.getMessage());
			throw e;
		}
	}
	
	public static List<Entity> getPausedJobs() throws Exception {
		LOG.INFO(MafDao.class, "Fetching all paused maintenance jobs");
		String findSql="select assetid, reparo_job_id, breakfix from reparo_maf_nodes where status=?";
		try {
			return DBAccess.query(rs -> {
				List<Entity> fqdnList = new ArrayList<Entity>();
				while (rs.next()) {
					Entity fqdn = new Entity(Entity.MAF_SERVICE, "dbrecord", rs.getString("assetid"));
					fqdn.set("asset", rs.getString("assetid"));
					fqdn.set("jobid", rs.getString("reparo_job_id"));
					fqdn.set("breakfix", rs.getString("breakfix"));
					fqdnList.add(fqdn);
				}
				return fqdnList;
			}, findSql, "paused");
			
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying paused maintenance jobs from DB: "+e.getMessage());
			throw e;
		}
	}
	
	public static List<Entity> getInprogressJobs() throws Exception {
		LOG.INFO(MafDao.class, "Fetching all inprogress maintenance jobs");
		String findSql="select assetid, reparo_job_id from reparo_maf_nodes where status=?";
		try {
			return DBAccess.query(rs -> {
				List<Entity> fqdnList = new ArrayList<Entity>();
				while (rs.next()) {
					Entity fqdn = new Entity(Entity.MAF_SERVICE, "dbrecord", rs.getString("assetid"));
					fqdn.set("asset", rs.getString("assetid"));
					fqdn.set("jobid", rs.getString("reparo_job_id"));
					fqdnList.add(fqdn);
				}
				return fqdnList;
			}, findSql, "inprogress");
			
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying inprogress maintenance jobs from DB: "+e.getMessage());
			throw e;
		}
	}
	
	public static HashMap<String, List<String>> getCompletedHadoopAssets() throws Exception {
		LOG.INFO(MafDao.class, "Fetching hadoop assets completed in last 20 mins");
		String findSql="select j.id, n.assetid from reparo_maf_nodes n LEFT JOIN reparo_maf_schedule s on n.schedule_id=s.id "
				+ "LEFT JOIN reparo_maf_jobs j on s.job_id=j.id where j.decom_type is not null and n.status=? and "
				+ "n.type=? and n.reserved_resource=? and n.recom_status is null and n.date_modified > now() - interval 20 minute";
		HashMap<String, List<String>> jobs = new HashMap<String, List<String>>();
		try {
			HashMap<String, List<String>> jobsResult = DBAccess.query(rs -> {
				HashMap<String, List<String>> result = new HashMap<String, List<String>>();
				while (rs.next()) {
					String jobid = rs.getString("id");
					String asset = rs.getString("assetid");
					if (result.containsKey(jobid)) {
						List<String> assetList = result.get(jobid);
						assetList.add(asset);
						result.put(jobid, assetList);
					} else {
						List<String> assetList = new ArrayList<String>();
						assetList.add(asset);
						result.put(jobid, assetList);
					}
				}
				return result;
			}, findSql, "completed", "Baremetal", "RR-Hadoop");
			if (jobsResult != null) {
				jobs = jobsResult;
			}
            return jobs;
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying hadoop assets completed in last 20 mins from DB: "+e.getMessage());
			throw e;
		}
	}
	
	public static List<Entity> getCompletedZoomAssets() throws Exception {
		LOG.INFO(MafDao.class, "Fetching all the completed zoom assets from DB");
		String findSql="select n.assetid, n.fqdn, n.start_time, n.end_time from reparo_maf_nodes n LEFT JOIN reparo_maf_schedule s "
				+ "on n.schedule_id=s.id where s.status=? and n.type=? and n.reserved_resource=? and n.status=? and s.date_modified > now() - interval 5 minute";
		List<Entity> groups = new ArrayList<Entity>();
		try {
			List<Entity> groupsResult = DBAccess.query(rs -> {
				List<Entity> result = new ArrayList<Entity>();
				while (rs.next()) {
					Entity group = new Entity(Entity.MAF_SERVICE, "dbrecord", rs.getString("assetid"));
					group.set("assetid", rs.getString("assetid"));
					group.set("fqdn", rs.getString("fqdn"));
					group.set("start", new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date(rs.getTimestamp("start_time").getTime())));
					group.set("end", new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date(rs.getTimestamp("end_time").getTime())));
					result.add(group);
				}
				return result;
			}, findSql, "completed", "Baremetal", "RR-Zoom", "completed");
			if (groupsResult != null) {
				groups = groupsResult;
			}
            return groups;
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying completed zoom assets from DB: "+e.getMessage());
			throw e;
		}
	}
	
	public static List<Entity> getPausedPerMafJob(String mjob) throws Exception {
		LOG.INFO(MafDao.class, "Fetching all paused jobs per MAF jobid");
		String findSql="select n.assetid, n.reparo_job_id from reparo_maf_nodes n LEFT JOIN reparo_maf_schedule s "
				+ "on n.schedule_id=s.id where n.status=? and s.job_id=?";
		try {
			return DBAccess.query(rs -> {
				List<Entity> fqdnList = new ArrayList<Entity>();
				while (rs.next()) {
					Entity fqdn = new Entity(Entity.MAF_SERVICE, "dbrecord", rs.getString("assetid"));
					fqdn.set("asset", rs.getString("assetid"));
					fqdn.set("jobid", rs.getString("reparo_job_id"));
					fqdnList.add(fqdn);
				}
				return fqdnList;
			}, findSql, "paused", parseId(mjob, "mjob"));
			
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying paused jobs from DB: "+e.getMessage());
			throw e;
		}
	}
	
	public static List<Entity> toBeAutoRescheduled() throws Exception {
		LOG.INFO(MafDao.class, "Fetching all to be rescheduled assets");
		String findSql="SELECT n.*, s.job_id, s.schedule_duration_min FROM reparo_maf_nodes n LEFT JOIN reparo_maf_schedule s " + 
				"on n.schedule_id = s.id LEFT JOIN reparo_maf_jobs j on s.job_id = j.id where j.status in (?,?) and n.status=? " +
				"and n.reschedule_reason=? and n.date_modified > now() - interval 15 minute";
		List<Entity> fqdnList = new ArrayList<Entity>();
		try {
			List<Entity> fqdnResult = DBAccess.query(rs -> {
				List<Entity> result = new ArrayList<Entity>();
				while (rs.next()) {
					Entity fqdn = new Entity(Entity.MAF_SERVICE, "dbrecord", rs.getString("assetid"));
					fqdn.set("job_id", rs.getString("job_id"));
					fqdn.set("schedule_duration_min", rs.getString("schedule_duration_min"));
					fqdn.set("assetid", rs.getString("assetid"));
					fqdn.set("fqdn", rs.getString("fqdn"));
					fqdn.set("az", rs.getString("az"));
					fqdn.set("type", rs.getString("type"));
					fqdn.set("reserved_resource", rs.getString("reserved_resource"));
					fqdn.set("breakfix", rs.getString("breakfix"));
					fqdn.set("breakfix_status", rs.getString("breakfix_status"));
					fqdn.set("maintenance_type_id", rs.getString("maintenance_type_id"));
					fqdn.set("tess_jira", rs.getString("tess_jira"));
					result.add(fqdn);
				}
				return result;
			}, findSql, "scheduled", "inprogress", "rescheduled", "Target has a running job");
			if (fqdnResult != null) {
				fqdnList = fqdnResult;
			}
            return fqdnList;
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying to be rescheduled assets from DB: "+e.getMessage());
			throw e;
		}
	}
	
	public static String maintDuration(String asset) throws Exception {
		LOG.INFO(MafDao.class, "Fetching maint duration");
		String findSql="SELECT s.schedule_duration_min FROM reparo_maf_schedule s INNER JOIN reparo_maf_nodes n " + 
				"on s.id = n.schedule_id where n.assetid=? and n.enabled=?";
		try {
			String duration = DBAccess.query(rs -> rs.next() ? rs.getString("schedule_duration_min") : "0", findSql, asset, "1");
			return duration == null ? "0" : duration;
			
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying maint duration: "+e.getMessage());
			throw e;
		}
	}
	
	public static String maintCr(String asset) throws Exception {
		LOG.INFO(MafDao.class, "Fetching maint CR");
		String findSql="SELECT s.cr FROM reparo_maf_schedule s INNER JOIN reparo_maf_nodes n " + 
				"on s.id = n.schedule_id where n.assetid=? and n.enabled=?";
		try {
			return DBAccess.query(rs -> rs.next() ? rs.getString("cr") : null, findSql, asset, "1");
			
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying CR: "+e.getMessage());
			throw e;
		}
	}
	
	public static String getLastModified(String jobid) throws Exception {
		LOG.INFO(MafDao.class, "Fetching last modified");
		String findSql="SELECT date_modified FROM reparo_maf_schedule where job_id=?";
		try {
			return DBAccess.query(rs -> {
				String ndate = null;
				while (rs.next()) {
					if (rs.getTimestamp("date_modified") != null) {
						ndate = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date(rs.getTimestamp("date_modified").getTime()));
					}
				}
				return ndate;
			}, findSql, parseId(jobid, "job id"));
			
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying last modified: " + e.getMessage());
			throw e;
		}
	}
	
	public static String getTessJira(String asset) throws Exception {
		LOG.INFO(MafDao.class, "Fetching tess jira");
		String findSql="SELECT tess_jira from reparo_maf_nodes where assetid=? and enabled=?";
		try {
			return DBAccess.query(rs -> rs.next() ? rs.getString("tess_jira") : null, findSql, asset, "1");
			
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying tess jira: "+e.getMessage());
			throw e;
		}
	}
	
	public static List<Entity> getMaintenanceGroups() throws Exception {
		LOG.INFO(MafDao.class, "Fetching all the validated groups from DB");
		String findSql="select id, job_id from reparo_maf_schedule where status in (?,?) and schedule_start <= now() and schedule_start > now() - interval 3 minute";
		try {
			List<Entity> groups = DBAccess.query(rs -> {
				List<Entity> result = new ArrayList<Entity>();
				while (rs.next()) {
					Entity group = new Entity(Entity.MAF_SERVICE, "dbrecord", rs.getString("id"));
					group.set("groupid", Integer.toString(rs.getInt("id")));
					group.set("jobid", Integer.toString(rs.getInt("job_id")));
					result.add(group);
				}
				return result;
			}, findSql, "validated", "scheduled");
			return groups == null ? new ArrayList<Entity>() : groups;
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying validated groups from DB: "+e.getMessage());
			throw e;
		}
	}
	
	public static List<Entity> getScheduledCassiniAssets() throws Exception {
		LOG.INFO(MafDao.class, "Fetching all the live cassini assets scheduled from DB");
		String findSql="select n.assetid, n.fqdn, s.schedule_start, s.schedule_duration_min from reparo_maf_nodes n LEFT JOIN reparo_maf_schedule s "
				+ "on n.schedule_id=s.id where s.status in (?,?) and n.type=? and n.reserved_resource=? and n.enabled=? and s.schedule_start <= now() and s.schedule_start > now() - interval 3 minute";
		try {
			List<Entity> groups = DBAccess.query(rs -> {
				List<Entity> result = new ArrayList<Entity>();
				while (rs.next()) {
					Entity group = new Entity(Entity.MAF_SERVICE, "dbrecord", rs.getString("assetid"));
					group.set("assetid", rs.getString("assetid"));
					group.set("fqdn", rs.getString("fqdn"));
					group.set("start", new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date(rs.getTimestamp("schedule_start").getTime())));
					group.set("duration", rs.getString("schedule_duration_min"));
					result.add(group);
				}
				return result;
			}, findSql, "validated", "scheduled", "Baremetal", "RR-Cassini", "1");
			return groups == null ? new ArrayList<Entity>() : groups;
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying live cassini assets scheduled from DB: "+e.getMessage());
			throw e;
		}
	}
	
	public static int getHostsScheduledAt(String start) throws Exception {
		LOG.INFO(MafDao.class, "Fetching all asset count scheduled at: " + start);
		String findSql="select n.assetid from reparo_maf_nodes n LEFT JOIN reparo_maf_schedule s on n.schedule_id=s.id "
				+ "where s.status in (?,?) and n.enabled=? and s.schedule_start=?";
		int count = 0;
		try {
			Integer countResult = DBAccess.query(rs -> {
				int result = 0;
				while (rs.next()) {
					result++;
				}
				return result;
			}, findSql, "validated", "scheduled", "1", start);
			if (countResult != null) {
				count = countResult.intValue();
			}
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying asset count scheduled at: " + start + ", " +e.getMessage());
			throw e;
		}
		return count;
	}
	
	public static List<Entity> getPreMaintenanceGroups() throws Exception {
		LOG.INFO(MafDao.class, "Fetching all the groups a day before the scheduled timestamp");
		//may be add schedule_start > now() + interval <24-(cron_every_"4"_hrs)> HOURS
		String findSql="select s.id, s.job_id from reparo_maf_schedule s inner join reparo_maf_jobs j on s.job_id=j.id where "
				+ "j.healthcheck_option is null and s.status=? and s.schedule_start > now() and s.schedule_start <= now() + interval 1 day";
		try {
			List<Entity> groups = DBAccess.query(rs -> {
				List<Entity> result = new ArrayList<Entity>();
				while (rs.next()) {
					Entity group = new Entity(Entity.MAF_SERVICE, "dbrecord", rs.getString("id"));
					group.set("groupid", Integer.toString(rs.getInt("id")));
					group.set("jobid", Integer.toString(rs.getInt("job_id")));
					result.add(group);
				}
				return result;
			}, findSql, "scheduled");
			return groups == null ? new ArrayList<Entity>() : groups;
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying scheduled groups a day before, from DB: "+e.getMessage());
			throw e;
		}
	}
	
	public static List<Entity> getHadoopScheduled() throws Exception {
		LOG.INFO(MafDao.class, "Fetching all the hadoop jobs scheduled in the next 10 mins");
		String findSql="select j.id, j.decom_type from reparo_maf_jobs j INNER JOIN reparo_maf_schedule s on s.job_id=j.id "
				+ "where s.status in (?,?) and j.healthcheck_option is null and j.decom_type is not null and s.schedule_start > now() "
				+ "and s.schedule_start <= now() + interval 12 minute";
		try {
			List<Entity> jobs = DBAccess.query(rs -> {
				List<Entity> result = new ArrayList<Entity>();
				while (rs.next()) {
					Entity job = new Entity(Entity.MAF_SERVICE, "dbrecord", rs.getString("id"));
					job.set("jobid", rs.getString("id"));
					job.set("decomType", rs.getString("decom_type"));
					result.add(job);
				}
				return result;
			}, findSql, "scheduled", "validated");
			return jobs == null ? new ArrayList<Entity>() : jobs;
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying hadoop jobs scheduled in the next 10 mins from DB: "+e.getMessage());
			throw e;
		}
	}
	
	public static List<String> getRRScheduled(String rr) throws Exception {
		LOG.INFO(MafDao.class, "Fetching all the " + rr + " jobs scheduled in the next 10 mins");
		String findSql="select s.job_id from reparo_maf_schedule s INNER JOIN reparo_maf_nodes n on n.schedule_id=s.id "
				+ "where n.reserved_resource=? and n.type=? and s.status in (?,?) and s.schedule_start > now() and s.schedule_start <= now() + interval 12 minute";
		try {
			List<String> jobs = DBAccess.query(rs -> {
				List<String> result = new ArrayList<String>();
				while (rs.next()) {
					String jobid = rs.getString("job_id");
					if (!result.contains(jobid)) {
						result.add(jobid);
					}
				}
				return result;
			}, findSql, rr, "Baremetal", "scheduled", "validated");
			return jobs == null ? new ArrayList<String>() : jobs;
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying "+ rr + " jobs scheduled in the next 10 mins from DB: "+e.getMessage());
			throw e;
		}
	}
	
	public static List<String> getAllScheduled(String lmin, String hmin) throws Exception {
		LOG.INFO(MafDao.class, "Fetching all the jobs scheduled in the next " + lmin + " to " + hmin + " mins");
		String findSql="select s.job_id from reparo_maf_schedule s INNER JOIN reparo_maf_nodes n on n.schedule_id=s.id "
				+ "where s.status in (?,?) and s.schedule_start > now() + interval ? minute and s.schedule_start <= now() + interval ? minute";
		try {
			List<String> jobs = DBAccess.query(rs -> {
				List<String> result = new ArrayList<String>();
				while (rs.next()) {
					String jobid = rs.getString("job_id");
					if (!result.contains(jobid)) {
						result.add(jobid);
					}
				}
				return result;
			}, findSql, "scheduled", "validated", lmin, hmin);
			return jobs == null ? new ArrayList<String>() : jobs;
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying all jobs scheduled in the next 10 mins from DB: "+e.getMessage());
			throw e;
		}
	}
	
	public static List<String> getDrainedTessScheduled() throws Exception {
		LOG.INFO(MafDao.class, "Fetching all the drained tess jobs scheduled in the next 10 mins");
		String findSql="select j.id from reparo_maf_jobs j INNER JOIN reparo_maf_schedule s on s.job_id=j.id "
				+ "where j.healthcheck_option is null and s.status in (?,?) and j.drain_type=? and s.schedule_start > now() and s.schedule_start <= now() + interval 12 minute";
		
		try {
			List<String> jobs = DBAccess.query(rs -> {
				List<String> result = new ArrayList<String>();
				while (rs.next()) {
					String jobid = rs.getString("id");
					if (!result.contains(jobid)) {
						result.add(jobid);
					}
				}
				return result;
			}, findSql, "scheduled", "validated", "drain");
			return jobs == null ? new ArrayList<String>() : jobs;
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying drained tess jobs scheduled in the next 10 mins from DB: "+e.getMessage());
			throw e;
		}
	}
	
	public static List<String> getNoDrainTessScheduled(String lmin, String hmin, boolean nudata) throws Exception {
		LOG.INFO(MafDao.class, "Fetching all the non-drained tess jobs scheduled in the next " + lmin + " to " + hmin + " mins");
		String where = "";
		if (nudata) {
			where += " and j.shutdown_option='skipshutdownall'";
		}
		
		String findSql="select j.id from reparo_maf_jobs j INNER JOIN reparo_maf_schedule s on s.job_id=j.id "
				+ "where j.healthcheck_option is null and s.status in (?,?) and j.drain_type is null and s.schedule_start > now() + interval ? minute and s.schedule_start <= now() + interval ? minute" + where;
		
		try {
			List<String> jobs = DBAccess.query(rs -> {
				List<String> result = new ArrayList<String>();
				while (rs.next()) {
					String jobid = rs.getString("id");
					if (!result.contains(jobid)) {
						result.add(jobid);
					}
				}
				return result;
			}, findSql, "scheduled", "validated", lmin, hmin);
			return jobs == null ? new ArrayList<String>() : jobs;
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying non-drained tess jobs scheduled in the next " + hmin + " mins from DB: "+e.getMessage());
			throw e;
		}
	}
	
	public static boolean hasAssetsForPartReplacement() throws Exception {
		LOG.INFO(MafDao.class, "Checking if there are assets ready for part replacement");
		String findSql="select * from reparo_maf_nodes where enabled=? and breakfix is not null and breakfix_status=?";
		try {
			Boolean hasAssets = DBAccess.query(rs -> rs.next(), findSql, "1", "parts_pending");
			return Boolean.TRUE.equals(hasAssets);
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying scheduled groups a day before, from DB: "+e.getMessage());
			//throw e;
		}
		return false;
	}
	
	public static HashMap<String, String> getFailedVms() throws Exception {
		LOG.INFO(MafDao.class, "Fetching all the failed Vms");
		String findSql="select hostname, type, message from reparo_maf_failures where status=? and date_created >= now() - interval 14 day";
		try {
			HashMap<String, String> fqdnList = DBAccess.query(rs -> {
				HashMap<String, String> result = new HashMap<String, String>();
				while (rs.next()) {
					result.put(rs.getString("hostname") + "/" + rs.getString("type"), rs.getString("message"));
				}
				return result;
			}, findSql, "failed");
			return fqdnList == null ? new HashMap<String, String>() : fqdnList;
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying failed vms from DB: "+e.getMessage());
			throw e;
		}
	}
	
	public static List<String> getMissedGroups() throws Exception {
		LOG.INFO(MafDao.class, "Fetching all the groups that missed the scheduled maintenance");
		String findSql="select id from reparo_maf_schedule where status in (?,?) and schedule_start <= now() - interval 3 minute";
		try {
			List<String> groups = DBAccess.query(rs -> {
				List<String> result = new ArrayList<String>();
				while (rs.next()) {
					result.add(rs.getString("id"));
				}
				return result;
			}, findSql, "validated", "scheduled");
			return groups == null ? new ArrayList<String>() : groups;
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying missed groups from DB: "+e.getMessage());
			throw e;
		}
	}
	
	public static List<Entity> getPreMaintHostsPerGroup(String groupid) throws Exception {
		LOG.INFO(MafDao.class, "Fetching all the fqdns per group");
		String findSql="select fqdn,assetid,type from reparo_maf_nodes where schedule_id=? and enabled=?";
		try {
			List<Entity> fqdnList = DBAccess.query(rs -> {
				List<Entity> result = new ArrayList<Entity>();
				while (rs.next()) {
					Entity efqdn = new Entity(Entity.MAF_SERVICE, "dbrecord", rs.getString("assetid"));
					efqdn.set("asset", rs.getString("assetid"));
					efqdn.set("fqdn", rs.getString("fqdn"));
					efqdn.set("type", rs.getString("type"));
					result.add(efqdn);
				}
				return result;
			}, findSql, parseId(groupid, "group id"), "1");
			return fqdnList == null ? new ArrayList<Entity>() : fqdnList;
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying fqdns per group from DB: "+e.getMessage());
			throw e;
		}
	}
	
	public static List<Entity> getHealthMonitorsByJob(String jobid) throws Exception {
		LOG.INFO(MafDao.class, "Fetching high priority HM list per job");
		String findSql="select name,namespace,cluster,additionalInfo,pointOfContact,host,path,scheme,expectedPath,expectedValue "
				+ "from reparo_maf_healthmonitor where maf_job_id=? and priority=?";
		try {
			List<Entity> hmList = DBAccess.query(rs -> {
				List<Entity> result = new ArrayList<Entity>();
				while (rs.next()) {
					Entity ehm = new Entity(Entity.MAF_SERVICE, "dbrecord", rs.getString("name"));
					ehm.set("hmname", rs.getString("name"));
					ehm.set("namespace", rs.getString("namespace"));
					ehm.set("cluster", rs.getString("cluster"));
					ehm.set("additionalInfo", rs.getString("additionalInfo"));
					ehm.set("pointOfContact", rs.getString("pointOfContact"));
					ehm.set("host", rs.getString("host"));
					ehm.set("path", rs.getString("path"));
					ehm.set("scheme", rs.getString("scheme"));
					ehm.set("expectedPath", rs.getString("expectedPath"));
					ehm.set("expectedValue", rs.getString("expectedValue"));
					result.add(ehm);
				}
				return result;
			}, findSql, parseId(jobid, "job id"), "1");
			return hmList == null ? new ArrayList<Entity>() : hmList;
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying HMs per job from DB: "+e.getMessage());
			throw e;
		}
	}
	
	public static String getJobStartTime(String jobid) throws Exception {
		String findSql="select schedule_start from reparo_maf_schedule where job_id=?";
		try {
			return DBAccess.query(rs -> {
				String stime = null;
				while (rs.next()) {
					if (rs.getTimestamp("schedule_start") != null) {
						stime = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date(rs.getTimestamp("schedule_start").getTime()));
					}
					break;
				}
				return stime;
			}, findSql, parseId(jobid, "job id"));
			
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying start time from DB: "+e.getMessage());
			throw e;
		}
	}
	
	public static List<Entity> getMysqlPodsByJob(String jobid) throws Exception {
		LOG.INFO(MafDao.class, "Fetching mysql pods list per job");
		String findSql="select podname,namespace,adbname,budgetname,db_switchover_count,last_switched "
				+ "from reparo_maf_adb_switchover where maf_job_id=?";
		try {
			List<Entity> hmList = DBAccess.query(rs -> {
				List<Entity> result = new ArrayList<Entity>();
				while (rs.next()) {
					Entity ehm = new Entity(Entity.MAF_SERVICE, "dbrecord", rs.getString("podname"));
					ehm.set("podname", rs.getString("podname"));
					ehm.set("namespace", rs.getString("namespace"));
					ehm.set("adbname", rs.getString("adbname"));
					ehm.set("budgetname", rs.getString("budgetname"));
					ehm.set("scount", rs.getString("db_switchover_count"));
					String lswitched = null;
					if (rs.getTimestamp("last_switched") != null) {
						lswitched = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date(rs.getTimestamp("last_switched").getTime()));
					}
					ehm.set("lastSwitched", lswitched);
					result.add(ehm);
				}
				return result;
			}, findSql, parseId(jobid, "job id"));
			return hmList == null ? new ArrayList<Entity>() : hmList;
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying mysql pods per job from DB: "+e.getMessage());
			throw e;
		}
	}
	
	public static void updateSwitchCount(String jobid, String podname, int count) throws Exception {
		String updateSql="update reparo_maf_adb_switchover set db_switchover_count=?, last_switched=? where maf_job_id=? and podname=?";
		Calendar c = Calendar.getInstance();
		Date modifiedDate = c.getTime();
		try {
			int rowsUpdated = DBAccess.update(updateSql, count, new java.sql.Timestamp(modifiedDate.getTime()), parseId(jobid, "job id"), podname);
			if (rowsUpdated <= 0) {
				throw new Exception("Failure updating switchover count for pod: " + podname + " in DB: no rows updated");
			}
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure updating switchover count for pod: " + podname + " in DB: "+e.getMessage());
			//throw e;
		}
	}
	
	public static void updateGroupStatus(String groupid, String transid, String ticketid, String status) throws Exception {
		String updateSql="update reparo_maf_schedule set cr_transaction_id=?, cr=?, status=?, date_modified=? where id=?";
		Calendar c = Calendar.getInstance();
		Date modifiedDate = c.getTime();
		try {
			int rowsUpdated = DBAccess.update(updateSql, transid, ticketid, status, new java.sql.Timestamp(modifiedDate.getTime()), parseId(groupid, "group id"));
			if (rowsUpdated <= 0) {
				throw new Exception("Failure updating status in DB: no rows updated for groupid=" + groupid);
			}
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure updating status in DB: "+e.getMessage());
			//throw e;
		}
	}
	
	public static List<Entity> GetAssetsWaitingForParts() throws Exception {
		LOG.INFO(MafDao.class, "Checking if there are assets waiting for part replacement");
		String findSql="select assetid,breakfix from reparo_maf_nodes where enabled=? and breakfix is not null and breakfix_status=?";
		try {
			List<Entity> eassets = DBAccess.query(rs -> {
				List<Entity> result = new ArrayList<Entity>();
				while (rs.next()) {
					Entity easset = new Entity(Entity.MAF_SERVICE, "dbrecord", rs.getString("assetid"));
					easset.set("asset", rs.getString("assetid"));
					easset.set("breakfix", rs.getString("breakfix"));
					result.add(easset);
				}
				return result;
			}, findSql, "1", "parts_pending");
			return eassets == null ? new ArrayList<Entity>() : eassets;
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying assets waiting for parts from DB: "+e.getMessage());
			throw e;
		}
	}
	
	public static Entity getJobDetails(String jobid) throws Exception {
		LOG.INFO(MafDao.class, "Fetching job details");
		String findSql="select j.name, j.created_by, j.ref_cr, p.command from reparo_maf_jobs j "
				+ "LEFT JOIN  reparo_maf_profiles p on j.profile_id=p.id where j.id = ?";
		try {
			return DBAccess.query(rs -> {
				Entity run = null;
				while (rs.next()) {
					run = new Entity(Entity.MAF_SERVICE, "dbrecord", rs.getString("name"));
					run.set("name", rs.getString("name"));
					run.set("user", rs.getString("created_by"));
					run.set("cmnd", rs.getString("command"));
					run.set("ref_cr", rs.getString("ref_cr"));
				}
				return run;
			}, findSql, parseId(jobid, "job id"));
			
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying job details from DB: "+e.getMessage());
			throw e;
		}
	}
	
	public static Entity getJobStatus(String jobid) throws Exception {
		LOG.INFO(MafDao.class, "Fetching job status");
		String findSql="select status, nudata_markdown_jobid, nudata_job_status from reparo_maf_jobs where id = ?";
		try {
			return DBAccess.query(rs -> {
				Entity job = null;
				while (rs.next()) {
					job = new Entity(Entity.MAF_SERVICE, "dbrecord", jobid);
					job.set("status", rs.getString("status"));
					job.set("ndjids", rs.getString("nudata_markdown_jobid"));
					job.set("ndjstatus", rs.getString("nudata_job_status"));
				}
				return job;
			}, findSql, parseId(jobid, "job id"));
			
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying job status from DB: "+e.getMessage());
			throw e;
		}
	}
	
	public static Entity getJobByAsset(String asset) throws Exception {
		LOG.INFO(MafDao.class, "Fetching job name and owner");
		String findSql="select j.id, j.name, j.description, j.created_by from reparo_maf_nodes n LEFT JOIN "
				+ "reparo_maf_schedule s on n.schedule_id = s.id LEFT JOIN reparo_maf_jobs j on "
				+ "s.job_id = j.id where n.assetid=? and n.enabled = ?";
		try {
			return DBAccess.query(rs -> {
				Entity job = null;
				while (rs.next()) {
					job = new Entity(Entity.MAF_SERVICE, "dbrecord", rs.getString("name"));
					job.set("id", rs.getString("id"));
					job.set("name", rs.getString("name"));
					job.set("description", rs.getString("description"));
					job.set("owner", rs.getString("created_by"));
				}
				return job;
			}, findSql, asset, "1");
			
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying job name and owner from DB: "+e.getMessage());
			throw e;
		}
	}
	
	public static List<Entity> getMaintHostsPerGroup(String groupid) throws Exception {
		LOG.INFO(MafDao.class, "Fetching all the hosts per group");
		String findSql="select fqdn,assetid,type,az,reserved_resource,breakfix,maintenance_type_id from reparo_maf_nodes where schedule_id=? and enabled=?";
		try {
			List<Entity> fqdnList = DBAccess.query(rs -> {
				List<Entity> result = new ArrayList<Entity>();
				while (rs.next()) {
					Entity efqdn = new Entity(Entity.MAF_SERVICE, "dbrecord", rs.getString("assetid"));
					efqdn.set("asset", rs.getString("assetid"));
					efqdn.set("fqdn", rs.getString("fqdn"));
					efqdn.set("type", rs.getString("type"));
					efqdn.set("az", rs.getString("az"));
					efqdn.set("rr", rs.getString("reserved_resource"));
					efqdn.set("breakfix", rs.getString("breakfix"));
					efqdn.set("maintid", rs.getString("maintenance_type_id"));
					result.add(efqdn);
				}
				return result;
			}, findSql, parseId(groupid, "group id"), "1");
			return fqdnList == null ? new ArrayList<Entity>() : fqdnList;
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying hosts per group from DB: "+e.getMessage());
			throw e;
		}
	}
	
	public static void markVmFixed(String fqdn, String status) throws Exception {
		String updateSql="update reparo_maf_failures set date_modified=?, fixed_by=?, status=? where hostname=?";
		Calendar c = Calendar.getInstance();
		Date modifiedDate = c.getTime();
		try {
			int rowsUpdated = DBAccess.update(updateSql,
					new java.sql.Timestamp(modifiedDate.getTime()),
					"DL-eBay-c3-cre-paf",
					status,
					fqdn);
			if (rowsUpdated <= 0) {
				throw new Exception("Failure updating vm status in DB: no rows updated for hostname=" + fqdn);
			}
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure updating vm status in DB: "+e.getMessage());
			//throw e;
		}
	}
	
	public static List<Entity> getHostsToBeRescheduled(String groupid) throws Exception {
		LOG.INFO(MafDao.class, "Fetching all the hosts per group to be rescheduled");
		String findSql="select assetid,fqdn,status,nova_disable_status from reparo_maf_nodes where schedule_id = ?";
		try {
			List<Entity> fqdns = DBAccess.query(rs -> {
				List<Entity> result = new ArrayList<Entity>();
				while (rs.next()) {
					Entity efqdn = new Entity(Entity.MAF_SERVICE, "dbrecord", rs.getString("assetid"));
					efqdn.set("asset", rs.getString("assetid"));
					efqdn.set("fqdn", rs.getString("fqdn"));
					efqdn.set("status", rs.getString("status"));
					efqdn.set("novaStatus", rs.getString("nova_disable_status"));
					result.add(efqdn);
				}
				return result;
			}, findSql, parseId(groupid, "group id"));
			return fqdns == null ? new ArrayList<Entity>() : fqdns;
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying hosts to be rescheduled from DB: "+e.getMessage());
			throw e;
		}
	}
	
	public static List<Entity> getTriggeredGroups() throws Exception {
		LOG.INFO(MafDao.class, "Fetching all the groups triggered in the previous shark runs.");
		String findSql="select id, cr_transaction_id, cr from reparo_maf_schedule where status=? and date_modified >= now() - interval 14 day";
		try {
			List<Entity> groups = DBAccess.query(rs -> {
				List<Entity> result = new ArrayList<Entity>();
				while (rs.next()) {
					Entity group = new Entity(Entity.MAF_SERVICE, "dbrecord", rs.getString("id"));
					group.set("groupid", Integer.toString(rs.getInt("id")));
					group.set("cr_trans_id", rs.getString("cr_transaction_id"));
					group.set("cr", rs.getString("cr"));
					result.add(group);
				}
				return result;
			}, findSql, "triggered");
			return groups == null ? new ArrayList<Entity>() : groups;
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying triggered groups from DB: "+e.getMessage());
			throw e;
		}
	}
	
	public static List<Entity> getTriggeredHosts(String groupid) throws Exception {
		LOG.INFO(MafDao.class, "Fetching all the hosts per triggered group");
		String findSql="select assetid, reparo_job_id from reparo_maf_nodes where schedule_id = ? and reparo_job_id is not null";
		try {
			List<Entity> fqdnList = DBAccess.query(rs -> {
				List<Entity> result = new ArrayList<Entity>();
				while (rs.next()) {
					Entity fqdn = new Entity(Entity.MAF_SERVICE, "dbrecord", rs.getString("assetid"));
					fqdn.set("asset", rs.getString("assetid"));
					fqdn.set("jobid", rs.getString("reparo_job_id"));
					result.add(fqdn);
				}
				return result;
			}, findSql, parseId(groupid, "group id"));
			return fqdnList == null ? new ArrayList<Entity>() : fqdnList;
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying hosts per triggered group from DB: "+e.getMessage());
			throw e;
		}
	}
	
	public static String getPoolsToSkip(String fqdn) throws Exception {
		LOG.INFO(MafDao.class, "Fetching pool details");
		String findSql="select j.skip_pools from reparo_maf_jobs j LEFT JOIN reparo_maf_schedule s on j.id=s.job_id LEFT JOIN "
				+ "reparo_maf_nodes n on s.id=n.schedule_id where n.fqdn = ? and n.enabled=?";
		try {
			return DBAccess.query(rs -> rs.next() ? rs.getString("skip_pools") : null, findSql, fqdn, "1");
			
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying pool details from DB: "+e.getMessage());
			throw e;
		}
	}
	
	public static String getPoolsToSkipByJob(String jobid) throws Exception {
		LOG.INFO(MafDao.class, "Fetching pool details");
		String findSql="select skip_pools from reparo_maf_jobs where id=?";
		try {
			return DBAccess.query(rs -> rs.next() ? rs.getString("skip_pools") : null, findSql, parseId(jobid, "job id"));
			
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying pool details from DB: "+e.getMessage());
			throw e;
		}
	}
	
	public static String getShutdownOption(String asset) throws Exception {
		LOG.INFO(MafDao.class, "Fetching shutdown option");
		String findSql="select j.shutdown_option from reparo_maf_jobs j LEFT JOIN reparo_maf_schedule s on j.id=s.job_id LEFT JOIN "
				+ "reparo_maf_nodes n on s.id=n.schedule_id where n.assetid = ? and n.enabled=?";
		try {
			return DBAccess.query(rs -> rs.next() ? rs.getString("shutdown_option") : null, findSql, asset, "1");
			
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying shutdown option from DB: "+e.getMessage());
			throw e;
		}
	}
	
	public static String getJobShutdownOption(String jid) throws Exception {
		LOG.INFO(MafDao.class, "Fetching shutdown option");
		String findSql="select shutdown_option from reparo_maf_jobs where id = ?";
		try {
			return DBAccess.query(rs -> rs.next() ? rs.getString("shutdown_option") : null, findSql, parseId(jid, "jid"));
			
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying shutdown option from DB: "+e.getMessage());
			throw e;
		}
	}
	
	public static String getExistingJobid(String name, String description) throws Exception {
		//pick the latest job
		String findSql="select id from reparo_maf_jobs where name=? and description=? and (status is null or status in (?,?)) order by date_created desc";
		try {
			return DBAccess.query(rs -> {
				String id = null;
				while (rs.next()) {
					id = rs.getString("id");
					break;
				}
				return id;
			}, findSql, name, description, "scheduled", "inprogress");
			
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying jobid from DB: "+e.getMessage());
			throw e;
		}
	}
	
	public static String getExistingJobDuration(String jobid) throws Exception {
		String findSql="select schedule_duration_min from reparo_maf_schedule where job_id=?";
		try {
			return DBAccess.query(rs -> {
				String duration = null;
				while (rs.next()) {
					duration = rs.getString("schedule_duration_min");
					break;
				}
				return duration;
			}, findSql, parseId(jobid, "job id"));
			
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying duration from DB: "+e.getMessage());
			throw e;
		}
	}
	
	public static int hasEnabledHosts(String jobid) throws Exception {
		String findSql="select n.assetid from reparo_maf_nodes n INNER JOIN reparo_maf_schedule s on n.schedule_id = s.id "
				+ "where s.job_id=? and s.status in (?,?,?) and n.enabled=?";
		int count = 0;
		try {
			LOG.INFO(MafDao.class, "Fetching enabled hosts from job: " + jobid);
			Integer countResult = DBAccess.query(rs -> {
				int result = 0;
				while (rs.next()) {
					result++;
				}
				return result;
			}, findSql, parseId(jobid, "job id"), "scheduled", "validated", "triggered", "1");
			if (countResult != null) {
				count = countResult.intValue();
			}
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failed to fetch enabled hosts."+e.getMessage());
			//throw e;
		}
		return count;	
	}
	
	public static List<Entity> getRescheduledAssets(String jobid) throws Exception {
		String findSql="select n.assetid,n.maintenance_type_id, n.tess_jira, n.fqdn, n.az, n.type, n.reserved_resource from reparo_maf_nodes n LEFT JOIN reparo_maf_schedule s on n.schedule_id=s.id where s.job_id=? and n.status in (?,?)";
		try {
			List<Entity> assetList = DBAccess.query(rs -> {
				List<Entity> result = new ArrayList<Entity>();
				while (rs.next()) {
					Entity asset = new Entity(Entity.MAF_SERVICE, "dbrecord", rs.getString("assetid"));
					asset.set("assetid", rs.getString("assetid"));
					asset.set("maintid", rs.getString("maintenance_type_id"));
					asset.set("tessjira", rs.getString("tess_jira"));
					asset.set("fqdn", rs.getString("fqdn"));
					asset.set("az", rs.getString("az"));
					asset.set("type", rs.getString("type"));
					asset.set("rr", rs.getString("reserved_resource"));
					result.add(asset);
				}
				return result;
			}, findSql, parseId(jobid, "job id"), "rescheduled", "failed");
			return assetList == null ? new ArrayList<Entity>() : assetList;
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying rescheduled assets from DB: "+e.getMessage());
			throw e;
		}
	}
	
	public static List<Entity> getAssetEntitiesOfType(String jobid, String type, String enabled) throws Exception {
		String findSql="select n.assetid, n.fqdn, n.maintenance_type_id from reparo_maf_nodes n LEFT JOIN reparo_maf_schedule s on n.schedule_id=s.id where s.job_id=? and n.type=? and n.enabled=?";
		try {
			List<Entity> assetList = DBAccess.query(rs -> {
				List<Entity> result = new ArrayList<Entity>();
				while (rs.next()) {
					Entity asset = new Entity(Entity.MAF_SERVICE, "dbrecord", rs.getString("assetid"));
					asset.set("assetid", rs.getString("assetid"));
					asset.set("maintid", rs.getString("maintenance_type_id"));
					asset.set("fqdn", rs.getString("fqdn"));
					result.add(asset);
				}
				return result;
			}, findSql, parseId(jobid, "job id"), type, enabled);
			return assetList == null ? new ArrayList<Entity>() : assetList;
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying asset entities of type " + type + " from DB: "+e.getMessage());
			throw e;
		}
	}
	
	public static List<Entity> getLiveAssetEntities(String jobid, String enabled) throws Exception {
		String findSql="select n.assetid, n.fqdn, n.type, n.maintenance_type_id from reparo_maf_nodes n LEFT JOIN reparo_maf_schedule s on n.schedule_id=s.id where s.job_id=? and n.enabled=?";
		try {
			List<Entity> assetList = DBAccess.query(rs -> {
				List<Entity> result = new ArrayList<Entity>();
				while (rs.next()) {
					if (StringUtils.equalsIgnoreCase(rs.getString("type"), "Warmcache")) {
						continue;
					}
					Entity asset = new Entity(Entity.MAF_SERVICE, "dbrecord", rs.getString("assetid"));
					asset.set("assetid", rs.getString("assetid"));
					asset.set("maintid", rs.getString("maintenance_type_id"));
					asset.set("fqdn", rs.getString("fqdn"));
					result.add(asset);
				}
				return result;
			}, findSql, parseId(jobid, "job id"), enabled);
			return assetList == null ? new ArrayList<Entity>() : assetList;
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying live asset entities from DB: "+e.getMessage());
			throw e;
		}
	}
	
	public static List<String> getAssetsOfType(String jobid, String type, String enabled) throws Exception {
		String findSql="select n.assetid from reparo_maf_nodes n LEFT JOIN reparo_maf_schedule s on n.schedule_id=s.id where s.job_id=? and n.type=? and n.enabled=?";
		try {
			List<String> assetList = DBAccess.query(rs -> {
				List<String> result = new ArrayList<String>();
				while (rs.next()) {
					result.add(rs.getString("assetid"));
				}
				return result;
			}, findSql, parseId(jobid, "job id"), type, enabled);
			return assetList == null ? new ArrayList<String>() : assetList;
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying assets of type " + type + " from DB: "+e.getMessage());
			throw e;
		}
	}
	
	public static HashMap<String, String> getAssetFqdnsOfType(String jobid, String type, String enabled) throws Exception {
		String findSql="select n.assetid, n.fqdn from reparo_maf_nodes n LEFT JOIN reparo_maf_schedule s on n.schedule_id=s.id where s.job_id=? and n.type=? and n.enabled=?";
		try {
			HashMap<String, String> assetList = DBAccess.query(rs -> {
				HashMap<String, String> result = new HashMap<String, String>();
				while (rs.next()) {
					result.put(rs.getString("assetid"),rs.getString("fqdn"));
				}
				return result;
			}, findSql, parseId(jobid, "job id"), type, enabled);
			return assetList == null ? new HashMap<String, String>() : assetList;
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying assets of type " + type + " from DB: "+e.getMessage());
			throw e;
		}
	}
	
	public static List<String> getAssetsOfTypeRR(String jobid, String type, boolean storage) throws Exception {
		String where = "";
		if (storage) {
			where += " and n.reserved_resource='RR-Storage'";
		} else  {
			where += " and n.reserved_resource <> 'RR-Storage'";
		}
		String findSql="select n.assetid from reparo_maf_nodes n LEFT JOIN reparo_maf_schedule s on n.schedule_id=s.id where s.job_id=? and n.type=?" + where;
		try {
			List<String> assetList = DBAccess.query(rs -> {
				List<String> result = new ArrayList<String>();
				while (rs.next()) {
					result.add(rs.getString("assetid"));
				}
				return result;
			}, findSql, parseId(jobid, "job id"), type);
			return assetList == null ? new ArrayList<String>() : assetList;
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying assets of type " + type + " from DB: "+e.getMessage());
			throw e;
		}
	}
	
	public static List<String> getLiveAssetsOfRR(String jobid, String type, String rr) throws Exception {
		String findSql="select n.assetid from reparo_maf_nodes n LEFT JOIN reparo_maf_schedule s on n.schedule_id=s.id where s.job_id=? "
				+ "and n.type=? and n.reserved_resource=?";
		try {
			List<String> assetList = DBAccess.query(rs -> {
				List<String> result = new ArrayList<String>();
				while (rs.next()) {
					result.add(rs.getString("assetid"));
				}
				return result;
			}, findSql, parseId(jobid, "job id"), type, rr);
			return assetList == null ? new ArrayList<String>() : assetList;
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying live assets of RR " + rr + " from DB: "+e.getMessage());
			throw e;
		}
	}
	
	public static List<String> getLiveFqdnsOfRR(String jobid, String type, String rr) throws Exception {
		String findSql="select n.fqdn from reparo_maf_nodes n LEFT JOIN reparo_maf_schedule s on n.schedule_id=s.id where s.job_id=? "
				+ "and n.type=? and n.reserved_resource=?";
		try {
			List<String> fqdnList = DBAccess.query(rs -> {
				List<String> result = new ArrayList<String>();
				while (rs.next()) {
					result.add(rs.getString("fqdn"));
				}
				return result;
			}, findSql, parseId(jobid, "job id"), type, rr);
			return fqdnList == null ? new ArrayList<String>() : fqdnList;
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying live fqdns of RR " + rr + " from DB: "+e.getMessage());
			throw e;
		}
	}
	
	public static List<String> getHadoopDecommedAssets(String jobid) throws Exception {
		String findSql="select n.assetid from reparo_maf_nodes n LEFT JOIN reparo_maf_schedule s on n.schedule_id=s.id LEFT JOIN "
				+ "reparo_maf_jobs j on s.job_id=j.id where j.id=? and j.decom_type=? and s.status in (?,?) and n.type=? and "
				+ "n.reserved_resource=? and n.status is null and n.enabled=?";
		try {
			List<String> assetList = DBAccess.query(rs -> {
				List<String> result = new ArrayList<String>();
				while (rs.next()) {
					result.add(rs.getString("assetid"));
				}
				return result;
			}, findSql, parseId(jobid, "job id"), "fulldecom", "scheduled", "validated", "Baremetal", "RR-Hadoop", "1");
			return assetList == null ? new ArrayList<String>() : assetList;
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying decommed hadoop assets from DB: "+e.getMessage());
			throw e;
		}
	}
	
	public static List<String> getUnrecommedAssets(String jobid) throws Exception {
		String findSql="select n.assetid from reparo_maf_nodes n LEFT JOIN reparo_maf_schedule s on n.schedule_id=s.id LEFT JOIN "
				+ "reparo_maf_jobs j on s.job_id=j.id where j.id=? and n.type=? and n.reserved_resource=? and n.enabled=? and "
				+ "n.recom_status is null";
		try {
			List<String> assetList = DBAccess.query(rs -> {
				List<String> result = new ArrayList<String>();
				while (rs.next()) {
					result.add(rs.getString("assetid"));
				}
				return result;
			}, findSql, parseId(jobid, "job id"), "Baremetal", "RR-Hadoop", "0");
			return assetList == null ? new ArrayList<String>() : assetList;
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying unrecommed hadoop assets from DB: "+e.getMessage());
			throw e;
		}
	}
	
	public static HashMap<String, String> getAssetsToBeUncordoned(String jobid) throws Exception {
		String findSql="select n.assetid, n.tess_jira from reparo_maf_nodes n LEFT JOIN reparo_maf_schedule s on n.schedule_id=s.id where s.job_id=? and n.type=?";
		try {
			HashMap<String, String> assetList = DBAccess.query(rs -> {
				HashMap<String, String> result = new HashMap<String, String>();
				while (rs.next()) {
					result.put(rs.getString("assetid"), rs.getString("tess_jira"));
				}
				return result;
			}, findSql, parseId(jobid, "job id"), "TessNode");
			return assetList == null ? new HashMap<String, String>() : assetList;
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying live tess assets from DB: "+e.getMessage());
			throw e;
		}
	}
	
	public static List<Entity> getMafJobs(String user, String status, String days) throws Exception {
		LOG.INFO(MafDao.class, "Fetching all MAF jobs created by: " + user);
		String where = "";
		if (StringUtils.isNotBlank(user)) {
			if (PaasContext.getSetProperty("maf.dcts.accesslist").contains(user)) {
				where += "created_by in (";
				HashSet<String> dctsUsers = PaasContext.getSetProperty("maf.dcts.accesslist");
				for(String duser : dctsUsers) {
					where += "'"+duser+"', ";
				}
				where += "'test')";
			} else if (PaasContext.getSetProperty("maf.irt.accesslist").contains(user)) {
				where += "created_by in (";
				HashSet<String> irtUsers = PaasContext.getSetProperty("maf.irt.accesslist");
				for(String iuser : irtUsers) {
					where += "'"+iuser+"', ";
				}
				where += "'test')";
			} else {
				where += "created_by="+"'"+user+"'";
			}
		}
		if (StringUtils.isNotBlank(status) && !StringUtils.equalsIgnoreCase(status, "all")) {
			if (StringUtils.isNotBlank(where)) {
				where += " and ";
			}
			if (StringUtils.equalsIgnoreCase(status, "scheduled")) {
				where += "(status is null or status="+"'"+status+"')";
			} else {
				where += "status="+"'"+status+"'";
			}
		}
		if (StringUtils.isNotBlank(days) && !StringUtils.equalsIgnoreCase(days, "all")) {
			if (StringUtils.isNotBlank(where)) {
				where += " and ";
			}
			where += "date_created >= now() - interval "+days+" day";
		}
		String findSql="select id, name, description, date_created, created_by, status, cancel_reason from reparo_maf_jobs where " + where;
		
		try {
			List<Entity> jobList = DBAccess.query(rs -> {
				List<Entity> result = new ArrayList<Entity>();
				while (rs.next()) {
					Entity job = new Entity(Entity.MAF_SERVICE, "dbrecord", rs.getString("id"));
					String jid = rs.getString("id");
					String start = DBAccess.query(innerRs -> {
						String startValue = null;
						while (innerRs.next()) {
							if (innerRs.getTimestamp("schedule_start") != null) {
								startValue = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date(innerRs.getTimestamp("schedule_start").getTime()));
							}
							break;
						}
						return startValue;
					}, "select schedule_start from reparo_maf_schedule where job_id=? order by schedule_start asc", jid);
					job.set("id", jid);
					job.set("name", rs.getString("name"));
					job.set("description", rs.getString("description"));
					job.set("date_created", new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date(rs.getTimestamp("date_created").getTime())));
					job.set("created_by", rs.getString("created_by"));
					job.set("status", rs.getString("status"));
					job.set("cancel_reason", rs.getString("cancel_reason"));
					job.set("start", start);
					result.add(job);
				}
				return result;
			}, findSql);
			return jobList == null ? new ArrayList<Entity>() : jobList;
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying MAF jobs created by: " + user + " from DB: "+e.getMessage());
			throw e;
		}
	}
	
	public static HashMap<String, String> getMaintTypesForUI() throws Exception {
		String findSql="select id, name from reparo_maf_maintenance_types where id not in (0,2,4,7,10)";
		try {
			LOG.INFO(MafDao.class, "Fetching maintenance types from DB");
			HashMap<String, String> hm = DBAccess.query(rs -> {
				HashMap<String, String> result = new HashMap<String, String>();
				while (rs.next()) {
					result.put(rs.getString("id"), rs.getString("name"));
				}
				return result;
			}, findSql);
			return hm == null ? new HashMap<String, String>() : hm;
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying maintenance types from DB: "+e.getMessage());
			throw e;
		}
	}
	
	public static void cancelSchedule(String jobid) throws Exception {
		String insertSql="update reparo_maf_schedule set status=?, date_modified=? where job_id=? and status in (?,?)";
		
		Calendar c = Calendar.getInstance();
		Date modifiedDate = c.getTime();
		try {
			int rowsUpdated = DBAccess.update(insertSql, "canceled", new java.sql.Timestamp(modifiedDate.getTime()), parseId(jobid, "job id"), "scheduled", "validated");
			if (rowsUpdated <= 0) {
				throw new Exception("Failed to cancel schedule. no rows updated for jobid=" + jobid);
			}
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failed to cancel schedule."+e.getMessage());
			//throw e;
		}
	}
	
	public static void enableSchedule(String jobid, Timestamp start) throws Exception {
		String updateSql="update reparo_maf_schedule set status=?, schedule_start=?, date_modified=? where job_id=?";
		
		Calendar c = Calendar.getInstance();
		Date modifiedDate = c.getTime();
		try {
			int rowsUpdated = DBAccess.update(updateSql, "scheduled", start, new java.sql.Timestamp(modifiedDate.getTime()), parseId(jobid, "job id"));
			if (rowsUpdated <= 0) {
				throw new Exception("Failed to enable schedule. no rows updated for jobid=" + jobid);
			}
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failed to enable schedule."+e.getMessage());
			//throw e;
		}
	}
	
	public static void disableHosts(String jobid, String reason) throws Exception {
		String insertSql="update reparo_maf_nodes n INNER JOIN reparo_maf_schedule s on n.schedule_id = s.id "
				+ "set n.status=?, n.date_modified=?, n.enabled=?, n.reschedule_reason=? where s.job_id=? and n.status is null and n.enabled=?";
		
		Calendar c = Calendar.getInstance();
		Date modifiedDate = c.getTime();
		try {
			int rowsUpdated = DBAccess.update(insertSql, "canceled", new java.sql.Timestamp(modifiedDate.getTime()), "0", reason, parseId(jobid, "job id"), "1");
			if (rowsUpdated <= 0) {
				throw new Exception("Failed to disable hosts. no rows updated for jobid=" + jobid);
			}
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failed to disable hosts."+e.getMessage());
			//throw e;
		}
	}
	
	public static void disableAsset(String jobid, String assetid) throws Exception {
		String insertSql="update reparo_maf_nodes n INNER JOIN reparo_maf_schedule s on n.schedule_id = s.id "
				+ "set n.status=?, n.date_modified=?, n.enabled=? where s.job_id=? and n.assetid=? and n.status is null and n.enabled=?";
		
		Calendar c = Calendar.getInstance();
		Date modifiedDate = c.getTime();
		try {
			int rowsUpdated = DBAccess.update(insertSql, "canceled", new java.sql.Timestamp(modifiedDate.getTime()), "0", parseId(jobid, "job id"), assetid, "1");
			if (rowsUpdated <= 0) {
				throw new Exception("Failed to disable asset. no rows updated for jobid=" + jobid + ", assetid=" + assetid);
			}
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failed to disable asset."+e.getMessage());
			//throw e;
		}
	}
	
	public static void enableHosts(String jobid) throws Exception {
		String insertSql="update reparo_maf_nodes n INNER JOIN reparo_maf_schedule s on n.schedule_id = s.id "
				+ "set n.status=?, n.date_modified=?, n.enabled=?, n.reschedule_reason=? where s.job_id=? and n.status in (?,?) and n.enabled=?";
		
		Calendar c = Calendar.getInstance();
		Date modifiedDate = c.getTime();
		try {
			int rowsUpdated = DBAccess.update(insertSql, null, new java.sql.Timestamp(modifiedDate.getTime()), "1", null, parseId(jobid, "job id"), "canceled", "rescheduled", "0");
			if (rowsUpdated <= 0) {
				throw new Exception("Failed to enable hosts. no rows updated for jobid=" + jobid);
			}
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failed to enable hosts."+e.getMessage());
			//throw e;
		}
	}
	
	public static void cancelJob(String jid, String status, String reason, Timestamp dueDate) throws Exception {
		String updateSql="update reparo_maf_jobs set status=?, cancel_reason=?, rollback_due_date=?  where id=?";
		
		try {
			int rowsUpdated = DBAccess.update(updateSql, status, reason, dueDate, parseId(jid, "jid"));
			if (rowsUpdated <= 0) {
				throw new Exception("Failure canceling the job " + jid + ". no rows updated");
			}
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure canceling the job " + jid + ". " + e.getMessage());
			//throw e;
		}
	}
	
	public static void clearJobRollbackDueDate(String jid) throws Exception {
		String updateSql="update reparo_maf_jobs set rollback_due_date=? where id=?";
		
		try {
			int rowsUpdated = DBAccess.update(updateSql, null, parseId(jid, "jid"));
			if (rowsUpdated <= 0) {
				throw new Exception("Failure clearing due date for job " + jid + ". no rows updated");
			}
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure clearing due date for job " + jid + ". " + e.getMessage());
			//throw e;
		}
	}
	
	public static int hasScheduledHosts(String jobid) throws Exception {
		String findSql="select n.assetid from reparo_maf_nodes n INNER JOIN reparo_maf_schedule s on n.schedule_id = s.id "
				+ "where s.job_id=? and s.status in (?,?) and n.status is null and n.enabled=?";
		int count = 0;
		try {
			LOG.INFO(MafDao.class, "Fetching enabled hosts from job: " + jobid);
			Integer countResult = DBAccess.query(rs -> {
				int result = 0;
				while (rs.next()) {
					result++;
				}
				return result;
			}, findSql, parseId(jobid, "job id"), "scheduled", "validated", "1");
			if (countResult != null) {
				count = countResult.intValue();
			}
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failed to fetch enabled hosts."+e.getMessage());
			//throw e;
		}
		return count;	
	}
	
	public static HashMap<String, String> getDefaultRules() throws Exception {
		String findSql="select annotation_attribute, max_down_pods from reparo_maf_rules where namespace is null and annotation_value=?";
		try {
			HashMap<String, String> rules = DBAccess.query(rs -> {
				HashMap<String, String> result = new HashMap<String, String>();
				while (rs.next()) {
					result.put(rs.getString("annotation_attribute"), rs.getString("max_down_pods"));
				}
				return result;
			}, findSql, "default");
			return rules == null ? new HashMap<String, String>() : rules;
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying default rules from DB: "+e.getMessage());
			throw e;
		}
	}
	
	public static String getMatchingRule(String namespace, String attr, String value) throws Exception {
		String findSql="select max_down_pods from reparo_maf_rules where namespace=? and annotation_attribute=? and annotation_value=?";
		try {
			return DBAccess.query(rs -> rs.next() ? rs.getString("max_down_pods") : null, findSql, namespace, attr, value);
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying matching rule from DB: "+e.getMessage());
			throw e;
		}
	}
	
	public static List<String> getTessBlacklist() throws Exception {
		LOG.INFO(MafDao.class, "Fetching the blacklisted Tess data");
		String findSql="select type, value from reparo_maf_tess_blacklist";
		try {
			List<String> dataList = DBAccess.query(rs -> {
				List<String> result = new ArrayList<String>();
				while (rs.next()) {
					result.add(rs.getString("type") + "/" + rs.getString("value"));
				}
				return result;
			}, findSql);
			return dataList == null ? new ArrayList<String>() : dataList;
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying blacklisted Tess data from DB: "+e.getMessage());
			throw e;
		}
	}
	
	public static void recordSharkTiming(String name) throws Exception {
		String insertSql="insert into reparo_mf_shark_monitor(shark_name, start_time) values(?,?)";
		
		Calendar c = Calendar.getInstance();
		Date modifiedDate = c.getTime();
		try {
			int rowsUpdated = DBAccess.updateNewDB(insertSql, name, new java.sql.Timestamp(modifiedDate.getTime()));
            if (rowsUpdated <= 0) {
                throw new Exception("Failure recording shark start time for: " + name + " with response " +rowsUpdated);
            }
			LOG.INFO(MafDao.class, "Success recording shark start time for: " + name + " with response " +rowsUpdated);
			
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure recording shark start time for: " + name + ". " +e.getMessage());
			//throw e;
		}
	}
	
	public static void recordNudataJob(String jid, String vpc) throws Exception {
		String insertSql="insert into reparo_maf_nudata_jobs(njid, vpc, date_created) values(?,?,?)";
		
		Calendar c = Calendar.getInstance();
		Date modifiedDate = c.getTime();
		try {
			int rowsUpdated = DBAccess.update(insertSql, parseId(jid, "jid"), vpc, new java.sql.Timestamp(modifiedDate.getTime()));
			if (rowsUpdated <= 0) {
				throw new Exception("Failure recording nudata job: " + jid + ". no rows inserted");
			}
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure recording nudata job: " + jid + ". " +e.getMessage());
			//throw e;
		}
	}
	
	public static String getVpcForNudataJob(String njid) throws Exception {
		String findSql="select vpc from reparo_maf_nudata_jobs where njid=?";
		try {
			return DBAccess.query(rs -> rs.next() ? rs.getString("vpc") : null, findSql, parseId(njid, "njid"));
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying vpc from DB: "+e.getMessage());
			throw e;
		}
	}
	
	public static Entity getRackData(String rackid) throws Exception {
		String findSql="select * from reparo_maf_proactive_health_scan where rackid=?";
		try {
			return DBAccess.query(rs -> {
				Entity erack = null;
				while (rs.next()) {
					erack = new Entity(Entity.MAF_SERVICE, "dbrecord", rs.getString("rackid"));
					erack.set("rr", rs.getString("reserved_resource"));
					String sdate = null;
					if (rs.getTimestamp("latest_start_time") != null) {
						sdate = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date(rs.getTimestamp("latest_start_time").getTime()));
					}
					String edate = null;
					if (rs.getTimestamp("latest_end_time") != null) {
						edate = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date(rs.getTimestamp("latest_end_time").getTime()));
					}
					erack.set("last_run_start", sdate);
					erack.set("last_job", rs.getString("latest_job"));
					erack.set("last_run_end", edate);
					erack.set("last_status", rs.getString("latest_status"));
					erack.set("last_fpools", rs.getString("latest_failed_pools"));
					erack.set("failed_hms", rs.getString("failed_health_monitors"));
		        }
				return erack;
			}, findSql, rackid);
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying rack from DB: "+e.getMessage());
			throw e;
		}
	}
	
	public static void insertRack(String rackid, String rr, String jobid, String user) throws Exception {
		String insertSql="insert into reparo_maf_proactive_health_scan(rackid,reserved_resource,latest_job,latest_start_time,"
				+ "latest_triggered_by) values(?,?,?,?,?)";
		Calendar c = Calendar.getInstance();
		Date modifiedDate = c.getTime();
		
		try {
			int rowsUpdated = DBAccess.update(insertSql, rackid, rr, jobid, new java.sql.Timestamp(modifiedDate.getTime()), user);
			if (rowsUpdated <= 0) {
				throw new Exception("Failure inserting rack: " + rackid + ". no rows inserted");
			}
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure inserting rack: " + rackid + e.getMessage());
			//throw e;
		}
	}
	
	public static void updateRackJob(String rackid, String rr, String jobid, String user) throws Exception {
		String updateSql="update reparo_maf_proactive_health_scan set reserved_resource=?, latest_job=?, latest_start_time=?, "
				+ "latest_triggered_by=? where rackid=?";
		Calendar c = Calendar.getInstance();
		Date modifiedDate = c.getTime();
		try {
			int rowsUpdated = DBAccess.update(updateSql, rr, jobid, new java.sql.Timestamp(modifiedDate.getTime()), user, rackid);
			if (rowsUpdated <= 0) {
				throw new Exception("Failure updating rack in DB: no rows updated for rackid " + rackid);
			}
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure updating rack in DB: "+e.getMessage());
			//throw e;
		}
	}
	
	public static void updateJobCompleted(String rackid, String prevrun, String prevstatus, String prevfpools, 
			String lstatus, String latestfpools, String ostatus, String failedhms) throws Exception {
		String updateSql="update reparo_maf_proactive_health_scan set previous_run=?, previous_status=?, previous_failed_pools=?, "
				+ "latest_end_time=?, latest_status=?, latest_failed_pools=?, overall_status=?, failed_health_monitors=? where rackid=?";
		Calendar c = Calendar.getInstance();
		Date modifiedDate = c.getTime();
		try {
			Date pdate = null;
			SimpleDateFormat formatter2 = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
			if (prevrun != null) {
				pdate = formatter2.parse(prevrun);
			}
			int rowsUpdated = DBAccess.update(updateSql, (pdate != null) ? new java.sql.Timestamp(pdate.getTime()) : null,
					prevstatus, prevfpools, new java.sql.Timestamp(modifiedDate.getTime()), lstatus, latestfpools, ostatus,
					failedhms, rackid);
			if (rowsUpdated <= 0) {
				throw new Exception("Failure updating rack in DB: no rows updated for rackid " + rackid);
			}
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure updating rack in DB: "+e.getMessage());
			//throw e;
		}
	}
	
	public static List<Entity> getRacks(String status, boolean tess) throws Exception {
		LOG.INFO(MafDao.class, "Fetching all racks with status: " + status);
		
		String where = "";
		if (StringUtils.equalsIgnoreCase(status, "all")) {
			where += "overall_status is not null";
		} else  {
			where += "overall_status="+"'"+status+"'";
		}
		
		if (tess) {
			where += " and (reserved_resource like '%RR-TessIO%' or "
					+ "reserved_resource like '%RR-NuData%' or "
					+ "reserved_resource like '%RR-Pronto%' or "
					+ "reserved_resource like '%RR-VectorDB%' or "
					+ "reserved_resource like '%RR-NuSQL%' or "
					+ "reserved_resource like '%RR-Media%' or "
					+ "reserved_resource like '%RR-AI-superpod%' or "
					+ "reserved_resource like '%RR-CDTRW%' or "
					+ "reserved_resource like '%RR-Media-on-Edge%' or "
					+ "reserved_resource like '%RR-SDS%' or "
					+ "reserved_resource like '%RR-AI-eBay%' or "
					+ "reserved_resource like '%RR-TBZCloud%' or "
					+ "reserved_resource like '%RR-SLB%')";
		}
		
		String findSql="select * from reparo_maf_proactive_health_scan where " + where + " order by latest_end_time desc";
		try {
			return DBAccess.query(rs -> {
				List<Entity> rackList = new ArrayList<Entity>();
				while (rs.next()) {
					Entity erack = new Entity(Entity.MAF_SERVICE, "dbrecord", rs.getString("rackid"));
					erack.set("rack", rs.getString("rackid"));
					erack.set("rr", rs.getString("reserved_resource"));
					erack.set("last_job", rs.getString("latest_job"));
					String edate = null;
					if (rs.getTimestamp("latest_end_time") != null) {
						edate = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date(rs.getTimestamp("latest_end_time").getTime()));
					}
					erack.set("last_run_end", edate);
					erack.set("overall_status", rs.getString("overall_status"));
					erack.set("last_fpools", rs.getString("latest_failed_pools"));
					erack.set("failed_hms", rs.getString("failed_health_monitors"));
					rackList.add(erack);
				}
				return rackList;
			}, findSql);
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying racks with status: " + status + " from DB: "+e.getMessage());
			throw e;
		}
	}
	
	public static boolean tessFailureExists(String assetid, String callType) throws Exception {
		String findSql="select * from reparo_maf_scan_tess_failures where assetid=? and tess_call_type=?";
		try {
			Boolean exists = DBAccess.query(rs -> rs.next(), findSql, assetid, callType);
			return exists != null && exists.booleanValue();
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying tess failure: "+e.getMessage());
			//throw e;
		}
		return false;
	}
	
	public static void insertTessFailure(String assetid, String callType, String errmsg, String user) throws Exception {
		String insertSql="insert into reparo_maf_scan_tess_failures(assetid,tess_call_type,error_msg,last_identified,added_by) values(?,?,?,?,?)";
		Calendar c = Calendar.getInstance();
		Date modifiedDate = c.getTime();
		
		try {
			int rowsUpdated = DBAccess.update(insertSql, assetid, callType, errmsg, new java.sql.Timestamp(modifiedDate.getTime()), user);
			if (rowsUpdated <= 0) {
				throw new Exception("Failure inserting tess failure for: " + assetid + ". no rows inserted");
			}
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure inserting tess failure for: " + assetid + e.getMessage());
			//throw e;
		}
	}
	
	public static void updateTessFailure(String assetid, String callType, String errmsg, String user) throws Exception {
		String updateSql = "update reparo_maf_scan_tess_failures set error_msg=?,last_identified=?,added_by=? where assetid=? and tess_call_type=?";

		Calendar c = Calendar.getInstance();
		Date modifiedDate = c.getTime();
		try {
			int rowsUpdated = DBAccess.update(updateSql, errmsg, new java.sql.Timestamp(modifiedDate.getTime()), user, assetid, callType);
			if (rowsUpdated <= 0) {
				throw new Exception("Failure updating tess failure details: no rows updated for asset " + assetid);
			}
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure updating tess failure details: "+e.getMessage());
			//throw e;
		}
	}
	
	public static boolean poolExists(String pool, String domain) throws Exception {
		String findSql="select * from reparo_maf_unhealthy_pools where pool=? and domain=?";
		try {
			Boolean exists = DBAccess.query(rs -> rs.next(), findSql, pool, domain);
			return Boolean.TRUE.equals(exists);
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying pool: "+e.getMessage());
			//throw e;
		}
		return false;
	}
	
	public static void insertUnhealthyPool(String pool, String domain, String namespace, String type, String targeted, String threshold) throws Exception {
		String insertSql="insert into reparo_maf_unhealthy_pools(pool,domain,namespace,type,targeted,threshold,last_identified) values(?,?,?,?,?,?,?)";
		Calendar c = Calendar.getInstance();
		Date modifiedDate = c.getTime();
		
		try {
			int rowsUpdated = DBAccess.update(insertSql, pool, domain, namespace, type, targeted, threshold,
					new java.sql.Timestamp(modifiedDate.getTime()));
			if (rowsUpdated <= 0) {
				throw new Exception("Failure inserting unhealthy pool: " + pool + ". no rows inserted");
			}
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure inserting unhealthy pool: " + pool + e.getMessage());
			//throw e;
		}
	}
	
	public static void updatePoolLastIdentified(String pool, String domain, String targeted, String threshold) throws Exception {
		String updateSql = "update reparo_maf_unhealthy_pools set targeted=?,threshold=?,last_identified=? where pool=? and domain=?";

		Calendar c = Calendar.getInstance();
		Date modifiedDate = c.getTime();
		try {
			int rowsUpdated = DBAccess.update(updateSql, targeted, threshold, new java.sql.Timestamp(modifiedDate.getTime()), pool, domain);
			if (rowsUpdated <= 0) {
				throw new Exception("Failure updating pool last identified in DB: no rows updated for pool " + pool);
			}
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure updating pool last identified in DB: "+e.getMessage());
			//throw e;
		}
	}
	
	public static Entity getPoolDetails(String pool) throws Exception {
		String findSql="select * from reparo_maf_unhealthy_pools where pool=?";
		try {
			return DBAccess.query(rs -> {
				Entity epool = null;
				while (rs.next()) {
					epool = new Entity(Entity.MAF_SERVICE, "dbrecord", rs.getString("pool"));
					epool.set("domain", rs.getString("domain"));
					epool.set("namespace", rs.getString("namespace"));
					epool.set("type", rs.getString("type"));
					epool.set("targeted", rs.getString("targeted"));
					epool.set("threshold", rs.getString("threshold"));
					epool.set("users", rs.getString("users"));
					epool.set("jira", rs.getString("jira_project"));
		        }
				return epool;
			}, findSql, pool);
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying pool from DB: "+e.getMessage());
			throw e;
		}
	}
	
	public static List<Entity> getUnhealthyPools(String domain, String type) throws Exception {
		LOG.INFO(MafDao.class, "Fetching all unhealthy pools with domain: " + domain);
		String where = "";
		if (StringUtils.equalsIgnoreCase(domain, "all")) {
			where += "domain is not null";
		} else  {
			where += "domain="+"'"+domain+"'";
		}
		if (StringUtils.isNotBlank(type)) {
			where += " and type="+"'"+type+"'";
		}
		String findSql="select * from reparo_maf_unhealthy_pools where " + where + " order by last_identified desc";
		try {
			return DBAccess.query(rs -> {
				List<Entity> poolList = new ArrayList<Entity>();
				while (rs.next()) {
					Entity epool = new Entity(Entity.MAF_SERVICE, "dbrecord", rs.getString("pool"));
					epool.set("pool", rs.getString("pool"));
					epool.set("domain", rs.getString("domain"));
					epool.set("namespace", rs.getString("namespace"));
					epool.set("type", rs.getString("type"));
					epool.set("targeted", rs.getString("targeted"));
					epool.set("threshold", rs.getString("threshold"));
					epool.set("users", rs.getString("users"));
					epool.set("jira", rs.getString("jira_project"));
					epool.set("action", rs.getString("action"));
					String lidentified = null;
					if (rs.getTimestamp("last_identified") != null) {
						lidentified = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date(rs.getTimestamp("last_identified").getTime()));
					}
					String lnotified = null;
					if (rs.getTimestamp("last_notified") != null) {
						lnotified = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date(rs.getTimestamp("last_notified").getTime()));
					}
					epool.set("last_identified", lidentified);
					epool.set("last_notified", lnotified);
					poolList.add(epool);
				}
				return poolList;
			}, findSql);
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying unhealthy pools from DB: "+e.getMessage());
			throw e;
		}
	}
	
	public static void updatePoolDetails(String pool, String domain, String users, String jira, String action, Timestamp notified) throws Exception {
		String updateSql="update reparo_maf_unhealthy_pools set users=?, jira_project=?, action=?, "
				+ "last_notified=? where pool=? and domain=?";
		try {
			int rowsUpdated = DBAccess.update(updateSql, users, jira, action, notified, pool, domain);
			if (rowsUpdated <= 0) {
				throw new Exception("Failure updating pool details in DB: no rows updated for pool " + pool);
			}
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure updating pool details in DB: "+e.getMessage());
			//throw e;
		}
	}
	
	public static Entity getDecommedAssetDetails(String asset) throws Exception {
		String findSql="select n.status, j.id from reparo_maf_nodes n LEFT JOIN "
				+ "reparo_maf_schedule s on n.schedule_id = s.id LEFT JOIN reparo_maf_jobs j on "
				+ "s.job_id = j.id where n.assetid=? and n.enabled=? and n.recom_status is null";
		try {
			return DBAccess.query(rs -> {
				Entity easset = null;
				while (rs.next()) {
					easset = new Entity(Entity.MAF_SERVICE, "dbrecord", asset);
					easset.set("status", rs.getString("status"));
					easset.set("jobid", rs.getString("id"));
		        }
				return easset;
			}, findSql, asset, "0");
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying disabled decommed asset from DB: "+e.getMessage());
			throw e;
		}
	}
	
	public static void recordBreakfix(String asset, String breakfix) throws Exception {
		String insertSql="insert into reparo_maf_breakfix(assetid, breakfix, breakfix_status, date_created, date_modified) values(?,?,?,?,?)";
		
		Calendar c = Calendar.getInstance();
		Date modifiedDate = c.getTime();
		try {
			int rowsUpdated = DBAccess.update(insertSql, asset, breakfix, "open", new java.sql.Timestamp(modifiedDate.getTime()),
					new java.sql.Timestamp(modifiedDate.getTime()));
			if (rowsUpdated <= 0) {
				throw new Exception("Failure recording breakfix ticket. no rows inserted for asset " + asset);
			}
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure recording breakfix ticket."+e.getMessage());
			//throw e;
		}
	}
	
	public static void updateBreakfixStatus(String asset) throws Exception {
		String updateSql="update reparo_maf_breakfix set breakfix_status=?, date_modified=? where assetid=? and breakfix_status=?";
		
		Calendar c = Calendar.getInstance();
		Date modifiedDate = c.getTime();
		try {
			int rowsUpdated = DBAccess.update(updateSql, "closed", new java.sql.Timestamp(modifiedDate.getTime()), asset, "open");
			if (rowsUpdated <= 0) {
				throw new Exception("Failure updating breakfix status in DB: no rows updated for asset " + asset);
			}
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure updating breakfix status in DB: "+e.getMessage());
			//throw e;
		}
	}
	
	public static String getOpenTicket(String asset) throws Exception {
		String findSql="select breakfix from reparo_maf_breakfix where assetid=? and breakfix_status=?";
		try {
			return DBAccess.query(rs -> {
				String ticket = null;
				while (rs.next()) {
					ticket = rs.getString("breakfix");
		        }
				return ticket;
			}, findSql, asset, "open");
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying breakfix ticket from DB: "+e.getMessage());
			throw e;
		}
	}
	
	public static void recordNudataMarkdownJob(String jid, String ndjid) throws Exception {
		String updateSql="update reparo_maf_jobs set nudata_markdown_jobid=?,nudata_job_status=?,"
				+ "nudata_job_created=? where id=?";
		
		Calendar c = Calendar.getInstance();
		Date modifiedDate = c.getTime();
		
		try {
			int rowsUpdated = DBAccess.update(updateSql, ndjid, "markdown_inprogress", new java.sql.Timestamp(modifiedDate.getTime()), parseId(jid, "jid"));
			if (rowsUpdated <= 0) {
				throw new Exception("Failure updating nudata jobid for " + jid + ". no rows updated");
			}
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure updating nudata jobid for " + jid + ". " + e.getMessage());
			//throw e;
		}
	}
	
	public static String getNudataMarkdownJobsByMafJobid(String jobid) throws Exception {
		LOG.INFO(MafDao.class, "Fetching the nudata markdown jobs for MAF job " + jobid);
		
		String findSql="select nudata_markdown_jobid from reparo_maf_jobs where nudata_job_status in (?,?,?,?) and id=?";
		
		try {
			return DBAccess.query(rs -> {
				String jobList = null;
				while (rs.next()) {
					jobList = rs.getString("nudata_markdown_jobid");
				}
				return jobList;
			}, findSql, "markdown_inprogress", "markdown_completed", "markdown_failed", "markdown_timeout", parseId(jobid, "job id"));
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying nudata markdown jobs from DB: "+e.getMessage());
			throw e;
		}
	}
	
	public static HashMap<String, String> getNudataMarkdownJobs() throws Exception {
		LOG.INFO(MafDao.class, "Fetching all the nudata markdown jobs scheduled in the next 10 mins");
		
		String findSql="select j.id, j.nudata_markdown_jobid from reparo_maf_jobs j INNER JOIN reparo_maf_schedule s on s.job_id=j.id "
				+ "where j.healthcheck_option is null and s.status in (?,?) and j.nudata_job_status=? and s.schedule_start > now() and s.schedule_start <= now() + interval 10 minute";
		
		try {
			return DBAccess.query(rs -> {
				HashMap<String, String> jobList = new HashMap<String, String>();
				while (rs.next()) {
					String jobid = rs.getString("id");
					String ndjid = rs.getString("nudata_markdown_jobid");
					if (!jobList.containsKey(jobid)) {
						jobList.put(jobid,ndjid);
					}
				}
				return jobList;
			}, findSql, "scheduled", "validated", "markdown_inprogress");
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying drained tess jobs scheduled in the next 10 mins from DB: "+e.getMessage());
			throw e;
		}
	}
	
	public static Entity getMarkedDownAssetDetails(String fqdn) throws Exception {
		LOG.INFO(MafDao.class, "Fetching the details of marked down nudata node: " + fqdn);
		
		String findSql="select n.assetid, n.status, j.id, j.created_by from reparo_orch.reparo_maf_nodes n "
				+ "left join reparo_orch.reparo_maf_schedule s on n.schedule_id=s.id "
				+ "left join reparo_orch.reparo_maf_jobs j on s.job_id=j.id "
				+ "where n.fqdn=? order by n.date_created desc";
		
		try {
			return DBAccess.query(rs -> {
				Entity easset = null;
				while (rs.next()) {
					easset = new Entity(Entity.MAF_SERVICE, "dbrecord", fqdn);
					easset.set("assetid", rs.getString("assetid"));
					easset.set("fqdn", fqdn);
					String status = rs.getString("status");
					if (StringUtils.isBlank(status)) {
						status = "scheduled";
					}
					easset.set("status", status);
					easset.set("jobid", rs.getString("id"));
					easset.set("owner", rs.getString("created_by"));
					break;
				}
				return easset;
			}, findSql, fqdn);
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying details of marked down nudata node " + fqdn + " from DB: "+e.getMessage());
			throw e;
		}
	}
	
	public static void updateNudataJobStatus(String jobid, String status) throws Exception {
		String updateSql="update reparo_maf_jobs set nudata_job_status=? where id=?";
		
		try {
			int rowsUpdated = DBAccess.update(updateSql, status, parseId(jobid, "job id"));
			if (rowsUpdated <= 0) {
				throw new Exception("Failure updating nudata job status in DB: no rows updated for job " + jobid);
			}
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure updating nudata job status in DB: "+e.getMessage());
			//throw e;
		}
	}
	
	public static List<String> getCompletedNudataJobs() throws Exception {
		LOG.INFO(MafDao.class, "Fetching nudata jobs completed in last 20 mins");
		
		String findSql="select j.id from reparo_maf_jobs j INNER JOIN reparo_maf_schedule s on s.job_id=j.id "
				+ "where j.nudata_job_status=? and s.status=?";
		try {
			return DBAccess.query(rs -> {
				List<String> jobs = new ArrayList<String>();
				while (rs.next()) {
					String jobid = rs.getString("id");
					if (!jobs.contains(jobid)) {
						jobs.add(jobid);
					}
				}
				return jobs;
			}, findSql, "markdown_completed", "completed");
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying completed nudata jobs from DB: "+e.getMessage());
			throw e;
		}
	}
	
	public static void recordNudataMarkupJob(String jid, String ndjid) throws Exception {
		String updateSql="update reparo_maf_jobs set nudata_markup_jobid=?,nudata_job_status=?,"
				+ "nudata_job_created=? where id=?";
		
		Calendar c = Calendar.getInstance();
		Date modifiedDate = c.getTime();
		
		try {
			int rowsUpdated = DBAccess.update(updateSql, ndjid, "markup_inprogress", new java.sql.Timestamp(modifiedDate.getTime()), parseId(jid, "jid"));
			if (rowsUpdated <= 0) {
				throw new Exception("Failure updating nudata jobid for " + jid + ". no rows updated");
			}
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure updating nudata jobid for " + jid + ". " + e.getMessage());
			//throw e;
		}
	}
	
	public static List<Entity> getNudataMarkupJobs() throws Exception {
		LOG.INFO(MafDao.class, "Fetching all the nudata markup jobs");
		
		String findSql="select j.id, j.nudata_markup_jobid, j.nudata_job_created from reparo_maf_jobs j INNER JOIN reparo_maf_schedule s on "
				+ "s.job_id=j.id where j.nudata_job_status=?";
		
		try {
			return DBAccess.query(rs -> {
				List<String> jobs = new ArrayList<String>();
				List<Entity> jobList = new ArrayList<Entity>();
				while (rs.next()) {
					String jobid = rs.getString("id");
					String ndjid = rs.getString("nudata_markup_jobid");
					String ts = "";
					if (rs.getTimestamp("nudata_job_created") != null) {
						ts = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date(rs.getTimestamp("nudata_job_created").getTime()));
					}
					if (!jobs.contains(jobid)) {
						jobs.add(jobid);
						
						Entity ejob = new Entity(Entity.MAF_SERVICE, "dbrecord", jobid);
						ejob.set("jid", jobid);
						ejob.set("ndjid", ndjid);
						ejob.set("ts", ts);
						jobList.add(ejob);
					}
				}
				return jobList;
			}, findSql, "markup_inprogress");
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying nudata markup jobs from DB: "+e.getMessage());
			throw e;
		}
	}
	
	public static String getNudataJobStatus(String jobid) throws Exception {
		LOG.INFO(MafDao.class, "Fetching nudata job status for " + jobid);
		
		String findSql="select nudata_job_status from reparo_maf_jobs where id=?";
		try {
			return DBAccess.query(rs -> {
				String status = null;
				while (rs.next()) {
					status = rs.getString("nudata_job_status");
				}
				return status;
			}, findSql, parseId(jobid, "job id"));
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying nudata job status from DB: "+e.getMessage());
			throw e;
		}
	}
	
	public static List<Entity> getRecentMafJobs() throws Exception {
		LOG.INFO(MafDao.class, "Fetching maf jobs from last 14d");
		
		String findSql="select j.id,j.decom_type,j.nudata_markdown_jobid,min(s.schedule_start) schedule_start "
				+ "from reparo_maf_jobs j left join reparo_maf_schedule s on s.job_id=j.id "
				+ "where (j.status is null or j.status in (?,?)) and j.date_created >= now() - interval 14 day "
				+ "group by j.id,j.decom_type,j.nudata_markdown_jobid";
		try {
			return DBAccess.query(rs -> {
				List<Entity> jobs = new ArrayList<Entity>();
				while (rs.next()) {
					String jobid = rs.getString("id");
					Entity ejob = new Entity(Entity.MAF_SERVICE, "dbrecord", jobid);
					ejob.set("jid", jobid);
					ejob.set("decom_type", rs.getString("decom_type"));
					ejob.set("ndjid", rs.getString("nudata_markdown_jobid"));
					Timestamp scheduleStart = rs.getTimestamp("schedule_start");
					ejob.set("schedule_start", scheduleStart == null ? null : String.valueOf(scheduleStart.getTime()));
					jobs.add(ejob);
				}
				return jobs;
			}, findSql, "scheduled", "inprogress");
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying recent maf jobs from DB: "+e.getMessage());
			throw e;
		}
	}
	
	public static HashMap<String, String> getJobGroups(String jid) throws Exception {
		LOG.INFO(MafDao.class, "Fetching all groups in a maf job");
		String findSql="select id, status from reparo_maf_schedule where job_id=?";
		try {
			return DBAccess.query(rs -> {
				HashMap<String, String> groupList = new HashMap<String, String>();
				while (rs.next()) {
					groupList.put(rs.getString("id"), rs.getString("status"));
				}
				return groupList;
			}, findSql, parseId(jid, "jid"));
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying job groups from DB: "+e.getMessage());
			throw e;
		}
	}
	
	public static List<Entity> getJobsToRollback() throws Exception {
		LOG.INFO(MafDao.class, "Fetching maf jobs to recom/markup");
		
		String findSql="select id, rollback_due_date, status, decom_type, nudata_markdown_jobid from reparo_maf_jobs where rollback_due_date is not null";
		try {
			return DBAccess.query(rs -> {
				List<Entity> jobList = new ArrayList<Entity>();
				while (rs.next()) {
					String jobid = rs.getString("id");
					String ts = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date(rs.getTimestamp("rollback_due_date").getTime()));
					
					Entity ejob = new Entity(Entity.MAF_SERVICE, "dbrecord", jobid);
					ejob.set("jid", jobid);
					ejob.set("status", rs.getString("status"));
					ejob.set("decom_type", rs.getString("decom_type"));
					ejob.set("ndjid", rs.getString("nudata_markdown_jobid"));
					ejob.set("duedate", ts);
					jobList.add(ejob);
				}
				return jobList;
			}, findSql);
		} catch(Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying maf jobs to recom/markup from DB: "+e.getMessage());
			throw e;
		}
	}

	// ---- Methods for ADB Switchover and Health Monitor prep cron jobs ----

	public static List<Entity> getScheduledJobsForPrep() throws Exception {
		String findSql = "select id, job_id from reparo_maf_schedule where status in (?,?) "
				+ "and schedule_start between NOW() and NOW() + INTERVAL 3 DAY";
		try {
			List<Entity> jobs = DBAccess.query(rs -> {
				List<Entity> result = new ArrayList<Entity>();
				while (rs.next()) {
					Entity job = new Entity(Entity.MAF_SERVICE, "dbrecord", rs.getString("id"));
					job.set("scheduleId", rs.getString("id"));
					job.set("jobId", rs.getString("job_id"));
					result.add(job);
				}
				return result;
			}, findSql, "validated", "scheduled");
			return jobs == null ? new ArrayList<Entity>() : jobs;
		} catch (Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying scheduled jobs for prep: " + e.getMessage());
			throw e;
		}
	}

	public static List<Entity> getTessNodesByScheduleId(String scheduleId) throws Exception {
		String findSql = "select id, fqdn, assetid from reparo_maf_nodes where type = 'TessNode' and schedule_id = ?";
		try {
			List<Entity> nodes = DBAccess.query(rs -> {
				List<Entity> result = new ArrayList<Entity>();
				while (rs.next()) {
					Entity node = new Entity(Entity.MAF_SERVICE, "dbrecord", rs.getString("id"));
					node.set("id", rs.getString("id"));
					node.set("fqdn", rs.getString("fqdn"));
					node.set("assetid", rs.getString("assetid"));
					result.add(node);
				}
				return result;
			}, findSql, parseId(scheduleId, "scheduleId"));
			return nodes == null ? new ArrayList<Entity>() : nodes;
		} catch (Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying TessNodes for schedule " + scheduleId + ": " + e.getMessage());
			throw e;
		}
	}

	public static Entity getComputeNodeByFqdn(String fqdn) throws Exception {
		String findSql = "select fqdn, name, az, cluster from tess_computenodes_new where fqdn = ? limit 1";
		try {
			return DBAccess.query(rs -> {
				if (rs.next()) {
					Entity node = new Entity(Entity.MAF_SERVICE, "dbrecord", rs.getString("fqdn"));
					node.set("fqdn", rs.getString("fqdn"));
					node.set("name", rs.getString("name"));
					node.set("az", rs.getString("az"));
					node.set("cluster", rs.getString("cluster"));
					return node;
				}
				return null;
			}, findSql, fqdn);
		} catch (Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying compute node for fqdn " + fqdn + ": " + e.getMessage());
			throw e;
		}
	}

	public static java.util.Set<String> getExistingHealthMonitorJobIds() throws Exception {
		String findSql = "select distinct maf_job_id from reparo_maf_healthmonitor";
		try {
			java.util.Set<String> ids = DBAccess.query(rs -> {
				java.util.Set<String> result = new java.util.HashSet<String>();
				while (rs.next()) {
					result.add(rs.getString("maf_job_id"));
				}
				return result;
			}, findSql);
			return ids == null ? new java.util.HashSet<String>() : ids;
		} catch (Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure querying existing health monitor job ids: " + e.getMessage());
			throw e;
		}
	}

	public static void addAdbSwitchover(String jobId, String podName, String namespace, String adbName, String budgetName) throws Exception {
		String checkSql = "select count(*) from reparo_maf_adb_switchover where maf_job_id=? and podname=? and namespace=? and adbname=? and budgetname=?";
		try {
			int count = DBAccess.query(rs -> rs.next() ? rs.getInt(1) : 0, checkSql,
					parseId(jobId, "jobId"), podName, namespace, adbName, budgetName);
			LOG.INFO(MafDao.class, "addAdbSwitchover dedup check: job=" + jobId + " pod=" + podName
					+ " namespace=" + namespace + " adb=" + adbName + " budget=" + budgetName + " existingCount=" + count);
			if (count > 0) {
				LOG.INFO(MafDao.class, "ADB switchover already exists for job " + jobId + ", pod " + podName + ", skipping insert");
				return;
			}
			String insertSql = "insert into reparo_maf_adb_switchover (maf_job_id, podname, namespace, adbname, budgetname) values (?,?,?,?,?)";
			int rows = DBAccess.update(insertSql, parseId(jobId, "jobId"), podName, namespace, adbName, budgetName);
			if (rows <= 0) {
				throw new Exception("No rows inserted for ADB switchover pod: " + podName);
			}
		} catch (Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure inserting ADB switchover for job " + jobId + ", pod " + podName + ": " + e.getMessage());
			throw e;
		}
	}

	public static void addHealthMonitor(String jobId, String namespace, String cluster,
			String name, String additionalInfo, String pointOfContact, String host,
			String path, String scheme, String expectedPath, String expectedValue, int priority) throws Exception {
		String checkSql = "select count(*) from reparo_maf_healthmonitor where maf_job_id=? and name=? and namespace=? and cluster=?";
		try {
			int count = DBAccess.query(rs -> rs.next() ? rs.getInt(1) : 0, checkSql,
					parseId(jobId, "jobId"), name, namespace, cluster);
			if (count > 0) {
				LOG.INFO(MafDao.class, "Health monitor already exists for job " + jobId + ", name " + name);
				return;
			}
			String insertSql = "insert into reparo_maf_healthmonitor "
					+ "(maf_job_id, name, namespace, cluster, additionalInfo, pointOfContact, host, path, scheme, expectedPath, expectedValue, priority) "
					+ "values (?,?,?,?,?,?,?,?,?,?,?,?)";
			int rows = DBAccess.update(insertSql, parseId(jobId, "jobId"), name, namespace, cluster,
					additionalInfo, pointOfContact, host, path, scheme, expectedPath, expectedValue, priority);
			if (rows <= 0) {
				throw new Exception("No rows inserted for health monitor: " + name);
			}
		} catch (Exception e) {
			LOG.ERROR(MafDao.class, e, "Failure inserting health monitor for job " + jobId + ", name " + name + ": " + e.getMessage());
			throw e;
		}
	}

}
