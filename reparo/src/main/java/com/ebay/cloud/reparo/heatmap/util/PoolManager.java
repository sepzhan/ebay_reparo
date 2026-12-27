package com.ebay.cloud.reparo.heatmap.util;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.sql.Connection;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.apache.commons.pool.BaseKeyedPoolableObjectFactory;
import org.apache.commons.pool.impl.StackKeyedObjectPool;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.SSHManager;

/**
 * create pool manager for different type,ie,ssh,connection
 * @author lege
 *
 */
public abstract class PoolManager<T> {

	protected StackKeyedObjectPool pool;
	
	private static int DEFAULT_GROUPSIZE = 5;
	private static String GROUP_PREFIX = "group_";
	protected List<String> keys ;
	protected int perInstances; 
	
	
	
	public void lazyStartPool(final Integer perInstances,final Integer maxInstance,Class<T> poolType){
		LOG.DEBUG(this, "lazy initial pool");
		if(poolType.equals(SSHManager.class)){
			int limitInstance = perInstances + 1;
			pool =  new StackSpcConnectionPool(makePoolFactory(), limitInstance, maxInstance);
		}else if (poolType.equals(Connection.class)){
			pool =  new StackJDBCConnectionPool(makePoolFactory());
		}
	}
	
	public int idleInstance(String key){
		return pool.getNumIdle(key);
	}
	
	
	public void startPool(final List<String> keys ,final Integer perInstances,final Integer maxInstance,Class<T> poolType){
		if (null == keys || keys.isEmpty())
			return;
		this.keys = keys;
		this.perInstances = perInstances;
		long start = System.currentTimeMillis();
		int limitInstance = perInstances + 1;
		if(poolType.equals(SSHManager.class)){
			pool =  new StackSpcConnectionPool(makePoolFactory(), limitInstance, maxInstance);
		}else if (poolType.equals(Connection.class)){
			pool =  new StackJDBCConnectionPool(makePoolFactory());
		}
		
		ExecutorService eService = PaasContext.newFixedThreadPool(10, 3000);
		List<Future<String>> futures = new ArrayList<>();
		for (final String key :this.keys) {
			
			futures.add(eService.submit(new Callable<String>() {

				@Override
				public String call() throws Exception {
					if(needGroup()){
						Map<String,Integer> groups = splitGroupsOfEachKey(key, perInstances);
						ExecutorService groupService = PaasContext.newBlockingThreadPool(groups.size(), 3000);
						List<Future<Void>> gFutures = new ArrayList<>();
						for(final Map.Entry<String, Integer> entry : groups.entrySet()){
							gFutures.add(groupService.submit(new Callable<Void>() {

								@Override
								public Void call() throws Exception {
									int size = entry.getValue();
									for(int i = 0; i< size;i++){
										try {
											pool.addObject(key);
										} catch (Exception e) {
											LOG.ERROR(this, "add  instance error for key "+key+"," + e.getMessage());
										}
									}
									return null;
								}
							}));
						}
						try {
							groupService.shutdown();
							for(int i = 0 ;i< gFutures.size() ;i++){
								try {
									gFutures.get(i).get(8, TimeUnit.MINUTES);
								} catch (Exception e) {
									gFutures.get(i).cancel(true);
								}
							}
						} catch (Exception e) {
							
						}finally {
							groupService.shutdownNow();
						}
					}else{
						for (int j = 0; j < perInstances; j++) {
							try {
								pool.addObject(key);
							} catch (Exception e) {
								LOG.ERROR(this, "add  instance error for key "+key+"," + e.getMessage());
							}
						}
					}
					return key;
				}
			}));
		}
		try {
			eService.shutdown();
			for (Future<String> f : futures) {
				try {
					f.get(15, TimeUnit.MINUTES);
				} catch (Exception e) {
					LOG.ERROR(this, "create pool error for individual key ," + e.getMessage());
					f.cancel(true);
				}
			}

		} catch (Exception e) {
			LOG.ERROR(this, "exception happens when create instance pool " + e.getMessage());
		} finally {
			eService.shutdownNow();
		}
		LOG.INFO(this, "take " + (System.currentTimeMillis() - start) / 1000 + " seconds to initial pool"
				+ ",idle instance is " + pool.getNumIdle());
		
	}
	public T borrowInstance(final String key){
		if (null == pool)
			return null;
		Object instance = null;
		try {
			instance = pool.borrowObject(key);
		} catch (Exception e) {
			StringWriter sw = new StringWriter();
			PrintWriter pw = new PrintWriter(sw);
			StringBuffer tmp = sw.getBuffer();
			tmp.append('\n');
			e.printStackTrace(pw);
			LOG.ERROR(this, "borrow instance error from key " + key + ",exception is " + e.getClass().getName()
					+ ",error msg :" + tmp.toString());
		}
		
		return (T)instance;
	}
	
	public void returnInstance(String key,T instance){
		if(null != pool){
			try {
				LOG.DEBUG(this, "return instance for "+key);
				this.pool.returnObject(key, instance);
			} catch (Exception e) {
				LOG.ERROR(this, "return instance error,"+e.getMessage());
			}
		}
	}
	
	public void clear(){
		if(null != pool){
			try {
				pool.clear();
			}catch (Exception e) {
				LOG.ERROR(this, "clear pool instance error "+e.getMessage());
			}
		}
	}
	
	
	
	private Map<String, Integer> splitGroupsOfEachKey(String key,int perInstances){
		Map<String,Integer> groups = new HashMap<>();
		for(int index = 0; index < perInstances ;index++){
			String group = GROUP_PREFIX+ index % DEFAULT_GROUPSIZE;
			int size = 1;
			if(groups.containsKey(group)){
				size = groups.get(group) + 1;
			}
			groups.put(group, size);
			
		}
		LOG.DEBUG(this, "split group of key "+key+", group size :"+groups.size());
		return groups;
		
	}
	public abstract BaseKeyedPoolableObjectFactory makePoolFactory();
	public abstract boolean needGroup();
	public abstract boolean isHealthPool();
	
	
	
}
