package com.ebay.cloud.reparo.cmscleanup;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import org.apache.commons.lang.StringUtils;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.db.DBAccess;
import com.ebay.cloud.reparo.jobs.bmmaintenance.MafDao;
import com.ebay.cloud.reparo.util.LOG;

public class CMSCleanupDao {

    public static Entity getFiltersByType(String type) throws Exception {
        LOG.INFO(CMSCleanupDao.class, "Fetching fields to display and filters to apply by object type");
        Entity efilter = null;
        String findSql = "select display_fields AS displayFields, filters from reparo_cmscleanup_viewobjects where type=?";
        try {
            List<ViewObjectRow> results = DBAccess.query(ViewObjectRow.class, findSql, type);
            int i = 0;
            while (i < results.size()) {
                ViewObjectRow row = results.get(i);
                efilter = new Entity(Entity.MAF_SERVICE, "dbrecord", type);
                efilter.set("fields", row.getDisplayFields());
                efilter.set("filters", row.getFilters());
                i++;
            }
            return efilter;

        } catch (Exception e) {
            LOG.ERROR(CMSCleanupDao.class, e, "Failure querying CMS object filters from DB: " + e.getMessage());
            throw e;
        }
    }

    public static List<String> getAddedIPByUser(String user) {
        List<String> ipList = new ArrayList<String>();
        String findSql = "select ip_address AS ipAddress, CONCAT('', create_date) AS createDate from reparo_cmscleanup_ip_add where user_id=? ";
        if (StringUtils.equalsIgnoreCase(user, "rmcelroy")) {
            findSql = findSql + " order by create_date desc limit 1000";
        }
        try {
            List<IpAddressRow> results = DBAccess.query(IpAddressRow.class, findSql, user);
            int i = 0;
            while (i < results.size()) {
                IpAddressRow row = results.get(i);
                ipList.add(row.getIpAddress() + "@" + row.getCreateDate());
                i++;
            }
            return ipList;

        } catch (Exception e) {
            LOG.ERROR(CMSCleanupDao.class, e, "Failure getAddedIPByUser from DB: " + e.getMessage());
        }
        return null;
    }


    public static List<String> getAllAdded() {
        List<String> ipList = new ArrayList<String>();
        String findSql = "select ip_address AS ipAddress from reparo_cmscleanup_ip_add";
        try {
            List<IpAddressRow> results = DBAccess.query(IpAddressRow.class, findSql);
            int i = 0;
            while (i < results.size()) {
                IpAddressRow row = results.get(i);
                ipList.add(row.getIpAddress());
                i++;
            }
            return ipList;

        } catch (Exception e) {
            LOG.ERROR(CMSCleanupDao.class, e, "Failure getAddedIPByUser from DB: " + e.getMessage());
        }
        return null;
    }

    public static void deleteRecordByIpAndUser(String ip, String user) throws Exception {
        String deleteSql = "DELETE FROM reparo_cmscleanup_ip_add WHERE ip_address = ? AND user_id = ?";
        try {
            int rowsUpdated = DBAccess.update(deleteSql, ip, user);
            if (rowsUpdated > 0) {
                LOG.INFO(CMSCleanupDao.class, "Record deleted successfully for IP: " + ip + " and User ID: " + user);
                return;
            }
            throw new Exception("Failure deleting record for IP: " + ip + " and User ID: " + user);
        } catch (Exception e) {
            LOG.ERROR(CMSCleanupDao.class, e, "Failure deleting record for IP: " + ip + " and User ID: " + user + ": " + e.getMessage());
            throw e;
        }
    }

    public static List<String> getDTByUser(String user) throws Exception {
        LOG.INFO(CMSCleanupDao.class, "Fetching fields to display and filters to apply by object type");
        List<String> dtList = new ArrayList<String>();
        String findSql = "select dedicated_team AS dedicatedTeam, users from reparo_cmscleanup_dtusermapping";
        try {
            List<DedicatedTeamRow> results = DBAccess.query(DedicatedTeamRow.class, findSql);
            int i = 0;
            while (i < results.size()) {
                DedicatedTeamRow row = results.get(i);
                String dt = row.getDedicatedTeam();
                String users = row.getUsers();
                String userArr[] = users.split(",");
                List<String> ulist = Arrays.asList(userArr);
                if (ulist.contains(user)) {
                    dtList.add(dt);
                }
                i++;
            }
            return dtList;

        } catch (Exception e) {
            LOG.ERROR(CMSCleanupDao.class, e, "Failure querying CMS object filters from DB: " + e.getMessage());
            throw e;
        }
    }

    public static HashMap<String, Integer> getPingCheckDateMap() {
        HashMap<String, Integer> dtMap = new HashMap<String, Integer>();
        String findSql = "select ip, count from reparo_cmscleanup_ip_pingcheck";
        try {
            List<IpCountRow> results = DBAccess.query(IpCountRow.class, findSql);
            int i = 0;
            while (i < results.size()) {
                IpCountRow row = results.get(i);
                dtMap.put(row.getIp(), row.getCount());
                i++;
            }
            return dtMap;

        } catch (Exception e) {
            LOG.ERROR(CMSCleanupDao.class, e, "Failure getPingCheckDateMap from DB: " + e.getMessage());
        }
        return new HashMap<String, Integer>();
    }


    public static HashMap<String, Integer> getOsWipeCountMap() {
        HashMap<String, Integer> dtMap = new HashMap<String, Integer>();
        String findSql = "select ip, count from reparo_cmscleanup_os_wipe_log";
        try {
            List<IpCountRow> results = DBAccess.query(IpCountRow.class, findSql);
            int i = 0;
            while (i < results.size()) {
                IpCountRow row = results.get(i);
                dtMap.put(row.getIp(), row.getCount());
                i++;
            }
            return dtMap;

        } catch (Exception e) {
            LOG.ERROR(CMSCleanupDao.class, e, "Failure getOsWipeMap from DB: " + e.getMessage());
        }
        return new HashMap<String, Integer>();
    }

    public static HashMap<String, Integer> getPortOffCountMap() {
        HashMap<String, Integer> dtMap = new HashMap<String, Integer>();
        String findSql = "select ip, count from reparo_cmscleanup_port_shutdown_log where count>0";
        try {
            List<IpCountRow> results = DBAccess.query(IpCountRow.class, findSql);
            int i = 0;
            while (i < results.size()) {
                IpCountRow row = results.get(i);
                dtMap.put(row.getIp(), row.getCount());
                i++;
            }
            return dtMap;

        } catch (Exception e) {
            LOG.ERROR(CMSCleanupDao.class, e, "Failure getPortOffMap from DB: " + e.getMessage());
        }
        return new HashMap<String, Integer>();
    }

    public static String getPortOffMacByIp(String ip) {
        String mac = null;
        String findSql = "select mac from reparo_cmscleanup_port_shutdown_log where ip=? and count>0 order by latestCheckTime desc limit 1";
        try {
            List<IpCountRow> results = DBAccess.query(IpCountRow.class, findSql, ip);
            int i = 0;
            while (i < results.size()) {
                mac = results.get(i).getMac();
                i++;
            }
            return mac;

        } catch (Exception e) {
            LOG.ERROR(CMSCleanupDao.class, e, "Failure getPortOffMacByIp from DB: " + e.getMessage());
        }
        return null;
    }

    public static boolean ipRecordExists(String ip) throws Exception {
        String findSql = "select ip from reparo_cmscleanup_recordjob where ip=?";
        try {
            List<JobRecordRow> results = DBAccess.query(JobRecordRow.class, findSql, ip);
            return !results.isEmpty();
        } catch (Exception e) {
            LOG.ERROR(MafDao.class, e, "Failure querying ip record: " + e.getMessage());
            //throw e;
        }
        return false;
    }

    public static void recordJob(String ip, String asset, String jobid, String status, String user) throws Exception {
        String insertSql = "insert into reparo_cmscleanup_recordjob(ip,asset,latest_job_id,latest_status,date_created,user) values(?,?,?,?,?,?)";
        Calendar c = Calendar.getInstance();
        Date modifiedDate = c.getTime();

        try {
            int rowsUpdated = DBAccess.update(insertSql,
                    ip, asset, jobid, status, new java.sql.Timestamp(modifiedDate.getTime()), user);
            if (rowsUpdated <= 0) {
                LOG.ERROR(MafDao.class, "Failure recording cleanup job for: " + ip);
            }

        } catch (Exception e) {
            LOG.ERROR(MafDao.class, e, "Failure recording cleanup job for: " + ip + e.getMessage());
            //throw e;
        }
    }

    public static void updateJobStatus(String ip, String jobid, String status) throws Exception {
        String updateSql = "update reparo_cmscleanup_recordjob set latest_job_id=?,latest_status=?,date_created=? where ip=?";

        Calendar c = Calendar.getInstance();
        Date modifiedDate = c.getTime();
        try {
            int rowsUpdated = DBAccess.update(updateSql,
                    jobid, status, new java.sql.Timestamp(modifiedDate.getTime()), ip);
            if (rowsUpdated <= 0) {
                LOG.ERROR(MafDao.class, "Failure updating job status: no rows updated");
            }

        } catch (Exception e) {
            LOG.ERROR(MafDao.class, e, "Failure updating job status: " + e.getMessage());
            //throw e;
        }
    }

    public static void updateJobCr(String ip, String cr) throws Exception {
        String updateSql = "update reparo_cmscleanup_recordjob set cr=? where ip=?";

        try {
            int rowsUpdated = DBAccess.update(updateSql, cr, ip);
            if (rowsUpdated <= 0) {
                LOG.ERROR(MafDao.class, "Failure updating cr: no rows updated");
            }

        } catch (Exception e) {
            LOG.ERROR(MafDao.class, e, "Failure updating cr: " + e.getMessage());
            //throw e;
        }
    }

    public static String getPreviousStatus(String ip) throws Exception {
        String findSql = "select latest_status AS latestStatus from reparo_cmscleanup_recordjob where ip=?";
        try {
            List<JobRecordRow> results = DBAccess.query(JobRecordRow.class, findSql, ip);
            String status = null;
            int i = 0;
            while (i < results.size()) {
                status = results.get(i).getLatestStatus();
                i++;
            }
            return status;

        } catch (Exception e) {
            LOG.ERROR(MafDao.class, e, "Failure querying previous status from DB: " + e.getMessage());
            throw e;
        }
    }

    public static HashMap<String, String> getJobMap() throws Exception {
        HashMap<String, String> jobMap = new HashMap<String, String>();
        String findSql = "select ip, latest_job_id AS latestJobId from reparo_cmscleanup_recordjob";
        try {
            List<JobRecordRow> results = DBAccess.query(JobRecordRow.class, findSql);
            int i = 0;
            while (i < results.size()) {
                JobRecordRow row = results.get(i);
                jobMap.put(row.getIp(), row.getLatestJobId());
                i++;
            }
            return jobMap;

        } catch (Exception e) {
            LOG.ERROR(MafDao.class, e, "Failure querying job map from DB: " + e.getMessage());
            throw e;
        }
    }

    public static List<String> getCleanupAcl() {
        List<String> users = new ArrayList<String>();
        String findSql = "select user from reparo_cmscleanup_acl where enabled=1";
        try {
            List<CleanupAclRow> results = DBAccess.query(CleanupAclRow.class, findSql);
            int i = 0;
            while (i < results.size()) {
                users.add(results.get(i).getUser());
                i++;
            }
            return users;

        } catch (Exception e) {
            LOG.ERROR(CMSCleanupDao.class, e, "Failure fetching cleanup ACL from DB: " + e.getMessage());
        }
        return null;
    }

    public static int getThreshold(String user) throws Exception {
        int days = 0;
        String findSql = "select downtime_threshold AS downtimeThreshold from reparo_cmscleanup_acl where user=? and enabled=1";
        try {
            List<CleanupAclRow> results = DBAccess.query(CleanupAclRow.class, findSql, user);
            int i = 0;
            while (i < results.size()) {
                Integer threshold = results.get(i).getDowntimeThreshold();
                days = threshold == null ? 0 : threshold;
                i++;
            }
        } catch (Exception e) {
            LOG.ERROR(MafDao.class, e, "Failure querying vm: " + e.getMessage());
            //throw e;
        }
        return days;
    }
    public static class ViewObjectRow {
        private String displayFields;
        private String filters;

        public String getDisplayFields() {
            return displayFields;
        }

        public void setDisplayFields(String displayFields) {
            this.displayFields = displayFields;
        }

        public String getFilters() {
            return filters;
        }

        public void setFilters(String filters) {
            this.filters = filters;
        }
    }

    public static class IpAddressRow {
        private String ipAddress;
        private String createDate;

        public String getIpAddress() {
            return ipAddress;
        }

        public void setIpAddress(String ipAddress) {
            this.ipAddress = ipAddress;
        }

        public String getCreateDate() {
            return createDate;
        }

        public void setCreateDate(String createDate) {
            this.createDate = createDate;
        }
    }

    public static class DedicatedTeamRow {
        private String dedicatedTeam;
        private String users;

        public String getDedicatedTeam() {
            return dedicatedTeam;
        }

        public void setDedicatedTeam(String dedicatedTeam) {
            this.dedicatedTeam = dedicatedTeam;
        }

        public String getUsers() {
            return users;
        }

        public void setUsers(String users) {
            this.users = users;
        }
    }

    public static class IpCountRow {
        private String ip;
        private Integer count;
        private String mac;

        public String getIp() {
            return ip;
        }

        public void setIp(String ip) {
            this.ip = ip;
        }

        public Integer getCount() {
            return count;
        }

        public void setCount(Integer count) {
            this.count = count;
        }

        public String getMac() {
            return mac;
        }

        public void setMac(String mac) {
            this.mac = mac;
        }
    }

    public static class JobRecordRow {
        private String ip;
        private String latestJobId;
        private String latestStatus;

        public String getIp() {
            return ip;
        }

        public void setIp(String ip) {
            this.ip = ip;
        }

        public String getLatestJobId() {
            return latestJobId;
        }

        public void setLatestJobId(String latestJobId) {
            this.latestJobId = latestJobId;
        }

        public String getLatestStatus() {
            return latestStatus;
        }

        public void setLatestStatus(String latestStatus) {
            this.latestStatus = latestStatus;
        }
    }

    public static class CleanupAclRow {
        private String user;
        private Integer downtimeThreshold;

        public String getUser() {
            return user;
        }

        public void setUser(String user) {
            this.user = user;
        }

        public Integer getDowntimeThreshold() {
            return downtimeThreshold;
        }

        public void setDowntimeThreshold(Integer downtimeThreshold) {
            this.downtimeThreshold = downtimeThreshold;
        }
    }
}