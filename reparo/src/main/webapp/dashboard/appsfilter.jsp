<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServer" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateConstants" %>
<%@include file="../header.jsp"%>
<%
String filter = "";
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ? null : it.getResult());
if ((result != null) && !StringUtils.isBlank(it.getFilter())) {
    int pos = it.getFilter().indexOf('%');
    if (pos > 0) {
        filter = it.getFilter().substring(pos+1);
    }
}
%>
<jsp:include page="navbar.jsp">
    <jsp:param name="header" value="<%=filter%>" />
</jsp:include>
<div class="resultdata">
<% if (result == null) { %>
    <b>No application services found/indexed.</b>
<% } else { %>
    <table class="table table-condensed table-nonfluid"><tbody><tr>
        <td style="text-align:center"><b><%=filter%> Applications</b><br/><div class="btn btn-small" onclick="$.uiTableFilter($('#dTable'), '');"><h4><%=result.getTotalNum()%></h4></div></td>
    </tr><tr>
        <td style="text-align:center"><b>Production</b><br/><div class="btn btn-small" onclick="$.uiTableFilter($('#dTable'), 'Production', ['COS'], false, true);"><h4><%=result.countEntities(StateConstants.CLASS_OF_SERVICE, "Production")%></h4></div></td>
        <td style="text-align:center"><b>Pre-Production</b><br/><div class="btn btn-small" onclick="$.uiTableFilter($('#dTable'), 'Pre-Production', ['COS'], false, true);"><h4><%=result.countEntities(StateConstants.CLASS_OF_SERVICE, "Pre-Production")%></h4></div></td>
        <td style="text-align:center"><b>QA</b><br/><div class="btn btn-small" onclick="$.uiTableFilter($('#dTable'), 'QA', ['COS'], false, true);"><h4><%=result.countEntities(StateConstants.CLASS_OF_SERVICE, "QA")%></h4></div></td>
        <td style="text-align:center"><b>Infrastructure</b><br/><div class="btn btn-small" onclick="$.uiTableFilter($('#dTable'), 'Infrastructure', ['COS'], false, true);"><h4><%=result.countEntities(StateConstants.CLASS_OF_SERVICE, "Infrastructure")%></h4></div></td>
        <td style="text-align:center"><b>Sandbox</b><br/><div class="btn btn-small" onclick="$.uiTableFilter($('#dTable'), 'Sandbox', ['COS'], false, true);"><h4><%=result.countEntities(StateConstants.CLASS_OF_SERVICE, "Sandbox")%></h4></div></td>
    </tr></tbody></table>

    <table id="dTable" class="tablesorter table table-bordered table-striped table-condensed">
    <thead><tr><th>App</th><th width="5%">Health</th>
    <th>COS</th><th>Platform</th><th>Nugget</th><th>Arch</th><th>Instances</th></tr></thead>
    <tbody>
    <% 
    StateServer stateServer = StateServer.getInstance();
    for (Entity entity : result.getResult()) { 
        String health = entity.get(StateConstants.HEALTHSTATUS);
        String appsvcId = entity.get(StateConstants.APPSERVICE_ID);
        if (StringUtils.isBlank(health) || "Healthy".equalsIgnoreCase(health)) {
            health = "<a href='/reparo/applicationServices/health/"+appsvcId+"'><span class='alert-success'>Healthy</span></a>";
        } else if("Sunset".equals(health)) {
            health = "<a href='/reparo/applicationServices/health/"+appsvcId+"'><span style='background:#faa732'>Sunset</span></a>";
        } else {
            health = "<a href='/reparo/applicationServices/health/"+appsvcId+"'><span class='alert-error'>"+ health + "</span></a>";
        }
    %>
        <tr valign=top><td nowrap>
            <a href="/reparo/applicationServices/details/<%=entity.get(StateConstants.APPSERVICE_ID)%>"><%=entity.getName()%></a>
        </td>
        <td nowrap><%=health%></td>
        <td><%=entity.get(StateConstants.CLASS_OF_SERVICE)%></td>
        <td><%=entity.get(StateConstants.MANAGEDBY)%>
        <td><%=entity.get(StateConstants.NUGGET)%></td>
        <td><%=entity.get(StateConstants.ARCHITECTURE)%></td>
        <td><a href="/reparo/serviceInstances/<%=entity.get(StateConstants.APPSERVICE_ID)%>"><%=entity.get("size")%></a></td></tr>
    <% } %>
    </tbody></table>
<% } %>
</div>
<script type="text/javascript">
$("#dTable").tablesorter();
</script>
<%@include file="../apifooter.jsp"%>
