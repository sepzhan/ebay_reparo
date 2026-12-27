package com.ebay.cloud.reparo.inventorymanagement;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import org.apache.commons.lang.StringUtils;
import net.sf.json.JSONObject;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.db.DBAccess;
import com.ebay.cloud.reparo.util.LOG;

public class InventoryManagementDao {
	
	public static void partCheckinInsert(String partNumber, String serial, String lot, String category, String units, String manufacturer,
			String description, String status, String location, String user, String purpose, String comment, String orderNumber, 
			String dcSite, String lockerCage, String rackShelf, String shipDate, String trackingNumber, String inventoryType, String inventorySubtype) throws Exception {
		String insertSql="insert into reparo_inventory_mgmt_parts(part_number,serial_number,lot_number,category,component_units,"
				+ "manufacturer,description,status,location,date_added,added_by,purpose,comment,order_number,dc_site,locker_cage,"
				+ "rack_shelf,ship_date,tracking_number,inventory_type,inventory_subtype) values(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)";
		Calendar c = Calendar.getInstance();
		Date modifiedDate = c.getTime();

		try {
			Date sdate = null;
			if (StringUtils.isNotBlank(shipDate)) {
				SimpleDateFormat formatter = new SimpleDateFormat("yyyy-MM-dd");
				sdate = formatter.parse(shipDate);
			}
			int rowsUpdated = DBAccess.update(insertSql,
					partNumber,
					serial,
					lot,
					category,
					units,
					manufacturer,
					description,
					status,
					location,
					new java.sql.Timestamp(modifiedDate.getTime()),
					user,
					purpose,
					comment,
					orderNumber,
					dcSite,
					lockerCage,
					rackShelf,
					(sdate != null) ? new java.sql.Timestamp(sdate.getTime()) : null,
					trackingNumber,
					inventoryType,
					inventorySubtype);
			if (rowsUpdated <= 0) {
				throw new Exception("No rows inserted for part: " + partNumber);
			}
			
		} catch(Exception e) {
			LOG.ERROR(InventoryManagementDao.class, e, "Failure inserting part: " + partNumber + " details."+e.getMessage());
			//throw e;
		}
	}
	
	public static void partCheckinUpdate(String partNumber, String serial, String lot, String category, String units, String manufacturer,
			String description, String status, String location, String user, String purpose, String comment, String orderNumber, 
			String dcSite, String lockerCage, String rackShelf, String shipDate, String trackingNumber, String inventoryType, String inventorySubtype) throws Exception {
		Entity part = null;
		try {
			String findSql = "select * from reparo_inventory_mgmt_parts where serial_number=?";
			part = DBAccess.query(rs -> {
				Entity result = null;
				while (rs.next()) {
					result = new Entity(Entity.REPORTS_SERVICE, "dbrecord", rs.getString("id"));
					result.set("partNumber", rs.getString("part_number"));
					result.set("serialNumber", rs.getString("serial_number"));
					result.set("lot", rs.getString("lot_number"));
					result.set("category", rs.getString("category"));
					result.set("units", rs.getString("component_units"));
					result.set("manufacturer", rs.getString("manufacturer"));
					result.set("description", rs.getString("description"));
					result.set("status", rs.getString("status"));
					result.set("location", rs.getString("location"));
					result.set("user", rs.getString("added_by"));
					result.set("purpose", rs.getString("purpose"));
					result.set("comment", rs.getString("comment"));
					result.set("orderNumber", rs.getString("order_number"));
					result.set("dcSite", rs.getString("dc_site"));
					result.set("lockerCage", rs.getString("locker_cage"));
					result.set("rackShelf", rs.getString("rack_shelf"));
					String esdate = null;
					if (rs.getTimestamp("ship_date") != null) {
						esdate = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date(rs.getTimestamp("ship_date").getTime()));
					}
					result.set("shipDate", esdate);
					result.set("trackingNumber", rs.getString("tracking_number"));
					result.set("inventoryType", rs.getString("inventory_type"));
					result.set("inventorySubtype", rs.getString("inventory_subtype"));
					break;
				}
				return result;
			}, findSql, serial);
		} catch(Exception e) {
			LOG.ERROR(InventoryManagementDao.class, e, "Failure querying part with SN: "+ serial + ", " + e.getMessage());
			//throw e;
		}

		String updateSql="update reparo_inventory_mgmt_parts set part_number=?, lot_number=?, category=?, component_units=?, manufacturer=?, "
				+ "description=?, status=?, location=?, added_by=?, purpose=?, comment=?, order_number=?, dc_site=?, locker_cage=?, rack_shelf=?, "
				+ "ship_date=?, tracking_number=?, inventory_type=?, inventory_subtype=? where serial_number=?";
		
		try {
			Date sdate = null;
			SimpleDateFormat formatter1 = new SimpleDateFormat("yyyy-MM-dd");
			SimpleDateFormat formatter2 = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
			if (StringUtils.isNotBlank(shipDate)) {
				sdate = formatter1.parse(shipDate);
			} else {
				if (part != null && part.get("shipDate") != null) {
					sdate = formatter2.parse(part.get("shipDate"));
				}
            }
			int rowsUpdated = DBAccess.update(updateSql,
					StringUtils.isNotBlank(partNumber) ? partNumber : part.get("partNumber"),
					StringUtils.isNotBlank(lot) ? lot : part.get("lot"),
					StringUtils.isNotBlank(category) ? category : part.get("category"),
					StringUtils.isNotBlank(units) ? units : part.get("units"),
					StringUtils.isNotBlank(manufacturer) ? manufacturer : part.get("manufacturer"),
					StringUtils.isNotBlank(description) ? description : part.get("description"),
					StringUtils.isNotBlank(status) ? status : part.get("status"),
					StringUtils.isNotBlank(location) ? location : part.get("location"),
					StringUtils.isNotBlank(user) ? user : part.get("user"),
					StringUtils.isNotBlank(purpose) ? purpose : part.get("purpose"),
					StringUtils.isNotBlank(comment) ? comment : part.get("comment"),
					StringUtils.isNotBlank(orderNumber) ? orderNumber : part.get("orderNumber"),
					StringUtils.isNotBlank(dcSite) ? dcSite : part.get("dcSite"),
					StringUtils.isNotBlank(lockerCage) ? lockerCage : part.get("lockerCage"),
					StringUtils.isNotBlank(rackShelf) ? rackShelf : part.get("rackShelf"),
					(sdate != null) ? new java.sql.Timestamp(sdate.getTime()) : null,
					StringUtils.isNotBlank(trackingNumber) ? trackingNumber : part.get("trackingNumber"),
					StringUtils.isNotBlank(inventoryType) ? inventoryType : part.get("inventoryType"),
					StringUtils.isNotBlank(inventorySubtype) ? inventorySubtype : part.get("inventorySubtype"),
					serial);
			if (rowsUpdated <= 0) {
				throw new Exception("No rows updated for part: " + serial);
			}
			
		} catch(Exception e) {
			LOG.ERROR(InventoryManagementDao.class, e, "Failure updating part: " + serial + ", details:"+e.getMessage());
			//throw e;
		}
	}
	
	public static void deletePart(String serial) throws Exception {
		String deleteSql="delete from reparo_inventory_mgmt_parts where serial_number=?";
		
		try {
			int rowsUpdated = DBAccess.update(deleteSql, serial);
			if (rowsUpdated <= 0) {
				throw new Exception("No rows deleted for part: " + serial);
			}

		} catch(Exception e) {
			LOG.ERROR(InventoryManagementDao.class, e, "Failure to delete part: " + serial + ", details: " + e.getMessage());
//			throw e;
		}
	}
	
	public static void mapVendorManufacturerInsert(String vendor, String vendorPartNumber, String vendorAltPartNumber, String manufacturer, 
			String partNumber, String user, String partFru, String partSku) throws Exception {
		String insertSql="insert into reparo_inventory_mgmt_vendor_manufacturer_mapping(vendor,vendor_part_number,vendor_alternate_part_number,"
				+ "manufacturer,manufacturer_part_number,date_modified,modified_by,partFRU,partSKU) values(?,?,?,?,?,?,?,?,?)";
		Calendar c = Calendar.getInstance();
		Date modifiedDate = c.getTime();
		
		try {
			int rowsUpdated = DBAccess.update(insertSql,
					vendor,
					vendorPartNumber,
					vendorAltPartNumber,
					manufacturer,
					partNumber,
					new java.sql.Timestamp(modifiedDate.getTime()),
					user,
					partFru,
					partSku);
			if (rowsUpdated <= 0) {
				throw new Exception("No rows inserted for vendor-manufacturer mapping: " + partNumber);
			}
			
		} catch(Exception e) {
			LOG.ERROR(InventoryManagementDao.class, e, "Failure inserting vendor-manufacturer mapping for part: " + partNumber + e.getMessage());
			//throw e;
		}
	}
	
	public static void mapVendorManufacturerUpdate(String vendor, String vendorPartNumber, String vendorAltPartNumber, String manufacturer, 
			String partNumber, String user, String partFru, String partSku) throws Exception {
		String findSql="select * from reparo_inventory_mgmt_vendor_manufacturer_mapping where manufacturer_part_number=?";
		Entity pmap = null;
		try {
			pmap = DBAccess.query(rs -> {
				Entity result = null;
				while (rs.next()) {
					result = new Entity(Entity.REPORTS_SERVICE, "dbrecord", partNumber);
					result.set("partNumber", rs.getString("manufacturer_part_number"));
					result.set("manufacturer", rs.getString("manufacturer"));
					result.set("partFru", rs.getString("partFRU"));
					result.set("partSku", rs.getString("partSKU"));
					result.set("vendor", rs.getString("vendor"));
					result.set("vendorPartNumber", rs.getString("vendor_part_number"));
					result.set("vendorAltPartNumber", rs.getString("vendor_alternate_part_number"));
					break;
				}
				return result;
			}, findSql, partNumber);
		} catch(Exception e) {
			LOG.ERROR(InventoryManagementDao.class, e, "Failure querying vendor-manufacturer mapping for part: "+ partNumber + ", details:" + e.getMessage());
			//throw e;
		}
		
		String updateSql="update reparo_inventory_mgmt_vendor_manufacturer_mapping set vendor=?, vendor_part_number=?, vendor_alternate_part_number=?, "
				+ "manufacturer=?, date_modified=?, modified_by=?, partFRU=?, partSKU=? where manufacturer_part_number=?";
		Calendar c = Calendar.getInstance();
		Date modifiedDate = c.getTime();
		
		try {
			int rowsUpdated = DBAccess.update(updateSql,
					StringUtils.isNotBlank(vendor) ? vendor : getEntityValue(pmap, "vendor"),
					StringUtils.isNotBlank(vendorPartNumber) ? vendorPartNumber : getEntityValue(pmap, "vendorPartNumber"),
					StringUtils.isNotBlank(vendorAltPartNumber) ? vendorAltPartNumber : getEntityValue(pmap, "vendorAltPartNumber"),
					StringUtils.isNotBlank(manufacturer) ? manufacturer : getEntityValue(pmap, "manufacturer"),
					new java.sql.Timestamp(modifiedDate.getTime()),
					user,
					StringUtils.isNotBlank(partFru) ? partFru : getEntityValue(pmap, "partFru"),
					StringUtils.isNotBlank(partSku) ? partSku : getEntityValue(pmap, "partSku"),
					partNumber);
			if (rowsUpdated <= 0) {
				throw new Exception("No rows updated for vendor-manufacturer mapping: " + partNumber);
			}
			
		} catch(Exception e) {
			LOG.ERROR(InventoryManagementDao.class, e, "Failure updating vendor-manufacturer mapping for part: " + partNumber + e.getMessage());
			//throw e;
		}
	}
	
	public static boolean vendorMappingExistsInDB(String mpart) throws Exception {
		String findSql="select * from reparo_inventory_mgmt_vendor_manufacturer_mapping where manufacturer_part_number=?";
		try {
			return queryExists(findSql, mpart);
		} catch(Exception e) {
			LOG.ERROR(InventoryManagementDao.class, e, "Failure querying vendor-manufacturer part mapping: "+e.getMessage());
			//throw e;
		}
		return false;
	}
	
	public static String getManufacturer(String mpart) throws Exception {
		String findSql="select manufacturer from reparo_inventory_mgmt_vendor_manufacturer_mapping where manufacturer_part_number=?";
        String mf = null;
		try {
            mf = queryForString(findSql, "manufacturer", mpart);
		} catch(Exception e) {
			LOG.ERROR(InventoryManagementDao.class, e, "Failure querying manufacturer: "+e.getMessage());
			//throw e;
		}
		return mf;
	}

	public static String getPartNumber(String serial) throws Exception {
		String findSql = "select part_number from reparo_inventory_mgmt_parts where serial_number=?";
		return queryForString(findSql, "part_number", serial);
	}
	
	public static List<Entity> viewExistingVendorMapping() throws Exception {
		LOG.INFO(InventoryManagementDao.class, "Fetching existing Vendor-Manufacturer parts mapping");
		String findSql="select v.*, s.sku from reparo_inventory_mgmt_vendor_manufacturer_mapping v LEFT JOIN reparo_inventory_mgmt_sku_part_mapping s"
				+ " on v.manufacturer_part_number=s.part_number";
		try {
			List<Entity> mList = DBAccess.query(rs -> {
				List<Entity> results = new ArrayList<Entity>();
				while (rs.next()) {
					Entity mentry = new Entity(Entity.MAF_SERVICE, "dbrecord", rs.getString("id"));
					mentry.set("manufacturer", rs.getString("manufacturer"));
					mentry.set("mPartNumber", rs.getString("manufacturer_part_number"));
					mentry.set("vendor", rs.getString("vendor"));
					mentry.set("vendorPartNumber", rs.getString("vendor_part_number"));
					mentry.set("vendorAltPartNumber", rs.getString("vendor_alternate_part_number"));
					mentry.set("partFru", rs.getString("partFRU"));
					mentry.set("partSku", rs.getString("partSKU"));
					mentry.set("serverSku", rs.getString("sku"));
					mentry.set("user", rs.getString("modified_by"));
					mentry.set("dateModified", new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date(rs.getTimestamp("date_modified").getTime())));
					results.add(mentry);
				}
				return results;
			}, findSql);
			return mList;
			
		} catch(Exception e) {
			LOG.ERROR(InventoryManagementDao.class, e, "Failure querying Vendor-Manufacturer parts mapping from DB: "+e.getMessage());
			throw e;
		}
	}
	
	public static boolean partExistsInDB(String serial) throws Exception {
		String findSql="select * from reparo_inventory_mgmt_parts where serial_number=?";
		try {
			return queryExists(findSql, serial);
		} catch(Exception e) {
			LOG.ERROR(InventoryManagementDao.class, e, "Failure querying part: "+e.getMessage());
			//throw e;
		}
		return false;
	}
	
	public static boolean partNumberExists(String partNumber) throws Exception {
		String findSql="select * from reparo_inventory_mgmt_parts where part_number=?";
		try {
			return queryExists(findSql, partNumber);
		} catch(Exception e) {
			LOG.ERROR(InventoryManagementDao.class, e, "Failure querying part: "+e.getMessage());
			//throw e;
		}
		return false;
	}
	
	public static String getPartStatus(String serial) throws Exception {
		String findSql="select status from reparo_inventory_mgmt_parts where serial_number=?";
		try {
			return queryForString(findSql, "status", serial);
		} catch(Exception e) {
			LOG.ERROR(InventoryManagementDao.class, e, "Failure querying part status: "+e.getMessage());
			//throw e;
		}
		return null;
	}
	
	public static String getPartSubtype(String serial) throws Exception {
		String findSql="select inventory_subtype from reparo_inventory_mgmt_parts where serial_number=?";
		try {
			return queryForString(findSql, "inventory_subtype", serial);
		} catch(Exception e) {
			LOG.ERROR(InventoryManagementDao.class, e, "Failure querying part status: "+e.getMessage());
			//throw e;
		}
		return null;
	}
	
	public static String getExistingPartSkuMapping(String partNumber) throws Exception {
		String findSql="select sku from reparo_inventory_mgmt_sku_part_mapping where part_number=?";
		try {
			return queryForString(findSql, "sku", partNumber);
		} catch(Exception e) {
			LOG.ERROR(InventoryManagementDao.class, e, "Failure querying part-sku mapping: "+e.getMessage());
			//throw e;
		}
		return null;
	}
	
	public static List<Entity> viewExistingSkuMapping() throws Exception {
		LOG.INFO(InventoryManagementDao.class, "Fetching existing Part-SKU mapping");
		String findSql="select s.*, v.vendor from reparo_inventory_mgmt_sku_part_mapping s LEFT JOIN reparo_inventory_mgmt_vendor_manufacturer_mapping v "
				+ "on s.part_number=v.manufacturer_part_number";
		try {
			List<Entity> mList = DBAccess.query(rs -> {
				List<Entity> results = new ArrayList<Entity>();
				while (rs.next()) {
					Entity mentry = new Entity(Entity.MAF_SERVICE, "dbrecord", rs.getString("id"));
					mentry.set("vendor", rs.getString("vendor"));
					mentry.set("mPartNumber", rs.getString("part_number"));
					mentry.set("serverSku", rs.getString("sku"));
					mentry.set("user", rs.getString("modified_by"));
					mentry.set("dateModified", new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date(rs.getTimestamp("date_modified").getTime())));
					results.add(mentry);
				}
				return results;
			}, findSql);
			return mList;
			
		} catch(Exception e) {
			LOG.ERROR(InventoryManagementDao.class, e, "Failure querying Part-SKU mapping from DB: "+e.getMessage());
			throw e;
		}
	}
	
	public static void updatePartStatus(String serial, String status) {
		String updateSql="update reparo_inventory_mgmt_parts set status=? where serial_number=?";
		
		try {
			int rowsUpdated = DBAccess.update(updateSql, status, serial);
            if (rowsUpdated <= 0) {
                throw new Exception("No rows updated for part status: " + serial);
            }
		} catch(Exception e) {
			LOG.ERROR(InventoryManagementDao.class, e, "Failure updating part status in DB: "+e.getMessage());
		}
	}
	
	public static void archiveInstalledRecord(String serial) {
		String updateSql="update reparo_inventory_mgmt_parts_installed set enabled=? where part_serial_number=?";
		
		try {
			int rowsUpdated = DBAccess.update(updateSql, "0", serial);
            if (rowsUpdated <= 0) {
                throw new Exception("No rows updated for archive installed record: " + serial);
            }
		} catch(Exception e) {
			LOG.ERROR(InventoryManagementDao.class, e, "Failure archiving installed part in DB: "+e.getMessage());
		}
	}
	
	public static void clearInstalledRecord(String serial) throws Exception {
		String deleteSql="delete from reparo_inventory_mgmt_parts_installed where part_serial_number=? and enabled=1";
		
		try {
			int rowsUpdated = DBAccess.update(deleteSql, serial);
            if (rowsUpdated <= 0) {
                throw new Exception("No rows updated for clear installed record: " + serial);
            }
		} catch(Exception e) {
			LOG.ERROR(InventoryManagementDao.class, e, "Failed to clear installed record for: " + serial + ", details: " + e.getMessage());
			//throw e;
		}
	}
	
	public static void mapPartSku(String sku, String partNumber, String user) throws Exception {
		String insertSql="insert into reparo_inventory_mgmt_sku_part_mapping(sku,part_number,date_modified,modified_by) values(?,?,?,?)";
		Calendar c = Calendar.getInstance();
		Date modifiedDate = c.getTime();
		
		try {
			int rowsUpdated = DBAccess.update(insertSql,
					sku,
					partNumber,
					new java.sql.Timestamp(modifiedDate.getTime()),
					user);
			if (rowsUpdated <= 0) {
				throw new Exception("No rows inserted for part-sku mapping: " + partNumber);
			}
			
		} catch(Exception e) {
			LOG.ERROR(InventoryManagementDao.class, e, "Failure mapping part-sku for part: " + partNumber + e.getMessage());
			//throw e;
		}
	}
	
	public static int updatePartSkuMapping(String sku, String partNumber, String user) {
		String updateSql="update reparo_inventory_mgmt_sku_part_mapping set sku=?, date_modified=?, modified_by=? where part_number=?";
		Calendar c = Calendar.getInstance();
		Date modifiedDate = c.getTime();
		
		try {
			int  rowsUpdated = DBAccess.update(updateSql,
					sku,
					new java.sql.Timestamp(modifiedDate.getTime()),
					user,
					partNumber);
            if (rowsUpdated <= 0) {
                throw new Exception("No rows inserted for part-sku mapping: " + partNumber);
            }
            return rowsUpdated;
		} catch(Exception e) {
			LOG.ERROR(InventoryManagementDao.class, e, "Failure updating part-sku mapping in DB: "+e.getMessage());
		}
		return -1;
	}
	
	public static int deletePartSkuMapping(String sku, String partNumber) throws Exception {
		String insertSql="delete from reparo_inventory_mgmt_sku_part_mapping where sku=? and part_number=?";
		
		try {
			int rowsUpdated = DBAccess.update(insertSql, sku, partNumber);
            if (rowsUpdated <= 0) {
                throw new Exception("No rows deleted for part-sku mapping: " + partNumber);
            }
            return rowsUpdated;
		} catch(Exception e) {
			LOG.ERROR(InventoryManagementDao.class, e, "Failure to delete part-sku mapping."+e.getMessage());
			//throw e;
		}
		return -1;
	}
	
	public static int deletePartFromMapping(String partNumber) throws Exception {
		String insertSql="delete from reparo_inventory_mgmt_sku_part_mapping where part_number=?";

		try {
			int rowsUpdated = DBAccess.update(insertSql, partNumber);
            if (rowsUpdated <= 0) {
                throw new Exception("No rows deleted for part-from mapping: " + partNumber);
            }
            return rowsUpdated;
		} catch(Exception e) {
			LOG.ERROR(InventoryManagementDao.class, e, "Failure to delete part from part-sku mapping."+e.getMessage());
			//throw e;
		}
		return -1;
	}
	
	public static boolean installedInDB(String serial) throws Exception {
		String findSql="select * from reparo_inventory_mgmt_parts_installed where part_serial_number=? and enabled=1";
		try {
			return queryExists(findSql, serial);
		} catch(Exception e) {
			LOG.ERROR(InventoryManagementDao.class, e, "Failure querying installed part: "+e.getMessage());
			//throw e;
		}
		return false;
	}
	
	public static String getTicket(String serial) throws Exception {
		String findSql="select snow_ticket from reparo_inventory_mgmt_parts_installed where part_serial_number=? and enabled=1";
		try {
			return queryForString(findSql, "snow_ticket", serial);
		} catch(Exception e) {
			LOG.ERROR(InventoryManagementDao.class, e, "Failure querying ticket: "+e.getMessage());
			//throw e;
		}
		return null;
	}
	
	public static void updateInstalledParts(String serial, String dateInstalled, String installedBy, String user, String asset, 
			String sn, String model, String manufacturer, String rlocation, String sku, String ticket) throws Exception {
		String insertSql="insert into reparo_inventory_mgmt_parts_installed(part_serial_number,date_installed,installed_by,modified_by,asset_installed,"
				+ "asset_serial_number,asset_model,asset_manufacturer,asset_rack_location,"
				+ "sku_installed,snow_ticket,enabled) values(?,?,?,?,?,?,?,?,?,?,?,?)";
		Calendar c = Calendar.getInstance();
		Date modifiedDate = c.getTime();

		try {
			Date idate = null;
			if (StringUtils.isNotBlank(dateInstalled)) {
				SimpleDateFormat formatter = new SimpleDateFormat("yyyy-MM-dd");
				idate = formatter.parse(dateInstalled);
			}
			int rowsUpdated = DBAccess.update(insertSql,
					serial,
					(idate != null) ? new java.sql.Timestamp(idate.getTime()) : new java.sql.Timestamp(modifiedDate.getTime()),
					installedBy,
					user,
					asset,
					sn,
					model,
					manufacturer,
					rlocation,
					sku,
					ticket,
					"1");
			if (rowsUpdated <= 0) {
				throw new Exception("No rows inserted for installed part: " + serial);
			}
			
		} catch(Exception e) {
			LOG.ERROR(InventoryManagementDao.class, e, "Failure updating installed part SN: " + serial + e.getMessage());
			//throw e;
		}
	}
	
	public static void updateTicket(String serial, String user, String asset, String ticket) throws Exception {
		StringBuilder updateSql = new StringBuilder("update reparo_inventory_mgmt_parts_installed set modified_by=?");
		List<Object> params = new ArrayList<Object>();
		params.add(user);
		if (StringUtils.isNotBlank(asset)) {
			updateSql.append(",asset_installed=?");
			params.add(asset);
		}
		if (StringUtils.isNotBlank(ticket)) {
			updateSql.append(",snow_ticket=?");
			params.add(ticket);
		}
		updateSql.append(" where part_serial_number=? and enabled=1");
		params.add(serial);
		LOG.INFO(InventoryManagementDao.class, "updateTicket sql: " + updateSql);
		
		try {
			int rowsUpdated = DBAccess.update(updateSql.toString(), params.toArray());
            if (rowsUpdated <= 0) {
                throw new Exception("No rows updated for Ticket: " + serial);
            }
		} catch(Exception e) {
			LOG.ERROR(InventoryManagementDao.class, e, "Failure updating asset/ticket for installed part SN: " + serial + e.getMessage());
			//throw e;
		}
	}

	public static void updateInstalledPartHistory(String serial, String user, String asset, String ticket,
			String installedBy) throws Exception {
		if (StringUtils.isBlank(asset) && StringUtils.isBlank(ticket) && StringUtils.isBlank(installedBy)) {
			return;
		}

		StringBuilder updateSql = new StringBuilder("update reparo_inventory_mgmt_parts_installed set modified_by=?");
		List<Object> params = new ArrayList<Object>();
		params.add(user);
		if (StringUtils.isNotBlank(asset)) {
			updateSql.append(",asset_installed=?");
			params.add(asset);
		}
		if (StringUtils.isNotBlank(ticket)) {
			updateSql.append(",snow_ticket=?");
			params.add(ticket);
		}
		if (StringUtils.isNotBlank(installedBy)) {
			updateSql.append(",installed_by=?");
			params.add(installedBy);
		}
		updateSql.append(" where part_serial_number=?");
		params.add(serial);
		DBAccess.update(updateSql.toString(), params.toArray());
	}
	
	public static List<Entity> customReport(String filter) throws Exception {
		List<Entity> partsResult = new ArrayList<Entity>();
		Map<String, String> map = StringUtils.isBlank(filter) ? new java.util.HashMap<String, String>() : EntityResult.splitToMap(filter);
		String isubtypes = null;
		// append common filters to where clause
		StringBuilder where = new StringBuilder();
		List<String> params = new ArrayList<String>();
		String fstatus = null;
		if (map.containsKey("status")) {
			fstatus = map.get("status");
			if (StringUtils.equalsIgnoreCase(fstatus, "any")) {
				appendWhere(where, "p.status is not null");
			} else {
				if (StringUtils.equalsIgnoreCase(fstatus, "installed")) {
					if (map.containsKey("reused")) {
						if (StringUtils.equals(map.get("reused"), "yes")) {
							appendWhere(where, "p.status in (?, ?)");
							params.add(fstatus);
							params.add("available");
							appendWhere(where, "i.enabled is not null");
						} else {
							appendWhere(where, "p.status=?");
							params.add(fstatus);
							appendWhere(where, "i.enabled=1");
						}
					} else {
						appendWhere(where, "p.status=?");
						params.add(fstatus);
						appendWhere(where, "i.enabled=1");
					}
				} else { //pending/available
					appendWhere(where, "p.status=?");
					params.add(fstatus);
				}
			}
		}
		if (map.containsKey("itype")) {
			appendWhere(where, "p.inventory_type=?");
			params.add(map.get("itype"));
		}
		if (map.containsKey("subtype")) {
			isubtypes = map.get("subtype");
		}
		appendMultiLike(where, params, "p.serial_number", map.get("serial"));
		appendMultiLike(where, params, "p.part_number", map.get("partnumber"));
		appendMultiLike(where, params, "v.vendor_part_number", map.get("vpn"));
		appendMultiLike(where, params, "v.partFRU", map.get("pfru"));
		appendMultiLike(where, params, "v.partSKU", map.get("psku"));
		appendMultiLike(where, params, "p.category", map.get("category"));
		appendMultiLike(where, params, "v.vendor", map.get("vendor"));
		appendMultiLike(where, params, "p.manufacturer", map.get("manufacturer"));
		appendMultiLike(where, params, "p.location", map.get("location"));
		appendMultiLike(where, params, "p.description", map.get("description"));
		appendMultiLike(where, params, "s.sku", map.get("sku"));
		appendMultiLike(where, params, "p.order_number", map.get("ordernumber"));
		if (map.containsKey("dateInstalled")) {
			String timeframe = map.get("dateInstalled");
			timeframe = timeframe.replace("-", " ");
			appendWhere(where, "i.date_installed > now() - interval " + timeframe);
		}
		
		String findSql = "select p.*, v.vendor, v.vendor_part_number, v.partFRU, v.partSKU, s.sku, "
				+ "i.asset_installed, i.asset_serial_number, i.asset_model, i.asset_manufacturer, "
				+ "i.asset_rack_location, i.sku_installed, i.snow_ticket, i.date_installed, i.installed_by, i.enabled "
				+ "from reparo_inventory_mgmt_parts p LEFT JOIN reparo_inventory_mgmt_vendor_manufacturer_mapping  v" 
				+ " on p.part_number = v.manufacturer_part_number LEFT JOIN reparo_inventory_mgmt_sku_part_mapping s"
				+ " on p.part_number=s.part_number LEFT JOIN reparo_inventory_mgmt_parts_installed i "
				+ "on p.serial_number=i.part_serial_number where " + where.toString();
		final String reportStatus = fstatus;
		final String reportSubtypes = isubtypes;
        
		try {
			List<Entity> queried = DBAccess.query(rs -> {
				List<Entity> results = new ArrayList<Entity>();
				List<String> localAvailParts = new ArrayList<String>();
				String localIsubtypes = reportSubtypes;
				while(rs.next()){
					String sn = rs.getString("serial_number");
					String resStatus = rs.getString("status");
					if (StringUtils.equalsIgnoreCase(reportStatus, "any")) {
						if (localAvailParts.contains(sn)) {
							continue;
						} else {
							if (StringUtils.equalsIgnoreCase(resStatus, "installed")) {
								if (StringUtils.equals(rs.getString("enabled"), "0")) {
									continue;
								} else if (StringUtils.equals(rs.getString("enabled"), "1")) {
									localAvailParts.add(sn);
								}
							} else {
								localAvailParts.add(sn);
							}
						}
					}
					if (StringUtils.equalsIgnoreCase(reportStatus, "available")) {
						if (localAvailParts.contains(sn)) {
							continue;
						} else {
							localAvailParts.add(sn);
						}
					}
					boolean add = false;
					if (StringUtils.isNotBlank(localIsubtypes)) {
						if (localIsubtypes.contains("\n")) {
							localIsubtypes = localIsubtypes.replaceAll("\n", ",");
						}
						String[] fstlist = localIsubtypes.split("[\\s,]+");
						String subtype = rs.getString("inventory_subtype");
						String[] subtypes = subtype.split("[\\s;]+");
						List<String> stlist = Arrays.asList(subtypes);
						boolean match = false;
						for (String st : fstlist) {
							for (String s : stlist) {
								if (StringUtils.equalsIgnoreCase(s, st)) {
									match = true;
									break;
								}
							}
							if (match) {
								break;
							}
						}
						if (match) {
							add = true;
						} else {
							continue;
						}
					} else {
						add = true;
					}
					if (add) {
						Entity part = new Entity(Entity.REPORTS_SERVICE, "dbrecord", rs.getString("id"));
						part.set("part_id", rs.getString("id"));
						part.set("manufacturer_part_number", rs.getString("part_number"));
						part.set("part_serial_number", sn);
						part.set("category", rs.getString("category"));
						part.set("part_vendor", rs.getString("vendor"));
						part.set("vendor_part_number", rs.getString("vendor_part_number"));
						part.set("partfru", rs.getString("partFRU"));
						part.set("partsku", rs.getString("partSKU"));
						part.set("part_manufacturer", rs.getString("manufacturer"));
						part.set("component_units", rs.getString("component_units"));
						part.set("description", rs.getString("description"));
						part.set("location", rs.getString("location"));
						part.set("lot_number", rs.getString("lot_number"));
						part.set("dcSite", rs.getString("dc_site"));
						part.set("lockercage", rs.getString("locker_cage"));
						part.set("rackshelf", rs.getString("rack_shelf"));
						String sdate = null;
						if (rs.getTimestamp("ship_date") != null) {
							sdate = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date(rs.getTimestamp("ship_date").getTime()));
						}
						part.set("shipdate", sdate);
						part.set("ordernumber", rs.getString("order_number"));
						part.set("trackingnumber", rs.getString("tracking_number"));
						part.set("inventory_type", rs.getString("inventory_type"));
						part.set("inventory_subtype", rs.getString("inventory_subtype"));
						part.set("suitablesku", rs.getString("sku"));
						part.set("date_added", new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date(rs.getTimestamp("date_added").getTime())));
						part.set("added_by", rs.getString("added_by"));
						if (StringUtils.equalsIgnoreCase(reportStatus, "installed") && StringUtils.equalsIgnoreCase(resStatus, "available")) {
							resStatus = "installed";
						}
						part.set("status", resStatus);
						String current = null;
						if ((StringUtils.equalsIgnoreCase(reportStatus, "available") || StringUtils.equalsIgnoreCase(resStatus, "available"))
								&& StringUtils.equals(rs.getString("enabled"), "0")) {
							part.set("assetid", null);
							part.set("asset_serial_number", null);
							part.set("asset_model", null);
							part.set("asset_manufacturer", null);
							part.set("asset_rack_location", null);
							part.set("asset_sku", null);
							part.set("ticket", null);
							part.set("date_installed", null);
							part.set("installed_by", null);
						} else {
							part.set("assetid", rs.getString("asset_installed"));
							part.set("asset_serial_number", rs.getString("asset_serial_number"));
							part.set("asset_model", rs.getString("asset_model"));
							part.set("asset_manufacturer", rs.getString("asset_manufacturer"));
							part.set("asset_rack_location", rs.getString("asset_rack_location"));
							part.set("asset_sku", rs.getString("sku_installed"));
							part.set("ticket", rs.getString("snow_ticket"));
							String idate = null;
							if (rs.getTimestamp("date_installed") != null) {
								idate = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date(rs.getTimestamp("date_installed").getTime()));
							}
							part.set("date_installed", idate);
							part.set("installed_by", rs.getString("installed_by"));
							if (StringUtils.equals(rs.getString("enabled"), "1")) {
								current = "yes";
							} else if (StringUtils.equals(rs.getString("enabled"), "0")) {
								current = "no";
							}
						}
						part.set("current", current);
						results.add(part);
					}
				}
				return results;
			}, findSql, params.toArray());
			if (queried != null) {
				partsResult = queried;
			}
		} catch(Exception e) {
			LOG.ERROR(InventoryManagementDao.class, e, "Failure querying parts: "+e.getMessage());
			//throw e;
		}
		
		return partsResult;
	}

	private static void appendWhere(StringBuilder where, String condition) {
		if (StringUtils.isBlank(condition)) {
			return;
		}
		if (where.length() > 0) {
			where.append(" and ");
		}
		where.append(condition);
	}

	private static void appendMultiLike(StringBuilder where, List<String> params, String column, String raw) {
		if (StringUtils.isBlank(column) || StringUtils.isBlank(raw)) {
			return;
		}
		List<String> values = splitMultiValues(raw);
		if (values.isEmpty()) {
			return;
		}
		StringBuilder clause = new StringBuilder();
		clause.append("(");
		for (int i = 0; i < values.size(); i++) {
			if (i > 0) {
				clause.append(" or ");
			}
			clause.append(column).append(" like ?");
			params.add(toLikePattern(values.get(i)));
		}
		clause.append(")");
		appendWhere(where, clause.toString());
	}

	private static List<String> splitMultiValues(String raw) {
		if (raw == null) {
			return new ArrayList<String>();
		}
		String normalized = raw.replace('\n', ' ').replace('\r', ' ').trim();
		if (normalized.isEmpty()) {
			return new ArrayList<String>();
		}
		String[] parts = normalized.split("[\\s,]+"
		);
		List<String> values = new ArrayList<String>();
		for (String part : parts) {
			if (StringUtils.isNotBlank(part)) {
				values.add(part.trim());
			}
		}
		return values;
	}

	private static String toLikePattern(String value) {
		if (value == null) {
			return "%";
		}
		String v = value.trim().replace('*', '%');
		if (v.isEmpty()) {
			return "%";
		}
		if (v.contains("%") || v.contains("_")) {
			return v;
		}
		return "%" + v + "%";
	}

	private static String getEntityValue(Entity entity, String key) {
		return entity == null ? null : entity.get(key);
	}

	private static boolean queryExists(String sql, Object... params) {
		Boolean exists = DBAccess.query(rs -> rs.next(), sql, params);
		return Boolean.TRUE.equals(exists);
	}

	private static String queryForString(String sql, String column, Object... params) {
		return DBAccess.query(rs -> rs.next() ? rs.getString(column) : null, sql, params);
	}

	public static List<Entity> assetCustomReport(HashSet<String> criteria, String filter) throws Exception {
		List<Entity> partsResult = new ArrayList<Entity>();
		String isubtypes = null;
		//append common filters to where clause
		StringBuilder where = new StringBuilder("p.status='available'");
		List<String> params = new ArrayList<String>();
		
		Map<String, String> map = StringUtils.isBlank(filter) ? new java.util.HashMap<String, String>() : EntityResult.splitToMap(filter);
		if (map.containsKey("category")) {
			appendWhere(where, "p.category=?");
			params.add(map.get("category"));
		}		
		if (map.containsKey("itype")) {
			appendWhere(where, "p.inventory_type=?");
			params.add(map.get("itype"));
		}
		if (map.containsKey("subtype")) {
			isubtypes = map.get("subtype");
		}
		if (map.containsKey("partnumber")) {
			appendWhere(where, "p.part_number=?");
			params.add(map.get("partnumber"));
		}
		if (map.containsKey("vpn")) {
			appendWhere(where, "v.vendor_part_number=?");
			params.add(map.get("vpn"));
		}
		appendMultiLike(where, params, "p.location", map.get("location"));
		appendMultiLike(where, params, "p.description", map.get("description"));
		
		String findSql = "select p.*, v.vendor, v.vendor_part_number, v.partFRU, v.partSKU, s.sku "
				+ "from reparo_inventory_mgmt_parts p LEFT JOIN reparo_inventory_mgmt_vendor_manufacturer_mapping  v" 
				+ " on p.part_number = v.manufacturer_part_number LEFT JOIN reparo_inventory_mgmt_sku_part_mapping s"
				+ " on p.part_number=s.part_number where " + where;
		final String assetReportSubtypes = isubtypes;

		try {
			List<Entity> queried = DBAccess.query(rs -> {
				List<Entity> results = new ArrayList<Entity>();
				String localIsubtypes = assetReportSubtypes;
				while(rs.next()){
					String subtype = rs.getString("inventory_subtype");
					String[] subtypes = subtype.split("[\\s;]+");
					List<String> stlist = Arrays.asList(subtypes);
					boolean match = false;
					for (String st : criteria) {
						for (String s : stlist) {
							if (StringUtils.equalsIgnoreCase(s, st)) {
								match = true;
								break;
							}
						}
						if (match) {
							break;
						}
					}
					if (match) {
						boolean add = false;
						if (StringUtils.isNotBlank(localIsubtypes)) {
							if (localIsubtypes.contains("\n")) {
								localIsubtypes = localIsubtypes.replaceAll("\n", ",");
							}
							String[] fstlist = localIsubtypes.split("[\\s,]+");
							boolean smatch = false;
							for (String st : fstlist) {
								for (String s : stlist) {
									if (StringUtils.equalsIgnoreCase(s, st)) {
										match = true;
										break;
									}
								}
								if (match) {
									break;
								}
							}
							if (smatch) {
								add = true;
							} else {
								continue;
							}
						} else {
							add = true;
						}
						if (add) {
							Entity part = new Entity(Entity.REPORTS_SERVICE, "dbrecord", rs.getString("id"));
							part.set("part_id", rs.getString("id"));
							part.set("manufacturer_part_number", rs.getString("part_number"));
							part.set("part_serial_number", rs.getString("serial_number"));
							part.set("category", rs.getString("category"));
							part.set("part_vendor", rs.getString("vendor"));
							part.set("vendor_part_number", rs.getString("vendor_part_number"));
							part.set("partfru", rs.getString("partFRU"));
							part.set("partsku", rs.getString("partSKU"));
							part.set("part_manufacturer", rs.getString("manufacturer"));
							part.set("component_units", rs.getString("component_units"));
							part.set("description", rs.getString("description"));
							part.set("location", rs.getString("location"));
							part.set("lot_number", rs.getString("lot_number"));
							part.set("dcSite", rs.getString("dc_site"));
							part.set("lockercage", rs.getString("locker_cage"));
							part.set("rackshelf", rs.getString("rack_shelf"));
							String sdate = null;
							if (rs.getTimestamp("ship_date") != null) {
								sdate = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date(rs.getTimestamp("ship_date").getTime()));
							}
							part.set("shipdate", sdate);
							part.set("ordernumber", rs.getString("order_number"));
							part.set("trackingnumber", rs.getString("tracking_number"));
							part.set("inventory_type", rs.getString("inventory_type"));
							part.set("inventory_subtype", subtype);
							part.set("suitablesku", rs.getString("sku"));
							part.set("date_added", new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date(rs.getTimestamp("date_added").getTime())));
							part.set("added_by", rs.getString("added_by"));
							part.set("status", rs.getString("status"));
							results.add(part);
						}
					}
				}
				return results;
			}, findSql, params.toArray());
			if (queried != null) {
				partsResult = queried;
			}
		} catch(Exception e) {
			LOG.ERROR(InventoryManagementDao.class, e, "Failure querying parts: "+e.getMessage());
			//throw e;
		}
		
		return partsResult;
	}
	
	public static int getCount(String status, String reused) throws Exception {
		Integer count = 0;
		try {
			if (StringUtils.equalsIgnoreCase(status, "installed")) {
				if (StringUtils.equalsIgnoreCase(reused, "no")) {
					count = DBAccess.query(rs -> rs.next() ? rs.getInt(1) : 0,
							"select count(*) from reparo_inventory_mgmt_parts p left join reparo_inventory_mgmt_parts_installed i on p.serial_number=i.part_serial_number where p.status=? and i.enabled=?",
							status,
							"1");
				} else if (StringUtils.equalsIgnoreCase(reused, "yes")) {
					 count = DBAccess.query(rs -> rs.next() ? rs.getInt(1) : 0,
							"select count(*) from reparo_inventory_mgmt_parts p left join reparo_inventory_mgmt_parts_installed i on p.serial_number=i.part_serial_number where p.status in (?,?) and i.enabled is not null",
							status,
							"available");
				}
			} else {
				 count = DBAccess.query(rs -> rs.next() ? rs.getInt(1) : 0,
						"select count(*) from reparo_inventory_mgmt_parts where status=?",
						status);
			}
		} catch(Exception e) {
			LOG.ERROR(InventoryManagementDao.class, e, "Failure querying number of parts: "+e.getMessage());
			//throw e;
		}
        return count == null ? 0 : count;
	}
	
	public static void clearPartsTable() throws Exception {
		String deleteSql="delete from reparo_inventory_mgmt_parts";
		
		try {
			int rowsUpdated = DBAccess.update(deleteSql);
            if (rowsUpdated <= 0) {
                throw new Exception("No rows deleted for clear part");
            }
		} catch(Exception e) {
			LOG.ERROR(InventoryManagementDao.class, e, "Failure deleting data from parts table, details: " + e.getMessage());
			//throw e;
		}
	}
	
	public static void clearInstalledPartsTable() throws Exception {
		String deleteSql="delete from reparo_inventory_mgmt_parts_installed";
		
		try {
			int rowsUpdated = DBAccess.update(deleteSql);
            if (rowsUpdated <= 0) {
                throw new Exception("No rows deleted for clear installed part");
            }
		} catch(Exception e) {
			LOG.ERROR(InventoryManagementDao.class, e, "Failure deleting data from installed parts table, details: " + e.getMessage());
			//throw e;
		}
	}
	
	public static void clearVendorManufacturerMappingTable() throws Exception {
		String deleteSql="delete from reparo_inventory_mgmt_vendor_manufacturer_mapping";
		
		try {
			int rowsUpdated = DBAccess.update(deleteSql);
            if (rowsUpdated <= 0) {
                throw new Exception("No rows deleted for clear vendor manufacturer mapping");
            }
		} catch(Exception e) {
			LOG.ERROR(InventoryManagementDao.class, e, "Failure deleting data from vendor-manufacturer parts mapping table, details: " + e.getMessage());
			//throw e;
		}
	}
	
	public static void clearPartSkuMappingTable() throws Exception {
		String deleteSql="delete from reparo_inventory_mgmt_sku_part_mapping";
		
		try {
			int rowsUpdated = DBAccess.update(deleteSql);
            if (rowsUpdated <= 0) {
                throw new Exception("No rows deleted for clear part sku mapping");
            }
		} catch(Exception e) {
			LOG.ERROR(InventoryManagementDao.class, e, "Failure deleting data from part-sku mapping table, details: " + e.getMessage());
			//throw e;
		}
	}
	
	public static int getPartCount(String partNumber, String region) throws Exception {
		LOG.INFO(InventoryManagementDao.class, "Fetching the current count for :" + partNumber + "/" + region);
		String location = "";
		Integer count = 0;
		if (StringUtils.equalsIgnoreCase(region, "LVS") || StringUtils.equalsIgnoreCase(region, "SLC")) {
			location = "location like '"+region+"%'";
		} else if (StringUtils.equalsIgnoreCase(region, "RNO")) {
			location = "location like '"+region+"%' or location like 'MCC%'";
		}
		String findSql="select count(*) from reparo_inventory_mgmt_parts where part_number=? and status in (?,?) and " + location;
		try {
			count = DBAccess.query(rs -> rs.next() ? rs.getInt(1) : 0,
					findSql,
					partNumber,
					"available",
					"pending");
		} catch(Exception e) {
			LOG.ERROR(InventoryManagementDao.class, e, "Failure querying part count from DB: "+e.getMessage());
			throw e;
		}
		return count == null ? 0 : count;
	}
	
	public static List<Entity> getAllParts() throws Exception {
		String findSql="select * from reparo_inventory_mgmt_parts";
		try {
			List<Entity> pList = DBAccess.query(rs -> {
				List<Entity> results = new ArrayList<Entity>();
				while (rs.next()) {
					Entity part = new Entity(Entity.INVENTORY_SERVICE, "dbrecord", rs.getString("serial_number"));
					part.set("serialNumber", rs.getString("serial_number"));
					part.set("partNumber", rs.getString("part_number"));
					part.set("description", rs.getString("description"));
					part.set("location", rs.getString("location"));
					part.set("status", rs.getString("status"));
					results.add(part);
				}
				return results;
			}, findSql);
			return pList;
			
		} catch(Exception e) {
			LOG.ERROR(InventoryManagementDao.class, e, "Failure querying parts from DB: "+e.getMessage());
			throw e;
		}
	}

	public static List<String> getPartsDocsForProntoIndex() throws Exception {
		String findSql = "select * from reparo_inventory_mgmt_parts";
		SimpleDateFormat formatter = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
		List<String> docs = new ArrayList<String>();

		try {
			docs = DBAccess.query(rs -> {
				List<String> results = new ArrayList<String>();
				while (rs.next()) {
					JSONObject doc = new JSONObject();
					doc.put("id", rs.getInt("id"));
					doc.put("part_number", rs.getString("part_number"));
					doc.put("serial_number", rs.getString("serial_number"));
					doc.put("lot_number", rs.getString("lot_number"));
					doc.put("category", rs.getString("category"));
					doc.put("component_units", rs.getString("component_units"));
					doc.put("manufacturer", rs.getString("manufacturer"));
					doc.put("description", rs.getString("description"));
					doc.put("status", rs.getString("status"));
					doc.put("location", rs.getString("location"));
					doc.put("added_by", rs.getString("added_by"));
					doc.put("purpose", rs.getString("purpose"));
					doc.put("comment", rs.getString("comment"));
					doc.put("order_number", rs.getString("order_number"));
					doc.put("dc_site", rs.getString("dc_site"));
					doc.put("locker_cage", rs.getString("locker_cage"));
					doc.put("rack_shelf", rs.getString("rack_shelf"));
					doc.put("tracking_number", rs.getString("tracking_number"));
					doc.put("inventory_type", rs.getString("inventory_type"));
					doc.put("inventory_subtype", rs.getString("inventory_subtype"));

					if (rs.getTimestamp("date_added") != null) {
						doc.put("date_added", formatter.format(new Date(rs.getTimestamp("date_added").getTime())));
					}
					if (rs.getTimestamp("ship_date") != null) {
						doc.put("ship_date", formatter.format(new Date(rs.getTimestamp("ship_date").getTime())));
					}

					String serial = rs.getString("serial_number");
					if (StringUtils.isNotBlank(serial)) {
						doc.put("_id", serial);
					} else {
						doc.put("_id", String.valueOf(rs.getInt("id")));
					}
					results.add(doc.toString());
				}
				return results;
			}, findSql);
		} catch (Exception e) {
			LOG.ERROR(InventoryManagementDao.class, e, "Failure querying parts docs for pronto index: " + e.getMessage());
			throw e;
		}
		return docs;
	}

	public static List<String> getInstalledDocsForProntoIndex() throws Exception {
		String findSql = "select * from reparo_inventory_mgmt_parts_installed";
		SimpleDateFormat formatter = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
		List<String> docs = new ArrayList<String>();

		try {
			docs = DBAccess.query(rs -> {
				List<String> results = new ArrayList<String>();
				while (rs.next()) {
					JSONObject doc = new JSONObject();
					doc.put("id", rs.getInt("id"));
					doc.put("part_serial_number", rs.getString("part_serial_number"));
					doc.put("installed_by", rs.getString("installed_by"));
					doc.put("modified_by", rs.getString("modified_by"));
					doc.put("asset_installed", rs.getString("asset_installed"));
					doc.put("asset_serial_number", rs.getString("asset_serial_number"));
					doc.put("asset_model", rs.getString("asset_model"));
					doc.put("asset_manufacturer", rs.getString("asset_manufacturer"));
					doc.put("asset_rack_location", rs.getString("asset_rack_location"));
					doc.put("sku_installed", rs.getString("sku_installed"));
					doc.put("snow_ticket", rs.getString("snow_ticket"));
					doc.put("enabled", rs.getObject("enabled"));

					if (rs.getTimestamp("date_installed") != null) {
						doc.put("date_installed", formatter.format(new Date(rs.getTimestamp("date_installed").getTime())));
					}

					doc.put("_id", String.valueOf(rs.getInt("id")));
					results.add(doc.toString());
				}
				return results;
			}, findSql);
		} catch (Exception e) {
			LOG.ERROR(InventoryManagementDao.class, e, "Failure querying installed parts docs for pronto index: " + e.getMessage());
			throw e;
		}
		return docs;
	}
	
	public static List<Entity> getPartThresholds(String region) throws Exception {
		String where = "";
		if (StringUtils.isNotBlank(region)) {
			where = " where region='" + region + "'";
		}
		String findSql="select * from reparo_inventory_mgmt_part_stock" + where;
		try {
			List<Entity> pList = DBAccess.query(rs -> {
				List<Entity> results = new ArrayList<Entity>();
				while (rs.next()) {
					Entity part = new Entity(Entity.INVENTORY_SERVICE, "dbrecord", rs.getString("manufacturer_part_number"));
					part.set("partNumber", rs.getString("manufacturer_part_number"));
					part.set("region", rs.getString("region"));
					part.set("manufacturer", rs.getString("manufacturer"));
					part.set("description", rs.getString("description"));
					part.set("wiri", rs.getString("wiri"));
					part.set("wisb", rs.getString("wisb"));
					part.set("threshold", rs.getString("threshold"));
					try {
						if(Integer.parseInt(rs.getString("wisb_predicted"))==0 && Integer.parseInt(rs.getString("threshold"))> Integer.parseInt(rs.getString("wisb_predicted"))) {
							part.set("threshold_predicted", "1");
						}else {
							part.set("threshold_predicted", rs.getString("wisb_predicted"));
						}
					}catch(Exception e) {
						if(rs.getString("wisb_predicted")==null || StringUtils.equalsIgnoreCase(rs.getString("wisb_predicted"),"null")) {
							part.set("threshold_predicted", "0");
						}else {
							part.set("threshold_predicted", rs.getString("wisb_predicted"));
						}
					}
					part.set("alertStatus", rs.getString("alerting_status"));
					part.set("reason", rs.getString("reason"));
					String ndate = null;
					if (rs.getTimestamp("date_notified") != null) {
						ndate = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date(rs.getTimestamp("date_notified").getTime()));
					}
					part.set("date_notified", ndate);
					String mdate = null;
					if (rs.getTimestamp("date_modified") != null) {
						mdate = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date(rs.getTimestamp("date_modified").getTime()));
					}
					part.set("date_modified", mdate);
					part.set("user", rs.getString("modified_by"));
					results.add(part);
				}
				return results;
			}, findSql);
			return pList;
			
		} catch(Exception e) {
			LOG.ERROR(InventoryManagementDao.class, e, "Failure querying part thresholds from DB: "+e.getMessage());
			throw e;
		}
	}
	
	public static Entity getPartAlertData(String partNumber, String region) throws Exception {
		String findSql="select * from reparo_inventory_mgmt_part_stock where manufacturer_part_number=? and region=?";
		try {
			Entity part = DBAccess.query(rs -> {
				Entity result = null;
				while (rs.next()) {
					result = new Entity(Entity.INVENTORY_SERVICE, "dbrecord", rs.getString("manufacturer_part_number"));
					result.set("partNumber", rs.getString("manufacturer_part_number"));
					result.set("region", rs.getString("region"));
					result.set("manufacturer", rs.getString("manufacturer"));
					result.set("description", rs.getString("description"));
					result.set("wiri", rs.getString("wiri"));
					result.set("wisb", rs.getString("wisb"));
					result.set("threshold", rs.getString("threshold"));
					result.set("alertStatus", rs.getString("alerting_status"));
					result.set("reason", rs.getString("reason"));
				}
				return result;
			}, findSql, partNumber, region);
			return part;
			
		} catch(Exception e) {
			LOG.ERROR(InventoryManagementDao.class, e, "Failure querying part alert data from DB: "+e.getMessage());
			throw e;
		}
	}
	
	public static boolean existsInStockAlertTable(String partNumber, String region) throws Exception {
		String findSql="select * from reparo_inventory_mgmt_part_stock where manufacturer_part_number=? and region=?";
		try {
			return queryExists(findSql, partNumber, region);
		} catch(Exception e) {
			LOG.ERROR(InventoryManagementDao.class, e, "Failure querying part from stock table: "+e.getMessage());
			//throw e;
		}
		return false;
	}
	
	public static void insertStockAlertTable(String partNumber, String region, String manufacturer, String description, String wiri, String wisb, String threshold, 
			String alertStatus, String reason, String user) throws Exception {
		String insertSql="insert into reparo_inventory_mgmt_part_stock(manufacturer_part_number,region,manufacturer,description,wiri,wisb,threshold,"
				+ "alerting_status,reason,date_modified,modified_by) values(?,?,?,?,?,?,?,?,?,?,?)";
		Calendar c = Calendar.getInstance();
		Date modifiedDate = c.getTime();
		
		try {
			int rowsUpdated = DBAccess.update(insertSql,
					partNumber,
					region,
					manufacturer,
					description,
					wiri,
					wisb,
					threshold,
					alertStatus,
					reason,
					new java.sql.Timestamp(modifiedDate.getTime()),
					user);
			if (rowsUpdated <= 0) {
				throw new Exception("No rows inserted for part threshold: " + partNumber);
			}
			
		} catch(Exception e) {
			LOG.ERROR(InventoryManagementDao.class, e, "Failure inserting part threshold: " + partNumber + e.getMessage());
			//throw e;
		}
	}
	
	public static void updateStockAlertTable(String partNumber, String region, String manufacturer, String description, String wiri, String wisb, String threshold, String alertStatus, 
			String reason, String user) throws Exception {
		Entity pmap = null;
		try {
			String findSql = "select * from reparo_inventory_mgmt_part_stock where manufacturer_part_number=? and region=?";
			pmap = DBAccess.query(rs -> {
				Entity result = null;
				while (rs.next()) {
					result = new Entity(Entity.REPORTS_SERVICE, "dbrecord", partNumber);
					result.set("manufacturer", rs.getString("manufacturer"));
					result.set("description", rs.getString("description"));
					result.set("wiri", rs.getString("wiri"));
					result.set("wisb", rs.getString("wisb"));
					result.set("threshold", rs.getString("threshold"));
					result.set("alertStatus", rs.getString("alerting_status"));
					result.set("reason", rs.getString("reason"));
					result.set("user", rs.getString("modified_by"));
					break;
				}
				return result;
			}, findSql, partNumber, region);
		} catch(Exception e) {
			LOG.ERROR(InventoryManagementDao.class, e, "Failure querying threshold info for part: "+ partNumber + ", details:" + e.getMessage());
			//throw e;
		}
		
		String updateSql="update reparo_inventory_mgmt_part_stock set manufacturer=?, description=?, wiri=?, wisb=?, threshold=?, alerting_status=?, reason=?, "
				+ "date_modified=?, modified_by=? where manufacturer_part_number=? and region=?";
		Calendar c = Calendar.getInstance();
		Date modifiedDate = c.getTime();
		
		try {
			int rowsUpdated = DBAccess.update(updateSql,
					StringUtils.isNotBlank(manufacturer) ? manufacturer : getEntityValue(pmap, "manufacturer"),
					StringUtils.isNotBlank(description) ? description : getEntityValue(pmap, "description"),
					StringUtils.isNotBlank(wiri) ? wiri : getEntityValue(pmap, "wiri"),
					StringUtils.isNotBlank(wisb) ? wisb : getEntityValue(pmap, "wisb"),
					StringUtils.isNotBlank(threshold) ? threshold : getEntityValue(pmap, "threshold"),
					StringUtils.isNotBlank(alertStatus) ? alertStatus : getEntityValue(pmap, "alertStatus"),
					reason,
					new java.sql.Timestamp(modifiedDate.getTime()),
					StringUtils.isNotBlank(user) ? user : getEntityValue(pmap, "user"),
					partNumber,
					region);
			if (rowsUpdated <= 0) {
				throw new Exception("No rows updated for stock alert: " + partNumber + "/" + region);
			}
			
		} catch(Exception e) {
			LOG.ERROR(InventoryManagementDao.class, e, "Failure updating vendor-manufacturer mapping for part: " + partNumber + e.getMessage());
			//throw e;
		}
	}
	
	public static void updateDateNotified(String partNumber, String region, Date modifiedDate) {
		String updateSql="update reparo_inventory_mgmt_part_stock set date_notified=? where manufacturer_part_number=? and region=?";
		
		try {
			int rowsUpdated = DBAccess.update(updateSql,
					new java.sql.Timestamp(modifiedDate.getTime()),
					partNumber,
					region);
            if (rowsUpdated <= 0) {
                throw new Exception("No rows updated for date notified: " + partNumber + "/" + region);
            }
		} catch(Exception e) {
			LOG.ERROR(InventoryManagementDao.class, e, "Failure updating date notified in DB: "+e.getMessage());
		}
	}


}
