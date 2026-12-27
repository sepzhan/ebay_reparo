package com.ebay.cloud.reparo.heatmap.base;

import java.util.List;

import com.ebay.cloud.reparo.heatmap.MetricCacheFactory;
import com.ebay.cloud.reparo.heatmap.MetricType;
import com.ebay.cloud.reparo.heatmap.pipeline.IMetricManagerContained;


/**
 * metrics collector for metric <b>type</b>
 * default to collect metrics data for all the servers <b>scanAll=true</b>and can do that for a group of servers by specifying <b>targets</b>
 * @author lege
 *
 */
public abstract class Collector implements MetricConstants,IMetricManagerContained {
	
	// used to cache metrics
	private BaseOperationalCache cache;
	
	private IMetricManager metricManager;
	
	private MetricType type;
	private String typeName;
	
	// whether to scan all the managed assets,default to be true
	private boolean scanAll = true;
	
	//if scanAll set to false,then only scan specified targets
	private List<String> targets;

	public Collector(MetricType type) {
		this.type = type;
		this.typeName = type.getType();
	}
	
	
	public void setCache(BaseOperationalCache operationalCache){
		this.cache = operationalCache;
	}
	
	
	public String getComponetType() {
		return this.typeName;
	}
	
	public BaseOperationalCache getMetricCache(){
		return cache;
	}
	
	
	public  List<String> getItems(){
		return type.getItems();
	}
	
	
	public void setCollectorTargets(List<String> assetids) throws IllegalStateException{
	    this.targets = assetids;
	 }
	
	public synchronized void setModal(boolean scanAll){
		this.scanAll = scanAll;
	}
	
	public boolean isAllScan(){
		return this.scanAll;
	}
	
	public List<String> getTargets(){
		return this.targets;
	}
	
	public boolean initCollector(){
		if(null == targets){
			wrapperAll();
		}else{
			wrapperTargets(getTargets());
		}
		return initCollectorInternal();
	}
	
	public void load(){
		boolean initilized = initCollector();
		if(initilized){
			loadComponentMetrics();
		}
	}
	@Override
	public IMetricManager getMetricManager() {
		return this.metricManager;
	}

	@Override
	public void setMetricManager(IMetricManager metricsManager) {
		this.metricManager = metricsManager;
		
	}
	/**
	 * leave for sub-class to implement
	 */
	protected  void cleanup(){
		
	}
	/**
	 * wrapper servers with more information in order to get its metrics,
	 * 1. for sensor/lom metrics , need its lom ip and spc server
	 * 2. for disk metric, need server's fqdn
	 */
	public abstract void  wrapperAll();
	public abstract void  wrapperTargets(List<String> targets);
	public abstract boolean initCollectorInternal();
	public abstract void loadComponentMetrics();
	

}
