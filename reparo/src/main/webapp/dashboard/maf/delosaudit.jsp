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
    <jsp:param name="header" value="delosaudit" />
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
    <b>Did not find any assets to be recommed.</b>
<% } else { %>
    <%
    Entity metaData = result.getMetadata();
    %>
    
    <% List<Entity> assets = result.getResult();
    if (assets.size() > 0) { %>  
    		<table class="table table-condensed table-nonfluid"><tbody><tr>
    			<td style="text-align:center"><b>Assets To Be Recommed</b><br/><div class="btn btn-success btn-small"><h4><%=metaData.get("all")%></h4></div></td>
    		</tr></tbody></table>
    		<br/>
    		
    		<table id="table1" class="tablesorter table table-bordered table-striped table-condensed">
	    <thead>
	    <tr><th>Asset</th><th>Delos Status</th><th>Timestamp</th><th>MAF Status</th><th>MAF Jobid</th><th>Action</th>
	    </thead><tbody>
	    <% for (Entity easset : assets) { %>
	    	<tr>
				<td><%=easset.get("assetid")%></td>
				<td><%=easset.get("delosstatus")%></td>
				<td><%=easset.get("decommedon")%></td>
				<td><%=easset.get("mafstatus")%></td>
				<td><%=easset.get("mafjobid")%></td>
				<td><a onclick="return confirm('Are you sure you want to recom the assets from the MAF job?');" href="/reparo/maf/recom/<%=easset.get("mafjobid")%>">Recom</a></td>
			</tr>
	    <% } %>
    	 </tbody></table>
    	 	
    <% } else {%>
    		<b>Did not find any assets to be recommed.</b>
    <% } %>
    
    <script type="text/javascript">
		$("#table1").tablesorter({sortList: [[2,1]]});
	</script>

<% } %>
</div>

<%@include file="../../apifooter.jsp"%>
