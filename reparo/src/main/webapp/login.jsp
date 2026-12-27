<%@page import="com.ebay.cloud.reparo.config.PaasContext" %>
<%@page import="com.ebay.cloud.reparo.auth.LoginUtil" %>
<%@page import="org.apache.commons.lang.StringEscapeUtils" %>
<%@include file="header.jsp"%>
<style type="text/css">
.login #container { background: white; border: 1px solid #ccc; width: 28em; min-width: 300px; margin-left: auto; margin-right: auto; margin-top: 40px; }
.login #content-main { width: 100%; }
.login form { margin-top: 1em; }
.login .form-row { padding: 4px 0; float: left; width: 100%; }
.login .form-row label { float: left; width: 9em; padding-right: 0.5em; line-height: 2em; text-align: right; font-size: 1em; color: #333; }
.login .form-row #id_username, .login .form-row #id_password { width: 14em; }
.login span.help { font-size: 10px; display: block; }
.login .submit-row { clear: both; padding: 0 0 0 9.4em; }
</style>
<%
String pg = request.getParameter("page");
String error = request.getParameter("error");
%>
<div class="container-fluid" style="padding-top:60px">
    <% if (error != null) { %>
        <div id="ErrDiv" class="alert alert-error"><i class="icon-exclamation-sign"></i> <%=StringEscapeUtils.escapeHtml(error)%></div>
    <% } %>
    <div class="login">
    <h3>Cloud Dashboard Login (use your eBay corp login)</h3>
    <form action="/sitesso/login" method="POST">
    <% if (pg != null && pg.startsWith("/")) { %>
    <input type="hidden" name="page" value="<%=pg%>">
    <% } %>
    <label for="id_username">eBay Corp Login</label>
    <input type="text" class="span4" id="uname" name="<%=LoginUtil.USER_NAME%>"/>
    <label for="id_password">Password</label>
    <input type="password" class="span4" name="<%=LoginUtil.PASSWORD%>"/>
    <br/>
    <input class="btn btn-large btn-primary" type="submit" value="Login" />
    </div>
    </form>
    <script type="text/javascript">
    document.getElementById('uname').focus()
    </script>
    <%@include file="footer.jsp"%>
</div>
</body>
</html>
