package com.ebay.cloud.reparo.db.mongo.data;

import java.util.Date;

public class ReparoLogfileBuilderImpl implements ReparoLogfileBuilder{
    private ReparoLogfile entry;
    
    ReparoLogfileBuilderImpl(){
        entry = new ReparoLogfile();
    }

    @Override
    public ReparoLogfile build() {
        return entry;
    }
    
    

    @Override
	public ReparoLogfileBuilder setOid(String oId) {
    	entry.setOid(oId);
		return this;
	}

	@Override
    public ReparoLogfileBuilder setAssetId(String assetId) {
        entry.setAssetId(assetId);
        return this;
    }

    @Override
    public ReparoLogfileBuilder setRackId(String rackId) {
        entry.setRackId(rackId);
        return this;
    }

    @Override
    public ReparoLogfileBuilder setCreateDate(Date createDate) {
        entry.setCreateDate(createDate);
        return this;
    }

    @Override
    public ReparoLogfileBuilder setTestType(String testType) {
        entry.setType(testType);
        return this;
    }

    @Override
    public ReparoLogfileBuilder setSuccess(boolean success) {
        entry.setSuccess(success);
        return this;
    }

    @Override
    public ReparoLogfileBuilder setErrorMessage(String error) {
        entry.setErrorMessage(error);
        return this;
    }

    @Override
    public ReparoLogfileBuilder setDetail(String detail) {
        entry.setDetail(detail);
        return this;
    }

}
