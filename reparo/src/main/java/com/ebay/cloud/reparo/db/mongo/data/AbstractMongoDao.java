package com.ebay.cloud.reparo.db.mongo.data;

import com.ebay.cloud.reparo.util.LOG;
import com.mongodb.BulkWriteError;
import com.mongodb.BulkWriteException;
import com.mongodb.BulkWriteOperation;
import com.mongodb.DBObject;
import org.mongodb.morphia.Datastore;
import org.springframework.util.CollectionUtils;

import java.util.List;

public abstract class AbstractMongoDao<T extends DBObject> {
    private Datastore _ds;

    public AbstractMongoDao(){
        _ds=MongoDataDaoManager.instance().getDs();
    }

    protected Datastore get_ds() {
        return _ds;
    }

    public  void createEntry(T entry){
        if(!MongoDataDaoManager.instance().isEnabled()) {
            LOG.WARN(this, "MongoDataDaoManager is not initialized or disable in config");
            return;
        }
        this.get_ds().save(entry);
    }

    public void bulkSave(List<T> entryList, Class<T> tClass){
        if(!MongoDataDaoManager.instance().isEnabled()) {
            LOG.WARN(this, "MongoDataDaoManager is not initialized or disable in config");
            return;
        }
        this.get_ds().ensureIndexes(tClass);
        BulkWriteOperation bulkWriteOperation = this.get_ds().getCollection(tClass).initializeUnorderedBulkOperation();

        if(CollectionUtils.isEmpty(entryList)){
            LOG.WARN(this, "Collection is empty");
            return;
        }


        for(T entry : entryList){
            bulkWriteOperation.insert(entry);
        }
        try{
            bulkWriteOperation.execute();
        }catch (BulkWriteException exception){
            for(BulkWriteError error : exception.getWriteErrors()){
                if(error.getCode() == 11000){
                    //ignore
                }else {
                    throw exception;
                }
            }
        }
    }
}
