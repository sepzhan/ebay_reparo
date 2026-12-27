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
    <jsp:param name="header" value="hosts" />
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
    String ftype = null;
    boolean filter = false;
    if (!StringUtils.isBlank(it.getFilter())) {
        filter = true;
        ftype = it.getFilter();
    }
    %>
    <table class="table table-condensed table-nonfluid"><tbody><tr>
    		<td style="text-align:center"><b>Patched</b><br/><div class="btn btn-success btn-small" onclick="filterContent('completed');"><h4><%=metaData.get("completed")%></h4></div></td>
    		<td style="text-align:center"><b>Scheduled</b><br/><div class="btn btn-warning btn-small" onclick="filterContent('scheduled');"><h4><%=metaData.get("scheduled")%></h4></div></td>
    		<td style="text-align:center"><b>In Progress</b><br/><div class="btn btn-small" onclick="filterContent('inprogress');"><h4><%=metaData.get("inprogress")%></h4></div></td>
    		<td style="text-align:center"><b>Paused</b><br/><div class="btn btn-info btn-small" onclick="filterContent('paused');"><h4><%=metaData.get("paused")%></h4></div></td>
    		<td style="text-align:center"><b>Failed HVs</b><br/><div class="btn btn-danger btn-small" onclick="filterContent('failedHvs');"><h4><%=metaData.get("failedHvs")%></h4></div></td>
    		<td style="text-align:center"><b>Rescheduled</b><br/><div class="btn btn-small" onclick="filterContent('rescheduled');"><h4><%=metaData.get("rescheduled")%></h4></div></td>
        <td style="text-align:center"><b>Failed VMs</b><br/><div class="btn btn-danger btn-small" onclick="filterContent('failedVms');"><h4><%=metaData.get("failedVms")%></h4></div></td>
    </tr></tbody></table>
    
<% if (filter) {
	if(StringUtils.equals(ftype, "completed") || StringUtils.equals(ftype, "paused") || StringUtils.equals(ftype, "inprogress")
			|| StringUtils.equals(ftype, "failedHvs") || StringUtils.equals(ftype, "rescheduled")) { %>
		<table id="table1" class="tablesorter table table-bordered table-striped table-condensed">
	    <thead><tr><th>Host</th><th>AZ</th><th>VPC</th><th>Start_time</th><th>End_time</th><th>Duration</th><th>CR</th><th>Job</th><th>Status</th>
	    <% if(StringUtils.equals(ftype, "rescheduled")) { %>
	    		<th>Reason</th>
	    <% } %>
	    </tr></thead><tbody>
	    <% for (Entity host : result.getResult()) {  %>
			<tr>
			<td><%=host.get("host")%></td>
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
			<td>
			<% if(StringUtils.isNotBlank(host.get("jobid"))) { %>
				<a href="/reparo/jobs/details/<%=ServletUtils.urlEncode(host.get("jobid"))%>">view job</a>
			<% } else { %>
				-
			<% } %>
			</td>
			<td><%=host.get("status")%></td>
			<% if(StringUtils.equals(ftype, "rescheduled")) { %>
				<td><%=host.get("reason")%></td>
			<% } %>
			</tr>
		<% } %>
	<% } else if(StringUtils.equals(ftype, "scheduled")) { %>
		<table id="table2" class="tablesorter table table-bordered table-striped table-condensed">
	    <thead><tr><th>Host</th><th>AZ</th><th>VPC</th><th>Start_DateTime</th><th>Status</th><th>Run_Name</th>
	    </tr></thead><tbody>
	    <% for (Entity host : result.getResult()) {  %>
			<tr>
			<td><%=host.get("host")%></td>
			<td><%=host.get("az")%></td>
			<td><%=host.get("vpc")%></td>
			<td><%=host.get("schedule_start")%></td>
			<td><%=host.get("status")%></td>
			<td><%=host.get("run_name")%></td>
			</tr>
		<% } %>
	<% } else if(StringUtils.equals(ftype, "failedVms")) { %>
		<table id="table3" class="tablesorter table table-bordered table-striped table-condensed">
	    <thead><tr><th>Host</th><th>Type</th><th>Hypervisor</th><th>Message</th><th>Date_Created</th><th>Job</th>
	    </tr></thead><tbody>
	    <% for (Entity host : result.getResult()) {  %>
			<tr>
			<td><%=host.get("host")%></td>
			<td><%=host.get("type")%></td>
			<td><%=host.get("hv")%></td>
			<td><%=host.get("message")%></td>
			<td><%=host.get("date_created")%></td>
			<td><a href="/reparo/jobs/details/<%=ServletUtils.urlEncode(host.get("jobid"))%>">view job</a></td>
			</tr>
		<% } %>
	<% } %>
    </tbody></table>
    <% } else { %>
    		<div class="selectFilter">
        		<p class="info"> Select a filter above to display the results</p>
    		</div>
 	<% } %>
<% } %>
</div>
<script type="text/javascript">
function filterContent(value) {
	window.location.href = "/reparo/patch/dashboard?filter="+value;	
}
$("#table1").tablesorter({sortList: [[3,1]]});
$("#table2").tablesorter({sortList: [[3,0]]});
$("#table3").tablesorter({sortList: [[4,1]]});
</script>
<%@include file="../../apifooter.jsp"%>
