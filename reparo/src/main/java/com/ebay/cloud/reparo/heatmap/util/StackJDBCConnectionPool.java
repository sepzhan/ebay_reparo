package com.ebay.cloud.reparo.heatmap.util;

import java.sql.Connection;
import java.util.Iterator;
import java.util.Stack;

import org.apache.commons.pool.KeyedPoolableObjectFactory;
import org.apache.commons.pool.impl.StackKeyedObjectPool;

import com.ebay.cloud.reparo.util.LOG;

public class StackJDBCConnectionPool  extends StackKeyedObjectPool {
	
	private static final Integer MAX = 5;
	private static final Integer INITIAL = 5;
	
	public StackJDBCConnectionPool(KeyedPoolableObjectFactory factory){
		super(factory,MAX,INITIAL);
	}
	
	@Override
	public synchronized Object borrowObject(Object key) throws Exception{
		String connectionKey = JdbcPoolManager.RAND_STR+RandomConnectionSeed.seedNum();
		LOG.DEBUG(this, "borrow connection with key "+connectionKey+" for cache "+key);
		return super.borrowObject(connectionKey);
	}
	
	
	public synchronized void clear(){
		Iterator it = _pools.keySet().iterator();
		while (it.hasNext()) {
			try {
				Object key = it.next();
				Stack stack = (Stack) (_pools.get(key));
				destroyStack(stack);
			} catch (Exception ignore) {
				LOG.ERROR(this, ignore, "clear sql connection pool error");
			}
		}
		super.clear();
	}
	
	
	private synchronized void destroyStack(Stack stack){
        if(null == stack) {
            return;
        } else {
        	 Iterator it = stack.iterator();
             while(it.hasNext()) {
                 try {
                   Object connection =  it.next();
                   if(null != connection){
                	   if(connection instanceof Connection){
                    	   ((Connection)connection).close();
                       }
                   }
                   connection = null;
                 } catch(Exception ignore) {
                 }
             }
        }
    
	}
	
}
