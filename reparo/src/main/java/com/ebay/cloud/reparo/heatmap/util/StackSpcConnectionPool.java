package com.ebay.cloud.reparo.heatmap.util;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Stack;

import org.apache.commons.pool.KeyedPoolableObjectFactory;
import org.apache.commons.pool.impl.StackKeyedObjectPool;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.SSHManager;


public class StackSpcConnectionPool extends StackKeyedObjectPool {
	
	private HashMap<String, Integer> errorBorrowSpcConnection = new HashMap<>();
	
	public static int DEFAULT_IDLE_ERROR_THRESHOLD = PaasContext.getIntProperty("pool.default.error.instance.threshold", 10);
	
	 public StackSpcConnectionPool(KeyedPoolableObjectFactory factory,int max,int initial) {
		super(factory, max, initial);
	}
	
	@Override
	public synchronized Object borrowObject(Object key) throws Exception {
		String strKey = (String)key;
		int idleCount = getNumIdle(key);
		if(errorBorrowSpcConnection.containsKey(strKey)){
			int errorCount = errorBorrowSpcConnection.get(strKey);
			if(errorBorrowSpcConnection.get(strKey)  ==  DEFAULT_IDLE_ERROR_THRESHOLD){
				LOG.ERROR(this, String.format("current idle count for spc %s is %s  and error connection count  is %s ", strKey,idleCount,errorCount));
				LOG.ERROR(this, String.format("spc %s is not available, skip making ssh connection to avoid unecessary memory consume.", strKey));
				return null;
			}
		}
		Object connectionObject = null; 
		try {
			connectionObject =  super.borrowObject(strKey);
		} catch (Exception e) {
			LOG.ERROR(this, e, String.format("borrow ssh instance for spc %s error, error mgs is %s" , strKey,e.getMessage()));
		}
		if(null  == connectionObject){
			if(errorBorrowSpcConnection.containsKey(strKey)){
				errorBorrowSpcConnection.put(strKey,  errorBorrowSpcConnection.get(key)+1);
			}else{
				errorBorrowSpcConnection.put(strKey, 1);
			}
		}
		return connectionObject;
		
	}
	
	@Override
	public synchronized void clear(){
		Iterator it = _pools.keySet().iterator();
		while (it.hasNext()) {
			try {
				Object key = it.next();
				Stack stack = (Stack) (_pools.get(key));
				destroyStack(stack);
			} catch (Exception ignore) {
				LOG.ERROR(this, ignore, "clear spc connection pool error");
			}
		}
		super.clear();
	}

	private synchronized void destroyStack(Stack stack) {
        if(null == stack) {
            return;
        } else {
        	 Iterator it = stack.iterator();
             while(it.hasNext()) {
                 try {
                   Object connection =  it.next();
                   if(null != connection){
                	   if(connection instanceof SSHManager){
                    	   ((SSHManager)connection).disconnect();
                       }
                   }
                   connection = null;
                 } catch(Exception ignore) {
                 }
             }
        }
    }
}
