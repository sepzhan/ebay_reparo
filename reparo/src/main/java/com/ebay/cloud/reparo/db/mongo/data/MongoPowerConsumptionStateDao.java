package com.ebay.cloud.reparo.db.mongo.data;

import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.util.ConverterUtils;
import com.ebay.cloud.reparo.util.LOG;
import com.mongodb.AggregationOptions;
import com.mongodb.BasicDBObject;
import org.apache.commons.lang.StringUtils;
import org.mongodb.morphia.aggregation.Accumulator;
import org.mongodb.morphia.aggregation.AggregationPipeline;
import org.mongodb.morphia.aggregation.Group;
import org.mongodb.morphia.query.Query;
import org.mongodb.morphia.query.Sort;

import java.lang.reflect.Field;
import java.util.*;
import java.util.concurrent.locks.ReentrantLock;

public class MongoPowerConsumptionStateDao extends AbstractMongoDao<PowerConsumptionState> {

    private static MongoPowerConsumptionStateDao instance = new MongoPowerConsumptionStateDao();

    private static ReentrantLock lock = new ReentrantLock();

    public static MongoPowerConsumptionStateDao getInstance(){
        if(instance==null){
            lock.lock();
                if(instance==null){
                    instance = new MongoPowerConsumptionStateDao();
                }
            lock.unlock();
        }
        return instance;
    }

    public void rotateData(){
        Calendar removeDateCal = Calendar.getInstance();
        removeDateCal.add(Calendar.DATE,-2);
        Date removeDate = removeDateCal.getTime();
        BasicDBObject query = new BasicDBObject();
        query.put("CreateDate", new BasicDBObject("$lt", removeDate));
        this.get_ds().getCollection(PowerConsumptionState.class).remove(query);
    }


    public List<RackPowerState> readLatestRackPowerData(List<String> rackids){

        if(!MongoDataDaoManager.instance().isEnabled()) {
            LOG.WARN(this, "MongoDataDaoManager is not initialized or disable in config");
            return new ArrayList<>();
        }

        Query query = this.get_ds().createQuery(RackPowerState.class);

        query.field("RackId").in(rackids);
        query.field("DeviceType").equal(IndexManager.RACK);

        AggregationOptions aggOps = AggregationOptions.builder()
                .batchSize(rackids.size())
                .outputMode(AggregationOptions.OutputMode.CURSOR)
                .build();

        AggregationPipeline aggregationPipeline =  this.get_ds()
                .createAggregation(RackPowerState.class)
                .match(query)
                .sort(Sort.descending("CreateDate"))
                .group( "DeviceId",
                        Group.grouping("objectId",Accumulator.accumulator("$first","_id")),
                        Group.grouping("DeviceId",Accumulator.accumulator("$first","DeviceId")),
                        Group.grouping("CreateDate",Accumulator.accumulator("$first","CreateDate")),
                        Group.grouping("DeviceType",Accumulator.accumulator("$first","DeviceType")),
                        Group.grouping("Sku",Accumulator.accumulator("$first","Sku")),
                        Group.grouping("Value",Accumulator.accumulator("$first","Value")),
                        Group.grouping("Comments",Accumulator.accumulator("$first","Comments")),
                        Group.grouping("Status",Accumulator.accumulator("$first","Status")),
                        Group.grouping("AllocationType",Accumulator.accumulator("$first","AllocationType")),
                        Group.grouping("Allocation",Accumulator.accumulator("$first","Allocation")),
                        Group.grouping("Capacity",Accumulator.accumulator("$first","Capacity")),
                        Group.grouping("RackId",Accumulator.accumulator("$first","RackId")),
                        Group.grouping("OSISoftPickTime",Accumulator.accumulator("$first","OSISoftPickTime")),

                        Group.grouping("TscifAltName",Accumulator.accumulator("$first","TscifAltName")),
                        Group.grouping("TscifName",Accumulator.accumulator("$first","TscifName")),
                        Group.grouping("TscifRowName",Accumulator.accumulator("$first","TscifRowName")),
                        Group.grouping("AlertStatusCapacity",Accumulator.accumulator("$first","AlertStatusCapacity")),
                        Group.grouping("AlertStatusPower",Accumulator.accumulator("$first","AlertStatusPower")),
                        Group.grouping("AlertStatusTemperature",Accumulator.accumulator("$first","AlertStatusTemperature")),
                        Group.grouping("AlertStatus",Accumulator.accumulator("$first","AlertStatus")),

                        Group.grouping("Room",Accumulator.accumulator("$first","Room")),
                        Group.grouping("Row",Accumulator.accumulator("$first","Row")),
                        Group.grouping("TempHotAisle",Accumulator.accumulator("$first","TempHotAisle")),
                        Group.grouping("TempColdAisle",Accumulator.accumulator("$first","TempColdAisle")),
                        Group.grouping("TempDelta",Accumulator.accumulator("$first","TempDelta")),
                        Group.grouping("SkuType",Accumulator.accumulator("$first","SkuType")));

        Iterator<BasicDBObject> it = aggregationPipeline.aggregate(BasicDBObject.class, aggOps);

        List<RackPowerState> output = new ArrayList<>();

        while (it.hasNext()){
            BasicDBObject obj = it.next();
            PowerConsumptionState power = mapToPowerConsumptionState(obj);
            output.add((RackPowerState) power);
        }
        return output;
    }

    public List<PowerConsumptionState> readLastPowerData(List<String> deviceIds){
        if(!MongoDataDaoManager.instance().isEnabled()) {
            LOG.WARN(this, "MongoDataDaoManager is not initialized or disable in config");
            return new ArrayList<>();
        }

        Query query = this.get_ds().createQuery(PowerConsumptionState.class);

        query.field("DeviceId").in(deviceIds);

        AggregationOptions aggOps = AggregationOptions.builder()
                .batchSize(deviceIds.size())
                .outputMode(AggregationOptions.OutputMode.CURSOR)
                .build();

        AggregationPipeline aggregationPipeline =  this.get_ds()
                .createAggregation(PowerConsumptionState.class)
                .match(query)
                .sort(Sort.descending("CreateDate"))
                .group( "DeviceId",
                        Group.grouping("objectId",Accumulator.accumulator("$first","_id")),
                        Group.grouping("DeviceId",Accumulator.accumulator("$first","DeviceId")),
                        Group.grouping("CreateDate",Accumulator.accumulator("$first","CreateDate")),
                        Group.grouping("DeviceType",Accumulator.accumulator("$first","DeviceType")),
                        Group.grouping("Sku",Accumulator.accumulator("$first","Sku")),
                        Group.grouping("Value",Accumulator.accumulator("$first","Value")),
                        Group.grouping("Comments",Accumulator.accumulator("$first","Comments")),
                        Group.grouping("Status",Accumulator.accumulator("$first","Status")),
                        Group.grouping("AllocationType",Accumulator.accumulator("$first","AllocationType")),
                        Group.grouping("Allocation",Accumulator.accumulator("$first","Allocation")),
                        Group.grouping("Capacity",Accumulator.accumulator("$first","Capacity")),
                        Group.grouping("RackId",Accumulator.accumulator("$first","RackId")),
                        Group.grouping("SwitchName",Accumulator.accumulator("$first","SwitchName")),
                        Group.grouping("OSISoftPickTime",Accumulator.accumulator("$first","OSISoftPickTime")),

                        Group.grouping("TscifAltName",Accumulator.accumulator("$first","TscifAltName")),
                        Group.grouping("TscifName",Accumulator.accumulator("$first","TscifName")),
                        Group.grouping("TscifRowName",Accumulator.accumulator("$first","TscifRowName")),
                        Group.grouping("AlertStatusCapacity",Accumulator.accumulator("$first","AlertStatusCapacity")),
                        Group.grouping("AlertStatusPower",Accumulator.accumulator("$first","AlertStatusPower")),
                        Group.grouping("AlertStatusTemperature",Accumulator.accumulator("$first","AlertStatusTemperature")),
                        Group.grouping("AlertStatus",Accumulator.accumulator("$first","AlertStatus")),

                        Group.grouping("Room",Accumulator.accumulator("$first","Room")),
                        Group.grouping("Row",Accumulator.accumulator("$first","Row")),
                        Group.grouping("TempHotAisle",Accumulator.accumulator("$first","TempHotAisle")),
                        Group.grouping("TempColdAisle",Accumulator.accumulator("$first","TempColdAisle")),
                        Group.grouping("TempDelta",Accumulator.accumulator("$first","TempDelta")),
                        Group.grouping("SkuType",Accumulator.accumulator("$first","SkuType"))
                );

        Iterator<BasicDBObject> it = aggregationPipeline.aggregate(BasicDBObject.class, aggOps);

        List<PowerConsumptionState> output = new ArrayList<>();

        while (it.hasNext()){
            BasicDBObject obj = it.next();
            PowerConsumptionState power = mapToPowerConsumptionState(obj);
            output.add(power);
        }
        return output;
    }

    public Map<String,List<PowerConsumptionState>> readPowerConsumptionHistory(List<String> deviceIds, Date start, Date end, int pageSize, int pageNumber){
        if(!MongoDataDaoManager.instance().isEnabled()) {
            LOG.WARN(this, "MongoDataDaoManager is not initialized or disable in config");
            return new HashMap<>();
        }
        Query query = this.get_ds().createQuery(PowerConsumptionState.class);

        query.field("DeviceId").in(deviceIds);
        if(start!=null){
            query.field("CreateDate").greaterThanOrEq(start);
        }
        if(end!=null){
            query.field("CreateDate").lessThanOrEq(end);
        }

        AggregationOptions aggOps = AggregationOptions.builder()
                .outputMode(AggregationOptions.OutputMode.CURSOR)
                .build();

        AggregationPipeline aggregationPipeline =  this.get_ds()
                .createAggregation(PowerConsumptionState.class)
                .match(query)
                .sort(Sort.descending("CreateDate"))
                .group( "DeviceId",
                        Group.grouping("powerHistory",Accumulator.accumulator("$push","$ROOT")));

        Iterator<PowerConsumptionHistory> it = aggregationPipeline.aggregate(PowerConsumptionHistory.class, aggOps);

        Map<String,List<PowerConsumptionState>> powerHistory = new HashMap<>();

        while (it.hasNext()){
            PowerConsumptionHistory history = it.next();
            try {
                powerHistory.put(history.get_id(),history.getpowerHistory());
            } catch (Exception e) {
                LOG.ERROR(this,e,"Error occurred when reading power consumption history");
                continue;
            }
        }

        return powerHistory;
    }


    private PowerConsumptionState  mapToPowerConsumptionState(BasicDBObject obj){
        String deviceType = obj.get("DeviceType").toString();
        PowerConsumptionState power = PowerConsumptionState.createInstance(deviceType);
        power.set_id(obj.get("objectId"));
        power.setDeviceId(obj.get("DeviceId").toString());
        power.setCreateDate(obj.getDate("CreateDate"));
        power.setDeviceType(obj.get("DeviceType").toString());
        power.setValue(ConverterUtils.tryParseToDouble(obj.get("Value").toString()));
        power.setStatus(obj.get("Status").toString());
        power.setComments(obj.get("Comments").toString());
        power.setRackId(obj.get("RackId")==null?"":obj.get("RackId").toString());
        Class targetClass = power.getClass();

        Field[] declaredFields = targetClass.getDeclaredFields();
        for(Field field : declaredFields){
            boolean accessible = field.isAccessible();

            try{
                field.setAccessible(true);
                String fieldName = field.getName();
                if(StringUtils.equalsIgnoreCase(fieldName,"documentId")){
                    //skip documentId as it is only a reflection of _id
                    continue;
                }
                String value = obj.get(fieldName)==null?"":obj.getString(fieldName);
                if(field.getType().equals(Double.class)){
                    field.set(power, ConverterUtils.tryParseToDouble(value));
                }else if(field.getType().equals(Float.class)){
                    field.set(power, ConverterUtils.tryParseToFloat(value));
                }else if(field.getType().equals(Integer.class)){
                    field.set(power, ConverterUtils.tryParseToInteger(value));
                }else {
                    field.set(power,value);
                }
            }catch (Exception ex){
                LOG.ERROR(this,ex,"Error occurred during mapping to power consumption object");
            }

            field.setAccessible(accessible);
        }
        return power;
    }
}
