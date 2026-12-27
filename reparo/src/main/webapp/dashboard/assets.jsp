<%@page import="java.util.Map" %>
<%@page import="java.util.TreeSet" %>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.config.PaasContext" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateConstants" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServer" %>
<%@page import="com.ebay.cloud.reparo.util.DateUtil" %>
<%@include file="../header.jsp"%>
<%
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ? null : it.getResult());
%>
<jsp:include page="navbar.jsp">
    <jsp:param name="header" value="assets" />
</jsp:include>
<script type="text/javascript">//<![CDATA[
    $(window).on("load",
        function() {
            REPAROUTIL.trackApp(2062658,
                '<%=(String)request.getAttribute(LoginUtil.AUTH_COOKIE_NAME)%>');
        });
//]]>
</script>
<div class="resultdata">
<% if (result == null) { %>
    <b>No assets found/indexed.</b>
<% } else { %>
    <span style="float:right"><small>
        Last Indexed: <%=DateUtil.format(result.getIndexTime())%></small></span>
    <table class="table table-condensed table-nonfluid"><tbody><tr>
    <td style="text-align:center"><b>Total</b><br/><div class="btn btn btn-small" onclick="$.uiTableFilter($('#sTable'), '');"><h4><%=result.getTotalNum()%></h4></div></td>
    <td style="text-align:center"><b>Ticketed</b><br/><div class="btn btn-warning btn-small" onclick="$.uiTableFilter($('#sTable'), 'ticket', ['Name']);"><h4><%=result.countContains(StateConstants.TICKET)%></h4></div></td>
    <td style="text-align:center"><b>Faulty</b><br/><div class="btn btn-danger btn-small" onclick="$.uiTableFilter($('#sTable'), 'Maintenance', ['Health']);"><h4><%=result.countEntities(StateConstants.HEALTHSTATUS ,  "Maintenance")%></h4></div></td>
    <% 
    for (String datacenter : PaasContext.getListProperty("ctx.datacenters")) { 
        int count = result.countEntitiesLike(StateConstants.RACKID, datacenter);
        if (count == 0) {
            continue;
        }
    %>
        <td style="text-align:center"><b><%=datacenter%></b><br/><div class="btn btn-small" onclick="$.uiTableFilter($('#sTable'), '<%=datacenter%>', ['Rack']);"><h4><%=count%></h4></div></td>
    <% } %>
    </tr></table>

    <table id="sTable" class="tablesorter table table-bordered table-striped table-condensed"><thead>
    <tr><th>Asset</th><th>COS</th>
        <th>Resource</th><th>Account</th><th>OS</th>
        <th>Status</th><th>Mfg</th><th>Rack</th></tr></thead><tbody>
    <% for (Entity search : result.getResult()) {
       
        pageContext.setAttribute("entity", search);
    %>
        <tr valign=top ><td nowrap>
        <a onClick="$('body').addClass('loading');" href="/reparo/assets/<%=search.get(StateConstants.RACKID)%>/<%=search.get(StateConstants.ASSETID)%>"><%=search.getName()%></a>
        <% if (search.contains(StateConstants.TICKET)) { %>
            <span style="display:none">ticket</span>
            <% pageContext.setAttribute("ticket", search.get(StateConstants.TICKET)); %>
            <%@include file="helpers/ticket.jsp"%>
        <% } else { %>
            <span style="display:none">none</span>
        <% } %>
        <% if (search.contains(StateConstants.FAULT)) { %>
            <a href="#" id="<%=search.getName()%>" rel="popover" data-placement="bottom" data-content="<%=search.get(StateConstants.FAULT)%>" data-original-title="Fault Details"><i class="icon-thumbs-down"></i></a>
        <% } %>
        </td>
        <td><%=search.get(StateConstants.CLASS_OF_SERVICE)%></td>
        <td><%=StringUtils.defaultString(search.get(StateConstants.RESERVED_RESOURCE))%></td>
        <td><%=StringUtils.defaultString(search.get(StateConstants.ACCOUNT_LABEL), StateConstants.UNPROVISIONED)%></td>
        <td><%=StringUtils.defaultString(search.get(StateConstants.OSPROFILE))%></td>
        <td><%=StringUtils.defaultString(search.get(StateConstants.ADMINSTATUS))%></td>
        <td><%=search.get(StateConstants.MANUFACTURER)%></td>
        <td nowrap><a href="/reparo/racks/<%=search.get(StateConstants.RACKID)%>"><%=search.get(StateConstants.RACKID)%></a>
        </tr>
    <% } %>
    </tbody></table>
    <script type="text/javascript">
    $("#sTable").tablesorter();
    </script>
<% } %>
</div>
<%@include file="../apifooter.jsp"%>
