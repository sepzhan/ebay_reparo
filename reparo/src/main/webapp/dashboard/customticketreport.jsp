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
String scookie = PaasContext.getSource(ServletUtils.getCookie(request, PaasContext.SOURCE));
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ?  null : it.getResult());
%>
<h3>Custom Ticket Reporting</h3>
<% if (result == null) { %>
    <div class="reclamationclass">
	<table class="table table-condensed">
		<tr>
			<td>
				<div class="label label-info">Choose Ticket Type</div>
			</td>
			<td>
				<ul>
					<% 
					List<String>  types = PaasContext.getListProperty("customreport.ticket.types");
					for (String type : types) {
				    %>					
						<li class="customticketreportli">
							<input type="radio"  name="ticketTypes" class="css-checkbox" value="<%=type%>"> <%=type%>
						</li>
					<% } %>
				</ul>
			</td>
		</tr>
		
		<tr>
			<td><div class="label label-info">Filters</div></td>
			<td>
				<div class="selectoptions" style="display:inline">
				<select name="subtype" id="subtype">
					<option value="Select">-- Filter by Subtype --</option>
				<% List<String>  subtypes = PaasContext.getListProperty("customreport.ticket.subtypes");
				   for (String subtype : subtypes) { %>
					   <option value="<%= subtype %>"><%= subtype %></option>
				<% } %>
				</select>
				</div>
                &nbsp; &nbsp; &nbsp;
				<input id="requesterid" type="text" class="input-large searchResource" name="resource" placeholder="Filter by Requester (Eg. kchitta)" value="">
				&nbsp; &nbsp; &nbsp;
				<input id="assigneeid" type="text" class="input-large searchResource" name="resource" placeholder="Filter by Assignee (Eg. kchitta)" value="">
				&nbsp; &nbsp; &nbsp;
				<input id="rrlabel" type="text" class="input-large searchResource" name="resource" placeholder="Filter by RR-Label (Eg RR-Cassini)" value="">
			</td>
		</tr>
	</table>
	<div>
		<a href="#" class="reclaimsubmit btn btn-primary" onClick="customTicketReport()">Build Report</a>
	</div>
    </div>
   
<% } else { %>    
    <table class="table table-condensed table-nonfluid"><tbody><tr>
    <td style="text-align:center"><b>Total Tickets</b><br/><div class="btn btn-danger btn-small" onclick="$.uiTableFilter($('#sTable'), '');"><h4><%=result.getTotalNum()%></h4></div></td>
    </tr></table>
    <div class="row-fluid">
        <% Chart.chartJobs(scookie, out, result, 300); %>
    </div><br/>
    <table id="sTable" class="tablesorter table table-bordered table-striped table-condensed"><thead>
    <tr><th>Ticket Name</th><th>Ticket Type</th><th>Asset/Rack</th><th>Reserved Resource</th><th>Created</th><th>Requester</th><th>Assignee</th><th>Due date</th><th>Assigned Group</th></tr></thead><tbody>
    <% 
    int count = 0;
    for (Entity reclamation : result.getResult()) { 
        count++;
    %>
        <tr valign=top>
        <td nowrap><%= reclamation.get("id")%></td>
        <td><%= reclamation.get("tickettype")%></td>
        <td><%= reclamation.get("assetid")%></td>
        <td><%= reclamation.contains("reservedResource") ? reclamation.get("reservedResource") : ""%></td>
         <td><%= reclamation.contains("created") ? reclamation.get("created") : ""%></td>
        <td><%= reclamation.get("requester")%></td>
        <td><%= reclamation.get("assignee")%></td>
        <td><%= reclamation.get("date")%></td>
        <td><%= reclamation.contains("assignedgroup") ? reclamation.get("assignedgroup") : ""%></td>
        <td><%= reclamation.contains("reservedResource") ? reclamation.get("reservedResource") : "Unknown" %></td>
	</tr>
    <% } %>
    </tbody></table>
    <script type="text/javascript">
    $("#sTable").tablesorter({sortList: [[5,0]]});
    </script>
<% } %>
</div>
	

<script type="text/javascript">
function customTicketReport() {
	var ticketType="";
	var length = $('input[name="ticketTypes"]:checked').length;
	var count = 0;
	var filter = "";
	
	//get the ticket type
	if ($('input[name="ticketTypes"]:checked').length > 1) {
		$('input[name="ticketTypes"]:checked').each(function() {
		   count ++;
 		   ticketType += this.value;
 		   if (count < length) {
 			  ticketType += "-";
 		   }
 		});
		filter += "id:~"+ticketType;
	} else if ($('input[name="ticketTypes"]:checked').length == 1) {
		ticketType = $('input[name="ticketTypes"]:checked').val();
		filter += "id:~"+ticketType;
	} else {
		alert("Please select Ticket Type");
		return false;
	}
	
	//get the subtype
	var subtype = $(".selectoptions option:selected").val();
	if (subtype != 'Select') {
		filter +=",tickettype:="+subtype;
	}
	
	//get the requester name
	var requesterid = $('#requesterid').val();
	if (requesterid != undefined && requesterid != '') {
		filter +=",requester:="+requesterid;
	}
	
	//get the assignee name
	var assigneeid = $('#assigneeid').val();
	if (assigneeid != undefined && assigneeid != '') {
		filter +=",assignee:="+assigneeid;
	}
	
	//get rrlabel
	var rrlabel = $('#rrlabel').val();
	if (rrlabel != undefined && rrlabel != '') {
		filter +=",reservedResource:="+rrlabel;
	}
	
	window.location.href = "/reparo/tickets/customticketreport?filter="+filter;
}
</script>
<%@include file="../apifooter.jsp"%>
