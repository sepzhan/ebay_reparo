package com.ebay.cloud.reparo.heatmap.sel;

import java.io.BufferedReader;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.json.JSONArray;
import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.mongo.data.SelMetric;
import com.ebay.cloud.reparo.heatmap.MetricType;
import com.ebay.cloud.reparo.heatmap.base.Collector;
import com.ebay.cloud.reparo.heatmap.base.IMetricManager;
import com.ebay.cloud.reparo.heatmap.base.LockService;
import com.ebay.cloud.reparo.heatmap.base.MetricsStorage;
import com.ebay.cloud.reparo.heatmap.util.HeatMapUtil;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.index.LoadUtil;
import com.ebay.cloud.reparo.ipmi.BMC;
import com.ebay.cloud.reparo.ipmi.BMC.BMCFade;
import com.ebay.cloud.reparo.ipmi.BMCCommand;
import com.ebay.cloud.reparo.ipmi.BMCCommandList;
import com.ebay.cloud.reparo.payload.MongoStorageManager;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;
import com.ebay.cloud.reparo.util.ElasticSearchClient;
import com.ebay.cloud.reparo.util.LOG;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import org.json.JSONObject;


public class SELCollector extends Collector {
    
	private List<BMCFade> assets;
	
	public SELCollector( ) {
		super(MetricType.SEL_METRIC);
	}

	@Override
	public void wrapperAll() {

	}

	@Override
	public void wrapperTargets(List<String> targets) {
		assets = HeatMapUtil.loadAssetsBMC(targets);

	}
	
	public String collector(String assetid,String selResponse, String selTime) {
		String selTimeNew = null;
		try {
			IMetricManager selMetricManager = new SelManager();
			selMetricManager.setCollector(this);
			selMetricManager.setStorage(new MetricsStorage(MetricType.SEL_METRIC,new MongoStorageManager(),true));
			EntityResult sresult = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(), "asset:" + assetid.toLowerCase(), 1, false);
			if(null != sresult && sresult.getTotalNum() == 1) {
				Entity asset = sresult.getSingle();
				BMC bmc = new BMC(asset.get(StateConstants.RACKID), asset.getName(), asset.get(StateConstants.MANUFACTURER), 
	                    asset.get(StateConstants.MAC), asset.get(StateConstants.ETHMAC), null, null, null);
				selTimeNew = bmc.exeCommonIPMICommand("sel time get", 15, 2);
				if(StringUtils.isBlank(selTime)) {
					selTime = selTimeNew;
				}
				Date parsedDate = parseSelDate(selTime);
				Calendar calendar = Calendar.getInstance();
				Date currentDate = calendar.getTime();
				int deltaSeconds = (int)(currentDate.getTime() - parsedDate.getTime())/1000;
				if(StringUtils.isBlank(selResponse)) {
					selResponse = bmc.exeCommonIPMICommand("sel elist", 300, 2);		
				} 
				SelMetric sMetric = new SelMetric("sel",null,null);
				Set<String> tags = new HashSet<>();
				//LOG.INFO(this, "sel response for asset "+assetid+">>>"+selResponse);
				boolean needClean = selParser(bmc, selResponse, tags, sMetric, deltaSeconds);
				try {
					if(!needClean) {
						String response = bmc.exeCommonIPMICommand("sel info |grep -E -i 'overflow|percent'", 10, 2);
	        			if(StringUtils.containsIgnoreCase(response, "true") || StringUtils.containsIgnoreCase(response, "100%")){
	        				needClean = true;
	        				LOG.INFO(this, "sel log overflow detected for " + assetid+">>>"+response);
	        			}
					}
				}catch(Exception ignore) {}
				if(needClean) {					
					bmc.exeCommonIPMICommand("sel clear", 10, 2);
				}
				
				sMetric.setAssetid(assetid);
				sMetric.setTags(new ArrayList<>(tags));
				
				getMetricManager().getStorage().syncAssestsCache(Arrays.asList((Entity)sMetric));
				
			}
		} catch(Exception e) {
				e.printStackTrace();
		}
		return selTimeNew;
	}

	@Override
	public boolean initCollectorInternal() {
		return true;
	}

	@Override
	public void loadComponentMetrics() {
		if(null  == assets || assets.isEmpty()) return;
		long start = System.currentTimeMillis()/1000;
		final Map<String, List<BMCFade>> groups = splitGroups();
		LOG.INFO(this, "sel gathering running on instance "+PaasContext.getFQDN()+" with "+groups.size()+" groups");
		ExecutorService eService = PaasContext.newFixedThreadPool(150, 5000);
		List<Future<Void>> futures = new ArrayList<>(groups.size());
		/*
		try {
			ElasticSearchClient.getService().delete("sel_reparo_latest");
			LOG.INFO(this, "daily delete index sel_reparo_latest successfully");
		}catch(Exception ignore) {}
		*/
		Map<String, String> rackAZMap = StateServer.getInstance().getRackAZMap();
		int i = 0;
		for(final Map.Entry<String, List<BMCFade>> entry : groups.entrySet()){
			i++;
			final int j=i;
			Future<Void> future = eService.submit(new Callable<Void>() {
				public Void call() throws Exception {
					List<BMCFade> targets = entry.getValue();
					List<Entity> selMetrics= internalCollector(targets);					
					if(null != selMetrics && !selMetrics.isEmpty()){
						getMetricManager().getStorage().syncAssestsCache(selMetrics);

						// index dcts_sel_latest
						Date dateStart = new Date();
						try {
							SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd");
							String date = sdf.format(new Date());
							ArrayList<String> docs = new ArrayList<String>();
							
							for(Entity entity: selMetrics) {
								String assetid = null;
								LOG.INFO(this, "in sel doc for entity "+entity.getName());
								try {
									if(entity instanceof SelMetric){
										LOG.INFO(this, "in sel doc for asset "+assetid);
										SelMetric selMetric = (SelMetric)entity;
										JSONObject o = new JSONObject();
										assetid = selMetric.getAssetid();
										String sel = selMetric.getSelItems();
										if(StringUtils.isNotBlank(assetid) && StringUtils.isNotBlank(sel)) {
											EntityResult indexedResult = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(),
					        						"asset:" + assetid.toLowerCase(), 1, false);
											
											o.put("assetid", assetid);
											o.put("_id", assetid);
											o.put("timestamp", date);
											o.put("sel", sel);
											if(null != indexedResult && null != indexedResult.getSingle()){
												
												Entity indexedEntity = indexedResult.getSingle();
												o.put("region", StateServerUtil.getRackTLA(indexedEntity.get(StateConstants.RACKID)).toUpperCase());
												o.put("datacenter", StateServerUtil.getDataCenter(indexedEntity.get(StateConstants.RACKID)).toUpperCase());
												o.put("location", indexedEntity.get(StateConstants.LOCATION));
												o.put("az", StateServerUtil.getAvailabilityZone(indexedEntity.get(StateConstants.RACKID)).toUpperCase());
												o.put("rr", indexedEntity.get(StateConstants.RESERVED_RESOURCE));
												o.put("bmc_version", indexedEntity.get(StateConstants.BMCVERSION));
												o.put("bios_version", indexedEntity.get(StateConstants.BIOS_VERSION));
												o.put("healthstate", indexedEntity.get(StateConstants.HEALTHSTATUS));
												o.put("manufacturer", indexedEntity.get(StateConstants.MANUFACTURER));
												o.put("sku", indexedEntity.get(StateConstants.SKU));
												o.put("fqdn", indexedEntity.get(StateConstants.FQDN));
												o.put("computetype", indexedEntity.get(StateConstants.COMPUTETYPE));
											}
											
											docs.add(o.toString());
										}
									}
								}catch(Exception e) {
									LOG.ERROR(this, e,"error loading sel doc log for asset "+assetid);
								}
								
							}
							LOG.INFO(this, "sel doc size is "+docs.size());
//							try {
//								ElasticSearchClient.getService().delete("dcts_sel-*");
//							}catch(Exception ignore) {}
							ElasticSearchClient.getService().bulkIndex("dcts_sel_latest", "_doc", docs);
							
							Date dateEnd = new Date();
							LOG.INFO(this, String.format("dcts_sel_latest metrics collected>>>"+j+"/"+groups.size()+">>>size: "+selMetrics.size()+">>>take "+(dateEnd.getTime()-dateStart.getTime())/1000+" secs to complete"));
							
							
						}catch(Exception ignore) {}

						// index sel_reparo_latest
						Date dateStart2 = new Date();
						try {
							OffsetDateTime odt = OffsetDateTime.now();
							DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSSSSSXXX");
							String timestamp = odt.format(formatter);
							int docs_size = 0;

							LOG.INFO(this, "in sel new index selMetrics " + selMetrics);
							for(Entity sel_entity: selMetrics) {
								String asset_id = null;
								//LOG.INFO(this, "in sel new index doc for entity "+entity.getName());
								try {
									if(sel_entity instanceof SelMetric){
										SelMetric sel_metric = (SelMetric)sel_entity;
										asset_id = sel_metric.getAssetid();
										// LOG.INFO(this, "in sel new index doc for asset "+asset_id);
										String sel_items = sel_metric.getSelItems();
										if(StringUtils.isNotBlank(asset_id) && StringUtils.isNotBlank(sel_items)) {
											EntityResult indexedResult = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(),
													"asset:" + asset_id.toLowerCase(), 1, false);
											EntityResult entityResult = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(),
													"server*"+ asset_id, 1, true);

											JSONArray selArray = new JSONArray(sel_items);
											ArrayList<String> docsPerAsset = new ArrayList<>();
											for (int sel_index = 0; sel_index < selArray.length(); sel_index++) {
												JSONObject obj = new JSONObject();
												JSONObject selItem = selArray.getJSONObject(sel_index);
												String inputDateStr = selItem.optString("date", null);
												String sel_date = null;
												try {
													if (inputDateStr != null) {
														DateTimeFormatter inputFormatter = DateTimeFormatter.ofPattern("MM/dd/yyyy HH:mm:ss");
														LocalDateTime inputSelDateTime = LocalDateTime.parse(inputDateStr, inputFormatter);

														ZoneId zoneId = ZoneId.systemDefault();
														ZonedDateTime zonedDateTime = inputSelDateTime.atZone(zoneId);

														DateTimeFormatter outputFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSSSSSXXX");
														sel_date = zonedDateTime.format(outputFormatter);
													}
													String sensor = selItem.optString("sensor", "");
													String status = selItem.optString("status", "");

													// String formattedSelIndex = String.format("%06d", sel_index);
													Integer sel_id = Integer.valueOf(sel_index);
													String sel_id_hex = Integer.toHexString(sel_id);

													obj.put("asset_id", asset_id);
													obj.put("sel_date", sel_date);
													obj.put("sel_sensor", sensor);
													obj.put("sel_status", status);
													obj.put("sel_id", sel_id);
													obj.put("sel_id_hex", sel_id_hex);
													obj.put("_id", asset_id + "_" + sel_id + "_" + sel_date);
													obj.put("timestamp", timestamp);
													if(null != indexedResult && null != indexedResult.getSingle() && null != entityResult && null != entityResult.getSingle()) {
														Entity indexedEntity = indexedResult.getSingle();
														String rackId = indexedEntity.get(StateConstants.RACKID);
														String azFromMap = rackAZMap.get(rackId);

														Entity serverEntity = entityResult.getSingle();

														obj.put("region", StateServerUtil.getRackTLA(rackId).toUpperCase());
														obj.put("datacenter", StateServerUtil.getDataCenter(rackId).toUpperCase());
														obj.put("location", indexedEntity.get(StateConstants.LOCATION));
														obj.put("az", azFromMap != null ? azFromMap.toUpperCase() : "UNKNOWN");
														obj.put("rr_label", indexedEntity.get(StateConstants.RESERVED_RESOURCE));
														obj.put("bmc_version", indexedEntity.get(StateConstants.BMCVERSION));
														obj.put("bios_version", indexedEntity.get(StateConstants.BIOSVERSION));
														obj.put("healthstate", indexedEntity.get(StateConstants.HEALTHSTATUS));
														obj.put("manufacturer", indexedEntity.get(StateConstants.MANUFACTURER));
														obj.put("sku", indexedEntity.get(StateConstants.SKU));
														obj.put("fqdn", indexedEntity.get(StateConstants.FQDN));
														obj.put("computetype", indexedEntity.get(StateConstants.COMPUTETYPE));
														obj.put("fault_domain", indexedEntity.get(StateConstants.FAULTDOMAIN));
														obj.put("prod_ip", serverEntity.get(StateConstants.IP));
														obj.put("prod_fqdn", serverEntity.get(StateConstants.HOSTNAME));
														obj.put("bmc_ip", indexedEntity.get(StateConstants.LOMIP));
														obj.put("serial", indexedEntity.get(StateConstants.SERIAL));
													}
													docsPerAsset.add(obj.toString());
												} catch (Exception e) {
													LOG.ERROR(this,"error add sel log to docsPerAsset for asset "+asset_id + ", selItem "+selItem+", doc content " + docsPerAsset + " error message  "+e.getMessage());
												}
											}
											docs_size += docsPerAsset.size();
											if (!docsPerAsset.isEmpty()) {
												String finalAssetId = asset_id;
												try {
													ElasticSearchClient.getService().bulkIndex("sel_reparo_latest", "_doc", docsPerAsset);
													LOG.INFO(this, "bulk create index sel_reparo_latest succeed for asset " + finalAssetId + ", count: " + docs_size);
												} catch (Exception e) {
													LOG.ERROR(this, "bulk create index sel_reparo_latest failed for asset " + finalAssetId + ": " + e.getMessage());
												}
											}
										}
									}
								}catch(Exception e) {
									LOG.ERROR(this, e,"error loading sel_reparo_latest doc log for asset "+asset_id+ ": "+e.getMessage());
								}
							}
							LOG.INFO(this, "sel_reparo_latest: sel doc size is "+docs_size);

							Date dateEnd2 = new Date();
							LOG.INFO(this, String.format("sel_reparo_latest metrics collected>>>"+j+"/"+groups.size()+">>>size: "+selMetrics.size()+">>>take "+(dateEnd2.getTime()-dateStart2.getTime())/1000+" secs to complete"));
						}catch(Exception ignore) {}

					}
					LOG.INFO(this, String.format("All dcts_sel_latest and sel_reparo_latest metrics collected>>>"+j+"/"+groups.size()+">>>size: "+selMetrics.size()));
					return null;
				}
			});
			futures.add(future);
		}

		//eService.shutdown();
		try {
			eService.shutdown();
			eService.awaitTermination(6, TimeUnit.HOURS);
		} catch (Exception ex) {
            LOG.DEBUG(this, "Executor timed out");
        } finally {
        	eService.shutdownNow();
        	eService = null;
        }
		
//		for(Future<Void> f: futures){
//			try {
//				f.get(2, TimeUnit.HOURS);
//				LOG.INFO(this, String.format("sel metrics collected>>>"+(i++)+"/"+futures.size()));				
//			} catch (Exception e) {
//				LOG.ERROR(this, e,"error load sel logs");
//			} 
//		}
		LockService.getInstance().incrementKey(DistributionSELCollector.SEL_KEY);
		LOG.INFO(this, String.format("take %s secs to load sel logs for %s assets", System.currentTimeMillis()/1000 - start,assets.size()));
	}

	private Map<String, List<BMCFade>> splitGroups(){
		int groups = PaasContext.getIntProperty("heatmap.sel.groups", 300);
		String groupPrefix = "sel_group_";
		Map<String, List<BMCFade>> groupMap = new HashMap<>();
		for(int index = 0 ; index < assets.size() ; index++){
			BMCFade  bFade = assets.get(index);
			String groupName = groupPrefix+index%groups;
			if(groupMap.containsKey(groupName)){
				groupMap.get(groupName).add(bFade);
			}else{
				List<BMCFade> fades = new ArrayList<>();
				fades.add(bFade);
				groupMap.put(groupName, fades);
			}
		}
		return groupMap;
	}
	

	private List<Entity> internalCollector(List<BMCFade> targets){
		List<Entity> selMetrics = new ArrayList<>(targets.size());
		for(BMCFade bFade : targets){
			String key = bFade.getDHCPServer();
			if(!PaasContext.isProduction()){
				if(StringUtils.containsIgnoreCase(key, "eaz"))
					continue;
			}
			String assetid = bFade.getAssetId();
			BMCCommandList commandList = null;
			BufferedReader bmcResultReader = null;
			try {
				String tmp = null;
				commandList= new BMCCommandList().
						add(new BMCCommand.BmcFWVersionCommand(bFade)).
					    add(new BMCCommand.BmcSelTimeCheckCommand(bFade)).
					    add(new BMCCommand.BMCSelCheckCommand(bFade));

				String selResponse = "";
				bmcResultReader = commandList.excute();
				if (null == bmcResultReader) continue;
				
				String bmcVersion = bmcResultReader.readLine();
				String selTime = bmcResultReader.readLine();
				while ((tmp = bmcResultReader.readLine()) != null ) {
					selResponse += tmp + "\n";
				}
				LOG.INFO(this, String.format("bmcVersion %s, selTime %s", bmcVersion, selTime));
				//LOG.INFO(this, String.format("sel metrics collector>>>"+assetid+" sel response %s", selResponse));
				Date parsedDate = parseSelDate(selTime);
				Calendar calendar = Calendar.getInstance();
				Date currentDate = calendar.getTime();
				int deltaSeconds = (int)(currentDate.getTime() - parsedDate.getTime())/1000;
				Set<String> tags = new HashSet<>();
				SelMetric sMetric = new SelMetric("sel",null,null);
				sMetric.setAssetid(assetid);
				boolean needClean = selParser(null, selResponse,tags,sMetric,deltaSeconds);
				try {
					if(!needClean) {
						String response = bFade.getBmc().exeCommonIPMICommand("sel info |grep -E -i 'overflow|percent'", 10, 2);
	        			if(StringUtils.containsIgnoreCase(response, "true") || StringUtils.containsIgnoreCase(response, "100%")){
	        				needClean = true;
	        				LOG.INFO(this, "sel log overflow detected for " + assetid+">>>"+response);
	        			}
					}
				}catch(Exception ignore) {}
				if(needClean) {	
					EntityResult sresult = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(), "asset:" + assetid.toLowerCase(), 1, false);
					if(null != sresult && sresult.getTotalNum() == 1) {
						Entity asset = sresult.getSingle();
						BMC bmc = new BMC(asset.get(StateConstants.RACKID), asset.getName(), asset.get(StateConstants.MANUFACTURER), 
			                    asset.get(StateConstants.MAC), asset.get(StateConstants.ETHMAC), null, null, null);
						bmc.exeCommonIPMICommand("sel clear", 10, 2);
					}
				}
				sMetric.setBmcFMVersion(bmcVersion);
				sMetric.setTags(new ArrayList<>(tags));
				selMetrics.add(sMetric);
				LOG.INFO(this, "added latest sel log for asset " + assetid);
			} catch (Exception e) {
				LOG.ERROR(this, e,"error loading sel log for asset "+assetid);
			} finally {
				if (null != commandList) {
					commandList.close();
				}
				if (bmcResultReader != null) {
	                try {
	                	bmcResultReader.close();
	                } catch (Exception oe) {
	                    LOG.DEBUG(LoadUtil.class, oe, "Failure closing input stream");
	                }
	            }
			}
		}
		LOG.INFO(this, String.format("sel metrics collector>>> finised group size "+selMetrics.size()));
		return selMetrics;
	}
	
	
	private  Date parseSelDate(String selDateStr){
		SimpleDateFormat parser = new SimpleDateFormat("MM/dd/yyyy HH:mm:ss");
		try {
			return parser.parse(selDateStr);
		} catch (ParseException e) {
			//ignore
		}
		return null;
	}
	
	private String formatSelDate(Date selDate){
		SimpleDateFormat parser = new SimpleDateFormat("MM/dd/yyyy HH:mm:ss");
		return parser.format(selDate);
		
	}

	
	private boolean selParser(BMC bmc, String selResponse,Set<String> serachTags,SelMetric selMetric,int deltaSeconds){
		boolean needClean = false;
		if(StringUtils.isBlank(selResponse)) return needClean;
		String[] selEntries = selResponse.split("\n");
		JsonArray selArray = new JsonArray();
		Date lastEntry = null;
		LOG.DEBUG(this, String.format("delta secs %s", deltaSeconds));
		SimpleDateFormat simpleDateFormat = new SimpleDateFormat("MM/dd/yyyy HH:mm:ssXXX");
		String skuName = null;
		if(bmc!=null){
			Entity sku = StateServer.getInstance().skuOnAsset(bmc.getAssetId(), SOURCE.CMS);
			skuName = sku.getName();
		}
		HashSet<String> correctableDimmNames = new HashSet<String>();
		for(int i = 0 ; i < selEntries.length; i ++){
			try {
				String selRecord = selEntries[i];
				LOG.DEBUG(this, String.format("sel record %s", selRecord));
				String selValues[] = selRecord.split("\\|");
				if(selValues.length <5) continue;
				JsonObject selJson = new JsonObject();
				String logTime = selValues[1].trim()+" "+selValues[2].trim();
				Date parsedSelDate = parseSelDate(logTime);
				Calendar calendar0 = Calendar.getInstance();
				calendar0.setTime(parsedSelDate);
				Calendar calendar = Calendar.getInstance();
				calendar.setTime(parsedSelDate);
				calendar.add(Calendar.SECOND, deltaSeconds);
				// if sel log timestamp is after current timestamp for 1 year, then considering it's invalid item and ignore it
				if (calendar.getTime().after(new Date(System.currentTimeMillis() + 365 * 3600 * 24 * 1000L))) {
					continue;
				}
				if (calendar.getTime().after(new Date(System.currentTimeMillis() + 3600 * 24 * 1000L)) && calendar0.getTime().before(new Date(System.currentTimeMillis())) && calendar.getTime().before(new Date(System.currentTimeMillis() + 365 * 3600 * 24 * 1000L))) {
					calendar = calendar0;
				}
				String message = selValues[4].trim();
				//to handle 3c | 07/07/2019 | 06:17:07 | Memory ECC Uncorr Err | Uncorrectable ECC (UnCorrectable ECC |  DIMMB1) | Asserted
				if(selValues.length>=6 && StringUtils.containsIgnoreCase(selValues[5], "dimm")){
					message = message+" "+selValues[5].trim();
				}
				String sensorName = selValues[3].trim();
				
				
				try {
					boolean recent = calendar.getTime().after(new Date(System.currentTimeMillis()-(100*3600*24*1000L)));
					if (recent && (StringUtils.containsIgnoreCase(skuName, "G4-hyve")
							|| StringUtils.containsIgnoreCase(skuName, "G5-Hyve"))) {
						String value = sensorName + " " + message;
						if ((StringUtils.containsIgnoreCase(value, "correctable") || StringUtils.containsIgnoreCase(value, "Transition to Critical from less severe"))
								&& StringUtils.containsIgnoreCase(value, "memory")
								&& StringUtils.containsIgnoreCase(value, "#0x")) {
							if(StringUtils.containsIgnoreCase(value, "logging limit reached")){
								if (correctableDimmNames.size()>0) {
									sensorName += ("(" + correctableDimmNames.toString() + ")");
									
								}
							}else{
								String lineNumber = selValues[0];
								if (StringUtils.isNotBlank(lineNumber)) {
									String response = bmc.exeCommonIPMICommand(
											"sel get 0x" + lineNumber.trim(), 15, 2);
									if (StringUtils.containsIgnoreCase(response,
											"Event Data")) {
										String content = response.substring(StringUtils
												.indexOfIgnoreCase(response,
														"Event Data"));
										if (StringUtils.isNotBlank(content)) {
											Pattern pattern = Pattern.compile(
													".*a[01](\\d\\d\\d\\d).*",
													Pattern.DOTALL);
											Matcher m = pattern.matcher(content
													.toLowerCase());
											if (m.matches()) {
												String id = m.group(1);
												String dimmName = null;
												switch (id) {
												case "0000":
													dimmName = "DIMM A0";
													break;
												case "0001":
													dimmName = "DIMM A1";
													break;
												case "0008":
													dimmName = "DIMM B0";
													break;
												case "0009":
													dimmName = "DIMM B1";
													break;
												case "0010":
													dimmName = "DIMM C0";
													break;
												case "0011":
													dimmName = "DIMM C1";
													break;
												case "0018":
													dimmName = "DIMM D0";
													break;
												case "0019":
													dimmName = "DIMM D1";
													break;
												case "0040":
													dimmName = "DIMM E0";
													break;
												case "0041":
													dimmName = "DIMM E1";
													break;
												case "0048":
													dimmName = "DIMM F0";
													break;
												case "0049":
													dimmName = "DIMM F1";
													break;
												case "0050":
													dimmName = "DIMM G0";
													break;
												case "0051":
													dimmName = "DIMM G1";
													break;
												case "0058":
													dimmName = "DIMM H0";
													break;
												case "0059":
													dimmName = "DIMM H1";
													break;
												default:
													break;
												}
												if (dimmName != null) {
													sensorName += ("(" + dimmName + ")");
													if(!StringUtils.containsIgnoreCase(value, "uncorrectable") && !StringUtils.containsIgnoreCase(value, "Transition to Critical from less severe")){
														correctableDimmNames.add(dimmName);
													}
												}
											}
		
										}
		
									}
								}
							}
						}
	
					}else if (recent && (StringUtils.containsIgnoreCase(skuName, "DELL")
							&& !(StringUtils.containsIgnoreCase(skuName, "G1") || StringUtils.containsIgnoreCase(skuName, "G2") || StringUtils.containsIgnoreCase(skuName, "G3")))) {
						String value = sensorName + " " + message;
						if ((StringUtils.containsIgnoreCase(value, "correctable")
								|| StringUtils.containsIgnoreCase(value, "Transition to Critical from less severe"))
								&& StringUtils.containsIgnoreCase(value, "memory")
								&& !StringUtils.containsIgnoreCase(value, "dimm")) {
							if (StringUtils.containsIgnoreCase(value, "logging limit reached")) {
								if (correctableDimmNames.size() > 0) {
									sensorName += ("(" + correctableDimmNames.toString() + ")");
	
								}
							} else {
								String lineNumber = selValues[0];
								if (StringUtils.isNotBlank(lineNumber)) {
									String response = bmc.exeRacadmBiosCommand("--nocertwarn getsel|grep -A 3 "
											+ selValues[1].trim() + " |grep 'memory error'", 10, 1, null);
									if (StringUtils.containsIgnoreCase(response, "dimm")) {
										String content = response
												.substring(StringUtils.lastIndexOfIgnoreCase(response, "dimm"));
										if (StringUtils.isNotBlank(content)) {
											String dimmName = (content.endsWith(".")
													? content.substring(0, content.length() - 1)
													: content);
											if (dimmName != null) {
												sensorName += ("(" + dimmName + ")");
												if (!StringUtils.containsIgnoreCase(value, "uncorrectable")
														&& !StringUtils.containsIgnoreCase(value,
																"Transition to Critical from less severe")) {
													correctableDimmNames.add(dimmName);
												}
											}
										}
	
									}
	
								}
							}
						}
					}
	
					
				} catch (Exception ignore) {
				}
				
				
				
				
				selJson.addProperty("date", formatSelDate(calendar.getTime()));
				selJson.addProperty("sensor", sensorName);
				selJson.addProperty("status", message);
				selArray.add(selJson);
				if(StringUtils.containsIgnoreCase(message, "Failure") || StringUtils.containsIgnoreCase(message, "Error") 
						 || StringUtils.containsIgnoreCase(message, "Critical") || StringUtils.containsIgnoreCase(message, "Uncorrectable") 
						 || StringUtils.containsIgnoreCase(message, "Correctable ECC") || StringUtils.containsIgnoreCase(message, "logging limit reached") || StringUtils.containsIgnoreCase(message, "Transition to Critical from less severe")
						||StringUtils.containsIgnoreCase(message, "Fault")||StringUtils.containsIgnoreCase(message, "IERR")||StringUtils.containsIgnoreCase(sensorName+" "+message, "CATERR")||
						StringUtils.containsIgnoreCase(message, "Non-recoverable") || StringUtils.containsIgnoreCase(message, "lost") || StringUtils.containsIgnoreCase(message, "Throttled")
						|| StringUtils.containsIgnoreCase(message, "off-line") || StringUtils.containsIgnoreCase(message, "Watchdog") || (StringUtils.containsIgnoreCase(sensorName, "Battery") && (StringUtils.containsIgnoreCase(message, "Low") || StringUtils.containsIgnoreCase(message, "Failed")))){
					if(StringUtils.containsIgnoreCase(sensorName, "Battery") && (StringUtils.containsIgnoreCase(message, "Low") || StringUtils.containsIgnoreCase(message, "Failed"))){
						serachTags.add("Battery Low");
					}else {
						serachTags.add(message);
					}
				}
				
				try {
					lastEntry = calendar.getTime();				
				} catch (Exception e) {
					LOG.ERROR(this, e,"error parse logTime");
				}
				
				if(i==(selEntries.length-1)){
					
					if(StringUtils.containsIgnoreCase(message, "Log Full")) {
						needClean =  true;
					}
				}
			}catch(Exception ignore) {}
			
		}
			
		selMetric.setSelItems(selArray.toString());
		selMetric.setLatestItemDate(lastEntry);
		return needClean;
	}
	
	
	@Override
	protected void cleanup() {
		
	}
}
