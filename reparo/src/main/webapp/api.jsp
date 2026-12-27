<%@page import="com.ebay.cloud.reparo.api.data.PaasResponse" %>
<%@page import="com.ebay.cloud.reparo.api.data.PaasStatus" %>
<%@page import="org.apache.commons.codec.binary.Base64" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@page import="com.ebay.cloud.reparo.config.PaasContext" %>
<% 
String apiurl = "/reparo/wadl";
PaasStatus ps = null;
PaasResponse pr = (PaasResponse)pageContext.findAttribute("it");
if (pr != null) {
    ps = pr.getStatus();
    if (pr.getAction() != null) {
        apiurl += "#" + pr.getAction();
    }
}
boolean debug = false;
Cookie[] cookies = request.getCookies();
if (cookies != null) {
    for (Cookie cookie : cookies) {
        if ("REPAROState".equals(cookie.getName())) {
            String reparo = new String(Base64.decodeBase64(cookie.getValue().getBytes()));
            if (reparo.indexOf("debug:true") >= 0) {
                debug = true;
            }
        }
    }
}

Entity metadata = null;
try {
	EntityResponse er = (EntityResponse)pageContext.findAttribute("it");
	EntityResult eresult = (er == null ? null : (er.getResult() == null || er.getResult().getResult() == null || er.getResult().getTotalNum() == 0) ?  null : er.getResult());
	if (er != null && er.getResult() != null) {
		metadata = eresult.getMetadata();
	} 
}catch (Exception e) {
	//ignore
}

if (pr != null) {
%>
    <div id="DEBUG" style="margin-top:40px;font-size:12px;display:table;width:100%">
    <% 
    if (ps != null) {
    %>
        <span style="font-size:12px;float:right">Execution Msec: <%=ps.getExecutionMsec()%></span>
    <%
    }
    if (pr.supportsCSV() && pr.getUri() != null) { 
        String rurl = pr.getUri();
        rurl += ((rurl.indexOf('?') > 0) ? "&" : "?") + "output=csv";
    %>
        <div><a target=_blank href="<%=rurl%>">CSV Output</a></div>
    <% } %>
    <div><input type="checkbox" style="vertical-align:top" <% if (debug) {out.write("CHECKED"); }%> id="pagedebug" onchange="setDebug(this.checked)"/> Debug</div>
        <div id="DebugPanelDiv" style="margin-top:10px;font-size:12px;<%=(debug ? "display:visible" : "display:none")%>">
        <table border=0 cellpadding=2 cellspacing=2>
        <tr valign=top><td><b>Action</b></td><td><%=pr.getAction()%></td></tr>
        <tr valign=top><td><b>API</b></td><td><a href="<%=apiurl%>"><%=apiurl%><a/></td></tr>
        <tr valign=top><td><b>User</b></td><td><%=pr.getUser()%></td></tr>
        <tr valign=top><td><b>Host</b></td><td><%=pr.getHost()%></td></tr>
        <% if (ps != null) { %>
            <tr valign=top><td><b>Execution</b></td><td><%=ps.getExecutionMsec()%> msec.</td></tr>
            <tr valign=top><td><b>Status</b></td><td><%=ps.getStatus()%></td></tr>
            <tr valign=top><td><b>Message</b></td><td><%=ps.getMessage()%></td></tr>
            <% if (ps.getExceptionStack() != null) { %>
                <tr valign=top><td><b>Stack</b></td><td><%=ps.getExceptionStack()%></td></tr>
            <% } %>
        <% } %>
        <% if (metadata != null && metadata.contains("CMS-Query")) { %>
        	<tr valign=top><td><b>Query</b></td><td><a target=_blank href="<%=PaasContext.getProperty("cms.uri")%>/repositories/<%=PaasContext.getProperty("cms.repo")%>/branches/<%=PaasContext.getProperty("cms.branch")%>/query/<%=ServletUtils.urlEncode(metadata.get("CMS-Query"))%>"><%=metadata.get("CMS-Query")%></a></td></tr>
        <% } %>
        </table>
        </div>
    </div>
<% } %>
