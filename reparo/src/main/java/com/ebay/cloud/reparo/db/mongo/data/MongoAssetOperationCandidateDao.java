package com.ebay.cloud.reparo.db.mongo.data;

import com.ebay.cloud.reparo.util.LOG;
import org.mongodb.morphia.query.Query;
import org.springframework.util.CollectionUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.locks.ReentrantLock;

public class MongoAssetOperationCandidateDao extends AbstractMongoDao<AssetOperationCandidate>{
    private static MongoAssetOperationCandidateDao instance = new MongoAssetOperationCandidateDao();

    private static ReentrantLock lock = new ReentrantLock();

    public static MongoAssetOperationCandidateDao getInstance(){
        if(instance==null){
            lock.lock();
            if(instance==null){
                instance = new MongoAssetOperationCandidateDao();
            }
            lock.unlock();
        }
        return instance;
    }



    public List<String> getPowerReadingSharkCandidates(){
        if(!MongoDataDaoManager.instance().isEnabled()) {
            LOG.WARN(this, "MongoDataDaoManager is not initialized or disable in config");
            return new ArrayList<>();
        }

        Query query = this.get_ds().createQuery(AssetOperationCandidate.class).field("actionName").equal(AssetOperationCandidate.POWER_READING_SHARK);
        List<AssetOperationCandidate> powerReadingCandidateLists = query.asList();
        List<String> assetIds = new ArrayList<>();
        if(!CollectionUtils.isEmpty(powerReadingCandidateLists)){
            for(AssetOperationCandidate candidate : powerReadingCandidateLists){
                assetIds.add(candidate.getassetId());
            }
        }
        return assetIds;
    }

    public void addToPowerReadingSharkAssetList(List<String> assets){
        if(!MongoDataDaoManager.instance().isEnabled()) {
            LOG.WARN(this, "MongoDataDaoManager is not initialized or disable in config");
            return;
        }
        List<AssetOperationCandidate> candidateList = new ArrayList<>();
        for(String assetId : assets){
            AssetOperationCandidate candidate = AssetOperationCandidate.AssetOperationCandidateBuilder
                                                                        .newInstance()
                                                                        .setActionName(AssetOperationCandidate.POWER_READING_SHARK)
                                                                        .setAssetId(assetId)
                                                                        .build();
            candidateList.add(candidate);
        }
        this.bulkSave(candidateList,AssetOperationCandidate.class);
    }

    public boolean isPowerReadingCandidate(String assetId){
        if(!MongoDataDaoManager.instance().isEnabled()) {
            LOG.WARN(this, "MongoDataDaoManager is not initialized or disable in config");
            return false;
        }
        String id = AssetOperationCandidate.AssetOperationCandidateBuilder
                .newInstance().setAssetId(assetId)
                .setActionName(AssetOperationCandidate.POWER_READING_SHARK)
                .build()
                .get_id();
        Query query = this.get_ds().createQuery(AssetOperationCandidate.class).field("_id").equal(id);
        List<AssetOperationCandidate> result = query.asList();
        return !CollectionUtils.isEmpty(result);


    }
}
