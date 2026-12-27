<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.auth.LoginUtil" %>
<%@page import="com.ebay.cloud.reparo.config.PaasContext" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateConstants" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServerUtil" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%
if (pageContext.getAttribute("entity") != null) {
    Entity ientity = (Entity)pageContext.getAttribute("entity");
%>
    <ul class="nav nav-list">
        <li class="dropdown" id="i<%=ientity.get(StateConstants.IP)%>">
        <a class="btn dropdown-toggle" data-toggle="dropdown" href="#i-<%=ientity.get(StateConstants.IP)%>">
        <i class="icon-cog"></i> <b class="caret"></b></a>
        <ul class="dropdown-menu pull-right">
            <% if (ientity.contains(StateConstants.ODB_ID)) { %>
                <li><a target=_blank href="<%=PaasContext.getProperty("cms.rest.uri")%>/search?query=<%=ientity.get(StateConstants.ODB_ID)%>">CMS Browser</a></li>
            <% } %>
            <% if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISCORE)) &&
                StateConstants.MANAGEDBY_PaaS.equals(ientity.get(StateConstants.MANAGEDBY))) { %>
                <li><a onclick="return confirm('Are you sure you want to disable in LB?');" href="/reparo/serviceInstances/lbms/<%=ServletUtils.urlEncode(ientity.getName())%>?action=disable">Disable in LB</a></li>
                <li><a onclick="return confirm('Are you sure you want to enable in LB?');" href="/reparo/serviceInstances/lbms/<%=ServletUtils.urlEncode(ientity.getName())%>?action=enable">Enable in LB</a></li>
                <li><a onclick="return confirm('Are you sure you want to flexdown this instance? This action will decommission the instance.');" href="/reparo/serviceInstances/flexdown/<%=ServletUtils.urlEncode(ientity.getName())%>">Flexdown VM/Service</a></li>
            <% } %>
            <li><a href="/reparo/jobs/<%=ServletUtils.urlEncode(ientity.getName())%>">Jobs</a></li>
            <% if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISCORE))) { %>
                <% if (!"BRCHECK".equals(ientity.get(StateConstants.ADMIN_STATUS))) { %>
                    <li><a onclick="return confirm('Mark the node server as BRCHECK? This can take a few minutes to replicate to the UI (StateHub)');" href="/reparo/serviceInstances/adminstatus/<%=ServletUtils.urlEncode(ientity.getName())%>?action=BRCHECK">Move to BRCHECK</a></li>
                <% } %>
                <% if (!"NORMAL".equals(ientity.get(StateConstants.ADMIN_STATUS))) { %>
                    <li><a onclick="return confirm('Mark the node server as NORMAL? This can take a few minutes to replicate to the UI (StateHub)');" href="/reparo/serviceInstances/adminstatus/<%=ServletUtils.urlEncode(ientity.getName())%>?action=NORMAL">Move to NORMAL</a></li>
                <% } %>
                <% if (!"SACHECK".equals(ientity.get(StateConstants.ADMIN_STATUS))) { %>
                    <li><a onclick="return confirm('Mark the node server as SACHECK? This can take a few minutes to replicate to the UI (StateHub)');" href="/reparo/serviceInstances/adminstatus/<%=ServletUtils.urlEncode(ientity.getName())%>?action=SACHECK">Move to SACHECK</a></li>
                <% } %>
            <% } %>
            <% if (ientity.contains(StateConstants.ODB_ID)) { %>
                <li><a target=_blank href="<%=PaasContext.getProperty("odb.rest.uri")%>/search.do?query=<%=ientity.get(StateConstants.ODB_ID)%>">ODB Browser</a></li>
            <% } %>
            <% if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISCORE))) { %>
                <li><a onclick="return confirm('Are you sure you want to reboot the server?');" href="/reparo/serviceInstances/reboot/<%=ientity.get(StateConstants.FQDN)%>?type=instance">Reboot (soft)</a></li>
                <li><a onclick="return confirm('Are you sure you want to reset the server?');" href="/reparo/serviceInstances/resetvm/<%=ientity.get(StateConstants.FQDN)%>?type=instance&adminstatus=">Reset (hard)</a></li>
                <% if (StateConstants.MANAGEDBY_PaaS.equals(ientity.get(StateConstants.MANAGEDBY))) { %>
                    <li><a onclick="return confirm('Are you sure you want to restart the service instance?');" href="/reparo/serviceInstances/instanceoperation/<%=ientity.get(StateConstants.FQDN)%>?type=instance&action=restartservice">Restart Service</a></li>
                <% } %>
            <% } %>
            <% if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN))) { %>
                <li><a onclick="return confirm('Are you sure you want to start the vm/box?');" href="/reparo/serviceInstances/instanceoperation/<%=ientity.get(StateConstants.FQDN)%>?type=instance&action=start">Start VM/Box</a></li>
                <li><a onclick="return confirm('Are you sure you want to stop the vm/box?');"href="/reparo/serviceInstances/instanceoperation/<%=ientity.get(StateConstants.FQDN)%>?type=instance&action=stop">Stop VM/Box</a></li>
            <% } %>
            <li><a target=_blank href="<%=PaasContext.getProperty("agents.query.scheme", "https")%>://<%=ientity.get(StateConstants.FQDN)%>:<%=PaasContext.getProperty("agents.query.port", "12020")%>/log/list/packages?service=<%=ientity.getName().replace('/', '.')%>">View Deploy Logs</a></li>
            <li><a target=_blank href="<%=PaasContext.getProperty("agents.query.scheme", "https")%>://<%=ientity.get(StateConstants.FQDN)%>:<%=PaasContext.getProperty("agents.query.port", "12020")%>/health">View System Health</a></li>
            <li><a target=_blank href="http://<%=ientity.get(StateConstants.FQDN)%>:8080/admin/v3console/ValidateInternals">View Validate Internals</a></li>
        </ul></li>
    </ul>
    
    <script type="text/javascript">
        function updateCB(ss, method) {
            if (ss.JSON.status !== undefined && ss.JSON.status.status == "OK") {
                handleSuccess(ss.JSON.status.message);
            }
        }
	</script>
<% } %>


