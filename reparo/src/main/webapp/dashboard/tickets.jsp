<%@page import="java.util.HashMap" %>
<%@page import="java.util.Map" %>
<%@page import="java.util.TreeSet" %>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.config.PaasContext" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateConstants" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@include file="../header.jsp"%>
<%
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null) ? null : it.getResult());
String menu = (it != null && StringUtils.isNotBlank(it.getFilter())) ? "mytickets" : "tickets";
%>
<jsp:include page="navbar.jsp">
    <jsp:param name="header" value="<%=menu%>" />
</jsp:include>
<script type="text/javascript">//<![CDATA[
    $(window).on("load",
        function() {
            REPAROUTIL.trackApp(2063136,
                '<%=(String)request.getAttribute(LoginUtil.AUTH_COOKIE_NAME)%>');
        });
//]]>
</script>
<div class="resultdata">
<% if (result == null) { %>
    <b>No SASRV or Jira tickets found.</b>
<% } else { 
    Map<String, Integer> ticketMap = new HashMap<String, Integer>();
    if (result.getResult() != null) {
        for (Entity tickete : result.getResult()) {
            boolean resolved = "true".equals(tickete.get("resolved"));
            if (resolved) {
                continue;
            }
            String id = tickete.get("id");
            if (StringUtils.isBlank(id)) {
                continue;
            }
            if (id.startsWith("SASRV")) {
                id = "SASRV";
            }
            int pos = id.indexOf('-');
            if (pos > 0) {
                id = id.substring(0, pos);
            }

            Integer ival = ticketMap.get(id);
            if (ival == null) {
                ival = new Integer(1);
            } else {
                ival++;
            }
            ticketMap.put(id, ival);
        }
    }
%>
    <span style="float:right"><small>Jira <%=PaasContext.getProperty("jira.project")%> tickets. 
    Trace Bootstrap, BreakFix, LiveBreakFix and Hypervisor Repair tickets currently open or 
    created in the past <%=PaasContext.getProperty("trace.find.daysOld")%> days.
    </small></span>
    <table class="table table-condensed table-nonfluid"><tbody><tr valign=top>
    <td style="text-align:center"><b>Tickets</b><br/><div class="btn btn-small" onclick="$.uiTableFilter($('#dTable'), '');"><h4><%=result.getTotalNum()%></h4></div></td>
    <td style="text-align:center"><b>Resolved</b><br/><div class="btn btn-small btn-success" onclick="$.uiTableFilter($('#dTable'), 'Resolved', ['Status']);"><h4><%=result.countEntities("resolved", "true")%></h4></div></td>
    <td style="text-align:center"><b>Open</b><br/><div class="btn btn-info btn-small" onclick="$.uiTableFilter($('#dTable'), 'Open', ['Status']);"><h4><%=result.countEntities("resolved", "false")%></h4></div></td>
    <td style="text-align:center"><b>Out Of SLA</b><br/><div class="btn btn-danger btn-small" onclick="$.uiTableFilter($('#dTable'), 'outofsla', ['SLA Date']);"><h4><%=result.countEntities("outofsla", "true")%></h4></div></td>
    </tr></tbody></table>

    <table class="table table-condensed table-nonfluid"><tbody><tr valign=top>
        <%
        TreeSet<String> sorted = new TreeSet(ticketMap.keySet());
        for (String key : sorted) {
            Integer count = ticketMap.get(key);
        %>
            <td style="text-align:center"><small><b><%=key%> Open</b></small><br/><div class="btn btn-small btn-warning" onclick="$('#dTable').multiFilter([ { column: 'Ticket', word: '<%=key%>'}, { column: 'Status', word: 'Open'} ]);"><h4><%=count%></h4></div></td>
<%
        }
%>
    </tr></table>

    <table id="dTable" class="tablesorter table table-bordered table-striped table-condensed">
    <thead><tr><th>Service</th><th>Type</th><th>Status</th><th>Ticket</th><th>Asset/Rack</th>
    <th>Title</th><th>Assignee</th><th>Resolution</th><th>SLA Date</th></tr></thead><tbody>
    <%
    for (Entity entity : result.getResult()) {
        boolean outofsla = "true".equals(entity.get("outofsla"));
        boolean resolved = "true".equals(entity.get("resolved"));
    %>
        <tr valign=top><td nowrap>
            <span style="display:none"><%=entity.get("filtertype")%></span>
            <%=entity.getService()%>
        </td>
        <td nowrap><%=entity.get("type")%></td>
        <td nowrap>
            <% if (resolved) { %>
                <span class="alert-success">Resolved</span>
            <% } else { %>
                <span class="alert-info">Open</span>
            <% } %>
        </td>
        <td nowrap>
        <a target="_blank" href="<%=(Entity.TRACE_SERVICE.equals(entity.getService()) ? (PaasContext.getProperty("trace.portal.uri") + "?eid=" + entity.get("id")) : (Entity.SNOW_SERVICE.equals(entity.getService()) ? ((StringUtils.isNotBlank(entity.get("sctask_number"))?PaasContext.getProperty("snow.portal.uri"):PaasContext.getProperty("snow.transid.uri")) + (StringUtils.isNotBlank(entity.get("sctask_number"))?entity.get("sctask_number"):entity.get("id")))  : (PaasContext.getProperty("jira.browse.uri") + "/browse/" + entity.get("id"))))%>"><%=StringUtils.isNotBlank(entity.get("sctask_number"))?entity.get("sctask_number"):entity.get("id")%></a>
        </td>
        <td nowrap>
        <% if (entity.getName().equals(entity.get("rackid"))) { %>
            <a href="/reparo/racks/<%=ServletUtils.urlEncode(entity.getName())%>"><%=entity.getName()%></a>
        <% } else { %>
            <a onClick="$('body').addClass('loading');" href="/reparo/assets/<%=ServletUtils.urlEncode(entity.get("rackid"))%>/<%=ServletUtils.urlEncode(entity.getName())%>"><%=entity.getName()%></a>
            <% if (entity.contains(StateConstants.FAULT)) { %>
                <a href="#" id="<%=entity.getName()%>" rel="popover" data-placement="bottom" data-content="<%=entity.get(StateConstants.FAULT)%>" data-original-title="Fault Details"><i class="icon-thumbs-down"></i></a>
            <% } %>
            <% if (!entity.contains(StateConstants.FAULT) &&
                "Healthy".equalsIgnoreCase(entity.get(StateConstants.HEALTHSTATUS))) { %>
                <br><small><%=entity.get(StateConstants.HEALTHSTATUS)%></small>
            <% } %>
        <% } %>
        </td>
        <td><%=entity.get("title")%></td>
        <td><%=entity.get("assignee")%></td>
        <td><%
          if(entity.contains("resolution")){ %>
          <span><%=entity.get("resolution") %></span>  
         <% } else { %>
        	 <span></span>
         <% }%>
         </td>
        <td nowrap>
            <% if (outofsla) { %>
                <span style="display:none">outofsla</span>
            <% } %>
            <span class="<%=(resolved ? "" : (outofsla ? "alert-error" : "alert-info"))%>">
            <%=entity.get("date")%></span>
        </td></tr>
    <% } %>
    </tbody></table>
<% } %>
</div>
<script type="text/javascript">
$("#dTable").tablesorter({sortList: [[7,1], [2,1]]});
</script>
<%@include file="../apifooter.jsp"%>
