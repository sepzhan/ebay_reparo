<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateConstants" %>
<%
if (pageContext.getAttribute("entity") != null) {
    Entity instance = (Entity)pageContext.getAttribute("entity");
    String health = instance.get("health");
    String btn = "btn-success";
    String icon = "icon-thumbs-up";
    if ("DOWN".equals(health)) {
        btn = "btn-danger";
        icon = "icon-thumbs-down";
    } else if ("WARNING".equals(health)) {
        btn = "btn-warning";
        icon = "icon-hand-right";
    }
    %>
    <span style="display:none"><%=health%></span>
    <a href="#" id="healthPop<%=instance.get(StateConstants.FQDN)%>" rel="popover" data-content="<%=instance.get("healthMsg")%>" data-original-title="Instance Health">
    <button class="btn btn-mini <%=btn%> disabled"><i class="<%=icon%> icon-white"></i></button></a>
<% } %>
