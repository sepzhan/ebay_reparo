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
    <jsp:param name="header" value="unhealthypools" />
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
    <b>No unhealthy pools found.</b>
<% } else { %>
    <%
    Entity metaData = result.getMetadata();
    String ufilter = "";
    if (!StringUtils.isBlank(it.getFilter())) {
        ufilter = "filter=" + it.getFilter() + "&";
    }
    int skip = 0;
	int limit = 1000;
	String skipstr = metaData.get("skip");
	String limitstr = metaData.get("limit");
	String totalstr = metaData.get("total");
	int total = Integer.parseInt(totalstr);
	if (!StringUtils.isBlank(skipstr)) {
	    try {
	        skip = Integer.parseInt(skipstr);
	    } catch (Exception nfe) {
	        //ignore
	    }
	}
	if (!StringUtils.isBlank(limitstr)) {
	    try {
	        limit = Integer.parseInt(limitstr);
	    } catch (Exception nfe) {
	        //ignore
	    }
	}
    %>
    
    <% List<Entity> pools = result.getResult();
    if (pools.size() > 0) { %>
    
    		<table class="table table-condensed table-nonfluid"><tbody><tr>
    			<td style="text-align:center"><b>C3</b><br/><div class="btn btn-success btn-small" onclick="filterContent('C3');"><h4><%=metaData.get("c3")%></h4></div></td>
    			<td style="text-align:center"><b>Cassini</b><br/><div class="btn btn-danger btn-small" onclick="filterContent('Cassini');"><h4><%=metaData.get("cassini")%></h4></div></td>
    			<td style="text-align:center"><b>Tess</b><br/><div class="btn btn-warning btn-small" onclick="filterContent('Tess');"><h4><%=metaData.get("tess")%></h4></div></td>
    		</tr></tbody></table>
    		<br/>
    		
    		<table id="table1" class="tablesorter table table-bordered table-striped table-condensed">
		    <thead>
		    <tr><th>Name</th><th>Domain</th><th>Type</th><th>Namespace</th><th>Targeted</th><th>Threshold</th><th>Users</th><th>Jira Project</th><th>Last Identified</th>
		    </thead><tbody>
		    <% for (Entity epool : pools) { 
		    		String pool = epool.get("pool");
		    		String poolkey = pool;
		    		if (pool.contains("|")) {
		    			String[] nug = pool.split("\\|");
		    			String asAttr = nug[2];
		    			String asValue = nug[3];
		    			if (asAttr.startsWith("applicationservice.cms.tess.io") || asAttr.startsWith("apps.tess.io") || 
							asAttr.startsWith("application.tess.io")) {
						poolkey = asValue;
					} else {
						poolkey = asAttr;
					}
		    		}
		    %>
		    		<tr>
				<td><%=poolkey%></td>
				<td><%=epool.get("domain")%></td>
				<td><%=epool.get("type")%></td>
				<td><%=epool.get("namespace")%></td>
				<td><%=epool.get("targeted")%></td>
				<td><%=epool.get("threshold")%></td>
				<td><%=epool.get("users")%></td>
				<td><%=epool.get("jira")%></td>
				<td><%=epool.get("last_identified")%></td>
				</tr>
		    <% } %>
    	 	</tbody></table>
    	 	
    	 	<% if (total > 0) { %>
			    <small>Showing <%=Integer.toString(skip + 1)%> to <%=Integer.toString(limit)%></small>
			<% } %>
			<% if (total > limit) { %>
			    &nbsp; &nbsp;
			    <small><a href="/reparo/maf/unhealthypools?<%=ufilter%>skip=<%=Integer.toString(skip + 1000)%>&limit=<%=Integer.toString(limit + 1000)%>">More Pools...</a></small>
			<% } %>
			<br/><br/>
			<div><a target=_blank href="/reparo/maf/unhealthypools?<%=ufilter%>skip=0&limit=<%=totalstr%>&output=csv">Download Full Report</a></div>
			
    	 	
    <% } else {%>
    		<b>No unhealthy pools found.</b>
    <% } %>
<% } %>
</div>
<script type="text/javascript">
function filterContent(value) {
	window.location.href = "/reparo/maf/unhealthypools?filter="+value;
}
$("#table1").tablesorter({sortList: [[1,0]]});
</script>
<%@include file="../../apifooter.jsp"%>
