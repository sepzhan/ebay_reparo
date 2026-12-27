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
    <jsp:param name="header" value="tessmaintenance" />
</jsp:include>
<div class="resultdata">
<%
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null) ? null : it.getResult());
%>

<span style="float:right">
<a href="/dashboard/maf/index.jsp">MAF</a><br/>
</span>

<%
if (result == null) {
%>
    <b>Did not find any Tess assets in maintenance.</b>
<% } else { %>
    <%
    Entity metaData = result.getMetadata();
    %>  
    <% List<Entity> assets = result.getResult();
    if (assets.size() > 0) { %>  
    		<table class="table table-condensed table-nonfluid"><tbody><tr>
    			<td style="text-align:center"><b>Tess Assets In Maintenance</b><br/><div class="btn btn-success btn-small"><h4><%=metaData.get("all")%></h4></div></td>
    		</tr></tbody></table>
    		<br/>
    		
    		<table id="table1" class="tablesorter table table-bordered table-striped table-condensed">
	    <thead>
	    <tr><th>Asset</th><th>AZ</th><th>Cluster</th><th>Start</th><th>End</th><th>Reason</th><th>Description</th><th>Contact</th>
	    </thead><tbody>
	    <% for (Entity easset : assets) { %>
	    	<tr>
				<td><%=easset.get("assetid")%></td>
				<td><%=easset.get("az")%></td>
				<td><%=easset.get("cluster")%></td>
				<td><%=easset.get("start")%></td>
				<td><%=easset.get("end")%></td>
				<td><%=easset.get("cr")%></td>
				<td><%=easset.get("description")%></td>
				<td><%=easset.get("contact")%></td>
			</tr>
	    <% } %>
    	 </tbody></table>
    	 	
    <% } else {%>
    		<b>Did not find any Tess assets in maintenance.</b>
    <% } %>
    
    <script type="text/javascript">
		$("#table1").tablesorter({sortList: [[4,1]]});
	</script>

<% } %>
</div>

<%@include file="../../apifooter.jsp"%>
