<%@page import="java.net.URLEncoder" %>
<%@page import="java.util.Map" %>
<%@page import="java.util.TreeSet" %>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.helpers.ServiceHealth" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServer" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateConstants" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@include file="../../header.jsp"%>
<jsp:include page="../navbar.jsp">
    <jsp:param name="header" value="unreachablelom" />
</jsp:include>
<div class="resultdata">
<%
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null) ? null : it.getResult());
if (result == null) {
%>
    <b>No hosts found.</b>
<% } else { %>
    <%
    Entity metaData = result.getMetadata();
    String ftype = null;
    boolean filter = false;
    if (!StringUtils.isBlank(it.getFilter())) {
        filter = true;
        ftype = it.getFilter();
    }
    %>
    <table class="table table-condensed table-nonfluid"><tbody><tr>
    		<td style="text-align:center"><b>Total Assets With Unreachable LOM</b><br/><div class="btn btn-success btn-small" onclick="filterContent('all');"><h4><%=metaData.get("unreachablelom")%></h4></div></td>
    </tr></tbody></table>
    
<% if (filter) {
	if(StringUtils.equals(ftype, "all")) { %>
		<table id="table1" class="tablesorter table table-bordered table-striped table-condensed">
	    <thead><tr><th>Asset</th><th>Rack</th><th>LomIP</th><th>RR</th><th>Ticket</th>
	    </tr></thead><tbody>
	    <% for (Entity asset : result.getResult()) {  %>
			<tr>
			<td><%=asset.get("assetid")%></td>
			<td><%=asset.get("rackid")%></td>
			<td><%=asset.get("lomip")%></td>
			<td><%=asset.get("rr")%></td>
			<td><%=asset.get("sites")%></td>
			</tr>
		<% } %>
	<% } %>
    </tbody></table>
    <% } else { %>
    		<div class="selectFilter">
        		<p class="info"> Select a filter above to display the results</p>
    		</div>
 	<% } %>
<% } %>
</div>
<script type="text/javascript">
function filterContent(value) {
	window.location.href = "/reparo/powermanagement/unreachablelom?filter="+value;	
}
</script>
<%@include file="../../apifooter.jsp"%>
