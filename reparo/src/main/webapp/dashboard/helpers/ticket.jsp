<%@page import="com.ebay.cloud.reparo.config.PaasContext" %>
<%@page import="com.ebay.cloud.reparo.snow.SnowClient" %>
<%
if (pageContext.getAttribute("ticket") != null) {
    String ticket = (String)pageContext.getAttribute("ticket");
%>
   <a target="_blank" href="<%=(ticket.startsWith("SCTASK") ? (PaasContext.getProperty("snow.portal.uri") + ticket) : ( SnowClient.isSnowSCTicket(ticket) ? (PaasContext.getProperty("snow.transid.uri") + ticket) : (PaasContext.getProperty("jira.browse.uri") + "/browse/" + ticket)))%>"><i class="icon-tags"></i></a>
<%
}
%>
