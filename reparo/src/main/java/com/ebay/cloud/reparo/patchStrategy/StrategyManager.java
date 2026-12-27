package com.ebay.cloud.reparo.patchStrategy;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.helpers.ServiceHealth;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.stateserver.PaginationUtil;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.util.LOG;


public final class StrategyManager {


    private StrategyManager() {
    }


    private static StrategyManager m_instance = new StrategyManager();
    public static StrategyManager getInstance() {
        return m_instance;
    }
    
    public ArrayList<String> chooseTargets(EntityResult targetList, final String indexSearchKey, 
             final String faultDomainKey, final int faultDomainPerGroup, final int groups,
             final int maxTasksInGroup) throws Exception{
        ArrayList<String> hs = new ArrayList<String>();
        HashMap<String, Integer> appSvcMap = new HashMap<String, Integer>();
        int totalTargets = groups * maxTasksInGroup;
        for (Entity target : targetList.getResult()) {
            EntityResult result = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(), indexSearchKey + target.getName(), 1, true);
            if (result != null && result.getTotalNum() == 1) {
                Entity e = result.getSingle(); 
                String faultDomainString = e.get(faultDomainKey);
                if (faultDomainString == null) {
                    hs.add(target.getName());
                } else {
                    Integer i = appSvcMap.get(faultDomainString);
                    if (i == null) {
                        i = new Integer(1);
                        hs.add(target.getName());
                    } else if (i <= faultDomainPerGroup){
                        hs.add(target.getName());
                        i++;
                    } else {
                        i++;
                    } 
                    appSvcMap.put(faultDomainString, i);
                }               
                
                if (hs.size() >= totalTargets) {
                    break;
                }
            } else {
                hs.add(target.getName());
            }
        }
        return hs;
    }
    
    
}
