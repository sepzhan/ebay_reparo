<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@include file="../header.jsp"%>
<jsp:include page="navbar.jsp">
    <jsp:param name="header" value="apps" />
</jsp:include>
<div class="resultdata">
<%
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ? null : it.getResult());
if (result != null) {
    Entity entity = result.getSingle();
    pageContext.setAttribute("app", entity);
    pageContext.setAttribute("label", it.getLabel());
%>
    <%@include file="helpers/appheader.jsp"%>
    <br/><br/>
    Application migration from Stratus 1.5 to Open Stratus consists of
    provisioning new service instances in Open Stratus, installing the
    latest software, and once validated, deprovisioning the existing instances.
    It is recommended that this be done initially with 1% of the instances in a 
    service and once firewall rules, VIPs, Load Balancers and other issues are
    fully resolved, a larger portion can be migrated.  Also, before beginning,
    please confirm the contact and escallation information is correct.
    <br/><br/>
    <table border=0 cellpadding="4" cellspacing="0">
    <tr><td><b>Class Of Service</b></td><td><%=entity.get("classOfService")%></td><td></tr>
    <tr><td nowrap><b>Total Instances</b></td>
        <td><a href="/reparo/serviceInstances/<%=ServletUtils.urlEncode(entity.getName())%>"><%=entity.get("size")%></td></tr>
    <tr><td nowrap><b>Team Contact</b></td><td>
        <% if (!StringUtils.isBlank(entity.get("contact"))) { %>
            <i class="icon-user"></i><%=entity.get("contact")%> &nbsp;
            <i class="icon-headphones"></i><%=entity.get("contactnumber")%> &nbsp;
            <i class="icon-envelope"></i><%=ServletUtils.formatEmail(entity.get("teamdl"))%>
        <% } else { %>
            None available.
        <% } %>
    </td></tr>
    <tr><td nowrap><b>Escalation Contact</b></td><td>
        <% if (!StringUtils.isBlank(entity.get("escalation"))) { %>
            <i class="icon-user"></i><%=entity.get("escalation")%> &nbsp;
            <i class="icon-headphones"></i><%=entity.get("escalationnumber")%>
        <% } else { %>
            None available.
        <% } %>
    </td></tr>
    <tr><td nowrap><b>Already Migrated</b></td><td>0 %</td></tr>
    <tr><td nowrap><b>% To Migrate</b></td><td>
    <select id="poolpercentage" class="span6" name="poolpercentage">
    	<option value="1%"> 1% </option>
        <option value="10%"> 10% </option>
        <option value="25%"> 25% </option>
        <option value="all"> All </option>
    </select>
    </td></tr>
   		<tr><td></td><td>
   		<a class="btn btn-info" id="confirmMigration" href="#" onclick="migrate()">Confirm Migration</a></td>
   		</tr>
    </table>
<% } %>
</div>

<script type="text/javascript">
	function migrate() {
		var poolPercentVal = $('#poolpercentage option:selected').val();
		window.location = '/reparo/applicationServices/migrateraptor/<%=ServletUtils.urlEncode(it.getId())%>?poolpercentage='+poolPercentVal;
	}
</script>
<%@include file="../apifooter.jsp"%>
