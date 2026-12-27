package com.ebay.cloud.reparo.heatmap.deprecate;

import java.util.Arrays;
import java.util.List;

import com.ebay.cloud.reparo.heatmap.util.PoolManager;
import com.ebay.cloud.reparo.heatmap.util.PrivateKeyBasedSSHPoolManager;
import com.ebay.cloud.reparo.ipmi.BMC.BMCFade;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.SSHManager;

@Deprecated
public enum HeatMapComponentCheck implements HeatMapCheckProcess{
	
	SENSOR("sensor"){
		@Override
		public void process(List<BMCFade> assets,boolean batch) {
			metrics = new SensorMetrics(assets,poolManager,batch);
			metrics.loadComponentMetrics();
			
		}
		
		@Override
		public boolean needCheck() {
			return true;
		}

		@Override
		public List<String> getItems() {
			if(null != metrics){
				return metrics.getItems();
			}
			return null;
		}
		
	};
	
	private String component;
	private static PoolManager<SSHManager> poolManager;
	private static HeatMapComponentMetrics metrics;
	
	private HeatMapComponentCheck(String component){
		this.component = component;
	}
	public String getComponent(){
		return component;
	}
	
	
	public static List<HeatMapComponentCheck> getCheckedComponents(){
		return Arrays.asList(HeatMapComponentCheck.values());
	}
	public static boolean init(){
		LOG.INFO(HeatMapComponentCheck.class, "inital heatMap check");
		try {
			poolManager = new PrivateKeyBasedSSHPoolManager();
			poolManager.startPool(PrivateKeyBasedSSHPoolManager.DHCP_SERVERS, PrivateKeyBasedSSHPoolManager.DEFAULT_IDLE_INSTANCE, 200,SSHManager.class);
			return poolManager.isHealthPool();
		} catch (Exception e) {
			LOG.ERROR(HeatMapComponentCheck.class, "intial heatMap check faiulre,reason "+e.getMessage());
		}
		return false;
	}
	
	public static void cleanup(){
		try {
			if(null != poolManager){
				poolManager.clear();
			}
		} catch (Exception e) {
			
		}
	}
	
	
}

interface HeatMapCheckProcess{
	void process(List<BMCFade> assets,boolean batch);
	boolean needCheck();
	List<String> getItems();
	
}
