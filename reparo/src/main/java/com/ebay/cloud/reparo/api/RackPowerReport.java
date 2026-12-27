package com.ebay.cloud.reparo.api;

import java.util.Date;

public class RackPowerReport {
    private String rack_id;
    private String platform;
    private String sku;
    private String rack_onboarded_days;
    private String avg_24hr_watts;
    private String max_24hr_watts;
    private String avg_weekly_watts;
    private String max_weekly_watts;
    private String assets_total;
    private String assets_used;
    private String assets_free;
    private String assets_provisioned;
    private String assets_allocated;
    private String assets_warmcache;
    private String assets_coldcache;
    private Date update_time;

    public String getRack_id() {
        return rack_id;
    }

    public void setRack_id(String rack_id) {
        this.rack_id = rack_id;
    }

    public String getPlatform() {
        return platform;
    }

    public void setPlatform(String platform) {
        this.platform = platform;
    }

    public String getSku() {
        return sku;
    }

    public void setSku(String sku) {
        this.sku = sku;
    }

    public String getRack_onboarded() {
        return rack_onboarded_days;
    }

    public void setRack_onboarded_days(String rack_onboarded_days) {
        this.rack_onboarded_days = rack_onboarded_days;
    }

    public String getAvg_24hr_watts() {
        return avg_24hr_watts;
    }

    public void setAvg_24hr_watts(String avg_24hr_watts) {
        this.avg_24hr_watts = avg_24hr_watts;
    }

    public String getMax_24hr_watts() {
        return max_24hr_watts;
    }

    public void setMax_24hr_watts(String max_24hr_watts) {
        this.max_24hr_watts = max_24hr_watts;
    }

    public String getAvg_weekly_watts() {
        return avg_weekly_watts;
    }

    public void setAvg_weekly_watts(String avg_weekly_watts) {
        this.avg_weekly_watts = avg_weekly_watts;
    }

    public String getMax_weekly_watts() {
        return max_weekly_watts;
    }

    public void setMax_weekly_watts(String max_weekly_watts) {
        this.max_weekly_watts = max_weekly_watts;
    }

    public String getAssets_total() {
        return assets_total;
    }

    public void setAssets_total(String assets_total) {
        this.assets_total = assets_total;
    }

    public String getAssets_used() {
        return assets_used;
    }

    public void setAssets_used(String assets_used) {
        this.assets_used = assets_used;
    }

    public String getAssets_free() {
        return assets_free;
    }

    public void setAssets_free(String assets_free) {
        this.assets_free = assets_free;
    }

    public String getAssets_provisioned() {
        return assets_provisioned;
    }

    public void setAssets_provisioned(String assets_provisioned) {
        this.assets_provisioned = assets_provisioned;
    }

    public String getAssets_allocated() {
        return assets_allocated;
    }

    public void setAssets_allocated(String assets_allocated) {
        this.assets_allocated = assets_allocated;
    }

    public String getAssets_warmcache() {
        return assets_warmcache;
    }

    public void setAssets_warmcache(String assets_warmcache) {
        this.assets_warmcache = assets_warmcache;
    }

    public String getAssets_coldcache() {
        return assets_coldcache;
    }

    public void setAssets_coldcache(String assets_coldcache) {
        this.assets_coldcache = assets_coldcache;
    }

    public Date getUpdate_time() {
        return update_time;
    }

    public void setUpdate_time(Date update_time) {
        this.update_time = update_time;
    }
}
