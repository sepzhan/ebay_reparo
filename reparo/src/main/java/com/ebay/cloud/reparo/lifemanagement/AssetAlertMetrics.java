package com.ebay.cloud.reparo.lifemanagement;

import java.sql.Date;

import org.apache.commons.lang.StringUtils;

public class AssetAlertMetrics {

	private String asset_id;
	private String rack_id;
	private int count;
	private boolean alert_disk;
	private boolean alert_mem;
	private boolean alert_cpu;
	private boolean alert_raid;
	private boolean alert_sku;
	private boolean alert_mb;
	private boolean alert_psu;
	private boolean alert_battery;
	private boolean alert_lom;
	private boolean alert_nic;
	private boolean alert_gpu;
	private String message_disk;
	private String message_mem;
	private String message_cpu;
	private String message_raid;
	private String message_sku;
	private String message_mb;
	private String message_psu;
	private String message_battery;
	private String message_lom;
	private String message_nic;
	private String message_gpu;
	private String compute_type;
	private String fqdn;
	private String health_status;
	private String admin_status;
	private Date update_time;
	private String ticket;
	private String history;
	
	
	
	public String getHistory() {
		return history;
	}

	public void setHistory(String history) {
		this.history = history;
	}

	public String getTicket() {
		return ticket;
	}

	public void setTicket(String ticket) {
		this.ticket = ticket;
	}

	public String getAdmin_status() {
		return admin_status;
	}

	public void setAdmin_status(String admin_status) {
		this.admin_status = admin_status;
	}

	public int getCount() {
		return count;
	}

	public void setCount(int count) {
		this.count = count;
	}

	public boolean isAlert_nic() {
		return alert_nic;
	}

	public void setAlert_nic(boolean alert_nic) {
		this.alert_nic = alert_nic;
	}

	public boolean isAlert_gpu() {
		return alert_gpu;
	}

	public void setAlert_gpu(boolean alert_gpu) {
		this.alert_gpu = alert_gpu;
	}

	public String getMessage_nic() {
		return message_nic;
	}

	public void setMessage_nic(String message_nic) {
		this.message_nic = message_nic;
	}

	public String getMessage_gpu() {
		return message_gpu;
	}

	public void setMessage_gpu(String message_gpu) {
		this.message_gpu = message_gpu;
	}

	public String getCompute_type() {
		return compute_type;
	}

	public void setCompute_type(String compute_type) {
		this.compute_type = compute_type;
	}

	public String getFqdn() {
		return fqdn;
	}

	public void setFqdn(String fqdn) {
		this.fqdn = fqdn;
	}

	public String getHealth_status() {
		return health_status;
	}

	public void setHealth_status(String health_status) {
		this.health_status = health_status;
	}

	public String getAsset_id() {
		return asset_id;
	}

	public void setAsset_id(String asset_id) {
		this.asset_id = asset_id;
	}

	public String getRack_id() {
		return rack_id;
	}

	public void setRack_id(String rack_id) {
		this.rack_id = rack_id;
	}

	public boolean isAlert_disk() {
		return alert_disk;
	}

	public void setAlert_disk(boolean alert_disk) {
		this.alert_disk = alert_disk;
	}

	public boolean isAlert_mem() {
		return alert_mem;
	}

	public void setAlert_mem(boolean alert_mem) {
		this.alert_mem = alert_mem;
	}

	public boolean isAlert_cpu() {
		return alert_cpu;
	}

	public void setAlert_cpu(boolean alert_cpu) {
		this.alert_cpu = alert_cpu;
	}


	public boolean isAlert_sku() {
		return alert_sku;
	}

	public void setAlert_sku(boolean alert_sku) {
		this.alert_sku = alert_sku;
	}

	public boolean isAlert_mb() {
		return alert_mb;
	}

	public void setAlert_mb(boolean alert_mb) {
		this.alert_mb = alert_mb;
	}

	public boolean isAlert_psu() {
		return alert_psu;
	}

	public void setAlert_psu(boolean alert_psu) {
		this.alert_psu = alert_psu;
	}

	public String getMessage_disk() {
		return message_disk;
	}

	public void setMessage_disk(String message_disk) {
		this.message_disk = message_disk;
	}

	public String getMessage_mem() {
		return message_mem;
	}

	public void setMessage_mem(String message_mem) {
		this.message_mem = message_mem;
	}

	public String getMessage_cpu() {
		return message_cpu;
	}

	public void setMessage_cpu(String message_cpu) {
		this.message_cpu = message_cpu;
	}

	

	public boolean isAlert_raid() {
		return alert_raid;
	}

	public void setAlert_raid(boolean alert_raid) {
		this.alert_raid = alert_raid;
	}

	public String getMessage_raid() {
		return message_raid;
	}

	public void setMessage_raid(String message_raid) {
		this.message_raid = message_raid;
	}

	public String getMessage_sku() {
		return message_sku;
	}

	public void setMessage_sku(String message_sku) {
		this.message_sku = message_sku;
	}

	public String getMessage_mb() {
		return message_mb;
	}

	public void setMessage_mb(String message_mb) {
		this.message_mb = message_mb;
	}

	public String getMessage_psu() {
		return message_psu;
	}

	public void setMessage_psu(String message_psu) {
		this.message_psu = message_psu;
	}

	public Date getUpdate_time() {
		return update_time;
	}
	
	public boolean isAlert_battery() {
		return alert_battery;
	}

	public void setAlert_battery(boolean alert_battery) {
		this.alert_battery = alert_battery;
	}

	public boolean isAlert_lom() {
		return alert_lom;
	}

	public void setAlert_lom(boolean alert_lom) {
		this.alert_lom = alert_lom;
	}

	public String getMessage_battery() {
		return message_battery;
	}

	public void setMessage_battery(String message_battery) {
		this.message_battery = message_battery;
	}

	public String getMessage_lom() {
		return message_lom;
	}

	public void setMessage_lom(String message_lom) {
		this.message_lom = message_lom;
	}

	public void setUpdate_time(Date update_time) {
		this.update_time = update_time;
	}

	public AssetAlertMetrics() {
		
	}

	public AssetAlertMetrics(String assetid, String rackid, String computetype, String healthstatus, String adminstatus, String fqdn, String ticketid) {
		this.asset_id = assetid;
		this.rack_id = rackid;
		this.compute_type = computetype;
		this.health_status = healthstatus;
		this.admin_status = adminstatus;
		this.fqdn = fqdn;
		this.ticket = ticketid;
		this.update_time = new Date(System.currentTimeMillis());
	}

	public String toInsertSQL() {
		StringBuilder stringBuilder = new StringBuilder();
		stringBuilder.append(
				"insert into reparo_asset_alert_metrics (asset_id,rack_id,fqdn,compute_type,health_status,admin_status,ticket,alert_disk,message_disk,alert_mem,message_mem,"
				+ "alert_cpu,message_cpu,alert_mb,message_mb,alert_raid,message_raid,alert_psu,message_psu,alert_sku,message_sku,alert_battery,message_battery,alert_lom,message_lom,alert_nic,message_nic,alert_gpu,message_gpu,history) values (")
				.append("'"+asset_id+"',").append("'"+rack_id+"',").append("'"+fqdn+"',").append("'"+compute_type+"',").append("'"+health_status+"',").append("'"+admin_status+"',").append("'"+ticket+"',").append(alert_disk).append(",'"+StringUtils.replace(message_disk,"\'","\\\'")+"',")
				.append(alert_mem).append(",'"+StringUtils.replace(message_mem,"\'","\\\'")+"',").append(alert_cpu).append(",'"+StringUtils.replace(message_cpu,"\'","\\\'")+"',").append(alert_mb).append(",'"+StringUtils.replace(message_mb,"\'","\\\'")+"',")
				.append(alert_raid).append(",'"+StringUtils.replace(message_raid,"\'","\\\'")+"',").append(alert_psu).append(",'"+StringUtils.replace(message_psu,"\'","\\\'")+"',").append(alert_sku).append(",'"+StringUtils.replace(message_sku,"\'","\\\'")+"',")
				.append(alert_battery).append(",'"+StringUtils.replace(message_battery,"\'","\\\'")+"',").append(alert_lom).append(",'"+StringUtils.replace(message_lom,"\'","\\\'")+"',").append(alert_nic).append(",'"+StringUtils.replace(message_nic,"\'","\\\'")+"',").append(alert_gpu).append(",'"+StringUtils.replace(message_gpu,"\'","\\\'")+"','"+history+"')");
		return stringBuilder.toString();

	}
	
	public String InsertOrUpdate(){
        StringBuilder stringBuilder = new StringBuilder();
        stringBuilder.append(toInsertSQL()).append(" ON DUPLICATE KEY UPDATE ")
        		.append("rack_id='"+rack_id).append("',")
        		.append("compute_type='"+compute_type).append("',")
        		.append("health_status='"+health_status).append("',")
        		.append("admin_status='"+admin_status).append("',")
        		.append("fqdn='"+fqdn).append("',")
        		.append("ticket='"+ticket).append("',")
        		.append("alert_disk="+alert_disk).append(",")
        		.append("alert_mem="+alert_mem).append(",")
        		.append("alert_cpu="+alert_cpu).append(",")
        		.append("alert_raid="+alert_raid).append(",")
        		.append("alert_sku="+alert_sku).append(",")
        		.append("alert_mb="+alert_mb).append(",")
        		.append("alert_psu="+alert_psu).append(",")
        		.append("alert_battery="+alert_battery).append(",")
        		.append("alert_lom="+alert_lom).append(",")
        		.append("alert_nic="+alert_nic).append(",")
        		.append("alert_gpu="+alert_gpu).append(",")
        		.append("message_disk='"+StringUtils.replace(message_disk,"\'","\\\'")).append("',")
        		.append("message_mem='"+StringUtils.replace(message_mem,"\'","\\\'")).append("',")
        		.append("message_cpu='"+StringUtils.replace(message_cpu,"\'","\\\'")).append("',")
        		.append("message_raid='"+StringUtils.replace(message_raid,"\'","\\\'")).append("',")
        		.append("message_sku='"+StringUtils.replace(message_sku,"\'","\\\'")).append("',")
        		.append("message_mb='"+StringUtils.replace(message_mb,"\'","\\\'")).append("',")
        		.append("message_psu='"+StringUtils.replace(message_psu,"\'","\\\'")).append("',")
        		.append("message_battery='"+StringUtils.replace(message_battery,"\'","\\\'")).append("',")
        		.append("message_lom='"+StringUtils.replace(message_lom,"\'","\\\'")).append("',")
        		.append("message_nic='"+StringUtils.replace(message_nic,"\'","\\\'")).append("',")
        		.append("message_gpu='"+StringUtils.replace(message_gpu,"\'","\\\'")).append("',")
        		.append("history=concat(history,if(history like '%"+history+"%','','"+history+"'))");
        		
        return  stringBuilder.toString();     
    }
	
	

	public String toString() {
		return "[assetId:" + asset_id + ",rackid:" + rack_id + ",alertDisk:" + alert_disk + ",alertMem:" + alert_mem + ",alertCpu:" + alert_cpu
				+ ",alertMb:" + alert_mb + ",alertRaid:" + alert_raid + ",alertPsu:" + alert_psu + ",alertSku:" + alert_sku 
				+ ",alertBattery:" + alert_battery + ",alertLom:" + alert_lom + ",alertNic:" + alert_nic + ",alertGpu:" + alert_gpu
				+ ",updateTime:" + update_time + "]";
	}
}
