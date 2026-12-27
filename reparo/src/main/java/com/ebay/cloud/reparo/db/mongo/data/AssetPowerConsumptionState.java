package com.ebay.cloud.reparo.db.mongo.data;

import com.ebay.cloud.reparo.index.IndexManager;
import com.mongodb.ReflectionDBObject;
import org.mongodb.morphia.annotations.Entity;
import org.mongodb.morphia.annotations.Indexed;

import java.util.Date;

@Entity("powerconsumptionstate")
public class AssetPowerConsumptionState extends PowerConsumptionState {

    public AssetPowerConsumptionState(){
        DeviceType=IndexManager.ASSET;
    }

    @Indexed
    protected String Sku;

    public String getSku() {
        return Sku;
    }

    public void setSku(String sku) {
        Sku = sku;
    }
}
