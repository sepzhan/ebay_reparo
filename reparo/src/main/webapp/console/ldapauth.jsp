<%@page import="java.io.*" %>
<%@page import="java.text.*" %>
<%@page import="java.util.*" %>
<%@page import="com.ebay.cloud.reparo.config.PaasContext" %>
<%@page import="com.ebay.cloud.reparo.auth.Authenticate" %>
<%@page import="com.ebay.cloud.reparo.auth.EbayLdap" %>
<%@include file="nav.jsp"%>
<div id="page">
<h2>LDAP Authorization Test</h2>
<br/>
    <form action="ldapauth.jsp" method="POST">
    <input type="text" name="user" class="input-xlarge"> Username<br/>
    <input type="password" name="password" class="input-xlarge"> Password<br/>
    <input class="btn btn-primary" type="submit" value="Generate Basic Header">
    </form>
<br/><br/><hr>
<%
String user = request.getParameter("user");
String password = request.getParameter("password");
if (user != null && password != null) {
    out.write("Testing LDAP authentication against: " + 
        PaasContext.getProperty("auth.ldap.uri"));
    out.write("<br/><br/>");
    out.write("<i>Authentication:</i><blockquote>");
    if (Authenticate.authenticateByLDAP(user, password)) {
        out.write("<b>Succeeded</b><br/><br/>");
        out.write("<b>Groups...</b><br/>");
        List<String> groups = EbayLdap.getGroups(user);
        if (groups == null || groups.size() == 0) {
            out.write("<b>NO GROUPS</b><br/>");
        } else {
            out.write(StringUtils.join(groups, "<br/>"));
        }
    } else {
        out.write("<b>FAILED</b>");
    }
    out.write("</blockquote>");
}
%>
</div>
<%@include file="footer.jsp"%>
