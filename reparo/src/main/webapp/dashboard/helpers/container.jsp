<%@page import="java.util.List" %>
<%@page import="java.util.Map" %>
<%@page import="java.util.HashMap" %>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.auth.LoginUtil" %>
<%@page import="com.ebay.cloud.reparo.config.PaasContext" %>
<%
if (pageContext.getAttribute("container") != null) {
    Entity container = (Entity)pageContext.getAttribute("container");
%>
    <div class="span11 box" style="margin:4px">
        <div class="box-header" style="background:#EFEFEF">
            <i class="icon-certificate"></i> Docker Container
        </div>
        <div class="box-table">
            <div class="content-inner">
            <table class="table table-condensed">
                <tr><td nowrap>Version</td><td><%=container.get("version")%></td></tr>
                <tr><td nowrap>Kernel</td><td><%=container.get("kernel")%></td></tr>
                <tr><td nowrap>Index Server</td><td><%=container.get("indexserver")%></td></tr>
                <tr><td nowrap>Container</td><td><%=container.get("name")%></td></tr>
                <tr><td>Created</td><td><%=container.get("created")%></td></tr>
                <% if (container.contains("hostname")) { %>
                    <tr><td>Hostname</td><td><%=container.get("hostname")%></td></tr>
                    <tr><td>Memory</td><td><%=container.get("memory")%></td></tr>
                    <tr><td>CPU Shares</td><td><%=container.get("cpu")%></td></tr>
                    <tr><td>Command</td><td><%=container.get("command")%></td></tr>
                <% } %>
                <% if (container.contains("running")) { %>
                    <tr><td>Running</td><td><%=container.get("running")%></td></tr>
                    <tr><td>Ghost</td><td><%=container.get("ghost")%></td></tr>
                    <tr><td>Started</td><td><%=container.get("started")%></td></tr>
                    <% if (container.contains("finished")) { %>
                        <tr><td>Finished</td><td><%=container.get("finished")%></td></tr>
                        <tr><td>Exit Code</td><td><%=container.get("exitcode")%></td></tr>
                    <% } %>
                <% } %>
                <% if (container.contains("ip")) { %>
                    <tr><td>IP</td><td><%=container.get("ip")%></td></tr>
                    <tr><td>Gateway</td><td><%=container.get("gateway")%></td></tr>
                    <tr><td>Bridge</td><td><%=container.get("bridge")%></td></tr>
                <% } %>
                <% if (container.contains("top")) { %>
                    <tr valign=top><td>Top</td><td><%=container.get("top")%></td></tr>
                <% } %>
            </table>
            </div>
        </div>
    </div>
<% } %>
