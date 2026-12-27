<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServerUtil" %>
<%@page import="com.ebay.cloud.reparo.jobs.patchc3hypervisor.PatchingDao" %>
<%@page import="java.util.HashMap" %>
<%@page import="java.util.Map" %>
<%@include file="../../header.jsp"%>
<jsp:include page="../navbar.jsp">
    <jsp:param name="header" value="partskumapping" />
</jsp:include>
<div class="resultdata">
    <div class="span11" style="margin:4px">
        <div class="box-header" style="background:#EFEFEF">
            <i class="icon-wrench"></i> Manufacturer Parts - Server SKU Mapping
        </div>
        <%
		EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
        EntityResult result = (it == null ? null : (it.getResult() == null) ? null : it.getResult());
        %>
        <div class="box-table"><div class="content-inner">
        
        <span style="float:right">
		    <a href="/dashboard/inventorymanagement/index.jsp">IH4WS Inventory</a> <br/>
		    <a href="/dashboard/inventorymanagement/viewskumapping.jsp">View Existing Mapping</a>
		</span>
        
        <form method="POST" action="/reparo/inventorymanagement/partskumapping"
        onsubmit="return validateForm()">
        <br/>
        <table border=0 cellpadding=2 cellspacing=2>
        
        <tr valign=top><td><b>Action</b></td><td>
            <select id="action" name="action">
            <option value="-1">--select action--</option>
            <option value="create">Create Mapping</option>
            <option value="delete">Delete Mapping</option>
            </select>
        </td></tr>
        <tr valign=top><td><b>Manufacturer Part Number</b></td><td>
            <input id="partnumber" type="text" name="partnumber" class="input-xlarge" placeholder="Ex: THNSN896" required>
        	</td></tr>
        <tr valign=top><td><b>Sku</b></td><td>
            <input id="sku" type="text" name="sku" class="input-xlarge" placeholder="Ex: P2G4; P3G5" required>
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
		if($('#partnumber').val() == '') {
			alert('Please enter the part number.');
			return false;
		}
		if($('#sku').val() == '') {
			alert('Please enter the Sku.');
			return false;
		}
		return true;
	}
</script>

<%@include file="../../apifooter.jsp"%>