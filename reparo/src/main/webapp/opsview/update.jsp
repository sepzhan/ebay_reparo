<%@page import="java.util.*"%>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="org.apache.commons.lang.StringEscapeUtils" %>
<%@page import="com.ebay.cloud.reparo.config.PaasContext" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.opsview.OpsviewUtil" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@include file="../header.jsp"%>
<script src="/js/<%=PaasContext.getBuildId()%>/jquery.loadJSON.js" type="text/javascript"></script>
<jsp:include page="navbar.jsp">
    <jsp:param name="header" value="opsview" />
</jsp:include>
<div class="resultdata">
<%
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ? null : it.getResult());
if (result != null && it.getFilter() != null) {
    Entity entity = null;
    String filter = it.getFilter();
    for (Entity e : result.getResult()) {
        if (filter.equals(e.get("id"))) {
            entity = e;
            break;
        }
    }

    if (entity == null) {
        out.write("<b>Failure finding operations view for update.</b>");
    } else {
%>
        <form id="updateForm" method="POST" action="/reparo/opsview/update/<%=entity.get("id")%>/<%=ServletUtils.urlEncode(entity.getName())%>"
            onsubmit="return submitUpdate();">
        <input type="hidden" name="type" value="<%=entity.getType()%>">
        <input type="hidden" name="ismonitored" value="<%=entity.get("monitored")%>">
        <input type="hidden" id="data" name="data" value="">
        <% if (OpsviewUtil.TYPES.container.toString().equals(entity.getType())) { %>
            <h4>Update a Container View</h4>
        <% } else if (OpsviewUtil.TYPES.applicationService.toString().equals(entity.getType())) { %>
            <h4>Update an Application Service View</h4>
        <% } else if (OpsviewUtil.TYPES.cmsQuery.toString().equals(entity.getType())) { %>
            <h4>Add a CMS Query View</h4>
            for the symbolic name.
        <% } else if (OpsviewUtil.TYPES.serverGroup.toString().equals(entity.getType())) { %>
            <h4>Update a Server Group View</h4>
        <% } else if (OpsviewUtil.TYPES.zabbixMonitor.toString().equals(entity.getType())) { %>
            <h4>Update Zabbix Monitor View</h4>
        <% } %>
        <br/><br/>
        <table class="table table-condensed"><tbody>
        <tr valign=top><td><b>Display @ Home</b></td>
            <td><input type="checkbox" name="isroot" value="true" <%=("true".equals(entity.get("root")) ? "CHECKED" : "")%>></td></tr>
        <tr valign=top><td><b>Name</b></td>
            <td><input type="text" class="input-xxlarge" name="viewname" maxlength="250" value="<%=StringEscapeUtils.escapeHtml(entity.getName())%>" placeholder="Enter the desired name (IAAS, CMS, CLAW)"></td>
        <tr valign=top><td><b>Category</b></td>
            <td><select name="category">
            <% for (OpsviewUtil.CATEGORIES cat : OpsviewUtil.CATEGORIES.values()) { %>
                <option value="<%=cat.toString()%>" <%=(cat.toString().equals(entity.get("category")) ? "SELECTED" : "")%>><%=cat.toString()%></option>
            <% } %>
            </select></td></tr>
        <tr valign=top><td><b>Service Type</b></td>
            <td><select name="subtype">
            <% for (OpsviewUtil.SUBTYPES os : OpsviewUtil.getSubtypes(entity.getType())) { %>
                <option value="<%=os.toString()%>" <%=(os.toString().equals(entity.get("subtype")) ? "SELECTED" : "")%>><%=os.toString()%></option>
            <% } %>
            </select></td></tr>

        <% if (OpsviewUtil.TYPES.applicationService.toString().equals(entity.getType())) { %>
            <input type="hidden" name="serviceid" maxlength="250" value="<%=entity.get("serviceid")%>">
            <tr valign=top><td><b>Service ID</b></td>
                <td><small><%=StringEscapeUtils.escapeHtml(entity.get("serviceid"))%></small></td></tr>
        <% } else if (OpsviewUtil.TYPES.cmsQuery.toString().equals(entity.getType())) { %>
            <tr valign=top><td><b>Query</b></td>
                <td><input name="serviceid" class="input-xxlarge" maxlength="250" value="<%=StringEscapeUtils.escapeHtml(entity.get("serviceid"))%>">
                </td></tr>
        <% } %>
        
        <% 
        if (result.getResult() != null) {
            String links = (entity.contains("links") ?  entity.get("links") : "");
            List<Entity> views = result.getResult();
            Collections.sort(views);
        %> 	
            <tr valign=top><td><b>Dependencies</b></td>
            <input type="hidden" name="dependencies" id="dependencies"> </input>
                <td><select name="links" class="multiselect" id="links" size="10" multiple="multiple">
                    <% 
                    for (Entity e : views) {
                        if (entity.getName().equals(e.getName())) {
                            continue;
                        }
                        if (links.indexOf(e.get("id")) >= 0) {
                            continue;
                        }
                    %>
                        <option value="<%=e.get("id")%>"><%=e.getName()%></option>
                    <% } %>    
                    </select>
                    
             
        			<input type="button" id="btnLeft" value="&lt;&lt;" />
        			<input type="button" id="btnRight" class="rightBtnClass" value="&gt;&gt;" />
        			<select name="selectedlinks" class="multiselect" id="selectedlinks" size="10" multiple="multiple">
        			<% 
                    for (Entity e : views) {
                        if (entity.getName().equals(e.getName())) {
                            continue;
                        }
                        if (links.indexOf(e.get("id")) >= 0) { 
                    %>
                        <option value="<%=e.get("id")%>"><%=e.getName()%></option>
                    <% } 
                    }%>    
        			</select>
    	</td></tr>	
        <% } %>
        <tr valign=top><td><b>Email</b>
            <a href="#" id="emailPop" rel="popover" data-content="These email recipients will recieve a notification email any time this view alerts." data-original-title="Email"><i class="icon-question-sign"></i></a>
            </td>
            <td><input type="text" class="input-xxlarge" name="email" maxlength="250" value="<%=StringUtils.defaultString(entity.get("email"))%>" placeholder="team-lead@corp.ebay.com, teamdl@corp.ebay.com">
            </td></tr>
        <tr valign=top><td><b>Service URL</b>
            <a href="#" id="surlPop" rel="popover" data-content="The service URL provides a link to the L2/L3 diagnostics pages for the view (i.e. Zabbix)." data-original-title="Service URL"><i class="icon-question-sign"></i></a>
            </td>
            <td><input type="text" class="input-xxlarge" name="serviceurl" maxlength="250" value="<%=StringUtils.defaultString(entity.get("serviceurl"))%>" placeholder="zabbix, nagios, health console etc.">
            </td></tr>
        <tr valign=top><td><b>Description</b></td>
            <td><input type="text" class="input-xxlarge" name="description" maxlength="250" value="<%=StringUtils.defaultString(entity.get("description"))%>">
            </td></tr>
        <% if (OpsviewUtil.TYPES.zabbixMonitor.toString().equals(entity.getType())) { %>
            <tr valign=top><td><b>Zabbix Server</b></td><td>
            <input type="text" class="input-xlarge" name="fqdn" maxlength="120" value="" placeholder="os-zabbix.vip.phx01.ebayc3.com">
            </td></tr>
            <tr valign=top><td><b>IT Service</b></td><td>
            <input type="text" class="input-xlarge" name="serviceid" maxlength="120" value="<%=StringEscapeUtils.escapeHtml(entity.get("serviceid"))%>">
            </td></tr>
        <% } %>
        <% if (OpsviewUtil.TYPES.serverGroup.toString().equals(entity.getType())) { %>
            <tr valign=top><td><b>Servers</b></td><td>
            <input type="text" class="input-xlarge" name="fqdn1" maxlength="120" value="" placeholder="1234-xys.stratus.ebay.com">
            <input type="text" class="input-xlarge" name="fqdn2" maxlength="120" value="" placeholder="1234-xys.stratus.ebay.com"><br/>
            <input type="text" class="input-xlarge" name="fqdn3" maxlength="120" value="" placeholder="1234-xys.stratus.ebay.com">
            <input type="text" class="input-xlarge" name="fqdn4" maxlength="120" value="" placeholder="1234-xys.stratus.ebay.com"><br/>
            <input type="text" class="input-xlarge" name="fqdn5" maxlength="120" value="" placeholder="1234-xys.stratus.ebay.com">
            <input type="text" class="input-xlarge" name="fqdn6" maxlength="120" value="" placeholder="1234-xys.stratus.ebay.com"><br/>
            <input type="text" class="input-xlarge" name="fqdn7" maxlength="120" value="" placeholder="1234-xys.stratus.ebay.com">
            <input type="text" class="input-xlarge" name="fqdn8" maxlength="120" value="" placeholder="1234-xys.stratus.ebay.com"><br/>
            <input type="text" class="input-xlarge" name="fqdn9" maxlength="120" value="" placeholder="1234-xys.stratus.ebay.com">
            <input type="text" class="input-xlarge" name="fqdn10" maxlength="120" value="" placeholder="1234-xys.stratus.ebay.com"><br/>
            </td></tr>
        <% } %>
        <% if (!OpsviewUtil.TYPES.container.toString().equals(entity.getType()) &&
            !OpsviewUtil.TYPES.zabbixMonitor.toString().equals(entity.getType())) { %>
            <tr valign=top><td><b>Pool Health</b>
            <a href="#" id="poolPop" rel="popover" data-content="When calculating the health of each instance in the service, these calculations will be used." data-original-title="Pool Health"><i class="icon-question-sign"></i></a>
            </td>
            <td><input type="text" class="input input-small" name="pool_min" maxlength="4" value="" placeholder="Min healthy"> &nbsp;
                Healthy @ <select class="input-small" name="pool_healthy">
                    <option value="100">100%</option>
                    <option value="83">83%</option>
                    <option value="75">75%</option>
                    <option value="66">66%</option>
                    <option value="50">50%</option>
                    <option value="30">30%</option>
                    </select> &nbsp;
                Warning @ <select class="input-small" name="pool_warning">
                    <option value="100">100%</option>
                    <option value="83">83%</option>
                    <option value="75">75%</option>
                    <option value="66">66%</option>
                    <option value="50">50%</option>
                    <option value="30">30%</option>
                    <option value="10">10%</option>
                    </select> &nbsp;
                (Alert below warning)
            </td></tr>
            <tr valign=top><td><b>Service Test</b> (optional)
            <a href="#" id="servicePop" rel="popover" data-content="Perform a service test of each server in the view.  The placeholder values reflect the service check performed when RaptorApp is the subtype. Both an HTTP 200 response and, if specified, validation string can be checked." data-original-title="Service Check"><i class="icon-question-sign"></i></a>
                </td>
                <td>
                <select class="input-small" name="http_scheme">
                    <option>http</option>
                    <option>https</option>
                </select> &nbsp;
                <input type="text" class="input-small" name="http_port" maxlength="5" value="" placeholder="8080"><br/>
                <input type="text" class="input-xxlarge" name="http_uri" maxlength="250" value="" placeholder="/admin/v3console/ViewConfigCategoryXml?id=ebay.kernel.ServeTraffic"><br/>
                <input type="text" class="input-xlarge" name="http_validate" maxlength="64" value="" placeholder="TrafficEnabled">
            </td></tr>
        <% } %>
        <% if (!OpsviewUtil.TYPES.zabbixMonitor.toString().equals(entity.getType())) { %>
            <tr valign=top><td><b>VIP Test</b> (optional)
                <a href="#" id="vipPop" rel="popover" data-content="One or more vip endpoints can be checked for availablity.  Both an HTTP 200 response and, if specified, validation string can be checked." data-original-title="VIP Test"><i class="icon-question-sign"></i></a>
                </td>
                </td>
                <td><input type="text" class="input-xxlarge" name="vip_url1" maxlength="250" value="" placeholder="URL to verify is responsive (HTTP 200), i.e. https://reparo.stratus.ebay.com"><br/>
                <input type="text" class="input-xxlarge" name="vip_url2" maxlength="250" value="" placeholder="Additional datacenter-specific vip, http://lbms-phx.vip.ebay.com/"><br/>
                <input type="text" class="input-xxlarge" name="vip_url3" maxlength="250" value="" placeholder="Additional datacenter-specific vip, http://lbms-slc.vip.ebay.com/"><br/>
                <input type="text" class="input-xxlarge" name="vip_url4" maxlength="250" value="" placeholder="Additional datacenter-specific vip, http://lbms-lvs.vip.ebay.com/"><br/>
                <input type="text" class="input-xxlarge" name="vip_url5" maxlength="250" value="" placeholder="Additional datacenter-specific vip, http://lbms-lux.vip.ebay.com/"><br/>
                <input type="text" class="input-xxlarge" name="vip_url6" maxlength="250" value="" placeholder="Additional datacenter-specific vip, http://lbms-lux.vip.ebay.com/"><br/>
                <input type="text" class="input-xlarge" name="vip_validate" maxlength="64" value="" placeholder="Optional string response, i.e. ServingTraffic">
                </td></tr>
        <% } %>
        </tbody></table>
        <input class="btn btn-primary" type="submit" value="Update <%=entity.getType()%>">
        </form>
    <script type="text/javascript">
        <% if (entity.contains("data")) { %>
            $('#updateForm').loadJSON($.parseJSON('<%=entity.get("data")%>'));
        <% } %>
        function submitUpdate() {
            var ignoreFields = ["name","email","type","subtype","isroot","ismonitored",
                "serviceid","links","description","data"];
            $('#data').val(JSON.stringify($('#updateForm').formJSON(ignoreFields))); 
            return true;
        }
        
        $("#btnLeft").click(function () {
            var selectedItem = $("#selectedlinks option:selected");
            $("#links").append(selectedItem);
            updateDependencies();
        });

        $("#btnRight").click(function () {
            var selectedItem = $("#links option:selected");
            $("#selectedlinks").append(selectedItem);
            updateDependencies();
        });
        
        (function() {
        	updateDependencies();
        })();
        
        function updateDependencies() {
        	var order = [];
        	$("#selectedlinks > option").each(function() {
        		order.push(this.value);
        	});	
        	document.getElementById("dependencies").value = order.join(",");
        }
    </script>
    <% } %>
<% } %>
</div>
<%@include file="../apifooter.jsp"%>
