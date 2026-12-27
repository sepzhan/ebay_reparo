<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServerUtil" %>
<%@page import="com.ebay.cloud.reparo.jobs.patchc3hypervisor.PatchingDao" %>
<%@page import="java.util.HashMap" %>
<%@page import="java.util.Map" %>
<%@include file="../../header.jsp"%>
<jsp:include page="../navbar.jsp">
    <jsp:param name="header" value="partscheckout" />
</jsp:include>
<div class="resultdata">
    <div class="span11" style="margin:4px">
        <div class="box-header" style="background:#EFEFEF">
            <i class="icon-wrench"></i> Parts Check-out
        </div>
        <%
		EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
        EntityResult result = (it == null ? null : (it.getResult() == null) ? null : it.getResult());
        %>
        <div class="box-table"><div class="content-inner">
        
        <span style="float:right">
		    <a href="/dashboard/inventorymanagement/index.jsp">IH4WS Inventory</a> <br/>
		    <a href="/dashboard/inventorymanagement/updateticket.jsp">Update Asset/Ticket</a>
		</span>
        
        <form method="POST" action="/reparo/inventorymanagement/partscheckout"
        onsubmit="return validateForm()">
        <br/>
        <table border=0 cellpadding=2 cellspacing=2>
        <% String sn;
        if(request.getParameter("serial") == null) {
        		sn = "";
        } else {
        		sn = request.getParameter("serial");
        }
        String aid;
        if(request.getParameter("assetid") == null) {
        		aid = "";
        } else {
        		aid = request.getParameter("assetid");
        }
        %>
        <tr valign=top><td><b>Serial Number*</b></td><td>
            <input id="serial" type="text" name="serial" class="input-xlarge" value="<%=sn%>" required>
        	</td></tr>
        <tr valign=top><td><b>Asset Installed</b></td><td>
            <input id="assetid" type="text" name="assetid" class="input-xlarge" value="<%=aid%>">
        	</td></tr>
        	<tr valign=top><td><b>Snow Ticket (L1)</b></td><td>
            <input id="ticket" type="text" name="ticket" class="input-xlarge" placeholder="Ex: SCTASK0123456">
        	</td></tr>
        <% if(PaasContext.getSetProperty("ih4ws.tools.accesslist").contains((String)request.getAttribute(LoginUtil.AUTH_COOKIE_NAME))) { %>
        	<tr valign=top><td><b>Force Checkout</b></td><td>
        		<input type="checkbox" name="forceop" value="true">
        	</td></tr>
        <% } %>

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
		if($('#assetid').val() == '' && $('#ticket').val() == '') {
			alert('Please enter either the assetid OR the SCTASK number, both the fields cannot be empty.');
			return false;
		}
		return true;
	}
</script>

<%@include file="../../apifooter.jsp"%>