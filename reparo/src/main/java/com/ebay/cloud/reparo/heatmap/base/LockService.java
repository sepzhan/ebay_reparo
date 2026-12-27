package com.ebay.cloud.reparo.heatmap.base;

import org.apache.commons.dbutils.ResultSetHandler;

import com.ebay.cloud.reparo.db.DBAccess;
import com.ebay.cloud.reparo.util.LOG;


public class LockService {
	private static final String LOCK_TABLE = "REPARO_CUSTOM_LOCKS";
	private LockService(){
		
	}
   static final class InstanceHolder{
		public static LockService instance = new LockService();
	}
	public static LockService getInstance(){
		return InstanceHolder.instance;
	}
	
	public boolean lockKey(String key){
		try {
			String sql = "insert into "+LOCK_TABLE+" (lockKey,lockValue) values ('"+key+"',"+0+")";
			int rowsUpdated = DBAccess.update(sql);
            if (rowsUpdated <= 0) {
                LOG.ERROR(this, "error lock key " + key);
                return false;
            }
            return true;
		} catch (Exception e) {
			LOG.ERROR(this, e,"error lock key "+key);
		}
		return false;
	}
	
	public void releaseKey(String key){
		try {
			String sql = "delete from "+LOCK_TABLE+" where lockKey='"+key+"'";
			int rowsUpdated = DBAccess.update(sql);
			if (rowsUpdated > 0) {
				LOG.INFO(this, "key "+key+" released");
			} else {
				LOG.ERROR(this, "error lock key "+key);
			}
		} catch (Exception e) {
			LOG.ERROR(this, e,"error lock key "+key);
		}
		
	}
	
	public void incrementKey(String key){
		try {
			String sql = "update "+LOCK_TABLE+" set lockValue=lockValue+1 "+" where lockKey='"+key+"'";
			int rowsUpdated = DBAccess.update(sql);
			if (rowsUpdated > 0) {
				LOG.INFO(this, "key "+key+" updated");
			} else {
				LOG.ERROR(this, "error increment key "+key);
			}
		} catch (Exception e) {
			LOG.ERROR(this, e,"error increment key "+key);
		}
	}
	
	public long getKeyValue(String key){
		long keyValue = 0L;
		try {
			String sql = "select lockValue from  "+LOCK_TABLE+" where lockKey='"+key+"'";
			Long queryResult = DBAccess.query(new ResultSetHandler<Long>() {
				@Override
				public Long handle(java.sql.ResultSet resultSet) throws java.sql.SQLException {
					long value = 0L;
					while (resultSet.next()) {
						value = resultSet.getLong("lockValue");
					}
					return value;
				}
			}, sql);
			if (queryResult != null) {
				keyValue = queryResult.longValue();
			}
		} catch (Exception e) {
			LOG.ERROR(this, e,"error get key "+key);
		}
		return keyValue;
	}
}
