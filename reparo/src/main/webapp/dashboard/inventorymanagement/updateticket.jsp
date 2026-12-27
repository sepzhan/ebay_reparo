<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServerUtil" %>
<%@page import="com.ebay.cloud.reparo.jobs.patchc3hypervisor.PatchingDao" %>
<%@page import="java.util.HashMap" %>
<%@page import="java.util.Map" %>
<%@include file="../../header.jsp"%>
<jsp:include page="../navbar.jsp">
    <jsp:param name="header" value="updateticket" />
</jsp:include>
<div class="resultdata">
    <div class="span11" style="margin:4px">
        <div class="box-header" style="background:#EFEFEF">
            <i class="icon-wrench"></i> Update Asset and/or WFINC Ticket For An Installed Part
        </div>
        <%
		EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
        EntityResult result = (it == null ? null : (it.getResult() == null) ? null : it.getResult());
        %>
        <div class="box-table"><div class="content-inner">
        
        <span style="float:right">
		    <a href="/dashboard/inventorymanagement/index.jsp">IH4WS Inventory</a> <br/>
		    <a href="/dashboard/inventorymanagement/partscheckout.jsp">Parts Check-out</a>
		</span>
        
        <form method="POST" action="/reparo/inventorymanagement/updateticket"
        onsubmit="return validateForm()">
        <br/>
        <table border=0 cellpadding=2 cellspacing=2>
        
        <tr valign=top><td><b>Serial Number</b></td><td>
            <input id="serial" type="text" name="serial" class="input-xlarge" placeholder="Ex: 17HS1037TB1V" required>
        	</td></tr>
        	<tr valign=top><td><b>Asset Installed</b></td><td>
            <input id="assetid" type="text" name="assetid" class="input-xlarge" placeholder="Ex: ASSET00123123">
        	</td></tr>
        <tr valign=top><td><b>Snow Ticket</b></td><td>
            <input id="ticket" type="text" name="ticket" class="input-xlarge" placeholder="Ex: WFINC123456">
        	</td></tr>

        </table>

        <br/><br/>
        <input class="btn btn-primary" style="position:relative;top:10px;width:180px" type="submit" value="Submit">
        </form>
        </div></div>
        
        <% if (result != null) {
	        int status = it.getStatus().getStatusCode();
			if(status == 200){ %>
					<br>
					<h4><%=it.getStatus().getMessage() %></h4>
			<% } %>
		<% } %>

    </div>
</div>

<script type="text/javascript">
	
	function validateForm() {
		if($('#serial').val() == '') {
			alert('Please enter the part SN.');
			return false;
		}
		return true;
	}
</script>

<%@include file="../../apifooter.jsp"%>