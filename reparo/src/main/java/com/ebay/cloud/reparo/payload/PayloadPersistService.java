package com.ebay.cloud.reparo.payload;

public interface PayloadPersistService {
	
	
	public boolean persistPayload(PayloadRecord record);
	
	public PayloadRecord loadAssetLatestPayload(String assetid);
	
	public boolean isNeedPersist(PayloadRecord record);
	
	public boolean isRecordSame(PayloadRecord record);

}
