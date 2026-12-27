package com.ebay.cloud.reparo.opsview.monitors.zabbix;

import com.ebay.cloud.reparo.config.PaasContext;

public class Authenticate {

    private String user;
    private String password;
    
    public Authenticate() {
        this.user = PaasContext.getProperty("opsview.zabbix.user", "api_user");
        this.password = PaasContext.getProperty("opsview.zabbix.password", "zabbix");;
    }

    public String getUser() {
        return user;
    }
    public void setUser(String user) {
        this.user = user;
    }

    public String getPassword() {
        return password;
    }
    public void setPassword(String password) {
        this.password = password;
    }
}
