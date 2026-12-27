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
    <jsp:param name="header" value="hmdetails" />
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
    <b>No failed health monitors found.</b>
<% } else { 
	String rack = result.getMetadata().get("rack");
    List<Entity> ehms = result.getResult();
    if (ehms.size() > 0) { %>
    
		<br/>
		<b>Failed health monitors for <%=rack%> </b>
		<br/><br/>
		
		<table id="table1" class="tablesorter table table-bordered table-striped table-condensed">
	    <thead>
	    <tr><th>Cluster</th><th>Namespace</th><th>Health Monitor</th></tr>
	    </thead><tbody>
	    <% for (Entity ehm : ehms) { %>
	    	<tr>
			<td><%=ehm.get("cluster")%></td>
			<td><%=ehm.get("namespace")%></td>
			<td><%=ehm.get("hmname")%></td>
			</tr>
	    <% } %>
    	</tbody></table>
    	 	
    <% } else {%>
    		<b>No failed health monitors found for <%=rack%>.</b>
    <% } %>
<% } %>
</div>
<script type="text/javascript">
$("#table1").tablesorter({sortList: [[0,0]]});
</script>
<%@include file="../../apifooter.jsp"%>
