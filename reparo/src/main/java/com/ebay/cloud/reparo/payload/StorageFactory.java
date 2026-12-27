package com.ebay.cloud.reparo.payload;

import com.ebay.cloud.reparo.config.PaasContext;

public class StorageFactory {
	
	/**
	 * generate storage manager
	 * @return
	 */
	public static StorageManager createStorageManager(){
		String storage = PaasContext.getProperty("payload.persist.source", "db");
		if(storage.equals("db")){
			return new DBStorageManager();
		}else if(storage.equals("es")){
			return new ESStorageManager();
		}else{
			return new DBStorageManager();
		}
	}

}
