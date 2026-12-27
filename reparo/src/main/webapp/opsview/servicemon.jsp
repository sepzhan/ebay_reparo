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
<jsp:include page="navbar.jsp">
    <jsp:param name="header" value="servicemon" />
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
    <b>No application monitoring data found/indexed.</b>
<% } else { 
%>
    <span style="float:right"><i class="icon-time"></i> <small>Last Check <%=DateUtil.format(result.getIndexTime())%></small></span>
    <table class="table table-condensed table-nonfluid"><tbody><tr valign=top>
        <td style="text-align:center"><b>Unhealthy Applications</b><br/><div class="btn btn-small"><h4><%=result.getTotalNum()%></h4></div></td>
    </tr></tbody></table>

    <table border="0" cellpadding="4" cellspacing="4" width="100%">
    <% 
    int num = 0;
    List<Entity> downlist = result.getResult();
    Collections.sort(downlist,
        new Comparator<Entity>() {
            public int compare(Entity c1, Entity c2) {
                return Integer.parseInt(c2.get("downPercent")) - Integer.parseInt(c1.get("downPercent"));
        }});
    for (Entity entity : downlist) {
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
        String arch = ServletUtils.formatString(entity.get(StateConstants.ARCHITECTURE),
            8, false);
    %>
        <td width="33%">
        <div class="thumbnail <%=background%>" style="margin:2px">
        <table border="0" cellpadding="0" cellspacing="0" width="100%">
        <tr><td nowrap width="55%"><b><%=app%></b>
            <span style="float:right"><small><%=arch%></small></span></td>
        <td nowrap align="right" width="20%"><b><%=entity.get("downLive")%></b> 
            <%=(coderoll ? " <small>CR</small>" : "&#x25BC;")%>
        </td>
        <td align="right" width="10%"><small><%=entity.get("downPercent")%>%</small></td>
        <td nowrap align="right" width="15%"><small><%=entity.get("ready")%> &#x25B2;</td>
        </tr>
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
            window.location.href = "/reparo/opsview/appmon?page=/opsview/servicemon.jsp&filter=downLive:!0";
        }, 120000);
    //]]>
    </script>
<% } %>
</div>
<%@include file="../apifooter.jsp"%>
