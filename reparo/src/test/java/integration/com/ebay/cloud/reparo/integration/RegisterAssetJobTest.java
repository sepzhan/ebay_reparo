package integration.com.ebay.cloud.reparo.integration;

import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;

import org.apache.http.HttpResponse;
import org.apache.http.NameValuePair;
import org.apache.http.client.entity.UrlEncodedFormEntity;
import org.apache.http.client.methods.HttpGet;
import org.apache.http.client.methods.HttpPost;
import org.apache.http.entity.StringEntity;
import org.apache.http.message.BasicNameValuePair;
import org.apache.http.util.EntityUtils;
import org.codehaus.jettison.json.JSONObject;
import org.springframework.http.MediaType;

import com.ebay.cloud.reparo.auth.AuthManager;
import com.ebay.cloud.reparo.snow.SnowClient.UpdateType;
import com.ebay.cloud.reparo.util.CustomHttpClient;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.log.TrackLOG;
import com.ebay.cloud.reparo.util.log.TrackLogger;

public class RegisterAssetJobTest {
	private static String note = " [RegisterAssetJobTest] ";
	private static final TrackLogger trackLogger = TrackLOG.TrackLogger();

	public static boolean run(String name, String rackid, CustomHttpClient client){
		try {
            String newRackId = URLEncoder.encode(rackid, "UTF-8");//eg. �?--> %3A  , | --> %7C
            String newName = URLEncoder.encode(name, "UTF-8");
    		trackLogger.track(RegisterAssetJobTest.class, "------",note + "[select]request warmcache assets");
    		System.out.println(note + "[select]request warmcache assets");


            trackLogger.track(RegisterAssetJobTest.class, "------", note + "request registerasset");
            System.out.println(note + "request registerasset");
            String addr = CommonFunction.addPre + "/reparo/bootstrap/registerasset/" + newRackId + "/" + newName + "";
    		trackLogger.track(RegisterAssetJobTest.class, "------", note + "address is " + addr);
    		System.out.println(note + "address is " + addr);
            HttpPost request = new HttpPost(addr);
        	CommonFunction.login(request);
        	List<NameValuePair> arguments = new ArrayList<>(3);
	        arguments.add(new BasicNameValuePair("output", "json"));
	        //arguments.add(new BasicNameValuePair("reason", "for test"));
	        UrlEncodedFormEntity params = new UrlEncodedFormEntity(arguments);
	        request.setEntity(params);
            HttpResponse fixAssetResp = client.execute(request); //HTTP/1.1 405 Method Not Allowed 
            
            String fixAssetContent = EntityUtils.toString(fixAssetResp.getEntity());
            JSONObject fixAssetObj = new JSONObject(fixAssetContent); 
            JSONObject statusObj = fixAssetObj.getJSONObject("status");
            String curStatus = statusObj.getString("statusCode");
            if(!curStatus.equals("200")) {
            	trackLogger.track(RegisterAssetJobTest.class, "------", note + "ERROR status code is : " + curStatus);
            	System.out.println( note + "ERROR status code is : " + curStatus);
            	return false;
            }
            String msg = fixAssetObj.getString("id");
            String newmsg = URLEncoder.encode(msg, "UTF-8");
            int num = 0;
            while(true) {
            	String addr4 = CommonFunction.addPre + "/reparo/jobs/details/" + newmsg + "?output=json";
        		trackLogger.track(RegisterAssetJobTest.class, "------", note + "address is " + addr4);
        		System.out.println( note + "address is " + addr4);
    	        HttpGet request4 = new HttpGet(addr4);//paste
    	        HttpResponse resp4 = client.execute(request4); //paste
    	        String content4 = EntityUtils.toString(resp4.getEntity());//paste
    	        JSONObject o4 = new JSONObject(content4); //paste
    	        JSONObject res4 = o4.getJSONObject("result");
    	        if(res4.getJSONArray("result")!=null && res4.getJSONArray("result").length()>0){
    	        	String s = res4.getJSONArray("result").getJSONObject(0).toString();
    	        	JSONObject obj = new JSONObject(s);
    	        	String exeStatus = obj.getString("executionStatus");
    	        	if(!exeStatus.equals("RUNNING") && !exeStatus.equals("SCHEDULED")) {
    	        		trackLogger.track(RegisterAssetJobTest.class, "------", note + "Final status : " + exeStatus);
    	        		System.out.println(note + "Final status : " + exeStatus);
    	        		break;
    	        	}
    	        	trackLogger.track(RegisterAssetJobTest.class, "------", note + "�?" + num + "�?" + " : " + exeStatus);
    	        	System.out.println(note + "�?" + num + "�?" + " : " + exeStatus);
    	        	num++;
    	        }
    	        if(num > 120) {//2 * 60min
    	        	trackLogger.track(RegisterAssetJobTest.class, "------", note + "[ERROR]:time out");
    	        	System.out.println(note + "[ERROR]:time out");
    	        	break;
    	        }
    	        Thread.sleep(60*1000);//1min
            }
    		
    	}catch(Exception e) {
    		e.printStackTrace();
    		return false;
    	}
    	return true;
    }
}
