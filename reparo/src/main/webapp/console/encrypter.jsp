<%@page import="java.io.*" %>
<%@page import="java.text.*" %>
<%@page import="java.util.*" %>
<%@page import="com.ebay.cloud.reparo.util.*" %>
<%@include file="nav.jsp"%>
<div id="page">
<h2>Encrypt/Decrypt Configuration Values</h2>
<br/>
    <form action="encrypter.jsp" method="POST">
    <input type="text" name="arg" class="input-xlarge"><br/>
    <input class="btn btn-primary" type="submit" value="Encrypt/Decrypt">
    </form>
    * Note: Any properties file entry set with the encrypted value from this
    tool are automatically decrypted on startup.  Passwords to secure systems
    should use this encrypting facility.
<br/><br/><hr>
<%
String arg = request.getParameter("arg");
if (arg != null && arg.startsWith("b1-")) {
    out.write("Decrypting: " + arg + "<br/><br/>");
    out.write("Decrypted value: " + StringEncrypter.strDecrypt(arg));
} else if (arg != null) {
    out.write("Encrypting: " + arg + "<br/><br/>");
    out.write("Encrypted value: " + StringEncrypter.strEncrypt(arg));
}
%>
</div>
<%@include file="footer.jsp"%>
