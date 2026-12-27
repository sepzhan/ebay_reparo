<%@page import="com.ebay.cloud.reparo.config.PaasContext" %>
<%@page import="java.util.*"%>
<%@page import="com.ebay.cloud.reparo.util.DateUtil" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateConstants" %>
<%@include file="../header.jsp"%>
<jsp:include page="navbar.jsp">
    <jsp:param name="header" value="discovery" />
</jsp:include>
<div class="resultdata">
<%
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ? null : it.getResult());
if (result == null) {
%>
    No index data found; service needs to sync indexes.
<% } else { 
    Entity entity = result.getSingle();
%>

<div class="container">
	<div class="row">
		<div class="span12">

        <% if ((entity.getChildren("appcos") != null) || 
            (entity.getChildren("instcos") != null)) { %>
            <div class="content-box map-box-auto">
            <div class="content-box-header">
                Managed Services
                <span style="float:right;font-size:.8em">
                Last Indexed: <%=DateUtil.format(result.getIndexTime())%>
                </span>
            </div>
            <div class="mapDiv">
                <table class="table table-condensed"><tbody>
                <% if (entity.getChildren("appcos") != null) { %>
                    <% for (Entity fe : entity.getChildren("appcos")) { %> 
                        <tr><td><%=fe.getName()%></td>
                        <td><%=fe.getType()%></td>
                        <td style="text-align:right"><%=fe.get("count")%></td>
                        <td style="text-align:right"><%=fe.get("percent")%>%</td></tr>
                    <% } %>
                    <tr class="summary"><td colspan=2>Total Managed Applications</td>
                    <td style="text-align:right"><%=entity.get("totalApps")%></td>
                    <td></td></tr>
                <% } %>
                <tr><td colspan=4>&nbsp;</td></tr>
                <% if (entity.getChildren("instcos") != null) { %>
                    <% for (Entity fe : entity.getChildren("instcos")) { %> 
                        <tr><td><%=fe.getName()%></td>
                        <td><%=fe.getType()%></td>
                        <td style="text-align:right"><%=fe.get("count")%></td>
                        <td style="text-align:right"><%=fe.get("percent")%>%</td></tr>
                    <% } %>
                    <tr class="summary"><td colspan=2>Total Managed Instances</td>
                    <td style="text-align:right"><%=entity.get("totalInst")%></td>
                    <td></td></tr>
                <% } %>
                </tbody></table>
            </div>
            </div>
        <% } %>
        
        <div class="content-box map-box-auto">
        <div class="content-box-header">Servers</div>
        <div class="box-table">
            <div class="content-inner">
            <table class="table table-condensed">
            <% if (entity.getChildren("serveroscos") != null) { %>
                <% for (Entity fe : entity.getChildren("serveroscos")) { %> 
                    <tr><td><a href="/reparo/search/servers/*?filter=computetype:=<%=fe.getName()%>"><%=fe.getName()%></a></td>
                    <td><%=fe.getType()%></td>
                    <td style="text-align:right"><%=fe.get("count")%></td>
                    <td style="text-align:right"><%=fe.get("percent")%>%</td></tr>
                <% } %>
            <% } %>
            <% if (entity.getChildren("servercos") != null) { %>
                <% for (Entity fe : entity.getChildren("servercos")) { %> 
                    <tr class="summary"><td></td>
                    <td><%=fe.getName()%></td>
                    <td style="text-align:right"><%=fe.get("count")%></td>
                    <td style="text-align:right"><%=fe.get("percent")%>%</td></tr>
                <% } %>
            <% } %>
            <% if (entity.contains("totalDiscoveredServers")) { %>
                <tr class="summary">
                <td colspan=2>Cronus Agents Running</td>
                <td style="text-align:right"><%=entity.get("totalServersWithAgent")%></td>
                <td style="text-align:right"><%=entity.get("totalServersWithAgentPercent")%>%</td>
                </tr>
                <tr class="summary">
                <td colspan=2>Cronus Agents Reporting OS</td>
                <td style="text-align:right"><%=entity.get("totalServersReportingOS")%></td>
                <td style="text-align:right"><%=entity.get("totalServersReportingOSPercent")%>%</td>
                </tr>
                <tr class="summary">
                <td colspan=2>Total Servers</td>
                <td style="text-align:right"><%=entity.get("totalServers")%></td>
                <td></td></tr>
            <% } %>
            </table>
            <% if (entity.getChildren("serverprofile") != null) { %>
                <table class="table table-condensed">
                    <tr><th colspan=3 class="alert-info">OS Profile Detail
                    <span style="float:right;margin-right:20px"><small>
                    <a href="/reparo/utilities/osprofiles">OS Profiles</a>
                    </small></span>
                    </td></tr>
                    <% for (Entity fe : entity.getChildren("serverprofile")) { %> 
                        <tr><td><a href="/reparo/search/servers/*?filter=osprofile:=<%=fe.getName()%>"><%=fe.getName()%></a></td>
                        <td style="text-align:right"><%=fe.get("count")%></td>
                        <td style="text-align:right"><%=fe.get("percent")%>%</td></tr>
                    <% } %>
                </table>
            <% } %>
            </div>
        </div>  
        </div>  
        
        <% if ((entity.getChildren("vmoscos") != null) ||
            (entity.getChildren("vmcos") != null) ||
            (entity.getChildren("vmprofile") != null) ||
            (entity.contains("totalDiscoveredVMs"))) { %>

            <div class="content-box map-box-auto">
            <div class="content-box-header">VMs</div>
            <div class="box-table">
                <div class="content-inner">
                <table class="table table-condensed">
                <% if (entity.getChildren("vmoscos") != null) { %>
                    <% for (Entity fe : entity.getChildren("vmoscos")) { %> 
                        <tr><td><%=fe.getName()%></td>
                        <td><%=fe.getType()%></td>
                        <td style="text-align:right"><%=fe.get("count")%></td>
                        <td style="text-align:right"><%=fe.get("percent")%>%</td></tr>
                    <% } %>
                <% } %>
                <% if (entity.getChildren("vmcos") != null) { %>
                    <% for (Entity fe : entity.getChildren("vmcos")) { %> 
                        <tr class="summary"><td></td>
                        <td><%=fe.getName()%></td>
                        <td style="text-align:right"><%=fe.get("count")%></td>
                        <td style="text-align:right"><%=fe.get("percent")%>%</td></tr>
                    <% } %>
                <% } %>
                <% if (entity.contains("totalDiscoveredVMs")) { %>
                    <tr class="summary">
                    <td colspan=2>Cronus Agents Running</td>
                    <td style="text-align:right"><%=entity.get("totalVMsWithAgent")%></td>
                    <td style="text-align:right"><%=entity.get("totalVMsWithAgentPercent")%>%</td>
                    </tr>
                    <tr class="summary">
                    <td colspan=2>Cronus Agents Reporting OS</td>
                    <td style="text-align:right"><%=entity.get("totalVMsReportingOS")%></td>
                    <td style="text-align:right"><%=entity.get("totalVMsReportingOSPercent")%>%</td>
                    </tr>
                    <tr class="summary">
                    <td colspan=2>Total VMs</td>
                    <td style="text-align:right"><%=entity.get("totalVMs")%></td>
                    <td></td></tr>
                <% } %>
                </table>
                <% if (entity.getChildren("vmprofile") != null) { %>
                    <table class="table table-condensed">
                        <tr><th colspan=3 class="alert-info">OS Profile Detail
                        <span style="float:right;margin-right:20px"><small>
                        <a href="/reparo/utilities/osprofiles">Blessed Profiles</a>
                        </small></span>
                        </td></tr>
                        <% for (Entity fe : entity.getChildren("vmprofile")) { %> 
                            <tr><td><a href="/reparo/search/vms/*?filter=osprofile:=<%=fe.getName()%>"><%=fe.getName()%></a></td>
                            <td style="text-align:right"><%=fe.get("count")%></td>
                            <td style="text-align:right"><%=fe.get("percent")%>%</td></tr>
                        <% } %>
                    </table>
                <% } %>
            </div>
            </div> 
            </div>  
        <% } %>
	</div>
</div>
<% } %>
</div>
<%@include file="../apifooter.jsp"%>
