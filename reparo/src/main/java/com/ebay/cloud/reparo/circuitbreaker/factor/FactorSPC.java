package com.ebay.cloud.reparo.circuitbreaker.factor;

import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.mongo.data.MongoReparoSPCStatusDao;
import com.ebay.cloud.reparo.util.LOG;

public class FactorSPC extends FactorBase{
    
    @Override
    public Map<String, FactorParams> calculate() {
        Map<String, FactorParams> spc = new HashMap<>();
        int interval = PaasContext.getIntProperty("circuit.breaker.factor.spc.interval", 120);
        int weight = PaasContext.getIntProperty("circuit.breaker.factor.spc.weight", 5);
        Map<String, Double> map = new HashMap<>();
        
        try {
            Date end = new Date();
            Calendar now = Calendar.getInstance();
            now.add(Calendar.MINUTE, -interval);
            Date start = now.getTime();
            
            MongoReparoSPCStatusDao dao = MongoReparoSPCStatusDao.getInstance();
            map = dao.groupByAz(start, end);
        } catch (Exception e) {
            LOG.ERROR(this, e, "fetch SPC history error " + e.getMessage());
        }
        
        for(String key : map.keySet()) {
            FactorParams params = new FactorParams(weight, map.get(key));
            spc.put(key, params);
            LOG.INFO(this, "SPC factor " + weight + " for az " + key + " score " + map.get(key));
        }
        
        return spc;
    }

}
