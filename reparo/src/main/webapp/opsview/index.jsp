<%@page import="java.util.*"%>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.config.PaasContext" %>
<%@page import="com.ebay.cloud.reparo.util.DateUtil" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.opsview.OpsviewUtil" %>
<%@page import="com.ebay.cloud.reparo.opsview.monitors.MonitorConstants" %>
<%@include file="../header.jsp"%>
<jsp:include page="navbar.jsp">
    <jsp:param name="header" value="opsview" />
</jsp:include>
<script type="text/javascript">//<![CDATA[
    $(window).on("load",
        function() {
            REPAROUTIL.trackApp(2062662,
                '<%=(String)request.getAttribute(LoginUtil.AUTH_COOKIE_NAME)%>');
        });
//]]>
</script>
<div class="resultdata">
<%
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null ? null : it.getResult()));
if (result == null || result.getResult() == null) {
%>
    <b>The operations console is not available.</b>
<% } else { %>
    <% if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISSU))) { %>
        <span style="float:right">
            <a onClick="$('body').addClass('loading');" href="/reparo/opsview/refresh"><i class="icon-refresh"></i>Refresh</a>
        </span>
    <% } %>
    <% 
        Entity metadata = result.getMetadata();
        List<Entity> views = result.getResult();
        Collections.sort(views);
        boolean link = false;
        boolean warn = false;
        boolean alert = false;
        int num = 0;

        out.write("<h4 style=\"display:inline\">Alerting Views</h4>");
        if (metadata != null && metadata.contains("Monitor Execution")) {
            out.write("<span style=\"margin-left: 30px\"><i class=\"icon-time\"></i>");
            out.write(" <small>Last Check ");
            out.write(StringUtils.defaultString(metadata.get("Monitor Execution")));
            out.write("</small></span>");
            StringBuilder buf = new StringBuilder();
            for (String key : metadata.getKeys()) {
                if ("Monitor Execution".equals(key)) {
                    continue;
                }
                buf.append("<small>").append(key).append(": ");
                buf.append(metadata.get(key)).append("</small><br/>");
            }
        %>
            <a href="#" id="metaPop" rel="popover" data-html="true" data-placement="bottom" data-style="primary" data-content="<%=buf.toString()%>" data-original-title="Metadata Details"><i class="icon-question-sign"></i></a>
        <%
        }
        out.write("<br/>");
        for (Entity e : views) {
            if (!OpsviewUtil.HEALTH.Outage.toString().equals(e.get(MonitorConstants.HEALTH_STATE)) &&
                !OpsviewUtil.HEALTH.Alert.toString().equals(e.get(MonitorConstants.HEALTH_STATE))) {
                continue;
            }
            if (!alert) {
                alert = true;
                out.write("<table class=\"table table-condensed\">");
            }
            num++;
            pageContext.setAttribute("view", e);
            out.write((num % 2 == 1) ? "<tr valign=top>" : "</td>");
            out.write("<td width=\"50%\">");
        %>
            <%@include file="helpers/viewheader.jsp"%>
        <%
            if (num % 2 == 0) {
                out.write("</td></tr>");
            }
        } 
        if (num % 2 == 1) { 
            out.write("</td><td width=\"50%\"></td></tr>");
        }
        if (alert) {
            out.write("</table>");
        } else {
            out.write("<b>No alerting views.</b>");
        }

        num = 0;
        for (Entity e : views) {
            if (!OpsviewUtil.HEALTH.Warning.toString().equals(e.get(MonitorConstants.HEALTH_STATE))) {
                continue;
            }
            if (!warn) {
                out.write("<h4>Warning Views</h4>");
                warn = true;
                out.write("<table class=\"table table-condensed\">");
            }
            num++;
            pageContext.setAttribute("view", e);
            out.write((num % 2 == 1) ? "<tr valign=top>" : "</td>");
            out.write("<td width=\"50%\">");
        %>
            <%@include file="helpers/viewheader.jsp"%>
        <%
            if (num % 2 == 0) {
                out.write("</td></tr>");
            }
        } 
        if (num % 2 == 1) { 
            out.write("</td><td width=\"50%\"></td></tr>");
        }
        if (warn) {
            out.write("</table>");
        }

        num = 0;
        for (Entity e : views) {
            if (OpsviewUtil.HEALTH.Outage.toString().equals(e.get(MonitorConstants.HEALTH_STATE)) ||
                OpsviewUtil.HEALTH.Alert.toString().equals(e.get(MonitorConstants.HEALTH_STATE)) ||
                OpsviewUtil.HEALTH.Warning.toString().equals(e.get(MonitorConstants.HEALTH_STATE)) ||
                !OpsviewUtil.HEALTH.Alert.toString().equals(e.get(MonitorConstants.LINK_STATE))) {
                continue;
            }

            if (!link) {
                out.write("<h4>Impacted Views</h4>");
                link = true;
                out.write("<table class=\"table table-condensed\">");
            }
            num++;
            pageContext.setAttribute("view", e);
            out.write((num % 2 == 1) ? "<tr valign=top>" : "</td>");
            out.write("<td width=\"50%\">");
        %>
            <%@include file="helpers/viewheader.jsp"%>
        <%
            if (num % 2 == 0) {
                out.write("</td></tr>");
            }
        } 
        if (num % 2 == 1) { 
            out.write("</td><td width=\"50%\"></td></tr>");
        }
        if (link) {
            out.write("</table>");
        }

        num = 0;
        out.write("<h4>Root Views</h4>");
        out.write("<div class='row-fluid'>");
        for (Entity e : views) {
            if (!"true".equals(e.get("root"))) {
                continue;
            }
            num++;
            if (num >= 6) {
                out.write("</div><div class='row-fluid'>");
                num = 0;
            }
            pageContext.setAttribute("view", e);
        %>
            <%@include file="helpers/viewthumb.jsp"%>
        <%
        } 
        out.write("</div>");
    %>
    <br style="clear:both"/>
<% } %>
</div>
<%@include file="../apifooter.jsp"%>
