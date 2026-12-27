package com.ebay.cloud.reparo.circuitbreaker.factor;

import java.util.HashMap;
import java.util.Map;

public class FactorBase implements IFactor{
    private int factor = 1;

    public int getFactor() {
        return factor;
    }

    public void setFactor(int factor) {
        this.factor = factor;
    }

    @Override
    public Map<String, FactorParams> calculate() {
        return new HashMap<>();
    }

}
