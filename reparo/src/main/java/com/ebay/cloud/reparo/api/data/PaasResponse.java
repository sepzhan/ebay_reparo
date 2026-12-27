package com.ebay.cloud.reparo.api.data;

import java.net.URI;
import java.net.URISyntaxException;
import java.net.URLEncoder;
import java.util.List;
import java.util.Map;
import java.util.StringTokenizer;

import org.apache.commons.codec.binary.Base64;
import org.apache.commons.lang.StringUtils;

import javax.servlet.http.HttpServletRequest;
import javax.ws.rs.core.Cookie;
import javax.ws.rs.core.HttpHeaders;
import javax.ws.rs.core.Response;
import javax.ws.rs.core.Response.Status;
import javax.ws.rs.core.UriInfo;
import javax.ws.rs.core.MediaType;

import com.sun.jersey.api.view.Viewable;
import com.ebay.cloud.reparo.auth.Authenticate;
import com.ebay.cloud.reparo.auth.AuthManager;
import com.ebay.cloud.reparo.auth.LoginUtil;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.timer.RollingCounter;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.CSVUtil;
import com.ebay.cloud.reparo.util.JsonUtil;
import com.ebay.cloud.reparo.util.LOG;
import com.thoughtworks.xstream.XStream;

public class PaasResponse {
	protected PaasStatus status = null;
	protected String source = null;
	protected String user = null;
	protected String groups = null;
	protected String iaftoken = null;
	protected String keystoneToken = null;
	protected String id;
	protected String parent;
	protected String parentid;
	protected String action;
	protected String host;
	protected String label;
	private String path;
	private String uri;
	private String baseHost;
	private String basePath;
	private final RollingTimer timer;
	private final RollingTimer reqtimer;
	private long systemTime = System.currentTimeMillis();

	private static final int MAX_MSEC = PaasContext.getIntProperty("paas.job.maxmsec", 1000);

	private static final class Timers {
		public static final RollingTimer
		API = RollingTimer.getTimer("API.Requests", "All API requests");
	}

	private static final class Counters {
		public static final RollingCounter
		FAULT = RollingCounter.getCounter("API.Faults", "Internal API failure", false),
		ERROR = RollingCounter.getCounter("API.Errors", "Failed API calls", false);
	}

	public PaasResponse(String action, String id, UriInfo uriInfo, HttpHeaders headers,HttpServletRequest hReq) {
		this.host = PaasContext.getHostname();
		this.source = PaasContext.getProperty("indexer.master", "eBay");
		this.action = action;
		this.id = id;
		this.status = new PaasStatus();
		if (uriInfo != null) {
			this.path = uriInfo.getPath();
			URI furi = uriInfo.getRequestUri();
			this.uri = furi.getPath() + (furi.getQuery() != null ? "?" + furi.getQuery() : "");
			this.baseHost = uriInfo.getBaseUri().getHost();
			this.basePath = uriInfo.getBaseUri().getPath();
		}
		this.status.setMessage(this.path);

		if (hReq !=null){
			if (hReq.getAttribute(LoginUtil.AUTH_COOKIE_NAME) !=null){
				user = (String)hReq.getAttribute(LoginUtil.AUTH_COOKIE_NAME);
			}
		}
		if (user==null && headers != null) {
			List<String> hlist = headers.getRequestHeader("X-EBAY-SOA-SECURITY-USERID");
			if (hlist != null && hlist.size() == 1) {
				user = hlist.get(0);
			}
		}
		
		if (headers != null) {
			List<String> hlist = headers.getRequestHeader("X-EBAY-SOA-SECURITY-IAFTOKEN");
			if (hlist != null && hlist.size() == 1) {
				this.iaftoken = hlist.get(0);
				if (user==null){
					user = Authenticate.validateIAFToken(this.iaftoken);
				}
			}
		}
		if (headers != null) {
			List<String> hlist = headers.getRequestHeader("X-Auth-Token");
			if (hlist != null && hlist.size() == 1) {
				keystoneToken = hlist.get(0);
				if (user==null){
					user = Authenticate.validateKeystoneToken(keystoneToken).get("username");
				}
			}
		}
		
		if (user==null && headers != null) {
			List<String> hlist = headers.getRequestHeader("Authorization");
			if (hlist != null && hlist.size() == 1) {
				String basicAuth = hlist.get(0);
				StringTokenizer st = new StringTokenizer(basicAuth);
				if (st.hasMoreTokens()) {
					String basic = st.nextToken();
					// We only handle HTTP Basic authentication
					if (basic.equalsIgnoreCase("Basic")) {
						String credentials = st.nextToken();
						String userPass = new String(Base64.decodeBase64(credentials.getBytes()));
						// The decoded string is in the form "userID:password".
						int p = userPass.indexOf(":");
						if (p != -1) {
							user = userPass.substring(0, p);
						}
					}
				}
			}
		}
		
		if (headers !=null){
			Map<java.lang.String, Cookie> cookies = headers.getCookies();
			if (cookies != null) { 
				if (user == null) {
					Cookie c = cookies.get(LoginUtil.AUTH_COOKIE_USER);
					if (c != null) {
						user = c.getValue();
					}
				}
				Cookie c = cookies.get(PaasContext.SOURCE);
				if (c != null) {
					this.source = PaasContext.getSource(c.getValue());
				}
			}
		}
		if (user == null) {
			user = "anonymous";
		}
		this.status.setUser(user);
		if (this.id != null && path != null && 
				!path.startsWith("login/isvalid") && 
				!path.startsWith("jobs/details") && 
				!path.startsWith("tickets/exists") && 
				!path.startsWith("search")) {
			LOG.AUDIT(this.status.getMessage(), id, user, "begin");
		}
		this.timer = RollingTimer.getTimer("Request." + action, action + " requests");
		this.timer.start();
		this.reqtimer = Timers.API.copy();
		this.reqtimer.start();
	}
	

	public PaasResponse() {
		this.host = PaasContext.getHostname();
		this.source = PaasContext.getProperty("indexer.master", "eBay");
		this.status = new PaasStatus();
		this.status.setMessage(this.path);
		if (user == null) {
			user = "anonymous";
		}
		this.status.setUser(user);
		if (this.id != null && path != null && 
				!path.startsWith("login/isvalid") && 
				!path.startsWith("jobs/details") && 
				!path.startsWith("tickets/exists") && 
				!path.startsWith("search")) {
			LOG.AUDIT(this.status.getMessage(), id, user, "begin");
		}
		this.timer = RollingTimer.getTimer("Request." + action, action + " requests");
		this.timer.start();
		this.reqtimer = Timers.API.copy();
		this.reqtimer.start();
	}

	public String getPath() {
		return this.path;
	}
	public String getUri() {
		return this.uri;
	}
	public String getAction() {
		return this.action;
	}
	public String getHost() {
		return this.host;
	}
	public String getSource() {
		return this.source;
	}

	public String getId() {
		return this.id;
	}
	public void setId(final String id) {
		this.id = id;
	}

	public String getParent() {
		return this.parent;
	}
	public void setParent(final String parent) {
		this.parent = parent;
	}

	public String getParentId() {
		return this.parentid;
	}
	public void setParentId(final String parentid) {
		this.parentid = parentid;
	}

	public String getUser() {
		return this.user;
	}
	public void setUser(final String user) {
		this.user = user;
		if (this.status != null) {
			this.status.setUser(user);
		}
	}

	public String getGroups() {
		return this.groups;
	}
	public void setGroups(final String groups) {
		this.groups = groups;
	}

	public String getIAFToken() {
		return this.iaftoken;
	}
	public void setIAFToken(final String iaftoken) {
		this.iaftoken = iaftoken;
	}

	public void setKeystoneToken(final String keystoneToken){
		this.keystoneToken=keystoneToken;
	}

	public String getLabel() {
		return this.label;
	}
	public void setLabel(final String label) {
		this.label = label;
	}

	public PaasStatus getStatus() {
		return this.status;
	}

	public boolean supportsCSV() {
		return false;
	}

	public Response redirectJob(String output, String callback, String jsp, boolean temporary) {
		try {
			if ((getStatus().getStatusCode() == PaasStatus.OK) &&
					!"json".equals(output)) {
				return redirect("/jobs/details/" + URLEncoder.encode(getId(), "UTF-8"), 
						temporary);
			}
		} catch (java.io.UnsupportedEncodingException uee) {
			LOG.ERROR(this, "Redirect job failed: " + uee.getMessage());
		}

		return finish(output, callback, jsp);
	}

	public Response redirect(String url, boolean temporary) {
		try {
			String redirectUrl = populateRedirectUrl(url);
			if (temporary) {
				return Response.temporaryRedirect(new URI(redirectUrl)).build();
			} else {
				return Response.status(Status.fromStatusCode(301)).location(new URI(redirectUrl)).build();
			}
		} catch (Exception ioe) {
			LOG.WARN(this, "Failure sending redirect response: " + ioe.getMessage());
			return Response.serverError().build();
		}
	}


	/**
	 * This is to implement the Post-Redirect-Get pattern with http code 303
	 * returned
	 *
	 */
	public Response redirectSeeOther(String url) {
		try {
			String redirectUrl = populateRedirectUrl(url);
			java.net.URI uri = new java.net.URI(redirectUrl);
			return Response.seeOther(uri).build();

		} catch (Exception ioe) {
			LOG.WARN(this, "Failure sending redirect response: " + ioe.getMessage());
			return Response.serverError().build();
		}
	}

	private String populateRedirectUrl(String url) {
		if (StringUtils.isBlank(url) || StringUtils.isBlank(basePath) || StringUtils.isBlank(baseHost)
				|| StringUtils.endsWithIgnoreCase(baseHost, "localhost")) {
			return url;
		}

		try {
			URI uri = new URI(url);
			if (uri.getScheme() != null) {
				return url;
			}
		} catch (URISyntaxException ex) {
			return url;
		}

		url = StringUtils.trim(url);
		if (StringUtils.startsWith(url, "/")) {
			url = StringUtils.substringAfter(url, "/");
		}
		return PaasContext.getProperty("reparo.uri") + basePath + url;
	}

	public Response finish(String callback, Exception e) {
		return finish(null, callback, null, e);
	}

	public Response finish(String output, String callback, String jsp, Exception e) {
		this.status.setExceptionStack(e);
		if (e instanceof java.lang.IllegalArgumentException) {
			this.status.setStatusCode(PaasStatus.BADREQUEST);
			this.status.setMessage("REPARO error, " + JsonUtil.escape(e.getMessage()));
		} else {
			this.status.setStatusCode(PaasStatus.ERROR);
			String msg = JsonUtil.escape(e.getMessage());
			if (StringUtils.isBlank(msg)) {
				msg = "Internal server failure.";
			}
			this.status.setMessage("REPARO failure: " + msg);
		}
		if (e != null) {
			Counters.FAULT.increment();
		}
		return finish(output, callback, jsp);
	}

	public Response finish(String callback) {
		return finish(null, callback, null);
	}

	public Response finish(String output, String callback, String jsp) {
		if (callback != null) {
			return Response.status(Status.BAD_REQUEST)
					.type(MediaType.APPLICATION_JSON)
					.entity("{\"error\":\"JSONP callbacks are not supported\"}").build();
		}

		try {
			this.timer.stop();
			this.reqtimer.stop();
			this.status.setExecutionMsec((int)(System.currentTimeMillis() - this.systemTime));
			if ((this.status.getExecutionMsec() > MAX_MSEC) &&
					!getPath().startsWith("diagnostics") && !getPath().startsWith("utilities/getsolactivatelog")) {
				LOG.WARN(this, "LONG-REQUEST [" + this.status.getExecutionMsec() + "]: " +
						this.status.getMessage());
			}

			if ((this.status.getStatusCode() != PaasStatus.OK) &&
					(this.status.getStatusCode() != PaasStatus.INPROGRESS) &&
					(this.status.getStatusCode() != PaasStatus.NOTFOUND) &&
					(this.status.getStatusCode() != PaasStatus.ACCEPTED)) {
				// Remediation/maintenance returns ERROR for non-stratus gear, expected.
				if (getPath() == null || 
						!getPath().startsWith("remediate/maintenance")) {
					Counters.ERROR.increment();
				}
			}

			if (this.id != null && getPath() != null && 
					!getPath().startsWith("login/isvalid") && 
					!getPath().startsWith("jobs/details") && 
					!getPath().startsWith("tickets/exists") && 
					!getPath().startsWith("search") && !getPath().startsWith("utilities/getsolactivatelog")) {
				LOG.AUDIT(this.status.getMessage(), this.id,
						this.getUser(), "end");
			}
		} catch (Exception ioe) {
			LOG.WARN(this, ioe, "Failure logging response completion.");
		}

		try {
			// We always return 200 on successful responses and count on the
			// internal Status codes to indicate non-200 issues.  Needed for
			// proper JavaScript client handling.

			// Hide keystone token for security concern when return
			setKeystoneToken(null);

			if ("csv".equals(output) && (this instanceof EntityResponse)) {
				return Response.status(Status.fromStatusCode(PaasStatus.OK))
						.type("text/csv;charset=utf-8")
						.header("content-disposition", "attachment;filename=reparo.csv;charset=UTF-8")
						.entity(CSVUtil.toEntity((EntityResponse)this)).build();
			} else if (jsp == null || "json".equals(output)) {
				return Response.status(Status.fromStatusCode(PaasStatus.OK))
						.type(MediaType.APPLICATION_JSON)
						.entity(toEntity()).build();
			} else {
				return Response.status(Status.fromStatusCode(PaasStatus.OK))
						.type(MediaType.TEXT_HTML)
						.entity(new Viewable(jsp, this)).build();
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "Error building response: " + getPath());
			return Response.serverError().build();
		}
	}

	private Object toEntity() throws Exception {

		XStream xstream = XStreamWriter.getStreamJSON();
		return xstream.toXML(this);
	}

	public boolean hasPermission(HttpServletRequest hReq, boolean requireAdmin, boolean requireSu) {
		AuthManager authManager = AuthManager.getInstance();
		if (authManager == null) {
			return false;
		}

		if (!authManager.hasPermission(this, hReq, !requireAdmin, requireAdmin&&!requireSu, requireSu)) {
			getStatus().setStatusCode(PaasStatus.ERROR);
			String errorMsg = "You don't have the required permission";
			if(requireSu){
				errorMsg="You need to have at least su permissions for this service.";
			}else if(requireAdmin){
				errorMsg="You need to have at least admin permissions for this service.";
			}else{
				errorMsg="You need to have at least core permissions for this service.";
			}
			getStatus().setMessage(errorMsg);
			return false;
		}
		return true;
	}

	public boolean hasPermission(HttpServletRequest hReq, boolean requireAdmin) {
		return hasPermission(hReq,requireAdmin,false);
	}
	
    public boolean hasPermissionBurnin(HttpServletRequest hReq) {
        AuthManager authManager = AuthManager.getInstance();
        if (authManager == null) {
            return false;
        }

        if (!authManager.hasPermissionBurnin(this, hReq)) {
            getStatus().setStatusCode(PaasStatus.ERROR);
            getStatus().setMessage("You do not have permissions for burnin test");
            return false;
        }
        return true;
    }

	public void setStatusMessage(int statusCode, String msg){
		this.status.setStatusCode(statusCode);
		this.status.setMessage(msg);
	}
}
