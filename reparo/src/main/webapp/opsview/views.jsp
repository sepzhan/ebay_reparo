<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.opsview.OpsviewUtil" %>
<%@page import="com.ebay.cloud.reparo.opsview.monitors.MonitorConstants" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@include file="../header.jsp"%>
<jsp:include page="navbar.jsp">
    <jsp:param name="header" value="views" />
</jsp:include>
<div class="resultdata">
<%
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ? null : it.getResult());
if (result == null) {
%>
    <b>No operations views found.</b>
<% } else { %>
    <table id="dTable" class="tablesorter table table-bordered table-striped table-condensed">
    <thead><tr><th>View</th><th>Category</th><th>Type</th><th>Subtype</th>
        <th style="width:80px"></th><th>Health</th><th>Dependencies</th></tr></thead>
    <tbody>
    <%
    for (Entity entity : result.getResult()) {
        pageContext.setAttribute("view", entity);
        String healthState = entity.get(MonitorConstants.HEALTH_STATE);
        String linkState = entity.get(MonitorConstants.LINK_STATE);
    %>
        <tr><td nowrap>
            <a href="/reparo/opsview/details/<%=entity.get("id")%>/<%=ServletUtils.urlEncode(entity.getName())%>"><%=entity.getName()%></a>
        </td>
        <td><%=entity.get("category")%></td>
        <td><%=entity.getType()%></td>
        <td><%=entity.get("subtype")%></td>
        <td><%@include file="helpers/viewcog.jsp"%></td>
        <td><span class="label <%=OpsviewUtil.getLabel(healthState, null)%>"><%=healthState%></span></td>
        <td>
            <% if (StringUtils.isBlank(linkState)) { %> 
                n/a
            <% } else { %>
                <span class="label <%=OpsviewUtil.getLabel(linkState, null)%>"><%=linkState%></span></td>
            <% } %>
        </tr>
    <% } %>
    </tbody></table>
<% } %>
</div>
<script type="text/javascript">
    $("#dTable").tablesorter({sortList: [[0,0]]});
</script>
<%@include file="../apifooter.jsp"%>
