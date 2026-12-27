<%@page import="java.net.URLEncoder" %>
<%@page import="java.util.Map" %>
<%@page import="java.util.TreeSet" %>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@include file="../../header.jsp"%>
<jsp:include page="../navbar.jsp">
    <jsp:param name="header" value="myobjectsfromcms" />
</jsp:include>
<div class="resultdata">
<%
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null) ? null : it.getResult());
if (result == null) {
%>
    <b>No objects found.</b>
<% } else { %>
    <%
    Entity metaData = result.getMetadata();
    String fields = metaData.get("fields");
    String total = metaData.get("total");
    %>
    <table class="table table-condensed table-nonfluid"><tbody><tr>
    		<td style="text-align:center"><b>Total Objects</b><br/><div class="btn btn-success btn-small"><h4><%=metaData.get("total")%></h4></div></td>
    </tr></tbody></table>
    
    <table id="table1" class="tablesorter table table-bordered table-striped table-condensed">
    <thead><tr>
    <% for (String field : fields.split("[\\s,]+")){  %>
    	<th><%=field%></th>
    <% } %>
    
    </tr></thead><tbody>
    <% for (Entity object : result.getResult()) {  %>
		<tr>
		<% for (String field : fields.split("[\\s,]+")){  %>
    		<td><%=object.get(field)%></td>
    	<% } %>		
		</tr>
	<% } %>
	</tbody></table>
<% } %>
</div>

<script type="text/javascript">
	$("#table1").tablesorter({sortList: [[0,0]]});
</script>

<%@include file="../../apifooter.jsp"%>