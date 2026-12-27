<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@include file="../header.jsp"%>
<jsp:include page="navbar.jsp">
    <jsp:param name="header" value="overview" />
</jsp:include>
<div class="resultdata">
<%
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ? null : it.getResult());
if (result == null) {
%>
    No nuggets found in CLAW.
<% } else { %>
    
    <table id="dTable" class="tablesorter table table-bordered table-striped table-condensed">
    <thead><tr><th>Nuggets</th></tr></thead>
    <tbody>
    <% for (Entity entity : result.getResult()) { %>
        <tr><td><%=entity.getName()%></td>
        </tr>
    <% } %>
    </tbody></table>
<% } %>
</div>
<script type="text/javascript">
$("#dTable").tablesorter({sortList: [[0,0]]});
</script>
<%@include file="../apifooter.jsp"%>
