<%@page import="java.util.List" %>
<%@page import="java.util.Map" %>
<%@page import="java.util.TreeSet" %>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.config.PaasContext" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServer" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateConstants" %>
<%@page import="com.ebay.cloud.reparo.diagnostics.DiagnosticsUtil" %>
<%@include file="../header.jsp"%>
<%
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ? null : it.getResult());
%>
<jsp:include page="navbar.jsp">
    <jsp:param name="header" value="downservers" />
</jsp:include>
<div class="resultdata">
<% if (result == null) { %>
    <b>No down servers/vms found.</b>
<% } else {
    Entity metadata = result.getMetadata();
%>

    <table class="table table-condensed table-nonfluid"><tbody><tr>
    <td style="text-align:center"><b>Total Dead</b><br/><div class="btn btn-small btn-danger" onclick="$.uiTableFilter($('#sTable'), '');"><h4><%=result.getTotalNum()%></h4></div></td>
    <td style="text-align:center"><b>Servers</b><br/><div class="btn btn-small" onclick="$.uiTableFilter($('#sTable'), 'Server', ['SubType']);"><h4><%=metadata.get("servercount")%></h4></div></td>
    <td style="text-align:center"><b>Ticketed</b><br/><div class="btn btn-warning btn-small" onclick="$.uiTableFilter($('#sTable'), 'ticket', ['Server']);"><h4><%=result.countContains(StateConstants.TICKET)%></h4></div></td>
    <% if (!"0".equals(metadata.get("vmcount"))) { %>
        <td style="text-align:center"><b>VMs</b><br/><div class="btn btn-small" onclick="$.uiTableFilter($('#sTable'), 'VM', ['SubType']);"><h4><%=metadata.get("vmcount")%></h4></div></td>
        <td style="text-align:center"><b>VM Shark</b><sup>*</sup><br/><div class="btn btn-info btn-small" onclick="$.uiTableFilter($('#sTable'), 'RESETVM', ['Server']);"><h4><%=result.countEntities(StateConstants.SERVERHEALTH, "RESETVM")%></h4></div></td>
    <% } %>
    <% if (!"0".equals(metadata.get("kvmcount"))) { %>
        <td style="text-align:center"><b>KVMs</b><br/><div class="btn btn-small" onclick="$.uiTableFilter($('#sTable'), 'OpenStratus', ['SubType']);"><h4><%=metadata.get("kvmcount")%></h4></div></td>
        <td style="text-align:center"><b>KVM Shark</b><sup>**</sup><br/><div class="btn btn-info btn-small" onclick="$.uiTableFilter($('#sTable'), 'RESETKVM', ['Server']);"><h4><%=result.countEntities(StateConstants.SERVERHEALTH, "RESETKVM")%></h4></div></div></td>
    <% } %>
    </tr></tbody></table>
    <%
    Map<String, Integer> faultmap = result.getMap(StateConstants.FAULTCODE, false, true);
    if (faultmap != null && faultmap.size() > 0) {
    %>
        <table class="table table-condensed table-nonfluid"><tbody>
        <tr valign=top><td><b>Faults</b></td>
    <%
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
    %>
        </tr></table>
<%
    }
    Map<String, Integer> computemap = result.getMap(StateConstants.COMPUTETYPE, true, false);
    if (computemap != null && computemap.size() > 1) {
%>
        <table class="table table-condensed table-nonfluid"><tbody>
        <tr valign=top><td><b>Computes</b></td>
    <%
            TreeSet<String> sorted = new TreeSet(computemap.keySet());
            int num = 0;
            for (String key : sorted) {
            	if (!"v3".equalsIgnoreCase(key)) {
	                Integer count = computemap.get(key);
	                num++;
	                if (num > 15) {
	                    num = 1;
	                %>
	                    </tr><tr valign=top><td></td>
	                <% } %>
	                <td style="text-align:center"><small><b><%=key%></b></small><br/><div class="btn btn-small" onclick="$.uiTableFilter($('#sTable'), '<%=key%>', ['Type']);"><h4><%=count%></h4></div></td>
	<%			}
            }
    %>
        </tr></table>
<%
    }
%>

    <table id="sTable" class="tablesorter table table-bordered table-striped table-condensed"><thead>
    <tr><th>Server</th><th>Type</th><th>Reserved Resource</th><th >SubType</th><th>COS</th>
        <th>Account</th><th>Fault</th>
        <th>Days</th><th>Status</th></tr></thead><tbody>
    <% for (Entity entity : result.getResult()) { 
        String daysDown = entity.get(StateConstants.DAYS_DOWN);
        if (StringUtils.isBlank(daysDown)) {
            daysDown = "0";
        }
    %>
        <tr valign=top>
            <% if ("KVM".equalsIgnoreCase(entity.getType())) { %>
                <td><a onClick="$('body').addClass('loading');" href="/reparo/assets/<%=entity.get(StateConstants.RACKID)%>/<%=entity.get(StateConstants.ASSETID)%>"><%=entity.get(StateConstants.SERVERIP)%></a>
            <% } else { %>
                <td><a onClick="$('body').addClass('loading');" href="/reparo/assets/<%=entity.get(StateConstants.RACKID)%>/<%=entity.get(StateConstants.ASSETID)%>"><%=entity.getName()%></a>
            <% } %>
            <% if (entity.contains(StateConstants.TICKET)) { %>
                <span style="display:none">ticket</span>
                <% pageContext.setAttribute("ticket", entity.get(StateConstants.TICKET)); %>
                <%@include file="helpers/ticket.jsp"%>
            <% } %>
            <% if (entity.contains(StateConstants.FAULT)) { %>
                <span style="display:none">fault</span>
                <a href="#" id="<%=entity.getName()%>" rel="popover" data-placement="bottom" data-content="<%=entity.get(StateConstants.FAULT)%>" data-original-title="Fault Details"><i class="icon-thumbs-down"></i></a>
            <% } %>
            <% 
            if ("RESETVM".equals(entity.get(StateConstants.SERVERHEALTH)) ||
                "RESETKVM".equals(entity.get(StateConstants.SERVERHEALTH))) { %>
                <span style="display:none"><%=entity.get(StateConstants.SERVERHEALTH)%></span>
            <% } %>
            </td>
            <td>
            <% if ("KVM".equalsIgnoreCase(entity.getType())) { %>
                <%=entity.getType()%>
            <% } else { %>
                <%=StringUtils.defaultString(entity.get(StateConstants.COMPUTETYPE), StateConstants.COMPUTETYPE_UNKNOWN)%>
            <% } %>
            </td>
            <td>
            	<%=entity.contains(StateConstants.RESERVED_RESOURCE) ? entity.get(StateConstants.RESERVED_RESOURCE) : ""%>
            </td>
            <td>
            <% if ("VM".equalsIgnoreCase(entity.getType())) { %>
                <span>VM</span>
            <% } else if ("KVM".equalsIgnoreCase(entity.getType())) { %>
            	<span>OpenStratus</span>
            <% } else { %>
                <span>Server</span>
            <% } %>            	
            </td>
            <td><%=StringUtils.defaultString(entity.get(StateConstants.CLASS_OF_SERVICE))%></td>
            <td><%=StringUtils.defaultString(entity.get(StateConstants.ACCOUNT_LABEL))%></td>
            <td><small>
            <% if ("VM".equalsIgnoreCase(entity.getType())) { %>
                <%=("RESETVM".equalsIgnoreCase(entity.get(StateConstants.SERVERHEALTH)) ?
                    "VM Down(VM Shark)" : 
                        entity.contains(StateConstants.SERVER_PINGSTATUS) ? "false".equalsIgnoreCase(entity.get(StateConstants.SERVER_PINGSTATUS)) ? "Faulty hypervisor" : "VM Down" :
                    "VM Down")%>
            <% } else if ("KVM".equalsIgnoreCase(entity.getType())) { %>
                 <%=("RESETKVM".equalsIgnoreCase(entity.get(StateConstants.SERVERHEALTH)) ?
                    "KVM Down" : 
                        entity.contains(StateConstants.SERVER_PINGSTATUS) ? "false".equalsIgnoreCase(entity.get(StateConstants.SERVER_PINGSTATUS)) ? "Faulty hypervisor" : "VM Down" :
                    "KVM Down")%>
            <% } else { %>
                <span style="background:#faa732"><a title="Run Diagnostics" onClick="$('body').addClass('loading');" href="/reparo/diagnostics/<%=entity.get(StateConstants.RACKID)%>/<%=entity.get(StateConstants.ASSETID)%>"><i class="icon-eye-open"></i></a></span>
                <%=(entity.contains(StateConstants.FAULTCODE) ? entity.get(StateConstants.FAULTCODE) : "PING")%>
            <% } %>
            </small></td>
            <td><%=daysDown%></td>
            <td>
            <% if ("KVM".equalsIgnoreCase(entity.getType())) { %>
               <%=entity.get(StateConstants.STATUS) %>
            <% } else if ("NORMAL".equals(entity.get(StateConstants.ADMINSTATUS))) { %>
                <span class="alert-success">NORMAL</span>
            <% } else if (entity.contains(StateConstants.ADMINSTATUS)) { %>
                <span class="alert-error"><%=entity.get(StateConstants.ADMINSTATUS)%></span>
            <% } %>
            </td>
            </tr>
       </tr>
    <% } %>
    <% if (result.getTotalNum() == 0) { %>
        <tr><td colspan=6><b>No down servers/vm indexed.</b></td></tr>
    <% } %>
    </tbody></table>
    <small><sup>*</sup> The <i>VM Shark</i> will remediate down VMs on otherwise healthy hypervisors 
    after they have been down for 2 or more days.</small><br/>
    <small><sup>**</sup> The <i>KVM Shark</i> will remediate down KVMs on otherwise healthy 
    hypervisors in an ACTIVE state after they have been down for 2 or more days 
    (restricted to COS: <%=PaasContext.getProperty("discovery.kvm.restart.classOfService")%>)</small>
    <script type="text/javascript">
    $("#sTable").tablesorter();
    </script>
<% } %>
</div>
<%@include file="../apifooter.jsp"%>
