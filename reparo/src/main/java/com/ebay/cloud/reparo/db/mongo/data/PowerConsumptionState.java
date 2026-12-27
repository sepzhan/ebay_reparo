package com.ebay.cloud.reparo.db.mongo.data;

import com.ebay.cloud.reparo.index.IndexManager;
import com.mongodb.ReflectionDBObject;
import org.mongodb.morphia.annotations.Entity;
import org.mongodb.morphia.annotations.Field;
import org.mongodb.morphia.annotations.Indexed;

import java.util.Date;

@Entity("powerconsumptionstate")
public class PowerConsumptionState extends ReflectionDBObject {
    public static String OK="OK";
    public static String ERROR="ERROR";
    public static String NOT_SUPPORTED="NOT SUPPORTED";

    @Indexed
    protected String DeviceId;
    @Indexed
    protected Date CreateDate;
    @Indexed
    protected String DeviceType;
    protected Double Value=0D;
    protected String Comments="";
    protected String Status="";
    protected String RackId = "";

    protected String documentId="";


    public String getDeviceId() {
        return DeviceId;
    }

    public void setDeviceId(String deviceId) {
        DeviceId = deviceId;
    }

    public Date getCreateDate() {
        return CreateDate;
    }

    public void setCreateDate(Date createDate) {
        CreateDate = createDate;
    }

    public String getDeviceType() {
        return DeviceType;
    }

    public void setDeviceType(String deviceType) {
        DeviceType = deviceType;
    }

    public Double getValue() {
        return Value;
    }

    public void setValue(Double value) {
        Value = value;
    }

    public String getComments() {
        return Comments;
    }

    public void setComments(String comments) {
        Comments = comments;
    }

    public String getStatus() {
        return Status;
    }

    public void setStatus(String status) {
        Status = status;
    }

    public String getRackId() {
        return RackId;
    }

    public void setRackId(String rackId) {
        RackId = rackId;
    }

    public static PowerConsumptionState createInstance(String deviceType){
        switch (deviceType){
            case IndexManager.SERVER:
                return new AssetPowerConsumptionState();
            case IndexManager.RACK:
                return new RackPowerState();
            case IndexManager.NETWORK_EQUIPMENT:
                return new SwitchPowerConsumptionState();
            default:
                PowerConsumptionState powerConsumptionState= new PowerConsumptionState();
                powerConsumptionState.setDeviceType(deviceType);
                return powerConsumptionState;
        }
    }

    public String getDocumentID(){
        return this.get_id()==null?"":this.get_id().toString();
    }
}
