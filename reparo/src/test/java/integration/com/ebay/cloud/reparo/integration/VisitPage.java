package integration.com.ebay.cloud.reparo.integration;

import org.apache.http.HttpResponse;
import org.apache.http.client.methods.HttpGet;

import com.ebay.cloud.reparo.util.CustomHttpClient;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.util.log.TrackLOG;
import com.ebay.cloud.reparo.util.log.TrackLogger;

public class VisitPage{
	private static final TrackLogger trackLogger = TrackLOG.TrackLogger();

	public static boolean run(String addr){
		try {
			CustomHttpClient client = NetworkUtil.getHttpClient(NetworkUtil.DATA_TIMEOUT, false);
			LOG.INFO(VisitPage.class, "addr : " + addr);
    		HttpGet request = new HttpGet(addr);
    		LOG.INFO(VisitPage.class,"request is : " + request);
        	HttpResponse resp = client.execute(request); 
			trackLogger.track(VisitPage.class, "------", "response is : " + resp);
			System.out.println("[VisitPage]" + "response is : " + resp);
    	}catch(Exception e) {
    		e.printStackTrace();
    		return false;
    	}
    	return true;
	}	
}