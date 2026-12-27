package com.ebay.cloud.reparo.db;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;

import com.ebay.cloud.reparo.techrefresh.TechrefreshStatus;
import com.ebay.cloud.reparo.util.LOG;

public class V3VMRecords {
	
	public static class V3Record {
	    private String ip;
	    private String function;
	    private Timestamp mdate;

	    public V3Record(String ip, String function, Timestamp mdate) {
	    	this.ip = ip;
	    	this.function = function;
	    	this.mdate = mdate;
	    }

		public void setIp(String ip) {
			this.ip = ip;
		}

		public void setFunction(String function) {
			this.function = function;
		}
		
		public void setMdate(Timestamp mdate) {
			this.mdate = mdate;
		}

		public String getIp() {
			return ip;
		}
		
		public String getFunction() {
			return function;
		}
		
		public Timestamp getMdate() {
			return mdate;
		}
	        
	}
	
	public static List<V3Record> getV3RecordsFromDB(String status) throws Exception {
		LOG.INFO(V3VMRecords.class, "Fetching all the techrefresh V3 vms in pending status from DB");
		Connection conn=null;
		PreparedStatement stmt=null;
		ResultSet rs=null;
		List<V3Record> records = new ArrayList<V3Record>();
		String findSql="select * from reparo_techrefresh_vm where migration_path=? and status=?";
		try {
			conn = DBManager.getInstance().getConnection();	
			stmt = conn.prepareStatement(findSql);
			stmt.setString(1, "V3");
			stmt.setString(2, status);
			rs=stmt.executeQuery();
			while (rs.next()) {
	        	V3Record record = new V3Record(rs.getString("ip"), rs.getString("function"), rs.getTimestamp("date_modified"));
	        	records.add(record);
	        }
			return records;
			
		} catch(Exception e) {
			LOG.ERROR(V3VMRecords.class, e, "Failure querying techrefresh vm DB: "+e.getMessage());
			throw e;
		} finally {
			try {
				if (stmt!=null)
					stmt.close();
			} catch (Exception se) {
				//ignore
			}
			try {
				if (rs!=null)
					rs.close();
			} catch (Exception se) {
				//ignore
			}
			try{
				if (conn!=null)
					conn.close();
			} catch(SQLException se) {
				LOG.WARN(V3VMRecords.class, se, "Failure closing DB connection");
			}
		}
	}
}
