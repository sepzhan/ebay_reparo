package com.ebay.cloud.reparo.db.mongo.data;

import java.util.Date;

public interface ReparoLogfileBuilder {
    ReparoLogfile build();

    ReparoLogfileBuilder setAssetId(final String assetId);

    ReparoLogfileBuilder setRackId(final String rackId);

    ReparoLogfileBuilder setCreateDate(final Date createDate);

    ReparoLogfileBuilder setTestType(final String testType);

    ReparoLogfileBuilder setSuccess(final boolean success);

    ReparoLogfileBuilder setErrorMessage(final String error);

    ReparoLogfileBuilder setDetail(final String detail);
    
    ReparoLogfileBuilder setOid(final String oId);
}
