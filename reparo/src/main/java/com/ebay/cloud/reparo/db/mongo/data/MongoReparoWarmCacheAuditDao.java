package com.ebay.cloud.reparo.db.mongo.data;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.mongodb.morphia.Datastore;
import org.mongodb.morphia.query.Query;

import com.ebay.cloud.reparo.db.mongo.ReparoJobDo;
import com.ebay.cloud.reparo.db.mongo.MongoReparoJobDAO.IStoreCallback;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.scheduler.JobId;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.v1.common.types.ExecutionStatus;
import com.ebay.cloud.v1.common.types.JobStatus;
import com.mongodb.BasicDBObject;
import com.mongodb.DBCollection;
import com.mongodb.DBCursor;
import com.mongodb.DBObject;


public class MongoReparoWarmCacheAuditDao {
    private Datastore ds;
    
    private MongoReparoWarmCacheAuditDao() {
        ds = MongoDataDaoManager.instance().getDs();
    }

    private static class Instance {
        private static final MongoReparoWarmCacheAuditDao INSTANCE = new MongoReparoWarmCacheAuditDao();
    }

    public static MongoReparoWarmCacheAuditDao getInstance() {
        return Instance.INSTANCE;
    }
    
    public void createEntry(String assetid, String jobid) {
        createEntry(assetid, jobid, new Date());
    }
    
    public void createEntry(String assetid, String jobid, Date date) {
        if(!MongoDataDaoManager.instance().isEnabled()) {
            LOG.WARN(this, "MongoDataDaoManager is not initialized or disable in config");
            return;
        }
        
        ReparoWarmCacheAudit entry = new ReparoWarmCacheAudit();
        entry.setAssetid(assetid);
        entry.setJobid(jobid);
        entry.setAuditDate(date);
        entry.setId(UUID.randomUUID().toString());
        
        LOG.DEBUG(this, "mongodb create entry " + entry.toString());
        try {
            ds.save(entry);
        } catch (Exception e) {
            LOG.ERROR(this, e.toString());
        }
    }
    
    public List<ReparoWarmCacheAudit> searchByDate(){
        return searchByDate(new Date());
    }
    
    public void updateEmptyResult(IStoreCallback callback) {
        if(!MongoDataDaoManager.instance().isEnabled()) {
            LOG.WARN(this, "MongoDataDaoManager is not initialized or disable in config");
            return;
        }
        try {
            Query<ReparoWarmCacheAudit> query = ds.find(ReparoWarmCacheAudit.class).queryPrimaryOnly();
            query.field("result").doesNotExist();
            List<ReparoWarmCacheAudit> list = query.asList();
            if(list == null || list.isEmpty()) {
                return;
            }
            LOG.DEBUG(this, "entry without result count " + list.size());
            
            
            Map<String, String> map = callback.process(list);
            if(map == null) {
                return;
            }
            for(ReparoWarmCacheAudit entry:list) {
                entry.setResult(map.get(entry.getJobid()));
                LOG.INFO(this, "update entry " + entry.getJobid() + " " + map.get(entry.getJobid()));
            }
            
            ds.save(list);
            
        }catch (Exception e) {
            LOG.ERROR(this, e, "Error happens during update " + e.getMessage() );
        }
    }
    
    public static interface IStoreCallback {
        Map<String, String> process(List<ReparoWarmCacheAudit> list);
    }
    
    
    
    public List<ReparoWarmCacheAudit> searchByDate(Date date){
        return searchByDateByHoursago(date, 48);
    }
    
    public List<ReparoWarmCacheAudit> searchByDateByHoursago(Date date, int hours){
        List<ReparoWarmCacheAudit> result = new ArrayList<ReparoWarmCacheAudit>();
        if(!MongoDataDaoManager.instance().isEnabled()) {
            LOG.WARN(this, "MongoDataDaoManager is not initialized or disable in config");
            return result;
        }
        Query<ReparoWarmCacheAudit> query = ds.find(ReparoWarmCacheAudit.class).queryPrimaryOnly();
        if(date == null) {
            date = new Date();
        }
        Calendar cal = Calendar.getInstance();
        cal.setTime(date);
        cal.add(Calendar.HOUR, -hours);
        Date yesterday = cal.getTime();
        if (yesterday != null) {
            query.field("auditDate").greaterThanOrEq(yesterday);
        }
        if (date != null) {
            query.field("auditDate").lessThan(date);
        }
        LOG.DEBUG(this, "[findByDateRange] mongoDB query: " + query.toString());
        Iterator<ReparoWarmCacheAudit> it = query.fetch();
        if(it == null) {
            return result;
        }
        while(it.hasNext()) {
            ReparoWarmCacheAudit entry = it.next();
            result.add(entry);
        }
        LOG.DEBUG(this, "mongodb searchByDate " + yesterday + "-" + date + " result " + result.size());
        return result;
    }
    
    public void dropCollection() {
        if(!MongoDataDaoManager.instance().isEnabled()) {
            LOG.WARN(this, "MongoDataDaoManager is not initialized or disable in config");
            return;
        }
        ds.getCollection(ReparoWarmCacheAudit.class).drop();
    }
    
    public static void main(String args[]) {
        MongoReparoWarmCacheAuditDao dao = MongoReparoWarmCacheAuditDao.getInstance();
        dao.dropCollection();
        Date date = new Date();
        Calendar cal = Calendar.getInstance();
        cal.setTime(date);
        cal.add(Calendar.DATE, -1);
        Date yesterday = cal.getTime();
        dao.createEntry("asset123", "2018-09-11|HealthyAssetJob.cb7fa49e1650ab1d31879e07ffffffb0|reparo", date);
        dao.createEntry("asset345", "2018-09-11|FixAssetJob.cbcf8dd41650ab1d318408dcfffffffc|reparo", yesterday);
        List<ReparoWarmCacheAudit> list = dao.searchByDate();
        System.out.println(list.size());
        System.out.println(list.get(0).getJobid());
        System.out.println(list.size());
        dao.updateEmptyResult(new IStoreCallback() {

            @Override
            public Map<String, String> process(List<ReparoWarmCacheAudit> list) {
                Map<String, String> map = new HashMap<>();
                map.put("2018-09-11|FixAssetJob.cbcf8dd41650ab1d318408dcfffffffc|reparo", "success");
                return map;
            }
            
        });
        System.out.println(list.size());
    }
}
