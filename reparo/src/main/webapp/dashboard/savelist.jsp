<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.config.PaasContext" %>
<%@page import="com.ebay.cloud.reparo.index.IndexManager" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateConstants" %>
<%@page import="com.ebay.cloud.reparo.util.DateUtil" %>
<%@include file="../header.jsp"%>
<jsp:include page="navbar.jsp">
    <jsp:param name="header" value="savelist" />
</jsp:include>
<div class="resultdata">
<%
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ? null : it.getResult());
if (result == null) {
%>
    <b>No pins found.</b>
<% } else { %>
    <table id="sTable" class="tablesorter table table-bordered table-striped table-condensed"><thead>
    <tr><th>Name</th><th>Type</th><th></th><th></th>
    <th>COS</th><th>Description</th></tr></thead><tbody>
    <% 
        for (Entity search : result.getResult()) { 
            if (search.contains(StateConstants.TICKET)) {
                pageContext.setAttribute("ticket", search.get(StateConstants.TICKET));
            }
    %>
        <tr valign=top><td nowrap>
        <% if (IndexManager.RACK.equals(search.getType())) { %>
            <script type="text/javascript">
            document.write(writeSaveBox("rack:<%=search.getName()%>"));
            </script>
            <a href="/reparo/assets/<%=search.getName()%>"><%=search.getName()%></a>
            </td>
            <td nowrap><span class="label label-important">Rack</span></td>
            <td><a href="/reparo/assets/<%=search.getName()%>"><i class="icon-list"></i> Assets</a></td>
            <td></td><td></td>
            <td><%=StringUtils.defaultString(search.get(StateConstants.RACKPROFILE))%></td>
        <% } else if (IndexManager.ASSET.equals(search.getType())) { %>
            <script type="text/javascript">
            document.write(writeSaveBox("asset:<%=search.getName()%>"));
            </script>
            <a onClick="$('body').addClass('loading');" href="/reparo/assets/<%=search.get(StateConstants.RACKID)%>/<%=search.getName()%>"><%=search.getName()%></a>
            <span style="background:#faa732"><a title="Run Diagnostics" onClick="$('body').addClass('loading');" href="/reparo/diagnostics/<%=search.get(StateConstants.RACKID)%>/<%=search.getName()%>"><i class="icon-eye-open"></i></a></span>
            <% if (search.contains(StateConstants.TICKET)) { %>
                <%@include file="helpers/ticket.jsp"%>
            <% } %>
            <% if (search.contains(StateConstants.FAULT)) { %>
                <a href="#" id="<%=search.getName()%>" rel="popover" data-placement="bottom" data-content="<%=search.get(StateConstants.FAULT)%>" data-original-title="Fault Details"><i class="icon-thumbs-down"></i></a>
            <% } %>
            </td>
            <td nowrap><span class="label label-info">Asset</span></td>
            <td><a href="/reparo/assets/<%=search.get(StateConstants.RACKID)%>"><%=search.get(StateConstants.RACKID)%></a></td>
            <td><%=StringUtils.defaultString(search.get(StateConstants.SERVERTYPE))%></td>
            <td><%=StringUtils.defaultString(search.get(StateConstants.CLASS_OF_SERVICE))%></td>
            <td><%=search.get(StateConstants.MANUFACTURER)%> /
                <%=search.get(StateConstants.STATE)%></td>
        <% } else if (IndexManager.SERVER.equals(search.getType())) { %>
            <script type="text/javascript">
            document.write(writeSaveBox("server:<%=search.getName()%>"));
            </script>
            <a onClick="$('body').addClass('loading');" href="/reparo/assets/<%=search.get(StateConstants.RACKID)%>/<%=search.get(StateConstants.ASSETID)%>"><%=search.getName()%></a>
            <% if (search.contains(StateConstants.TICKET)) { %>
                <%@include file="helpers/ticket.jsp"%>
            <% } %>
            </td>
            <td nowrap><span class="label label-info">Server</span></td>
            <td><a onClick="$('body').addClass('loading');" href="/reparo/assets/<%=search.get(StateConstants.RACKID)%>/<%=search.get(StateConstants.ASSETID)%>"><%=search.get(StateConstants.ASSETID)%></a></td>
            <td><%=StringUtils.defaultString(search.get(StateConstants.IP))%></td>
            <td><%=StringUtils.defaultString(search.get(StateConstants.CLASS_OF_SERVICE))%></td>
            <td><%=search.get(StateConstants.SERVERTYPE)%> /
                <%=search.get(StateConstants.OSPROFILE)%> /
                <%=search.get(StateConstants.COMPUTETYPE)%> /
                <%=search.get(StateConstants.MANUFACTURER)%> /
                <%=search.get(StateConstants.STATE)%></td>
        <% } else if (IndexManager.VM.equals(search.getType())) { %>
            <script type="text/javascript">
            document.write(writeSaveBox("vm:<%=search.getName()%>"));
            </script>
            <a href="/reparo/servers/<%=search.get(StateConstants.IP)%>"><%=search.getName()%></a>
            <% if (search.contains(StateConstants.TICKET)) { %>
                <%@include file="helpers/ticket.jsp"%>
            <% } %>
            </td>
            <td nowrap><span class="label label-info">VM</span></td>
            <td><a onClick="$('body').addClass('loading');" href="/reparo/assets/<%=search.get(StateConstants.RACKID)%>/<%=search.get(StateConstants.ASSETID)%>"><%=search.get(StateConstants.ASSETID)%></a></td>
            <td><%=StringUtils.defaultString(search.get(StateConstants.SERVERTYPE))%></td>
            <td><%=StringUtils.defaultString(search.get(StateConstants.CLASS_OF_SERVICE))%></td>
            <td><%=search.get(StateConstants.TYPE)%></td>
        <% } else if (IndexManager.APPLICATION.equals(search.getType())) { %>
            <script type="text/javascript">
            document.write(writeSaveBox("app:<%=search.getName()%>"));
            </script>
            <a href="/reparo/applicationServices/details/<%=search.get(StateConstants.APPSERVICE_ID)%>"><%=search.getName()%></a>
            </td>
            <td nowrap><span class="label label-inverse">Application</span></td>
            <td><%=search.get(StateConstants.NUGGET)%></td>
            <td><%=search.get(StateConstants.ENVIRONMENT)%></td>
            <td><%=StringUtils.defaultString(search.get(StateConstants.CLASS_OF_SERVICE))%></td>
            <td><%=search.get(StateConstants.ARCHITECTURE)%></td>
        <% } else if (IndexManager.INSTANCE.equals(search.getType())) { %>
            <script type="text/javascript">
            document.write(writeSaveBox("inst:<%=search.getName()%>"));
            </script>
            <a href="/reparo/serviceInstances/details/<%=search.get(StateConstants.INSTANCE_ID)%>"><%=search.getName()%></a>
            </td>
            <td nowrap><span class="label">Instance</span></td>
            <td><a href="/reparo/applicationServices/details/<%=search.get(StateConstants.APPSERVICE_ID)%>"><%=search.get(StateConstants.APPSERVICE)%></a></td>
            <td><%=StringUtils.defaultString(search.get(StateConstants.IP))%></td>
            <td><%=StringUtils.defaultString(search.get(StateConstants.CLASS_OF_SERVICE))%></td>
            <td><%=search.get(StateConstants.ARCHITECTURE)%> /
                <%=search.get(StateConstants.NUGGET)%></td>
        <% } %>
        </tr>
    <% } %>
    </tbody></table>
    <script type="text/javascript">
    $("#sTable").tablesorter();
    </script>
<% } %>
</div>
<div style="clear:both;">Note: Your pins list is saved in cookies in your browser.</div>
<%@include file="../apifooter.jsp"%>
