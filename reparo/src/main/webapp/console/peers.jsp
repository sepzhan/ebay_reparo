<%@page import="java.net.URLEncoder" %>
<%@page import="java.util.ArrayList" %>
<%@page import="java.util.List" %>
<%@page import="org.apache.http.NameValuePair" %>
<%@page import="org.apache.http.client.entity.UrlEncodedFormEntity" %>
<%@page import="org.apache.http.message.BasicNameValuePair" %>
<%@page import="com.ebay.cloud.reparo.peers.PeersManager" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@page import="com.ebay.cloud.reparo.util.NetworkUtil" %>
<%@page import="com.ebay.cloud.reparo.util.NetworkUtil.OpType" %>
<%@page import="net.sf.json.JSONObject" %>
<%@page import="net.sf.json.JSONSerializer" %>
<%@include file="nav.jsp"%>
<div id="page">
<h2>Peer Services</h2>
<h5>Service ID: <%=StringUtils.defaultIfBlank(PaasContext.getServiceId(), "N/A") %></h5>
<%
List<String> peers = PeersManager.getInstance().getDeployedPeers();
String notify = request.getParameter("notify");
if (notify != null) {
    List<NameValuePair> listNameValuePairs = new ArrayList<NameValuePair>();
    NameValuePair nameValuePair = new BasicNameValuePair("message", notify);
    listNameValuePairs.add(nameValuePair);

    for (String peer : peers) { 
        String url = "http://" + peer + ":8080/reparo/status/notify";
        String result = NetworkUtil.perform(url,
            new UrlEncodedFormEntity(listNameValuePairs, "UTF-8"), OpType.POST, null, 
            (String)request.getAttribute(LoginUtil.AUTH_COOKIE_NAME), null, null,
            ServletUtils.getCookie(request, LoginUtil.AUTH_COOKIE_NAME),
            NetworkUtil.CHECK_TIMEOUT, true);
        out.write("Notification updated: " + url + "<br/>"); 
    }
    out.write("<br/><br/>");
}

List<String> deployedPeers = PeersManager.getInstance().getDeployedPeers();
List<String> activePeers = PeersManager.getInstance().getActivePeers();
Integer inactiveCount = deployedPeers.size() - activePeers.size();
%>

<table class="table table-condensed table-nonfluid">
	<tbody>
		<tr>
			<td style="text-align: center"><b>Peer Counts</b><br />
				<div class="btn btn-small">
					<h4><%=deployedPeers.size()%></h4>
				</div></td>

			<td style="text-align: center"><b>Active</b><br />
				<div class="btn btn-success btn-small">
					<h4><%=activePeers.size()%></h4>
				</div></td>

			<td style="text-align: center"><b>Inactive</b><br />
				<div class="btn btn-warning btn-small">
					<h4><%=inactiveCount%></h4>
				</div></td>
		</tr>
	</tbody>
</table>

<table border=0 cellpadding=2 cellspacing=2>
<tr><td><b>Peer</b></td><td><b>Health</b></td><td><b>Status</b></td></tr>
<% 
	
	for (String peer : peers) { %>
    <tr valign=top><td nowrap><a href="http://<%=peer%>:8080/"><%=peer%></a></td>
    <% 
    try {
        if (!activePeers.contains(peer)){
            out.write("<td>Instance Down</td>");
            continue;
        }
        String result = NetworkUtil.perform("http://" + peer + ":8080/reparo/admin/ValidateInternals",
            null, NetworkUtil.OpType.GET, null, null, null, null,null,
            NetworkUtil.CHECK_TIMEOUT, true);

        if (result != null) {
            JSONObject json = (JSONObject)JSONSerializer.toJSON(result);
            JSONObject r = json.getJSONObject("result");
            out.write("<td>" + r.getString("healthstatus") + "</td><td>");
            if (r.containsKey("environment")) { 
                out.write("Environment: " + r.getString("environment"));
                out.write(" &nbsp; &nbsp;");
            }
            if (r.containsKey("app")) { 
                out.write("App: " + r.getString("app"));
                out.write(" &nbsp; &nbsp;");
            }
            if (r.containsKey("buildid")) { 
                out.write("Build Id: " + r.getString("buildid"));
                out.write("<br/><hr/>");
            }
            out.write("System Status: " + r.getJSONObject("systemstatus"));
            out.write("<br/><hr/>");
            String hjson = r.getJSONObject("health").toString();
            if (hjson != null) {
                hjson = hjson.replaceAll(",",", ");
            }
            out.write("Health: ");
            out.write(hjson);
            out.write("<br/><br/></td>");
        } else {
            out.write("<td>No response from server</td>");
        }
    } catch (Exception e) {
        out.write("<td colspan=2>Failure retrieving status: " + e.getMessage() + "</td>");
    }
    %>
    </tr>
<% } %>
</table>
</div>
<%@include file="footer.jsp"%>
