<%@page import="java.util.*"%>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.config.PaasContext" %>
<%@page import="com.ebay.cloud.reparo.util.DateUtil" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.opsview.OpsviewUtil" %>
<%@page import="com.ebay.cloud.reparo.opsview.monitors.MonitorConstants" %>
<%
if (pageContext.getAttribute("az") != null) {
    Entity azview = (Entity)pageContext.getAttribute("az");
    String healthState = azview.get(MonitorConstants.HEALTH_STATE);
%>
    <div class="thumbnail <%=OpsviewUtil.getBackground(healthState, null)%>" style="margin:4px">
    <h4 style="display:inline"><%=azview.getName()%></h4>
    <% if (azview.contains("zabbix_endpoint")) { %>
        &nbsp; &nbsp;
        <small><a href="<%=azview.get("zabbix_endpoint")%>"><i class="icon-zoom-in"></i> L2/L3</a></small>
    <% } %>
    <%@include file="azcog.jsp"%>
    <br/>
    </div>
<% } %>
