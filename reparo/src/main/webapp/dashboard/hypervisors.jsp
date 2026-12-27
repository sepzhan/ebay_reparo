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
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null) ? null : it.getResult());
%>
<jsp:include page="navbar.jsp">
    <jsp:param name="header" value="servers" />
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
    <b>No servers found/indexed.</b>
<% } else { %>
    <% 
    boolean showvmcount = false;
    Entity metaData = result.getMetadata();
    String filter = it.getFilter();
    if (StringUtils.isNotBlank(filter)) {
        if (filter.indexOf("osprofile:") >= 0) {
            String[] filterSplit = filter.split(",");
            for (String filterString : filterSplit) {
                if (filter.indexOf("osprofile:") >= 0) {
                    filter = filter.substring(filter.indexOf("osprofile:")+11);
                }
            }
            
        }
        showvmcount = (filter.indexOf("hypervisorESX") >= 0);
    }
    %>
    <span style="float:right;font-size:.8em">
        Last Indexed: <%=DateUtil.format(result.getIndexTime())%>
    </span>
    <table class="table table-condensed table-nonfluid"><tbody><tr>
    <td style="text-align:center"><b>Total Servers</b><br/><div class="btn btn-small" onclick="filterContent('all');"><h4><%=metaData.get("totalcount")%></h4></div></td>
    <% if (metaData.getChildren("cosProfiles") != null) { %>
        <% for (Entity cosProfile : metaData.getChildren("cosProfiles")) { %> 
            <td style="text-align:center"><small><b><%=cosProfile.get("name")%></b></small><br/><div class="btn btn-small" onclick="filterContent('classOfService:=<%=cosProfile.get("name")%>');"><h4><%=cosProfile.get("count")%></h4></div></td>
        <% } %>
    <% } %>
    </tr></table>
<% if (metaData.getChildren("computeProfiles") != null) { %>
    <table class="table table-condensed table-nonfluid"><tbody>
        <tr valign=top><td><b>Computes</b></td>
       <%
        int num = 0;
        for (Entity computeProfile : metaData.getChildren("computeProfiles")) {
            num++;
            if (num > 15) {
                num = 1;
        %>
        	    </tr><tr valign=top><td></td>
            <% } %>
            <td style="text-align:center"><small><b><%=computeProfile.get("name")%></b></small><br/><div class="btn btn-small" onclick="filterContent('computetype:=<%=computeProfile.get("name")%>');"><h4><%=computeProfile.get("count")%></h4></div></td>
	 <% } %>
    </tr></table>
<% } %>
<% if (metaData.getChildren("osProfiles") != null) { %>
    <table class="table table-condensed table-nonfluid"><tbody>
        <tr valign=top><td><b>OS Profiles</b></td><td>
        <select id="osprofile" onchange="filterContent('osprofile:='+ this.options[selectedIndex].value);">
        <option value="all">All Servers [<%=metaData.get("totalcount")%>]</option>
        <% for (Entity osprofile : metaData.getChildren("osProfiles")) { %>
            <option value="<%=osprofile.get("name")%>" <%=(osprofile.get("name").equals(filter) ? "selected=\"selected\"" : "")%>><%=osprofile.get("name")%> [<%=osprofile.get("count")%>]</option>
        <% } %>
        </select>
    </td></tr></table>
<% } %>
<% if (metaData.getChildren("healthStatus") != null) { %>
    <table class="table table-condensed table-nonfluid"><tbody>
        <tr valign=top><td><b>Health Status</b></td><td>
        <% for (Entity healthstatus : metaData.getChildren("healthStatus")) { %>
        	<% 
        	String hstatus = null;
        	if("seedetail".equals(healthstatus.get("name"))) {
        		hstatus = "techrefresh";
        	} else {
        		hstatus = healthstatus.get("name");
        	}%>
        	<td style="text-align:center"><small><b><%=hstatus%></b></small><br/><div class="btn btn-small" onclick="filterContent('healthstatus:=<%=healthstatus.get("name")%>');"><h4><%=healthstatus.get("count")%></h4></div></td>
        <% } %>
    </tr></table>
<% } %>

	<% if (result.getResult().size() > 0) { %>
    <table id="sTable" class="tablesorter table table-bordered table-striped table-condensed"><thead>
    <tr><th>Name</th><th>Rack</th><th>COS</th>
        <th>Resource</th><th>Account</th><th>Compute</th>
        <% if (showvmcount) { %>
            <th>VMs</th>
        <% } %>
        <th>HealthStatus</th><th>TechRefresh</th><th>OS</th><th>Status</th><th>Mfg</th><th>Ping(Server)</th><th>Ping(LOM)</th><th>PowerStatus</th><th>AZ</th><th>VPC</th><th>CleanupSubmitter</th>
        </tr></thead><tbody>
    <% for (Entity search : result.getResult()) {
       
        pageContext.setAttribute("entity", search);
    %>
        <tr valign=top ><td nowrap>
        <a href="/reparo/assets/<%=search.get(StateConstants.RACKID)%>/<%=search.get(StateConstants.ASSETID)%>"><%=search.getName()%></a>
        <% if ("Maintenance".equalsIgnoreCase(search.get(StateConstants.HEALTHSTATUS))) { %>
            <i class="icon-thumbs-down"></i>
        <% } %>
        </td>
        <td nowrap><a href="/reparo/assets/<%=search.get(StateConstants.RACKID)%>"><%=search.get(StateConstants.RACKID)%></a></td>
        <td><%=search.get(StateConstants.CLASS_OF_SERVICE)%></td>
        <td><%=StringUtils.defaultString(search.get(StateConstants.RESERVED_RESOURCE))%></td>
        <td><%=StringUtils.defaultString(search.get(StateConstants.ACCOUNT_LABEL))%></td>
        <td><%=StringUtils.defaultString(search.get(StateConstants.COMPUTETYPE), StateConstants.COMPUTETYPE_UNKNOWN)%></td>
        <% if (showvmcount) { %>
            <td><%=search.get("vmcount")%></td>
        <% } %>
        <td><%=StringUtils.defaultString(search.get(StateConstants.HEALTHSTATUS))%></td>
        <td><% if ("seedetail".equals(search.get(StateConstants.HEALTHSTATUS))) { %>
                True
            <% } else { %>
                False
            <% } %>
        </td>
        <td><%=search.get(StateConstants.OSPROFILE)%></td>
        <td><% if ("NORMAL".equals(search.get(StateConstants.ADMINSTATUS))) { %>
                <span class="alert-success">NORMAL</span>
            <% } else if (search.contains(StateConstants.ADMINSTATUS)) { %>
                <span class="alert-error"><%=search.get(StateConstants.ADMINSTATUS)%></span>
            <% } %>
        </td>
        <td><%=search.get(StateConstants.MANUFACTURER)%></td>
        <td><%=search.get("serverpingstatus")%></td>
        <td><%=search.get("lompingstatus")%></td>
        <td><%=search.get("powerstatus")%></td>
        <td><%=search.get("az")%></td>
        <td><%=search.get("vpc")%></td>
        <td><%=search.get("submitter")%></td>
        </tr>
    <% } %>
    </tbody></table>
    <% } else { %>
     	<div class="selectFilter">
     	 	<p class="info"> Select a filter above to display the results</p>
     	</div>
     <% } %>
    <script type="text/javascript">
    function filterContent(value) {
    	if (value.indexOf("all") >=0 ) {
    		window.location.href = "/reparo/search/servers/*?filter=all";
    	} else {
    		window.location.href = "/reparo/search/servers/*?filter="+value;    		
    	}
    	
    }
    $("#sTable").tablesorter();
    </script>
<% } %>
</div>
<%@include file="../apifooter.jsp"%>
