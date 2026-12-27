<%@page import="java.io.*" %>
<%@page import="java.text.*" %>
<%@page import="java.util.*" %>
<%@page import="com.ebay.cloud.reparo.config.PaasContext" %>
<%@page import="org.apache.commons.codec.binary.Base64" %>
<%@include file="nav.jsp"%>
<div id="page">
<h2>Authorization Basic Header Generator</h2>
<br/>
    <form action="basicauth.jsp" method="POST">
    <input type="text" name="user" class="input-xlarge"> Username<br/>
    <input type="password" name="password" class="input-xlarge"> Password<br/>
    <input class="btn btn-primary" type="submit" value="Generate Basic Header">
    </form>
<br/><br/><hr>
<%
String user = request.getParameter("user");
String password = request.getParameter("password");
if (user != null && password != null) {
    String auth = new String(Base64.encodeBase64((user + ":" + password).getBytes()));
    out.write("Authorization Basic Header: " + auth);
    out.write("<br/><br/>");
    out.write("<i>Example reparo usage:</i><blockquote>");
    out.write("curl -k -X POST -H \"Authorization:Basic " + auth);
    out.write("\" -d \"output=json\" ");
    out.write(PaasContext.getProperty("reparo.uri"));
    out.write("/reparo/remediate/maintenance/PHX%3APHX02%3A01%3A01%3A07/ASSET00259243?output=json");
    out.write("</blockquote>");
}
%>
</div>
<%@include file="footer.jsp"%>
