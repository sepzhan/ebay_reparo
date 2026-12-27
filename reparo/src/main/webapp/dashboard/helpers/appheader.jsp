<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.config.PaasContext" %>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%
if (pageContext.getAttribute("app") != null) {
    Entity happ = (Entity)pageContext.getAttribute("app");
    String hlabel = (String)pageContext.getAttribute("label");
    Entity appHeaderHealth = (Entity)pageContext.getAttribute("health");
    if (appHeaderHealth != null) {
        pageContext.setAttribute("health", appHeaderHealth);
    }
    pageContext.setAttribute("appid", hlabel);
%>
    <div class="span11 thumbnail" style="margin:4px">
        <h4 style="display:inline"><%=hlabel%></h4>
        <span style="float:right">
        <script type="text/javascript">
        document.write(writeFeedBox("<%=hlabel%>", false));
        document.write(writeSaveBox("app:<%=hlabel%>"));
        </script>
        </span>
        <%@include file="appcog.jsp"%>
        <% if ("true".equals(happ.get("coderolling"))) { %>
            <span class="label label-info">Code Rolling</span>
        <% } %>
    </div>
<% } %>
