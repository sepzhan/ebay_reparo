package com.ebay.cloud.reparo.powermanagement;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;

import org.apache.commons.dbutils.ResultSetHandler;
import org.apache.commons.lang3.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.db.DBAccess;
import com.ebay.cloud.reparo.db.DBManager;
import com.ebay.cloud.reparo.snow.service.TraceAndSnowService;
import com.ebay.cloud.reparo.util.LOG;

public class PowerManagementDao {
	
	public void addAsset(String asset, String rack, String lomip, String type, String rr, String ticket, String user, String dryrun) throws Exception {
		String insertSql="insert into reparo_powermanaged_assets(assetid,rackid,lomip,type,reserved_resource,sites,date_created,date_modified,created_by,dryrun,enabled) values(?,?,?,?,?,?,?,?,?,?,?)";
		Calendar c = Calendar.getInstance();
		Date modifiedDate = c.getTime();
		
		try {
			int rowsUpdated = DBAccess.update(insertSql,
					asset,
					rack,
					lomip,
					type,
					rr,
					ticket,
					new java.sql.Timestamp(modifiedDate.getTime()),
					new java.sql.Timestamp(modifiedDate.getTime()),
					user,
					dryrun,
					"1");
			if (rowsUpdated <= 0) {
				throw new Exception("No rows inserted for asset: " + asset);
			}
			
		} catch(Exception e) {
			LOG.ERROR(PowerManagementDao.class, e, "Failure inserting " + asset + " details."+e.getMessage());
			//throw e;
		}
	}
	
	public boolean existsInDB(String asset) throws Exception {
		String findSql="select * from reparo_powermanaged_assets where assetid=? and enabled=?";
		try {
			return DBAccess.query(createExistsHandler(), findSql, asset, "1");
		} catch(Exception e) {
			LOG.ERROR(PowerManagementDao.class, e, "Failure querying asset: "+e.getMessage());
			//throw e;
		}
		return false;
	}
	
	public List<Entity> assetsToBePoweredOff() throws Exception {
		LOG.INFO(PowerManagementDao.class, "Fetching assets to be powered off");
		String findSql="select * from reparo_powermanaged_assets where created_by=? and enabled=? and status is null";
		try {
			List<Entity> assetList = DBAccess.query(createEntityListHandler(new EntityMapper() {
				@Override
				public Entity map(ResultSet rs) throws Exception {
					Entity asset = new Entity(Entity.TRACE_SERVICE, "dbrecord", rs.getString("assetid"));
					asset.set("assetid", rs.getString("assetid"));
					asset.set("rackid", rs.getString("rackid"));
					asset.set("type", rs.getString("type"));
					return asset;
				}
			}), findSql, "PowerManagementSharkJob", "1");
            return assetList;
		} catch(Exception e) {
			LOG.ERROR(PowerManagementDao.class, e, "Failure querying assets to be powered off: "+e.getMessage());
			throw e;
		}
	}
	
	public List<Entity> assetsToBeDiagnosed() throws Exception {
		LOG.INFO(PowerManagementDao.class, "Fetching assets to be diagnosed");
		String findSql="select * from reparo_powermanaged_assets where type=? and status=? and enabled=? and date_powered_off < now() - interval 14 day";
		try {
			List<Entity> assetList = DBAccess.query(createEntityListHandler(new EntityMapper() {
				@Override
				public Entity map(ResultSet rs) throws Exception {
					Entity asset = new Entity(Entity.TRACE_SERVICE, "dbrecord", rs.getString("assetid"));
					asset.set("assetid", rs.getString("assetid"));
					asset.set("rackid", rs.getString("rackid"));
					return asset;
				}
			}), findSql, "WarmCache", "off", "1");
            return assetList;

		} catch(Exception e) {
			LOG.ERROR(PowerManagementDao.class, e, "Failure querying assets to be diagnosed: "+e.getMessage());
			throw e;
		}
	}
	
	//this query should be done on the historic ticket table - PHASE 2
	public boolean assetHasSitesResolved(String assetid) throws Exception {
		LOG.INFO(PowerManagementDao.class, "Checking if asset has a recently resolved sites ticket");
		String findSql="select sites from reparo_powermanaged_assets where assetid=? and enabled=? and date_modified > now() - interval 14 day and date_powered_off < now() - interval 14 day";
		try {
			List<String> sitesList = DBAccess.query(createStringListHandler("sites"), findSql, assetid, "1");
			String sites = null;
			int i = 0;
			while (i < sitesList.size()) {
				sites = sitesList.get(i);
				i++;
			}
			if(StringUtils.isNotBlank(sites)) {
				//should return true even regardless of the ticket status
				/*String status = TraceService.getService().getGenericTicketStatus(sites);
				if("closed".equalsIgnoreCase(status) || "cancelled".equalsIgnoreCase(status) || "resolved".equalsIgnoreCase(status)) {
					return true;
				}*/
				return true;
			}
			
		} catch(Exception e) {
			LOG.ERROR(PowerManagementDao.class, e, "Failure querying assets to be diagnosed: "+e.getMessage());
			//throw e;
		}
		return false;
	}
	
	public List<Entity> getSitesTickets() throws Exception {
		LOG.INFO(PowerManagementDao.class, "Fetching all assets with sites ticket");
		String findSql="select id, assetid, rackid, sites, date_modified from reparo_powermanaged_assets where sites is not null and enabled=? and (notes is null or notes <> ?) and status <> ?";
		try {
			List<Entity> assetList = DBAccess.query(createEntityListHandler(new EntityMapper() {
				@Override
				public Entity map(ResultSet rs) throws Exception {
					Entity asset = new Entity(Entity.TRACE_SERVICE, "dbrecord", rs.getString("assetid"));
					asset.set("id", rs.getString("id"));
					asset.set("assetid", rs.getString("assetid"));
					asset.set("rackid", rs.getString("rackid"));
					asset.set("sites", rs.getString("sites"));
					String mdate = null;
					if (rs.getTimestamp("date_modified") != null) {
						mdate = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date(rs.getTimestamp("date_modified").getTime()));
					}
					asset.set("date_modified", mdate);
					return asset;
				}
			}), findSql, "1", "fixed", "obsolete");
            return assetList;
		} catch(Exception e) {
			LOG.ERROR(PowerManagementDao.class, e, "Failure querying assets with sites ticket: "+e.getMessage());
			throw e;
		}
	}
	
	public List<Entity> getBreakfixTickets() throws Exception {
		LOG.INFO(PowerManagementDao.class, "Fetching all assets with breakfix ticket");
		String findSql="select id, assetid, rackid, breakfix from reparo_powermanaged_assets where breakfix is not null and enabled=? and status=?";
		try {
			List<Entity> assetList = DBAccess.query(createEntityListHandler(new EntityMapper() {
				@Override
				public Entity map(ResultSet rs) throws Exception {
					Entity asset = new Entity(Entity.TRACE_SERVICE, "dbrecord", rs.getString("assetid"));
					asset.set("id", rs.getString("id"));
					asset.set("assetid", rs.getString("assetid"));
					asset.set("rackid", rs.getString("rackid"));
					asset.set("breakfix", rs.getString("breakfix"));
					return asset;
				}
			}), findSql, "1", "on");
            return assetList;
		} catch(Exception e) {
			LOG.ERROR(PowerManagementDao.class, e, "Failure querying assets with breakfix ticket: "+e.getMessage());
			throw e;
		}
	}

	public List<Entity> unreachableLoms() throws Exception {
		LOG.INFO(PowerManagementDao.class, "Fetching all warm-cache assets with unreachable loms with sites ticket in progress");
		String findSql="select * from reparo_powermanaged_assets where sites is not null and enabled=? and type=? and (notes is null or notes <> ?) and status <> ?";
		try {
			List<Entity> assetList = DBAccess.query(createEntityListHandler(new EntityMapper() {
				@Override
				public Entity map(ResultSet rs) throws Exception {
					Entity asset = new Entity(Entity.TRACE_SERVICE, "dbrecord", rs.getString("assetid"));
					asset.set("assetid", rs.getString("assetid"));
					asset.set("rackid", rs.getString("rackid"));
					asset.set("lomip", rs.getString("lomip"));
					asset.set("rr", rs.getString("reserved_resource"));
					asset.set("sites", rs.getString("sites"));
					return asset;
				}
			}), findSql, "1", "WarmCache", "fixed", "obsolete");
            return assetList;
		} catch(Exception e) {
			LOG.ERROR(PowerManagementDao.class, e, "Failure querying assets with sites ticket: "+e.getMessage());
			throw e;
		}
	}
	
	public List<Entity> assetsPoweredOff() throws Exception {
		LOG.INFO(PowerManagementDao.class, "Fetching all warm-cache assets powered off by PowerManagementShark");
		//String findSql="select * from reparo_powermanaged_assets where created_by=? and status=?";
		String findSql="select * from reparo_powermanaged_assets where status=?";
		try {
			List<Entity> assetList = DBAccess.query(new ResultSetHandler<List<Entity>>() {
				@Override
				public List<Entity> handle(ResultSet rs) throws SQLException {
					List<Entity> assetList = new ArrayList<Entity>();
					while (rs.next()) {
						try {
							Entity asset = new Entity(Entity.TRACE_SERVICE, "dbrecord", rs.getString("assetid"));
							asset.set("assetid", rs.getString("assetid"));
							asset.set("rackid", rs.getString("rackid"));
							asset.set("lomip", rs.getString("lomip"));
							asset.set("rr", rs.getString("reserved_resource"));
							asset.set("type", rs.getString("type"));
							asset.set("date_identified", new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date(rs.getTimestamp("date_created").getTime())));
							asset.set("date_poweredoff", new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date(rs.getTimestamp("date_powered_off").getTime())));
							asset.set("sites", StringUtils.isNotBlank(rs.getString("sites")) ? rs.getString("sites") : "-");
							asset.set("breakfix", StringUtils.isNotBlank(rs.getString("breakfix")) ? rs.getString("breakfix") : "-");
							asset.set("hwdiag_jobid", StringUtils.isNotBlank(rs.getString("hwdiag_job_id")) ? rs.getString("hwdiag_job_id") : "-");
							asset.set("notes", StringUtils.isNotBlank(rs.getString("notes")) ? rs.getString("notes") : "-");
							assetList.add(asset);
						} catch (Exception e) {
							LOG.ERROR(PowerManagementDao.class, e, "Exception fetching details of: "+rs.getString("assetid") + " " + e.getMessage());
							continue;
						}
			        }
					return assetList;
				}
			}, findSql, "off");
            return assetList;

		} catch(Exception e) {
			LOG.ERROR(PowerManagementDao.class, e, "Failure querying assets powered off: "+e.getMessage());
			throw e;
		}
	}
	
	public List<String> dbList() throws Exception {
		LOG.INFO(PowerManagementDao.class, "Fetching all warm-cache assets recorded in DB in the previous shark runs");
		String findSql="select * from reparo_powermanaged_assets where status is null or status in (?,?,?,?)";
		try {
			List<String> assetList = DBAccess.query(createStringListHandler("assetid"), findSql, "on", "off", "unknown", "blacklisted");
			LOG.INFO(PowerManagementDao.class, assetList.size() + " warmcache assets found in DB");
			return assetList;
			
		} catch(Exception e) {
			LOG.ERROR(PowerManagementDao.class, e, "Failure querying assets from DB: "+e.getMessage());
			throw e;
		}
	}
	
	public void updateAssetNotes(String assetid, String msg) {
		String updateSql="update reparo_powermanaged_assets set notes=?,date_modified=? where assetid=? and enabled=?";
		Calendar c = Calendar.getInstance();
		Date modifiedDate = c.getTime();
		try {
			int rowsUpdated = DBAccess.update(updateSql, msg, new java.sql.Timestamp(modifiedDate.getTime()), assetid, "1");
			if (rowsUpdated <= 0) {
				throw new Exception("No rows updated when updating notes for asset: " + assetid);
			}
			
		} catch(Exception e) {
			LOG.ERROR(PowerManagementDao.class, e, "Failure updating asset notes in DB: "+e.getMessage());
		}
	}
	
	public void updateHwdiagJobid(String assetid, String jid) {
		String updateSql="update reparo_powermanaged_assets set hwdiag_job_id=?,date_modified=? where assetid=? and enabled=?";
		Calendar c = Calendar.getInstance();
		Date modifiedDate = c.getTime();
		try {
			int rowsUpdated = DBAccess.update(updateSql, jid, new java.sql.Timestamp(modifiedDate.getTime()), assetid, "1");
			if (rowsUpdated <= 0) {
				throw new Exception("No rows updated when updating hwdiag job id for asset: " + assetid);
			}
			
		} catch(Exception e) {
			LOG.ERROR(PowerManagementDao.class, e, "Failure updating hwdiag job id in DB: "+e.getMessage());
		}
	}
	
	public void updateDatePoweredOff(String assetid) {
		String updateSql="update reparo_powermanaged_assets set date_powered_off=? where assetid=? and enabled=?";
		Calendar c = Calendar.getInstance();
		Date modifiedDate = c.getTime();
		try {
			int rowsUpdated = DBAccess.update(updateSql, new java.sql.Timestamp(modifiedDate.getTime()), assetid, "1");
			if (rowsUpdated <= 0) {
				throw new Exception("No rows updated when updating powered off date for asset: " + assetid);
			}
			
		} catch(Exception e) {
			LOG.ERROR(PowerManagementDao.class, e, "Failure updating date powered off in DB: "+e.getMessage());
		}
	}
	
	public void updateAssetStatus(String assetid, String status, String ticket) {
		String updateSql="update reparo_powermanaged_assets set status=?,date_modified=?,date_powered_off=?,sites=? where assetid=? and enabled=?";
		Calendar c = Calendar.getInstance();
		Date modifiedDate = c.getTime();
		try {
			int rowsUpdated = DBAccess.update(updateSql,
					status,
					new java.sql.Timestamp(modifiedDate.getTime()),
					StringUtils.equalsIgnoreCase(status, "off") ? new java.sql.Timestamp(modifiedDate.getTime()) : null,
					ticket,
					assetid,
					"1");
			if (rowsUpdated <= 0) {
				throw new Exception("No rows updated when updating status for asset: " + assetid);
			}
			
		} catch(Exception e) {
			LOG.ERROR(PowerManagementDao.class, e, "Failure updating asset status in DB: "+e.getMessage());
		}
	}
	
	public void updateStatusOnly(String assetid, String status) {
		String updateSql="update reparo_powermanaged_assets set status=?,date_modified=? where assetid=? and enabled=?";
		Calendar c = Calendar.getInstance();
		Date modifiedDate = c.getTime();
		try {
			int rowsUpdated = DBAccess.update(updateSql, status, new java.sql.Timestamp(modifiedDate.getTime()), assetid, "1");
			if (rowsUpdated <= 0) {
				throw new Exception("No rows updated when updating status only for asset: " + assetid);
			}
			
		} catch(Exception e) {
			LOG.ERROR(PowerManagementDao.class, e, "Failure changing asset status in DB: "+e.getMessage());
		}
	}
	
	public void updateType(String assetid, String type) {
		String updateSql="update reparo_powermanaged_assets set type=?,date_modified=? where assetid=? and enabled=?";
		Calendar c = Calendar.getInstance();
		Date modifiedDate = c.getTime();
		try {
			int rowsUpdated = DBAccess.update(updateSql, type, new java.sql.Timestamp(modifiedDate.getTime()), assetid, "1");
			if (rowsUpdated <= 0) {
				throw new Exception("No rows updated when updating type for asset: " + assetid);
			}
			
		} catch(Exception e) {
			LOG.ERROR(PowerManagementDao.class, e, "Failure changing asset type in DB: "+e.getMessage());
		}
	}
	
	public String getStatus(String assetid) throws Exception {
		LOG.INFO(PowerManagementDao.class, "Fetching current asset status");
		String findSql="select status from reparo_powermanaged_assets where assetid=? and enabled=?";
		try {
			List<String> statusList = DBAccess.query(createStringListHandler("status"), findSql, assetid, "1");
			String status = null;
			int i = 0;
			while (i < statusList.size()) {
				status = statusList.get(i);
				i++;
			}
			return status;
			
		} catch(Exception e) {
			LOG.ERROR(PowerManagementDao.class, e, "Failure querying asset's status: "+e.getMessage());
			throw e;
		}
	}
	
	public String getNotes(String assetid) throws Exception {
		LOG.INFO(PowerManagementDao.class, "Fetching current asset notes");
		String findSql="select notes from reparo_powermanaged_assets where assetid=? and enabled=?";
		try {
			List<String> notesList = DBAccess.query(createStringListHandler("notes"), findSql, assetid, "1");
			String notes = null;
			int i = 0;
			while (i < notesList.size()) {
				notes = notesList.get(i);
				i++;
			}
			return notes;
			
		} catch(Exception e) {
			LOG.ERROR(PowerManagementDao.class, e, "Failure querying asset's notes: "+e.getMessage());
			throw e;
		}
	}
	
	public void updateBreakfix(String assetid, String ticket) {
		String updateSql="update reparo_powermanaged_assets set breakfix=?,date_modified=? where assetid=? and enabled=?";
		Calendar c = Calendar.getInstance();
		Date modifiedDate = c.getTime();
		try {
			int rowsUpdated = DBAccess.update(updateSql, ticket, new java.sql.Timestamp(modifiedDate.getTime()), assetid, "1");
			if (rowsUpdated <= 0) {
				throw new Exception("No rows updated when updating breakfix ticket for asset: " + assetid);
			}
			
		} catch(Exception e) {
			LOG.ERROR(PowerManagementDao.class, e, "Failure updating breakfix in DB: "+e.getMessage());
		}
	}
	
	public void addRackPower(String rack, String sku, String rr, int assets, int power, int delta) throws Exception {
		String insertSql="insert into reparo_warmcache_powerusage(rackid,sku,reserved_resource,asset_count,power_watts,delta_power,date_created,date_modified) values(?,?,?,?,?,?,?,?)";
		Calendar c = Calendar.getInstance();
		Date modifiedDate = c.getTime();
		
		try {
			int rowsUpdated = DBAccess.update(insertSql,
					rack,
					sku,
					rr,
					assets,
					power,
					delta,
					new java.sql.Timestamp(modifiedDate.getTime()),
					new java.sql.Timestamp(modifiedDate.getTime()));
			if (rowsUpdated <= 0) {
				throw new Exception("No rows inserted for rack power record: " + rack);
			}
			
		} catch(Exception e) {
			LOG.ERROR(PowerManagementDao.class, e, "Failure inserting " + rack + " power details."+e.getMessage());
			//throw e;
		}
	}
	
	public Entity getPreviousPower(String rack) throws Exception {
		String findSql="select power_watts from reparo_warmcache_powerusage where rackid=?";
		try {
			List<Entity> powers = DBAccess.query(createEntityListHandler(new EntityMapper() {
				@Override
				public Entity map(ResultSet rs) throws Exception {
					Entity rpower = new Entity(Entity.OSISOFT_SERVICE, "dbrecord", rack);
					rpower.set("power", rs.getString("power_watts"));
					return rpower;
				}
			}), findSql, rack);
			Entity rpower = null;
			int i = 0;
			while (i < powers.size()) {
				rpower = powers.get(i);
				i++;
			}
			return rpower;
			
		} catch(Exception e) {
			LOG.ERROR(PowerManagementDao.class, e, "Failure querying rack power details from DB: "+e.getMessage());
			throw e;
		}
	}
	
	public void updateRackPower(String rack, int power, int delta) {
		String updateSql="update reparo_warmcache_powerusage set power_watts=?,delta_power=?,date_modified=? where rackid=?";
		Calendar c = Calendar.getInstance();
		Date modifiedDate = c.getTime();
		
		try {
			int rowsUpdated = DBAccess.update(updateSql, power, delta, new java.sql.Timestamp(modifiedDate.getTime()), rack);
			if (rowsUpdated <= 0) {
				throw new Exception("No rows updated when updating rack power for rack: " + rack);
			}
			
		} catch(Exception e) {
			LOG.ERROR(PowerManagementDao.class, e, "Failure updating rack power info in DB: "+e.getMessage());
		}
	}

	private ResultSetHandler<Boolean> createExistsHandler() {
		return new ResultSetHandler<Boolean>() {
			@Override
			public Boolean handle(ResultSet rs) throws SQLException {
				while(rs.next()){
					return true;
				}
				return false;
			}
		};
	}

	private ResultSetHandler<List<String>> createStringListHandler(final String columnName) {
		return new ResultSetHandler<List<String>>() {
			@Override
			public List<String> handle(ResultSet rs) throws SQLException {
				List<String> values = new ArrayList<String>();
				while (rs.next()) {
					values.add(rs.getString(columnName));
				}
				return values;
			}
		};
	}

	private ResultSetHandler<List<Entity>> createEntityListHandler(final EntityMapper mapper) {
		return new ResultSetHandler<List<Entity>>() {
			@Override
			public List<Entity> handle(ResultSet rs) throws SQLException {
				List<Entity> entities = new ArrayList<Entity>();
				try {
					while (rs.next()) {
						entities.add(mapper.map(rs));
					}
					return entities;
				} catch (Exception e) {
					throw new SQLException(e);
				}
			}
		};
	}

	private interface EntityMapper {
		Entity map(ResultSet rs) throws Exception;
	}

}
