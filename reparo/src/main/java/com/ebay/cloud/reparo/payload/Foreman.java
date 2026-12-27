package com.ebay.cloud.reparo.payload;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.DBAccess;
import com.ebay.cloud.reparo.ipmi.SPCCommonService;
import com.ebay.cloud.reparo.multisku.SKUReport;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;
import com.ebay.cloud.reparo.util.ConverterUtils;
import com.ebay.cloud.reparo.util.DateUtil;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.util.ProcessPayload;
import com.ebay.cloud.reparo.util.NetworkUtil.NetworkResponse;
import com.ebay.cloud.reparo.util.NetworkUtil.OpType;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;

import org.apache.commons.codec.binary.Base64;

/**
 * load and process payload from foreman/flask
 * 
 * @author lege
 *
 */
public class Foreman {
	

	public static Entity getPayloadFromSpc(SKUReport report, String spc, String rack, String assetid, String trigger) {
		Entity res = new Entity("spc_service", "latest_payload", "latest_payload");
		try {
			String payload = null;
			String last_report = null;
			String date = null;
			if (StringUtils.isBlank(spc)) {
				spc = SPCCommonService.spcEndpointByAssetId(assetid, null, "spc_fqdn");
				try {
					if (StringUtils.isBlank(spc)) {
						// fall over to rack level
						EntityResult spcResult = StateServer.getInstance().getPolicyGroupByRack(rack);
						if (null != spcResult) {
							for (Entity entity : spcResult.getResult()) {
								spc = SPCCommonService.spcEndpoint(entity);
								if(StringUtils.isNotBlank(spc)){
									LOG.INFO(Foreman.class, "loaded spc "+spc+" from rack level for asset :" + assetid);
									break;
								}
								
							}
						}
					}
					// fall over to old payload
					if(StringUtils.isBlank(spc)){
						StorageManager storageManager = StorageFactory.createStorageManager();
						PayloadPersistService persistService = new DefaultPayloadPersist(storageManager);
						PayloadRecord payloadRecord = persistService.loadAssetLatestPayload(assetid);
						if (null != payloadRecord) {
							
							String factsyaml = payloadRecord.getPayload();
							ProcessPayload converter = new ProcessPayload(factsyaml);
							String rawSpc = converter.getSpcEpUrl();
							if(StringUtils.isNotBlank(rawSpc)){
								if (!rawSpc.startsWith("http"))
									rawSpc = "https://" + rawSpc;
								if (!rawSpc.endsWith("8443") && !rawSpc.endsWith("8443/"))
									rawSpc = rawSpc + ":8443";
								spc = rawSpc;
								LOG.INFO(Foreman.class, "loaded spc "+spc+" from old payload for asset:"+assetid);
							}
							
						}
					}
				} catch (Exception ignore) {}
			}
			if (StringUtils.isNotBlank(spc)) {
				spc = spc.substring(0, spc.lastIndexOf(":"));
				LOG.DEBUG(Foreman.class, "load payload from foreman with spc :" + spc);
				EntityResult networkResult = StateServer.getInstance().interfacesOnAsset(assetid, SOURCE.CMS);
				String authKey = new String(
						Base64.encodeBase64((PaasContext.getProperty("foreman.smart.api.username", "reparo") + ":"
								+ PaasContext.getProperty("foreman.smart.api.password")).getBytes()));
				JsonParser jsonParser = new JsonParser();
				if (null != networkResult && networkResult.getTotalNum() != 0) {
					for (Entity networkcontroller : networkResult.getResult()) {
						String macAddress = "mac" + networkcontroller.get("resourceId").replace(":", "").toLowerCase();
						String url = spc + PaasContext.getProperty("foreman.payload.uri", "/api/v2/discovered_hosts")
								+ "/" + macAddress;
						String refreshurl = url + "/refresh_facts";
						try {
							LOG.INFO(Foreman.class,
									"refresh facts first and then load payload,refresh url is " + refreshurl);
							
							try {
								String sql = String.format("insert into reparo_refresh_facts_log (asset_id, spc, caller) values ('%s','%s','%s')", assetid, spc, trigger);            		
			        			DBAccess.updateNewDB2(sql);
			            	}catch(Exception ignore) {}
							
							NetworkResponse refreshResp = NetworkUtil.performForeman(refreshurl, null, OpType.PUT, authKey,
									NetworkUtil.FOREMAN_PAYLOADQUERY_TIMEOUT, true);
							
							Thread.sleep(30000);
							
							NetworkResponse resp = NetworkUtil.performForeman(url, null, OpType.GET, authKey,
									NetworkUtil.FOREMAN_PAYLOADQUERY_TIMEOUT, true);
														
							LOG.DEBUG(Foreman.class, "resp is "+resp.getBody());
							if (null != resp) {
								LOG.INFO(Foreman.class, "successfully load payload from foreman with spc url "+url);
								String body = resp.getBody();
								JsonObject pyJsonObject = jsonParser.parse(body).getAsJsonObject();
								JsonObject facts = null;
								if(pyJsonObject.has("facts_hash")){
									facts = pyJsonObject.get("facts_hash").getAsJsonObject();
									last_report = pyJsonObject.get("last_report").getAsString().replace("UTC", "");
								}else if(pyJsonObject.has("discovered_host")){
									JsonObject discoveredJsonObject = pyJsonObject.get("discovered_host").getAsJsonObject();
									 if(discoveredJsonObject.has("facts_hash")){
										 facts = discoveredJsonObject.get("facts_hash").getAsJsonObject();
										 last_report = discoveredJsonObject.get("last_report").getAsString().replace("UTC", "");
									 }else if(discoveredJsonObject.has("host")){
										 facts = discoveredJsonObject.get("host").getAsJsonObject().get("facts_hash").getAsJsonObject();
										 last_report = discoveredJsonObject.get("host").getAsJsonObject().get("last_report").getAsString().replace("UTC", "");
									 }
								}

								if (null != facts) {
									date = facts.get("date").getAsString().replace("-0700", "").trim();
									if(StringUtils.isBlank(last_report)){
										LOG.INFO(Foreman.class, "no reported date found in the payload: "+assetid);
										last_report = DateUtil.formatLocal(new Date(System.currentTimeMillis()));
									}else{
										last_report = last_report.trim();
										Calendar calendar = Calendar.getInstance();
										calendar.add(Calendar.DAY_OF_MONTH, -PaasContext.getIntProperty("payload.foreman.outofdate.days", 7));
										Date last_reportDate = DateUtil.parse(last_report);
										if(last_reportDate.before(calendar.getTime())){
											LOG.ERROR(Foreman.class, String.format("payload last update date is %s and aged payload from foreman for asset %s", last_report,assetid));
											continue;
										}
									}
									// facts is not a primitive type, can not
									// use getAsString()
									LOG.DEBUG(Foreman.class,
											"find payload for asset:" + assetid + " from foreman, break");
									payload = ConverterUtils.convertToYamlString(facts.toString());
									LOG.INFO(Foreman.class, String.format("loaded payload from foreman for asset %s and reported date is %s", assetid,last_report));
									break;
								}

							}
						} catch (Exception e) {
							LOG.ERROR(Foreman.class, e, "failure query foreman:" + e.getMessage());
						}
					}
				}

			}

			if (StringUtils.isNotBlank(payload)) {
				if (PaasContext.getBooleanProperty("payload.persist.enable", false)) {
					StorageManager storageManager = StorageFactory.createStorageManager();
					PayloadPersistService persistService = new DefaultPayloadPersist(storageManager);
					boolean result = persistService.persistPayload(new PayloadRecord(rack, assetid, payload, last_report));
					LOG.INFO(Foreman.class, "persist payload which comes from foreman,result:" + result+ " for asset "+assetid);
				}
				res.set("reportDateString", date);
				res.set("payload", payload);
				return res;
			} else {
				LOG.DEBUG(Foreman.class, "can not get spc endpoint for asset:" + assetid + ", try to load from minios");
			}

		} catch (Exception e) {
			LOG.ERROR(Foreman.class, "failure load payload for asset:" + assetid+","+e.getMessage());
		}

		return null;
	}
	
	
	
	/**
	 * remove assets from Foreman discovery hosts list to avoid looping assets
	 * @param assets
	 * @return
	 * @throws Exception 
	 */
	public static List<Boolean> removeAssetsFromDiscoverlist(List<String> assets) throws Exception{
		if ( null  == assets ) return new ArrayList<>();
		List<Boolean> result = new ArrayList<>();
		StorageManager storageManager = StorageFactory.createStorageManager();
		PayloadPersistService persistService = new DefaultPayloadPersist(storageManager);
		for(String assetid : assets){
			boolean del = false;
			PayloadRecord payloadRecord = persistService.loadAssetLatestPayload(assetid);
			String spc = null;
			if (null != payloadRecord) {
				String factsyaml = payloadRecord.getPayload();
				ProcessPayload converter = new ProcessPayload(factsyaml);
				String rawSpc = converter.getSpcEpUrl();
				
				if(StringUtils.isNotBlank(rawSpc)){
					LOG.INFO(Foreman.class, String.format("loaded spc %s from payload for asset %s", rawSpc,assetid));
					if (!rawSpc.startsWith("http"))
						rawSpc = "https://" + rawSpc;
					spc = rawSpc;
				}
				if(StringUtils.isNotBlank(spc)){
					LOG.INFO(Foreman.class, String.format("spc url is %s for asset %s",spc,assetid));
					String authKey = new String(
							Base64.encodeBase64((PaasContext.getProperty("foreman.smart.api.username", "reparo") + ":"
									+ PaasContext.getProperty("foreman.smart.api.password")).getBytes()));
					EntityResult networkResult = StateServer.getInstance().mainInterfaceOnAsset(assetid, SOURCE.CMS);
					if (null != networkResult && networkResult.getTotalNum()  == 1){
						Entity mainInf = networkResult.getSingle();
						String macAddress = "mac" + mainInf.get("resourceId").replace(":", "").toLowerCase();
						String deleteUrl = spc + PaasContext.getProperty("foreman.payload.uri", "/api/v2/discovered_hosts")
								+ "/" + macAddress;
						int max_retry = PaasContext.getIntProperty("loopAsset.max.retry", 3);
						int index = 0;
						// add RETRY mechanism to solve legacy Foreman records.
						while(index < max_retry){
							index += 1;
							NetworkResponse getResponse = NetworkUtil.performForeman(deleteUrl, null, OpType.DELETE, authKey,
									NetworkUtil.FOREMAN_PAYLOADQUERY_TIMEOUT, false);
							if(null != getResponse){
								LOG.DEBUG(Foreman.class, String.format("response of deleting asset %s from Foreman is %s",assetid, getResponse.getBody()));
								JsonParser jsonParser = new JsonParser();
								JsonObject verifyResult = jsonParser.parse(getResponse.getBody()).getAsJsonObject();
								if (verifyResult.has("error")){
									String errorMsg = verifyResult.get("error").getAsJsonObject().get("message").getAsString();
									if(StringUtils.containsIgnoreCase(errorMsg, "discovered_host not found")){
										del = true;
										break;
									}
								}
							}else{
								del = true;
								break;
							}
						}
						
						if (del){
							LOG.INFO(Foreman.class, String.format("after %s attempts, deleted %s from Foreman discover list with url %s",index,assetid, deleteUrl));
						}
					}
				}
			}
			
			result.add(new Boolean(del));
			if (!PaasContext.isProduction())
				break;
		}
		return result;
	}
}
