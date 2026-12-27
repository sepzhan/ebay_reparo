package com.ebay.cloud.reparo.circuitbreaker.factor;

import java.util.Map;

public interface IFactor {
    public Map<String, FactorParams> calculate();
}
