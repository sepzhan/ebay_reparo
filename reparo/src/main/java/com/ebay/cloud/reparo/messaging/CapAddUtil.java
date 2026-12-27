package com.ebay.cloud.reparo.messaging;

import java.util.HashMap;
import java.util.Map;

import net.sf.json.JSONArray;
import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;
import org.apache.http.entity.StringEntity;
import org.jsoup.helper.Validate;

import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.util.EmailClient;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.util.PropertyExpander;
import com.ebay.cloud.reparo.util.NetworkUtil.NetworkResponse;
import com.ebay.cloud.reparo.zabbix.APIClient;

public class CapAddUtil {
	private APIClient zabbixClient=null;
	public CapAddUtil(){
		zabbixClient=new APIClient();
	}
    public void capAdd(String message) {
        EntityResponse r = new EntityResponse("addCapacity",  "", null, null, null);
        try {
            JSONObject json = JSONObject.fromObject(message);
            String az = json.containsKey("az") ? json.getString("az") : null;
            az = az.toLowerCase();
            Validate.isTrue(StringUtils.isNotEmpty(az), "AZ value cannot be null");
            String triggerid = json.containsKey("id") ? json.getString("id") : null;
            Validate.isTrue(StringUtils.isNotEmpty(triggerid), "Trigger id cannot be null");
            
            String auth = zabbixClient.zabbixAuth(az);
            Validate.isTrue(StringUtils.isNotBlank(auth), "Zabbix auth value cannot be null");
            zabbixClient.zabbixTrigger(az, auth, triggerid, json);
            zabbixClient.zabbixItem(az, auth, json.getString("itemid"), json);
            
            String vpc = json.containsKey("vpc") ? json.getString("vpc") : null;
            Validate.isTrue(StringUtils.isNotBlank(vpc), "vpc value cannot be null");
            vpc = vpc.contains("mpt") ? "prod" : vpc;  
            
            String cell = json.containsKey("cell") ? json.getString("cell") : "01";
            
            String vmcount = json.containsKey("num") ? json.getString("num") : null;
            Validate.isTrue(StringUtils.isNotBlank(vmcount), "vm count cannot be null");
            
            String flavor = json.containsKey("flavor") ? json.getString("flavor") : null;
            Validate.isTrue(StringUtils.isNotBlank(flavor), "flavor value cannot be null");
            flavor = PaasContext.getProperty("capadd."+az+"."+flavor+".flavor", "std");
            
            String threshold = json.containsKey("threshold") ? json.getString("threshold") : null;
            Validate.isTrue(StringUtils.isNotBlank(threshold), "threshold cannot be null");
            
            String expression = json.containsKey("expression") ? json.getString("expression") : null;
            JSONObject input = new JSONObject();
            input.put("vmcount", vmcount);
            input.put("threshold", threshold);
            input.put("triggerid", triggerid);
            input.put("expression", expression);
            
            if ("anonymous".equalsIgnoreCase(r.getUser())) {
	            r.setUser(PaasContext.getProperty("zabbix.auto.user", "zabbix_auto_user"));
	        }
            int countToAdd = Integer.parseInt(threshold) - Integer.parseInt(vmcount);
            int count = 0;
            if (countToAdd > PaasContext.getIntProperty("capadd.hypervisor.vmcount", 10)) {
                count = countToAdd / PaasContext.getIntProperty("capadd.hypervisor.vmcount", 10);
            } else {
               count = 1; 
            } 
            /*
            if (count > 0) {
                JobsManager.getInstance().addcapacity(r, String.valueOf(count), az, cell, vpc, flavor, null, 
                		PaasContext.getProperty("phantom.capadd.provisioning.default","IAAS"),"", null, null, input.toString(),
                        PaasContext.getBooleanProperty("kafka.capadd.dryrun", false), null, null);
            }*/           
            LOG.DEBUG(this, "Cap Add job successfully kicked off for :" + json.toString());
        } catch (Exception e) {
            LOG.ERROR(this, e, "Kafka exception occured: " + message);
            sendFailureEmailNotification(e, message);
        }
        
    }
    
    public void sendFailureEmailNotification(Exception e, String message) {
        try {
            Map<String, String> properties = new HashMap<String, String>();
            String subject = "Kafka Message Failure";
            properties.put("reason", e.getMessage());
            properties.put("payload", message);
            properties.put("subject", subject);
            String content = PropertyExpander.expandFile(
                    PaasContext.getHome() + 
                    PaasContext.getProperty("ctx.mail.notify.kafkaerror.template"),
                    properties
            );
            EmailClient.getInstance().sendHTML(
                    subject,
                    content,
                    PaasContext.getProperty("job.JobMonitor.email"), null, null);
        } catch (Exception ex) {
            LOG.ERROR(this, e, "Failure sending email on Kafka message exception" + ex);
        }
        
    }

}
