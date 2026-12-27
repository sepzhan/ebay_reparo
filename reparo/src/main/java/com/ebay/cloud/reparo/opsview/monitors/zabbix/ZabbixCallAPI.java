package com.ebay.cloud.reparo.opsview.monitors.zabbix;

import com.ebay.cloud.reparo.config.PaasContext;

public class ZabbixCallAPI<T> {

    private String jsonrpc = "2.0";
    private String auth = null;
    private String method;
    private T params;
    private int id = 0;
    
    public ZabbixCallAPI(String auth, String method, T params){
        this.auth = auth;
        this.method = method;
        this.params = params;
        this.id = PaasContext.getRandom(99999);
    }

    public int getId() {
        return id;
    }

    public void setId(int id) {
        this.id = id;
    }

    public T getParams() {
        return params;
    }

    public void setParams(T params) {
        this.params = params;
    }

    public String getJsonrpc() {
        return jsonrpc;
    }

    public void setJsonrpc(String jsonrpc) {
        this.jsonrpc = jsonrpc;
    }

    public String getAuth() {
        return auth;
    }

    public void setAuth(String auth) {
        this.auth = auth;
    }

    public String getMethod() {
        return method;
    }

    public void setMethod(String method) {
        this.method = method;
    }
}
