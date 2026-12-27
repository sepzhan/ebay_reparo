package com.ebay.cloud.reparo.db;

import java.sql.*;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.apache.commons.lang.StringEscapeUtils;
import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.messaging.MessagingManager;
import com.ebay.cloud.reparo.util.LOG;


public class Opsviews {
    private final static String INSERT = "INSERT INTO REPARO_OPSVIEW_NODES (ROOT, MONITORED, NAME, DESCRIPTION, OWNER, EMAIL, SERVICEURL, TYPE, SUBTYPE, CATEGORY, SERVICEID, DATA) VALUES (?,?,?,?,?,?,?,?,?,?,?,?)";
    private final static String UPDATE = "UPDATE REPARO_OPSVIEW_NODES set ROOT=?, MONITORED=?, NAME=?, DESCRIPTION=?, OWNER=?, EMAIL=?, SERVICEURL=?, TYPE=?, SUBTYPE=?, CATEGORY=?, SERVICEID=?, DATA=? WHERE ID = ?";
    private final static String ENABLE = "UPDATE REPARO_OPSVIEW_NODES set MONITORED=? WHERE ID = ?";
    private final static String DELETE = "DELETE FROM REPARO_OPSVIEW_NODES WHERE ID = ?";
    private final static String DELETE_IDX = "DELETE FROM REPARO_OPSVIEW_DEPENDENCIES WHERE ID_PARENT=?";
    private final static String DELETE_IDX2 = "DELETE FROM REPARO_OPSVIEW_DEPENDENCIES WHERE ID_PARENT=? OR ID_CHILD=?";

    private final static String SELECT = "SELECT ID, TS, ROOT, MONITORED, NAME, DESCRIPTION, OWNER, EMAIL, SERVICEURL, TYPE, SUBTYPE, CATEGORY, SERVICEID, DATA FROM REPARO_OPSVIEW_NODES";

    private final static String SELECT_DEPENDENCIES = "SELECT ID_PARENT, ID_CHILD FROM REPARO_OPSVIEW_DEPENDENCIES";
    private final static String ADD_LINK = "INSERT INTO REPARO_OPSVIEW_DEPENDENCIES (ID_PARENT, ID_CHILD) VALUES (?, ?)";
    private final static String REMOVE_LINK = "DELETE FROM REPARO_OPSVIEW_DEPENDENCIES WHERE ID_PARENT=? AND ID_CHILD =?";

    public static boolean insert(final OpsviewObject node) {
        if (!PaasContext.getBooleanProperty("opsview.enable", false) ||
            !DBManager.getInstance().isEnabled() ||
            !node.isValid()) {
            return false;
        }

        Connection conn = null;
        PreparedStatement stmt = null;
        try {
            // Delete any existing row for the report
            conn = DBManager.getInstance().getConnection();
            conn.setAutoCommit(true);
            stmt = conn.prepareStatement(INSERT);
            stmt.setBoolean(1, node.isRoot());
            stmt.setBoolean(2, node.isMonitored());
            stmt.setString(3, node.getName());
            stmt.setString(4, node.getDesc());
            stmt.setString(5, node.getOwner());
            stmt.setString(6, node.getEmail());
            stmt.setString(7, node.getServiceURL());
            stmt.setString(8, node.getType());
            stmt.setString(9, node.getSubtype());
            stmt.setString(10, node.getCategory());
            stmt.setString(11, node.getServiceid());
            stmt.setString(12, node.getData());
            stmt.executeUpdate();
            LOG.DEBUG(Opsviews.class, "Opsviews node '" + 
                node.getName() + " created in DB.");
            return true;
        } catch(Exception e) {
            LOG.ERROR(Opsviews.class, e, 
                "Failure creating opsview node: " + node.getName());
        } finally {
            try {
                if (stmt!=null)
                    stmt.close();
            } catch (Exception se) {
                //ignore
            }
            try{
                if (conn!=null)
                    conn.close();
            } catch(SQLException se) {
                LOG.WARN(Opsviews.class, se, "Failure closing DB connection");
            }
        }

        return false;
    }

    public static boolean addLink(long parentId, long childId) {
        if (!PaasContext.getBooleanProperty("opsview.enable", false) ||
            !DBManager.getInstance().isEnabled()) {
            return false;
        }

        Connection conn = null;
        PreparedStatement stmt = null;
        try {
            // Delete any existing row for the report
            conn = DBManager.getInstance().getConnection();
            conn.setAutoCommit(true);
            stmt = conn.prepareStatement(ADD_LINK);
            stmt.setLong(1, parentId);
            stmt.setLong(2, childId);
            stmt.executeUpdate();
            LOG.DEBUG(Opsviews.class, "Opsviews link " + parentId + 
                " -> " + childId + " created in DB.");
            return true;
        } catch(Exception e) {
            LOG.ERROR(Opsviews.class, e, 
                "Failure creating opsview link: " + parentId + " -> " + childId);
        } finally {
            try {
                if (stmt!=null)
                    stmt.close();
            } catch (Exception se) {
                //ignore
            }
            try{
                if (conn!=null)
                    conn.close();
            } catch(SQLException se) {
                LOG.WARN(Opsviews.class, se, "Failure closing DB connection");
            }
        }

        return false;
    }

    public static boolean removeLink(long parentId, long childId) {
        if (!PaasContext.getBooleanProperty("opsview.enable", false) ||
            !DBManager.getInstance().isEnabled()) {
            return false;
        }

        Connection conn = null;
        PreparedStatement stmt = null;
        try {
            // Delete any existing row for the report
            conn = DBManager.getInstance().getConnection();
            conn.setAutoCommit(true);
            stmt = conn.prepareStatement(REMOVE_LINK);
            stmt.setLong(1, parentId);
            stmt.setLong(2, childId);
            stmt.executeUpdate();
            LOG.DEBUG(Opsviews.class, "Opsviews link " + parentId + 
                " -> " + childId + " removed from DB.");
            return true;
        } catch(Exception e) {
            LOG.ERROR(Opsviews.class, e, 
                "Failure removing opsview link: " + parentId + " -> " + childId);
        } finally {
            try {
                if (stmt!=null)
                    stmt.close();
            } catch (Exception se) {
                //ignore
            }
            try{
                if (conn!=null)
                    conn.close();
            } catch(SQLException se) {
                LOG.WARN(Opsviews.class, se, "Failure closing DB connection");
            }
        }

        return false;
    }

    public static boolean update(final OpsviewObject node) {
        if (!PaasContext.getBooleanProperty("opsview.enable", false) ||
            !DBManager.getInstance().isEnabled() ||
            !node.isValid()) {
            return false;
        }

        Connection conn = null;
        PreparedStatement stmt = null;
        try {
            // Delete any existing row for the report
            conn = DBManager.getInstance().getConnection();
            conn.setAutoCommit(true);
            stmt = conn.prepareStatement(UPDATE);
            stmt.setBoolean(1, node.isRoot());
            stmt.setBoolean(2, node.isMonitored());
            stmt.setString(3, node.getName());
            stmt.setString(4, node.getDesc());
            stmt.setString(5, node.getOwner());
            stmt.setString(6, node.getEmail());
            stmt.setString(7, node.getServiceURL());
            stmt.setString(8, node.getType());
            stmt.setString(9, node.getSubtype());
            stmt.setString(10, node.getCategory());
            stmt.setString(11, node.getServiceid());
            stmt.setString(12, node.getData());
            stmt.setLong(13, node.getId());
            stmt.executeUpdate();
            LOG.DEBUG(Opsviews.class, "Opsviews node '" + 
                node.getName() + " updated in DB.");
            return true;
        } catch(Exception e) {
            LOG.ERROR(Opsviews.class, e, 
                "Failure updating opsview node: " + node.getName());
        } finally {
            try {
                if (stmt!=null)
                    stmt.close();
            } catch (Exception se) {
                //ignore
            }
            try{
                if (conn!=null)
                    conn.close();
            } catch(SQLException se) {
                LOG.WARN(Opsviews.class, se, "Failure closing DB connection");
            }
        }

        return false;
    }

    public static boolean removeLinks(long id) {
        if (!PaasContext.getBooleanProperty("opsview.enable", false) ||
            !DBManager.getInstance().isEnabled()) {
            return false;
        }

        Connection conn = null;
        PreparedStatement stmt = null;
        try {
            // Delete any existing row for the report
            conn = DBManager.getInstance().getConnection();
            conn.setAutoCommit(true);
            stmt = conn.prepareStatement(DELETE_IDX);
            stmt.setLong(1, id);
            stmt.executeUpdate();
            return true;
        } catch(Exception e) {
            LOG.ERROR(Opsviews.class, e, 
                "Failure deleting opsview links for: " + id);
        } finally {
            try {
                if (stmt!=null)
                    stmt.close();
            } catch (Exception se) {
                //ignore
            }
            try{
                if (conn!=null)
                    conn.close();
            } catch(SQLException se) {
                LOG.WARN(Opsviews.class, se, "Failure closing DB connection");
            }
        }
        return false;
    }

    public static boolean delete(long id) {
        if (!PaasContext.getBooleanProperty("opsview.enable", false) ||
            !DBManager.getInstance().isEnabled()) {
            return false;
        }

        Connection conn = null;
        PreparedStatement stmt = null;
        try {
            // Delete any existing row for the report
            conn = DBManager.getInstance().getConnection();
            conn.setAutoCommit(true);
            stmt = conn.prepareStatement(DELETE);
            stmt.setLong(1, id);
            stmt.executeUpdate();
            stmt.close();
            stmt = conn.prepareStatement(DELETE_IDX2);
            stmt.setLong(1, id);
            stmt.setLong(2, id);
            stmt.executeUpdate();
            LOG.DEBUG(Opsviews.class, "Opsviews node id " + id + 
                " deleted from DB.");
            return true;
        } catch(Exception e) {
            LOG.ERROR(Opsviews.class, e, 
                "Failure deleting opsview node: " + id);
        } finally {
            try {
                if (stmt!=null)
                    stmt.close();
            } catch (Exception se) {
                //ignore
            }
            try{
                if (conn!=null)
                    conn.close();
            } catch(SQLException se) {
                LOG.WARN(Opsviews.class, se, "Failure closing DB connection");
            }
        }
        return false;
    }

    public static boolean monitor(long id, boolean enable) {
        if (!PaasContext.getBooleanProperty("opsview.enable", false) ||
            !DBManager.getInstance().isEnabled()) {
            return false;
        }

        Connection conn = null;
        PreparedStatement stmt = null;
        try {
            // Modify the monitor status of any existing row
            conn = DBManager.getInstance().getConnection();
            conn.setAutoCommit(true);
            stmt = conn.prepareStatement(ENABLE);
            stmt.setBoolean(1, enable);
            stmt.setLong(2, id);
            stmt.executeUpdate();
            stmt.close();
            LOG.DEBUG(Opsviews.class, "Opsviews node id " + id + 
                " monitor status " + enable + " in DB.");
            return true;
        } catch(Exception e) {
            LOG.ERROR(Opsviews.class, e, 
                "Failure modifying opsview monitor status of node: " + id);
        } finally {
            try {
                if (stmt!=null)
                    stmt.close();
            } catch (Exception se) {
                //ignore
            }
            try{
                if (conn!=null)
                    conn.close();
            } catch(SQLException se) {
                LOG.WARN(Opsviews.class, se, "Failure closing DB connection");
            }
        }
        return false;
    }

    public static List<OpsviewObject> load() {
        if (!PaasContext.getBooleanProperty("opsview.enable", false) ||
            !DBManager.getInstance().isEnabled()) {
            return null;
        }

        Connection conn = null;
        Statement stmt = null;
        List<Opsviews.OpsviewObject> nodes = new ArrayList<Opsviews.OpsviewObject>();
        Map<Long, Opsviews.OpsviewObject> nodemap = new HashMap<Long, Opsviews.OpsviewObject>();

        try {
            conn = DBManager.getInstance().getConnection();
            stmt = conn.createStatement();
            ResultSet rs = stmt.executeQuery(SELECT);
            while (rs.next()) {
                OpsviewObject node = new OpsviewObject(rs.getLong("ID"),
                    rs.getString("TS"), 
                    rs.getBoolean("ROOT"), rs.getBoolean("MONITORED"), 
                    rs.getString("NAME"), rs.getString("DESCRIPTION"), 
                    rs.getString("OWNER"), rs.getString("EMAIL"), 
                    rs.getString("SERVICEURL"), 
                    rs.getString("TYPE"), rs.getString("SUBTYPE"), 
                    rs.getString("CATEGORY"), rs.getString("SERVICEID"), 
                    rs.getString("DATA"));
                nodes.add(node);
                nodemap.put(new Long(node.getId()), node);
            }
            rs.close();

            rs = stmt.executeQuery(SELECT_DEPENDENCIES);
            while (rs.next()) {
                OpsviewObject pnode = nodemap.get(rs.getLong("ID_PARENT"));
                OpsviewObject cnode = nodemap.get(rs.getLong("ID_CHILD"));
                if (pnode != null && cnode != null) {
                    pnode.addLink(cnode.getId());
                } else {
                    LOG.ERROR(Opsviews.class, "Invalid parent/child node relationship: " + 
                        rs.getLong("ID_PARENT") + " -> " + rs.getLong("ID_CHILD"));
                }
            }
            rs.close();

            LOG.INFO(Opsviews.class, "Opsviews nodes loaded from DB: " + nodes.size());
            return nodes;
        } catch(Exception e) {
            LOG.ERROR(Opsviews.class, e, "Failure reading nodes.");
        } finally {
            try {
                if (stmt!=null)
                    stmt.close();
            } catch (Exception se) {
                //ignore
            }
            try{
                if (conn!=null)
                    conn.close();
            } catch(SQLException se) {
                LOG.WARN(Opsviews.class, se, "Failure closing DB connection");
            }
        }

        return null;
    }

    public static class OpsviewObject {
	    private final long m_id;
	    private final String m_date;
        private final boolean m_root;
        private final boolean m_monitored;
	    private final String m_name;
	    private final String m_desc;
	    private final String m_owner;
	    private final String m_email;
	    private final String m_serviceurl;
	    private final String m_type;
	    private final String m_subtype;
	    private final String m_category;
	    private final String m_serviceid;
	    private final String m_data;
        private final ArrayList<Long> m_links;

	    public OpsviewObject(long id, String date, boolean root, boolean monitored,
            String name, String desc, String owner, String email, String serviceurl,
            String type, String subtype, String category, String serviceid, 
            String data) {
            m_id = id;
            String d = date;
            if (!StringUtils.isBlank(d)) {
                // Trim off the msec
                int pos = d.indexOf('.');
                if (pos > 0) {
                    d = d.substring(0, pos);
                }
            }
            m_date = d;
            m_root = root;
            m_monitored = monitored;
            // Because of links fixup, commas aren't allowed in names
            m_name = name.replace(',', '-');
            m_desc = desc;
            m_owner = owner;
            m_email = email;
            m_serviceurl = serviceurl;
            m_type = type;
            m_subtype = subtype;
            m_category = category;
            m_serviceid = serviceid;
            m_data = data;
            m_links = new ArrayList<Long>();
        }

        public void addLink(long id) { 
            m_links.add(id); 
        }
        public List<Long> getLinks() {
            return m_links;
        }
        public void clearLinks() {
            m_links.clear();
        }

        public boolean isRoot() {
            return m_root;
        }
        public boolean isMonitored() {
            return m_monitored;
        }
        public long getId() {
            return m_id;
        }
        public String getDate() {
            return m_date;
        }
        public String getName() {
            return m_name;
        }
        public String getDesc() {
            return m_desc;
        }
        public String getOwner() {
            return m_owner;
        }
        public String getEmail() {
            return m_email;
        }
        public String getServiceURL() {
            return m_serviceurl;
        }
        public String getType() {
            return m_type;
        }
        public String getSubtype() {
            return m_subtype;
        }
        public String getCategory() {
            return m_category;
        }
        public String getServiceid() {
            return m_serviceid;
        }
        public String getData() {
            return m_data;
        }

        public boolean isValid() {
            return (!StringUtils.isBlank(getName()) &&
                !StringUtils.isBlank(getType()) &&
                !StringUtils.isBlank(getSubtype()) &&
                !StringUtils.isBlank(getCategory()));
        }
    }
}
