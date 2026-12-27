package com.ebay.cloud.reparo.workflow.tasks.entity;

import org.apache.commons.lang3.StringUtils;

public enum SaltEndpoint {
    run, jobs, ping
    //, delete_key
    ;
    public static SaltEndpoint convertToEnum(String actionValue){
        for(SaltEndpoint action : SaltEndpoint.values()){
            if(StringUtils.equalsIgnoreCase(actionValue,action.toString())){
                return action;
            }
        }
        return null;
    }
}
