<%@page import="java.net.InetSocketAddress" %>
<%@page import="com.ebay.cloud.reparo.cache.CacheManager" %>
<%@page import="com.ebay.cloud.reparo.config.PaasContext" %>
<%@page import="com.ebay.cloud.reparo.util.NetworkUtil" %>
<%@include file="nav.jsp"%>
<div id="page">
<h2>Connectivity to Dependent Services</h2>
<table border="0" cellpadding="2" cellspacing="2">
<%
CacheManager cache = CacheManager.getInstance();
String iaasUri = PaasContext.getProperty("iaas.uri");
String odbUri = PaasContext.getProperty("odb.uri");
String cmsUri = PaasContext.getProperty("cms.uri");
StringBuilder fault = new StringBuilder();
%>
<tr valign=top><td><b>CMS</b><br/>
    <%=cmsUri%>
    </td>
<%
    if (!NetworkUtil.portActive(cmsUri, fault, NetworkUtil.CONNECT_TIMEOUT)) {
        out.write("<td class='alert-error'>Down<br/>");
        out.write(fault.toString());
        PaasContext.setStatus("cms.connectivity", "DOWN: " + fault.toString());
    } else {
        out.write("<td class='alert-success'>Up<br/>");
        PaasContext.setStatus("cms.connectivity", "OK");
    }
%>
    </td></tr>
<tr valign=top><td><b>IAAS</b><br/>
    <%=iaasUri%>
    </td>
<%
    fault = new StringBuilder();
    if (!NetworkUtil.portActive(iaasUri, fault, NetworkUtil.CONNECT_TIMEOUT)) {
        out.write("<td class='alert-error'>Down<br/>");
        out.write(fault.toString());
        PaasContext.setStatus("iaas.connectivity", "DOWN: " + fault.toString());
    } else {
        out.write("<td class='alert-success'>Up<br/>");
        PaasContext.setStatus("iaas.connectivity", "OK");
    }
%>
    </td></tr>
<tr valign=top><td><b>Mail</b><br/>
    <%=PaasContext.getProperty("ctx.mail.server")%>
    &nbsp; &nbsp; &nbsp; <i class="icon-envelope"></i> 
        <a href="/reparo/status/emailtest">Test email @<%=request.getAttribute(LoginUtil.AUTH_COOKIE_NAME)%></a>
    </td>
<%
    fault = new StringBuilder();
    if (!NetworkUtil.portActive(PaasContext.getProperty("ctx.mail.server"), 25, 
        fault, NetworkUtil.CHECK_TIMEOUT)) {
        out.write("<td class='alert-error'>Down");
    } else {
        out.write("<td class='alert-success'>Up<br/>");
    }
%>
    </td></tr>
<% if (PaasContext.getBooleanProperty("odb.enable", true)) { %>
    <tr valign=top><td><b>ODB</b><br/>
        <%=odbUri%>
        </td>
    <%
        fault = new StringBuilder();
        if (!NetworkUtil.checkURL(odbUri, NetworkUtil.OpType.GET, NetworkUtil.CHECK_TIMEOUT)) {
            out.write("<td class='alert-error'>Down");
            PaasContext.setStatus("odb.httpget", "DOWN: " + fault.toString());
        } else {
            out.write("<td class='alert-success'>Up<br/>");
            PaasContext.setStatus("odb.httpget", "OK");
        }
    %>
    </td></tr>
<% } %>
<tr valign=top><td><b>TraceService</b><br/>
    <%=PaasContext.getProperty("trace.uri")%>
    </td>
<%
    fault = new StringBuilder();
    if (!NetworkUtil.portActive(PaasContext.getProperty("trace.uri"), 
        fault, NetworkUtil.CONNECT_TIMEOUT)) {
        out.write("<td class='alert-error'>Down<br/>");
        out.write(fault.toString());
    } else {
        out.write("<td class='alert-success'>Up<br/>");
    }
%>
    </td></tr>
<%
    if (cache.getCaches() != null) {
        for (InetSocketAddress addr : cache.getCaches()) {
            out.write("<tr valign=top><td><b>Cache</b><br/>");
            out.write(addr.toString());
            out.write("</td>");
            fault = new StringBuilder();
            if (!NetworkUtil.portActive(addr.getHostName(), 
                addr.getPort(), fault, NetworkUtil.CONNECT_TIMEOUT)) {
                out.write("<td class='alert-error'>Down<br/>");
                out.write(fault.toString());
            } else {
                out.write("<td class='alert-success'>Up<br/>");
            }
            out.write("</td></tr>");
        }
    }
%>
</table>
</div>
<%@include file="footer.jsp"%>
