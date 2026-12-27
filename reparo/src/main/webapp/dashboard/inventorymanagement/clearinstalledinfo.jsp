<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@include file="../../header.jsp"%>
<jsp:include page="../navbar.jsp">
    <jsp:param name="header" value="clearinstalledinfo" />
</jsp:include>
<div class="resultdata">
    <div class="span11" style="margin:4px">
        <div class="box-header" style="background:#EFEFEF">
            <i class="icon-wrench"></i> Clear Installed Information & Make Parts Available
        </div>
        <%
		EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
        EntityResult result = (it == null ? null : (it.getResult() == null) ? null : it.getResult());
        %>
        <div class="box-table"><div class="content-inner">
        
        <span style="float:right">
		    <a href="/dashboard/inventorymanagement/index.jsp">IH4WS Inventory</a>
		</span>
		
        Please provide the serial numbers of the parts to be cleared.
        <br/><br/>
		<form method="POST" action="/reparo/inventorymanagement/clearinstalledinfo" onsubmit="return validateForm()">
			<table border=0 cellpadding=2 cellspacing=2>
				<tr valign=top>
					<td><b>Parts &nbsp;&nbsp;&nbsp;&nbsp;</b></td>
					<td><textarea name="sns" id="sns" class="span10" rows="15" placeholder="PARTSN01,PARTSN02" required style="width: 500px;"></textarea></td>
				</tr>
			</table>

			<input class="btn btn-primary" style="position:relative;top:10px;width:180px" type="submit" value="Submit">
		</form>
		</div></div>
			
		<% if (result != null) {
	        int status = it.getStatus().getStatusCode(); %>
			<br>
			<h4><%=it.getStatus().getMessage() %></h4>
		<% } %>
        
    </div>
</div>

<script type="text/javascript">
	
	function validateForm() {
		if($('#sns').val() == '') {
			alert('Please enter the serial numbers of parts to be cleared.');
			return false;
		}
		return true;
	}
</script>

<%@include file="../../apifooter.jsp"%>
