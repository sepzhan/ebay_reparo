<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServerUtil" %>
<%@include file="../../header.jsp"%>
<jsp:include page="../navbar.jsp">
    <jsp:param name="header" value="patch" />
</jsp:include>
<div class="resultdata">
    <div class="span11" style="margin:4px">
        <div class="box-header" style="background:#EFEFEF">
            <i class="icon-wrench"></i> Get maintenance schedule
        </div>
        <%
		EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
		EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ? null : it.getResult());
		%>
        <div class="box-table"><div class="content-inner">
        Please select the type and provide hostname or nugget accordingly.
        <br/><br/>
        <form method="POST" action="/reparo/patch/schedule"
        onsubmit="return validateForm()">
        <table border=0 cellpadding=2 cellspacing=2>
        
        <tr valign=top><td><b>Type</b></td><td>
            <select id="type" name="type">
            <option value="-1">--select one--</option>
            <option value="c3hypervisor">C3 Hypervisor</option>
            <option value="c3vm">C3 VM</option>
            <option value="appservice">Application Service</option>
            <option value="project">Project</option>
            </select>
            </td></tr>
        <tr valign=top><td><b>Hostname or Nugget</b></td><td>
           <input id="nugget" type="text" name="nugget" class="input-xlarge" placeholder="Enter the HV/VM fqdn or Application service/Project nugget, Ex:'test-app:ENVtest123'" required>
        </td></tr>
        </table>
        
        <input class="btn btn-primary" style="position:relative;top:10px;width:180px" type="submit" value="Submit">
        </form>
        </div></div>
        
        <% if (result != null) {
			int status = it.getStatus().getStatusCode();
			if(status == 200){
		%>
				<br>
				<h4> Maintenance Schedule:</h4>
				<% if (result.getResult().size() >0)  { %>
					<table border=1 cellpadding=2 id="dTable" class="tablesorter">
					<% if(StringUtils.equals(result.getResult().get(0).getType(), "c3hv")) { %>
						<thead><tr> <th>Schedule_Start</th> <th>Fqdn</th> <th>AZ</th> <th>VPC</th> <th>Status</th> </tr></thead><tbody>
						<% for (Entity schedule : result.getResult()) {  %>
							<tr>
							<td><%=schedule.get("schedule_start")%></td>
							<td><%=schedule.get("hv_fqdn")%></td>
							<td><%=schedule.get("az")%></td>
							<td><%=schedule.get("hv_vpc")%></td>
							<td><%=schedule.get("hv_status")%></td>
							</tr>
						<% } %>
					<%	} else if (StringUtils.equals(result.getResult().get(0).getType(), "c3vm")) { %>
						<thead><tr> <th>Schedule_Start</th> <th>Uuid</th> <th>VM_Fqdn</th> <th>VM_IP</th> <th>HV_Fqdn</th> <th>AZ</th> <th>VPC</th> <th>VM_State</th> <th>Project</th> <th>ResourceId</th></tr></thead><tbody>
						<% for (Entity schedule : result.getResult()) {  %>
							<tr>
							<td><%=schedule.get("schedule_start")%></td>
							<td><%=schedule.get("uuid")%></td>
							<td><%=schedule.get("vm_fqdn")%></td>
							<td><%=schedule.get("vm_ip")%></td>
							<td><%=schedule.get("hv_fqdn")%></td>
							<td><%=schedule.get("az")%></td>
							<td><%=schedule.get("vm_vpc")%></td>
							<td><%=schedule.get("vm_state")%></td>
							<td><%=schedule.get("project")%></td>
							<td><%=schedule.get("resourceId")%></td>
							</tr>
						<% } %>
					<%	} else if (StringUtils.equals(result.getResult().get(0).getType(), "appsvc")) { %>
						<thead><tr> <th>Schedule_Start</th> <th>VM_Host</th> <th>VM_IP</th> <th>HV_Fqdn</th> <th>AZ</th> <th>VPC</th> <th>VM_State</th> <th>Project</th> <th>ResourceId</th> </tr></thead><tbody>
						<% for (Entity schedule : result.getResult()) {  %>
							<tr>
							<td><%=schedule.get("schedule_start")%></td>
							<td><%=schedule.get("vm_host")%></td>
							<td><%=schedule.get("vm_ip")%></td>
							<td><%=schedule.get("hv_fqdn")%></td>
							<td><%=schedule.get("az")%></td>
							<td><%=schedule.get("vm_vpc")%></td>
							<td><%=schedule.get("vm_state")%></td>
							<td><%=schedule.get("project")%></td>
							<td><%=schedule.get("resourceId")%></td>
							</tr>
						<% } %>
					<%	} else if (StringUtils.equals(result.getResult().get(0).getType(), "no_schedule")) { %>
 						 <%= result.getResult().get(0).getName() %> 
					<% } %>
					</tbody></table>
				<% } %>
		  <% } %>
	  <%	 } %>
    </div>
</div>

<script type="text/javascript">
	$("#dTable").tablesorter({sortList: [[0,0]]});
	function validateForm() {
		if($('#nugget').val() == '') {
			alert('Please enter hostname or nugget.');
			return false;
		}
		if ($('#type').value == '-1') {
			alert("Please select the type.");
			return false;
		}		
		return true;
	}
</script>
<%@include file="../../apifooter.jsp"%>
