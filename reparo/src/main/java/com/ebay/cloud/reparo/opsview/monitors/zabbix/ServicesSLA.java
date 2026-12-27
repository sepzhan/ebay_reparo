package com.ebay.cloud.reparo.opsview.monitors.zabbix;

import com.ebay.cloud.reparo.config.PaasContext;

public class ServicesSLA {

    private String serviceids;
    private Interval[] intervals;
    
    public ServicesSLA(String serviceid) { 
        setServiceids(serviceid);
        Interval[] intervals = new Interval[1];
        long unixTime = System.currentTimeMillis() / 1000L;
        // Previous 10 minutes
        intervals[0] = new Interval(unixTime - (PaasContext.getIntProperty("opsview.zabbix.minutes", 10) * 60), unixTime);
        setIntervals(intervals);
    }

    public String getServiceids() {
        return serviceids;
    }
    public void setServiceids(String serviceids) {
        this.serviceids = serviceids;
    }

    public Interval[] getIntervals() {
        return intervals;
    }
    public void setIntervals(Interval[] intervals) {
        this.intervals = intervals;
    }

    public class Interval {
        private long from;
        private long to;

        public Interval(long from, long to) {
            this.from = from;
            this.to = to;
        }
    }
}
