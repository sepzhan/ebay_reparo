package integration.com.ebay.cloud.reparo.integration;

import java.io.IOException;
import java.net.URLEncoder;

import org.apache.http.HttpResponse;
import org.apache.http.client.ClientProtocolException;
import org.apache.http.client.methods.HttpGet;
import org.apache.http.util.EntityUtils;
import org.codehaus.jettison.json.JSONObject;
import org.springframework.http.MediaType;

import com.ebay.cloud.reparo.auth.AuthManager;
import com.ebay.cloud.reparo.cms.CMSUpdate;
import com.ebay.cloud.reparo.util.CustomHttpClient;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.util.log.TrackLOG;
import com.ebay.cloud.reparo.util.log.TrackLogger;
import com.ebay.content.editor.StringUtils;

public class FixAssetJobTest {
	private static final TrackLogger trackLogger = TrackLOG.TrackLogger();
	private static String note = " [FixAssetJobTest] ";
	public static boolean run(String name, String rackid, CustomHttpClient client){
		try {
            String newRackId = URLEncoder.encode(rackid, "UTF-8");//eg. �?--> %3A  , | --> %7C
            trackLogger.track(FixAssetJobTest.class, "------",note + "request fixasset");
            String fixAssetAddr = CommonFunction.addPre + "/reparo/remediate/fixasset/" + newRackId + "/" + name + "?output=json";
			trackLogger.track(FixAssetJobTest.class, "------",  note + "request address is :" + fixAssetAddr);
            HttpGet fixAssetRequest = new HttpGet(fixAssetAddr);
        	CommonFunction.login(fixAssetRequest);	 
            HttpResponse fixAssetResp = client.execute(fixAssetRequest); 
            String fixAssetContent = EntityUtils.toString(fixAssetResp.getEntity());
            JSONObject fixAssetObj = new JSONObject(fixAssetContent); 
            JSONObject statusObj = fixAssetObj.getJSONObject("status");
            String curStatus = statusObj.getString("statusCode");
            if(!curStatus.equals("200")) {
            	trackLogger.track(FixAssetJobTest.class, "------", note + "ERROR status code is : " + curStatus);
            	trackLogger.track(FixAssetJobTest.class, "------",note + "return FALSE");
            	return false;
            }
            String msg = fixAssetObj.getString("id");
            String newmsg = URLEncoder.encode(msg, "UTF-8");
            int num = 0;
            while(true) {
            	String addr4 = CommonFunction.addPre +  "/reparo/jobs/details/" + newmsg + "?output=json";
        		trackLogger.track(FixAssetJobTest.class, "------", note + "request address is :" + addr4);
        		System.out.println(note + "request address is :" + addr4);
    	        HttpGet request4 = new HttpGet(addr4);//paste
    	        HttpResponse resp4 = client.execute(request4); //paste
    	        String content4 = EntityUtils.toString(resp4.getEntity());//paste
    	        JSONObject o4 = new JSONObject(content4); //paste
    	        JSONObject res4 = o4.getJSONObject("result");
    	        if(res4.getJSONArray("result")!=null && res4.getJSONArray("result").length()>0){
    	        	String s = res4.getJSONArray("result").getJSONObject(0).toString();
    	        	JSONObject obj = new JSONObject(s);
    	        	String exeStatus = obj.getString("executionStatus");
    	        	if(exeStatus.equals("RUNNING") || exeStatus.equals("SCHEDULED")) {
    	        		trackLogger.track(FixAssetJobTest.class, "------",note + "�?" + num + "�?" + " : " + exeStatus);
    	        		System.out.println(note + "�?" + num + "�?" + " : " + exeStatus);
        	        	num++;
    	        	}
    	        	else if(exeStatus.equals("COMPLETED")) {
    	        		trackLogger.track(FixAssetJobTest.class, "------", note + "�?" + num + "�?" + "Final status :" + " : " + exeStatus);
    	        		System.out.println(note + "�?" + num + "�?" + "Final status :" + " : " + exeStatus);
    	        		return true;
    	        	}
    	        	else {
    	        		trackLogger.track(FixAssetJobTest.class, "------", note + "Final status : " + exeStatus);
    	        		System.out.println( note + "Final status : " + exeStatus);
    	        		return false;
    	        	}
    	        }
    	        if(num > 180) {//180min
    	        	trackLogger.track(FixAssetJobTest.class, "------", note + "[ERROR]:time out");
    	        	System.out.println(note + "[ERROR]:time out");
    	        	return false;
    	        }
    	        Thread.sleep(60*1000);//1min
            }
    	}catch(Exception e) {
    		e.printStackTrace();
    		return false;
    	}
	}		
}