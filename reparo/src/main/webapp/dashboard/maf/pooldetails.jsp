<%@page import="java.net.URLEncoder" %>
<%@page import="java.util.Map" %>
<%@page import="java.util.TreeSet" %>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@include file="../../header.jsp"%>
<jsp:include page="../navbar.jsp">
    <jsp:param name="header" value="pooldetails" />
</jsp:include>
<div class="resultdata">
<%
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null) ? null : it.getResult());
%>
<span style="float:right">
<a href="/reparo/maf/proactivescan">Proactive Health Scan</a><br/>
</span>
<%
if (result == null) {
%>
    <b>Unhealthy pool details not found.</b>
<% } else { 
	String rack = result.getMetadata().get("rack");
    List<Entity> epools = result.getResult();
    if (epools.size() > 0) { %>
    
    		<br/>
    		<b>Unhealthy pools on <%=rack%> </b>
    		<br/><br/>
    		
    		<table id="table1" class="tablesorter table table-bordered table-striped table-condensed">
	    <thead>
	    <tr><th>Name</th><th>Domain</th><th>Type</th><th>Namespace</th><th>Targeted</th><th>Threshold</th><th>Users</th><th>Jira</th></tr>
	    </thead><tbody>
	    <% for (Entity epool : epools) { %>
	    		<tr>
			<td><%=epool.get("pool")%></td>
			<td><%=epool.get("domain")%></td>
			<td><%=epool.get("type")%></td>
			<td><%=epool.get("namespace")%></td>
			<td><%=epool.get("targeted")%></td>
			<td><%=epool.get("threshold")%></td>
			<td><%=epool.get("users")%></td>
			<td><%=epool.get("jira")%></td>
			</tr>
	    <% } %>
    	 	</tbody></table>
    	 	
    <% } else {%>
    		<b>Unhealthy pool details not found for <%=rack%>.</b>
    <% } %>
<% } %>
</div>
<script type="text/javascript">
$("#table1").tablesorter({sortList: [[1,0]]});
</script>
<%@include file="../../apifooter.jsp"%>
