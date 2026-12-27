package com.ebay.cloud.reparo.api;

import java.util.Date;

public class GpuAssetStats {
    private String asset_id;
    private String rack_id;
    private String gpu_type;
    private String sku;
    private String compute_type;
    private int gpu_eccerror_count;
    private int gpu_lowpower_count;
    private int gpu_lost_count;
    private int gpu_total_number;
    private String power_usage;
    private String reserved_resource;
    private String admin_status;
    private String health_status;
    private String fqdn;
    private String ticket_id;
    private String ticket_number;
    private String pending_status;
    private String ticket_status;
    private String resolution;
    private int pending_days;
    private String error_message;
    private Date create_time;
    private Date audit_time;

    public String getAsset_id() {
        return asset_id;
    }

    public void setAsset_id(String asset_id) {
        this.asset_id = asset_id;
    }

    public String getRack_id() {
        return rack_id;
    }

    public void setRack_id(String rack_id) {
        this.rack_id = rack_id;
    }

    public String getGpu_type() {
        return gpu_type;
    }

    public void setGpu_type(String gpu_type) {
        this.gpu_type = gpu_type;
    }

    public String getSku() {
        return sku;
    }

    public void setSku(String sku) {
        this.sku = sku;
    }

    public String getCompute_type() {
        return compute_type;
    }

    public void setCompute_type(String compute_type) {
        this.compute_type = compute_type;
    }

    public int getGpu_eccerror_count() {
        return gpu_eccerror_count;
    }

    public void setGpu_eccerror_count(int gpu_eccerror_count) {
        this.gpu_eccerror_count = gpu_eccerror_count;
    }

    public int getGpu_lowpower_count() {
        return gpu_lowpower_count;
    }

    public void setGpu_lowpower_count(int gpu_lowpower_count) {
        this.gpu_lowpower_count = gpu_lowpower_count;
    }

    public int getGpu_lost_count() {
        return gpu_lost_count;
    }

    public void setGpu_lost_count(int gpu_lost_count) {
        this.gpu_lost_count = gpu_lost_count;
    }

    public int getGpu_total_number() {
        return gpu_total_number;
    }

    public void setGpu_total_number(int gpu_total_number) {
        this.gpu_total_number = gpu_total_number;
    }

    public String getPower_usage() {
        return power_usage;
    }

    public void setPower_usage(String power_usage) {
        this.power_usage = power_usage;
    }

    public String getReserved_resource() {
        return reserved_resource;
    }

    public void setReserved_resource(String reserved_resource) {
        this.reserved_resource = reserved_resource;
    }

    public String getAdmin_status() {
        return admin_status;
    }

    public void setAdmin_status(String admin_status) {
        this.admin_status = admin_status;
    }

    public String getTicket_id() {
        return ticket_id;
    }

    public void setTicket_id(String ticket_id) {
        this.ticket_id = ticket_id;
    }

    public String getPending_status() {
        return pending_status;
    }

    public void setPending_status(String pending_status) {
        this.pending_status = pending_status;
    }

    public String getResolution() {
        return resolution;
    }

    public void setResolution(String resolution) {
        this.resolution = resolution;
    }

    public int getPending_days() {
        return pending_days;
    }

    public void setPending_days(int pending_days) {
        this.pending_days = pending_days;
    }

    public Date getCreate_time() {
        return create_time;
    }

    public void setCreate_time(Date create_time) {
        this.create_time = create_time;
    }

    public String getError_message() {
        return error_message;
    }

    public void setError_message(String error_message) {
        this.error_message = error_message;
    }

    public String getTicket_number() {
        return ticket_number;
    }

    public void setTicket_number(String ticket_number) {
        this.ticket_number = ticket_number;
    }

    public String getTicket_status() {
        return ticket_status;
    }

    public void setTicket_status(String ticket_status) {
        this.ticket_status = ticket_status;
    }

    public String getFqdn() {
        return fqdn;
    }

    public void setFqdn(String fqdn) {
        this.fqdn = fqdn;
    }

    public Date getAudit_time() {
        return audit_time;
    }

    public void setAudit_time(Date audit_time) {
        this.audit_time = audit_time;
    }

    public String getHealth_status() {
        return health_status;
    }

    public void setHealth_status(String health_status) {
        this.health_status = health_status;
    }
}
