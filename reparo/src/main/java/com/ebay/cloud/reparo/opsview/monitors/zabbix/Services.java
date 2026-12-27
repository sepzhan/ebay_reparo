package com.ebay.cloud.reparo.opsview.monitors.zabbix;

public class Services {

    private String output;
    private String selectDependencies;
    
    public Services() {
        this.output = "extend";
        this.selectDependencies = "extend";
    }

    public String getOutput() {
        return output;
    }
    public void setOutput(String output) {
        this.output = output;
    }

    public String getSelectDependencies() {
        return selectDependencies;
    }
    public void setSelectDependencies(String deps) {
        this.selectDependencies = deps;
    }
}
