<%@page import="java.util.Collections" %>
<%@page import="java.util.Comparator" %>
<%@page import="java.util.List" %>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.helpers.ServiceHealth" %>
<%@page import="com.ebay.cloud.reparo.cache.CacheManager" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServer" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateConstants" %>
<%@page import="com.ebay.cloud.reparo.util.DateUtil" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@include file="../header.jsp"%>
<%
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null ? null : it.getResult()));
String filter = it != null ? it.getFilter() : null;
if (!StringUtils.isBlank(filter) && filter.startsWith("managedby:=")) {
    filter = filter.substring(11);
}
%>
<jsp:include page="navbar.jsp">
    <jsp:param name="header" value="<%=filter%>" />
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
<% if (result == null) { %>
    <b>No application monitoring data found/indexed.</b>
<% } else { 
    int healthy = result.countEntities(StateConstants.HEALTHY, "true");
    int warning = result.countEntities(StateConstants.WARNING, "true");
%>
    <table class="table table-condensed table-nonfluid"><tbody><tr valign=top>
        <td style="text-align:center"><b><%=filter%> Applications</b><br/><div class="btn btn-small" onclick="$.uiTableFilter($('#dTable'), '');"><h4><%=result.getTotalNum()%></h4></div></td>
        <td style="text-align:center"><b>Healthy</b><br/><div class="btn btn-small btn-success" onclick="$.uiTableFilter($('#dTable'), 'Healthy!', ['Health'], false, false);"><h4><%=healthy%></h4></div></td>
        <td style="text-align:center"><b>Warning</b><br/><div class="btn btn-small btn-warning" onclick="$.uiTableFilter($('#dTable'), 'Warning', ['Health'], false, false);"><h4><%=warning%></h4></div></td>
        <td style="text-align:center"><b>Unhealthy</b><br/><div class="btn btn-small btn-danger" onclick="$.uiTableFilter($('#dTable'), 'Unhealthy', ['Health'], false, false);"><h4><%=result.getTotalNum() - (healthy + warning)%></h4></div></td>
        <td><i class="icon-time"></i> <small>Last Check <%=DateUtil.format(result.getIndexTime())%></small></td>
    </tr></tbody></table>

    <table border="0" cellpadding="4" cellspacing="4" width="100%">
    <% 
    int num = 0;
    List<Entity> list = result.getResult();
    Collections.sort(list,
        new Comparator<Entity>() {
            public int compare(Entity c1, Entity c2) {
                return Integer.parseInt(c2.get("downPercent")) - Integer.parseInt(c1.get("downPercent"));
        }});
    for (Entity entity : list) {
        if (num == 0) {
            out.write("<tr valign=top>");
        }
        num++;
        String hstatus = entity.get(StateConstants.HEALTHSTATUS);
        String label = entity.get(StateConstants.APPSERVICE);
        String appsvcId = entity.get(StateConstants.APPSERVICE_ID);
        String app = "<a style='color:#000000' href='/reparo/applicationServices/health/" +
            ServletUtils.urlEncode(appsvcId) + "'>" + 
            ServletUtils.formatString(label, 20, true) + "</a>";
        int downPercent = Integer.parseInt(entity.get("downPercent"));
        String background;
        boolean coderoll = CacheManager.getInstance().isRollingCode(label);
        if (coderoll) {
            background = "opsview-coderoll";
        } else if (downPercent > 33) {
            background = "opsview-alert";
        } else if (downPercent > 9) {
            background = "opsview-warning";
        } else {
            background = "opsview-info";
        }
    %>
        <td width="33%">
        <div class="thumbnail <%=background%>" style="margin:2px">
        <table border="0" cellpadding="0" cellspacing="0" width="100%">
        <tr><td nowrap width="50%"><b><%=app%></b></td>
        <td nowrap align="right" width="20%"><b><%=entity.get("downLive")%></b> 
            <%=(coderoll ? " <small>CR</small>" : "&#x25BC;")%>
        </td>
        <td align="right" width="10%"><small><%=entity.get("downPercent")%>%</small></td>
        <td nowrap align="right" width="20%"><small><%=entity.get("ready")%> &#x25B2;</td>
        </tr>
        <tr><td colspan=4><small>
            Pool: <%=entity.get("size")%> &nbsp;
            Down/Prep: <%=entity.get("down")%> &nbsp;
            OutOfService: <%=entity.get("servicedown")%> &nbsp;
            Maintenance: <%=entity.get("maintenance")%>
        </small></td></tr>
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
    <br/>
    <table class="table table-condensed">
    <tr valign=top>
        <td class="opsview-alert">&gt; 33% pool unhealthy</td>
        <td class="opsview-warning">&gt; 9% pool unhealthy</td>
        <td class="opsview-info">&lt; 10% pool unhealthy</td>
        <td class="opsview-coderoll">Code roll in progress</td>
    </tr></table>
    <script type="text/javascript">//<![CDATA[
        var timer = setInterval(function() {
            clearInterval(timer);
            window.location.href = "/reparo/opsview/appmon?page=/opsview/viewmon.jsp&filter=managedby:=<%=filter%>";
        }, 120000);
    //]]>
    </script>
<% } %>
</div>
<%@include file="../apifooter.jsp"%>
