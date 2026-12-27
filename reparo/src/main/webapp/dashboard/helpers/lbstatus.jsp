<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%
if (pageContext.getAttribute("entity") != null) {
    Entity instance = (Entity)pageContext.getAttribute("entity");
    if (!StringUtils.isBlank(instance.get("lbstatus")) && !"null".equalsIgnoreCase(instance.get("lbstatus"))) { 
        String lval = "";
        String[] lbms = instance.get("lbstatus").split(",");
        for (int i = 0; i < lbms.length; i++) {
            String[] parts = lbms[i].split("=");
            if (parts.length != 2) {
                continue;
            }
            String[] subparts = parts[0].split(":");
            if (subparts.length != 2) {
                continue;
            }
            if ("up".equals(parts[1])) {
                lval += " <span class='label label-success'>serving " + subparts[1] + "</span>";
            } else if ("down".equals(parts[1])) {
                lval += " <span class='label label-important'>app-down " + subparts[1] + "</span>";
            } else {
                lval += " <span class='label label-warning'>" + parts[1] + " " + subparts[1] + "</span>";
            }
        }
%>
        <%=lval%>
<%
    } else {
%>
        n/a       
<%
    }
}
%>
