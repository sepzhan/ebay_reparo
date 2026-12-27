<%@page import="java.io.*" %>
<%@page import="java.text.*" %>
<%@page import="java.util.*" %>
<%@page import="com.ebay.cloud.reparo.auth.Authenticate" %>
<%@include file="nav.jsp"%>
<div id="page">
<h2>KeyStone Auth</h2>
<br/>
    <form action="keystoneauth.jsp" method="POST">
    2FA Pin <input type="text" name="arg" class="input-xlarge"><br/>
    <input class="btn btn-primary" type="submit" value="Generate Token">
    </form>
   
<br/><br/><hr>
<%
String arg = request.getParameter("arg");
String uname = (String)request.getAttribute(LoginUtil.AUTH_COOKIE_NAME);
if (arg != null) {
    out.write("Token: " + Authenticate.authenticateByKeystone(null,uname, arg, false,false));
}
%>
</div>
<%@include file="footer.jsp"%>
