<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.config.PaasContext" %>
<%@page import="com.ebay.cloud.reparo.auth.LoginUtil" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateConstants" %>
<%
if (pageContext.getAttribute("tenant") != null) {
    Entity kvm = (Entity)pageContext.getAttribute("tenant");
%>
    <ul class="nav nav-list">
        <li class="dropdown" id="i<%=kvm.getName()%>">
        <a class="btn dropdown-toggle" data-toggle="dropdown" href="#i-<%=kvm.getName()%>">
        <i class="icon-cog"></i> <b class="caret"></b></a>
        <ul class="dropdown-menu pull-right">
            <li><a target=_blank href="<%=PaasContext.getProperty("nova.uri", "https://c3.corp.ebay.com")%>/project/instances/<%=kvm.get(StateConstants.ID)%>">Horizon Dashboard</a></li>
            <% if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISCORE))) { %>
			    <li><a href="/reparo/nova/rebootkvm/<%=kvm.get(StateConstants.REGION)%>/<%=kvm.get(StateConstants.ZONE)%>/<%=kvm.get(StateConstants.ID)%>?ip=<%=kvm.get(StateConstants.IPADDRESS)%>">Reboot VM (hard)</a></li>
            <% } %>
        </ul></li>
    </ul>
<% } %>
