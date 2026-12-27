<%@page import="java.util.*"%>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.config.PaasContext" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.opsview.OpsviewUtil" %>
<%@page import="com.ebay.cloud.reparo.opsview.monitors.MonitorConstants" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateConstants" %>
<%@page import="com.ebay.cloud.reparo.util.DateUtil" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@include file="../../header.jsp"%>
<jsp:include page="../navbar.jsp">
    <jsp:param name="header" value="phantom" />
</jsp:include>
<div class="resultdata">
<%
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ? null : it.getResult());
if (result != null) {
    Entity metadata = result.getMetadata();
    Entity entity = result.getSingle();
    Entity capacity = entity.hasSingleChild("capacity") ? entity.getSingleChild("capacity") : null;
    List<String> metrics = new ArrayList<String>();
    if (capacity != null) {
        for (String key: capacity.getKeys()) {
            metrics.add(key);
        }
        Collections.sort(metrics);
    }
    pageContext.setAttribute("az", entity);
    pageContext.setAttribute("messages", entity.getChildren("messages"));
%>
    <div class="span11">
    <%@include file="helpers/azheader.jsp"%>
    <% if (metadata != null && metadata.contains("last_updated")) { %>
        <span style="float:right"><i class="icon-time"></i>
        <small>Last Updated <%=metadata.get("last_updated")%></small></span><br/>
    <% } %>
    </div>
    <br style="clear:both"/>
    <table id="mTable" class="table table-condensed table-nonfluid">
    <% if (metrics.size() > 0) { %>
        <thead><tr><th>Flavor</th><th>Available Capacity</th></tr></thead>
        <tbody>
        <% for (String metric : metrics) { %>
            <tr valign=top><td><b><%=metric%></b></td>
            <td style="text-align:right !important"><%=capacity.get(metric)%></td></tr>
        <% } %>
        </tbody>
    <% } %>
    </table>
    <%@include file="../helpers/activity.jsp"%>
<% } %>
</div>
<%@include file="../../apifooter.jsp"%>
