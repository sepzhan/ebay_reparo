package com.ebay.cloud.reparo.heatmap.util;

import java.sql.Connection;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

import org.apache.commons.pool.BaseKeyedPoolableObjectFactory;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.DBManager;
import com.ebay.cloud.reparo.util.LOG;


public class JdbcPoolManager extends PoolManager<Connection> {

	
	private JdbcPoolManager(){
		
	}
	private static JdbcPoolManager instance = new JdbcPoolManager();
	
	public static JdbcPoolManager getInstance(){
		return instance;
	}
	
	private ConcurrentHashMap<String, Connection> internalConnectionPool = new ConcurrentHashMap<>();
	public static final String RAND_STR = "connection_";
	
	public static List<String> CONNECTION_KEYS = Arrays.asList(RAND_STR+"0",RAND_STR+"1",RAND_STR+"2",RAND_STR+"3",RAND_STR+"4");
	public static int  PER_INSTANCE = PaasContext.getIntProperty("heatmap.jdbc.pool.default.instances", 1);
	
	@Override
	public BaseKeyedPoolableObjectFactory makePoolFactory() {
		return new ConnectionFactory();
	}

	@Override
	public boolean needGroup() {
		return false;
	}

	@Override
	public boolean isHealthPool() {
		return true;
	}
	
	private class ConnectionFactory extends BaseKeyedPoolableObjectFactory{

		@Override
		public Object makeObject(Object key) throws Exception {
			String randomKey = (String)key;
			if(!randomKey.startsWith(RAND_STR)) return null;
			if(!internalConnectionPool.containsKey(randomKey)){
				Connection connection = DBManager.getInstance().getConnection();
				internalConnectionPool.put(randomKey, connection);
				LOG.DEBUG(this, "created connection with key "+randomKey);
			}else{
				LOG.DEBUG(this, "already exists, directly return");
			}
			return internalConnectionPool.get(randomKey);
			
		}
		
	}

}
