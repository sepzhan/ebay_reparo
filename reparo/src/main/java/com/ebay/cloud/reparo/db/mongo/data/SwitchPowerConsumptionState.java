package com.ebay.cloud.reparo.db.mongo.data;

import org.mongodb.morphia.annotations.Entity;

@Entity("powerconsumptionstate")
public class SwitchPowerConsumptionState extends PowerConsumptionState {
    private String SwitchName;
    private String Capacity="";


    public String getCapacity() {
        return Capacity;
    }

    public void setCapacity(String capacity) {
        this.Capacity = capacity;
    }

    public String getSwitchName() {
        return SwitchName;
    }

    public void setSwitchName(String switchName) {
        this.SwitchName = switchName;
    }
}
