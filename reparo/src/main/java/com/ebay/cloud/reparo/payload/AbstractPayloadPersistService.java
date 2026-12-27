package com.ebay.cloud.reparo.payload;

import com.ebay.cloud.reparo.util.LOG;

public abstract class  AbstractPayloadPersistService implements PayloadPersistService {

	@Override
	public boolean isNeedPersist(PayloadRecord record) {
		PayloadRecord latestRecord = loadAssetLatestPayload(record.getAssetid());
		boolean isLatest =  record.isLaterThan(latestRecord);
		boolean isSame = record.equals(latestRecord);
		LOG.DEBUG(AbstractPayloadPersistService.class, "isLatest:"+isLatest+",issame:"+isSame);
		return isLatest&&!isSame;
		
	}

    @Override
    public boolean isRecordSame(PayloadRecord record) {
        PayloadRecord latestRecord = loadAssetLatestPayload(record.getAssetid());
        boolean isSame = record.equals(latestRecord);
        LOG.DEBUG(AbstractPayloadPersistService.class, record.getAssetid() + "issame:"+isSame);
        return isSame;
    }

}
