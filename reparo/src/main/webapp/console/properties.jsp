<%@page import="java.util.*" %>
<%@page import="java.text.*" %>
<%@include file="nav.jsp"%>
<div id="page">
<span style="float:right">
<% if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISSU))) { %>
    <a href="encrypter.jsp">encrypter</a><br/>
<% } %>
<a href="basicauth.jsp">basicauth</a><br/>

<% if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISSU))) { %>
    <a href="keystoneauth.jsp">keystone auth token</a><br/>
<% } %>

</span>
<h2>Configuration Properties</h2>
<br/>
<table border=0 cellspacing=2 cellpadding=2>
<tr><td nowrap><b>Property</b></td><td><b>Value</b></td></tr>
<tr><td colspan=2><hr></td></tr>
<%  TreeMap<String,String> map = new TreeMap<String,String>(PaasContext.getProperties());
    for (Map.Entry<String,String> entry: map.entrySet()) {
        String name = entry.getKey();
        String value = entry.getValue();
        if (!name.endsWith(".password") && !name.endsWith(".jdbcpw") && !name.endsWith(".userpass") && !name.endsWith(".passpharse")) {
            out.write("<tr valign=top><td nowrap><b>");
            out.write(name);
            out.write("</td><td>");
            out.write(value);
            out.write("</td></tr>");
        }
    }
%>
</table>
</div>
<%@include file="footer.jsp"%>
