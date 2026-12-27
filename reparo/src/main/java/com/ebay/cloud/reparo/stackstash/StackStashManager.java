package com.ebay.cloud.reparo.stackstash;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.net.URL;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

import net.sf.json.JSONArray;
import net.sf.json.JSONObject;

import org.apache.commons.lang3.StringUtils;
import org.apache.http.entity.StringEntity;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.EntityBuilder;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.index.SearchIndex;
import com.ebay.cloud.reparo.monitor.MonitorDbManager;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.timer.RollingCounter;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.util.NetworkUtil.OpType;
import com.ebay.kernel.initialization.BaseInitializable;
import com.ebay.kernel.initialization.Initializable;
import com.ebay.kernel.initialization.InitializationContext;

public class StackStashManager {

	private static StackStashManager s_instance = null;
	private static Initializable s_initializable = null;

	private volatile long m_lastProfiles = 0;
	private volatile EntityResult m_profiles = null;
	private volatile HashSet<String> m_profileSet = null;

	private volatile long m_lastAuth = 0;
	private volatile String m_authToken = null;

	private static final int RETRY_SEC = PaasContext.getIntProperty("iaas.retrySec", 20);
	private static final int RETRIES = PaasContext.getIntProperty("iaas.retries", 3);
	private static ESAPIClient es=new ESAPIClient();

	private static final class Timers {   
		public static final RollingTimer
		API = RollingTimer.getTimer("IAAS.Requests", "All IAAS requests");
	}

	private static final class Counters {
		public static final RollingCounter
		FAILURE = RollingCounter.getCounter("IAAS.Failures", "Failed IAAS calls", false);
	}

	public static StackStashManager getInstance() {
		if (s_instance == null) {
			getInitializable();
		}
		if (s_instance == null) {
			LOG.FATAL(StackStashManager.class, Thread.currentThread().getStackTrace(),
					"Iaas manager is not initialized!");
		}
		return s_instance;
	}

	// Used with unit tests only!
	public static void setInstance(StackStashManager stackStashManager) {
		s_instance = stackStashManager;
	}

	public static synchronized Initializable getInitializable() {
		if (s_initializable == null) {
			s_initializable = new BaseInitializable() {
				protected void initialize(final InitializationContext context) {
					s_instance = new StackStashManager();
				}
				protected void shutdown(final InitializationContext context) {
					s_initializable = null;
				}
			};
			return s_initializable;
		}
		return s_initializable;
	}

	public StackStashManager() {
		LOG.INFO(this, "StackStashManager initialized.");
	}

	public List<StackStashIndexRecord> getRecords() {
		List<StackStashIndexRecord> records = new ArrayList<StackStashIndexRecord>();

		MonitorDbManager mdmgr = new MonitorDbManager();
		try {
			Map<String, Entity> diagnosticMap = mdmgr.getAzLevelDiagnostics();
			Iterator iter = diagnosticMap.entrySet().iterator();
			while (iter.hasNext()) {
				Map.Entry pair = (Map.Entry)iter.next();
				Entity sourceObj = (Entity)pair.getValue();
				String uuid = sourceObj.getName();//indexobj.getString("_id");
				String ip = sourceObj.contains("ip_address")?sourceObj.get("ip_address"):null;
				String hv = sourceObj.contains("hv")?sourceObj.get("hv"):(sourceObj.contains("node")?sourceObj.get("node"):null);
				String reason = sourceObj.contains("fault_reason")?sourceObj.get("fault_reason"):null;
				String vpc = sourceObj.contains("cos")?sourceObj.get("cos"):null;
				String last_failure = sourceObj.contains("failure_date")?sourceObj.get("failure_date"):null;
				List<String> reasonCodes = PaasContext.getListProperty("unreachable.c3vm.reaons");
				if("dev".equalsIgnoreCase(vpc) && !StringUtils.isBlank(reason) && reasonCodes.contains(reason)){
					StackStashIndexRecord record = new StackStashIndexRecord(uuid, ip, hv, reason, last_failure);
					records.add(record);
					LOG.INFO(this, record.toString());
				}
			}
		} catch (Exception e) {
			LOG.ERROR(this, "Failed fetching records from StackStash/ElasticSearch: "+e.getMessage());
			records = null;
		}
		return records;
	}

	public List<StackStashIndexRecord> getRecords_old(){
		List<StackStashIndexRecord> records = new ArrayList<StackStashIndexRecord>();

		try{
			String url = PaasContext.getProperty("stackstash.uri","http://stackstash.stratus.slc.ebay.com/unreachable/_search?size=50000");
			String request = buidlRequest();
			StringEntity httpEntity = null;
			if (request != null){          
				httpEntity = new StringEntity(request.toString(), "UTF-8");        
				httpEntity.setContentType("application/json");
			}
			String netResponse = NetworkUtil.call(new URL(url) , httpEntity, OpType.GET, 
					null, null, null, null,null, 10000).getBody();
			if(!StringUtils.isBlank(netResponse)){
				JSONObject temp = JSONObject.fromObject(netResponse);
				int mishits = 0;
				if(temp.containsKey("hits")){
					JSONObject hitsobj= temp.getJSONObject("hits");
					if(hitsobj.containsKey("hits")){
						JSONArray hitsArray = hitsobj.getJSONArray("hits");
						LOG.INFO(this, "Number of hits: "+hitsArray.size());
						for(int i=0;i< hitsArray.size();i++){
							try{

								JSONObject indexobj = hitsArray.getJSONObject(i);
								if(indexobj.containsKey("_source")){
									JSONObject sourceObj = indexobj.getJSONObject("_source");
									if(sourceObj!=null){
										//LOG.INFO(this, "VM uuid: "+indexobj.getString("_id")+" "+"_index: "+indexobj.getString("_index")+" "+"_type: "+indexobj.getString("_type")+" "+"Hypervisor: "+sourceObj.getString("node")+" "+"Hypervisor: "+sourceObj.getString("node")+" Ping failures"+sourceObj.getJSONArray("ping_failures").toString());
										String uuid = sourceObj.containsKey("uuid")?sourceObj.getString("uuid"):null;//indexobj.getString("_id");
										String ip = sourceObj.containsKey("ip_address")?sourceObj.getString("ip_address"):null;
										String hv = sourceObj.containsKey("hv")?sourceObj.getString("hv"):(sourceObj.containsKey("node")?sourceObj.getString("node"):"N/A");
										String reason = sourceObj.containsKey("reason")?sourceObj.getString("reason"):"N/A";
										String vpc = sourceObj.getString("vpc");
										String last_failure = sourceObj.containsKey("last_failure")?sourceObj.getString("last_failure"):null;
										List<String> reasonCodes = PaasContext.getListProperty("unreachable.c3vm.reaons");
										if("dev".equalsIgnoreCase(vpc) && !StringUtils.isBlank(reason) && reasonCodes.contains(reason)){
											StackStashIndexRecord record = new StackStashIndexRecord(uuid, ip, hv, reason, last_failure);
											records.add(record);
											LOG.INFO(this, record.toString());
										}
									}

								}

							} catch(Exception e){
								LOG.ERROR(this, "Mishit: "+e.getMessage()+" "+hitsArray.get(i).toString());
								mishits++;
							}
						}
					}
				}
				LOG.INFO(this, "Number of mishits: "+mishits);
			} else {
				LOG.ERROR(this, "No Response: "	);
			}
			LOG.INFO(this, "Number of Elastic Search records: "+records.size());
		} catch(Exception e){
			LOG.ERROR(this, "Failed fetching records from StackStash/ElasticSearch: "+e.getMessage());
			records = null;
		}

		return records;
	}

	private String buidlRequest() {
		return "{\"query\": {\"filtered\": {\"query\": {\"bool\": {\"should\": [{\"query_string\": {\"query\":\"*\"}}]}},\"filter\": {\"bool\": {\"must\": [{\"fquery\": {\"query\": {\"query_string\": " +
				"{\"query\": \"power_state:(1)\"}}, \"_cache\": true}}],\"must_not\": [{\"terms\": {\"vpc\": [\"GSIVPC\"]}},{\"terms\": {\"vpc\": [\"gsivpc\"]}},{\"terms\": {\"reason\": [\"ok\"]}}]}}}}}";
	}

	public class StackStashIndexRecord{
		public String uuid;
		public String ip;
		public String hypervisor;
		public String reason;
		public String az;
		private String lastfailuredate;

		public StackStashIndexRecord(String uuid, String ip, String hypervisor, String reason, String lastfailuredate){
			this.uuid = uuid;
			this.ip = ip;
			this.hypervisor = hypervisor;
			this.reason = reason;
			this.lastfailuredate = lastfailuredate;
		}

		public String getLastfailuredate() {
			return lastfailuredate;
		}

		public void setLastfailuredate(String lastfailuredate) {
			this.lastfailuredate = lastfailuredate;
		}

		public String getAz() {
			return az;
		}

		public void setAz(String az) {
			this.az = az;
		}

		public String getUuid() {
			return uuid;
		}

		public void setUuid(String uuid) {
			this.uuid = uuid;
		}

		public String getIp() {
			return ip;
		}

		public void setIp(String ip) {
			this.ip = ip;
		}

		public String getHypervisor() {
			return hypervisor;
		}

		public void setHypervisor(String hypervisor) {
			this.hypervisor = hypervisor;
		}

		public String getReason() {
			return reason;
		}

		public void setReason(String reason) {
			this.reason = reason;
		}

		public String toString(){
			return this.uuid+" "+this.ip+" "+this.hypervisor +" "+this.reason;
		}
	}

	public void writeToFile() {
		try {
			String url = PaasContext.getProperty("stackstash.uri","http://stackstash.stratus.slc.ebay.com/unreachable/_search?size=50000");
			String request = buidlRequest();
			StringEntity httpEntity = null;
			if (request != null){          
				httpEntity = new StringEntity(request.toString(), "UTF-8");        
				httpEntity.setContentType("application/json");
			}
			String netResponse = NetworkUtil.call(new URL(url) , httpEntity, OpType.GET, 
					null, null, null, null,null, 10000).getBody();
			File dir = new File(System.getProperty("catalina.base"), "indexes");
			String m_path = dir.toString();
			String filename = m_path+"/unpingablevm.json";
			FileWriter fileWriter = null;
			try {
				File newTextFile = new File(filename);
				fileWriter = new FileWriter(newTextFile);
				fileWriter.write(netResponse);
				fileWriter.close();
			} catch (IOException ex) {
				LOG.ERROR(this, "failed to write response to the file");
			} finally {
				try {
					fileWriter.close();
				} catch (IOException ex) {
					LOG.ERROR(this, "error occured in finally block");
				}
			}
		} catch (Exception e) {
			//do nothing
		}
	}

	public boolean isNovaHypervisor(String fqdn) throws Exception{
		//nova hypervisor is indexed in hypervisor index in stackstash
		String query="{\"size\":1,\"query\":{\"query_string\":{\"query\": \"_id:\\\""+fqdn+"\\\"\"}}}";
		JSONArray records=es.getSearchResultArray("hypervisor", query);
		return (records.size()>0);	
	}

	public Entity getNovaInstanceByFqdn(String fqdn) throws Exception{
		String uuid=null;
		EntityResult sresult = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(), fqdn, 5, false);
		if (sresult != null && sresult.getResult() != null) {
			for (Entity s : sresult.getResult()) {
				if (IndexManager.VM.equals(s.getType())) {
					uuid = s.contains("uuid")? s.get("uuid"): null;
				}
			}
		}
		return getNovaInstanceByUUID(uuid);
	}
	
	public Entity getNovaInstanceByUUID(String uuid) throws Exception{
		if (uuid ==null){
			return null;
		}
		String query="{\"size\":1,\"query\":{\"query_string\":{\"query\": \"uuid:\\\""+uuid+"\\\"\"}}}";
		EntityResult result=this.getNovaInstancesByQuery(query);
		if (result.getTotalNum()>0){
			return result.getFirst();
		}
		return null;
	}
	

	public EntityResult getNovaInstancesByHv(String hvFqdn) throws Exception{
		if (hvFqdn==null){
			return null;
		}
		String query="{\"size\":100,\"query\":{\"query_string\":{\"query\": \"hv:\\\""+hvFqdn+"\\\"\"}}}";
		return this.getNovaInstancesByQuery(query);
	}
	
	
	public EntityResult getNovaHvByAz(int size,String az) throws Exception{
		if (az==null){
			return null;
		}
		String query="{\"_source\":[\"host_ip\",\"hypervisor_hostname\",\"num_instances\",\"az\"],\"size\":"+size+",\"query\":{\"query_string\":{\"query\": \"az:\\\""+az+"\\\"\"}}}";
		return this.getNovaHvByQuery(query);
	}
	
	

	private EntityResult getNovaHvByQuery(String query) throws Exception{
		EntityResult result=new EntityResult();
		String[] keys=new String[]{"host_ip","hypervisor_hostname","num_instances","az"};
		String idField="hypervisor_hostname";
		JSONArray records=es.getSearchResultArray("hypervisor", query);
		if (records !=null && records.size()>0){
			for (int i=0;i<records.size();i++){
				JSONObject o=es.getSourceObject(records.getJSONObject(i));
				Entity hv=EntityBuilder.buildFromJSONObject("StatckStashHypervisor", o, keys, idField);
				result.appendResult(hv);
			} 
		}
		return result;
	}
	

	private EntityResult getNovaInstancesByQuery(String query) throws Exception{
		EntityResult result=new EntityResult();
		try{
			JSONArray records=es.getSearchResultArray("instance", query);
			String[] keys={"fqdn","uuid","az","vpc","hv","ips","project_name","hostname"};
			if (records !=null && records.size()>0){
				for (int i=0;i<records.size();i++){
					String vmCreatorId=null;
					String projectCreatorId=null;
					String az=null;
					String fqdn=null;
					String hostname=null;
					String vpc=null;
					JSONObject o=es.getSourceObject(records.getJSONObject(i));
					Entity vm=EntityBuilder.buildFromJSONObject("vm", o, keys, "hostname");
					if (vm!=null){
						az=vm.get("az");
						fqdn=vm.get("fqdn");
						hostname=vm.get("hostname");
						vpc=vm.get("vpc");
						if (fqdn==null || fqdn.trim().length()<=0){
							if (hostname!=null && az!=null && vpc !=null){
								//construct it from host name, todo validate the logic
								fqdn=hostname+"."+az+"."+vpc+".ebayc3.com";
								vm.set("fqdn", fqdn);
							}else{
								continue;
							}
						}
						vmCreatorId=o.getString("instance_user_id");
						projectCreatorId=(o.get("project_creator")!=null)?o.getString("project_creator"):null;
						vm.set("region", ((az!=null && az.length()>=3)?az.substring(0,3):az));


						//get creator and project member information
						if (o.get("project_member_ids")!=null && o.get("project_member_names") !=null){
							StringBuffer cc=new StringBuffer();
							//ids and names has the same length
							JSONArray ccIds=o.getJSONArray("project_member_ids");
							JSONArray ccNames=o.getJSONArray("project_member_names");

							if (ccIds !=null){
								for (int j=0;j<ccIds.size();j++){
									StringBuffer aEmail=new StringBuffer();
									aEmail.append(ccNames.getString(j)).append(PaasContext.getProperty("ctx.mail.signature"));
									if (ccIds.getString(j).equals(projectCreatorId)){
										//it is creator email
										vm.set("project_owner", ccNames.getString(j));	
									}
									if (ccIds.getString(j).equals(vmCreatorId)){
										//it is creator email
										vm.set(StateConstants.TENATNS_EMAILS_TO, aEmail.toString());	
									}else{
										//other project members email
										if (cc.length()>0){
											cc.append(",");
										}
										cc.append(aEmail);
									}
								}
								if (cc.length()>0){
									vm.set(StateConstants.TENATNS_EMAILS_CC, cc.toString());
								}
							}
						}
						result.appendResult(vm);
					}
				}
			}
		}
		catch(Exception e){
			LOG.ERROR(this, e, "Wrong reading from stackstash ES");
		}
		return result;
	}

	//ES filter is case sensitive AND/OR
	public EntityResult getVDAGenericPoolVMByAssetId(String assetid) throws Exception{
		//LOG.INFO(this, "assetid:"+assetid==null?"null":assetid);
		String query="{\"size\":100,\"query\":{\"query_string\":{\"query\": \"asset_id:\\\""+assetid+"\\\" AND function_architecture:(\\\"generic\\\",\\\"Generic\\\") " +
				"AND function_resourceowner:(\\\"_paas_cms\\\", \\\"esadmin\\\")  AND  (project_vpc:\\\"MPT-PROD\\\" OR ns_az:\\\"\\\") AND " +
				"deleted_yn:\\\"N\\\" AND ns_type:\\\"vm\\\"\"}}}";
		//LOG.INFO(this, "query:"+query);
		return getVDANodeSever(query);
	}

	public EntityResult getVDANonStandardPoolVMByAssetId(String assetid) throws Exception{
		//LOG.INFO(this, "assetid:"+assetid==null?"null":assetid);
		String query="{\"size\":100,\"query\":{\"query_string\":{\"query\": \"asset_id:\\\""+assetid+"\\\" AND NOT (function_architecture:\\\"\\\" "
				+ "OR function_architecture:\\\"generic\\\" OR function_architecture:\\\"v3\\\" OR function_architecture:\\\"V3\\\" "
				+ "OR function_architecture:\\\"r1\\\") AND deleted_yn:\\\"N\\\" AND ns_type:\\\"vm\\\"\"}}}";
		//LOG.INFO(this, "query:"+query);
		return getVDANodeSever(query);
	}

	public EntityResult getVDAGenericPoolBMByAssetId(String assetid) throws Exception{
		//LOG.INFO(this, "assetid:"+assetid==null?"null":assetid);
		String query="{\"size\":1,\"query\":{\"query_string\":{\"query\": \"asset_id:\\\""+assetid+"\\\" AND function_architecture:(\\\"generic\\\",\\\"Generic\\\") " +
				"AND function_resourceowner:(\\\"_paas_cms\\\", \\\"esadmin\\\")  AND  (project_vpc:\\\"MPT-PROD\\\" OR ns_az:\\\"\\\") AND " +
				"deleted_yn:\\\"N\\\" AND provision_type:\\\"bm\\\"\"}}}";
		//LOG.INFO(this, "query:"+query);
		return getVDANodeSever(query);
	}

	public EntityResult getVDANonStandardPoolBMByAssetId(String assetid) throws Exception{
		//LOG.INFO(this, "assetid:"+assetid==null?"null":assetid);
		String query="{\"size\":1,\"query\":{\"query_string\":{\"query\": \"asset_id:\\\""+assetid+"\\\" AND NOT (function_architecture:\\\"\\\" "
				+ "OR function_architecture:\\\"generic\\\" OR function_architecture:\\\"v3\\\" OR function_architecture:\\\"V3\\\" "
				+ "OR function_architecture:\\\"r1\\\") AND deleted_yn:\\\"N\\\" AND provision_type:\\\"bm\\\"\"}}}";
		//LOG.INFO(this, "query:"+query);
		return getVDANodeSever(query);
	}

	public EntityResult getVDAGenericPoolVMByFunctionName(
			String functionName) throws Exception{
		String query="{\"size\":1000,\"query\":{\"query_string\":{\"query\": \"function_name:\\\""+functionName+"\\\" AND function_architecture:\\\"generic\\\" AND deleted_yn:\\\"N\\\" AND ns_type:\\\"vm\\\"\"}}}";
		//LOG.INFO(this, "query:"+query);
		return getVDANodeSever(query);
	}


	public Entity getVDAGenericPoolVMByFqdn(String fqdn) throws Exception{
		String query="{\"size\":1,\"query\":{\"query_string\":{\"query\": \"ns_fqdn:\\\""+fqdn+"\\\" AND function_architecture:\\\"generic\\\" AND deleted_yn:\\\"N\\\" AND ns_type:\\\"vm\\\"\"}}}";
		return getVDANodeSever(query).getFirst();
	}

	public Entity getVDANodeServerByFqdn(String fqdn) throws Exception{
		String query="{\"size\":1,\"query\":{\"query_string\":{\"query\": \"ns_fqdn:\\\""+fqdn+"\\\" AND deleted_yn:\\\"N\\\"\"}}}";
		return getVDANodeSever(query).getFirst();
	}
	
	public EntityResult getVDANodeServerByUUIDs(String[] uuids) throws Exception{
		if (uuids!=null && uuids.length>0){
			String uuidFilter=buildESStringFilter(uuids);
			String query="{\"size\":"+uuids.length+",\"query\":{\"query_string\":{\"query\": \"ns_uuid:("+uuidFilter+") AND deleted_yn:\\\"N\\\"\"}}}";
			return getVDANodeSever(query);
		}
		return null;
	}
	
	private String buildESStringFilter(String[] uuids) {
		StringBuffer f=new StringBuffer();
		int i=0;
		for (String uuid: uuids){
			f.append("\\\"").append(uuid).append("\\\"");
			i++;
			if (i+1<uuids.length){
				f.append(",");
			}
		}
		return f.toString();
	}

	private EntityResult getVDANodeSever(String query) throws Exception{
		EntityResult result=new EntityResult();
		String[] keys=new String[]{"asset_id","ns_fqdn","ns_ip","ns_az","ns_uuid","project_vpc","function_contact_id","function_team_dl","dc",
				"function_name","function_nugget","rr_label","env_managedby","hv_fqdn","hv_ip",
				"appservice_name","env_name","ns_computerequester","ns_computerequester_email","account_dl",
				"account_dedicatedteam_dl","function_architecture","techrefresh_year","techrefresh_month",
				"techrefresh_month_int","techrefresh_bucket","techrefresh_bucket_score","techrefresh_sub_bucket","is_dba","project_name","ns_owner"};
		String idField="ns_fqdn";
		JSONArray records=es.getSearchResultArray("virtual_data_analysis_alias", query);
		if (records !=null && records.size()>0){
			for (int i=0;i<records.size();i++){
				JSONObject o=es.getSourceObject(records.getJSONObject(i));
				Entity vm=EntityBuilder.buildFromJSONObject("StatckStashVDANodeServer", o, keys, idField);
				result.appendResult(vm);
			} 
		}
		return result;
	}
	
	private EntityResult getVDANodeSeverV2(String query) throws Exception{
		EntityResult result=new EntityResult();
		String[] keys=new String[]{"asset_id","ns_fqdn","ns_ip","ns_az","ns_uuid","project_vpc","function_contact_id","function_team_dl","datacenter",
				"function_name","function_nugget","rack_id","rr_label","env_managedby","ns_esxserver_label","ns_esxserver_name",
				"env_name","ns_computeRequester","ns_computeRequester_email","account_dl",
				"dedicatedteam_dl","function_architecture","tech_refresh_year","tech_refresh_month",
				"bucket_score","is_dba","project_name","ns_owner"};
		String idField="ns_fqdn";
		JSONArray records=es.getV2SearchResultArray("virtual_data_analysis_alias", query);
		if (records !=null && records.size()>0){
			for (int i=0;i<records.size();i++){
				JSONObject o=es.getSourceObject(records.getJSONObject(i));
				Entity vm=EntityBuilder.buildFromJSONObject("CeilometerV2VDANodeServer", o, keys, idField);
				result.appendResult(vm);
			} 
		}
		return result;
	}
	
	public Entity getVDANodeServerByFqdnV2(String fqdn) throws Exception{
		String query="{\"size\":1,\"query\":{\"query_string\":{\"query\": \"ns_fqdn:" +fqdn+ "\"}}}";
		return getVDANodeSeverV2(query).getFirst();
	}
	
	private EntityResult getDBANode(String query) throws Exception{
		EntityResult result=new EntityResult();
		String[] keys=new String[]{"ns_name","ns_fqdn","ns_db_type","cluster_name"};
		String idField="ns_fqdn";
		JSONArray records=es.getSearchResultArray("dbanode_analysis_alias", query);
		if (records !=null && records.size()>0){
			for (int i=0;i<records.size();i++){
				JSONObject o=es.getSourceObject(records.getJSONObject(i));
				Entity vm=EntityBuilder.buildFromJSONObject("StatckStashDBANode", o, keys, idField);
				result.appendResult(vm);
			} 
		}
		return result;
	}
	
	private EntityResult getFunctionAnalysis(String query) throws Exception {
		EntityResult result=new EntityResult();
		String[] keys=new String[]{"ns_name","ns_fqdn","pool_percentage","hv_yn","function_app_id","function_architecture","map_key"};
		String idField="map_key";
		JSONArray records=es.getSearchResultArray("function_analysis_alias", query);
		if (records !=null && records.size()>0){
			for (int i=0;i<records.size();i++){
				JSONObject o=es.getSourceObject(records.getJSONObject(i));
				Entity vm=EntityBuilder.buildFromJSONObject("StatckStashFunctionAnalysis", o, keys, idField);
				result.appendResult(vm);
			} 
		}
		return result;
	}
	
	
	private EntityResult getAssetAnalysis(String query) throws Exception{
		EntityResult result=new EntityResult();
		String[] keys=new String[]{"rack_id","techrefresh_bucket","techrefresh_year","techrefresh_month","techrefresh_month_int"};
		String idField="rack_id";
		JSONArray records=es.getSearchResultArray("asset_analysis_alias", query);
		if (records !=null && records.size()>0){
			for (int i=0;i<records.size();i++){
				JSONObject o=es.getSourceObject(records.getJSONObject(i));
				Entity rack=EntityBuilder.buildFromJSONObject("StatckStashAssetAnalysisRack", o, keys, idField);
				result.appendResult(rack);
			}
		}
		return result;
	}

	public EntityResult getVDAV3PoolVMByAssetId(String assetid) throws Exception{
		String query="{\"size\":100,\"query\":{\"query_string\":{\"query\": \"asset_id:\\\""+assetid+"\\\" AND deleted_yn:\\\"N\\\" AND ns_type:\\\"vm\\\" AND function_architecture:(\\\"v3\\\",\\\"V3\\\",\\\"ebox\\\") AND (project_vpc:\\\"MPT-PROD\\\" OR ns_az:\\\"\\\")\"}}}";
		return getVDANodeSever(query);
	}

	public Entity getVDAStandaloneVMByFQDN(String fqdn) throws Exception{
		String query="{\"size\":1,\"query\":{\"query_string\":{\"query\": \"ns_fqdn:\\\""+fqdn+"\\\" AND deleted_yn:\\\"N\\\" AND ns_type:\\\"vm\\\" AND function_architecture:\\\"\\\" AND (ns_az:\\\"\\\" OR project_vpc:\\\"MPT-PROD\\\") AND (NOT function_name:c3* ) AND (NOT env_label:c3*)  AND (NOT env_label:\\\"C3Build\\\")  AND (NOT env_label:\\\"C3_Staging\\\")  AND (NOT env_label:\\\"openstack-infrastructure\\\" ) AND (NOT env_label:\\\"phx-os-1\\\")  AND (NOT env_label:\\\"lvs-os-1\\\")  AND (NOT env_label:\\\"slc-os-1\\\") AND (NOT env_label:stratus*)  AND (NOT env_label:\\\"lvs-os-1\\\")  AND (NOT env_label:\\\"slc-os-1\\\") AND (NOT env_label:\\\"Stratus-Prod\\\") AND (NOT env_label:reparo*)  AND (NOT env_label:\\\"lvs-os-1\\\")  AND (NOT env_label:\\\"slc-os-1\\\") AND (NOT env_label:\\\"ceilometer\\\")  AND (NOT env_label:\\\"C3ControlPlaneModelingTest\\\")  AND (NOT env_label:\\\"CLCM-Test-Compute\\\") AND (NOT env_label:\\\"Stratus\\\")  AND (NOT env_label:\\\"Stratus-Cassini\\\")  AND (NOT env_label:\\\"Stratus-Prod-Test\\\")  AND (NOT env_label:\\\"Stratus-Production-ESX-Servers\\\")  AND (NOT ns_oscomputeprofile:\\\"infra-hv\\\") AND (NOT env_label:\\\"CAL\\\")  AND (NOT env_label:cal-*)  AND (NOT ns_oscomputeprofile:cal-*) AND (NOT ns_oscomputeprofile:*-cal)\"}}}";
		return getVDANodeSever(query).getFirst();
	}

	public EntityResult getVDAStandAloneVMByAssetId(String assetid) throws Exception {
		//LOG.INFO(this, "assetid:"+assetid==null?"null":assetid);
		String query="{\"size\":100,\"query\":{\"query_string\":{\"query\": \"asset_id:\\\""+assetid+"\\\" AND deleted_yn:\\\"N\\\" AND ns_type:\\\"vm\\\" AND function_architecture:\\\"\\\" AND (ns_az:\\\"\\\" OR project_vpc:\\\"MPT-PROD\\\") AND (NOT function_name:c3* ) AND (NOT env_label:c3*)  AND (NOT env_label:\\\"C3Build\\\")  AND (NOT env_label:\\\"C3_Staging\\\")  AND (NOT env_label:\\\"openstack-infrastructure\\\" ) AND (NOT env_label:\\\"phx-os-1\\\")  AND (NOT env_label:\\\"lvs-os-1\\\")  AND (NOT env_label:\\\"slc-os-1\\\") AND (NOT env_label:stratus*)  AND (NOT env_label:\\\"lvs-os-1\\\")  AND (NOT env_label:\\\"slc-os-1\\\") AND (NOT env_label:\\\"Stratus-Prod\\\") AND (NOT env_label:reparo*)  AND (NOT env_label:\\\"lvs-os-1\\\")  AND (NOT env_label:\\\"slc-os-1\\\") AND (NOT env_label:\\\"ceilometer\\\")  AND (NOT env_label:\\\"C3ControlPlaneModelingTest\\\")  AND (NOT env_label:\\\"CLCM-Test-Compute\\\") AND (NOT env_label:\\\"Stratus\\\")  AND (NOT env_label:\\\"Stratus-Cassini\\\")  AND (NOT env_label:\\\"Stratus-Prod-Test\\\")  AND (NOT env_label:\\\"Stratus-Production-ESX-Servers\\\")  AND (NOT ns_oscomputeprofile:\\\"infra-hv\\\") AND (NOT env_label:\\\"CAL\\\")  AND (NOT env_label:cal-*)  AND (NOT ns_oscomputeprofile:cal-*) AND (NOT ns_oscomputeprofile:*-cal)\"}}}";
		//LOG.INFO(this, "query:"+query);
		return getVDANodeSever(query);
	}
	public EntityResult getVDAStandAloneBMByAssetId(String assetid) throws Exception {
		//LOG.INFO(this, "assetid:"+assetid==null?"null":assetid);
		String query="{\"size\":1,\"query\":{\"query_string\":{\"query\": \"asset_id:\\\""+assetid+"\\\" AND deleted_yn:\\\"N\\\" AND provision_type:\\\"bm\\\" AND function_architecture:\\\"\\\" AND (ns_az:\\\"\\\" OR project_vpc:\\\"MPT-PROD\\\") AND (NOT function_name:c3* ) AND (NOT env_label:c3*)  AND (NOT env_label:\\\"C3Build\\\")  AND (NOT env_label:\\\"C3_Staging\\\")  AND (NOT env_label:\\\"openstack-infrastructure\\\" ) AND (NOT env_label:\\\"phx-os-1\\\")  AND (NOT env_label:\\\"lvs-os-1\\\")  AND (NOT env_label:\\\"slc-os-1\\\") AND (NOT env_label:stratus*)  AND (NOT env_label:\\\"lvs-os-1\\\")  AND (NOT env_label:\\\"slc-os-1\\\") AND (NOT env_label:\\\"Stratus-Prod\\\") AND (NOT env_label:reparo*)  AND (NOT env_label:\\\"lvs-os-1\\\")  AND (NOT env_label:\\\"slc-os-1\\\") AND (NOT env_label:\\\"ceilometer\\\")  AND (NOT env_label:\\\"C3ControlPlaneModelingTest\\\")  AND (NOT env_label:\\\"CLCM-Test-Compute\\\") AND (NOT env_label:\\\"Stratus\\\")  AND (NOT env_label:\\\"Stratus-Cassini\\\")  AND (NOT env_label:\\\"Stratus-Prod-Test\\\")  AND (NOT env_label:\\\"Stratus-Production-ESX-Servers\\\")  AND (NOT ns_oscomputeprofile:\\\"infra-hv\\\") AND (NOT env_label:\\\"CAL\\\")  AND (NOT env_label:cal-*)  AND (NOT ns_oscomputeprofile:cal-*) AND (NOT ns_oscomputeprofile:*-cal)\"}}}";
		//LOG.INFO(this, "query:"+query);
		return getVDANodeSever(query);
	}

	public Entity getVDAC3OverlayStandaloneVMByFQDN(String fqdn) throws Exception{
		String query="{\"size\":1,\"query\":{\"query_string\":{\"query\": \"ns_fqdn:\\\""+fqdn+"\\\" AND techrefresh_bucket_score:(305 OR 613)\"}}}";
		return getVDANodeSever(query).getFirst();	
	}

	public EntityResult getVDAC3OverlayStandaloneVMByAssetId(String assetid) throws Exception {
		String query="{\"size\":100,\"query\":{\"query_string\":{\"query\": \"asset_id:\\\""+assetid+"\\\" AND techrefresh_bucket_score:(305 OR 613)\"}}}";
		return getVDANodeSever(query);
	}
	
	public EntityResult getVDAC3OverlayStandaloneVMV2() throws Exception{
		String query="{\"size\":1000,\"query\":{\"query_string\":{\"query\": \"tech_refresh_month:" +PaasContext.getProperty("techrefresh.vm.schedule.month")+ " AND tech_refresh_year:2020 AND bucket_score:(304 OR 305 OR 613)\"}}}";
		return getVDANodeSeverV2(query);	
	}
	
	public EntityResult getVDAC3OverlayNovaMigrateVMByAssetId(String assetid) throws Exception {
		String query="{\"size\":100,\"query\":{\"query_string\":{\"query\": \"asset_id:\\\""+assetid+"\\\" AND techrefresh_bucket_score:304\"}}}";
		return getVDANodeSever(query);
	}
	
	public Entity getVDAC3OverlayNovaDeleteVMByFQDN(String fqdn,String sRegionExit) throws Exception{
		String sRegionExitLowerCase=sRegionExit.toLowerCase();
		String query="{\"size\":1,\"query\":{\"query_string\":{\"query\": \"ns_fqdn:\\\""+fqdn+"\\\" AND dc:(\\\""+sRegionExit+"\\\" OR \\\""+sRegionExitLowerCase+"\\\") AND techrefresh_bucket_score:304\" }}}";
		return getVDANodeSever(query).getFirst();	
	}
	
	public EntityResult getVDAC3OverlayNovaDeleteVMByAssetId(String assetid,String sRegionExit) throws Exception {
		String sRegionExitLowerCase=sRegionExit.toLowerCase();
		String query="{\"size\":100,\"query\":{\"query_string\":{\"query\": \"asset_id:\\\""+assetid+"\\\" AND dc:(\\\""+sRegionExit+"\\\" OR \\\""+sRegionExitLowerCase+"\\\") AND techrefresh_bucket_score:304\"}}}";
		return getVDANodeSever(query);
	}
	
	
	public Entity getAssetAnalysisRackById(String rackId) throws Exception {
		if(rackId==null){
			return null;
		}
		String query="{\"size\":1,\"query\":{\"query_string\":{\"query\": \"rack_id:\\\""+rackId+"\\\"\"}}}";
		return getAssetAnalysis(query).getFirst();
	}
	
	public Entity getAssetAnalysisAssetById(String assetId) throws Exception {
		if(assetId==null){
			return null;
		}
		String query="{\"size\":1,\"query\":{\"query_string\":{\"query\": \"asset_id:\\\""+assetId+"\\\"\"}}}";
		return getAssetAnalysis(query).getFirst();
	}

	public EntityResult getVDAVMByHvFqdn(String hvFqdn) throws Exception {
		//do not include hypervisor 
		String query="{\"size\":100,\"query\":{\"query_string\":{\"query\": \"(NOT ns_fqdn:\\\""+hvFqdn+"\\\") AND hv_fqdn:\\\""+hvFqdn+"\\\" AND deleted_yn:\\\"N\\\" \"}}}";
		return getVDANodeSever(query);
	}

	public EntityResult getDBCluserByFqdns(List<String> fqdns) throws Exception {
		if (fqdns!=null && fqdns.size()>0){
			String[] fArr=new String[fqdns.size()];
			String fFilter=buildESStringFilter(fqdns.toArray(fArr));
			String query="{\"size\":"+fArr.length+",\"query\":{\"query_string\":{\"query\": \"ns_fqdn:("+fFilter+") \"}}}";
			return getDBANode(query);
		}
		return null;
	}

	public EntityResult getHvFunctionInfoByFqdn(String hvFqdn) throws Exception {
		if (hvFqdn!=null){
			String query="{\"size\":100,\"query\":{\"query_string\":{\"query\": \"ns_fqdn:\\\""+hvFqdn+"\\\" AND hv_yn:\\\"Y\\\" \"}}}";
			return getFunctionAnalysis(query);
		}
		return null;
	}
}
