<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServer" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateConstants" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@page import="com.ebay.cloud.reparo.util.DateUtil"%>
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

     <p>
     <span class="label label-important">New</span> service instance flexup within 60 days.
     </p>
    <table id="dTable" class="tablesorter table table-bordered table-striped table-condensed">
    <thead><tr><th nowrap>State</th><th nowrap>Service Instance</th>
        <th nowrap>Asset</th><th></th>
    <% if (it.getId() != null && it.getId().startsWith("cassini")) { %>
        <th nowrap>Manifest</th>
    <% } else { %>
        <th nowrap>Load Balancer <a href="#" id="lbPop" rel="popover" data-placement="bottom" data-content="Production instances will show: serving traffic, disabled (the instance is enabled by the software is failing VI), outOfService (disabled in the loadbalancer), or n/a (not configured in any loadbalancer)" data-original-title="Load Balancer Status"><i class="icon-question-sign"></i></a></th>
    <% } %>
    <th nowrap>Admin Status <a href="#" id="adminPop" rel="popover" data-placement="bottom" data-content="The admin status is correlated to the operational status with: SACHECK, CMCHECK, and BRCHECK indicating that the node is awaiting an automated or manual operational repair." data-original-title="Administrative Status"><i class="icon-question-sign"></i></a></th>
    <th nowrap>Asset <a href="#" id="assetPop" rel="popover" data-placement="bottom" data-content="The asset status is one of: live | prep | sunset.  Only nodes that are live are monitored by operations." data-original-title="Asset Status"><i class="icon-question-sign"></i></a></th>
    </tr></thead><tbody>
    <%
    for (Entity entity : result.getResult()) {
        pageContext.setAttribute("entity", entity);
    %>
        <tr valign=top><td><%@include file="helpers/instancestate.jsp"%></td>
        <td nowrap><a href="/reparo/serviceInstances/details/<%=ServletUtils.urlEncode(entity.getName())%>"><%=entity.get(StateConstants.FQDN)%>
        <% if (DateUtil.daysBefore(entity.get(StateConstants.CREATED))<60) {%>
        	<span class="label label-important">New</span>
        <%}%>
        </a>
        <span style="float:right">
        <script type="text/javascript">
        document.write(writeSaveBox("inst:<%=entity.get(StateConstants.FQDN)%>"));
        </script></span>
        </td>       
        <td>
            <% if (entity.contains(StateConstants.ASSETID)) { %>
                <a onClick="$('body').addClass('loading');" href="/reparo/assets/<%=entity.get(StateConstants.RACKID)%>/<%=entity.get(StateConstants.ASSETID)%>"><%=entity.get(StateConstants.ASSETID)%></a>
            <% } else { %>
                <%=entity.get(StateConstants.IP)%>
            <% } %>
        </td>
        <td><div class="navcog"><%@include file="helpers/instancecog.jsp"%></div>
        	<% if (entity.contains(StateConstants.LOCKED_WSM) && "true".equalsIgnoreCase(entity.get(StateConstants.LOCKED_WSM))) { %>
                   <span class="label label-warning">Code Rolling</span>
            <% } %>
        </td>
        <% if (it.getId() != null && it.getId().startsWith("cassini")) { %>
            <td><%=entity.get(StateConstants.ACTIVE_MANIFEST_CUR)%></td>
        <% } else { %>
            <td><%@include file="helpers/lbstatus.jsp"%></td>
        <% } %>
        <td><%=entity.get(StateConstants.ADMIN_STATUS)%></td>
        <td>
            <% if ("live".equalsIgnoreCase(entity.get(StateConstants.ASSET_STATUS))) { %>
                <span class="label label-success">live</span>
            <% } else { %>
                <span class="label label-warning"><%=entity.get(StateConstants.ASSET_STATUS)%></span>
            <% } %>
        </td></tr>
    <% } %>
    </tbody></table>
<% } %>
</div>
<script type="text/javascript">
$("#dTable").tablesorter();
</script>
<%@include file="../apifooter.jsp"%>
