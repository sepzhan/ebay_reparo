package com.ebay.cloud.reparo.db.mongo.data;

import com.ebay.cloud.reparo.index.IndexManager;
import com.fasterxml.jackson.annotation.JsonProperty;
import org.mongodb.morphia.annotations.*;

import java.util.Date;
import java.util.List;

@Entity("powerconsumptionstate")
public class RackPowerState extends PowerConsumptionState {
    private Date OSISoftPickTime;
    private String AllocationType;
    private Double Allocation;
    private Double Capacity;
    private String AssetTotalPower;

    private String TscifAltName;
    private String TscifName;
    private String TscifRowName;
    private String AlertStatusCapacity;
    private String AlertStatusPower;
    private String AlertStatusTemperature;
    private String AlertStatus;

    private Double TempHotAisle;
    private Double TempColdAisle;
    private Double TempDelta;
    private String Room;
    private String Row;
    private String SkuType;
    @Indexed
    private String Sku;




    private List<PowerConsumptionState> breakDown;

    public RackPowerState(){
        DeviceType = IndexManager.RACK;
    }


    public Date getOSISoftPickTime() {
        return OSISoftPickTime;
    }

    public void setOSISoftPickTime(Date OSISoftPickTime) {
        this.OSISoftPickTime = OSISoftPickTime;
    }

    public String getAssetTotalPower() {
        return AssetTotalPower;
    }

    public void assetTotalPower(String assetTotalPower) {
        AssetTotalPower = assetTotalPower;
    }

    public List<PowerConsumptionState> getRackBreakDown() {
        return breakDown;
    }

    public void rackBreakDown(List<PowerConsumptionState> breakDown) {
        this.breakDown = breakDown;
    }

    public String getAllocationType() {
        return AllocationType;
    }

    public void setAllocationType(String allocationType) {
        AllocationType = allocationType;
    }

    public Double getAllocation() {
        return Allocation;
    }

    public void setAllocation(Double allocation) {
        Allocation = allocation;
    }

    public Double getCapacity() {
        return Capacity;
    }

    public void setCapacity(Double capacity) {
        Capacity = capacity;
    }

    public String getTscifAltName() {
        return TscifAltName;
    }

    public void setTscifAltName(String tscifAltName) {
        TscifAltName = tscifAltName;
    }

    public String getTscifName() {
        return TscifName;
    }

    public void setTscifName(String tscifName) {
        TscifName = tscifName;
    }

    public String getTscifRowName() {
        return TscifRowName;
    }

    public void setTscifRowName(String tscifRowName) {
        TscifRowName = tscifRowName;
    }

    public String getAlertStatusCapacity() {
        return AlertStatusCapacity;
    }

    public void setAlertStatusCapacity(String alertStatusCapacity) {
        AlertStatusCapacity = alertStatusCapacity;
    }

    public String getAlertStatusPower() {
        return AlertStatusPower;
    }

    public void setAlertStatusPower(String alertStatusPower) {
        AlertStatusPower = alertStatusPower;
    }

    public String getAlertStatusTemperature() {
        return AlertStatusTemperature;
    }

    public void setAlertStatusTemperature(String alertStatusTemperature) {
        AlertStatusTemperature = alertStatusTemperature;
    }

    public String getAlertStatus() {
        return AlertStatus;
    }

    public void setAlertStatus(String alertStatus) {
        AlertStatus = alertStatus;
    }

    public Double getTempHotAisle() {
        return TempHotAisle;
    }

    public void setTempHotAisle(Double tempHotAisle) {
        TempHotAisle = tempHotAisle;
    }

    public Double getTempColdAisle() {
        return TempColdAisle;
    }

    public void setTempColdAisle(Double tempColdAisle) {
        TempColdAisle = tempColdAisle;
    }

    public Double getTempDelta() {
        return TempDelta;
    }

    public void setTempDelta(Double tempDelta) {
        TempDelta = tempDelta;
    }

    public String getRoom() {
        return Room;
    }

    public void setRoom(String room) {
        Room = room;
    }

    public String getRow() {
        return Row;
    }

    public void setRow(String row) {
        Row = row;
    }

    public String getSkuType() {
        return SkuType;
    }

    public void setSkuType(String skuType) {
        this.SkuType = skuType;
    }

    public String getSku() {
        return Sku;
    }

    public void setSku(String sku) {
        Sku = sku;
    }
}
