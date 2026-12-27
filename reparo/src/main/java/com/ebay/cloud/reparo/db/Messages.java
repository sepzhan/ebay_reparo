package com.ebay.cloud.reparo.db;

import java.sql.*;
import java.util.ArrayList;
import java.util.List;

import org.apache.commons.dbutils.ResultSetHandler;
import org.apache.commons.lang.StringEscapeUtils;
import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.messaging.MessagingManager;
import com.ebay.cloud.reparo.util.LOG;


public class Messages {

    public static void insert(final String msg) {
        if (!PaasContext.getBooleanProperty("messaging.enable", false) ||
            !DBManagerNewDB.getInstance().isEnabled() || 
            StringUtils.isBlank(msg)) {
            return;
        }

        try {
            StringBuilder sql = new StringBuilder();
            sql.append("INSERT INTO REPARO_MESSAGES");
            sql.append(" (MESSAGE) VALUES (");
            sql.append("'").append(StringUtils.left(StringEscapeUtils.escapeSql(msg), 
                MessagingManager.MESSAGE_MAX_LENGTH)).append("'");
            sql.append(")");
            int rowsUpdated = DBAccess.updateNewDB(sql.toString());
            if (rowsUpdated <= 0) {
                throw new Exception("Failure inserting message row");
            }
        } catch(Exception e) {
            LOG.ERROR(Messages.class, "Failure inserting message row: " + e.getMessage());
        }
    }

    public static List<Message> load() {
        if (!PaasContext.getBooleanProperty("messaging.enable", false) ||
            !DBManagerNewDB.getInstance().isEnabled()) {
        	LOG.WARN(Messages.class, "Messaging not enabled");
            return null;
        }

        try {
            String sql = "SELECT ID, TS, MESSAGE FROM REPARO_MESSAGES ORDER BY TS DESC LIMIT 250000";
            List<Messages.Message> messages = new ArrayList<Messages.Message>();
            List<Messages.Message> queryResult = DBAccess.queryNewDB(new ResultSetHandler<List<Messages.Message>>() {
                @Override
                public List<Messages.Message> handle(ResultSet rs) throws SQLException {
                    List<Messages.Message> list = new ArrayList<Messages.Message>();
                    while (rs.next()) {
                        Message msg = new Message(rs.getLong("ID"),
                        rs.getString("TS"), rs.getString("MESSAGE"));
                        list.add(msg);
                    }
                    return list;
                }
            }, sql);
            if (queryResult == null) {
               LOG.ERROR(Messages.class, "Failure reading message rows.");
            } else {
               messages = queryResult;
            }
            LOG.INFO(Messages.class, "Messages index loaded from DB: " + messages.size());
            return messages;
        } catch(Exception e) {
            LOG.ERROR(Messages.class, e, "Failure reading message rows.");
        }
        return null;
    }

    public static class Message {
	    private final long m_id;
	    private final String m_date;
	    private final String m_message;

	    public Message(long id, String date, String message) {
            m_id = id;
            String d = date;
            // Trim off the msec
            int pos = d.indexOf('.');
            if (pos > 0) {
                d = d.substring(0, pos);
            }
            m_date = d;
            m_message = message;
        }
        public long getId() {
            return m_id;
        }
        public String getDate() {
            return m_date;
        }
        public String getMessage() {
            return m_message;
        }
    }
}
