package com.ebay.cloud.reparo.jobs.tasks;

import java.util.ArrayList;
import java.util.List;

import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;
import org.apache.http.HttpResponse;
import org.apache.http.NameValuePair;
import org.apache.http.client.entity.UrlEncodedFormEntity;
import org.apache.http.client.methods.HttpDelete;
import org.apache.http.client.methods.HttpPost;
import org.apache.http.entity.ContentType;
import org.apache.http.entity.StringEntity;
import org.apache.http.message.BasicNameValuePair;
import org.apache.http.util.EntityUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.snow.service.TraceAndSnowService;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.CustomHttpClient;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.util.StringEncrypter;

public class CreateVendorRMATask {

    private static final RollingTimer Task = RollingTimer.getTimer(
        "JobsManager.CreateVendorRMA", "Vendor CreateVendorRMA");

    public static Entity describe() {
        return DescribeUtils.describeStage("CreateVendorRMATask",
            Entity.VENDOR_SERVICE,
            "Call vendor ticketing Service to create a RMA request");
    }

    public boolean execute(JobContext ctx) throws Exception {
        RollingTimer rt = Task.copy();
        try {
            rt.start();

            final JSONObject jsonResult = ctx.getJsonResult();
            final JSONObject jsonInput = ctx.getJsonInput();
            jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_CREATE_VENDOR_RMA);
            
            // Only a single target is expected for reboot
			String issue =  jsonInput.getString(JobConstants.ISSUE);
			String description =  jsonInput.getString(JobConstants.DESCRIPTION);
			
			String sasvrId = jsonResult.getString(JobConstants.TICKET_ID);
            String rackid = jsonResult.getString(JobConstants.RACKID);
            String dc = jsonResult.getString(JobConstants.DATACENTER);
            String tag = jsonResult.getString(JobConstants.ASSET_TAG);
            
            String dellSNOWEndpoint = PaasContext.getProperty("dell.servicenow.endpoint", "https://dellemcesi.service-now.com");
            String dellSNOWPassword = StringEncrypter.strDecrypt(PaasContext.getProperty("dell.servicenow.password", "b1-793D276F3C1E2351C6C0CB8FD2E883A2"));
            
            String httsProxyUri = PaasContext.getProperty("proxy.prod.https.uri", "httpproxy-tcop.vip.ebay.com");
            String httsProxyPort = PaasContext.getProperty("proxy.prod.https.port", "80");
            
            CustomHttpClient client = null;
            String token = null;
            try {	
            	
	    		try {			
	    			String endpoint = dellSNOWEndpoint+"/oauth_token.do";    			
	    			List<NameValuePair> arguments = new ArrayList<>(3);
	    	        arguments.add(new BasicNameValuePair("client_id", "d0bd0d5529c5eb405dbcc00884c2968d"));
	    	        arguments.add(new BasicNameValuePair("client_secret", "[I(`MS[-`["));
	    	        arguments.add(new BasicNameValuePair("grant_type", "password"));
	    	        arguments.add(new BasicNameValuePair("username", "ebay_API"));
	    	        arguments.add(new BasicNameValuePair("password", dellSNOWPassword));
	    			
	    	        client = NetworkUtil.getHttpClient(10000, false, httsProxyUri, Integer.parseInt(httsProxyPort));	        	      
	    	        HttpPost method = new HttpPost(endpoint);
	    	        UrlEncodedFormEntity params = new UrlEncodedFormEntity(arguments);
	    	        method.setEntity(params);
	    	        
	    	        HttpResponse resp = client.execute(method); 
	    	        String content = EntityUtils.toString(resp.getEntity());
	    	        org.codehaus.jettison.json.JSONObject o = new org.codehaus.jettison.json.JSONObject(content);
	    			if (!(resp.getStatusLine().getStatusCode() == 201 || resp.getStatusLine().getStatusCode() == 200)) {
	    				ctx.changeJobData(JobStatusEnum.ERROR, 
	    	                    "Get token failed for "+endpoint);
	    	                return false;
	    			}else{
	    				token = (String)o.get("access_token");    
	    				if(StringUtils.isNotBlank(token)){
	    					ctx.changeJobData(JobStatusEnum.EXECUTING, 
	    	                    "Get token succeeded for "+endpoint);
	    				}else{
	    					ctx.changeJobData(JobStatusEnum.ERROR, 
	        	                    "Get token failed for "+endpoint+" , Respose is "+content);
	    					return false;
	    				}
	    								
	    			}	
	    		} catch (Exception e) {
	    			ctx.changeJobData(JobStatusEnum.ERROR, 
		                    "Get token failed, "+e.getMessage());
					return false;
	    		}
            		
    			String endpoint = dellSNOWEndpoint+"/api/now/v1/table/u_ebay_incident";    			
    			String input = "{"+
    					"\"u_asset_tag\": \""+tag+"\","+
    					"\"location\": \""+dc+"\","+
    					"\"u_trace_number\": \""+sasvrId+"\","+
    					"\"u_rack_location\": \""+rackid+"\","+
    					"\"u_reported_issue\": \""+escape(issue)+"\","+
    					"\"short_description\": \""+escape(description)+"\"}";
    			
    	        HttpPost method = new HttpPost(endpoint);
    	        method.addHeader("Content-Type", "application/json");
    	        method.addHeader("Authorization", "Bearer "+token);
    	        StringEntity params = new StringEntity(input, ContentType.APPLICATION_JSON);
    	        method.setEntity(params);    	        
    	        HttpResponse resp = client.execute(method); 
    	        String content = EntityUtils.toString(resp.getEntity());
    	        org.codehaus.jettison.json.JSONObject o = new org.codehaus.jettison.json.JSONObject(content);
    	        String sysId = null;
    	        try{
    	        	sysId = o.getJSONObject("result").getString("sys_id");
    	        }catch(Exception ignore){}
    			if (!(resp.getStatusLine().getStatusCode() == 201 || resp.getStatusLine().getStatusCode() == 200)) {
    				ctx.changeJobData(JobStatusEnum.ERROR, 
    	                    "Create RMA failed for "+endpoint+" , Respose is "+content);
    	                return false;
    			}else{				
    				ctx.changeJobData(JobStatusEnum.EXECUTING, 
    	                    "Create RMA succeeded for "+endpoint+" , RMA id is "+sysId);  	
    				try{
        				TraceAndSnowService.getService().updateTicket(sasvrId, "VENDOR", "Vendor RMA "+sysId+" created through reparo API by "+ctx.getJobStateData().getOwner());
        				ctx.changeJobData(JobStatusEnum.EXECUTING, 
        	                    "Updated pending on status to 'VENDOR' for "+sasvrId);
        			}catch(Exception e){
        				ctx.changeJobData(JobStatusEnum.EXECUTING, 
        	                    "Failed to updated pending on status to 'VENDOR' for "+sasvrId);    
        				String endpoint2 = dellSNOWEndpoint+"/api/now/v1/table/u_ebay_incident/"+sysId;    			            			
            	        HttpDelete method2 = new HttpDelete(endpoint2);
            	        method.addHeader("Content-Type", "application/json");
            	        method.addHeader("Authorization", "Bearer "+token);            	           	       
            	        resp = client.execute(method2); 
            	        content = EntityUtils.toString(resp.getEntity());
            			if (!(resp.getStatusLine().getStatusCode() == 204)) {
            				ctx.changeJobData(JobStatusEnum.ERROR, 
            	                    "Rollback RMA creation failed for "+endpoint+" , Respose is "+content);
            			}else{				
            				ctx.changeJobData(JobStatusEnum.ERROR, 
            	                    "Rollback RMA creation succeed for "+endpoint+" , Respose is "+content);
            			}
            			return false;
        			}
    			}	
    		} catch (Exception e) {
    			ctx.changeJobData(JobStatusEnum.ERROR, 
	                    "Get token failed, "+e.getMessage());
				return false;
    		} finally{
    			if(client!=null){
    				client.cleanup();
    			}
    		}
    		
            return true;
            
        } finally {
            rt.stop();
        }
    }
    
    private String escape(String raw) {
    	if(raw==null){
    		return null;
    	}
        String escaped = raw;
        escaped = escaped.replace("\\", "\\\\");
        escaped = escaped.replace("\"", "\\\"");
        escaped = escaped.replace("\b", "\\b");
        escaped = escaped.replace("\f", "\\f");
        escaped = escaped.replace("\n", "\\n");
        escaped = escaped.replace("\r", "\\r");
        escaped = escaped.replace("\t", "\\t");
        return escaped;
    }
}
