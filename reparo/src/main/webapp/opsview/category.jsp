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
<%
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null ? null : it.getResult()));
String filter = it != null ? it.getFilter() : null;
if (!StringUtils.isBlank(filter) && filter.startsWith("category:=")) {
    filter = filter.substring(10);
}
%>
<jsp:include page="navbar.jsp">
    <jsp:param name="header" value="<%=filter%>" />
</jsp:include>
<div class="resultdata">
<% if (result == null || result.getResult() == null) { %>
    <b>The operations console is not available.</b>
<% } else { %>
    <% if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISSU))) { %>
        <span style="float:right">
            <a onClick="$('body').addClass('loading');" href="/reparo/opsview/refresh"><i class="icon-refresh"></i>Refresh</a>
        </span>
    <% } %>
    <h4 style="display:inline"><%=filter%> Views</h4>
    <%
    Entity metadata = result.getMetadata();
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
    <% } %>
    <br/>
    <table class="table table-condensed">
    <% 
    List<Entity> views = result.getResult();
    Collections.sort(views);
    int num = 0;
    for (Entity e : views) {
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
    %>
    </table>
    <br style="clear:both"/>
<% } %>
</div>
<%@include file="../apifooter.jsp"%>
