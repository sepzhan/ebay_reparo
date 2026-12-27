package com.ebay.cloud.reparo.opsview.monitors.zabbix;

public class Service {

    private String serviceid;
    private String name;
    private String status;
    private String algorithm;
    private String triggerid;
    private String showsla;
    private String goodsla;
    private Dependency[] dependencies;
    
    public Service() { }

    public String getServiceid() {
        return serviceid;
    }
    public void setServiceid(String serviceid) {
        this.serviceid = serviceid;
    }

    public String getName() {
        return name;
    }
    public void setName(String name) {
        this.name = name;
    }

    public String getStatus() {
        return status;
    }
    public void setStatus(String status) {
        this.status = status;
    }

    public String getAlgorithm() {
        return algorithm;
    }
    public void setAlgorithm(String algorithm) {
        this.algorithm = algorithm;
    }

    public String getTriggerid() {
        return triggerid;
    }
    public void setTriggerid(String triggerid) {
        this.triggerid = triggerid;
    }

    public String getShowsla() {
        return showsla;
    }
    public void setShowsla(String showsla) {
        this.showsla = showsla;
    }

    public String getGoodsla() {
        return goodsla;
    }
    public void setGoodsla(String goodsla) {
        this.goodsla = goodsla;
    }

    public Dependency[] getDependencies() {
        return dependencies;
    }
    public void setGoodsla(Dependency[] dependencies) {
        this.dependencies = dependencies;
    }

    public class Dependency { 
        private String linkid;
        private String serviceid;
        private String serviceupid;
        private String servicedownid;

        public Dependency() { }

        public String getServiceid() {
            return serviceid;
        }
        public void setServiceid(String serviceid) {
            this.serviceid = serviceid;
        }

        public String getServiceupid() {
            return serviceupid;
        }
        public void setServiceupid(String serviceupid) {
            this.serviceupid = serviceupid;
        }

        public String getServicedownid() {
            return servicedownid;
        }
        public void setServicedownid(String servicedownid) {
            this.servicedownid = servicedownid;
        }
    }
}
