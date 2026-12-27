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
    No OS profiles found in IAAS.
<% } else { %>
    <table class="table table-condensed table-nonfluid"><tbody><tr>
    <td style="text-align:center"><b>Blessed Profiles</b><br/><div class="btn btn-small" onclick="$.uiTableFilter($('#dTable'), '');"><h4><%=result.getTotalNum()%></h4></div></td>
    </tr></tbody></table>

    <table id="dTable" class="tablesorter table table-bordered table-striped table-condensed">
    <thead><tr><th>OS Profile</th><th>Version</th><th>Profile Type</th><th>Family</th><th>Description</th></tr></thead>
    <tbody>
    <% for (Entity entity : result.getResult()) { %>
        <tr><td><%=entity.getName()%></td>
	        <td><a target=_blank href="<%=entity.get("href")%>"><%=entity.get("version")%></a></td>
	        <td><%=entity.get("profile_type")%></td>
	        <td><%=entity.get("profile_family")%></td>
	        <td><%=entity.get("profile_desc")%></td>
        </tr>
    <% } %>
    </tbody></table>
<% } %>
</div>
<script type="text/javascript">
$("#dTable").tablesorter({sortList: [[0,0]]});
</script>
<%@include file="../apifooter.jsp"%>
