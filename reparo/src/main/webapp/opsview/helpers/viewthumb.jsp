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
    String iconClass = "icon-thumbs-up";
    String buttonClass = "btn-success";
    if (OpsviewUtil.HEALTH.Outage.toString().equals(hview.get(MonitorConstants.HEALTH_STATE)) ||
        OpsviewUtil.HEALTH.Alert.toString().equals(hview.get(MonitorConstants.HEALTH_STATE))) {
        iconClass = "icon-thumbs-down";
        buttonClass = "btn-danger";
    } else if (OpsviewUtil.HEALTH.Warning.toString().equals(hview.get(MonitorConstants.HEALTH_STATE))) {
        iconClass = "icon-hand-right";
        buttonClass = "btn-warning";
    } else if (OpsviewUtil.HEALTH.Alert.toString().equals(hview.get(MonitorConstants.LINK_STATE))) {
        iconClass = "icon-hand-down";
        buttonClass = "btn-danger";
    } else if (OpsviewUtil.HEALTH.Offline.toString().equals(hview.get(MonitorConstants.HEALTH_STATE)) ||
        OpsviewUtil.HEALTH.Disabled.toString().equals(hview.get(MonitorConstants.HEALTH_STATE))) {
        iconClass = "icon-hand-right";
        buttonClass = "btn-primary";
    }
%>
    <div class="span2">
    <a href="/reparo/opsview/details/<%=hview.get("id")%>/<%=ServletUtils.urlEncode(hview.getName())%>"><button class="btn btn-mini <%= buttonClass %>"> <i class="<%=iconClass%> icon-white"></i></button> <%=hview.getName()%></a>
    </div>
<% } %>
