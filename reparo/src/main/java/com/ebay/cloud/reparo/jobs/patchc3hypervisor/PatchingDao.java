package com.ebay.cloud.reparo.jobs.patchc3hypervisor;

import java.sql.SQLException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.sql.Timestamp;

import com.ebay.cloud.reparo.util.IdParserUtil;
import org.apache.commons.dbutils.ResultSetHandler;
import org.apache.commons.lang.StringUtils;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.auth.AuthManager;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.DBAccess;
import com.ebay.cloud.reparo.salt.SaltManager;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;

public class PatchingDao {

    public static void addVM(String vmfqdn, String vmip, String uuid, String az, String hvfqdn, String adminStatus, String novaStatus,
                             String pingStatus) throws Exception {
        String insertSql="insert into reparo_maintenance_vm_details(vm_fqfn,vm_ip,uuid,az,hv_fqfn,admin_status," +
                "nova_status,ping_status,app_service,lock_status,lock_id,lb,pool_member_status,nugget,status) "+
                "values(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)";

        try {
            executeUpdate(insertSql, vmfqdn, vmip, uuid, az, hvfqdn, adminStatus, novaStatus, pingStatus, null, null, null, null, null, null, null);

        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failure to insert vm."+e.getMessage());
            //throw e;
        }
    }

    public static void addHostDetails(String nodeid, String fqdn, String ip, String type, String adminStatus, String pingStatus,
                                      String app, String status) throws Exception {
        String insertSql="insert into reparo_maintenance_host_details(node_id,fqdn,ip,type,date_created,admin_status," +
                "ping_status,app_service,lock_status,lock_id,lb,pool_member_status,status) "+
                "values(?,?,?,?,?,?,?,?,?,?,?,?,?)";
        java.sql.Timestamp modifiedDate = currentTimestamp();

        try {
            executeUpdate(insertSql, nodeid, fqdn, ip, type, modifiedDate, adminStatus, pingStatus, app, null, null, null, null, status);

        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failure to insert host."+e.getMessage());
            //throw e;
        }
    }

    public static Entity getHostInfo(String fqdn) throws Exception {
        String findSql="select node_id, ip, type, admin_status, app_service from reparo_maintenance_host_details where fqdn=? and status=?";
        try {
            return executeQuery(findSql, rs -> {
                Entity host = null;
                while (rs.next()) {
                    host = new Entity(Entity.PATCH_SERVICE, "dbrecord", fqdn);
                    host.set("nodeid", rs.getString("node_id"));
                    host.set("ip", rs.getString("ip"));
                    host.set("type", rs.getString("type"));
                    host.set("adminStatus", rs.getString("admin_status"));
                    host.set("app", rs.getString("app_service"));
                }
                return host;
            }, fqdn, "inprogress");

        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failure querying host details from DB: "+e.getMessage());
            throw e;
        }
    }

    public static boolean blacklisted(String fqdn) throws Exception {
        String findSql="select * from reparo_blacklisted_hosts where fqdn=? and enabled=?";
        try {
            return executeQuery(findSql, rs -> {
                while(rs.next()){
                    return true;
                }
                return false;
            }, fqdn, "1");
        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failure querying vm: "+e.getMessage());
            //throw e;
        }
        return false;
    }

    public static String getNodeId(String fqdn) throws Exception {
        String findSql="select id from reparo_maintenance_nodes where fqdn=? and enabled=?";
        try {
            return executeQuery(findSql, rs -> {
                String id = null;
                while (rs.next()) {
                    id = rs.getString("id");
                }
                return id;
            }, fqdn, "1");

        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failure querying node id from DB: "+e.getMessage());
            throw e;
        }
    }

    public static void blacklistHost(String fqdn, String reason) throws Exception {
        String insertSql="insert into reparo_blacklisted_hosts(fqdn,reason,enabled) values(?,?,?)";

        try {
            //enabled=1 is blacklisted, 0 is fixed
            executeUpdate(insertSql, fqdn, reason, "1");

        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failure to insert host."+e.getMessage());
            //throw e;
        }
    }

    public static boolean existsInDB(String vmip) throws Exception {
        String findSql="select * from reparo_maintenance_vm_details where vm_ip=?";
        try {
            return executeQuery(findSql, rs -> {
                while(rs.next()){
                    return true;
                }
                return false;
            }, vmip);
        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failure querying vm: "+e.getMessage());
            //throw e;
        }
        return false;
    }

    public static boolean isHostInprogress(String host) throws Exception {
        String findSql="select * from reparo_maintenance_nodes where fqdn=? and enabled=? and status in (?,?)";
        try {
            return executeQuery(findSql, rs -> {
                while(rs.next()){
                    LOG.INFO(PatchingDao.class, "Found inprogress/paused state for: " + host);
                    return true;
                }
                return false;
            }, host, "1", "inprogress", "paused");
        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failure querying host inprogress: "+e.getMessage());
            //throw e;
        }
        return false;
    }

    public static String getLockid(String appService, String status) throws Exception {
        String findSql="select lock_id from reparo_maintenance_vm_details where app_service=? and lock_status=?";
        try {
            return querySingleString(findSql, "lock_id", appService, status);
        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failure querying vm: "+e.getMessage());
            //throw e;
        }
        return null;
    }

    public static String getLockidFromHosts(String appService, String status) throws Exception {
        String findSql="select lock_id from reparo_maintenance_host_details where app_service=? and lock_status=?";
        try {
            return querySingleString(findSql, "lock_id", appService, status);
        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failure querying host: "+e.getMessage());
            //throw e;
        }
        return null;
    }

    public static int LockedCount(String appService, String lockid, String status) throws Exception {
        String findSql="select count(*) from reparo_maintenance_vm_details where app_service=? and lock_id=? and lock_status=?";
        try {
            return executeQuery(findSql, rs -> {
                int count = 0;
                while(rs.next()){
                    count = rs.getInt(1);
                }
                return count;
            }, appService, lockid, status);
        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failure querying vm: "+e.getMessage());
            //throw e;
        }
        return 0;
    }

    public static int LockedCountFromHosts(String appService, String lockid, String status) throws Exception {
        String findSql="select count(*) from reparo_maintenance_host_details where app_service=? and lock_id=? and lock_status=?";
        try {
            return executeQuery(findSql, rs -> {
                int count = 0;
                while(rs.next()){
                    count = rs.getInt(1);
                }
                return count;
            }, appService, lockid, status);
        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failure querying host: "+e.getMessage());
            //throw e;
        }
        return 0;
    }

    public static int orphanedVmCount() throws Exception {
        String findSql="select count(*) from reparo_maintenance_vm_details where status <> ?";
        try {
            return executeQuery(findSql, rs -> {
                int count = 0;
                while(rs.next()){
                    count = rs.getInt(1);
                }
                return count;
            }, "done");
        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failure querying orphaned vm count: "+e.getMessage());
            //throw e;
        }
        return 0;
    }

    public static List<String> getOrphanedHVs() throws Exception {
        LOG.INFO(PatchingDao.class, "Fetching all orphaned HVs");
        List<String> fqdnList = new ArrayList<String>();
        String findSql="select hv_fqfn from reparo_maintenance_vm_details where status <> ? group by hv_fqfn";
        try {
            return executeQuery(findSql, rs -> {
                while (rs.next()) {
                    String fqdn = rs.getString("hv_fqfn");
                    fqdnList.add(fqdn);
                }
                return fqdnList;
            }, "done");

        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failure querying orphaned HVs: "+e.getMessage());
            throw e;
        }
    }

    public static Entity getOrphanedHvStatus(String hv) throws Exception {
        LOG.INFO(PatchingDao.class, "Fetching orphaned HV status: " + hv);
        String findSql="select date_modified, job_id, status from reparo_maintenance_nodes where fqdn=? and type=? and enabled=?";
        try {
            return executeQuery(findSql, rs -> {
                Entity fqdn = null;
                while (rs.next()) {
                    fqdn = new Entity(Entity.PATCH_SERVICE, "dbrecord", hv);
                    fqdn.set("status", rs.getString("status"));
                    fqdn.set("jobid", rs.getString("job_id"));
                    fqdn.set("date_modified", formatTimestamp(rs.getTimestamp("date_modified")));
                }
                return fqdn;
            }, hv, "C3Hypervisor", "1");

        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failure querying orphaned HV status from DB: "+e.getMessage());
            throw e;
        }
    }

    public static void updateOrphanedVmStatus(String hvfqdn) throws Exception {
        String updateSql="update reparo_maintenance_vm_details set status=? where hv_fqfn=? and status <> ?";
        try {
            executeUpdate(updateSql, "done", hvfqdn, "done");

        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failure updating status in DB: "+e.getMessage());
            //throw e;
        }
    }

    public static void deleteVM(String vmip) throws Exception {
        String insertSql="delete from reparo_maintenance_vm_details where vm_ip=?";

        try {
            executeUpdate(insertSql, vmip);

        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failure to delete vm."+e.getMessage());
            //throw e;
        }
    }

    public static void updateAppLockStatus(String vmip, String appService, String status, String lockid) throws Exception {
        String updateSql="update reparo_maintenance_vm_details set app_service=?, lock_status=?, lock_id=? where vm_ip=?";
        try {
            executeUpdate(updateSql, appService, status, lockid, vmip);

        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failure updating status in DB: "+e.getMessage());
            //throw e;
        }
    }

    public static void updateAppLock(String nodeid, String lockid, String status) throws Exception {
        String updateSql="update reparo_maintenance_host_details set lock_id=?, lock_status=? where node_id=?";
        try {
            executeUpdate(updateSql, lockid, status, nodeid);

        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failure updating lock status in DB: "+e.getMessage());
            //throw e;
        }
    }

    public static void updateLbStatus(String vmip, String poolServices) throws Exception {
        String updateSql="update reparo_maintenance_vm_details set pool_member_status=? where vm_ip=?";
        try {
            executeUpdate(updateSql, poolServices, vmip);

        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failure updating status in DB: "+e.getMessage());
            //throw e;
        }
    }

    public static void updateLbStatusForHosts(String nodeId, String poolServices) throws Exception {
        String updateSql="update reparo_maintenance_host_details set pool_member_status=? where node_id=?";
        try {
            executeUpdate(updateSql, poolServices, nodeId);

        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failure updating LB status in DB: "+e.getMessage());
            //throw e;
        }
    }

    public static void updateNugget(String vmip, String nugget) throws Exception {
        String updateSql="update reparo_maintenance_vm_details set nugget=? where vm_ip=?";
        try {
            executeUpdate(updateSql, nugget, vmip);

        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failure updating nugget info in DB: "+e.getMessage());
            //throw e;
        }
    }

    public static void updateVmStatus(String hvfqdn, String status) throws Exception {
        String updateSql="update reparo_maintenance_vm_details set status=? where hv_fqfn=?";
        try {
            executeUpdate(updateSql, status, hvfqdn);

        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failure updating status in DB: "+e.getMessage());
            //throw e;
        }
    }

    public static void updateHostStatus(String nodeid, String status) throws Exception {
        String updateSql="update reparo_maintenance_host_details set status=? where node_id=?";
        try {
            executeUpdate(updateSql, status, nodeid);

        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failure updating status in DB: "+e.getMessage());
            //throw e;
        }
    }

    public static void rescheduleNode(String fqdn, String status, String jobid, String reason) throws Exception {
        String updateSql="update reparo_maintenance_nodes set status=?, end_time=?, date_modified=?, job_id=?, enabled=?, reschedule_reason=? where fqdn=? and enabled=?";
        java.sql.Timestamp modifiedDate = currentTimestamp();
        try {
            executeUpdate(updateSql, status, modifiedDate, modifiedDate, jobid, "0", reason, fqdn, "1");

        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failure updating status in DB: "+e.getMessage());
            //throw e;
        }
    }

    public static void disableNode(String fqdn, String status) throws Exception {
        String updateSql="update reparo_maintenance_nodes set enabled=? where fqdn=? and status=? and enabled=?";
        try {
            executeUpdate(updateSql, "0", fqdn, status, "1");

        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failure disabling node in DB: "+e.getMessage());
            //throw e;
        }
    }

    public static void updateDisableStatus(String fqdn, String status) throws Exception {
        String updateSql="update reparo_maintenance_nodes set nova_disable_status=?, date_modified=? where fqdn=? and enabled=?";
        java.sql.Timestamp modifiedDate = currentTimestamp();
        try {
            executeUpdate(updateSql, status, modifiedDate, fqdn, "1");

        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failure updating disable_status in DB: "+e.getMessage());
            //throw e;
        }
    }

    public static void recordBreakfix(String fqdn, String ticket) throws Exception {
        String updateSql="update reparo_maintenance_nodes set breakfix=? where fqdn=? and enabled=?";
        try {
            executeUpdate(updateSql, ticket, fqdn, "1");

        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failure recording breakfix ticket in DB: "+e.getMessage());
            //throw e;
        }
    }

    public static Entity getLbStatus(String vmip) throws Exception {
        String findSql="select pool_member_status from reparo_maintenance_vm_details where vm_ip = ?";
        try {
            return executeQuery(findSql, rs -> {
                Entity lbms = null;
                while (rs.next()) {
                    lbms = new Entity(Entity.PATCH_SERVICE, "dbrecord", vmip);
                    lbms.set("pslist", rs.getString("pool_member_status"));
                }
                return lbms;
            }, vmip);

        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failure querying lb details from DB: "+e.getMessage());
            throw e;
        }
    }

    public static Entity getHostLbStatus(String nodeid) throws Exception {
        String findSql="select pool_member_status from reparo_maintenance_host_details where node_id = ?";
        try {
            return executeQuery(findSql, rs -> {
                Entity lbms = null;
                while (rs.next()) {
                    lbms = new Entity(Entity.PATCH_SERVICE, "dbrecord", nodeid);
                    lbms.set("pslist", rs.getString("pool_member_status"));
                }
                return lbms;
            }, nodeid);

        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failure querying lb details from DB: "+e.getMessage());
            throw e;
        }
    }

    public static Entity getNuggetDetails(String az, String uuid) throws Exception {
        String findSql="select rule_type, rule_attribute, rule_value, project_name from reparo_maintenance_" + az + "_instances where uuid = ?";
        try {
            return executeQuery(findSql, rs -> {
                Entity nugget = null;
                while (rs.next()) {
                    nugget = new Entity(Entity.PATCH_SERVICE, "dbrecord", uuid);
                    nugget.set("type", rs.getString("rule_type"));
                    nugget.set("attribute", rs.getString("rule_attribute"));
                    nugget.set("value", rs.getString("rule_value"));
                    nugget.set("pname", rs.getString("project_name"));
                }
                return nugget;
            }, uuid);

        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failure querying nugget details from DB: "+e.getMessage());
            throw e;
        }
    }

    public static boolean existsInInstances(String az, String uuid) throws Exception {
        String findSql="select * from reparo_maintenance_" + az + "_instances where uuid=?";
        try {
            return executeQuery(findSql, rs -> {
                while(rs.next()){
                    return true;
                }
                return false;
            }, uuid);
        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failure querying vm: "+e.getMessage());
            //throw e;
        }
        return false;
    }

    public static List<String> getFqdnPerApp(String nugget, String status) throws Exception {
        LOG.INFO(PatchingDao.class, "Fetching all the fqdns per app");
        List<String> fqdnList = new ArrayList<String>();
        String findSql="select vm_fqfn from reparo_maintenance_vm_details where nugget = ? and status=?";
        try {
            return executeQuery(findSql, rs -> {
                while (rs.next()) {
                    String fqdn = rs.getString("vm_fqfn");
                    fqdnList.add(fqdn);
                }
                return fqdnList;
            }, nugget, status);

        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failure querying fqdns per app from DB: "+e.getMessage());
            throw e;
        }
    }

    public static String getAdminStatus(String vmip) throws Exception {
        String findSql="select admin_status from reparo_maintenance_vm_details where vm_ip = ?";
        try {
            return executeQuery(findSql, rs -> {
                String status = null;
                while (rs.next()) {
                    status = rs.getString("admin_status");
                }
                return status;
            }, vmip);

        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failure querying admin status from DB: "+e.getMessage());
            throw e;
        }
    }

    public static String getAz(String hvfqdn) throws Exception {
        String findSql="select az from reparo_maintenance_nodes where fqdn = ? and enabled=?";
        try {
            return executeQuery(findSql, rs -> {
                String az = null;
                while (rs.next()) {
                    az = rs.getString("az");
                }
                return az;
            }, hvfqdn, "1");

        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failure querying az from DB: "+e.getMessage());
            throw e;
        }
    }

    public static String getStatus(String fqdn) throws Exception {
        String findSql="select status from reparo_maintenance_nodes where fqdn=? and enabled=?";
        try {
            return executeQuery(findSql, rs -> {
                String status = null;
                while (rs.next()) {
                    status = rs.getString("status");
                }
                return status;
            }, fqdn, "1");

        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failure querying status from DB: "+e.getMessage());
            throw e;
        }
    }

    public static String getDisableStatus(String hvfqdn) throws Exception {
        String findSql="select nova_disable_status from reparo_maintenance_nodes where fqdn = ? and enabled=?";
        try {
            return executeQuery(findSql, rs -> {
                String status = null;
                while (rs.next()) {
                    status = rs.getString("nova_disable_status");
                }
                return status;
            }, hvfqdn, "1");

        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failure querying nova_disable_status from DB: "+e.getMessage());
            throw e;
        }
    }

    public static List<String> getAppServices(String az, String host) throws Exception {
        String findSql="select rule_type, rule_value, hostname from reparo_maintenance_" + az + "_instances where host = ?";
        try {
            List<String> appList = new ArrayList<String>();
            return executeQuery(findSql, rs -> {
                while (rs.next()) {
                    appList.add(rs.getString("rule_type") + "/" + rs.getString("rule_value") + "/" + rs.getString("hostname"));
                }
                return appList;
            }, host);

        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failure querying appsvc from DB: "+e.getMessage());
            throw e;
        }
    }

    public static Entity getC3HypervisorSchedule(String fqdn) throws Exception {
        String findSql="select n.fqdn, n.az, n.vpc, s.schedule_start, s.status from reparo_orch.reparo_maintenance_nodes n "
                + "inner join reparo_orch.reparo_maintenance_schedule s on n.schedule_id=s.id where n.fqdn=? and n.enabled=? and s.status in (?,?)";
        try {
            return executeQuery(findSql, rs -> {
                Entity schedule = null;
                while (rs.next()) {
                    schedule = new Entity(Entity.PATCH_SERVICE, "c3hv", fqdn);
                    schedule.set("hv_fqdn", rs.getString("fqdn"));
                    schedule.set("az", rs.getString("az"));
                    schedule.set("hv_vpc", rs.getString("vpc"));
                    schedule.set("schedule_start", formatTimestamp(rs.getTimestamp("schedule_start")));
                    schedule.set("hv_status", rs.getString("status"));
                }
                return schedule;
            }, fqdn, "1", "scheduled", "nova_disabled");

        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failure querying schedule from DB: "+e.getMessage());
            throw e;
        }
    }

    public static Entity getPatchedC3Hypervisor(String fqdn) throws Exception {
        String findSql="select fqdn, az, vpc, start_time, end_time, status, job_id from reparo_orch.reparo_maintenance_nodes where fqdn=? and status=?";
        try {
            return executeQuery(findSql, rs -> {
                Entity schedule = null;
                while (rs.next()) {
                    schedule = new Entity(Entity.PATCH_SERVICE, "c3hv", fqdn);
                    schedule.set("hv_fqdn", rs.getString("fqdn"));
                    schedule.set("az", rs.getString("az"));
                    schedule.set("hv_vpc", rs.getString("vpc"));
                    schedule.set("start_time", formatTimestamp(rs.getTimestamp("start_time")));
                    schedule.set("end_time", formatTimestamp(rs.getTimestamp("end_time")));
                    schedule.set("hv_status", rs.getString("status"));
                    schedule.set("reparo_jobid", rs.getString("job_id"));
                }
                return schedule;
            }, fqdn, "completed");

        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failure querying patched from DB: "+e.getMessage());
            throw e;
        }
    }

    public static Entity getHypervisorDetails(String fqdn) throws Exception {
        String findSql="select fqdn, az, vpc, start_time, end_time, status, job_id, enabled from reparo_orch.reparo_maintenance_nodes where fqdn=? order by date_created desc limit 1";
        try {
            return executeQuery(findSql, rs -> {
                Entity schedule = null;
                while (rs.next()) {
                    schedule = new Entity(Entity.PATCH_SERVICE, "c3hv", fqdn);
                    String status = rs.getString("status");
                    if (StringUtils.equals(status, "paused")) {
                        status = "inprogress";
                    } else if (StringUtils.equals(status, "rescheduled")) {
                        status = "canceled";
                    } else if (StringUtils.equals(status, "failed")) {
                        status = "completed";
                    }
                    schedule.set("hv_fqdn", rs.getString("fqdn"));
                    schedule.set("az", rs.getString("az"));
                    schedule.set("hv_vpc", rs.getString("vpc"));
                    schedule.set("start_time", formatTimestamp(rs.getTimestamp("start_time")));
                    schedule.set("end_time", formatTimestamp(rs.getTimestamp("end_time")));
                    schedule.set("maintenance_status", status);
                    schedule.set("reparo_jobid", rs.getString("job_id"));
                    schedule.set("enabled", rs.getString("enabled"));
                }
                return schedule;
            }, fqdn);

        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failure querying C3 HV maintenance info from DB: "+e.getMessage());
            throw e;
        }
    }

    public static Entity getInstance(String az, String uuid) throws Exception {
        String findSql="select ip, hostname, host, vpc, vm_state, project_name, rule_value from reparo_maintenance_" + az + "_instances where uuid = ?";
        try {
            return executeQuery(findSql, rs -> {
                Entity vmEntity = null;
                while (rs.next()) {
                    vmEntity = new Entity(Entity.PATCH_SERVICE, "instance", uuid);
                    vmEntity.set("ip", rs.getString("ip"));
                    vmEntity.set("hostname", rs.getString("hostname"));
                    vmEntity.set("host", rs.getString("host"));
                    vmEntity.set("vpc", rs.getString("vpc"));
                    vmEntity.set("vm_state", rs.getString("vm_state"));
                    vmEntity.set("project", rs.getString("project_name"));
                    vmEntity.set("resourceId", rs.getString("rule_value"));
                }
                return vmEntity;
            }, uuid);

        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failure querying instance from DB: "+e.getMessage());
            throw e;
        }
    }

    public static void getAppInstances(String type, String az, String nugget, List<Entity> instances) {
        String findSql = null;
        if (StringUtils.equals(type, "appservice")) {
            findSql="select uuid, hostname, ip, host, project_name, vpc, vm_state, rule_value  from reparo_maintenance_" + az + "_instances where rule_value=? and host <> ''";
        } else if (StringUtils.equals(type, "project")) {
            findSql="select uuid, hostname, ip, host, project_name, vpc, vm_state, rule_value  from reparo_maintenance_" + az + "_instances where project_name=? and host <> ''";
        }
        try {
            if (findSql == null) {
                throw new SQLException("Unsupported app instance query type: " + type);
            }
            executeQuery(findSql, rs -> {
                while (rs.next()) {
                    Entity vmEntity = new Entity(Entity.PATCH_SERVICE, "instance", rs.getString("uuid"));
                    vmEntity.set("uuid", rs.getString("uuid"));
                    vmEntity.set("vm_host", rs.getString("hostname"));
                    vmEntity.set("vm_ip", rs.getString("ip"));
                    vmEntity.set("hv_host", rs.getString("host"));
                    vmEntity.set("project", rs.getString("project_name"));
                    vmEntity.set("vm_vpc", rs.getString("vpc"));
                    vmEntity.set("vm_state", rs.getString("vm_state"));
                    vmEntity.set("resourceId", rs.getString("rule_value"));
                    instances.add(vmEntity);
                }
                return null;
            }, nugget);

        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failure querying instances from DB: "+e.getMessage());
            //throw e;
        }
    }

    public static List<Entity> getPausedJobs(String type) throws Exception {
        LOG.INFO(PatchingDao.class, "Fetching all paused patching jobs");
        List<Entity> fqdnList = new ArrayList<Entity>();
        String findSql="select fqdn, job_id, date_modified, breakfix from reparo_maintenance_nodes where status=? and type=?";
        try {
            return executeQuery(findSql, rs -> {
                while (rs.next()) {
                    Entity fqdn = new Entity(Entity.PATCH_SERVICE, "dbrecord", rs.getString("fqdn"));
                    fqdn.set("fqdn", rs.getString("fqdn"));
                    fqdn.set("jobid", rs.getString("job_id"));
                    fqdn.set("breakfix", rs.getString("breakfix"));
                    fqdn.set("date_modified", formatTimestamp(rs.getTimestamp("date_modified")));
                    fqdnList.add(fqdn);
                }
                return fqdnList;
            }, "paused", type);

        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failure querying paused patching jobs from DB: "+e.getMessage());
            throw e;
        }
    }

    public static List<Entity> getHosts(String status, String type, String days) throws Exception {
        LOG.INFO(PatchingDao.class, "Fetching all hosts with status: " + status);
        List<Entity> fqdnList = new ArrayList<Entity>();
        String findSql="select n.id, n.fqdn, n.az, n.vpc, n.start_time, n.end_time, TIMESTAMPDIFF(MINUTE, n.start_time, n.end_time) "
                + "as duration, s.cr, n.job_id, n.status, n.reschedule_reason, p.created_by from reparo_maintenance_nodes n LEFT JOIN reparo_maintenance_schedule s "
                + "on n.schedule_id = s.id LEFT JOIN reparo_maintenance_runs r on s.run_id = r.id LEFT JOIN reparo_maintenance_profiles p on r.profile_id = p.id where n.status = ? and n.type = ?";
        Object[] params = new Object[] {status, type};
        if (StringUtils.isNotBlank(days)) {
            findSql = findSql + " and n.date_modified >= now() - interval ? day";
            params = new Object[] {status, type, days};
        }
        try {
            return executeQuery(findSql, rs -> {
                while (rs.next()) {
                    Entity fqdn = new Entity(Entity.PATCH_SERVICE, "dbrecord", rs.getString("fqdn"));
                    String start = formatTimestamp(rs.getTimestamp("start_time"));
                    String end = formatTimestamp(rs.getTimestamp("end_time"));
                    fqdn.set("host", rs.getString("fqdn"));
                    fqdn.set("az", StringUtils.isNotBlank(rs.getString("az")) ? rs.getString("az") : "-");
                    fqdn.set("vpc", StringUtils.isNotBlank(rs.getString("vpc")) ? rs.getString("vpc") : "-");
                    fqdn.set("start_time", start == null ? "-" : start);
                    fqdn.set("end_time", end == null ? "-" : end);
                    fqdn.set("duration", rs.getString("duration"));
                    fqdn.set("cr", StringUtils.isNotBlank(rs.getString("cr")) ? rs.getString("cr") : "-");
                    fqdn.set("jobid", rs.getString("job_id"));
                    fqdn.set("status", rs.getString("status"));
                    fqdn.set("owner", rs.getString("created_by"));
                    fqdn.set("reason", rs.getString("reschedule_reason"));
                    fqdnList.add(fqdn);
                }
                return fqdnList;
            }, params);

        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failure querying hosts with status: " + status + " from DB: "+e.getMessage());
            throw e;
        }
    }

    public static List<Entity> getScheduled() throws Exception {
        LOG.INFO(PatchingDao.class, "Fetching all scheduled hosts");
        List<Entity> fqdnList = new ArrayList<Entity>();
        String findSql="select n.id, n.fqdn, n.az, n.vpc, s.schedule_start, s.status, r.name from reparo_maintenance_nodes n LEFT JOIN "
                + "reparo_maintenance_schedule s on n.schedule_id = s.id LEFT JOIN reparo_maintenance_runs r on "
                + "s.run_id = r.id where s.status in (?,?) and n.enabled = ?";
        try {
            return executeQuery(findSql, rs -> {
                while (rs.next()) {
                    Entity fqdn = new Entity(Entity.PATCH_SERVICE, "dbrecord", rs.getString("fqdn"));
                    String start = formatTimestamp(rs.getTimestamp("schedule_start"));
                    fqdn.set("host", rs.getString("fqdn"));
                    fqdn.set("az", rs.getString("az"));
                    fqdn.set("vpc", rs.getString("vpc"));
                    fqdn.set("schedule_start", start == null ? "-" : start);
                    fqdn.set("status", rs.getString("status"));
                    fqdn.set("run_name", rs.getString("name"));
                    fqdnList.add(fqdn);
                }
                return fqdnList;
            }, "scheduled", "nova_disabled", "1");

        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failure querying scheduled hosts from DB: "+e.getMessage());
            throw e;
        }
    }

    public static String getJobOwner(String host) throws Exception {
        LOG.INFO(PatchingDao.class, "Fetching job owner");
        try {
            return queryEnabledHostRunValue(host,
                    "select r.created_by from reparo_maintenance_nodes n LEFT JOIN reparo_maintenance_schedule s on n.schedule_id = s.id LEFT JOIN reparo_maintenance_runs r on s.run_id = r.id where n.fqdn=? and n.enabled = ?",
                    "created_by");

        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failure querying job owner from DB: "+e.getMessage());
            throw e;
        }
    }

    public static String getJobId(String host) throws Exception {
        LOG.INFO(PatchingDao.class, "Fetching job owner");
        try {
            return queryEnabledHostRunValue(host,
                    "select s.run_id from reparo_maintenance_nodes n LEFT JOIN reparo_maintenance_schedule s on n.schedule_id = s.id where n.fqdn=? and n.enabled = ?",
                    "run_id");

        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failure querying job id from DB: "+e.getMessage());
            throw e;
        }
    }

    private static String queryEnabledHostRunValue(String host, String sql, String columnName) throws Exception {
        return executeQuery(sql, rs -> {
            String value = null;
            while (rs.next()) {
                value = rs.getString(columnName);
            }
            return value;
        }, host, "1");
    }

    public static List<Entity> getRunHostsStatus(String runid) throws Exception {
        LOG.INFO(PatchingDao.class, "Fetching all hosts per run");
        List<Entity> fqdnList = new ArrayList<Entity>();
        String findSql="select n.fqdn, s.schedule_start, s.status, n.start_time, n.end_time, n.status as hoststatus, n.reschedule_reason from reparo_maintenance_nodes n LEFT JOIN "
                + "reparo_maintenance_schedule s on n.schedule_id = s.id where s.run_id=?";
        try {
            return executeQuery(findSql, rs -> {
                while (rs.next()) {
                    Entity fqdn = new Entity(Entity.PATCH_SERVICE, "dbrecord", rs.getString("fqdn"));
                    String start = formatTimestamp(rs.getTimestamp("start_time"));
                    String end = formatTimestamp(rs.getTimestamp("end_time"));
                    fqdn.set("host", rs.getString("fqdn"));
                    if (StringUtils.equals(rs.getString("status"), "generic_scheduled")) {
                        fqdn.set("status", "scheduled");
                        fqdn.set("start_time", formatTimestamp(rs.getTimestamp("schedule_start")));
                    } else {
                        fqdn.set("status", rs.getString("hoststatus"));
                        if (start != null) {
                            fqdn.set("start_time", start);
                        }
                        if (end != null) {
                            fqdn.set("end_time", end);
                        }
                        if (rs.getString("reschedule_reason") != null) {
                            String reason = rs.getString("reschedule_reason");
                            if (reason.startsWith("Unhealthy application service")) {
                                reason += "View go/pafrules for more info.";
                            }
                            fqdn.set("reason", reason);
                        }
                    }
                    fqdnList.add(fqdn);
                }
                return fqdnList;
            }, parseRunId(runid));

        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failure querying hosts status from DB: "+e.getMessage());
            throw e;
        }
    }

    public static List<Entity> getAllUserProfiles(String user) throws Exception {
        LOG.INFO(PatchingDao.class, "Fetching all profiles per user");
        List<Entity> profiles = new ArrayList<Entity>();
        String findSql="select id, name, enabled from reparo_maintenance_profiles where allowed_users_list like ? and status is null";
        try {
            return executeQuery(findSql, rs -> {
                while (rs.next()) {
                    Entity profile = new Entity(Entity.PATCH_SERVICE, "dbrecord", rs.getString("name"));
                    profile.set("profile_id", rs.getString("id"));
                    profile.set("profile_name", rs.getString("name"));
                    String status = StringUtils.equals(rs.getString("enabled"), "1") ? "approved" : "pending_approval";
                    profile.set("profile_status", status);
                    profiles.add(profile);
                }
			/*//creating a hashmap to store covered DLs in memory
			HashMap<String, List<String>> coveredDls = new HashMap<String, List<String>>();
			while (rs.next()) {
				String cms = rs.getString("cms_query");
				String allowedUsers = rs.getString("allowed_users");
				if (StringUtils.isNotBlank(cms)  && cms.contains("ApplicationService")) {
					String str = cms.substring(cms.indexOf("ApplicationService["),cms.indexOf("].") + 1);
					Entity uData = StateServer.getInstance().getAppUserData(str);
					boolean hasAuthRoles = false;
					if (uData != null) {
						String managedBy = uData.get("managedBy");
						String authRoles = uData.get("authRoles");
						if (StringUtils.equalsIgnoreCase(managedBy, "PaaS") || StringUtils.equalsIgnoreCase(managedBy, "User")) {
							LOG.INFO(PatchingDao.class, "PAF profile id: " + rs.getString("id") + ", managedby: " + managedBy + ", authRoles: " + authRoles);
							if (StringUtils.isNotBlank(authRoles)) {
								allowedUsers = allowedUsers + (StringUtils.isNotBlank(authRoles) ? "," + authRoles : "");
								hasAuthRoles = true;
							}
						}
					}
					if(!hasAuthRoles) {
						LOG.INFO(PatchingDao.class, "Fetching escalation data from CMS since no userData found for PAF profile id: " + rs.getString("id"));
						String dlinfo = StateServer.getInstance().getAppDL(str);
						allowedUsers = allowedUsers + (StringUtils.isNotBlank(dlinfo) ? "," + dlinfo : "");
					}
				}
				if (StringUtils.equalsIgnoreCase(rs.getString("created_by"), user) || isAllowedUser(user, allowedUsers, coveredDls)) {
					Entity profile = new Entity(Entity.PATCH_SERVICE, "dbrecord", rs.getString("name"));
					profile.set("profile_id", rs.getString("id"));
					profile.set("profile_name", rs.getString("name"));
					String status = StringUtils.equals(rs.getString("enabled"), "1") ? "approved" : "pending_approval";
					profile.set("profile_status", status);
					profiles.add(profile);
				}
			}*/
                return profiles;
            }, "%:"+user+":%");

        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failure querying profiles from DB: "+e.getMessage());
            throw e;
        }
    }

    public static boolean isAllowedUser(String user, String allowedList, HashMap<String, List<String>> coveredDls) {
        if (StringUtils.isNotBlank(allowedList)) {
            String[] ulist = allowedList.split("[\\s,;]+");
            List<String> dls = new ArrayList<String>();
            for (String str : ulist) {
                str = str.trim();
                if (str.endsWith("@ebay.com")) {
                    str = str.substring(0, str.indexOf("@ebay.com"));
                }
                if (StringUtils.equalsIgnoreCase(str, user)) {
                    return true;
                } else if (str.toUpperCase().startsWith("DL-")) {
                    if (coveredDls.containsKey(str)) {
                        if (coveredDls.get(str).contains(user)) {
                            return true;
                        }
                    } else {
                        dls.add(str);
                    }
                }
            }
            if (dls.size() > 0 && AuthManager.getInstance().isMemberRecursive(user, dls, coveredDls)) {
                return true;
            }
        }
        return false;
    }

    public static List<Entity> getAllUserRuns(String user) throws Exception {
        LOG.INFO(PatchingDao.class, "Fetching all runs per user");
        List<Entity> runs = new ArrayList<Entity>();
        String findSql="select r.id, r.date_created, p.name from reparo_orch.reparo_maintenance_runs r LEFT JOIN reparo_orch.reparo_maintenance_profiles p "
                + "on r.profile_id = p.id where r.created_by=? and r.profile_id>0;";
        try {
            return executeQuery(findSql, rs -> {
                while (rs.next()) {
                    Entity run = new Entity(Entity.PATCH_SERVICE, "dbrecord", rs.getString("name"));
                    run.set("job_id", rs.getString("id"));
                    run.set("profile_name", rs.getString("name"));
                    run.set("date_created", formatTimestamp(rs.getTimestamp("date_created")));
                    String status;
                    try {
                        status = getRunStatus(rs.getString("id"));
                    } catch (Exception e) {
                        throw new SQLException("Failure querying run status", e);
                    }
                    run.set("status", status);
                    runs.add(run);
                }
                return runs;
            }, user);

        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failure querying runs from DB: "+e.getMessage());
            throw e;
        }
    }

    public static String getRunStatus(String rid) throws Exception {
        LOG.INFO(PatchingDao.class, "Fetching job schedule per run");
        String findSql="select id, status from reparo_orch.reparo_maintenance_schedule where run_id=?";
        try {
            return executeQuery(findSql, rs -> {
                int count = 0;
                int scheduled = 0;
                int inprogress = 0;
                int completed = 0;
                int canceled = 0;
                String status = null;
                while (rs.next()) {
                    count++;
                    if (StringUtils.equalsIgnoreCase(rs.getString("status"), "generic_scheduled")) {
                        scheduled++;
                    } else if (StringUtils.equalsIgnoreCase(rs.getString("status"), "generic_triggered")) {
                        inprogress++;
                    } else if (StringUtils.equalsIgnoreCase(rs.getString("status"), "completed")) {
                        completed++;
                    } else if (StringUtils.equalsIgnoreCase(rs.getString("status"), "canceled")) {
                        canceled++;
                    }
                }

                if (count > 0) {
                    if (scheduled > 0) {
                        status = "scheduled";
                    }
                    if (inprogress > 0) {
                        status = "inprogress";
                    }
                    if (completed == count) {
                        status = "completed";
                    } else if (canceled == count) {
                        status = "canceled";
                    } else if (completed + canceled == count) {
                        status = "partially-completed";
                    }
                }
                return status;
            }, parseRunId(rid));

        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failure querying job schedule from DB: "+e.getMessage());
            throw e;
        }
    }

    public static List<Entity> getScheduledGenericHosts() throws Exception {
        LOG.INFO(PatchingDao.class, "Fetching all scheduled hosts");
        List<Entity> fqdnList = new ArrayList<Entity>();
        String findSql="select n.id, n.fqdn, n.az, n.vpc, s.schedule_start, s.status, r.name from reparo_maintenance_nodes n LEFT JOIN "
                + "reparo_maintenance_schedule s on n.schedule_id = s.id LEFT JOIN reparo_maintenance_runs r on "
                + "s.run_id = r.id where s.status = ? and n.enabled = ?";
        try {
            return executeQuery(findSql, rs -> {
                while (rs.next()) {
                    Entity fqdn = new Entity(Entity.PATCH_SERVICE, "dbrecord", rs.getString("fqdn"));
                    String start = formatTimestamp(rs.getTimestamp("schedule_start"));
                    fqdn.set("host", rs.getString("fqdn"));
                    fqdn.set("az", rs.getString("az"));
                    fqdn.set("vpc", rs.getString("vpc"));
                    fqdn.set("schedule_start", start == null ? "-" : start);
                    fqdn.set("status", rs.getString("status"));
                    fqdn.set("run_name", rs.getString("name"));
                    fqdnList.add(fqdn);
                }
                return fqdnList;
            }, "generic_scheduled", "1");

        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failure querying scheduled hosts from DB: "+e.getMessage());
            throw e;
        }
    }

    public static List<Entity> getFailedVms(String type) throws Exception {
        LOG.INFO(PatchingDao.class, "Fetching all failed VMs");
        List<Entity> fqdnList = new ArrayList<Entity>();
        String findSql="select f.id, f.hostname,f.type,f.message,f.date_created,n.fqdn,n.job_id from reparo_maintenance_failures f " +
                "LEFT JOIN reparo_maintenance_nodes n on f.node_id = n.id where f.status = ? and f.type=?";
        try {
            return executeQuery(findSql, rs -> {
                while (rs.next()) {
                    Entity fqdn = new Entity(Entity.PATCH_SERVICE, "dbrecord", rs.getString("fqdn"));
                    String created = formatTimestamp(rs.getTimestamp("date_created"));
                    fqdn.set("host", rs.getString("hostname"));
                    fqdn.set("type", rs.getString("type"));
                    fqdn.set("message", rs.getString("message"));
                    fqdn.set("date_created", created == null ? "-" : created);
                    fqdn.set("hv", rs.getString("fqdn"));
                    fqdn.set("jobid", rs.getString("job_id"));
                    fqdnList.add(fqdn);
                }
                return fqdnList;
            }, "failed", type);

        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failure querying failed VMs from DB: "+e.getMessage());
            throw e;
        }
    }

    public static void getAllInstances(String az, String vpc, HashMap<String, HashMap<String, String>> vms,
                                       HashMap<String, HashMap<String, HashMap<String, String>>> hvsVms) {
        String where;
        Object[] params;
        if (StringUtils.equalsIgnoreCase(vpc, "dev")) {
            where = "vpc not in ('mpt-prod','')";
            params = new Object[0];
        } else {
            where = "vpc=?";
            params = new Object[] {vpc};
        }
        String findSql = "select uuid, hostname, host, project_name, vpc, vm_state, rule_type, rule_attribute, rule_value from reparo_maintenance_" + az + "_instances where host <> '' and " + where;
        try {
            executeQuery(findSql, rs -> {
                while (rs.next()) {
                    HashMap<String, String> vm = new HashMap<String, String>();
                    vm.put("hostname", rs.getString("hostname"));
                    vm.put("host", rs.getString("host"));
                    vm.put("vpc", rs.getString("vpc"));
                    vm.put("vm_state", rs.getString("vm_state"));
                    vm.put("rule_type", rs.getString("rule_type"));
                    vm.put("rule_attribute", rs.getString("rule_attribute"));
                    vm.put("rule_value", rs.getString("rule_value"));
                    vm.put("project_name", rs.getString("project_name"));

                    vms.put(rs.getString("uuid"), vm);
                    HashMap<String, HashMap<String, String>> vmlist;
                    if(hvsVms.containsKey(rs.getString("host"))) {
                        vmlist = hvsVms.get(rs.getString("host"));
                    } else {
                        vmlist = new HashMap<String, HashMap<String, String>>();
                    }
                    vmlist.put(rs.getString("uuid"), vm);
                    hvsVms.put(rs.getString("host"), vmlist);
                }
                return null;
            }, params);

        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failure querying all instances from DB: "+e.getMessage());
            //throw e;
        }
    }

    public static void getAllRules(HashMap<String, HashMap<String, HashMap<String, HashMap<String, String>>>> rules) {
        String findSql = "select type, attribute, value, max_vms, wait_time from reparo_maintenance_rules where enabled=?";
        try {
            executeQuery(findSql, rs -> {
                while (rs.next()) {
                    HashMap<String, HashMap<String, HashMap<String, String>>> attributes;
                    HashMap<String, HashMap<String, String>> values;
                    if (rules.containsKey(rs.getString("type"))) {
                        attributes = rules.get(rs.getString("type"));
                    } else {
                        attributes = new HashMap<String, HashMap<String, HashMap<String, String>>>();
                    }

                    if (attributes.containsKey(rs.getString("attribute"))) {
                        values = attributes.get(rs.getString("attribute"));
                    } else {
                        values = new HashMap<String, HashMap<String, String>>();
                    }
                    HashMap<String, String> details = new HashMap<String, String>();
                    details.put("max_vms", rs.getString("max_vms"));
                    details.put("wait_time", rs.getString("wait_time"));

                    values.put(rs.getString("value"), details);
                    attributes.put(rs.getString("attribute"), values);
                    rules.put(rs.getString("type"), attributes);
                }
                return null;
            }, "1");

        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failure querying all rules from DB: "+e.getMessage());
            //throw e;
        }
    }

    public static Entity getHealthCheckRule(String type, String attribute, String value) throws Exception {
        String findSql = "select status_url, status_response from reparo_maintenance_rules where type=? and attribute=? and value=? and enabled=?";
        try {
            return executeQuery(findSql, rs -> {
                Entity rule = null;
                while (rs.next()) {
                    rule = new Entity(Entity.PATCH_SERVICE, "dbrecord", value);
                    rule.set("url", rs.getString("status_url"));
                    rule.set("response", rs.getString("status_response"));
                }
                return rule;
            }, type, attribute, value, "1");

        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failure querying all rules from DB: "+e.getMessage());
            throw e;
        }
    }

    public static List<String> getScheduledHosts() throws Exception {
        List<String> hosts = new ArrayList<String>();
        String findSql = "select n.fqdn from reparo_maintenance_nodes n LEFT JOIN reparo_maintenance_schedule s on n.schedule_id = s.id "
                + "where n.enabled=? and s.status in (?,?) or n.status in (?,?,?)";
        try {
            return executeQuery(findSql, rs -> {
                while (rs.next()) {
                    String fqdn = rs.getString("fqdn");
                    String host = fqdn.substring(0, fqdn.indexOf("."));
                    hosts.add(host);
                }
                return hosts;
            }, "1", "scheduled", "nova_disabled", "failed", "paused", "inprogress");

        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failure querying all scheduled hosts from DB: "+e.getMessage());
            throw e;
        }
    }

    public static List<String> getBlacklistedHosts() throws Exception {
        List<String> hosts = new ArrayList<String>();
        String findSql = "select fqdn from reparo_blacklisted_hosts where enabled=?";
        try {
            return executeQuery(findSql, rs -> {
                while (rs.next()) {
                    String fqdn = rs.getString("fqdn");
                    String host = fqdn.substring(0, fqdn.indexOf("."));
                    hosts.add(host);
                }
                return hosts;
            }, "1");

        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failure querying all blacklisted hosts from DB: "+e.getMessage());
            throw e;
        }
    }

    public static String getScheduleId(Timestamp start, String run) throws Exception {
        String findSql = "select id from reparo_maintenance_schedule where schedule_start=? and run_id=?";
        try {
            validateScheduleParams(start, run);
            String id = executeQuery(findSql, rs -> {
                String scheduleId = null;
                while (rs.next()) {
                    scheduleId = rs.getString("id");
                }
                return scheduleId;
            }, start, parseRunId(run));
            LOG.INFO(PatchingDao.class, "getScheduleId: " + id);
            return id;

        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failure querying id from schedule table: "+e.getMessage());
            throw e;
        }
    }

    public static String createSchedule(String run, Timestamp start, int duration, String status) throws Exception {
        String insertSql="insert into reparo_maintenance_schedule(run_id,schedule_start,schedule_duration_min,status,date_modified) values(?,?,?,?,?)";
        try {
            validateScheduleParams(start, run);
            Timestamp modifiedDate = currentTimestamp();
            return insertAndReturnGeneratedId(insertSql, parseRunId(run), start, duration, status, modifiedDate);

        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failure to create schedule."+e.getMessage());
            //throw e;
        }
        return null;
    }

    public static void cancelSchedule(String runid) throws Exception {
        String insertSql="update reparo_maintenance_schedule set status=?, date_modified=? where run_id=? and status=?";
        try {
            executeUpdate(insertSql, "canceled", currentTimestamp(), parseRunId(runid), "generic_scheduled");

        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failed to cancel schedule."+e.getMessage());
            //throw e;
        }
    }

    public static void disableGenericHosts(String runid) throws Exception {
        String insertSql="update reparo_orch.reparo_maintenance_nodes set status=?, date_modified=?, enabled=? "
                + "where schedule_id in (select id from reparo_orch.reparo_maintenance_schedule where run_id=?) and status is null and enabled=?";
        try {
            executeUpdate(insertSql, "canceled", currentTimestamp(), "0", parseRunId(runid), "1");

        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failed to disable generic hosts."+e.getMessage());
            //throw e;
        }
    }

    public static int getFailedCountPerRun(String runid) throws Exception {
        String findSql="select n.fqdn from reparo_orch.reparo_maintenance_nodes n INNER JOIN reparo_orch.reparo_maintenance_schedule s on n.schedule_id = s.id "
                + "where s.run_id=? and n.job_id is not null and n.status in (?,?)";

        try {
            return executeQuery(findSql, rs -> {
                int count = 0;
                while (rs.next()) {
                    count++;
                }
                return count;
            }, parseRunId(runid), "paused", "failed");

        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failed to get failed host count."+e.getMessage());
            //throw e;
        }
        return 0;
    }

    public static List<String> getScheduledHostIds(String hv, String run) throws Exception {
        List<String> hostIds = new ArrayList<String>();
        String findSql = "select n.id from reparo_maintenance_nodes n LEFT JOIN reparo_maintenance_schedule s on n.schedule_id = s.id"
                + " where n.fqdn=? and n.enabled=? and s.run_id=?";
        try {
            List<String> result = executeQuery(findSql, rs -> {
                while (rs.next()) {
                    String id = rs.getString("id");
                    hostIds.add(id);
                }
                return hostIds;
            }, hv, "1", parseRunId(run));
            LOG.INFO(PatchingDao.class, "getScheduledHostIds: " + hostIds);
            return result;

        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failure querying scheduled host ids from DB: "+e.getMessage());
            throw e;
        }
    }

    public static boolean isHostScheduled(String host) throws Exception {
        String findSql="select * from reparo_maintenance_nodes where fqdn=? and enabled=? and status is null";
        try {
            return executeQuery(findSql, rs -> {
                while(rs.next()){
                    LOG.INFO(PatchingDao.class, "Host: " + host + " is in scheduled state.");
                    return true;
                }
                return false;
            }, host, "1");
        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failure querying if host is already scheduled: "+e.getMessage());
            //throw e;
        }
        return false;
    }

    public static void disableHost(String id) throws Exception {
        String updateSql="update reparo_maintenance_nodes set enabled=? where id=?";
        try {
            executeUpdate(updateSql, "0", id);

        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failure disabling  host in DB: "+e.getMessage());
            //throw e;
        }
    }

    public static void addHost(String sid, String hv, String az, String vpc, String type, String reboot, String options) throws Exception {
        String insertSql="insert into reparo_maintenance_nodes(schedule_id, fqdn, az, vpc, type, date_created, date_modified, enabled, reboot_required, patch_options) "
                + "values(?,?,?,?,?,?,?,?,?,?)";

        try {
            Timestamp modifiedDate = currentTimestamp();
            String rebootValue;
            if (StringUtils.equals(reboot, "true")) {
                rebootValue = "1";
            } else if (StringUtils.equals(reboot, "false")) {
                rebootValue = "0";
            } else {
                rebootValue = reboot;
            }
            executeUpdate(insertSql, sid, hv, az, vpc, type, modifiedDate, modifiedDate, "1", rebootValue, options);

        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failure adding host."+e.getMessage());
            //throw e;
        }
    }

    public static List<Entity> getPatchingGroups(String status, int window) throws Exception {
        LOG.INFO(PatchingDao.class, "Fetching all the generic groups scheduled from DB");
        List<Entity> groups = new ArrayList<Entity>();
        String findSql="select id, run_id from reparo_maintenance_schedule where status=? and schedule_start <= ? and schedule_start > ?";
        try {
            Timestamp now = currentTimestamp();
            Timestamp windowStart = new Timestamp(now.getTime() - (window * 60_000L));
            return executeQuery(findSql, rs -> {
                while (rs.next()) {
                    Entity group = new Entity(Entity.PATCH_SERVICE, "dbrecord", rs.getString("id"));
                    group.set("groupid", Integer.toString(rs.getInt("id")));
                    group.set("runid", Integer.toString(rs.getInt("run_id")));
                    groups.add(group);
                }
                return groups;
            }, status, now, windowStart);

        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failure querying "+ status + " groups from DB: "+e.getMessage());
            throw e;
        }
    }

    public static List<Entity> getFqdnPerGroup(String groupid) throws Exception {
        LOG.INFO(PatchingDao.class, "Fetching all the fqdns per group");
        List<Entity> fqdnList = new ArrayList<Entity>();
        String findSql="select fqdn, reboot_required, patch_options from reparo_maintenance_nodes where schedule_id = ? and enabled=?";
        try {
            return executeQuery(findSql, rs -> {
                while (rs.next()) {
                    Entity efqdn = new Entity(Entity.PATCH_SERVICE, "dbrecord", rs.getString("fqdn"));
                    efqdn.set("fqdn", rs.getString("fqdn"));
                    efqdn.set("reboot_required", rs.getString("reboot_required"));
                    efqdn.set("patch_options", rs.getString("patch_options"));
                    fqdnList.add(efqdn);
                }
                return fqdnList;
            }, groupid, "1");

        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failure querying fqdns per group from DB: "+e.getMessage());
            throw e;
        }
    }

    public static void updateGroupStatus(String groupid, String transid, String ticketid, String status) {
        String updateSql="update reparo_maintenance_schedule set cr_transaction_id=?, cr=?, status=?, date_modified=? where id=?";
        try {
            executeUpdate(updateSql, transid, ticketid, status, currentTimestamp(), groupid);

        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failure updating group status in DB: "+e.getMessage());
        }
    }

    public static List<Entity> getTriggeredGroups(String status) throws Exception {
        LOG.INFO(PatchingDao.class, "Fetching all the groups triggered in the previous shark runs.");
        List<Entity> groups = new ArrayList<Entity>();
        String findSql="select id, cr_transaction_id, cr from reparo_maintenance_schedule where status=?";
        try {
            return executeQuery(findSql, rs -> {
                while (rs.next()) {
                    Entity group = new Entity(Entity.PATCH_SERVICE, "dbrecord", rs.getString("id"));
                    group.set("groupid", Integer.toString(rs.getInt("id")));
                    group.set("cr_trans_id", rs.getString("cr_transaction_id"));
                    group.set("cr", rs.getString("cr"));
                    groups.add(group);
                }
                return groups;
            }, status);

        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failure querying triggered groups from DB: "+e.getMessage());
            throw e;
        }
    }

    public static List<Entity> getTriggeredFqdn(String groupid) throws Exception {
        LOG.INFO(PatchingDao.class, "Fetching all the fqdns per triggered group");
        List<Entity> fqdnList = new ArrayList<Entity>();
        String findSql="select fqdn, job_id from reparo_maintenance_nodes where schedule_id = ? and job_id is not null";
        try {
            return executeQuery(findSql, rs -> {
                while (rs.next()) {
                    Entity fqdn = new Entity(Entity.PATCH_SERVICE, "dbrecord", rs.getString("fqdn"));
                    fqdn.set("fqdn", rs.getString("fqdn"));
                    fqdn.set("jobid", rs.getString("job_id"));
                    fqdnList.add(fqdn);
                }
                return fqdnList;
            }, groupid);

        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failure querying fqdns per triggered group from DB: "+e.getMessage());
            throw e;
        }
    }

    public static List<String> getMissedGroups(String status) throws Exception {
        LOG.INFO(PatchingDao.class, "Fetching all the groups that missed the scheduled maintenance");
        List<String> groups = new ArrayList<String>();
        String findSql="select id from reparo_maintenance_schedule where status=? and schedule_start <= ?";
        try {
            Timestamp cutoff = new Timestamp(currentTimestamp().getTime() - 120_000L);
            return executeQuery(findSql, rs -> {
                while (rs.next()) {
                    String group = rs.getString("id");
                    groups.add(group);
                }
                return groups;
            }, status, cutoff);

        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failure querying missed groups from DB: "+e.getMessage());
            throw e;
        }
    }

    public static List<String> getHostsPerGroup(String groupid, String type) throws Exception {
        LOG.INFO(PatchingDao.class, "Fetching all the fqdns per group");
        List<String> fqdnList = new ArrayList<String>();
        String findSql="select fqdn from reparo_maintenance_nodes where schedule_id = ? and enabled=? and type = ?";
        try {
            return executeQuery(findSql, rs -> {
                while (rs.next()) {
                    fqdnList.add(rs.getString("fqdn"));
                }
                return fqdnList;
            }, groupid, "1", type);

        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failure querying fqdns per group from DB: "+e.getMessage());
            throw e;
        }
    }

    public static Entity getRunDetails(String runid) throws Exception {
        LOG.INFO(PatchingDao.class, "Fetching run name");
        String findSql="select name, profile_id, created_by, max_failures from reparo_maintenance_runs where id = ?";
        try {
            return executeQuery(findSql, rs -> {
                Entity run = null;
                while (rs.next()) {
                    run = new Entity(Entity.PATCH_SERVICE, "dbrecord", rs.getString("name"));
                    run.set("name", rs.getString("name"));
                    run.set("pid", rs.getString("profile_id"));
                    run.set("user", rs.getString("created_by"));
                    run.set("maxfail", rs.getString("max_failures"));
                }
                return run;
            }, parseRunId(runid));

        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failure querying run name from DB: "+e.getMessage());
            throw e;
        }
    }

    public static Entity getProfileDetails(String pid) throws Exception {
        LOG.INFO(PatchingDao.class, "Fetching profile name");
        String findSql="select name, cms_query, created_by, allowed_users, allowed_users_list from reparo_maintenance_profiles where id = ?";
        try {
            return executeQuery(findSql, rs -> {
                Entity profile = null;
                while (rs.next()) {
                    profile = new Entity(Entity.PATCH_SERVICE, "dbrecord", rs.getString("name"));
                    profile.set("name", rs.getString("name"));
                    profile.set("cms", rs.getString("cms_query"));
                    profile.set("user", rs.getString("created_by"));
                    profile.set("allowedUsers", rs.getString("allowed_users"));
                    profile.set("allowedUserList", rs.getString("allowed_users_list"));
                }
                return profile;
            }, pid);

        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failure querying profile name from DB: "+e.getMessage());
            throw e;
        }
    }

    private static final String PROFILE_INFORMATION_SELECT = "select id, name, created_by, enabled, type, cms_query, host_list, allowed_users_list from reparo_maintenance_profiles where ";

    public static Entity getProfileInformation(String pid) throws Exception {
        LOG.INFO(PatchingDao.class, "Fetching profile details");
        try {
            String findSql = PROFILE_INFORMATION_SELECT + "id = ?";
            return executeQuery(findSql, rs -> {
                Entity profile = null;
                while (rs.next()) {
                    profile = new Entity(Entity.PATCH_SERVICE, "dbrecord", rs.getString("name"));
                    profile.set("profile_id", rs.getString("id"));
                    profile.set("profile_name", rs.getString("name"));
                    String status = StringUtils.equals(rs.getString("enabled"), "1") ? "approved" : "pending_approval";
                    profile.set("profile_status", status);
                    String userlist = null;
                    String tempul = rs.getString("allowed_users_list");
                    if (StringUtils.isNotBlank(tempul)) {
                        tempul = tempul.replaceAll(":", ",");
                        userlist = tempul.substring(1, tempul.length()-1);
                    }
                    profile.set("allowed_users_list", userlist);

                    List<Entity> ehosts = new ArrayList<Entity>();
                    if (StringUtils.equals(rs.getString("type"), "hostlist")) {
                        String hosts = rs.getString("host_list");
                        String fqdns = hosts.replaceAll("\\s", "");
                        PaasResponse r = new PaasResponse("saltStatus", fqdns, null, null, null);
                        HashMap<String, String> smap = SaltManager.getInstance().checkSaltStatus(r, fqdns);

                        String[] dblist = hosts.split("[\\s,]+");
                        for (String host : dblist) {
                            Entity eos = StateServer.getInstance().getHostKernel(host);
                            if (eos == null) {
                                LOG.INFO(PatchingDao.class, "Host not found in CMS");
                                continue;
                            }
                            Entity ehost = new Entity(Entity.CMS_SERVICE, "ebossCompliance", host);
                            ehost.set("host", host);
                            ehost.set("os", eos.contains("os") ? eos.get("os") : "N/A");
                            ehost.set("osversion", eos.contains("osversion") ? eos.get("osversion") : "N/A");
                            ehost.set("kernel", eos.contains("kernel") ? eos.get("kernel") : "N/A");
                            ehost.set("ebossRelease", eos.contains("ebossRelease") ? eos.get("ebossRelease") : "N/A");
                            ehost.set("isCompliant", isCompliant(host, eos) ? "true" : "false");
                            String type = eos.contains("type") ? eos.get("type") : null;
                            String saltStatus = null;
                            if (StringUtils.equalsIgnoreCase(type, "container")) {
                                saltStatus = type;
                            } else {
                                saltStatus = smap.get(host);
                                if (StringUtils.equalsIgnoreCase(saltStatus, "offline")) {
                                    if (!NetworkUtil.pingUsingBash(host)) {
                                        saltStatus = "hostdown";
                                    }
                                }
                            }
                            ehost.set("saltStatus", saltStatus);
                            ehosts.add(ehost);
                        }
                        profile.setChildren("hosts", ehosts);
                    } else if (StringUtils.equals(rs.getString("type"), "cmsquery")) {
                        String tempQuery = rs.getString("cms_query");
                        String addQuery = null;
                        if (StringUtils.contains(tempQuery, ".nodeServer")) {
                            addQuery = "+.osProfileInstance{@os,@osversion,@kernel,@ebossRelease}";
                        } else {
                            addQuery = ".nodeServer[@adminStatus != \"FLEXCHECK\" AND @assetStatus != \"sunset\"]{@nodeType}+.osProfileInstance{@os,@osversion,@kernel,@ebossRelease}";
                        }
                        String cmsQuery = tempQuery + addQuery;
                        ehosts = getAppHostOsDetails(cmsQuery);
                        profile.setChildren("hosts", ehosts);
                    }
                }
                return profile;
            }, pid);

        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failure querying profile details from DB: "+e.getMessage());
            throw e;
        }
    }


    public static Entity getProfileInformationByName(String pname) throws Exception {

        LOG.INFO(PatchingDao.class, "Fetching profile details by name");

        try {
            String findSql = PROFILE_INFORMATION_SELECT + "name = ?";
            return executeQuery(findSql, rs -> {
                Entity profile = null;
                while (rs.next()) {
                    profile = new Entity(Entity.PATCH_SERVICE, "dbrecord", rs.getString("name"));
                    profile.set("profile_id", rs.getString("id"));
                    profile.set("profile_name", rs.getString("name"));
                    String status = StringUtils.equals(rs.getString("enabled"), "1") ? "approved" : "pending_approval";
                    profile.set("profile_status", status);
                    String userlist = null;
                    String tempul = rs.getString("allowed_users_list");
                    if (StringUtils.isNotBlank(tempul)) {
                        tempul = tempul.replaceAll(":", ",");
                        userlist = tempul.substring(1, tempul.length()-1);
                    }
                    profile.set("allowed_users_list", userlist);

                    List<Entity> ehosts = new ArrayList<Entity>();
                    if (StringUtils.equals(rs.getString("type"), "hostlist")) {
                        String hosts = rs.getString("host_list");
                        String fqdns = hosts.replaceAll("\\s", "");
                        PaasResponse r = new PaasResponse("saltStatus", fqdns, null, null, null);
                        HashMap<String, String> smap = SaltManager.getInstance().checkSaltStatus(r, fqdns);

                        String[] dblist = hosts.split("[\\s,]+");
                        for (String host : dblist) {
                            Entity eos = StateServer.getInstance().getHostKernel(host);
                            if (eos == null) {
                                LOG.INFO(PatchingDao.class, "Host not found in CMS");
                                continue;
                            }
                            Entity ehost = new Entity(Entity.CMS_SERVICE, "ebossCompliance", host);
                            ehost.set("host", host);
                            ehost.set("os", eos.contains("os") ? eos.get("os") : "N/A");
                            ehost.set("osversion", eos.contains("osversion") ? eos.get("osversion") : "N/A");
                            ehost.set("kernel", eos.contains("kernel") ? eos.get("kernel") : "N/A");
                            ehost.set("ebossRelease", eos.contains("ebossRelease") ? eos.get("ebossRelease") : "N/A");
                            ehost.set("isCompliant", isCompliant(host, eos) ? "true" : "false");
                            String type = eos.contains("type") ? eos.get("type") : null;
                            String saltStatus = null;
                            if (StringUtils.equalsIgnoreCase(type, "container")) {
                                saltStatus = type;
                            } else {
                                saltStatus = smap.get(host);
                                if (StringUtils.equalsIgnoreCase(saltStatus, "offline")) {
                                    if (!NetworkUtil.pingUsingBash(host)) {
                                        saltStatus = "hostdown";
                                    }
                                }
                            }
                            ehost.set("saltStatus", saltStatus);
                            ehosts.add(ehost);
                        }
                        profile.setChildren("hosts", ehosts);
                    } else if (StringUtils.equals(rs.getString("type"), "cmsquery")) {
                        String tempQuery = rs.getString("cms_query");
                        String addQuery = null;
                        if (StringUtils.contains(tempQuery, ".nodeServer")) {
                            addQuery = "+.osProfileInstance{@os,@osversion,@kernel,@ebossRelease}";
                        } else {
                            addQuery = ".nodeServer[@adminStatus != \"FLEXCHECK\" AND @assetStatus != \"sunset\"]{@nodeType}+.osProfileInstance{@os,@osversion,@kernel,@ebossRelease}";
                        }
                        String cmsQuery = tempQuery + addQuery;
                        ehosts = getAppHostOsDetails(cmsQuery);
                        profile.setChildren("hosts", ehosts);
                    }
                }
                return profile;
            }, pname);

        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failure querying profile details from DB: "+e.getMessage());
            throw e;
        }
    }

    private static String toEnabledValue(boolean approved) {
        return approved ? "1" : "0";
    }

    public static List<Entity> getAppHostOsDetails(String query) {
        EntityResult er = StateServer.getInstance().getAppHosts(query);
        List<Entity> ehosts = new ArrayList<Entity>();
        if(er != null && er.getResult() != null && er.getResult().size() > 0) {
            List<String> hosts = new ArrayList<String>();
            for (Entity eos : er.getResult()) {
                if (StringUtils.isNotBlank(eos.get("label"))) {
                    hosts.add(eos.get("label"));
                }
            }
            String fqdns = hosts.toString();
            if (StringUtils.isNotBlank(fqdns) && fqdns.length() > 1) {
                fqdns = fqdns.substring(1, fqdns.length()-1).replaceAll("\\s", "");
            }
            PaasResponse r = new PaasResponse("saltStatus", fqdns, null, null, null);
            HashMap<String, String> smap = SaltManager.getInstance().checkSaltStatus(r, fqdns);
            for (Entity eos : er.getResult()) {
                String host = eos.get("label");
                if (StringUtils.isBlank(host)) {
                    continue;
                }
                Entity ehost = new Entity(Entity.CMS_SERVICE, "ebossCompliance", host);
                ehost.set("host", host);
                ehost.set("os", eos.contains("os") ? eos.get("os") : "N/A");
                ehost.set("osversion", eos.contains("osversion") ? eos.get("osversion") : "N/A");
                ehost.set("kernel", eos.contains("kernel") ? eos.get("kernel") : "N/A");
                ehost.set("ebossRelease", eos.contains("ebossRelease") ? eos.get("ebossRelease") : "N/A");
                ehost.set("isCompliant", isCompliant(host, eos) ? "true" : "false");
                String type = eos.contains("type") ? eos.get("type") : null;
                String saltStatus = null;
                if (StringUtils.equalsIgnoreCase(type, "container")) {
                    saltStatus = type;
                } else {
                    saltStatus = smap.get(host);
                    if (StringUtils.equalsIgnoreCase(saltStatus, "offline")) {
                        if (!NetworkUtil.pingUsingBash(host)) {
                            saltStatus = "hostdown";
                        }
                    }
                }
                ehost.set("saltStatus", saltStatus);
                ehosts.add(ehost);
            }
        }
        return ehosts;
    }

    public static HashMap<String, String> getProfileHostsMapping() throws Exception {
        LOG.INFO(PatchingDao.class, "Fetching all the hosts per runid");
        String findSql="select id, type, cms_query, host_list from reparo_maintenance_profiles where enabled=? and status is null";
        try {
            return executeQuery(findSql, rs -> {
                HashMap<String, String> map = new HashMap<String, String>();
                while (rs.next()) {
                    if (StringUtils.equals(rs.getString("type"), "hostlist")) {
                        map.put(rs.getString("id"), rs.getString("host_list"));
                    } else if (StringUtils.equals(rs.getString("type"), "cmsquery")) {
                        String tempQuery = rs.getString("cms_query");
                        String addQuery = null;
                        if (StringUtils.contains(tempQuery, ".nodeServer")) {
                            addQuery = "+.osProfileInstance{@os,@osversion,@kernel,@ebossRelease}";
                        } else {
                            addQuery = ".nodeServer[@adminStatus != \"FLEXCHECK\" AND @assetStatus != \"sunset\"]{@nodeType}+.osProfileInstance{@os,@osversion,@kernel,@ebossRelease}";
                        }
                        String cmsQuery = tempQuery + addQuery;
                        String hosts = getAllAppHosts(cmsQuery);
                        map.put(rs.getString("id"), hosts);
                    }
                }
                return map;
            }, "1");

        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failure querying hosts per run from DB: "+e.getMessage());
            throw e;
        }
    }

    public static String getAllAppHosts(String query) {
        EntityResult er = StateServer.getInstance().getAppHosts(query);
        List<String> hostlist = new ArrayList<String>();
        if(er != null && er.getResult() != null && er.getResult().size() > 0) {
            for (Entity e : er.getResult()) {
                hostlist.add(e.get("label"));
            }
            String str = hostlist.toString();
            return str.substring(1, str.length()-1);
        }
        return null;
    }

    public static String getAllComplaintAppHosts(String query) {
        EntityResult er = StateServer.getInstance().getAppHosts(query);
        List<String> hostlist = new ArrayList<String>();
        if(er != null && er.getResult() != null && er.getResult().size() > 0) {
            for (Entity e : er.getResult()) {
                String host = e.get("label");
                if(isCompliant(host, e)) {
                    hostlist.add(host);
                }
            }
        }
        if(hostlist.size() > 0) {
            String str = hostlist.toString();
            return str.substring(1, str.length()-1);
        }
        return null;
    }

    public static String getAllNonComplaintAppHosts(String query) {
        EntityResult er = StateServer.getInstance().getAppHosts(query);
        List<String> hostlist = new ArrayList<String>();
        if(er != null && er.getResult() != null && er.getResult().size() > 0) {
            for (Entity e : er.getResult()) {
                String host = e.get("label");
                if(!isCompliant(host, e)) {
                    hostlist.add(host);
                }
            }
        }
        if(hostlist.size() > 0) {
            String str = hostlist.toString();
            return str.substring(1, str.length()-1);
        }
        return null;
    }

    public static boolean isCompliant(String fqdn, Entity eos) {
        String os =  eos.contains("os") ? eos.get("os") : "";
        String osversion = eos.contains("osversion") ? eos.get("osversion") : "";
        String kernelCms = eos.contains("kernel") ? eos.get("kernel") : "";
        String ebossRelease = eos.contains("ebossRelease") ? eos.get("ebossRelease") : "";

        try {
            if (StringUtils.equals(PaasContext.getProperty("eboss.compliance.filter.default"), "ebossRelease")) {
                if (StringUtils.isBlank(ebossRelease)) {
                    return false;
                } else {
                    HashMap<String, String> eversions = PatchingDao.getEbossVersions();
                    String ubuntuEboss = eversions.get("ubuntu");
                    if (StringUtils.isBlank(ubuntuEboss)) {
                        ubuntuEboss = PaasContext.getProperty("patching.eboss.ubuntu.release");
                    }
                    String centosEboss = eversions.get("centos");
                    if (StringUtils.isBlank(centosEboss)) {
                        centosEboss = PaasContext.getProperty("patching.eboss.centos.release");
                    }
                    String rhelEboss = eversions.get("rhel");
                    if (StringUtils.isBlank(rhelEboss)) {
                        rhelEboss = PaasContext.getProperty("patching.eboss.rhel.release");
                    }
                    if (StringUtils.equalsIgnoreCase(os, "Ubuntu")) {
                        return StringUtils.equals(ebossRelease, ubuntuEboss);
                    } else if (StringUtils.equalsIgnoreCase(os, "CentOS")) {
                        return StringUtils.equals(ebossRelease, centosEboss);
                    } else if (StringUtils.equalsIgnoreCase(os, "RedHatEnterpriseServer") || StringUtils.equalsIgnoreCase(os, "RedHatEnterprise")) {
                        return StringUtils.equals(ebossRelease, rhelEboss);
                    }
                }
            } else if (StringUtils.equals(PaasContext.getProperty("eboss.compliance.filter.default"), "kernel")) {
                if (StringUtils.equalsIgnoreCase(kernelCms, "unknown") || StringUtils.equalsIgnoreCase(osversion, "unknown")
                        || StringUtils.isBlank(os) || StringUtils.isBlank(osversion) || StringUtils.isBlank(kernelCms)) {
                    return false;
                }
                if (StringUtils.equalsIgnoreCase(os, "Ubuntu")) {
                    String kernel = kernelCms.substring(kernelCms.indexOf("Linux ") + 6, kernelCms.indexOf("-generic")).replaceAll("[.-]", "");
                    if (osversion.startsWith("14.")) {
                        if (kernel.startsWith("313")) {
                            int minKernel = PaasContext.getIntProperty("ubuntu14.min.kernel1", 3130137);
                            return Integer.parseInt(kernel) >= minKernel;
                        } else if (kernel.startsWith("440")) {
                            int minKernel = PaasContext.getIntProperty("ubuntu14.min.kernel2", 440104);
                            return Integer.parseInt(kernel) >= minKernel;
                        }
                    } else if (osversion.startsWith("16.")) {
                        int minKernel = PaasContext.getIntProperty("ubuntu16.min.kernel", 440104);
                        return Integer.parseInt(kernel) >= minKernel;
                    }
                } else if (StringUtils.equalsIgnoreCase(os, "CentOS")) {
                    String kernel = kernelCms.substring(kernelCms.indexOf("Linux ") + 6, kernelCms.indexOf(".el")).replaceAll("[.-]", "");
                    long curKernel = Long.parseLong(kernel);
                    if (osversion.startsWith("6.")) {
                        long minKernel = Long.parseLong(PaasContext.getProperty("centos6.min.kernel"));
                        return Long.compare(curKernel, minKernel) >= 0;
                    } else if (osversion.startsWith("7.")) {
                        long minKernel = Long.parseLong(PaasContext.getProperty("centos7.min.kernel"));
                        return Long.compare(curKernel, minKernel) >= 0;
                    }
                } else if (StringUtils.equalsIgnoreCase(os, "RedHatEnterpriseServer")) {
                    String kernel = kernelCms.substring(kernelCms.indexOf("Linux ") + 6, kernelCms.indexOf(".el")).replaceAll("[.-]", "");
                    long curKernel = Long.parseLong(kernel);
                    if (osversion.startsWith("6.")) {
                        long minKernel = Long.parseLong(PaasContext.getProperty("redhat6.min.kernel"));
                        return Long.compare(curKernel, minKernel) >= 0;
                    } else if (osversion.startsWith("7.")) {
                        long minKernel = Long.parseLong(PaasContext.getProperty("redhat7.min.kernel"));
                        return Long.compare(curKernel, minKernel) >= 0;
                    }
                }
            }
        } catch (Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Exception performing eboss compliance check on host: " + fqdn);
        }
        return false;
    }

    public static HashMap<String, String> getCompliantProfileHostsMapping() throws Exception {
        LOG.INFO(PatchingDao.class, "Fetching all the compliant hosts per runid");
        String findSql="select id, type, cms_query, host_list from reparo_maintenance_profiles where enabled=? and status is null";
        try {
            return executeQuery(findSql, rs -> {
                HashMap<String, String> map = new HashMap<String, String>();
                while (rs.next()) {
                    if (StringUtils.equals(rs.getString("type"), "hostlist")) {
                        List<String> finalCompliant = new ArrayList<String>();
                        String dbHostlist = rs.getString("host_list");
                        String[] dblist = dbHostlist.split("[\\s,]+");
                        for (String host : dblist) {
                            Entity e = StateServer.getInstance().getHostKernel(host);
                            if (e == null) {
                                LOG.INFO(PatchingDao.class, "Host not found in CMS");
                                continue;
                            }
                            if(isCompliant(host, e)) {
                                finalCompliant.add(host);
                            }
                        }
                        if(finalCompliant.size() > 0) {
                            String str = finalCompliant.toString();
                            map.put(rs.getString("id"), str.substring(1, str.length()-1));
                        } else {
                            map.put(rs.getString("id"), null);
                        }
                    } else if (StringUtils.equals(rs.getString("type"), "cmsquery")) {
                        String tempQuery = rs.getString("cms_query");
                        String addQuery = null;
                        if (StringUtils.contains(tempQuery, ".nodeServer")) {
                            addQuery = "+.osProfileInstance{@os,@osversion,@kernel,@ebossRelease}";
                        } else {
                            addQuery = ".nodeServer[@adminStatus != \"FLEXCHECK\" AND @assetStatus != \"sunset\"]{@nodeType}+.osProfileInstance{@os,@osversion,@kernel,@ebossRelease}";
                        }
                        String cmsQuery = tempQuery + addQuery;
                        String hosts = getAllComplaintAppHosts(cmsQuery);
                        map.put(rs.getString("id"), hosts);
                    }
                }
                return map;
            }, "1");

        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failure querying compliant hosts per run from DB: "+e.getMessage());
            throw e;
        }
    }

    public static String getNonCompliantProfileHostsMapping(String pid) throws Exception {
        LOG.INFO(PatchingDao.class, "Fetching all the non-compliant hosts in profile: " + pid);
        String hlist = null;
        String findSql="select type, cms_query, host_list from reparo_maintenance_profiles where id=? and enabled=? and status is null";
        try {
            hlist = executeQuery(findSql, rs -> {
                String result = null;
                while (rs.next()) {
                    if (StringUtils.equals(rs.getString("type"), "hostlist")) {
                        List<String> finalNonCompliant = new ArrayList<String>();
                        String dbHostlist = rs.getString("host_list");
                        String[] dblist = dbHostlist.split("[\\s,]+");
                        for (String host : dblist) {
                            Entity e = StateServer.getInstance().getHostKernel(host);
                            if (e == null) {
                                LOG.INFO(PatchingDao.class, "Host not found in CMS");
                                continue;
                            }
                            if(!isCompliant(host, e)) {
                                finalNonCompliant.add(host);
                            }
                        }
                        if(finalNonCompliant.size() > 0) {
                            String str = finalNonCompliant.toString();
                            result = str.substring(1, str.length()-1);
                        }
                    } else if (StringUtils.equals(rs.getString("type"), "cmsquery")) {
                        String tempQuery = rs.getString("cms_query");
                        String addQuery = null;
                        if (StringUtils.contains(tempQuery, ".nodeServer")) {
                            addQuery = "+.osProfileInstance{@os,@osversion,@kernel,@ebossRelease}";
                        } else {
                            addQuery = ".nodeServer[@adminStatus != \"FLEXCHECK\" AND @assetStatus != \"sunset\"]{@nodeType}+.osProfileInstance{@os,@osversion,@kernel,@ebossRelease}";
                        }
                        String cmsQuery = tempQuery + addQuery;
                        result = getAllNonComplaintAppHosts(cmsQuery);
                    }
                }
                return result;
            }, pid, "1");

        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failure querying non-compliant hosts in profile: " + pid + " from DB: "+e.getMessage());
        }
        return hlist;
    }

    public static String createRun(String name, String profileid, String user, String failcount) throws Exception {
        String insertSql="insert into reparo_maintenance_runs(name,profile_id,date_created,created_by,max_failures) values(?,?,?,?,?)";
        try {
            Timestamp modifiedDate = currentTimestamp();
            return insertAndReturnGeneratedId(insertSql, name, profileid, modifiedDate, user, failcount);
        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failure to create run."+e.getMessage());
        }
        return null;
    }

    public static String createProfile(String name, String description, String source, String cms, String hosts, String allowedUsers, String allowedUsersList, String user, boolean approved) throws Exception {
        String insertSql="insert into reparo_maintenance_profiles(name,description,type,cms_query,host_list,enabled,allowed_users,allowed_users_list,date_created,aul_updated_at,created_by) values(?,?,?,?,?,?,?,?,?,?,?)";
        try {
            Timestamp modifiedDate = currentTimestamp();
            return insertAndReturnGeneratedId(insertSql, name, description, source, cms, hosts, toEnabledValue(approved), allowedUsers, allowedUsersList, modifiedDate, modifiedDate, user);
        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failed to create a profile. "+e.getMessage());
        }
        return null;
    }

    public static boolean isProfileApproved(String pid) throws Exception {
        String findSql="select * from reparo_maintenance_profiles where id=? and enabled=?";
        try {
            return queryExists(findSql, pid, toEnabledValue(true));
        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failure querying profile status: "+e.getMessage());
        }
        return false;
    }

    public static void deleteProfile(String pid) throws Exception {
        String deleteSql="update reparo_maintenance_profiles set status=? where id=?";
        try {
            executeUpdate(deleteSql, "deleted", pid);
        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failure marking the profile " + pid + " as deleted. "+e.getMessage());
        }
    }

    public static void updateProfile(String id, String source, String cms, String hosts, String allowedUsers, String allowedUsersList, String user, boolean approved) throws Exception {
        String updateSql = "update reparo_maintenance_profiles set type=?, cms_query=?, host_list=?, enabled=?, allowed_users=?, allowed_users_list=?, date_created=?, aul_updated_at=?, created_by=? where id=?";
        try {
            Timestamp modifiedDate = currentTimestamp();
            executeUpdate(updateSql, source, cms, hosts, toEnabledValue(approved), allowedUsers, allowedUsersList, modifiedDate, modifiedDate, user, id);
        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failure to update profile."+e.getMessage());
        }
    }

    public static void updateUsers(String runid, String accesslist) {
        String updateSql = "update reparo_maintenance_runs set allowed_users=? where id=?";
        try {
            executeUpdate(updateSql, accesslist, parseRunId(runid));
        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failure updating accesslist per run in DB: "+e.getMessage());
        }
    }

    public static void updateNodeStatus(String fqdn, String status, String jobid) throws Exception {
        String updateSql = null;
        Timestamp modifiedDate = currentTimestamp();
        if (StringUtils.equals(status, "inprogress")) {
            updateSql = "update reparo_maintenance_nodes set status=?, start_time=?, date_modified=?, job_id=? where fqdn=? and enabled=?";
        } else if (StringUtils.equals(status, "completed") || StringUtils.equals(status, "failed")
                || StringUtils.equals(status, "paused")) {
            updateSql = "update reparo_maintenance_nodes set status=?, end_time=?, date_modified=?, job_id=? where fqdn=? and enabled=?";
        }
        try {
            executeUpdate(updateSql, status, modifiedDate, modifiedDate, jobid, fqdn, "1");

        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failure updating status in DB: "+e.getMessage());
        }
    }

    public static List<Entity> getGenericProfiles() throws Exception {
        LOG.INFO(PatchingDao.class, "Fetching all approved generic profiles");
        List<Entity> profiles = new ArrayList<Entity>();
        String findSql = "select id, name from reparo_maintenance_profiles where enabled=? and status is null";
        try {
            return executeQuery(findSql, rs -> {
                while (rs.next()) {
                    Entity profile = new Entity(Entity.PATCH_SERVICE, "dbrecord", rs.getString("name"));
                    profile.set("profileid", rs.getString("id"));
                    profile.set("name", rs.getString("name"));
                    profiles.add(profile);
                }
                return profiles;
            }, "1");

        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failure querying generic profiles from DB: "+e.getMessage());
            throw e;
        }
    }

    public static String getLatestRunId(String user) throws Exception {
        String findSql = "select id from reparo_maintenance_runs where created_by=? order by date_created desc";
        try {
            String id = querySingleString(findSql, "id", user);
            LOG.INFO(PatchingDao.class, "getLatestRunId: " + id);
            return id;
        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failure querying latest run id from runs table: "+e.getMessage());
            throw e;
        }
    }

    public static String maintCr(String fqdn) throws Exception {
        LOG.INFO(PatchingDao.class, "Fetching maint CR");
        String findSql="SELECT s.cr FROM reparo_maintenance_schedule s INNER JOIN reparo_maintenance_nodes n on s.id = n.schedule_id where n.fqdn=? and n.enabled=?";
        try {
            return executeQuery(findSql, rs -> {
                String cr = null;
                while (rs.next()) {
                    cr = rs.getString("cr");
                }
                return cr;
            }, fqdn, "1");
        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failure querying CR: "+e.getMessage());
            throw e;
        }
    }

    public static HashMap<String, String> getEbossVersions() throws Exception {
        LOG.INFO(PatchingDao.class, "Fetching current eboss versions");
        HashMap<String, String> map = new HashMap<String, String>();
        String findSql="select os, version from reparo_maintenance_eboss_release_versions";
        try {
            return executeQuery(findSql, rs -> {
                while (rs.next()) {
                    map.put(rs.getString("os"), rs.getString("version"));
                }
                return map;
            });
        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failure querying eboss release versions from DB: "+e.getMessage());
            throw e;
        }
    }

    public static boolean osExists(String os) throws Exception {
        String findSql="select * from reparo_maintenance_eboss_release_versions where os=?";
        try {
            return queryExists(findSql, os);
        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failure querying OS: "+e.getMessage());
        }
        return false;
    }

    private static boolean queryExists(String sql, Object... params) throws Exception {
        return executeQuery(sql, rs -> {
            while (rs.next()) {
                return true;
            }
            return false;
        }, params);
    }

    private static String querySingleString(String sql, String columnName, Object... params) throws Exception {
        return executeQuery(sql, rs -> {
            while (rs.next()) {
                return rs.getString(columnName);
            }
            return null;
        }, params);
    }

    private static String insertAndReturnGeneratedId(String sql, Object... params) throws Exception {
        Number value = DBAccess.insertAndReturnGeneratedKey(sql, params);
        return value == null ? null : String.valueOf(value.longValue());
    }

    private static void validateScheduleParams(Timestamp start, String run) {
        if (start == null) {
            throw new IllegalArgumentException("schedule start timestamp may not be null");
        }
        parseRunId(run);
    }

    private static Integer parseRunId(String run) {
        return IdParserUtil.parsePositiveInt(run, "run id");
    }

    public static void insertEbossVersion(String os, String version) throws Exception {
        LOG.INFO(PatchingDao.class, "Inserting eboss release version for OS: " + os);
        String insertSql="insert into reparo_maintenance_eboss_release_versions(os,version,date_modified) values(?,?,?)";
        try {
            executeUpdate(insertSql, os, version, currentTimestamp());
        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failure to insert " + os + " eboss version: " +e.getMessage());
        }
    }

    public static void updateEbossVersion(String os, String version) throws Exception {
        LOG.INFO(PatchingDao.class, "Updating eboss release version for OS: " + os);
        String updateSql="update reparo_maintenance_eboss_release_versions set version=?, date_modified=? where os=?";
        try {
            executeUpdate(updateSql, version, currentTimestamp(), os);
        } catch(Exception e) {
            LOG.ERROR(PatchingDao.class, e, "Failure updating eboss release version for: " + os + " in DB: "+e.getMessage());
        }
    }

    private static String formatTimestamp(Timestamp timestamp) {
        if (timestamp == null) {
            return null;
        }
        return new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date(timestamp.getTime()));
    }

    private static Timestamp currentTimestamp() {
        return new Timestamp(System.currentTimeMillis());
    }

    private static int executeUpdate(String sql, Object... params) throws SQLException {
        int rowsUpdated = DBAccess.update(sql, params);
        if (rowsUpdated <= 0) {
            throw new SQLException("DBAccess.update returned no affected rows.");
        }
        return rowsUpdated;
    }

    private static <T> T executeQuery(String sql, ResultSetHandler<T> handler, Object... params) {
        return DBAccess.query(handler, sql, params);
    }
}
