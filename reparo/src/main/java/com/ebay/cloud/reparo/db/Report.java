package com.ebay.cloud.reparo.db;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

import org.apache.commons.dbutils.ResultSetHandler;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.util.LOG;


public class Report {

    public static void insert(Entity report) {
        // Prevent DB corruption.  Only production can write to the reports table.
        if (!PaasContext.isProduction() || !DBManager.getInstance().isEnabled()) {
            return;
        }

        try {
            // Delete any existing row for the report
            StringBuilder sql = new StringBuilder();
            sql.append("DELETE FROM REPARO_REPORT_MAINTENANCE WHERE DATE = '");
            sql.append(report.getName()).append("'");
            int deleteRows = DBAccess.update(sql.toString());
            if (deleteRows < 0) {
                throw new Exception("Failure deleting report row");
            }
            sql = new StringBuilder();
            sql.append("INSERT INTO REPARO_REPORT_MAINTENANCE");
            sql.append(" (DATE, RACKS, ASSETS, SERVERS, VMS, MAINTENANCE_MANAGED, MAINTENANCE_WARMCACHE, MAINTENANCE_UNREGISTERED, BOOTSTRAPPING, JIRA_TICKETS, TRACE_TICKETS, SACHECK, DAYS_SACHECK, DAYS_MANAGED, DAYS_UNREGISTERED, MARKED_HEALTHY, BREAKFIX_JOBS, BREAKFIX_COMPLETED, COMPUTES_DELETED, INSTANCES_DELETED, ASSETS_BOOTSTRAPPED, SERVERS_REBOOT, VMS_RESET)");
            sql.append(" VALUES (");
            sql.append("'").append(report.getName()).append("',");
            sql.append(report.get("racks")).append(",");
            sql.append(report.get("assets")).append(",");
            sql.append(report.get("servers")).append(",");
            sql.append(report.get("vms")).append(",");
            sql.append(report.get("maintenance_managed")).append(",");
            sql.append(report.get("maintenance_warmcache")).append(",");
            sql.append(report.get("maintenance_unregistered")).append(",");
            sql.append(report.get("bootstrapping")).append(",");
            sql.append(report.get("jira_tickets")).append(",");
            sql.append(report.get("trace_tickets")).append(",");
            sql.append(report.get("sacheck")).append(",");
            sql.append(report.get("days_sacheck")).append(",");
            sql.append(report.get("days_managed")).append(",");
            sql.append(report.get("days_unregistered")).append(",");
            sql.append(report.get("marked_healthy")).append(",");
            sql.append(report.get("breakfix_jobs")).append(",");
            sql.append(report.get("breakfix_completed")).append(",");
            sql.append(report.get("computes_deleted")).append(",");
            sql.append(report.get("instances_deleted")).append(",");
            sql.append(report.get("assets_bootstrapped")).append(",");
            sql.append(report.get("servers_reboot")).append(",");
            sql.append(report.get("vms_reset"));
            sql.append(")");
            int rowsUpdated = DBAccess.update(sql.toString());
            if (rowsUpdated <= 0) {
                throw new Exception("Failure inserting report row");
            }
            LOG.INFO(Report.class, "Report index updated in DB.");
        } catch(Exception e) {
            LOG.ERROR(Report.class, e, "Failure inserting report row.");
        }
    }

    public static List<Entity> load() {
        // Prevent DB corruption.  Only production can write to the reports table.
        if (!DBManager.getInstance().isEnabled()) {
            return null;
        }

        try {
            String sql = "SELECT DATE, RACKS, ASSETS, SERVERS, VMS, MAINTENANCE_MANAGED, MAINTENANCE_WARMCACHE, MAINTENANCE_UNREGISTERED, BOOTSTRAPPING, JIRA_TICKETS, TRACE_TICKETS, SACHECK, DAYS_SACHECK, DAYS_MANAGED, DAYS_UNREGISTERED, MARKED_HEALTHY, BREAKFIX_JOBS, BREAKFIX_COMPLETED, COMPUTES_DELETED, INSTANCES_DELETED, ASSETS_BOOTSTRAPPED, SERVERS_REBOOT, VMS_RESET FROM REPARO_REPORT_MAINTENANCE ORDER BY DATE ASC";
            List<Entity> reports = DBAccess.query(new ResultSetHandler<List<Entity>>() {
                @Override
                public List<Entity> handle(ResultSet rs) throws SQLException {
                    List<Entity> reportList = new ArrayList<Entity>();
                    while (rs.next()) {
                        Entity report = new Entity(Entity.REPORTS_SERVICE,
                                "maintenance", rs.getString("DATE"));
                        report.set("racks", Integer.toString(rs.getInt("RACKS")));
                        report.set("assets", Integer.toString(rs.getInt("ASSETS")));
                        report.set("servers", Integer.toString(rs.getInt("SERVERS")));
                        report.set("vms", Integer.toString(rs.getInt("VMS")));
                        report.set("maintenance_managed", Integer.toString(rs.getInt("MAINTENANCE_MANAGED")));
                        report.set("maintenance_warmcache", Integer.toString(rs.getInt("MAINTENANCE_WARMCACHE")));
                        report.set("maintenance_unregistered", Integer.toString(rs.getInt("MAINTENANCE_UNREGISTERED")));
                        report.set("bootstrapping", Integer.toString(rs.getInt("BOOTSTRAPPING")));
                        report.set("jira_tickets", Integer.toString(rs.getInt("JIRA_TICKETS")));
                        report.set("trace_tickets", Integer.toString(rs.getInt("TRACE_TICKETS")));
                        report.set("sacheck", Integer.toString(rs.getInt("SACHECK")));
                        report.set("days_sacheck", Integer.toString(rs.getInt("DAYS_SACHECK")));
                        report.set("days_managed", Integer.toString(rs.getInt("DAYS_MANAGED")));
                        report.set("days_unregistered", Integer.toString(rs.getInt("DAYS_UNREGISTERED")));
                        report.set("marked_healthy", Integer.toString(rs.getInt("MARKED_HEALTHY")));
                        report.set("breakfix_jobs", Integer.toString(rs.getInt("BREAKFIX_JOBS")));
                        report.set("breakfix_completed", Integer.toString(rs.getInt("BREAKFIX_COMPLETED")));
                        report.set("computes_deleted", Integer.toString(rs.getInt("COMPUTES_DELETED")));
                        report.set("instances_deleted", Integer.toString(rs.getInt("INSTANCES_DELETED")));
                        report.set("assets_bootstrapped", Integer.toString(rs.getInt("ASSETS_BOOTSTRAPPED")));
                        report.set("servers_reboot", Integer.toString(rs.getInt("SERVERS_REBOOT")));
                        report.set("vms_reset", Integer.toString(rs.getInt("VMS_RESET")));
                        reportList.add(report);
                    }
                    return reportList;
                }
            }, sql);

            LOG.INFO(Report.class, "Report index loaded from DB.");
            return reports;
        } catch(Exception e) {
            LOG.ERROR(Report.class, e, "Failure reading report rows.");
        }

        return null;
    }
}
