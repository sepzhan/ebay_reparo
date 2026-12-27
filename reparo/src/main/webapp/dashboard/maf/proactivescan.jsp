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
    <jsp:param name="header" value="racks" />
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
    <b>No scanned racks found.</b>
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
    
    <% List<Entity> racks = result.getResult();
    if (racks.size() > 0) { %>
    
    		<table class="table table-condensed table-nonfluid"><tbody><tr>
    			<td style="text-align:center"><b>Healthy</b><br/><div class="btn btn-success btn-small" onclick="filterContent('healthy');"><h4><%=metaData.get("healthy")%></h4></div></td>
    			<td style="text-align:center"><b>Unhealthy</b><br/><div class="btn btn-danger btn-small" onclick="filterContent('unhealthy');"><h4><%=metaData.get("unhealthy")%></h4></div></td>
    			<td style="text-align:center"><b>Inconclusive</b><br/><div class="btn btn-warning btn-small" onclick="filterContent('inconclusive');"><h4><%=metaData.get("inconclusive")%></h4></div></td>
    		</tr></tbody></table>
    		<br/>
    		<p>Overall schedulability is <b><%=metaData.get("schedulability")%></b></p>
    		<p>Tess schedulability is <b><%=metaData.get("tessSchedulability")%></b></p>
    		<p>Non-Tess schedulability is <b><%=metaData.get("nonTessSchedulability")%></b></p>
    		<br/>
    		<table id="table1" class="tablesorter table table-bordered table-striped table-condensed">
		    <thead>
		    <tr><th>Rack</th><th>RR</th><th>Last Scanned</th><th>Status</th><th>Unhealthy Pools</th><th>Failed Health Monitors</th><th>Rerun</th></tr>
		    </thead><tbody>
		    <% for (Entity erack : racks) {
		    		String rackid = erack.get("rack");
		    		String jobid = erack.get("last_job");
		    		String fpools = erack.get("last_fpools");
		    		int maxSize = 80;
		    		if (fpools.length() > maxSize) {
		    			fpools = fpools.substring(0, maxSize) + "...";
		    		}
		    		String failedhms = erack.get("failed_hms");
		    		if (failedhms.length() > maxSize) {
		    			failedhms = failedhms.substring(0, maxSize) + "...";
		    		}
		    %>
		    	<tr>
				<td> <a href="/reparo/jobs/details/<%=ServletUtils.urlEncode(jobid)%>"> <%=rackid%> </a> </td>
				<td><%=erack.get("rr")%></td>
				<td><%=erack.get("last_run_end")%></td>
				<td><%=erack.get("overall_status")%></td>
				<td><%=fpools%> &nbsp;
				<% if (!StringUtils.equals(fpools, "[]")) { %>
					<a href="/reparo/maf/viewpools/<%=rackid%>"><small><i class="icon-list" style="float:right"></i></small></a>
				<% } %>
				</td>
				<td><%=failedhms%> &nbsp;
				<% if (!StringUtils.equals(failedhms, "[]")) { %>
					<a href="/reparo/maf/viewfailedhms/<%=rackid%>"><small><i class="icon-list" style="float:right"></i></small></a>
				<% } %>
				</td>
				<td> <a onclick="return confirm('Are you sure you want to scan now?');" href="/reparo/racks/mafvalidate/<%=rackid%>"><small><i class="icon-refresh"></i></small></a> </td>
				</tr>
		    <% } %>
	    	</tbody></table>
	    	
	    	<% if (total > 0) { %>
			    <small>Showing <%=Integer.toString(skip + 1)%> to <%=Integer.toString(limit)%></small>
			<% } %>
			<% if (total > limit) { %>
			    &nbsp; &nbsp;
			    <small><a href="/reparo/maf/proactivescan?<%=ufilter%>skip=<%=Integer.toString(skip + 1000)%>&limit=<%=Integer.toString(limit + 1000)%>">More Racks...</a></small>
			<% } %>
			<br/><br/>
			<div><a target=_blank href="/reparo/maf/proactivescan?<%=ufilter%>skip=0&limit=<%=totalstr%>&output=csv">Download Full Report</a></div>
			
    	 	
    <% } else {%>
    		<b>No scanned racks found.</b>
    <% } %>
<% } %>
</div>
<script type="text/javascript">
function filterContent(value) {
	window.location.href = "/reparo/maf/proactivescan?filter="+value;	
}
$("#table1").tablesorter({sortList: [[2,1]]});
</script>
<%@include file="../../apifooter.jsp"%>
