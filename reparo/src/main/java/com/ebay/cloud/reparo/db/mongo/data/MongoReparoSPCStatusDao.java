package com.ebay.cloud.reparo.db.mongo.data;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.Map.Entry;

import org.apache.commons.lang3.StringUtils;
import org.mongodb.morphia.Datastore;
import org.mongodb.morphia.query.Query;

import com.ebay.cloud.reparo.util.LOG;
import com.mongodb.AggregationOutput;
import com.mongodb.BasicDBObject;
import com.mongodb.DBCollection;
import com.mongodb.DBObject;

public class MongoReparoSPCStatusDao {
    private Datastore ds;
    
    private MongoReparoSPCStatusDao() {
        ds = MongoDataDaoManager.instance().getDs();
    }

    private static class Instance {
        private static final MongoReparoSPCStatusDao INSTANCE = new MongoReparoSPCStatusDao();
    }

    public static MongoReparoSPCStatusDao getInstance() {
        return Instance.INSTANCE;
    }
    
    public void createEntry(String az, String item, String msg, String url, String errorCode, boolean success) {
        createEntry(az, item, msg, url, errorCode, success, new Date());
    }
    
    public void createEntry(String az, String item, String msg, String url, String errorCode, boolean success, Date date){
        if(!MongoDataDaoManager.instance().isEnabled()) {
            LOG.WARN(this, "MongoDataDaoManager is not initialized or disable in config");
            return;
        }
        
        ReparoSPCStatus entry = new ReparoSPCStatus();
        entry.setAz(az);
        entry.setItem(item);
        entry.setErrorCode(errorCode);
        entry.setMessage(msg);
        entry.setSuccess(success);
        entry.setUrl(url);
        entry.setRequestDate(date);
        entry.setId(UUID.randomUUID().toString());
        LOG.DEBUG(this, "mongodb create entry " + entry.toString());
        try {
            ds.save(entry);
        } catch (Exception e) {
            LOG.ERROR(this, e.toString());
        }
    }
    
    public Map<String, Double> groupByAz(Date startDate, Date endDate) {
        Map<String, Double> map = new HashMap<>();
        DBCollection dbCollection = ds.getCollection(ReparoSPCStatus.class);
        try {
            BasicDBObject groupFields = new BasicDBObject("_id", "$az");
            groupFields.append("sum", new BasicDBObject("$sum", 1));
            DBObject group = new BasicDBObject("$group", groupFields);
            List<DBObject> pipeline = Arrays.asList(group);
            AggregationOutput output = dbCollection.aggregate(pipeline);
            for (DBObject result : output.results()) {
                String az = result.get("_id").toString();
                int total = searchByDateAndAz(startDate, endDate, az);
                int success = searchByDateAndAzSuccess(startDate, endDate, az);
                LOG.DEBUG(this, "az " + az + " " + success + "/" + total);
                if(total != 0) {
                    double score = (double)success/(double)total;
                    map.put(az, score);
                    LOG.INFO(this, "az " + az + " success rate " + score);
                }
            }
            

        } catch (Exception e) {
            LOG.ERROR(this,  e, "Error in groupByAz " + e);
        }
        return map;
    }
    
    public int searchByDateAndAzSuccess(Date startDate, Date endDate, String az){
        List<ReparoSPCStatus> result = new ArrayList<ReparoSPCStatus>();
        if(!MongoDataDaoManager.instance().isEnabled()) {
            LOG.WARN(this, "MongoDataDaoManager is not initialized or disable in config");
            return 0;
        }
        try {
            Query<ReparoSPCStatus> query = ds.find(ReparoSPCStatus.class).queryPrimaryOnly();
            if (startDate != null) {
                query.field("requestDate").greaterThan(startDate);
            }
            if (endDate != null) {
                query.field("requestDate").lessThan(endDate);
            }
            if (!StringUtils.isBlank(az)) {
                query.field("az").equal(az);
            }
            query.field("success").equal(true);
            LOG.DEBUG(this, "[findByDateRange] mongoDB query: " + query.toString());
            Iterator<ReparoSPCStatus> it = query.fetch();
            if(it == null) {
                return 0;
            }
            while(it.hasNext()) {
                ReparoSPCStatus entry = it.next();
                result.add(entry);
            }
            LOG.DEBUG(this, "mongodb searchByDateAndAzSuccess " + startDate + "-" + endDate + " " + az + " result " + result.size());
        
        } catch (Exception e) {
            LOG.ERROR(this, e, "Exception happens when search success request by date and az");
        }
        return result.size();
    }
    
    public int searchByDateAndAz(Date startDate, Date endDate, String az){
        List<ReparoSPCStatus> result = new ArrayList<ReparoSPCStatus>();
        if(!MongoDataDaoManager.instance().isEnabled()) {
            LOG.WARN(this, "MongoDataDaoManager is not initialized or disable in config");
            return 0;
        }
        try {
            Query<ReparoSPCStatus> query = ds.find(ReparoSPCStatus.class).queryPrimaryOnly();
            if (startDate != null) {
                query.field("requestDate").greaterThan(startDate);
            }
            if (endDate != null) {
                query.field("requestDate").lessThan(endDate);
            }
            if (!StringUtils.isBlank(az)) {
                query.field("az").equal(az);
            }
            LOG.DEBUG(this, "[findByDateRange] mongoDB query: " + query.toString());
            Iterator<ReparoSPCStatus> it = query.fetch();
            if(it == null) {
                return 0;
            }
            while(it.hasNext()) {
                ReparoSPCStatus entry = it.next();
                result.add(entry);
            }
            LOG.DEBUG(this, "mongodb searchByDateAndAz " + startDate + "-" + endDate + " " + az + " result " + result.size());
        } catch (Exception e) {
            LOG.ERROR(this, e, "Exception happens when search by date and az");
        }
        return result.size();
    }
    
    public List<ReparoSPCStatus> searchByDate(Date startDate, Date endDate){
        List<ReparoSPCStatus> result = new ArrayList<ReparoSPCStatus>();
        if(!MongoDataDaoManager.instance().isEnabled()) {
            LOG.WARN(this, "MongoDataDaoManager is not initialized or disable in config");
            return result;
        }
        Query<ReparoSPCStatus> query = ds.find(ReparoSPCStatus.class).queryPrimaryOnly();
        if (startDate != null) {
            query.field("requestDate").greaterThan(startDate);
        }
        if (endDate != null) {
            query.field("requestDate").lessThan(endDate);
        }
        LOG.DEBUG(this, "[findByDateRange] mongoDB query: " + query.toString());
        Iterator<ReparoSPCStatus> it = query.fetch();
        if(it == null) {
            return result;
        }
        while(it.hasNext()) {
            ReparoSPCStatus entry = it.next();
            result.add(entry);
        }
        LOG.DEBUG(this, "mongodb searchByDate " + startDate + "-" + endDate + " result " + result.size());
        return result;
    }
    
    private void buildfindByField(Query<ReparoSPCStatus> query, Map<String, Object> fieldsMap) {
        if(query == null || fieldsMap == null) {
            return;
        }
        Iterator<Entry<String, Object>> it = fieldsMap.entrySet().iterator();
        while (it.hasNext()) {
            Entry<String, Object> entry = it.next();
            if(entry.getValue() instanceof String) {
                String value = (String) entry.getValue();
                if (entry.getValue() != null && value.contains(",")) {
                    final String[] values = value.split(",");
                    Iterable<String> valuesIt = new Iterable<String>() {
                        @Override
                        public Iterator<String> iterator() {
                            return Arrays.asList(values).iterator();
                        }
                    };
                    query.field(entry.getKey()).in(valuesIt);
                } else {
                    query.field(entry.getKey()).equal(entry.getValue());
                }
            } else {
                query.field(entry.getKey()).equal(entry.getValue());
            }
        }
    }
    
    public void dropCollection() {
        if(!MongoDataDaoManager.instance().isEnabled()) {
            LOG.WARN(this, "MongoDataDaoManager is not initialized or disable in config");
            return;
        }
        ds.getCollection(ReparoSPCStatus.class).drop();
    }
}
