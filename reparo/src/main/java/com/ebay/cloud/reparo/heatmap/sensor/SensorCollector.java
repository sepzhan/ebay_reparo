package com.ebay.cloud.reparo.heatmap.sensor;

import java.io.BufferedReader;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import com.ebay.cloud.reparo.stateserver.StateConstants;
import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.DBAccess;
import com.ebay.cloud.reparo.db.DBManager;
import com.ebay.cloud.reparo.heatmap.MetricType;
import com.ebay.cloud.reparo.heatmap.base.Collector;
import com.ebay.cloud.reparo.heatmap.base.IMetricStorage;
import com.ebay.cloud.reparo.heatmap.base.MetricConstants;
import com.ebay.cloud.reparo.heatmap.sensor.interpreter.AbstractSensorInterpreter;
import com.ebay.cloud.reparo.heatmap.util.HeatMapUtil;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.index.LoadUtil;
import com.ebay.cloud.reparo.ipmi.BMC.BMCFade;
import com.ebay.cloud.reparo.multisku.SKUHelper;
import com.ebay.cloud.reparo.payload.PayloadRecord;
import com.ebay.cloud.reparo.ipmi.BMCCommand;
import com.ebay.cloud.reparo.ipmi.BMCCommandList;
import com.ebay.cloud.reparo.ipmi.IPMIOperationAudit;
import com.ebay.cloud.reparo.ipmi.IPMIStatusAccess;
import com.ebay.cloud.reparo.util.DateUtil;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.util.SherlockClient;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import org.json.JSONObject;
import org.monstor.client.operations.query.QueryResponse;

/**
 * sensor status data collection
 * 
 * @author lege
 *
 */
public class SensorCollector extends Collector {
	
	private List<BMCFade> assets;
	
	public List<BMCFade> getAssets() {
		return assets;
	}

	public SensorCollector(){
		super(MetricType.SENSOR_METRIC);
	}
	
	
	@Override
	public void wrapperAll() {
		this.assets = HeatMapUtil.loadAllBMCs(null);
	}

	@Override
	public void wrapperTargets(List<String> targets) {
		this.assets = HeatMapUtil.loadAssetsBMC(targets);
	}
	
	@Override
	public boolean initCollectorInternal() {
		return true;
	}
	
		
	public void appendComponentMetrics(){
		if(null == assets || assets.isEmpty()) {
			LOG.INFO(this, "bmcFade is emtpy on instance "+PaasContext.getFQDN());
			return;
		}
		LOG.INFO(this, "sensor data collection appendComponentMetrics running on instance "+PaasContext.getFQDN()+" : "+assets.size());
	    final long start = System.currentTimeMillis();
		try {
			internalLoadComponentMetrics(assets);
			try {
				IMetricStorage storage = getMetricManager().getStorage();
				if(null != storage){
					storage.appendCache();
				}
				LOG.INFO(this, "take "+(System.currentTimeMillis()-start)/60000+" minutes to finish sensor collection on instance "+PaasContext.getFQDN());
			} catch (Exception e) {
				LOG.ERROR(SensorCollector.class, e,"send email error,"+e.getMessage());
			} finally {
				cleanup();
			}
		} catch (Exception e) {
			LOG.ERROR(SensorCollector.class, "shut down eservice error:"+e.getMessage());
		}
		
	}
	
	private void closeAll(final Object...things){
		if(null != things && things.length > 0){
			for(Object tg: things){
				if(null == tg) continue;
				if(tg instanceof Connection){
					try {
						((Connection)tg).close();
					} catch (Exception e) {
						// ignore
					}
					
				}else if(tg instanceof Statement){
					try {
						((Statement)tg).close();
					} catch (Exception e) {
						// ignore
					}
				}else if(tg instanceof ResultSet){
					try {
						((ResultSet)tg).close();
					} catch (Exception e) {
						//ignore
					}
				}
			}
		}
	}
	
	@Override
	public void loadComponentMetrics(){
		if(null == assets || assets.isEmpty()) {
			LOG.INFO(this, "bmcFade is emtpy on instance "+PaasContext.getFQDN());
			return;
		}
		LOG.INFO(this, "sensor data collection running on instance "+PaasContext.getFQDN()+" with size "+assets.size()+" and scan all : "+isAllScan() );
		if(isAllScan()){
//			String tmpTable = null;
//			try {
//				tmpTable = "DROP TABLE IF EXISTS reparo_heatmap_sensor_records_"+PaasContext.getFQDN().replace(".", "_").replace("-", "");
//				boolean result = executeUpdate(tmpTable);
//				LOG.INFO(SensorCollector.class, tmpTable + ">>>"+result);
//			} catch (Exception e) {
//				LOG.ERROR(SensorCollector.class, e, tmpTable+">>>failed>>>"+e.getMessage());
//			}
			
			LOG.INFO(this, "sensor data collection running on instance "+PaasContext.getFQDN()+" : "+assets.size());
		    final long start = System.currentTimeMillis();
			try {
				internalLoadComponentMetrics(assets);
				LOG.INFO(this, "take "+(System.currentTimeMillis()-start)/60000+" minutes to finish sensor collection on instance "+PaasContext.getFQDN());
				try {
					IMetricStorage storage = getMetricManager().getStorage();
					if(null != storage){
						storage.syncCache();
					}
					LOG.INFO(this, "take "+(System.currentTimeMillis()-start)/60000+" minutes to finish sensor collection and cache on instance "+PaasContext.getFQDN());
				} catch (Exception e) {
					LOG.ERROR(SensorCollector.class, e,"send email error,"+e.getMessage());
				} finally {
					cleanup();
				}
			} catch (Exception e) {
				LOG.ERROR(SensorCollector.class, "shut down eservice error:"+e.getMessage());
			}
		}else{
			internalLoadComponentMetrics(assets);
			List<String> assetids = new ArrayList<>();
			for(BMCFade bFade : assets){
				assetids.add(bFade.getAssetId());
			}
			List<Entity> cachedData = getMetricCache().getListAssetCache(assetids);
			IMetricStorage storage = getMetricManager().getStorage();
			if(null != storage){
				for(Entity cEntity : cachedData){
					storage.syncAssetCache(cEntity.getName(), cEntity);
				}
			}
		}
	}
	
	
	public void internalLoadComponentMetrics(List<BMCFade> assets) {
		if(null == assets || assets.isEmpty()) 
			return;
		LOG.INFO(this, "proceed heatmap start on "+getComponetType()+" with size "+assets.size());
		String smcCommand = "pminfo |grep -a -e '^ \\[' -e '^ Status' |sed -e 's/^ Status.*|//' -e 's/^[[:space:]]*//'|sed 'N;s/\\n/|/'";
		try {
			List<String> fL = SKUHelper.getSMCSensorCheckList();
			String k = "";
			String p = "";
			String i = "";
			for (String f : fL) {
				k += "-e '" + f.substring(0, f.indexOf("=")).trim() + "' ";
				if (StringUtils.isBlank(p)) {
					p = f.substring(0, f.indexOf("=")).trim() + "\\|" + f.substring(f.indexOf("=") + 1).trim();
				} else {
					p += ("|" + f.substring(0, f.indexOf("=")).trim() + "\\|" + f.substring(f.indexOf("=") + 1).trim().replace(".", "\\."));
				}
				if (StringUtils.isBlank(i)) {
					i = f.substring(0, f.indexOf("=")).trim();
				} else {
					i += ("|" + f.substring(0, f.indexOf("=")).trim());
				}
			}
			if (StringUtils.isBlank(k)) {
				k = "-e 'Main Output Power'";
			}
			if (StringUtils.isBlank(p)) {
				p = "Main Output Power\\|0 W";
			}
			if (StringUtils.isBlank(i)) {
				i = "Main Output Power";
			}

			smcCommand = "pminfo |grep -a -e '^ \\[' -e '^ Status' " + k
					+ " |sed -e 's/^ Status.*|//' -e 's/\\s*|\\s*/\\n/' -e 's/^[[:space:]]*//'|sed 'N;s/\\n/|/'|awk '/^\\[/{print buf; print $0; buf=null} /^Main/{if(buf==null) buf=$0; else buf=buf OFS $0;} END{print buf}'|sed -zE 's/OK([^\\n]*\\n[^\\n]*("
					+ p + "))/ERROR\\1/g'|sed -E 's/^(" + i + ").*//' |sed '/^[[:space:]]*$/d'";
		} catch (Exception ignore) {}
		final String smcAddCheckCommand = smcCommand;

		long collectionStartMillis = System.currentTimeMillis();
		ExecutorService executor = PaasContext.newFixedThreadPool(100, 5000);
		List<Future<BMCFade>> futures = new ArrayList<>();
		LOG.INFO(this, String.format("sensor worker executor start: assets=%s, threads=100, timeoutHours=4",
				assets.size()));
		
		for(final BMCFade bfFade: assets){
			LOG.DEBUG(this, "spc endpoint for asset "+bfFade.getAssetId()+" is "+bfFade.getDHCPServer());
   			if(!PaasContext.isProduction() && !PaasContext.isDev()){
   				if(StringUtils.containsIgnoreCase(bfFade.getDHCPServer(), "eaz") || StringUtils.containsIgnoreCase(bfFade.getDHCPServer(), "qa")){
   					LOG.DEBUG(this, "ignore eaz/qa zones in none prod env "+bfFade.getAssetId());
   					continue;
   				}
   			}
			
			LOG.INFO(this, "check sensor for asset: "+bfFade.getAssetId()+">>>start");
			
			//ExecutorService executor = Executors.newCachedThreadPool();
			Callable<BMCFade> task = new Callable<BMCFade>() {
				public BMCFade call() throws Exception{
        		   String retrivedFlag = MetricType.SENSOR_METRIC.getType()+RETRIEVED_FLAG;
        		   try {
		       			if (StringUtils.isNotBlank(bfFade.getLomIp())) {
							long start = System.currentTimeMillis();
		       				boolean pingable = NetworkUtil.ping(bfFade.getLomIp(), 1);
		       				if (pingable) {
		       					//LOG.INFO(this, "check sensor for asset: >>>ping>>>"+bfFade.getAssetId()+">>>take "+(System.currentTimeMillis()-start)/1000+" secs");
		       					LOG.DEBUG(this, "load sensor through ipmi for asset: "+bfFade.getAssetId());
	       						String checkTime = DateUtil.format(new Date());
	       						Map<String, List<SensorData>> filterComponentsMap = new HashMap<>();
	       						boolean isSensorloaded = false;
	       						String sku = bfFade.getSku();
	       						for(final SENSOR sensorItem : SENSOR.values() ){
	       							String sensors=null;
									
	       							if(sensorItem.equals(SENSOR.PWR)){
	       								continue;
	       							}else{



										ExecutorService executor2 = Executors.newCachedThreadPool();
										Callable<String> task2 = new Callable<String>() {
											public String call() throws Exception{
												BufferedReader reader = null;
												BMCCommandList commandList =  null;
												String result = null;
												try {
													commandList = new BMCCommandList().add(new BMCCommand.BMCSensorItemCheckCommand(bfFade, sensorItem.getCode()));
													reader = commandList.excute();
													StringBuilder resultBuffer = new StringBuilder();
													String tmp = null;
													while ((tmp = reader.readLine()) != null) {
														resultBuffer.append(tmp).append("\n");
													}
													result = resultBuffer.toString();
												}catch(Exception e) {
													LOG.INFO(this, "check sensor for asset: >>>ipmi>>>" + bfFade.getAssetId() + ">>>error>>>"+e.getMessage());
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
												return result;
											}
										};
										start = System.currentTimeMillis();
										Future<String> future = executor2.submit(task2);
										try {
											sensors = future.get(15, TimeUnit.SECONDS);
										}catch(Exception e) {
											future.cancel(true);
											LOG.ERROR(this, "check sensor for asset: "+bfFade.getAssetId()+">>>ipmi timeout>>>take "+(System.currentTimeMillis()-start)/1000+" secs");
											break;
										}finally {
											executor2.shutdownNow();
										}
										
										if(StringUtils.isBlank(sensors) || StringUtils.startsWithIgnoreCase(sensors, "ERROR:")){
											continue;
										}
										   
	       								LOG.INFO(this, "check sensor for asset: >>>ipmi>>>"+bfFade.getAssetId()+">>>take "+(System.currentTimeMillis()-start)/1000+" secs");
	       								//sensors = "PS1 Status             | 33h | lnr | 40.0 | 0.68 Volts";
	       								if(sensorItem.equals(SENSOR.BATTERY)){
	       									LOG.INFO(this, "sensor battery data for " + bfFade.getAssetId() +" is " + sensors);
	       								}else {
	       									LOG.DEBUG(this, "sensor data for " + bfFade.getAssetId() +" is " + sensors);
	       								}
										start = System.currentTimeMillis();
	       								parseSensorData(sensors, sensorItem, checkTime, filterComponentsMap, sku);
	       								LOG.INFO(this, "check sensor for asset: >>>parse>>>"+bfFade.getAssetId()+">>>take "+(System.currentTimeMillis()-start)/1000+" secs");
	       								
	       								try {
	       									if(sensorItem.equals(SENSOR.PSU) && StringUtils.containsIgnoreCase(sku, "-SMC-")) {

												String response = null;
												ExecutorService executor3 = Executors.newCachedThreadPool();
												Callable<String> task3 = new Callable<String>() {
													public String call() throws Exception{
														String response = bfFade.getBmc().exeSMCIPMICommand(smcAddCheckCommand, 40, 1);
														return response;
													}
												};
												start = System.currentTimeMillis();
												Future<String> future2 = executor3.submit(task3);
												try {
													response = future2.get(30, TimeUnit.SECONDS);
													//LOG.INFO(this, "check sensor for asset: "+bfFade.getAssetId()+">>>smctool>>>take "+(System.currentTimeMillis()-start)/1000+" secs");
												}catch(Exception e) {
													future2.cancel(true);
													LOG.ERROR(this, "check sensor for asset: "+bfFade.getAssetId()+">>>smctool timeout>>>take "+(System.currentTimeMillis()-start)/1000+" secs");
												}finally {
													executor3.shutdownNow();
												}
												

												start = System.currentTimeMillis();
	       										//LOG.INFO(this, "query smcipmitool for psu reading>>>" + bfFade.getAssetId()+">>>resp>>>"+response);
	       										if(StringUtils.isNotBlank(response)) {
	       											String lines[] = response.split("\n");
	       									        if (null != lines && lines.length > 0) {
	       									            for (String line : lines) {
	       									            	if(StringUtils.containsIgnoreCase(line, "|")) {
	       									            		String pairs[] = line.split("\\|");
	       									            		if(pairs.length==2) {
	       									            			String key = pairs[0];
	       									            			String value = pairs[1];
	       									            			if(StringUtils.isNotBlank(key)) {
	       									            				SensorCollector.SensorData sData = new SensorCollector.SensorData("PSU", key, StringUtils.isNotBlank(value)?"Presence detected":"No Reading", StringUtils.isNotBlank(value)?value.trim().toLowerCase():"ns");
	       									                            sData.setCollectTime(DateUtil.format(new Date()));
	       									            				List<SensorCollector.SensorData> sensorDatas = null;
	       									            		        if(filterComponentsMap.containsKey("PSU")){
	       									            		            sensorDatas = filterComponentsMap.get("PSU");
	       									            		        }else{
	       									            		            sensorDatas = new ArrayList<>();
	       									            		        }
	       									            		        sensorDatas.add(sData);
	       									            		        filterComponentsMap.put("PSU", sensorDatas);
	       									            		        //LOG.INFO(this, "query smcipmitool for psu reading>>>" + bfFade.getAssetId()+">>>set pairs>>>"+key+" | "+value);
	       									            			}
	       									            		}
	       									            	}
	
	       									            }
	       									        }
	       										}
	       										//LOG.INFO(this, "check sensor for asset: >>>parse smctool>>>"+bfFade.getAssetId()+">>>take "+(System.currentTimeMillis()-start)/1000+" secs");
	       									}
	       								}catch(Exception ignore) {}
	       								isSensorloaded = true;
	       							}
	       						}
	       						if(isSensorloaded){
									start = System.currentTimeMillis();
	       							aggreateSensors(bfFade, filterComponentsMap);
	       							//LOG.INFO(this, "check sensor for asset: >>>aggr>>>"+bfFade.getAssetId()+">>>take "+(System.currentTimeMillis()-start)/1000+" secs");
	       						}
	       						bfFade.getMetricEntity().set(retrivedFlag, String.valueOf(isSensorloaded));
		       					
		       				} else {
		       					bfFade.getMetricEntity().set(retrivedFlag, "false");
		       				}
		
		       			} else {
		       				bfFade.getMetricEntity().set(retrivedFlag, "false");
		       			}
	       			} catch (Exception e) {
   						bfFade.getMetricEntity().set(retrivedFlag, "false");
   						LOG.INFO(this, "exception happens when sensor check for asset " + bfFade.getAssetId() + ","
   								+ e.getMessage());
   					} 
	       			
					return bfFade;
        	   }
        	};
        	
			futures.add(executor.submit(task));
        	
//			long start = System.currentTimeMillis();
//        	Future<Void> future = executor.submit(task);
//        	try {
//        		future.get(5, TimeUnit.MINUTES);
//				//LOG.INFO(this, "check sensor for asset: "+bfFade.getAssetId()+">>>total>>>take "+(System.currentTimeMillis()-start)/1000+" secs");
//        	}catch(Exception e) {
//        		LOG.INFO(this, "check sensor for asset: "+bfFade.getAssetId()+">>>timeout>>>take "+(System.currentTimeMillis()-start)/1000+" secs");
//        	}
		}
		
		executor.shutdown();
		boolean timedOut = false;
		boolean interrupted = false;
		try {
			if(!executor.awaitTermination(4, TimeUnit.HOURS)){
				timedOut = true;
				for(Future<BMCFade> future : futures){
					if(!future.isDone()){
						future.cancel(true);
					}
				}
				executor.shutdownNow();
				LOG.ERROR(HeatMapUtil.class, "sensor Executor timed out");
			}
        } catch (InterruptedException ex) {
			interrupted = true;
			Thread.currentThread().interrupt();
			for(Future<BMCFade> future : futures){
				future.cancel(true);
			}
			executor.shutdownNow();
	        }

		List<BMCFade> completedAssets = new ArrayList<>();
		int cancelledAssets = 0;
		int failedAssets = 0;
		int unfinishedAssets = 0;
		for(Future<BMCFade> future : futures){
			if(future.isCancelled()){
				cancelledAssets++;
			}else if(future.isDone()){
				try {
					completedAssets.add(future.get());
				} catch (Exception ex) {
					failedAssets++;
					LOG.ERROR(HeatMapUtil.class, "failed to get completed sensor result");
				}
			}else{
				unfinishedAssets++;
			}
		}
		LOG.INFO(this, String.format("sensor worker executor summary: assets=%s, submitted=%s, completed=%s, cancelled=%s, failed=%s, unfinished=%s, timedOut=%s, interrupted=%s, elapsedSeconds=%s",
				assets.size(), futures.size(), completedAssets.size(), cancelledAssets, failedAssets, unfinishedAssets,
				timedOut, interrupted, (System.currentTimeMillis() - collectionStartMillis) / 1000));
		cache(completedAssets);
		
	}
	
	
	
	//////////////////////////////
	public void bulkFetchSensorMetrics(List<BMCFade> assets, List<String> rateLimited, Map<String,String> reasonMap) {
		if (null == assets || assets.isEmpty())
			return;
		LOG.INFO(this, "proceed heatmap start on " + getComponetType() + " with size " + assets.size());

		ExecutorService executorService = PaasContext.newFixedThreadPool(100, 3000);
		for (final BMCFade bfFade : assets) {
			LOG.INFO(this, "fetch sensor for asset: " + bfFade.getAssetId() + ">>>start");
			executorService.submit(new Callable<Void>() {
				@Override
				public Void call() throws Exception {
					String retrivedFlag = MetricType.SENSOR_METRIC.getType() + RETRIEVED_FLAG;
					try {
						if (rateLimited == null || !rateLimited.contains(bfFade.getAssetId())) {
							if (StringUtils.isNotBlank(bfFade.getLomIp())) {
								long start = System.currentTimeMillis();
								boolean pingable = NetworkUtil.ping(bfFade.getLomIp(), 1);
								if (pingable) {
									LOG.DEBUG(this, "load sensor through ipmi for asset: " + bfFade.getAssetId());
									String checkTime = DateUtil.format(new Date());
									Map<String, List<SensorData>> filterComponentsMap = new HashMap<>();
									boolean isSensorloaded = false;
									String sku = bfFade.getSku();
									for (final SENSOR sensorItem : SENSOR.values()) {
										String sensors = null;
										if (sensorItem.equals(SENSOR.PSU)) {
											ExecutorService executor2 = Executors.newCachedThreadPool();
											Callable<String> task2 = new Callable<String>() {
												public String call() throws Exception {
													BufferedReader reader = null;
													BMCCommandList commandList = null;
													String result = null;
													try {
														try {
							    	            			DBAccess.updateNewDB("insert into reparo_lom_visit_log (asset_id) values ('"+bfFade.getAssetId()+"') ON DUPLICATE KEY UPDATE latest_date=now()");	    	            			
							    	            		} catch (Exception e) {
							    	            			LOG.ERROR(IPMIStatusAccess.class, "insert reparo_lom_visit_log error, "+e.getMessage());	    	            			
							    	            		}
														commandList = new BMCCommandList()
																.add(new BMCCommand.BMCSensorItemCheckCommand(bfFade,
																		sensorItem.getCode()));
														reader = commandList.excute();
														StringBuilder resultBuffer = new StringBuilder();
														String tmp = null;
														while ((tmp = reader.readLine()) != null) {
															resultBuffer.append(tmp).append("\n");
														}
														result = resultBuffer.toString();
													} catch (Exception e) {
														LOG.INFO(this, "check sensor for asset: >>>ipmi>>>"
																+ bfFade.getAssetId() + ">>>error>>>" + e.getMessage());
													} finally {
														if (null != commandList) {
															commandList.close();
														}
														if (reader != null) {
															try {
																reader.close();
															} catch (Exception oe) {
																LOG.DEBUG(LoadUtil.class, oe,
																		"Failure closing input stream");
															}
														}
													}
													return result;
												}
											};
											start = System.currentTimeMillis();
											Future<String> future = executor2.submit(task2);
											try {
												sensors = future.get(30, TimeUnit.SECONDS);
											} catch (Exception e) {
												future.cancel(true);
												LOG.ERROR(this, "check sensor for asset: " + bfFade.getAssetId()
														+ ">>>ipmi timeout>>>take "
														+ (System.currentTimeMillis() - start) / 1000 + " secs");
												break;
											}

											if (StringUtils.isBlank(sensors)
													|| StringUtils.startsWithIgnoreCase(sensors, "ERROR:")) {
												continue;
											}
											parseSensorData(sensors, sensorItem, checkTime, filterComponentsMap, sku);

											isSensorloaded = true;
										}
									}
									if (isSensorloaded) {
										start = System.currentTimeMillis();
										aggreateSensors(bfFade, filterComponentsMap);
										bfFade.getMetricEntity().set(retrivedFlag, String.valueOf(isSensorloaded));
									} else {										
										String reason = reasonMap.get(bfFade.getAssetId());
										EntityResult tresult = IndexManager.getInstance().tickets(IndexManager.getInstance().getMaster(), bfFade.getAssetId(), true);
										if (tresult != null && tresult.getTotalNum() > 0) {
											for (Entity ticket : tresult.getResult()) {
												String id = ticket.get("sctask_number");
												if(StringUtils.isBlank(id)) {
													id = ticket.get("id");
												}
												if(StringUtils.isNotBlank(id)) {
													reason = id;
													break;
												}											
											}
										}
										if(StringUtils.isNotBlank(reason)) {
											bfFade.getMetricEntity().set(retrivedFlag, "false (ipmi response timeout) ["+reason+"]");
										}else {
											bfFade.getMetricEntity().set(retrivedFlag, "false (ipmi response timeout)");
										}										
									}

								} else {
									String reason = reasonMap.get(bfFade.getAssetId());
									EntityResult tresult = IndexManager.getInstance().tickets(IndexManager.getInstance().getMaster(), bfFade.getAssetId(), true);
									if (tresult != null && tresult.getTotalNum() > 0) {
										for (Entity ticket : tresult.getResult()) {
											String id = ticket.get("sctask_number");
											if(StringUtils.isBlank(id)) {
												id = ticket.get("id");
											}
											if(StringUtils.isNotBlank(id)) {
												reason = id;
												break;
											}											
										}
									}
									if(StringUtils.isNotBlank(reason)) {
										bfFade.getMetricEntity().set(retrivedFlag, "false (lom ip not pingable) ["+reason+"]");
									}else {
										bfFade.getMetricEntity().set(retrivedFlag, "false (lom ip not pingable)");
									}
								}

							} else {
								bfFade.getMetricEntity().set(retrivedFlag, "false (no lom ip found in cms)");
							}
						} else {
							bfFade.getMetricEntity().set(retrivedFlag, "false (too frequent query)");
						}
					} catch (Exception e) {
						bfFade.getMetricEntity().set(retrivedFlag, "false (exception occured: " + e.getMessage() + ")");
						LOG.ERROR(this, "exception happens when sensor check for asset " + bfFade.getAssetId() + ","
								+ e.getMessage());
					}

					return null;
				}
			});

		}
		executorService.shutdown();
		try {
			executorService.awaitTermination(10, TimeUnit.MINUTES);
		} catch (Exception ex) {
			LOG.ERROR(this, "bulk assets sensor fetch timed out");
		}

	}
	
	
	
	//////////////////////////////
	
	
	public List<String> bulkCheckPSUFaults(List<BMCFade> assets) {
		if(null == assets || assets.isEmpty()) { 
			return null;
		}
		final List<String> passedAssets = new ArrayList<String>();
		String smcCommand = "pminfo |grep -a -e '^ \\[' -e '^ Status' |sed -e 's/^ Status.*|//' -e 's/^[[:space:]]*//'|sed 'N;s/\\n/|/'";
		try {
			List<String> fL = SKUHelper.getSMCSensorCheckList();
			String k = "";
			String p = "";
			String i = "";
			for (String f : fL) {
				k += "-e '" + f.substring(0, f.indexOf("=")).trim() + "' ";
				if (StringUtils.isBlank(p)) {
					p = f.substring(0, f.indexOf("=")).trim() + "\\|" + f.substring(f.indexOf("=") + 1).trim();
				} else {
					p += ("|" + f.substring(0, f.indexOf("=")).trim() + "\\|" + f.substring(f.indexOf("=") + 1).trim().replace(".", "\\."));
				}
				if (StringUtils.isBlank(i)) {
					i = f.substring(0, f.indexOf("=")).trim();
				} else {
					i += ("|" + f.substring(0, f.indexOf("=")).trim());
				}
			}
			if (StringUtils.isBlank(k)) {
				k = "-e 'Main Output Power'";
			}
			if (StringUtils.isBlank(p)) {
				p = "Main Output Power\\|0 W";
			}
			if (StringUtils.isBlank(i)) {
				i = "Main Output Power";
			}

			smcCommand = "pminfo |grep -a -e '^ \\[' -e '^ Status' " + k
					+ " |sed -e 's/^ Status.*|//' -e 's/\\s*|\\s*/\\n/' -e 's/^[[:space:]]*//'|sed 'N;s/\\n/|/'|awk '/^\\[/{print buf; print $0; buf=null} /^Main/{if(buf==null) buf=$0; else buf=buf OFS $0;} END{print buf}'|sed -zE 's/OK([^\\n]*\\n[^\\n]*("
					+ p + "))/ERROR\\1/g'|sed -E 's/^(" + i + ").*//' |sed '/^[[:space:]]*$/d'";
		} catch (Exception ignore) {}
		final String smcAddCheckCommand = smcCommand;
		
		
		ExecutorService executorService = PaasContext.newFixedThreadPool(150, 3000);		
		for(final BMCFade bfFade: assets){
		executorService.submit(new Callable<Void>() {
		@Override
		public Void call() throws Exception {
		String retrivedFlag = MetricType.SENSOR_METRIC.getType()+RETRIEVED_FLAG;
		try {
				if (StringUtils.isNotBlank(bfFade.getLomIp())) {
					long start = System.currentTimeMillis();
					boolean pingable = NetworkUtil.ping(bfFade.getLomIp(), 1);
					if (pingable) {		       					
						String checkTime = DateUtil.format(new Date());
						Map<String, List<SensorData>> filterComponentsMap = new HashMap<>();
						boolean isSensorloaded = false;
						String sku = bfFade.getSku();
						for(final SENSOR sensorItem : SENSOR.values() ){
							String sensors=null;									
							if(sensorItem.equals(SENSOR.PSU)){
								ExecutorService executor2 = Executors.newCachedThreadPool();
								Callable<String> task2 = new Callable<String>() {
									public String call() throws Exception{
										BufferedReader reader = null;
										BMCCommandList commandList =  null;
										String result = null;
										try {
											commandList = new BMCCommandList().add(new BMCCommand.BMCSensorItemCheckCommand(bfFade, sensorItem.getCode()));
											reader = commandList.excute();
											StringBuilder resultBuffer = new StringBuilder();
											String tmp = null;
											while ((tmp = reader.readLine()) != null) {
												resultBuffer.append(tmp).append("\n");
											}
											result = resultBuffer.toString();
										}catch(Exception e) {
										}finally {
											if (null != commandList) {
												commandList.close();
											}
											if (reader != null) {
												try {
													reader.close();
												} catch (Exception ignore) {}
											}
										}
										return result;
									}
								};
								start = System.currentTimeMillis();
								Future<String> future = executor2.submit(task2);
								try {
									sensors = future.get(15, TimeUnit.SECONDS);
								}catch(Exception e) {
									future.cancel(true);
									break;
								}
								
								if(StringUtils.isBlank(sensors) || StringUtils.startsWithIgnoreCase(sensors, "ERROR:")){
									continue;
								}
								parseSensorData(sensors, sensorItem, checkTime, filterComponentsMap, sku);
								try {
									if(sensorItem.equals(SENSOR.PSU) && StringUtils.containsIgnoreCase(sku, "-SMC-")) {
										String response = null;
										ExecutorService executor3 = Executors.newCachedThreadPool();
										Callable<String> task3 = new Callable<String>() {
											public String call() throws Exception{
												String response = bfFade.getBmc().exeSMCIPMICommand(smcAddCheckCommand, 40, 1);
												return response;
											}
										};
										start = System.currentTimeMillis();
										Future<String> future2 = executor3.submit(task3);
										try {
											response = future2.get(30, TimeUnit.SECONDS);
										}catch(Exception e) {
											future2.cancel(true);
										}
										
		
										start = System.currentTimeMillis();
										if(StringUtils.isNotBlank(response)) {
											LOG.INFO(this, "bulkRefreshPSUFaults for asset: "+bfFade.getAssetId()+">>>get ipmi sensor>>>"+response);
											String lines[] = response.split("\n");
									        if (null != lines && lines.length > 0) {
									            for (String line : lines) {
									            	if(StringUtils.containsIgnoreCase(line, "|")) {
									            		String pairs[] = line.split("\\|");
									            		if(pairs.length==2) {
									            			String key = pairs[0];
									            			String value = pairs[1];
									            			if(StringUtils.isNotBlank(key)) {
									            				SensorCollector.SensorData sData = new SensorCollector.SensorData("PSU", key, StringUtils.isNotBlank(value)?"Presence detected":"No Reading", StringUtils.isNotBlank(value)?value.trim().toLowerCase():"ns");
									                            sData.setCollectTime(DateUtil.format(new Date()));
									            				List<SensorCollector.SensorData> sensorDatas = null;
									            		        if(filterComponentsMap.containsKey("PSU")){
									            		            sensorDatas = filterComponentsMap.get("PSU");
									            		        }else{
									            		            sensorDatas = new ArrayList<>();
									            		        }
									            		        sensorDatas.add(sData);
									            		        filterComponentsMap.put("PSU", sensorDatas);
									            			}
									            		}
									            	}
		
									            }
									        }
										}
									}
								}catch(Exception ignore) {}
								
								isSensorloaded = true;
							}
						}
						if(isSensorloaded){						
							boolean allOK = false;
							List<SensorData> sDatas = filterComponentsMap.get("PSU");
							if(null != sDatas && !sDatas.isEmpty()){
								ArrayList<String> optionList = new ArrayList<String>();
								try {								
									Entity skuconfig = SKUHelper.getSkuSensorConfiguration(sku);
									List<Entity> componEntities = skuconfig
											.getChildren("ComponentConfigurations");
									if (null != componEntities && componEntities.size() != 0) {
										for (Entity comp : componEntities) {
											if (StringUtils.equalsIgnoreCase(comp.get("component"),
													"PSU")) {
												List<Entity> cpDetails = comp
														.getChildren("configurationDetails");
												if (null != cpDetails && cpDetails.size() != 0) {
													for (Entity it : cpDetails) {
														String option = it.get("value");
														if (StringUtils.isNotBlank(option)) {
															optionList.add(option);														
														}
													}
												}
											}
										}
									}
								} catch (Exception ignore) {}
								
								for(SensorData  sData : sDatas){
									String name = sData.getSensor();
									if(optionList.size()>0 && !StringUtils.containsIgnoreCase(optionList.toString(), name)) {
										continue;
									}								
									if(!isPSUSensorOK(sData, sDatas)) {
										allOK = false;
										break;
									}else {
										allOK = true;
									}
								}
								
								if(allOK) {
									passedAssets.add(bfFade.getAssetId());
								}
							}
						}
						bfFade.getMetricEntity().set(retrivedFlag, String.valueOf(isSensorloaded));
						
					} else {
						bfFade.getMetricEntity().set(retrivedFlag, "false");
					}
		
				} else {
					bfFade.getMetricEntity().set(retrivedFlag, "false");
				}
			} catch (Exception e) {
				bfFade.getMetricEntity().set(retrivedFlag, "false");				
			} 
			
			return null;
		}
		});
		
		}	
		executorService.shutdown();
		try {
			executorService.awaitTermination(10, TimeUnit.MINUTES);
		} catch (Exception ex) {
			LOG.ERROR(this, "bulk assets sensor fetch timed out");
		}
		return passedAssets;
		
	}
	
	
	//////////////////////////////
	
	public void bulkRefreshPSUFaults(List<BMCFade> assets, final boolean createNew) {
	if(null == assets || assets.isEmpty()) { 
		return;
	}
	LOG.INFO(this, "proceed bulkFetchAllSensorMetrics start on "+getComponetType()+" with size "+assets.size());
	String smcCommand = "pminfo |grep -a -e '^ \\[' -e '^ Status' |sed -e 's/^ Status.*|//' -e 's/^[[:space:]]*//'|sed 'N;s/\\n/|/'";
	try {
		List<String> fL = SKUHelper.getSMCSensorCheckList();
		String k = "";
		String p = "";
		String i = "";
		for (String f : fL) {
			k += "-e '" + f.substring(0, f.indexOf("=")).trim() + "' ";
			if (StringUtils.isBlank(p)) {
				p = f.substring(0, f.indexOf("=")).trim() + "\\|" + f.substring(f.indexOf("=") + 1).trim();
			} else {
				p += ("|" + f.substring(0, f.indexOf("=")).trim() + "\\|" + f.substring(f.indexOf("=") + 1).trim().replace(".", "\\."));
			}
			if (StringUtils.isBlank(i)) {
				i = f.substring(0, f.indexOf("=")).trim();
			} else {
				i += ("|" + f.substring(0, f.indexOf("=")).trim());
			}
		}
		if (StringUtils.isBlank(k)) {
			k = "-e 'Main Output Power'";
		}
		if (StringUtils.isBlank(p)) {
			p = "Main Output Power\\|0 W";
		}
		if (StringUtils.isBlank(i)) {
			i = "Main Output Power";
		}

		smcCommand = "pminfo |grep -a -e '^ \\[' -e '^ Status' " + k
				+ " |sed -e 's/^ Status.*|//' -e 's/\\s*|\\s*/\\n/' -e 's/^[[:space:]]*//'|sed 'N;s/\\n/|/'|awk '/^\\[/{print buf; print $0; buf=null} /^Main/{if(buf==null) buf=$0; else buf=buf OFS $0;} END{print buf}'|sed -zE 's/OK([^\\n]*\\n[^\\n]*("
				+ p + "))/ERROR\\1/g'|sed -E 's/^(" + i + ").*//' |sed '/^[[:space:]]*$/d'";
	} catch (Exception ignore) {}
	final String smcAddCheckCommand = smcCommand;
	
	
	ExecutorService executorService = PaasContext.newFixedThreadPool(150, 3000);		
	for(final BMCFade bfFade: assets){
	executorService.submit(new Callable<Void>() {
	@Override
	public Void call() throws Exception {
	String retrivedFlag = MetricType.SENSOR_METRIC.getType()+RETRIEVED_FLAG;
	try {
			if (StringUtils.isNotBlank(bfFade.getLomIp())) {
				long start = System.currentTimeMillis();
				boolean pingable = NetworkUtil.ping(bfFade.getLomIp(), 1);
				if (pingable) {		       					
					LOG.DEBUG(this, "load sensor through ipmi for asset: "+bfFade.getAssetId());
					String checkTime = DateUtil.format(new Date());
					Map<String, List<SensorData>> filterComponentsMap = new HashMap<>();
					boolean isSensorloaded = false;
					String sku = bfFade.getSku();
					for(final SENSOR sensorItem : SENSOR.values() ){
						String sensors=null;									
						if(sensorItem.equals(SENSOR.PSU)){
							ExecutorService executor2 = Executors.newCachedThreadPool();
							Callable<String> task2 = new Callable<String>() {
								public String call() throws Exception{
									BufferedReader reader = null;
									BMCCommandList commandList =  null;
									String result = null;
									try {
										commandList = new BMCCommandList().add(new BMCCommand.BMCSensorItemCheckCommand(bfFade, sensorItem.getCode()));
										reader = commandList.excute();
										StringBuilder resultBuffer = new StringBuilder();
										String tmp = null;
										while ((tmp = reader.readLine()) != null) {
											resultBuffer.append(tmp).append("\n");
										}
										result = resultBuffer.toString();
									}catch(Exception e) {
										LOG.INFO(this, "check sensor for asset: >>>ipmi>>>" + bfFade.getAssetId() + ">>>error>>>"+e.getMessage());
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
									return result;
								}
							};
							start = System.currentTimeMillis();
							Future<String> future = executor2.submit(task2);
							try {
								sensors = future.get(15, TimeUnit.SECONDS);
							}catch(Exception e) {
								future.cancel(true);
								LOG.ERROR(this, "check sensor for asset: "+bfFade.getAssetId()+">>>ipmi timeout>>>take "+(System.currentTimeMillis()-start)/1000+" secs");
								break;
							}
							
							if(StringUtils.isBlank(sensors) || StringUtils.startsWithIgnoreCase(sensors, "ERROR:")){
								LOG.INFO(this, "bulkRefreshPSUFaults for asset: "+bfFade.getAssetId()+">>>get sensor>>>null");
								continue;
							}else {
								LOG.INFO(this, "bulkRefreshPSUFaults for asset: "+bfFade.getAssetId()+">>>get sensor>>>"+sensors);
							}
							parseSensorData(sensors, sensorItem, checkTime, filterComponentsMap, sku);
							try {
								if(sensorItem.equals(SENSOR.PSU) && StringUtils.containsIgnoreCase(sku, "-SMC-")) {
									String response = null;
									ExecutorService executor3 = Executors.newCachedThreadPool();
									Callable<String> task3 = new Callable<String>() {
										public String call() throws Exception{
											String response = bfFade.getBmc().exeSMCIPMICommand(smcAddCheckCommand, 40, 1);
											return response;
										}
									};
									start = System.currentTimeMillis();
									Future<String> future2 = executor3.submit(task3);
									try {
										response = future2.get(30, TimeUnit.SECONDS);
										//LOG.INFO(this, "check sensor for asset: "+bfFade.getAssetId()+">>>smctool>>>take "+(System.currentTimeMillis()-start)/1000+" secs");
									}catch(Exception e) {
										future2.cancel(true);
										LOG.ERROR(this, "check sensor for asset: "+bfFade.getAssetId()+">>>smctool timeout>>>take "+(System.currentTimeMillis()-start)/1000+" secs");
									}
									
	
									start = System.currentTimeMillis();
									//LOG.INFO(this, "query smcipmitool for psu reading>>>" + bfFade.getAssetId()+">>>resp>>>"+response);
									if(StringUtils.isNotBlank(response)) {
										LOG.INFO(this, "bulkRefreshPSUFaults for asset: "+bfFade.getAssetId()+">>>get ipmi sensor>>>"+response);
										String lines[] = response.split("\n");
								        if (null != lines && lines.length > 0) {
								            for (String line : lines) {
								            	if(StringUtils.containsIgnoreCase(line, "|")) {
								            		String pairs[] = line.split("\\|");
								            		if(pairs.length==2) {
								            			String key = pairs[0];
								            			String value = pairs[1];
								            			if(StringUtils.isNotBlank(key)) {
								            				SensorCollector.SensorData sData = new SensorCollector.SensorData("PSU", key, StringUtils.isNotBlank(value)?"Presence detected":"No Reading", StringUtils.isNotBlank(value)?value.trim().toLowerCase():"ns");
								                            sData.setCollectTime(DateUtil.format(new Date()));
								            				List<SensorCollector.SensorData> sensorDatas = null;
								            		        if(filterComponentsMap.containsKey("PSU")){
								            		            sensorDatas = filterComponentsMap.get("PSU");
								            		        }else{
								            		            sensorDatas = new ArrayList<>();
								            		        }
								            		        sensorDatas.add(sData);
								            		        filterComponentsMap.put("PSU", sensorDatas);
								            		        //LOG.INFO(this, "query smcipmitool for psu reading>>>" + bfFade.getAssetId()+">>>set pairs>>>"+key+" | "+value);
								            			}
								            		}
								            	}
	
								            }
								        }
									}else {
										LOG.INFO(this, "bulkRefreshPSUFaults for asset: "+bfFade.getAssetId()+">>>get ipmi sensor>>>null");
									}
									//LOG.INFO(this, "check sensor for asset: >>>parse smctool>>>"+bfFade.getAssetId()+">>>take "+(System.currentTimeMillis()-start)/1000+" secs");
								}
							}catch(Exception ignore) {}
							
							isSensorloaded = true;
						}
					}
					if(isSensorloaded){						
						boolean allOK = false;
						List<SensorData> sDatas = filterComponentsMap.get("PSU");
						if(null != sDatas && !sDatas.isEmpty()){
							ArrayList<String> optionList = new ArrayList<String>();
							try {								
								Entity skuconfig = SKUHelper.getSkuSensorConfiguration(sku);
								List<Entity> componEntities = skuconfig
										.getChildren("ComponentConfigurations");
								if (null != componEntities && componEntities.size() != 0) {
									for (Entity comp : componEntities) {
										if (StringUtils.equalsIgnoreCase(comp.get("component"),
												"PSU")) {
											List<Entity> cpDetails = comp
													.getChildren("configurationDetails");
											if (null != cpDetails && cpDetails.size() != 0) {
												for (Entity it : cpDetails) {
													String option = it.get("value");
													if (StringUtils.isNotBlank(option)) {
														optionList.add(option);														
													}
												}
											}
										}
									}
								}
							} catch (Exception ignore) {}
							LOG.INFO(this, "bulkRefreshPSUFaults for asset: "+bfFade.getAssetId()+">>>sku options>>>"+optionList.toString());
							String message = "Sensor PSU with items [";
							
							for(SensorData  sData : sDatas){
								String name = sData.getSensor();
								String status = sData.getStatus();
								LOG.INFO(this, "bulkRefreshPSUFaults for asset: "+bfFade.getAssetId()+">>>get sensor>>>"+name+">>>"+status);
								if(optionList.size()>0 && !StringUtils.containsIgnoreCase(optionList.toString(), name)) {
									LOG.INFO(this, "bulkRefreshPSUFaults for asset: "+bfFade.getAssetId()+">>>option skip>>>"+name);
									continue;
								}								
								if(!isPSUSensorOK(sData, sDatas)) {
									LOG.INFO(this, "bulkRefreshPSUFaults for asset: "+bfFade.getAssetId()+">>>status fail>>>"+name+">>>"+status);
									message+=(name+"="+status+"("+sData.getValue()+"),");
									allOK = false;
									break;
								}else {
									allOK = true;
								}
							}
							if(StringUtils.endsWith(message, ",")) {
								message = message.substring(0, message.length()-1);
							}
							message += "] was abnormal during warmcache daily check.";
							if(allOK) {
								LOG.INFO(this, "bulkRefreshPSUFaults for asset: "+bfFade.getAssetId()+">>>recheck passed");
								int c = DBAccess.update("delete FROM reparo_asset_alert_event where sub_type='PSU' and assetid=?;", bfFade.getAssetId());
				    			LOG.INFO(this, "bulkRefreshPSUFaults for asset: "+bfFade.getAssetId()+">>>reset db success>>>"+c);
							}else {
								if(createNew) {
									List<PayloadRecord> r = DBAccess.query(PayloadRecord.class, "select assetid FROM reparo_asset_alert_event where sub_type='PSU' and assetid=?", bfFade.getAssetId());
									if(r==null || r.size()==0) {
										int c = DBAccess.update("insert into reparo_asset_alert_event (assetid,event_type,sub_type,faulty_type,faulty_message,status,batch_num ) values (?,'sensor','PSU','SENSOR_STATUS_ERROR',?,'Queued',1)", bfFade.getAssetId(),message);
						    			LOG.INFO(this, "bulkRefreshPSUFaults for asset: "+bfFade.getAssetId()+">>>insert db success>>>"+c+">>>"+message);
									}else {
										LOG.INFO(this, "bulkRefreshPSUFaults for asset: "+bfFade.getAssetId()+">>>psu alert already exists>>>");
									}
								}
							}
						}
					}
					bfFade.getMetricEntity().set(retrivedFlag, String.valueOf(isSensorloaded));
					
				} else {
					bfFade.getMetricEntity().set(retrivedFlag, "false");
				}
	
			} else {
				bfFade.getMetricEntity().set(retrivedFlag, "false");
			}
		} catch (Exception e) {
			bfFade.getMetricEntity().set(retrivedFlag, "false");
			LOG.ERROR(this, "exception happens when bulkFetchAllSensorMetrics check for asset " + bfFade.getAssetId() + ","
					+ e.getMessage());
		} 
		
		return null;
	}
	});
	
	}	
	executorService.shutdown();
	try {
	executorService.awaitTermination(10, TimeUnit.MINUTES);
	} catch (Exception ex) {
	LOG.ERROR(this, "bulk assets sensor fetch timed out");
	}
	
	}



//////////////////////////////
	
	
	public BMCFade internalLoadComponentMetrics(String assetId, SENSOR sensorItem) {
		if(StringUtils.isBlank(assetId)) {
			return null;
		}
		BMCFade bfFade = HeatMapUtil.loadAssetBMC(assetId);
		BMCCommandList commandList =  null;
			
		String retrivedFlag = this.getComponetType()+RETRIEVED_FLAG;
		if (StringUtils.isNotBlank(bfFade.getLomIp())) {
			boolean pingable = NetworkUtil.ping(bfFade.getLomIp(), 1);
			if (pingable) {
				LOG.DEBUG(this, "load sensor through ipmi for asset: "+bfFade.getAssetId());
				BufferedReader reader = null;
				try {
					String checkTime = DateUtil.format(new Date());
					Map<String, List<SensorData>> filterComponentsMap = new HashMap<>();
					boolean isSensorloaded = false;
					String sku = bfFade.getSku();
					
					String sensors;
					
					commandList = new BMCCommandList().add(new BMCCommand.BMCSensorItemCheckCommand(bfFade, sensorItem.getCode()));
					reader = commandList.excute();
					StringBuilder resultBuffer = new StringBuilder();
					String tmp = null;
					while((tmp = reader.readLine()) != null) {
						resultBuffer.append(tmp).append("\n");
					}
					sensors = resultBuffer.toString();
					//sensors = "VBAT             | 33h | lnr | 40.0 | 0.68 Volts";
				
					parseSensorData(sensors, sensorItem, checkTime, filterComponentsMap, sku);
					isSensorloaded = true;
					
					
					if(isSensorloaded){
						aggreateSensors(bfFade, filterComponentsMap);
					}
					bfFade.getMetricEntity().set(retrivedFlag, String.valueOf(isSensorloaded));
				} catch (Exception e) {
					bfFade.getMetricEntity().set(retrivedFlag, "false");
					LOG.INFO(this, "exception happens when sensor check for asset " + bfFade.getAssetId() + ","
							+ e.getMessage());
				} finally {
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
			} else {
				bfFade.getMetricEntity().set(retrivedFlag, "false");
			}

		} else {
			bfFade.getMetricEntity().set(retrivedFlag, "false");
		}

		return bfFade;
	}

	/**
	 * consolidate to be a most optimized one and produce alerts
	 * @param groupAssets
	 */
	private void cache(List<BMCFade> groupAssets){
		if(groupAssets.size() == 1){
			Entity metric = groupAssets.get(0).getMetricEntity();
			LOG.DEBUG(this, "individual asset cache "+metric.getName());
			getMetricCache().cache(metric.getName(), metric);
		}else{
			LOG.DEBUG(this, "batch metrics cache start");
			List<Entity> metricsList = new ArrayList<>();
			for(BMCFade bFade : groupAssets){
				Entity crEntity = bFade.getMetricEntity();
				metricsList.add(crEntity);
			}
			getMetricCache().batchCache(metricsList);
		}
		LOG.INFO(SensorCollector.class, String.format("cached  %s  metrics data ", groupAssets.size()));
	}
	
	/**
	 * 
	 * @param sensorRes
	 * @param sensor
	 * @param checkTime
	 */
	private void parseSensorData(String sensorRes,SENSOR sensor,String checkTime,Map<String, List<SensorData>> filterComponentsMap, String sku){
		AbstractSensorInterpreter interpreter = AbstractSensorInterpreter.getInterpreter(sensor,sku);
		interpreter.interpretSensorValue(sensorRes,checkTime,filterComponentsMap,sku);
	}

	private boolean isPSUSensorOK(SensorData sensorData, List<SensorData> sensorDatas) {
		boolean sensorOK = PSUSensorUtil.isHealthy(sensorData.getSensor(), sensorData.getStatus(), sensorData.getValue());
		if (!sensorOK || !StringUtils.endsWithIgnoreCase(sensorData.getSensor(), "_Status")) {
			return sensorOK;
		}

		String voutName = StringUtils.removeEndIgnoreCase(sensorData.getSensor(), "_Status") + "_VOUT";
		for (SensorData candidate : sensorDatas) {
			if (StringUtils.equalsIgnoreCase(candidate.getSensor(), voutName)) {
				return PSUSensorUtil.isHealthy(candidate.getSensor(), candidate.getStatus(), candidate.getValue());
			}
		}
		return true;
	}

	/**
	 * Aggregate all sensors 
	 * @param asset
	 * @param filterComponentsMap
	 */
	private void aggreateSensors(BMCFade asset, Map<String, List<SensorData>> filterComponentsMap) throws Exception {
		LOG.DEBUG(this, "aggreate sensor data "+asset.getAssetId());
		JsonObject sensors = new JsonObject();
		JsonObject totalSensorMetrics = new JsonObject();
		for(Map.Entry<String, List<SensorData>> entry : filterComponentsMap.entrySet()){
			String item = entry.getKey();
			JsonObject itemSensors = new JsonObject();
			List<SensorData> sDatas = entry.getValue();
			if(null != sDatas && !sDatas.isEmpty()){
				JsonArray sensorDetails = new JsonArray();
				//just load raw sensor data
				for(SensorData  sData : sDatas){
					JsonObject detail = new JsonObject();
					detail.addProperty("status", sData.getStatus());
					detail.addProperty("value", sData.getValue());
					detail.addProperty("name", sData.getSensor());
					detail.addProperty("checkTime", sData.getCollectTime());
					sensorDetails.add(detail);
					itemSensors.add(sData.getSensor(), detail);
				}
				sensors.add(item, sensorDetails);
				totalSensorMetrics.add(item, itemSensors);
			}
		}
		sensors.add(getComponetType()+COMPONENT_TOTAL_METRICS, totalSensorMetrics);
		asset.getMetricEntity().set(getComponetType(), sensors.toString());

		try {
//			if (asset.getAssetId().equals("ASSET00572438")) {
//				LOG.INFO(this, "start push sensor data, asset id is ASSET00572438, sensors size is "+ sensors.toString().length());
//				for (StackTraceElement ste : Thread.currentThread().getStackTrace()) {
//					LOG.INFO(this, "Before StackTraceElement ste" + ste.toString());
//				}
//				SherlockClient.pushSDRSensorToSherlock(asset, sensors.toString());
//				for (StackTraceElement ste : Thread.currentThread().getStackTrace()) {
//					LOG.INFO(this, "After StackTraceElement ste" + ste.toString());
//				}
//				LOG.INFO(this, "done push sensor data, asset id is ASSET00572438 ");
//			}
			SherlockClient.pushSDRSensorToSherlock(asset, sensors.toString());
		} catch (Exception e) {
			LOG.ERROR(this, "asset id is " + asset.getAssetId() + " push sensor data error. " + e.getMessage());
			for (StackTraceElement ste : e.getStackTrace()) {
				LOG.ERROR(this, "push sensor data error StackTraceElement ste" + ste.toString());
			}
		}
	}
	
	public static class SensorData{
		private String sensorType;
		private String sensor;
		private String value;
		private String status;
		private String collectTime;
		
		public SensorData(String type,String sensorName,String sensorValue,String currentStatus){
			sensorType = type;
			sensor = sensorName;
			value = sensorValue;
			status = currentStatus;
			if(StringUtils.equalsIgnoreCase(sensorType, "PSU")){
				if(StringUtils.containsIgnoreCase(value, "failure") || StringUtils.containsIgnoreCase(value, "Error")){
					status = MetricConstants.METRICS_ERROR;
				}
			}else if(StringUtils.equalsIgnoreCase(sensorType, "CPU")){
				if(StringUtils.containsIgnoreCase(value, "critical") || StringUtils.containsIgnoreCase(value, "Non-recoverable")){
					status = MetricConstants.METRICS_ERROR;
				}
			}else if(StringUtils.equalsIgnoreCase(sensorType, "HDD")){
				if(StringUtils.containsIgnoreCase(value, "Fault") || StringUtils.containsIgnoreCase(value, "Failed") || StringUtils.containsIgnoreCase(value, "Critical")|| StringUtils.containsIgnoreCase(value, "Failure")
						|| StringUtils.containsIgnoreCase(value, "Aborted")){
					status = MetricConstants.METRICS_ERROR;
				}
			}else if(StringUtils.equalsIgnoreCase(sensorType, "Memory")){
				if(StringUtils.containsIgnoreCase(value, "Uncorrectable") || StringUtils.containsIgnoreCase(value, "Memory Scrub Failed") || StringUtils.containsIgnoreCase(value, "Configuration Error")){
					status = MetricConstants.METRICS_ERROR;
				}
			}else if(StringUtils.equalsIgnoreCase(sensorType, "Battery")){
				if(StringUtils.containsIgnoreCase(value, "Failed") || StringUtils.containsIgnoreCase(value, "Low")){
					status = MetricConstants.METRICS_ERROR;
				}
			}
			LOG.DEBUG(this, "re-mapping sensor status when initial :"+currentStatus+" -> "+status);
		}
		
		public String getSensor() {
			return sensor;
		}

		public String getValue() {
			return value;
		}


		public String getStatus() {
			return status;
		}

		public String getCollectTime(){
			return collectTime;
		}
		
		public void setCollectTime(String collectTime){
			this.collectTime = collectTime;
		}
		
		public boolean isOk(){
			return StringUtils.isNotBlank(status)?status.equalsIgnoreCase("ok"):false;
		}
	}

	
	@Override
	protected void cleanup() {
		getMetricCache().cleanupCache();
	}
	
}
