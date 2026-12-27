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
    <jsp:param name="header" value="error" />
</jsp:include>
<script type="text/javascript">//<![CDATA[
    $(window).on("load",
        function() {
            REPAROUTIL.trackApp(2062657,
                '<%=(String)request.getAttribute(LoginUtil.AUTH_COOKIE_NAME)%>');
        });
//]]>
</script>
<div class="resultdata">
<% if (result == null) { %>
    <b>No faulty assets found/indexed.</b>
<% } else { %>
    <span style="float:right;font-size:.8em">
        Total Assets: <%=result.getTotalScanned()%> &nbsp; &nbsp;
        Last Indexed: <%=DateUtil.format(result.getIndexTime())%>
    </span>
    
    <% if (it.getFilter() != null) { %>
    	<div style="clear:both;	display:block;text-align: center;margin-top:30px;" class="alert alert-warning">
    		<h4>Filtered By : <%=it.getFilter()%> <a style="display:inline-block;float:right;" href="/reparo/search/assets/Faulty">Clear Filters</a></h4>
    		
    	</div>
    <% } %>
    <table class="table table-condensed table-nonfluid"><tbody><tr>
    <td style="text-align:center"><b>Error</b><br/><div class="btn btn-danger btn-small" onclick="$.uiTableFilter($('#sTable'), '');"><h4><%=result.getTotalNum()%></h4></div></td>
    <td style="text-align:center"><b>Ticketed</b><br/><div class="btn btn-success btn-small" onclick="$.uiTableFilter($('#sTable'), 'ticket', ['Name']);"><h4><%=result.countContains(StateConstants.TICKET)%></h4></div></td>
    <td style="text-align:center"><b>Non-Ticketed</b><br/><div class="btn btn-warning btn-small" onclick="$.uiTableFilter($('#sTable'), 'none', ['Name']);"><h4><%=result.getTotalNum() - result.countContains(StateConstants.TICKET)%></h4></div></td>
    <% for (String datacenter : PaasContext.getListProperty("ctx.datacenters")) { %>
        <td style="text-align:center"><b><%=datacenter%></b><br/><div class="btn btn-small" onclick="$.uiTableFilter($('#sTable'), '<%=datacenter%>', ['Rack']);"><h4><%=result.countEntitiesLike(StateConstants.RACKID, datacenter)%></h4></div></td>
    <% } %>
    </tr></table>
    <table class="table table-condensed table-nonfluid"><tbody>
        <tr valign=top><td><b>Faults</b></td>
        <% 
        Map<String, Integer> faultmap = result.getMap(StateConstants.FAULTCODE, false, true);
        if (faultmap != null) {
            TreeSet<String> sorted = new TreeSet(faultmap.keySet());
            int num = 0;
            for (String key : sorted) {
                Integer count = faultmap.get(key);
                num++;
                if (num > 15) {
                    num = 1;
                %>
                    </tr><tr valign=top><td></td>
                <% } %>
                <td style="text-align:center"><small><b><%=key%></b></small><br/><div class="btn btn-small" onclick="$.uiTableFilter($('#sTable'), '<%=key%>', ['Fault']);"><h4><%=count%></h4></div></td>
<%
            }
        }
        if ((result.getTotalNum() - result.countContains(StateConstants.FAULTACTION)) > 0) { 
%>
			<td style="text-align:center"><small><b>HEALTHY</b></small><br/><div class="btn btn-small btn-success" onclick="$.uiTableFilter($('#sTable'), 'No fault', ['Fault']);"><h4><%=result.getTotalNum() - result.countContains(StateConstants.FAULTACTION)%></h4></div></td>
		<% } %>
    </tr></table>
    <table class="table table-condensed table-nonfluid"><tbody>
        <tr valign=top><td><b>Actions</b></td>
        <% 
        Map<String, Integer> actionmap = result.getMap(StateConstants.FAULTACTION, false, false);
        if (actionmap != null) {
            TreeSet<String> sorted = new TreeSet(actionmap.keySet());
            int num = 0;
            for (String key : sorted) {
                if (StringUtils.isNotBlank(PaasContext.getProperty("faulty.ignore.actions"))  && PaasContext.getProperty("faulty.ignore.actions").indexOf(key) >=0 ) {
                    continue;
                }
                Integer count = actionmap.get(key);
                num++;
                if (num > 10) {
                    num = 1;
                %>
                    </tr><tr valign=top><td></td>
                <% } %>
                <td style="text-align:center"><small><b><%=key%></b></small><br/><div class="btn btn-small" onclick="$.uiTableFilter($('#sTable'), '<%=key%>', ['Action']);"><h4><%=count%></h4></div></td>
<%				
            }
        }
%>
    </tr></table>
    <table class="table table-condensed table-nonfluid"><tbody>
        <tr valign=top><td><b>Ticketed</b></td>
<%
        Map<String, Integer> ticketmap = result.getMap(StateConstants.TICKETTYPE, false, true);
        if (ticketmap != null) {
            TreeSet<String> sorted = new TreeSet(ticketmap.keySet());
            int num = 0;
            for (String key : sorted) {
                Integer count = ticketmap.get(key);
                num++;
                if (num > 10) {
                    num = 1;
                %>
                    </tr><tr valign=top><td></td>
                <% } %>
                <td style="text-align:center"><small><b><%=key%></b></small><br/><div class="btn btn-small" onclick="filterContent('tickettype:*<%=key%>');"><h4><%=count%></h4></div></td>
<%
            }
        }
%>
    </tr></table>
    <table class="table table-condensed table-nonfluid"><tbody>
        <tr valign=top><td><b>Resource</b></td>
<%
        Map<String, Integer> resourcemap = result.getMap(StateConstants.RESERVED_RESOURCE, true, false);
        if (resourcemap != null) {
            TreeSet<String> sorted = new TreeSet(resourcemap.keySet());
            int num = 0;
            for (String key : sorted) {
                Integer count = resourcemap.get(key);
                num++;
                if (num > 10) {
                    num = 1;
                %>
                    </tr><tr valign=top><td></td>
                <% } %>
                <td style="text-align:center"><small><b><%=key%></b></small><br/><div class="btn btn-small" onclick="$.uiTableFilter($('#sTable'), '<%=key%>', ['Resource']);"><h4><%=count%></h4></div></td>
<%
            }
        }
%>
    </tr></table>
    <table class="table table-condensed table-nonfluid"><tbody>
        <tr valign=top><td><b>Computes</b></td>
<%
        Map<String, Integer> computemap = result.getMap(StateConstants.COMPUTETYPE, true, false);
        if (computemap != null) {
            TreeSet<String> sorted = new TreeSet(computemap.keySet());
            int num = 0;
            for (String key : sorted) {
                Integer count = computemap.get(key);
                num++;
                if (num > 15) {
                    num = 1;
                %>
                    </tr><tr valign=top><td></td>
                <% } %>
                <td style="text-align:center"><small><b><%=key%></b></small><br/><div class="btn btn-small" onclick="$.uiTableFilter($('#sTable'), '<%=key%>', ['Compute']);"><h4><%=count%></h4></div></td>
<%
            }
        }
%>
    </tr></table>
    <table id="sTable" class="tablesorter table table-bordered table-striped table-condensed"><thead>
    <tr><th>Name</th><th>Resource</th><th>Compute</th><th>Rack</th>
        <th>Fault <a href="#" id="faultPop" rel="popover" data-content="Faultcode(s) generated by reparo diagnostics" data-original-title="Fault"><i class="icon-question-sign"></i></a>
            </th><th>Days</th><th>Action <a href="#" id="actionPop" rel="popover" data-content="Remedial action suggested by reparo diagnostics" data-original-title="Action"><i class="icon-question-sign"></i></a>
            </th><th>Mfg</th></tr></thead><tbody>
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
        <% } else { %>
        	<span style="display:none">none</span>
        <% } %>
        <% if (search.contains(StateConstants.FAULT)) { %>
            <a href="#" id="<%=search.getName()%>" rel="popover" data-placement="bottom" data-content="<%=search.get(StateConstants.FAULT)%>" data-original-title="Fault Details"><i class="icon-thumbs-down"></i></a>
        <% } %>
        </td>
        <td><%=search.get(StateConstants.RESERVED_RESOURCE)%></td>
        <td><%=StringUtils.defaultString(search.get(StateConstants.COMPUTETYPE), StateConstants.COMPUTETYPE_UNKNOWN)%></td>
        <td nowrap>
        <a href="/reparo/racks/<%=search.get(StateConstants.RACKID)%>"><%=search.get(StateConstants.RACKID)%></a>
        <% if (search.contains(StateConstants.RACKTICKET)) { %>
            <% pageContext.setAttribute("ticket", search.get(StateConstants.RACKTICKET)); %>
            <%@include file="helpers/ticket.jsp"%>
        <% } %>
        </td>
        <td><span style="background:#faa732"><a title="Run Diagnostics" onClick="$('body').addClass('loading');" href="/reparo/diagnostics/<%=search.get(StateConstants.RACKID)%>/<%=search.getName()%>"><i class="icon-eye-open"></i></a></span><small>
        <%=(search.contains(StateConstants.FAULTCODE) ? search.get(StateConstants.FAULTCODE) : "No fault analyzed/detected.")%>
        </small></td>
        <td><small><%=search.get(StateConstants.FAULTDAYS)%></small></td>
        <td style="word-wrap: break-word;"><small>
        <% if (search.contains(StateConstants.TICKET)) { %>
            <%@include file="helpers/ticket.jsp"%></i><%=search.get(StateConstants.TICKETTYPE)%>
        <% } else { %>
            <%=StringUtils.defaultString(search.get(StateConstants.FAULTACTION))%>
        <% } %>
        </small></td>
        <td><small><%=search.get(StateConstants.MANUFACTURER)%></small></td></tr>
    <% } %>
    </tbody></table>
    <script type="text/javascript">
    $("#sTable").tablesorter();
    </script>
<% } %>
<br/><br/>
* Reparo will not operate on assets marked as "error". This state indicates that there is no Hardware issues <br/>
  &nbsp;&nbsp;associated with the Asset. IAAS will look into these periodically and either move them Healthy or Maintenance.
</div>
<%@include file="../apifooter.jsp"%>
