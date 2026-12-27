<%@page import="java.util.Map" %>
<%@page import="java.util.TreeSet" %>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.config.PaasContext" %>
<%@page import="com.ebay.cloud.reparo.index.IndexManager" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateConstants" %>
<%@page import="com.ebay.cloud.reparo.util.DateUtil" %>
<%@include file="../header.jsp"%>
<%
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ? null : it.getResult());
%>
<jsp:include page="navbar.jsp">
    <jsp:param name="header" value="unbootstrap" />
</jsp:include>
<div class="resultdata">
<% if (result == null) { %>
    <b>No unbootstrapped assets found/indexed.</b>
<% } else { %>
    <table class="table table-condensed table-nonfluid"><tbody><tr>
    <td style="text-align:center"><b>Unbootstrapped</b><br/><div class="btn btn-info btn-small" onclick="$.uiTableFilter($('#sTable'), '');"><h4><%=result.getTotalNum()%></h4></div></td>
    <td style="text-align:center"><b>Ticketed</b><br/><div class="btn btn-warning btn-small" onclick="$.uiTableFilter($('#sTable'), 'ticket', ['Name']);"><h4><%=result.countContains(StateConstants.TICKET)%></h4></div></td>
    <%
    Map<String, Integer> healthmap = result.getMap(StateConstants.HEALTHSTATUS, true, false);
    if (healthmap != null) {
        TreeSet<String> sorted = new TreeSet(healthmap.keySet());
        for (String key : sorted) {
            Integer count = healthmap.get(key);
            String label = key;
            if (StringUtils.isBlank(key) || "n/a".equals(key)) {
                label = "Unknown";
            }
    %>
            <td style="text-align:center"><small><b><%=label%></b></small><br/><div class="btn btn-small" onclick="$.uiTableFilter($('#sTable'), '<%=key%>', ['Health']);"><h4><%=count%></h4></div></td>
    <%
        }
    }
    %>
    </tr></table>
    <table id="sTable" class="tablesorter table table-bordered table-striped table-condensed"><thead>
    <tr><th></th><th>Name</th><th>COS</th><th>Rack</th><th>Health</th><th>Days</th>
        <th>Vendor</th><th>Type</th><th>State</th></tr></thead><tbody>
    <% 
    int row = 0;
    for (Entity search : result.getResult()) {
        if (!IndexManager.ASSET.equals(search.getType())) {
            continue;
        }
        row++;
        if (search.contains(StateConstants.TICKET)) {
            pageContext.setAttribute("ticket", search.get(StateConstants.TICKET));
        }
    %>
        <tr valign=top><td><%=row%></td><td nowrap>
        <script type="text/javascript">
        document.write(writeSaveBox("asset:<%=search.getName()%>"));
        </script>
        <a onClick="$('body').addClass('loading');" href="/reparo/assets/<%=search.get(StateConstants.RACKID)%>/<%=search.getName()%>"><%=search.getName()%></a>
        <% if (search.contains(StateConstants.TICKET)) { %>
            <span style="display:none">ticket</span>
            <%@include file="helpers/ticket.jsp"%>
        <% } %>
        <% if (search.contains(StateConstants.FAULT)) { %>
            <a href="#" id="<%=search.getName()%>" rel="popover" data-placement="bottom" data-content="<%=search.get(StateConstants.FAULT)%>" data-original-title="Fault Details"><i class="icon-thumbs-down"></i></a>
        <% } %>
        </td>
        <td><%=StringUtils.defaultString(search.get(StateConstants.CLASS_OF_SERVICE))%></td>
        <td nowrap><a href="/reparo/assets/<%=search.get(StateConstants.RACKID)%>"><%=search.get(StateConstants.RACKID)%></a></td>
        <td><small><%=search.get(StateConstants.HEALTHSTATUS)%></small></td>
        <td><small><%=search.get(StateConstants.FAULTDAYS)%></small></td>
        <td><small><%=search.get(StateConstants.MANUFACTURER)%></small></td>
        <td><%=(search.contains(StateConstants.COMPUTETYPE) && 
            !StateConstants.COMPUTETYPE_UNKNOWN.equals(search.get(StateConstants.COMPUTETYPE)) &&
            !"none".equalsIgnoreCase(search.get(StateConstants.COMPUTETYPE))) ?
            search.get(StateConstants.COMPUTETYPE) : 
            search.get(StateConstants.SERVERTYPE)%></td>
        <td><%=search.get(StateConstants.STATE)%></td></tr>
    <% } %>
    </tbody></table>
    <script type="text/javascript">
    $.tablesorter.addWidget({
        id: "indexCol",
        // format is called when the on init and when a sorting has finished
        format: function(table) {               
            // loop all tr elements and set the value for the first column  
            for(var i=0; i <= table.tBodies[0].rows.length; i++) {
                $("tbody tr:eq(" + (i - 1) + ") td:first",table).html(i);
            }                                   
        }
    });

    $("#sTable").tablesorter({widgets: ['indexCol']});
    <% if (!StringUtils.isBlank(it.getFilter())) { %>
        $.uiTableFilter($('#sTable'), '<%=it.getFilter()%>', ['Fault']);
    <% } %>
    </script>
<% } %>
<br/><br/>
* Bootstrap assets are all assets with a healthstatus of OnProbation.</br>
</div>
<%@include file="../apifooter.jsp"%>
