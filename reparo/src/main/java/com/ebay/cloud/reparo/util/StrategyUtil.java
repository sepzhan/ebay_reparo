package com.ebay.cloud.reparo.util;
import java.text.NumberFormat;
import java.text.ParseException;
import java.util.ArrayList;

import com.ebay.cloud.reparo.config.PaasContext;

public class StrategyUtil {
    public static final String PATCH_GROUP = "pgroup";
    public static final String PATCH_GROUPS = "pgroups";
    public static final String UPDATE_STRATEGY = "updateStrategy";
    
    public int getAbsNumber(final String percentOrNumStr, final int size)
            throws Exception {
        if (!isPercentOrNumStr(percentOrNumStr)) {
            throw new Exception(percentOrNumStr + " is not percentage or number.");
        }

        int ret = 0;

        if (isPercentage(percentOrNumStr)) {
            NumberFormat nf = NumberFormat.getPercentInstance();
            ret =  (int) Math.round((nf.parse(percentOrNumStr).floatValue() * size));
        } else {
            ret = Integer.parseInt(percentOrNumStr);
        }
        
        if (ret <= 0) {
            ret = 1;
        }
        LOG.DEBUG(this, "final ret:"+ret);
        
        return Math.min(ret, size);
    }

    public boolean isPercentage(final String percentNum) {
        if (percentNum.length() >= 2 && percentNum.endsWith("%")) {
            try {
                Integer.parseInt(percentNum.substring(0, percentNum.length() - 1));
                return true;
            } catch (Exception e) {
                return false;
            }
        }

        return false;
    }

    public boolean isPercentOrNumStr(final String percentOrNumStr) {
        if (isPercentage(percentOrNumStr)) {
            return true;
        }

        try {
            Integer.parseInt(percentOrNumStr);
            return true;
        } catch (Exception e) {
            return false;
        }
    }
    
    public int determineCount(int totalHostsToBeAdded, int hostAddedCount) {
    	LOG.INFO(this, "totalHostsToBeAdded - "+totalHostsToBeAdded);
    	LOG.INFO(this, "hostAddedCount - "+hostAddedCount);
    	int addcapacitylimit = PaasContext.getIntProperty("phantom.addCapacity.Joblimit", 5); 
    	if (totalHostsToBeAdded < addcapacitylimit) {
    		return totalHostsToBeAdded;
    	} else if (hostAddedCount > 0){
    		int balanceHostsToBeAdded = totalHostsToBeAdded - hostAddedCount;
    		LOG.INFO(this, "Balance hosts to be added " + balanceHostsToBeAdded);
    		if (balanceHostsToBeAdded < addcapacitylimit) {
    			return totalHostsToBeAdded % hostAddedCount;
    		} 
    	} 
    	return addcapacitylimit;
    }
}
