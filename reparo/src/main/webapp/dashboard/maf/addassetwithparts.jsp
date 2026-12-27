<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServerUtil" %>
<%@page import="com.ebay.cloud.reparo.jobs.patchc3hypervisor.PatchingDao" %>
<%@page import="java.util.HashMap" %>
<%@page import="java.util.Map" %>
<%@include file="../../header.jsp"%>
<jsp:include page="../navbar.jsp">
    <jsp:param name="header" value="addassetwithparts" />
</jsp:include>
<div class="resultdata">
    <div class="span11" style="margin:4px">
        <div class="box-header" style="background:#EFEFEF">
            <i class="icon-wrench"></i> Add Asset With Parts Ready
        </div>
        <%
		EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
        EntityResult result = (it == null ? null : (it.getResult() == null) ? null : it.getResult());
        %>
        <div class="box-table"><div class="content-inner">
        
        <form method="POST" action="/reparo/maf/addassetwithparts"
        onsubmit="return validateForm()">
        <table border=0 cellpadding=2 cellspacing=2>
        
        <tr valign=top><td><b>Asset ID</b></td><td>
            <input id="assetid" type="text" name="assetid" class="input-xlarge" placeholder="ASSET00123123" required>
        	    </td></tr>
        <tr valign=top><td><b>Ticket</b></td><td>
            <input id="ticket" type="text" name="ticket" class="input-xlarge" placeholder="SASRV12341234" required>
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
		if($('#assetid').val() == '') {
			alert('Please enter the asset id.');
			return false;
		}
		if($('#ticket').val() == '') {
			alert('Please enter the SASRV ticket id.');
			return false;
		}
		return true;
	}
</script>

<%@include file="../../apifooter.jsp"%>