package com.ebay.cloud.reparo.jira;

import java.net.URI;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Set;

import javax.net.ssl.HttpsURLConnection;

import org.apache.commons.lang3.StringUtils;
import org.apache.http.HttpEntity;
import org.apache.http.entity.StringEntity;
import org.apache.xml.security.utils.Base64;
import org.codehaus.jettison.json.JSONArray;
import org.codehaus.jettison.json.JSONException;
import org.codehaus.jettison.json.JSONObject;

import com.atlassian.httpclient.api.HttpClient;
import com.atlassian.httpclient.api.Request;
import com.atlassian.jira.rest.client.api.AuthenticationHandler;
import com.atlassian.jira.rest.client.api.JiraRestClient;
import com.atlassian.jira.rest.client.api.domain.Issue;
import com.atlassian.jira.rest.client.api.domain.SearchResult;
import com.atlassian.jira.rest.client.api.domain.input.ComplexIssueInputFieldValue;
import com.atlassian.jira.rest.client.api.domain.input.IssueInput;
import com.atlassian.jira.rest.client.api.domain.input.IssueInputBuilder;
import com.atlassian.jira.rest.client.auth.BasicHttpAuthenticationHandler;
import com.atlassian.jira.rest.client.internal.async.AsynchronousJiraRestClientFactory;
import com.atlassian.jira.rest.client.internal.json.gen.IssueInputJsonGenerator;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.util.DateUtil;
import com.ebay.cloud.reparo.util.EntityUtil;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.LoginSSO;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.util.NetworkUtil.NetworkResponse;
import com.ebay.cloud.reparo.util.NetworkUtil.OpType;

import net.oauth.OAuth;
import net.oauth.OAuthAccessor;
import net.oauth.OAuthConsumer;
import net.oauth.OAuthMessage;
import net.oauth.OAuthServiceProvider;
import net.oauth.ParameterStyle;
import net.oauth.client.OAuthClient;
import net.oauth.http.HttpMessage;
import net.oauth.signature.RSA_SHA1;



import java.net.URLEncoder;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.SecureRandom;
import java.security.Signature;
import java.security.spec.PKCS8EncodedKeySpec;
import java.text.SimpleDateFormat;
import java.util.Collection;
import java.util.TreeMap;
import com.google.api.client.http.GenericUrl;
import com.google.api.client.util.SecurityUtils;
import com.google.api.client.util.escape.PercentEscaper;


public class JiraClient {
	private static volatile JiraClient instance;

    private JiraRestClient m_client = null;

    private static int JIRA_SLA_DAYS = PaasContext.getIntProperty("jira.sla.days", 7);
    private static String JIRA_JQL_OPEN = PaasContext.getProperty("jira.search.open");
    private static String JIRA_JQL_OPEN_LABEL = PaasContext.getProperty("jira.search.open.label");
    private static String JIRA_JQL_OPEN_SUMMARY = PaasContext.getProperty("jira.search.open.summary");
    private static String JIRA_JQL_SUMMARY_LABEL = PaasContext.getProperty("jira.search.summary.label");
    private static String JIRA_JQL_SUPPORT = PaasContext.getProperty("jira.search.support");
    private static String JIRA_JQL_RECENT = PaasContext.getProperty("jira.search.recent");
    private static Set<String> SEARCH_FIELDS = new HashSet<String>(PaasContext.getListProperty("jira.search.fields"));
    
    private String baseUrl = PaasContext.getProperty("jira.uri");
    private String SERVLET_BASE_URL = "/plugins/servlet";
    private OAuthAccessor accessor = null; 
    private String privateKey = PaasContext.getProperty("jira.oauth.privatekey");
    private String consumerKey = PaasContext.getProperty("jira.oauth.consumerkey");
    
    private final static int MAX_SUMMARY = 250;
    private final static String JIRA_DATE_FORMAT = "yyyy-MM-dd'T'HH:mm:ss.SSSZ";

    public enum TYPES {
        ALLPROV, CLDINFRA, COMP, DPE, FE, GPS, ILCM, MOPS, PROV, CLCM, NSE, INFRAOPS, TESS
    };

	public static JiraClient getJiraClient() throws Exception {
		if (instance == null) {
			synchronized (JiraClient.class) {
				if (instance == null) {
					instance = new JiraClient();
				}
			}
		}
		return instance;
	}

	public static class FinderJIRAOAuthHelper {
	      private static final SecureRandom RANDOM = new SecureRandom();
	      private static final PercentEscaper ESCAPER = new PercentEscaper("-_.~", false);
	 
	      /**	       
	       * @param httpsType
	       * @param httpsURL
	       * @param privateKey
	       * @param accessToken
	       * @param verificationCode
	       * @return
	       * @throws Exception
	       */
	    public static String getOAuthAuthorizationHeader(String httpsType, String httpsURL, String privateKey, String accessToken, String verificationCode, String consumerKey) throws Exception {
	 
	        String signatureMethod = "RSA-SHA1";
	        Long timestamp = System.currentTimeMillis() / 1000;
	        String nonce = Long.toHexString(Math.abs(RANDOM.nextLong()));
	         
	        String dataToSign = getDataToSign(
	                httpsType, new GenericUrl(httpsURL),
	                accessToken, verificationCode,
	                consumerKey, signatureMethod,
	                nonce, ""+timestamp
	                );
	         
	        String signature = signDataWithPrivateKey(dataToSign, privateKey);
	        
	        // Each parameter in the header is needed.
	        String header = "OAuth ";
	        header = header + "oauth_signature=\""+URLEncoder.encode(signature, "UTF-8")+"\"";
	        header = header + ", ";
	        header = header + "oauth_token=\""+accessToken+"\"";
	        header = header + ", ";
	        header = header + "oauth_verifier=\""+verificationCode+"\"";
	        header = header + ", ";
	        header = header + "oauth_consumer_key=\""+consumerKey+"\"";
	        header = header + ", ";
	        header = header + "oauth_signature_method=\""+signatureMethod+"\"";
	        header = header + ", ";
	        header = header + "oauth_nonce=\""+nonce+"\"";
	        header = header + ", ";
	        header = header + "oauth_timestamp=\""+timestamp+"\"";
	         
	        return header;
	         
	    }
	 
	    private static String signDataWithPrivateKey(String dataToSign, String privateKeyToSignWith) throws Exception {
	        Signature signer = SecurityUtils.getSha1WithRsaSignatureAlgorithm();
	         
	        byte[] privateBytes = com.google.api.client.repackaged.org.apache.commons.codec.binary.Base64.decodeBase64(privateKeyToSignWith);
	        PKCS8EncodedKeySpec keySpec = new PKCS8EncodedKeySpec(privateBytes);
	        KeyFactory kf = KeyFactory.getInstance("RSA");
	        PrivateKey privateKey = kf.generatePrivate(keySpec);
	         
	        byte[] data = com.google.api.client.util.StringUtils.getBytesUtf8(dataToSign);
	         
	        return com.google.api.client.repackaged.org.apache.commons.codec.binary.Base64.encodeBase64String(SecurityUtils.sign(signer, privateKey, data));
	    }
	 
	    private static String getDataToSign(
	            String requestMethod, GenericUrl requestUrl,
	            String token, String verifier,
	            String consumerKey, String signatureMethod, String nonce, String timestamp)
	          throws GeneralSecurityException {
	        // oauth_* parameters (except oauth_signature)
	        TreeMap<String, String> parameters = new TreeMap<String, String>();
	        putParameter(parameters, "oauth_token", token);
	        putParameter(parameters, "oauth_verifier", verifier);
	        putParameter(parameters, "oauth_consumer_key", consumerKey);
	        putParameter(parameters, "oauth_signature_method", signatureMethod);
	        putParameter(parameters, "oauth_nonce", nonce);
	        putParameter(parameters, "oauth_timestamp", timestamp);
	        // parse request URL for query parameters
	        for (Map.Entry<String, Object> fieldEntry : requestUrl.entrySet()) {
	          Object value = fieldEntry.getValue();
	          if (value != null) {
	            String name = fieldEntry.getKey();
	            if (value instanceof Collection<?>) {
	              for (Object repeatedValue : (Collection<?>) value) {
	                putParameter(parameters, name, repeatedValue);
	              }
	            } else {
	              putParameter(parameters, name, value);
	            }
	          }
	        }
	        // normalize parameters
	        StringBuilder parametersBuf = new StringBuilder();
	        boolean first = true;
	        for (Map.Entry<String, String> entry : parameters.entrySet()) {
	          if (first) {
	            first = false;
	          } else {
	            parametersBuf.append('&');
	          }
	          parametersBuf.append(entry.getKey());
	          String value = entry.getValue();
	          if (value != null) {
	            parametersBuf.append('=').append(value);
	          }
	        }
	        String normalizedParameters = parametersBuf.toString();
	        // normalize URL, removing any query parameters and possibly port
	        GenericUrl normalized = new GenericUrl();
	        String scheme = requestUrl.getScheme();
	        normalized.setScheme(scheme);
	        normalized.setHost(requestUrl.getHost());
	        normalized.setPathParts(requestUrl.getPathParts());
	        int port = requestUrl.getPort();
	        if ("http".equals(scheme) && port == 80 || "https".equals(scheme) && port == 443) {
	          port = -1;
	        }
	        normalized.setPort(port);
	        String normalizedPath = normalized.build();
	        // signature base string
	        StringBuilder buf = new StringBuilder();
	        buf.append(escape(requestMethod)).append('&');
	        buf.append(escape(normalizedPath)).append('&');
	        buf.append(escape(normalizedParameters));
	        String signatureBaseString = buf.toString();
	         
	        return signatureBaseString;
	      }
	 
	 
	    private static void putParameter(TreeMap<String, String> parameters, String key, Object value) {
	      parameters.put(escape(key), value == null ? null : escape(value.toString()));
	    }
	     
	    public static String escape(String value) {
	        return ESCAPER.escape(value);
	      }
	}
	
    private JiraClient() throws Exception {
        if (!PaasContext.getBooleanProperty("jira.enable", true)) {
            return;
        }

        final AsynchronousJiraRestClientFactory factory = new AsynchronousJiraRestClientFactory();
        final URI jiraServerUri = new URI(PaasContext.getProperty("jira.uri"));

        AuthenticationHandler authHandler = null;
        if (PaasContext.getBooleanProperty("jira.sso.enable", true)) {
        	HttpsURLConnection sso = null;
        	try {
        		sso = LoginSSO.loginSSOConnection(
                PaasContext.getProperty("jira.uri"), 
                PaasContext.getProperty("jira.username"), 
                PaasContext.getProperty("jira.password"));
            if (sso == null) {
                throw new Exception("Failure generating Jira SSO headers.");
            }
            authHandler = new JiraAuthentication(sso.getRequestProperty("Referer"), 
                sso.getRequestProperty("Cookie"));
        	}finally {
        		try {
	        		if(sso!=null) {
	        			sso.disconnect();
	        		}
        		}catch(Exception ignore) {}
        	}
        } else if (PaasContext.getBooleanProperty("jira.oauth.enable", false)) {
            LOG.INFO(this, "Jira oauth is enabled");
            
            authHandler = new AuthenticationHandler() {

                @Override
                public void configure(Request.Builder request) {
                    
                    try {
						/*
			String verificationcode = PaasContext.getProperty("jira.oauth.verificationcode");
                        String assessToken = PaasContext.getProperty("jira.oauth.accesskey");
                        String oauth_auth = FinderJIRAOAuthHelper.getOAuthAuthorizationHeader(request.build().getMethod().toString(), request.build().getUri().toString(), privateKey, assessToken, verificationcode, consumerKey);
                        request.setHeader("Authorization", oauth_auth );    
			*/                   
			
			String accessHeader = "Bearer " + PaasContext.getProperty("jira.access.token");
                        request.setHeader("Authorization", accessHeader ); 
                    } catch (Exception e) {
			LOG.ERROR(this, "could not get jira access token");
                        e.printStackTrace();
                    }

                }

            };
        } else {
            authHandler = new BasicHttpAuthenticationHandler(
                PaasContext.getProperty("jira.username"), PaasContext.getProperty("jira.password"));
        }

//        if (PaasContext.getBooleanProperty("jira.timeout.enable", true)) {
//            final HttpClient httpClient = new TimeoutHttpClientFactory().createClient(jiraServerUri, 
//                authHandler);
//            m_client = factory.create(jiraServerUri, httpClient);
//        } else {
//            m_client = factory.create(jiraServerUri, authHandler);
//        }
        m_client = factory.create(jiraServerUri, authHandler);
    }
    private String getAccessTokenUrl()
    {
        return baseUrl + SERVLET_BASE_URL + "/oauth/access-token";
    }
    private String getRequestTokenUrl()
    {
        return  baseUrl + SERVLET_BASE_URL + "/oauth/request-token";
    }
    public String getAuthorizeUrlForToken(String token)
    {
        return getAuthorizeUrl() + "?oauth_token=" + token;
    }
    private String getAuthorizeUrl() {return baseUrl + SERVLET_BASE_URL + "/oauth/authorize";}
    
	public boolean checkHealth() {
        if (m_client == null) {
            return true;
        }

		try {
            final int buildNumber = m_client.getMetadataClient().getServerInfo().claim().getBuildNumber();
            LOG.DEBUG(this, "Jira appears healthy, build: " + buildNumber);
            return true;
		} catch (Throwable e) {
			LOG.ERROR(this, e, "Failure querying for Jira build number.");
		}
        return false;
	}

	public EntityResult findOpenTickets(final String project) {
        String query = String.format(JIRA_JQL_OPEN, project);
        EntityResult r = findTickets(query, false);
        LOG.DEBUG(this, 
            "Jira Open Tickets: " + ((r == null) ? "null" : r.getTotalNum()) +
            " for " + query);
        return r;
    }
	
	public EntityResult findOpenTicketsWithLabel(final String label) {
        String query = String.format(JIRA_JQL_OPEN_LABEL, label);
        EntityResult r = findTickets(query, false);
        LOG.DEBUG(this, 
            "Jira Open Tickets: " + ((r == null) ? "null" : r.getTotalNum()) +
            " for " + query);
        return r;
    }
	
	public EntityResult findOpenTicketsWithKeyword(final TYPES type, final String key) {		
        String query = String.format(JIRA_JQL_OPEN_SUMMARY, type, key);
        EntityResult r = findTickets(query, true);
        LOG.DEBUG(this, 
            "Jira Open Tickets: " + ((r == null) ? "null" : r.getTotalNum()) +
            " for " + query);
        return r;
    }
	
	public EntityResult findAllOpenTicketsWithKeyword(final TYPES type, final String key) {		
        String query = String.format(JIRA_JQL_OPEN_SUMMARY, type, key);
        EntityResult r = findTicketsWithoutFilter(query);
        LOG.DEBUG(this, 
            "Jira Open Tickets: " + ((r == null) ? "null" : r.getTotalNum()) +
            " for " + query);
        return r;
    }
	
	public EntityResult findTicketsWithKeywordAndLabel(final TYPES type, final String key, final String label) {		
        String query = String.format(JIRA_JQL_SUMMARY_LABEL, type, key, label);
        EntityResult r = findTicketsWithoutFilter(query);
        LOG.DEBUG(this, 
            "Jira Open Tickets: " + ((r == null) ? "null" : r.getTotalNum()) +
            " for " + query);
        return r;
    }

	public EntityResult findSupportTickets(final String project) {
        String query = String.format(JIRA_JQL_SUPPORT, project);
        EntityResult r = findTickets(query, true);
        LOG.DEBUG(this, 
            "Jira Support Tickets: " + ((r == null) ? "null" : r.getTotalNum()) +
            " for " + query);
        return r;
    }
	
	public int openDays(final String id) {
		try {
			final List<JSONObject> issues = searchJql("key=" + id, 1);
			for (JSONObject issue : issues) {
				String status = getNestedString(issue.optJSONObject("fields"), "status", "name");
				if ("resolved".equalsIgnoreCase(status) || "closed".equalsIgnoreCase(status) || "cancelled".equalsIgnoreCase(status)) {
					return -1;
				}
			}
			for (JSONObject issue : issues) {
				JSONObject fields = issue.optJSONObject("fields");
				if (fields != null && !fields.isNull("created")) {
					Calendar created = parseJiraDate(fields.optString("created"));
					if (created != null) {
						return (int) ((new Date().getTime() - created.getTimeInMillis()) / (1000 * 60 * 60 * 24));
					}
					return -2;
				}
			}
		} catch (Exception e) {
			LOG.ERROR(this, "Failure querying Jira open days for " + id + ": " + e.getMessage());
		}
		return -2;
	}

	/**
	 * Cloud removed /rest/api/2/search (used by JRJC searchJql), so this calls POST /rest/api/3/search/jql,
	 * which pages with nextPageToken and returns no total count.
	 */
	private List<JSONObject> searchJql(String jql, int maxResults) throws Exception {
		final List<JSONObject> issues = new ArrayList<JSONObject>();
		final String url = PaasContext.getProperty("jira.uri") + "/rest/api/3/search/jql";
		String nextPageToken = null;
		while (issues.size() < maxResults) {
			JSONObject request = new JSONObject();
			request.put("jql", jql);
			request.put("fields", new JSONArray(SEARCH_FIELDS));
			request.put("maxResults", Math.min(100, maxResults - issues.size()));
			if (nextPageToken != null) {
				request.put("nextPageToken", nextPageToken);
			}
			StringEntity entity = new StringEntity(request.toString(), "UTF-8");
			entity.setContentType("application/json");
			final NetworkResponse resp = NetworkUtil.performJiraRequest(url, OpType.POST, entity,
				NetworkUtil.JIRA_TIMEOUT, true);
			if (resp == null) {
				throw new Exception("Jira search timed out: " + jql);
			}
			if (resp.getStatusCode() != 200) {
				throw new Exception("Jira search failed [" + resp.getStatusCode() + "] " + resp.getBody());
			}
			final JSONObject body = new JSONObject(resp.getBody());
			final JSONArray page = body.optJSONArray("issues");
			if (page == null || page.length() == 0) {
				break;
			}
			for (int i = 0; i < page.length() && issues.size() < maxResults; i++) {
				issues.add(page.getJSONObject(i));
			}
			nextPageToken = body.isNull("nextPageToken") ? null : body.optString("nextPageToken", null);
			if (body.optBoolean("isLast", true) || StringUtils.isBlank(nextPageToken)) {
				break;
			}
		}
		return issues;
	}

	private Entity toEntity(JSONObject issue) throws JSONException {
		Entity e = new Entity(Entity.TRACE_SERVICE, "find", "unknown");
		e.set("jira_id", issue.getString("key"));
		JSONObject fields = issue.optJSONObject("fields");
		if (fields == null) {
			return e;
		}
		String reporter = getNestedString(fields, "reporter", "displayName");
		if (reporter != null) {
			e.set("reporter", reporter);
		}
		String assignee = getNestedString(fields, "assignee", "displayName");
		if (assignee != null) {
			e.set("assignee", assignee);
		}
		e.set("title", fields.isNull("summary") ? null : fields.optString("summary"));
		String status = getNestedString(fields, "status", "name");
		if (status != null) {
			e.set("status", status);
		}
		String type = getNestedString(fields, "issuetype", "name");
		if (type != null) {
			e.set("type", type);
		}
		Calendar created = fields.isNull("created") ? null : parseJiraDate(fields.optString("created"));
		if (created != null) {
			e.set("created", DateUtil.format(created));
			created.add(Calendar.DATE, JIRA_SLA_DAYS);
			e.set("sladate", DateUtil.format(created));
		}
		Calendar updated = fields.isNull("updated") ? null : parseJiraDate(fields.optString("updated"));
		if (updated != null) {
			e.set("updated", DateUtil.format(updated));
		}
		return e;
	}

	private static String getNestedString(JSONObject parent, String key, String child) {
		if (parent == null || parent.isNull(key)) {
			return null;
		}
		JSONObject obj = parent.optJSONObject(key);
		if (obj == null || obj.isNull(child)) {
			return null;
		}
		return obj.optString(child, null);
	}

	private static Calendar parseJiraDate(String value) {
		if (StringUtils.isBlank(value)) {
			return null;
		}
		try {
			Calendar cal = Calendar.getInstance();
			cal.setTime(new SimpleDateFormat(JIRA_DATE_FORMAT).parse(value));
			return cal;
		} catch (Exception e) {
			return null;
		}
	}

	public EntityResult findRecentTickets(final String project, int days) {
        String query = String.format(JIRA_JQL_RECENT, project, days);
        EntityResult r = findTickets(query, false);
        LOG.DEBUG(this, 
            "Jira Open Tickets: " + ((r == null) ? "null" : r.getTotalNum()) +
            " for " + query);
        return r;
    }

	private EntityResult findTickets(String query, boolean assetOnly) {
        if (m_client == null) {
            return null;
        }

		try {
            // Query for all REMEDIATE issues
            final List<JSONObject> issues = searchJql(query, PaasContext.getIntProperty("jira.maxTickets", 500));
            List<Entity> entities = new ArrayList<Entity>();
            for (JSONObject issue : issues) {
                Entity e = toEntity(issue);

                // Verify the title contains the RACK and ASSET or not a ticket we can use            
                if (EntityUtil.assignRackAndAsset(e, assetOnly, false)) {
                    entities.add(e);
                } else {
                    LOG.DEBUG(this, "Ignoring ticket malformed: " + 
                        e.get("jira_id"));
                }
            
            }

            return new EntityResult(entities);

		} catch (Throwable e) {
			LOG.ERROR(this, "Failure querying for open Jira tickets: " + e.getMessage());
		}

        return null;
	}
	
	private EntityResult findTicketsWithoutFilter(String query) {
        if (m_client == null) {
            return null;
        }

		try {
            // Query for all REMEDIATE issues
            final List<JSONObject> issues = searchJql(query, PaasContext.getIntProperty("jira.maxTickets", 500));
            List<Entity> entities = new ArrayList<Entity>();
            for (JSONObject issue : issues) {
                entities.add(toEntity(issue));
                
            
            }

            return new EntityResult(entities);

		} catch (Throwable e) {
			LOG.ERROR(this, "Failure querying for open Jira tickets: " + e.getMessage());
		}

        return null;
	}
	
	public String createNSETicket(final String rackid, 
	        final String assetid, final String mac,  
	        final String title, final String description, final String user) 
	        throws Exception {
	        if (m_client == null) {
	            return null;
	        }

	        LOG.DEBUG(this, "Create " + TYPES.NSE.toString() + " Jira ticket: RACK:" + 
	            rackid + " " + assetid);
	        try {
	            StringBuilder summary = new StringBuilder();
	            summary.append("Remediation");
	            if (user != null) {
	                summary.append(" (user ").append(user).append(")");
	            } else {
	                summary.append(" (automated)");
	            }
	            if (!StringUtils.isBlank(rackid)) {
	                summary.append(" RACK:").append(rackid);
	            }
	            summary.append(" ").append(assetid);
	            if (!StringUtils.isBlank(mac)) {
	                summary.append(" Mac:").append(mac);
	            }
	            summary.append(" ").append(title);

	            String jsummary = summary.toString();
	            if (jsummary.length() > MAX_SUMMARY) {
	                jsummary = jsummary.substring(0, MAX_SUMMARY);
	            }

	            // Default IssueType 1 == Bug, 3 == Task, 46 == Support, 48 == UserStory 
	            long issuetype = 3L;
	            
	            IssueInputBuilder builder = new IssueInputBuilder(TYPES.NSE.toString(),
	                issuetype, jsummary);
	            
	            builder.setDescription(description);
	            
	            addField(builder, "priority", "2", "P1", false);
	            
	            final IssueInput input = builder.build();
	            LOG.DEBUG(this, "Creating JIRA: " + jsummary);

	            final String issueKey = createIssueV3(input);
	            LOG.INFO(this, "Jira ticket: " + issueKey + 
	                " created: RACK:" + rackid + " " + assetid);
	            return issueKey;
	            
	        } catch (Throwable e) {
				LOG.ERROR(this, "Failure creating Jira ticket: RACK:" + 
	                rackid + " " + assetid + ". Error: " + e.getMessage());
			}

	        return null;
	    }

	public String createTicket(final TYPES type, final String rackid, 
        final String assetid, final String ip, final String cos, 
        final String title, final String description, final String user) 
        throws Exception {
        if (m_client == null) {
            return null;
        }

        // Jira service type enabled?
        if (!PaasContext.getBooleanProperty("jira.ticket." + type.toString() + ".enable", false)) {
            return null;
        }

        LOG.DEBUG(this, "Create " + type.toString() + " Jira ticket: RACK:" + 
            rackid + " " + assetid);
        try {
            StringBuilder summary = new StringBuilder();
            summary.append("Remediation");
            if (user != null) {
                summary.append(" (user ").append(user).append(")");
            } else {
                summary.append(" (automated)");
            }
            if (!StringUtils.isBlank(rackid)) {
                summary.append(" RACK:").append(rackid);
            }
            summary.append(" ").append(assetid);
            if (!StringUtils.isBlank(ip) && !"undefined".equalsIgnoreCase(ip)) {
                summary.append(" ").append(ip);
            }
            summary.append(" ").append(title);

            String jsummary = summary.toString();
            if (jsummary.length() > MAX_SUMMARY) {
                jsummary = jsummary.substring(0, MAX_SUMMARY);
            }

            // Default IssueType 1 == Bug, 46 == Support
            long issuetype = PaasContext.getLongProperty("jira.ticket." + 
                type.toString() + ".issuetype", 46L);
            IssueInputBuilder builder = new IssueInputBuilder(type.toString(),
                issuetype, jsummary);
            builder.setDescription(description);

            // Support tickets don't have the following
            if (issuetype == 1L) {
                //Severity (bug) is required.  3-Average (14303)
                addField(builder, "customfield_11592", "14303", "3-Average", false);

                //Where Found (bug) is required. (Production = 14311 : QA = 14307)
                addField(builder, "customfield_11571", "14311", "Production", false);

                //How Found (bug) is required. (14316)
                addField(builder, "customfield_11640", "14316", "Monitoring", false);

                //When Found is required. (14323)
                addField(builder, "customfield_11467", "14323", "Post-Release", false);

                //Category (bug) is required. (14335)
                addField(builder, "customfield_11443", "14335", "Unknown", true);
            }
            
            if(StringUtils.equals(type.toString(), "COMP")) {
            	addField(builder, "components", PaasContext.getProperty("jira.ticket." + type.toString() + ".components", "31219"), "Stratus", true);
            }

            //Domain is required. (22242)
//            addField(builder, "customfield_10192", 
//                PaasContext.getProperty("jira.ticket." + type.toString() + 
//                    ".customfield_10192", "22242"), 
//                "Global Cloud Services", false);
//            //Dedicated Team is required. (18080)
//            addField(builder, "customfield_10193", 
//                PaasContext.getProperty("jira.ticket." + type.toString() + 
//                    ".customfield_10193", "18080"), 
//                "Cloud Engineering", false);

            final IssueInput input = builder.build();
            LOG.DEBUG(this, "Creating JIRA: " + jsummary);

            final String issueKey = createIssueV3(input);
            LOG.INFO(this, "Jira ticket: " + issueKey + 
                " created: RACK:" + rackid + " " + assetid);
            return issueKey;
        } catch (Throwable e) {
			LOG.ERROR(this, "Failure creating Jira ticket: RACK:" + 
                rackid + " " + assetid + ". Error: " + e.getMessage());
		}

        return null;
    }
	
	
	
	public String createInfraOpsTicket(final String rackid, final String assetid, final String title, final String description) 
	        throws Exception {
	        if (m_client == null) {
	            return null;
	        }
	        LOG.DEBUG(this, "createInfraOpsTicket: RACK:" + 
	            rackid + " " + assetid);
	        try {
	            String jsummary = title;
	            if (jsummary.length() > MAX_SUMMARY) {
	                jsummary = jsummary.substring(0, MAX_SUMMARY);
	            }

	            // Default IssueType 46 == Support
	            long issuetype = 46L;
	            IssueInputBuilder builder = new IssueInputBuilder(TYPES.INFRAOPS.toString(),
	                issuetype, jsummary);
	            builder.setDescription(description);	            
	            final IssueInput input = builder.build();
	            LOG.DEBUG(this, "Creating JIRA: " + jsummary);

	            final String issueKey = createIssueV3(input);
	            LOG.INFO(this, "Jira ticket: " + issueKey + 
	                " created: RACK:" + rackid + " " + assetid);
	            return issueKey;
	        } catch (Throwable e) {
				LOG.ERROR(this, "Failure creating Jira ticket: RACK:" + 
	                rackid + " " + assetid + ". Error: " + e.getMessage());
			}

	        return null;
	    }
	
	
	
	public String createTechRefreshTicket(final TYPES type, final String title, final String description, 
			final String user) throws Exception {

		if (m_client == null) {
			return null;
		}
		// Jira service type enabled?
		if (!PaasContext.getBooleanProperty("jira.ticket." + type.toString() + ".enable", false)) {
			return null;
		}
		try {
			StringBuilder summary = new StringBuilder();
			summary.append("TechRefresh");
			if (user != null) {
				summary.append(" (user: ").append(user).append(") ");
			}
			summary.append(title);

			String jsummary = summary.toString();
			if (jsummary.length() > MAX_SUMMARY) {
				jsummary = jsummary.substring(0, MAX_SUMMARY);
			}

			// IssueType 46 == Support
			long issuetype = PaasContext.getLongProperty("jira.ticket." + type.toString() + ".issuetype", 46L);
			IssueInputBuilder builder = new IssueInputBuilder(type.toString(), issuetype, jsummary);
			builder.setDescription(description);

			if (StringUtils.equals(type.toString(), "CLDINFRA")) {
				addField(builder, "components", PaasContext.getProperty("jira.ticket." + type.toString()+ ".components", 
						"36458"), "TechRefresh", true);
			}
			if (StringUtils.equals(type.toString(), "MOPS")) {
				addField(builder, "components", PaasContext.getProperty("jira.ticket." + type.toString()+ ".components", 
						"36460"), "TechRefresh", true);
			}

			// set default assignee (Jira Cloud accountId)
			setAssigneeAccountId(builder, PaasContext.getProperty("jira.ticket." + type.toString() + ".default.assignee", ""));

			addField(builder, "priority", "3", "P2", false);

			// Add a label
			builder.setFieldValue("labels", Arrays.asList(PaasContext.getProperty("jira.ticket.techrefresh.label", 
					"TechRefresh")));
			
			final IssueInput input = builder.build();
			LOG.DEBUG(this, "Creating JIRA: " + jsummary);

			final String issueKey = createIssueV3(input);
			LOG.INFO(this, "Jira ticket: " + issueKey + " created.");
			return issueKey;

		} catch (Throwable e) {
			LOG.ERROR(this, "Failure creating Jira ticket. Error: " + e.getMessage());
		}
		return null;
	}
	
	public String createTessTicket(final TYPES type, final String title, final String description, final String user)
			throws Exception {
		
		if (m_client == null) {
			return null;
		}
		// Jira service type enabled?
		if (!PaasContext.getBooleanProperty("jira.ticket." + type.toString() + ".enable", false)) {
			return null;
		}
		try {
			StringBuilder summary = new StringBuilder();
			summary.append("Reparo");
			if (user != null) {
				summary.append(" (user: ").append(user).append(") ");
			}
			summary.append(title);

			String jsummary = summary.toString();
			if (jsummary.length() > MAX_SUMMARY) {
				jsummary = jsummary.substring(0, MAX_SUMMARY);
			}

			long issuetype = 46L; //support req
			IssueInputBuilder builder = new IssueInputBuilder(type.toString(), issuetype, jsummary);
			builder.setDescription(description);
			
			addField(builder, "components", PaasContext.getProperty("jira.ticket." + type.toString()+ ".components", "55872"), "Fleet", true);
			addField(builder, "priority", "3", "P2", false);
			try {
				builder.setFieldValue("customfield_10014", "TESS-173638");
			}catch(Exception ignore) {}
			
			
			builder.setFieldValue("labels", Arrays.asList("Scheduled_maintenance"));

			final IssueInput input = builder.build();
			LOG.DEBUG(this, "Creating JIRA: " + jsummary);

			final String issueKey = createIssueV3(input);
			LOG.INFO(this, "Jira ticket: " + issueKey + " created.");
			return issueKey;

		} catch (Throwable e) {
			LOG.ERROR(this, "Failure creating Jira ticket. Error: " + e.getMessage());
		}
		return null;
	}
	
	public String createPafOpsTicket(final TYPES type, final String title, final String description, final String user)
			throws Exception {

		if (m_client == null) {
			return null;
		}
		if (!PaasContext.getBooleanProperty("jira.ticket." + type.toString() + ".enable", false)) {
			return null;
		}
		try {
			StringBuilder summary = new StringBuilder();
			summary.append("Patching");
			if (user != null) {
				summary.append(" (user: ").append(user).append(") ");
			}
			summary.append(title);

			String jsummary = summary.toString();
			if (jsummary.length() > MAX_SUMMARY) {
				jsummary = jsummary.substring(0, MAX_SUMMARY);
			}

			// IssueType 46 == Support
			long issuetype = PaasContext.getLongProperty("jira.ticket." + type.toString() + ".issuetype", 46L);
			IssueInputBuilder builder = new IssueInputBuilder(type.toString(), issuetype, jsummary);
			builder.setDescription(description);

			addField(builder, "components", PaasContext.getProperty("jira.ticket." + type.toString()+ ".PAF.components", "22628"), "Operations", true);
			addField(builder, "priority", "3", "P2", false);

			// Add a label
			builder.setFieldValue("labels", Arrays.asList("PAF-Ops"));
			
			// set default assignee (Jira Cloud accountId)
			setAssigneeAccountId(builder, PaasContext.getProperty("jira.ticket." + type.toString() + ".paf.default.assignee", ""));

			final IssueInput input = builder.build();
			LOG.DEBUG(this, "Creating JIRA: " + jsummary);

			final String issueKey = createIssueV3(input);
			LOG.INFO(this, "Jira ticket: " + issueKey + " created.");
			return issueKey;

		} catch (Throwable e) {
			LOG.ERROR(this, "Failure creating Jira ticket. Error: " + e.getMessage());
		}
		return null;
	}
	
	
	public String createRackOnboardingOOSLATicket(final TYPES type, final String rackId)
			throws Exception {
		//disabled as snow migration
		if(!PaasContext.getBooleanProperty("rackonboarding.oosla.ticketing.enable", false)) {
			return null;
		}
		
		if (m_client == null) {
			return null;
		}
		if (!PaasContext.getBooleanProperty("jira.ticket." + type.toString() + ".enable", false)) {
			return null;
		}
		try {
			StringBuilder summary = new StringBuilder();
			summary.append(rackId+" - SLA Violation");

			String jsummary = summary.toString();
			if (jsummary.length() > MAX_SUMMARY) {
				jsummary = jsummary.substring(0, MAX_SUMMARY);
			}

			// IssueType 46 == Support
			long issuetype = 10320L;
			IssueInputBuilder builder = new IssueInputBuilder(type.toString(), issuetype, jsummary);
			builder.setDescription("Please refer detail here https://reparo.stratus.ebay.com/reparo/racks/onboardingracks?report=true&rackid="+rackId);			
			addField(builder, "priority", "3", "P2", false);			

			// Add a label
			builder.setFieldValue("labels", Arrays.asList("EO-OOSLA"));
			
			// set default assignee (Jira Cloud accountId; was elumactud)
			setAssigneeAccountId(builder, PaasContext.getProperty("jira.ticket." + type.toString() + ".default.assignee", ""));

			final IssueInput input = builder.build();
			LOG.DEBUG(this, "Creating JIRA: " + jsummary);

			final String issueKey = createIssueV3(input);
			LOG.INFO(this, "Jira ticket: " + issueKey + " created.");
			return issueKey;

		} catch (Throwable e) {
			LOG.ERROR(this, "Failure creating Jira ticket. Error: " + e.getMessage());
		}
		return null;
	}

    /**
     * Creates the issue via POST /rest/api/3/issue. v3 requires the description as
     * Atlassian Document Format, so the plain-text description is converted.
     */
    private String createIssueV3(IssueInput input) throws Exception {
        final JSONObject request = new IssueInputJsonGenerator().generate(input);
        final JSONObject fields = request.optJSONObject("fields");
        if (fields != null && fields.has("description") && fields.get("description") instanceof String) {
            fields.put("description", toAdf(fields.getString("description")));
        }
        final StringEntity entity = new StringEntity(request.toString(), "UTF-8");
        entity.setContentType("application/json");
        // no retry: a retried POST after a dropped response would create a duplicate ticket
        final NetworkResponse resp = NetworkUtil.performJiraRequest(
            PaasContext.getProperty("jira.uri") + "/rest/api/3/issue", OpType.POST, entity,
            NetworkUtil.JIRA_TIMEOUT, false);
        if (resp == null) {
            throw new Exception("Jira create timed out");
        }
        if (resp.getStatusCode() != 201) {
            throw new Exception("Jira create failed [" + resp.getStatusCode() + "] " + resp.getBody());
        }
        return new JSONObject(resp.getBody()).getString("key");
    }

    private void setAssigneeAccountId(IssueInputBuilder builder, String accountId) {
        if (StringUtils.isNotBlank(accountId)) {
            builder.setFieldValue("assignee", ComplexIssueInputFieldValue.with("accountId", accountId.trim()));
        }
    }

    private void addField(IssueInputBuilder builder, String field, 
        String id, String value, boolean isArray) throws Exception {
        Map<String, Object> customField = new HashMap<String, Object>();
        customField.put("id", id);          //This is the id of the custom field
        customField.put("value", value);    //This is some custom field value on the subtask
        if (isArray) {
            List<ComplexIssueInputFieldValue> fieldList = new ArrayList<ComplexIssueInputFieldValue>();
            ComplexIssueInputFieldValue fieldValue = new ComplexIssueInputFieldValue(customField);
            fieldList.add(fieldValue);
            builder.setFieldValue(field, fieldList);
        } else {
            builder.setFieldValue(field,  new ComplexIssueInputFieldValue(customField));
        }
    }
   
    public String notifyHadoopHostUp(final String rackid, final String assetid, 
    			final String fqdn) {
    	if (m_client == null) {
    		return null;
    	}
    	
    	LOG.DEBUG(this, "Create DPE Jira ticket (task): [RACK ID: " + 
            rackid + ", ASSET ID: " + assetid + ", FQDN: " + fqdn + "]");
    	try {
    		StringBuilder summary = new StringBuilder();
    		summary.append("Reparo found host up:");
    		summary.append(" FQDN: ").append(fqdn);
    		String jsummary = summary.toString();
    		if (jsummary.length() > MAX_SUMMARY) {
    			jsummary = jsummary.substring(0, MAX_SUMMARY);
    		}

    		// IssueType 3 == Task
    		IssueInputBuilder builder = new IssueInputBuilder("DPE", 3L, jsummary);
    		
    		StringBuilder description = new StringBuilder();
    		description.append("This node was submitted to Reparo but has not been shut down.\n\n");
    		if (!StringUtils.isBlank(rackid)) {
    			description.append("RACK: " + rackid + "\n");
    		}
    		if (!StringUtils.isBlank(assetid)) {
    			description.append("ASSET: " + assetid + "\n");
    		}
    		if (!StringUtils.isBlank(fqdn)) {
    			description.append("FQDN: " + fqdn + "\n");
    		}
    		builder.setDescription(description.toString());
    		
            /*//Domain is required. (18081)
            addField(builder, "customfield_10192", 
                PaasContext.getProperty("jira.ticket.DPE.customfield_10192", "18081"), 
                "Analytics Infrastructure", false);
    		// Dedicated Team is required. (14358)
    		addField(builder, "customfield_10193", 
                PaasContext.getProperty("jira.ticket.DPE.customfield_10193", "14358"), 
                "Analytics Infrastructure Team", false);*/
    		// Add a label
    		builder.setFieldValue("labels", Arrays.asList("failed-hrobot-reparo-submission"));
    		
    		final IssueInput input = builder.build();
    		LOG.DEBUG(this, "Creating JIRA: " + jsummary);
    		
    		final String issueKey = createIssueV3(input);
    		LOG.INFO(this, "Hadoop DPE Jira ticket: " + issueKey + 
                " created: [RACK ID: " + rackid + 
                ", ASSET ID: " + assetid + ", FQDN: " + fqdn + "]");
    		return issueKey;
    	} catch (Throwable e) {
    		LOG.ERROR(this, e, "Failure creating Hadoop DPE Jira ticket (task): [RACK ID: " + rackid + ", ASSET ID: " + assetid + ", FQDN: " + fqdn + "]" + e.getMessage());
    	}
    	return null;
    }
    
	public String notifyHadoopRobotJira(final String rackid,
			final String assetid, final String fqdn, 
			final String model, String jobName) {
		if (m_client == null) {
			return null;
		}

		LOG.DEBUG(this, "Create DPE Jira ticket (task): [RACK ID: " + rackid
				+ ", ASSET ID: " + assetid + ", FQDN: " + fqdn + "]");
		try {
			StringBuilder summary = new StringBuilder();
			summary.append("Asset healthy:");
			summary.append(" FQDN: ").append(fqdn);
			summary.append(" ASSET: ").append(assetid);
			summary.append(" RACK: ").append(rackid);
			String jsummary = summary.toString();
			if (jsummary.length() > MAX_SUMMARY) {
				jsummary = jsummary.substring(0, MAX_SUMMARY);
			}

			// IssueType 3 == Task
			IssueInputBuilder builder = new IssueInputBuilder("DPE", 3L,
					jsummary);

			StringBuilder description = new StringBuilder();
			description
					.append("This asset has been marked healthy in Reparo, but failed to send the node to Hadoop Robot\n\n");

			if (!StringUtils.isBlank(fqdn)) {
				description.append("FQDN: " + fqdn + "\n");
			}
			if (!StringUtils.isBlank(model)) {
				description.append("MODEL: " + model + "\n");
			}
			if (!StringUtils.isBlank(jobName)) {
				description.append("JOB NAME: " + jobName + "\n");
			}
			builder.setDescription(description.toString());

			/*// Domain is required. (18081)
			addField(builder, "customfield_10192", PaasContext.getProperty(
					"jira.ticket.DPE.customfield_10192", "18081"),
					"Analytics Infrastructure", false);
			// Dedicated Team is required. (14358)
			addField(builder, "customfield_10193", PaasContext.getProperty(
					"jira.ticket.DPE.customfield_10193", "14358"),
					"Analytics Infrastructure Team", false);*/
			// Add a label
			builder.setFieldValue("labels", Arrays.asList("failed-hrobot-api"));

			final IssueInput input = builder.build();
			LOG.DEBUG(this, "Creating JIRA: " + jsummary);

			final String issueKey = createIssueV3(input);
			LOG.INFO(this, "Hadoop DPE Jira ticket: " + issueKey
					+ " created: [RACK ID: " + rackid + ", ASSET ID: "
					+ assetid + ", FQDN: " + fqdn + "]");
			return issueKey;
		} catch (Throwable e) {
			LOG.ERROR(this, e,
					"Failure creating Hadoop DPE Jira ticket (task): [RACK ID: "
							+ rackid + ", ASSET ID: " + assetid + ", FQDN: "
							+ fqdn + "]" + e.getMessage());
		}
		return null;
	}
    
	public boolean closeJiraTicket(final String jid, final String inputComment,
			final String user) throws Exception {

		boolean updateStatus = updateTicket(jid, inputComment);
		boolean resolveStatus = false;
		boolean closeStatus = false;
		LOG.INFO(this, jid + " updateStatus: " + updateStatus);
		if (updateStatus) {
			resolveStatus = resolveTicket(jid);
			LOG.INFO(this, jid + " resolveStatus: " + resolveStatus);
			closeStatus = closeTicket(jid);
			LOG.INFO(this, jid + " closeStatus: " + closeStatus);
		}
		
		if (updateStatus && closeStatus) {
			return true;
		}
		return false;
	}

	public static String getURI(String ticketId) {
		String uri;
		uri = PaasContext.getProperty("jira.uri") + "/rest/api/3/issue/"
				+ ticketId;
		return uri;

	}

	public static String getAuthHeaderforJIRA() {
		String st = PaasContext.getProperty("jira.username") + ":"
				+ PaasContext.getProperty("jira.password");
		String encondedToken = Base64.encode(st.getBytes());
		return encondedToken;

	}

	public static JSONObject buildUpdateTicketInput(String inputComment) {
		try {
			JSONObject update = new JSONObject();
			JSONArray comment1 = new JSONArray();
			JSONObject comment = new JSONObject();
			JSONObject body = new JSONObject();
			body.put("body", toAdf(inputComment));
			JSONObject add = new JSONObject();
			add.put("add", body);
			comment1.put(add);
			comment.put("add", comment1);
			update.put("comment", comment1);

			//JSONObject fields = new JSONObject();
			//JSONObject assignee = new JSONObject();
			//assignee.put("name", PaasContext.getProperty("jira.username"));
			//fields.put("assignee", assignee);
			//JSONObject priority = new JSONObject();
			//priority.put("name", "P4");
			//fields.put("priority", priority);

			JSONObject input = new JSONObject();
			input.put("update", update);
			//input.put("fields", fields);

			return input;
		} catch (JSONException e) {
			return null;
		}
	}
	
	/**
	 * REST v3 takes rich text (comment body) as Atlassian Document Format, not a plain string.
	 */
	private static JSONObject toAdf(String text) throws JSONException {
		JSONArray paragraph = new JSONArray();
		if (StringUtils.isNotEmpty(text)) {
			String[] lines = text.split("\r?\n", -1);
			for (int i = 0; i < lines.length; i++) {
				if (i > 0) {
					paragraph.put(new JSONObject().put("type", "hardBreak"));
				}
				if (!lines[i].isEmpty()) {
					paragraph.put(new JSONObject().put("type", "text").put("text", lines[i]));
				}
			}
		}
		JSONArray content = new JSONArray();
		content.put(new JSONObject().put("type", "paragraph").put("content", paragraph));
		return new JSONObject().put("type", "doc").put("version", 1).put("content", content);
	}

	private static boolean callJira(String url, JSONObject request, OpType op) {
		if (request != null && (request instanceof JSONObject)) {
			StringEntity stEntity;
			HttpEntity httpEntity = null;
			try {
				stEntity = new StringEntity(request.toString(), "UTF-8");
				stEntity.setContentType("application/json");
				httpEntity = stEntity;
				return NetworkUtil.performJira(url, httpEntity, op,
						getAuthHeaderforJIRA(), null, null, null,
						NetworkUtil.JIRA_TIMEOUT, true);
			} catch (Exception e) {
				LOG.ERROR(JiraClient.class, e, url + " failed: " + e.getMessage());
				return false;
			}
		}
		return false;
	}

	public static boolean updateTicket(String ticketId, String inputComment) {
		JSONObject req = buildUpdateTicketInput(inputComment);
		LOG.INFO(JiraClient.class, "Update request: " + req.toString());
		String url = getURI(ticketId);
		return callJira(url, req, OpType.PUT);
	}

	public static JSONObject buildResolveTicketPayload() {
		try {
			JSONObject input = new JSONObject();
			JSONObject fields = new JSONObject();
			JSONObject resolution = new JSONObject();
			resolution.put("name", "Done");
			fields.put("resolution", resolution);

			JSONObject transition = new JSONObject();
			transition.put("id", "231");

			input.put("transition", transition);
			input.put("fields", fields);
			return input;
		} catch (JSONException e) {
			return null;
		}
	}

	public static boolean resolveTicket(String ticketId) {	
		JSONObject req = buildResolveTicketPayload();
		LOG.INFO(JiraClient.class, "Resolve request: " + req.toString());
		String url = getURI(ticketId) + "/transitions";
		return callJira(url, req, OpType.POST);
	}
	
	public static JSONObject buildCloseTicketPayload() {
		try {
			JSONObject input = new JSONObject();

			JSONObject transition = new JSONObject();
			transition.put("id", "291");

			input.put("transition", transition);
			return input;
		} catch (JSONException e) {
			return null;
		}
	}

	public static boolean closeTicket(String ticketId) {
		JSONObject req = buildCloseTicketPayload();
		LOG.INFO(JiraClient.class, "Close request: " + req.toString());
		String url = getURI(ticketId) + "/transitions";
		return callJira(url, req, OpType.POST);
	}
}
