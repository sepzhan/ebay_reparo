<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@include file="../../header.jsp"%>
<jsp:include page="../navbar.jsp">
    <jsp:param name="header" value="tools" />
</jsp:include>
<div class="resultdata">
    <div class="span11" style="margin:4px">
        <div class="box-header" style="background:#EFEFEF">
            <i class="icon-wrench"></i> Run Selected Job on Multiple VMs
        </div>
        <%
		EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
		EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ? null : it.getResult());
		%>
        <div class="box-table"><div class="content-inner">
        Please provide VM fqdns as input. This tool kicks off the selected Job on all the VMs entered.
        <br/><br/>
        <form method="POST" action="/reparo/tools/executevmjobinbulk"
        onsubmit="return validateForm()">
        <table border=0 cellpadding=2 cellspacing=2>
        <tr valign=top><td><b>VMs </b></td><td>
            <textarea id="vms" name="vmFQDNs" class="span10" rows="15" placeholder="lvs1b02c-bq21.stratus.phx.ebay.com,chd9b02c-bb21.stratus.phx.ebay.com" required style="width: 500px;"></textarea>
            </td></tr>
        <tr valign=top><td><b>Job</b></td><td>
            <select id="jobname" name="job">
            <option value="-1">--select one--</option>
            <%if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISCORE))) { %>
                <option value="flipadminstatus">Change Admin Status </option>
            <% } %>
            <%if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN))) { %>
                 <option value="migrateVM">Nova Migrate VM</option>
            <% } %>
             <%if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN))) { %>
                 <option value="novadeletevm">Nova Delete VM</option>
            <% } %>
             <%if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISCORE))) { %>
                <option value="novastartvm">Nova Start VM </option>
            <% } %>
              <%if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISCORE))) { %>
                <option value="novashutdownvm">Nova Shutdown VM </option>
            <% } %>
            <%if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISCORE))) { %>
                <option value="rebootvm">Reboot VM (Soft)</option>
            <% } %>
            <%if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISCORE))) { %>
                <option value="resetvm">Reset VM (Hard)</option>
            <% } %>
            <%if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISCORE))) { %>
                <option value="migratev3vm">Migrate V3 VM (Flexup and Flexdown)</option>
            <% } %>
            </select>
            </td></tr>
        <tr valign=top><td><b>Reason or Ticket</b></td><td>
           <input id="reason" type="text" name="reason" class="input-xlarge" placeholder="Enter the Reason/TRACE ticket(CR/RESTR)" required>
        </td></tr>
        </table>
        
        <div style="display:none;" id="flipstatusconditional">
        <table border=0 cellpadding=2 cellspacing=2>
        <tr valign=top><td><b>Admin Status</b></td><td>
            <select id="adminstatus" name="adminstatus">
            <option value="">-- No Change --</option>
            <option value="NORMAL">NORMAL</option>
            <option value="SACHECK">SACHECK</option>
        		</select>
        </td></tr>
        </table>
        </div>
        
        <input class="btn btn-primary" style="position:relative;top:10px;width:180px" type="submit" value="Submit">
        </form>
        </div>
        </div>
        
        <%  if (result != null) {
			int status = it.getStatus().getStatusCode();
			if(status == 200){
		%>
			<br>
			<h4> Output:</h4>
			<table border=1 cellpadding=2>
			<tr><th> VM </th> <th> Job ID </th></tr>
				<% for (Entity job : result.getResult()) {  %>
					<tr><td><%=job.getName()%></td>
					<td> <a href="<%=StringUtils.replace(job.get("jobid"), "|", "%7C")%>"><%=job.get("jobid")%></a></td></tr>
				<% } %>
			</table>
			<%	} %>
		<%	} %>
    </div>
</div>

<script type="text/javascript">
	function validateForm() {
		if($('#vms').val() == '') {
			alert('Please enter one or more VMs');
			return false;
		}		
		return true;
	}
	
	$('#jobname').on('change', function () {
		if (this.value == 'flipadminstatus') {
	    	$("#flipstatusconditional").show();
		} else {
	    	$("#flipstatusconditional").hide();
		}
	});
	
</script>
<%@include file="../../apifooter.jsp"%>
