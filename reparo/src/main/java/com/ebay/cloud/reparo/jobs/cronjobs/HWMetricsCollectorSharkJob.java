package com.ebay.cloud.reparo.jobs.cronjobs;

import java.math.BigDecimal;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;

import org.apache.commons.dbutils.ResultSetHandler;
// import org.apache.commons.codec.binary.Base64;
import org.apache.commons.lang.StringUtils;
import org.apache.http.entity.StringEntity;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.XStreamReader;
import com.ebay.cloud.reparo.bm.management.DefaultPerfromRequest;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.DBAccess;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.ipmi.BMC;
import com.ebay.cloud.reparo.ipmi.MiniOSIPMITool;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobsCronManager;
import com.ebay.cloud.reparo.salt.SaltManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobException;
import com.ebay.cloud.reparo.scheduler.SchedulerJob;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.util.DateUtil;
import com.ebay.cloud.reparo.util.EmailClient;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.util.NetworkUtil.OpType;
import com.ebay.cloud.reparo.util.PropertyExpander;
import com.sun.jersey.api.client.Client;
import com.sun.jersey.api.client.ClientResponse;
import com.sun.jersey.api.client.config.ClientConfig;
import com.sun.jersey.api.client.config.DefaultClientConfig;

import net.sf.json.JSONObject;

public class HWMetricsCollectorSharkJob extends CronJob implements SchedulerJob {
	private static SchedulerManager scheduler = SchedulerManager.getInstance();
	public static final String OWNER = JobsCronManager.JOB_HWMETRICSCOLLECTOR;

	private static class NewDbBatchStatement {
		private final List<String> batchSqls = new ArrayList<String>();

		public void addBatch(String sql) {
			batchSqls.add(sql);
		}

		public boolean executeBatch() {
			try {
				for (String sql : batchSqls) {
					int rowsUpdated = DBAccess.updateNewDB(sql);
					if (rowsUpdated <= 0) {
						throw new Exception("Failure updating metrics by sql batch.");
					}
				}
				return true;
			} catch (Exception e) {
				LOG.ERROR(NewDbBatchStatement.class, e, "Failure updating metrics by sql batch.");
				return false;
			} finally {
				batchSqls.clear();
			}
		}

		public void close() {
			// no-op to keep original call-site structure
		}
	}

	String healthyFilter = "computetype:=Warm Cache";

	// String authuser = PaasContext.getProperty("diagnostics.autorun.username");
	// String authpass = PaasContext.getProperty("diagnostics.autorun.password");

	HashMap<String, String> assetRackMap = new HashMap<String, String>();

	// Reuse shared DBAccess buffered batch helper to keep behavior consistent across jobs.

	@Override
	public void execute(ExecutionContext ctx) throws JobException {
		LOG.INFO(this, "Warm cache audit Shark fired by " + ctx.getJobId().toString());

		CronContext cronContext = null;

		try {
			cronContext = new CronContext(ctx, scheduler);
		} catch (final Exception e) {
			throw new JobException("Failure initializing CronContext", e);
		}

		if (!isValid(ctx, cronContext, JobsCronManager.JOB_HWMETRICSCOLLECTOR)) {
			return;
		}

		final JSONObject jsonResult = cronContext.getJsonResult();

		long start = (new Date()).getTime() / 1000;
		jsonResult.put(JobConstants.START_TIME, start);
		LOG.INFO(this, "Start HWMetricsCollectorSharkJob at " + start);

//////////////////        
		List<String> nodeServer = new LinkedList<>();
		List<String> warmCache = new LinkedList<>();

		ExecutorService executor = PaasContext.newFixedThreadPool(100, 90000);
		List<Future<Void>> futures = new ArrayList<Future<Void>>();
		EntityResult sresult = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(),"server*", 999999, true);
		if (sresult != null && sresult.getTotalNum() > 0) {
			for (final Entity e : sresult.getResult()) {
				LOG.INFO(this, "start to scan instance>>> " + e.getName());
				
				
				
				futures.add(executor.submit(new Callable<Void>() {
					public Void call() throws Exception {
						NewDbBatchStatement statement = null;

						String asset = null;
						String fqdn = null;
						try {
							String hostname = e.getName();
							asset = e.get(StateConstants.ASSETID);
							String rackid = e.get(StateConstants.RACKID);
							fqdn = e.getName();
							String computeip = e.get(StateConstants.IP);
							String computeType = e.get(StateConstants.COMPUTETYPE);
							String cos = e.get(StateConstants.CLASS_OF_SERVICE);
							if (StringUtils.containsIgnoreCase(fqdn, "tess")) {
								String url = "http://" + fqdn + ":10556/metrics";
								String resp = null;
								Client client = null;
								ClientConfig config = new DefaultClientConfig();
								client = Client.create(config);
								client.setConnectTimeout(1000);
								client.setReadTimeout(1000);
								ClientResponse response = client.resource(url).get(ClientResponse.class);
								if ((response.getStatus() == 201 || response.getStatus() == 200)) {
									resp = response.getEntity(String.class);
									if (StringUtils.isNotBlank(resp)) {
										statement = new NewDbBatchStatement();

										String[] res = resp.split("\n");

										int count = 0;
										for (String r : res) {											
											if (StringUtils.startsWithIgnoreCase(r, "node_problem_detector_disk_attribute")) {
												count++;
											}
										}

										if(count<1500) {



											////////
											HashMap<String, String> vMap = new HashMap<String, String>();
											for (String r : res) {
												if (StringUtils.startsWithIgnoreCase(r,
														"node_problem_detector_disk_info")) {
													String msg = r.substring(r.indexOf("{"), r.indexOf("}")) + "}";
													String value = r.substring(r.indexOf("}")+1).trim();
													JSONObject json = JSONObject.fromObject(msg);
													String device = "";
													try{
														device = (String) json.get("device");
													}catch(Exception ignore) {}
													
													String rr = null; //Model_Family=Toshiba HK4R Series SSD,Device_Model=TOSHIBA THNSN81Q92CSE,Serial_Number=X7DS10BITHYT,Firmware_Version=8EET6103
													try {
														rr = json.getString("disk_info");
														json = JSONObject.fromObject("{\""+rr.replaceAll("=", "\"=\"").replaceAll(",", "\",\"")+"\"}");
													}catch(Exception ignore) {}
													
													String Device_Model = "";
													try{
														Device_Model = (String) json.get("Device_Model");
													}catch(Exception ignore) {}
													
													String Serial_Number = "";
													try{
														Serial_Number = (String) json.get("Serial_Number");
													}catch(Exception ignore) {}
													String SMART_overall_health = "";
													try{
														SMART_overall_health = StringUtils.equalsIgnoreCase(value, "0")?"PASSED":"FAILED";
													}catch(Exception ignore) {}
													if (StringUtils.isNotBlank(device)) {
														vMap.put(device, Serial_Number + "__" + Device_Model + "__"
																+ SMART_overall_health);
													}
												}
											}
											
											///////////////////
											HashMap<String, String> rawMap = new HashMap<String, String>();
											HashMap<String, String> worstMap = new HashMap<String, String>();
											for (String r : res) {
												try {
													if (StringUtils.startsWithIgnoreCase(r,
															"node_problem_detector_disk_attribute")) {
														String msg = r.substring(r.indexOf("{"), r.indexOf("}")) + "}";
														JSONObject json = JSONObject.fromObject(msg);
														String device = (String) json.get("device");
														String id = (String) json.get("ID");
														String name = (String) json.get("ATTRIBUTE_NAME");
														if(StringUtils.endsWith(name, "_raw")) {
															String value = r.substring(r.indexOf("}")+1).trim();
															if(StringUtils.containsIgnoreCase(value, "e+")){
																value = new BigDecimal(value).longValue()+"";
															}
															if (StringUtils.isNotBlank(id) && StringUtils.isNotBlank(device) && StringUtils.isNotBlank(value)) {
																rawMap.put(device+"_"+id, value);
															}
														}else if(StringUtils.endsWith(name, "_worst")) {
															String value = r.substring(r.indexOf("}")+1).trim();
															if (StringUtils.isNotBlank(id) && StringUtils.isNotBlank(device) && StringUtils.isNotBlank(value)) {
																worstMap.put(device+"_"+id, value);
															}
														}													
													}
												}catch(Exception ignore) {}
											}
											///////////////////
											
											for (String r : res) {
												try {
													if (StringUtils.startsWithIgnoreCase(r,
															"node_problem_detector_disk_attribute")) {
														String msg = r.substring(r.indexOf("{"), r.indexOf("}")) + "}";
														JSONObject json = JSONObject.fromObject(msg);
														String name = (String) json.get("ATTRIBUTE_NAME");
														if(!StringUtils.endsWith(name, "_raw") && !StringUtils.endsWith(name, "_worst")) {
															String id = (String) json.get("ID");
															String device = (String) json.get("device");
															
															String rawvalue = "";
															String worst = "";
															try {
																rawvalue = rawMap.get(device+"_"+id);
															}catch(Exception ignore) {}
															try {
																worst = worstMap.get(device+"_"+id);
															}catch(Exception ignore) {}
															if(StringUtils.isBlank(rawvalue)) {
																rawvalue = "";
															}
															if(StringUtils.isBlank(worst)) {
																worst = "";
															}
															
															String value = r.substring(r.indexOf("}")+1).trim();
															value=value+"##"+rawvalue+"##"+worst;
															//String value = (String) json.get("VALUE");
															if (StringUtils.isNotBlank(device)) {
																String v = vMap.get(device);
																String sn = "";
																String module = "";
																if(StringUtils.isNotBlank(v)) {
																	String[] vs = StringUtils.splitByWholeSeparatorPreserveAllTokens(v, "__");
																	sn = vs[0];
																	module = vs[1];
																}
																// String SMART_overall_health = vs[2];
																// boolean sr =
																// StringUtils.containsIgnoreCase(SMART_overall_health, "pass");
																if (StringUtils.isNotBlank(sn) && StringUtils.isNotBlank(id)
																		&& StringUtils.isNotBlank(value)) {
																	statement.addBatch(
																			"insert into reparo_asset_hw_metrics (asset_id, type, sn, label, module, attr_id, attr_name, latest_value, latest_date, history) "
																					+ "values ('" + asset + "','disk','" + sn
																					+ "','" + device + "','" + module + "','"
																					+ id + "','" + name + "','" + value
																					+ "',DATE_FORMAT(NOW(),'%y%m%d'),CONCAT(DATE_FORMAT(NOW(),'%y%m%d'),'>','"
																					+ value + "',';'))"
																					+ " ON DUPLICATE KEY UPDATE "
																					+ " latest_value = '" + value
																					+ "', latest_date = DATE_FORMAT(NOW(),'%y%m%d'), history = CONCAT(history, DATE_FORMAT(NOW(),'%y%m%d'),'>','"
																					+ value + "',';')");
																}
															}
														}
	
													} else if (StringUtils.startsWithIgnoreCase(r,
															"node_problem_detector_nvme_attribute")) {
														String msg = r.substring(r.indexOf("{"), r.indexOf("}")) + "}";
														JSONObject json = JSONObject.fromObject(msg);
														String device = (String) json.get("device");
														String attr = (String) json.get("attr");
														String attrId = null;
														String value = r.substring(r.indexOf("}") + 1).trim();
														
														
														if(StringUtils.equalsIgnoreCase(attr, "percentageused")) {
															attr = "lifeUsed";
															attrId = "500";
														}else if(StringUtils.equalsIgnoreCase(attr, "criticalwarning")) {
															attr = "Critical Warning";
															attrId = "501";
														}else if(StringUtils.equalsIgnoreCase(attr, "temperature")) {
															attr = "Temperature";
															attrId = "502";
														}else if(StringUtils.equalsIgnoreCase(attr, "availablespare")) {
															attr = "Available Spare";
															attrId = "503";
														}else if(StringUtils.equalsIgnoreCase(attr, "dataunitsread")) {
															attr = "Data Units Read";
															attrId = "504";
														}else if(StringUtils.equalsIgnoreCase(attr, "dataunitswrite")) {
															attr = "Data Units Written";
															attrId = "505";
														}else if(StringUtils.equalsIgnoreCase(attr, "poweronhours")) {
															attr = "Power On Hours";
															attrId = "506";
														}else if(StringUtils.equalsIgnoreCase(attr, "unsafeshutdowns")) {
															attr = "Unsafe Shutdowns";
															attrId = "507";
														}else if(StringUtils.equalsIgnoreCase(attr, "mediadataintegrityerrors")) {
															attr = "Media and Data Integrity Errors";
															attrId = "508";
														}else if(StringUtils.equalsIgnoreCase(attr, "errorLogs")) {
															attr = "Error Information Log Entries";
															attrId = "509";
														}else if(StringUtils.equalsIgnoreCase(attr, "warningtemperaturetime")) {
															attr = "Warning Comp Temperature Time";
															attrId = "510";
														}else if(StringUtils.equalsIgnoreCase(attr, "criticaltemperaturetime")) {
															attr = "Critical Comp Temperature Time";
															attrId = "511";
														}
														
														if (StringUtils.isNotBlank(device)) {
															String v = vMap.get(device);
															String sn = "";
															String module = "";
															if(StringUtils.isNotBlank(v)) {
																String[] vs = StringUtils.splitByWholeSeparatorPreserveAllTokens(v, "__");
																sn = vs[0];
																module = vs[1];
															}
															
															if (StringUtils.isNotBlank(sn)
																	&& StringUtils.isNotBlank(value) && StringUtils.isNotBlank(attrId)) {
																statement.addBatch(
																		"insert into reparo_asset_hw_metrics (asset_id, type, sn, label, module, attr_id, attr_name, latest_value, latest_date, history) "
																				+ "values ('" + asset + "','disk','" + sn
																				+ "','" + device + "','" + module
																				+ "','"+attrId+"','"+attr+"','" + value
																				+ "',DATE_FORMAT(NOW(),'%y%m%d'),CONCAT(DATE_FORMAT(NOW(),'%y%m%d'),'>','"
																				+ value + "',';'))"
																				+ " ON DUPLICATE KEY UPDATE "
																				+ " latest_value = '" + value
																				+ "', latest_date = DATE_FORMAT(NOW(),'%y%m%d'), history = CONCAT(history, DATE_FORMAT(NOW(),'%y%m%d'),'>','"
																				+ value + "',';')");
															}
														}
	
													}else if (StringUtils.startsWithIgnoreCase(r,
															"node_problem_detector_disk_read_write_error")) {
														String msg = r.substring(r.indexOf("{"), r.indexOf("}")) + "}";
														JSONObject json = JSONObject.fromObject(msg);
														String device = (String) json.get("device");													
														String value = r.substring(r.indexOf("}") + 1).trim();
														String attrId = "512";
														String attr = "read_write_error_count";
														if (StringUtils.isNotBlank(device)) {
															String v = vMap.get(device);
															String sn = "";
															String module = "";
															if(StringUtils.isNotBlank(v)) {
																String[] vs = StringUtils.splitByWholeSeparatorPreserveAllTokens(v, "__");
																sn = vs[0];
																module = vs[1];
															}
															
															if (StringUtils.isNotBlank(sn)
																	&& StringUtils.isNotBlank(value) && StringUtils.isNotBlank(attrId)) {
																statement.addBatch(
																		"insert into reparo_asset_hw_metrics (asset_id, type, sn, label, module, attr_id, attr_name, latest_value, latest_date, history) "
																				+ "values ('" + asset + "','disk','" + sn
																				+ "','" + device + "','" + module
																				+ "','"+attrId+"','"+attr+"','" + value
																				+ "',DATE_FORMAT(NOW(),'%y%m%d'),CONCAT(DATE_FORMAT(NOW(),'%y%m%d'),'>','"
																				+ value + "',';'))"
																				+ " ON DUPLICATE KEY UPDATE "
																				+ " latest_value = '" + value
																				+ "', latest_date = DATE_FORMAT(NOW(),'%y%m%d'), history = CONCAT(history, DATE_FORMAT(NOW(),'%y%m%d'),'>','"
																				+ value + "',';')");
															}
														}
	
													}else if (StringUtils.startsWithIgnoreCase(r,
															"node_problem_detector_disk_bad_block")) {
														String msg = r.substring(r.indexOf("{"), r.indexOf("}")) + "}";
														JSONObject json = JSONObject.fromObject(msg);
														String device = (String) json.get("device");													
														String value = r.substring(r.indexOf("}") + 1).trim();
														String attrId = "513";
														String attr = "bad_block_error_count";
														if (StringUtils.isNotBlank(device)) {
															String v = vMap.get(device);
															String sn = "";
															String module = "";
															if(StringUtils.isNotBlank(v)) {
																String[] vs = StringUtils.splitByWholeSeparatorPreserveAllTokens(v, "__");
																sn = vs[0];
																module = vs[1];
															}
															
															if (StringUtils.isNotBlank(sn)
																	&& StringUtils.isNotBlank(value) && StringUtils.isNotBlank(attrId)) {
																statement.addBatch(
																		"insert into reparo_asset_hw_metrics (asset_id, type, sn, label, module, attr_id, attr_name, latest_value, latest_date, history) "
																				+ "values ('" + asset + "','disk','" + sn
																				+ "','" + device + "','" + module
																				+ "','"+attrId+"','"+attr+"','" + value
																				+ "',DATE_FORMAT(NOW(),'%y%m%d'),CONCAT(DATE_FORMAT(NOW(),'%y%m%d'),'>','"
																				+ value + "',';'))"
																				+ " ON DUPLICATE KEY UPDATE "
																				+ " latest_value = '" + value
																				+ "', latest_date = DATE_FORMAT(NOW(),'%y%m%d'), history = CONCAT(history, DATE_FORMAT(NOW(),'%y%m%d'),'>','"
																				+ value + "',';')");
															}
														}
	
													}else if (StringUtils.startsWithIgnoreCase(r,
															"node_problem_detector_disk_kernel_error")) {
														String msg = r.substring(r.indexOf("{"), r.indexOf("}")) + "}";
														JSONObject json = JSONObject.fromObject(msg);
														String device = (String) json.get("device");													
														String value = r.substring(r.indexOf("}") + 1).trim();
														String attrId = "514";
														String attr = "kernel_error_count";
														if (StringUtils.isNotBlank(device)) {
															String v = vMap.get(device);
															String sn = "";
															String module = "";
															if(StringUtils.isNotBlank(v)) {
																String[] vs = StringUtils.splitByWholeSeparatorPreserveAllTokens(v, "__");
																sn = vs[0];
																module = vs[1];
															}
															
															if (StringUtils.isNotBlank(sn)
																	&& StringUtils.isNotBlank(value) && StringUtils.isNotBlank(attrId)) {
																statement.addBatch(
																		"insert into reparo_asset_hw_metrics (asset_id, type, sn, label, module, attr_id, attr_name, latest_value, latest_date, history) "
																				+ "values ('" + asset + "','disk','" + sn
																				+ "','" + device + "','" + module
																				+ "','"+attrId+"','"+attr+"','" + value
																				+ "',DATE_FORMAT(NOW(),'%y%m%d'),CONCAT(DATE_FORMAT(NOW(),'%y%m%d'),'>','"
																				+ value + "',';'))"
																				+ " ON DUPLICATE KEY UPDATE "
																				+ " latest_value = '" + value
																				+ "', latest_date = DATE_FORMAT(NOW(),'%y%m%d'), history = CONCAT(history, DATE_FORMAT(NOW(),'%y%m%d'),'>','"
																				+ value + "',';')");
															}
														}
	
													}else if (StringUtils.startsWithIgnoreCase(r,
															"node_problem_detector_disk_media_error")) {
														String msg = r.substring(r.indexOf("{"), r.indexOf("}")) + "}";
														JSONObject json = JSONObject.fromObject(msg);
														String device = (String) json.get("device");													
														String value = r.substring(r.indexOf("}") + 1).trim();
														String attrId = "515";
														String attr = "media_error_count";
														if (StringUtils.isNotBlank(device)) {
															String v = vMap.get(device);
															String sn = "";
															String module = "";
															if(StringUtils.isNotBlank(v)) {
																String[] vs = StringUtils.splitByWholeSeparatorPreserveAllTokens(v, "__");
																sn = vs[0];
																module = vs[1];
															}
															
															if (StringUtils.isNotBlank(sn)
																	&& StringUtils.isNotBlank(value) && StringUtils.isNotBlank(attrId)) {
																statement.addBatch(
																		"insert into reparo_asset_hw_metrics (asset_id, type, sn, label, module, attr_id, attr_name, latest_value, latest_date, history) "
																				+ "values ('" + asset + "','disk','" + sn
																				+ "','" + device + "','" + module
																				+ "','"+attrId+"','"+attr+"','" + value
																				+ "',DATE_FORMAT(NOW(),'%y%m%d'),CONCAT(DATE_FORMAT(NOW(),'%y%m%d'),'>','"
																				+ value + "',';'))"
																				+ " ON DUPLICATE KEY UPDATE "
																				+ " latest_value = '" + value
																				+ "', latest_date = DATE_FORMAT(NOW(),'%y%m%d'), history = CONCAT(history, DATE_FORMAT(NOW(),'%y%m%d'),'>','"
																				+ value + "',';')");
															}
														}
	
													}
												} catch (Exception e) {
													LOG.ERROR(e,
															"error db insert on tess metrics :" + asset + e.getMessage());
												}
											}
											for (String device : vMap.keySet()) {
												try {
													String v = vMap.get(device);
													String sn = "";
													String module = "";
													String SMART_overall_health = "";
													if(StringUtils.isNotBlank(v)) {
														String[] vs = StringUtils.splitByWholeSeparatorPreserveAllTokens(v, "__");
														sn = vs[0];
														module = vs[1];
														SMART_overall_health = vs[2];
													}
													String status = null;
													try {
														if (StringUtils.containsIgnoreCase(SMART_overall_health,
																"PASSED")) {
															status = "ok";
														} else if (StringUtils.isNotBlank(SMART_overall_health)
																&& !StringUtils.containsIgnoreCase(SMART_overall_health,
																		"n/a")) {
															status = "failed";
														}
													} catch (Exception ignore) {
													}
	
													if (StringUtils.isNotBlank(sn) && StringUtils.isNotBlank(status)) {
														statement.addBatch(
																"insert into reparo_asset_hw_metrics (asset_id, type, sn, label, module, attr_id, attr_name, latest_value, latest_date, history) "
																		+ "values ('" + asset + "','disk','" + sn + "','"
																		+ device + "','" + module + "','-1','smartStatus','"
																		+ status
																		+ "',DATE_FORMAT(NOW(),'%y%m%d'),CONCAT(DATE_FORMAT(NOW(),'%y%m%d'),'>','"
																		+ status + "',';'))" + " ON DUPLICATE KEY UPDATE "
																		+ " latest_value = '" + status
																		+ "', latest_date = DATE_FORMAT(NOW(),'%y%m%d'), history = CONCAT(history, DATE_FORMAT(NOW(),'%y%m%d'),'>','"
																		+ status + "',';')");
													}
	
												} catch (Exception e) {
													LOG.ERROR(e,
															"error db insert on tess metrics :" + asset + e.getMessage());
												}
											}
	
											/////////
										
										}
									}
								
									
									
									
								}

							}

						} catch (Exception e) {
							LOG.ERROR(this, e, "Failure querying tess metrics on assetid>>>" + asset +" with fqdn>>>"+fqdn+">>>"+ e.getMessage());
						} finally {
							try {
								if(statement!=null) {
									boolean success = statement.executeBatch();
									if (!success) {
										LOG.ERROR(this, "Failure executing db batch on tess metrics for assetid>>>" + asset);
									}
								} 
							}catch (Exception ignore) {}
							if(null != statement){
								try {
									statement.close();
								} catch (Exception e) {

								}
							}
						}
						return null;
					}
				}));

			}
			
			try {
				executor.shutdown();
				executor.awaitTermination(10, TimeUnit.HOURS);
			} catch (Exception ignore) {

			} finally {
				executor.shutdownNow();
			}

		}
		
		final long tessdone = (new Date()).getTime() / 1000;
        LOG.INFO(this, "HWMetricsCollectorSharkJob tess done take "+(tessdone-start)/60+" minutes");

		executor = PaasContext.newFixedThreadPool(150, 90000);
		futures = new ArrayList<Future<Void>>();
		EntityResult assetList = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(), "asset*",
				999999, true);
		final EntityResult warmCacheList = assetList.applyFilter(healthyFilter, false);
		for (int i = 0; i < warmCacheList.getResult().size(); i++) {
			final String asset = warmCacheList.getResult().get(i).getName();
			final String lomIP = warmCacheList.getResult().get(i).get(StateConstants.LOMIP);
			final String ethmac = warmCacheList.getResult().get(i).get(StateConstants.ETHMAC);
			if (StringUtils.isBlank(ethmac) || StringUtils.equalsIgnoreCase(ethmac, "n/a")
					|| StringUtils.equalsIgnoreCase(ethmac, "null")) {
				LOG.INFO(this, "ethmac is null, continue with >>> " + i + "(" + asset + ")");
				continue;
			}
			final String manufacturer = warmCacheList.getResult().get(i).get(StateConstants.MANUFACTURER);
			final String mac = warmCacheList.getResult().get(i).get(StateConstants.MAC);
			final String rackId = warmCacheList.getResult().get(i).get(StateConstants.RACKID);
			LOG.INFO(this, "start to scan >>> " + i + "(" + asset + ")");
			final int index = i;
			futures.add(executor.submit(new Callable<Void>() {
				public Void call() throws Exception {
					NewDbBatchStatement statement = null;
					try {

						BMC bmc = new BMC(rackId, asset, manufacturer, mac, ethmac, null, null, null);
						if (StringUtils.isNotBlank(lomIP)) {
							bmc.setLomIp(lomIP);
						}
						String ethip = bmc.getETHMACIP();
						if (StringUtils.isBlank(ethip) || StringUtils.equalsIgnoreCase(ethip, "n/a")
								|| StringUtils.equalsIgnoreCase(ethip, "null")) {
							LOG.INFO(this, "hwmetrics "+index+">>>ethip is null on asset>>" + asset);
							return null;
						}
						MiniOSIPMITool miniostool = new MiniOSIPMITool(lomIP, ethip);
						Boolean saltIsOnline = SaltManager.getInstance().miniosIsOnline(asset);

						boolean sshMinios = false;
						boolean success = false;
						if (saltIsOnline) {
							LOG.INFO(this, "hwmetrics "+index+">>>salt is online @" + ethip + " on " + asset);
							int retry = 1;
							while (retry > 0) {
								String response = null;
								try {
									response = SaltManager.getInstance().runLocalShortJob(asset, "git_clone.sh",
											"gitclone https://git.vip.ebay.com/dca master hw-diag", 30);
								} catch (Exception ignore) {
								}
								if (!StringUtils.isBlank(response) && response.contains("done.")) {									
									success = true;
									break;
								} else {
									try {
										response = miniostool.sshMiniosExec("./git_clone.sh",
												"gitclone https://git.vip.ebay.com/dca master hw-diag", 30, false);
										if (!StringUtils.isBlank(response) && response.contains("done.")) {											
											success = true;
											break;
										}
									} catch (Exception ignore) {
									}
								}

								String command = "ls";
								String args = "./hw-diag/hw-diagnose.sh";
								response = null;
								try {
									response = SaltManager.getInstance().runNormalCommandShortJob(asset, command, args,
											10);
								} catch (Exception ignore) {
								}

								if (!StringUtils.isBlank(response) && response.contains("hw-diagnose.sh")
										&& !response.toLowerCase().contains("no such file or directory")) {
									LOG.INFO(this, "git clone completed successfully.");
									success = true;
									break;
								}

								retry--;
								try {
									if (retry > 0) {
										Thread.sleep(60 * 1000);
									}
								} catch (InterruptedException e) {
									e.printStackTrace();
								}
							}

							if (!success) {								
								LOG.INFO(this, "hwmetrics "+index+">>>git clone failed due to salt job failed");
							}else {
								LOG.INFO(this, "hwmetrics "+index+">>>git clone success");
							}
						} else {
							LOG.INFO(this, "hwmetrics "+index+">>>salt is not available, fail over to ssh @" + ethip + " on " + asset);

							String resp = miniostool.sshMiniosExec("ls", "", 5, false);							
							if (StringUtils.isBlank(resp) || resp.startsWith("CONNERROR") || resp.startsWith("ERROR")) {
								
							} else {
								sshMinios = true;
								int retry = 1;
								while (retry > 0) {

									String response = miniostool.sshMiniosExec("./git_clone.sh",
											"gitclone https://git.vip.ebay.com/dca master hw-diag", 30, false);
									if (!StringUtils.isBlank(response) && response.contains("done.")) {										
										success = true;
										break;
									}

									String command = "ls";
									String args = "./hw-diag/hw-diagnose.sh";

									response = miniostool.sshMiniosExec(command, args, 10, false);
									if (!StringUtils.isBlank(response)
											&& !StringUtils.containsIgnoreCase(response, "ERROR")
											&& response.contains("hw-diagnose.sh")
											&& !response.toLowerCase().contains("no such file or directory")) {										
										success = true;
										break;
									}

									retry--;
									try {
										if (retry > 0) {
											Thread.sleep(60 * 1000);
										}
									} catch (InterruptedException e) {
										e.printStackTrace();
									}
								}

								

							}
							if (success) {								
								LOG.INFO(this, "hwmetrics "+index+">>>git clone success");
							}else {
								LOG.INFO(this, "hwmetrics "+index+">>>git clone failed due to salt not online and ssh minios failover failed."+resp);
							}

						}

						if (success) {
							String command = "./hw-diag/disk/diskHealthcheck.sh";
							String args = "";
							String resp = null;

							if (sshMinios) {
								resp = miniostool.sshMiniosExec(command, args, 150, false);								
							} else {
								try {
									resp = SaltManager.getInstance().runNormalCommandShortJob(asset, command, args,
											150);
								} catch (Exception ignore) {
								}
								if (StringUtils.isBlank(resp)) {
									resp = miniostool.sshMiniosExec(command, args, 150, false);									
								}
							}
							if (StringUtils.isBlank(resp) || resp.trim().startsWith("[Failure]")) {
								LOG.INFO(this, "hwmetrics "+index+">>>disk check failed with response: " + resp);
							} else {
								statement = new NewDbBatchStatement();

								LOG.INFO(this, "hwmetrics "+index+">>>check succeed");
								net.sf.json.JSONArray lifeList = null;
								try {
									lifeList = JSONObject.fromObject(resp).getJSONObject("disk_check_result")
											.getJSONArray("life_used");
								} catch (Exception ignore) {
								}
								HashMap<String, String> diskLifeMap = new HashMap<String, String>();
								if (lifeList != null) {
									LOG.INFO(this, "life_used detected for : " + asset);
									for (int k = 0; k < lifeList.size(); k++) {
										JSONObject life = lifeList.getJSONObject(k);
										String disk = null;
										try {
											disk = life.getString("disk");
										} catch (Exception ignore) {
										}
										String used = null;
										try {
											used = life.getString("percentage used");
										} catch (Exception ignore) {
										}
										if (StringUtils.isNotBlank(disk)) {
											diskLifeMap.put(disk, used);
										}
									}
								} else {
									LOG.INFO(this, "life_used not detected for : " + asset);
								}
								
								/////////////////
								
								net.sf.json.JSONArray cw = null;
								try {
									cw = JSONObject.fromObject(resp).getJSONObject("disk_check_result")
											.getJSONArray("cw");
								} catch (Exception ignore) {
								}
								HashMap<String, String> cwMap = new HashMap<String, String>();
								if (cw != null) {
									LOG.INFO(this, "cw detected for : " + asset);
									for (int k = 0; k < cw.size(); k++) {
										JSONObject life = cw.getJSONObject(k);
										String disk = null;
										try {
											disk = life.getString("disk");
										} catch (Exception ignore) {
										}
										String used = null;
										try {
											used = life.getString("Critical Warning");
											used = Integer.parseInt(used.substring(2), 16)+"";
										} catch (Exception ignore) {
										}
										if (StringUtils.isNotBlank(disk)) {
											cwMap.put(disk, used);
										}
									}
								} else {
									LOG.INFO(this, "cw not detected for : " + asset);
								}
								
								net.sf.json.JSONArray tp = null;
								try {
									tp = JSONObject.fromObject(resp).getJSONObject("disk_check_result")
											.getJSONArray("tp");
								} catch (Exception ignore) {
								}
								HashMap<String, String> tpMap = new HashMap<String, String>();
								if (tp != null) {
									LOG.INFO(this, "tp detected for : " + asset);
									for (int k = 0; k < tp.size(); k++) {
										JSONObject life = tp.getJSONObject(k);
										String disk = null;
										try {
											disk = life.getString("disk");
										} catch (Exception ignore) {
										}
										String used = null;
										try {
											used = life.getString("Temperature");
											used = used.replace("Celsius", "").trim();
										} catch (Exception ignore) {
										}
										if (StringUtils.isNotBlank(disk)) {
											tpMap.put(disk, used);
										}
									}
								} else {
									LOG.INFO(this, "tp not detected for : " + asset);
								}
								
								net.sf.json.JSONArray as = null;
								try {
									as = JSONObject.fromObject(resp).getJSONObject("disk_check_result")
											.getJSONArray("as");
								} catch (Exception ignore) {
								}
								HashMap<String, String> asMap = new HashMap<String, String>();
								if (as != null) {
									LOG.INFO(this, "as detected for : " + asset);
									for (int k = 0; k < as.size(); k++) {
										JSONObject life = as.getJSONObject(k);
										String disk = null;
										try {
											disk = life.getString("disk");
										} catch (Exception ignore) {
										}
										String used = null;
										try {
											used = life.getString("Available Spare");
										} catch (Exception ignore) {
										}
										if (StringUtils.isNotBlank(disk)) {
											asMap.put(disk, used);
										}
									}
								} else {
									LOG.INFO(this, "as not detected for : " + asset);
								}
								
								net.sf.json.JSONArray dur = null;
								try {
									dur = JSONObject.fromObject(resp).getJSONObject("disk_check_result")
											.getJSONArray("dur");
								} catch (Exception ignore) {
								}
								HashMap<String, String> durMap = new HashMap<String, String>();
								if (dur != null) {
									LOG.INFO(this, "dur detected for : " + asset);
									for (int k = 0; k < dur.size(); k++) {
										JSONObject life = dur.getJSONObject(k);
										String disk = null;
										try {
											disk = life.getString("disk");
										} catch (Exception ignore) {
										}
										String used = null;
										try {
											used = life.getString("Data Units Read");
											used = used.substring(0, used.indexOf("[")).trim().replaceAll(",", "");
										} catch (Exception ignore) {
										}
										if (StringUtils.isNotBlank(disk)) {
											durMap.put(disk, used);
										}
									}
								} else {
									LOG.INFO(this, "dur not detected for : " + asset);
								}
								
								net.sf.json.JSONArray duw = null;
								try {
									duw = JSONObject.fromObject(resp).getJSONObject("disk_check_result")
											.getJSONArray("duw");
								} catch (Exception ignore) {
								}
								HashMap<String, String> duwMap = new HashMap<String, String>();
								if (duw != null) {
									LOG.INFO(this, "duw detected for : " + asset);
									for (int k = 0; k < duw.size(); k++) {
										JSONObject life = duw.getJSONObject(k);
										String disk = null;
										try {
											disk = life.getString("disk");
										} catch (Exception ignore) {
										}
										String used = null;
										try {
											used = life.getString("Data Units Written");
											used = used.substring(0, used.indexOf("[")).trim().replaceAll(",", "");

										} catch (Exception ignore) {
										}
										if (StringUtils.isNotBlank(disk)) {
											duwMap.put(disk, used);
										}
									}
								} else {
									LOG.INFO(this, "duw not detected for : " + asset);
								}
								
								net.sf.json.JSONArray poh = null;
								try {
									poh = JSONObject.fromObject(resp).getJSONObject("disk_check_result")
											.getJSONArray("poh");
								} catch (Exception ignore) {
								}
								HashMap<String, String> pohMap = new HashMap<String, String>();
								if (poh != null) {
									LOG.INFO(this, "poh detected for : " + asset);
									for (int k = 0; k < poh.size(); k++) {
										JSONObject life = poh.getJSONObject(k);
										String disk = null;
										try {
											disk = life.getString("disk");
										} catch (Exception ignore) {
										}
										String used = null;
										try {
											used = life.getString("Power On Hours");
											used = used.replaceAll(",", "").trim();

										} catch (Exception ignore) {
										}
										if (StringUtils.isNotBlank(disk)) {
											pohMap.put(disk, used);
										}
									}
								} else {
									LOG.INFO(this, "poh not detected for : " + asset);
								}
								
								net.sf.json.JSONArray us = null;
								try {
									us = JSONObject.fromObject(resp).getJSONObject("disk_check_result")
											.getJSONArray("us");
								} catch (Exception ignore) {
								}
								HashMap<String, String> usMap = new HashMap<String, String>();
								if (us != null) {
									LOG.INFO(this, "us detected for : " + asset);
									for (int k = 0; k < us.size(); k++) {
										JSONObject life = us.getJSONObject(k);
										String disk = null;
										try {
											disk = life.getString("disk");
										} catch (Exception ignore) {
										}
										String used = null;
										try {
											used = life.getString("Unsafe Shutdowns");
										} catch (Exception ignore) {
										}
										if (StringUtils.isNotBlank(disk)) {
											usMap.put(disk, used);
										}
									}
								} else {
									LOG.INFO(this, "us not detected for : " + asset);
								}
								
								net.sf.json.JSONArray mdie = null;
								try {
									mdie = JSONObject.fromObject(resp).getJSONObject("disk_check_result")
											.getJSONArray("mdie");
								} catch (Exception ignore) {
								}
								HashMap<String, String> mdieMap = new HashMap<String, String>();
								if (mdie != null) {
									LOG.INFO(this, "mdie detected for : " + asset);
									for (int k = 0; k < mdie.size(); k++) {
										JSONObject life = mdie.getJSONObject(k);
										String disk = null;
										try {
											disk = life.getString("disk");
										} catch (Exception ignore) {
										}
										String used = null;
										try {
											used = life.getString("Media and Data Integrity Errors");
										} catch (Exception ignore) {
										}
										if (StringUtils.isNotBlank(disk)) {
											mdieMap.put(disk, used);
										}
									}
								} else {
									LOG.INFO(this, "mdie not detected for : " + asset);
								}
								
								net.sf.json.JSONArray eile = null;
								try {
									eile = JSONObject.fromObject(resp).getJSONObject("disk_check_result")
											.getJSONArray("eile");
								} catch (Exception ignore) {
								}
								HashMap<String, String> eileMap = new HashMap<String, String>();
								if (eile != null) {
									LOG.INFO(this, "eile detected for : " + asset);
									for (int k = 0; k < eile.size(); k++) {
										JSONObject life = eile.getJSONObject(k);
										String disk = null;
										try {
											disk = life.getString("disk");
										} catch (Exception ignore) {
										}
										String used = null;
										try {
											used = life.getString("Error Information Log Entries");
										} catch (Exception ignore) {
										}
										if (StringUtils.isNotBlank(disk)) {
											eileMap.put(disk, used);
										}
									}
								} else {
									LOG.INFO(this, "eile not detected for : " + asset);
								}
								
								net.sf.json.JSONArray wctt = null;
								try {
									wctt = JSONObject.fromObject(resp).getJSONObject("disk_check_result")
											.getJSONArray("wctt");
								} catch (Exception ignore) {
								}
								HashMap<String, String> wcttMap = new HashMap<String, String>();
								if (wctt != null) {
									LOG.INFO(this, "wctt detected for : " + asset);
									for (int k = 0; k < wctt.size(); k++) {
										JSONObject life = wctt.getJSONObject(k);
										String disk = null;
										try {
											disk = life.getString("disk");
										} catch (Exception ignore) {
										}
										String used = null;
										try {
											used = life.getString("Warning  Comp Temperature Time");
										} catch (Exception ignore) {
										}
										if (StringUtils.isNotBlank(disk)) {
											wcttMap.put(disk, used);
										}
									}
								} else {
									LOG.INFO(this, "wctt not detected for : " + asset);
								}
								
								net.sf.json.JSONArray cctt = null;
								try {
									cctt = JSONObject.fromObject(resp).getJSONObject("disk_check_result")
											.getJSONArray("cctt");
								} catch (Exception ignore) {
								}
								HashMap<String, String> ccttMap = new HashMap<String, String>();
								if (cctt != null) {
									LOG.INFO(this, "cctt detected for : " + asset);
									for (int k = 0; k < cctt.size(); k++) {
										JSONObject life = cctt.getJSONObject(k);
										String disk = null;
										try {
											disk = life.getString("disk");
										} catch (Exception ignore) {
										}
										String used = null;
										try {
											used = life.getString("Critical Comp Temperature Time");
										} catch (Exception ignore) {
										}
										if (StringUtils.isNotBlank(disk)) {
											ccttMap.put(disk, used);
										}
									}
								} else {
									LOG.INFO(this, "cctt not detected for : " + asset);
								}
								
								
								/////////////////
								
								
								

								net.sf.json.JSONArray smartAttrList = null;
								try {
									smartAttrList = JSONObject.fromObject(resp).getJSONObject("disk_check_result")
											.getJSONArray("smart check result");
								} catch (Exception ignore) {
								}

								if (smartAttrList != null) {
									LOG.INFO(this, "hwmetrics "+index+">>>smart check result detected for : " + asset);
									for (int l = 0; l < smartAttrList.size(); l++) {
										JSONObject smartAttr = smartAttrList.getJSONObject(l);
										String sn = null;
										try {
											sn = smartAttr.getString("Serial Number");
										} catch (Exception ignore) {
										}

										if (StringUtils.isBlank(sn)) {
											continue;
										}

										String disk = null;
										try {
											disk = smartAttr.getString("disk");
										} catch (Exception ignore) {
										}

										if (StringUtils.isBlank(disk)) {
											try {
												disk = smartAttr.getString("Disk");
											} catch (Exception ignore) {
											}
										}

										String module = null;
										try {
											module = smartAttr.getString("Device Model");
										} catch (Exception ignore) {
										}

										String lifeUsed = null;
										if (StringUtils.isNotBlank(disk)) {
											lifeUsed = diskLifeMap.get(disk);
										}
										
										
										/////////////////
										String cws = null;
										if (StringUtils.isNotBlank(disk)) {
											cws = cwMap.get(disk);
										}

										String tps = null;
										if (StringUtils.isNotBlank(disk)) {
											tps = tpMap.get(disk);
										}
										
										String ass = null;
										if (StringUtils.isNotBlank(disk)) {
											ass = asMap.get(disk);
										}
										
										String durs = null;
										if (StringUtils.isNotBlank(disk)) {
											durs = durMap.get(disk);
										}
										
										String duws = null;
										if (StringUtils.isNotBlank(disk)) {
											duws = duwMap.get(disk);
										}
										
										String pohs = null;
										if (StringUtils.isNotBlank(disk)) {
											pohs = pohMap.get(disk);
										}
										
										String uss = null;
										if (StringUtils.isNotBlank(disk)) {
											uss = usMap.get(disk);
										}
										
										String mdies = null;
										if (StringUtils.isNotBlank(disk)) {
											mdies = mdieMap.get(disk);
										}
										
										String eiles = null;
										if (StringUtils.isNotBlank(disk)) {
											eiles = eileMap.get(disk);
										}
										
										String wctts = null;
										if (StringUtils.isNotBlank(disk)) {
											wctts = wcttMap.get(disk);
										}
										
										String cctts = null;
										if (StringUtils.isNotBlank(disk)) {
											cctts = ccttMap.get(disk);
										}
										
										/////////////////

										if (StringUtils.isNotBlank(lifeUsed)
												&& !StringUtils.equalsIgnoreCase(lifeUsed, "n/a")) {
											LOG.INFO(this, "db insert on lifeUsed : " + asset);
											// dao.insert(asset!, "disk"!, sn!, disk, module, "-1", "lifeUsed",
											// lifeUsed, new date(), CONCAT(history, date>lifeUsed;))
											try {
												statement.addBatch(
														"insert into reparo_asset_hw_metrics (asset_id, type, sn, label, module, attr_id, attr_name, latest_value, latest_date, history) "
																+ "values ('" + asset + "','disk','" + sn + "','" + disk
																+ "','" + module + "','500','lifeUsed','" + lifeUsed
																+ "',DATE_FORMAT(NOW(),'%y%m%d'),CONCAT(DATE_FORMAT(NOW(),'%y%m%d'),'>','"
																+ lifeUsed + "',';'))" + " ON DUPLICATE KEY UPDATE "
																+ " latest_value = '" + lifeUsed
																+ "', latest_date = DATE_FORMAT(NOW(),'%y%m%d'), history = CONCAT(history, DATE_FORMAT(NOW(),'%y%m%d'),'>','"
																+ lifeUsed + "',';')");
											} catch (Exception e) {
												LOG.ERROR(this, e,
														"error db insert on status :" + asset + e.getMessage());
											}

										}
										
										
										///////////////////////////
										if (StringUtils.isNotBlank(cws)
												&& !StringUtils.equalsIgnoreCase(cws, "n/a")) {
											LOG.INFO(this, "db insert on cws : " + asset);
											try {
												statement.addBatch(
														"insert into reparo_asset_hw_metrics (asset_id, type, sn, label, module, attr_id, attr_name, latest_value, latest_date, history) "
																+ "values ('" + asset + "','disk','" + sn + "','" + disk
																+ "','" + module + "','501','Critical Warning','" + cws
																+ "',DATE_FORMAT(NOW(),'%y%m%d'),CONCAT(DATE_FORMAT(NOW(),'%y%m%d'),'>','"
																+ cws + "',';'))" + " ON DUPLICATE KEY UPDATE "
																+ " latest_value = '" + cws
																+ "', latest_date = DATE_FORMAT(NOW(),'%y%m%d'), history = CONCAT(history, DATE_FORMAT(NOW(),'%y%m%d'),'>','"
																+ cws + "',';')");
											} catch (Exception e) {
												LOG.ERROR(this, e,
														"error db insert on status :" + asset + e.getMessage());
											}

										}
										if (StringUtils.isNotBlank(tps)
												&& !StringUtils.equalsIgnoreCase(tps, "n/a")) {
											LOG.INFO(this, "db insert on tps : " + asset);
											try {
												statement.addBatch(
														"insert into reparo_asset_hw_metrics (asset_id, type, sn, label, module, attr_id, attr_name, latest_value, latest_date, history) "
																+ "values ('" + asset + "','disk','" + sn + "','" + disk
																+ "','" + module + "','502','Temperature','" + tps
																+ "',DATE_FORMAT(NOW(),'%y%m%d'),CONCAT(DATE_FORMAT(NOW(),'%y%m%d'),'>','"
																+ tps + "',';'))" + " ON DUPLICATE KEY UPDATE "
																+ " latest_value = '" + tps
																+ "', latest_date = DATE_FORMAT(NOW(),'%y%m%d'), history = CONCAT(history, DATE_FORMAT(NOW(),'%y%m%d'),'>','"
																+ tps + "',';')");
											} catch (Exception e) {
												LOG.ERROR(this, e,
														"error db insert on status :" + asset + e.getMessage());
											}

										}
										if (StringUtils.isNotBlank(ass)
												&& !StringUtils.equalsIgnoreCase(ass, "n/a")) {
											LOG.INFO(this, "db insert on ass : " + asset);
											try {
												statement.addBatch(
														"insert into reparo_asset_hw_metrics (asset_id, type, sn, label, module, attr_id, attr_name, latest_value, latest_date, history) "
																+ "values ('" + asset + "','disk','" + sn + "','" + disk
																+ "','" + module + "','503','Available Spare','" + ass
																+ "',DATE_FORMAT(NOW(),'%y%m%d'),CONCAT(DATE_FORMAT(NOW(),'%y%m%d'),'>','"
																+ ass + "',';'))" + " ON DUPLICATE KEY UPDATE "
																+ " latest_value = '" + ass
																+ "', latest_date = DATE_FORMAT(NOW(),'%y%m%d'), history = CONCAT(history, DATE_FORMAT(NOW(),'%y%m%d'),'>','"
																+ ass + "',';')");
											} catch (Exception e) {
												LOG.ERROR(this, e,
														"error db insert on status :" + asset + e.getMessage());
											}

										}
										if (StringUtils.isNotBlank(durs)
												&& !StringUtils.equalsIgnoreCase(durs, "n/a")) {
											LOG.INFO(this, "db insert on durs : " + asset);
											try {
												statement.addBatch(
														"insert into reparo_asset_hw_metrics (asset_id, type, sn, label, module, attr_id, attr_name, latest_value, latest_date, history) "
																+ "values ('" + asset + "','disk','" + sn + "','" + disk
																+ "','" + module + "','504','Data Units Read','" + durs
																+ "',DATE_FORMAT(NOW(),'%y%m%d'),CONCAT(DATE_FORMAT(NOW(),'%y%m%d'),'>','"
																+ durs + "',';'))" + " ON DUPLICATE KEY UPDATE "
																+ " latest_value = '" + durs
																+ "', latest_date = DATE_FORMAT(NOW(),'%y%m%d'), history = CONCAT(history, DATE_FORMAT(NOW(),'%y%m%d'),'>','"
																+ durs + "',';')");
											} catch (Exception e) {
												LOG.ERROR(this, e,
														"error db insert on status :" + asset + e.getMessage());
											}

										}
										if (StringUtils.isNotBlank(duws)
												&& !StringUtils.equalsIgnoreCase(duws, "n/a")) {
											LOG.INFO(this, "db insert on duws : " + asset);
											try {
												statement.addBatch(
														"insert into reparo_asset_hw_metrics (asset_id, type, sn, label, module, attr_id, attr_name, latest_value, latest_date, history) "
																+ "values ('" + asset + "','disk','" + sn + "','" + disk
																+ "','" + module + "','505','Data Units Written','" + duws
																+ "',DATE_FORMAT(NOW(),'%y%m%d'),CONCAT(DATE_FORMAT(NOW(),'%y%m%d'),'>','"
																+ duws + "',';'))" + " ON DUPLICATE KEY UPDATE "
																+ " latest_value = '" + duws
																+ "', latest_date = DATE_FORMAT(NOW(),'%y%m%d'), history = CONCAT(history, DATE_FORMAT(NOW(),'%y%m%d'),'>','"
																+ duws + "',';')");
											} catch (Exception e) {
												LOG.ERROR(this, e,
														"error db insert on status :" + asset + e.getMessage());
											}

										}
										if (StringUtils.isNotBlank(pohs)
												&& !StringUtils.equalsIgnoreCase(pohs, "n/a")) {
											LOG.INFO(this, "db insert on pohs : " + asset);
											try {
												statement.addBatch(
														"insert into reparo_asset_hw_metrics (asset_id, type, sn, label, module, attr_id, attr_name, latest_value, latest_date, history) "
																+ "values ('" + asset + "','disk','" + sn + "','" + disk
																+ "','" + module + "','506','Power On Hours','" + pohs
																+ "',DATE_FORMAT(NOW(),'%y%m%d'),CONCAT(DATE_FORMAT(NOW(),'%y%m%d'),'>','"
																+ pohs + "',';'))" + " ON DUPLICATE KEY UPDATE "
																+ " latest_value = '" + pohs
																+ "', latest_date = DATE_FORMAT(NOW(),'%y%m%d'), history = CONCAT(history, DATE_FORMAT(NOW(),'%y%m%d'),'>','"
																+ pohs + "',';')");
											} catch (Exception e) {
												LOG.ERROR(this, e,
														"error db insert on status :" + asset + e.getMessage());
											}

										}
										if (StringUtils.isNotBlank(uss)
												&& !StringUtils.equalsIgnoreCase(uss, "n/a")) {
											LOG.INFO(this, "db insert on uss : " + asset);
											try {
												statement.addBatch(
														"insert into reparo_asset_hw_metrics (asset_id, type, sn, label, module, attr_id, attr_name, latest_value, latest_date, history) "
																+ "values ('" + asset + "','disk','" + sn + "','" + disk
																+ "','" + module + "','507','Unsafe Shutdowns','" + uss
																+ "',DATE_FORMAT(NOW(),'%y%m%d'),CONCAT(DATE_FORMAT(NOW(),'%y%m%d'),'>','"
																+ uss + "',';'))" + " ON DUPLICATE KEY UPDATE "
																+ " latest_value = '" + uss
																+ "', latest_date = DATE_FORMAT(NOW(),'%y%m%d'), history = CONCAT(history, DATE_FORMAT(NOW(),'%y%m%d'),'>','"
																+ uss + "',';')");
											} catch (Exception e) {
												LOG.ERROR(this, e,
														"error db insert on status :" + asset + e.getMessage());
											}

										}
										if (StringUtils.isNotBlank(mdies)
												&& !StringUtils.equalsIgnoreCase(mdies, "n/a")) {
											LOG.INFO(this, "db insert on mdies : " + asset);
											try {
												statement.addBatch(
														"insert into reparo_asset_hw_metrics (asset_id, type, sn, label, module, attr_id, attr_name, latest_value, latest_date, history) "
																+ "values ('" + asset + "','disk','" + sn + "','" + disk
																+ "','" + module + "','508','Media and Data Integrity Errors','" + mdies
																+ "',DATE_FORMAT(NOW(),'%y%m%d'),CONCAT(DATE_FORMAT(NOW(),'%y%m%d'),'>','"
																+ mdies + "',';'))" + " ON DUPLICATE KEY UPDATE "
																+ " latest_value = '" + mdies
																+ "', latest_date = DATE_FORMAT(NOW(),'%y%m%d'), history = CONCAT(history, DATE_FORMAT(NOW(),'%y%m%d'),'>','"
																+ mdies + "',';')");
											} catch (Exception e) {
												LOG.ERROR(this, e,
														"error db insert on status :" + asset + e.getMessage());
											}

										}
										if (StringUtils.isNotBlank(eiles)
												&& !StringUtils.equalsIgnoreCase(eiles, "n/a")) {
											LOG.INFO(this, "db insert on eiles : " + asset);
											try {
												statement.addBatch(
														"insert into reparo_asset_hw_metrics (asset_id, type, sn, label, module, attr_id, attr_name, latest_value, latest_date, history) "
																+ "values ('" + asset + "','disk','" + sn + "','" + disk
																+ "','" + module + "','509','Error Information Log Entries','" + eiles
																+ "',DATE_FORMAT(NOW(),'%y%m%d'),CONCAT(DATE_FORMAT(NOW(),'%y%m%d'),'>','"
																+ eiles + "',';'))" + " ON DUPLICATE KEY UPDATE "
																+ " latest_value = '" + eiles
																+ "', latest_date = DATE_FORMAT(NOW(),'%y%m%d'), history = CONCAT(history, DATE_FORMAT(NOW(),'%y%m%d'),'>','"
																+ eiles + "',';')");
											} catch (Exception e) {
												LOG.ERROR(this, e,
														"error db insert on status :" + asset + e.getMessage());
											}

										}
										if (StringUtils.isNotBlank(wctts)
												&& !StringUtils.equalsIgnoreCase(wctts, "n/a")) {
											LOG.INFO(this, "db insert on wctts : " + asset);
											try {
												statement.addBatch(
														"insert into reparo_asset_hw_metrics (asset_id, type, sn, label, module, attr_id, attr_name, latest_value, latest_date, history) "
																+ "values ('" + asset + "','disk','" + sn + "','" + disk
																+ "','" + module + "','510','Warning Comp Temperature Time','" + wctts
																+ "',DATE_FORMAT(NOW(),'%y%m%d'),CONCAT(DATE_FORMAT(NOW(),'%y%m%d'),'>','"
																+ wctts + "',';'))" + " ON DUPLICATE KEY UPDATE "
																+ " latest_value = '" + wctts
																+ "', latest_date = DATE_FORMAT(NOW(),'%y%m%d'), history = CONCAT(history, DATE_FORMAT(NOW(),'%y%m%d'),'>','"
																+ wctts + "',';')");
											} catch (Exception e) {
												LOG.ERROR(this, e,
														"error db insert on status :" + asset + e.getMessage());
											}

										}
										if (StringUtils.isNotBlank(cctts)
												&& !StringUtils.equalsIgnoreCase(cctts, "n/a")) {
											LOG.INFO(this, "db insert on cctts : " + asset);
											try {
												statement.addBatch(
														"insert into reparo_asset_hw_metrics (asset_id, type, sn, label, module, attr_id, attr_name, latest_value, latest_date, history) "
																+ "values ('" + asset + "','disk','" + sn + "','" + disk
																+ "','" + module + "','511','Critical Comp Temperature Time','" + cctts
																+ "',DATE_FORMAT(NOW(),'%y%m%d'),CONCAT(DATE_FORMAT(NOW(),'%y%m%d'),'>','"
																+ cctts + "',';'))" + " ON DUPLICATE KEY UPDATE "
																+ " latest_value = '" + cctts
																+ "', latest_date = DATE_FORMAT(NOW(),'%y%m%d'), history = CONCAT(history, DATE_FORMAT(NOW(),'%y%m%d'),'>','"
																+ cctts + "',';')");
											} catch (Exception e) {
												LOG.ERROR(this, e,
														"error db insert on status :" + asset + e.getMessage());
											}

										}
										
										
										///////////////////////////

										String status = null;
										try {
											status = smartAttr.getString("status");
											if (StringUtils.containsIgnoreCase(status, "PASSED") || StringUtils.containsIgnoreCase(status, "OK")) {
												status = "ok";
											} else if (StringUtils.isNotBlank(status)
													&& !StringUtils.containsIgnoreCase(status, "n/a")) {
												status = "failed";
											}
										} catch (Exception ignore) {
										}

										if (StringUtils.isBlank(status)) {
											try {
												status = smartAttr.getString("smart_health");
												if (StringUtils.containsIgnoreCase(status, "OK") || StringUtils.containsIgnoreCase(status, "PASSED")) {
													status = "ok";
												} else if (StringUtils.isNotBlank(status)
														&& !StringUtils.containsIgnoreCase(status, "n/a")) {
													status = "failed";
												}
											} catch (Exception ignore) {
											}
										}

										if (StringUtils.isNotBlank(status)) {
											LOG.INFO(this, "hwmetrics "+index+">>>db insert on status : " + asset);
											// dao.insert(asset!, "disk"!, sn!, disk, module, "-1", "status", status,
											// new date(), CONCAT(history, date>status;))
											try {
												statement.addBatch(
														"insert into reparo_asset_hw_metrics (asset_id, type, sn, label, module, attr_id, attr_name, latest_value, latest_date, history) "
																+ "values ('" + asset + "','disk','" + sn + "','" + disk
																+ "','" + module + "','-1','smartStatus','" + status
																+ "',DATE_FORMAT(NOW(),'%y%m%d'),CONCAT(DATE_FORMAT(NOW(),'%y%m%d'),'>','"
																+ status + "',';'))" + " ON DUPLICATE KEY UPDATE "
																+ " latest_value = '" + status
																+ "', latest_date = DATE_FORMAT(NOW(),'%y%m%d'), history = CONCAT(history, DATE_FORMAT(NOW(),'%y%m%d'),'>','"
																+ status + "',';')");
											} catch (Exception e) {
												LOG.ERROR(this, e,
														"error db insert on status :" + asset + e.getMessage());
											}
										}
										net.sf.json.JSONArray attrs = null;
										try {
											attrs = smartAttr.getJSONArray("attributes");
										} catch (Exception ignore) {
										}
										if (attrs != null) {
											for (int j = 0; j < attrs.size(); j++) {
												JSONObject attr = attrs.getJSONObject(j);
												String id = null;
												try {
													id = attr.getString("ID");
												} catch (Exception ignore) {
												}
												String name = null;
												try {
													name = attr.getString("ATTRIBUTE_NAME");
												} catch (Exception ignore) {
												}
												if (StringUtils.isBlank(name)) {
													name = id;
												}
												if (StringUtils.isBlank(name)) {
													continue;
												}
												String value = "";
												try {
													value = attr.getString("VALUE");
												} catch (Exception ignore) {
												}
												String rawvalue = "";
												try {
													rawvalue = attr.getString("RAW_VALUE");
												} catch (Exception ignore) {
												}
												String worst = "";
												try {
													worst = attr.getString("WORST");
												} catch (Exception ignore) {
												}
												if (StringUtils.isBlank(value)) {
													value = "";
												}
												if (StringUtils.isBlank(rawvalue)) {
													rawvalue = "";
												}
												if (StringUtils.isBlank(worst)) {
													worst = "";
												}
												value=value+"##"+rawvalue+"##"+worst;
												LOG.INFO(this, "hwmetrics "+index+">>>db insert on smart metrics : " + asset);
												// dao.insert(asset!, "disk"!, sn!, disk, module, id, name, value, new
												// date(), CONCAT(history, date>value;))
												try {
													statement.addBatch(
															"insert into reparo_asset_hw_metrics (asset_id, type, sn, label, module, attr_id, attr_name, latest_value, latest_date, history) "
																	+ "values ('" + asset + "','disk','" + sn + "','"
																	+ disk + "','" + module + "','" + id + "','" + name
																	+ "','" + value
																	+ "',DATE_FORMAT(NOW(),'%y%m%d'),CONCAT(DATE_FORMAT(NOW(),'%y%m%d'),'>','"
																	+ value + "',';'))" + " ON DUPLICATE KEY UPDATE "
																	+ " latest_value = '" + value
																	+ "', latest_date = DATE_FORMAT(NOW(),'%y%m%d'), history = CONCAT(history, DATE_FORMAT(NOW(),'%y%m%d'),'>','"
																	+ value + "',';')");
												} catch (Exception e) {
													LOG.ERROR(this, e,
															"hwmetrics "+index+">>>hw metrics error db insert on status :" + asset + e.getMessage());
												}
											}
										}
									}
								} else {
									LOG.INFO(this, "hwmetrics "+index+">>>smart check result not detected for : " + asset);
								}
							}
						}

					} catch (Exception e) {
						LOG.ERROR(this, e, "hwmetrics "+index+">>>Failure querying metrics on assetid>>>" + asset + e.getMessage());
					} finally {
						try {
							if(statement!=null) {
								boolean success = statement.executeBatch();
								if (!success) {
									LOG.ERROR(this, "hwmetrics " + index + ">>>failure executing db batch on assetid>>>" + asset);
								}
							} 
						}catch (Exception ignore) {}
						if(null != statement){
							try {
								statement.close();
							} catch (Exception e) {

							}
						}
					}
					return null;
				}
			}));
		}

		try {
			executor.shutdown();
			executor.awaitTermination(5, TimeUnit.HOURS);
		} catch (Exception e) {
			LOG.ERROR(this, "HWMetricsCollectorSharkJob warmcache sync timeout");
		} finally {
			executor.shutdownNow();
		}

		LOG.INFO(this, "HWMetricsCollectorSharkJob start data clean part");


		ExecutorService executor2 = PaasContext.newFixedThreadPool(150, 90000);
		List<String> result = null;
		try {
			result = DBAccess.queryNewDB(new ResultSetHandler<List<String>>() {
				@Override
				public List<String> handle(java.sql.ResultSet rs) throws java.sql.SQLException {
					List<String> list = new ArrayList<String>();
					while (rs.next()) {
						try {
							String id = rs.getString("asset_id");
							if (StringUtils.isNotBlank(id)) {
								list.add(id);
							}
						} catch (Exception ignore) {
						}
					}
					return list;
				}
			}, "select distinct asset_id from reparo_asset_hw_metrics");
		} catch (Exception ignore) {
		}
		if (result == null) {
			result = new ArrayList<String>();
		}


		if (result.size() > 0) {
			int c = 0;
			List<Future<Boolean>> futures2 = new ArrayList<Future<Boolean>>();
			List<String> assetIdList = new ArrayList<String>();
			for (String assetId: result) {
				if (Validator.isAsset(assetId)) {
					Future<Boolean> future2 = executor2.submit(new MlSync(assetId));
					futures2.add(future2);
					assetIdList.add(assetId);
				}
			}
			executor2.shutdown();

			for (int i = 0; i < futures2.size(); i++) {
				Future<Boolean> f = futures2.get(i);
				String assetId = assetIdList.get(i);
				try {
					boolean r = f.get(30, TimeUnit.SECONDS);
					//LOG.INFO(this,i + ">>>" + assetId + " result>>>" + r);
				} catch (Exception e) {
					f.cancel(true);
					//LOG.INFO(this,i + ">>>" + assetId + " result>>>cancelled");
				}
			}

			try {
				executor2.awaitTermination(18, TimeUnit.HOURS);
			} catch (Exception ex) {
			}finally {
				executor2.shutdownNow();
			}
		}
		
		

		final long end = (new Date()).getTime() / 1000;
        LOG.INFO(this, "HWMetricsCollectorSharkJob all done take "+(end-start)/60+" minutes");

		cronContext.setResult(jsonResult);
	}

	@Override
	public Entity describe() {
		return DescribeUtils.describeJob(this.getClass().getSimpleName(), DescribeUtils.JOB_TYPE_SHARK, null,
				"Pick a number of healthy assets in warm cache (define in warmcache.audit.asset.num.perday ="
						+ PaasContext.getIntProperty("warmcache.audit.asset.num.perday", 10)
						+ ") and run remediation job to confirm its latest health state. Open a breakfix ticket if needed");
	}

	
	public String networkCall(String url, OpType optype, String request) {

		java.net.URI uri;
		try {
			uri = new URI(url);
		} catch (NullPointerException | URISyntaxException e) {
			LOG.ERROR(this, "Failure initiating network job: url is not valid");
			return null;
		}

		if (!uri.isAbsolute()) {
			String baseurl = SchedulerManager.getInstance().randomSelectOneReparoInstanceUri() + "/reparo";
			if (!url.startsWith("/"))
				baseurl = baseurl + "/";
			url = baseurl + url;
		}
		// String authkey = new String(Base64.encodeBase64((authuser + ":" + authpass).getBytes()));
		StringEntity httpEntity = null;
		if (request != null) {
			httpEntity = new StringEntity(request, "UTF-8");
			httpEntity.setContentType("application/x-www-form-urlencoded");
		}
		// network call to invoke the job

		String networkResult;
		try {
			String tfToken = DefaultPerfromRequest.getTrustFabricToken();
			if (StringUtils.isBlank(tfToken)) {
				throw new IllegalStateException("TrustFabric token is unavailable");
			}
			// networkResult = NetworkUtil.perform(url, httpEntity, optype, authkey, authuser, null, null, null,
			// 		NetworkUtil.DATA_TIMEOUT, false);
			networkResult = NetworkUtil.perform(url, httpEntity, optype, null, null, null, null,
					"Bearer " + tfToken, null, NetworkUtil.DATA_TIMEOUT, false);

			EntityResponse response = (EntityResponse) XStreamReader.fromJSON(EntityResponse.class, networkResult);
			if (response == null) {
				LOG.ERROR(this, "Failure initiating job: " + url);
				return null;
			} else {
				LOG.INFO(this, "Initiating job: " + response.getId() + " for " + url);
				return response.getId();
			}
		} catch (Exception e) {
			LOG.ERROR(this, "Failure perform response " + e.getMessage());
		}
		return null;

	}

	public static class MlSync implements Callable<Boolean> {
		private final String assetId;
		public MlSync(String assetId) {
			this.assetId = assetId;
		}
		@Override
		public Boolean call() {
			//String pt = "'-1', '1', '5', '7', '9', '10', '184', '187', '188', '189', '190', '193', '194', '196', '197', '198', '201', '240', '241', '242'";
			//final String keyattrStr = "'-1', '1', '5', '10', '184', '187', '188', '196', '197', '198', '201'";
			final String keyattrStr = "'-1', '1', '5', '7', '9', '10', '184', '187', '188', '189', '190', '193', '194', '196', '197', '198', '201', '240', '241', '242', '500', '501', '502', '503', '504', '505', '506', '507', '508', '509', '510', '511', '512', '513', '514', '515'";
			final String[] keyattrArray = keyattrStr.split(",");
			for(int i=0;i<keyattrArray.length;i++) {
				keyattrArray[i]= keyattrArray[i].replaceAll("'", "").trim();
			}
			
			String sql = "SELECT module, concat(sn,label) as tag, GROUP_CONCAT(attr_id ORDER BY attr_id SEPARATOR ',') as pt, GROUP_CONCAT(attr_id, '|', history ORDER BY attr_id SEPARATOR ',') as his  FROM reparo_asset_hw_metrics where asset_id='"
					+ assetId
					+ "' and concat(sn,label) in (SELECT concat(sn,label) FROM reparo_asset_hw_metrics where asset_id='"
					+ assetId
					+ "' group by concat(sn,label) having count(*)>1) and attr_id in ("+keyattrStr+") group by concat(sn,label)";
			List<String> mlBatchSqls = null;
			try {
				DBAccess.updateNewDB("SET SESSION group_concat_max_len = 1000000000");
				mlBatchSqls = DBAccess.queryNewDB(new ResultSetHandler<List<String>>() {
					@Override
					public List<String> handle(java.sql.ResultSet resultSet) throws java.sql.SQLException {
						List<String> batchSqls = new ArrayList<String>();
						while (resultSet.next()) {
							try {
								String module = resultSet.getString("module");
								String tag = resultSet.getString("tag");
								String his = resultSet.getString("his");
								int fault = 0;
								String firstFailDate = null;
								String pt0 = resultSet.getString("pt");
								String pt = String.join(",", keyattrArray);
								Map<String, String> dateValue = new HashMap<String, String>();

								List<String> rmList = new ArrayList<String>();
								List<String> addList = new ArrayList<String>();
								if (StringUtils.startsWithIgnoreCase(his, "-1") /*&& StringUtils.containsIgnoreCase(pt0, ",1,") && !StringUtils.containsIgnoreCase(tag, "nvme")*/) {
									Map<String, String> attrValueMap = new HashMap<String, String>();
									String[] pairs = his.split(",");
									for (String pair : pairs) {
										String[] values = pair.split("\\|");
										String key = values[0];
										String value = values[1];
										attrValueMap.put(key.trim(), value);
									}

									List<String> fList = new ArrayList<String>();
									for (String keyattr : keyattrArray) {
										String value = attrValueMap.get(keyattr);
										if (StringUtils.isNotBlank(value)) {
											String[] dates = value.split(";");
											HashSet<String> da = new HashSet<String>();
											for (String date : dates) {
												String[] ps = date.split(">");
												String d = ps[0];
												if (StringUtils.isNotBlank(firstFailDate) && d.compareTo(firstFailDate) > 0) {
													continue;
												}
												if (da.contains(d)) {
													continue;
												} else {
													da.add(d);
												}
												String vs[] = ps[1].split("##");
												String v = vs[0];
												if (StringUtils.isBlank(v)) {
													v = "-200";
												}
												String rv = "-200";
												if (fault == 1) {
													rv = ThreadLocalRandom.current().nextInt(1, 10000 + 1) + "";
												} else {
													rv = ThreadLocalRandom.current().nextInt(1, 100 + 1) + "";
												}
												String wv = "-200";
												if (vs.length == 3) {
													rv = vs[1];
													wv = vs[2];
												}
												if (StringUtils.equalsIgnoreCase(v, "ok")) {
													v = "0|";
												} else if (StringUtils.equalsIgnoreCase(v, "failed")) {
													v = "1|";
													if (d.compareTo("231125") > 0 || d.compareTo("230701") < 0) {
														firstFailDate = d;
														fault = 1;
													}
													//fList.add(d);
												} else {
													if (StringUtils.equals(keyattr, "1")) {
														//addList.add(d);
													}
													if (fList.contains(d) && StringUtils.equals(keyattr, "1")) {
														if (Integer.parseInt(v) > 100) {
															//rmList.add(d);
														} else if (Integer.parseInt(v) > 50) {
															v = (Integer.parseInt(v) - 30) + "";
														} else {
															v = Integer.parseInt(v) + "";
														}
													} else {
														v = Integer.parseInt(v) + "";
													}
													v = (v + "," + rv + "," + wv);
												}
												if (dateValue.get(d) != null) {
													dateValue.put(d, dateValue.get(d) + "," + v);
												} else {
													dateValue.put(d, v);
												}
											}
											for (String day : dateValue.keySet()) {
												if (!da.contains(day)) {
													dateValue.put(day, dateValue.get(day) + ",-200,-200,-200");
												}
											}
										} else {
											String v = "-200,-200,-200";
											for (String d : dateValue.keySet()) {
												if (dateValue.get(d) != null) {
													dateValue.put(d, dateValue.get(d) + "," + v);
												} else {
													dateValue.put(d, v);
												}
											}
										}
									}
								}

								for (String key : dateValue.keySet()) {
									//if(addList.contains(key) && !rmList.contains(key)) {
									if (StringUtils.isNotBlank(dateValue.get(key)) && !StringUtils.endsWith(dateValue.get(key).trim(), "|")) {
										batchSqls.add("insert into reparo_ml_pt_sample (tag,pt,sample,fault,asset_id,module,date) values ('"
												+ tag + "','" + pt + "','" + dateValue.get(key) + "'," + fault + ",'" + assetId + "','" + module + "','"
												+ key + "') ON DUPLICATE KEY UPDATE asset_id='" + assetId + "'");
									}
									//}
								}
							} catch (Exception e) {
								LOG.ERROR(MlSync.class, e, "ml metrics1>>>" + e.getMessage());
							}
						}
						return batchSqls;
					}
				}, sql.toString());

			} catch (Exception e) {
				LOG.ERROR(this, e, "ml metrics2>>>"+e.getMessage());
				return false;
			}
			if (mlBatchSqls == null) {
				return false;
			}
			try {
				for (String batchSql : mlBatchSqls) {
					int rowsUpdated = DBAccess.updateNewDB(batchSql);
					if (rowsUpdated <= 0) {
						throw new Exception("ml metrics2>>>failure updating ml sample by sql batch.");
					}
				}
			} catch (Exception e) {
				LOG.ERROR(this, e, "ml metrics2>>>failure updating ml sample by sql batch.");
				return false;
			}

			return true;
		}

	}
}
