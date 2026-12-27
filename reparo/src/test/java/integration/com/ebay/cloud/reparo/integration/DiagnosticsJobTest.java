package integration.com.ebay.cloud.reparo.integration;

import java.net.URLEncoder;

import org.apache.http.HttpResponse;
import org.apache.http.client.methods.HttpGet;
import org.apache.http.util.EntityUtils;
import org.codehaus.jettison.json.JSONObject;

import com.ebay.cloud.reparo.util.CustomHttpClient;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.log.TrackLOG;
import com.ebay.cloud.reparo.util.log.TrackLogger;

public class DiagnosticsJobTest {
	private static final TrackLogger trackLogger = TrackLOG.TrackLogger();
	public static boolean run(String name, String rackid, CustomHttpClient client){
		try {
            String newRackId = URLEncoder.encode(rackid, "UTF-8");//eg. �?--> %3A  , | --> %7C
            String diagnostics = CommonFunction.addPre + "/reparo/diagnostics/" + newRackId + "/" + name + "?output=json";
            trackLogger.track(DiagnosticsJobTest.class, "------","[DiagnosticsJobTest]request Diagnostics_asset addr : " + diagnostics);
            System.out.println("[DiagnosticsJobTest]request Diagnostics_asset addr : " + diagnostics);
    		HttpGet request = new HttpGet(diagnostics);
        	CommonFunction.login(request);	 
        	Thread.sleep(5 * 60 * 1000);
            HttpResponse resp = client.execute(request); 
            String content = EntityUtils.toString(resp.getEntity());
            JSONObject obj = new JSONObject(content); 
            JSONObject statusObj = obj.getJSONObject("status");
            String curStatus = statusObj.getString("statusCode");
            if(!curStatus.equals("200")) {
            	trackLogger.track(DiagnosticsJobTest.class, "------","[DiagnosticsJobTest]ERROR status code is : " + curStatus);
            	System.out.println("[DiagnosticsJobTest]ERROR status code is : " + curStatus);
            	return false;
            }
            String msg = obj.getString("id");
    		trackLogger.track(DiagnosticsJobTest.class, "------","[DiagnosticsJobTest]request id : " + msg);    
    		System.out.println("[DiagnosticsJobTest]request id : " + msg);    
    	}catch(Exception e) {
    		e.printStackTrace();
    		return false;
    	}
    	return true;
	}		

}
