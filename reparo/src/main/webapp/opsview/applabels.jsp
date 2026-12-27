<%@page import="java.util.Collections" %>
<%@page import="java.util.List" %>
<%@page import="java.util.Map" %>
<%@page import="java.util.TreeSet" %>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.helpers.ServiceHealth" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateConstants" %>
<%@page import="com.ebay.cloud.reparo.util.DateUtil" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@include file="../header.jsp"%>
<jsp:include page="navbar.jsp">
    <jsp:param name="header" value="applabels" />
</jsp:include>
<script type="text/javascript">//<![CDATA[
    $(window).on("load",
        function() {
            REPAROUTIL.trackApp(2062664,
                '<%=(String)request.getAttribute(LoginUtil.AUTH_COOKIE_NAME)%>');
        });
//]]>
</script>
<div class="resultdata">
<%
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ? null : it.getResult());
String filter = it != null ? it.getFilter() : null;
if (!StringUtils.isBlank(filter) && filter.startsWith("account-label:=")) {
    filter = filter.substring(15);
}
if (result == null) {
%>
    <b>No application monitoring data found/indexed.</b>
<% } else { 
    int healthy = result.countEntities(StateConstants.HEALTHY, "true");
    int warning = result.countEntities(StateConstants.WARNING, "true");
%>
    <table class="table table-condensed table-nonfluid"><tbody><tr valign=top>
        <td style="text-align:center"><b><%=(StringUtils.isBlank(filter) ? "Live Applications" : filter)%></b><br/><div class="btn btn-small" onclick="$.uiTableFilter($('#dTable'), '');"><h4><%=result.getTotalNum()%></h4></div></td>
        <td style="text-align:center"><b>Healthy</b><br/><div class="btn btn-small btn-success" onclick="$.uiTableFilter($('#dTable'), 'Healthy!', ['Health'], false, false);"><h4><%=healthy%></h4></div></td>
        <td style="text-align:center"><b>Warning</b><br/><div class="btn btn-small btn-warning" onclick="$.uiTableFilter($('#dTable'), 'Warning', ['Health'], false, false);"><h4><%=warning%></h4></div></td>
        <td style="text-align:center"><b>Unhealthy</b><br/><div class="btn btn-small btn-danger" onclick="$.uiTableFilter($('#dTable'), 'Unhealthy', ['Health'], false, false);"><h4><%=result.getTotalNum() - (healthy + warning)%></h4></div></td>
        <td><i class="icon-time"></i> <small>Last Check <%=DateUtil.format(result.getIndexTime())%></small></td>
    </tr></tbody></table>

    <% if (StringUtils.isBlank(filter)) { %>
        <br/><table border="0" cellpadding="4" cellspacing="4" width="100%">
    <%
        Map<String, Integer> fmap = result.getMap(StateConstants.ACCOUNT_LABEL, true, false);
        if (fmap != null) {
            TreeSet<String> sorted = new TreeSet(String.CASE_INSENSITIVE_ORDER);
            sorted.addAll(fmap.keySet());
            int num = 0;
            for (String key : sorted) {
                Integer count = fmap.get(key);
                if (num == 0) {
                    out.write("<tr valign=top>");
                }
                num++;
    %>
                <td width="33%">
                <div class="thumbnail style="margin:2px">
                <table border="0" cellpadding="0" cellspacing="0" width="100%">
                <tr><td nowrap width="70%"><b><a href='/reparo/opsview/appmon?page=/opsview/applabels.jsp&filter=account-label:=<%=("none".equals(key) ? "" : ServletUtils.urlEncode(key))%>'><%=key%></a></b></td>
                <td nowrap align="right"><b><%=count%> Services</b></td></tr>
                </table>
                </div>
                </td>
    <%
                if (num == 3) {
                    out.write("</tr>");
                    num = 0;
                }
            }
            if (num != 0) {
                while (num != 3) {
                    num++;
                    out.write("<td width=\"33%\"></td>");
                }
                out.write("</tr>");
            }
    %>
        </table>
    <%
        }
    } else {
%>
        <table id="dTable" class="tablesorter table table-bordered table-striped table-condensed">
        <thead><tr><th>App</th><th width="5%">Health</th><th nowrap width="5%">% Healthy</th>
        <th>ManagedBy</th><th>Arch</th><th width="5%">Instances</th>
        <th width="5%">Serving</th>
        <th width="5%">DownLive</th>
        <th width="5%">DownPrep</th>
        <th width="5%">OutOfService</th>
        <th width="5%">Maintenance</th></tr></thead>
        <tbody>
        <% 
        List<Entity> apps = result.getResult();
        Collections.sort(apps);
        for (Entity entity : apps) {
            String hstatus = entity.get(StateConstants.HEALTHSTATUS);
            String appsvcId = entity.get(StateConstants.APPSERVICE_ID);
            String hattr = entity.get("healthPercent");
            if (StringUtils.isBlank(hattr)) {
                hattr = "000";
            } else if (hattr.length() == 2) {
                hattr = "0" + hattr;
            } else if (hattr.length() == 1) {
                hattr = "00" + hattr;
            }

            String health = "<a href='/reparo/applicationServices/health/" +
                ServletUtils.urlEncode(appsvcId) + "'>";
            if ("true".equals(entity.get(StateConstants.WARNING)) ||
                (hstatus != null && hstatus.startsWith(ServiceHealth.DOWN_MULTIMANIFEST))) {
                hattr = "888" + hattr;
                health += "<span style='display:none'>Warning</span>";
                health += "<i class='icon-share'></i> <span style='color:#c09853;background:#fcf8e3'>";
            } else if ("true".equals(entity.get(StateConstants.HEALTHY))) {
                hattr = "999" + hattr;
                hstatus = "Healthy!";
                health += "<i class='icon-heart'></i> <span class='alert-success'>";
            } else {
                health += "<span style='display:none'>Unhealthy</span>";
                health += "<i class='icon-warning-sign'></i> <span class='alert-error'>";
            }
            health += hstatus + "</span></a>";
        %>
            <tr valign=top><td nowrap>
                <a href="/reparo/applicationServices/details/<%=ServletUtils.urlEncode(entity.get(StateConstants.APPSERVICE_ID))%>"><%=ServletUtils.formatString(entity.get(StateConstants.APPSERVICE), 24, true)%></a>
            </td>
            <td health="<%=hattr%>" nowrap><%=health%></td>
            <td style="text-align:right"><%=entity.get("healthPercent")%>%</td>
            <td><%=entity.get(StateConstants.MANAGEDBY)%></td>
            <td><%=entity.get(StateConstants.ARCHITECTURE)%></td>
            <td style="text-align:right"><a href="/reparo/serviceInstances/<%=ServletUtils.urlEncode(entity.get(StateConstants.APPSERVICE_ID))%>"><%=entity.get("size")%></a></td>
            <td style="text-align:right"><%=entity.get("ready")%></td>
            <td style="text-align:right"><%=entity.get("downLive")%></td>
            <td style="text-align:right"><%=entity.get("down")%></td>
            <td style="text-align:right"><%=entity.get("servicedown")%></td>
            <td style="text-align:right"><%=entity.get("maintenance")%></td>
            </tr>
        <% } %>
        </tbody>
        <tfoot>
            <tr class="summary">
            <td colspan=5>Live Summary</td>
            <td id="instcount" style="text-align:right !important"></td>
            <td id="readycount" style="text-align:right !important"></td>
            <td id="downlivecount" style="text-align:right !important"></td>
            <td id="downcount" style="text-align:right !important"></td>
            <td id="outcount" style="text-align:right !important"></td>
            <td id="maintcount" style="text-align:right !important"></td>
            </tr>
        </tfoot>
        </table>
        <script type="text/javascript">
        $("#instcount").html(REPAROUTIL.sumOfColumnsHref("dTable", 6, true));
        $("#readycount").html(REPAROUTIL.sumOfColumns("dTable", 7, true));
        $("#downlivecount").html(REPAROUTIL.sumOfColumns("dTable", 8, true));
        $("#downcount").html(REPAROUTIL.sumOfColumns("dTable", 9, true));
        $("#outcount").html(REPAROUTIL.sumOfColumns("dTable", 10, true));
        $("#maintcount").html(REPAROUTIL.sumOfColumns("dTable", 11, true));
        </script>
    <% } %>
<% } %>
</div>
<script type="text/javascript">
$(document).ready(function() {
    $.tablesorter.addParser({
        id: 'parseHealth',
        is: function(s) {
            return false;
        },
        format: function(s, table, cell, cellIndex) {
            return $(cell).attr('health');
        },
        type: 'text'
    });
    $("#dTable").tablesorter({headers: { 1: { sorter:'parseHealth' }}});
});
</script>
<%@include file="../apifooter.jsp"%>
