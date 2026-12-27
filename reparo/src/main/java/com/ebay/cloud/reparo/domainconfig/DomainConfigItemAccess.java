package com.ebay.cloud.reparo.domainconfig;

import java.util.ArrayList;
import java.util.List;

import org.apache.commons.lang.StringEscapeUtils;
import org.apache.commons.lang3.StringUtils;

import com.ebay.cloud.reparo.db.DBAccess;
import com.ebay.cloud.reparo.util.LOG;

public class DomainConfigItemAccess {
	public static final int ITEM_KEY_LENGTH = 100;
	public static final int ITEM_DOMAIN_NAME_LENGTH = 100;
	public static final int ITEM_VALUE_LENGTH = 200;
	
	private static void check(DomainConfigItem item) {
		if(item == null) {
			throw new IllegalArgumentException("Domain config item is not provided");
		}
		
		if(item.getConfigKey() == null || item.getConfigKey().length() > ITEM_KEY_LENGTH) {
			throw new IllegalDataLengthException("Domain config item key length is illegal");
		}
		
		if(item.getDomainName() == null || item.getDomainName().length() > ITEM_DOMAIN_NAME_LENGTH) {
			throw new IllegalDataLengthException("Domain config item domain name length is illegal");
		}
		
		if(item.getConfigValue() == null || item.getConfigValue().length() > ITEM_VALUE_LENGTH) {
			throw new IllegalDataLengthException("Domain config item value length is illegal");
		}
	}
	
	public static boolean insert(DomainConfigItem item) {
		check(item);
		
		StringBuilder sql = new StringBuilder();
		sql.append("INSERT INTO REPARO_CONFIG_ITEMS (ConfigKey, DomainName, ConfigValue) ");
		sql.append("VALUES (");
		sql.append("'").append(StringEscapeUtils.escapeSql(item.getConfigKey())).append("',");
		sql.append("'").append(StringEscapeUtils.escapeSql(item.getDomainName())).append("',");
		sql.append("'").append(StringEscapeUtils.escapeSql(item.getConfigValue())).append("')");
		
		LOG.DEBUG(DomainConfigItemAccess.class, "Insert domain config item : " + item);
		
		return DBAccess.update(sql.toString()) > 0;
	}
	
	public static boolean update(DomainConfigItem item) {
		check(item);
		
		StringBuilder sql = new StringBuilder();
		sql.append("UPDATE REPARO_CONFIG_ITEMS SET ConfigValue = '").append(StringEscapeUtils.escapeSql(item.getConfigValue()))
			.append("' WHERE ConfigKey = '").append(StringEscapeUtils.escapeSql(item.getConfigKey())).append("' AND DomainName = '")
			.append(StringEscapeUtils.escapeSql(item.getDomainName())).append("'");
		
		LOG.DEBUG(DomainConfigItemAccess.class, "Update domain config item : " + item);
		
		return DBAccess.update(sql.toString()) > 0;
	}
	
	public static List<DomainConfigItem> query(String sql) {
		List<DomainConfigItem> items = DBAccess.query(DomainConfigItem.class, sql);
		LOG.DEBUG(DomainConfigItemAccess.class, "Loaded [" + items.size() + "] domain config items from sql [" + sql + "]");
		return items;
	}
	
	public static List<DomainConfigItem> queryByDomainName(String domainName) {
		if(StringUtils.isBlank(domainName)) {
			return new ArrayList<DomainConfigItem>();
		}
		
		StringBuilder sql = new StringBuilder();
		sql.append("SELECT * FROM REPARO_CONFIG_ITEMS WHERE DomainName = '").append(StringEscapeUtils.escapeSql(domainName)).append("'");
		
		return query(sql.toString());
	}
	
	public static boolean delete(String domainName, String key) {
		if(StringUtils.isBlank(key) || StringUtils.isBlank(domainName)) {
			return false;
		}
		
		StringBuilder sql = new StringBuilder();
		sql.append("DELETE FROM REPARO_CONFIG_ITEMS WHERE ConfigKey = '").append(StringEscapeUtils.escapeSql(key)).append("' AND DomainName = '")
			.append(StringEscapeUtils.escapeSql(domainName)).append("'");
		
		LOG.DEBUG(DomainConfigItemAccess.class, "Delete domain config item (" + domainName + "," + key + ")");
		
		return DBAccess.update(sql.toString()) > 0;
	}
}
