<%@page import="java.util.Map" %>
<%@page import="java.util.TreeSet" %>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.config.PaasContext" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateConstants" %>
<%@page import="com.ebay.cloud.reparo.util.DateUtil" %>
<%@include file="../header.jsp"%>
<%
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null) ? null : it.getResult());
%>
<jsp:include page="navbar.jsp">
    <jsp:param name="header" value="vSACHECK" />
</jsp:include>
<div class="resultdata">
<% if (result == null) { %>
    <b>No SACHECK VMs found/indexed.</b>
<% } else { %>
    <span style="float:right;font-size:.8em">
        Last Indexed: <%=DateUtil.format(result.getIndexTime())%>
    </span>
    <table class="table table-condensed table-nonfluid"><tbody><tr>
    <td style="text-align:center"><b>SACHECK</b><br/><div class="btn btn-danger btn-small" onclick="$.uiTableFilter($('#sTable'), '');"><h4><%=result.getTotalNum()%></h4></div></td>
    <td style="text-align:center"><b>Ticketed</b><br/><div class="btn btn-warning btn-small" onclick="$.uiTableFilter($('#sTable'), 'ticket', ['Asset']);"><h4><%=result.countContains(StateConstants.TICKET)%></h4></div></td>
    <td style="text-align:center"><b>Faulty Asset</b><br/><div class="btn btn-info btn-small" onclick="$.uiTableFilter($('#sTable'), 'fault', ['Asset']);"><h4><%=result.countContains(StateConstants.FAULT)%></h4></div></td>
    </tr></table>
    <table id="sTable" class="tablesorter table table-bordered table-striped table-condensed"><thead>
    <tr><th>Name</th><th>COS</th><th nowrap>OS Profile</th><th>Asset</th><th>Days</th></tr></thead><tbody>
    <% 
    for (Entity search : result.getResult()) { 
    %>
        <tr valign=top>
        <td><a href="/reparo/servers/<%=search.get(StateConstants.IP)%>?rackid=<%=search.get(StateConstants.RACKID)%>&assetid=<%=search.get(StateConstants.ASSETID)%>"><%=search.getName()%></a></td>
        <td><%=StringUtils.defaultString(search.get(StateConstants.CLASS_OF_SERVICE))%></td>
        <td><%=search.get(StateConstants.OSPROFILE)%></td>
        <td>
        <% if (search.contains(StateConstants.ASSETID)) { %>
            <a onClick="$('body').addClass('loading');" href="/reparo/assets/<%=search.get(StateConstants.RACKID)%>/<%=search.get(StateConstants.ASSETID)%>"><%=search.get(StateConstants.ASSETID)%></a>
            <% if (search.contains(StateConstants.TICKET)) { %>
                <span style="display:none">ticket</span>
                <% pageContext.setAttribute("ticket", search.get(StateConstants.TICKET)); %>
                <%@include file="helpers/ticket.jsp"%>
            <% } %>
            <% if (search.contains(StateConstants.FAULT)) { %>
                <span style="display:none">fault</span>
                <a href="#" id="<%=search.getName()%>" rel="popover" data-placement="bottom" data-content="<%=search.get(StateConstants.FAULT)%>" data-original-title="Fault Details"><i class="icon-thumbs-down"></i></a>
            <% } %>
        <% } %>
        </td>
        <td><small><%=search.get(StateConstants.FAULTDAYS)%></small></td>
        </tr>
    <% } %>
    </tbody></table>
    <script type="text/javascript">
    $("#sTable").tablesorter();
    </script>
<% } %>
</div>
<%@include file="../apifooter.jsp"%>
