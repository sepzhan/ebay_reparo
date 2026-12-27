<%@page import="java.util.*"%>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.config.PaasContext" %>
<%@page import="com.ebay.cloud.reparo.util.DateUtil" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.opsview.OpsviewUtil" %>
<%@page import="com.ebay.cloud.reparo.opsview.monitors.MonitorConstants" %>
<%@include file="../../header.jsp"%>
<jsp:include page="../navbar.jsp">
    <jsp:param name="header" value="phantom" />
</jsp:include>
<div class="resultdata">
<%
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null ? null : it.getResult()));
if (result == null || result.getResult() == null) {
%>
    <b>The C3 Phantom service is not available.</b>
<% } else { %>
    <% 
        Entity metadata = result.getMetadata();
        List<Entity> azs = result.getResult();
        Collections.sort(azs);
        int num = 0;

        out.write("<h3 style='display:inline'>C3 Capacity Status</h3>");
        if (metadata != null && metadata.contains("last_updated")) {
            out.write("<span style=\"float:right\"><i class=\"icon-time\"></i>");
            out.write(" <small>Last Updated ");
            out.write(metadata.get("last_updated"));
            out.write("</small></span>");
        }
        out.write("<br/>");
        out.write("<table class=\"table table-condensed\">");
        for (Entity e : azs) {
            num++;
            if(StringUtils.isBlank(e.get("total_disabled_hypervisors")) || ("0".equals(e.get("total_disabled_hypervisors")))){
            	e.set("total_disabled_hypervisors","N/A");
            }
            if(StringUtils.isBlank(e.get("total_hypervisors")) || ("0".equals(e.get("total_hypervisors")))){
            	e.set("total_hypervisors","N/A");
            }
            pageContext.setAttribute("az", e);
            out.write((num % 2 == 1) ? "<tr valign=top>" : "</td>");
            out.write("<td width=\"50%\">");
        %>
            <%@include file="helpers/azheader.jsp"%>
        <%
            if (num % 2 == 0) {
                out.write("</td></tr>");
            }
        } 
        if (num % 2 == 1) { 
            out.write("</td><td width=\"50%\"></td></tr>");
        }
        out.write("</table>");
    %>
    <br style="clear:both"/>
<% } %>
</div>
<%@include file="../../apifooter.jsp"%>
