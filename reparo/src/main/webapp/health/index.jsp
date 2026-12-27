<%@page import="com.ebay.cloud.reparo.cache.CacheManager" %>
<%@page import="com.ebay.cloud.reparo.config.PaasContext" %>
<%@page import="com.ebay.cloud.reparo.jobs.JobsManager" %>
<%@page import="com.ebay.cloud.reparo.peers.PeersManager" %>
<%@page import="com.ebay.cloud.reparo.jobs.JobsCronManager" %>
<%@page import="com.ebay.cloud.reparo.timer.*" %>
<%@page import="com.ebay.cloud.reparo.util.DateUtil" %>
<%@page import="java.util.*"%>
<%@include file="../header.jsp"%>
<% 
JobsManager jobsManager = JobsManager.getInstance();
JobsCronManager jobsCronManager = jobsManager.getCronManager();
CacheManager cache = CacheManager.getInstance();
PeersManager peersManager = PeersManager.getInstance();
String lastCheck = PaasContext.getStatus("healthcheck", null);
String lastCache = PaasContext.getStatus("cachecheck", null);
List<String> peers = peersManager.getDeployedPeers();
String urlpath = (request.isSecure() ? "https://" : "http://") + PaasContext.getFQDN() + 
    ":" + request.getServerPort();
%>
<div class="container-fluid">
  <%@include file="../notify.jsp"%>
  <h2>Service Health</h2>
  <div class="row-fluid">
    <div class="span6">
        <table border=0 cellpadding=2 cellspacing=2>
        <tr><td>Reparo</td>
            <% if (PaasContext.isHealthy()) { %>
                <th><div class="alert-success">Healthy</div></th>
            <% } else { %>
                <th><div class="alert-error">Unhealthy</div></th>
            <% } %>
        </tr>
        <tr><td>Environment</td><td><%=PaasContext.getEnvironment()%> &nbsp; / &nbsp; <%=PaasContext.getAppName()%></td></tr>
        <tr><td>Service URI</td><td><%=PaasContext.getProperty("reparo.uri")%></td></tr>
        <tr><td>Start Time</td><td><%=new Date(PaasContext.getStartTime())%></td></tr>
        <tr><td>Status</td><td>
            <a href="<%=urlpath%>/admin/v3console/ValidateInternals">ValidateInternals</a> &nbsp; &nbsp;
            <a href="/reparo/admin/ValidateInternals">MonitorInternals</a> &nbsp; &nbsp;
        </td></tr>
        <tr><td>Trace</td>
            <% if (!PaasContext.getBooleanProperty("trace.enable", true)) { %>
                <th><div class="alert-info">Not Enabled</div></th>
            <% } else if (PaasContext.isSiteOutage()) { %>
                <th><div class="alert-error">DENY (site outage)</div></th>
            <% } else { %>
                <th><div class="alert-success">Approved</div></th>
            <% } %>
        </tr>
        <tr><td nowrap>Jobs Manager</td>
            <% if (jobsManager == null) { %>
                <th><div class="alert-error">FAILED STARTUP</div></th>
            <% } else if (jobsManager.isPaused()) { %>
                <th><div class="alert-error">Paused</div></th>
            <% } else { %>
                <th><div class="alert-success">Running</div></th>
            <% } %>
        </tr>
        <% if (jobsManager != null) { 
            for (String name : jobsCronManager.getJobs()) {
        %>
                <tr><td><%=name%></td>
                    <% if (!jobsCronManager.isScheduled(name)) { %>
                        <th><div class="alert-info">Not Scheduled</div></th>
                    <% } else { %>
                        <th><div class="alert-success">Scheduled</div></th>
                    <% } %>
                </tr>
        <% 
            } 
        }

        if (cache != null) {  %>
            <tr><td>Cache</td>
                <% if (cache.isRunning()) { %>
                    <th><div class="alert-success">Running</div></th>
                <% } else if (cache.isPaused()) { %>
                    <th><div class="alert-error">Paused</div></th>
                <% } else { %>
                    <th><div class="alert-error">Not Running</div></th>
                <% } %>
            </tr>
        <% 
        }
        %>
        <tr><td>Authentication</td><td>
            <% if (PaasContext.getBooleanProperty("auth.iaas.enable", false)) { %>
                IAAS /login
            <% } else if (PaasContext.getBooleanProperty("auth.reparo.enable", false)) { %>
                PROD REPARO <%=PaasContext.getProperty("auth.reparo.uri")%>
            <% } else { %>
                CloudSecurity LDAP
            <% } %>
        </td></tr>
        <% if ((lastCheck != null) && (peers != null)) { %>
            <tr><td>Peers Health</td><td><%=PaasContext.getStatus("peers.health", "")%></td></tr>
        <% } %>
        <% if (peers != null) { %>
        <tr><td><a href="/console/peers.jsp">Peers</a></td><td>
            <% 
            int num = 0;
            for (String peer : peers) {
                if (num > 1) {
                    out.write("<br/>");
                    num = 0;
                }
                num++;
            %>
                <a target=_blank href="http://<%=peer%>:8080/"><%=peer%></a>
            <% } %>
        </td></tr>
        <% } %>
        <tr><td>Datacenters Managed</td><td><%=PaasContext.getProperty("ctx.datacenters")%></td></tr>
        <tr><td>Availability Zones</td><td><%=PaasContext.getProperty("ctx.availability.zones")%></td></tr>
    </table>
    </div>
    <div class="span6">
        <b>System Status</b><br/>
        Last Checked: <%=(lastCheck != null) ? lastCheck : "never"%><br/>
        Last Cached: <%=(lastCache != null) ? lastCache : "never"%><br/>
        <table border=0 cellpadding=2 cellspacing=2>
        <%
            Map<String,String> map = PaasContext.getStatuses();
            TreeSet<String> keys = new TreeSet<String>(map.keySet());
            for (String key : keys) { 
                if ("lastAlert".equals(key)) {
                    out.write("<tr valign=top><td>" + key + "</td><td>" + DateUtil.format(Long.parseLong(map.get(key)) * 1000) + "</tr>");
                } else if (!"healthcheck".equals(key) && !"cachecheck".equals(key)) {
                    out.write("<tr valign=top><td>" + key + "</td><td>" + map.get(key) + "</tr>");
                }
            }
        %>
        </table>
        <br/>
        <a href="outage.jsp">Outage Codes</a>
    </div>
  </div>
  <br/>
  <%@include file="services.jsp"%>
  <br/>
  <div class="row-fluid">
    <%
        Chart c = new Chart("timerCounter", "API.Requests");
        c.generate(out);
    %>
    <%
        c = new Chart("timer", "API.Requests");
        c.generate(out);
    %>
  </div>
  <div class="row-fluid">
    <%
        c = new Chart("counter", "Health.CPU");
        c.generate(out);
    %>
    <%
        c = new Chart("counter", "Health.Threads");
        c.generate(out);
    %>
    <%
        c = new Chart("counter", "Health.MemoryMB");
        c.generate(out);
    %>
  </div>
  <%@include file="../footer.jsp"%>
</div>
</body>
</html>
