<%@page import="java.net.SocketAddress" %>
<%@page import="java.util.Collection" %>
<%@page import="java.util.List" %>
<%@page import="java.util.Map" %>
<%@page import="com.ebay.cloud.reparo.cache.CacheManager" %>
<%@page import="com.ebay.cloud.reparo.timer.Chart" %>
<%@page import="com.ebay.cloud.reparo.util.DateUtil" %>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@include file="nav.jsp"%>
<% CacheManager cache = CacheManager.getInstance(); %>
<div id="page">
<% if (cache.isRunning()) {
    String action = request.getParameter("action");
    if ("flush".equals(action)) {
        cache.flush();
        out.write("<b>Caches flushed...</b><br/>");
    } else if ("test".equals(action)) {
        cache.set("CacheTest", "Test (30sec timeout): " + DateUtil.now(), 30);
    } else if ("reset".equals(action)) {
        cache.hardReset();
        out.write("<b>Caches reset...</b><br/>");
    }
%>
    <span style="float:right">
    <a href="caches.jsp?action=flush">Flush Caches</a> &nbsp; &nbsp;
    <a href="caches.jsp?action=reset">Reset Opsview Caches</a> &nbsp; &nbsp;
    <a href="caches.jsp?action=test">Check Cache</a><br/>
    <small><%=StringUtils.defaultString((String)cache.get("CacheTest"))%></small>
    </span>
<% } %>
<h2>Cache Servers
<% if (cache.isRunning() && PaasContext.getBooleanProperty("hazelcast.enable", true)) { %>
    <small>(<%=cache.isLeader() ? "Leader Node" : "not leader"%>)</small>
<% } %>
</h2>
<%
if (!cache.isRunning()) {
    out.write("Cache servers not enabled or failed to start."); 
} else {
    Collection<SocketAddress> caches = cache.getAvailableServers();
    if(PaasContext.getBooleanProperty("hazelcast.enable", true)){
    	out.write("<br/>With hazelcast as backend cache service, the cache client only needs to connect to the local instance.");
    }
    out.write("<br/>Connected servers: " + (caches != null ? StringUtils.join(caches, ", ") : "n/a"));
    out.write("<br/>");
    caches = cache.getUnavailableServers();
    out.write("Unavailable Servers: " + (caches != null ? caches.size() == 0 ? "none" : StringUtils.join(caches, ", ") : "n/a"));
    out.write("<br/><hr/>");
    try {
        Map<SocketAddress, Map<String, String>> stats = cache.getStats();
        if (stats != null) {
            for (Map.Entry<SocketAddress, Map<String, String>> e : stats.entrySet()) {
                Map<String, String> map = e.getValue();
    %>
                <h3>Cache <%=e.getKey()%></h3><br/>
                <table border=0 cellpadding=2 cellspacing=2>
                <tr><td><b>Stat</b></td><td><b>Value</b></td></tr>
                <% 
                    if (map != null && map.entrySet() != null) {
                        for (Map.Entry<String, String> m : map.entrySet()) {
                %>
                            <tr valign=top><td nowrap><%=m.getKey()%></td>
                            <td><%=m.getValue()%></td></tr>
                <%
                        }
                    }
                %>
                </table>
    <%
            }
        } else {
            out.write("No cache statistics available.");
        }
    } catch (Exception e) {
        out.write("Failure retrieving stats: " + e.getMessage());
    }
}

out.write("<br/>");

String[] COUNTERS = { "Cache.HIT", "Cache.MISS", "Cache.SET", "Cache.DELETE", "Cache.TIMEOUT", "Cache.ERROR" };

int count = 0;
out.print("<div class='row-fluid'>");
for (String name : COUNTERS) {
    Chart c = new Chart("counter", name);
    c.generate(out);
}
out.print("</div>");
%>
</div>
<%@include file="footer.jsp"%>
