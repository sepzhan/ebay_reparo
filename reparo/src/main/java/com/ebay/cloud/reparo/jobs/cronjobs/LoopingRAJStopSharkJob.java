package com.ebay.cloud.reparo.jobs.cronjobs;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.apache.commons.lang.StringUtils;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.cmscleanup.CMSCleanupDao;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.DBAccess;
import com.ebay.cloud.reparo.jobs.EmailNotify;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.payload.DBStorageManager;
import com.ebay.cloud.reparo.payload.Foreman;
import com.ebay.cloud.reparo.proctor.ProctorManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobException;
import com.ebay.cloud.reparo.scheduler.SchedulerJob;
import com.ebay.cloud.reparo.stackstash.ESAPIClient;
import com.ebay.cloud.reparo.util.DateUtil;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;

import net.sf.json.JSONArray;
import net.sf.json.JSONObject;

public class LoopingRAJStopSharkJob implements SchedulerJob {
	

	@Override
	public void execute(ExecutionContext ctx) throws JobException {
		
		LOG.INFO(this, "start cms cleanup ip check");
	    final long cleanupipcheckstart = (new Date()).getTime() / 1000;
		try {
			//List<Entity> myList = ProctorManager.getInstance().getEsObjects("Asset", "_REPARO_ADMIN");
			List<Entity> myList = new ArrayList<Entity>();
			try {
				List<String> addedIPList = CMSCleanupDao.getAllAdded();
				if(myList!=null && addedIPList!=null && addedIPList.size()>0) {
					for(String ip: addedIPList) {
						Entity ipObj = new Entity(Entity.ES_SERVICE, "asset", ip);
						ipObj.set("IP", ip);
						myList.add(ipObj);
					}
				}
			}catch(Exception ignore) {}
			
			
			if(null != myList && !myList.isEmpty()){
				HashSet<String> set = new HashSet<String>();
				List<Entity> dupList = new ArrayList<Entity>();
				for (Entity entity : myList) {
					String ip = entity.get("IP");
					if(!set.add(ip)) {
						dupList.add(entity);
					}
				}
				myList.removeAll(dupList);
			}
			
			
			
			LOG.INFO(this, "start to check cms cleanup ip for list size>>>"+myList.size());
			ExecutorService executor = PaasContext.newFixedThreadPool(100, 30000);
			List<Future<Void>> futures = new ArrayList<Future<Void>>();
			
			
			
			if(null != myList && !myList.isEmpty()){
				for(final Entity entity : myList){
					futures.add(executor.submit(new Callable<Void>() {
		                public Void call() throws Exception {
		                	String ip = entity.get("IP");
		                	entity.set("ping", NetworkUtil.ping(ip, 2)+"");
							return null;
		                }
					}));
				}
				
				executor.shutdown();
	            try {
	            	int timeout = 3;
	            	executor.awaitTermination(timeout, TimeUnit.HOURS);
	            } catch (Exception e) {
	            	LOG.ERROR(DBStorageManager.class, e, "cms cleanup ip check timeout");
	            }
	            try {
		            int successCount = 0;
		            for (Entity entity : myList) {
		            	String ip = entity.get("IP");
		            	String ping = entity.get("ping");
		            	String sql;
		            	if (!StringUtils.equalsIgnoreCase(ping, "true")) {
		            		sql = "insert into reparo_cmscleanup_ip_pingcheck (ip,count,latestCheckTime) values('" + ip
		            				+ "',1,now()) ON DUPLICATE KEY UPDATE count=count+1,latestCheckTime=now()";
		            	} else {
		            		sql = "insert into reparo_cmscleanup_ip_pingcheck (ip,count,latestCheckTime) values('" + ip
		            				+ "',0,now()) ON DUPLICATE KEY UPDATE count=0,latestCheckTime=now()";
		            	}
		            	int rowsUpdated = DBAccess.update(sql);
		            	if (rowsUpdated > 0) {
		            		successCount++;
		            	} else {
		            		throw new Exception("insert into reparo_cmscleanup_ip_pingcheck no rows updated for ip " + ip);
		            	}
		            }
		            if (successCount != myList.size()) {
		            	throw new Exception("rows updated " + successCount + "/" + myList.size());
		            }
	            } catch (Exception e) {
					LOG.ERROR(this, "insert into reparo_cmscleanup_ip_pingcheck error>>>"+e.getMessage());
				}
	            
			}
			
	    }catch(Exception e) {
	    	LOG.ERROR(this, e,"error cms cleanup ip check>>>"+e.getMessage());
	    }
	
	    final long cleanupipcheckend = (new Date()).getTime() / 1000;
	    
	    LOG.INFO(this, "cms cleanup ip check take "+(cleanupipcheckend-cleanupipcheckstart)/60+" minutes");
	    
		//removeLoopAsset();
	}

	@Override
	public Entity describe() {
		return DescribeUtils.describeJob(this.getClass().getSimpleName(),
	            DescribeUtils.JOB_TYPE_SHARK,
	            null,
	            PaasContext.getProperty("job.LoopingRAJStopShark.describe"));
	}
	
	/**
	 * Query  latest RAJ jobs from ES service
	 * Filter out loop assests
	 * Remove them from Foreman Discover hosts list
	 */
	/*
	private void removeLoopAsset(){
		LOG.INFO(this, String.format("start to check looping RAJ assets at %s", DateUtil.format(new Date())));
		ESAPIClient esapiClient = new ESAPIClient();
		StringBuffer queryBody = new StringBuffer();
		String delta = PaasContext.getProperty("loopAsset.delta", "1");
		queryBody.append("{\"size\":5000,\"query\":").
			append("{").
				append("\"bool\":").append("{").
					append("\"must\":").append("[").
							append("{").
								append("\"query_string\":").append("{").append("\"query\":").append("\"job_name:RegisterAssetJob\"").append("}").
							append("},").
							append("{"). append("\"range\":").
							    	append("{").append("\"created_time\":")
							    		.append("{").append("\"gte\":").append("\"now").append("-").append(delta).append("h\"").append("}").
							    	append("}").
							append("}").
					append("]").
				append("}").
			append("}").
		append("}");
		
		LOG.INFO(this, String.format("filter of jobs query %s", queryBody.toString()));
		String indexName = "reparo_job_history-*";
		JSONArray jobsArray = esapiClient.getMetricsResultArray(indexName, queryBody.toString());
		if(null == jobsArray)
			return;
		
		Map<String, List<Date>> jobMap = new HashMap<>();
		int size = jobsArray.size();
		LOG.INFO(this, String.format("loaded %s jobs from index %s", size,indexName));
		for(int i = 0 ; i < size ; i++){
			JSONObject jobJSONObject = jobsArray.getJSONObject(i).getJSONObject("_source");
			try {
				String owner = jobJSONObject.getString("owner");
				if(StringUtils.equalsIgnoreCase(owner, JobConstants.FOREMAN_HOOK)){
					String assetid = jobJSONObject.getJSONObject("result").getString("id");
					String createTimeStr = jobJSONObject.getString("created_time");
					Date createTime = DateUtil.parse(createTimeStr);
				   if ( jobMap.containsKey(assetid)){
					   jobMap.get(assetid).add(createTime);
				   }else{
					   List<Date> dates = new ArrayList<>();
					   dates.add(createTime);
					   jobMap.put(assetid, dates);
				   }
				}
				
			} catch (Exception e) {
				LOG.ERROR(this, e,"error parsing RAJ jobs");
			}
		}
		// calculate the RAJ running frequency for each asset and filter out loop ones with high frequency.
		long loopingThreshold = PaasContext.getLongProperty("loopAsset.jobs.num", 5);
		List<String> loopAssets = new ArrayList<>();
		for(Map.Entry<String, List<Date>> assetJobEntry : jobMap.entrySet()){
			List<Date> createDates = assetJobEntry.getValue();
			if (createDates.size() >= loopingThreshold){
				loopAssets.add(assetJobEntry.getKey());
			}
		}
		try {
			List<Boolean> delResult = Foreman.removeAssetsFromDiscoverlist(loopAssets);
			JSONArray resultArray = new JSONArray();
			for(int i = 0 ; i < delResult.size() ; i++){
				JSONObject rJsonObject = new JSONObject();
				rJsonObject.put(loopAssets.get(i), delResult.get(i));
				resultArray.add(rJsonObject);
			}
			LOG.INFO(this, String.format("looping RAJs cleanup result %s", resultArray.toString()));
			//EmailNotify.notifyLoopAssetStop(resultArray.toString(), PaasContext.getProperty("email.notify.dualserver.audit", "lege@ebay.com"), null, null);
			
		} catch (Exception e) {
			LOG.ERROR(this, e,"error calling foreman to delete hosts");
		}
	}*/
}
