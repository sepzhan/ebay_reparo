package com.ebay.cloud.reparo.db;

import java.sql.ResultSet;
import java.text.SimpleDateFormat;

import com.ebay.cloud.reparo.api.data.Entity;
import net.sf.json.JSONObject;

public class EntityBuilder {
	public static Entity buildFromRS(String entityName, ResultSet rs,String[] keys,String idField) throws Exception{
		String idStr=rs.getObject(idField).toString();
		Entity e=new Entity(Entity.DISCOVERY_SERVICE,entityName,idStr);
		for (String key:keys){
			Object val=rs.getObject(key);
			if (val!=null){
				String strVal=null;
				if (val instanceof java.sql.Timestamp){
					strVal = new SimpleDateFormat("MM-dd-yyyy HH:mm:ss").format((java.sql.Timestamp)val);
				}else if (val instanceof java.sql.Date){
					strVal = new SimpleDateFormat("MM-dd-yyyy").format((java.sql.Date)val);
				}else{
					strVal=val.toString();
				}
				e.set(key.toLowerCase(), strVal);
			}
		}
		return e;
	}
	
	//need extend to handle more data type and embedded Json object
	public static Entity buildFromJSONObject(String entityName, JSONObject o,String[] keys,String idField) throws Exception{
		Object id=o.get(idField);
		if (id==null){
			return null;
		}
		Entity e=new Entity(Entity.DISCOVERY_SERVICE,entityName,id.toString());
		for (String key:keys){
			Object val=o.get(key);
			if (val!=null){
				String strVal=val.toString();
				e.set(key.toLowerCase(), strVal);
			}
		}
		return e;
	}

}
