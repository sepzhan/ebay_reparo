package com.ebay.cloud.reparo.db;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.util.LOG;

public class UnpingableC3VMRecordsManager {

	public static void insertNewRecord(final VMRecord rec) {
		Connection conn = null;
		Statement stmt = null;
		try {
			conn = DBManager.getInstance().getConnection();
			stmt = conn.createStatement();
			StringBuilder sql = new StringBuilder();
			sql.append("INSERT INTO UNPINGABLE_C3_VM_RECORDS ");
			sql.append("VALUES ('" + rec.fqdn + "','" + rec.uuid + "','" + rec.ip + "','" + rec.hypervisor + "','"
					+ rec.assetid + "','ACTIVE','" + rec.reason + "','" + rec.lastAction + "','" + rec.daysDown
					+ "',now(),now(),'" + rec.lastFailureDate + ", " + rec.isDeleted() + "');");
			stmt.executeUpdate(sql.toString());
		} catch (Exception e) {
			LOG.ERROR(Messages.class, e, "Failure inserting vm record." + rec.toString());
		} finally {
			try {
				if (stmt != null)
					stmt.close();
			} catch (Exception se) {
				// ignore
			}
			try {
				if (conn != null)
					conn.close();
			} catch (SQLException se) {
				LOG.WARN(Messages.class, se, "Failure closing DB connection");
			}
		}
	}

	public static boolean updateField(final String vmUuid, Map<String, String> vals) {
		Connection conn = null;
		Statement stmt = null;
		try {
			conn = DBManager.getInstance().getConnection();
			stmt = conn.createStatement();
			StringBuilder sql = new StringBuilder();
			Iterator<String> keyIteator = vals.keySet().iterator();
			StringBuilder updateSection = new StringBuilder();
			while (keyIteator.hasNext()) {
				String fieldName = keyIteator.next();
				String fieldValue = vals.get(fieldName);
				if (fieldValue.matches("[0-9]+")) {
					updateSection.append(fieldName + "=" + fieldValue + ",");
				} else
					updateSection.append(fieldName + "='" + fieldValue + "'" + ",");
			}
			sql.append("update UNPINGABLE_C3_VM_RECORDS set " + updateSection + " updatedDate=now() where uuid='" + vmUuid + "'");
			stmt.executeUpdate(sql.toString());
			return true;
		} catch (Exception e) {
			LOG.ERROR(Messages.class, e, "Failure updating last action vm record - " + vmUuid);
			return false;
		} finally {
			try {
				if (stmt != null)
					stmt.close();
			} catch (Exception se) {
				// ignore
			}
			try {
				if (conn != null)
					conn.close();
			} catch (SQLException se) {
				LOG.WARN(Messages.class, se, "Failure closing DB connection");
			}
		}
	}

	public static boolean removeVMRecord(final String uuid, boolean softDelete) {
		Connection conn = null;
		Statement stmt = null;
		try {
			conn = DBManager.getInstance().getConnection();
			stmt = conn.createStatement();
			StringBuilder sql = new StringBuilder();
			if (softDelete) {
				sql.append("update UNPINGABLE_C3_VM_RECORDS set state ='INACTIVE', lastAction='', updatedDate=now(), deleted=1 where uuid='" + uuid + "';");
			} else {
				sql.append("delete from UNPINGABLE_C3_VM_RECORDS where uuid='" + uuid + "';");
			}
			stmt.executeUpdate(sql.toString());
			return true;
		} catch (Exception e) {
			LOG.ERROR(Messages.class, e, "Failure deleting record for id: " + uuid);
			return false;
		} finally {
			try {
				if (stmt != null)
					stmt.close();
			} catch (Exception se) {
				// ignore
			}
			try {
				if (conn != null)
					conn.close();
			} catch (SQLException se) {
				LOG.WARN(Messages.class, se, "Failure closing DB connection");
			}
		}
	}

	public static boolean isExists(String uuid) {
		Connection conn = null;
		Statement stmt = null;
		boolean exists = false;
		try {
			conn = DBManager.getInstance().getConnection();
			stmt = conn.createStatement();
			StringBuilder sql = new StringBuilder();
			sql.append("SELECT EXISTS(SELECT * FROM UNPINGABLE_C3_VM_RECORDS WHERE uuid ='" + uuid + "');");
			ResultSet rs = stmt.executeQuery(sql.toString());
			if (rs.next()) {
				if (rs.getString(1) != null && Integer.valueOf(rs.getString(1)) >= 1) {
					exists = true;
				}
			}
			rs.close();
		} catch (Exception e) {
			LOG.ERROR(Messages.class, e, "Failed finding if a record exists for id: " + uuid);
		} finally {
			try {
				if (stmt != null)
					stmt.close();
			} catch (Exception se) {
				// ignore
			}
			try {
				if (conn != null)
					conn.close();
			} catch (SQLException se) {
				LOG.WARN(Messages.class, se, "Failure closing DB connection");
			}
		}
		return exists;
	}

	public static VMRecord getVMRecord(String uuid) {
		Connection conn = null;
		Statement stmt = null;
		List<VMRecord> records = new ArrayList<VMRecord>();
		try {
			conn = DBManager.getInstance().getConnection();
			stmt = conn.createStatement();
			StringBuilder sql = new StringBuilder();
			sql.append("SELECT * FROM UNPINGABLE_C3_VM_RECORDS WHERE uuid='" + uuid + "';");
			ResultSet rs = stmt.executeQuery(sql.toString());
			while (rs.next()) {
				VMRecord rec = new VMRecord(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4),
						rs.getString(5), rs.getString(6), rs.getString(7), rs.getString(8), rs.getInt(9),
						rs.getString(10), rs.getString(11), rs.getString(12), rs.getString(14), rs.getInt(15));
				records.add(rec);
			}
			if (records.size() != 1) {
				throw new Exception("Multiple records for id exists");
			}
			rs.close();
		} catch (Exception e) {
			LOG.ERROR(Messages.class, e, "Failure fetching record for uuid: " + uuid);
		} finally {
			try {
				if (stmt != null)
					stmt.close();
			} catch (Exception se) {
				// ignore
			}
			try {
				if (conn != null)
					conn.close();
			} catch (SQLException se) {
				LOG.WARN(Messages.class, se, "Failure closing DB connection");
			}
		}
		return records.get(0);
	}

	public static Set<VMRecord> getAllVMRecords() {
		Connection conn = null;
		Statement stmt = null;
		Set<VMRecord> records = new HashSet<VMRecord>();
		try {
			conn = DBManager.getInstance().getConnection();
			stmt = conn.createStatement();
			StringBuilder sql = new StringBuilder();
			sql.append("SELECT * FROM UNPINGABLE_C3_VM_RECORDS");
			ResultSet rs = stmt.executeQuery(sql.toString());
			while (rs.next()) {
				VMRecord rec = new VMRecord(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4),
						rs.getString(5), rs.getString(6), rs.getString(7), rs.getString(8), rs.getInt(9),
						rs.getString(10), rs.getString(11), rs.getString(12), rs.getString(14), rs.getInt(15));
				records.add(rec);
			}
			rs.close();
		} catch (Exception e) {
			LOG.ERROR(Messages.class, e, "Failure fetching all records.");
		} finally {
			try {
				if (stmt != null)
					stmt.close();
			} catch (Exception se) {
				// ignore
			}
			try {
				if (conn != null)
					conn.close();
			} catch (SQLException se) {
				LOG.WARN(Messages.class, se, "Failure closing DB connection");
			}
		}
		return records;
	}

	public static Set<VMRecord> getActiveVMRecords() {
		Connection conn = null;
		Statement stmt = null;
		Set<VMRecord> records = new HashSet<VMRecord>();
		try {
			conn = DBManager.getInstance().getConnection();
			stmt = conn.createStatement();
			StringBuilder sql = new StringBuilder();
			sql.append("SELECT * FROM UNPINGABLE_C3_VM_RECORDS where state = 'ACTIVE';");
			ResultSet rs = stmt.executeQuery(sql.toString());
			while (rs.next()) {
				VMRecord rec = new VMRecord(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4),
						rs.getString(5), rs.getString(6), rs.getString(7), rs.getString(8), rs.getInt(9),
						rs.getString(10), rs.getString(11), rs.getString(12), rs.getString(14), rs.getInt(15));
				records.add(rec);
			}
			rs.close();
		} catch (Exception e) {
			LOG.ERROR(Messages.class, e, "Failure fetching operable records for Nova operations");
		} finally {
			try {
				if (stmt != null)
					stmt.close();
			} catch (Exception se) {
				// ignore
			}
			try {
				if (conn != null)
					conn.close();
			} catch (SQLException se) {
				LOG.WARN(Messages.class, se, "Failure closing DB connection");
			}
		}
		return records;
	}

	public static class VMRecord {
		public final String fqdn;
		public final String uuid;
		public final String ip;
		public final String hypervisor;
		public final String assetid;
		public final String state;
		public final String reason;
		public String lastAction;
		public int daysDown;
		public String createdDate;
		public String updatedDate;
		public String lastFailureDate;
		public String az;
		public int deleted;

		public VMRecord(String fqdn, String uuid, String ip, String hypervisor, String asset, String state,
				String reason, String lastAction, int daysDown, String createdDate, String updatedDate,
				String lastFailureDate, String az, int deleted) {
			this.fqdn = fqdn;
			this.uuid = uuid;
			this.ip = ip;
			this.hypervisor = hypervisor;
			this.assetid = asset;
			this.state = state;
			this.reason = reason;
			this.lastAction = lastAction;
			this.daysDown = daysDown;
			this.createdDate = createdDate;
			this.updatedDate = updatedDate;
			this.lastFailureDate = lastFailureDate;
			this.az = az;
			this.deleted = deleted;
		}

		public String getAz() {
			return az;
		}

		public void setAz(String az) {
			this.az = az;
		}

		public int getDaysDown() {
			return daysDown;
		}

		public void setDaysDown(int daysDown) {
			this.daysDown = daysDown;
		}

		public String getLastFailureDate() {
			return lastFailureDate;
		}

		public void setLastFailureDate(String lastFailureDate) {
			this.lastFailureDate = lastFailureDate;
		}

		public String getIp() {
			return ip;
		}

		public String getCreatedDate() {
			return createdDate;
		}

		public void setCreatedDate(String createdDate) {
			this.createdDate = createdDate;
		}

		public String getUpdatedDate() {
			return updatedDate;
		}

		public void setUpdatedDate(String updatedDate) {
			this.updatedDate = updatedDate;
		}

		public String getLastAction() {
			return lastAction;
		}

		public void setLastAction(String lastAction) {
			this.lastAction = lastAction;
		}

		public String getFqdn() {
			return fqdn;
		}

		public String getUuid() {
			return uuid;
		}

		public String getHypervisor() {
			return hypervisor;
		}

		public String getAssetid() {
			return assetid;
		}

		public String getState() {
			return state;
		}

		public String getReason() {
			return reason;
		}

		public int isDeleted() {
			return this.deleted;
		}
		
		public void setDeleted(int deleted) {
			this.deleted = deleted;
		}

		@Override
		public int hashCode() {
			return this.uuid.hashCode() ^ this.state.hashCode();
		}

		@Override
		public boolean equals(Object o) {
			VMRecord rec = (VMRecord) o;
			if (rec == null) {
				return false;
			}
			if (StringUtils.isBlank(rec.uuid) || StringUtils.isBlank(rec.state) || StringUtils.isBlank(this.uuid)
					|| StringUtils.isBlank(this.state)) {
				return false;
			}

			if (this.uuid.equals(rec.uuid) && this.state.equals(rec.state)) {
				return true;
			}
			return false;
		}

		@Override
		public String toString() {
			return this.fqdn + ", " + this.uuid + ", " + this.hypervisor + ", " + this.assetid + ", " + this.state
					+ ", " + this.daysDown + ", " + this.reason + ", " + this.createdDate + ", " + this.updatedDate;
		}
	}

}
