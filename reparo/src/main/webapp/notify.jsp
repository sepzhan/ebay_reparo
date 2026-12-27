<%@page import="com.ebay.cloud.reparo.config.PaasContext" %>
<% if (PaasContext.getStatus(PaasContext.NOTIFY, null) != null) { %>
    <div id="NotifyDiv" class="alert alert-notify"><i class="icon-bullhorn"></i> <%=PaasContext.getStatus(PaasContext.NOTIFY, "")%></div>
<% } %>
