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
String filter = "Resource";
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
                <%=filter%> VM Capacity Overview
                <span style="float:right"><small>
                Last Indexed: <%=DateUtil.format(result.getIndexTime())%>
                </small></span>
            </div>
    <%
    Entity entity = result.getSingle();
    List<Entity> capacity = entity.getChildren("Capacity");
    List<Entity> rcapacity = entity.getChildren("RegionCapacity");
    if (rcapacity != null) {
        Collections.sort(rcapacity);
    }
    if (capacity == null) {
    %>
        No resource capacity data found in search index.
    <% } else { %>
        <table id="sTable" class="tablesorter table table-condensed"><thead>
            <tr><th>Resource</th>
                <th width="90%">
                <span class="label label-success">Used</span>
                <span class="label label-info">Available</span>
                <span class="label label-important">Faulty</span>
            </th></tr></thead>
            <tbody>
            <% for (Entity e : capacity) { %>
                <tr valign=top><td nowrap>
                    <b><%=e.getName()%></b>
                </td>
                <td width="90%">
                    <div class="progress">
                    <div class="bar bar-success" style="width:<%=e.get("usedPercent")%>%"><%=e.get("usedPercent")%>%</div>
                    <div class="bar bar-info" style="width:<%=e.get("availPercent")%>%"><%=e.get("availPercent")%>%</div>
                    <div class="bar bar-danger" style="width:<%=e.get("faultyPercent")%>%"><%=e.get("faultyPercent")%>%</div>
                    </div>
                    <% 
                    if (rcapacity != null) {
                        boolean first = true;
                        for (Entity r : rcapacity) {
                            if (!r.getName().startsWith(e.getName())) {
                                continue;
                            }
                            int pos = r.getName().indexOf(':');
                            String region = r.getName().substring(pos+1).toUpperCase();
                            if (first) {
                                first = false;
                    %>
                                <table class="table">
                                <tr><th>Region</th>
                                    <th style="text-align:right">Hypervisors</th>
                                    <th style="text-align:right">VMs</th>
                                    <th style="text-align:right">Capacity</th>
                                    <th style="text-align:right">Used Healthy</th>
                                    <th style="text-align:right">Used Faulty</th>
                                    <th style="text-align:right">Avail Healthy</th>
                                    <th style="text-align:right">Avail Faulty</th>
                                <tbody>
                            <% } %>
                            <tr valign=top><td><%=region%></td>
                            <td style="text-align:right">
                                <a href="/reparo/search/assets/*?filter=reservedResource:=<%=URLEncoder.encode(e.getName(), "UTF-8")%>,rackid:%25<%=region%>,servertype:=ESX"><b><%=r.get("servers")%></a>
                            </td>
                            <td style="text-align:right">
                                <%=r.get("vms")%>
                            </td>
                            <td style="text-align:right">
                                <%=r.get("totalcapacity")%>
                            </td>
                            <td style="text-align:right">
                                <span class="alert-success"><%=r.get("usedhealthy")%></span>
                            </td>
                            <td style="text-align:right">
                                <span class="alert-error"><%=r.get("usedfaulty")%></span>
                            </td>
                            <td style="text-align:right">
                                <span class="alert-info"><%=r.get("availhealthy")%></span>
                            </td>
                            <td style="text-align:right">
                                <span class="alert-error"><%=r.get("availfaulty")%></span>
                            </td>
                            </tr>
                        <% 
                        }
                        if (!first) {
                        %>
                            </tbody><tfoot>
                            <tr class="summary">
                            <td>Total</td>
                            <td style="text-align:right !important">
                                <a href="/reparo/search/assets/*?filter=reservedResource:=<%=URLEncoder.encode(e.getName(), "UTF-8")%>,servertype:=ESX"><b><%=e.get("servers")%></a>
                            </td>
                            <td style="text-align:right !important">
                                <%=e.get("vms")%>
                            </td>
                            <td style="text-align:right !important">
                                <%=e.get("totalcapacity")%>
                            </td>
                            <td style="text-align:right !important">
                                <span class="alert-success"><%=e.get("usedhealthy")%></span>
                            </td>
                            <td style="text-align:right !important">
                                <span class="alert-error"><%=e.get("usedfaulty")%></span>
                            </td>
                            <td style="text-align:right !important">
                                <span class="alert-info"><%=e.get("availhealthy")%></span>
                            </td>
                            <td style="text-align:right !important">
                                <span class="alert-error"><%=e.get("availfaulty")%></span>
                            </td>
                            </tr>
                            </tfoot></table>
                        <%
                        }
                    } 
                    %>
                </tr>
            <% } %>
        </tbody>
        <% 
        Entity capacitySummary = entity.getSingleChild("CapacitySummary");
        List<Entity> rsummary = entity.getChildren("RegionSummary");
        if (rsummary != null) {
            Collections.sort(rsummary);
        }
        if (capacitySummary != null) {
        %>
            <tfoot>
            <tr>
            <td><b>Total</b></td>
            <td width="90%">
                <div class="progress">
                <div class="bar bar-success" style="width:<%=capacitySummary.get("usedPercent")%>%"><%=capacitySummary.get("usedPercent")%>%</div>
                <div class="bar bar-info" style="width:<%=capacitySummary.get("availPercent")%>%"><%=capacitySummary.get("availPercent")%>%</div>
                <div class="bar bar-danger" style="width:<%=capacitySummary.get("faultyPercent")%>%"><%=capacitySummary.get("faultyPercent")%>%</div>
                </div>
                <table class="table">
                    <tr><th>Region</th>
                        <th style="text-align:right">Hypervisors</th>
                        <th style="text-align:right">VMs</th>
                        <th style="text-align:right">Capacity</th>
                        <th style="text-align:right">Used Healthy</th>
                        <th style="text-align:right">Used Faulty</th>
                        <th style="text-align:right">Avail Healthy</th>
                        <th style="text-align:right">Avail Faulty</th>
                    </tr>
                    <tbody>
                    <%
                    if (rsummary != null) {
                        for (Entity r : rsummary) { 
                    %>
                            <tr valign=top><td><%=r.getName()%></td>
                            <td style="text-align:right"><%=r.get("servers")%></td>
                            <td style="text-align:right"><%=r.get("vms")%></td>
                            <td style="text-align:right"><%=r.get("totalcapacity")%></td>
                            <td style="text-align:right">
                                <span class="alert-success"><%=r.get("usedhealthy")%></span>
                            </td>
                            <td style="text-align:right">
                                <span class="alert-error"><%=r.get("usedfaulty")%></span>
                            </td>
                            <td style="text-align:right">
                                <span class="alert-info"><%=r.get("availhealthy")%></span>
                            </td>
                            <td style="text-align:right">
                                <span class="alert-error"><%=r.get("availfaulty")%></span>
                            </td>
                            </tr>
                    <% 
                        }
                    }
                    %>
                    </tbody>
                    <tfoot>
                        <tr class="summary">
                        <td>Total</td>
                        <td style="text-align:right !important"><%=capacitySummary.get("servers")%></td>
                        <td style="text-align:right !important"><%=capacitySummary.get("vms")%></td>
                        <td style="text-align:right !important"><%=capacitySummary.get("totalcapacity")%></td>
                        <td style="text-align:right !important">
                            <span class="alert-success"><%=capacitySummary.get("usedhealthy")%></span>
                        </td>
                        <td style="text-align:right !important">
                            <span class="alert-error"><%=capacitySummary.get("usedfaulty")%></span>
                        </td>
                        <td style="text-align:right !important">
                            <span class="alert-info"><%=capacitySummary.get("availhealthy")%></span>
                        </td>
                        <td style="text-align:right !important">
                            <span class="alert-error"><%=capacitySummary.get("availfaulty")%></span>
                        </td>
                        </tr>
                    </tfoot></table>
                </td></tr>
            </tfoot>
        <% } %>
        </table><br/><br/>
    <% } %>
    </div>
    </div>
    </div>
<% } %>
</div>
<script type="text/javascript">
    $("#sTable").tablesorter({sortList: [[0,0]]});
</script>
<%@include file="../apifooter.jsp"%>
