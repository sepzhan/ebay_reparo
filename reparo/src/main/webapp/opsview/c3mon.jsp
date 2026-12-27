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
    <jsp:param name="header" value="c3mon" />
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
if (result == null) {
%>
    <b>No C3 application monitoring data found/indexed.</b>
<% } else { 
    int healthy = result.countEntities(StateConstants.HEALTHY, "true");
    int warning = result.countEntities(StateConstants.WARNING, "true");
%>
    <table class="table table-condensed table-nonfluid"><tbody><tr valign=top>
        <td style="text-align:center"><b>Apps using C3</b><br/><div class="btn btn-small" onclick="$.uiTableFilter($('#dTable'), '');"><h4><%=result.getTotalNum()%></h4></div></td>
<%
        Map<String, Integer> managedmap = result.getMap(StateConstants.MANAGEDBY, false, false);
        if (managedmap != null) {
            TreeSet<String> sorted = new TreeSet(managedmap.keySet());
            for (String key : sorted) {
                Integer count = managedmap.get(key);
%>
                <td style="text-align:center"><small><b><%=key%></b></small><br/><div class="btn btn-small" onclick="$.uiTableFilter($('#dTable'), '<%=key%>', ['ManagedBy']);"><h4><%=count%></h4></div></td>
<%
            }
        }
%>
        <td><i class="icon-time"></i> <small>Last Check <%=DateUtil.format(result.getIndexTime())%></small></td>
    </tr></tbody></table>

    <table id="dTable" class="tablesorter table table-bordered table-striped table-condensed">
    <thead><tr><th>App</th>
    <th width="5%">C3 Health</th>
    <th width="5%">Pool Health</th>
    <th>ManagedBy</th><th>Instances</th>
    <th width="5%">C3 Instances</th>
    <th width="5%">C3 Serving</th>
    <th width="5%">C3 Down</th>
    <th width="5%">C3 OutOfService</th>
    <th width="5%">C3 Maint</th></tr></thead>
    <tbody>
    <% 
    List<Entity> apps = result.getResult();
    Collections.sort(apps);
    for (Entity entity : apps) {
        String hstatus = entity.get(StateConstants.HEALTHSTATUS);
        String appsvcId = entity.get(StateConstants.APPSERVICE_ID);

        String hattrC3 = entity.get("healthPercentC3");
        if (StringUtils.isBlank(hattrC3)) {
            hattrC3 = "000";
        } else if (hattrC3.length() == 2) {
            hattrC3 = "0" + hattrC3;
        } else if (hattrC3.length() == 1) {
            hattrC3 = "00" + hattrC3;
        }

        String healthC3 = "<a href='/reparo/applicationServices/health/" +
            ServletUtils.urlEncode(appsvcId) + "'>";
        try {
            int hc3 = Integer.parseInt(entity.get("healthPercentC3"));
            if (hc3 < 66) {
                healthC3 += "<span style='display:none'>Unhealthy</span>";
                healthC3 += "<i class='icon-warning-sign'></i> <span class='alert-error'>" + hc3 + "% Healthy</span></a>";
            } else if (hc3 < 66) {
                hattrC3 = "888" + hattrC3;
                healthC3 += "<span style='display:none'>Warning</span>";
                healthC3 += "<i class='icon-share'></i> <span style='color:#c09853;background:#fcf8e3'>" + hc3 + "% Healthy</span></a>";
            } else {
                hattrC3 = "999" + hattrC3;
                healthC3 += "<i class='icon-heart'></i> <span class='alert-success'>" + hc3 + "% Healthy</span></a>";
            }
        } catch (Exception e) {
        }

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
        <td health="<%=hattrC3%>" nowrap><%=healthC3%></td>
        <td nowrap><%=health%></td>
        <td><%=entity.get(StateConstants.MANAGEDBY)%></td>
        <td style="text-align:right"><%=entity.get(StateConstants.SIZE)%></td>
        <td style="text-align:right"><a href="/reparo/serviceInstances/<%=ServletUtils.urlEncode(entity.get(StateConstants.APPSERVICE_ID))%>"><%=entity.get("sizeC3")%></a></td>
        <td style="text-align:right"><%=entity.get("readyC3")%></td>
        <td style="text-align:right"><%=entity.get("downC3")%></td>
        <td style="text-align:right"><%=entity.get("servicedownC3")%></td>
        <td style="text-align:right"><%=entity.get("maintenanceC3")%></td>
        </tr>
    <% } %>
    </tbody>
    <tfoot>
        <tr class="summary">
          <td colspan=3>Live Summary</td>
          <td colspan=2 id="serving" style="text-align:right !important"></td>
          <td id="c3count" style="text-align:right !important"></td>
          <td id="readycount" style="text-align:right !important"></td>
          <td id="downcount" style="text-align:right !important"></td>
          <td id="outcount" style="text-align:right !important"></td>
          <td id="maintcount" style="text-align:right !important"></td>
          </tr>
    </tfoot>
    </table>
    <script type="text/javascript">
    $("#serving").html(parseInt((REPAROUTIL.sumOfColumnsHref("dTable", 7, true) / REPAROUTIL.sumOfColumnsHref("dTable", 6, true)) * 100) + "% serving traffic");
    $("#c3count").html(REPAROUTIL.sumOfColumnsHref("dTable", 6, true));
    $("#readycount").html(REPAROUTIL.sumOfColumns("dTable", 7, true));
    $("#downcount").html(REPAROUTIL.sumOfColumns("dTable", 8, true));
    $("#outcount").html(REPAROUTIL.sumOfColumns("dTable", 9, true));
    $("#maintcount").html(REPAROUTIL.sumOfColumns("dTable", 10, true));
    </script>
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
    $("#dTable").tablesorter({headers: { 1: { sorter:'parseHealth' }}, sortList: [[1,0]]});
});
</script>
<%@include file="../apifooter.jsp"%>
