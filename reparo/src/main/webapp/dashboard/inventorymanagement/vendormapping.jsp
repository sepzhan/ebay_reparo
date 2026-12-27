<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServerUtil" %>
<%@page import="java.util.HashMap" %>
<%@page import="java.util.Map" %>
<%@include file="../../header.jsp"%>
<jsp:include page="../navbar.jsp">
    <jsp:param name="header" value="vendormapping" />
</jsp:include>
<div class="resultdata">
    <div class="span11" style="margin:4px">
        <div class="box-header" style="background:#EFEFEF">
            <i class="icon-wrench"></i> Vendor-Manufacturer Parts Mapping
        </div>
        <%
		EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
        EntityResult result = (it == null ? null : (it.getResult() == null) ? null : it.getResult());
        %>
        <div class="box-table"><div class="content-inner">
        
        <span style="float:right">
		    <a href="/dashboard/inventorymanagement/index.jsp">IH4WS Inventory</a> <br/>
		    <a href="/dashboard/inventorymanagement/viewvendormapping.jsp">View Existing Mapping</a>
		</span>
        
        <form method="POST" action="/reparo/inventorymanagement/vendormapping"
        onsubmit="return validateForm()">
        <br/>
        <table border=0 cellpadding=2 cellspacing=2>
        
        <tr valign=top><td><b>Action</b></td><td>
            <select id="action" name="action">
            <option value="-1">--select action--</option>
            <option value="create">Create</option>
            <option value="update">Update</option>
            </select>
        </td></tr>
        	<tr valign=top><td><b>Manufacturer Part Number</b></td><td>
            <input id="mpartnumber" type="text" name="mpartnumber" class="input-xlarge" placeholder="Ex: THNSN896" required>
        	</td></tr>
        	<tr valign=top><td><b>Manufacturer</b></td><td>
            <input id="manufacturer" type="text" name="manufacturer" class="input-xlarge" placeholder="Ex: Toshiba">
        	</td></tr>
        	<tr valign=top><td><b>PartFRU</b></td><td>
            <input id="partfru" type="text" name="partfru" class="input-xlarge">
        	</td></tr>
        	<tr valign=top><td><b>PartSKU</b></td><td>
            <input id="partsku" type="text" name="partsku" class="input-xlarge" placeholder="Ex: 4131320">
        	</td></tr>
        	<tr valign=top><td><b>Vendor</b></td><td>
            <input id="vendor" type="text" name="vendor" class="input-xlarge" placeholder="Ex: Dell">
    	    </td></tr>
    		<tr valign=top><td><b>Vendor Part Number</b></td><td>
        		<input id="vendorpartnumber" type="text" name="vendorpartnumber" class="input-xlarge" placeholder="Ex: XRNN2">
    	    </td></tr>
    		<tr valign=top><td><b>Vendor Alternate Part Number</b></td><td>
            <input id="vendoraltpartnumber" type="text" name="vendoraltpartnumber" class="input-xlarge">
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
		if($('#mpartnumber').val() == '') {
			alert('Please enter the manufacturer part number.');
			return false;
		}
		return true;
	}
</script>

<%@include file="../../apifooter.jsp"%>