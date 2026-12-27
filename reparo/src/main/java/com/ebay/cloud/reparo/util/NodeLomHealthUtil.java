package com.ebay.cloud.reparo.util;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.atomic.AtomicLong;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.cache.CacheManager;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.heatmap.util.PrivateKeyBasedSSHPoolManager;
import com.ebay.cloud.reparo.ipmi.BMC.BMCFade;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.hazelcast.map.IMap;

/**
 * daily health check nodelom and will report in kibnana.
 * 
 * @author lege
 *
 */
public class NodeLomHealthUtil {

	private static int DEFAULT_INSTANCE = 200;
	public static String RACK = "rack";
	public static String TLA = "tla";
	public static String MFG = "manufacturer";
	public static String HEALTHSTATUS = "healthstatus";
	public static String CURRENTMAC = "currentMac";
	public static String REALMAC = "realMac";
	public static String LOGINABLE = "loginable";
	public static String MATCHED = "macMatched";
	public static String LOMIP = "lomip";
	public static String LOMFQDN = "fqdn";
	public static String LOMEXIST = "LomExist";
	public static String PINGABLE = "pingable";
	public static String CHECKDATE = "checkDate";
	public static String CHECKTIME = "checkTime";
	public static String DHCPSERVER = "dhcpserver";
	public static String SKU = "sku";
	
	public static EntityResult healthCheckResult(List<BMCFade> bmcs) {

		final AtomicLong assetNum = new AtomicLong(0);
		final EntityResult result = new EntityResult();
		final IMap<String, Entity> nodelomHealthCache = CacheManager.getInstance()
				.getMap(CacheManager.CACHE_NODELOM_HEALTH);

		int groupCount = 220;
		String groupPrefix = "asset_group_";
		final int size = bmcs.size();

		Map<String, List<BMCFade>> groups = new HashMap<>();

		LOG.DEBUG(NodeLomHealthUtil.class, "lom health check for assets : " + size + " start");
		final PrivateKeyBasedSSHPoolManager sshPoolManager = new PrivateKeyBasedSSHPoolManager();

		LOG.DEBUG(NodeLomHealthUtil.class, "init ssh pool");
		try {
			sshPoolManager.startPool(DEFAULT_INSTANCE);
		} catch (Exception e) {
			LOG.ERROR(NodeLomHealthUtil.class, "init pool exception :" + e.getMessage()+",not able to check nodelom health status");
			sshPoolManager.clear();
			return result;
		}
		if(!sshPoolManager.isHealthPool()){
			LOG.ERROR(NodeLomHealthUtil.class, "ssh pool is not healthy , skip lom health check");
			return result;
		}
		final long start = System.currentTimeMillis();

		if (null != bmcs && size != 0) {
			LOG.DEBUG(NodeLomHealthUtil.class, "group assets start");
			for (int i = 0; i < size; i++) {
				BMCFade bmc = bmcs.get(i);
				String groupKey = groupPrefix + i % groupCount;
				List<BMCFade> temList = null;
				if (groups.containsKey(groupKey)) {
					temList = groups.get(groupKey);
				} else {
					temList = new ArrayList<>();
				}
				temList.add(bmc);
				groups.put(groupKey, temList);
			}
			LOG.DEBUG(NodeLomHealthUtil.class, "group assets finished,group size " + groups.keySet().size());
			ExecutorService executorService = PaasContext.newFixedThreadPool(260, 2000);
			
			for (final Map.Entry<String, List<BMCFade>> entry : groups.entrySet()) {

				executorService.submit(new Callable<Void>() {

					@Override
					public Void call() throws Exception {

						for (BMCFade bmc : entry.getValue()) {
							
							try {
								String rackid = bmc.getRackid();
								String lomip = bmc.getLomIp();
								String assetid = bmc.getAssetId();
								String fqdn = bmc.getLomFqdn();
								String spc = bmc.getSpcEndpoint();
								String mac = bmc.getMac();
								String mfg = bmc.getManufactor();
								String tla = bmc.getTla();
								Entity lomHealthEntity = new Entity("lom", "health_check", assetid);
								lomHealthEntity.set(RACK, rackid);
								lomHealthEntity.set(TLA, tla);
								lomHealthEntity.set(MFG, mfg);
								lomHealthEntity.set(HEALTHSTATUS, bmc.getHealthStatus());
								lomHealthEntity.set(CURRENTMAC, mac);
								lomHealthEntity.set(CHECKDATE, DateUtil.day(new Date()));
								lomHealthEntity.set(CHECKTIME, DateUtil.formatTZDate(new Date()));
								lomHealthEntity.set(SKU, bmc.getSku());
								if (StringUtils.isNotBlank(fqdn)) {
									lomHealthEntity.set(LOMFQDN, fqdn);
								}else{
									lomHealthEntity.set(LOMFQDN, "not exist");
								}
								if (StringUtils.isNotBlank(lomip)) {
									lomHealthEntity.set(LOMEXIST, "true");
									lomHealthEntity.set(LOMIP, lomip);
									boolean pingable = NetworkUtil.ping(lomip, 3);
									lomHealthEntity.set(PINGABLE, String.valueOf(pingable));
									String borrowKey = bmc.getDHCPServer();
									lomHealthEntity.set(DHCPSERVER, borrowKey);
									if (pingable) {
										SSHManager sshManager = null;
										
										try {
											LOG.DEBUG(NodeLomHealthUtil.class, "borrow ssh manager for key "+borrowKey);
											sshManager = sshPoolManager.borrowInstance(borrowKey);
											String matchedMac = bmc.bmcMacAddressCheck(sshManager);
											if (StringUtils.isNotBlank(matchedMac) && Validator.isMacAddress(matchedMac)) {
												lomHealthEntity.set(REALMAC, matchedMac.toUpperCase());
												lomHealthEntity.set(LOGINABLE, "true");
												if (mac.equalsIgnoreCase(matchedMac)) {
													lomHealthEntity.set(MATCHED, "true");
												} else {
													lomHealthEntity.set(MATCHED, "false");
												}
											} else {
												lomHealthEntity.set(REALMAC, StringUtils.isNotBlank(matchedMac)
														? matchedMac : "lom not response");
												lomHealthEntity.set(MATCHED, "unknow");
												lomHealthEntity.set(LOGINABLE, "false");
											}
										} catch (Exception e) {
											lomHealthEntity.set(REALMAC, e.getMessage());
											lomHealthEntity.set(MATCHED, "unknow");
											lomHealthEntity.set(LOGINABLE, "false");
											LOG.ERROR(NodeLomHealthUtil.class,
													"mac address check failure," + e.getMessage());
										} finally {
											if (null != sshManager && StringUtils.isNotBlank(borrowKey)) {
												try {
													LOG.INFO(NodeLomHealthUtil.class, "return ssh manager");
													sshPoolManager.returnInstance(borrowKey, sshManager);
												} catch (Exception ignore) {}

											}
										}
									}else{
										lomHealthEntity.set(REALMAC , "lom not pingable");
										lomHealthEntity.set(MATCHED, "unknow");
										lomHealthEntity.set(LOGINABLE, "false");
									}

								} else {
									lomHealthEntity.set(LOMIP, "unknow");
									lomHealthEntity.set(LOMEXIST, "false");
									lomHealthEntity.set(MATCHED, "unknow");
									lomHealthEntity.set(LOGINABLE, "unknow");
									lomHealthEntity.set(REALMAC , "unknow");
									lomHealthEntity.set(DHCPSERVER , "unknow");
									lomHealthEntity.set(PINGABLE , "unknow");
								}
								if (null != nodelomHealthCache) {
									nodelomHealthCache.set(lomHealthEntity.getName(), lomHealthEntity);
								}
								
							} catch (Exception e) {
								LOG.ERROR(NodeLomHealthUtil.class,
										"health check failure for asset" + bmc.getAssetId() + "," + e.getMessage());
							}
							
							assetNum.getAndIncrement();
							if(assetNum.get() == size){
								try {
									LOG.INFO(NodeLomHealthUtil.class, "send email when finished");
									String content = "total num of checked nodelom is "+assetNum.get()+",take "+(System.currentTimeMillis()-start)/1000+" seconds";
									//EmailClient.getInstance().sendHTML("nodelom health check result",content, PaasContext.getProperty("email.notify.bcc", "lege@ebay.com"), null, null);
								} catch (Exception e) {
									LOG.ERROR(NodeLomHealthUtil.class, "send email error,"+e.getMessage());
								}finally {
									LOG.DEBUG(NodeLomHealthUtil.class, "cleanup pool");
									sshPoolManager.clear();
								}
							}
						}

						return null;
					}
				});
			}
			
			try {
				LOG.DEBUG(NodeLomHealthUtil.class, "initial a shut down request");
				executorService.shutdown();
			} catch (Exception e) {
				executorService.shutdownNow();
			}

		}
		LOG.INFO(NodeLomHealthUtil.class, "fired nodelom health check");
		return result;

	}

	public static EntityResult lomHealthResult() {
		EntityResult result = new EntityResult();
		try {
			IMap<String, Entity> nodelomHealthCache = CacheManager.getInstance()
					.getMap(CacheManager.CACHE_NODELOM_HEALTH);
			if (null != nodelomHealthCache) {
				for (Map.Entry<String, Entity> entry : nodelomHealthCache.entrySet()) {
					result.appendResult(entry.getValue());
				}
			}
		} catch (Exception e) {
			LOG.ERROR(NodeLomHealthUtil.class, "fail to get nodelom health result");
		}
		return result;
	}
}
