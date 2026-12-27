<%@page import="java.util.Map" %>
<%@page import="java.util.TreeSet" %>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.config.PaasContext" %>
<%@page import="com.ebay.cloud.reparo.index.IndexManager" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServer" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateConstants" %>
<%@page import="com.ebay.cloud.reparo.util.DateUtil" %>
<%@include file="../header.jsp"%>
<%
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ? null : it.getResult());

%>
<jsp:include page="navbar.jsp">
    <jsp:param name="header" value="reports" />
</jsp:include>
<div class="resultdata">
<% if (result == null) { %>
    <b>No faulty assets found/indexed.</b>
<% } else { %>
    <span style="float:right;font-size:.8em">
        Last Indexed: <%=DateUtil.format(result.getIndexTime())%>
    </span>
    <table class="table table-condensed table-nonfluid"><tbody><tr>
    <td style="text-align:center"><b>Total</b><br/><div class="btn btn btn-small" onclick="$.uiTableFilter($('#sTable'), '');"><h4><%=result.getTotalNum()%></h4></div></td>
    <td style="text-align:center"><b>Ticketed</b><br/><div class="btn btn-warning btn-small" onclick="$.uiTableFilter($('#sTable'), 'ticket', ['Name']);"><h4><%=result.countContains(StateConstants.TICKET)%></h4></div></td>
    <td style="text-align:center"><b>Faulty</b><br/><div class="btn btn-danger btn-small" onclick="$.uiTableFilter($('#sTable'), 'Maintenance', ['Health']);"><h4><%=result.countEntities(StateConstants.HEALTHSTATUS ,  "Maintenance")%></h4></div></td>
    <% for (String datacenter : PaasContext.getListProperty("ctx.datacenters")) { %>
        <td style="text-align:center"><b><%=datacenter%></b><br/><div class="btn btn-small" onclick="$.uiTableFilter($('#sTable'), '<%=datacenter%>', ['Rack']);"><h4><%=result.countEntitiesLike(StateConstants.RACKID, datacenter)%></h4></div></td>
    <% } %>
    </tr></table>
    
    
    <table id="sTable" class="tablesorter table table-bordered table-striped table-condensed"><thead>
    <tr><th>Name</th><th>COS</th><th>Resource</th><th>Rack</th>
        <th>Health</th><th>Mfg</th></tr></thead><tbody>
    <% 
    for (Entity search : result.getResult()) {
        if (!IndexManager.ASSET.equals(search.getType())) {
            continue;
        }
    %>
        <tr valign=top><td nowrap>
        <script type="text/javascript">
        document.write(writeSaveBox("asset:<%=search.getName()%>"));
        </script>
        <a onClick="$('body').addClass('loading');" href="/reparo/assets/<%=search.get(StateConstants.RACKID)%>/<%=search.getName()%>"><%=search.getName()%></a>
        <% if (search.contains(StateConstants.TICKET)) { %>
            <span style="display:none">ticket</span>
            <% pageContext.setAttribute("ticket", search.get(StateConstants.TICKET)); %>
            <%@include file="helpers/ticket.jsp"%>
        <% } %>
        <% if (search.contains(StateConstants.FAULT)) { %>
            <a href="#" id="<%=search.getName()%>" rel="popover" data-placement="bottom" data-content="<%=search.get(StateConstants.FAULT)%>" data-original-title="Fault Details"><i class="icon-thumbs-down"></i></a>
        <% } %>
        </td>
        <td><%=StringUtils.defaultString(search.get(StateConstants.CLASS_OF_SERVICE))%></td>
        <td><%=StringUtils.defaultString(search.get(StateConstants.RESERVED_RESOURCE))%></td>
        <td nowrap>
        <a href="/reparo/racks/<%=search.get(StateConstants.RACKID)%>"><%=search.get(StateConstants.RACKID)%></a>
        <% if (search.contains(StateConstants.RACKTICKET)) { %>
            <% pageContext.setAttribute("ticket", search.get(StateConstants.RACKTICKET)); %>
            <%@include file="helpers/ticket.jsp"%>
        <% } %>
        </td>
        <td>
            <% if (search.contains(StateConstants.FAULTCODE)) { %>
                <span style="background:#faa732"><a title="Run Diagnostics" onClick="$('body').addClass('loading');" href="/reparo/diagnostics/<%=search.get(StateConstants.RACKID)%>/<%=search.getName()%>"><i class="icon-eye-open"></i></a></span>
                <%=StringUtils.defaultString(search.get(StateConstants.FAULTCODE))%>
            <% } else { %>
                <%=search.get(StateConstants.HEALTHSTATUS)%>
            <% } %>
        </td>
        <td><%=search.get(StateConstants.MANUFACTURER)%></td>
    <% } %>
    </tbody></table>
    <script type="text/javascript">
    $("#sTable").tablesorter();
    <% if ("ticket".equals(it.getFilter())) { %>
        $.uiTableFilter($('#sTable'), 'ticket', ['Name']);
    <% } else if (!StringUtils.isBlank(it.getFilter())) { %>
        $.uiTableFilter($('#sTable'), '<%=it.getFilter()%>', ['Fault']);
    <% } %>
    </script>
<% } %>
<br/><br/>
</div>
<%@include file="../apifooter.jsp"%>
