<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="java.util.ArrayList" %>
<%@page import="java.util.HashMap" %>
<%@page import="java.util.List" %>
<%@include file="../../header.jsp"%>
<jsp:include page="../navbar.jsp">
    <jsp:param name="header" value="tools" />
</jsp:include>
<%
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ? null : it.getResult());
int size = 0;
if (result == null) {
%>
No Switches associated with the rack
<% } else {
	List<Entity> newskuvalidationresult = result.getResult();
%>
    <h4>Compare SKU Validation Results</h4>
	<table id="sTable" class="table table-bordered table-striped table-condensed">
		<thead><tr><th>Asset</th><th>Old_SKU</th><th>New_SKU</th>
		<tbody>	
<%
        if (newskuvalidationresult != null) {
    	    for (Entity res : newskuvalidationresult) {
    		   
%>

		        <tr valign=top>
			    <td><%=StringUtils.defaultString(res.getName())%></td>
			    <td><%=StringUtils.defaultString(res.get("oldsku"))%></td>
			    <td><%=StringUtils.defaultString(res.get("newsku"))%></td>
		        </tr>
<%
            }
    	}
%>
		</tbody>
	</table>
<%
	}
%>
<div class="diagnosticModal"></div>
<%@include file="../../apifooter.jsp"%>
<script type="text/javascript">
    $("#dTable").tablesorter({sortList: [[0,0]]});
</script>

