<%@page import="java.util.*"%>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.config.PaasContext" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.auth.LoginUtil" %>
<%@page import="com.ebay.cloud.reparo.opsview.OpsviewUtil" %>
<%@page import="com.ebay.cloud.reparo.opsview.monitors.MonitorConstants" %>
<%@page import="com.ebay.cloud.reparo.util.DateUtil" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%
if (pageContext.getAttribute("view") != null) {
    Entity cview = (Entity)pageContext.getAttribute("view");
%>
    <% 
    if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISSU)) ||
        OpsviewUtil.TYPES.applicationService.toString().equals(cview.getType())) { 
    %>
        <div class="navcog" style="display:inline;float:right"><ul class="nav nav-list">
        <li class="dropdown" id="view-<%=cview.get("id")%>">
        <a class="btn dropdown-toggle" data-toggle="dropdown" href="#n-<%=cview.get("id")%>">
        <i class="icon-cog"></i> <b class="caret"></b></a>
        <ul class="dropdown-menu pull-right">
            <% if (OpsviewUtil.TYPES.applicationService.toString().equals(cview.getType())) { %>
                <li><a href="/reparo/applicationServices/details/<%=ServletUtils.urlEncode(cview.get("serviceid"))%>">Application Service</a></li>
            <%  } %>
            <% if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISSU))) { %>
                <li><a onclick="return confirm('Delete this operations view and remove it from all dependencies?');" href="/reparo/opsview/delete/<%=cview.get("id")%>/<%=ServletUtils.urlEncode(cview.getName())%>">Delete View</a></li>
            <% } %>
            <% if (!StringUtils.isBlank(cview.get("serviceurl"))) { %>
                <li><a href="<%=cview.get("serviceurl")%>">L2/L3 Service URL</a></li>
            <% } %>
            <% if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISSU))) { %>
                <li><a href="/reparo/opsview/lumos?label=<%=cview.get("id")%>&page=/opsview/update.jsp">Update View</a></li>
            <% } %>
            <li><a href="/reparo/opsview/details/<%=cview.get("id")%>/<%=ServletUtils.urlEncode(cview.getName())%>">View Details</a></li>
        </ul></li>
        </ul></div>
    <% } %>
<% } %>
