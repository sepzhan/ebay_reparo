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
                <%=filter%> Usage Overview <%if("WarmCache".equalsIgnoreCase(filter)){%>&nbsp;<a href="/dashboard/tools/assetsselection.jsp">>>>select candidates</a><%}%>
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
        No resource usage data found in search index.
    <% } else { %>
        <table id="sTable" class="tablesorter table table-condensed"><thead>
            <tr><th>Resource</th><th>Assets</th>
                <th width="90%">
                <span class="label label-success">Active</span>
                <span class="label label-important">Faulty</span>
                <span class="label label-warning">Not Normal</span>
                <span class="label label-info">Warm Cache</span>
            </th></tr></thead>
            <tbody>
            <% for (Entity e : usage) {
                String jumpuri = null;
                String jumpfilter = "";
                if ("Compute".equals(filter) &&
                    ("Unprovisioned".equalsIgnoreCase(e.getName()) ||
                     "WarmCache".equalsIgnoreCase(e.getName()))) {
                    jumpuri = "assets/*";
                    jumpfilter = "?filter=adminstatus:=null";
                } else if ("Compute".equals(filter)) {
                    jumpuri = "servers/*";
                    jumpfilter = "?filter=computetype:=" +
                        URLEncoder.encode(e.getName(), "UTF-8");
                } else if ("Resource".equals(filter)) {
                    jumpuri = "assets/*";
                    jumpfilter = "?filter=reservedResource:=" +
                        URLEncoder.encode(e.getName(), "UTF-8");
                } else if ("Unprovisioned".equals(filter) ||
                    "WarmCache".equals(filter)) {
                    jumpuri = "unprovisioned";
                    jumpfilter = "?filter=reservedResource:=" +
                        URLEncoder.encode(e.getName(), "UTF-8");
                } else if ("Account".equals(filter) &&
                    !BuildIndex.UNKNOWN.equals(e.getName())) {
                    jumpuri = "assets/*";
                    jumpfilter = "?filter=account-label:=" +
                        URLEncoder.encode(e.getName(), "UTF-8");
                } else if ("Manufacturer".equals(filter)) {
                    jumpuri = "assets/*";
                    jumpfilter = "?filter=manufacturer:=" +
                        URLEncoder.encode(e.getName(), "UTF-8");
                }
            %>
                <tr valign=top><td nowrap>
                    <% if (jumpuri == null) { %>
                        <b><%=e.getName()%></b>
                    <% } else { %>
                        <a href="/reparo/search/<%=jumpuri%><%=jumpfilter%>"><b><%=e.getName()%></b></a>
                    <% } %>
                </td>
                <td style="text-align:right !important">
                    <% if (jumpuri == null) { %>
                        <b><%=e.get("total")%></b>
                    <% } else if ("Unprovisioned".equals(filter) || "WarmCache".equals(filter)) { %>
                        <a href="/reparo/search/<%=jumpuri%><%=jumpfilter%>"><b><%=e.get("total")%></b></a>
                    <% } else { %>
                        <a href="/reparo/search/assets/*<%=jumpfilter%>"><b><%=e.get("total")%></b></a>
                    <% } %>
                </td>
                <td width="90%">
                    <div class="progress">
                    <div class="bar bar-success" style="width:<%=e.get("activePercent")%>%"><%=e.get("activePercent")%>%</div>
                    <div class="bar bar-danger" style="width:<%=e.get("faultyPercent")%>%"><%=e.get("faultyPercent")%>%</div>
                    <div class="bar bar-warning" style="width:<%=e.get("notnormalPercent")%>%"><%=e.get("notnormalPercent")%>%</div>
                    <div class="bar bar-info" style="width:<%=e.get("unprovisionedPercent")%>%"><%=e.get("unprovisionedPercent")%>%</div>
                    </div>
                    <% 
                    if (rusage != null) {
                        boolean first = true;
                        for (Entity r : rusage) {
                            if (!r.getName().startsWith(e.getName())) {
                                continue;
                            }
                            int pos = r.getName().indexOf(':');
                            String region = r.getName().substring(pos+1).toUpperCase();
                            String az = StringUtils.substring(region, 0, 3);
                            String rfilter = jumpfilter;
                            if (StringUtils.isBlank(rfilter)) {
                                rfilter = "?filter=";
                            } else {
                                rfilter += ",";
                            }
                            rfilter += "availabilityZone:=" + region;

                            if (first) {
                                first = false;
                    %>
                                <table class="table">
                                <tr><th>Region</th>
                                	<th style="text-align:right">AZ</th>
                                    <th style="text-align:right">Assets</th>
                                    <th style="text-align:right">Active</th>
                                    <th style="text-align:right">Faulty</th>
                                    <th nowrap style="text-align:right">Not Normal</th>
                                    <th nowrap style="text-align:right">Warm Cache</th></tr>
                                <tbody>
                            <% } %>
                            <tr valign=top><td><%=az%></td>
                            <td style="text-align:right"><%=region%></td>
                            <td style="text-align:right">
                                <% if (jumpuri == null || "0".equals(r.get("total"))) { %>
                                    <%=r.get("total")%>
                                <% } else if ("Unprovisioned".equals(filter) ||
                                    "WarmCache".equals(filter)) { %>
                                    <a href="/reparo/search/unprovisioned<%=rfilter%>"><%=r.get("total")%></a>
                                <% } else { %>
                                    <a href="/reparo/search/assets/*<%=rfilter%>"><%=r.get("total")%></a>
                                <% } %>
                            </td>
                            <td style="text-align:right">
                                <% if (jumpuri == null || "0".equals(r.get("active"))) { %>
                                    <%=r.get("active")%>
                                <% } else { %>
                                    <a href="/reparo/search/<%=jumpuri%><%=rfilter%>,healthstatus:=healthy,adminstatus:=NORMAL"><%=r.get("active")%></a>
                                <% } %>
                            <td style="text-align:right">
                                <% if (jumpuri == null || "0".equals(r.get("faulty"))) { %>
                                    <%=r.get("faulty")%>
                                <% } else { %>
                                    <a href="/reparo/search/<%=jumpuri%><%=rfilter%>,healthstatus:=maintenance"><%=r.get("faulty")%></a>
                                <% } %>
                            </td>
                            <td style="text-align:right">
                                <% if (jumpuri == null || "0".equals(r.get("notnormal"))) { %>
                                    <%=r.get("notnormal")%>
                                <% } else { %>
                                    <a href="/reparo/search/<%=jumpuri%><%=rfilter%>,healthstatus:=healthy,adminstatus:!NORMAL"><%=r.get("notnormal")%></a>
                                <% } %>
                            </td>
                            <td style="text-align:right">
                                <% if (jumpuri == null || 
                                    "0".equals(r.get("unprovisioned")) ||
                                    "Compute".equals(filter)) { %>
                                    <%=r.get("unprovisioned")%>
                                <% } else { %>
                                    <a href="/reparo/search/assets/*<%=rfilter%><%=(BuildIndex.UNKNOWN.equals(e.getName()) ? "" : ",healthstatus:=healthy")%>,adminstatus:=null"><%=r.get("unprovisioned")%></a>
                                <% } %>
                            </td></tr>
                        <% 
                        }
                        if (!first) {
                        %>
                            </tbody><tfoot>
                            <tr class="summary">
                            <td>Total</td><td></td>
                            <td style="text-align:right !important">
                                <% if (jumpuri == null || "0".equals(e.get("total"))) { %>
                                    <%=e.get("total")%>
                                <% } else { %>
                                    <a href="/reparo/search/assets/*<%=jumpfilter%>"><%=e.get("total")%></a>
                                <% } %>
                            </td>
                            <td style="text-align:right !important">
                                <% if (jumpuri == null || "0".equals(e.get("active"))) { %>
                                    <%=e.get("active")%>
                                <% } else { %>
                                    <a href="/reparo/search/<%=jumpuri%><%=jumpfilter%>,healthstatus:=healthy,adminstatus:=NORMAL"><%=e.get("active")%></a>
                                <% } %>
                            </td>
                            <td style="text-align:right !important">
                                <% if (jumpuri == null || "0".equals(e.get("faulty"))) { %>
                                    <%=e.get("faulty")%>
                                <% } else { %>
                                    <a href="/reparo/search/<%=jumpuri%><%=jumpfilter%>,healthstatus:=maintenance"><%=e.get("faulty")%></a>
                                <% } %>
                            </td>
                            <td style="text-align:right !important">
                                <% if (jumpuri == null || "0".equals(e.get("notnormal"))) { %>
                                    <%=e.get("notnormal")%>
                                <% } else { %>
                                    <a href="/reparo/search/<%=jumpuri%><%=jumpfilter%>,healthstatus:=healthy,adminstatus:!NORMAL"><%=e.get("notnormal")%></a>
                                <% } %>
                            </td>
                            <td style="text-align:right !important">
                                <% if (jumpuri == null || 
                                    "0".equals(e.get("unprovisioned")) ||
                                    "Compute".equals(filter)) { %>
                                    <%=e.get("unprovisioned")%>
                                <% } else { %>
                                    <a href="/reparo/search/assets/*<%=jumpfilter%><%=(BuildIndex.UNKNOWN.equals(e.getName()) ? "" : ",healthstatus:=healthy")%>,adminstatus:=null"><%=e.get("unprovisioned")%></a>
                                <% } %>
                            </td></tr>
                            </tfoot></table>
                        <%
                        }
                    } 
                    %>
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
        %>
            <tfoot>
            <tr>
            <td><b>Total</b></td>
            <td style="text-align:right"><b><%=usageSummary.get("total")%></b></td>
            <td width="90%">
                <div class="progress">
                <div class="bar bar-success" style="width:<%=usageSummary.get("activePercent")%>%"><%=usageSummary.get("activePercent")%>%</div>
                <div class="bar bar-danger" style="width:<%=usageSummary.get("faultyPercent")%>%"><%=usageSummary.get("faultyPercent")%>%</div>
                <div class="bar bar-warning" style="width:<%=usageSummary.get("notnormalPercent")%>%"><%=usageSummary.get("notnormalPercent")%>%</div>
                <div class="bar bar-info" style="width:<%=usageSummary.get("unprovisionedPercent")%>%"><%=usageSummary.get("unprovisionedPercent")%>%</div>
                </div>
                <table class="table">
                    <tr><th>Region</th>
                    	<th style="text-align:right">AZ</th>
                        <th style="text-align:right">Assets</th>
                        <th style="text-align:right">Active</th>
                        <th style="text-align:right">Faulty</th>
                        <th nowrap style="text-align:right">Not Normal</th>
                        <th nowrap style="text-align:right">Warm Cache</th></tr>
                    <tbody>
                    <%
                    if (rsummary != null) {
                        for (Entity r : rsummary) { 
                        	String region = r.getName().toUpperCase();
                        	String az = StringUtils.substring(region, 0, 3);
                    %>
                            <tr valign=top><td><%=az%></td>
                            <td style="text-align:right"><%=region%></td>
                            <td style="text-align:right"><%=r.get("total")%></td>
                            <td style="text-align:right"><%=r.get("active")%></td>
                            <td style="text-align:right"><%=r.get("faulty")%></td>
                            <td style="text-align:right"><%=r.get("notnormal")%></td>
                            <td style="text-align:right"><%=r.get("unprovisioned")%></td></tr>
                    <% 
                        }
                    }
                    %>
                    </tbody>
                    <tfoot>
                        <tr class="summary">
                        <td>Total</td><td></td>
                        <td style="text-align:right !important"><%=usageSummary.get("total")%></td>
                        <td style="text-align:right !important"><%=usageSummary.get("active")%></td>
                        <td style="text-align:right !important"><%=usageSummary.get("faulty")%></td>
                        <td style="text-align:right !important"><%=usageSummary.get("notnormal")%></td>
                        <td style="text-align:right !important"><%=usageSummary.get("unprovisioned")%></td></tr>
                    </tfoot></table>
                </td></tr>
            </tfoot>
        <% } %>
        </table><br/><br/>
        <%
        usage = entity.getChildren("VMUsage");
        if (usage != null) {
        %>
            <table id="vTable" class="tablesorter table table-condensed"><thead>
                <tr><th nowrap>OS Profile</th><th style="text-align:right">VMs</th>
                    <th style="text-align:right">Active</th>
                    <th style="text-align:right">Faulty</th>
                    <th nowrap style="text-align:right">Not Normal</th></tr></thead>
                <tbody>
                <% for (Entity e : usage) { %>
                    <tr valign=top><td nowrap><a href="/reparo/search/vms/*?filter=osprofile:%<%=e.getName()%>"><b><%=e.getName()%></b></a></td>
                    <td style="text-align:right"><%=e.get("total")%></td>
                    <td style="text-align:right"><%=e.get("active")%></td>
                    <td style="text-align:right"><%=e.get("faulty")%></td>
                    <td style="text-align:right"><%=e.get("notnormal")%></td>
                    <td width="50%">
                        <div class="progress">
                        <div class="bar bar-success" style="width:<%=e.get("activePercent")%>%"><%=e.get("activePercent")%>%</div>
                        <div class="bar bar-danger" style="width:<%=e.get("faultyPercent")%>%"><%=e.get("faultyPercent")%>%</div>
                        <div class="bar bar-warning" style="width:<%=e.get("notnormalPercent")%>%"><%=e.get("notnormalPercent")%>%</div>
                        </div>
                    </tr>
                <% } %>
                </tbody>
                <%
                Entity vmSummary = entity.getSingleChild("VMUsageSummary");
                if (vmSummary != null) {
                %>
                    <tfoot>
                    <tr class="summary">
                    <td>Total</td>
                    <td style="text-align:right !important"><%=vmSummary.get("total")%></td>
                    <td style="text-align:right !important"><%=vmSummary.get("active")%></td>
                    <td style="text-align:right !important"><%=vmSummary.get("faulty")%></td>
                    <td style="text-align:right !important"><%=vmSummary.get("notnormal")%></td>
                    <td width="50%">
                        <div class="progress">
                        <div class="bar bar-success" style="width:<%=vmSummary.get("activePercent")%>%"><%=vmSummary.get("activePercent")%>%</div>
                        <div class="bar bar-danger" style="width:<%=vmSummary.get("faultyPercent")%>%"><%=vmSummary.get("faultyPercent")%>%</div>
                        <div class="bar bar-warning" style="width:<%=vmSummary.get("notnormalPercent")%>%"><%=vmSummary.get("notnormalPercent")%>%</div>
                        </div>
                    </td></tr>
                    </tfoot>
                <% } %>
            </table>
        <% } %>
    <% } %>
    </div>
    </div>
    </div>
<% } %>
</div>
<script type="text/javascript">
    $("#sTable").tablesorter({sortList: [[0,0]]});
    $("#vTable").tablesorter({sortList: [[0,0]]});
</script>
<%@include file="../apifooter.jsp"%>
