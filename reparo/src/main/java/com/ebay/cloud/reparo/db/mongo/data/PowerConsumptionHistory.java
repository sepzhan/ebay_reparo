package com.ebay.cloud.reparo.db.mongo.data;


import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.workflow.util.JacksonUtil;
import com.mongodb.DBObject;
import org.apache.commons.collections.CollectionUtils;

import java.util.ArrayList;
import java.util.List;

public class PowerConsumptionHistory  {
   private String _id;
   List<DBObject> powerHistory;
   List<PowerConsumptionState> powerConsumptionBeanList;

    public String get_id() {
        return _id;
    }

    public void set_id(String _id) {
        this._id = _id;
    }

    public synchronized List<PowerConsumptionState> getpowerHistory() throws InstantiationException, IllegalAccessException  {
        if(CollectionUtils.isEmpty(powerConsumptionBeanList)){
            powerConsumptionBeanList = new ArrayList<>();
            for(DBObject obj : powerHistory){
                String assetType = obj.get("DeviceType")==null?"":obj.get("DeviceType").toString();
                switch (assetType){
                    case IndexManager.SERVER:
                        powerConsumptionBeanList.add(MongoDataUtils.convertToBean(obj,AssetPowerConsumptionState.class));
                        break;
                    case IndexManager.RACK:
                        powerConsumptionBeanList.add(MongoDataUtils.convertToBean(obj,RackPowerState.class));
                        break;
                    case IndexManager.NETWORK_EQUIPMENT:
                        powerConsumptionBeanList.add(MongoDataUtils.convertToBean(obj,SwitchPowerConsumptionState.class));
                        break;
                        default:
                            powerConsumptionBeanList.add(MongoDataUtils.convertToBean(obj,PowerConsumptionState.class));
                            break;
                }
            }
        }
       return powerConsumptionBeanList;
    }
}
