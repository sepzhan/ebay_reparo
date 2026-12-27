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
    <jsp:param name="header" value="hmresult" />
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
    <b>Did not find any health monitors for the selected MAF job.</b>
<% } else { %>
    <%
    Entity metaData = result.getMetadata();
    %>
    
    <% List<Entity> hmlist = result.getResult();
    if (hmlist.size() > 0) { %>  
    		<table class="table table-condensed table-nonfluid"><tbody><tr>
    			<td style="text-align:center"><b>Total Health Monitors</b><br/><div class="btn btn-success btn-small"><h4><%=hmlist.size()%></h4></div></td>
    		</tr></tbody></table>
    		<br/>
    		
    		<table id="table1" class="tablesorter table table-bordered table-striped table-condensed">
	    <thead>
	    <tr><th>HM Name</th><th>Namespace</th><th>Cluster</th><th>Additional Info</th><th>Point Of Contact</th><th>URL</th><th>Status</th>
	    </thead><tbody>
	    <% for (Entity hm : hmlist) { %>
	    	<tr>
				<td><%=hm.get("hmname")%></td>
				<td><%=hm.get("namespace")%></td>
				<td><%=hm.get("cluster")%></td>
				<td><%=hm.get("additionalInfo")%></td>
				<td><%=hm.get("pointOfContact")%></td>
				<td><a href="<%=hm.get("url")%>">query</a></td>
				<td>
				<% if (StringUtils.equalsIgnoreCase(hm.get("status"), "succeeded") || 
						StringUtils.equalsIgnoreCase(hm.get("status"), "ignored")) { %>
					<font color="green"> <%=hm.get("status")%> </font>
				<% } else { %>
					<font color="red"> <%=hm.get("status")%> </font>
				<% } %>
				</td>
			</tr>
	    <% } %>
    	</tbody></table>
    	 	
    <% } else {%>
    		<b>Did not find any health monitors for the selected MAF job.</b>
    <% } %>
    
    <script type="text/javascript">
		$("#table1").tablesorter({sortList: [[0,0]]});
	</script>

<% } %>
</div>

<%@include file="../../apifooter.jsp"%>
