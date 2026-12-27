<%
if (pageContext.getAttribute("diagnostic") != null) {
    String status = (String)pageContext.getAttribute("diagnostic");

    String btn = "btn-success";
    String icon = "icon-thumbs-up";
    if ("false".equals(status) || "DOWN".equals(status)) {
        btn = "btn-danger";
        icon = "icon-thumbs-down";
    } else if ("WARNING".equals(status)) {
        btn = "btn-warning";
        icon = "icon-hand-right";
    }
    %>
    <button class="btn btn-mini <%=btn%> disabled">
    <i class="<%=icon%> icon-white"></i></button>
<% } %>
