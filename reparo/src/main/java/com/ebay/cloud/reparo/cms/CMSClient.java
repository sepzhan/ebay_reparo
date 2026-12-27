package com.ebay.cloud.reparo.cms;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

import org.apache.commons.lang.StringUtils;
import org.apache.http.HttpHost;
import org.apache.http.HttpResponse;
import org.apache.http.client.methods.HttpPost;
import org.apache.http.conn.params.ConnRoutePNames;
import org.apache.http.entity.StringEntity;
import org.codehaus.jettison.json.JSONObject;
import org.springframework.http.MediaType;

import com.ebay.cloud.cms.typsafe.entity.CMSQuery;
import com.ebay.cloud.cms.typsafe.entity.CMSQueryResult;
import com.ebay.cloud.cms.typsafe.entity.GenericCMSEntity;
import com.ebay.cloud.cms.typsafe.entity.ICMSEntity;
import com.ebay.cloud.cms.typsafe.metadata.model.MetaClass;
import com.ebay.cloud.cms.typsafe.metadata.model.MetaRelationship;
import com.ebay.cloud.cms.typsafe.restful.Constants;
import com.ebay.cloud.cms.typsafe.service.CMSClientConfig;
import com.ebay.cloud.cms.typsafe.service.CMSClientConfig.CMSConsistentPolicy;
import com.ebay.cloud.cms.typsafe.service.CMSClientContext;
import com.ebay.cloud.cms.typsafe.service.CMSClientService;
import com.ebay.cloud.cms.typsafe.service.QueryIterator;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.auth.DpopCmsRequestFilter;
import com.ebay.cloud.reparo.auth.LocalDpopTokenProvider;
import com.ebay.cloud.reparo.bm.management.DefaultPerfromRequest;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.DBAccess;
import com.ebay.cloud.reparo.snow.SnowClient;
import com.ebay.cloud.reparo.snow.SnowClient.Status;
import com.ebay.cloud.reparo.snow.service.TraceAndSnowService;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.util.CustomHttpClient;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.google.common.base.Supplier;
import com.google.common.base.Suppliers;

public class CMSClient {

    private CMSClientService m_client = null;
    private CMSClientContext m_context = null;

    public CMSClient(final String userid, final String account, final String authToken,String consistencyPolicy) throws Exception {
    	this(userid, account, authToken, consistencyPolicy, null);
    }
    
    public CMSClient(final String userid, final String account, final String authToken,String consistencyPolicy, int timeout) throws Exception {    	
        String repo = PaasContext.getProperty("cms.repo");        
    	CMSClientConfig config = new CMSClientConfig(
            PaasContext.getProperty("cms.uri"), 
            repo,
            PaasContext.getProperty("cms.branch"), 
            Constants.META_PACKAGE + PaasContext.getProperty("cms.package"));
        if(StringUtils.isBlank(consistencyPolicy)){
        	consistencyPolicy = PaasContext.getProperty("cms.consistency.policy", CMSConsistentPolicy.NEAREST.toString());
        }
        config.addHeader("X-EBAY-CMS-ACCOUNT", account);
        config.setConsistentPolicy(CMSConsistentPolicy.valueOf(consistencyPolicy.toUpperCase()));
        config.setTimeOut(timeout*1000);
        if (authToken != null && !useLocalDpopToken()) {
            config.setAuthorization(authToken);
        }
        configureTrustFabricAuthorization(config);
        m_client = createClientService(config);
        m_context = new CMSClientContext();
        m_context.setComment("Reparo remediation");
        m_context.setUser(userid);
    }

    public CMSClient(final String userid, final String account, final String authToken,String consistencyPolicy, String repo) throws Exception {
        if(StringUtils.isBlank(repo)) {
        	repo = PaasContext.getProperty("cms.repo");
        }
    	CMSClientConfig config = new CMSClientConfig(
            PaasContext.getProperty("cms.uri"), 
            repo,
            PaasContext.getProperty("cms.branch"), 
            Constants.META_PACKAGE + PaasContext.getProperty("cms.package"));
        //Tara: Adding consistency header to PRIMARY overriding NEAREST.
//        
        if(StringUtils.isBlank(consistencyPolicy)){
        	consistencyPolicy = PaasContext.getProperty("cms.consistency.policy", CMSConsistentPolicy.NEAREST.toString());
        }
        config.addHeader("X-EBAY-CMS-ACCOUNT", account);
        config.setConsistentPolicy(CMSConsistentPolicy.valueOf(consistencyPolicy.toUpperCase()));
        config.setTimeOut(PaasContext.getIntProperty("cms.timeout", 20000));
        if (authToken != null && !useLocalDpopToken()) {
            config.setAuthorization(authToken);
        }
        configureTrustFabricAuthorization(config);
        m_client = createClientService(config);
        m_context = new CMSClientContext();
        m_context.setComment("Reparo remediation");
        m_context.setUser(userid);
    }
    
    public CMSClient(final String userid, final String account, final String authToken,String consistencyPolicy, boolean isSDDZ) throws Exception {    	
        String repo = PaasContext.getProperty("cms.repo");     
        String baseUri = PaasContext.getProperty("cms.uri");
        if(isSDDZ) {
        	baseUri = PaasContext.getProperty("cms.sddz.uri","https://cms.vip.sddz.ebay.com");
        }
    	CMSClientConfig config = new CMSClientConfig(
    		baseUri, 
            repo,
            PaasContext.getProperty("cms.branch"), 
            Constants.META_PACKAGE + PaasContext.getProperty("cms.package"));
    	if(isSDDZ && !PaasContext.isDev()) {
    		try {
            	String HTTP_PROXY_SERVER=PaasContext.getProperty("reverse.proxy.http.server","");
                int HTTP_PROXY_PORT=PaasContext.getIntProperty("reverse.proxy.http.port",80);
                if(StringUtils.isNotBlank(HTTP_PROXY_SERVER)) {
	            	HttpHost proxy = new HttpHost(HTTP_PROXY_SERVER, HTTP_PROXY_PORT);
	            	config.setProxy(proxy.toString());
	                LOG.INFO(NetworkUtil.class, String.format("set reverse proxy %s:%s for sddz cms client", HTTP_PROXY_SERVER,HTTP_PROXY_PORT));
                }                
                configureTrustFabricAuthorization(config);
                LOG.INFO(NetworkUtil.class, String.format("set tftoken for sddz cms client"));
        	}catch(Exception ignore) {}    		
    	}else{
            configureTrustFabricAuthorization(config);
    	}
        if(StringUtils.isBlank(consistencyPolicy)){
        	consistencyPolicy = PaasContext.getProperty("cms.consistency.policy", CMSConsistentPolicy.NEAREST.toString());
        }
        try {
        	if(isSDDZ && !PaasContext.isDev()) {        		
	        	String tfToken = DefaultPerfromRequest.getTrustFabricToken();
	        	config.addHeader("Proxy-Authorization", "Bearer "+tfToken);
        	}
        }catch(Exception ignore) {}
        configureTrustFabricAuthorization(config);
        config.addHeader("X-EBAY-CMS-ACCOUNT", account);
        config.setConsistentPolicy(CMSConsistentPolicy.valueOf(consistencyPolicy.toUpperCase()));
        config.setTimeOut(PaasContext.getIntProperty("cms.timeout", 20000));
        if (authToken != null && !useLocalDpopToken()) {
            config.setAuthorization(authToken);
        }
        m_client = createClientService(config);
        m_context = new CMSClientContext();
        m_context.setComment("Reparo remediation");
        m_context.setUser(userid);
    }
    
    public CMSClient(final String userid, CMSClientConfig config) throws Exception {    
		config.addHeader("X-EBAY-CMS-ACCOUNT", userid);
        configureTrustFabricAuthorization(config);
        m_client = createClientService(config);
        m_context = new CMSClientContext();
        m_context.setComment("Reparo remediation");
        m_context.setUser(userid);
    }

    private static void configureTrustFabricAuthorization(CMSClientConfig config) {
        if (useLocalDpopToken()) {
            config.setTrustFabricAuthorizationSupplier(new Supplier<String>() {
                @Override
                public String get() {
                    return LocalDpopTokenProvider.getInstance().getAccessToken();
                }
            });
        } else {
            config.setTrustFabricAuthorizationSupplier(
                    Suppliers.ofInstance(DefaultPerfromRequest.getTrustFabricToken()));
        }
    }

    private static CMSClientService createClientService(CMSClientConfig config) {
        CMSClientService clientService = CMSClientService.getClientService(config);
        if (useLocalDpopToken()) {
            DpopCmsRequestFilter.install(clientService, LocalDpopTokenProvider.getInstance());
        }
        return clientService;
    }

    private static String getCmsTrustFabricToken() {
        return useLocalDpopToken()
                ? LocalDpopTokenProvider.getInstance().getAccessToken()
                : DefaultPerfromRequest.getTrustFabricToken();
    }

    private static boolean useLocalDpopToken() {
        return PaasContext.isDev() && "1".equals(PaasContext.getBuildId());
    }
    

    // Search with built-in pagination
    public List<Entity> searchAll(final String query, final String pkey) 
        throws Exception {
        QueryIterator<GenericCMSEntity> it = page(query, null);
        if (it == null) {
            return null;
        }

        HashSet<String> dedup = new HashSet<String>();
        List<Entity> entities = new ArrayList<Entity>();
        while (it.hasNext()) {
            GenericCMSEntity res = it.next();
            Entity e = new Entity(Entity.CMS_SERVICE, res.get_type(),
                CMSMapper.map(pkey, res.getFieldValue(pkey)));
            for (String field : res.getFieldNames()) {
                CMSMapper.assign(e, res.get_type(), field, res.getFieldValue(field));
            }
            if (StringUtils.isBlank(e.getName())) {
                // If not found on original query, see if PKEY is a mapped field
                if (e.contains(pkey)) {
                    e.setName(e.get(pkey));
                } else {
                    LOG.ERROR(this, "Query failure [no pkey " + pkey + "]: " + query);
                    return entities;
                }
            }
            if (dedup.contains(e.getName())) {
                continue;
            }
            dedup.add(e.getName());
            entities.add(e);
        }

        return entities;
    }
    
    public List<Entity> searchAll(final String query) throws Exception {
		return searchAllInRepo(query, null);
	}
    
	public List<Entity> searchAllInRepo(final String query, String repo) throws Exception {
		QueryIterator<GenericCMSEntity> it = page(query, repo);
		if (it == null) {
			return null;
		}

		List<Entity> entities = new ArrayList<Entity>();
		while (it.hasNext()) {
			GenericCMSEntity res = it.next();
			Entity e = new Entity(Entity.CMS_SERVICE, res.get_type(), res.get_id());
			for (String field : res.getFieldNames()) {
				CMSMapper.assign(e, res.get_type(), field, res.getFieldValue(field));
			}
			entities.add(e);
		}
		return entities;
	}

	public List<Entity> searchAllWithHint(final String query, int hint) throws Exception {
		QueryIterator<GenericCMSEntity> it = pageWithHint(query, null, hint);
		if (it == null) {
			return null;
		}

		List<Entity> entities = new ArrayList<Entity>();
		while (it.hasNext()) {
			GenericCMSEntity res = it.next();
			Entity e = new Entity(Entity.CMS_SERVICE, res.get_type(), res.get_id());
			for (String field : res.getFieldNames()) {
				CMSMapper.assign(e, res.get_type(), field, res.getFieldValue(field));
			}
			entities.add(e);
		}
		return entities;
	}
	
    public List<Entity> search(final String query, final String pkey) throws Exception {

        CMSQueryResult<GenericCMSEntity> result = call(query);
        if (result == null) {
            return null;
        }

        List<GenericCMSEntity> results = result.getEntities();
        if (results == null) {
            return null;
        }

        List<Entity> entities = new ArrayList<Entity>();
        for (GenericCMSEntity res : results) {
            Entity e = new Entity(Entity.CMS_SERVICE, res.get_type(), 
                CMSMapper.map(pkey, res.getFieldValue(pkey)));
            for (String field : res.getFieldNames()) {
                CMSMapper.assign(e, res.get_type(), field, res.getFieldValue(field));
            }
            if (StringUtils.isBlank(e.getName())) {
                // If not found on original query, see if PKEY is a mapped field
                if (e.contains(pkey)) {
                    e.setName(e.get(pkey));
                } else {
                    LOG.ERROR(this, "Query failure [no pkey " + pkey + "]: " + query);
                    return entities;
                }
            }
            entities.add(e);
        }

        return entities;
    }

    public Entity get(final String type, final String id) throws Exception {
        StringBuilder queryStr = new StringBuilder();
        queryStr.append(type).append("[@resourceId=\"");
        queryStr.append(id).append("\"]{*}");
        CMSQueryResult<GenericCMSEntity> result = call(queryStr.toString());
        List<GenericCMSEntity> results = result.getEntities();
        if (results == null || results.size() != 1) {
            return null;
        }

        GenericCMSEntity res = results.get(0);
        Entity e = new Entity(Entity.CMS_SERVICE, res.get_type(), id);
        for (String field : res.getFieldNames()) {
            e.set(field, CMSMapper.map(field, res.getFieldValue(field)));
        }
        return e;
    }

    public List<GenericCMSEntity> searchRawEntities(String query) throws Exception {
        CMSQueryResult<GenericCMSEntity> result = call(query);
        if (result == null || result.getEntities() == null) {
            throw new IOException("CMS returned no query result");
        }
        return result.getEntities();
    }

    private CMSQueryResult<GenericCMSEntity> call(String query) 
        throws Exception {
        long expireTime = System.currentTimeMillis() + 
            PaasContext.getIntProperty("cms.retryTimeout", 2000);
        int retries = 0;
        int maxRetries = PaasContext.getIntProperty("cms.retries", 3);
        Exception toThrow = null;
        do {
            try {
                CMSQuery cmsquery = new CMSQuery(PaasContext.getProperty("cms.repo"), 
                    PaasContext.getProperty("cms.branch"), query);
                cmsquery.setAllowFullTableScan(true);
                return m_client.query(cmsquery);
            } catch (Exception e) {
                toThrow = e;
            }
            retries++;
            try {
                Thread.sleep(PaasContext.getIntProperty("cms.retrySleep", 1000));
            } catch (InterruptedException e) {
                throw new IOException(e);
            }
        } while(retries < maxRetries && System.currentTimeMillis() < expireTime);
        LOG.DEBUG(this, (toThrow.getCause() != null ? toThrow.getCause() : toThrow),
            "CMS query failed [" + query + "] : " + 
            (toThrow.getCause() != null ? toThrow.getCause().getMessage() : toThrow.getMessage()));
        throw toThrow;
    }
    
    private QueryIterator<GenericCMSEntity> page(String query, String repo) 
        throws Exception {
    	if(StringUtils.isBlank(repo)) {
    		repo = PaasContext.getProperty("cms.repo");
    	}

        long expireTime = System.currentTimeMillis() + 
            PaasContext.getIntProperty("cms.retryTimeout", 2000);
        int retries = 0;
        int maxRetries = PaasContext.getIntProperty("cms.retries", 3);
        Exception toThrow = null;
        do {
            try {
                CMSQuery cmsquery = new CMSQuery(repo, 
                    PaasContext.getProperty("cms.branch"), query);
                cmsquery.setAllowFullTableScan(true);
                return m_client.queryIterator(cmsquery, GenericCMSEntity.class, m_context);
            } catch (Exception e) {
                toThrow = e;
            }
            retries++;
            try {
                Thread.sleep(PaasContext.getIntProperty("cms.retrySleep", 1000));
            } catch (InterruptedException e) {
                throw new IOException(e);
            }
        } while(retries < maxRetries && System.currentTimeMillis() < expireTime);
        LOG.DEBUG(this, (toThrow.getCause() != null ? toThrow.getCause() : toThrow),
            "CMS query failed [" + query + "] : " + 
            (toThrow.getCause() != null ? toThrow.getCause().getMessage() : toThrow.getMessage()));
        throw toThrow;
    }
    
    private QueryIterator<GenericCMSEntity> pageWithHint(String query, String repo, int hint) 
            throws Exception {
        	if(StringUtils.isBlank(repo)) {
        		repo = PaasContext.getProperty("cms.repo");
        	}

            long expireTime = System.currentTimeMillis() + 
                PaasContext.getIntProperty("cms.retryTimeout", 2000);
            int retries = 0;
            int maxRetries = PaasContext.getIntProperty("cms.retries", 3);
            Exception toThrow = null;
            do {
                try {
                    CMSQuery cmsquery = new CMSQuery(repo, 
                        PaasContext.getProperty("cms.branch"), query);
                    cmsquery.setHint(hint);
                    cmsquery.setAllowFullTableScan(true);
                    return m_client.queryIterator(cmsquery, GenericCMSEntity.class, m_context);
                } catch (Exception e) {
                    toThrow = e;
                }
                retries++;
                try {
                    Thread.sleep(PaasContext.getIntProperty("cms.retrySleep", 1000));
                } catch (InterruptedException e) {
                    throw new IOException(e);
                }
            } while(retries < maxRetries && System.currentTimeMillis() < expireTime);
            LOG.DEBUG(this, (toThrow.getCause() != null ? toThrow.getCause() : toThrow),
                "CMS query failed [" + query + "] : " + 
                (toThrow.getCause() != null ? toThrow.getCause().getMessage() : toThrow.getMessage()));
            throw toThrow;
        }
    
    public ICMSEntity getSingleEntity(final String type, final String id,
        CMSClientContext context) {
        StringBuilder queryStr = new StringBuilder();
        queryStr.append(type).append("[@resourceId=\"");
        queryStr.append(id).append("\"]{*}");
        return getSingleEntity(queryStr.toString(), context);
    }

    public ICMSEntity getSingleEntity(String query, CMSClientContext context) {
    	CMSQuery cmsQuery = new CMSQuery(query);
    	cmsQuery.setAllowFullTableScan(true);
    	CMSQueryResult result = m_client.query(cmsQuery, context);
    	if (result != null) {
    		List<GenericCMSEntity> entities = result.getEntities();
    		if (entities != null && entities.size() == 1) {
    			return (ICMSEntity) entities.get(0);
    		}
    	}
    	return null;
    }
    
	public List<GenericCMSEntity> getEntities(String query,
			CMSClientContext context) {
		CMSQuery cmsQuery = new CMSQuery(query);
    	cmsQuery.setAllowFullTableScan(true);
    	CMSQueryResult result = m_client.query(cmsQuery, context);
    	if (result != null) {
    		List<GenericCMSEntity> entities = result.getEntities();
    		if (entities != null && entities.size() > 0) {
    			return entities;
    		}else{
    			LOG.INFO(this, "No entities in CMS for query: "+query);
    		}
    	}
		return null;
	}
	
	public MetaClass getMetadata(String name, CMSClientContext context) {
    	MetaClass result = m_client.getMetadata(name, context);
    	if (result != null) {
    		return result;
    	}
    	return null;
    }
	
	
	public String deleteAndBackupEntity(String entityName, String resourceId, String cr, CMSClientContext context) {
    	try {
	    	if(StringUtils.isBlank(entityName) || StringUtils.isBlank(resourceId) ) {
	    		return "Failed. EntityName or resourceId is empty";
	    	}
//	    	if(StringUtils.equalsIgnoreCase(entityName, "NetworkAddress")) {
//	    		return "Failed. NetworkAddress is not supported";
//	    	}
	    	MetaClass meta = getMetadata(entityName, context);
	    	if(meta==null) {
	    		return "Failed. Meta data check failed";
	    	}
	    	List<MetaRelationship> innerList = meta.getInnerFields();
	        if(innerList!=null && innerList.size()>0) {
	        	if(innerList.size()>1 || !StringUtils.equals(innerList.get(0).getName(),"agents")) {
	        		return "Failed. Inner referenced detected for this entity";
	        	}
	        }
	        ICMSEntity en = getSingleEntity(entityName, resourceId, context);
	        if(en!=null) {
	        	String payload = en.toString();
	        	if(StringUtils.isNotBlank(payload) && StringUtils.equalsIgnoreCase(entityName, "NodeServer")) {
	        		payload = payload.replaceAll("\"agents\"\\:\\[.*?\\],", "");
	        	}
	        	if(StringUtils.isNotBlank(payload)) {
	        		String tid = null;
	        		String crId = null;
	        		SnowClient sClient = SnowClient.getService();
	        		if (StringUtils.isBlank(cr)) {
	        			//create CR
	        			List<String> total = new ArrayList<String>();
	        			total.add(resourceId);
	        			String[] cis =  null;
	        			if (total.size() > 0) {
	        				cis = total.toArray(new String[total.size()]);
	        			}
		        		try {
			        		LOG.INFO(this, "[start to create cms cleanup CR snow ticket] ");
							tid = sClient.createCMSCleanupAutoCRSnowTicket("Delete "+entityName, resourceId, cis, context.getUser());
	        				int retry = 5;
	        				while(retry>0) {
	        					Thread.sleep(6000);
	        					crId = TraceAndSnowService.getService().getCRTicketNumber(tid);
	        					if(StringUtils.isNotBlank(crId)) {
	        						//tid = crId;
	        						break;
	        					}
	        					retry--;
	        				}
			        		LOG.INFO(this, "[end to create cms cleanup CR snow ticket]>>>" + tid);
		        		}catch(Exception ignore) {}
	        		} else {
	        			tid = cr;
	        		}
	        		
	        		if(StringUtils.isNotBlank(tid)){
	        			deleteEntity(en, context);
	        		}else {
	        			return "Failed. CR ticket creation failed. "+entityName+": "+resourceId;
	        		}
	        		
	        		if (StringUtils.isBlank(cr)) {
	        			//close CR
	        			try {
		        			LOG.INFO(this, "[start to close cms cleanup CR snow ticket] ");
		        			sClient.updateCRStatus(tid, Status.Closed.name, "Successful");
			        		LOG.INFO(this, "[end to close cms cleanup CR snow ticket] ");
	        			}catch(Exception ignore) {}
	        			
	        			if(StringUtils.isNotBlank(crId)) {
							tid = crId;
		        		}
	        		}
	        		
	        		//save backup info in DB
	        		DBAccess.update("insert into reparo_cms_backup (entityName,resourceId,backupPayload,user,ticket,date) values(?,?,?,?,?,now()) ON DUPLICATE KEY UPDATE backupPayload=?,user=?,ticket=?,date=now()", entityName, resourceId, payload, context.getUser(), tid, payload, context.getUser(), tid);
	        		return "Succeeded.";
	        	}	        	
	        }else {
	        	return "Succeeded. Entity not found "+entityName+": "+resourceId;
	        }
	        
    	}catch(Exception e) {
    		return "Failed. "+ e.getMessage();
    	}
    	
    	return "Failed";
    }
	
	public String getEntity(String entityName, String resourceId, CMSClientContext context) {
    	try {
	    	if(StringUtils.isBlank(entityName) || StringUtils.isBlank(resourceId)) {
	    		return null;
	    	}
	    	ICMSEntity en = getSingleEntity(entityName, resourceId, context);
	        if(en!=null) {
	        	String payload = en.toString();
	        	return payload;
	        }else {
	        	return "Failed. Entity not found "+entityName+": "+resourceId;
	        }
    	}catch(Exception e) {
    		return "Failed. "+e.getMessage();
    	}
    }
	
    public String restoreEntity(String entityName, String resourceId, CMSClientContext context) {
    	try {
	    	if(StringUtils.isBlank(entityName) || StringUtils.isBlank(resourceId)) {
	    		return "Failed. EntityName or resourceId is empty";
	    	}
	    	List<CMSEntityBackup> payloadList = DBAccess.query(CMSEntityBackup.class,"select * from reparo_cms_backup where entityName=? and resourceId=?", entityName, resourceId);
	    	if(payloadList==null || payloadList.size()==0) {
	    		return "Failed. Not able to find backup of this entity in db "+entityName+": "+resourceId;
	    	}
	    	String payload = payloadList.get(0).getBackupPayload();
	    	
	    	if(StringUtils.isNotBlank(payload)) {
	    		boolean result = createEntiryWithPayload(entityName, payload);	
	    		if(result) {
	    			return "Succeeded";
	    		}else {
	    			return "Failed. Create entity failed "+entityName+": "+payload;
	    		}
	    	}else {
	    		return "Failed. Not able to find backup of this entity in db "+entityName+": "+resourceId;
	    	}
	    		       
    	}catch(Exception e) {
    		return "Failed. "+e.getMessage();
    	}
    }
    
    public boolean createEntiryWithPayload(String entityName, String payload) throws Exception {    	
    	CustomHttpClient client = null;
    	try{
    		JSONObject o = new JSONObject(payload);
    		o.remove("_version");
    		payload = o.toString();
    		client = NetworkUtil.getHttpClientWithNoProxy(NetworkUtil.DATA_TIMEOUT, false);
    		String cmsUrl = PaasContext.getProperty("cms.uri", "https://cms.vip.stratus.ebay.com/cms");
    		
    		String token = this.m_client.getClientConfig().getAuthorization();
    		if(StringUtils.isBlank(token)) {
    			token = StateServer.getInstance().getCMSManager().getAuth(CMSManager.AUTH_CLEANUP,
    	                PaasContext.getProperty("cms.cleanup.username"),
    	                PaasContext.getProperty("cms.cleanup.password"));
    		}
    		HttpPost request = new HttpPost(cmsUrl+"/repositories/cmsdb/branches/main/"+entityName);
    		request.addHeader("content-type", "application/json; charset=UTF-8");
            request.addHeader("Accept", MediaType.APPLICATION_JSON.toString());
    		request.addHeader("X-EBAY-CMS-ACCOUNT",PaasContext.getProperty("cms.cleanup.username"));
    		try {
    			LOG.INFO(NetworkUtil.class, String.format("set tftoken for createEntiryWithPayload"));
                String tfToken = getCmsTrustFabricToken();
    			request.addHeader("X-EBAY-TF-AUTHORIZATION", "Bearer "+tfToken);
    		}catch(Exception ignore) {}
    		StringEntity params =new StringEntity(payload);
	        request.setEntity(params);
	        HttpResponse resp = client.execute(request);
	        if(resp!=null && resp.getStatusLine().getStatusCode()==200) {
	        	return true;
	        }	       
    	}catch(Exception e){
    		LOG.ERROR(this, e, "Snow createEntiryWithPayload failed for "+entityName);    		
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
    
    public void updateEntity(ICMSEntity entity, CMSClientContext context) {
    	m_client.update(entity, context);
    }
    
    @SuppressWarnings("unchecked")
	public <T extends ICMSEntity> T createEntity(ICMSEntity entity, CMSClientContext context) {
    	return (T) m_client.create(entity, context);
    }
    
    public void deleteEntity(ICMSEntity entity, CMSClientContext context) {
    	m_client.delete(entity, context);
    }
    
    public void deleteRelationship(ICMSEntity fromEntity, String refField, ICMSEntity toEntity, CMSClientContext context) {
    	m_client.deleteRelationship(fromEntity, refField, toEntity, context);
    }
    
    public void deleteSingleField(ICMSEntity entity, String fieldName, CMSClientContext context) {
    	m_client.deleteField(entity, fieldName, context);
    }
    
    public void createRelationship(ICMSEntity fromEntity, String refField, ICMSEntity toEntity, CMSClientContext context) {
    	m_client.createRelationship(fromEntity, refField, toEntity, context);
    }
}
