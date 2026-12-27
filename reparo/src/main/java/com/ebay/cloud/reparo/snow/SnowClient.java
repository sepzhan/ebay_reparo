package com.ebay.cloud.reparo.snow;

import java.io.BufferedReader;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.URL;
import java.net.URLEncoder;
import java.text.DateFormat;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.apache.commons.codec.binary.Base64;
import org.apache.commons.io.IOUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.http.HttpResponse;
import org.apache.http.client.methods.HttpGet;
import org.apache.http.client.methods.HttpPost;
import org.apache.http.client.methods.HttpRequestBase;
import org.apache.http.entity.StringEntity;
import org.apache.http.util.EntityUtils;
import org.codehaus.jettison.json.JSONArray;
import org.codehaus.jettison.json.JSONObject;
import org.springframework.http.MediaType;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.bm.management.DefaultPerfromRequest;
import com.ebay.cloud.reparo.cache.CacheManager;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.index.BuildTickets;
import com.ebay.cloud.reparo.jobs.cronjobs.VendorDoneSharkJob;
import com.ebay.cloud.reparo.snow.service.TraceAndSnowService;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.util.CustomHttpClient;
import com.ebay.cloud.reparo.util.DateUtil;
import com.ebay.cloud.reparo.util.EntityUtil;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;

import edu.emory.mathcs.backport.java.util.Collections;



public class SnowClient {
	
	private static final String username = PaasContext.getProperty("snow.username", "u_sa_ebay_reparo");
    private static final String password = PaasContext.getProperty("snow.password", "b1-B6D704A1A3D47AB615FDFC04C949CBAC");
    private static final String snowPostUrl = PaasContext.getProperty("snow.post.uri", "https://ebaysnow.vip.ebay.com/api/message/send");
    private static final String snowQueryUrl = PaasContext.getProperty("snow.query.uri", "https://ebayinc.service-now.com/api/now/table");
    private static final String snowAttachUrl = PaasContext.getProperty("snow.attach.uri", "https://ebayinc.service-now.com/api/now/attachment/file");
    private final static int MAX_DESC = 250;
    private final static int MAX_COMMENTS = 4000;
    
    private static SnowClient s_service = null;
    public static synchronized SnowClient getService(){
        if (s_service == null) {
            LOG.INFO(TraceAndSnowService.class, "Initialized SnowClient Service");
            s_service = new SnowClient();
        }
        return s_service;
    }
    
    public static enum QueryType {
    	CAPREQ("alm_hardware"),CHGREQ("change_request"),SCTASK("sc_task"),WFINC("u_reparo_wfinc_read"),STDREQ("x_ebay_service_por_import_standard_request"),L1TASK("task_rel_task"),CITASK("task_ci"),CAPEXE("x_ebay_capacity_execution_line");		
		public final String name;		 
		QueryType(String name) {
		   this.name = name;
		}		
	}
    
    public static enum UpdateType {
    	CAPREQ("x_ebay_dc_asset_import_hardware_asset"),CHGREQ("x_ebay_change_mgmt_import_change_api_data"),STDREQ("x_ebay_service_por_import_standard_request"),SCTASK("x_ebay_service_por_import_catalog_task"),WFINC("x_ebay_dc_asset_import_workflow_incident"),TMAUPDATE("x_ebay_dc_asset_mac_address_update");		
		public final String name;		 
		UpdateType(String name) {
		   this.name = name;
		}		
	}
    
    public static enum Category {
    	AssetManagement("Asset Management"), NetworkSecurity("Network Security"), NetworkEngSite("Network Eng Site"), DataCenter("Data Center"), SystemAdministration("System Administration");		
		public final String name;		 
		Category(String name) {
		   this.name = name;
		}		
	}
    
    public static enum Type {
    	AssetDataSupport("Asset data support"), Receive("Receive"), Firewall("Firewall"), Investigation("Investigation"), Troubleshoot("Troubleshoot"), LiveBreakfix("Live break-fix"),Breakfix("Break-fix"), Maintenance("Maintenance"), HardwareRemediation("Hardware remediation"), HardwareMaintenance("Hardware Maintenance"), PeripheralMaintenance("Peripheral Maintenance"), 
    	BiosFwMaintenance("Bios/FW Maintenance"), OSMaintenance("OS Maintenance"), Capacity("Cap Add/Delete/Reconfigure");		
		public final String name;		 
		Type(String name) {
		   this.name = name;
		}		
	}
    
    public static enum SubType {
    	PostProvision("Post-provisioning"), Provision("Provisioning"), WarmCache("Warm cache"), 
    	Coldfix("Cold-fix"), Hotfix("Hot-fix"), DiskHotfix("Disk hot-fix"), FanHotfix("Fan hot-fix"), LOMHotfix("LOM hot-fix"), PSUHotfix("PSU hot-fix"), PreserveData("Preserve data only"),
    	Assets("Assets"),  Empty(""),  	
    	Validation("Validation"),Disk("Disk"), CPU("CPU"), Motherboard("Motherboard"), NIC("NIC"), RaidController("Raid Controller"), Fan("Fan"), Chassis("Chassis"), Other("Other")
    	, Switch("Switch"), RackPDU("Rack PDU"), NetworkCable("Network Cable"), Update("Update"), ConfigChange("Config Change"), Patching("Patching"),
    	Altus("Altus"), MTLT("MTLT"), AddCapacity("Add Capacity");
		public final String name;		 
		SubType(String name) {
		   this.name = name;
		}		
	}
    
    
    public static enum Environment {
    	Production("Production"), PreProduction("Pre-Production"), QA("QA"), Sandbox("Sandbox"), Development("Development");		
		public final String name;		 
		Environment(String name) {
		   this.name = name;
		}		
	}
    
    public static enum Status {
    	Scheduled("Scheduled"), Implement("Implement"), Closed("Closed"), Canceled("Canceled");		
		public final String name;		 
		Status(String name) {
		   this.name = name;
		}		
	}
	
    
	
    private SnowClient() {
        
    }
    
    public boolean isSnowEnabled(){
    	if (PaasContext.getBooleanProperty("snow.enable", false)){
    		return true;
    	}else{
    		return false;
    	}
    }
    
    @lombok.Generated
    public boolean attachFile(QueryType t, String ticketId, String fName, String content, boolean isFile){
    	if(t==null || StringUtils.isBlank(fName) || StringUtils.isBlank(ticketId)){
    		return false;
    	}
    	
    	if(!isFile && StringUtils.isBlank(content)){
    		return false;
    	}
    	String sysId = ticketId;
    	if(isSnowTicket(ticketId)){
    		sysId = getSctaskSysIdByTicketId(ticketId);
    	}
    	
    	String res = null;
    	HttpURLConnection conn = null;
    	try{
    		Proxy proxy = null;
    		if (!PaasContext.isDev()){
    			String httsProxyUri = PaasContext.getProperty("proxy.prod.https.uri", "httpproxy-tcop.vip.ebay.com");
    			String httsProxyPort = PaasContext.getProperty("proxy.prod.https.port", "80");
    			proxy = new Proxy(Proxy.Type.HTTP, new InetSocketAddress(httsProxyUri, Integer.parseInt(httsProxyPort)));
    		}
	    	URL url = new URL(snowAttachUrl+"?table_name="+t.name+"&table_sys_id="+sysId+"&file_name="+fName);
	    	LOG.INFO(this, "Snow attachFile for "+ticketId+">>>"+url);
	    	
		    
		    if(proxy!=null) {
		    	conn = (HttpURLConnection) url.openConnection(proxy);
		    }else {
		    	conn = (HttpURLConnection) url.openConnection();
		    }
		    conn.setDoOutput(true);
		    conn.setRequestMethod("POST");
		    conn.setRequestProperty("Content-Type", "text/plain; charset=UTF-8");		    
		    //String authkey = "Basic " + new String(Base64.encodeBase64((username + ":" + password).getBytes()));
		    String oAuthToken = "Bearer " + getOAuthToken();		    
	        conn.setRequestProperty("Authorization", oAuthToken);		
		    if(isFile){
		    	IOUtils.copy(new FileInputStream(fName), conn.getOutputStream());
		    }else{
		        PrintWriter p = new PrintWriter(conn.getOutputStream());
		        p.write(content);
		        p.flush();
		    }
	        res = IOUtils.toString(conn.getInputStream());
    	}catch(Exception e){
    		LOG.ERROR(this, e, "Snow attachFile failed "+res);
    		return false;
    	} finally {
			try {
				if(conn!=null) {
					conn.disconnect();
				}
			} catch (Exception ignore) {}
		}
	    return true;
    }
    
    
    public static String getOAuthToken() {
		LOG.INFO(DefaultPerfromRequest.class, "snow getOAuthToken start");
		String token = (String) CacheManager.getInstance().get("snowOAuth_token");
		if(StringUtils.isNotBlank(token)) {
			LOG.INFO(DefaultPerfromRequest.class, "snowOAuth_token cache hit "+token);
			return token;
		}		
		StringBuilder response = new StringBuilder();
		try {
			String httpsProxy = "";			
			if (!PaasContext.isDev()){
				httpsProxy = "--proxy "+ PaasContext.getProperty("proxy.prod.https.uri", "httpproxy-tcop.vip.ebay.com")+":"+PaasContext.getProperty("proxy.prod.https.port", "80");    			
    		}
			String[] cmd = { "bash", "-c", "curl "+httpsProxy+" -k -X POST https://ebayinc.service-now.com/oauth_token.do -d 'username="+username+"&password="+password+"&client_id=ef5c477d002f85187f37eca46973ce56&grant_type=password&client_secret=@e(r`.?**}'" };
			ProcessBuilder pb = new ProcessBuilder(cmd);
			Process process = pb.start();
			InputStream is = process.getInputStream();
			InputStreamReader isr = new InputStreamReader(is);
			BufferedReader br = new BufferedReader(isr);
			String temp;			
			while ((temp = br.readLine()) != null) {
				response.append(temp + "\n");
			}
			br.close();
			is = process.getErrorStream();
			isr = new InputStreamReader(is);
			br = new BufferedReader(isr);

			while ((temp = br.readLine()) != null) {
				//response.append(temp + "\n");
			}
			br.close();

			int exitValue = process.waitFor();
			if (exitValue == 0) {
				JSONObject o = new JSONObject(response.toString());    
	 	        token = o.getString("access_token");
	 	        if(StringUtils.isNotBlank(token)) {
	 	        	LOG.INFO(DefaultPerfromRequest.class, "snow getOAuthToken is: " + token);
	 	        	if(StringUtils.isNotBlank(token)) {
	 	        		CacheManager.getInstance().set("snowOAuth_token", token, 600);
	 	        	}
					return token;
	 	        }
			}
		} catch (Throwable e) {
			LOG.ERROR(DefaultPerfromRequest.class, "snow getOAuthToken error: " + e.getMessage());
		} 
		
		return PaasContext.getProperty("snow.oauthtoken.default","");
	}
    
   
    public String createL1Request(String breakfixTicketId, String subType, String wfincCategory, String title, String description, String assetId, int priority, String user, String assignee) throws Exception {
    	if(StringUtils.isBlank(title)){
    		return null;
    	}
    	
    	if(description==null){
    		return null;
    	}
    	
    	String reqId = "";
    	String taskId = "";
    	String wfincId = "";
    	
    	List<Entity> breakfixTicket = queryBreakfixByTransactionId(breakfixTicketId);
    	if(breakfixTicket==null || breakfixTicket.size()==0) {
    		return null;
    	}else {
    		Entity ticket = breakfixTicket.get(0);
    		taskId = ticket.get("sctask_sys_id");
    		reqId = ticket.get("req_sys_id");        	
        	wfincId = ticket.get("sys_id");        	
    	}
    	
    	try {
	    	net.sf.json.JSONObject userData = StateServer.getInstance().getReparoUserData(assetId);
			if(userData!=null && StringUtils.containsIgnoreCase(userData.toString(), "harvest_open\":true")) {
				title = "Pending Part Harvest - "+title;
				description = "Pending Part Harvest\n"+description;
			}
    	}catch(Exception ignore) {}
    	
    	
    	
    	if(priority>4 || priority<1){
    		priority = 3;
    	}
    	
    	if(title!=null && title.length()>MAX_DESC){
    		title = title.substring(0, MAX_DESC);
    	}
    	if(StringUtils.isBlank(wfincCategory)) {
    		wfincCategory = "Unknown";
    	}
    	if(StringUtils.isBlank(user)) {
    		user = "u_sa_ebay_reparo";
    	}
    	
    	if(StringUtils.isBlank(subType)) {
    		subType = SubType.Coldfix.name;
    	}
    	
    	
    	final String body="{" +
    		    "\"source\":\"reparo\"," +
    		    "\"table\":\""+UpdateType.STDREQ.name+"\"," +
    		    "\"payload\":{" +
    		    	"\"requester\":\""+user+"\"," + 
    		    	"\"requested_by\":\""+user+"\"," +
    		    	"\"opened_by\":\""+user+"\"," +
    		        "\"category\":\""+Category.DataCenter.name+"\"," +
    		        "\"type\":\""+Type.HardwareRemediation.name+"\"," +
    		        "\"subtype\":\""+subType+"\"," +
    		        "\"short_description\":\""+title.replaceAll("\"", "'")+"\"," +
    		        "\"description\":\""+description.replaceAll("\"", "'").replaceAll("\n", "<br>")+"\"," +
    		        "\"priority\":\""+priority+"\"," +   		     
    		        "\"variables\": {"+
    		        	"\"URLParameters\": {"+
	    		        	"\"req\":\""+reqId+"\"," +	    		        
		    		        "\"task\":\""+taskId+"\"," +
		    		        "\"WInc\":\""+wfincId+"\"," +
		    		        "\"Source\":\"WorkflowInc\"," +
		    		        "\"tableName\":\"x_ebay_dc_asset_workflow_incident\"," +
						"},"+
	    		        "\"assets\":\""+assetId+"\"," +	  
	    		        "\"assigned_to\":\""+assignee+"\"," +
	    		        "\"issue_type\":\""+wfincCategory+"\"," +	    		        
    		        "}"+
    		    "}" +
    		"}";
    	String id = null;
    	//LOG.INFO(this, "Snow createStandardRequest: "+assetId+" body is>>"+ body);
    	CustomHttpClient client = null;
    	try{
	    	client = NetworkUtil.getHttpClient(NetworkUtil.DATA_TIMEOUT, false);	
	    	
	        HttpPost request = new HttpPost(snowPostUrl);
	        StringEntity params =new StringEntity(body);
	        prepareHeaders(request);
	        request.setEntity(params);
	        HttpResponse resp = client.execute(request); 
	        String content = EntityUtils.toString(resp.getEntity());
	        JSONObject o = new JSONObject(content);
	        id = o.getString("transactionid");
	        
	        if(StringUtils.isNotBlank(id)){
	        	try{
			        Thread.sleep(10000);
			        String error = querySTDRequestErrorByTransactionId(id);
			        if(StringUtils.isNotBlank(error)){
			        	LOG.ERROR(this, "Snow createL1Request failed: "+ id);   
			        	return null;
			        }
	        	}catch(Exception ignore){}
	        }
	        return id;
    	}catch(Exception e){
    		LOG.ERROR(this, e, "Snow createL1Request failed: "+assetId );    		
    	}finally {
    		if (client != null) {
				try {
					client.cleanup();
				} catch (Exception ioe) {
					//ignore
				}
			}
    	}
    	if(id==null){
    		LOG.ERROR(this, "Snow createL1Request: "+assetId+" failed. body is>>"+ body);
    	}
    	return id;
	}
    
    
    
    public String createStandardRequest(Category category, Type type, SubType subtype, String wfincCategory, String title, String description, String assetId, String region, int priority, String user, String cc, String assignee, boolean forceEnableSnow) throws Exception {
    	if(!forceEnableSnow && !isSnowEnabled()){
    		return null;
    	}
    	
    	if(StringUtils.isBlank(title)){
    		throw new Exception("title is null");
    	}
    	
    	if(category==null){
    		throw new Exception("category is null");
    	}
    	
    	if(type==null){
    		throw new Exception("type is null");
    	}
    	
    	if(subtype==null){
    		throw new Exception("subtype is null");
    	}
    	
    	if(description==null){
    		throw new Exception("description is null");
    	}    	
    	
    	if(priority>4 || priority<1){
    		priority = 3;
    	}
    	
    	
    	if(title!=null && title.length()>MAX_DESC){
    		title = title.substring(0, MAX_DESC);
    	}
    	if(StringUtils.isBlank(wfincCategory)) {
    		wfincCategory = "Unknown";
    	}
    	if(StringUtils.isBlank(user)) {
    		user = "u_sa_ebay_reparo";
    	}
    	
    	if(StringUtils.isBlank(assignee)) {
    		assignee = "";
    	}
    	
    	final String body="{" +
    		    "\"source\":\"reparo\"," +
    		    "\"table\":\""+UpdateType.STDREQ.name+"\"," +
    		    "\"payload\":{" +
    		    	"\"requested_by\":\""+user+"\"," +    		        
    		        "\"category\":\""+category.name+"\"," +
    		        "\"type\":\""+type.name+"\"," +
    		        "\"subtype\":\""+subtype.name+"\"," +
    		        "\"short_description\":\""+title.replaceAll("\"", "'")+"\"," +
    		        "\"description\":\""+description.replaceAll("\"", "'").replaceAll("\n", "<br>")+"\"," +
    		        "\"variables\": {"+
	    		        "\"assets\":\""+assetId+"\"," +
	    		        "\"priority\":\""+priority+"\"," +
	    		        "\"region\":\""+region+"\"," +
	    		        "\"issue_type\":\""+wfincCategory+"\"," +
	    		        "\"assigned_to\":\""+assignee+"\"," +
	    		        "\"watch_list\":\""+cc+"\"" +
    		        "}"+
    		    "}" +
    		"}";
    	String id = null;
    	//LOG.INFO(this, "Snow createStandardRequest: "+assetId+" body is>>"+ body);
    	CustomHttpClient client = null;
    	try{
	    	client = NetworkUtil.getHttpClient(NetworkUtil.DATA_TIMEOUT, false);	
	    	
	        HttpPost request = new HttpPost(snowPostUrl);
	        StringEntity params =new StringEntity(body);
	        prepareHeaders(request);
	        request.setEntity(params);
	        HttpResponse resp = client.execute(request); 
	        String content = EntityUtils.toString(resp.getEntity());
	        JSONObject o = new JSONObject(content);
	        id = o.getString("transactionid");
	        
	        if(StringUtils.isNotBlank(id)){
	        	try{
			        Thread.sleep(10000);
			        String error = querySTDRequestErrorByTransactionId(id);
			        if(StringUtils.isNotBlank(error)){
			        	LOG.ERROR(this, "Snow createStandardRequest failed: "+ id);   
			        	return "Failure creating ticket: "+error;
			        }
	        	}catch(Exception ignore){}
	        }
	        return id;
    	}catch(Exception e){
    		LOG.ERROR(this, e, "Snow createStandardRequest failed: "+assetId );
    		if(id==null) {
    			id = "Failure creating ticket: "+e.getMessage();
    		}
    	}finally {
    		if (client != null) {
				try {
					client.cleanup();
				} catch (Exception ioe) {
					//ignore
				}
			}
    	}
    	if(id==null || StringUtils.startsWithIgnoreCase(id, "Failure creating ticket")){    		
    		LOG.ERROR(this, "Snow createStandardRequest: "+assetId+" failed. body is>>"+ body);
    	}
    	return id;
	}
    
    
    
    public String createStandardRequestWithParent(Category category, Type type, SubType subtype, String wfincCategory, String title, String description, String assetId, String region, int priority, String user, String cc, String assignee, String parentTaskId, boolean forceEnableSnow) throws Exception {
    	if(!forceEnableSnow && !isSnowEnabled()){
    		return null;
    	}
    	
    	if(StringUtils.isBlank(title)){
    		throw new Exception("title is null");
    	}
    	
    	if(category==null){
    		throw new Exception("category is null");
    	}
    	
    	if(type==null){
    		throw new Exception("type is null");
    	}
    	
    	if(subtype==null){
    		throw new Exception("subtype is null");
    	}
    	
    	if(description==null){
    		throw new Exception("description is null");
    	}    	
    	
    	if(priority>4 || priority<1){
    		priority = 3;
    	}
    	
    	
    	if(title!=null && title.length()>MAX_DESC){
    		title = title.substring(0, MAX_DESC);
    	}
    	if(StringUtils.isBlank(wfincCategory)) {
    		wfincCategory = "Unknown";
    	}
    	if(StringUtils.isBlank(user)) {
    		user = "u_sa_ebay_reparo";
    	}
    	
    	if(StringUtils.isBlank(assignee)) {
    		assignee = "";
    	}
    	
    	final String body="{" +
    		    "\"source\":\"reparo\"," +
    		    "\"table\":\""+UpdateType.STDREQ.name+"\"," +
    		    "\"payload\":{" +
    		    	"\"requested_by\":\""+user+"\"," +    		        
    		        "\"category\":\""+category.name+"\"," +
    		        "\"type\":\""+type.name+"\"," +
    		        "\"subtype\":\""+subtype.name+"\"," +    		        
    		        "\"parent_task\":\"{\\\"number\\\": \\\""+parentTaskId+"\\\", \\\"relationship_type\\\": \\\"CHILD_RESOLVE::PARENT_OPEN\\\"}\"," +
    		        "\"short_description\":\""+title.replaceAll("\"", "'")+"\"," +
    		        "\"description\":\""+description.replaceAll("\"", "'").replaceAll("\n", "<br>")+"\"," +
    		        "\"variables\": {"+
	    		        "\"assets\":\""+assetId+"\"," +
	    		        "\"priority\":\""+priority+"\"," +
	    		        "\"region\":\""+region+"\"," +
	    		        "\"issue_type\":\""+wfincCategory+"\"," +
	    		        "\"assigned_to\":\""+assignee+"\"," +
	    		        "\"watch_list\":\""+cc+"\"" +
    		        "}"+
    		    "}" +
    		"}";
    	String id = null;
    	//LOG.INFO(this, "Snow createStandardRequest: "+assetId+" body is>>"+ body);
    	CustomHttpClient client = null;
    	try{
	    	client = NetworkUtil.getHttpClient(NetworkUtil.DATA_TIMEOUT, false);	
	    	
	        HttpPost request = new HttpPost(snowPostUrl);
	        StringEntity params =new StringEntity(body);
	        prepareHeaders(request);
	        request.setEntity(params);
	        HttpResponse resp = client.execute(request); 
	        String content = EntityUtils.toString(resp.getEntity());
	        JSONObject o = new JSONObject(content);
	        id = o.getString("transactionid");
	        
	        if(StringUtils.isNotBlank(id)){
	        	try{
			        Thread.sleep(10000);
			        String error = querySTDRequestErrorByTransactionId(id);
			        if(StringUtils.isNotBlank(error)){
			        	LOG.ERROR(this, "Snow createStandardRequest failed: "+ id);   
			        	return "Failure creating ticket: "+error;
			        }
	        	}catch(Exception ignore){}
	        }
	        return id;
    	}catch(Exception e){
    		LOG.ERROR(this, e, "Snow createStandardRequest failed: "+assetId );
    		if(id==null) {
    			id = "Failure creating ticket: "+e.getMessage();
    		}
    	}finally {
    		if (client != null) {
				try {
					client.cleanup();
				} catch (Exception ioe) {
					//ignore
				}
			}
    	}
    	if(id==null || StringUtils.startsWithIgnoreCase(id, "Failure creating ticket")){    		
    		LOG.ERROR(this, "Snow createStandardRequest: "+assetId+" failed. body is>>"+ body);
    	}
    	return id;
	}
    
    @lombok.Generated
    public String createCRTicket(String title, String category, String type, String subtype, long duration, String[] cis,  final String implementationPlan, 
    		final String verificationPlan, final String rollbackPlan, final String businessJustification, final Environment env, String assignedGroup, String assignedTo, String requester, final Boolean humanTrigger, String comments) throws Exception {
    	
    	if(StringUtils.isBlank(title)){
    		throw new Exception("title is null");
    	}
    	
    	if(category==null){
    		throw new Exception("category is null");
    	}
    	
    	if(type==null){
    		throw new Exception("type is null");
    	}
    	
    	if(subtype==null){
    		throw new Exception("subtype is null");
    	}
    	
    	if(duration<0){
    		duration = 0;
    	}
    	
    	if(cis==null){
    		cis = new String[]{};
    	}else if(cis.length>0){
    		for(int i=0;i<cis.length;i++){
    			cis[i] = "\""+cis[i]+"\"";
    		}
    	}
    	if(title!=null && title.length()>MAX_DESC){
    		title = title.substring(0, MAX_DESC);
    	}
    	if(comments!=null && comments.length()>MAX_COMMENTS){
    		comments = comments.substring(0, MAX_COMMENTS);
    	}
    	if(StringUtils.isBlank(requester)){
    		requester = "u_sa_ebay_reparo";
    	}
    	if(StringUtils.isBlank(assignedTo)){
    		assignedTo = "u_sa_ebay_reparo";
    	}
    	if(StringUtils.isBlank(assignedGroup)){
    		assignedGroup = "Asset Management";
    	}
    	
    	final String body="{" +
    		    "\"source\":\"reparo\"," +
    		    "\"table\":\""+UpdateType.CHGREQ.name+"\"," +
    		    "\"payload\":{" +
    		        "\"short_description\":\""+title.replaceAll("\"", "'")+"\"," +
    		        "\"category\":\""+category+"\"," +
    		        "\"type\":\""+type+"\"," +
    		        "\"subtype\":\""+subtype+"\"," +    		        
    		        "\"change_duration\":\""+(duration>0?duration:"")+"\"," +
    		        "\"cis\": " + (cis.length>0?Arrays.toString(cis):"[]") + "," +
    		        "\"implementation_plan\":\""+(implementationPlan==null?"":implementationPlan.replaceAll("\"", "'"))+"\"," +
    		        "\"verification_plan\":\""+(verificationPlan==null?"":verificationPlan.replaceAll("\"", "'"))+"\"," +
    		        "\"rollback_plan\":\""+(rollbackPlan==null?"":rollbackPlan.replaceAll("\"", "'"))+"\"," +
    		        "\"business_justification\":\""+(businessJustification==null?"":businessJustification.replaceAll("\"", "'"))+"\"," +
    		        "\"environment\":\""+env.name+"\"," +
    		        "\"assigned_group\":\""+(assignedGroup==null?"":assignedGroup)+"\"," +
    		        "\"assigned_to\":\""+(assignedTo==null?"":assignedTo)+"\"," +
    		        "\"requester\":\""+(requester==null?"":requester)+"\"," +
    		        "\"human_trigger\":\""+(humanTrigger==null?"":humanTrigger)+"\"," +
    		        "\"comments\":\""+(comments==null?"":comments.replaceAll("\"", "'"))+"\"," +
    		        "\"status\":\""+Status.Implement.name+"\"" +
    		    "}" +
    		"}";
    	String id = null;
    	CustomHttpClient client = null;
    	try{
	    	client = NetworkUtil.getHttpClient(NetworkUtil.DATA_TIMEOUT, false);	        	      
	        HttpPost request = new HttpPost(snowPostUrl);
	        StringEntity params =new StringEntity(body);
	        prepareHeaders(request);
	        request.setEntity(params);
	        HttpResponse resp = client.execute(request); 
	        String content = EntityUtils.toString(resp.getEntity());
	        JSONObject o = new JSONObject(content);
	        id = o.getString("transactionid");
	        return id;
    	}catch(Exception e){
    		LOG.ERROR(this, e, "Snow createCRTicket failed");    		
    	}finally {
    		if (client != null) {
				try {
					client.cleanup();
				} catch (Exception ioe) {
					//ignore
				}
			}
    	}
    	return id;
	}
    
    @lombok.Generated
    public String createRebootAutoCRSnowTicket(String jobId, String fqdn, String requester) throws Exception {
		String actionPlan = "Reboot the host: "+fqdn+ "with reparo job:"+jobId;
		String verPlan = "the operators should monitor the server status after reboot";		
		String tid = createCRTicket("Reboot the host "+fqdn +" by: " + requester, "System Administration", "Nukes & Restarts", "Server Reboot", 1800, null, actionPlan, verPlan, null, null, SnowClient.Environment.Production, "Reparo", null, requester, false, null);
		LOG.INFO(this, "[Result of create reboot CR snow ticket] " + tid);
		return tid;
	}
    
    @lombok.Generated
    public String createCMSCleanupAutoCRSnowTicket(String action, String id, String[] cis, String requester) throws Exception {
		String actionPlan = "Reparo Cleanup workflow steps for " + id + " - " + action;
		String verPlan = "The operators should monitor the cleanup workflow result";	
		String rollbackPlan = "Please use RollbackCMS option on the same page of deletion. https://reparo.stratus.ebay.com/reparo/cmscleanup/myobjects.";
		String business = "Per user reqest by "+requester;
		String category = "CMS";
		String type = "Data";
		String subtype = "None";
		String tid = createCRTicket(id + " Cleanup ", category, type, subtype, 30, cis, actionPlan, verPlan, rollbackPlan, business, SnowClient.Environment.Production, "Infra tools us", null, requester, false, null);
		LOG.INFO(this, "[Result of create cleanup CR snow ticket] " + tid);
		return tid;
	}
    
    
    @lombok.Generated
    public boolean updateCRTicket(String transactionId, Status status, String title, final Category category, final Type type, final SubType subtype, Long duration, String[] cis,  final String implementationPlan, 
    		final String verificationPlan, final String rollbackPlan, final String businessJustification, final Environment env, String assignedGroup, String assignedTo, final boolean humanTrigger, String comments) throws Exception {    	   	
    	
    	if(StringUtils.isBlank(transactionId)){
    		throw new Exception("transactionId is null");
    	}
    	
    	if(duration!=null && duration<=0){
    		throw new Exception("duration is invalid");
    	}
    	
    	final String body="{" +
    		    "\"source\":\"reparo\"," +
    		    "\"table\":\""+UpdateType.CHGREQ.name+"\"," +
    		    "\"payload\":{" +
    		        title!=null?"\"short_description\":\""+title.replaceAll("\"", "'")+"\",":"" +
    		        category!=null?"\"category\":\""+category.name+"\",":"" +
					type!=null?"\"type\":\""+type.name+"\",":"" +
					subtype!=null?"\"subtype\":\""+subtype.name+"\",":"" +    		        
					duration!=null?"\"change_duration\":\""+duration+"\",":"" +
					cis!=null?"\"cis\": " +Arrays.toString(cis)+ ",":"" +
					implementationPlan!=null?"\"implementation_plan\":\""+implementationPlan.replaceAll("\"", "'")+"\",":"" +
					verificationPlan!=null?"\"verification_plan\":\""+verificationPlan.replaceAll("\"", "'")+"\",":"" +
					rollbackPlan!=null?"\"rollback_plan\":\""+rollbackPlan.replaceAll("\"", "'")+"\",":"" +
					businessJustification!=null?"\"business_justification\":\""+businessJustification.replaceAll("\"", "'")+"\",":"" +
					env!=null?"\"environment\":\""+env.name+"\",":"" +
					assignedGroup!=null?"\"assigned_group\":\""+assignedGroup+"\",":"" +
					assignedTo!=null?"\"assigned_to\":\""+assignedTo+"\",":"" +    		        
					humanTrigger!=null?"\"human_trigger\":\""+humanTrigger+"\",":"" +
					comments!=null?"\"comments\":\""+comments.replaceAll("\"", "'")+"\",":"" +
					status!=null?"\"status\":\""+status.name+"\",":"" +
    		        "\"transactionid\":\""+transactionId+"\"" +
    		        
    		    "}" +
    		"}";
    	CustomHttpClient client = null;
    	try{
    		client = NetworkUtil.getHttpClient(NetworkUtil.DATA_TIMEOUT, false);	        	      
	        HttpPost request = new HttpPost(snowPostUrl);
	        StringEntity params =new StringEntity(body);
	        prepareHeaders(request);
	        request.setEntity(params);
	        HttpResponse resp = client.execute(request); 
	        String content = EntityUtils.toString(resp.getEntity());
	        JSONObject o = new JSONObject(content);
	        String result = o.getString("valid");
	        String error = o.getString("error");
	        if(Boolean.parseBoolean(result)&& "null".equals(error)){
	        	return true;
	        }else{
	        	return false;
	        }
    	}catch(Exception e){
    		LOG.ERROR(this, e, "Snow updateCRTicket failed for "+transactionId);    		
    	}finally {
    		if (client != null) {
				try {
					client.cleanup();
				} catch (Exception ioe) {
					//ignore
				}
			}
    	}
    	return false;
	}
    
    
    
    @lombok.Generated
    public String updateCRStatusAndComments(String transactionId, String status, String comment, String closeCode){
    	
    	if(StringUtils.isBlank(transactionId)){
    		return null;
    	}
    	
    	if(status!=null){
    		if(StringUtils.containsIgnoreCase(status, "schedule")){
    			status = Status.Scheduled.name;
    		}else if(StringUtils.containsIgnoreCase(status, "start")){
    			status = Status.Implement.name;
    		}else if(StringUtils.containsIgnoreCase(status, "implement")){
    			status = Status.Implement.name;
    		}else if(StringUtils.containsIgnoreCase(status, "close")){
    			status = Status.Closed.name;
    		}else if(StringUtils.containsIgnoreCase(status, "complete")){
    			status = Status.Closed.name;
    		}else if(StringUtils.containsIgnoreCase(status, "cancel")){
    			status = Status.Canceled.name;
    		}else if(StringUtils.containsIgnoreCase(status, "resolve")){
    			status = Status.Closed.name;
    		}
    	}
    	
    	
    	final String body="{" +
    		    "\"source\":\"reparo\"," +
    		    "\"table\":\""+UpdateType.CHGREQ.name+"\"," +
    		    "\"payload\":{" +    		        
    		        "\"transactionid\":\""+transactionId+"\"," +
    		        (comment==null?"":("\"comments\":\""+comment.replaceAll("\"", "'")+"\",")) +
    		        (closeCode==null?"":("\"close_code\":\""+closeCode+"\",")) +
    		        (status==null?"":("\"status\":\""+status+"\"")) +
    		    "}" +
    		"}";
    	CustomHttpClient client = null;

    	try{
    		client = NetworkUtil.getHttpClient(NetworkUtil.DATA_TIMEOUT, false);	        	      
	        HttpPost request = new HttpPost(snowPostUrl);
	        StringEntity params =new StringEntity(body);
	        prepareHeaders(request);
	        request.setEntity(params);
	        HttpResponse resp = client.execute(request); 
	        String content = EntityUtils.toString(resp.getEntity());
	        JSONObject o = new JSONObject(content);
	        String result = o.getString("valid");
	        String error = o.getString("error");
	        if(Boolean.parseBoolean(result)&& "null".equals(error)){
	        	return transactionId;
	        }else{
	        	return null;
	        }
    	}catch(Exception e){
    		LOG.ERROR(this, e, "Snow updateCRStatusAndComments failed for "+transactionId);    		
    	}finally {
    		if (client != null) {
				try {
					client.cleanup();
				} catch (Exception ioe) {
					//ignore
				}
			}
    	}
    	return null;
        		
	}
    
    @lombok.Generated
    public String updateTMAStatus(String assetTag, String macAddress, String macType) throws Exception {
    	
    	if(StringUtils.isBlank(assetTag)){
    		throw new Exception("assetTag is null");
    	}
    	
    	if(StringUtils.isBlank(macAddress)){
    		throw new Exception("macAddress is null");
    	}
    	
    	if(StringUtils.isBlank(macType)){
    		throw new Exception("macType is null");
    	}
    	
    	final String body="{" +
    		    "\"source\":\"reparo\"," +
    		    "\"table\":\""+UpdateType.TMAUPDATE.name+"\"," +
    		    "\"payload\":{" +    		        
    		        "\"asset_tag\":\""+assetTag+"\"," +
    		        "\"cms_qualifier\":\""+macType+"\"," +
    		        "\"mac_address\":\""+macAddress.toUpperCase()+"\"" +
    		    "}" +
    		"}";
    	CustomHttpClient client = null;
    	try{
    		client = NetworkUtil.getHttpClient(NetworkUtil.DATA_TIMEOUT, false);	        	      
	        HttpPost request = new HttpPost(snowPostUrl);
	        StringEntity params =new StringEntity(body);
	        prepareHeaders(request);
	        request.setEntity(params);
	        HttpResponse resp = client.execute(request); 
	        String content = EntityUtils.toString(resp.getEntity());
	        JSONObject o = new JSONObject(content);
	        String result = o.getString("valid");
	        String error = o.getString("error");
	        if(Boolean.parseBoolean(result)&& "null".equals(error)){
	        	return "success";
	        }else{
	        	return error;
	        }
    	}catch(Exception e){
    		LOG.ERROR(this, e, "Snow updateTMAStatus failed for "+assetTag);    		
    	}finally {
    		if (client != null) {
				try {
					client.cleanup();
				} catch (Exception ioe) {
					//ignore
				}
			}
    	}
    	return "Snow updateTMAStatus failed for "+assetTag;
        		
	}
    
    @lombok.Generated
    public boolean updateCRStatus(String transactionId, String status, String closeCode) throws Exception {
    	
    	if(StringUtils.isBlank(transactionId)){
    		throw new Exception("transactionId is null");
    	}
    	
    	final String body="{" +
    		    "\"source\":\"reparo\"," +
    		    "\"table\":\""+UpdateType.CHGREQ.name+"\"," +
    		    "\"payload\":{" +    		        
    		        "\"transactionid\":\""+transactionId+"\"," +
    		        (closeCode==null?"":("\"close_code\":\""+closeCode+"\",")) +
    		        "\"status\":\""+status+"\"" +
    		    "}" +
    		"}";
    	CustomHttpClient client = null;
    	try{
    		client = NetworkUtil.getHttpClient(NetworkUtil.DATA_TIMEOUT, false);	        	      
	        HttpPost request = new HttpPost(snowPostUrl);
	        StringEntity params =new StringEntity(body);
	        prepareHeaders(request);
	        request.setEntity(params);
	        HttpResponse resp = client.execute(request); 
	        String content = EntityUtils.toString(resp.getEntity());
	        JSONObject o = new JSONObject(content);
	        String result = o.getString("valid");
	        String error = o.getString("error");
	        if(Boolean.parseBoolean(result)&& "null".equals(error)){
	        	return true;
	        }else{
	        	return false;
	        }
    	}catch(Exception e){
    		LOG.ERROR(this, e, "Snow updateCRStatus failed for "+transactionId);    		
    	}finally {
    		if (client != null) {
				try {
					client.cleanup();
				} catch (Exception ioe) {
					//ignore
				}
			}
    	}
    	return false;
        		
	}
    
    
    @lombok.Generated
    public boolean updateWCState(String assetid, String state, String subState, String reason) throws Exception {
		String currentCapStates = StateServer.getInstance().getAssetCapStates(assetid);
		if (currentCapStates != null) {
			String[] currentValues = currentCapStates.split(",", -1);
			if (currentValues.length == 2) {
				if (state != null && StringUtils.equalsIgnoreCase(state, currentValues[0])) {
					state = null;
				}
				if (subState != null && StringUtils.equalsIgnoreCase(subState, currentValues[1])) {
					subState = null;
				}
			}
		}
		if (state == null && subState == null) {
			LOG.INFO(this, "Snow updateWCState skipped for " + assetid + ": no capacity changes");
			return true;
		}
    	String assetTag = StateServer.getInstance().getAssetTag(assetid, SOURCE.DEFAULT);
    	if(StringUtils.isBlank(assetTag)){
    		return false;
    	}
    	
    	final String body="{" +
    		    "\"source\":\"reparo\"," +
    		    "\"table\":\""+UpdateType.CAPREQ.name+"\"," +
    		    "\"payload\":{" +    		        
    		        "\"asset_tag\":\""+assetTag+"\"," +
    		        (state!=null?("\"x_ebay_dc_asset_u_capacity_state\":\""+state+"\","):"") +
    		        (subState!=null?("\"x_ebay_dc_asset_u_capacity_substate\":\""+subState+"\","):"") +
    		        (reason!=null?("\"u_work_notes\":\""+reason+"\""):"") +
    		    "}" +
    		"}";
    	CustomHttpClient client = null;
    	try{
    		client = NetworkUtil.getHttpClient(NetworkUtil.DATA_TIMEOUT, false);	        	      
	        HttpPost request = new HttpPost(snowPostUrl);
	        StringEntity params =new StringEntity(body);
	        prepareHeaders(request);
	        request.setEntity(params);
	        HttpResponse resp = client.execute(request); 
	        String content = EntityUtils.toString(resp.getEntity());
	        JSONObject o = new JSONObject(content);
	        String result = o.getString("valid");
	        String error = o.getString("error");
	        if(Boolean.parseBoolean(result)&& "null".equals(error)){
	        	LOG.INFO(this, "Snow updateWCState success for "+assetid+">>>"+state+">>>"+subState);
	        	return true;	        	
	        }else{
	        	LOG.INFO(this, "Snow updateWCState failed for "+assetid+">>>"+state+">>>"+subState);
	        	return false;
	        }
    	}catch(Exception e){
    		LOG.ERROR(this, e, "Snow updateWCState failed for "+assetTag);    		
    	}finally {
    		if (client != null) {
				try {
					client.cleanup();
				} catch (Exception ioe) {
					//ignore
				}
			}
    	}
    	return false;
        		
	}
    
    
    
    @lombok.Generated
    public boolean updateRRState(String assetid, String rr) throws Exception {
    	String assetTag = StateServer.getInstance().getAssetTag(assetid, SOURCE.DEFAULT);
    	if(StringUtils.isBlank(assetTag)){
    		return false;
    	}
    	
    	if(StringUtils.isBlank(rr)){
    		return false;
    	}
    	
    	final String body="{" +
    		    "\"source\":\"reparo\"," +
    		    "\"table\":\""+UpdateType.CAPREQ.name+"\"," +
    		    "\"payload\":{" +    		        
    		        "\"asset_tag\":\""+assetTag+"\"," +
    		        "\"x_ebay_dc_asset_reserved_resource\":\""+rr+"\"" +
    		    "}" +
    		"}";
    	CustomHttpClient client = null;
    	try{
    		client = NetworkUtil.getHttpClient(NetworkUtil.DATA_TIMEOUT, false);	
	        HttpPost request = new HttpPost(snowPostUrl);
	        StringEntity params =new StringEntity(body);
	        prepareHeaders(request);
	        request.setEntity(params);
	        HttpResponse resp = client.execute(request); 
	        String content = EntityUtils.toString(resp.getEntity());
	        JSONObject o = new JSONObject(content);
	        String result = o.getString("valid");
	        String error = o.getString("error");
	        if(Boolean.parseBoolean(result)&& "null".equals(error)){
	        	LOG.INFO(this, "Snow updateRRState success for "+assetid+">>>"+rr);
	        	return true;	        	
	        }else{
	        	LOG.INFO(this, "Snow updateRRState failed for "+assetid+">>>"+rr);
	        	return false;
	        }
    	}catch(Exception e){
    		LOG.ERROR(this, e, "Snow updateRRState failed for "+assetid+">>>"+rr);    		
    	}finally {
    		if (client != null) {
				try {
					client.cleanup();
				} catch (Exception ioe) {
					//ignore
				}
			}
    	}
    	return false;
        		
	}
    
    
    public List<Entity> queryOpenScTaskByTitle(String title){
    	
    	if(StringUtils.isBlank(title)){
    		return null;
    	}
    	String query = "state<3^sys_created_by="+PaasContext.getProperty("snow.username", "u_sa_ebay_reparo")+"^short_descriptionLIKE"+title;
    	List<Entity> entities = queryTicket(QueryType.SCTASK, query);
    	return entities;
	}
    
    
    public List<Entity> queryScTaskByIdOrNumber(String id){
    	
    	if(StringUtils.isBlank(id)){
    		return null;
    	}
    	String query = "x_ebay_message_bus_msb_transaction_id="+id+"^ORnumber="+id;
    	List<Entity> entities = queryTicket(QueryType.SCTASK, query);
    	return entities;
	}
    
    public List<Entity> queryCRById(String id){
    	
    	if(StringUtils.isBlank(id)){
    		return null;
    	}
    	String query = "x_ebay_message_bus_msb_transaction_id="+id;
    	List<Entity> entities = queryTicket(QueryType.CHGREQ, query);
    	return entities;
	}
    
    
    public List<Entity> queryWCStateById(String assetid){
    	List<Entity> entities = null;    	
    	try {
	    	String state = null;
	    	String subState = null;
	    	try {
		    	String capstates = StateServer.getInstance().getAssetCapStates(assetid);
		    	String[] res = capstates.split(",");
		    	if(!StringUtils.equalsIgnoreCase(res[0], "null")) {
		    		state = res[0];
		    	}
		    	if(!StringUtils.equalsIgnoreCase(res[1], "null")) {
		    		subState = res[1];
		    	}
	    	}catch(Exception ignore) {}
	    	entities = new ArrayList<Entity>();
			Entity e = new Entity(Entity.CMS_SERVICE, "find", "capstate");
			e.set("x_ebay_dc_asset_u_capacity_state", state);
			e.set("x_ebay_dc_asset_u_capacity_substate", subState);
			entities.add(e);
			
	    	//if(StringUtils.isBlank(assetTag)){
	    	//	return null;
	    	//}
	    	//String query = "asset_tag="+assetTag;
	    	//entities = queryTicket(QueryType.CAPREQ, query);
    	}catch(Exception e) {
    		e.printStackTrace();
    	}    	
    	return entities;
	}

	public List<Entity> queryWCStateByIds(List<String> assetidList){
		List<Entity> entities = new ArrayList<Entity>();
        Collections.synchronizedList(entities);
		try {
			ExecutorService executor = Executors.newFixedThreadPool(100);
			List<Future<Void>> futures = new ArrayList<>();

			for (String assetid : assetidList) {
				futures.add(executor.submit(() -> {
					String state = null;
			    	String subState = null;
			    	try {
				    	String capstates = StateServer.getInstance().getAssetCapStates(assetid);
				    	String[] res = capstates.split(",");
				    	if(!StringUtils.equalsIgnoreCase(res[0], "null")) {
				    		state = res[0];
				    	}
				    	if(!StringUtils.equalsIgnoreCase(res[1], "null")) {
				    		subState = res[1];
				    	}
			    	}catch(Exception ignore) {}
			    	Entity e = new Entity(Entity.CMS_SERVICE, "find", "capstate");
					e.set("x_ebay_dc_asset_u_capacity_state", state);
					e.set("x_ebay_dc_asset_u_capacity_substate", subState);
					e.set("assetId", assetid);
					entities.add(e);
					return null;
				}));
			}

			executor.shutdown();
            try {
            	executor.awaitTermination(1, TimeUnit.MINUTES);
            } catch (Exception ex) {
            	LOG.ERROR(SnowClient.class, "fetch asset tag executor timed out");
            }
            
            /*
		    String query = "asset_tagIN" + String.join(",", assetTagList);
			entities = queryTicket(QueryType.CAPREQ, query);
			for (Entity entity : entities) {
				String assetTag = entity.get("asset_tag");
				String assetId = assetTagToIdMap.get(assetTag);
				entity.set("assetId", assetId);
			}*/

		}catch(Exception ignore) {}
		return entities;
	}
    
    public List<Entity> queryL1ByAsset(String assetId){    	
    	if(StringUtils.isBlank(assetId)){
    		return null;
    	}
    	if(Validator.isAsset(assetId)) {
    		assetId = StateServer.getInstance().getAssetTag(assetId, SOURCE.CMS);
    	}
    	String query = "sysparm_query=parent.assignment_group.name%3DDL-eBay-Ops-DCTS-SNow-HWRemediationACL%5Echild.cmdb_ci.asset_tag%3D"+assetId+"&sysparm_display_value=True&sysparm_exclude_reference_link=True&sysparm_view=&sysparm_fields=parent.assigned_to.user_name%2Cparent.number%2Cparent.short_description%2Cparent.sys_created_on%2Cchild.active%2Cchild.category%2Cchild.cmdb_ci.asset_tag%2Cchild.number%2Cchild.opened_at%2Cchild.pending_task_number%2Cparent.active";
    	List<Entity> entities = queryTicket(QueryType.L1TASK, query);
    	return entities;
	}
    
    public List<Entity> queryActiveL1ByRack(String rackId){    	
    	if(StringUtils.isBlank(rackId)){
    		return null;
    	}
    	if(Validator.isRack(rackId)) {
    		rackId = Validator.getRackLocation(rackId);
    	}    	
    	String query = "sysparm_query=parent.assignment_group.name%3DDL-eBay-Ops-DCTS-SNow-HWRemediationACL%5Eparent.active%3Dtrue%5Echild.cmdb_ci.asset.location.x_ebay_dc_asset_dc_location%3D"+rackId+"&sysparm_display_value=True&sysparm_exclude_reference_link=True&sysparm_view=&sysparm_fields=parent.assigned_to.user_name%2Cparent.number%2Cparent.short_description%2Cparent.sys_created_on%2Cchild.active%2Cchild.category%2Cchild.cmdb_ci.asset_tag%2Cchild.number%2Cchild.opened_at%2Cchild.pending_task_number";
    	List<Entity> entities = queryTicket(QueryType.L1TASK, query);
    	return entities;
	}
    
    
    public List<Entity> queryAllActiveL1(){    	
    	String query = "sysparm_query=parent.assignment_group.name%3DDL-eBay-Ops-DCTS-SNow-HWRemediationACL%5Eparent.active%3Dtrue&sysparm_display_value=True&sysparm_exclude_reference_link=True&sysparm_view=&sysparm_fields=parent.assigned_to.user_name%2Cparent.number%2Cparent.short_description%2Cparent.sys_created_on%2Cchild.active%2Cchild.category%2Cchild.cmdb_ci.asset_tag%2Cchild.number%2Cchild.opened_at%2Cchild.pending_task_number";
    	List<Entity> entities = queryTicket(QueryType.L1TASK, query);
    	return entities;
	}
    
    
    public String querySTDRequestErrorByTransactionId(String transactionId){
    	
    	if(StringUtils.isBlank(transactionId)){
    		return null;
    	}
    	String error = null;
    	String query = "active_transactionid="+transactionId;
    	List<Entity> entities = queryTicket(QueryType.STDREQ, query);
    	if(entities!=null && entities.size()>0){
    		Entity e = entities.get(0);
    		error = e.get("error_message");
    		if(StringUtils.isBlank(error)) {
    			try {
    				String isValid = e.get("valid");
    				if(StringUtils.equalsIgnoreCase(isValid, "false")) {
    					error = "failed without any error message";
    				}
    			}catch(Exception ignore) {}
    		}
    		
    	}
    	return error;
	}
    
    public String getLatestThreeCommentById(String ticketId){
    	if(StringUtils.isBlank(ticketId)){
    		return null;
    	}
		String result = "";
    	try{
	    	String query = "x_ebay_message_bus_msb_transaction_id="+ticketId;
	    	List<Entity> entities = queryTicket(QueryType.SCTASK, query);
	    	int i = 0;
	    	if(entities!=null && entities.size()>0){
	    		Entity e = entities.get(0);
	    		String comments = e.get("comments");
	    		String[] cList = comments.split("\n\n");
				for(String c : cList){
					if(StringUtils.isNotBlank(c)){
						result += (c+"\n\n");
						i++;
						if(i==3) {
							break;
						}
					}
				}
	    	}
    	}catch(Exception ignore){}
    	return result;
	}
    
    public String getLatestCommentById(String ticketId, String key){
    	if(StringUtils.isBlank(ticketId)){
    		return null;
    	}
    	try{
	    	String query = "x_ebay_message_bus_msb_transaction_id="+ticketId;
	    	List<Entity> entities = queryTicket(QueryType.SCTASK, query);
	    	if(entities!=null && entities.size()>0){
	    		Entity e = entities.get(0);
	    		String comments = e.get("comments");
	    		String[] cList = comments.split("\n\n");
				for(String c : cList){
					if(StringUtils.isNotBlank(c) && StringUtils.isBlank(key)){
						return c;
					}else if(StringUtils.isNotBlank(c) && StringUtils.containsIgnoreCase(c, key)){
						if(c.length()<10000){
							return c;
						}
						int start = c.toLowerCase().indexOf(key.toLowerCase());
						if(start>=0){
							int end = start + 1000;
							if(end>c.length()){
								end = c.length();
							}
							c = c.substring(start, end).replaceAll("<.*?>", "");
							c = c.replaceAll("<.*", "");
							return c;
						}else{
							continue;
						}
						
		    		}
				}
	    	}
    	}catch(Exception ignore){}
    	return null;
	}
    
    
    public String getLatestNoteById(String ticketId, String key){
    	if(StringUtils.isBlank(ticketId)){
    		return null;
    	}
    	try{
	    	String query = "x_ebay_message_bus_msb_transaction_id="+ticketId;
	    	List<Entity> entities = queryTicket(QueryType.SCTASK, query);
	    	if(entities!=null && entities.size()>0){
	    		Entity e = entities.get(0);
	    		String comments = e.get("work_notes");
	    		String[] cList = comments.split("\n\n");
				for(String c : cList){
					if(StringUtils.isNotBlank(c) && StringUtils.isBlank(key)){
						return c;
					}else if(StringUtils.isNotBlank(c) && StringUtils.containsIgnoreCase(c, key)){
						if(c.length()<10000){
							return c;
						}
						int start = c.toLowerCase().indexOf(key.toLowerCase());
						if(start>=0){
							int end = start + 1000;
							if(end>c.length()){
								end = c.length();
							}
							c = c.substring(start, end).replaceAll("<.*?>", "");
							c = c.replaceAll("<.*", "");
							return c;
						}else{
							continue;
						}
						
		    		}
				}
	    	}
    	}catch(Exception ignore){}
    	return null;
	}
    
    public String getSctaskSysIdByTicketId(String ticketId){
    	if(StringUtils.isBlank(ticketId)){
    		return null;
    	}
    	try{
	    	String query = "x_ebay_message_bus_msb_transaction_id="+ticketId;
	    	List<Entity> entities = queryTicket(QueryType.SCTASK, query);
	    	if(entities!=null && entities.size()>0){
	    		Entity e = entities.get(0);
	    		String sysId = e.get("sys_id");
	    		return sysId;
	    	}
    	}catch(Exception ignore){}
    	return null;
	}
    
    public List<Entity> queryBreakfixByTransactionId(String transactionid){    	
    	if(StringUtils.isBlank(transactionid)){
    		return null;
    	}
    	String query = "wfinc_x_ebay_message_bus_msb_transaction_id="+transactionid;
    	List<Entity> entities = queryTicket(QueryType.WFINC, query);
    	return entities;
	}
    
    
    public List<Entity> queryOpenBootstrapTicketsByAssetId (String assetId){    	
    	if(StringUtils.isBlank(assetId)){
    		return null;
    	}
    	String query = "task.active=true^task.assignment_group.name=DCTS_Breakfix^task.correlation_idSTARTSWITHronbrd:bootstrap^ci_item.asset.ref_alm_hardware.x_ebay_dc_asset_number="+assetId;
    	List<Entity> entities = queryTicket(QueryType.CITASK, query);
    	return entities;
	}
    
    
    public List<Entity> queryActiveOnboardTicketsByLocation (String location){    	
    	if(StringUtils.isBlank(location)){
    		return null;
    	}
    	String query = "onboarding_ritm.active=true^x_ebay_dc_asset_asset_received=true^planned_location.x_ebay_dc_asset_dc_location="+location;
    	List<Entity> entities = queryTicket(QueryType.CAPEXE, query);
    	return entities;
	}
    
    public String queryTransactionIdByWfincNumber(String number){
    	try {
	    	if(StringUtils.isBlank(number)){
	    		return null;
	    	}
	    	String query = "wfinc_number="+number;
	    	List<Entity> entities = queryTicket(QueryType.WFINC, query);
	    	if(entities!=null && entities.size()>0) {
	    		return entities.get(0).get("id");
	    	}
    	}catch(Exception ignore) {}
    	return null;
	}
    
    
    public String queryAssetByNumber(String number){
    	try {
	    	if(StringUtils.isBlank(number)){
	    		return null;
	    	}
	    	String query = "wfinc_number="+number+"^ORwfinc_l1_task.number="+number+"^ORsctask_number="+number;
	    	List<Entity> entities = queryTicket(QueryType.WFINC, query);
	    	if(entities!=null && entities.size()>0) {
	    		return entities.get(0).getName();
	    	}
    	}catch(Exception ignore) {}
    	return null;
	}
    
    
	public List<Entity> queryOpenBreakfixTicketByAssetId(String assetId){
	    	
	    	if(StringUtils.isBlank(assetId)){
	    		return null;
	    	}
	    	if(Validator.isAsset(assetId)) {
	    		assetId = StateServer.getInstance().getAssetTag(assetId, SOURCE.CMS);
	    	}
	    	String query = "wfinc_state<=0^ci_asset_tag="+assetId+"^NQwfinc_stateIN1,2,4^ci_asset_tag="+assetId;
	    	List<Entity> entities = queryTicket(QueryType.WFINC, query);
			return entities;
	}
	
	
	public List<Entity> queryL1TicketsByAssetId(String assetId){
    	
    	if(StringUtils.isBlank(assetId)){
    		return null;
    	}
    	if(Validator.isAsset(assetId)) {
    		assetId = StateServer.getInstance().getAssetTag(assetId, SOURCE.CMS);
    	}
    	String query = "ci_asset_tag="+assetId;
    	List<Entity> entities = queryTicket(QueryType.STDREQ, query);
		return entities;
	}
	
	
	public List<Entity> queryBreakfixTicketByAssetId(String assetId, int days){
    	if(StringUtils.isBlank(assetId)){
    		return null;
    	}
    	if(Validator.isAsset(assetId)) {
    		assetId = StateServer.getInstance().getAssetTag(assetId, SOURCE.CMS);
    	}
    	if(days<0) {
    		days=60;
    	}
    	
    	String format = "yyyy-MM-dd";
    	SimpleDateFormat sdf = new SimpleDateFormat(format);
    	long end = System.currentTimeMillis();
    	long DAY_IN_MS = 1000 * 60 * 60 * 24;
    	long start = end - (days * DAY_IN_MS);
    	String startStamp = sdf.format(start);
    	
    	String query = "wfinc_state<=0^ci_asset_tag="+assetId+"^NQwfinc_stateIN1,2,4^ci_asset_tag="+assetId+"^NQwfinc_sys_updated_on>"+startStamp+"^ci_asset_tag="+assetId;
    	List<Entity> entities = queryTicket(QueryType.WFINC, query);
		return entities;
	}

	public List<Entity> querySiteTicketByAssetId(String assetId, int days){
		if(StringUtils.isBlank(assetId)){
			return null;
		}
		List<Entity> entities = queryOpenSiteTicketOrCreatedInDays(days);
		Iterator<Entity> iterator = entities.iterator();
		while (iterator.hasNext()) {
			Entity entitie = iterator.next();
			if (!assetId.equals(entitie.getName())) {
				iterator.remove();
			}
		}
		return entities;
	}
    
    public List<Entity> queryOpenBreakfixTicketOrCreatedInDays(int days){
    	
    	if(days<1){
    		return null;
    	}
    	
    	//String query = "wfinc_stateIN0,1,2,4^wfinc_sys_created_by=u_sa_ebay_reparo^NQwfinc_sys_created_by=u_sa_ebay_reparo^wfinc_sys_created_on>"+startStamp;
    	
    	List<Entity> result = null;
    	
    	String query = "wfinc_state<=0^wfinc_sys_created_by=u_sa_ebay_reparo^NQwfinc_state=0^wfinc_sys_created_by=u_sa_ebay_searchops";
    	List<Entity> entities = queryTicket(QueryType.WFINC, query);
    	if (result !=null){
    		if(entities!=null && entities.size()>0) {
    			result.addAll(entities);
    		}
		}else{
			result = entities;
		}
    	
    	query = "wfinc_state=1^wfinc_sys_created_by=u_sa_ebay_reparo^NQwfinc_state=1^wfinc_sys_created_by=u_sa_ebay_searchops";
    	entities = queryTicket(QueryType.WFINC, query);
     	if (result !=null){
     		if(entities!=null && entities.size()>0) {
     			result.addAll(entities);
     		}
 		}else{
 			result = entities;
 		}
     	
    	query = "wfinc_state=2^wfinc_sys_created_by=u_sa_ebay_reparo^NQwfinc_state=2^wfinc_sys_created_by=u_sa_ebay_searchops";
    	entities = queryTicket(QueryType.WFINC, query);
     	if (result !=null){
     		if(entities!=null && entities.size()>0) {
     			result.addAll(entities);
     		}
 		}else{
 			result = entities;
 		}
     	
    	
    	String format = "yyyy-MM-dd";
    	SimpleDateFormat sdf = new SimpleDateFormat(format);
    	long end = System.currentTimeMillis();
    	long DAY_IN_MS = 1000 * 60 * 60 * 24;
    	end = end + 2*DAY_IN_MS;
    	
    	int interval = 5;
    	while (days>0){
    		long start = end - (interval * DAY_IN_MS);
    		if (days<interval){
    			start = end - (days * DAY_IN_MS);
    		}
    		
    		String startStamp = sdf.format(start);
    		String endStamp = sdf.format(end);
    		
			query = "wfinc_sys_created_byINu_sa_ebay_reparo,u_sa_ebay_searchops^wfinc_sys_created_on>"+startStamp+"^wfinc_sys_created_on<="+endStamp;		
    		entities = queryTicket(QueryType.WFINC, query);
         	if (result !=null){
         		if(entities!=null && entities.size()>0) {
         			result.addAll(entities);
         		}
     		}else{
     			result = entities;
     		}
    		
    		
    		end = start;
    		days-=interval;
    	}
    	
    	return result;
	}

	public List<Entity> queryOpenSiteTicketOrCreatedInDays(int days){

		if(days<1){
			return null;
		}

		List<Entity> result = null;
		String format = "yyyy-MM-dd";
		SimpleDateFormat sdf = new SimpleDateFormat(format);
		long end = System.currentTimeMillis();
		long DAY_IN_MS = 1000 * 60 * 60 * 24;
		end = end + 2*DAY_IN_MS;

		int interval = 5;
		while (days>0){
			long start = end - (interval * DAY_IN_MS);
			if (days<interval){
				start = end - (days * DAY_IN_MS);
			}

			String startStamp = sdf.format(start);
			String endStamp = sdf.format(end);
			String query = "category=Data Center^type=Troubleshoot^subtype=Asset (Tagged gear)^sys_created_by=u_sa_ebay_reparo^short_descriptionLIKE[From Reparo]^sys_created_on>"+startStamp+"^sys_created_on<="+endStamp;
			List<Entity> entities = queryTicket(QueryType.SCTASK, query);
			if (result !=null){
				if(entities!=null && entities.size()>0) {
					result.addAll(entities);
				}
			}else{
				result = entities;
			}


			end = start;
			days-=interval;
		}

		return result;
	}
    
    
    
    public List<Entity> queryTicketCreatedInDays(int days){
    	if(days<1){
    		return null;
    	}
    	List<Entity> result = null;
    	String format = "yyyy-MM-dd";
    	SimpleDateFormat sdf = new SimpleDateFormat(format);
    	long end = System.currentTimeMillis();
    	long DAY_IN_MS = 1000 * 60 * 60 * 24;
    	end = end + 2*DAY_IN_MS;
    	
    	int interval = 5;
    	List<Entity> entities = null;
    	while (days>0){
    		long start = end - (interval * DAY_IN_MS);
    		if (days<interval){
    			start = end - (days * DAY_IN_MS);
    		}
    		
    		String startStamp = sdf.format(start);
    		String endStamp = sdf.format(end);
    		
    		String query = "wfinc_sys_created_by=u_sa_ebay_reparo^wfinc_sys_created_on>"+startStamp+"^wfinc_sys_created_on<="+endStamp;		
    		entities = queryTicket(QueryType.WFINC, query);
         	if (result !=null){
         		if(entities!=null && entities.size()>0) {
         			result.addAll(entities);
         		}
     		}else{
     			result = entities;
     		}
    		
    		
    		end = start;
    		days-=interval;
    	}
    	
    	return result;
	}
    
    public JSONArray getAllRacksDeadLine() throws Exception {
    	
    	JSONArray result = null;
    	CustomHttpClient client = null;
    	try{
    		
    		if (!PaasContext.isDev()){
    			String httsProxyUri = PaasContext.getProperty("proxy.prod.https.uri", "httpproxy-tcop.vip.ebay.com");
    			String httsProxyPort = PaasContext.getProperty("proxy.prod.https.port", "80");
    			client = NetworkUtil.getHttpClient(NetworkUtil.DATA_TIMEOUT, false, httsProxyUri, Integer.parseInt(httsProxyPort));
    		}else{
    			client = NetworkUtil.getHttpClientWithNoProxy(NetworkUtil.DATA_TIMEOUT, false);
    		}
	    	HttpGet request = new HttpGet(snowQueryUrl+"/x_ebay_capacity_execution_fields?sysparm_tiny=2f8c635b8745e99031770ed5cebb351e&sysparm_fields=location.x_ebay_dc_asset_dc_location,execution_line.logical_decom_deadline,execution_line.physical_decom_deadline");	    	
	        prepareHeaders(request);
	        HttpResponse resp = client.execute(request);
	        String content = EntityUtils.toString(resp.getEntity());	       
	        JSONObject o = new JSONObject(content);
	        if(o.getJSONArray("result")!=null && o.getJSONArray("result").length()>0){
	        	return o.getJSONArray("result");
	        }	        	       
    	}catch(Exception e){
    		LOG.ERROR(this, e, "Snow getAllRacksDeadLine failed");    		
    	}finally {
    		if (client != null) {
				try {
					client.cleanup();
				} catch (Exception ioe) {
					//ignore
				}
			}
    	}
    	return result;
        		
	}
    
    
    public Date getRackDeadLine(String rackId, boolean isPhysical) {
    	try {
	    	Map<String,String> rackDeadlineMap = null;
	    	if(isPhysical) {
	    		rackDeadlineMap = (HashMap<String, String>)CacheManager.getInstance().get("rack.physical_decom_deadline");
	    	}else {
	    		rackDeadlineMap = (HashMap<String, String>)CacheManager.getInstance().get("rack.logical_decom_deadline");
	    	}
	    	if(rackDeadlineMap==null || rackDeadlineMap.size()==0) {
	    		Map rackPhyDeadline = new HashMap<String, String>();
				Map rackLogDeadline = new HashMap<String, String>();
				JSONArray deadLineList = SnowClient.getService().getAllRacksDeadLine();
				for (int i = 0; i < deadLineList.length(); i++) {
					try {
						org.codehaus.jettison.json.JSONObject rackDeadline = deadLineList.getJSONObject(i);
						String location = rackDeadline.getString("location.x_ebay_dc_asset_dc_location");
						String pDeadLine = rackDeadline.getString("execution_line.physical_decom_deadline");
						String lDeadLine = rackDeadline.getString("execution_line.logical_decom_deadline");
						//get health status of each master
						if (StringUtils.isNotBlank(location) && StringUtils.isNotBlank(pDeadLine)) {
							rackPhyDeadline.put(location, pDeadLine);
						}
						if (StringUtils.isNotBlank(location) && StringUtils.isNotBlank(lDeadLine)) {
							rackLogDeadline.put(location, lDeadLine);
						}
					}catch(Exception ignore) {}
				}
				if(rackPhyDeadline.size()>0) {
			  		CacheManager.getInstance().set("rack.physical_decom_deadline", rackPhyDeadline, 12*3600);
				}
				if(rackLogDeadline.size()>0) {
			  		CacheManager.getInstance().set("rack.logical_decom_deadline", rackLogDeadline, 12*3600);
				}
				if(isPhysical && rackPhyDeadline.size()>0) {
					rackDeadlineMap = rackPhyDeadline;
				}
				if(!isPhysical && rackLogDeadline.size()>0) {
					rackDeadlineMap = rackLogDeadline;
				}
	    	}
	    	if(rackDeadlineMap!=null && rackDeadlineMap.size()>0) {
	    		DateFormat dateFormat = new SimpleDateFormat("MM-yyyy");
				return dateFormat.parse(rackDeadlineMap.get(rackId));
	    	}
    	}catch(Exception e) {
    		LOG.ERROR(this, e, "getRackDeadLine failed for "+rackId+">>>"+e.getMessage());  
    	}
    	return null;
    }
    
    
    public List<Entity> queryRecentUpdatedBreakfixTicketInDays(int days){
    	
    	if(days<1){
    		return null;
    	}
    	String format = "yyyy-MM-dd";
    	SimpleDateFormat sdf = new SimpleDateFormat(format);
    	long end = System.currentTimeMillis();
    	long DAY_IN_MS = 1000 * 60 * 60 * 24;
    	long start = end - (days * DAY_IN_MS);
    	String startStamp = sdf.format(start);
    	String query = "wfinc_sys_updated_on>"+startStamp;
    	List<Entity> entities = queryTicket(QueryType.WFINC, query);
    	if(entities!=null && entities.size()>0){
    		HashMap<String, Entity> map = new HashMap<String, Entity>();
    		for (Entity t: entities){
    			String id = t.get("id");
    			if(id!=null){
    				Entity t2 = map.get(id);
    				if(t2!=null){
    					String d1 = t.get("update_time");
    	    	        String d2 = t2.get("update_time");
    	    	        if(d2!=null && d1!=null && d1.compareTo(d2)>0){
    	    	        	map.put(id, t);
    	    	        }
    				}else{
    					map.put(id, t);
    				}
    			}
    		}
    		return new ArrayList<Entity>(map.values());
    	}
    	return entities;
	}

	public List<Entity> queryBreakfixTicketsUpdatedSince(String updatedSince) {
		if (StringUtils.isBlank(updatedSince)) {
			return null;
		}
		String query = "wfinc_sys_created_byINu_sa_ebay_reparo,u_sa_ebay_searchops^wfinc_sys_updated_on>" + updatedSince;
		return queryTicket(QueryType.WFINC, query);
	}

	public List<Entity> querySiteTicketsUpdatedSince(String updatedSince) {
		if (StringUtils.isBlank(updatedSince)) {
			return null;
		}
		String query = "category=Data Center^type=Troubleshoot^subtype=Asset (Tagged gear)^sys_created_by=u_sa_ebay_reparo^short_descriptionLIKE[From Reparo]^sys_updated_on>" + updatedSince;
		return queryTicket(QueryType.SCTASK, query);
	}
    
    
    
    public List<Entity> queryTicket(QueryType qType, String query){
    	if(StringUtils.isBlank(query)){
    		return null;
    	}
    	List<Entity> entities = null;
    	CustomHttpClient client = null;
    	try{
    		client = null;
    		if (!PaasContext.isDev()){
    			String httsProxyUri = PaasContext.getProperty("proxy.prod.https.uri", "httpproxy-tcop.vip.ebay.com");
    			String httsProxyPort = PaasContext.getProperty("proxy.prod.https.port", "80");
    			client = NetworkUtil.getHttpClient(600000, false, httsProxyUri, Integer.parseInt(httsProxyPort));
    		}else{
    			client = NetworkUtil.getHttpClientWithNoProxy(NetworkUtil.DATA_TIMEOUT, false);
    		}
	    	HttpGet request = null;
	    	if(QueryType.WFINC.equals(qType)) {
	    		// Reduce egress: request only needed fields for the WFINC index use-cases.
	    		String wfincFields = "wfinc_pending_task_number,wfinc_x_ebay_message_bus_msb_transaction_id,sctask_short_description,wfinc_state,wfinc_sys_created_by,sctask_assigned_to,sctask_assignment_group,wfinc_sys_created_on,sctask_due_date,wfinc_sys_updated_on,wfinc_closed_at,wfinc_sys_id,req_sys_id,sctask_sys_id,wfinc_number,wfinc_category,wfinc_u_resolution_type,wfinc_u_resolution_subtype,sctask_number,sctask_state,sctask_x_ebay_core_config_type,sctask_x_ebay_core_config_subtype,sctask_u_disable_automation,wfinc_l1_task,ci_asset_tag";
	    		request = new HttpGet(snowQueryUrl+"/"+qType.name+"?sysparm_display_value=true&sysparm_exclude_reference_link=True&sysparm_fields="+URLEncoder.encode(wfincFields, "UTF-8")+"&sysparm_query="+URLEncoder.encode(query, "UTF-8"));
		    } else if (QueryType.SCTASK.equals(qType)) {
		    	// Reduce egress: request only needed fields for the SCTASK index use-cases.
		    	String sctaskFields = "x_ebay_message_bus_msb_transaction_id,short_description,state,sys_created_by,assigned_to,assignment_group,sys_created_on,due_date,sys_updated_on,closed_at,u_resolution_type,x_ebay_core_config_type,x_ebay_core_config_subtype,x_ebay_core_config_category,sys_id,number,active,comments,work_notes";
		    	request = new HttpGet(snowQueryUrl+"/"+qType.name+"?sysparm_display_value=true&sysparm_exclude_reference_link=True&sysparm_fields="+URLEncoder.encode(sctaskFields, "UTF-8")+"&sysparm_query="+URLEncoder.encode(query, "UTF-8"));
	    	} else {
	    		request = new HttpGet(snowQueryUrl+"/"+qType.name+"?sysparm_display_value=true&sysparm_query="+URLEncoder.encode(query, "UTF-8"));
	    	}
	    	if(QueryType.L1TASK.equals(qType)) {
	    		request = new HttpGet(snowQueryUrl+"/"+qType.name+"?"+query);
	    	}else if(QueryType.CAPREQ.equals(qType)) {
	    		request = new HttpGet(snowQueryUrl+"/"+qType.name+"?sysparm_display_value=true&sysparm_exclude_reference_link=True&sysparm_query="+URLEncoder.encode(query, "UTF-8"));
	    	}else if(QueryType.CITASK.equals(qType)) {
	    		request = new HttpGet(snowQueryUrl+"/"+qType.name+"?sysparm_display_value=true&sysparm_fields=task.number,task.active&sysparm_query="+URLEncoder.encode(query, "UTF-8"));
	    	}else if(QueryType.CAPEXE.equals(qType)) {
	    		request = new HttpGet(snowQueryUrl+"/"+qType.name+"?sysparm_display_value=true&sysparm_fields=number,planned_location.x_ebay_dc_asset_dc_location&sysparm_query="+URLEncoder.encode(query, "UTF-8"));
	    	}
	    	prepareHeaders(request);     
	        
	        String content = null;
	        for (int i=0; i<3; i++) {
	        	try {
		        	HttpResponse resp = client.execute(request);      
		        	content = EntityUtils.toString(resp.getEntity());	
		        	if(content!=null && !StringUtils.containsIgnoreCase(content, "maximum execution time exceeded")) {
		        		break;
		        	}
	        	}catch(Exception ignore) {}
	        }
	        
	        
	        JSONObject o = new JSONObject(content); 
	        if(o.getJSONArray("result")!=null && o.getJSONArray("result").length()>0){
	        	entities = new ArrayList<Entity>();
	        	
	        	ExecutorService executor = PaasContext.newFixedThreadPool(50, 90000);
	      	
				List<Future<Boolean>> futures = new ArrayList<Future<Boolean>>();
				List<Entity> entityList = new ArrayList<Entity>();
				
				for(int i=0; i<o.getJSONArray("result").length(); i++){
		        	JSONObject obj = o.getJSONArray("result").getJSONObject(i);
		        	Entity e = new Entity(Entity.SNOW_SERVICE, "find", "unknown");
		        	Future<Boolean> future = null;
		        	switch(qType){
		        		case SCTASK:		        		
		        			future = executor.submit( new buildSctaskEntity(e, obj));
		        			futures.add(future);
		        			entityList.add(e);
		        			break;
		        		case WFINC:
		        			future = executor.submit( new buildWfincEntity(e, obj));
		        			futures.add(future);
		        			entityList.add(e);
		        			break;
		        		case STDREQ:
		        			future = executor.submit( new buildStdReqTaskEntity(e, obj));
		        			futures.add(future);
		        			entityList.add(e);
		        			break;
		        		case CHGREQ:
		        			future = executor.submit( new buildCRReqEntity(e, obj));
		        			futures.add(future);
		        			entityList.add(e);
		        			break;
		        		case CAPREQ:
		        			future = executor.submit( new buildWCStateReqEntity(e, obj));
		        			futures.add(future);
		        			entityList.add(e);
		        			break;
		        		case L1TASK:
		        			future = executor.submit( new buildL1ReqEntity(e, obj));
		        			futures.add(future);
		        			entityList.add(e);
		        			break;
		        		case CITASK:
		        			future = executor.submit( new buildCITaskEntity(e, obj));
		        			futures.add(future);
		        			entityList.add(e);
		        			break;
		        		case CAPEXE:
		        			future = executor.submit( new buildCAPExeEntity(e, obj));
		        			futures.add(future);
		        			entityList.add(e);
		        			break;
		        		default:
		        			
		        	}
		        	
		        	
	        	}
				
				
				
				executor.shutdown();
				
				for(int i = 0 ; i<futures.size(); i++){					
					Future<Boolean> f = futures.get(i);
					Entity e = entityList.get(i);
					try {						
						boolean r = f.get(10, TimeUnit.SECONDS);	
						if(r){
							entities.add(e);
						}
					} catch (Exception e1) {						
						f.cancel(true);		
					}
				}
				
				try {		        	
		        	executor.awaitTermination(30, TimeUnit.MINUTES);
		        } catch (Exception ex) {
		        }

	        }	        
    	}catch(Exception e){
    		LOG.ERROR(this, e, "Snow queryBreakfixTicket failed for "+query);    		
    	}finally {
    		if (client != null) {
				try {
					client.cleanup();
				} catch (Exception ioe) {
					//ignore
				}
			}
    	}
    	LOG.INFO(this, "Snow query result is "+(entities==null?0:entities.size())+" for "+query);  
    	return entities;
        
        		
	}
    
    
    
    public String updateTicket(String transactionId, UpdateType uType, String payload){
    	if(StringUtils.isBlank(payload)||StringUtils.isBlank(transactionId)){
    		return null;
    	}
    	String id = null;
    	CustomHttpClient client = null;
    	String content = null;
    	try{
    		client = NetworkUtil.getHttpClient(NetworkUtil.DATA_TIMEOUT, false);	   
    		final String body="{" +
        		    "\"source\":\"reparo\"," +
        		    "\"table\":\""+uType.name+"\"," +
        		    "\"payload\":{" +
        		    "\"transactionid\":\""+transactionId+"\"," +
        		        payload +
        		    "}" +
        		"}";
    		HttpPost request = new HttpPost(snowPostUrl);
 	        StringEntity params =new StringEntity(body);
 	        prepareHeaders(request);
 	        request.setEntity(params);
 	        HttpResponse resp = client.execute(request); 
 	        content = EntityUtils.toString(resp.getEntity());
 	        JSONObject o = new JSONObject(content);    
 	        id = o.getString("transactionid");
    	}catch(Exception e){
    		LOG.ERROR(this, e, "Snow updateTicket failed for id "+transactionId+">>>"+content);    		
    	}finally {
    		if (client != null) {
				try {
					client.cleanup();
				} catch (Exception ioe) {
					//ignore
				}
			}
    	}
    	return id;
	}
    
    
    public String updateDecommTicket(String rackId, String disposition, String taskstatus){
    	if(StringUtils.isBlank(rackId)){
    		return null;
    	}
    	if(disposition==null){
    		disposition = "";
    	}
    	String id = null;
    	CustomHttpClient client = null;
    	try{
    		client = NetworkUtil.getHttpClient(NetworkUtil.DATA_TIMEOUT, false);	   
    		final String body="{" +
        		    "\"source\":\"reparo\"," +
        		    "\"table\":\"x_ebay_dc_asset_reparo_response\"," +
        		    "\"payload\":{" +
        		    "\"location\":\""+rackId+"\"," +
        		    "\"disposition\":\""+disposition.replaceAll("\"", "'")+"\"," +
        		    "\"tasktype\":\"unbootstrap_job\"," +
        		    "\"taskstatus\":\""+taskstatus+"\"" +
        		    "}" +
        		"}";
    		HttpPost request = new HttpPost(snowPostUrl);
 	        StringEntity params =new StringEntity(body);
 	        prepareHeaders(request);
 	        request.setEntity(params);
 	        HttpResponse resp = client.execute(request); 
 	        String content = EntityUtils.toString(resp.getEntity());
 	        JSONObject o = new JSONObject(content);    
 	        id = o.getString("transactionid");
    	}catch(Exception e){
    		LOG.ERROR(this, e, "Snow updateDecommTicket failed for "+rackId);    		
    	}finally {
    		if (client != null) {
				try {
					client.cleanup();
				} catch (Exception ioe) {
					//ignore
				}
			}
    	}
    	return id;
	}
    
    public String getCRTicketStatusByNumber(String ticketNumber) {
    	
    	if(StringUtils.isBlank(ticketNumber)){
    		return null;
    	}
    	CustomHttpClient client = null;
    	try{
    		client = null;
    		if (!PaasContext.isDev()){
    			String httsProxyUri = PaasContext.getProperty("proxy.prod.https.uri", "httpproxy-tcop.vip.ebay.com");
    			String httsProxyPort = PaasContext.getProperty("proxy.prod.https.port", "80");
    			client = NetworkUtil.getHttpClient(NetworkUtil.DATA_TIMEOUT, false, httsProxyUri, Integer.parseInt(httsProxyPort));
    			
    		}else{
    			client = NetworkUtil.getHttpClientWithNoProxy(NetworkUtil.DATA_TIMEOUT, false);
    		}
	    	HttpGet request = new HttpGet(snowQueryUrl+"/change_request?sysparm_display_value=true&sysparm_query=number="+ticketNumber);
	        
	        prepareHeaders(request);        
	        HttpResponse resp = client.execute(request); 
	        String content = EntityUtils.toString(resp.getEntity());	        
	        JSONObject o = new JSONObject(content); 
	        if(o.getJSONArray("result")!=null && o.getJSONArray("result").length()>0){
	        	
	        	JSONObject t = o.getJSONArray("result").getJSONObject(0);
	        	if(t.has("state")){
	        		String s = t.getString("state");
	        		//Pending , Open , Work in Progress , Closed Complete , Closed Incomplete , Closed Skipped
	        		//Scheduled("Scheduled"), Implement("Implement"), Closed("Closed"), Canceled("Canceled");	
	        		//<Preparation,PendingApproval,Approved/Scheduled,ReadyToStart,InProgress,Expired,Rejected,Complete,Cancelled>
	        		return s;
	        	}
	        }	        
	        return null;
    	}catch(Exception e){
    		LOG.ERROR(this, e, "Snow checkCRTicketStatus failed for "+ticketNumber);    		
    	}finally {
    		if (client != null) {
				try {
					client.cleanup();
				} catch (Exception ioe) {
					//ignore
				}
			}
    	}
    	return null;
        		
	}
    
    
    public JSONObject checkCRTicketStatus(String transactionid) throws Exception {
    	
    	if(StringUtils.isBlank(transactionid)){
    		throw new Exception("transactionid is null");
    	}
    	JSONObject result = null;  
    	CustomHttpClient client = null;
    	try{
    		
    		if (!PaasContext.isDev()){
    			String httsProxyUri = PaasContext.getProperty("proxy.prod.https.uri", "httpproxy-tcop.vip.ebay.com");
    			String httsProxyPort = PaasContext.getProperty("proxy.prod.https.port", "80");
    			client = NetworkUtil.getHttpClient(NetworkUtil.DATA_TIMEOUT, false, httsProxyUri, Integer.parseInt(httsProxyPort));
    		}else{
    			client = NetworkUtil.getHttpClientWithNoProxy(NetworkUtil.DATA_TIMEOUT, false);
    		}
	    	HttpGet request = new HttpGet(snowQueryUrl+"/change_request?sysparm_display_value=true&sysparm_query=x_ebay_message_bus_msb_transaction_id="+transactionid);
	        
	        prepareHeaders(request);        
	        HttpResponse resp = client.execute(request); 
	        String content = EntityUtils.toString(resp.getEntity());	        
	        JSONObject o = new JSONObject(content); 
	        if(o.getJSONArray("result")!=null && o.getJSONArray("result").length()>0){
	        	return o.getJSONArray("result").getJSONObject(0);
	        }	        
	        return result;
    	}catch(Exception e){
    		LOG.ERROR(this, e, "Snow checkCRTicketStatus failed for "+transactionid);    		
    	}finally {
    		if (client != null) {
				try {
					client.cleanup();
				} catch (Exception ioe) {
					//ignore
				}
			}
    	}
    	return result;
        		
	}
    
	public JSONObject getDecomTicket(String rackid) throws Exception {

		if (StringUtils.isBlank(rackid)) {
			throw new Exception("rackid is null");
		}
		JSONObject result = null;
		CustomHttpClient client = null;
		try {
			client = null;
			if (!PaasContext.isDev()) {
				String httsProxyUri = PaasContext.getProperty("proxy.prod.https.uri", "httpproxy-tcop.vip.ebay.com");
				String httsProxyPort = PaasContext.getProperty("proxy.prod.https.port", "80");
				client = NetworkUtil.getHttpClient(NetworkUtil.DATA_TIMEOUT, false, httsProxyUri, Integer.parseInt(httsProxyPort));
			} else {
				client = NetworkUtil.getHttpClientWithNoProxy(NetworkUtil.DATA_TIMEOUT, false);
			}
			HttpGet request = new HttpGet(snowQueryUrl+"/x_ebay_capacity_execution_line?sysparm_query=location.x_ebay_dc_asset_resource_id="+rackid);
	        
			prepareHeaders(request);
			HttpResponse resp = client.execute(request);
			String content = EntityUtils.toString(resp.getEntity());
			JSONObject o = new JSONObject(content);
			if (o.getJSONArray("result") != null && o.getJSONArray("result").length() > 0) {
				return o.getJSONArray("result").getJSONObject(0);
			}
			return result;
		} catch (Exception e) {
			LOG.ERROR(this, e, "Snow getDecomTicket failed for " + rackid);
		}finally {
    		if (client != null) {
				try {
					client.cleanup();
				} catch (Exception ioe) {
					//ignore
				}
			}
    	}
		return result;

	}
    
    
    public int openDays(final String ticketid) {
    	try{
    	List<Entity> entities = queryScTaskByIdOrNumber(ticketid);
    	if(entities!=null && entities.size()>0){
    		Entity e = entities.get(0);
    		String status = e.get("sysadminservice_status");
			boolean resolved = StringUtils.containsIgnoreCase(status, "close");
			if(resolved){
				return -1;
			}
			SimpleDateFormat formatter = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss"); 
            String actual_start_time = e.get("create_timestamp");
            Date startTime = null;
            Date endTime = new Date();
            try {
            	startTime = formatter.parse(actual_start_time);
			} catch (Exception ignore) {}
        	
            if (startTime != null){
            	int diffInDays = (int) ((endTime.getTime() - startTime.getTime()) / (1000 * 60 * 60 * 24));
            	return diffInDays;
            }else{
            	return -2;
            }
			
    	}
    	}catch(Exception e){
    		LOG.ERROR(this, e, "get openDays error for "+ticketid);
    	}
    	return -2;
    }
    
    
    public String getStatusById(final String ticketid) {
    	String status = null;
    	try{
	    	List<Entity> entities = queryScTaskByIdOrNumber(ticketid);
	    	if(entities!=null && entities.size()>0){
	    		Entity e = entities.get(0);
	    		status = e.get("sysadminservice_status");				
	    	}
    	}catch(Exception e){
    		LOG.ERROR(this, e, "get openDays error for "+ticketid);
    	}
    	return status;
    }
    
    
    public String getCategoryById(final String ticketid) {
    	try{
    	List<Entity> entities = queryScTaskByIdOrNumber(ticketid);
    	if(entities!=null && entities.size()>0){
    		Entity e = entities.get(0);
            String category = e.get("category");
            return category;
			
    	}
    	}catch(Exception e){
    		LOG.ERROR(this, e, "get getCategoryById error for "+ticketid);
    	}
    	return null;
    }

    public static Pattern pattern = Pattern.compile("[a-z0-9]+-[a-z0-9]+-[a-z0-9]+-[a-z0-9]+-[a-z0-9]+");
    public static boolean isSnowTicket(String id){
    	if(id==null ||id.trim().length()!=36){
    		return false;
    	}
        Matcher match = pattern.matcher(id.trim());
        if(match.matches()){
        	return true;
        }
    	return false;
    }
    
    public static boolean isSnowCHGTicket(String id){
    	if(id!=null && id.startsWith("CHG")){
    		return true;
    	}
        return false;
    }
    
    public static boolean isSnowSCTicket(String id){
    	if(id!=null && (id.startsWith("WFINC") || id.startsWith("SCTASK") || isSnowTicket(id))){
    		return true;
    	}
        return false;
    }

	private static String getSnowStringOrDisplayValue(JSONObject obj, String key) {
		if (obj == null || StringUtils.isBlank(key) || !obj.has(key)) {
			return null;
		}
		try {
			Object val = obj.get(key);
			if (val == null) {
				return null;
			}
			if (val instanceof JSONObject) {
				JSONObject o = (JSONObject) val;
				if (o.has("value")) {
					String v = o.getString("value");
					if (!StringUtils.isBlank(v)) {
						return v;
					}
				}
				if (o.has(StateConstants.SNOW_WFINC_DISPLAYVALUE)) {
					String dv = o.getString(StateConstants.SNOW_WFINC_DISPLAYVALUE);
					return StringUtils.isBlank(dv) ? null : dv;
				}
				String s = o.toString();
				return StringUtils.isBlank(s) ? null : s;
			}
			String s = val.toString();
			return StringUtils.isBlank(s) ? null : s;
		} catch (Exception ignore) {
			try {
				String s = obj.getString(key);
				return StringUtils.isBlank(s) ? null : s;
			} catch (Exception ignore2) {
				return null;
			}
		}
	}
    
    public static class buildWfincEntity implements Callable<Boolean> {
		private final Entity e;
		private final JSONObject obj;
		public buildWfincEntity(Entity e, JSONObject obj) {
			this.e = e;
			this.obj = obj;
		}

		@Override
		public Boolean call() {
			try{
				boolean reparoCreation = true;
				e.set("pending_on", obj.has(StateConstants.SNOW_WFINC_PENDINGON)?obj.getString(StateConstants.SNOW_WFINC_PENDINGON):null);
				e.set("pendingon", obj.has(StateConstants.SNOW_WFINC_PENDINGON)?obj.getString(StateConstants.SNOW_WFINC_PENDINGON):null);
		    	e.set("id", obj.has(StateConstants.SNOW_WFINC_TRANSACTION_ID)?obj.getString(StateConstants.SNOW_WFINC_TRANSACTION_ID):null);	    	
		    	e.set("task_id", obj.has(StateConstants.SNOW_WFINC_TRANSACTION_ID)?obj.getString(StateConstants.SNOW_WFINC_TRANSACTION_ID):null);
		    	if(StringUtils.isBlank(e.get("id"))){
		    		reparoCreation = false;
		    		e.set("id", obj.has(StateConstants.SNOW_WFINC_NUMBER)?obj.getString(StateConstants.SNOW_WFINC_NUMBER):null);	    	
			    	e.set("task_id", obj.has(StateConstants.SNOW_WFINC_NUMBER)?obj.getString(StateConstants.SNOW_WFINC_NUMBER):null);		    	
		    	}
		    	e.set("wfinc_number", obj.has(StateConstants.SNOW_WFINC_NUMBER)?obj.getString(StateConstants.SNOW_WFINC_NUMBER):null);
		    	e.set("sctask_number", obj.has(StateConstants.SNOW_WFINC_SCTASKID)?obj.getString(StateConstants.SNOW_WFINC_SCTASKID):null);
		    	e.set("title", obj.has(StateConstants.SNOW_WFINC_TITLE)?obj.getString(StateConstants.SNOW_WFINC_TITLE):null);
		    	
		    	
	    		boolean assetFound = false;
	    		String assetTag = obj.has(StateConstants.SNOW_WFINC_ASSETTAG)?obj.getString(StateConstants.SNOW_WFINC_ASSETTAG):null;
	    		if(StringUtils.isNotBlank(assetTag)){
	    			EntityResult result = StateServer.getInstance().getAssetFromTag(assetTag,StateServer.SOURCE.DEFAULT);
	    			if(result!=null){
		    			final Entity asset = result.getSingle();
		                if(asset != null) {
		                    String assetid = asset.getName();
		                    if(StringUtils.isNotBlank(assetid)){
		                    	e.setName(assetid);
		                    	assetFound = true;
		                    	try{
			                    	String rackid = StateServer.getInstance().getRack(assetid,StateServer.SOURCE.DEFAULT);
			                    	e.set(StateConstants.RACKID, rackid);
		                    	}catch(Exception e1){
		                    		LOG.ERROR(TraceAndSnowService.class, e1, e1.getMessage());
		                    	}
		                    }
		                }
	    			}
	    		}
	    		if(!assetFound){
	    			if(!EntityUtil.assignRackAndAsset(e,true,true)){
	    				return false;
	    			}
	    		}
		    	
	    		String state_sc = obj.has(StateConstants.SNOW_WFINC_SCTASK_STATUS)?obj.getString(StateConstants.SNOW_WFINC_SCTASK_STATUS):null;
		    	if(StringUtils.containsIgnoreCase(state_sc, "cancel") || StringUtils.containsIgnoreCase(state_sc, "close") || StringUtils.containsIgnoreCase(state_sc, "complete") || StringUtils.containsIgnoreCase(state_sc, "resolve") || StringUtils.containsIgnoreCase(state_sc, "skip")){
		    		state_sc = "Closed";
		    	}else {
		    		state_sc = "Open";
		    	}
		    	
		    	String state = obj.has(StateConstants.SNOW_WFINC_STATUS)?obj.getString(StateConstants.SNOW_WFINC_STATUS):null;
		    	String tmpState = state;
		    	if(StringUtils.containsIgnoreCase(state, "cancel") || (StringUtils.containsIgnoreCase(state, "close") && !StringUtils.containsIgnoreCase(state, "Incomplete")) || (StringUtils.containsIgnoreCase(state, "complete") && !StringUtils.containsIgnoreCase(state, "Incomplete")) || StringUtils.containsIgnoreCase(state, "resolve") || StringUtils.containsIgnoreCase(state, "skip")){
		    		state = "Closed";
		    	}else {
		    		state = "Open";
		    	}
		    	if((StringUtils.containsIgnoreCase(tmpState, "close") && StringUtils.containsIgnoreCase(tmpState, "Incomplete")) && state_sc.equalsIgnoreCase("Closed")){
		    		state = "Closed";
		    	}
		    	if(!reparoCreation && state_sc.equalsIgnoreCase("Closed")){
		    		state = "Closed";
		    	}
		    	e.set("sysadminservice_status", state);
		    	
		    	
		    	
		    	
		    	e.set("subtype", obj.has(StateConstants.SNOW_WFINC_SUBTYPE)?obj.getString(StateConstants.SNOW_WFINC_SUBTYPE):null);
		    	String disableAutomation = obj.has(StateConstants.SNOW_WFINC_DISABLE_AUTOMATION)?obj.getString(StateConstants.SNOW_WFINC_DISABLE_AUTOMATION):null;
		    	boolean disabledAutomation = StringUtils.containsIgnoreCase(disableAutomation, "reparo");
		    	e.set("disable_automation", disabledAutomation+"");
		    	
		    	e.set("type", obj.has(StateConstants.SNOW_WFINC_TYPE)?obj.getString(StateConstants.SNOW_WFINC_TYPE):null);
		    	e.set("requester_login", obj.has(StateConstants.SNOW_WFINC_REQUESTER)?obj.getString(StateConstants.SNOW_WFINC_REQUESTER):null);
		    	e.set("assignee", getSnowStringOrDisplayValue(obj, StateConstants.SNOW_WFINC_ASSIGNEE));
		    	e.set("assigned_group", getSnowStringOrDisplayValue(obj, StateConstants.SNOW_WFINC_ASSIGNEDGROUP));
		    	e.set("resolution", getSnowStringOrDisplayValue(obj, StateConstants.SNOW_WFINC_RESOLUTION));
		    	e.set("resolution_subtype", getSnowStringOrDisplayValue(obj, StateConstants.SNOW_WFINC_RESOLUTION_SUBTYPE));
		    	e.set("wfinc_category", getSnowStringOrDisplayValue(obj, StateConstants.SNOW_WFINC_CATEGORY));
		    	e.set("l1task_number", getSnowStringOrDisplayValue(obj, StateConstants.SNOW_WFINC_L1_TASK_NUMBER));
		    	e.set("requested_due_date", getSnowStringOrDisplayValue(obj, StateConstants.SNOW_WFINC_DUEDATE));
		    	e.set("create_timestamp", getSnowStringOrDisplayValue(obj, StateConstants.SNOW_WFINC_CREATETIME));
		    	e.set("ops_original_commit_date", getSnowStringOrDisplayValue(obj, StateConstants.SNOW_WFINC_DUEDATE));	        	
		    	e.set("actual_complete_time", getSnowStringOrDisplayValue(obj, StateConstants.SNOW_WFINC_CLOSETIME));	        		        	        	
		    	e.set("sys_id", obj.has(StateConstants.SNOW_WFINC_SYSID)?obj.getString(StateConstants.SNOW_WFINC_SYSID):null);
		    	e.set("req_sys_id", obj.has(StateConstants.SNOW_WFINC_REQ_SYSID)?obj.getString(StateConstants.SNOW_WFINC_REQ_SYSID):null);
		    	e.set("sctask_sys_id", obj.has(StateConstants.SNOW_WFINC_SCTASK_SYSID)?obj.getString(StateConstants.SNOW_WFINC_SCTASK_SYSID):null);
		    	e.set("sctask_id", obj.has(StateConstants.SNOW_WFINC_SCTASKID)?obj.getString(StateConstants.SNOW_WFINC_SCTASKID):null);	      
		    	e.set("update_time", getSnowStringOrDisplayValue(obj, StateConstants.SNOW_WFINC_UPDATETIME));
		    	
		    	if(e.get("type").equalsIgnoreCase("Break-fix")){
		    		e.set("type", BuildTickets.TYPE_BREAKFIX);
		    		e.set("tickettype", BuildTickets.TYPE_BREAKFIX);
		    	}else if(e.get("type").equalsIgnoreCase("Live break-fix")){
		    		e.set("type", BuildTickets.TYPE_LIVEBREAKFIX);
		    		e.set("tickettype", BuildTickets.TYPE_LIVEBREAKFIX);
		    	}else{
		    		return false;
		    	}
		    	
		    	int cdays = (PaasContext.getIntProperty("trace.sla.days", 7));
	            
	            String commit_date = DateUtil.dayChange(e.get("create_timestamp"), cdays);
		    	
		    	if(StringUtils.isBlank(e.get("ops_original_commit_date"))){
		    		e.set("ops_original_commit_date", commit_date);
		    	}
				e.set("status", e.get("sysadminservice_status"));
				e.set("date", e.get("ops_original_commit_date"));
				e.set("completed", e.get("actual_complete_time"));
				
				String status = e.get("status");
				
				boolean resolved = StringUtils.containsIgnoreCase(status, "close");
				e.set("resolved", Boolean.toString(resolved));
				
				
				
				
	            String date = e.get("date");
	            if (!StringUtils.isBlank(date)) {
	                int pos = date.indexOf(' ');
	                if (pos > 0) {
	                    date = date.substring(0, pos);
	                }
	            }
	            e.set("date", date);
	            
	        	if ("".equals(e.get("resolution"))) {
					e.remove("resolution");
				}
	            
	            cdays = -(PaasContext.getIntProperty("trace.sla.days", 7));
	            
	            String created = DateUtil.dayChange(e.get("date"), cdays);

	            String completed = e.get("completed");
	            if (resolved && !StringUtils.isBlank(completed)) {
	                if (DateUtil.daysBetween(completed, created) > 0) {
	                    created = completed;
	                }
	            }
	            if (!StringUtils.isBlank(created)) {
	                int pos = created.indexOf(' ');
	                if (pos > 0) {
	                    created = created.substring(0, pos);
	                }
	            }
	            e.set("created", created);

	                
	            e.set("resolved", Boolean.toString(resolved));
	            e.set("outofsla", Boolean.toString(!resolved && DateUtil.daysBefore(e.get("date")) > 0));
	            e.set("filtertype", e.getService() + (resolved ? "Closed" : "Open"));
	            if (resolved) {
	                String closedate = null;
	                closedate = e.get("completed");
	                if (!StringUtils.isBlank(closedate)) {
	                    int pos = closedate.indexOf(' ');
	                    if (pos > 0) {
	                        closedate = closedate.substring(0, pos);
	                    }
	                }

	                e.set("closedate", closedate);
	                e.set("duration", Integer.toString(DateUtil.daysBetween(e.get("created"), closedate) + 1));
	            }
				
			}catch(Exception ex){
				LOG.ERROR(TraceAndSnowService.class, ex, ex.getMessage());
			}
			return true;
		}
	}
    
	
	public static class buildSctaskEntity implements Callable<Boolean> {
		private final Entity e;
		private final JSONObject obj;
		public buildSctaskEntity(Entity e, JSONObject obj) {
			this.e = e;
			this.obj = obj;
		}

		@Override
		public Boolean call() {
			try{
				String rackID = "unknown";
				String assetID = "unknown";
				String title = obj.has(StateConstants.SNOW_SCTASK_TITLE) ? obj.getString(StateConstants.SNOW_SCTASK_TITLE) : "";
				if (title.contains("[From Reparo]")) {
					Pattern pattern = Pattern.compile("RACK:([A-Z0-9:\\-]+)\\s+(ASSET[0-9]+)");
					Matcher matcher = pattern.matcher(title);

					if (matcher.find()) {
						rackID = matcher.group(1);
						assetID = matcher.group(2);
					}
				}
				e.setName(assetID);
				e.set("rackid", rackID);
				e.set("comments", obj.has(StateConstants.SNOW_SCTASK_COMMENTS)?obj.getString(StateConstants.SNOW_SCTASK_COMMENTS):null);
				e.set("work_notes", obj.has(StateConstants.SNOW_SCTASK_WORKNOTES)?obj.getString(StateConstants.SNOW_SCTASK_WORKNOTES):null);
		    	e.set("id", obj.has(StateConstants.SNOW_SCTASK_TRANSACTION_ID)?obj.getString(StateConstants.SNOW_SCTASK_TRANSACTION_ID):null);
		    	e.set("sctask_id", obj.has(StateConstants.SNOW_SCTASK_NUMBER)?obj.getString(StateConstants.SNOW_SCTASK_NUMBER):null);
				e.set("sctask_number", obj.has(StateConstants.SNOW_SCTASK_NUMBER)?obj.getString(StateConstants.SNOW_SCTASK_NUMBER):null);
				e.set("assignee", obj.has(StateConstants.SNOW_SCTASK_ASSIGNEE)?(StringUtils.isBlank(obj.getString(StateConstants.SNOW_SCTASK_ASSIGNEE))?null:obj.getString(StateConstants.SNOW_SCTASK_ASSIGNEE)):null);
				e.set("date", getSnowStringOrDisplayValue(obj, StateConstants.SNOW_SCTASK_DUEDATE));
		    	e.set("task_id", obj.has(StateConstants.SNOW_SCTASK_TRANSACTION_ID)?obj.getString(StateConstants.SNOW_SCTASK_TRANSACTION_ID):null);
		    	if(StringUtils.isBlank(e.get("id"))){
		    		e.set("id", obj.has(StateConstants.SNOW_SCTASK_NUMBER)?obj.getString(StateConstants.SNOW_SCTASK_NUMBER):null);	    	
			    	e.set("task_id", obj.has(StateConstants.SNOW_SCTASK_NUMBER)?obj.getString(StateConstants.SNOW_SCTASK_NUMBER):null);		    	
		    	}
		    	e.set("title", obj.has(StateConstants.SNOW_SCTASK_TITLE)?obj.getString(StateConstants.SNOW_SCTASK_TITLE):null);
		    	String state = obj.has(StateConstants.SNOW_SCTASK_STATUS)?obj.getString(StateConstants.SNOW_SCTASK_STATUS):null;
		    	if(StringUtils.containsIgnoreCase(state, "cancel") || StringUtils.containsIgnoreCase(state, "close") || StringUtils.containsIgnoreCase(state, "complete") || StringUtils.containsIgnoreCase(state, "resolve") || StringUtils.containsIgnoreCase(state, "skip")){
		    		state = "Closed";
		    	}else {
		    		state = "Open";
		    	}
		    	e.set("sysadminservice_status", state);
		    	
		    	e.set("subtype", obj.has(StateConstants.SNOW_SCTASK_SUBTYPE)?obj.getString(StateConstants.SNOW_SCTASK_SUBTYPE):null);
		    	e.set("category", obj.has(StateConstants.SNOW_SCTASK_CATEGORY)?obj.getString(StateConstants.SNOW_SCTASK_CATEGORY):null);
		    	e.set("type", obj.has(StateConstants.SNOW_SCTASK_TYPE)?obj.getString(StateConstants.SNOW_SCTASK_TYPE):null);
		    	e.set("requester_login", obj.has(StateConstants.SNOW_SCTASK_REQUESTER)?obj.getString(StateConstants.SNOW_SCTASK_REQUESTER):null);
		    	e.set("assignee", getSnowStringOrDisplayValue(obj, StateConstants.SNOW_SCTASK_ASSIGNEE));
		    	e.set("resolution", obj.has(StateConstants.SNOW_SCTASK_RESOLUTION)?obj.getString(StateConstants.SNOW_SCTASK_RESOLUTION):null);
		    	e.set("assigned_group", getSnowStringOrDisplayValue(obj, StateConstants.SNOW_SCTASK_ASSIGNEDGROUP));
		    	e.set("requested_due_date", getSnowStringOrDisplayValue(obj, StateConstants.SNOW_SCTASK_DUEDATE));
		    	e.set("create_timestamp", getSnowStringOrDisplayValue(obj, StateConstants.SNOW_SCTASK_CREATETIME));
		    	e.set("ops_original_commit_date", getSnowStringOrDisplayValue(obj, StateConstants.SNOW_SCTASK_DUEDATE));	        	
		    	e.set("actual_complete_time", getSnowStringOrDisplayValue(obj, StateConstants.SNOW_SCTASK_CLOSETIME));	        		        	        	
		    	e.set("sys_id", obj.has(StateConstants.SNOW_SCTASK_SYSID)?obj.getString(StateConstants.SNOW_SCTASK_SYSID):null);	
		    	e.set("active", obj.has(StateConstants.SNOW_SCTASK_ACTIVE)?obj.getString(StateConstants.SNOW_SCTASK_ACTIVE):null);	      
		    	e.set("update_time", getSnowStringOrDisplayValue(obj, StateConstants.SNOW_SCTASK_UPDATETIME));
		    	
				
			}catch(Exception ex){
				LOG.ERROR(TraceAndSnowService.class, ex, ex.getMessage());
			}
			return true;
		}
	}
	
	
	public static class buildStdReqTaskEntity implements Callable<Boolean> {
		private final Entity e;
		private final JSONObject obj;
		public buildStdReqTaskEntity(Entity e, JSONObject obj) {
			this.e = e;
			this.obj = obj;
		}

		@Override
		public Boolean call() {
			try{
				e.set("id", obj.has(StateConstants.SNOW_STDREQ_TRANSACTION_ID)?obj.getString(StateConstants.SNOW_STDREQ_TRANSACTION_ID):null);
		    	e.set("task_id", obj.has(StateConstants.SNOW_STDREQ_TRANSACTION_ID)?obj.getString(StateConstants.SNOW_STDREQ_TRANSACTION_ID):null);
		    	e.set("title", obj.has(StateConstants.SNOW_STDREQ_TITLE)?obj.getString(StateConstants.SNOW_STDREQ_TITLE):null);
		    	e.set("subtype", obj.has(StateConstants.SNOW_STDREQ_SUBTYPE)?obj.getString(StateConstants.SNOW_STDREQ_SUBTYPE):null);
		    	e.set("category", obj.has(StateConstants.SNOW_STDREQ_CATEGORY)?obj.getString(StateConstants.SNOW_STDREQ_CATEGORY):null);
		    	e.set("type", obj.has(StateConstants.SNOW_STDREQ_TYPE)?obj.getString(StateConstants.SNOW_STDREQ_TYPE):null);
		    	e.set("requester_login", obj.has(StateConstants.SNOW_STDREQ_REQUESTER)?obj.getString(StateConstants.SNOW_STDREQ_REQUESTER):null);
		    	e.set("error_message", obj.has(StateConstants.SNOW_STDREQ_ERRORMSG)?(StringUtils.isBlank(obj.getString(StateConstants.SNOW_STDREQ_ERRORMSG))?null:obj.getJSONObject(StateConstants.SNOW_STDREQ_ERRORMSG).getString(StateConstants.SNOW_WFINC_DISPLAYVALUE)):null);
		    	e.set("create_timestamp", obj.has(StateConstants.SNOW_STDREQ_CREATETIME)?obj.getString(StateConstants.SNOW_STDREQ_CREATETIME):null);
		    	
				
			}catch(Exception ex){
				LOG.ERROR(TraceAndSnowService.class, ex, ex.getMessage());
			}
			return true;
		}
	}
	
	
	public static class buildCRReqEntity implements Callable<Boolean> {
		private final Entity e;
		private final JSONObject obj;
		public buildCRReqEntity(Entity e, JSONObject obj) {
			this.e = e;
			this.obj = obj;
		}

		@Override
		public Boolean call() {
			try{
				e.set("id", obj.has(StateConstants.SNOW_SCTASK_TRANSACTION_ID)?obj.getString(StateConstants.SNOW_SCTASK_TRANSACTION_ID):null);
				e.set("number", obj.has(StateConstants.SNOW_SCTASK_NUMBER)?obj.getString(StateConstants.SNOW_SCTASK_NUMBER):null);
		    	e.set("create_timestamp", obj.has(StateConstants.SNOW_STDREQ_CREATETIME)?obj.getString(StateConstants.SNOW_STDREQ_CREATETIME):null);
			}catch(Exception ex){
				LOG.ERROR(TraceAndSnowService.class, ex, ex.getMessage());
			}
			return true;
		}
	}
	
	
	public static class buildWCStateReqEntity implements Callable<Boolean> {
		private final Entity e;
		private final JSONObject obj;
		public buildWCStateReqEntity(Entity e, JSONObject obj) {
			this.e = e;
			this.obj = obj;
		}

		@Override
		public Boolean call() {
			try{
				e.set("asset_tag", obj.has(StateConstants.SNOW_WCSTATE_ASSETTAG)?obj.getString(StateConstants.SNOW_WCSTATE_ASSETTAG):null);
				e.set("x_ebay_dc_asset_u_capacity_state", obj.has(StateConstants.SNOW_WCSTATE_STATE)?obj.getString(StateConstants.SNOW_WCSTATE_STATE):null);
		    	e.set("x_ebay_dc_asset_u_capacity_substate", obj.has(StateConstants.SNOW_WCSTATE_SUBSTATE)?obj.getString(StateConstants.SNOW_WCSTATE_SUBSTATE):null);
		    	e.set("x_ebay_dc_asset_reserved_resource", obj.has(StateConstants.SNOW_ASSET_RR)?obj.getString(StateConstants.SNOW_ASSET_RR):null);
		    	e.set("sys_updated_on", obj.has(StateConstants.SNOW_WCSTATE_DATE)?obj.getString(StateConstants.SNOW_WCSTATE_DATE):null);

			}catch(Exception ex){
				LOG.ERROR(TraceAndSnowService.class, ex, ex.getMessage());
			}
			return true;
		}
	}
	
	public static class buildCITaskEntity implements Callable<Boolean> {
		private final Entity e;
		private final JSONObject obj;
		public buildCITaskEntity(Entity e, JSONObject obj) {
			this.e = e;
			this.obj = obj;
		}

		@Override
		public Boolean call() {
			try{
				e.set("number", obj.has(StateConstants.SNOW_CI_TASK_NUMBER)?obj.getString(StateConstants.SNOW_CI_TASK_NUMBER):null);						    
			}catch(Exception ex){
				LOG.ERROR(TraceAndSnowService.class, ex, ex.getMessage());
			}
			return true;
		}
	}
	
	public static class buildCAPExeEntity implements Callable<Boolean> {
		private final Entity e;
		private final JSONObject obj;
		public buildCAPExeEntity(Entity e, JSONObject obj) {
			this.e = e;
			this.obj = obj;
		}

		@Override
		public Boolean call() {
			try{
				e.set("location", obj.has(StateConstants.SNOW_PLANNED_LOCATION)?obj.getString(StateConstants.SNOW_PLANNED_LOCATION):null);
				e.set("number", obj.has(StateConstants.SNOW_SCTASK_NUMBER)?obj.getString(StateConstants.SNOW_SCTASK_NUMBER):null);
			}catch(Exception ex){
				LOG.ERROR(TraceAndSnowService.class, ex, ex.getMessage());
			}
			return true;
		}
	}
	
	
	public static class buildL1ReqEntity implements Callable<Boolean> {
		private final Entity e;
		private final JSONObject obj;
		public buildL1ReqEntity(Entity e, JSONObject obj) {
			this.e = e;
			this.obj = obj;
		}

		@Override
		public Boolean call() {
			try{
				e.set("create_timestamp", obj.has(StateConstants.SNOW_L1TASK_CREATED)?obj.getString(StateConstants.SNOW_L1TASK_CREATED):null);
				e.set("assettag", obj.has(StateConstants.SNOW_L1TASK_ASSET_TAG)?obj.getString(StateConstants.SNOW_L1TASK_ASSET_TAG):null);
		    	e.set("assignee", obj.has(StateConstants.SNOW_L1TASK_ASSIGNEE)?obj.getString(StateConstants.SNOW_L1TASK_ASSIGNEE):null);
		    	e.set("number", obj.has(StateConstants.SNOW_L1TASK_NUMBER)?obj.getString(StateConstants.SNOW_L1TASK_NUMBER):null);
		    	e.set("status", obj.has(StateConstants.SNOW_L1TASK_STATUS)?obj.getString(StateConstants.SNOW_L1TASK_STATUS):null);
		    	e.set("pendingon", obj.has(StateConstants.SNOW_L1TASK_PENDINGON)?obj.getString(StateConstants.SNOW_L1TASK_PENDINGON):null);
		    	
			}catch(Exception ex){
				LOG.ERROR(TraceAndSnowService.class, ex, ex.getMessage());
			}
			return true;
		}
	}
	
	
	
	private void prepareHeaders(HttpRequestBase request){	
		String authkey = "Basic " + new String(Base64.encodeBase64((username + ":" + password).getBytes()));
		//String oAuthToken = "Bearer " + getOAuthToken();
        request.addHeader("content-type", "application/json; charset=UTF-8");
        request.addHeader("Accept", MediaType.APPLICATION_JSON.toString());
		request.addHeader("Authorization", authkey);		
	        
	}

	
}
