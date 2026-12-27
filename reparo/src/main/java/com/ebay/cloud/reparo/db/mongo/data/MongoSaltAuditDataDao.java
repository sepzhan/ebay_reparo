package com.ebay.cloud.reparo.db.mongo.data;

import org.apache.commons.lang.StringUtils;
import org.mongodb.morphia.query.Query;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.concurrent.locks.ReentrantLock;

public class MongoSaltAuditDataDao extends AbstractMongoDao<MongoSaltAuditData> {

    private static MongoSaltAuditDataDao instance = new MongoSaltAuditDataDao();

    private static ReentrantLock lock = new ReentrantLock();

    public static MongoSaltAuditDataDao getInstance(){
        if(instance==null){
            lock.lock();
            if(instance==null){
                instance = new MongoSaltAuditDataDao();
            }
            lock.unlock();
        }
        return instance;
    }

    public void createJob(String host, String jobId) {
        MongoSaltAuditData.MongoSaltAuditDataBuilder builder = MongoSaltAuditData.MongoSaltAuditDataBuilder.newInstance();
        builder.setHost(host);
        builder.setJobId(jobId);
        builder.setStartTime(new Date());
        this.createEntry(builder.build());
    }

    private MongoSaltAuditData update(String id, MongoSaltAuditData entity) {
        this.get_ds().get(MongoSaltAuditData.class,id);
        entity.set_id(id);
        if(entity.getstartTime()==null){
            entity.setstartTime(entity.getstartTime());
        }
        this.get_ds().save(entity);
        return entity;
    }

    public void completeJob(String jobDetail,boolean isTimeout){
        if(StringUtils.isBlank(jobDetail)){
            return ;
        }
        MongoSaltAuditData.MongoSaltAuditDataBuilder builder = MongoSaltAuditData.MongoSaltAuditDataBuilder.newInstance(jobDetail);
        builder.isTimeout(isTimeout);
        MongoSaltAuditData data = builder.build();
        if(!isTimeout){
            data.setendTime(new Date());
        }
        update(data.getjobid(),data);
    }

    public List<MongoSaltAuditData> readJobs(int sinceDays){
        Date startDate;
        Date endDate;

        Calendar start = Calendar.getInstance();
        start.set(Calendar.HOUR_OF_DAY, 0);
        start.set(Calendar.MINUTE, 0);
        start.set(Calendar.SECOND, 0);
        start.add(Calendar.DAY_OF_MONTH,-1*sinceDays);
        startDate = start.getTime();

        Calendar end = Calendar.getInstance();
        end.set(Calendar.HOUR_OF_DAY, 23);
        end.set(Calendar.MINUTE, 59);
        end.set(Calendar.SECOND, 59);
        endDate = end.getTime();


        Query query = this.get_ds()
                .createQuery(MongoSaltAuditData.class)
                .field("createDate")
                .greaterThan(startDate)
                .field("createDate")
                .lessThan(endDate);
        List<MongoSaltAuditData> auditDataList = query.asList();
        return auditDataList;

    }
}
