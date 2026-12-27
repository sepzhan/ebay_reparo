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
    <jsp:param name="header" value="mafjobs" />
</jsp:include>

<div class="resultdata">
<%
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
String successMsg = it.getStatus().getMessage();
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null) ? null : it.getResult()); 
%>
<span style="float:right">
<br />
<a href="/dashboard/maf/index.jsp">MAF</a>
</span>
<% if (result == null) { %>
    <b>No jobs found.</b>
<% } else { %>
    <%
    Entity metaData = result.getMetadata();
    String curUser = (String)request.getAttribute(LoginUtil.AUTH_COOKIE_NAME);
    String user = metaData.get("user");
    String days = metaData.get("days");
    String newfilter = null;
    if (!StringUtils.isBlank(user)){
    		newfilter = "user="+user+"&days="+days;
    } else {
    		newfilter = "days="+days;
    }   
    String filter = null;
    if (!StringUtils.isBlank(it.getFilter())) {
        filter = it.getFilter();
    }
    %>
    <table class="table table-condensed table-nonfluid"><tbody>
    <tr><td style="text-align:center"><b>All MAF Jobs</b><br/><div class="btn btn-small" onclick="filterContent('all','<%=newfilter%>');"><h4><%=metaData.get("jobs")%></h4></div></td></tr>
    <tr>
    <td style="text-align:center"><b>Scheduled</b><br/><div class="btn btn-warning btn-small" onclick="filterContent('scheduled','<%=newfilter%>');"><h4><%=metaData.get("scheduled")%></h4></div></td>
	<td style="text-align:center"><b>In Progress</b><br/><div class="btn btn-info btn-small" onclick="filterContent('inprogress','<%=newfilter%>');"><h4><%=metaData.get("inprogress")%></h4></div></td>
	<td style="text-align:center"><b>Completed</b><br/><div class="btn btn-success btn-small" onclick="filterContent('completed','<%=newfilter%>');"><h4><%=metaData.get("completed")%></h4></div></td>
	<td style="text-align:center"><b>Canceled</b><br/><div class="btn btn-small" onclick="filterContent('canceled','<%=newfilter%>');"><h4><%=metaData.get("canceled")%></h4></div></td>
	<td style="text-align:center"><b>Auto-canceled</b><br/><div class="btn btn-danger btn-small" onclick="filterContent('autocanceled','<%=newfilter%>');"><h4><%=metaData.get("autocanceled")%></h4></div></td>
    </tr>
    <tr>
    <td><b>Filter </b></td><td><%=filter.toUpperCase()%></td>
    </tr>
    </tbody></table>
    
   <br />
	<!-- Include reusable days filter -->
	<jsp:include page="../daysfilter.jsp" />
   <table id="table1" class="tablesorter table table-bordered table-striped table-condensed">
	    <thead><tr><th>Job ID</th><th>Job Name</th><th>Job Description</th><th>Status</th><th>Cancel_Reason</th><th>Date_Created</th><th>Created_By</th><th>Maintenance_Start (PT)</th>
	    <% if(StringUtils.isNotBlank(user) || PaasContext.getSetProperty("maf.superuser.accesslist").contains(curUser)) { %>
	    		<th>User Actions</th>
	    <% } %>
	    </tr></thead><tbody>
	    <% for (Entity job : result.getResult()) {
	    		String jobid = job.get("id"); %>
			<tr>
			<% if(StringUtils.isNotBlank(user)) { %>	
				<td nowrap><a href="/reparo/maf/jobdetails?user=<%=user%>&jobid=<%=jobid%>&filter=inprogress"><%=jobid%></a></td>
			<% } else { %>	
				<td nowrap><a href="/reparo/maf/jobdetails?jobid=<%=jobid%>&filter=inprogress"><%=jobid%></a></td>
			<% } %>
			<td><%=job.get("name")%></td>
			
			<% 
			String des = job.get("description");
	    	int maxSize = 40;
	    	if (des != null && (des.length() > maxSize)) {
	    		des = des.substring(0, maxSize) + "...";
	    	}
	    	%>
	    		
			<td><%=des%></td>
			<td><%=job.get("status")%></td>
			<td><%=job.get("cancel_reason")%></td>
			<td><%=job.get("date_created")%></td>
			<td><%=job.get("created_by")%></td>
			<td><%=job.get("start")%></td>
			
			<% if(StringUtils.isNotBlank(user) || PaasContext.getSetProperty("maf.superuser.accesslist").contains(curUser)) { %>
			 	<td>
					<div class="navcog"><ul class="nav nav-list">
			        <li class="dropdown" id="view-<%=jobid%>">
			        <a class="btn dropdown-toggle" data-toggle="dropdown" href="#n-<%=jobid%>">
			        <i class="icon-cog"></i> <b class="caret"></b></a>
			        <ul class="dropdown-menu pull-right">
			            <li><a href="/reparo/maf/checkhealthmonitors/<%=jobid%>">Check Tess Health Monitors</a></li>
			            <li><a href="/reparo/maf/resumemafjob/<%=jobid%>">Resume Paused Jobs</a></li>
			            <li><a href="/reparo/maf/checkdecomstatus/<%=jobid%>">Check Hadoop Decom Status</a></li>
			            <li><a href="/reparo/maf/checkmarkdownstatus/<%=jobid%>">Check Nudata Markdown Status</a></li>
			            <li><a href="/reparo/maf/triggerreschedulejob/<%=jobid%>">Reschedule Maintenance</a></li>
			            <li><a href="/reparo/maf/triggercanceljob/<%=jobid%>">Cancel Maintenance</a></li>
			            <li><a href="/reparo/maf/triggerdisableassets/<%=jobid%>">Cancel Few Assets</a></li>
			            <li><a onclick="return confirm('Are you sure you want to recom the hadoop assets from the MAF job?');" href="/reparo/maf/recom/<%=jobid%>">Submit Hadoop Recom Job</a></li>
			            <li><a onclick="return confirm('Are you sure you want to markup the nudata assets from the MAF job?');" href="/reparo/maf/triggermarkup/<%=jobid%>">Submit Nudata Markup Job</a></li>
			        </ul></li>
			        </ul></div>
				</td>
			<% } %>
			
			</tr>
		<% } %>
		</tbody></table>
		<input type="hidden" id="globalmessage" value="<%=successMsg%>"%>
		
		<script type="text/javascript">
			$( window).on("load",function() { 
				var msg = $('#globalmessage').val();
				if((msg.indexOf("Resumed:") != -1) || (msg.indexOf("Canceled") != -1) || (msg.indexOf("COMPLETED - ") != -1) 
						|| (msg.indexOf("Completed.") != -1) || (msg.indexOf("Submitted markup") != -1)) {
					handleSuccess(msg);
				}
			});
    		$("#table1").tablesorter({sortList: [[7,1]]});
    		
    		function filterContent(value,morefilters) {
    			window.location.href = "/reparo/maf/jobs?"+morefilters+"&filter="+value;	
    		}
    	</script>
<% } %>
</div>

<%@include file="../../apifooter.jsp"%>
