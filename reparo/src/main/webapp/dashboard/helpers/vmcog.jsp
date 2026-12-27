<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.auth.LoginUtil" %>
<%@page import="com.ebay.cloud.reparo.config.PaasContext" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateConstants" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServerUtil" %>
<%
if (pageContext.getAttribute("vmentity") != null) {
    Entity vmasset = (Entity)pageContext.getAttribute("asset");
    Entity vmentity = (Entity)pageContext.getAttribute("vmentity");
%>
    <ul class="nav nav-list">
        <li class="dropdown" id="i<%=vmentity.getName()%>">
        <a class="btn dropdown-toggle" data-toggle="dropdown" href="#i-<%=vmentity.getName()%>">
        <i class="icon-cog"></i> <b class="caret"></b></a>
        <ul class="dropdown-menu pull-right">
            <li><a target=_blank href="<%=PaasContext.getProperty("cms.rest.uri")%>/search?query=<%=vmentity.getName()%>">CMS Browser</a></li>
            <% if (("true".equals(request.getAttribute(LoginUtil.AUTH_ISCORE)) && !("true".equals(vmentity.get(StateConstants.PINGSTATUS)))) || "true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN))) { %>
            	<% if (vmentity.contains(StateConstants.INSTANCE_ID) && 
                    StateConstants.MANAGEDBY_PaaS.equals(vmentity.get(StateConstants.MANAGEDBY))) { %>
            		<li><a onclick="return confirm('Are you sure you want to delete this instance? This action will delete the vm.');" href="/reparo/serviceInstances/deletevm/<%=vmasset.get("rackid")%>/<%=vmasset.getName()%>/<%=vmentity.get(StateConstants.FQDN)%>">Flexup and Flexdown VM</a></li>
            	<%  } else { %>
            		<li><a onclick="return confirm('Are you sure you want to delete this instance? This action will delete the vm.');" href="/reparo/serviceInstances/deletevm/<%=vmasset.get("rackid")%>/<%=vmasset.getName()%>/<%=vmentity.get(StateConstants.FQDN)%>">Delete VM</a></li>
            	<%  } %>
            	<% if (("true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN)) && !("true".equals(vmentity.get(StateConstants.PINGSTATUS))))) { %>
            		<li><a onclick="return confirm('Are you sure you want to delete this instance? This action will delete the vm.');" href="/reparo/serviceInstances/forcedeletevm/<%=vmentity.get(StateConstants.FQDN)%>">Force Delete VM</a></li>
            	<% } %>
            <% } %>
            
            <% if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISCORE))) { %>
                
                <% if (vmentity.contains(StateConstants.INSTANCE_ID)) { %>
                    <% if (StateConstants.MANAGEDBY_PaaS.equals(vmentity.get(StateConstants.MANAGEDBY))) { %>
                        <li><a onclick="return confirm('Are you sure you want to flexdown this instance? This action will decommission the instance.');" href="/reparo/serviceInstances/flexdown/<%=vmentity.get(StateConstants.INSTANCE_ID)%>">Flexdown VM/Service</a></li>
                    <%  } %>
                    <% if (!"BRCHECK".equals(vmentity.get(StateConstants.ADMINSTATUS))) { %>
			            <li><a href="/reparo/serviceInstances/adminstatus/<%=vmentity.get(StateConstants.INSTANCE_ID)%>?action=BRCHECK">Move to BRCHECK</a></li>
                    <% } %>
                    <% if (!"NORMAL".equals(vmentity.get(StateConstants.ADMINSTATUS))) { %>
			            <li><a href="/reparo/serviceInstances/adminstatus/<%=vmentity.get(StateConstants.INSTANCE_ID)%>?action=NORMAL">Move to NORMAL</a></li>
                    <% } %>
                    <% if (!"SACHECK".equals(vmentity.get(StateConstants.ADMINSTATUS))) { %>
			            <li><a href="/reparo/serviceInstances/adminstatus/<%=vmentity.get(StateConstants.INSTANCE_ID)%>?action=SACHECK">Move to SACHECK</a></li>
                    <% } %>
                <% } else { %>
                    <% if (!"BRCHECK".equals(vmentity.get(StateConstants.ADMINSTATUS))) { %>
			            <li><a href="/reparo/servers/adminstatus/<%=vmentity.getName()%>?rackid=<%=vmasset.get("rackid")%>&assetid=<%=vmasset.getName()%>&action=BRCHECK">Move to BRCHECK</a></li>
                    <% } %>
                    <% if (!"NORMAL".equals(vmentity.get(StateConstants.ADMINSTATUS))) { %>
			            <li><a href="/reparo/servers/adminstatus/<%=vmentity.getName()%>?rackid=<%=vmasset.get("rackid")%>&assetid=<%=vmasset.getName()%>&action=NORMAL">Move to NORMAL</a></li>
                    <% } %>
                    <% if (!"SACHECK".equals(vmentity.get(StateConstants.ADMINSTATUS))) { %>
			            <li><a href="/reparo/servers/adminstatus/<%=vmentity.getName()%>?rackid=<%=vmasset.get("rackid")%>&assetid=<%=vmasset.getName()%>&action=SACHECK">Move to SACHECK</a></li>
                    <% } %>
                <% } %>
            <% } %>
            <% if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN))) { %>
                <li><a onclick="return confirm('Are you sure you want to patch the vm?');" href="/reparo/servers/patch/<%=vmentity.get(StateConstants.FQDN)%>">Patch VM</a></li>
            <% } %>
            <% if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISCORE))) { %>
			    <li><a onclick="return confirm('Are you sure you want to reboot the vm?');" href="/reparo/serviceInstances/reboot/<%=vmentity.get(StateConstants.FQDN)%>?type=vm">Reboot VM (soft)</a></li>
                <li><a href="/reparo/servers/reimageview/<%=vmentity.getName()%>?rackid=<%=vmasset.get("rackid")%>&assetid=<%=vmasset.getName()%>">Reimage VM</a></li>
                <li><a onclick="return confirm('Are you sure you want to reset the vm?');" href="/reparo/serviceInstances/instanceoperation/<%=vmentity.get(StateConstants.FQDN)%>?type=vm&action=reset">Reset VM (hard)</a></li>
                <% if (vmentity.contains(StateConstants.INSTANCE_ID) &&
                    StateConstants.MANAGEDBY_PaaS.equals(vmentity.get(StateConstants.MANAGEDBY))) { %>
                    <li><a onclick="return confirm('Are you sure you want to restart the service on the vm?');" href="/reparo/serviceInstances/instanceoperation/<%=vmentity.get(StateConstants.FQDN)%>?type=instance&action=restartservice">Restart Service</a></li>
                <% } %>
            <% } %>
            <% if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN))) { %>
                <li><a onclick="return confirm('Are you sure you want to start the vm?');" href="/reparo/serviceInstances/instanceoperation/<%=vmentity.get(StateConstants.FQDN)%>?type=vm&action=start">Start VM</a></li>
                <li><a onclick="return confirm('Are you sure you want to stop the vm?');" href="/reparo/serviceInstances/instanceoperation/<%=vmentity.get(StateConstants.FQDN)%>?type=vm&action=stop">Stop VM</a></li>
            <% } %>
            <li><a target=_blank href="https://<%=vmentity.get(StateConstants.FQDN)%>:12020/health">View System Health</a></li>
            <li><a target=_blank href="http://<%=vmentity.get(StateConstants.FQDN)%>:8080/admin/v3console/ValidateInternals">View Validate Internals</a></li>
        </ul></li>
    </ul>
<% } %>
