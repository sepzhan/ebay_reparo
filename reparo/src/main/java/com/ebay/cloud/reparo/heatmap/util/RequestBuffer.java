package com.ebay.cloud.reparo.heatmap.util;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.ReentrantLock;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.mongo.data.DiskMetric;
import com.ebay.cloud.reparo.db.mongo.data.DiskMetricDAO;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.util.LOG;
import com.google.gson.JsonParser;



/**
 * Buffer HTTP requests to limit massive mysql/mongo Writing
 * @author lege
 *
 */
public class RequestBuffer {

	private static int BUFFER_LIMIT = PaasContext.getIntProperty("heatmap.hadoop.disk.request.buffer.size", 100);
	
	public static List<DiskMetric> BUFFER = new ArrayList<>(BUFFER_LIMIT + 10);
	
	private volatile static boolean isStarted = false;
	
	private static JsonParser jsonParser = new JsonParser();
	
	private static ReentrantLock bufLock = new ReentrantLock();
	
	private static Condition bufCondition = bufLock.newCondition();
	
	/**
	 * accept disk report request
	 * @param server
	 * @param payload
	 */
	public static void acceptRequest(String server,String payload){
		LOG.DEBUG(RequestBuffer.class, "add "+server);
		try {
			bufLock.lock();
			BUFFER.add(new DiskMetric(server, payload));
			if (BUFFER.size() == BUFFER_LIMIT) {
				// only one consumer
				bufCondition.signal();
			}
		} finally {
			bufLock.unlock();
		}
		
		
	}
	
	/***
	 * proceed disk report requests
	 */
	public static void proceedBufferRequests(){
		if(!isStarted){
			isStarted = true;
			new Thread(new Runnable() {
				@Override
				public void run() {
					while(true){
						try {
							bufLock.lock();
							if(BUFFER.size() < BUFFER_LIMIT){
								bufCondition.await();
							}
							accept(new ArrayList<>(BUFFER));
							BUFFER.clear();
						} catch (InterruptedException e) {
							LOG.ERROR(RequestBuffer.class,e, "error handling request buffer");
						} finally {
							bufLock.unlock();
						}
					}
				}
			}).start();
		}
	}
	
	
	
	private static void accept(final List<DiskMetric> subList){
		new Thread(new Runnable() {
			@Override
			public void run() {
				ArrayList<DiskMetric> metrics = new ArrayList<>();
				for(DiskMetric report : subList){
					String payload = report.getPayload();
					if(StringUtils.isBlank(payload)) continue;
					if(StringUtils.containsIgnoreCase(payload, "detect script is running")){
						continue;
					}
					
					try {
						jsonParser.parse(report.getPayload()).getAsJsonObject();
					} catch (Exception e) {
						LOG.ERROR(RequestBuffer.class,e, "invalid disk report \n"+payload);
						continue;
					}
					LOG.DEBUG(RequestBuffer.class, String.format("proceed report %s", report.getServerName()));
					String serverName = report.getServerName();
					EntityResult result = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(), "server:"+serverName, 1, false);
					if(null != result && result.getTotalNum() == 1){
						String assetid = result.getSingle().get("assetid");
						if(StringUtils.isNotBlank(assetid)){
							report.setAssetid(assetid);
							metrics.add(report);
						}
					}
				}
				DiskMetricDAO.instance().createDiskMetricRecords(metrics);
				
			}
		}).start();
		
	}
}



