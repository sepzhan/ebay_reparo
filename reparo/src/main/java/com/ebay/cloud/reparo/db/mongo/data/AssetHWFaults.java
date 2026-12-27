package com.ebay.cloud.reparo.db.mongo.data;

import java.util.Date;

import org.bson.types.ObjectId;
import org.mongodb.morphia.annotations.Entity;
import org.mongodb.morphia.annotations.Id;
import org.mongodb.morphia.annotations.Indexed;


@Entity("assethwfaults")
public class AssetHWFaults extends com.ebay.cloud.reparo.api.data.Entity{
	
	private static final long serialVersionUID = -2484922403390031907L;
	private Date createTime;	
	private Date updateTime;
	
	@Id
    private ObjectId _id;
	
	@Indexed
	private String assetid;
	@Indexed
	private String rackid;
	@Indexed
	private String sku;
	private Date seltimestamp;
	private String faults;

	
	private boolean diskFaultOpen;
	private boolean memoryFaultOpen;
	private boolean cpuFaultOpen;
	private boolean gpuFaultOpen;
	private boolean powerFaultOpen;
	private boolean fanFaultOpen;
	private boolean nicFaultOpen;
	private boolean raidFaultOpen;
	private boolean bmcFaultOpen;	
	private boolean mainboardFaultOpen;
	private boolean skuFaultOpen;
	private boolean otherFaultOpen;
	private boolean anyFaultOpen;
	
	public AssetHWFaults(String service, String type, String name) {
		super(service, type, name);
	}
	
	public AssetHWFaults(){
		super("assethwfaults", null, null);
	}
	

	public String getAssetid() {
		return assetid;
	}

	public void setAssetid(String assetid) {
		this.assetid = assetid;
	}

	public String getRackid() {
		return rackid;
	}

	public void setRackid(String rackid) {
		this.rackid = rackid;
	}

	public String getSku() {
		return sku;
	}

	public void setSku(String sku) {
		this.sku = sku;
	}

	public Date getCreateTime() {
		return createTime;
	}

	public void setCreateTime(Date createTime) {
		this.createTime = createTime;
	}

	public Date getUpdateTime() {
		return updateTime;
	}

	public void setUpdateTime(Date updateTime) {
		this.updateTime = updateTime;
	}

	public Date getSeltimestamp() {
		return seltimestamp;
	}

	public void setSeltimestamp(Date seltimestamp) {
		this.seltimestamp = seltimestamp;
	}

	public String getFaults() {
		return faults;
	}

	public void setFaults(String faults) {
		this.faults = faults;
	}

	public boolean isDiskFaultOpen() {
		return diskFaultOpen;
	}

	public void setDiskFaultOpen(boolean diskFaultOpen) {
		this.diskFaultOpen = diskFaultOpen;
	}

	public boolean isMemoryFaultOpen() {
		return memoryFaultOpen;
	}

	public void setMemoryFaultOpen(boolean memoryFaultOpen) {
		this.memoryFaultOpen = memoryFaultOpen;
	}

	public boolean isCpuFaultOpen() {
		return cpuFaultOpen;
	}
	
	public boolean isGpuFaultOpen() {
		return gpuFaultOpen;
	}

	public void setCpuFaultOpen(boolean cpuFaultOpen) {
		this.cpuFaultOpen = cpuFaultOpen;
	}
	
	public void setGpuFaultOpen(boolean gpuFaultOpen) {
		this.gpuFaultOpen = gpuFaultOpen;
	}

	public boolean isPowerFaultOpen() {
		return powerFaultOpen;
	}

	public void setPowerFaultOpen(boolean powerFaultOpen) {
		this.powerFaultOpen = powerFaultOpen;
	}

	public boolean isNicFaultOpen() {
		return nicFaultOpen;
	}

	public void setNicFaultOpen(boolean nicFaultOpen) {
		this.nicFaultOpen = nicFaultOpen;
	}

	
	public boolean isRaidFaultOpen() {
		return raidFaultOpen;
	}

	public void setRaidFaultOpen(boolean raidFaultOpen) {
		this.raidFaultOpen = raidFaultOpen;
	}

	public boolean isMainboardFaultOpen() {
		return mainboardFaultOpen;
	}

	public void setMainboardFaultOpen(boolean mainboardFaultOpen) {
		this.mainboardFaultOpen = mainboardFaultOpen;
	}

	public boolean isOtherFaultOpen() {
		return otherFaultOpen;
	}

	public void setOtherFaultOpen(boolean otherFaultOpen) {
		this.otherFaultOpen = otherFaultOpen;
	}

	public boolean isAnyFaultOpen() {
		return anyFaultOpen;
	}

	public void setAnyFaultOpen(boolean anyFaultOpen) {
		this.anyFaultOpen = anyFaultOpen;
	}

	
	public boolean isSkuFaultOpen() {
		return skuFaultOpen;
	}

	public void setSkuFaultOpen(boolean skuFaultOpen) {
		this.skuFaultOpen = skuFaultOpen;
	}
	

	public boolean isBmcFaultOpen() {
		return bmcFaultOpen;
	}

	public void setBmcFaultOpen(boolean bmcFaultOpen) {
		this.bmcFaultOpen = bmcFaultOpen;
	}
	

	public boolean isFanFaultOpen() {
		return fanFaultOpen;
	}

	public void setFanFaultOpen(boolean fanFaultOpen) {
		this.fanFaultOpen = fanFaultOpen;
	}
	
	

	public ObjectId get_id() {
		return _id;
	}

	public void set_id(ObjectId _id) {
		this._id = _id;
	}

	public static long getSerialversionuid() {
		return serialVersionUID;
	}

	
	
	

	

	
	
	

}
