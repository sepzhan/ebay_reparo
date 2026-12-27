package com.ebay.cloud.reparo.salt;

import org.apache.commons.lang3.StringUtils;

public enum SaltLookupType {
    applicationservice,
    environment,
    vcluster,
    compute,
    raw,
    hosts,
    ;

    public static SaltLookupType convertToEnum(String lookupType){
        for(SaltLookupType type : SaltLookupType.values()){
            if(StringUtils.equalsIgnoreCase(lookupType,type.toString())){
                return type;
            }
        }
        return null;
    }

}
