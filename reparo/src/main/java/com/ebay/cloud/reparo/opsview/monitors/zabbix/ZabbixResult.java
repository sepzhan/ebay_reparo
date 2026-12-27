package com.ebay.cloud.reparo.opsview.monitors.zabbix;

public class ZabbixResult<T>{

    private String jsonrpc = "2.0";
    
    private T result;
    
    private String id;
    
    public ZabbixResult(){
        
    }
    
    public ZabbixResult(T result){
        this.result = result;
    }
    
    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public T getResponse() {
        return result;
    }

    public void setResponse(T response) {
        this.result = response;
    }

    public String getJsonrpc() {
        return jsonrpc;
    }

    public void setJsonrpc(String jsonrpc) {
        this.jsonrpc = jsonrpc;
    }
}
