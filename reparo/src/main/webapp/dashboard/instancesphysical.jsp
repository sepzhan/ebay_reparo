<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServer" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateConstants" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@include file="../header.jsp"%>
<jsp:include page="navbar.jsp">
    <jsp:param name="header" value="apps" />
</jsp:include>
<div class="resultdata">
<%
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ? null : it.getResult());
if (result == null) {
%>
    No instances associated with the application service.
<% } else { %>
    <table class="table table-condensed table-nonfluid"><tbody><tr>
    <td style="text-align:center"><b>Instances</b><br/><div class="btn btn-small" onclick="$.uiTableFilter($('#dTable'), '');"><h4><%=result.getTotalNum()%></h4></div></td>
    <td style="text-align:center"><b>Healthy</b><br/><div class="btn btn-success btn-small" onclick="$.uiTableFilter($('#dTable'), 'OK', ['State']);"><h4><%=result.countEntities("health", "OK")%></h4></div></td>
    <td style="text-align:center"><b>Warning</b><br/><div class="btn btn-warning btn-small" onclick="$.uiTableFilter($('#dTable'), 'WARNING', ['State']);"><h4><%=result.countEntities("health", "WARNING")%></h4></div></td>
    <td style="text-align:center"><b>Down</b><br/><div class="btn btn-danger btn-small" onclick="$.uiTableFilter($('#dTable'), 'DOWN', ['State']);"><h4><%=result.countEntities("health", "DOWN")%></h4></div></td>
    </tr></tbody></table>

    <table id="dTable" class="tablesorter table table-bordered table-striped table-condensed">
    <thead><tr><th nowrap>State</th><th nowrap>FQDN</th><th nowrap>Fault Domain</th>
        <th>Asset</th><th>Rack</th><th>Datacenter</th>
    </tr></thead><tbody>
    <%
    for (Entity entity : result.getResult()) {
        pageContext.setAttribute("entity", entity);
    %>
        <tr valign=top><td><%@include file="helpers/instancestate.jsp"%></td>
        <td nowrap><a href="/reparo/serviceInstances/details/<%=ServletUtils.urlEncode(entity.getName())%>"><%=entity.get(StateConstants.FQDN)%></a>
        </td>       
        <td><%=StringUtils.defaultString(entity.get(StateConstants.FAULTDOMAIN))%></td>
        <td>
            <% if (entity.contains(StateConstants.ASSETID)) { %>
                <a onClick="$('body').addClass('loading');" href="/reparo/assets/<%=entity.get(StateConstants.RACKID)%>/<%=entity.get(StateConstants.ASSETID)%>"><%=entity.get(StateConstants.ASSETID)%></a>
            <% } else { %>
                Not in CMS
            <% } %>
        </td>
        <td>
            <% if (entity.contains(StateConstants.RACKID)) { %>
                <a onClick="$('body').addClass('loading');" href="/reparo/racks/<%=entity.get(StateConstants.RACKID)%>"><%=entity.get(StateConstants.RACKID)%></a>
            <% } else { %>
                Not in CMS
            <% } %>
        </td>
        <td><%=StringUtils.defaultString(entity.get(StateConstants.DATACENTER))%></td>
        </tr>
    <% } %>
    </tbody></table>
<% } %>
</div>
<script type="text/javascript">
$("#dTable").tablesorter();
</script>
<%@include file="../apifooter.jsp"%>
