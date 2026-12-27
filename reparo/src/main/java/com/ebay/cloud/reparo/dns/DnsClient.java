package com.ebay.cloud.reparo.dns;

import java.io.IOException;
import java.net.URL;
import java.net.UnknownHostException;
import java.util.Collections;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import com.ebay.cloud.reparo.bm.management.DefaultPerfromRequest;
import com.ebay.platform.security.trustfabric.client.core.TrustFabricClient;
import com.ebay.platform.security.trustfabric.client.core.TrustFabricClientFactory;
import org.apache.commons.httpclient.HttpStatus;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.net.util.SubnetUtils;
import org.apache.http.entity.StringEntity;
import org.codehaus.jackson.JsonParseException;
import org.codehaus.jackson.map.JsonMappingException;
import org.codehaus.jackson.map.ObjectMapper;
import org.xbill.DNS.ReverseMap;

import com.ebay.cloud.reparo.auth.AuthManager;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.util.NetworkUtil.NetworkResponse;
import com.ebay.cloud.reparo.util.NetworkUtil.OpType;
import com.ebay.kernel.initialization.BaseInitializable;
import com.ebay.kernel.initialization.Initializable;
import com.ebay.kernel.initialization.InitializationContext;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import net.sf.json.JSONArray;
import net.sf.json.JSONObject;



public class DnsClient {

	public static final int DNS_QUERY_TIMEOUT = PaasContext.getIntProperty("dns.query.timeout", 5000);
	private static final String DNS_END_POINT  = PaasContext.getProperty("dns.uri");
	private static final String DNS_DOMAIN_ENDPOINT = PaasContext.getProperty("dns.uri", "http://slc4b01c-03ef.stratus.slc.ebay.com:8080/dns/views/ebay-cloud/zones/");
	private static final String DNS_REVERSE_ZONE_POSTFIX = "in-addr.arpa";
	private static DnsClient s_instance;
	private static Initializable s_initializable = null;

	public static DnsClient getInstance() {
		if (s_instance == null) {
			getInitializable();
		}
		if (s_instance == null) {
			LOG.FATAL(DnsClient.class, Thread.currentThread().getStackTrace(),
			"DnsClient is not initialized!");
		}
		return s_instance;
	}

	public enum UpdateARecStatus {
		SUCCESS, FAILED, CNAME_EXISTS
	}
	
	// Used with unit tests only!
	public static void setInstance(DnsClient dnsClient) {
		s_instance = dnsClient;
	}

	public static synchronized Initializable getInitializable() {
		if (s_initializable == null) {
			s_initializable = new BaseInitializable() {
				protected void initialize(final InitializationContext context) {
					s_instance = new DnsClient();
				}
				protected void shutdown(final InitializationContext context) {
					s_initializable = null;
				}
			};
			return s_initializable;
		}
		return s_initializable;
	}

	public DnsClient() {
		LOG.INFO(this, "DnsClient initialized.");
	}

	public ARecord getForwardDnsRecord (String fqdn) {

		if (StringUtils.isBlank(fqdn)) {
			LOG.ERROR(this, "getForwardDnsRecord failed for bad fqdn: "+fqdn);
			return null;
		}
		int firstDotIndex = fqdn.indexOf('.');

		if (firstDotIndex == -1) {
			LOG.ERROR(this, "getForwardDnsRecord failed for bad fqdn: "+fqdn);
			return null;
		}

		String host = fqdn.substring(0,firstDotIndex);
		String zone = fqdn.substring(firstDotIndex+1);

		NetworkResponse response = null;
		String urlstr =  DNS_END_POINT+zone + "/recordtypes/a/records/" + host ;

		try {
			String token = AuthManager.getInstance().getAuthToken();
			
			if (StringUtils.isBlank(token)) {
				LOG.DEBUG(this, "getForwardDnsRecord request token is null");
				
			}
			String tfToken = null;
			try {
				TrustFabricClient tfClient = TrustFabricClientFactory.getInstance();
				if (tfClient.isTokenAvailable()) {
					tfToken = tfClient.getTokenWithBearerPrefix("udns");
					LOG.INFO(DnsClient.class, "udns tf token is "+tfToken);
				} else {
					LOG.INFO(DnsClient.class, "udns tf token is unavailable");
				}
			} catch (Exception e) {
				LOG.ERROR(e, "get udns tf token error>>>"+e.getMessage());
			}
			response = NetworkUtil.call(new URL(urlstr), null, OpType.GET, 
					null, null, null, token, tfToken, null, DNS_QUERY_TIMEOUT);
			if (response == null) {
				LOG.ERROR(this, "getForwardDnsRecord for "+fqdn +". Response is null");
				return null;
			}
			int status = response.getStatusCode();
			String responseBody = null;

			if (status == HttpStatus.SC_NOT_FOUND) {
				LOG.INFO(this, "getForwardDnsRecord for "+fqdn +". No Dns record found");
				return null;
			} else if (status == HttpStatus.SC_OK || 
					status == HttpStatus.SC_ACCEPTED) {
				responseBody = response.getBody();
			} else {
				LOG.ERROR(this, "getForwardDnsRecord for "+fqdn +". Bad status returned from Dns service");
				return null;
			}

			ObjectMapper mapper = new ObjectMapper();
			ARecord record = null;

			try {
				record = mapper.readValue(responseBody, ARecord.class);
				return record;
			} catch (JsonParseException e) {
				LOG.ERROR(this, e, "getForwardDnsRecord for "+fqdn +". JsonParseException - reading ARecord");
			} catch (JsonMappingException e) {
				LOG.ERROR(this, e, "getForwardDnsRecord for "+fqdn +". JsonMappingException - reading ARecord");
			} catch (IOException e) {
				LOG.ERROR(this, e, "getForwardDnsRecord for "+fqdn +". IOException - reading ARecord");
			}

		} catch (Exception e) {
			LOG.INFO(this, e, "getForwardDnsRecord for "+fqdn +" "+e.getMessage());
		}

		return null;		
	}

	public UpdateARecStatus updateForwardDnsRecord (String fqdn, String ip) {

		if (StringUtils.isBlank(fqdn)) {
			LOG.ERROR(this, "updateForwardDnsRecord for bad fqdn: "+fqdn);
			return UpdateARecStatus.FAILED;
		}
		int firstDotIndex = fqdn.indexOf('.');

		if (firstDotIndex == -1) {
			LOG.ERROR(this, "updateForwardDnsRecord for bad fqdn: "+fqdn);
			return UpdateARecStatus.FAILED;
		}

		String host = fqdn.substring(0,firstDotIndex);
		String zone = fqdn.substring(firstDotIndex+1);

		if (!Validator.isIPAddress(ip)) {
			LOG.ERROR(this, "updateForwardDnsRecord for bad ip: "+ip);
			return UpdateARecStatus.FAILED;
		}
		
		final JSONObject request = new JSONObject();
		if (PaasContext.isPaypal()) {
			JSONArray ipaddresses = new JSONArray();
			ipaddresses.add(ip);
			request.put("ipAddresses", ipaddresses);
		} else {
			request.put("ipAddresses", ip);
		}
		LOG.INFO(this, "Update A rec request: "+request);

		NetworkResponse response = null; 

		try {
			String urlstr = DNS_END_POINT + zone + "/recordtypes/a/records/" + host;
			StringEntity httpEntity = null;
			if (request != null){          
				httpEntity = new StringEntity(request.toString(), "UTF-8");        
				httpEntity.setContentType("application/json");
			}
			
			/*response = NetworkUtil.call(new URL(urlstr) , httpEntity, OpType.POST, 
					null, null, token, null,DNS_QUERY_TIMEOUT);*/
			String token = null;
			String tfToken = null;
			try {
				TrustFabricClient tfClient = TrustFabricClientFactory.getInstance();
				if (tfClient.isTokenAvailable()) {
					tfToken = tfClient.getTokenWithBearerPrefix("udns");
					LOG.INFO(DnsClient.class, "udns tf token is "+tfToken);
				} else {
					LOG.INFO(DnsClient.class, "udns tf token is unavailable");
				}
			} catch (Exception e) {
				LOG.ERROR(e, "get udns tf token error>>>"+e.getMessage());
			}
			if (StringUtils.isBlank(tfToken)) {
				token = AuthManager.getInstance().getAuthToken();
			}
			if (StringUtils.isBlank(tfToken) && StringUtils.isBlank(token)) {
				LOG.ERROR(this, "updateForwardDnsRecord for fqdn: "+fqdn+" ip: "+ip+" authentication token is unavailable");
				return UpdateARecStatus.FAILED;
			}
			response = NetworkUtil.performUDNS(urlstr, httpEntity,
                    OpType.POST, null, null, null, token, tfToken, null,
                    DNS_QUERY_TIMEOUT, null);
			if (response == null) {
				LOG.ERROR(this, "updateForwardDnsRecord for fqdn: "+fqdn+" ip: "+ip+" Response is null");
				return UpdateARecStatus.FAILED;
			}
			int status = response.getStatusCode();
			String responseBody = null;
			if ((status == HttpStatus.SC_OK || 
                status == HttpStatus.SC_ACCEPTED ||
                status == HttpStatus.SC_NOT_MODIFIED)) {
				responseBody = response.getBody();
				LOG.INFO(this,"updateForwardDnsRecord for fqdn: "+fqdn+" ip: "+ip+" "+responseBody);
				return UpdateARecStatus.SUCCESS;
			} else if (status == HttpStatus.SC_CONFLICT && response.getBody() != null 
					&& response.getBody().contains("Duplicate record name")) {
				//Delete cname and retry
				return UpdateARecStatus.CNAME_EXISTS;
			} else {
				LOG.ERROR(this,  "updateForwardDnsRecord for fqdn: "+fqdn+" ip: "+ip+" Failed: Status returned from Dns service: "+ status+" reponse body: "+response.getBody());
				return UpdateARecStatus.FAILED;
			}
		} catch (Exception e) {
			LOG.ERROR(this, e , e.getMessage());
		}
		return UpdateARecStatus.FAILED;
	}

	public boolean removeDns(String fqdn, String ip) {
		int firstDotIndex = fqdn.indexOf('.');
		String host = fqdn.substring(0,firstDotIndex);
		String zone = fqdn.substring(firstDotIndex+1);

		NetworkResponse response = null;
		String urlstr = DNS_END_POINT + zone + "/recordtypes/a/records/" + host + "/ipaddress/" + ip;
		try {
			/*response = NetworkUtil.call(new URL(urlstr), null, OpType.DELETE, 
					null, null, token, null,DNS_QUERY_TIMEOUT);*/
			String tfToken = null;
			try {
				TrustFabricClient tfClient = TrustFabricClientFactory.getInstance();
				if (tfClient.isTokenAvailable()) {
					tfToken = tfClient.getTokenWithBearerPrefix("udns");
					LOG.INFO(DnsClient.class, "udns tf token is "+tfToken);
				} else {
					LOG.INFO(DnsClient.class, "udns tf token is unavailable");
				}
			} catch (Exception e) {
				LOG.ERROR(e, "get udns tf token error>>>"+e.getMessage());
			}
			String token = null;
			if (StringUtils.isBlank(tfToken)) {
				token = AuthManager.getInstance().getAuthToken();
			}
			if (StringUtils.isBlank(tfToken) && StringUtils.isBlank(token)) {
				LOG.ERROR(this, "removeDNS for fqdn: "+fqdn+" ip: "+ip+" authentication token is unavailable");
				return false;
			}
			response = NetworkUtil.performUDNS(urlstr, null,
                    OpType.DELETE, null, null, null, token, tfToken, null,
                    DNS_QUERY_TIMEOUT, null);
			if (response == null) {
				LOG.ERROR(this, "removeDNS for fqdn: "+fqdn+" ip: "+ip+" response is null");
				return false;
			}

			int status = response.getStatusCode();
			String responseBody = null;
			//use http codes
			if ((status == HttpStatus.SC_OK || 
					status == HttpStatus.SC_ACCEPTED)) {
				responseBody = response.getBody();
				LOG.INFO(this, "removeDNS was accepted - " +responseBody);
				return true;
			} else if (status == HttpStatus.SC_NOT_FOUND || (StringUtils.isNotBlank(response.getBody()) 
					&& response.getBody().indexOf("Forward record not found") >= 0)){
				LOG.DEBUG(this, "removeDNS for fqdn: "+fqdn+" ip: "+ip+" Failed: Status returned from Dns service"+ status);
				return true;
			} else {
				LOG.ERROR(this, "removeDNS for fqdn: "+fqdn+" ip: "+ip+" Failed: Status returned from Dns service"+ status);	
				return false;
			}

		} catch (Exception e) {
			LOG.ERROR(this, e, "removeDNS for fqdn: "+fqdn+" ip: "+ip+" Failed: "+e.getMessage());
		}

		return false;
	}
	
	public boolean removeDnsPtr(String fqdn, String ip) {
		String[] parts =  ip.split("\\.");
		String arpaPart = parts[2] + "." + parts[1] + "." + parts[0] + ".in-addr.arpa";
		String urlstr = DNS_END_POINT + arpaPart + "/recordtypes/ptr/records/" + parts[3] + "/fqdn/" + fqdn;

		NetworkResponse response = null;
		try {
			String tfToken = null;
			try {
				TrustFabricClient tfClient = TrustFabricClientFactory.getInstance();
				if (tfClient.isTokenAvailable()) {
					tfToken = tfClient.getTokenWithBearerPrefix("udns");
					LOG.INFO(DnsClient.class, "udns tf token is "+tfToken);
				} else {
					LOG.INFO(DnsClient.class, "udns tf token is unavailable");
				}
			} catch (Exception e) {
				LOG.ERROR(e, "get udns tf token error>>>"+e.getMessage());
			}
			String token = null;
			if (StringUtils.isBlank(tfToken)) {
				token = AuthManager.getInstance().getAuthToken();
			}
			if (StringUtils.isBlank(tfToken) && StringUtils.isBlank(token)) {
				LOG.ERROR(this, "removeDNS PTR for fqdn: "+fqdn+" ip: "+ip+" authentication token is unavailable");
				return false;
			}
			response = NetworkUtil.performUDNS(urlstr, null,
                    OpType.DELETE, null, null, null, token, tfToken, null,
                    DNS_QUERY_TIMEOUT, null);
			if (response == null) {
				LOG.ERROR(this, "removeDNS PTR for fqdn: "+fqdn+" ip: "+ip+" response is null");
				return false;
			}

			int status = response.getStatusCode();
			String responseBody = null;
			//use http codes
			if ((status == HttpStatus.SC_OK || 
					status == HttpStatus.SC_ACCEPTED)) {
				responseBody = response.getBody();
				LOG.DEBUG(this, "removeDNS PTR was accepted - " +responseBody);
				return true;
			} else if (status == HttpStatus.SC_NOT_FOUND || (StringUtils.isNotBlank(response.getBody()) 
					&& response.getBody().indexOf("Forward record not found") >= 0)){
				LOG.DEBUG(this, "removeDNS PTR for fqdn: "+fqdn+" ip: "+ip+" Failed: Status returned from Dns service"+ status);
				return true;
			} else {
				LOG.ERROR(this, "removeDNS PTR for fqdn: "+fqdn+" ip: "+ip+" Failed: Status returned from Dns service"+ status);	
				return false;
			}

		} catch (Exception e) {
			LOG.ERROR(this, e, "removeDNS PTR for fqdn: "+fqdn+" ip: "+ip+" Failed: "+e.getMessage());
		}

		return false;
	}

	public PtrRecord getReverseDnsRecord(String ip) {
	
		if (StringUtils.isBlank(ip)){
			LOG.INFO(this, "IP is blank or null");
			return null;
		}
		
		String[] parts =  ip.split("\\.");
		String arpaPart = parts[2] + "." + parts[1] + "." + parts[0] + ".in-addr.arpa";
		String zoneUrl = DNS_END_POINT + arpaPart;
		String urlStr = DNS_END_POINT + arpaPart + "/recordtypes/ptr/records/" + parts[3];
		
		LOG.INFO(this, "Hitting: "+urlStr);
		NetworkResponse response = null;
		try {
			String token = AuthManager.getInstance().getAuthToken();
			
			if (StringUtils.isBlank(token)) {
				LOG.DEBUG(this, "getReverseDnsRecord request token is null");
				
			}
			String tfToken = null;
			try {
				TrustFabricClient tfClient = TrustFabricClientFactory.getInstance();
				if (tfClient.isTokenAvailable()) {
					tfToken = tfClient.getTokenWithBearerPrefix("udns");
					LOG.INFO(DnsClient.class, "udns tf token is "+tfToken);
				} else {
					LOG.INFO(DnsClient.class, "udns tf token is unavailable");
				}
			} catch (Exception e) {
				LOG.ERROR(e, "get udns tf token error>>>"+e.getMessage());
			}
			response = NetworkUtil.call(new URL(zoneUrl), null, OpType.GET, null, 
					null, null, token, tfToken, null, DNS_QUERY_TIMEOUT);
			if (response == null) { 
				LOG.ERROR(this, "getReverseDns-Zone for ip: "+ip+" Response is null");
				return null;
			}
			int status = response.getStatusCode();
			if (status == HttpStatus.SC_NOT_FOUND) {
				LOG.INFO(this, "getReverseDns-Zone for ip: "+ip+ " No reverseDns zone found");
				return null;
			} else if ((status == HttpStatus.SC_OK || 
					status == HttpStatus.SC_ACCEPTED)) {

				response = NetworkUtil.call(new URL(urlStr), null, OpType.GET, null, 
						null, null, token, tfToken, null, DNS_QUERY_TIMEOUT);
				if (response == null) { 
					LOG.ERROR(this, "getReverseDnsRecord for ip: "+ip+" Response is null");
					return null;
				}
				status = response.getStatusCode();
				String responseBody = null;

				if (status == HttpStatus.SC_NOT_FOUND) {
					LOG.INFO(this, "getReverseDnsRecord for ip: "+ip+ " No reverseDns record found");
					return null;
				} else if ((status == HttpStatus.SC_OK || 
						status == HttpStatus.SC_ACCEPTED)) {
					responseBody = response.getBody();
					ObjectMapper mapper = new ObjectMapper();
					PtrRecord record = null;

					try {
						record = mapper.readValue(responseBody, PtrRecord.class);
						return record;
					} catch (JsonParseException e) {
						LOG.ERROR(this, e, "getReverseDnsRecord for ip: "+ip+ " JsonParseException - building PtrRecord");
					} catch (JsonMappingException e) {
						LOG.ERROR(this, e, "getReverseDnsRecord for ip: "+ip+ " JsonMappingException - building PtrRecord");
					} catch (IOException e) {
						LOG.ERROR(this, e, "getReverseDnsRecord for ip: "+ip+ " IOException - building PtrRecords");
					}
				} else {
					LOG.ERROR(this, "getReverseDnsRecord for ip: "+ip+ " Bad status returned from Dns service: "+status);
					return null;
				}
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "getReverseDnsRecord for ip: "+ip+" "+e.getMessage());
		}
		return null;
	}


	public boolean isFQDNUniqueInDNS(String recordType, String zoneType) {

		NetworkResponse response = null;
		String urlstr = DNS_END_POINT + zoneType + "/recordtypes/a/records/" + recordType;		 
		try {
			String token = AuthManager.getInstance().getAuthToken();
			
			if (StringUtils.isBlank(token)) {
				LOG.DEBUG(this, "isFQDNUniqueInDNS request token is null");
				
			}
			String tfToken = null;
			try {
				TrustFabricClient tfClient = TrustFabricClientFactory.getInstance();
				if (tfClient.isTokenAvailable()) {
					tfToken = tfClient.getTokenWithBearerPrefix("udns");
					LOG.INFO(DnsClient.class, "udns tf token is "+tfToken);
				} else {
					LOG.INFO(DnsClient.class, "udns tf token is unavailable");
				}
			} catch (Exception e) {
				LOG.ERROR(e, "get udns tf token error>>>"+e.getMessage());
			}
			response = NetworkUtil.call(new URL(urlstr), null, OpType.GET, 
					null, null, null, token, tfToken, null, DNS_QUERY_TIMEOUT);
			if (response == null) {
				LOG.ERROR(this, "isFQDNUniqueInDNS for recordType: "+recordType+" zoneType: "+zoneType +" response is null");
				return false;
			}
			int status = response.getStatusCode();
			String responseBody = null;
			//use http codes
			if (status == HttpStatus.SC_NOT_FOUND) {
				LOG.INFO(this, "isFQDNUniqueInDNS for recordType: "+recordType+" zoneType: "+zoneType +" No Dns record found");
				return true;
			} else if((status == HttpStatus.SC_OK ||
					status == HttpStatus.SC_ACCEPTED)) {
				responseBody = response.getBody();
				//LOG.INFO(this, "isFQDNUniqueInDNS for recordType: "+recordType+" zoneType: "+zoneType+" "+responseBody);
				return false;
			} else {
				LOG.ERROR(this, "isFQDNUniqueInDNS for recordType: "+recordType+" zoneType: "+zoneType +" Bad status returned from Dns service: "+ status);
				return false;
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "isFQDNUniqueInDNS for recordType: "+recordType+" zoneType: "+zoneType +" "+e.getMessage());
		}        
		return false;
	}

	public Set<String> dnsDomainNames() {
	    Set<String> m_DomainNamesSet = Collections.newSetFromMap(new ConcurrentHashMap<String, Boolean>());
		NetworkResponse response = null;
		try {
			String token = AuthManager.getInstance().getAuthToken();
			if (StringUtils.isBlank(token)) {
				LOG.DEBUG(this, "dnsDomainNames request token is null");
				
			}
			LOG.INFO(this, "get domain names request: "+DNS_DOMAIN_ENDPOINT);
			String tfToken = null;
			try {
				TrustFabricClient tfClient = TrustFabricClientFactory.getInstance();
				if (tfClient.isTokenAvailable()) {
					tfToken = tfClient.getTokenWithBearerPrefix("udns");
					LOG.INFO(DnsClient.class, "udns tf token is "+tfToken);
				} else {
					LOG.INFO(DnsClient.class, "udns tf token is unavailable");
				}
			} catch (Exception e) {
				LOG.ERROR(e, "get udns tf token error>>>"+e.getMessage());
			}
			response = NetworkUtil.call(new URL(DNS_DOMAIN_ENDPOINT), null, OpType.GET, null,
					null, null, token, tfToken, null, NetworkUtil.PROXY_TIMEOUT);
			if (response == null) {
				LOG.ERROR(this, "dnsDomaninnames response is null");
				return null;
			}
			int status = response.getStatusCode();
			String responseBody = null;

			if (status == HttpStatus.SC_NOT_FOUND) {
				LOG.INFO(this, "getDnsDomainnames not found");
				return null;
			} else if (status == HttpStatus.SC_OK) {
			    
				responseBody = response.getBody();
				parseDNSZoneResult(m_DomainNamesSet, responseBody);
			}
			
		} catch(Exception e) {
			LOG.ERROR(this, "Error Marshalling the UDns Domainnames " + e.getMessage());
		}
		LOG.DEBUG(this,Integer.toString(m_DomainNamesSet.size()));
		return m_DomainNamesSet;
	}

    public static void parseDNSZoneResult(Set<String> m_DomainNamesSet, String responseBody) {
        // use Gson for performance optimization
        JsonParser parser = new JsonParser();
        JsonArray dnsResponse = parser.parse(responseBody).getAsJsonArray();

        for(JsonElement je: dnsResponse) {
        	if(je.isJsonObject()){
        	    JsonObject ob = je.getAsJsonObject();
        	    JsonElement name = ob.get(PaasContext.getProperty("dns.zone.name","resourceName"));
        	    if(null != name){
        	        try{
        	            m_DomainNamesSet.add(name.getAsString());
        	        }catch(Exception e){
        	            LOG.DEBUG(DnsClient.class, "wrong in parse domain entry " + name.toString());
        	        }
        	    }
        	        
        	}
        }
    }

	public CNameRecord getCNamebyFQDN(String fqdn) {
		
		if (StringUtils.isBlank(fqdn)) {
			LOG.ERROR(this, "getCNameDnsRecord failed for bad fqdn: "+fqdn);
			return null;
		}
		int firstDotIndex = fqdn.indexOf('.');

		if (firstDotIndex == -1) {
			LOG.ERROR(this, "getCNameDnsRecord failed for bad fqdn: "+fqdn);
			return null;
		}

		String host = fqdn.substring(0,firstDotIndex);
		String zone = fqdn.substring(firstDotIndex+1);

		NetworkResponse response = null;
		String urlstr =  DNS_END_POINT+zone + "/recordtypes/cname/records/" + host ;
		
		try {
			String token = AuthManager.getInstance().getAuthToken();
			if (StringUtils.isBlank(token)) {
				LOG.DEBUG(this, "getCNamebyFQDN request token is null");
				
			}
			String tfToken = null;
			try {
				TrustFabricClient tfClient = TrustFabricClientFactory.getInstance();
				if (tfClient.isTokenAvailable()) {
					tfToken = tfClient.getTokenWithBearerPrefix("udns");
					LOG.INFO(DnsClient.class, "udns tf token is "+tfToken);
				} else {
					LOG.INFO(DnsClient.class, "udns tf token is unavailable");
				}
			} catch (Exception e) {
				LOG.ERROR(e, "get udns tf token error>>>"+e.getMessage());
			}
			response = NetworkUtil.call(new URL(urlstr), null, OpType.GET, 
					null, null, null, token, tfToken, null, DNS_QUERY_TIMEOUT);
			if (response == null) {
				LOG.ERROR(this, "getCNamebyFQDN for "+fqdn +". Response is null");
				return null;
			}
			int status = response.getStatusCode();
			String responseBody = null;

			if (status == HttpStatus.SC_NOT_FOUND) {
				LOG.INFO(this, "getCNameDnsRecord for "+fqdn +". No Dns record found");
				return null;
			} else if (status == HttpStatus.SC_OK || 
					status == HttpStatus.SC_ACCEPTED) {
				responseBody = response.getBody();
			} else {
				LOG.ERROR(this, "getCNameDnsRecord for "+fqdn +". Bad status returned from Dns service");
				return null;
			}

			ObjectMapper mapper = new ObjectMapper();
			CNameRecord record = null;

			try {
				record = mapper.readValue(responseBody, CNameRecord.class);
				return record;
			} catch (JsonParseException e) {
				LOG.ERROR(this, e, "getCNameDnsRecord for "+fqdn +". JsonParseException - reading ARecord");
			} catch (JsonMappingException e) {
				LOG.ERROR(this, e, "getCNameDnsRecord for "+fqdn +". JsonMappingException - reading ARecord");
			} catch (IOException e) {
				LOG.ERROR(this, e, "getCNameDnsRecord for "+fqdn +". IOException - reading ARecord");
			}

		} catch (Exception e) {
			LOG.INFO(this, e, "getCNameDnsRecord for "+fqdn +" "+e.getMessage());
		}

		return null;
	}
	
	public boolean deleteCNameRecord (String fqdn, String canonicalName) {
		
		if (StringUtils.isBlank(fqdn)) {
			LOG.ERROR(this, "getCNameDnsRecord failed for bad fqdn: "+fqdn);
			return false;
		}
		
		int firstDotIndex = fqdn.indexOf('.');

		if (firstDotIndex == -1) {
			LOG.ERROR(this, "getCNameDnsRecord failed for bad fqdn: "+fqdn);
			return false;
		}
		
		if (StringUtils.isBlank(canonicalName)) {
			LOG.ERROR(this, "deleteCNameRecord failed for bad fqdn: "+fqdn);
			return false;
		}
		
		String host = fqdn.substring(0,firstDotIndex);
		String zone = fqdn.substring(firstDotIndex+1);

		NetworkResponse response = null;
		String urlstr =  DNS_END_POINT+zone + "/recordtypes/cname/records/" + host +"/canonicalname/" +canonicalName;
		try {
			/*response = NetworkUtil.call(new URL(urlstr), null, OpType.DELETE, 
					null, null, token, null,DNS_QUERY_TIMEOUT);*/
			String tfToken = null;
			try {
				TrustFabricClient tfClient = TrustFabricClientFactory.getInstance();
				if (tfClient.isTokenAvailable()) {
					tfToken = tfClient.getTokenWithBearerPrefix("udns");
					LOG.INFO(DnsClient.class, "udns tf token is "+tfToken);
				} else {
					LOG.INFO(DnsClient.class, "udns tf token is unavailable");
				}
			} catch (Exception e) {
				LOG.ERROR(e, "get udns tf token error>>>"+e.getMessage());
			}
			String token = null;
			if (StringUtils.isBlank(tfToken)) {
				token = AuthManager.getInstance().getAuthToken();
			}
			if (StringUtils.isBlank(tfToken) && StringUtils.isBlank(token)) {
				LOG.ERROR(this, "removeCname for fqdn: "+fqdn+" canonicalname: "+canonicalName+" authentication token is unavailable");
				return false;
			}
			response = NetworkUtil.performUDNS(urlstr, null,
                    OpType.DELETE, null, null, null, token, tfToken, null,
                    DNS_QUERY_TIMEOUT, null);
			if (response == null) {
				LOG.ERROR(this, "removeCname for fqdn: "+fqdn+" canonicalname: "+canonicalName+" response is null");
				return false;
			}

			int status = response.getStatusCode();
			String responseBody = null;
			
			if ((status == HttpStatus.SC_OK || 
					status == HttpStatus.SC_ACCEPTED)) {
				responseBody = response.getBody();
				LOG.DEBUG(this, "removeCName was accepted - " +responseBody);
				return true;
			} else if (status == HttpStatus.SC_NOT_FOUND || (StringUtils.isNotBlank(response.getBody()) 
					&& response.getBody().indexOf("CNAME record not found") >= 0)){
				LOG.DEBUG(this, "removeCname for fqdn: "+fqdn+" canonicalname: "+canonicalName+" Failed: Status returned from Dns service"+ status);
				return true;
			} else {
				LOG.ERROR(this, "removeCName for fqdn: "+fqdn+" canonicalname: "+canonicalName+" Failed: Status returned from Dns service"+ status);	
				return false;
			}

		} catch (Exception e) {
			LOG.ERROR(this, e, "removeCName for fqdn: "+fqdn+" canonicalname: "+canonicalName+" Failed: "+e.getMessage());
		}
		
		return false;
	}
	
	public boolean createCNameRecord (String fqdn, String canonicalName) {
        
        if (StringUtils.isBlank(fqdn)) {
            LOG.ERROR(this, "createCNameRecord failed for bad fqdn: "+fqdn);
            return false;
        }
        
        int firstDotIndex = fqdn.indexOf('.');

        if (firstDotIndex == -1) {
            LOG.ERROR(this, "createCNameRecord failed for bad fqdn: "+fqdn);
            return false;
        }
        
        if (StringUtils.isBlank(canonicalName)) {
            LOG.ERROR(this, "Canonical name cannot be empty for: "+fqdn);
            return false;
        }
        
        String host = fqdn.substring(0,firstDotIndex);
        String zone = fqdn.substring(firstDotIndex+1);

        NetworkResponse response = null;
        String urlstr =  DNS_END_POINT+zone + "/recordtypes/cname/records/" + host;
        JSONObject request = new JSONObject();
        request.put("canonicalName", canonicalName);       
                
        try {
            StringEntity httpEntity = null;
            if (request != null){          
                httpEntity = new StringEntity(request.toString(), "UTF-8");        
                httpEntity.setContentType("application/json");
            }

	        String tfToken = null;
	        try {
		        TrustFabricClient tfClient = TrustFabricClientFactory.getInstance();
		        if (tfClient.isTokenAvailable()) {
			        tfToken = tfClient.getTokenWithBearerPrefix("udns");
			        LOG.INFO(DnsClient.class, "udns tf token is "+tfToken);
		        } else {
			        LOG.INFO(DnsClient.class, "udns tf token is unavailable");
		        }
	        } catch (Exception e) {
		        LOG.ERROR(e, "get udns tf token error>>>"+e.getMessage());
	        }
            String token = null;
            if (StringUtils.isBlank(tfToken)) {
                token = AuthManager.getInstance().getAuthToken();
            }
            if (StringUtils.isBlank(tfToken) && StringUtils.isBlank(token)) {
                LOG.ERROR(this, "createCname for fqdn: "+fqdn+" canonicalname: "+canonicalName+" authentication token is unavailable");
                return false;
            }
            response = NetworkUtil.performUDNS(urlstr, httpEntity,
                    OpType.POST, null, null, null, token, tfToken, null,
                    DNS_QUERY_TIMEOUT, null);
            if (response == null) {
                LOG.ERROR(this, "createCname for fqdn: "+fqdn+" canonicalname: "+canonicalName+" response is null");
                return false;
            }

            int status = response.getStatusCode();
            String responseBody = null;
            
            if ((status == HttpStatus.SC_OK || 
                    status == HttpStatus.SC_ACCEPTED)) {
                responseBody = response.getBody();
                LOG.DEBUG(this, "createCname was accepted - " +responseBody);
                return true;
            } else if (status == HttpStatus.SC_NOT_FOUND || (StringUtils.isNotBlank(response.getBody()) 
                    && response.getBody().indexOf("CNAME record not found") >= 0)){
                LOG.DEBUG(this, "createCname for fqdn: "+fqdn+" canonicalname: "+canonicalName+" Failed: Status returned from Dns service"+ status);
                return true;
            } else {
                LOG.ERROR(this, "createCname for fqdn: "+fqdn+" canonicalname: "+canonicalName+" Failed: Status returned from Dns service"+ status);    
                return false;
            }

        } catch (Exception e) {
            LOG.ERROR(this, e, "createCname for fqdn: "+fqdn+" canonicalname: "+canonicalName+" Failed: "+e.getMessage());
        }
        
        return false;
    }
	
	public boolean reverseZonebySubnetExists(String subnet) {
		
		if (StringUtils.isBlank(subnet)) {
			LOG.ERROR(this, "Subnet cannot be null: "+subnet);
			return false;
		}
		try {
			String token = AuthManager.getInstance().getAuthToken();
			if (StringUtils.isBlank(token)) {
				LOG.DEBUG(this, "reverseZonebySubnetExists request token is null");
				
			}
			SubnetUtils su = new SubnetUtils(subnet);
			//make sure the netmask is 24; udns only supports /24 as of now
			if (!StringUtils.equalsIgnoreCase("255.255.255.0", su.getInfo().getNetmask())) {
				LOG.ERROR(this, subnet+": is not /24. Only /24 subnets are supported");
				return false;
			}
			String addr = su.getInfo().getNetworkAddress();		
			String reverseZonename = constructReverseZonename(addr);
			LOG.DEBUG(this, reverseZonename);
			NetworkResponse response = null;
			String urlstr =  DNS_END_POINT+reverseZonename;
			String tfToken = null;
			try {
				TrustFabricClient tfClient = TrustFabricClientFactory.getInstance();
				if (tfClient.isTokenAvailable()) {
					tfToken = tfClient.getTokenWithBearerPrefix("udns");
					LOG.INFO(DnsClient.class, "udns tf token is "+tfToken);
				} else {
					LOG.INFO(DnsClient.class, "udns tf token is unavailable");
				}
			} catch (Exception e) {
				LOG.ERROR(e, "get udns tf token error>>>"+e.getMessage());
			}
			response = NetworkUtil.call(new URL(urlstr), null, OpType.GET, 
					null, null, null, token, tfToken, null, DNS_QUERY_TIMEOUT);
			if (response == null) {
				LOG.ERROR(this, "getZone for "+reverseZonename +". Response is null");
				return false;
			}
			int status = response.getStatusCode();
			String respBody = response == null ? null : response.getBody();
			if (status == HttpStatus.SC_NOT_FOUND) {
				LOG.INFO(this, "getZone for "+reverseZonename +". No Dns record found");
				return false;
			} else if (status == HttpStatus.SC_OK || 
					status == HttpStatus.SC_ACCEPTED) {
				return true;
			} else {
				LOG.ERROR(this, "getZone for "+reverseZonename +". Bad status returned from Dns service; "+respBody);
				return false;
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "Failed to get Zone for subnet: "+subnet+e.getMessage());
		}
		return false;
	}
	
	private String constructReverseZonename(String addr) throws UnknownHostException {
		if (addr == null || StringUtils.isBlank(addr)) {
			return null;
		}
		String reverseZoneName = ReverseMap.fromAddress(addr).toString();
		reverseZoneName = reverseZoneName.substring(reverseZoneName.indexOf('.')+1,reverseZoneName.length());
		if(StringUtils.endsWith(reverseZoneName, ".")){
			return reverseZoneName.substring(0,reverseZoneName.lastIndexOf("."));
		}
		return reverseZoneName;
	}
}
