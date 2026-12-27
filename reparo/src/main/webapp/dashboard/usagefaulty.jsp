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
    <jsp:param name="header" value="reports"/>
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
                <span style="float:left"><small>
                Reserved Resource: 
                <select id="reservedResource" name="reservedResource" onchange="filterContent(this.options[selectedIndex].value);">
                    <option value="all">-- all assets --</option>
                    <% for (String rr : PaasContext.getListProperty("ReservedResources.available")) { %>
                        <option value="<%=rr%>" <%=rr.equals(filter) ? "SELECTED" : ""%>><%=rr%></option>
                    <% } %>
                    </select>
                </small></span>
                <%=filter%> Assets Usage Overview
                <span style="float:right;font-size:.8em">
                Last Indexed: <%=DateUtil.format(result.getIndexTime())%>
                </span>
            </div>
    <%
    Entity entity = result.getSingle();
    List<Entity> usage = entity.getChildren("Usage");
    List<Entity> rusage = entity.getChildren("RegionUsage");
    if (rusage != null) {
        Collections.sort(rusage);
    }
    if (usage == null) {
    %>
        No faulty usage data found in search index.
    <% } else { %>
        <table id="sTable" class="tablesorter table table-condensed"><thead>
            <tr><th>Account</th>
            <th nowrap style="text-align:right !important">Total Assets</th>
            <th style="text-align:right !important">Faulty<sup>*</sup></th><th></th>
            <th style="text-align:right !important">Ticketed</th><th></th>
            <th>&nbsp; &nbsp; Faulty by Region</th>
            <th nowrap style="text-align:right !important">Dead<sup>**</sup></th><th>
            <th nowrap style="text-align:right !important">NotNormal<sup>***</sup></th><th>
            </tr></thead><tbody>
            <% 
            for (Entity e : usage) {
                String jumpfilter = "?filter=account-label:=" +
                    URLEncoder.encode(e.getName(), "UTF-8");
                if (!StringUtils.isBlank(filter)) {
                    jumpfilter += ",reservedResource:=" + URLEncoder.encode(filter, "UTF-8");
                }
            %>
                <tr valign=top><td nowrap><b><%=e.getName()%></b></td>
                <td style="text-align:right !important">
                    <a href="/reparo/search/assets/*<%=jumpfilter%>"><b><%=e.get("total")%></b></a>
                </td>
                <td style="text-align:right !important">
                    <% if ("0".equals(e.get("faulty"))) { %>
                        0
                    <% } else { %>
                        <a href="/reparo/search/assets/*<%=jumpfilter%>,healthstatus:=maintenance"><%=e.get("faulty")%></a>
                    <% } %>
                </td>
                <td nowrap style="text-align:right !important">
                    <%=e.get("faultyPercentDetails")%>%
                </td>
                <td style="text-align:right !important">
                    <%=e.get("ticketed")%>
                </td>
                <td nowrap style="text-align:right !important">
                    <%=e.get("ticketedPercent")%>%
                </td>
                <td nowrap>
                    <% 
                    if (rusage != null) {
                        for (Entity r : rusage) {
                            if (!r.getName().startsWith(e.getName())) {
                                continue;
                            }
                            int pos = r.getName().indexOf(':');
                            String region = r.getName().substring(pos+1).toUpperCase();
                            String rfilter = jumpfilter + 
                                ",healthstatus:=maintenance,rackid:%25" + region;
                    %>
                            &nbsp; &nbsp; <%=region%>: 
                            <a href="/reparo/search/assets/*<%=rfilter%>"><%=r.get("faulty")%></a>
                        <% 
                        }
                    } 
                    %>
                </td>
                <td style="text-align:right !important">
                    <% if ("0".equals(e.get("down"))) { %>
                        0
                    <% } else { %>
                        <a href="/reparo/search/assets/*<%=jumpfilter%>,healthstatus:!maintenance,pingstatus:=false"><%=e.get("down")%></a>
                    <% } %>
                </td>
                <td nowrap style="text-align:right !important">
                    <%=e.get("downPercent")%>%
                </td>
                <td style="text-align:right !important">
                    <% if ("0".equals(e.get("notnormal"))) { %>
                        0
                    <% } else { %>
                        <a href="/reparo/search/assets/*<%=jumpfilter%>,healthstatus:=healthy,adminstatus:!NORMAL"><%=e.get("notnormal")%></a>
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
        List<Entity> rsummary = entity.getChildren("RegionSummary");
        if (rsummary != null) {
            Collections.sort(rsummary);
        }
        if (usageSummary != null) {
            String jumpfilter = "";
            if (!StringUtils.isBlank(filter)) {
                jumpfilter += "?filter=reservedResource:=" + URLEncoder.encode(filter, "UTF-8");
            }
        %>
            <tfoot>
            <tr>
            <td><b>Total</b></td>
            <td style="text-align:right">
                <a href="/reparo/search/assets/*<%=jumpfilter%>"><b><%=usageSummary.get("total")%></b></a>
            </td>
            <td style="text-align:right">
                <% if ("0".equals(usageSummary.get("faulty"))) { %>
                    0
                <% } else { %>
                    <a href="/reparo/search/assets/*<%=jumpfilter%><%=(StringUtils.isBlank(jumpfilter) ? "?filter=" : ",")%>healthstatus:=maintenance"><b><%=usageSummary.get("faulty")%></b></a>
                <% } %>
            </td>
            <td nowrap style="text-align:right !important">
                <%=usageSummary.get("faultyPercentDetails")%>%
            </td>
            <td style="text-align:right !important">
                <%=usageSummary.get("ticketed")%>
            </td>
            <td nowrap style="text-align:right !important">
                <%=usageSummary.get("ticketedPercent")%>%
            </td>
            <td nowrap>
                <%
                if (rsummary != null) {
                    for (Entity r : rsummary) { 
                        String rfilter = jumpfilter;
                        rfilter += (StringUtils.isBlank(jumpfilter) ? "?filter=" : ",");
                        rfilter += "healthstatus:=maintenance,rackid:%25" + 
                            r.getName().toUpperCase();
                %>
                        &nbsp; &nbsp; <%=r.getName().toUpperCase()%>:
                            <a href="/reparo/search/assets/*<%=rfilter%>"><%=r.get("faulty")%></a>
                    <% 
                    }
                }
                %>
            </td>
            <td style="text-align:right !important">
                <% if ("0".equals(usageSummary.get("down"))) { %>
                    0
                <% } else { %>
                    <a href="/reparo/search/assets/*<%=jumpfilter%><%=(StringUtils.isBlank(jumpfilter) ? "?filter=" : ",")%>healthstatus:!maintenance,pingstatus:=false"><%=usageSummary.get("down")%></a>
                <% } %>
            </td>
            <td nowrap style="text-align:right !important">
                <%=usageSummary.get("downPercent")%>%
            </td>
            <td style="text-align:right !important">
                <a href="/reparo/search/assets/*<%=jumpfilter%><%=(StringUtils.isBlank(jumpfilter) ? "?filter=" : ",")%>healthstatus:=healthy,adminstatus:!NORMAL"><%=usageSummary.get("notnormal")%></a>
            </td>
            <td nowrap style="text-align:right !important">
                <%=usageSummary.get("notnormalPercent")%>%
            </td>
            </tr></tfoot>
        <% } %>
        </table><br/>
    <% } %>
    <sup>*</sup> Faulty assets are assets set to Maintenance.<br/>
    <sup>**</sup> Dead servers are servers not already in Maintenance (Faulty) 
        that have been offline for more than 2 days.<br/>
    <sup>***</sup> NotNormal servers are servers with an admin status <i>other</i> 
        than NORMAL that are not already in Maintenace (Faulty).<br/>
    <br/>
    </div>
    </div>
    </div>
<% } %>
</div>
<script type="text/javascript">
    function filterContent(value) {
        if (value == "all") {
            window.location.href = "/reparo/overview/usage?page=/dashboard/usagefaulty.jsp&filter=Faulty";
        } else {
            window.location.href = "/reparo/overview/usage?page=/dashboard/usagefaulty.jsp&filter=Faulty&reservedResource=" + value;
        }
    }
    $("#sTable").tablesorter({sortList: [[0,0]]});
</script>
<%@include file="../apifooter.jsp"%>
