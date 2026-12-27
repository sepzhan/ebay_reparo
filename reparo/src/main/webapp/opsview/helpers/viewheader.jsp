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
    Entity hview = (Entity)pageContext.getAttribute("view");
    String healthState = hview.get(MonitorConstants.HEALTH_STATE);
    String linkState = hview.get(MonitorConstants.LINK_STATE);
%>
    <div class="thumbnail <%=OpsviewUtil.getBackground(healthState, linkState)%>" style="margin:4px">
    <span class="label <%=OpsviewUtil.getLabel(healthState, null)%>"><%=healthState%></span>
    <span class="label label-default"><%=hview.get("category")%></span> &nbsp; &nbsp;
    <a href="/reparo/opsview/details/<%=hview.get("id")%>/<%=ServletUtils.urlEncode(hview.getName())%>"><h4 style="display:inline"><%=hview.getName()%></h4></a>
    <% if (hview.contains("serviceurl")) { %>
        &nbsp; &nbsp;
        <small><a href="<%=hview.get("serviceurl")%>"><i class="icon-zoom-in"></i> L2/L3</a></small>
    <% } %>
    <%@include file="viewcog.jsp"%>
    <% if (hview.contains(MonitorConstants.HEALTH)) { %>
        <br/><%=StringUtils.defaultString(hview.get(MonitorConstants.HEALTH))%>
    <% } %>
    <% if (hview.contains(MonitorConstants.LINK_HEALTH)) { %>
        <br/>
        <% if (OpsviewUtil.HEALTH.Alert.toString().equals(linkState)) { %>
            <span class="alert-error">Dependency Alert!</span>
        <% } %>
        <%=StringUtils.defaultString(hview.get(MonitorConstants.LINK_HEALTH))%>
    <% } %>
    </div>
<% } %>
