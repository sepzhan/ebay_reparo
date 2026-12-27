package com.ebay.cloud.reparo.payload;

import com.ebay.cloud.reparo.util.LOG;

public class DefaultPayloadPersist extends AbstractPayloadPersistService {
	
	StorageManager storageManager;
	public DefaultPayloadPersist(StorageManager manager){
		this.storageManager = manager;
	}

	@Override
	public boolean persistPayload(PayloadRecord record) {
	    if(isRecordSame(record)) {
            LOG.INFO(DefaultPayloadPersist.class, record.getAssetid() + " payload doesn't change. Only update date");
            return storageManager.updateAssetPayloadRecordLastReport(record);
	    } else {
	        LOG.INFO(DefaultPayloadPersist.class, record.getAssetid() + " can persist payload");
            return storageManager.addAssetPayloadRecord(record);
	    }
	}

	@Override
	public PayloadRecord loadAssetLatestPayload(String assetid) {
		
		return storageManager.getAssetLatestPayload(assetid);
	}

}
