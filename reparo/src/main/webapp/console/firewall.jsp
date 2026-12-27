<%@page import="java.net.InetSocketAddress" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.config.PaasContext" %>
<%@page import="java.util.Set" %>
<%@page import="java.util.TreeSet" %>
<%@page import="com.ebay.cloud.reparo.config.FirewallHealth" %>
<%@include file="nav.jsp"%>
<div id="page">
<h2>Firewall Connectivity to Dependent Services</h2>
<table cellspacing="2" cellpadding="2" border="0">
<%
	FirewallHealth s = new FirewallHealth();
	s.check(true);
	Entity e = s.getStatus();
	Set<String> keys = e.getKeys();
    TreeSet<String> sorted = new TreeSet<String>(keys);
    for (String key : sorted) {
%>
        <tr valign=top><td><%=key%></td>
    	<%
    		if ("OK".equalsIgnoreCase(e.get(key))) {
    	%>
               <th style="word-wrap:break-word;min-width:400px;"><div class="alert-success"><%=e.get(key)%></div></th></tr>
        <% } else { %>
            <th style="word-wrap:break-word; min-width:400px;"><div class="alert-error"><%=e.get(key)%></div></th></tr>
        <% } %>
    <% } %>
</table>
</div>
<%@include file="footer.jsp"%>
