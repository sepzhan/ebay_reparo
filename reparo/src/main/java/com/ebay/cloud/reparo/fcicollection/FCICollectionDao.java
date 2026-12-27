package com.ebay.cloud.reparo.fcicollection;

import java.util.Calendar;
import java.util.Date;

import com.ebay.cloud.reparo.db.DBAccess;
import com.ebay.cloud.reparo.util.LOG;

public class FCICollectionDao {
	
	public void insertData(String category, int count) throws Exception {
		String insertSql="insert into reparo_fci_statistics(category,count,date_created) values(?,?,?)";
		Calendar c = Calendar.getInstance();
		Date modifiedDate = c.getTime();
		
		try {
			int rowsUpdated = DBAccess.update(insertSql,
					category,
					count,
					new java.sql.Timestamp(modifiedDate.getTime()));
			if (rowsUpdated <= 0) {
				throw new Exception("No rows inserted for FCI category: " + category);
			}
		} catch(Exception e) {
			LOG.ERROR(FCICollectionDao.class, e, "Failure inserting FCI category: " + category + e.getMessage());
			//throw e;
		}
	}
	
}
