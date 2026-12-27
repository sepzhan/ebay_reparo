<%@page import="java.net.URLEncoder"%>
<%@page import="java.util.*"%>
<%@page import="com.ebay.cloud.reparo.util.DateUtil" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.config.PaasContext" %>
<%@page import="com.ebay.cloud.reparo.index.BuildIndex" %>
<%@include file="../header.jsp"%>
<%
String filter = "";
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ? null : it.getResult());
if ((result != null) && !StringUtils.isBlank(it.getFilter())) {
    filter = it.getFilter();
}
%>
<jsp:include page="navbar.jsp">
    <jsp:param name="header" value="reports" />
</jsp:include>
<script type="text/javascript">//<![CDATA[
    $(window).on("load",
        function() {
            REPAROUTIL.trackApp(2063135,
                '<%=(String)request.getAttribute(LoginUtil.AUTH_COOKIE_NAME)%>');
        });
//]]>
</script>
<div class="resultdata">
<% if (result == null) { %>
    No index data found; service needs to sync indexes.
<% } else { %>
    <div class="container">
    <div class="row">
    <div class="span12">
        <div class="content-box map-box-auto">
            <div class="content-box-header">
                VM Usage Overview
                <span style="float:right;font-size:.8em">
                Last Indexed: <%=DateUtil.format(result.getIndexTime())%>
                </span>
            </div>
    <%
    Entity entity = result.getSingle();
    List<Entity> usage = entity.getChildren("Usage");
    if (usage == null) {
    %>
        No VM usage data found in search index.
    <% } else { %>
        <table id="sTable" class="tablesorter table table-condensed"><thead>
            <tr><th>Account</th>
            <th nowrap style="text-align:right !important">Total VMs</th>
            <th style="text-align:right !important">Faulty<sup>*</sup></th><th></th>
            <th nowrap style="text-align:right !important">Dead<sup>**</sup></th><th>
            <th nowrap style="text-align:right !important">NotNormal<sup>***</sup></th><th>
            </tr></thead><tbody>
            <% 
            for (Entity e : usage) {
                String jumpuri = "vms/*";
                String jumpfilter = "?filter=account-label:=" +
                    URLEncoder.encode(e.getName(), "UTF-8");
            %>
                <tr valign=top><td nowrap><b><%=e.getName()%></b></td>
                <td style="text-align:right !important">
                    <a href="/reparo/search/vms/*<%=jumpfilter%>"><b><%=e.get("total")%></b></a>
                </td>
                <td style="text-align:right !important">
                    <% if ("0".equals(e.get("faulty"))) { %>
                        0
                    <% } else { %>
                        <a href="/reparo/search/vms/*<%=jumpfilter%>,healthstatus:=maintenance"><%=e.get("faulty")%></a>
                    <% } %>
                </td>
                <td nowrap style="text-align:right !important">
                    <%=e.get("faultyPercent")%>%
                </td>
                <td style="text-align:right !important">
                    <% if ("0".equals(e.get("down"))) { %>
                        0
                    <% } else { %>
                        <a href="/reparo/search/vms/*<%=jumpfilter%>,healthstatus:!maintenance,pingstatus:=false"><%=e.get("down")%></a>
                    <% } %>
                </td>
                <td nowrap style="text-align:right !important">
                    <%=e.get("downPercent")%>%
                </td>
                <td style="text-align:right !important">
                    <% if ("0".equals(e.get("notnormal"))) { %>
                        0
                    <% } else { %>
                        <a href="/reparo/search/vms/*<%=jumpfilter%>,healthstatus:=healthy,adminstatus:!NORMAL"><%=e.get("notnormal")%></a>
                    <% } %>
                </td>
                <td nowrap style="text-align:right !important">
                    <%=e.get("notnormalPercent")%>%
                </td>
                </tr>
            <% } %>
        </tbody>
        <% 
        Entity usageSummary = entity.getSingleChild("UsageSummary");
        if (usageSummary != null) {
        %>
            <tfoot>
            <tr>
            <td><b>Total</b></td>
            <td style="text-align:right"><b><%=usageSummary.get("total")%></b></td>
            <td style="text-align:right">
                <% if ("0".equals(usageSummary.get("faulty"))) { %>
                    0
                <% } else { %>
                    <a href="/reparo/search/vms/*?filter=healthstatus:=maintenance"><b><%=usageSummary.get("faulty")%></b></a>
                <% } %>
            </td>
            <td nowrap style="text-align:right !important">
                <%=usageSummary.get("faultyPercent")%>%
            </td>
            <td style="text-align:right !important">
                <% if ("0".equals(usageSummary.get("down"))) { %>
                    0
                <% } else { %>
                    <a href="/reparo/search/vms/*?filter=healthstatus:!maintenance,pingstatus:=false"><%=usageSummary.get("down")%></a>
                <% } %>
            </td>
            <td nowrap style="text-align:right !important">
                <%=usageSummary.get("downPercent")%>%
            </td>
            <td style="text-align:right !important">
                <% if ("0".equals(usageSummary.get("notnormal"))) { %>
                    0
                <% } else { %>
                    <a href="/reparo/search/vms/*?filter=healthstatus:=healthy,adminstatus:!NORMAL"><%=usageSummary.get("notnormal")%></a>
                <% } %>
            </td>
            <td nowrap style="text-align:right !important">
                <%=usageSummary.get("notnormalPercent")%>%
            </td>
            </tr></tfoot>
        <% } %>
        </table><br/>
    <% } %>
    <sup>*</sup> Faulty VMs are on assets set to Maintenance.<br/>
    <sup>**</sup> Dead VMs are on servers not already in Maintenance (Faulty) 
        that have been offline for more than 2 days.<br/>
    <sup>***</sup> NotNormal VMs have an admin status <i>other</i> 
        than NORMAL that are not on assets already in Maintenace (Faulty).<br/>
    <br/>
    </div>
    </div>
    </div>
<% } %>
</div>
<script type="text/javascript">
    $("#sTable").tablesorter({sortList: [[0,0]]});
</script>
<%@include file="../apifooter.jsp"%>
