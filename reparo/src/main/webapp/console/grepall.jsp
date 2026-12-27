<%@page import="java.util.ArrayList" %>
<%@page import="java.util.List" %>
<%@page import="java.net.URL" %>
<%@page import="java.net.URLEncoder" %>
<%@page import="com.ebay.cloud.reparo.peers.PeersManager" %>
<%@page import="com.ebay.cloud.reparo.util.NetworkUtil" %>
<%@page import="com.ebay.cloud.reparo.util.NetworkUtil.OpType" %>
<%@page import="net.sf.json.JSONObject" %>
<%@page import="net.sf.json.JSONSerializer" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@page import="com.ebay.cloud.reparo.auth.LoginUtil" %>
<%@page import="com.ebay.cloud.reparo.auth.AuthManager" %>
<%@include file="nav.jsp"%>
<div id="page">
<h2>Grep Logs of all Peer Services</h2>
    <form action="grepall.jsp" method="POST">
    <div class="input-prepend">
    <span class="add-on"><i class="icon-search"></i></span>
    <input id="Search" type="text" class="input-xxlarge" style="margin-bottom:0" name="arg" value=""/>
    <select id="selectordays" class="selector" style="position: relative; margin-left: 5px" name="selectordays">
		<option value="7">in all logs</option>
		<option value="5">recent 5 days</option>
		<option value="3">recent 3 days</option>
		<option value="2" selected="selected">recent 2 days</option>
		<option value="1">today</option>
	</select>
    </div>
    </form>
<%
String arg = request.getParameter("arg");
String days = request.getParameter("selectordays");
PeersManager peers = PeersManager.getInstance();
//add auth
String authCookie=ServletUtils.getCookie(request, LoginUtil.AUTH_COOKIE_NAME);
String authToken=AuthManager.getInstance().getAuthToken();
if (!StringUtils.isBlank(arg) && peers.getActivePeers() != null) {
    out.write("Grep: <b>" + arg + "</b><br/>");

    for (String peer : peers.getActivePeers()) {
        out.write("<br/><b>" + peer + "</b><pre>");
        try {
            out.write(NetworkUtil.web(new URL("http://" + peer + ":8080/reparo/search/grep/" + URLEncoder.encode(arg, "UTF-8") + "?days=" + days), null, OpType.GET, null, null, null, authToken, authCookie, 20000,false));
            out.write("</pre>");
        } catch (Exception e) {
            out.write("Failure grepping status: " + e.getMessage());
        }
        out.write("</pre>");
    }
    %>
    <script  type="text/javascript">
	    try {
			$('#selectordays').val('<%=days%>');
		} catch(e) {
			console.log(e.message);
		}
	</script>
<% }
%>
</div>
<%@include file="footer.jsp"%>
