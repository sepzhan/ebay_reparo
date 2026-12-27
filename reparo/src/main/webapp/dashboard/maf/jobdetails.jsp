<%@page import="java.net.URLEncoder" %>
<%@page import="java.util.Map" %>
<%@page import="java.util.TreeSet" %>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.helpers.ServiceHealth" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServer" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateConstants" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@include file="../../header.jsp"%>
<jsp:include page="../navbar.jsp">
    <jsp:param name="header" value="jobdetails" />
</jsp:include>
<div class="resultdata">
<%
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null) ? null : it.getResult());
if (result == null) {
%>
    <b>No hosts found.</b>
<% } else { %>
    <%
    Entity metaData = result.getMetadata();
    String user = metaData.get("user");
    String jobid = metaData.get("jobid");
    String newfilter = null;
    if (!StringUtils.isBlank(user)){
    		newfilter = "user="+user+"&jobid="+jobid;
    } else {
    		newfilter = "jobid="+jobid;
    }
    String ftype = null;
    boolean filter = false;
    if (!StringUtils.isBlank(it.getFilter())) {
        filter = true;
        ftype = it.getFilter();
    }
    %>
    <span style="float:right">
    <br />
    <a href="/dashboard/maf/index.jsp">MAF</a> &nbsp;/&nbsp;
    <% if (!StringUtils.isBlank(user)){ %>
    		<a href="/reparo/maf/jobs?days=<%=PaasContext.getProperty("maf.jobs.history.days")%>&user=<%=user%>">My Jobs</a>
    	<% } else { %>
    		<a href="/reparo/maf/jobs?days=<%=PaasContext.getProperty("maf.jobs.history.days")%>">All Jobs</a>
    	<% } %>
    	<% if (!StringUtils.isBlank(user) && Integer.parseInt(metaData.get("paused"))>0){ %>
    		<br />
    		<a href="/reparo/maf/resumemafjobid/<%=jobid%>">Resume Paused Jobs</a>
    	<% } %>
	</span>
	
    <table class="table table-condensed table-nonfluid"><tbody><tr>
    		<td style="text-align:center"><b>Completed</b><br/><div class="btn btn-success btn-small" onclick="filterContent('completed','<%=newfilter%>');"><h4><%=metaData.get("completed")%></h4></div></td>
    		<td style="text-align:center"><b>Scheduled</b><br/><div class="btn btn-warning btn-small" onclick="filterContent('scheduled','<%=newfilter%>');"><h4><%=metaData.get("scheduled")%></h4></div></td>
    		<td style="text-align:center"><b>In Progress</b><br/><div class="btn btn-small" onclick="filterContent('inprogress','<%=newfilter%>');"><h4><%=metaData.get("inprogress")%></h4></div></td>
    		<td style="text-align:center"><b>Paused</b><br/><div class="btn btn-info btn-small" onclick="filterContent('paused','<%=newfilter%>');"><h4><%=metaData.get("paused")%></h4></div></td>
    		<td style="text-align:center"><b>Failed</b><br/><div class="btn btn-danger btn-small" onclick="filterContent('failed','<%=newfilter%>');"><h4><%=metaData.get("failed")%></h4></div></td>
    		<td style="text-align:center"><b>Canceled</b><br/><div class="btn btn-small" onclick="filterContent('allcanceled','<%=newfilter%>');"><h4><%=metaData.get("allcanceled")%></h4></div></td>
    </tr></tbody></table>
    
    <% if (filter) { %>
    		<br />
    		<h4><%=ftype.toUpperCase()%></h4>
    		<br />
	   <% if(StringUtils.equals(ftype, "completed") || StringUtils.equals(ftype, "paused") || StringUtils.equals(ftype, "inprogress")
			|| StringUtils.equals(ftype, "failed") || StringUtils.equals(ftype, "allcanceled")) { %>
		<table id="table1" class="tablesorter table table-bordered table-striped table-condensed">
	    <thead><tr><th>Asset</th><th>Fqdn</th><th>Type</th><th>Maintenance_type</th><th>RR</th><th>AZ</th><th>VPC</th><th>Start_time (PT)</th><th>End_time (PT)</th>
	    <th>Duration</th><th>CR</th><th>Breakfix</th><th>Breakfix_status</th><th>Reparo_Job</th><th>Status</th>
	    <% if(StringUtils.equals(ftype, "allcanceled")) { %>
	    		<th>Reason</th>
	    <% } %>
	    </tr></thead><tbody>
	    <% for (Entity host : result.getResult()) {  %>
			<tr>
			<td><%=host.get("asset")%></td>
			<td><%=host.get("host")%></td>
			<td><%=host.get("type")%></td>
			<td><%=host.get("maintType")%></td>
			<td><%=host.get("rr")%></td>
			<td><%=host.get("az")%></td>
			<td><%=host.get("vpc")%></td>
			<td><%=host.get("start_time")%></td>
			<td><%=host.get("end_time")%></td>
			<td>
			<% if(host.get("duration") == null) { %>
				-
			<% } else { %>
				<%=host.get("duration")%>
			<% } %>
			</td>
			<td><%=host.get("cr")%></td>
			<td><%=host.get("breakfix")%></td>
			<td><%=host.get("breakfix_status")%></td>
			<td>
			<% if(StringUtils.isNotBlank(host.get("reparojobid"))) { %>
				<a href="/reparo/jobs/details/<%=ServletUtils.urlEncode(host.get("reparojobid"))%>">view job</a>
			<% } else { %>
				-
			<% } %>
			</td>
			<td><%=host.get("status")%></td>
			<% if(StringUtils.equals(ftype, "allcanceled")) { %>
				<td><%=host.get("reason")%></td>
			<% } %>
			</tr>
		<% } %>
	<% } else if(StringUtils.equals(ftype, "scheduled")) { %>
		<table id="table2" class="tablesorter table table-bordered table-striped table-condensed">
	    <thead><tr><th>Asset</th><th>Fqdn</th><th>Type</th><th>Maintenance_type</th><th>RR</th><th>AZ</th><th>VPC</th><th>Start_time (PT)</th><th>Breakfix</th>
	    <th>Breakfix_status</th><th>Status</th>
	    </tr></thead><tbody>
	    <% for (Entity host : result.getResult()) {  %>
			<tr>
			<td><%=host.get("asset")%></td>
			<td><%=host.get("host")%></td>
			<td><%=host.get("type")%></td>
			<td><%=host.get("maintType")%></td>
			<td><%=host.get("rr")%></td>
			<td><%=host.get("az")%></td>
			<td><%=host.get("vpc")%></td>
			<td><%=host.get("schedule_start")%></td>
			<td><%=host.get("breakfix")%></td>
			<td><%=host.get("breakfix_status")%></td>
			<td><%=host.get("status")%></td>
			</tr>
		<% } %>
	<% } %>
    </tbody></table>
    <% } else { %>
    		<div class="selectFilter">
        		<p class="info"> Select a filter above to display the results</p>
    		</div>
 	<% } %>
 	<script type="text/javascript">
		function filterContent(value,morefilters) {
			window.location.href = "/reparo/maf/jobdetails?"+morefilters+"&filter="+value;	
		}
		$("#table1").tablesorter({sortList: [[7,1]]});
		$("#table2").tablesorter({sortList: [[7,0]]});
	</script>
<% } %>
</div>
<%@include file="../../apifooter.jsp"%>