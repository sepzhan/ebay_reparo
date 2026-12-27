package com.ebay.cloud.reparo.snow.validation;

public enum TraceTicketEnum {
    prod("Production"),
    dev("Development");
 
    private String vpc;
    private TraceTicketEnum(String vpc) {
        this.vpc = vpc;
    }
    public String getVPC() {
        return vpc;
    }
}