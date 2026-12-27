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
    <jsp:param name="header" value="faulty" />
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
    <td style="text-align:center"><b>Faulty</b><br/><div class="btn btn-danger btn-small" onclick="$.uiTableFilter($('#sTable'), '');"><h4><%=result.getTotalNum()%></h4></div><br/><a href="/reparo/lcmstatus/latestremediationhistory">changes</a></td>
    <td style="text-align:center"><b>Ticketed</b><br/><div class="btn btn-success btn-small" onclick="$.uiTableFilter($('#sTable'), 'ticket', ['Name']);"><h4><%=result.countContains(StateConstants.TICKET)%></h4></div><br/><div id="link2"><a onclick="document.getElementById('link2').innerHTML='checking...';" href="/reparo/lcmstatus/latestbreakfixstatus">details</a></div></td>
    <td style="text-align:center"><b>Non-Ticketed</b><br/><div class="btn btn-warning btn-small" onclick="$.uiTableFilter($('#sTable'), 'none', ['Name']);"><h4><%=result.getTotalNum() - result.countContains(StateConstants.TICKET)%></h4></div><br/><div id="link"><a onclick="document.getElementById('link').innerHTML='checking...';" href="/reparo/lcmstatus/latestnonticketreason">reason</a></div></td>
    <% for (String datacenter : PaasContext.getListProperty("ctx.datacenters")) { %>
        <td style="text-align:center"><b><%=datacenter%></b><br/><div class="btn btn-small" onclick="filterContent('rackid:*<%=datacenter%>');"><h4><%=result.countEntitiesLike(StateConstants.RACKID, datacenter)%></h4></div></td>
    <% } %>
    </tr></table>
    
    <table class="table table-condensed table-nonfluid"><tbody>
        <tr valign=top><td><b>LCMStatus</b><a href="#" id="faultPop" rel="popover" data-content="DownGraded means still pingable, we will only take no blocking actions like fixlom for remediation; Down means not pingable < 3 days, will take fixlom/reboot/powcycle to remediate; Error means not pingable >= 3 days, need offboard and reimage before send breakfix; Inrepair means a breakfix ticket has opened on it; Repaired means it's ready to verify after breakfix." data-original-title="LCMStatus"><i class="icon-question-sign"></i></a></td>
        <% 
        Map<String, Long[]> lcmstatusmap = result.getAveMap(StateConstants.LCMSTATUS, StateConstants.LCMSTATUSDAYS);
        if (lcmstatusmap != null) {
            TreeSet<String> sorted = new TreeSet(lcmstatusmap.keySet());
            int num = 0;
            for (String key : sorted) {                
                Long[] list = lcmstatusmap.get(key);
                Long count = list[0];
                Long totaldays = list[1];
                Long total = list[2];
                num++;
                if (num > 10) {
                    num = 1;
                %>
                    </tr><tr valign=top><td></td>
                <% } %>
                <td style="text-align:center"><small><b><%=key%></b></small><br/><div class="btn btn-small" onclick="filterContent('lcmstatus:=<%=key%>');"><h4><%=count%>(Ave Days:<%=totaldays/total%>)</h4></div></td>
<%				
            }
        }
%>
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
                <td style="text-align:center"><small><b><%=key%></b></small><br/><div class="btn btn-small" onclick="filterContent('faultcode:*<%=key%>');"><h4><%=count%></h4></div></td>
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
                <td style="text-align:center"><small><b><%=key%></b></small><br/><div class="btn btn-small" onclick="filterContent('faultaction:=<%=key%>');"><h4><%=count%></h4></div></td>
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
                <td style="text-align:center"><small><b><%=key%></b></small><br/><div class="btn btn-small" onclick="filterContent('reservedResource:=<%=key%>');"><h4><%=count%></h4></div></td>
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
                <td style="text-align:center"><small><b><%=key%></b></small><br/><div class="btn btn-small" onclick="filterContent('computetype:=<%=key%>');"><h4><%=count%></h4></div></td>
<%
            }
        }
%>
    </tr></table>
    
    <table class="table table-condensed table-nonfluid"><tbody>
        <tr valign=top><td><b>ManagedBy</b></td>
<%
        Map<String, Integer> managedBy = result.getMap(StateConstants.OWNER, true, false);
        if (managedBy != null) {
            TreeSet<String> sorted = new TreeSet(managedBy.keySet());
            int num = 0;
            for (String key : sorted) {
                Integer count = managedBy.get(key);
                num++;
                if (num > 15) {
                    num = 1;
                %>
                    </tr><tr valign=top><td></td>
                <% } %>
                <td style="text-align:center"><small><b><%=key%></b></small><br/><div class="btn btn-small" onclick="filterContent('owner:=<%=key%>');"><h4><%=count%></h4></div></td>
<%
            }
        }
%>
    </tr></table>
    
    
    <table id="sTable" class="tablesorter table table-bordered table-striped table-condensed"><thead>
    <tr><th>Name</th><th>Resource</th><th>Compute</th><th>Rack</th>
        <th>Fault <a href="#" id="faultPop" rel="popover" data-content="Faultcode(s) generated by reparo diagnostics" data-original-title="Fault"><i class="icon-question-sign"></i></a>
            </th><th>Days</th><th>Action <a href="#" id="actionPop" rel="popover" data-content="Remedial action suggested by reparo diagnostics" data-original-title="Action"><i class="icon-question-sign"></i></a>
            </th><th>Mfg</th><th>LCMStatus <a href="#" id="faultPop" rel="popover" data-content="DownGraded means still pingable, we will only take no blocking actions like fixlom for remediation; Down means not pingable < 3 days, will take fixlom/reboot/powcycle to remediate; Error means not pingable >= 3 days, need offboard and reimage before send breakfix; Inrepair means a breakfix ticket has opened on it; Repaired means it's ready to verify after breakfix." data-original-title="LCMStatus"><i class="icon-question-sign"></i></a></th><th>LCMStatusDays <a href="#" id="faultPop" rel="popover" data-content="How many days this asset has been in this LCM Status" data-original-title="LCMStatusDays"><i class="icon-question-sign"></i></a></th></tr></thead><tbody>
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
        <a href="/reparo/assets/<%=search.get(StateConstants.RACKID)%>/<%=search.getName()%>"><%=search.getName()%></a>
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
        <td><small><%=search.get(StateConstants.MANUFACTURER)%></small></td>
        <td><small><%=search.get(StateConstants.LCMSTATUS)%></small></td>
        <td><small><%=search.get(StateConstants.LCMSTATUSDAYS)%></small></td>
        </tr>
    <% } %>
    </tbody></table>
    <script type="text/javascript">
    $("#sTable").tablesorter();
    function filterContent(value) {
    	var param = REPAROUTIL.getURLParam("filter");
    	if (param != "") {
    		if (param.indexOf(value) >= 0) {
    			return;
    		}
    		param += ","+value;
    	} else {
    		param = value;
    	}
    	if (param.indexOf("all") >=0 ) {
    		window.location.href = "/reparo/search/assets/Faulty?filter=all";
    	} else {
    		window.location.href = "/reparo/search/assets/Faulty?filter="+param;    		
    	}   	
    } 
    
    </script>
<% } %>
<br/><br/>
* Managed assets are all assets with a faultdomain assigned.  
Assignment of a fault domain indicates the asset has completed the bootstrap process.<br/>
* Unregistred assets are all assets without a faultdomain.
Assignment of a fault domain is the final step of the bootstrap process.<br/>
</div>
<%@include file="../apifooter.jsp"%>
