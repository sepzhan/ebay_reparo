package com.ebay.cloud.reparo.heatmap.pipeline;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.heatmap.base.Alert;
import com.ebay.cloud.reparo.heatmap.base.IMetricManager;
import com.ebay.cloud.reparo.heatmap.base.MetricConstants;
import com.ebay.cloud.reparo.heatmap.base.MetricsStorage;
import com.ebay.cloud.reparo.heatmap.sensor.SensorManager;
import com.ebay.cloud.reparo.heatmap.util.PrivateKeyBasedSSHPoolManager;
import com.ebay.cloud.reparo.payload.StorageFactory;
import com.ebay.cloud.reparo.payload.StorageManager;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.SSHManager;

public class AlertHandlerPipelineSupport implements MetricConstants {
	
	final private AlertHandlerPipeline pipeline;

	private List<EventAlert> eventAlerts;
	
	private String type;
	
	public AlertHandlerPipelineSupport(AlertHandlerPipeline pipeline){
		this.pipeline = pipeline;
		type = pipeline.getMetricManager().getType();
	}
	
	public void addAlertHandler(AlertHandler handler){
		pipeline.addAlertHandler(handler);
	}
	public Thread invoke(final List<String> assetids){
		LOG.INFO(this, "start alert handling for type "+type);
		Thread thread = new Thread(new Runnable() {
			@Override
			public void run() {
				long start = System.currentTimeMillis();
				loadAlarmAlerts(assetids);
				if(null != eventAlerts){
					StorageManager faultyStorage = StorageFactory.createStorageManager();
					if(assetids==null) {						
						boolean isPrepared = faultyStorage.faultyAlertsMigratePrep(type);
						if(!isPrepared){
							LOG.ERROR(this, "migrate prepare error");
							return;
						}
					}
					int groupSize = PaasContext.getIntProperty("heatmap.faultyalerts.eventhandler.groups", 300);
					int threadsSize = PaasContext.getIntProperty("heatmap.faultyalerts.eventhandler.threads.size", 35);
					ExecutorService executor = PaasContext.newFixedThreadPool(threadsSize, 2000);
					Map<String, List<EventAlert>> groups = new HashMap<>();
					int size = eventAlerts.size();
					for(int i = 0; i < size; i++){
						String group = GROUP_PREFIX+i%groupSize;
						if(groups.containsKey(group)){
							groups.get(group).add(eventAlerts.get(i));
						}else{
							List<EventAlert> eAlerts = new ArrayList<>();
							eAlerts.add(eventAlerts.get(i));
							groups.put(group, eAlerts);
						}
					}
					LOG.INFO(this, String.format("start to proceed %s %s eventAlerts parallel with %s groups ",size,type,groups.size()));
					
					List<Future<Void>> futures = new ArrayList<>();
					for(final Map.Entry<String, List<EventAlert>> entry : groups.entrySet()){
						futures.add(executor.submit(new Callable<Void>() {
							@Override
							public Void call() throws Exception {
								List<EventAlert> eventAlerts = entry.getValue();
								for(EventAlert eAlert : eventAlerts){
									pipeline.invoke(eAlert, assetids==null?false:true);
								}
								return null;
							}
						}));
					}
					try {
						LOG.DEBUG(this, "shutdown eservice");
						executor.shutdown();
					} catch (Exception e) {
						LOG.ERROR(this, "shut down eservice error:"+e.getMessage());
					}
					for(Future<Void> f : futures){
						try {
							f.get(40, TimeUnit.MINUTES);
						} catch (Exception e) {
							LOG.ERROR(this,e, "alert handling error");
						}
					}
					LOG.INFO(this, String.format("cost %s secs to do alert handling", (System.currentTimeMillis() - start)/1000));
					
					if(assetids==null) {
						start  = System.currentTimeMillis();					
						boolean migrate = faultyStorage.faultyAlertsMigrate(type);
						LOG.INFO(this, String.format("cost %s secs to do migration of type %s ", (System.currentTimeMillis() - start)/1000,type));
						if(!migrate){
							LOG.INFO(this, "fail to migrate faulty alerts");
						}else {
							LOG.INFO(this, "sensor collector succeed to migrate faulty alerts");
						}
					}
					cleanup();
					
				}
			}
		});
		thread.start();
		return thread;
	}
	
	private void loadAlarmAlerts(List<String> assetids){
		if(null != pipeline){
			IMetricManager metricManager = pipeline.getMetricManager();
			Map<String, List<Alert>>  alarmAlertMap = null;
			if(assetids==null || assetids.size()==0) {
				alarmAlertMap = metricManager.getAllAlarmAlerts();
			}else if (metricManager.getStorage() instanceof MetricsStorage){		
				alarmAlertMap = ((MetricsStorage)metricManager.getStorage()).getAllAlarmAlerts(assetids);													
			}
			if(null != alarmAlertMap){
				for(Map.Entry<String, List<Alert>> entry : alarmAlertMap.entrySet()){
					if(entry.getValue().isEmpty()){
						continue;
					}
					EventAlert eventAlert = new EventAlert(entry.getKey(), entry.getValue().get(0).getType(), entry.getValue());
					if(null == eventAlerts){
						eventAlerts = new ArrayList<>();
					}
					eventAlerts.add(eventAlert);
				}
			}
		}
	}
	
	
	private void cleanup(){
		if(PaasContext.isProduction()){
			//only allow this in prod
			String username = PaasContext.getProperty("ipmi.username", "cloudmgr");
			String command = "ps -fu cloudmgr | grep ipmitool | grep -i 'sel elist' | awk '{print $2}' | xargs kill -9";
			for(String spc : PrivateKeyBasedSSHPoolManager.DHCP_SERVERS){
				SSHManager sshManager = new SSHManager(username, spc);
				String keypath = PaasContext.getHome() + "/WEB-INF/classes/config/osp/cloudmgr_phx.pkey";
				try {
					sshManager.setKey(keypath, null);
					sshManager.sendCommand(command, 25);
					LOG.INFO(this, "clean hanged process on spc "+spc);
				} catch (Exception e) {
					LOG.ERROR(this, e, "Key setting failed.");
				}
			}
		}
		
	}
}
