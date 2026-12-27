package integration.com.ebay.cloud.reparo.integration;

import java.util.Random;

import org.apache.http.HttpResponse;
import org.apache.http.client.methods.HttpGet;
import org.apache.http.client.methods.HttpRequestBase;
import org.apache.http.util.EntityUtils;
import org.codehaus.jettison.json.JSONObject;
import org.springframework.http.MediaType;

import com.ebay.cloud.reparo.auth.AuthManager;
import com.ebay.cloud.reparo.util.CustomHttpClient;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.log.TrackLOG;
import com.ebay.cloud.reparo.util.log.TrackLogger;

public class CommonFunction {
	private static final TrackLogger trackLogger = TrackLOG.TrackLogger();
	public static String addPre = "http://slcreparo-4xwxh-tess0040.stratus.slc.ebay.com:8080/";
	public static String token = "";
	private static String note = " [CommonFunction] ";
	public static int index = 0;
	public static String name = null;
	public static String rackid = null;
	
	public static boolean exist = false; //ASSET00440450

	
	public static void login(HttpRequestBase request) {
    	//String token = AuthManager.getInstance().getProdAuthToken();
		request.addHeader("content-type", "application/json; charset=UTF-8");
        request.addHeader("Accept", MediaType.APPLICATION_JSON.toString());
		request.addHeader("X-Auth-Token",token);
		//trackLogger.track(CommonFunction.class, "------",note + "login token is :" + token);
		//System.out.println(note + "login token is :" + token);
	}
	public static void select(CustomHttpClient client){		
		trackLogger.track(CommonFunction.class, "------",note + "[select]request warmcache assets");
		System.out.println(note + "[select]request warmcache assets");
		//https://reparo.stratus.ebay.com/reparo/search/assets/warmcache?filter=reservedResource:=RR-Hadoop&output=json
    	HttpGet request = new HttpGet(addPre + "/reparo/search/assets/warmcache?filter=reservedResource:=RR-Hadoop&output=json");
    	trackLogger.track(CommonFunction.class, "------","[CommonFunction.select]address is :" + addPre + "/reparo/search/assets/warmcache?filter=reservedResource:=RR-Hadoop&output=json");
    	System.out.println("[CommonFunction.select]address is :" + addPre + "/reparo/search/assets/warmcache?filter=reservedResource:=RR-Hadoop&output=json");
    	CommonFunction.login(request);	 
    	try {
    		trackLogger.track(CommonFunction.class, "------","[CommonFunction.select]request is :" + request);
    		System.out.println("[CommonFunction.select]request is :" + request);
    		HttpResponse resp = client.execute(request); ///
    		trackLogger.track(CommonFunction.class, "------","[CommonFunction.select]response is :" + resp);
    		System.out.println("[CommonFunction.select]response is :" + resp);
    		String content = EntityUtils.toString(resp.getEntity());
            //trackLogger.track(CommonFunction.class, "------","[CommonFunction.select]content is :" + content);
            JSONObject o = new JSONObject(content); 
            //trackLogger.track(CommonFunction.class, "------","[CommonFunction.select]JSONObject is :" + o);
            JSONObject resObj = o.getJSONObject("result");//next level body "result"
            //trackLogger.track(CommonFunction.class, "------","[CommonFunction.select]JSONObject resObj is :" + resObj);
            //trackLogger.track(CommonFunction.class, "------","[CommonFunction.select]result is :" + resObj.getJSONArray("result"));
            trackLogger.track(CommonFunction.class, "------","[CommonFunction.select]length is :" + resObj.getJSONArray("result").length());
            System.out.println("[CommonFunction.select]length is :" + resObj.getJSONArray("result").length());
            if(resObj.getJSONArray("result")!=null && resObj.getJSONArray("result").length()>0){
            	Random ra =new Random();
            	index = ra.nextInt(1000);
            	String result = resObj.getJSONArray("result").getJSONObject(index).toString();
            	trackLogger.track(CommonFunction.class, "------","[CommonFunction.select]index is :" + index);
            	System.out.println("[CommonFunction.select]index is :" + index);
            	
            	JSONObject obj = new JSONObject(result);
            	name = obj.getString("_name");//eg. ASSET00328369
            	rackid = obj.getString("rackid");//eg. LVS:LVS01:01-620:13:07
            	trackLogger.track(CommonFunction.class, "------","[CommonFunction.select]name is :" + name);
            	System.out.println("[CommonFunction.select]name is :" + name);
                trackLogger.track(CommonFunction.class, "------","[CommonFunction.select]rackid is :" + rackid);
                System.out.println("[CommonFunction.select]rackid is :" + rackid);
                
              //verify "ASSET00440450" is a warm cache
                for(int i = 0 ; i < resObj.getJSONArray("result").length() ; i++) {
                	String res = resObj.getJSONArray("result").getJSONObject(i).toString();
                	JSONObject object = new JSONObject(res);
                	String cachename = object.getString("_name");
                	if(cachename.equals("ASSET00440450")) {//"ASSET00328366"
                		exist = true;
                		break;
                	}
                }
            }
         }catch(Exception e){
        	 e.printStackTrace();
         }
	}
}
