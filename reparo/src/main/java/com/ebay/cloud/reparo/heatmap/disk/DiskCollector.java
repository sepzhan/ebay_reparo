package com.ebay.cloud.reparo.heatmap.disk;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.atomic.AtomicInteger;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.heatmap.MetricCacheFactory;
import com.ebay.cloud.reparo.heatmap.MetricType;
import com.ebay.cloud.reparo.heatmap.base.Collector;
import com.ebay.cloud.reparo.heatmap.base.IMetricStorage;
import com.ebay.cloud.reparo.heatmap.base.MetricConstants;
import com.ebay.cloud.reparo.heatmap.pipeline.AlertHandlerPipeline;
import com.ebay.cloud.reparo.heatmap.pipeline.AlertHandlerPipelineSupport;
import com.ebay.cloud.reparo.heatmap.util.HeatMapUtil;
import com.ebay.cloud.reparo.util.LOG;

public class DiskCollector extends Collector {

	
	private List<CollectorRequest> requests;
	
	public DiskCollector() {
		super(MetricType.DISK_METRIC);
	}

	
	@Override
	public void wrapperAll() {
		requests = HeatMapUtil.loadDiskCollectRequest();
	}

	@Override
	public void wrapperTargets(List<String> targets) {
		// TODO Auto-generated method stub
		
	}

	@Override
	public boolean initCollectorInternal() {
		return true;
	}

	@Override
	public void loadComponentMetrics() {
		if(null == requests || requests.isEmpty()){
			IMetricStorage storage = getMetricManager().getStorage();
			if(null != storage){
				LOG.INFO(this, "heatmap - disk check finished and start to sync data from cache into db");
				storage.syncCache();
			}
			AlertHandlerPipeline alertHandlerPipeline = getMetricManager().getAlertHandlerPipeline();
			if(null != alertHandlerPipeline){
				 AlertHandlerPipelineSupport pipelineSupport = new AlertHandlerPipelineSupport(alertHandlerPipeline);
				 pipelineSupport.invoke(null);
			}
			return;
		}
		final AtomicInteger aInteger = new AtomicInteger(0);
		final int size = requests.size();
		int groupCount = MetricConstants.GROUP_COUNT;
		Map<String, List<CollectorRequest>> requestParallelMap = new HashMap<>();
		for(int i = 0 ; i < size ; i++){
			String groupKey = MetricConstants.GROUP_PREFIX+i%groupCount;
			List<CollectorRequest> tmpRequests = null;
			if(requestParallelMap.containsKey(groupKey)){
				tmpRequests = requestParallelMap.get(groupKey);
			}else{
				tmpRequests = new ArrayList<>();
			}
			tmpRequests.add(requests.get(i));
			requestParallelMap.put(groupKey, tmpRequests);
		}
		ExecutorService requestService = PaasContext.newBlockingThreadPool(groupCount, 2000);
		for(Map.Entry<String, List<CollectorRequest>> entry : requestParallelMap.entrySet()){
			final List<CollectorRequest> currentRequests = entry.getValue();
			requestService.submit(new Callable<Void>() {
				@Override
				public Void call() throws Exception {
					internallDiskCheck(currentRequests);
					int proceedCount = aInteger.addAndGet(currentRequests.size());
					LOG.INFO(this, "heatmap - disk check proceeded count is  "+proceedCount);
					if(proceedCount == size){
						IMetricStorage storage = getMetricManager().getStorage();
						if(null != storage){
							LOG.INFO(this, "heatmap - disk check finished and start to sync data from cache into db");
							storage.syncCache();
						}
						AlertHandlerPipeline alertHandlerPipeline = getMetricManager().getAlertHandlerPipeline();
						if(null != alertHandlerPipeline){
							 AlertHandlerPipelineSupport pipelineSupport = new AlertHandlerPipelineSupport(alertHandlerPipeline);
							 pipelineSupport.invoke(null);
						}
					}
					return null;
				}
			});
		}
		
	}
	
	
	private void internallDiskCheck(List<CollectorRequest> requests){
		if(null == requests || requests.isEmpty()) return;
		for(CollectorRequest request : requests){
			if(null == request) continue;
			 request.performCheck();
			 String checkResult = request.getCheckResult();
			 if(StringUtils.isNotBlank(checkResult)){
				 String assetid = request.getTarget();
				 Entity metric = new Entity("heatmap", "disk", assetid);
				 metric.set(MetricConstants.METRIC_DISK, request.getCheckResult());
				 getMetricCache().cache(assetid, metric);
			 }
		}
	
	}

}
