package com.ebay.cloud.reparo.heatmap.lom;

import java.io.BufferedReader;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.cache.CacheManager;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.heatmap.MetricType;
import com.ebay.cloud.reparo.heatmap.base.Collector;
import com.ebay.cloud.reparo.heatmap.base.IMetricStorage;
import com.ebay.cloud.reparo.heatmap.base.MetricsStorage;
import com.ebay.cloud.reparo.heatmap.pipeline.AlertHandlerPipeline;
import com.ebay.cloud.reparo.heatmap.pipeline.AlertHandlerPipelineSupport;
import com.ebay.cloud.reparo.heatmap.util.HeatMapUtil;
import com.ebay.cloud.reparo.heatmap.util.RequestBuffer;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.index.LoadUtil;
import com.ebay.cloud.reparo.ipmi.BMC.BMCFade;
import com.ebay.cloud.reparo.ipmi.BMCCommandList;
import com.ebay.cloud.reparo.ipmi.IPMIStatusAccess;
import com.ebay.cloud.reparo.ipmi.LOMAutoAlertSetting;
import com.ebay.cloud.reparo.ipmi.LOMStatus;
import com.ebay.cloud.reparo.ipmi.RegionStatus;
import com.ebay.cloud.reparo.jobs.EmailNotify;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;


public class LomCollector extends Collector {

	private List<BMCFade> assetBMCs;

	public LomCollector() {
		super(MetricType.LOM_METRIC);
	}

	@Override
	public void wrapperAll() {
		this.assetBMCs = HeatMapUtil.loadAllBMCs(null);
	}

	@Override
	public void wrapperTargets(List<String> targets) {

		this.assetBMCs = HeatMapUtil.loadAssetsBMC(targets);
	}

	@Override
	public boolean initCollectorInternal() {
		try {
			if (isAllScan()) {
				LOG.INFO(this, "lom status check - scan all is true");
				return true;
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "lom status check - initial ssh pool error");
		}

		return false;
	}

	@Override
	public void loadComponentMetrics() {
		
		if (null == assetBMCs || assetBMCs.isEmpty())
			return;
		if (isAllScan()) {
			final int size = assetBMCs.size();
			final AtomicInteger auInteger = new AtomicInteger(0);
			Map<String, List<BMCFade>> parallelGroups = new HashMap<>();
			for (int i = 0; i < size; i++) {
				String groupKey = GROUP_PREFIX + i % GROUP_COUNT;
				List<BMCFade> bmcFades = null;
				if (parallelGroups.containsKey(groupKey)) {
					bmcFades = parallelGroups.get(groupKey);
				} else {
					bmcFades = new ArrayList<>();
				}
				bmcFades.add(assetBMCs.get(i));
				parallelGroups.put(groupKey, bmcFades);
			}
			ExecutorService executorService = PaasContext.newFixedThreadPool(50, 5000);
			for (final Map.Entry<String, List<BMCFade>> entry : parallelGroups.entrySet()) {
				executorService.submit(new Callable<Void>() {
					@Override
					public Void call() throws Exception {
						internalCheck(entry.getValue());
						LOG.INFO(this, "lom health check proceeded count is "+auInteger.get());
						int currentProceededSize = auInteger.addAndGet(entry.getValue().size());
						if(currentProceededSize == size){
							IMetricStorage storage = getMetricManager().getStorage();
							if(null != storage){
								storage.syncCache();
							}
							AlertHandlerPipeline alertHandlerPipeline = getMetricManager().getAlertHandlerPipeline();
							if(null != alertHandlerPipeline){
								 AlertHandlerPipelineSupport pipelineSupport = new AlertHandlerPipelineSupport(alertHandlerPipeline);
								 pipelineSupport.invoke(null);
							}
							LOG.INFO(this, "lom health check finished, synced metrics from cache to db as well as triggerred alert handler");
							
							
							///////////
							List<LOMAutoAlertSetting> autoAlertSetting = IPMIStatusAccess.getLomAutoAlertSettings();
							if(autoAlertSetting!=null && autoAlertSetting.size()>0 && autoAlertSetting.get(0).getEnabled()==1) {
								int intervaldays = autoAlertSetting.get(0).getInterval_days();
								int threshold = autoAlertSetting.get(0).getThreshold();
								
								try {
									List<LOMStatus> lomStatusList = null;
									HashMap<String, ArrayList<LOMStatus>> lomStatusDateMap = new HashMap<String, ArrayList<LOMStatus>>();
									List<String> dateList = new ArrayList<String>();
									if(lomStatusList==null || lomStatusList.size()==0) {
										lomStatusList = IPMIStatusAccess.getLomStatus();
										
										if(lomStatusList!=null && lomStatusList.size()>0) {
											
											EntityResult result = IndexManager.getInstance().find(PaasContext.getProperty("indexer.master", "eBay"),
									  		      "asset*", 999999, true);
									  		
									  		final HashMap<String, String> assetRegionMap = new HashMap<String, String>();
									  		final HashMap<String, String> assetRackMap = new HashMap<String, String>();
									  		try {
									  			if(result!=null && result.getTotalNum()>0) {
									  		      for(Entity en : result.getResult()) {
									  		      	if(StringUtils.isNotBlank(en.get("assetid"))){
									  		      		try {
									  		          		assetRegionMap.put(en.get("assetid"), StateServerUtil
									  		      					.getRegion(en.get("rackid")));
									  		          		assetRackMap.put(en.get("assetid"), en.get("rackid"));
									  		      		}catch(Exception ignore) {}
									  		      	}
									  		      }
									  			}
									  		}catch(Exception ignore) {}
									  		
									  		final HashMap<String, String> rackSwitchMap = new HashMap<String, String>();
									  		result = IndexManager.getInstance().find(PaasContext.getProperty("indexer.master", "eBay"),
									  		      "switch*", 999999, true);
									  		try {
									  			if(result!=null && result.getTotalNum()>0) {
									  		      for(Entity en : result.getResult()) {
									  		      	if(StringUtils.isNotBlank(en.get("rackid")) && StringUtils.isNotBlank(en.get("ip"))){
									  		      		try {
									  		      			rackSwitchMap.put(en.get("rackid")+"_"+en.get("ip").substring(0, en.get("ip").indexOf(".", en.get("ip").indexOf(".")+1)), en.get("name"));
									  		      		}catch(Exception ignore) {}
									  		      	}
									  		      }
									  			}
									  		}catch(Exception ignore) {}
									  		for(LOMStatus lomStatus: lomStatusList) {
									  			String assetid = lomStatus.getAssetid();
									  			String lomip = lomStatus.getLomip();
									  			lomStatus.setRegion(assetRegionMap.get(assetid));
									  			lomStatus.setRackid(assetRackMap.get(assetid));
												String switchKey = null;
												if(assetid!=null && StringUtils.isNotBlank(lomip) && StringUtils.isNotBlank(assetRackMap.get(assetid))) {
													try {
														switchKey = assetRackMap.get(assetid)+"_"+lomip.substring(0, lomip.indexOf(".", lomip.indexOf(".")+1));
													}catch(Exception ignore) {}
												}
												String switchLabel =  null;
												if(StringUtils.isNotBlank(switchKey)) {
													switchLabel = rackSwitchMap.get(switchKey);
												}
												lomStatus.setSwitchLabel(switchLabel);
												String date = lomStatus.getDate();
												ArrayList<LOMStatus> lomByDateList = lomStatusDateMap.get(date);
												if(lomByDateList==null){
													lomByDateList = new ArrayList<LOMStatus>();
													lomByDateList.add(lomStatus);
													lomStatusDateMap.put(date, lomByDateList);
												}else{
													lomByDateList.add(lomStatus);
												}
									  		}
									  		
									  		dateList = Arrays.asList(lomStatusDateMap.keySet().toArray(new String[0]));
									  		Collections.sort(dateList);
									  		
									  		String latestDate = null;
									  		if(dateList!=null && dateList.size()>0){
									  			latestDate = dateList.get(dateList.size()-1);
									  		}
									  		
									  		if(StringUtils.isNotBlank(latestDate)){
									  			for(LOMStatus lomStatus: lomStatusList) {
									  				if(StringUtils.equalsIgnoreCase(lomStatus.getDate(), latestDate)){
									  					lomStatus.setLatest(true);
									  				}
									  			}
									  		}
									  		try {
										  		if(lomStatusList!=null && lomStatusList.size()>0) {
										  			CacheManager.getInstance().set("ipmi.lomhistroy", lomStatusList, 3*3600);
										  		}	
									  		}catch(Exception ignore) {}	
									  		
									  		if(lomStatusList!=null && lomStatusList.size()>0) {
									  			int baselineIndex = dateList.size()-(intervaldays+1);
									  			if(baselineIndex<0) {
									  				baselineIndex = 0;
									  			}
									  			String baselineDate=dateList.get(baselineIndex);
									  			String targetDate=dateList.get(dateList.size()-1);
									  			//////////
									  			HashMap<String, RegionStatus> baselineRegionMap = new HashMap<String, RegionStatus>();
	
									  			ArrayList<LOMStatus> baselineLomList = lomStatusDateMap.get(baselineDate);
									  			if(baselineLomList!=null){
									  				for (LOMStatus lomstatus: baselineLomList){
									  					try{
									  						String region = lomstatus.getRegion();
									  						if(StringUtils.isNotBlank(region)){
									  							RegionStatus rs = baselineRegionMap.get(region);
									  							if (rs==null){
									  								rs = new RegionStatus();
									  								rs.setRegionName(region);
									  							}
									  							rs.setTotoal(rs.getTotoal()+1);
									  							if(lomstatus.getStatus()>0 && lomstatus.getError_type()<3){
									  								rs.setUnpingableTotal(rs.getUnpingableTotal()+1);
									  							}else{
									  								rs.setPingableTotal(rs.getPingableTotal()+1);
									  							}
									  							baselineRegionMap.put(region, rs);
									  						}
									  						
									  					}catch(Exception ignore){}
									  					
									  					
									  				}
									  			}
	
									  			HashMap<String, RegionStatus> targetRegionMap = new HashMap<String, RegionStatus>();
	
									  			ArrayList<LOMStatus> targetLomList = lomStatusDateMap.get(targetDate);
									  			if(targetLomList!=null){
									  				for (LOMStatus lomstatus: targetLomList){
									  					try{
									  						String region = lomstatus.getRegion();
									  						if(StringUtils.isNotBlank(region)){
									  							RegionStatus rs = targetRegionMap.get(region);
									  							if (rs==null){
									  								rs = new RegionStatus();
									  								rs.setRegionName(region);
									  							}
									  							rs.setTotoal(rs.getTotoal()+1);
									  							if(lomstatus.getStatus()>0 && lomstatus.getError_type()<3){
									  								rs.setUnpingableTotal(rs.getUnpingableTotal()+1);
									  							}else{
									  								rs.setPingableTotal(rs.getPingableTotal()+1);
									  							}
									  							targetRegionMap.put(region, rs);
									  						}
									  						
									  					}catch(Exception ignore){}
									  					
									  				}
									  			}
						  						List<Entity> elist = new ArrayList<Entity>();
									  			for(String region: targetRegionMap.keySet()){
									  				if(StringUtils.equalsIgnoreCase(region, "SJC01")) {
									  					continue;
									  				}
									  				RegionStatus baseResionStatus = baselineRegionMap.get(region);
									  				RegionStatus targetResionStatus = targetRegionMap.get(region);
									  				if(baseResionStatus!=null){
									  					float drop = ((float)baseResionStatus.getPingableTotal()/baseResionStatus.getTotoal() - (float)targetResionStatus.getPingableTotal()/targetResionStatus.getTotoal())/((float)baseResionStatus.getPingableTotal()/baseResionStatus.getTotoal());
									  					if((drop*100)>threshold) {
									  						Entity entity = new Entity(Entity.IPMI_SERVICE, "lompingcheck", null);
									  						entity.set("baseline", String.format("%.2f", (float)baseResionStatus.getPingableTotal()/baseResionStatus.getTotoal()*100));
									  						entity.set("target", String.format("%.2f", (float)targetResionStatus.getPingableTotal()/targetResionStatus.getTotoal()*100));
									  						entity.set("drop", String.format("%.2f", drop*100));
									  						entity.set("name", region);
									  						elist.add(entity);
									  					}
									  				}
									  			}
									  			if(elist.size()>0) {
									  				String to = PaasContext.getProperty("job.HeatMapLomMetricsCheckShark.emailNotify");
													String cc = PaasContext.getProperty("job.HeatMapLomMetricsCheckShark.cr.contact");
									  				EmailNotify.lomPingRateAlert(elist, baselineDate, targetDate, threshold+"", to, cc, "Region Lom Ping Rate Drop Alert");
									  			}
									  		}
									  		
										}    
									}
								}catch(Exception ignore) {}
							}
							
							
							
							
						}
						return null;
					}
				});
			}
			try {
				executorService.shutdown();
				executorService.awaitTermination(10, TimeUnit.HOURS);
			} catch (Exception ex) {
                LOG.DEBUG(this, "Executor timed out");
            } finally {
            	executorService.shutdownNow();
            	executorService = null;
            }
			
			
		}
	}
	
	
	public void internalParallelCheck(List<BMCFade> checkBMCs){
		final int size = checkBMCs.size();
		final AtomicInteger auInteger = new AtomicInteger(0);
		Map<String, List<BMCFade>> parallelGroups = new HashMap<>();
		for (int i = 0; i < size; i++) {
			String groupKey = GROUP_PREFIX + i % GROUP_COUNT;
			List<BMCFade> bmcFades = null;
			if (parallelGroups.containsKey(groupKey)) {
				bmcFades = parallelGroups.get(groupKey);
			} else {
				bmcFades = new ArrayList<>();
			}
			bmcFades.add(checkBMCs.get(i));
			parallelGroups.put(groupKey, bmcFades);
		}
		ExecutorService executorService = PaasContext.newFixedThreadPool(GROUP_COUNT, 5000);
		for (final Map.Entry<String, List<BMCFade>> entry : parallelGroups.entrySet()) {
			executorService.submit(new Callable<Void>() {
				@Override
				public Void call() throws Exception {
					internalCheck(entry.getValue());
					LOG.INFO(this, "lom health check proceeded count is "+auInteger.get());
					int currentProceededSize = auInteger.addAndGet(entry.getValue().size());
					if(currentProceededSize == size){
						MetricsStorage storage = (MetricsStorage)(getMetricManager().getStorage());
						if(null != storage){
							storage.updateLomHistory();
						}						
						LOG.INFO(this, "lom health parallel check finished, synced metrics from cache to db as well");						
					}
					return null;
				}
			});
		}
		try {
			executorService.shutdown();
			//executorService.awaitTermination(8, TimeUnit.HOURS);
		} catch (Exception ex) {
            LOG.DEBUG(this, "Executor timed out");
        } finally {
        	executorService.shutdownNow();
        	executorService = null;
        }
	}
	
	
	private void internalCheck(List<BMCFade> checkBMCs){
		if(null == checkBMCs || checkBMCs.isEmpty()) return;
		List<Entity> metricsEntityList = new ArrayList<>();
		int i=1;
		
		for (BMCFade bmc : checkBMCs) {
			Date start = new Date();
			LOG.DEBUG(this, "lomhistory>>>start "+i+"/"+checkBMCs.size()+" @"+Thread.currentThread().getId());
			i++;
			if(!PaasContext.isProduction()){
				String borrowKey = bmc.getDHCPServer();
				if(StringUtils.contains(borrowKey, "eaz") || StringUtils.containsIgnoreCase(borrowKey, "qa")){
					LOG.DEBUG(this, "ignore az/qa in none-prod env");
					continue;
				}
			}
			String lomip = bmc.getLomIp();
			String mac = bmc.getMac();
			Entity metricEntity = new Entity("lom_metric", "heatmap", bmc.getAssetId());
			BMCCommandList commandList =  null;
			BufferedReader reader = null;
			try {
				if (StringUtils.isNotBlank(lomip) && Validator.isIPAddress(lomip)) {
					metricEntity.set(LOM.LOM_EXIST.getStatusName(), String.valueOf(true));
					metricEntity.set(StateConstants.LOMIP, lomip);
					LOG.DEBUG(this, "lomhistory>>>start ping with "+(new Date().getTime()-start.getTime())/1000+" sec");
					boolean pingable = NetworkUtil.ping(lomip, 3);
					if(!PaasContext.isProduction()){
						pingable = false;
					}
					metricEntity.set(LOM.LOM_PING.getStatusName(), String.valueOf(pingable));
					if (pingable) {
			        	
						LOG.DEBUG(this, "lomhistory>>>start command with "+(new Date().getTime()-start.getTime())/1000+" sec");

						String matchedMac = bmc.getBmc().exeCommonIPMICommandWithDefaultPassword(lomip, "lan print |grep -i 'Mac Address'", 20, 2);
						//String matchedMac = bmc.getBmc().exeCommonIPMICommand("lan print |grep -i 'Mac Address'", 20, 2);
			        	

//						commandList = new BMCCommandList().add(new BMCCommand.BmcMacCheckCommand(bmc));
//						reader = commandList.excute();
//						if (null == reader) continue;
//						String tmp = null;
//						StringBuffer matchedMac =  new StringBuffer();
//						while((tmp = reader.readLine()) != null ) {
//							matchedMac.append(tmp);
//						}
						LOG.DEBUG(this, "lomhistory>>>start match with "+(new Date().getTime()-start.getTime())/1000+" sec");

						String macAddress = "";
						if(matchedMac!=null) {
							macAddress = matchedMac.toString();
						}
						if (StringUtils.containsIgnoreCase(macAddress, "MAC Address")) {
							macAddress = macAddress.substring(macAddress.indexOf(":") + 1).trim();
						}
						LOG.INFO(this, "lomhistory>>>mac address for asset " +bmc.getAssetId() + " is " +macAddress);
						
						if (StringUtils.isNotBlank(macAddress) && Validator.isMacAddress(macAddress)) {
							metricEntity.set(LOM.LOM_LOGIN.getStatusName(), String.valueOf(true));
							if (StringUtils.equalsIgnoreCase(mac, macAddress)) {
								metricEntity.set(LOM.LOM_MATCH.getStatusName(), String.valueOf(true));
							} else {
								try {
									String serialNumber = null;
									EntityResult assetresult = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(), "asset:"+ bmc.getAssetId().toLowerCase(), 1, false);
									if(assetresult.getTotalNum()>0){
										Entity asset = assetresult.getFirst();
										serialNumber =  asset.get(StateConstants.SERIAL);
									}
									LOG.INFO(this, "lomhistory>>>serialNumber from cms for asset " +bmc.getAssetId() + " is " +serialNumber);
									String serial = null;
									String response = bmc.getBmc().exeCommonIPMICommandWithDefaultPassword(lomip, "fru print 0 |grep -m 1 \"Product Serial\"", 15, 1);
						        	if(StringUtils.isNotBlank(response) && !StringUtils.startsWithIgnoreCase(response, "Error:") && response.indexOf(":")>0 && response.indexOf(":")<response.length()-1){
						        		serial = response.substring(response.indexOf(":")+1, response.length()).trim();
						        	}
						        	LOG.INFO(this, "lomhistory>>>serial from lom for asset " +bmc.getAssetId() + " is " +serial);
						        	if(StringUtils.isNotBlank(serial) && serial.equalsIgnoreCase(serialNumber)){
						        		metricEntity.set(LOM.LOM_MATCH.getStatusName(), String.valueOf(true));
									}else {
										metricEntity.set(LOM.LOM_MATCH.getStatusName(), String.valueOf(false));
									}
								}catch(Exception e) {
									LOG.ERROR(this, "lomhistory>>>error from lom for asset " +bmc.getAssetId() + " is " +e.getMessage());
									metricEntity.set(LOM.LOM_MATCH.getStatusName(), String.valueOf(false));
								}
							}
						} else {
							metricEntity.set(LOM.LOM_LOGIN.getStatusName(), String.valueOf(false));
							try {
								new Thread(new Runnable() {
									@Override
									public void run() {
										try {
											bmc.getBmc().exeCommonIPMICommand("fru print 0 |grep -m 1 \"Product Serial\"", 15, 1);
										} catch (Exception ignore) {}
									}
								}).start();
							} catch (Exception ignore) {}
						}
					} 
				}else{
					metricEntity.set(LOM.LOM_EXIST.getStatusName(), String.valueOf(false));
				}
				metricsEntityList.add(metricEntity);
				LOG.DEBUG(this, "lomhistory>>>start end with "+(new Date().getTime()-start.getTime())/1000+" sec");


			} catch (Exception e) {
				LOG.ERROR(this,"health check failure for asset" + bmc.getAssetId() + "," + e.getMessage());
			}finally {
				if (null != commandList) {
					commandList.close();
				}
				if (reader != null) {
	                try {
	                	reader.close();
	                } catch (Exception oe) {
	                    LOG.DEBUG(LoadUtil.class, oe, "Failure closing input stream");
	                }
	            }
			}
		}
		LOG.DEBUG(this,"lomhistory>>>start to batch cache");
		getMetricCache().batchCache(metricsEntityList);
		LOG.DEBUG(this,"lomhistory>>>batch cache ended");
	}

}
