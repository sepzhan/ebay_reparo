<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="java.util.Collections" %>
<%@page import="java.util.List" %>
<%@page import="java.util.TreeSet" %>
<%@page import="java.util.Map" %>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.diagnostics.FaultReport" %>
<%@page import="com.ebay.cloud.reparo.jobs.JobsManager" %>
<%@page import="com.ebay.cloud.reparo.scheduler.DescribeUtils" %>
<%@page import="com.ebay.cloud.reparo.util.Chart" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@include file="../header.jsp"%>
<jsp:include page="navbar.jsp">
    <jsp:param name="header" value="reports" />
</jsp:include>
<div class="resultdata">
<%
Map<String, Entity> jobmap = JobsManager.getInstance().getDescribeMap();
TreeSet<String> sorted = new TreeSet(jobmap.keySet());

String job = request.getParameter("job");
String scookie = PaasContext.getSource(ServletUtils.getCookie(request, PaasContext.SOURCE));
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ?  null : it.getResult());
%>
<h3>Custom Job Reporting</h3>
<% if (result == null) { %>
    <div class="reclamationclass">
	<table class="table table-condensed">
		<tr>
			<td>
				<div class="label label-info">Choose Jobs</div>
			</td>
			<td>
				<ul>
					<% 
					for (String j : sorted) {
					    Entity e = jobmap.get(j);
					    if (!DescribeUtils.JOB_TYPE_JOB.equals(e.getType())) {
				        	continue;
				    	}
				    %>
					
						<li class="reclamationli">
							<input type="checkbox"  name="jobTypes" class="css-checkbox" value="<%=j%>"> <%=j.substring(0, j.indexOf("Job"))%>
						</li>
					<% } %>
				</ul>
			</td>
		</tr>
		<tr>
			<td><div class="label label-info">Job Status</div></td>
			<td>
				<input type="radio" style="vertical-align: top" name="executionStatus" value="COMPLETED"> Successful
                &nbsp; &nbsp; 
				<input type="radio" style="vertical-align: top" name="executionStatus" value="ERROR">  Failed
			</td>
			
		</tr>
		<tr>
			<td><div class="label label-info">Filters</div></td>
			<td>
				<input type="checkbox" style="vertical-align: top" id="removeDuplicates" name="removeDuplicates" value="true">
                Remove Duplicates
                &nbsp; &nbsp; &nbsp; &nbsp; 
				<div class="selectoptions" style="display:inline">
				<select name="errorType" id="errorType">
					<option value="Select">-- Filter by Error --</option>
				<% for (FaultReport.FAULT fault : FaultReport.FAULT.values()) { %>
					   <option value="<%= fault %>"><%= fault %></option>
				<% } %>
				</select>
				</div>
                &nbsp; &nbsp; &nbsp; &nbsp; 
				<input id="userid" type="text" class="input-large searchResource" name="resource" placeholder="Filter by User (Eg. kchitta)" value="">
			</td>
		</tr>
	</table>
	<div>
		<a href="#" class="reclaimsubmit btn btn-primary" onClick="reclamationReport()">Build Report</a>
	</div>
    </div>
   
<% } else { %>    
    <table class="table table-condensed table-nonfluid"><tbody><tr>
    <td style="text-align:center"><b>Total Jobs</b><br/><div class="btn btn-danger btn-small" onclick="$.uiTableFilter($('#sTable'), '');"><h4><%=result.getTotalNum()%></h4></div></td>
    </tr></table>
    <div class="row-fluid">
        <% Chart.chartJobs(scookie, out, result, 300); %>
    </div><br/>
    <table id="sTable" class="tablesorter table table-bordered table-striped table-condensed"><thead>
    <tr><th></th><th>Job Name</th><th>Target</th><th>FQDN</th><th>Execution Status</th><th>Failure Reason</th><th>User</th><th>End Time</th></tr></thead><tbody>
    <% 
    int count = 0;
    for (Entity reclamation : result.getResult()) { 
        count++;
    %>
        <tr valign=top>
        <td nowrap><%= count%></td>
        <td nowrap><%= reclamation.get("jobName")%></td>
        <td><%= reclamation.contains("target") ? reclamation.get("target") : ""%></td>
        <td><%= reclamation.contains("fqdn") ? reclamation.get("fqdn") : ""%></td>
        <td><%= reclamation.get("executionStatus")%></td>
        <td><%= reclamation.contains("reason")  ? reclamation.get("reason") : "" %></td>
        <td><%= reclamation.get("jobOwner")%></td>
        <td><%= reclamation.get("date")%></td>
	</tr>
    <% } %>
    </tbody></table>
    <script type="text/javascript">
    $("#sTable").tablesorter();
    </script>
<% } %>
</div>
	

<script type="text/javascript">
function reclamationReport() {
	var jobType="";
	var length = $('input[name="jobTypes"]:checked').length;
	var count = 0;
	var filter = "";
	
	//get the job name
	if ($('input[name="jobTypes"]:checked').length > 1) {
		$('input[name="jobTypes"]:checked').each(function() {
		   count ++;
 		   jobType += this.value;
 		   if (count < length) {
 			   jobType += "-";
 		   }
 		});
		filter += "jobName:="+jobType;
	} else if ($('input[name="jobTypes"]:checked').length == 1) {
		jobType = $('input[name="jobTypes"]:checked').val();
		filter += "jobName:="+jobType;
	}
	
	//get executionstatus values
	var executionStatus = $('input:radio[name=executionStatus]:checked').val();
	if (executionStatus != undefined && executionStatus != '') {
		filter += ",executionStatus:="+executionStatus;
	}
	
	//get the user id
	var userid = $('#userid').val();
	if (userid != undefined && userid != '') {
		filter +=",jobOwner:="+userid;
	}
	
	//get the error code
	var errorCode = $(".selectoptions option:selected").val();
	if (errorCode != 'Select') {
		filter +=",reason:="+errorCode;
	}
	
	var removeDups = $("#removeDuplicates").is(':checked');
    window.location.href = "/reparo/status/reclamationreport?filter="+filter+"&removedups="+removeDups;
}
</script>
<%@include file="../apifooter.jsp"%>
