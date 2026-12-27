<%@page import="com.ebay.cloud.reparo.scheduler.JobId"%>
<%@page import="java.io.*" %>
<%@page import="java.lang.management.ManagementFactory" %>
<%@page import="java.lang.management.OperatingSystemMXBean" %>
<%@page import="java.lang.management.ThreadMXBean" %>
<%@page import="java.net.URLEncoder" %>
<%@page import="java.text.*" %>
<%@page import="java.util.*" %>
<%@page import="java.util.jar.Attributes" %>
<%@page import="java.util.jar.Manifest" %>
<%@page import="com.ebay.cloud.reparo.cache.CacheManager" %>
<%@page import="com.ebay.cloud.reparo.config.*" %>
<%@page import="com.ebay.cloud.reparo.opsview.OpsviewManager" %>
<%@page import="com.ebay.cloud.reparo.iaas.IaasUtil" %>
<%@page import="com.ebay.cloud.reparo.jobs.JobsManager" %>
<%@page import="com.ebay.cloud.reparo.jobs.JobsCronManager" %>
<%@page import="com.ebay.cloud.reparo.multisku.SKUUtil" %>
<%@page import="com.ebay.cloud.reparo.util.*" %>
<%@page import="org.apache.commons.io.FileSystemUtils"%>
<%@page import="com.ebay.cloud.reparo.messaging.WsmClient" %>
<%@page import="com.ebay.cloud.reparo.messaging.kafka.KafkaConsumerInitializer" %>
<%@page import="com.ebay.cloud.reparo.fqdn.FQDNManager" %>
<%@page import="com.ebay.cloud.reparo.index.LoadReparoOverrides" %>


<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.scheduler.LocalSchedulerMonitoring" %>
<%@page import="com.ebay.cloud.reparo.peers.PeersManager" %>
<%@page import="com.ebay.cloud.reparo.db.mongo.MongoDaoManager" %>
<%@page import="com.fasterxml.jackson.databind.node.ArrayNode" %>
<%@page import="com.fasterxml.jackson.databind.JsonNode" %>
<%@page import="java.time.*" %>

<%@include file="nav.jsp"%>

<%
Map<String, String> jobLastTriggerDate = new HashMap<String, String>();
String url2 = "http://localhost:8080/reparo/v2/cluster/jobs/metrics/triggers";
try {							
	com.fasterxml.jackson.databind.node.ArrayNode arr = LocalSchedulerMonitoring.retrieveRemoteEntityJson(url2);
	for(JsonNode node: arr) {
		String trigger = StringUtils.replace(node.get("_name").toString(),"\"","");
		if(StringUtils.isNotBlank(trigger)) {
			String jobName = StringUtils.substringBefore(node.get(trigger).get("job_NAME").toString(),".");						
			if(StringUtils.isNotBlank(jobName)) {
				jobName = StringUtils.replace(StringUtils.removeEndIgnoreCase(jobName, "Job"),"\"","");							
				String time = node.get(trigger).get("prev_FIRE_TIME").toString();
				if(StringUtils.isNotBlank(time)){
					LocalDateTime date = LocalDateTime.ofInstant(Instant.ofEpochMilli(Long.parseLong(time)), ZoneId.systemDefault());
					jobLastTriggerDate.put(jobName.toLowerCase(), date.toString());
				}
			}
		}
	}	
} catch (Exception ignore) {}

String user = (String)request.getAttribute(LoginUtil.AUTH_COOKIE_NAME);
String health = request.getParameter("health");
if (PaasContext.DOWN.equals(health)) {
    PaasContext.setHealth(false, false, null, null, user);
} else if (PaasContext.UP.equals(health)) {
    PaasContext.setHealth(true, false, Health.OUTAGE_MANUAL, "Changed by " + user, user);
}

String action = request.getParameter("action");
CacheManager cache = CacheManager.getInstance();
if (cache.isRunning()) {
    if ("cpause".equals(action)) {
        cache.setPaused(true, user);
    } else if ("cunpause".equals(action)) {
        cache.setPaused(false, user);
    }
}
OpsviewManager opsview = OpsviewManager.getInstance();
if (opsview.isEnabled()) {
    if ("opause".equals(action)) {
        opsview.setPaused(true, user);
    } else if ("ounpause".equals(action)) {
        opsview.setPaused(false, user);
    }
}
JobsManager jobsManager = JobsManager.getInstance();
JobsCronManager jobsCronManager = jobsManager.getCronManager();
if (jobsManager != null) {
    String job = request.getParameter("job");
    if ("pause".equals(action)) {
        jobsManager.setPaused(true, user);
    } else if ("unpause".equals(action)) {
        jobsManager.setPaused(false, user);
    } else if ("prune".equals(action)) {
        int pruned = jobsManager.pruneJobs();
        out.write("<b>Jobs manager pruned " + pruned + " jobs.</b>");
    } else if (job != null && "schedule".equals(action)) {
    	JobId jobId = jobsCronManager.schedule(job, user);
        if(jobId != null) {
        	try {
        		String url = PaasContext.getProperty("reparo.uri") + "/reparo/jobs/details/"+URLEncoder.encode(jobId.toString(), "UTF-8"); %>
        		<script type="text/javascript">
	        		try {
	        			window.location.replace('<%=url%>')
	        		} catch(e) {
	        			console.log(e.message)
	        		}
        		</script>
    		<% } catch (Exception e) {
    			// e.getMessage()
    		}
        }
    } else if (job != null && "unschedule".equals(action)) {
        jobsCronManager.unschedule(job, user);
    } else if (job != null && "runNow".equals(action)) {
        JobId jobId = jobsCronManager.runNow(job, user);
        if(jobId != null) {
        	try {
        		String url = PaasContext.getProperty("reparo.uri") + "/reparo/jobs/details/"+URLEncoder.encode(jobId.toString(), "UTF-8"); %>
        		<script type="text/javascript">
	        		try {
	        			window.location.replace('<%=url%>')
	        		} catch(e) {
	        			console.log(e.message)
	        		}
        		</script>
    		<% } catch (Exception e) {
    			// e.getMessage()
    		}
        }
    }
}

// Utility for downgrading user to core to test functionality
if ("recookieCore".equals(action)) {
    LoginUtil.recookieCore(request, response, user);
    out.write("<script>");
    out.write("window.location.href='/reparo/overview';");
    out.write("</script>");
}

// Change the log level if requested
Logger logger = LOG.getLogger();
String loglevel = request.getParameter("loglevel");
if ("error".equalsIgnoreCase(loglevel))
    logger.setLogLevel(Logger.SEV_ERROR);
else if ("warn".equalsIgnoreCase(loglevel))
    logger.setLogLevel(Logger.SEV_WARN);
else if ("info".equalsIgnoreCase(loglevel))
    logger.setLogLevel(Logger.SEV_INFO);
else if ("debug".equalsIgnoreCase(loglevel))
    logger.setLogLevel(Logger.SEV_DEBUG);

int level = logger.getLogLevel();
if ("true".equals(request.getParameter("reloadosprofiles"))) {
    IaasUtil.loadOSProfiles();
}
if ("true".equals(request.getParameter("reloadskuinfo"))) {
    SKUUtil.loadSKUInfo();
}
if ("true".equals(request.getParameter("reloaddnsdomains"))) {
	FQDNManager.getInstance().loadDnsDomain(true);
}
if ("true".equals(request.getParameter("startwsmlistener"))) {
    WsmClient wsmClient = WsmClient.getInstance();
    wsmClient.listenAlarmMessage();
}

if ("true".equals(request.getParameter("stopwsmlistener"))) {
    WsmClient wsmClient = WsmClient.getInstance();
    wsmClient.stopWSMListener();
}
if ("true".equals(request.getParameter("startkafkalistener"))) {
    /* KafkaCapAddClient.getInstance().listenKafkaMessage(PaasContext.getProperty("kafka.capacityadd.topic", "add_capacity"));   */
    KafkaConsumerInitializer.getInstance().startConsumer();
}
if ("true".equals(request.getParameter("stopkafkalistener"))) {
   /*  KafkaCapAddClient.getInstance().shutdown(); */
	KafkaConsumerInitializer.getInstance().shutdown();
}

String uploadOverrideSucceed = request.getParameter("uploadOverrideSucceed");
String deployOverrideSucceed = request.getParameter("deployOverrideSucceed");
if (uploadOverrideSucceed !=null){
	if ("true".equalsIgnoreCase(uploadOverrideSucceed)) {
		out.write("<div class='alert alert-success'>Upload reparo.overrides to one of the peer succeed.</div>");
	}else{
		out.write("<div class='alert alert-error'>Failed to upload reparo.overrides to one of the peer.Please check the log.</div>");
	}
}
if (deployOverrideSucceed !=null){
	if ("true".equalsIgnoreCase(deployOverrideSucceed)) {
		out.write("<div class='alert alert-success'>Deployed reparo.overrides to all peers.</div>");
	}else{
		out.write("<div class='alert alert-error'>Failed to deploy reparo.overrides to all peers.Please check the log.</div>");
	}
}
%>
<div id="page">
<h2>Administration Console</h2>
    Server Started: <%=new Date(PaasContext.getStartTime())%> &nbsp; &nbsp;
    <a class="btn btn-mini btn-warning" href="/health/performance.jsp">Check Metrics</a>
    <br/>Home: <%=PaasContext.getHome()%>
    <br/>Tomcat Version: <%=pageContext.getServletConfig().getServletContext().getServerInfo()%>
    &nbsp; [<a href="/status">Apache Status</a>]
    <br/>Server Environment: <%=PaasContext.getEnvironment()%>
    <br/>OS: <%=System.getProperty("os.name")%> / <%=System.getProperty("os.arch")%>
    <br/>Java Version: <%=java.lang.System.getProperty("java.version")%>
    <br/>Java Home: <%=System.getProperty("java.home")%><br/>
<%
    FileInputStream is = null;
    try {
        is = new FileInputStream(new File(PaasContext.getHome(), "META-INF/MANIFEST.MF"));
        Manifest man = new Manifest(is);
        Attributes attrs = man.getMainAttributes();
        for (Object o : attrs.keySet()) {
            Attributes.Name attrName = (Attributes.Name)o;
            out.println(attrName + ": ");
            out.println(attrs.getValue(attrName));
            out.println("<br/>");
        }
    } catch (Exception e) {
        // ignore
    } finally {
        try {
            if (is != null)
                is.close();
        } catch (Exception ioe) {
            //ignore
        }
    }
%>
    <%
    double freeMemory = Runtime.getRuntime().freeMemory();
    double totalMemory = Runtime.getRuntime().totalMemory();
    double maxMemory = Runtime.getRuntime().maxMemory();
    double usedMemory = totalMemory - freeMemory;
    long freeSpaceKB = FileSystemUtils.freeSpaceKb(new File(".").getAbsolutePath());
    String stype = "KB";
    if (freeSpaceKB > 1024 * 1024) {
        freeSpaceKB = (freeSpaceKB / (1024 * 1024));
        stype = "GB";
    } else if (freeSpaceKB > 1024) {
        freeSpaceKB = (freeSpaceKB / 1024);
        stype = "MB";
    }
    OperatingSystemMXBean os = (OperatingSystemMXBean)ManagementFactory.getOperatingSystemMXBean();
    int cpu = (int)(100.0 * os.getSystemLoadAverage() / os.getAvailableProcessors());
    ThreadMXBean t = ManagementFactory.getThreadMXBean();
    int threadCount = t.getThreadCount();
    %>
    <%=(int)(usedMemory / (1024 * 1024))%> MB of
    <%=(int)(maxMemory / (1024 * 1024))%> MB Used
    (<%=(int)(totalMemory / (1024 * 1024))%> MB Total).
    <br/><%=(long)freeSpaceKB%> <%=stype%> Disk Free,
        <%=cpu%> CPU Load Average,
        <%=threadCount%> Active Threads.
    <br/><br/><b>Administrative access</b><br/>
    <b>Groups:</b> <%=PaasContext.getProperty("auth.admin.groups")%><br/>
    <b>Users:</b> <%=PaasContext.getProperty("auth.admin.users")%>
    <br/><br/><b>Core access (updaters)</b><br/>
    <b>Groups:</b> <%=PaasContext.getProperty("auth.core.groups")%><br/>
    <b>Users:</b> <%=PaasContext.getProperty("auth.core.users")%>
    <br/><a href="index.jsp?action=recookieCore">Downgrade to Core</a>
    &nbsp; <a href="ldapauth.jsp">LDAP Test</a>
    <br/><br/>
    <a href="/admin/v3console/ValidateInternals">ValidateInternals</a> &nbsp; &nbsp;
    <a href="/reparo/admin/ValidateInternals">MonitorInternals</a> &nbsp; &nbsp;
    <a href="/reparo/checkHealth">/reparo/checkHealth</a> &nbsp; &nbsp;
    <a href="index.jsp?action=checkHealth">Perform Health Check</a> &nbsp; &nbsp;
    <% if ("checkHealth".equals(request.getParameter("action"))) {
        Health.check();
        out.write("<b>(ran health check)</b> &nbsp; &nbsp;");
    } %>
    <a href="index.jsp?action=checkTrace">Perform Trace Check</a> &nbsp; &nbsp;
    <% if ("checkTrace".equals(request.getParameter("action"))) {
        Health.checkTrace();
        out.write("<b>(ran Trace check)</b> &nbsp; &nbsp;");
    } %>
    <br/>
    <a target=_blank href="http://firewallcheck.netsec.ebay.com/firewallCheckOPS/">Check Firewalls</a> Passphrase:  isitopen
    &nbsp; &nbsp;
    <a href="index.jsp?reloadosprofiles=true">Reload OS Profiles</a> &nbsp; &nbsp;
    <a href="index.jsp?reloadskuinfo=true">Reload SKU Info</a> &nbsp; &nbsp;
    <a href="index.jsp?reloaddnsdomains=true">Reload DNS Domains</a> &nbsp; &nbsp;
    <a href="index.jsp?startwsmlistener=true" onclick="return confirm('Are you sure you want to listen to WSM?');">Start WSM Listener</a> &nbsp; &nbsp;
    <a href="index.jsp?stopwsmlistener=true" onclick="return confirm('Are you sure you want to stop listening to WSM?');">Stop WSM Listener</a> &nbsp; &nbsp;
    <a href="index.jsp?startkafkalistener=true" onclick="return confirm('Are you sure you want to listen to Kafka?');">Start Kafka Listener</a> &nbsp; &nbsp;
    <a href="index.jsp?stopkafkalistener=true" onclick="return confirm('Are you sure you want to stop listening to Kafka message bus?');">Stop Kafka Listener</a> &nbsp; &nbsp;
    <br/>
    <a target=_blank href="https://ewa.vip.eva.ebay.com/ewa/index.php?module=MultiSites&action=index">Site Analytics (rover)</a>
    <br style="clear:both"/>
    <form action="peers.jsp" method="POST">
    <div class="input-prepend">
    <span class="add-on"><i class="icon-bullhorn"></i></span><input id="Notify" type="text" class="input-xxlarge" style="margin-bottom:0" name="notify" placeholder="Notify All Users" value="<%=PaasContext.getStatus(PaasContext.NOTIFY, "")%>"/></div>
    </form>
    <form action="grepall.jsp" method="POST">
    <div class="input-prepend">
    <span class="add-on"><i class="icon-search"></i></span><input id="Search" type="text" class="input-xxlarge" style="margin-bottom:0" name="arg" placeholder="Grep All Peers" value=""/></div>
    </form>
    <hr/>
    <table cellpadding=4 cellspacing=4 border=0>
	<tr valign=top>
		<td><b>Hide Unscheduled</b></td>
	    <td><input type="checkbox" class="custom-control-input" onclick="calc();" id="hideunscheduled" name="hideunscheduled" style="display:inline-block;position:relative;bottom:3px; width:auto!important; border:1px solid #ccc" value="True"></td>
	</tr>
    <tr valign=top><td><B>Server Health</B></td>

    <% if (!PaasContext.isHealthy()) { %>
        <th><div class="alert-error">SERVER IS UNHEALTHY!</div></th>
        <td><a href="index.jsp?health=<%=PaasContext.UP%>" onclick='return confirm("Mark Server online?")'>Mark server up...</a></td>
    <% } else { %>
        <th><div class="alert-success">SERVER IS UP</alert></th>
        <td><a href="index.jsp?health=<%=PaasContext.DOWN%>" onclick='return confirm("Mark Server offline?")'>Mark server down...</a></td>
    <% } %>
    </tr>

    <tr valign=top><td><B>Cache Manager</B></td>
    <% if (!cache.isRunning()) { %>
        <th><div class="alert-error">Failed to Start</div></th>
    <% } else if (cache.isPaused()) { %>
        <th><div class="alert-error">CACHING IS PAUSED!</div></th>
        <td><a href="index.jsp?action=cunpause" onclick='return confirm("Enable caching?")'>Activate Caching...</a></td>
    <% } else { %>
        <th><div class="alert-success">Caching Is Active</div></th>
        <td><a href="index.jsp?action=cpause" onclick='return confirm("Pause Caching?")'>Pause Caching...</a></td>
    <% } %>
    </tr>

    <tr valign=top><td><B>Opsview Manager</B></td>
    <% if (!opsview.isEnabled()) { %>
        <th><div class="alert-error">Not Enabled</div></th>
    <% } else if (opsview.isPaused()) { %>
        <th><div class="alert-error">OPSVIEW IS PAUSED!</div></th>
        <td><a href="index.jsp?action=ounpause" onclick='return confirm("Enable opsview?")'>Activate Opsview...</a></td>
    <% } else { %>
        <th><div class="alert-success">Opsview Is Active</div></th>
        <td><a href="index.jsp?action=opause" onclick='return confirm("Pause Opsview?")'>Pause Opsview...</a></td>
    <% } %>
    </tr>

    <tr valign=top><td><B>Jobs Manager</B></td>
    <% if (jobsManager == null) { %>
        <th><div class="alert-error">FAILED STARTUP!</div></th>
    <% } else if (jobsManager.isPaused()) { %>
        <th><div class="alert-error">JOBS ARE PAUSED!</div></th>
        <td><a href="index.jsp?action=unpause" onclick='return confirm("Activate Jobs Manager?")'>Activate Jobs Manager...</a></td>
    <% } else { %>
        <th><div class="alert-success">Jobs Are Active</div></th>
        <td><a href="index.jsp?action=pause" onclick='return confirm("Pause Jobs Manager?")'>Pause Jobs Manager...</a>
        &nbsp; &nbsp;
        <a href="index.jsp?action=prune" onclick='return confirm("Prune old jobs?")'>Prune Older Jobs</a>
        </td>
    <% } %>
    </tr>

    <% if (jobsManager != null) {
    	JobsCronManager.checkScheduledJobsLocally();
        for (String name : jobsCronManager.getJobs()) {
        	String lastFire = null;
        	String exp = PaasContext.getProperty("job."+name+".cron");
        	if(StringUtils.isNotBlank(exp)){
        		exp = StringUtils.replaceOnce(exp, " ?", "");
        	}
        	for(String key: jobLastTriggerDate.keySet()){
        		if(StringUtils.containsIgnoreCase(key, name)){
        			lastFire = jobLastTriggerDate.get(key);
        			break;
        		}
        	}
        	String detail = "";
        	if(StringUtils.isNotBlank(lastFire) && StringUtils.isBlank(exp)){
        		detail = "  ["+lastFire+"]";
        	}else if(StringUtils.isBlank(lastFire) && StringUtils.isNotBlank(exp)){
        		detail = "  ["+exp+"]";
        	}else if(StringUtils.isNotBlank(lastFire) && StringUtils.isNotBlank(exp)){
        		detail = "  ["+exp+"] ["+lastFire+"]";
        	} 
        	
    %>
            <tr valign=top <% if (!jobsCronManager.isScheduled(name)){%>class="trhideclass1"<%}%> ><td><B><%=name%> <br/> <%=detail%></B></td>
            <% if (!jobsCronManager.isScheduled(name)) { %>
                <th><div class="alert-info">Not Scheduled</div></th>
                <td><a href="index.jsp?action=schedule&job=<%=name%>" onclick='return confirm("Schedule CRON <%=name%>?")'>Schedule <%=name%>...</a></td>
                <td><a href="index.jsp?action=runNow&job=<%=name%>" onclick='return confirm("Run immediatly CRON <%=name%>?")'>Run now <%=name%>...</a></td>
            <% } else { %>
                <th><div class="alert-success">Scheduled</div></th>
                <td><a href="index.jsp?action=unschedule&job=<%=name%>" onclick='return confirm("Unschedule CRON <%=name%>?")'>Unschedule <%=name%>...</a></td>
                <td><a href="index.jsp?action=runNow&job=<%=name%>" onclick='return confirm("Run immediatly CRON <%=name%>?")'>Run now <%=name%>...</a></td>
            <% } %>
        </tr>

    <%  }
      }
    %>

    <tr valign=top><td><B>Server Log Level</B></td>
    <td>
        <table border=0 cellpadding=4 width='120px'>
        <tr <%=(level == Logger.SEV_ERROR) ? "class='alert-success'" : ""%>>
        <td>&nbsp; <a href='index.jsp?loglevel=error'>
        <b>Error</b></a></td></tr>
        <tr <%=(level == Logger.SEV_WARN) ? "class='alert-success'" : ""%>>
        <td>&nbsp; <a href='index.jsp?loglevel=warn'>
        <b>Warning</b></a></td></tr>
        <tr <%=(level == Logger.SEV_INFO) ? "class='alert-success'" : ""%>>
        <td>&nbsp; <a href='index.jsp?loglevel=info'>
        <b>Info</b></a></td></tr>
        <tr <%=(level == Logger.SEV_DEBUG) ? "class='alert-success'" : ""%>>
        <td>&nbsp; <a href='index.jsp?loglevel=debug'>
        <b>Debug</b></a></td></tr>
        </table>
    </td></tr>
    </table>
<br/>
<hr/>
<%
    String path = PaasContext.getProperty("ctx.overrides.dir") + "/" + PaasContext.getProperty("ctx.overrides.file");
    File f = new File(path);
    if (f.exists())
    {
    	out.write("<div class='alert alert-info'><b>Overrides</b> ");
    	out.write("found at <b>" + path + "</b><span style=\"float:right;\">"+
    			         "<a class=\"btn btn-mini btn-info\" onclick=\"return confirm('Deploy reparooverrides to all peers in cluster?')\" href=\"/reparo/utilities/deployreparooverrides\">deploy</a>"+
    			         "</span></div><pre>");
            FileInputStream in = new FileInputStream(f);
            int c;
            while ((c = in.read()) != -1) {
                out.write(c);
            }
            in.close();
            out.write("</pre><br/>");
    }
    else
    {
        out.write("<div class='alert alert-success'><b>Overrides</b> ");
        out.write("not found at " + path + "</div><br/>");
    }
%>
</div>
 <%if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISSU))) { %>
<form action="/reparo/utilities/uploadanddeployreparooverrides" method="post" onsubmit="return validateForm()" enctype="multipart/form-data">
    <input class="btn btn-mini btn-info" type="submit" value="Upload reparo.overrides"/>
    <input type="file" name="file" id="file"/>
</form>
<% } %>
            
<%@include file="footer.jsp"%>
<script type="text/javascript">
function validateForm() {
	var file = $("#file").val();
	if (file.length == 0) {
		alert("please select a file to upload to all peers");
		return false;
	}
	return true;
}
function calc()
{
  if (document.getElementById('hideunscheduled').checked) 
  {
	  $('.trhideclass1').hide();
  } else {
	  $('.trhideclass1').show();
  }
}
</script>
