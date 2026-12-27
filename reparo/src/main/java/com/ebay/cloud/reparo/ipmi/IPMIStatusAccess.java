package com.ebay.cloud.reparo.ipmi;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;

import org.apache.commons.lang3.StringUtils;

import com.ebay.cloud.reparo.cache.CacheManager;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.DBAccess;
import com.ebay.cloud.reparo.domainconfig.DomainConfigItemAccess;
import com.ebay.cloud.reparo.heatmap.util.HeatMapUtil;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.util.LOG;

public class IPMIStatusAccess {	
	private static List<IPMIOperationAudit> ipmiOptAuditCache = null;
	private static Date ipmiOptAuditCacheExpireTime = null;
	
	private static List<IPMIStatus> ipmiAllLomStatusCache = null;
	private static Date ipmiAllLomStatusCacheExpireTime = null;
	
	public static boolean insertOrUpdateLomStatus(IPMIStatus status){		
		if(null == status) return false;
		try{
			LOG.DEBUG(DomainConfigItemAccess.class, "Update lom status : " + status);
//			StringBuilder sql = new StringBuilder();
//			sql.append("update reparo_lom_status set message='").append(status.getMessage()).append("',status='").append(status.getStatus())
//			.append("',check_date=NOW() ,password='").append(StringEncrypter.strEncrypt(status.getPassword()))
//			.append("' where lom_ip='").append(status.getLom_ip()).append("' and account='")
//			.append(status.getAccount()).append("'");
			
//			if(r<=0) {
//				r = DBAccess.update(status.toInsertSQL());				
//			}
			Boolean locked = (Boolean)(CacheManager.getInstance().get("lom.update_"+status.getLom_ip()+"_"+status.getAccount()));
    		if(locked==null || !locked) {
    			int r = DBAccess.updateNewDB(status.toUpsertSQL());    			
    			if(r>0) {
    				LOG.INFO(IPMIStatusAccess.class, "insertOrUpdateLomStatus success: "+status.getLom_ip()+">>>"+status.getAccount());
    				CacheManager.getInstance().set("lom.update_"+status.getLom_ip()+"_"+status.getAccount(), Boolean.TRUE, 3600*1);
    				if(status.getStatus()!=0) {
    					DBAccess.updateNewDB("insert into reparo_ipmi_operation_audit (lom_ip,account,operation_log,status,operation_date) values ('"+status.getLom_ip()+"','"+status.getAccount()+"','"+status.getMessage()+"',"+status.getStatus()+",now())");
    				}
    				return true;
    			}else {				
    				return false;
    			}
    		}else {
    			LOG.INFO(IPMIStatusAccess.class, "insertOrUpdateLomStatus rate limit hit: "+status.getLom_ip());
    			return true;
    		}
    		
						
		}catch(Exception exception){
			LOG.INFO(IPMIStatusAccess.class, exception, "insertOrUpdateLomStatus error: "+exception.getMessage());
			return false;
		}
	}
	
	
	public static boolean updateAttachedInfo(IPMIStatus status){
		if(null == status) return false;
		try{
			LOG.DEBUG(DomainConfigItemAccess.class, "Update lom status : " + status);
			StringBuilder sql = new StringBuilder();
			sql.append("update reparo_lom_status set asset_id='").append(status.getAsset_id())
			.append("',rack_id='").append(status.getRack_id())
			.append("',sku='").append(status.getSku())
			.append("',rr='").append(status.getRr())
			.append("',admin_status='").append(status.getAdmin_status())
			.append("',health_status='").append(status.getHealth_status())
			.append("',ticketed=").append(status.getTicketed())
			.append(" where lom_ip='").append(status.getLom_ip()).append("'");
			int r = DBAccess.updateNewDB(sql.toString());
			if(r>0) {
				return true;
			}
						
		}catch(Exception exception){
			LOG.ERROR(IPMIStatusAccess.class, exception, "updateAttachedInfo error: "+exception.getMessage());
		}
		return false;
	}
	
	
	public static synchronized List<IPMIStatus> getAllLomStatus(String account, Integer errorCode, String rackid, String rr, String sku, Integer ticketed, String adminstatus, String healthstatus){
		StringBuilder stringBuilder = new StringBuilder();
		stringBuilder.append("select * from reparo_lom_status where rack_id is not null");
		if(StringUtils.isNotBlank(account)) {
			stringBuilder.append(" and account='").append(account).append("'");
		}
		if(StringUtils.isNotBlank(adminstatus) && !StringUtils.equalsIgnoreCase("all", adminstatus)) {
			stringBuilder.append(" and admin_status='").append(adminstatus).append("'");
		}
		if(StringUtils.isNotBlank(healthstatus) && !StringUtils.equalsIgnoreCase("all", healthstatus)) {
			stringBuilder.append(" and health_status='").append(healthstatus).append("'");
		}
		if(StringUtils.isNotBlank(rr) && !StringUtils.equalsIgnoreCase("all", rr)) {
			stringBuilder.append(" and rr='").append(rr).append("'");
		}
		if(ticketed!=null) {
			stringBuilder.append(" and ticketed=").append(ticketed).append("");
		}
		if(StringUtils.isNotBlank(sku) && !StringUtils.equalsIgnoreCase("all", sku)) {
			stringBuilder.append(" and sku='").append(sku).append("'");
		}
		if(StringUtils.isNotBlank(rackid) && !StringUtils.equalsIgnoreCase("all", rackid)) {
			stringBuilder.append(" and rack_id='").append(rackid).append("'");
		}
		if(errorCode!=null) {
			stringBuilder.append(" and status=").append(errorCode);
		}else {
			stringBuilder.append(" and status<0");
		}
		try {
			List<IPMIStatus> r = DBAccess.queryNewDB(IPMIStatus.class,stringBuilder.toString());
			return r;
		} catch (Exception e) {
			LOG.ERROR(IPMIStatusAccess.class, "getAllLomStatus error, "+e.getMessage());
			
		}
		return null;
		
	}
	
	
	public static List<IPMIStatus> getDistinctLomIp(String account, Integer errorCode){
		
		StringBuilder stringBuilder = new StringBuilder();
		stringBuilder.append("select distinct lom_ip from reparo_lom_status where 1=1");
		if(StringUtils.isNotBlank(account)) {
			stringBuilder.append(" and account='").append(account).append("'");
		}
		if(errorCode!=null) {
			stringBuilder.append(" and status=").append(errorCode);
		}else {
			stringBuilder.append(" and status<0");
		}
		try {
			return DBAccess.queryNewDB(IPMIStatus.class,stringBuilder.toString());
		} catch (Exception e) {
			LOG.ERROR(IPMIStatusAccess.class, "getDistinctLomIp error, "+e.getMessage());
			
		}
		return null;
		
	}
	
	
	public static synchronized List<IPMIOperationAudit> getIpmiAuditLog(){
		
		if(ipmiOptAuditCacheExpireTime!=null && ipmiOptAuditCacheExpireTime.after(new Date()) && ipmiOptAuditCache!=null) {
			return ipmiOptAuditCache;
		}
		
		StringBuilder stringBuilder = new StringBuilder();
		stringBuilder.append("select a.status, a.lom_ip, a.account, a.operation_date from reparo_ipmi_operation_audit a inner join reparo_lom_status s "
				+ "on a.lom_ip=s.lom_ip and a.account=s.account where a.operation_date and s.rack_id is not null and a.operation_date > curdate() - interval 90 day");
		try {
			List<IPMIOperationAudit> r = DBAccess.queryNewDB(IPMIOperationAudit.class,stringBuilder.toString());
			if(r!=null && r.size()>0) {
				ipmiOptAuditCache = r;
				ipmiOptAuditCacheExpireTime = new Date(System.currentTimeMillis()+1800000);
			}
			return r;
		} catch (Exception e) {
			LOG.ERROR(IPMIStatusAccess.class, "getIpmiAuditLog error, "+e.getMessage());
			
		}
		return null;
		
	}
	
	public static synchronized List<LOMStatus> getLomStatus(){
		
		StringBuilder stringBuilder = new StringBuilder();
		stringBuilder.append("select * from reparo_lom_status_history where date > curdate() - interval 30 day ");
		try {
			List<LOMStatus> r = DBAccess.queryNewDB(LOMStatus.class,stringBuilder.toString());
			
			return r;
		} catch (Exception e) {
			LOG.ERROR(IPMIStatusAccess.class, "getLomStatus error, "+e.getMessage());
			
		}
		return null;
		
	}
	
	public static synchronized List<LOMStatus> getLatestLomStatus(){
		
		StringBuilder stringBuilder = new StringBuilder();
		stringBuilder.append("select * from reparo_lom_status_history where date in (select max(date) from reparo_lom_status_history) ");
		try {
			List<LOMStatus> r = DBAccess.queryNewDB(LOMStatus.class,stringBuilder.toString());
			
			return r;
		} catch (Exception e) {
			LOG.ERROR(IPMIStatusAccess.class, "getLatestLomStatus error, "+e.getMessage());
			
		}
		return null;
		
	}
	
	
	public static Map<String, String> getOfflineLomStatus(boolean isWarmCache){
		Map<String, String> dateMap = new HashMap<String, String>();
		String sql = "SELECT date, (status!=0 and (error_type<3 or error_type=4)) as error_type, count(*) as status FROM reparo_lom_status_history where is_seedetail=0 and is_warmcache=? group by date, (status!=0 and (error_type<3 or error_type=4)) order by date";
		
		try {
			List<LOMStatus> list = DBAccess.queryNewDB(LOMStatus.class,sql,isWarmCache);
			;
			if(list!=null) {
				for(LOMStatus lom: list) {
					String date = lom.getDate();
					int offline = lom.getError_type();
					int count = lom.getStatus();
					if(dateMap.containsKey(date)) {
						if(offline==1) {
							dateMap.put(date, dateMap.get(date)+"__"+count);
						}else {
							dateMap.put(date, count+"__"+dateMap.get(date));
						}
					}else {
						dateMap.put(date, count+"");
					}
				}
			}
			if(dateMap.size()>0) {
				Iterator<Map.Entry<String,String>> iter = dateMap.entrySet().iterator();
				while (iter.hasNext()) {
				    Map.Entry<String,String> entry = iter.next();
				    if(!StringUtils.containsIgnoreCase(entry.getValue(),"__")){
				        iter.remove();
				    }
				}
			}
			return dateMap;
		} catch (Exception e) {
			LOG.ERROR(IPMIStatusAccess.class, "getOfflineLomStatus error, "+e.getMessage());
			
		}
		return null;
		
	}
	
	public static List<LOMStatus> getLatestUnpingableLomStatus(String date, boolean fetchAZ){
		
		StringBuilder stringBuilder = new StringBuilder();
		
		stringBuilder.append("SELECT l.*, b.type FROM reparo_lom_status_history l left join reparo_bmc_remediation b on INSTR(b.targets_asset, l.assetid) > 0 and b.enabled=1 and b.archived=0 where date in ('"+date+"') and status!=0 and (error_type<3 or error_type=4)");
		try {
			List<LOMStatus> r = DBAccess.queryNewDB(LOMStatus.class,stringBuilder.toString());
			if(fetchAZ && r.size()>0) {
				ExecutorService executorService = PaasContext.newFixedThreadPool(150, 3000);
	    		for(final LOMStatus s:r) {
	            	executorService.submit(new Callable<Void>() {
						@Override
						public Void call() throws Exception {
							String assetId = s.getAssetid();
							String az = StateServer.getInstance().getAZ(assetId);
							if(StringUtils.isNotBlank(az)) {
								s.setAz(az);
							}
							return null;
						}
					});
	            	
	            }
	    		
	    		executorService.shutdown();
	            try {
	            	executorService.awaitTermination(30, TimeUnit.MINUTES);
	            } catch (Exception ex) {
	            	LOG.DEBUG(HeatMapUtil.class, "fetch az Executor timed out");
	            }
			}
			return r;
		} catch (Exception e) {
			LOG.ERROR(IPMIStatusAccess.class, "getLatestLomStatus error, "+e.getMessage());
			
		}
		return null;
		
	}
	
	public static List<String> getLatestUnpingableLomStatus(List<String> assetList){
		
		StringBuilder stringBuilder = new StringBuilder();
		String assets = "";
		for(String asset: assetList) {
			assets += "'"+asset+"',";
		}
		assets = StringUtils.removeEnd(assets, ",");
		stringBuilder.append("SELECT * FROM reparo_lom_status_history h1 where date = (select max(h2.date) from reparo_lom_status_history h2 where h1.assetid=h2.assetid) and status!=0 and (error_type<3 or error_type=4) and assetid in ("+assets+")");		
		try {
			List<LOMStatus> loms = DBAccess.queryNewDB(LOMStatus.class,stringBuilder.toString());
			List<String> rList= new ArrayList<String>();
			for(LOMStatus lom: loms) {
				if(StringUtils.isNotBlank(lom.getAssetid())) {
					rList.add(lom.getAssetid());
				}
			}
			return rList;
		} catch (Exception e) {
			LOG.ERROR(IPMIStatusAccess.class, "getLatestLomStatus error, "+e.getMessage());
			
		}
		return null;
		
	}
	
	
	public static List<LOMStatus> getLatestUnpingableLomStatus(String type){
		
		StringBuilder stringBuilder = new StringBuilder();
		
		stringBuilder.append("SELECT * FROM reparo_lom_status_history where date in (select max(date) from reparo_lom_status_history) and status!=0 and (error_type<3 or error_type=4) and is_seedetail=0 and is_warmcache=?");
		try {
			List<LOMStatus> r = DBAccess.queryNewDB(LOMStatus.class,stringBuilder.toString(), StringUtils.equalsIgnoreCase(type, "WarmCache")?1:0);
			
			return r;
		} catch (Exception e) {
			LOG.ERROR(IPMIStatusAccess.class, "getLatestLomStatus error, "+e.getMessage());
			
		}
		return null;
		
	}
	
	public static int deleteOldLomStatus(){
		
		StringBuilder stringBuilder = new StringBuilder();
		stringBuilder.append("delete from reparo_lom_status_history where date < curdate() - interval 30 day ");
		try {
			int r = DBAccess.updateNewDB(stringBuilder.toString());
			
			return r;
		} catch (Exception e) {
			LOG.ERROR(IPMIStatusAccess.class, "deleteOldLomStatus error, "+e.getMessage());
			
		}
		return -1;
		
	}
	
	public static boolean updateAutoAlertEnableStatus(int enabled){
		try {
			int result = DBAccess.update("update reparo_lom_autoalert set enabled="+enabled);
			return result>0;
		} catch (Exception e) {
			LOG.ERROR(IPMIStatusAccess.class, "updateAutoAlertEnableStatus error, "+e.getMessage());
			
		}
		return false;
		
	}
	
	public static boolean updateAutoAlertInterval(int value){
		try {
			int result = DBAccess.update("update reparo_lom_autoalert set interval_days="+value);
			return result>0;
		} catch (Exception e) {
			LOG.ERROR(IPMIStatusAccess.class, "updateAutoAlertInterval error, "+e.getMessage());
			
		}
		return false;
		
	}
	
	public static boolean updateAutoAlertThreshold(int value){
		try {
			int result = DBAccess.update("update reparo_lom_autoalert set threshold="+value);
			return result>0;
		} catch (Exception e) {
			LOG.ERROR(IPMIStatusAccess.class, "updateAutoAlertThreshold error, "+e.getMessage());
			
		}
		return false;
		
	}
	
	public static synchronized List<LOMAutoAlertSetting> getLomAutoAlertSettings(){
		
		StringBuilder stringBuilder = new StringBuilder();
		stringBuilder.append("select enabled, interval_days, threshold from reparo_lom_autoalert");
		try {
			List<LOMAutoAlertSetting> r = DBAccess.query(LOMAutoAlertSetting.class,stringBuilder.toString());
			
			return r;
		} catch (Exception e) {
			LOG.ERROR(IPMIStatusAccess.class, "getLomAutoAlertSettings error, "+e.getMessage());
			
		}
		return null;
		
	}
	
	
	public static List<IPMIStatus> getAllByMajorAccount(){
		if(ipmiAllLomStatusCacheExpireTime!=null && ipmiAllLomStatusCacheExpireTime.after(new Date()) && ipmiAllLomStatusCache!=null) {
			return ipmiAllLomStatusCache;
		}
		StringBuilder stringBuilder = new StringBuilder();
		stringBuilder.append("select * from reparo_lom_status where (rack_id is not null or status >= 0)");
		stringBuilder.append(" and (account='cloudmgr' or account='console' or account='root')");

		try {
			List<IPMIStatus> r = DBAccess.queryNewDB(IPMIStatus.class,stringBuilder.toString());
			if(r!=null && r.size()>0) {
				ipmiAllLomStatusCache = r;
				ipmiAllLomStatusCacheExpireTime = new Date(System.currentTimeMillis()+1800000);
			}
			return r;
		} catch (Exception e) {
			LOG.ERROR(IPMIStatusAccess.class, "getAllByAccount error, "+e.getMessage());
			
		}
		return null;
		
	}
	

}
