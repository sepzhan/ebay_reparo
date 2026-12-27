<%@page import="java.util.ArrayList" %>
<%@page import="java.util.Collections" %>
<%@page import="java.util.HashMap" %>
<%@page import="java.util.List" %>
<%@page import="java.util.TreeSet" %>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.messaging.MessagingUtil" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServer" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateConstants" %>
<%@page import="com.ebay.cloud.reparo.stateserver.Validator" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@include file="../header.jsp"%>
<jsp:include page="navbar.jsp">
    <jsp:param name="header" value="racks" />
</jsp:include>
<div class="resultdata">
<%
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ? null : it.getResult());
int size = 0;
if (result == null) {
%>
    <b>No chassis associated with the rack.</b>
<% } else {
    boolean supportedaz = Validator.supportedAvailabilityZone(it.getLabel(),
    		StateServer.getInstance().getAllAvailabilityZones());
    HashMap<String, ArrayList<Entity>> chassisMap = new HashMap<String, ArrayList<Entity>>();
    List<Entity> assets = result.getResult();
    Collections.sort(assets);
    for (Entity asset : assets) {
    	String parentTag = asset.get(StateConstants.PARENTTAG);
        ArrayList<Entity> assetsInChassis = chassisMap.get(parentTag);
        if (assetsInChassis == null) {
        	assetsInChassis = new ArrayList<Entity>();
        }
        assetsInChassis.add(asset);
        chassisMap.put(parentTag, assetsInChassis);
    }
%>
    <br/>
    <%
    int count = 0;
    size = chassisMap.size();
    TreeSet<String> sorted = new TreeSet(chassisMap.keySet());
    for (String chassis : sorted) {
    	count++;
    %>
        <div class="box-header" style="background:#EFEFEF">
            <i class="icon-th"></i> Chassis: <%=chassis%>
        </div>
        <table id="dTable_<%=count%>" class="tablesorter table table-bordered table-striped table-condensed">
        <thead><tr><th>Asset</th><th>Mfg</th><th>Serial</th><th>Tag</th>
        <th>Type</th><th>State</th>
        <th>Fault Domain</th><th>Health</th>
        <th>COS</th><th>Resource</th></tr></thead><tbody>
        <%
    	for (Entity entity : chassisMap.get(chassis)) {
            if (entity.contains("ticket")) {
                pageContext.setAttribute("ticket", entity.get("ticket"));
            }

            String affects = MessagingUtil.format(MessagingUtil.affectsAsset(entity.getName(), false));
        %>
            <tbody>
            <tr valign=top><td nowrap <%=(StringUtils.isBlank(affects) ? "" : "rowspan=2")%>>
                <a onClick="$('body').addClass('loading');" href="/reparo/assets/<%=ServletUtils.urlEncode(it.getId())%>/<%=ServletUtils.urlEncode(entity.getName())%>"><%=entity.getName()%></a> &nbsp;
                <% if (supportedaz) { %>
                    <span style="background:#faa732"><a title="Run Diagnostics" onClick="$('body').addClass('loading');" href="/reparo/diagnostics/<%=ServletUtils.urlEncode(entity.get("rackid"))%>/<%=ServletUtils.urlEncode(entity.getName())%>"><i class="icon-eye-open"></i></a></span>
                <% } %>
            <% if (entity.contains("ticket")) { %>
                <span style="display:none">ticket</span>
                <%@include file="helpers/ticket.jsp"%>
            <% } %>
            <% if (entity.contains("fault")) { %>
                <a href="#" id="<%=entity.getName()%>" rel="popover" data-placement="bottom" data-content="<%=entity.get("fault")%>" data-original-title="Fault Details"><i class="icon-thumbs-down"></i></a>
            <% } %>
            </td>
            <td><%=entity.get(StateConstants.MANUFACTURER)%></td>
            <td><%=entity.get(StateConstants.SERIAL)%></td>
            <td><%=entity.get(StateConstants.TAG)%></td>
            <td><%=(entity.contains(StateConstants.COMPUTETYPE) && 
                !StateConstants.COMPUTETYPE_UNKNOWN.equals(entity.get(StateConstants.COMPUTETYPE)) &&
                !"none".equalsIgnoreCase(entity.get(StateConstants.COMPUTETYPE))) ?
                entity.get(StateConstants.COMPUTETYPE) : 
                entity.get(StateConstants.SERVERTYPE)%></td>
            <td><%=entity.get(StateConstants.STATE)%></td>
            <td><% if (entity.contains(StateConstants.FAULTDOMAIN)) { %>
                <span style="display:none">faultdomain</span>
                <% } %>
                <%=StringUtils.defaultString(entity.get(StateConstants.FAULTDOMAIN))%></td>
            <td>
                <% if ("Healthy".equalsIgnoreCase(entity.get(StateConstants.HEALTHSTATUS))) { %>
                    <span class="alert-success">Healthy</span>
                <% } else if (StringUtils.isBlank(entity.get(StateConstants.HEALTHSTATUS))) { %>
                <span class="alert-info">Unknown</span>
            <% } else if ("OnProbation".equalsIgnoreCase(entity.get(StateConstants.HEALTHSTATUS))) { %>
                <span class="alert-info">OnProbation</span>
            <% } else if ("Maintenance".equalsIgnoreCase(entity.get(StateConstants.HEALTHSTATUS))) { %>
                <span class="alert-error">Maintenance</span>
            <% } else { %>
                <span class="alert-error"><%=entity.get(StateConstants.HEALTHSTATUS)%></span>
            <% } %>
            </td>
            <td><%=StringUtils.defaultString(entity.get(StateConstants.CLASS_OF_SERVICE))%></td>
            <td><%=StringUtils.defaultString(entity.get(StateConstants.RESERVED_RESOURCE))%></td>
            </tr>
            <% if (!StringUtils.isBlank(affects)) { %>
                <tr><td colspan=9><%=affects%></td></tr>
            <% } %>
        <% } %>
    </tbody>
    </table>
  <% } %>
<% } %>
</div>
<%@include file="../apifooter.jsp"%>
