<%@page import="java.util.List" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateConstants" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServerUtil" %>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@include file="../header.jsp"%>
<jsp:include page="navbar.jsp">
    <jsp:param name="header" value="racks" />
</jsp:include>
<div class="resultdata">
<%
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ? null : it.getResult());
if (result != null) {
    Entity asset = result.getSingle();
    Entity server = null;
    if (asset.hasSingleChild("phy_server")) {
        server = asset.getSingleChild("phy_server");
    }
    pageContext.setAttribute("asset", asset);
%>
    <%@include file="helpers/assetheader.jsp"%>
    <div class="span11" style="margin:4px">
        <div class="box-header" style="background:#EFEFEF">
            <i class="icon-briefcase"></i> Asset Status Management
        </div>

        <form method=POST action="/reparo/remediate/status/<%=asset.get(StateConstants.RACKID)%>/<%=asset.getName()%>" onsubmit="if($('#changereason').val() == '') {alert('Please enter a change reason.');return false}">
        <div class="box-table">
        <div class="content-inner">
        <table class="table table-condensed">
        <% if ((server != null) &&
            StateConstants.COMPUTETYPE_CASSINI.equalsIgnoreCase(asset.get(StateConstants.COMPUTETYPE)) &&
            "Maintenance".equalsIgnoreCase(asset.get(StateConstants.HEALTHSTATUS))) { %>
            <div class="alert alert-warning"><i class="icon-star"></i> <b>Wait, wait, wait!</b>  Cassini boxes should be marked healthy using the <b>Mark Healthy/PXE</b> job so that full life-cycle testing, reimaging if necessary, and reintroduction into the Cassini pool are performed.  Do not use this page to mark a Cassini box healthy!</div>
        <% } %>

        <% if (server != null) { %>
            <tr><td><b>Type</b></td>
                <td colspan=2><%=StringUtils.defaultString(server.get(StateConstants.COMPUTETYPE))%></td></tr>
            <tr valign=top><td nowrap><b>IP</b></td>
                <td colspan=2><%=server.get(StateConstants.IPADDRESS)%></td></tr>
            <tr valign=top><td nowrap><b>FQDN</b></td>
                <td colspan=2><%=server.get(StateConstants.FQDN)%></td></tr>
        <% } %>
        <tr><td nowrap><b>Health Status</b></td><td>
            <% if ("Healthy".equalsIgnoreCase(asset.get(StateConstants.HEALTHSTATUS))) { %>
                <span class="alert-success">Healthy</span>
            <% } else if (StringUtils.isBlank(asset.get(StateConstants.HEALTHSTATUS))) { %>
                <span class="alert-info">Unknown</span>
            <% } else if ("OnProbation".equalsIgnoreCase(asset.get(StateConstants.HEALTHSTATUS))) { %>
                <span class="alert-info">OnProbation</span>
            <% } else if ("Maintenance".equalsIgnoreCase(asset.get(StateConstants.HEALTHSTATUS))) { %>
                <span class="alert-error">Maintenance</span>
            <% } else { %>
                <span class="alert-error"><%=asset.get(StateConstants.HEALTHSTATUS)%></span>
            <% } %>
            </td><td><select name="healthstatus">
                <option value="">-- No Change --</option>
                <% 
                for (StateServerUtil.HEALTHSTATUS status : StateServerUtil.HEALTHSTATUS.values()) { 
                    if (status.toString().equals(asset.get(StateConstants.HEALTHSTATUS))) {
                        continue;
                    }
                %>
                    <option value="<%=status.toString()%>"><%=status.toString()%></option>
                <% } %>
            </select>
            <br/><small><b>Important!</b> Modifying the asset health via 
            this page bypasses diagnostic checks. If you mark it as healthy or probation, the breakfix tickets for the asset will also be closed if any.
            <br/>For ESX servers, moving to Maintenance will trigger 
            auto-remediation in the next 48 hours.
            </small>
            </td></tr>

        <% if (server != null) { %>
            <tr><td nowrap><b>Admin Status</b></td>
                <td><% if ("NORMAL".equalsIgnoreCase(server.get(StateConstants.ADMINSTATUS))) { %>
                        <span class="alert-success">NORMAL</span>
                    <% } else if ("SACHECK".equalsIgnoreCase(server.get(StateConstants.ADMINSTATUS))) { %>
                        <span class="alert-error">SACHECK</span>
                    <% } else { %>
                        <span class="alert-info"><%=server.get(StateConstants.ADMINSTATUS)%></span>
                    <% } %>
                </td>
                <td><select name="adminstatus">
                    <option value="">-- No Change --</option>
                    <% 
                    for (StateServerUtil.ADMINSTATUS status : StateServerUtil.ADMINSTATUS.values()) { 
                        if (status.toString().equals(server.get(StateConstants.ADMINSTATUS))) {
                            continue;
                        }
                    %>
                        <option value="<%=status.toString()%>"><%=status.toString()%></option>
                    <% } %>
                </select></td></tr>
            <tr><td nowrap><b>Asset Status</b></td>
                <td><% if ("live".equalsIgnoreCase(server.get(StateConstants.ASSETSTATUS))) { %>
                        <span class="label label-success">live</span>
                    <% } else { %>
                        <span class="label label-warning"><%=server.get(StateConstants.ASSETSTATUS)%></span>
                    <% } %>
                </td>
                <td><select name="assetstatus">
                    <option value="">-- No Change --</option>
                    <% 
                    for (StateServerUtil.ASSETSTATUS status : StateServerUtil.ASSETSTATUS.values()) { 
                        if (status.toString().equals(server.get(StateConstants.ASSETSTATUS))) {
                            continue;
                        }
                    %>
                        <option value="<%=status.toString()%>"><%=status.toString()%></option>
                    <% } %>
                </select></td></tr>
            <% if (StateConstants.COMPUTETYPE_ESX.equals(server.get(StateConstants.COMPUTETYPE)) || StateConstants.COMPUTETYPE_OPENSTRATUS.equals(server.get(StateConstants.COMPUTETYPE))) { %>
                <tr><td nowrap><b>VM Admin Status</b></td>
                    <td colspan=2>
                    <label class="checkbox inline">
                        <input type="checkbox" name="vmsacheck" value="true"> Move all VMs to SACHECK
                    </label>
                    </td>
                </tr>
            <% } %>
        <% } %>
        <tr><td nowrap><b>Change Reason</b></td>
            <td colspan=2><input id="changereason" type="text" class="input-xxlarge" style="position:relative;top:5px;width:530px;border:1px solid #ccc" name="reason" value=""></td></tr>
        <tr><td></td>
            <td colspan=2><input class="btn btn-primary" style="position:relative;top:10px;width:120px" type="submit" value="Modify Status"></td></tr>
        </table></div></div>
        </form>

        <b>Important!</b> Use "Move Hardware Maintenance" via the pulldown to change 
        the status of an asset to Maintenance as a result of a hardware fault.  
        Just moving the asset to maintenance via this page can result in the asset 
        being marked healthy when the nightly breakfix task runs if there is no 
        diagnosable issue and no ticket associated with the asset.
        <br/><br/>

        <% if ((server != null) && StateConstants.COMPUTETYPE_CASSINI.equals(server.get(StateConstants.COMPUTETYPE))) { %>
            Please note that when returning any Cassini Servers to Production from <b>SACHECK</b> 
            you should ensure that the nodes are set to have the AdminStatus of <B>BRCHECK</b> and 
            the AssetStatus of <b>prep</b>.<br/>
            If the Server fails to move from the AdminStatus of <b>BRCHECK</b> to 
            <b>NORMAL</b>, the software distribution to the latest version of Cassini 
            code may not have happened, please contact DL-eBay-Cassini-Ops for 
            initial troubleshooting.<br/>
            If the Server fails to move from the AssetStatus of <b>prep</b> to <b>live</b>, 
            the node may have failed to be removed from the blacklist.  Please contact 
            DL-eBay-Cassini-Ops for initial troubleshooting.  
            Escalations from Cassini Ops can be made to DL-eBay-Search-Backend-SRE.
        <% } %>
    </div>
<% } %>
</div>
<%@include file="../apifooter.jsp"%>
